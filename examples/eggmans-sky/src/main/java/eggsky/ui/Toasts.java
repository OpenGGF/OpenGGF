package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import eggsky.Game;
import eggsky.core.Colour;
import java.util.ArrayList;
import java.util.List;

/**
 * Notifications: small toasts stacked at the right edge (items gained, warnings) and one big
 * centred banner at a time (discoveries, arrivals), in the manner of No Man's Sky's
 * "NEW DISCOVERY" cards.
 */
public final class Toasts {
    private static final int TOAST_TICKS = 150;
    private static final int BANNER_TICKS = 240;
    /** A bottom slot shows only the newest toasts; see {@link #toastBoxes}. */
    private static final int BOTTOM_TOASTS = 2;

    /**
     * The region a screen gives its notifications. Warnings and banners centre between {@code left} and
     * {@code right}; from the top their upper edge is {@code edge}, from the bottom their lower edge is.
     * Toasts stack at the right edge from {@code toastTop} (below any notice), or, in a bottom slot, upwards
     * above any warning. A held banner (or warning) waits, not ageing, until the screen frees the space for it.
     *
     * @param banners whether a banner may show now
     * @param warnings whether a warning, and the toasts, may show now
     * @param wideEdge where a banner whose title is too wide for the column goes instead, across the whole
     *        screen, or -1 to keep every banner in the column
     */
    public record Layout(int left, int right, int edge, boolean fromBottom, int toastTop, boolean banners,
            boolean warnings, int wideEdge) {
        /** Notices below {@code top}, across the full width; toasts at the right edge from y 90. */
        public static Layout top(int width, int top, boolean banners) {
            return new Layout(0, width, top, false, 90, banners, true, -1);
        }

        /** Notices and toasts stacked upwards from {@code bottom} in a column; no banners. */
        public static Layout bottom(int left, int right, int bottom) {
            return new Layout(left, right, bottom, true, -1, false, true, -1);
        }
    }

    /** A banner's box and its subtitle, wrapped to the space it was given. */
    private record BannerBox(int x, int y, int w, int h, List<String> sub) {
    }

    private static final class Toast {
        String text;
        final int colour;
        final int[] age = {0};
        int item;
        int amount;
        Toast(String text, int colour) { this.text = text; this.colour = colour; }
    }
    private Toast warning;

    public void warning(String text, int colour) {
        warning = new Toast(text, colour);
    }

    /** Resource identity, rather than display text, owns accumulation. */
    public void pickup(int item, int amount, String name, int colour) {
        if (amount <= 0) return;
        for (Toast t : toasts) {
            if (t.item == item) {
                t.amount += amount;
                t.text = name + " +" + t.amount;
                t.age[0] = Math.min(t.age[0], 10);
                return;
            }
        }
        Toast t = new Toast(name + " +" + amount, colour);
        t.item = item;
        t.amount = amount;
        toasts.add(t);
        trim();
    }

    private void trim() {
        while (toasts.size() > 3) toasts.remove(0);
    }

    private final List<Toast> toasts = new ArrayList<>();
    private String bannerTitle;
    private String bannerSub;
    private int bannerColour;
    private int bannerAge = -1;
    private final List<String[]> queue = new ArrayList<>();

    public void add(String text, int colour) {
        // Identical non-resource messages refresh instead of stacking.
        for (Toast t : toasts) {
            if (t.text.equals(text)) {
                t.age[0] = 0;
                return;
            }
        }
        toasts.add(new Toast(text, colour));
        trim();
    }

    public void banner(String title, String sub, int colour) {
        if (bannerAge >= 0 && bannerAge < BANNER_TICKS) {
            queue.add(new String[] {title, sub, Integer.toString(colour)});
            return;
        }
        bannerTitle = title;
        bannerSub = sub;
        bannerColour = colour;
        bannerAge = 0;
    }

    public boolean bannerShowing() {
        return bannerAge >= 0 && bannerAge < BANNER_TICKS;
    }

    /** Toasts waiting or showing. */
    int toastCount() {
        return toasts.size();
    }

    /** Whether a red warning panel is up. */
    public boolean warningShowing() {
        return warning != null;
    }

    public void clear() {
        warning = null;
        toasts.clear();
        queue.clear();
        bannerAge = -1;
    }

    public void update() { update(true); }

    public void update(boolean showBanners) {
        update(showBanners, true);
    }

    /**
     * Ages notifications; whatever the screen is holding back keeps its full time. Holding warnings holds the
     * toasts too: both share the space a visor card or dialog takes.
     */
    public void update(boolean showBanners, boolean showWarnings) {
        for (int i = toasts.size() - 1; showWarnings && i >= 0; i--) {
            Toast t = toasts.get(i);
            t.age[0]++;
            if (t.age[0] > TOAST_TICKS) {
                toasts.remove(i);
            }
        }
        if (warning != null && showWarnings && ++warning.age[0] > TOAST_TICKS) warning = null;
        if (bannerAge >= 0 && warning == null && showBanners) {
            bannerAge++;
            if (bannerAge >= BANNER_TICKS) {
                bannerAge = -1;
                if (!queue.isEmpty()) {
                    String[] next = queue.remove(0);
                    banner(next[0], next[1], Integer.parseInt(next[2]));
                }
            }
        }
    }

    public void draw(Game g, SceneCanvas c) {
        Layout at = g.mode() != null ? g.mode().notices(g) : Layout.top(g.width, 34, false);
        draw(g, c, at);
    }

    /** Draws into {@code at}; package-visible geometry lets tests check what each screen leaves clear. */
    void draw(Game g, SceneCanvas c, Layout at) {
        int[] r = warningRect(g, at);
        if (r != null) {
            java.util.List<String> lines = warningLines(g, at);
            int wlh = Math.max(10, g.font.lineHeight(lines));
            // Opaque: a menu's hint line underneath used to show through the lettering.
            Ui.panel(c, r[0], r[1], r[2], r[3], 0xFF301020);
            int wy = r[1] + 4;
            int cx = (at.left() + at.right()) / 2;
            g.font.beginBlock(lines);
            try {
                for (String line : lines) {
                    g.font.centre(c, line, cx, wy, warning.colour);
                    wy += wlh;
                }
            } finally {
                g.font.endBlock();
            }
        }
        BannerBox box = bannerBox(g, at);
        int[] b = box == null ? null : new int[] {box.x(), box.y(), box.w(), box.h()};
        for (ToastBox tb : toastBoxes(g, at, r, b)) {
            Toast t = tb.toast();
            float a = t.age[0] < 10 ? t.age[0] / 10f : t.age[0] > TOAST_TICKS - 20 ? (TOAST_TICKS - t.age[0]) / 20f : 1;
            int x = tb.x() + (at.fromBottom() || t.age[0] >= 10 ? 0 : (10 - t.age[0]) * 6);
            int tlh = Math.max(g.font.height() + 2, g.font.lineHeight(tb.lines()));
            c.fill(x, tb.y(), tb.w(), tb.h(), Colour.fade(0xC0081028, a));
            c.fill(x, tb.y(), 2, tb.h(), Colour.fade(t.colour, a));
            g.font.beginBlock(tb.lines());
            try {
                for (int i = 0; i < tb.lines().size(); i++) {
                    g.font.draw(c, tb.lines().get(i), x + 6, tb.y() + 2 + i * tlh, Colour.fade(t.colour, a));
                }
            } finally {
                g.font.endBlock();
            }
        }
        if (box != null) {
            int age = bannerAge;
            float a = age < 12 ? age / 12f : age > BANNER_TICKS - 30 ? (BANNER_TICKS - age) / 30f : 1;
            int alpha = Math.round(255 * a);
            int cx = box.x() + box.w() / 2;
            int open = age < 12 ? box.w() * age / 12 : box.w();
            int th = g.font.bigHeight(bannerTitle, 2);
            int subLh = Math.max(g.font.height() + 2, g.font.lineHeight(box.sub()));
            c.fill(cx - open / 2, box.y(), open, box.h(), Colour.fade(0xC0080818, a));
            c.fill(cx - open / 2, box.y(), open, 1, Colour.fade(bannerColour, a));
            c.fill(cx - open / 2, box.y() + box.h() - 1, open, 1, Colour.fade(bannerColour, a));
            if (age >= 8) {
                g.font.drawBig(c, bannerTitle, cx, box.y() + 6, 2, 0xFFFFFFFF, bannerColour, alpha);
                int sy = box.y() + 6 + th + 4;
                for (String line : box.sub()) {
                    g.font.centre(c, line, cx, sy, Colour.fade(0xFFE0E8FF, a));
                    sy += subLh;
                }
            }
        }
    }

    private record ToastBox(Toast toast, List<String> lines, int x, int y, int w, int h) {
    }

    /** Toast panels as {x, y, w, h}, newest last in a top slot and first in a bottom slot. */
    List<int[]> toastRects(Game g, Layout at) {
        BannerBox box = bannerBox(g, at);
        int[] b = box == null ? null : new int[] {box.x(), box.y(), box.w(), box.h()};
        List<int[]> out = new java.util.ArrayList<>();
        for (ToastBox tb : toastBoxes(g, at, warningRect(g, at), b)) {
            out.add(new int[] {tb.x(), tb.y(), tb.w(), tb.h()});
        }
        return out;
    }

    /**
     * Top slots stack toasts at the right edge below any notice, kept to the right half of the screen so a long
     * one wraps rather than crossing the ship in the middle. Bottom slots stack the newest two upwards above
     * their notice; more would climb over the scene above (the station's Egg Mobile).
     */
    private List<ToastBox> toastBoxes(Game g, Layout at, int[] r, int[] b) {
        List<ToastBox> out = new java.util.ArrayList<>();
        if (!at.warnings()) {
            return out;
        }
        int y;
        if (at.fromBottom()) {
            y = (r != null ? r[1] : at.edge()) - 2;
        } else {
            int below = Math.max(r != null ? r[1] + r[3] : 0, b != null ? b[1] + b[3] : 0) + 2;
            y = Math.max(at.toastTop(), below);
        }
        int maxW = at.fromBottom() ? at.right() - at.left() - 8 : g.width / 2 - 24;
        int count = at.fromBottom() ? Math.min(toasts.size(), BOTTOM_TOASTS) : toasts.size();
        for (int k = 0; k < count; k++) {
            Toast t = toasts.get(at.fromBottom() ? toasts.size() - 1 - k : k);
            List<String> lines = Ui.wrap(g.font, t.text, maxW - 10, g.langTag());
            int lh = Math.max(g.font.height() + 2, g.font.lineHeight(lines));
            int w = 0;
            for (String line : lines) {
                w = Math.max(w, g.font.width(line) + 10);
            }
            int right = at.fromBottom() ? at.right() : g.width - 4;
            int th = lines.size() * lh + 2;
            int ty = at.fromBottom() ? y - th : y;
            out.add(new ToastBox(t, lines, right - w, ty, w, th));
            y = at.fromBottom() ? ty - 2 : y + th + 2;
        }
        return out;
    }

    private java.util.List<String> warningLines(Game g, Layout at) {
        return Ui.wrap(g.font, warning.text, warningWidth(g, at) - 12, g.langTag());
    }

    private static int warningWidth(Game g, Layout at) {
        return Math.min(at.right() - at.left() - 4, g.width - 44);
    }

    /** The warning panel as {x, y, w, h}, or null when none is showing in {@code at}. */
    int[] warningRect(Game g, Layout at) {
        if (warning == null || !at.warnings()) {
            return null;
        }
        List<String> lines = warningLines(g, at);
        int wlh = Math.max(10, g.font.lineHeight(lines));
        int h = lines.size() * wlh + 6;
        int w = warningWidth(g, at);
        int x = (at.left() + at.right()) / 2 - w / 2;
        return new int[] {x, at.fromBottom() ? at.edge() - h : at.edge(), w, h};
    }

    /**
     * Wraps a banner subtitle between its double-spaced groups ("NAME   +120 RINGS  +3 SHARDS"), so a reward
     * never splits from its unit; a group too long for a line wraps by words.
     */
    static List<String> wrapGroups(String text, int chars) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String group : text.trim().split(" {2,}")) {
            if (line.length() > 0 && line.length() + 2 + group.length() > chars) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (group.length() > chars) {
                if (line.length() > 0) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                List<String> words = Ui.wrap(group, chars);
                lines.addAll(words.subList(0, words.size() - 1));
                line.append(words.get(words.size() - 1));
                continue;
            }
            line.append(line.length() > 0 ? "  " : "").append(group);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    /** The banner as {x, y, w, h} once fully open, or null when none is showing in {@code at}. */
    int[] bannerRect(Game g, Layout at) {
        BannerBox b = bannerBox(g, at);
        return b == null ? null : new int[] {b.x(), b.y(), b.w(), b.h()};
    }

    private BannerBox bannerBox(Game g, Layout at) {
        if (bannerAge < 0 || warning != null || !at.banners()) {
            return null;
        }
        Font f = g.font;
        int left = at.left();
        int right = at.right();
        int edge = at.edge();
        int title = f.bigWidth(bannerTitle, 2);
        if (at.wideEdge() >= 0 && title + 12 > right - left) {
            left = 0;
            right = g.width;
            edge = at.wideEdge();
        }
        int room = right - left;
        List<String> sub = wrapGroups(bannerSub, f.chars(room - 12));
        int subW = 0;
        for (String line : sub) {
            subW = Math.max(subW, f.width(line));
        }
        int bw = Math.min(room, Math.max(title, subW) + 40);
        int bh = f.bigHeight(bannerTitle, 2) + sub.size() * Math.max(f.height() + 2, f.lineHeight(sub)) + 18;
        int y = at.fromBottom() ? edge - bh : edge + 6;
        return new BannerBox((left + right) / 2 - bw / 2, y, bw, bh, sub);
    }
}
