package com.openggf.game;

import com.openggf.control.TouchControls.Appearance;
import com.openggf.control.TouchControls.Disc;
import com.openggf.control.TouchControls.Layout;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.PixelFontTextRenderer;

/** Draws the live touch controls with the same geometry used for hit testing. */
public final class TouchControlsRenderer {
    private TouchControlsRenderer() { }

    public static void draw(Layout layout, Appearance appearance, PixelFontTextRenderer renderer,
                            boolean pause, boolean title) {
        renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, layout.width(), 224 - layout.height(), 224));
        PixelFont font = renderer.font();
        font.beginMegaBatch();
        try {
            Disc pad = appearance.pad();
            MenuChrome.disc(font, pad.x(), pad.y(), pad.radius(),
                    appearance.up() || appearance.down() || appearance.left() || appearance.right());
            int offset = pad.radius() * 3 / 5;
            if (offset >= 6) {
                icon(font, MenuChrome.Icon.UP, pad.x(), pad.y() - offset, appearance.up(), 1);
                icon(font, MenuChrome.Icon.DOWN, pad.x(), pad.y() + offset, appearance.down(), 1);
                icon(font, MenuChrome.Icon.LEFT, pad.x() - offset, pad.y(), appearance.left(), 1);
                icon(font, MenuChrome.Icon.RIGHT, pad.x() + offset, pad.y(), appearance.right(), 1);
            }
            if (!title) {
                Disc jump = layout.jump();
                MenuChrome.disc(font, jump.x(), jump.y(), jump.radius(), appearance.jump());
                if (jump.radius() >= 7) {
                    icon(font, MenuChrome.Icon.UP, jump.x(), jump.y(),
                            appearance.jump(), Math.max(1, jump.radius() / 8));
                }
            }
            drawControl(font, layout.pause(), appearance.pause(), pause ? MenuChrome.Icon.PAUSE : MenuChrome.Icon.PLAY);
            drawControl(font, layout.rewind(), appearance.rewind(), MenuChrome.Icon.REWIND);
        } finally {
            font.endMegaBatch();
        }
    }

    private static void drawControl(PixelFont font, Disc disc, boolean selected, MenuChrome.Icon glyph) {
        MenuChrome.disc(font, disc.x(), disc.y(), disc.radius(), selected);
        if (disc.radius() >= 5) icon(font, glyph, disc.x(), disc.y(), selected, 1);
    }

    private static void icon(PixelFont font, MenuChrome.Icon glyph, int x, int y, boolean selected, int scale) {
        int half = MenuChrome.ICON_SIZE * scale / 2;
        MenuChrome.icon(font, glyph, x - half, y - half,
                selected ? MenuChrome.GOLD : MenuChrome.TEXT, selected ? 1f : .65f, scale);
    }
}
