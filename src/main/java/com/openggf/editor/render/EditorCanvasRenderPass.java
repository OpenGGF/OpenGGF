package com.openggf.editor.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.camera.Camera;
import com.openggf.level.LevelManager;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.editor.EditorCanvasNavigation;
import com.openggf.stageplay.runtime.StageplayWorldPresentation;

import static com.openggf.platform.gl.GL.*;

/**
 * Scales the complete editor world, including terrain and authoring markers,
 * before the window/HUD pass. At native zoom this allocates no graphics resources.
 */
public final class EditorCanvasRenderPass implements AutoCloseable {
    private final ScenePresentationPass presentation = new ScenePresentationPass();
    private final StageplayWorldPresentation expandedWorld = new StageplayWorldPresentation();

    /** The caller's level and world overlay: {@code composed} asks for the tile-by-tile drawing of a larger view. */
    public interface LevelPicture { void draw(boolean composed); }

    /**
     * Draws the level the way {@code view} frames it. A frame of its own is composed from native tiles
     * at every zoom, with whole screen pixels per level pixel; without one the native picture is used.
     */
    public void renderLevel(GraphicsManager graphics, LevelManager level, Camera camera, EditorCanvasNavigation view,
                            int nativeWidth, int nativeHeight, LevelPicture picture) {
        var frame = view.frame();
        float zoom = view.zoom();
        if (frame == null || !graphics.isGlInitialized()) {
            renderWorld(graphics, level, camera, zoom, nativeWidth, nativeHeight, () -> {
                picture.draw(zoom < 1);
            });
            return;
        }
        int[] window = frame.glViewport();
        // Half a screen pixel per level pixel is the smallest step; drop the float's rounding.
        double exact = Math.rint(zoom * (double) frame.scale() * 4) / (4.0 * frame.scale());
        glViewport(window[0], window[1], window[2], window[3]);
        com.openggf.level.LevelSpritePresentation.withoutCinematicBoundsMask(level,
                () -> expandedWorld.draw(graphics, level, Short.toUnsignedInt(camera.getX()), camera.getY(), exact,
                        frame.logicalWidth(), frame.logicalHeight(), () -> {
                            picture.draw(true);
                        }));
    }

    /** Expanded views reuse the bounded native-tile compositor without resizing or ticking gameplay. */
    public void renderWorld(GraphicsManager graphics, LevelManager level, Camera camera, float zoom,
                            int logicalWidth, int logicalHeight, Runnable world) {
        if (zoom >= 1 || !graphics.isGlInitialized()) {
            render(graphics, zoom, logicalWidth, logicalHeight, world);
            return;
        }
        com.openggf.level.LevelSpritePresentation.withoutCinematicBoundsMask(level,
                () -> expandedWorld.draw(graphics, level, Short.toUnsignedInt(camera.getX()), camera.getY(),
                        zoom, logicalWidth, logicalHeight, world));
    }

    public void render(GraphicsManager graphics, float zoom, int logicalWidth, int logicalHeight, Runnable world) {
        if (zoom == 1 || !graphics.isGlInitialized()) {
            world.run();
            return;
        }
        var frame = new ScenePresentationPass.Frame(false, false, false, zoom, zoom, 0, 0, 0, 0, -1, -1);
        var scope = presentation.open(graphics, frame, null, logicalWidth, logicalHeight);
        // The scope captures/restores actual FBO and viewport state. Native terrain
        // uses gl_FragCoord; applying a projection only would leave it unscaled.
        scope.beginCommand().execute(0, 0, logicalWidth, logicalHeight);
        try {
            world.run();
        } catch (RuntimeException | Error failure) {
            graphics.discardQueuedCommands();
            try { scope.endCommand().execute(0, 0, logicalWidth, logicalHeight); }
            catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
        scope.endCommand().execute(0, 0, logicalWidth, logicalHeight);
    }

    @Override public void close() {
        try { expandedWorld.close(); }
        finally { presentation.cleanup(); }
    }
}
