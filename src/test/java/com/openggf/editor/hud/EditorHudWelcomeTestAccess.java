package com.openggf.editor.hud;

import com.openggf.control.ControllerPromptStyle;
import com.openggf.editor.welcome.EditorGuidedTour;
import com.openggf.editor.welcome.EditorWelcomeOverlayPainter;
import com.openggf.editor.welcome.PlaytestTrail;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;

import static com.openggf.platform.gl.GL.*;

/** Test-only offscreen renderer for the real EditorHudCanvas + Guided Tour + Playtest Trail. */
public final class EditorHudWelcomeTestAccess {
    private EditorHudWelcomeTestAccess() { }

    public static RgbaImage renderTourAndTrail(
            int width, int height,
            EditorGuidedTour tour,
            PlaytestTrail trail,
            boolean controller,
            ControllerPromptStyle style) throws Exception {
        EditorHudCanvas canvas = new EditorHudCanvas();
        canvas.init();
        try {
            glViewport(0, 0, width, height);
            glClearColor(0.04f, 0.06f, 0.14f, 1f);
            glClear(GL_COLOR_BUFFER_BIT);

            int logicalW = width >= 640 ? 426 : 320;
            int logicalH = 224;
            EditorHudLayout layout = EditorHudLayout.of(width, height, logicalW, logicalH, false);
            canvas.begin(width, height, layout.uiScale());
            try {
                // Draw clean editor chrome backdrop + top bar + dock + prompt bar so tour pointers land on real chrome.
                var g = layout.game();
                canvas.rect(0, 0, layout.width(), layout.height(), EditorHudTheme.BACKDROP, 1f);
                canvas.rect(g.x(), g.y(), g.w(), g.h(), 0x1B3E7A, 1f);
                // Sample ground band right below the playtest trail's ground y=146 so jump arcs rise into the sky.
                float unit = Math.max(0.5f, g.w() / 320f);
                float groundY = Math.min(g.bottom() - 12f, g.y() + 148f * unit);
                canvas.rect(g.x(), groundY, g.w(), g.bottom() - groundY, 0x3D6E3B, 1f);
                canvas.rect(g.x(), groundY + 6, g.w(), Math.max(0f, g.bottom() - groundY - 6), 0x61432A, 1f);
                canvas.frame(g.x() - 1, g.y() - 1, g.w() + 2, g.h() + 2, 1, EditorHudTheme.LINE, 1f);

                // Top bar with World crumb + Unsaved chip.
                var top = layout.topBar();
                canvas.rect(0, 0, top.w(), top.h(), EditorHudTheme.PANEL, 1f);
                canvas.rect(0, top.bottom() - 1, top.w(), 1, EditorHudTheme.LINE, 1f);
                canvas.pill(6, 4, 58, 14, EditorHudTheme.ACCENT, 1f);
                canvas.text("WORLD", 13, 6, EditorHudCanvas.Size.BODY, 0xFFFFFF, 1f);
                canvas.pill(top.w() - 68, 4, 62, 14, EditorHudTheme.PANEL_RAISED, 1f);
                canvas.rect(top.w() - 62, 9, 4, 4, EditorHudTheme.GOLD, 1f);
                canvas.text("UNSAVED", top.w() - 54, 6, EditorHudCanvas.Size.SMALL, EditorHudTheme.TEXT, 1f);

                // Dock with hotbar slots.
                var dock = layout.dock();
                canvas.rect(0, dock.y(), dock.w(), dock.h(), EditorHudTheme.PANEL, 1f);
                canvas.rect(0, dock.y(), dock.w(), 1, EditorHudTheme.LINE, 1f);
                int slotCount = Math.min(8, Math.max(4, (int) ((dock.w() - 16) / 36)));
                float slotSize = Math.min(34f, dock.h() - 16f);
                float totalW = slotCount * slotSize + (slotCount - 1) * 4f;
                float sx = (dock.w() - totalW) / 2f;
                float sy = dock.y() + (dock.h() - slotSize) / 2f;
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
                EditorWelcomeOverlayPainter.drawGuidedTour(port, layout, tour, controller, style, 12);
            } finally {
                canvas.end();
            }
            return ScreenshotCapture.captureFramebuffer(width, height);
        } finally {
            canvas.close();
        }
    }
}
