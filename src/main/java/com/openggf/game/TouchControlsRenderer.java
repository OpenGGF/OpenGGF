package com.openggf.game;

import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls.Appearance;
import com.openggf.control.TouchStageControls.Directions;
import com.openggf.i18n.UiMessages;
import com.openggf.control.TouchControls.Disc;
import com.openggf.control.TouchControls.Layout;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.PixelFontTextRenderer;

/** Draws the live touch controls with the same geometry used for hit testing. */
public final class TouchControlsRenderer {
    private TouchControlsRenderer() { }

    public static void draw(Layout layout, Appearance appearance, PixelFontTextRenderer renderer,
                            TouchControlContext context, Directions directions, float opacity) {
        renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, layout.width(), 224 - layout.height(), 224));
        PixelFont font = renderer.font();
        font.beginMegaBatch();
        try {
            Disc pad = appearance.pad();
            MenuChrome.disc(font, pad.x(), pad.y(), pad.radius(),
                    appearance.up() || appearance.down() || appearance.left() || appearance.right(), opacity);
            int offset = pad.radius() * 3 / 5;
            int arrowScale = pad.radius() >= 26 ? 2 : 1;
            if (offset >= 6) {
                if (directions.up) padArrow(font, MenuChrome.Icon.UP, pad.x(), pad.y() - offset, appearance.up(), arrowScale, opacity);
                if (directions.down) padArrow(font, MenuChrome.Icon.DOWN, pad.x(), pad.y() + offset, appearance.down(), arrowScale, opacity);
                padArrow(font, MenuChrome.Icon.LEFT, pad.x() - offset, pad.y(), appearance.left(), arrowScale, opacity);
                padArrow(font, MenuChrome.Icon.RIGHT, pad.x() + offset, pad.y(), appearance.right(), arrowScale, opacity);
            }
            Disc jump = layout.jump();
            switch (context.primary) {
                case JUMP -> drawControl(font, jump, appearance.jump(), MenuChrome.Icon.UP,
                        Math.max(1, jump.radius() / 12), opacity);
                case OK -> drawMenuAction(font, jump, MenuChrome.Icon.CHECK, true, appearance.jump());
                default -> { }
            }
            Disc secondary = layout.pause();
            switch (context.secondary) {
                case PAUSE -> drawControl(font, secondary, false, MenuChrome.Icon.PAUSE, 1, opacity);
                case BACK -> drawMenuAction(font, secondary, MenuChrome.Icon.LEFT, false, false);
                case SKIP -> drawLabel(font, secondary, false, UiMessages.text("touch.skip"), MenuChrome.Icon.RIGHT, opacity);
                default -> { }
            }
            drawControl(font, layout.rewind(), appearance.rewind(), MenuChrome.Icon.REWIND, 1, opacity);
        } finally {
            font.endMegaBatch();
        }
    }

    private static void drawMenuAction(PixelFont font, Disc disc, MenuChrome.Icon glyph,
                                       boolean primary, boolean pressed) {
        if (disc.radius() < 5) return;
        MenuChrome.touchMenuDisc(font, disc.x(), disc.y(), disc.radius(), primary, pressed);
        int scale = Math.max(1, disc.radius() / (primary ? 7 : 8));
        int half = MenuChrome.ICON_SIZE * scale / 2;
        MenuChrome.icon(font, glyph, disc.x() - half, disc.y() - half,
                primary ? MenuChrome.GOLD : MenuChrome.TEXT, 1f, scale);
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
