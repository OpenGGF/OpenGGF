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
 *   <li>A pulsing flash beacon when Level Check's "Take me there" jumps to a world spot.</li>
 *   <li>The non-blocking Guided Tour card anchored to the real laid-out control rectangles across
 *       all window sizes and right-to-left layouts, with clickable Back / Skip / Pause buttons.</li>
 *   <li>A warm, non-blocking celebration banner on the creator's first template clear.</li>
 * </ul>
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

    /** Real laid-out control bounds so tour arrows always point at the live control in any layout or RTL. */
    public record TargetAnchors(
            EditorHudLayout.Rect canvas,
            EditorHudLayout.Rect hotbar,
            EditorHudLayout.Rect menuControl,
            EditorHudLayout.Rect promptBar,
            EditorHudLayout.Rect unsavedChip,
            boolean rightToLeft
    ) {
        public static TargetAnchors fromLayout(EditorHudLayout layout) {
            boolean rtl = WelcomeChrome.isRtl();
            var top = layout.topBar();
            EditorHudLayout.Rect unsaved = new EditorHudLayout.Rect(
                    rtl ? 6 : top.w() - 68, 4, 62, 14);
            EditorHudLayout.Rect menuCtrl = new EditorHudLayout.Rect(
                    rtl ? top.w() - 64 : 6, 4, 58, 14);
            return new TargetAnchors(layout.game(), layout.dock(), menuCtrl, layout.promptBar(), unsaved, rtl);
        }
    }

    public record TourButtons(
            EditorHudLayout.Rect card,
            EditorHudLayout.Rect back,
            EditorHudLayout.Rect skip,
            EditorHudLayout.Rect hide) {
        public static final TourButtons NONE = new TourButtons(null, null, null, null);
    }

    private static final int PANEL_BG = 0x111A33;
    private static final int PANEL_RAISED = 0x1A2647;
    private static final int LINE = 0x2E3F70;
    private static final int TEXT = 0xEEF2FF;
    private static final int TEXT_DIM = 0x93A1CC;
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
                    if (Math.hypot(sx - prevX, sy - prevY) <= 128f * unit) {
                        int color = s.airborne() ? GOLD : CYAN;
                        c.line(prevX, prevY, sx, sy, color, strokeW);
                    }
                }
                prevX = sx;
                prevY = sy;
                hasPrev = true;
            }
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

    /** Draws a pulsing beacon over the spot jumped to by Level Check's "Take me there". */
    public static void drawFlashSpot(
            CanvasPort c,
            EditorHudLayout.Rect gameRect,
            int worldX,
            int worldY,
            int framesLeft,
            float unit,
            int cameraX,
            int cameraY) {
        if (framesLeft <= 0 || gameRect == null || unit <= 0f) return;
        float sx = gameRect.x() + (worldX - cameraX) * unit;
        float sy = gameRect.y() + (worldY - cameraY) * unit;
        c.clip(gameRect);
        try {
            float fade = Math.min(1f, framesLeft / 24f);
            float pulse = (framesLeft % 16) / 16f;
            float rOuter = (10f + (1f - pulse) * 18f) * Math.max(0.75f, Math.min(1.5f, unit));
            float rInner = 8f * Math.max(0.75f, Math.min(1.4f, unit));
            c.frame(sx - rOuter, sy - rOuter, rOuter * 2, rOuter * 2, 2f, GOLD, fade * 0.85f);
            c.frame(sx - rInner, sy - rInner, rInner * 2, rInner * 2, 2f, 0xFFFFFF, fade);
            c.line(sx - rInner - 5, sy, sx - rInner + 2, sy, GOLD, 2f);
            c.line(sx + rInner - 2, sy, sx + rInner + 5, sy, GOLD, 2f);
            c.line(sx, sy - rInner - 5, sx, sy - rInner + 2, GOLD, 2f);
            c.line(sx, sy + rInner - 2, sx, sy + rInner + 5, GOLD, 2f);
        } finally {
            c.unclip();
        }
    }

    /** Convenience overload computing default anchors from {@code layout}. */
    public static TourButtons drawGuidedTour(
            CanvasPort c,
            EditorHudLayout layout,
            EditorGuidedTour tour,
            boolean controller,
            ControllerPromptStyle style,
            long tick) {
        return drawGuidedTour(c, layout, TargetAnchors.fromLayout(layout), tour, controller, style, tick);
    }

    /**
     * Draws the non-blocking Guided Tour card anchored to the real target control rectangle across
     * all window sizes and RTL layouts. Returns clickable rects for Back, Skip, and Pause.
     */
    public static TourButtons drawGuidedTour(
            CanvasPort c,
            EditorHudLayout layout,
            TargetAnchors anchors,
            EditorGuidedTour tour,
            boolean controller,
            ControllerPromptStyle style,
            long tick) {
        Objects.requireNonNull(c, "c");
        Objects.requireNonNull(layout, "layout");
        Objects.requireNonNull(anchors, "anchors");
        if (tour == null || !tour.isActive() || tour.isCelebrationVisible()) return TourButtons.NONE;
        EditorGuidedTour.Step step = tour.currentStep();
        if (step == null) return TourButtons.NONE;

        boolean rtl = anchors.rightToLeft();
        String badge = UiMessages.text("editor.welcome.tour.badge",
                Map.of("step", Integer.toString(step.number()), "total", Integer.toString(tour.totalSteps())));
        String title = step.title();
        String instruction = tour.instruction(step, controller, style);
        String backLabel = UiMessages.text("editor.welcome.tour.back");
        String skipLabel = UiMessages.text("editor.welcome.tour.skip");
        String hideLabel = UiMessages.text("editor.welcome.tour.hide");
        boolean showBack = tour.canGoBack();

        float pad = 8f;
        var compactMetrics = HostText.shared().lineMetrics(TextFace.COMPACT, HostTextContext.current());
        int smallLineH = Math.max(9, compactMetrics.lineHeight());
        float pillH = Math.max(13f, smallLineH + 3f);
        int badgeW = MenuPixelFont.textWidth(badge, 0.5f) + 10;
        int backW = showBack ? MenuPixelFont.textWidth(backLabel, 0.5f) + 10 : 0;
        int skipW = MenuPixelFont.textWidth(skipLabel, 0.5f) + 10;
        int hideW = MenuPixelFont.textWidth(hideLabel, 0.5f) + 10;
        float headerNeed = badgeW + backW + skipW + hideW + (showBack ? 24f : 18f);
        float preferredW = Math.min(308f, Math.max(204f, layout.width() - 12f));
        float cardW = Math.min(layout.width() - 12f, Math.max(preferredW, headerNeed));
        float textW = Math.max(60f, cardW - pad * 2);

        List<String> wrappedTitle = HostText.shared().wrap(title, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());
        List<String> wrappedBody = HostText.shared().wrap(instruction, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());
        float rowPitch = smallLineH + 2;
        float safeTop = layout.topBar().bottom() + 10f;
        float safeBottom = Math.min(layout.dock().y(), layout.helpLine().y());
        float availCardH = Math.max(48f, safeBottom - safeTop - 12f);
        int titleLines = Math.max(1, wrappedTitle.size());
        int bodyLines = Math.max(1, wrappedBody.size());
        float cardH = 10f + pillH + titleLines * rowPitch + bodyLines * rowPitch + 10f;
        if (cardH > availCardH) {
            // Tighten line spacing slightly on compact 320x224 tall scripts before ever dropping a line.
            rowPitch = Math.max(smallLineH, (availCardH - 18f - pillH) / Math.max(1, titleLines + bodyLines));
            cardH = 8f + pillH + titleLines * rowPitch + bodyLines * rowPitch + 8f;
        }

        EditorHudLayout.Rect targetRect = targetRectFor(step.target(), anchors, layout);
        float targetCx = targetRect.x() + targetRect.w() * 0.5f;
        float minY = layout.topBar().bottom() + 10f;
        // Stay strictly above BOTH the dock AND the help/hint line (plus room for the downward arrow).
        float maxY = Math.max(minY, safeBottom - cardH - 11f);

        float cardX;
        float cardY;
        switch (step.target()) {
            case UNSAVED_CHIP, MENU_BUTTON -> {
                cardX = Math.clamp(targetCx - cardW * 0.5f, 6f, Math.max(6f, layout.width() - cardW - 6f));
                cardY = minY;
            }
            case HOTBAR, PROMPT_BAR -> {
                cardX = Math.clamp(targetCx - cardW * 0.5f, 6f, Math.max(6f, layout.width() - cardW - 6f));
                cardY = maxY;
            }
            case CANVAS -> {
                cardX = rtl ? Math.max(6f, layout.width() - cardW - 10f) : 10f;
                cardY = Math.min(maxY, layout.topBar().bottom() + 8f);
            }
            default -> {
                cardX = 10f;
                cardY = Math.min(maxY, layout.topBar().bottom() + 8f);
            }
        }

        // Draw dynamic gold pointer anchored directly between the card edge and the live target control!
        drawTargetPointer(c, layout, step.target(), targetRect, cardX, cardY, cardW, cardH, rtl, tick);

        // Card body & breathing gold border.
        float pulse = 0.72f + 0.28f * (float) Math.sin(tick * 0.1);
        c.panel(cardX, cardY, cardW, cardH, PANEL_BG, 0.96f);
        c.frame(cardX, cardY, cardW, cardH, 1, GOLD, pulse);
        c.rect(rtl ? cardX + cardW - 3 : cardX, cardY, 3, cardH, GOLD, 1f);

        // Header row: TOUR X/8 badge + clickable Back / Skip / Pause buttons (mirrored neatly in RTL).
        float topY = cardY + 5f;
        float pillTextY = topY + (pillH - smallLineH) * 0.5f;
        EditorHudLayout.Rect backRect = null;
        EditorHudLayout.Rect skipRect;
        EditorHudLayout.Rect hideRect;
        if (rtl) {
            c.pill(cardX + cardW - pad - badgeW, topY, badgeW, pillH, GOLD, 1f);
            c.textSmall(badge, cardX + cardW - pad - badgeW + 5, pillTextY, 0x1A1300, 1f);
            float bx = cardX + pad;
            hideRect = new EditorHudLayout.Rect(bx, topY, hideW, pillH);
            bx += hideW + 3;
            skipRect = new EditorHudLayout.Rect(bx, topY, skipW, pillH);
            if (showBack) {
                bx += skipW + 3;
                backRect = new EditorHudLayout.Rect(bx, topY, backW, pillH);
            }
        } else {
            c.pill(cardX + pad, topY, badgeW, pillH, GOLD, 1f);
            c.textSmall(badge, cardX + pad + 5, pillTextY, 0x1A1300, 1f);
            float rx = cardX + cardW - pad;
            rx -= hideW;
            hideRect = new EditorHudLayout.Rect(rx, topY, hideW, pillH);
            rx -= (3 + skipW);
            skipRect = new EditorHudLayout.Rect(rx, topY, skipW, pillH);
            if (showBack) {
                rx -= (3 + backW);
                backRect = new EditorHudLayout.Rect(rx, topY, backW, pillH);
            }
        }

        if (backRect != null) drawTourButton(c, backRect, backLabel, TEXT_DIM, pillTextY);
        drawTourButton(c, skipRect, skipLabel, TEXT, pillTextY);
        drawTourButton(c, hideRect, hideLabel, TEXT_DIM, pillTextY);

        float ty = topY + pillH + 5f;
        for (int i = 0; i < titleLines; i++) {
            String line = wrappedTitle.get(i);
            float lx = rtl ? cardX + cardW - pad - MenuPixelFont.textWidth(line, 0.5f) : cardX + pad;
            c.textSmall(line, lx, ty, 0xFFFFFF, 1f);
            ty += rowPitch;
        }
        ty += 1f;
        for (int i = 0; i < bodyLines; i++) {
            String line = wrappedBody.get(i);
            float lx = rtl ? cardX + cardW - pad - MenuPixelFont.textWidth(line, 0.5f) : cardX + pad;
            c.textSmall(line, lx, ty, TEXT_DIM, 1f);
            ty += rowPitch;
        }
        return new TourButtons(new EditorHudLayout.Rect(cardX, cardY, cardW, cardH), backRect, skipRect, hideRect);
    }

    /**
     * Draws the warm non-blocking first-clear celebration banner when beating a template for the
     * first time. Returns the banner bounds (or {@code null} when hidden) so clicks on the banner
     * dismiss it cleanly without painting behind it.
     */
    public static EditorHudLayout.Rect drawFirstClearCelebration(
            CanvasPort c,
            EditorHudLayout layout,
            EditorGuidedTour tour,
            long tick) {
        if (tour == null || !tour.isCelebrationVisible()) return null;
        boolean rtl = WelcomeChrome.isRtl();
        String badge = UiMessages.text("editor.welcome.celebration.badge");
        String title = UiMessages.text("editor.welcome.celebration.title");
        String body = UiMessages.text("editor.welcome.celebration.body");

        float cardW = Math.min(layout.width() - 16f, 304f);
        float pad = 8f;
        float textW = Math.max(60f, cardW - pad * 2);
        var metrics = HostText.shared().lineMetrics(TextFace.COMPACT, HostTextContext.current());
        int lineH = Math.max(9, metrics.lineHeight());
        float pillH = Math.max(13f, lineH + 3f);
        List<String> wrappedTitle = HostText.shared().wrap(title, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());
        List<String> wrappedBody = HostText.shared().wrap(body, (int) Math.floor(textW), TextFace.COMPACT, HostTextContext.current());
        int titleLines = Math.max(1, wrappedTitle.size());
        int bodyLines = Math.max(1, wrappedBody.size());
        float rowPitch = lineH + 2f;
        float safeBottom = Math.min(layout.dock().y(), layout.helpLine().y());
        float cardH = 14f + pillH + titleLines * rowPitch + bodyLines * rowPitch + 6f;
        float maxAvailH = Math.max(48f, safeBottom - layout.topBar().bottom() - 14f);
        if (cardH > maxAvailH) {
            rowPitch = Math.max(lineH, (maxAvailH - 18f - pillH) / Math.max(1, titleLines + bodyLines));
            cardH = 10f + pillH + titleLines * rowPitch + bodyLines * rowPitch + 6f;
        }
        float cardX = (layout.width() - cardW) * 0.5f;
        float cardY = layout.topBar().bottom() + 8f;

        float fade = Math.min(1f, tour.celebrationFramesRemaining() / 30f);
        c.panel(cardX, cardY, cardW, cardH, 0x102820, 0.96f * fade);
        c.frame(cardX, cardY, cardW, cardH, 2f, GOLD, fade);

        // Sparkle accents on top corners.
        float sparkle = (tick % 20) < 10 ? 1f : 0.45f;
        drawStar(c, cardX + 8, cardY + 8, GOLD, sparkle * fade);
        drawStar(c, cardX + cardW - 8, cardY + 8, GOOD, (1.45f - sparkle) * fade);

        int badgeW = MenuPixelFont.textWidth(badge, 0.5f) + 12;
        float badgeY = cardY + 5f;
        c.pill(cardX + (cardW - badgeW) * 0.5f, badgeY, badgeW, pillH, GOLD, fade);
        c.textSmall(badge, cardX + (cardW - badgeW) * 0.5f + 6,
                badgeY + (pillH - lineH) * 0.5f, 0x1A1300, fade);

        float ty = badgeY + pillH + 4f;
        for (int i = 0; i < titleLines; i++) {
            String line = wrappedTitle.get(i);
            int lw = MenuPixelFont.textWidth(line, 0.5f);
            float lx = rtl ? cardX + cardW - pad - lw : cardX + (cardW - lw) * 0.5f;
            c.textSmall(line, lx, ty, 0xFFFFFF, fade);
            ty += rowPitch;
        }
        ty += 1f;
        for (int i = 0; i < bodyLines; i++) {
            String line = wrappedBody.get(i);
            int lw = MenuPixelFont.textWidth(line, 0.5f);
            float lx = rtl ? cardX + cardW - pad - lw : cardX + (cardW - lw) * 0.5f;
            c.textSmall(line, lx, ty, GOOD, fade);
            ty += rowPitch;
        }
        return new EditorHudLayout.Rect(cardX, cardY, cardW, cardH);
    }

    private static void drawTourButton(CanvasPort c, EditorHudLayout.Rect rect, String label, int textColor, float textY) {
        c.pill(rect.x(), rect.y(), rect.w(), rect.h(), PANEL_RAISED, 1f);
        c.frame(rect.x(), rect.y(), rect.w(), rect.h(), 1, LINE, 1f);
        c.textSmall(label, rect.x() + 5, textY, textColor, 1f);
    }

    private static void drawStar(CanvasPort c, float cx, float cy, int color, float alpha) {
        c.rect(cx - 2, cy, 5, 1, color, alpha);
        c.rect(cx, cy - 2, 1, 5, color, alpha);
    }

    private static EditorHudLayout.Rect targetRectFor(
            EditorGuidedTour.Target target, TargetAnchors anchors, EditorHudLayout layout) {
        return switch (target) {
            case UNSAVED_CHIP -> anchors.unsavedChip() != null ? anchors.unsavedChip() : layout.topBar();
            case MENU_BUTTON -> anchors.menuControl() != null ? anchors.menuControl() : layout.topBar();
            case HOTBAR -> anchors.hotbar() != null ? anchors.hotbar() : layout.dock();
            case PROMPT_BAR -> anchors.promptBar() != null ? anchors.promptBar() : layout.promptBar();
            case CANVAS -> anchors.canvas() != null ? anchors.canvas() : layout.game();
        };
    }

    private static void drawTargetPointer(
            CanvasPort c,
            EditorHudLayout layout,
            EditorGuidedTour.Target target,
            EditorHudLayout.Rect targetRect,
            float cardX,
            float cardY,
            float cardW,
            float cardH,
            boolean rtl,
            long tick) {
        float bob = (float) Math.sin(tick * 0.14) * 2f;
        float anchorX = Math.clamp(targetRect.x() + targetRect.w() * 0.5f, cardX + 12f, cardX + cardW - 12f);
        switch (target) {
            case UNSAVED_CHIP, MENU_BUTTON -> {
                float tipY = Math.max(layout.topBar().bottom() + 1f, cardY - 9f - Math.max(0f, bob) * 0.5f);
                drawArrowUp(c, anchorX, tipY);
            }
            case HOTBAR, PROMPT_BAR -> {
                float tipY = Math.min(layout.height() - 2f, cardY + cardH + 9f + Math.max(0f, bob) * 0.5f);
                drawArrowDown(c, anchorX, tipY);
            }
            case CANVAS -> {
                float sy = cardY + cardH * 0.5f;
                if (rtl) {
                    float sx = cardX - 3f - Math.max(0f, bob);
                    if (sx - 10f > 0f) {
                        c.line(sx, sy, sx - 8f, sy, GOLD, 2f);
                        c.line(sx - 4f, sy - 4f, sx - 9f, sy, GOLD, 2f);
                        c.line(sx - 4f, sy + 4f, sx - 9f, sy, GOLD, 2f);
                    }
                } else {
                    float sx = cardX + cardW + 3f + Math.max(0f, bob);
                    if (sx + 10f < layout.width()) {
                        c.line(sx, sy, sx + 8f, sy, GOLD, 2f);
                        c.line(sx + 4f, sy - 4f, sx + 9f, sy, GOLD, 2f);
                        c.line(sx + 4f, sy + 4f, sx + 9f, sy, GOLD, 2f);
                    }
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
