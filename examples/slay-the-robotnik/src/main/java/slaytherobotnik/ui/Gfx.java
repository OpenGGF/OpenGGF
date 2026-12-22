package slaytherobotnik.ui;

import com.openggf.mods.scene.SceneCanvas;

/**
 * Drawing helpers for the game's look: Sonic 3-style boxes, buttons, bars and gradients,
 * built only from {@link SceneCanvas#fill}.
 */
public final class Gfx {
    private Gfx() {
    }

    /** A vertical gradient in 2-pixel bands. */
    public static void gradient(SceneCanvas c, int x, int y, int w, int h, int top, int bottom) {
        for (int row = 0; row < h; row += 2) {
            c.fill(x, y + row, w, Math.min(2, h - row), Colors.mix(top, bottom, row / (float) Math.max(1, h - 1)));
        }
    }

    /**
     * A framed panel in the spirit of the Sonic 3 data select's windows: a deep navy pane in a
     * steel bevel (light top-left, dark bottom-right) of Pal_S2Menu's greys, outlined in black.
     */
    public static void panel(SceneCanvas c, int x, int y, int w, int h) {
        panel(c, x, y, w, h, Colors.PANEL, Colors.PANEL_EDGE);
    }

    public static void panel(SceneCanvas c, int x, int y, int w, int h, int fill, int edge) {
        c.fill(x, y, w, h, Colors.BLACK);
        c.fill(x + 1, y + 1, w - 2, 1, Colors.STEEL_LIGHT);
        c.fill(x + 1, y + 1, 1, h - 2, Colors.STEEL_LIGHT);
        c.fill(x + 1, y + h - 2, w - 2, 1, Colors.STEEL_DARK);
        c.fill(x + w - 2, y + 2, 1, h - 3, Colors.STEEL_DARK);
        c.fill(x + 2, y + 2, w - 4, h - 4, Colors.BLACK);
        c.fill(x + 3, y + 3, w - 6, h - 6, fill);
        if (edge != Colors.PANEL_EDGE) {
            outline(c, x + 2, y + 2, w - 4, h - 4, edge);
        }
    }

    /** A rectangle outline. */
    public static void outline(SceneCanvas c, int x, int y, int w, int h, int argb) {
        c.fill(x, y, w, 1, argb);
        c.fill(x, y + h - 1, w, 1, argb);
        c.fill(x, y + 1, 1, h - 2, argb);
        c.fill(x + w - 1, y + 1, 1, h - 2, argb);
    }

    /** A pulsing focus frame around a rectangle. */
    public static void focusFrame(SceneCanvas c, int x, int y, int w, int h, long ticks) {
        float pulse = 0.55f + 0.45f * (float) Math.sin(ticks * 0.15);
        outline(c, x - 2, y - 2, w + 4, h + 4, Colors.alpha(Colors.FOCUS, pulse));
        outline(c, x - 1, y - 1, w + 2, h + 2, Colors.alpha(Colors.BLACK, 0.6f));
    }

    /**
     * A button with a centred label: a steel-framed pane like {@link #panel}, its label in the
     * level select's own font where it fits (yellow when focused, as the level select highlights
     * its row) and the small font otherwise. Focus flashes the frame yellow.
     */
    public static void button(SceneCanvas c, SmallFont font, String label, int x, int y, int w, int h,
            boolean focused, boolean enabled, long ticks) {
        c.fill(x, y, w, h, Colors.BLACK);
        int light = enabled ? (focused ? Colors.FOCUS : Colors.STEEL_LIGHT) : Colors.STEEL_DARK;
        int dark = enabled ? (focused ? Colors.mix(Colors.FOCUS, Colors.BLACK, 0.45f) : Colors.STEEL_DARK)
                : Colors.STEEL_DARK;
        if (focused && enabled && (ticks / 8) % 2 == 1) {
            light = Colors.STEEL_LIGHT;
        }
        c.fill(x + 1, y + 1, w - 2, 1, light);
        c.fill(x + 1, y + 1, 1, h - 2, light);
        c.fill(x + 1, y + h - 2, w - 2, 1, dark);
        c.fill(x + w - 2, y + 2, 1, h - 3, dark);
        c.fill(x + 2, y + 2, w - 4, h - 4, enabled ? (focused ? Colors.BUTTON_FOCUS : Colors.BUTTON) : 0xFF181820);
        if (label.isEmpty()) {
            return;
        }
        Lettering text = font.lettering();
        if (text != null && text.menuFits(label) && text.menuWidth(label) <= w - 6 && h >= Lettering.CELL + 4) {
            Lettering.Tone tone = !enabled ? Lettering.Tone.GREY : focused ? Lettering.Tone.YELLOW : Lettering.Tone.WHITE;
            text.menu(c, label, x + (w - text.menuWidth(label)) / 2, y + (h - Lettering.CELL) / 2, tone);
            return;
        }
        String shown = font.ellipsis(c, label, Math.max(8, w - 6));
        int textColor = enabled ? (focused ? Colors.GOLD : Colors.TEXT) : Colors.TEXT_DIM;
        int tw = font.width(c, shown);
        int th = font.height(c, shown);
        font.drawShadowed(c, shown, x + (w - tw) / 2, y + (h - th) / 2, textColor);
    }

    /** A health bar with an optional Block overlay. */
    public static void hpBar(SceneCanvas c, SmallFont font, int x, int y, int w, int hp, int maxHp, int block) {
        hpBar(c, font, x, y, w, hp, maxHp, block, hp);
    }

    /**
     * A health bar whose recent loss lingers: the stretch between {@code hp} and the draining
     * {@code ghostHp} shows pale, so a hit reads before the bar settles.
     */
    public static void hpBar(SceneCanvas c, SmallFont font, int x, int y, int w, int hp, int maxHp, int block,
            float ghostHp) {
        c.fill(x - 1, y - 1, w + 2, 7, Colors.BLACK);
        c.fill(x, y, w, 5, Colors.HP_DARK);
        int filled = maxHp <= 0 ? 0 : Math.round(w * Math.max(0, hp) / (float) maxHp);
        int ghost = maxHp <= 0 ? 0 : Math.round(w * Math.max(0, Math.min(maxHp, ghostHp)) / (float) maxHp);
        if (ghost > filled) {
            c.fill(x + filled, y, ghost - filled, 5, 0xFFFFE8A0);
        }
        int barColor = block > 0 ? Colors.BLOCK_BLUE : Colors.HP_RED;
        c.fill(x, y, filled, 5, barColor);
        c.fill(x, y, filled, 1, Colors.alpha(Colors.WHITE, 0.35f));
        String label = hp + "/" + maxHp;
        font.drawOutlined(c, label, x + (w - font.width(label)) / 2, y, Colors.WHITE, 1);
    }

    /** The Sonic 3 data-select checkerboard, scrolling. */
    public static void checker(SceneCanvas c, int x, int y, int w, int h, int size, int a, int b, int scroll) {
        c.fill(x, y, w, h, a);
        int offset = Math.floorMod(scroll, size * 2);
        for (int row = -size * 2; row < h + size * 2; row += size) {
            for (int col = -size * 2; col < w + size * 2; col += size) {
                int cx = col + offset;
                int cy = row + offset;
                if (((Math.floorDiv(col, size) + Math.floorDiv(row, size)) & 1) == 0) {
                    int fx = Math.max(x, x + cx);
                    int fy = Math.max(y, y + cy);
                    int fw = Math.min(x + w, x + cx + size) - fx;
                    int fh = Math.min(y + h, y + cy + size) - fy;
                    if (fw > 0 && fh > 0) {
                        c.fill(fx, fy, fw, fh, b);
                    }
                }
            }
        }
    }
}
