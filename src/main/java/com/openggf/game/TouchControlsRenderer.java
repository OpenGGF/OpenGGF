package com.openggf.game;

import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls.Appearance;
import com.openggf.control.TouchStageControls.Directions;
import com.openggf.i18n.UiMessages;
import com.openggf.control.TouchControls.Disc;
import com.openggf.control.TouchControls.Layout;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextLanguage;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.PixelFontTextRenderer;

/** Draws the live touch controls with the same geometry used for hit testing. */
public final class TouchControlsRenderer {
    private record Controls(Layout layout, Appearance appearance, TouchControlContext context,
                            Directions directions, float opacity, long messages, long languageRevision,
                            TextLanguage language) { }

    private final float[] projection = new float[16];

    public void draw(Layout layout, Appearance appearance, PixelFontTextRenderer renderer,
                     TouchControlContext context, Directions directions, float opacity) {
        PixelFont font = renderer.font();
        float[] previous = renderer.swapProjectionMatrix(
                OrthoMatrix.ortho2D(projection, 0, layout.width(), 224 - layout.height(), 224));
        try {
            if (font instanceof MenuPixelFont menu) {
                var key = new Controls(layout, appearance, context, directions, opacity,
                        UiMessages.revision(), HostTextContext.revision(), menu.language());
                menu.drawReusableBatch(key, () -> drawControls(layout, appearance, font, context, directions, opacity));
            } else {
                drawControls(layout, appearance, font, context, directions, opacity);
            }
        } finally {
            renderer.swapProjectionMatrix(previous);
        }
    }

    private static void drawControls(Layout layout, Appearance appearance, PixelFont font,
                                     TouchControlContext context, Directions directions, float opacity) {
        font.beginMegaBatch();
        try {
            Disc pad = appearance.pad();
            if (appearance.thumb() != null && !appearance.steering()) {
                MenuChrome.disc(font, pad.x(), pad.y(), pad.radius(), MenuChrome.CYAN, opacity,
                        MenuChrome.NAVY, opacity * .76f);
            } else {
                MenuChrome.disc(font, pad.x(), pad.y(), pad.radius(), appearance.steering(), opacity);
            }
            int offset = pad.radius() * 3 / 5;
            int arrowScale = pad.radius() >= 26 ? 2 : 1;
            if (offset >= 6) {
                if (directions.up) padArrow(font, MenuChrome.Icon.UP, pad.x(), pad.y() - offset, appearance.up(), arrowScale, opacity);
                if (directions.down) padArrow(font, MenuChrome.Icon.DOWN, pad.x(), pad.y() + offset, appearance.down(), arrowScale, opacity);
                padArrow(font, MenuChrome.Icon.LEFT, pad.x() - offset, pad.y(), appearance.left(), arrowScale, opacity);
                padArrow(font, MenuChrome.Icon.RIGHT, pad.x() + offset, pad.y(), appearance.right(), arrowScale, opacity);
                if (context.floating()) drawStick(font, layout, appearance, context, opacity);
            }
            Disc jump = layout.jump();
            float menuOpacity = context.compactPad() ? opacity : 1f;
            switch (context.primary) {
                case JUMP -> drawControl(font, jump, appearance.jump(), MenuChrome.Icon.UP,
                        Math.max(1, jump.radius() / 12), opacity);
                case DASH -> drawLabel(font, jump, appearance.jump(), UiMessages.text("credits.dash"),
                        MenuChrome.Icon.RIGHT, opacity);
                case OK -> drawMenuAction(font, jump, MenuChrome.Icon.CHECK, true, appearance.jump(), menuOpacity);
                case ABC -> {
                    var buttons = layout.scene();
                    drawLabel(font, jump, appearance.jump(), "A", MenuChrome.Icon.CHECK, opacity);
                    drawLabel(font, buttons.b(), appearance.b(), "B", MenuChrome.Icon.LEFT, opacity);
                    drawLabel(font, buttons.c(), appearance.c(), "C", MenuChrome.Icon.CHECK, opacity);
                    drawLabel(font, buttons.start(), appearance.start(), UiMessages.text("menu.text.start_caps"),
                            MenuChrome.Icon.PLAY, opacity);
                }
                default -> { }
            }
            Disc secondary = layout.pause();
            switch (context.secondary) {
                case PAUSE -> drawControl(font, secondary, appearance.secondary(), MenuChrome.Icon.PAUSE, 1, opacity);
                case BACK, HUB_BACK -> drawMenuAction(font, secondary, MenuChrome.Icon.LEFT, false, appearance.secondary(), menuOpacity);
                case SKIP -> drawLabel(font, secondary, appearance.secondary(), UiMessages.text("touch.skip"), MenuChrome.Icon.RIGHT, opacity);
                default -> { }
            }
            drawControl(font, layout.rewind(), appearance.rewind(), MenuChrome.Icon.REWIND, 1, opacity);
            if (context.startButton() && layout.scene() != null) {
                drawLabel(font, layout.scene().start(), appearance.start(), UiMessages.text("menu.text.start_caps"),
                        MenuChrome.Icon.PLAY, opacity);
            }
        } finally {
            font.endMegaBatch();
        }
    }

    private static void drawStick(PixelFont font, Layout layout, Appearance appearance,
                                  TouchControlContext context, float opacity) {
        Disc pad = appearance.pad();
        Disc thumb = appearance.thumb();
        var colour = appearance.steering() ? MenuChrome.GOLD : MenuChrome.CYAN;
        MenuChrome.disc(font, pad.x(), pad.y(), Math.max(2, pad.radius() / 5),
                thumb == null ? MenuChrome.TEXT : colour, opacity * .68f, MenuChrome.INK, opacity * .5f);
        if (thumb != null) {
            MenuChrome.disc(font, thumb.x(), thumb.y(), thumb.radius(), MenuChrome.INK, opacity, colour, opacity);
        }
        if (!appearance.showSlideHint()) return;
        String text = UiMessages.text(thumb == null ? "touch.pad.hold_slide" : "touch.pad.slide");
        int room = layout.padRight() - layout.left();
        if (thumb == null && MenuChrome.compactWidth(text) + 8 > room) text = UiMessages.text("touch.pad.hold");
        int w = MenuChrome.compactWidth(text) + 8;
        int h = MenuChrome.compactLineHeight() + 6;
        int y = pad.y() - pad.radius() - h - 3;
        if (context == TouchControlContext.CREDITS) {
            // Leave the upper name readable all the way to the screen edge.
            y = Math.min(y, (int) ((layout.height() - 224) / 2) + CreditsFlight.UPPER - h - 10);
        }
        if (w > room || y < layout.padTop()) return;
        int x = Math.clamp(pad.x() - w / 2, layout.left(), layout.padRight() - w);
        MenuChrome.fill(font, x, y, w, h, MenuChrome.NAVY, opacity);
        MenuChrome.outline(font, x, y, w, h, colour, opacity, 1);
        MenuChrome.compact(font, text, x + 4, y + 3 + MenuChrome.compactMetrics().above(), MenuChrome.TEXT, opacity);
    }

    private static void drawMenuAction(PixelFont font, Disc disc, MenuChrome.Icon glyph,
                                       boolean primary, boolean pressed, float opacity) {
        if (disc.radius() < 5) return;
        MenuChrome.touchMenuDisc(font, disc.x(), disc.y(), disc.radius(), primary, pressed, opacity);
        int scale = Math.max(1, disc.radius() / (primary ? 7 : 8));
        int half = MenuChrome.ICON_SIZE * scale / 2;
        MenuChrome.icon(font, glyph, disc.x() - half, disc.y() - half,
                primary ? MenuChrome.GOLD : MenuChrome.TEXT, opacity, scale);
    }

    private static void padArrow(PixelFont font, MenuChrome.Icon glyph, int x, int y,
                                 boolean selected, int scale, float opacity) {
        int half = MenuChrome.ICON_SIZE * scale / 2;
        MenuChrome.outlinedIcon(font, glyph, x - half, y - half,
                selected ? MenuChrome.GOLD : MenuChrome.TEXT, opacity * (selected ? 1f : .83f), scale);
    }

    private static void drawLabel(PixelFont font, Disc disc, boolean selected, String label, MenuChrome.Icon fallback, float opacity) {
        if (disc.radius() == 0) return;
        MenuChrome.disc(font, disc.x(), disc.y(), disc.radius(), selected, opacity);
        boolean large = disc.radius() >= 22;
        int width = large ? MenuChrome.labelWidth(label) : MenuChrome.compactWidth(label);
        if (width > 2 * disc.radius() - 4) {
            icon(font, fallback,
                    disc.x(), disc.y(), selected, 1, opacity);
            return;
        }
        float[] colour = selected ? MenuChrome.GOLD : MenuChrome.TEXT;
        int x = disc.x() - width / 2;
        if (large) {
            int y = disc.y() - MenuChrome.labelLineHeight() / 2;
            MenuChrome.label(font, label, x, y + 1, MenuChrome.INK, opacity);
            MenuChrome.label(font, label, x, y, colour, opacity);
        } else {
            int y = disc.y() - MenuChrome.compactLineHeight() / 2 + MenuChrome.compactMetrics().above();
            MenuChrome.compact(font, label, x, y, colour, opacity);
        }
    }

    private static void drawControl(PixelFont font, Disc disc, boolean selected, MenuChrome.Icon glyph,
                                    int scale, float opacity) {
        MenuChrome.disc(font, disc.x(), disc.y(), disc.radius(), selected, opacity);
        if (disc.radius() >= 5) icon(font, glyph, disc.x(), disc.y(), selected, scale, opacity);
    }

    private static void icon(PixelFont font, MenuChrome.Icon glyph, int x, int y, boolean selected,
                             int scale, float opacity) {
        int half = MenuChrome.ICON_SIZE * scale / 2;
        MenuChrome.icon(font, glyph, x - half, y - half + 1, MenuChrome.INK, opacity, scale);
        MenuChrome.icon(font, glyph, x - half, y - half,
                selected ? MenuChrome.GOLD : MenuChrome.TEXT, opacity * (selected ? 1f : .83f), scale);
    }
}
