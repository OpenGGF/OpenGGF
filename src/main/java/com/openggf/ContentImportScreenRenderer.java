package com.openggf;

import com.openggf.game.MasterTitleScreen.ModManagerView;
import com.openggf.game.MenuChrome;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.memory.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.GL_NEAREST;
import static com.openggf.platform.gl.GL.GL_RGBA;
import static com.openggf.platform.gl.GL.GL_TEXTURE_2D;
import static com.openggf.platform.gl.GL.GL_TEXTURE_MAG_FILTER;
import static com.openggf.platform.gl.GL.GL_TEXTURE_MIN_FILTER;
import static com.openggf.platform.gl.GL.GL_UNSIGNED_BYTE;
import static com.openggf.platform.gl.GL.glBindTexture;
import static com.openggf.platform.gl.GL.glGenTextures;
import static com.openggf.platform.gl.GL.glTexImage2D;
import static com.openggf.platform.gl.GL.glTexParameteri;

/** Render-thread-owned menu resources shared by title and editor import entry points. */
public final class ContentImportScreenRenderer implements AutoCloseable {
    private static final int LOGICAL_HEIGHT = 224;
    private MenuPixelFont font;
    private TexturedQuadRenderer renderer;
    private PixelImage cachedPreview;
    private int previewTextureId;

    /** The page's font, for a game that is shown on it. */
    public MenuPixelFont font() {
        if (renderer == null) {
            var created = new TexturedQuadRenderer();
            var createdFont = new MenuPixelFont();
            try {
                created.init(); createdFont.init("pixel-font.png", created);
                renderer = created; font = createdFont;
            } catch (IOException | RuntimeException failure) {
                createdFont.cleanup(); created.cleanup();
                throw new IllegalStateException("Unable to render content import screen", failure);
            }
        }
        return font;
    }

    public void render(ContentImportScreen screen, float[] projection, int width) {
        if (!screen.isOpen()) return;
        font();
        renderer.setProjectionMatrix(projection);
        if (screen.session() != null) { renderSession(screen.session(), projection, width); return; }
        font.beginMegaBatch();
        screen.render(font, width);
        font.endMegaBatch();

        PixelImage preview = screen.previewImage();
        if (preview != null) {
            ContentImportScreen.PreviewBox box = screen.previewBox(width);
            if (box != null) {
                syncPreviewTexture(preview);
                if (previewTextureId != 0) {
                    renderer.drawTexture(previewTextureId, box.x(),
                            LOGICAL_HEIGHT - box.y() - box.height(), box.width(), box.height());
                }
            }
        } else {
            releasePreviewTexture();
        }
    }

    /** Another process's game is 320 pixels wide, like the pages around it. */
    private void renderSession(ModManagerView session, float[] projection, int width) {
        releasePreviewTexture();
        int margin = ContentImportScreen.sessionMargin(width);
        if (margin > 0) MenuChrome.widePageFrame(font, width, margin);
        renderer.setProjectionMatrix(OrthoMatrix.ortho2D(-margin, width - margin, 0, LOGICAL_HEIGHT));
        try { session.renderOn(renderer); }
        finally { renderer.setProjectionMatrix(projection); }
    }

    private void syncPreviewTexture(PixelImage image) {
        if (image == cachedPreview && previewTextureId != 0) return;
        releasePreviewTexture();
        int width = image.getWidth();
        int height = image.getHeight();
        int[] argb = image.pixels();
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int y = height - 1; y >= 0; y--) {
                int row = y * width;
                for (int x = 0; x < width; x++) {
                    int pixel = argb[row + x];
                    rgba.put((byte) ((pixel >> 16) & 0xFF));
                    rgba.put((byte) ((pixel >> 8) & 0xFF));
                    rgba.put((byte) (pixel & 0xFF));
                    rgba.put((byte) ((pixel >>> 24) & 0xFF));
                }
            }
            rgba.flip();
            int texId = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texId);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glBindTexture(GL_TEXTURE_2D, 0);
            previewTextureId = texId;
            cachedPreview = image;
        } finally {
            MemoryUtil.memFree(rgba);
        }
    }

    private void releasePreviewTexture() {
        if (previewTextureId != 0) {
            PngTextureLoader.deleteTexture(previewTextureId);
            previewTextureId = 0;
        }
        cachedPreview = null;
    }

    @Override public void close() {
        releasePreviewTexture();
        if (font != null) { font.cleanup(); font = null; }
        if (renderer != null) { renderer.cleanup(); renderer = null; }
    }
}
