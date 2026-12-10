package com.openggf.mods.world;

import com.openggf.camera.Camera;
import com.openggf.game.GameServiceBundle;
import com.openggf.game.GameServices;
import com.openggf.game.ModApi;
import com.openggf.game.internal.LevelPaletteFadeOwner;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelSpritePresentation;
import com.openggf.level.scroll.DirectedScrollPresentation;
import com.openggf.stageplay.runtime.StageplayWorldPresentation;

import java.util.Objects;

/**
 * Supported draw-only projection of a held native world for directed creator sections.
 * Samples private scroll from the current camera, omits autoscroller wing masks during
 * directed rendering, and suppresses displayed fade-from-black without mutating native
 * palette timers or CRAM generations.
 */
@ModApi
public final class DirectedWorldPresenter implements AutoCloseable {
    private final StageplayWorldPresentation world = new StageplayWorldPresentation();
    private boolean closed;

    /** Registers directed scroll presentation on a mod's {@link GameServiceBundle.Builder}. */
    public static GameServiceBundle.Builder enableDirectedScroll(GameServiceBundle.Builder builder) {
        Objects.requireNonNull(builder, "builder");
        return builder.service(DirectedScrollPresentation.class, DirectedScrollPresentation.ENABLED);
    }

    /** Renders the held native world at zoom 1 for the current camera and level. */
    public void draw(GraphicsManager graphics, LevelManager level, Camera camera) {
        if (closed) throw new IllegalStateException("Directed world presenter is closed");
        Objects.requireNonNull(graphics, "graphics");
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(camera, "camera");
        LevelSpritePresentation.withoutCinematicBoundsMask(level, () ->
                world.draw(graphics, level, camera.getX(), camera.getY(), 1, camera.getWidth(), camera.getHeight(), () -> {
                    Runnable draw = () -> {
                        level.drawCinematicWorld(GameServices.sprites());
                        graphics.flush();
                    };
                    if (level.getAnimatedPaletteManager() instanceof LevelPaletteFadeOwner fade
                            && fade.presentsLevelFadeFromBlack()) {
                        PaletteUploadPresentation.withoutDisplayedFade(graphics, draw);
                    } else {
                        draw.run();
                    }
                }));
    }

    @Override
    public void close() {
        if (closed) return;
        world.close();
        closed = true;
    }
}
