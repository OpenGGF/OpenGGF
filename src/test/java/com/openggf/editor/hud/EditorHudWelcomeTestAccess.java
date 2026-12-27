package com.openggf.editor.hud;

import com.openggf.control.ControllerPromptStyle;
import com.openggf.editor.welcome.EditorGuidedTour;
import com.openggf.editor.welcome.EditorWelcomeOverlayPainter;
import com.openggf.editor.welcome.PlaytestTrail;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;

import static com.openggf.platform.gl.GL.*;

/** Test-only offscreen renderer for the real EditorHudCanvas + Guided Tour + Playtest Trail + Flash + Celebration. */
public final class EditorHudWelcomeTestAccess {
    private EditorHudWelcomeTestAccess() { }

    public static RgbaImage renderTourAndTrail(
            int width, int height,
            EditorGuidedTour tour,
            PlaytestTrail trail,
            boolean controller,
            ControllerPromptStyle style,
            boolean showFlashAndCelebration) throws Exception {
        EditorHudCanvas canvas = new EditorHudCanvas();
        canvas.init();
        try {
            glViewport(0, 0, width, height);
            glClearColor(0.04f, 0.06f, 0.14f, 1f);
            glClear(GL_COLOR_BUFFER_BIT);

            int logicalW = width >= 640 ? 426 : 320;
            int logicalH = 224;
            EditorHudLayout layout = EditorHudLayout.of(width, height, logicalW, logicalH, false);
            boolean rtl = com.openggf.editor.welcome.WelcomeChrome.isRtl();
            canvas.begin(width, height, layout.uiScale());
            try {
                var g = layout.game();
                canvas.rect(0, 0, layout.width(), layout.height(), EditorHudTheme.BACKDROP, 1f);
                canvas.rect(g.x(), g.y(), g.w(), g.h(), 0x1B3E7A, 1f);
                float unit = Math.max(0.5f, g.w() / 320f);
                float groundY = Math.min(g.bottom() - 12f, g.y() + 148f * unit);
                canvas.rect(g.x(), groundY, g.w(), g.bottom() - groundY, 0x3D6E3B, 1f);
                canvas.rect(g.x(), groundY + 6, g.w(), Math.max(0f, g.bottom() - groundY - 6), 0x61432A, 1f);
                canvas.frame(g.x() - 1, g.y() - 1, g.w() + 2, g.h() + 2, 1, EditorHudTheme.LINE, 1f);

                // Top bar with live World crumb + Unsaved chip (mirrored cleanly in RTL).
                var top = layout.topBar();
                canvas.rect(0, 0, top.w(), top.h(), EditorHudTheme.PANEL, 1f);
                canvas.rect(0, top.bottom() - 1, top.w(), 1, EditorHudTheme.LINE, 1f);
                int chipH = Math.max(14, com.openggf.game.MenuChrome.compactLineHeight() + 4);
                float chipY = Math.max(2f, (top.h() - chipH) * 0.5f);
                EditorHudLayout.Rect menuRect = rtl
                        ? new EditorHudLayout.Rect(top.w() - 64, chipY, 58, chipH)
                        : new EditorHudLayout.Rect(6, chipY, 58, chipH);
                EditorHudLayout.Rect unsavedRect = rtl
                        ? new EditorHudLayout.Rect(6, chipY, 62, chipH)
                        : new EditorHudLayout.Rect(top.w() - 68, chipY, 62, chipH);
                canvas.pill(menuRect.x(), menuRect.y(), menuRect.w(), menuRect.h(), EditorHudTheme.ACCENT, 1f);
                canvas.text("WORLD", menuRect.x() + 7, menuRect.y() + 2, EditorHudCanvas.Size.SMALL, 0xFFFFFF, 1f);
                canvas.pill(unsavedRect.x(), unsavedRect.y(), unsavedRect.w(), unsavedRect.h(), EditorHudTheme.PANEL_RAISED, 1f);
                canvas.rect(unsavedRect.x() + 6, unsavedRect.y() + (chipH - 4) * 0.5f, 4, 4, EditorHudTheme.GOLD, 1f);
                canvas.text("UNSAVED", unsavedRect.x() + 14, unsavedRect.y() + 2, EditorHudCanvas.Size.SMALL, EditorHudTheme.TEXT, 1f);

                // Dock with hotbar slots.
                var dock = layout.dock();
                canvas.rect(0, dock.y(), dock.w(), dock.h(), EditorHudTheme.PANEL, 1f);
                canvas.rect(0, dock.y(), dock.w(), 1, EditorHudTheme.LINE, 1f);
                int slotCount = Math.min(8, Math.max(4, (int) ((dock.w() - 16) / 36)));
                float slotSize = Math.min(34f, dock.h() - 16f);
                float totalW = slotCount * slotSize + (slotCount - 1) * 4f;
                float sx = (dock.w() - totalW) / 2f;
                float sy = dock.y() + (dock.h() - slotSize) / 2f;
                EditorHudLayout.Rect hotbarRect = new EditorHudLayout.Rect(sx, sy, totalW, slotSize);
                for (int i = 0; i < slotCount; i++) {
                    float bx = sx + i * (slotSize + 4f);
                    canvas.rect(bx, sy, slotSize, slotSize, EditorHudTheme.TILE, 1f);
                    canvas.frame(bx, sy, slotSize, slotSize, i == 0 ? 2 : 1,
                            i == 0 ? EditorHudTheme.GOLD : EditorHudTheme.LINE, 1f);
                }

                // Prompt bar.
                var prompt = layout.promptBar();
                canvas.rect(0, prompt.y(), prompt.w(), prompt.h(), EditorHudTheme.PANEL_RAISED, 1f);

                EditorWelcomeOverlayPainter.CanvasPort port = new EditorWelcomeOverlayPainter.CanvasPort() {
                    public void rect(float x, float y, float w, float h, int rgb, float alpha) { canvas.rect(x, y, w, h, rgb, alpha); }
                    public void frame(float x, float y, float w, float h, float t, int rgb, float alpha) { canvas.frame(x, y, w, h, t, rgb, alpha); }
                    public void panel(float x, float y, float w, float h, int body, float alpha) { canvas.panel(x, y, w, h, body, alpha); }
                    public void pill(float x, float y, float w, float h, int rgb, float alpha) { canvas.pill(x, y, w, h, rgb, alpha); }
                    public void line(float x1, float y1, float x2, float y2, int rgb, float w) { canvas.line(x1, y1, x2, y2, rgb, w); }
                    public void textSmall(String text, float x, float y, int rgb, float alpha) { canvas.text(text, x, y, EditorHudCanvas.Size.SMALL, rgb, alpha); }
                    public void textBody(String text, float x, float y, int rgb, float alpha) { canvas.text(text, x, y, EditorHudCanvas.Size.BODY, rgb, alpha); }
                    public void clip(EditorHudLayout.Rect rect) { canvas.clip(rect); }
                    public void unclip() { canvas.unclip(); }
                };

                EditorWelcomeOverlayPainter.drawPlaytestTrail(port, g, trail, unit, 0, 0);
                EditorWelcomeOverlayPainter.drawFlashSpot(port, g, 184, 146, 68, unit, 0, 0);
                if (showFlashAndCelebration) {
                    EditorWelcomeOverlayPainter.drawFirstClearCelebration(port, layout, tour, 12);
                } else {
                    var anchors = new EditorWelcomeOverlayPainter.TargetAnchors(
                            g, hotbarRect, menuRect, prompt, unsavedRect, rtl);
                    EditorWelcomeOverlayPainter.drawGuidedTour(port, layout, anchors, tour, controller, style, 12);
                }
            } finally {
                canvas.end();
            }
            return ScreenshotCapture.captureFramebuffer(width, height);
        } finally {
            canvas.close();
        }
    }

    /** Renders the real EditorHudPainter Level settings modal so bottom-line wrapping is visually verified. */
    public static RgbaImage renderLevelSettingsSheet(
            int width, int height,
            com.openggf.editor.LevelEditorController controller) throws Exception {
        EditorHud hud = new EditorHud(controller);
        hud.openSettings();
        return renderLiveEditorHud(width, height, hud, 0, 0);
    }

    /** Renders the live EditorHudPainter over an active real-ROM level + guided tour / celebration. */
    public static RgbaImage renderLiveEditorHud(
            int width, int height,
            EditorHud hud,
            int camX, int camY) throws Exception {
        return renderLiveEditorHud(width, height, hud, null);
    }

    /** Renders the live EditorHudPainter with an optional real-ROM level preview painted into the viewport. */
    public static RgbaImage renderLiveEditorHud(
            int width, int height,
            EditorHud hud,
            com.openggf.platform.image.PixelImage backdropPreview) throws Exception {
        EditorHudCanvas canvas = new EditorHudCanvas();
        EditorHudPainter painter = new EditorHudPainter();
        canvas.init();
        int backdropTex = 0;
        try {
            if (backdropPreview != null) {
                backdropTex = uploadPixelImageTexture(backdropPreview);
            }
            glViewport(0, 0, width, height);
            glClearColor(0.06f, 0.10f, 0.22f, 1f);
            glClear(GL_COLOR_BUFFER_BIT);
            int logicalW = width >= 640 ? 426 : 320;
            EditorHudLayout layout = EditorHudLayout.of(width, height, logicalW, 224, false);
            canvas.begin(width, height, layout.uiScale());
            try {
                if (backdropTex != 0) {
                    var g = layout.game();
                    canvas.image(backdropTex, g.x(), g.y(), g.w(), g.h(), 0f, 0f, 1f, 1f, 1f);
                }
                painter.draw(canvas, layout, hud);
            } finally {
                canvas.end();
            }
            return ScreenshotCapture.captureFramebuffer(width, height);
        } finally {
            if (backdropTex != 0) glDeleteTextures(backdropTex);
            painter.close();
            canvas.close();
        }
    }

    private static int uploadPixelImageTexture(com.openggf.platform.image.PixelImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        java.nio.ByteBuffer rgba = java.nio.ByteBuffer.allocateDirect(w * h * 4);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                rgba.put((byte) ((argb >>> 16) & 0xFF));
                rgba.put((byte) ((argb >>> 8) & 0xFF));
                rgba.put((byte) (argb & 0xFF));
                rgba.put((byte) ((argb >>> 24) & 0xFF));
            }
        }
        rgba.flip();
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
        glBindTexture(GL_TEXTURE_2D, 0);
        return tex;
    }
}
