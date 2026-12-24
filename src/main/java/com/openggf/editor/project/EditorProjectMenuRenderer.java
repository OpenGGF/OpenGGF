package com.openggf.editor.project;

import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.TexturedQuadRenderer;

import java.io.IOException;

/** Render-thread-owned resources for the project modal on both title and editor screens. */
public final class EditorProjectMenuRenderer implements AutoCloseable {
    private MenuPixelFont font;
    private TexturedQuadRenderer renderer;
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
        font.beginMegaBatch();
        menu.render(font, renderer, width, height);
        font.endMegaBatch();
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
        if (menu.customPage() != null && framebufferWidth >= 320 && framebufferHeight >= 224) {
            int uiScale = Math.max(1, Math.min(framebufferWidth / 640, framebufferHeight / 360));
            int uiW = Math.max(320, framebufferWidth / uiScale);
            int uiH = Math.max(224, framebufferHeight / uiScale);
            OrthoMatrix.ortho2D(responsiveProjection, 0, uiW, 224f - uiH, 224f);
            render(menu, responsiveProjection, uiW, uiH);
            return;
        }
        render(menu, nativeProjection, nativeWidth, 224);
    }

    @Override public void close() {
        if (font != null) { font.cleanup(); font = null; }
        if (renderer != null) { renderer.cleanup(); renderer = null; }
    }
}
