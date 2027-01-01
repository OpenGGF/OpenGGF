package com.openggf.game.presentation;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.platform.memory.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;

/** Renderer-owned local resources only. Incoming values cannot reach a player, object, camera or PLC service. */
final class RomSceneViewPresenter implements SceneViewPresenter {
    private final RomSceneArtCatalog art;
    private final GraphicsManager graphics;
    private final int width, height;
    private final ScenePoseProjector poses;
    private final SceneCompositor compositor = new SceneCompositor();
    private ScenePresentationFrame frame;
    private boolean closed;
    private TexturedQuadRenderer quad;
    private int texture;
    private ByteBuffer rgba;
    private int[] cachedPixels;
    private SceneImage cachedImage;
    private ScenePlayerPose cachedPose;
    private int cachedX, cachedY;

    RomSceneViewPresenter(RomSceneArtCatalog art, GraphicsManager graphics, int width, int height) {
        this(art, graphics, width, height, null);
    }

    RomSceneViewPresenter(RomSceneArtCatalog art, GraphicsManager graphics, int width, int height, ScenePoseProjector poses) {
        this.art = art; this.graphics = graphics; this.width = width; this.height = height; this.poses = poses;
        if (width < 1 || width > 800 || height < 1 || height > 512) throw new IllegalArgumentException("Unsupported viewport");
    }

    @Override public boolean accept(ScenePresentationFrame value) {
        if (closed) throw new IllegalStateException("Scene presenter is closed");
        if (value.width() != width || value.height() != height) {
            throw new IllegalArgumentException("Scene viewport mismatch");
        }
        if (frame != null && value.revision() <= frame.revision()) return false;
        // Validate the complete locally resolved view before replacing the last good frame.
        for (var tile : value.tiles()) art.resolve(tile.art());
        frame = value;
        cachedPixels = null; cachedImage = null; cachedPose = null;
        return true;
    }

    @Override public long revision() { return frame == null ? -1 : frame.revision(); }

    @Override public SceneImage image(int offsetX, int offsetY) {
        return snapshot(pixels(offsetX, offsetY));
    }

    @Override public SceneImage image(int offsetX, int offsetY, ScenePlayerPose player) {
        return snapshot(pixels(offsetX, offsetY, player));
    }

    // Only public image requests need a defensive copy. Draw commands retain
    // the original pixels, even if another frame is accepted before the flush.
    private SceneImage snapshot(int[] pixels) {
        if (cachedImage == null) cachedImage = new SceneImage(width, height, pixels);
        return cachedImage;
    }

    private int[] pixels(int offsetX, int offsetY) {
        if (closed) throw new IllegalStateException("Scene presenter is closed");
        if (frame == null) throw new IllegalStateException("No accepted scene");
        if (cachedPixels != null && cachedPose == null && cachedX == offsetX && cachedY == offsetY) return cachedPixels;
        return cache(compositor.render(frame, art, offsetX, offsetY), offsetX, offsetY, null);
    }

    private int[] pixels(int offsetX, int offsetY, ScenePlayerPose player) {
        if (player.pose().kind() == PlayerPresentationPose.Kind.NATIVE) return pixels(offsetX, offsetY);
        if (closed || frame == null) throw new IllegalStateException("No accepted scene");
        if (poses == null) throw new IllegalStateException("No local native pose resources");
        if (cachedPixels != null && player.equals(cachedPose) && cachedX == offsetX && cachedY == offsetY) return cachedPixels;
        var tiles = new java.util.ArrayList<ScenePresentationFrame.Tile>();
        int[] insertions = new int[frame.tiles().size() + 1];
        boolean inserted = false;
        boolean priority = frame.tiles().stream().filter(tile -> tile.layer() == ScenePresentationFrame.Layer.PLAYER)
                .findFirst().map(ScenePresentationFrame.Tile::priority).orElse(false);
        for (int i = 0; i < frame.tiles().size(); i++) {
            insertions[i] = tiles.size();
            var tile = frame.tiles().get(i);
            if (tile.layer() == ScenePresentationFrame.Layer.PLAYER) {
                if (!inserted) { poses.project(tiles, player, frame.cameraX(), frame.cameraY(), priority); inserted = true; }
            } else tiles.add(tile);
        }
        insertions[frame.tiles().size()] = tiles.size();
        if (!inserted) poses.project(tiles, player, frame.cameraX(), frame.cameraY(), priority);
        var primitives = frame.primitives().stream().map(value -> new ScenePresentationFrame.Primitive(
                insertions[value.beforeTile()], value.kind(), value.method(), value.vertices())).toList();
        var view = new ScenePresentationFrame(frame.revision(), frame.act(), frame.width(), frame.height(),
                frame.cameraX(), frame.cameraY(), frame.backdropArgb(), frame.paletteArgb(), tiles, primitives);
        return cache(compositor.render(view, art, offsetX, offsetY), offsetX, offsetY, player);
    }

    private int[] cache(int[] pixels, int x, int y, ScenePlayerPose pose) {
        cachedX = x; cachedY = y; cachedPose = pose; cachedImage = null;
        return cachedPixels = pixels;
    }

    @Override public void draw(int offsetX, int offsetY, ScenePlayerPose player) {
        submit(pixels(offsetX, offsetY, player));
    }

    @Override public void draw(int offsetX, int offsetY) {
        submit(pixels(offsetX, offsetY));
    }

    private void submit(int[] pixels) {
        if (graphics.isHeadlessMode()) return;
        graphics.flushPatternBatch();
        graphics.registerCommand((cameraX, cameraY, cameraWidth, cameraHeight) -> drawImage(pixels));
    }

    private void drawImage(int[] pixels) {
        if (closed) return;
        int previousProgram = glGetInteger(GL_CURRENT_PROGRAM), previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int previousActive = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        boolean previousBlend = glIsEnabled(GL_BLEND), previousDepth = glIsEnabled(GL_DEPTH_TEST);
        boolean previousScissor = glIsEnabled(GL_SCISSOR_TEST);
        try {
            if (quad == null) {
                quad = new TexturedQuadRenderer(); quad.init();
                texture = glGenTextures();
                rgba = MemoryUtil.memAlloc(width * height * 4).order(java.nio.ByteOrder.BIG_ENDIAN);
                glBindTexture(GL_TEXTURE_2D, texture);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, com.openggf.platform.gl.GL.GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, com.openggf.platform.gl.GL.GL_CLAMP_TO_EDGE);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
            }
            rgba.clear();
            for (int color : pixels) rgba.putInt(Integer.rotateLeft(color, 8));
            rgba.flip(); glBindTexture(GL_TEXTURE_2D, texture);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            glDisable(GL_BLEND); glDisable(GL_DEPTH_TEST); glDisable(GL_SCISSOR_TEST);
            float[] projection = graphics.getProjectionMatrixBuffer();
            if (projection == null) throw new IllegalStateException("Scene projection is not installed");
            quad.setProjectionMatrix(projection);
            // Engine scene projection is bottom-left; CPU image rows are top-down.
            quad.drawTextureRegion(texture, 0, 0, width, height, 0f, 1f, 1f, 0f, 1f, 1f, 1f, 1f);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Scene texture renderer initialization failed", e);
        } finally {
            glBindTexture(GL_TEXTURE_2D, previousTexture); glActiveTexture(previousActive);
            glBindVertexArray(previousVao); glUseProgram(previousProgram);
            if (previousBlend) glEnable(GL_BLEND); else glDisable(GL_BLEND);
            if (previousDepth) glEnable(GL_DEPTH_TEST); else glDisable(GL_DEPTH_TEST);
            if (previousScissor) glEnable(GL_SCISSOR_TEST); else glDisable(GL_SCISSOR_TEST);
        }
    }

    @Override public void close() {
        if (closed) return;
        closed = true; frame = null; cachedPixels = null; cachedImage = null; cachedPose = null;
        if (quad != null) { quad.cleanup(); quad = null; }
        if (texture != 0) { glDeleteTextures(texture); texture = 0; }
        if (rgba != null) { MemoryUtil.memFree(rgba); rgba = null; }
    }
}
