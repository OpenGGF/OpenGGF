package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import eggsky.core.Colour;

/**
 * Shared drawing for menus and the HUD, in the look of the Sonic 3 data-select screens: navy
 * panels with a bevelled edge, gold headings and chunky bars.
 */
public final class Ui {
    public static final int NAVY = 0xE0101C48;
    public static final int NAVY_SOLID = 0xFF101C48;
    public static final int EDGE_LIGHT = 0xFF6888D8;
    public static final int EDGE_DARK = 0xFF040818;
    public static final int GOLD = 0xFFFFD848;
    public static final int GOLD_DARK = 0xFFD07010;
    public static final int CYAN = 0xFF48E0FF;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int GREY = 0xFFA0A8C0;
    public static final int DIM = 0xFF6870A0;
    public static final int RED = 0xFFFF5050;
    public static final int GREEN = 0xFF60FF70;
    public static final int ORANGE = 0xFFFFA040;
    public static final int PINK = 0xFFFF70D0;

    private Ui() {
    }

    /** A bevelled panel. */
    public static void panel(SceneCanvas c, int x, int y, int w, int h) {
        panel(c, x, y, w, h, NAVY);
    }

    public static void panel(SceneCanvas c, int x, int y, int w, int h, int fill) {
        c.fill(x, y, w, h, fill);
        c.fill(x, y, w, 1, EDGE_LIGHT);
        c.fill(x, y, 1, h, EDGE_LIGHT);
        c.fill(x, y + h - 1, w, 1, EDGE_DARK);
        c.fill(x + w - 1, y, 1, h, EDGE_DARK);
        c.fill(x + 1, y + 1, w - 2, 1, Colour.alpha(EDGE_LIGHT, 0x60));
    }

    /** The solid band under a selected list row. Its text always draws in {@link #WHITE} or another bright colour. */
    public static final int SELECTED_BAND = 0xFF24467A;

    /**
     * A selected list row: a solid lighter band under the pulsing {@link #focus} frame. The frame's faint tint
     * alone left the selected row hard to pick out on the navy panels.
     */
    public static void selection(SceneCanvas c, int x, int y, int w, int h, long ticks) {
        c.fill(x, y, w, h, SELECTED_BAND);
        focus(c, x, y, w, h, ticks);
    }

    /** A highlighted (focused) frame around a rectangle, pulsing with {@code ticks}. */
    public static void focus(SceneCanvas c, int x, int y, int w, int h, long ticks) {
        int a = 160 + (int) (Math.sin(ticks * 0.15) * 80);
        int col = Colour.alpha(CYAN, a);
        c.fill(x - 1, y - 1, w + 2, 1, col);
        c.fill(x - 1, y + h, w + 2, 1, col);
        c.fill(x - 1, y, 1, h, col);
        c.fill(x + w, y, 1, h, col);
        c.fill(x, y, w, h, Colour.alpha(CYAN, 0x28));
    }

    /** A meter: dark trough, coloured fill with a lighter top line, optional warning flash. */
    public static void bar(SceneCanvas c, int x, int y, int w, int h, float fraction, int colour, boolean flash) {
        fraction = Math.max(0, Math.min(1, fraction));
        c.fill(x - 1, y - 1, w + 2, h + 2, 0xFF000000);
        c.fill(x, y, w, h, 0xFF202838);
        int fw = Math.round(w * fraction);
        int col = flash ? 0xFFFFFFFF : colour;
        if (fw > 0) {
            c.fill(x, y, fw, h, col);
            c.fill(x, y, fw, 1, Colour.lerp(col, 0xFFFFFFFF, 0.45f));
            if (h > 2) {
                c.fill(x, y + h - 1, fw, 1, Colour.scale(col, 0.6f));
            }
        }
    }

    /** A thin horizontal rule in gold. */
    public static void rule(SceneCanvas c, int x, int y, int w) {
        c.fill(x, y, w, 1, GOLD_DARK);
        c.fill(x, y + 1, w, 1, Colour.alpha(0xFF000000, 0x80));
    }

    /** Full-screen dimming. */
    public static void dim(SceneCanvas c, int alpha) {
        c.fill(0, 0, c.width(), c.height(), Colour.alpha(0xFF000010, alpha));
    }

    /** A shaded disc, lit from the upper left (from {@code light} to {@code dark}). */
    public static void disc(SceneCanvas c, int cx, int cy, int r, int light, int dark) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.sqrt(Math.max(0, r * r - dy * dy));
            int bands = 6;
            for (int b = 0; b < bands; b++) {
                int x0 = cx - half + b * 2 * half / bands;
                int x1 = cx - half + (b + 1) * 2 * half / bands;
                float t = (b / (float) bands + (dy + r) / (2f * r)) / 2f;
                c.fill(x0, cy + dy, Math.max(1, x1 - x0), 1, Colour.lerp(light, dark, t));
            }
        }
    }

    /** "1,234" style number. */
    public static String num(long n) {
        String s = Long.toString(Math.abs(n));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) {
                sb.append(',');
            }
            sb.append(s.charAt(i));
        }
        return (n < 0 ? "-" : "") + sb;
    }

    /**
     * {@code text} shortened to fit {@code pixels} in {@code f}, ending in a full stop when cut, so a long name
     * stops short of the value column beside it instead of running into it.
     */
    /** Smallest gap kept between two tab boxes, so a focus frame never touches its neighbour's lettering. */
    public static final int TAB_GAP = 5;

    /**
     * A row of tabs spread across {@code [x, x + w)}: each box is its label plus padding, the boxes are spaced
     * with equal gaps (within a pixel) and the first and last sit on the row's edges. Padding shrinks from 5 to 2
     * before the gaps fall below {@link #TAB_GAP}. Returns each tab's {x, width}.
     */
    public static int[][] tabSpans(Font f, String[] labels, int x, int w) {
        int text = 0;
        for (String label : labels) {
            text += f.width(label);
        }
        int n = labels.length;
        int pad = 5;
        while (pad > 2 && w - text - pad * 2 * n < TAB_GAP * (n - 1)) {
            pad--;
        }
        int spare = Math.max(0, w - text - pad * 2 * n);
        int[][] spans = new int[n][];
        int tx = x;
        for (int i = 0; i < n; i++) {
            int tw = f.width(labels[i]) + pad * 2;
            spans[i] = new int[] {tx, tw};
            // Spread the remainder a pixel at a time so the row ends exactly on its right edge.
            tx += tw + (n > 1 ? spare / (n - 1) + (i < spare % (n - 1) ? 1 : 0) : 0);
        }
        return spans;
    }

    /** Draws {@link #tabSpans} with the selected tab framed and lit. */
    public static void tabRow(Font f, SceneCanvas c, String[] labels, int selected, int x, int y, int w,
            long ticks) {
        int[][] spans = tabSpans(f, labels, x, w);
        for (int i = 0; i < labels.length; i++) {
            if (i == selected) {
                focus(c, spans[i][0], y, spans[i][1], tabHeight(f, labels), ticks);
            }
            f.centre(c, labels[i], spans[i][0] + spans[i][1] / 2, f.level(labels[i], y + 2), i == selected ? WHITE : DIM);
        }
    }

    /** The height of {@link #tabRow}'s boxes: eleven rows, or more for a taller script. */
    public static int tabHeight(Font f, String[] labels) {
        int h = 11;
        for (String label : labels) {
            h = Math.max(h, Math.min(17, f.lineHeight(label)));
        }
        return h;
    }

    public static String clip(Font f, String text, int pixels) {
        if (text == null || text.isEmpty() || pixels <= 0 || f.width(text) <= pixels) {
            return text == null ? "" : text;
        }
        String suffix = Font.ownFont(text) ? "." : "…";
        int suffixW = f.width(suffix);
        if (suffixW >= pixels) {
            return "";
        }
        java.text.BreakIterator br = java.text.BreakIterator.getCharacterInstance();
        br.setText(text);
        int lastGood = 0;
        for (int end = br.next(); end != java.text.BreakIterator.DONE; end = br.next()) {
            String prefix = text.substring(0, end).stripTrailing();
            if (f.width(prefix) + suffixW <= pixels) {
                lastGood = end;
            } else {
                break;
            }
        }
        if (lastGood == 0) {
            return text.substring(0, text.offsetByCodePoints(0, 1));
        }
        return text.substring(0, lastGood).stripTrailing() + suffix;
    }

    /** Small arrows at the right edge of a list: rows above {@code top}, rows below {@code bottom}. */
    public static void more(SceneCanvas c, int right, int top, int bottom, boolean above, boolean below) {
        for (int i = 0; i < 3; i++) {
            if (above) {
                c.fill(right - 3 - i, top + i, 1 + 2 * i, 1, CYAN);
            }
            if (below) {
                c.fill(right - 3 - i, bottom - i, 1 + 2 * i, 1, CYAN);
            }
        }
    }

    /** Key hints set apart by two spaces, on as many rows of {@code pixels} as they need. No hint is split. */
    public static java.util.List<String> hintRows(Font f, String text, int pixels) {
        java.util.List<String> rows = new java.util.ArrayList<>();
        String row = "";
        f.beginBlock(text);
        for (String hint : text.split(" {2,}")) {
            String longer = row.isEmpty() ? hint : row + "  " + hint;
            if (!row.isEmpty() && f.width(longer) > pixels) {
                rows.add(row);
                longer = hint;
            }
            row = longer;
        }
        f.endBlock();
        rows.add(row);
        return oneLettering(text, rows);
    }

    /** Holds every line of {@code text} to the lettering the whole of it needs, as it was measured. */
    private static java.util.List<String> oneLettering(String text, java.util.List<String> lines) {
        if (!Font.ownFont(text)) {
            lines.replaceAll(Font::hosted);
        }
        return lines;
    }

    /** Word-wraps {@code text} to lines of at most {@code chars} characters. */
    public static java.util.List<String> wrap(String text, int chars) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > chars) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    /**
     * Locale-aware line wrapping measured in pixels via {@link java.text.BreakIterator}, so CJK,
     * Thai, Arabic, Devanagari and long European words wrap cleanly inside {@code maxPx}.
     */
    public static java.util.List<String> wrap(Font font, String text, int maxPx, String languageTag) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        font.beginBlock(text);
        try {
            if (maxPx <= 0 || font.width(text) <= maxPx) {
                out.add(text);
                return out;
            }
            java.util.Locale locale = (languageTag == null || languageTag.isEmpty())
                    ? java.util.Locale.ROOT : java.util.Locale.forLanguageTag(languageTag);
            java.text.BreakIterator br = java.text.BreakIterator.getLineInstance(locale);
            br.setText(text);
            StringBuilder line = new StringBuilder();
            int start = br.first();
            for (int end = br.next(); end != java.text.BreakIterator.DONE; start = end, end = br.next()) {
                String chunk = text.substring(start, end);
                String candidate = line + chunk;
                if (line.length() > 0 && font.width(candidate.stripTrailing()) > maxPx) {
                    out.add(line.toString().stripTrailing());
                    line.setLength(0);
                    chunk = chunk.stripLeading();
                }
                if (line.length() == 0 && font.width(chunk.stripTrailing()) > maxPx) {
                    // Hard-break an overlong unbreakable segment by code points.
                    int i = 0;
                    while (i < chunk.length()) {
                        int cp = chunk.codePointAt(i);
                        String ch = new String(Character.toChars(cp));
                        if (line.length() > 0 && font.width(line + ch) > maxPx) {
                            out.add(line.toString().stripTrailing());
                            line.setLength(0);
                        }
                        line.append(ch);
                        i += Character.charCount(cp);
                    }
                } else {
                    line.append(chunk);
                }
            }
            String tail = line.toString().stripTrailing();
            if (!tail.isEmpty()) {
                out.add(tail);
            }
            return oneLettering(text, out);
        } finally {
            font.endBlock();
        }
    }
}
