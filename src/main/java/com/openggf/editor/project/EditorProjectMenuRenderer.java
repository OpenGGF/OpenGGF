package com.openggf.editor.project;

import com.openggf.DisplayViewport;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.graphics.OrthoMatrix;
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

/** Render-thread-owned resources for the project modal on both title and editor screens. */
public final class EditorProjectMenuRenderer implements AutoCloseable {
    private static final int LOGICAL_HEIGHT = 224;
    private MenuPixelFont font;
    private TexturedQuadRenderer renderer;
    private PixelImage cachedPreview;
    private int previewTextureId;
    private final float[] responsiveProjection = new float[16];

    public void render(EditorProjectMenu menu, float[] projection, int width) {
        render(menu, projection, width, 224);
    }

    public void render(EditorProjectMenu menu, float[] projection, int width, int height) {
        if (!menu.isOpen()) return;
        if (renderer == null) {
            var created = new TexturedQuadRenderer();
            var createdFont = new MenuPixelFont();
            try {
                created.init(); createdFont.init("pixel-font.png", created);
                renderer = created; font = createdFont;
            } catch (IOException | RuntimeException failure) {
                createdFont.cleanup(); created.cleanup();
                throw new IllegalStateException("Unable to render editor project menu", failure);
            }
        }
        renderer.setProjectionMatrix(projection);
        if (menu.showingPathBrowser()) {
            menu.render(font, width);
            return;
        }
        font.beginMegaBatch();
        menu.render(font, renderer, width, height);
        font.endMegaBatch();

        PixelImage preview = menu.showingOverlay() ? null : menu.previewImage();
        if (preview != null) {
            EditorProjectMenu.PreviewRect rect = menu.previewBounds(width);
            if (rect != null) {
                syncPreviewTexture(preview);
                if (previewTextureId != 0) {
                    renderer.drawTexture(previewTextureId, rect.imageX(),
                            LOGICAL_HEIGHT - rect.imageY() - rect.imageHeight(),
                            rect.imageWidth(), rect.imageHeight());
                }
            }
        } else {
            releasePreviewTexture();
        }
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

    /**
     * The part of the window a studio page fills, or null when the menu keeps the game's own picture. A page's
     * grid is the window divided by a whole number, so it has to be drawn over the window itself: squeezed into
     * the game's picture its pixels would lose their square shape and the mouse would miss.
     */
    public static DisplayViewport.Bounds pageArea(EditorProjectMenu menu, int windowWidth, int windowHeight) {
        if (!menu.isOpen() || menu.customPage() == null || menu.customPage().nativeGrid()
                || windowWidth < 320 || windowHeight < 224) return null;
        int scale = pageScale(windowWidth, windowHeight);
        int width = windowWidth / scale * scale, height = windowHeight / scale * scale;
        return new DisplayViewport.Bounds((windowWidth - width) / 2, (windowHeight - height) / 2, width, height);
    }

    /** Whole pixels per grid pixel: the wide layout where it fits, but never the tiny print of 1 when the narrow one fits at 2. */
    private static int pageScale(int width, int height) {
        int wide = Math.min(width / 640, height / 360);
        return wide > 1 ? wide : width >= 2 * 400 && height >= 2 * 300 ? 2 : 1;
    }

    /**
     * Renders custom studio pages (such as Project Hub, New project, Saved versions, and Level
     * check) at window-appropriate integer UI scale (e.g. 640x360 at 1280x720, 640x448 at 640x448,
     * 320x224 at 320x224), while standard {@link EditorProjectMenu} forms keep the native 224 grid.
     */
    public void renderResponsive(
            EditorProjectMenu menu,
            float[] nativeProjection,
            int nativeWidth,
            int framebufferWidth,
            int framebufferHeight) {
        if (!menu.isOpen()) return;
        if (pageArea(menu, framebufferWidth, framebufferHeight) != null) {
            int uiScale = pageScale(framebufferWidth, framebufferHeight);
            int uiW = Math.max(320, framebufferWidth / uiScale);
            int uiH = Math.max(224, framebufferHeight / uiScale);
            OrthoMatrix.ortho2D(responsiveProjection, 0, uiW, 224f - uiH, 224f);
            render(menu, responsiveProjection, uiW, uiH);
            return;
        }
        render(menu, nativeProjection, nativeWidth, 224);
    }

    @Override public void close() {
        releasePreviewTexture();
        if (font != null) { font.cleanup(); font = null; }
        if (renderer != null) { renderer.cleanup(); renderer = null; }
    }
}
