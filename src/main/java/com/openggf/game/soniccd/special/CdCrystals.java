package com.openggf.game.soniccd.special;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.openggf.game.specialstage.look.LookKit;

/**
 * Stones for the horizon of stage 1. The outline on the disc says where one stands and how tall it is. The stones
 * are our own: six sides and a point of six more, each a little off true, with low ones and rubble between them.
 */
final class CdCrystals {
    /** What cd/crystals.frag finds in a line: the planes of a stone, how far it reaches, and a strip's first and last stone. */
    static final int COLUMNS = 14;
    private static final int SIDES = 6, WIDE = 512, HORIZON = 128, STRIPS = 64, TALL = 14;
    /** The camera looks up a little, so a stone seems this much shorter than it is. */
    private static final double SUNK = 1.8;

    private record Stone(double left, double right, double top, double[] planes) { }
    private record Peak(int x, int height) { }

    private final Random random = new Random(21);
    private final List<Stone> stones = new ArrayList<>();
    private final int[] outline = new int[WIDE];

    /** They stand between a line of the disc's picture and the horizon. */
    CdCrystals(byte[] dots, int top) {
        for (int x = 0; x < WIDE; x++) {
            for (int y = HORIZON - 1; y >= top; y--) if (dots[y * WIDE + x] % 16 != 0) outline[x] = HORIZON - y;
        }
        for (int from = 0; from < WIDE; from++) {
            if (outline[from] == 0) continue;
            int to = from;
            while (to < WIDE && outline[to] > 0) to++;
            group(from, to);
            from = to;
        }
        stones.sort((a, b) -> Double.compare(a.left + a.right, b.left + b.right));
    }

    private double any(double from, double to) { return from + (to - from) * random.nextDouble(); }

    /** Stones from one gap in the outline to the next. */
    private void group(int from, int to) {
        List<Peak> peaks = peaks(from, to);
        for (Peak p : peaks) {
            // Small ones lean away from the tall one they have grown beside.
            Peak tall = p;
            for (Peak q : peaks) if (Math.abs(q.x - p.x) < 26 && q.height > tall.height) tall = q;
            double h = p.height + SUNK;
            if (p.height < 11) {
                slope(p.x, h, 9 + any(0, 2), any(-1, 1));
                continue;
            }
            double lean = tall == p ? any(-0.04, 0.04) * h : Math.clamp(0.5 * (p.x - tall.x), -0.45 * h, 0.45 * h);
            double half = Math.clamp(0.42 * across(p.x, (int) (p.height * 0.6)), 0.095 * h, 0.155 * h);
            stone(p.x - lean, h, lean, half, tall == p ? 0 : any(-3, -1), Math.clamp(3 * half / h, 0.24, 0.5), any(0.2, 1.3));
            if (tall != p) continue;
            slope(p.x + 0.3 * h, 0.45 * h, 0.37 * h, -1);
            slope(p.x - 0.42 * h, 0.35 * h, 0.31 * h, 1);
        }
        for (double x = from + 3; x < to - 2; x += 5.5) {
            double h = Math.min(outline[(int) x], TALL) * any(0.75, 1.05) + SUNK;
            if (h > 4) stone(x + any(-1, 1), h, any(-0.4, 0.4) * h, h * any(0.25, 0.42), any(-4, -1), any(0.5, 0.78), any(0, 6.28));
        }
        for (double x = from + 1; x < to - 1; x += 4) {
            double h = Math.min(outline[(int) x] + 1, 6.5) * any(0.45, 1) + SUNK;
            stone(x, h, any(-0.5, 0.5) * h, Math.max(h * 0.28, 1), any(-8, -4), any(0.5, 0.8), any(0, 6.28));
        }
    }

    /** Local heights that stand out of their surroundings by two dots at least. */
    private List<Peak> peaks(int from, int to) {
        List<Peak> out = new ArrayList<>();
        for (int x = from; x < to; x++) {
            int h = outline[x], end = x;
            while (end + 1 < to && outline[end + 1] == h) end++;
            if (h > foot(x, -1, from, to) + 1 && h > foot(end, 1, from, to) + 1) out.add(new Peak((x + end) / 2, h));
            x = end;
        }
        return out;
    }

    /** How far down it goes from here before it goes up higher than here. */
    private int foot(int x, int step, int from, int to) {
        int low = outline[x];
        for (int at = x + step; at >= from && at < to; at += step) {
            if (outline[at] > outline[x]) return low;
            low = Math.min(low, outline[at]);
        }
        return 0;
    }

    private int across(int x, int height) {
        int left = x, right = x;
        while (outline[left - 1 & WIDE - 1] >= height && x - left < 20) left--;
        while (outline[right + 1 & WIDE - 1] >= height && right - x < 20) right++;
        return right - left + 1;
    }

    /** A broad low pyramid with two more on its shoulders. */
    private void slope(double x, double h, double half, double lean) {
        stone(x, h, lean, half, -7, 0.93, any(0, 6.28));
        stone(x + half * 0.45, h * 0.72, lean + h * 0.12, half * 0.62, -5.5, 0.93, any(0, 6.28));
        stone(x - half * 0.5, h * 0.6, lean - h * 0.15, half * 0.55, -6, 0.93, any(0, 6.28));
    }

    /**
     * @param x    the middle of its foot
     * @param lean how far its top is to the right of that
     * @param tip  how much of its height is the point
     */
    private void stone(double x, double h, double lean, double half, double depth, double tip, double turn) {
        double back = any(-0.15, 0.15) * h, length = Math.sqrt(lean * lean + h * h + back * back);
        double[] a = {lean / length, h / length, back / length};
        double flat = Math.hypot(a[0], a[1]);
        double[] u = {a[1] / flat, -a[0] / flat, 0};
        double[] v = {a[1] * u[2] - a[2] * u[1], a[2] * u[0] - a[0] * u[2], a[0] * u[1] - a[1] * u[0]};
        double steep = Math.atan2(half, tip * length);
        double[] planes = new double[SIDES * 8];
        for (int i = 0; i < SIDES; i++) {
            double angle = turn + i * 2 * Math.PI / SIDES, room = half * any(0.86, 1.10), reach = length * (1 + any(-0.03, 0.03));
            for (int k = 0; k < 3; k++) {
                double side = u[k] * Math.cos(angle) + v[k] * Math.sin(angle), up = side * Math.cos(steep) + a[k] * Math.sin(steep);
                double foot = k == 0 ? x : k == 1 ? 0 : depth;
                planes[i * 8 + k] = side;
                planes[i * 8 + 3] += side * foot;
                planes[i * 8 + 4 + k] = up;
                planes[i * 8 + 7] += up * (foot + a[k] * reach);
            }
            planes[i * 8 + 3] += room;
        }
        double wide = half * 1.25 / a[1];
        stones.add(new Stone(Math.min(x, x + lean) - wide, Math.max(x, x + lean) + wide, h + 1, planes));
    }

    int lines() { return Math.max(stones.size(), STRIPS); }

    /** COLUMNS by {@link #lines} times four floats. */
    FloatBuffer data() {
        FloatBuffer out = LookKit.floats(COLUMNS * lines() * 4);
        for (int i = 0; i < stones.size(); i++) {
            Stone s = stones.get(i);
            int at = i * COLUMNS * 4;
            for (int k = 0; k < s.planes.length; k++) out.put(at + k, (float) s.planes[k]);
            out.put(at + 48, (float) s.left).put(at + 49, (float) s.right).put(at + 50, (float) s.top);
        }
        for (int strip = 0; strip < STRIPS; strip++) {
            double from = strip * (double) WIDE / STRIPS, to = from + (double) WIDE / STRIPS;
            int first = stones.size(), last = 0;
            for (int i = 0; i < stones.size(); i++) {
                if (stones.get(i).right < from || stones.get(i).left > to) continue;
                first = Math.min(first, i);
                last = i + 1;
            }
            out.put((strip * COLUMNS + 13) * 4, first).put((strip * COLUMNS + 13) * 4 + 1, last);
        }
        return out;
    }
}
