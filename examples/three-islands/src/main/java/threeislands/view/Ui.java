package threeislands.view;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.SceneMenuChrome;
import java.util.List;
import threeislands.art.Font;

/**
 * Shared MenuChrome window and widget styling on the scene canvas: translucent deep-navy plates
 * with a crisp one-pixel edge, breathing gold focus frames and MenuTheme semantic colours.
 */
public final class Ui {
    public static final int TEXT = MenuTheme.TEXT;
    public static final int MUTED = MenuTheme.MUTED;
    public static final int DIM = MenuTheme.DIM;
    public static final int GOLD = MenuTheme.GOLD;
    public static final int GOOD = MenuTheme.GREEN;
    public static final int AMBER = MenuTheme.AMBER;
    public static final int BAD = MenuTheme.RED;
    public static final int EP = MenuTheme.CYAN;
    public static final int HIGHLIGHT = MenuTheme.FOCUS_FILL;
    /** MenuChrome translucent navy plate fill (~85% alpha over gameplay) and opaque modal fill. */
    public static final int PLATE_FILL = 0xD805123B;
    public static final int MODAL_FILL = 0xEA05123B;
    public static final int PLATE_HEAD = MenuTheme.HEAD;
    public static final int PLATE_INK = MenuTheme.INK;
    /** MenuChrome EDGE ({.17, .31, .62}). */
    public static final int PLATE_EDGE = 0xFF2B4F9E;
    public static final int DIVIDER = 0xFF1C356E;

    public final Font font;

    public Ui(Font font) {
        this.font = font;
    }

    /** Readable hold time in 60 Hz ticks for status text: at least 1.5 s + chars/15. */
    public static int textHoldTicks(String text) {
        int chars = text == null ? 0 : text.length();
        return Math.max(90, 90 + chars * 4);
    }

    /** MenuChrome navy plate with a one-pixel edge border. */
    public void window(SceneCanvas c, int x, int y, int w, int h) {
        window(c, x, y, w, h, MODAL_FILL, PLATE_EDGE);
    }

    /** MenuChrome plate with explicit fill and edge colours (e.g. gold edge for focused cards). */
    public void window(SceneCanvas c, int x, int y, int w, int h, int fill, int edge) {
        if (w <= 0 || h <= 0) return;
        if (w > 2 && h > 2) c.fill(x + 1, y + 1, w - 2, h - 2, fill);
        SceneMenuChrome.outline(c, x, y, w, h, edge);
    }

    /** Header band inside a MenuChrome plate, separated by a subtle gold rule. */
    public void headerBand(SceneCanvas c, int x, int y, int w, int h) {
        if (w <= 2 || h <= 2) return;
        c.fill(x + 1, y + 1, w - 2, h - 1, PLATE_HEAD);
        c.fill(x + 1, y + h, w - 2, 1, GOLD);
    }

    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int aa = a >>> 24, ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
        int ba = b >>> 24, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return (int) (aa + (ba - aa) * t) << 24 | (int) (ar + (br - ar) * t) << 16
                | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    /** Semantic HP colour: green > 50%, amber 25–50%, red <= 25%. */
    public static int hpColour(int value, int max) {
        if (max <= 0 || value * 4 <= max) return BAD;
        return value * 2 <= max ? AMBER : GOOD;
    }

    public void bar(SceneCanvas c, int x, int y, int w, int h, int value, int max, int colour) {
        c.fill(x, y, w, h, PLATE_INK);
        int fill = max <= 0 ? 0 : (int) Math.round(w * Math.max(0, Math.min(1, value / (double) max)));
        int col = colour == 0 ? hpColour(value, max) : colour;
        if (fill > 0) {
            c.fill(x, y, fill, h, col);
            if (h >= 3) c.fill(x, y, fill, 1, mix(col, 0xFFFFFFFF, 0.35));
        }
    }

    public void cursor(SceneCanvas c, int x, int y, long ticks) {
        int bob = (int) (ticks / 10 % 2);
        SceneMenuChrome.arrow(c, x - 5 + bob, y + 1, 1);
    }

    public void pointer(SceneCanvas c, int x, int y, long ticks) {
        int bob = (int) Math.round(Math.sin(ticks / 5.0) * 2);
        for (int i = 0; i < 5; i++) c.fill(x - 4 + i, y + bob + i, 9 - 2 * i, 1, GOLD);
        c.fill(x - 4, y + bob - 1, 9, 1, PLATE_INK);
    }

    /** Row pitch for a list whose labels may use a taller script. */
    public int rowPitch(SceneCanvas c, List<String> labels) {
        int pitch = Font.LINE + 1;
        for (String s : labels) pitch = Math.max(pitch, font.lineHeight(c, s) + 1);
        return pitch;
    }

    public void list(SceneCanvas c, int x, int y, int w, int rows, List<String> labels, List<Boolean> enabled,
            int selected, List<String> right, long ticks) {
        int pitch = rowPitch(c, labels);
        int above = 0;
        for (String label : labels) above = Math.max(above, font.above(c, label));
        int first = Math.max(0, Math.min(selected - rows / 2, labels.size() - rows));
        for (int r = 0; r < rows && first + r < labels.size(); r++) {
            int i = first + r;
            int ry = y + r * pitch;
            boolean focused = i == selected && ticks >= 0;
            if (focused) {
                SceneMenuChrome.focus(c, x, ry, Math.max(4, w), Math.max(4, pitch - 2));
            }
            boolean on = enabled == null || enabled.get(i);
            font.level(c, labels.get(i), x + 9, ry + above, on ? (focused ? GOLD : TEXT) : DIM);
            if (right != null && right.get(i) != null) {
                String text = right.get(i);
                font.level(c, text, x + w - 2 - font.width(c, text), ry + above, on ? GOLD : DIM);
            }
            if (focused) cursor(c, x + 7, ry + above, ticks);
        }
        if (first > 0) font.draw(c, "^", x + w - 6, y - 9, MUTED);
        if (first + rows < labels.size()) font.draw(c, "v", x + w - 6, y + rows * pitch - 1, MUTED);
    }

    public int paragraph(SceneCanvas c, String text, int x, int y, int w, int colour, int maxLines, String languageTag) {
        List<String> lines = font.wrap(c, text, w, languageTag);
        int n = Math.min(maxLines, lines.size());
        int cy = y;
        for (int i = 0; i < n; i++) {
            font.draw(c, lines.get(i), x, cy, colour);
            cy += font.lineHeight(c, lines.get(i));
        }
        return n;
    }

    public int paragraphHeight(SceneCanvas c, String text, int w, int maxLines, String languageTag) {
        List<String> lines = font.wrap(c, text, w, languageTag);
        int n = Math.min(maxLines, lines.size());
        int total = 0;
        for (int i = 0; i < n; i++) total += font.lineHeight(c, lines.get(i));
        return total;
    }
}
