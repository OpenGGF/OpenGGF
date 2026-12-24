package com.openggf.editor.welcome;

import com.openggf.control.ControllerPromptStyle;
import com.openggf.editor.hud.EditorHudLayout;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextFace;
import com.openggf.i18n.UiMessages;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Draws the welcome lane's in-editor overlays through a narrow drawing port:
 * <ul>
 *   <li>The last playtest trail (ground path, jump arcs, jump/hurt/death/goal markers) inside the
 *       level canvas viewport.</li>
 *   <li>The non-blocking Guided Tour card with a pointer pointing toward the real control and
 *       clickable Skip / Pause buttons.</li>
 * </ul>
 * Lives in {@code com.openggf.editor.welcome} so HUD glue stays tiny and overlays can be visually
 * rendered and verified cleanly at 1280x720 and 320x224 in any catalogue language.
 */
public final class EditorWelcomeOverlayPainter {
    public interface CanvasPort {
        void rect(float x, float y, float w, float h, int rgb, float alpha);
        void frame(float x, float y, float w, float h, float thickness, int rgb, float alpha);
        void panel(float x, float y, float w, float h, int body, float alpha);
        void pill(float x, float y, float w, float h, int rgb, float alpha);
        void line(float x1, float y1, float x2, float y2, int rgb, float width);
        void textSmall(String text, float x, float y, int rgb, float alpha);
        void textBody(String text, float x, float y, int rgb, float alpha);
        void clip(EditorHudLayout.Rect rect);
        void unclip();
    }

    public record TourButtons(EditorHudLayout.Rect skip, EditorHudLayout.Rect hide) {
        public static final TourButtons NONE = new TourButtons(null, null);
    }

    private static final int PANEL_BG = 0x111A33;
    private static final int PANEL_RAISED = 0x1A2647;
    private static final int LINE = 0x2E3F70;
    private static final int TEXT = 0xEEF2FF;
    private static final int TEXT_DIM = 0x93A1CC;
    private static final int ACCENT = 0x4C9AFF;
    private static final int GOLD = 0xFFC845;
    private static final int GOOD = 0x5BD68A;
    private static final int HURT = 0xFF9F43;
    private static final int DEATH = 0xFF5555;
    private static final int CYAN = 0x4CD4FF;

    private EditorWelcomeOverlayPainter() { }

    /** Draws the recorded playtest trail clipped to the editor's level viewport. */
    public static void drawPlaytestTrail(
            CanvasPort c,
            EditorHudLayout.Rect gameRect,
            PlaytestTrail trail,
            float unit,
            int cameraX,
            int cameraY) {
        if (trail == null || !trail.isVisible() || trail.isEmpty() || gameRect == null || unit <= 0f) return;
        List<PlaytestTrail.Sample> samples = trail.samples();
        c.clip(gameRect);
        try {
            float prevX = 0, prevY = 0;
            boolean hasPrev = false;
            float strokeW = Math.max(1.5f, Math.min(3f, unit));
            for (PlaytestTrail.Sample s : samples) {
                float sx = gameRect.x() + (s.worldX() - cameraX) * unit;
                float sy = gameRect.y() + (s.worldY() - cameraY) * unit;
                if (hasPrev) {
                    // Skip huge teleports (e.g. death restart or warp) instead of streaking across the map.
                    if (Math.hypot(sx - prevX, sy - prevY) <= 128f * unit) {
                        int color = s.airborne() ? GOLD : CYAN;
                        c.line(prevX, prevY, sx, sy, color, strokeW);
                    }
                }
                prevX = sx;
                prevY = sy;
                hasPrev = true;
            }
            // Draw crisp event markers on top of the path so jumps, hurts, deaths and goals stand out.
            float r = Math.max(3f, Math.min(6f, 3.5f * unit));
            for (PlaytestTrail.Sample s : samples) {
                if (s.event() == PlaytestTrail.Event.NONE) continue;
                float sx = gameRect.x() + (s.worldX() - cameraX) * unit;
                float sy = gameRect.y() + (s.worldY() - cameraY) * unit;
                if (sx < gameRect.x() - 12 || sy < gameRect.y() - 12
                        || sx > gameRect.right() + 12 || sy > gameRect.bottom() + 12) continue;
                switch (s.event()) {
                    case JUMP -> {
                        c.line(sx - r, sy + 1, sx, sy - r, GOLD, 1.8f);
                        c.line(sx, sy - r, sx + r, sy + 1, GOLD, 1.8f);
                    }
                    case HURT -> {
                        c.rect(sx - r, sy - r, r * 2, r * 2, HURT, 0.95f);
                        c.frame(sx - r - 1, sy - r - 1, r * 2 + 2, r * 2 + 2, 1, 0x000000, 0.85f);
                    }
                    case DEATH -> {
                        c.line(sx - r, sy - r, sx + r, sy + r, DEATH, 2.2f);
                        c.line(sx - r, sy + r, sx + r, sy - r, DEATH, 2.2f);
                    }
                    case GOAL -> {
                        c.rect(sx - r, sy - r, r * 2, r * 2, GOOD, 0.95f);
                        c.frame(sx - r - 1, sy - r - 1, r * 2 + 2, r * 2 + 2, 1, GOLD, 1f);
                    }
                    case NONE -> { }
                }
            }
        } finally {
            c.unclip();
        }
    }

    /**
     * Draws the non-blocking Guided Tour card and a pointer toward the target control. Returns the
     * clickable button rectangles for Skip and Pause tour.
     */
    public static TourButtons drawGuidedTour(
            CanvasPort c,
            EditorHudLayout layout,
            EditorGuidedTour tour,
            boolean controller,
            ControllerPromptStyle style,
            long tick) {
        Objects.requireNonNull(c, "c");
        Objects.requireNonNull(layout, "layout");
        if (tour == null || !tour.isActive()) return TourButtons.NONE;
        EditorGuidedTour.Step step = tour.currentStep();
        if (step == null) return TourButtons.NONE;

        String badge = UiMessages.text("editor.welcome.tour.badge",
                Map.of("step", Integer.toString(step.number()), "total", Integer.toString(tour.totalSteps())));
        String title = step.title();
        String instruction = tour.instruction(step, controller, style);
        String skipLabel = UiMessages.text("editor.welcome.tour.skip");
        String hideLabel = UiMessages.text("editor.welcome.tour.hide");

        float maxCardW = Math.min(258f, Math.max(188f, layout.width() - 16f));
        float pad = 8f;
        float textW = maxCardW - pad * 2;
        int smallLineH = Math.max(9, HostText.shared().lineMetrics(TextFace.COMPACT, HostTextContext.current()).lineHeight());
        List<String> wrappedTitle = HostText.shared().wrap(title, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());
        List<String> wrappedBody = HostText.shared().wrap(instruction, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());

        int badgeW = MenuPixelFont.textWidth(badge, 0.5f) + 10;
        int skipW = MenuPixelFont.textWidth(skipLabel, 0.5f) + 12;
        int hideW = MenuPixelFont.textWidth(hideLabel, 0.5f) + 12;
        float headerNeed = badgeW + skipW + hideW + 18;
        float cardW = Math.min(layout.width() - 12f, Math.max(maxCardW, headerNeed));
        textW = cardW - pad * 2;
        wrappedTitle = HostText.shared().wrap(title, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());
        wrappedBody = HostText.shared().wrap(instruction, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());

        float rowPitch = smallLineH + 2;
        int titleLines = Math.min(2, Math.max(1, wrappedTitle.size()));
        int bodyLines = Math.min(3, Math.max(1, wrappedBody.size()));
        float cardH = 22f + titleLines * rowPitch + bodyLines * rowPitch + 10f;

        // Place the card cleanly in a corner lane based on the control it points to, never covering centre play.
        float cardX;
        float cardY;
        switch (step.target()) {
            case UNSAVED_CHIP, MENU_BUTTON -> {
                cardX = Math.max(6f, layout.width() - cardW - 10f);
                cardY = layout.topBar().bottom() + 12f;
            }
            case HOTBAR, PROMPT_BAR -> {
                cardX = 10f;
                cardY = Math.max(layout.topBar().bottom() + 6f, layout.dock().y() - cardH - 12f);
            }
            case CANVAS -> {
                cardX = 10f;
                cardY = layout.topBar().bottom() + 8f;
            }
            default -> {
                cardX = 10f;
                cardY = layout.topBar().bottom() + 8f;
            }
        }

        // Draw subtle gold pointer line from the card edge toward the real control!
        drawTargetPointer(c, layout, step.target(), cardX, cardY, cardW, cardH, tick);

        // Card body & breathing gold accent border.
        float pulse = 0.72f + 0.28f * (float) Math.sin(tick * 0.1);
        c.panel(cardX, cardY, cardW, cardH, PANEL_BG, 0.96f);
        c.frame(cardX, cardY, cardW, cardH, 1, GOLD, pulse);
        c.rect(cardX, cardY, 3, cardH, GOLD, 1f);

        // Top row: TOUR X/8 badge on left, Skip & Pause buttons on right.
        float topY = cardY + 5f;
        c.pill(cardX + pad, topY, badgeW, 12, GOLD, 1f);
        c.textSmall(badge, cardX + pad + 5, topY + 2, 0x1A1300, 1f);

        float hideX = cardX + cardW - pad - hideW;
        float skipX = hideX - 4 - skipW;
        EditorHudLayout.Rect skipRect = new EditorHudLayout.Rect(skipX, topY, skipW, 12);
        EditorHudLayout.Rect hideRect = new EditorHudLayout.Rect(hideX, topY, hideW, 12);
        c.pill(skipRect.x(), skipRect.y(), skipRect.w(), skipRect.h(), PANEL_RAISED, 1f);
        c.frame(skipRect.x(), skipRect.y(), skipRect.w(), skipRect.h(), 1, LINE, 1f);
        c.textSmall(skipLabel, skipRect.x() + 6, skipRect.y() + 2, TEXT, 1f);

        c.pill(hideRect.x(), hideRect.y(), hideRect.w(), hideRect.h(), PANEL_RAISED, 1f);
        c.frame(hideRect.x(), hideRect.y(), hideRect.w(), hideRect.h(), 1, LINE, 1f);
        c.textSmall(hideLabel, hideRect.x() + 6, hideRect.y() + 2, TEXT_DIM, 1f);

        // Step title (white) + wrapped device-aware instruction (soft light blue).
        float ty = cardY + 22f;
        for (int i = 0; i < titleLines; i++) {
            c.textSmall(wrappedTitle.get(i), cardX + pad, ty, 0xFFFFFF, 1f);
            ty += rowPitch;
        }
        ty += 1f;
        for (int i = 0; i < bodyLines; i++) {
            c.textSmall(wrappedBody.get(i), cardX + pad, ty, TEXT_DIM, 1f);
            ty += rowPitch;
        }
        return new TourButtons(skipRect, hideRect);
    }

    private static void drawTargetPointer(
            CanvasPort c, EditorHudLayout layout, EditorGuidedTour.Target target,
            float cardX, float cardY, float cardW, float cardH, long tick) {
        float bob = (float) Math.sin(tick * 0.14) * 2.5f;
        switch (target) {
            case UNSAVED_CHIP -> {
                float tx = Math.clamp(layout.width() - 36f, cardX + 12f, cardX + cardW - 12f);
                float ty = cardY - 9f - Math.max(0f, bob) * 0.5f;
                drawArrowUp(c, tx, ty);
            }
            case HOTBAR -> {
                float tx = Math.min(cardX + cardW - 24f, layout.width() / 2f);
                float ty = cardY + cardH + 9f + Math.max(0f, bob) * 0.5f;
                drawArrowDown(c, tx, ty);
            }
            case PROMPT_BAR -> {
                float tx = Math.min(cardX + 42f, layout.width() / 2f);
                float ty = cardY + cardH + 9f + Math.max(0f, bob) * 0.5f;
                drawArrowDown(c, tx, ty);
            }
            case MENU_BUTTON -> {
                float tx = Math.clamp(layout.width() - 48f, cardX + 12f, cardX + cardW - 12f);
                float ty = cardY - 9f - Math.max(0f, bob) * 0.5f;
                drawArrowUp(c, tx, ty);
            }
            case CANVAS -> {
                float sx = cardX + cardW + 3f + Math.max(0f, bob);
                float sy = cardY + cardH / 2f;
                if (sx + 10f < layout.width()) {
                    c.line(sx, sy, sx + 8f, sy, GOLD, 2f);
                    c.line(sx + 4f, sy - 4f, sx + 9f, sy, GOLD, 2f);
                    c.line(sx + 4f, sy + 4f, sx + 9f, sy, GOLD, 2f);
                }
            }
        }
    }

    private static void drawArrowUp(CanvasPort c, float x, float tipY) {
        c.line(x, tipY, x, tipY + 7f, GOLD, 2f);
        c.line(x - 4f, tipY + 4f, x, tipY, GOLD, 2f);
        c.line(x + 4f, tipY + 4f, x, tipY, GOLD, 2f);
    }

    private static void drawArrowDown(CanvasPort c, float x, float tipY) {
        c.line(x, tipY - 7f, x, tipY, GOLD, 2f);
        c.line(x - 4f, tipY - 4f, x, tipY, GOLD, 2f);
        c.line(x + 4f, tipY - 4f, x, tipY, GOLD, 2f);
    }
}
