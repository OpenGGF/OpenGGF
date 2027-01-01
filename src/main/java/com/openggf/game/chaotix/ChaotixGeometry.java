package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.game.chaotix.ChaotixSprites.Actor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.chaotix.ChaotixRaster.WIDTH;

/** Solid lines, convex faces and rotating clock hands in the stage draw list. */
final class ChaotixGeometry {
    private static final int TRIG = 0x7B3C8;
    private static final int RECIPROCAL = 0x7B648;
    private final RomByteReader rom;
    private final ChaotixRaster image;
    private final int fixedBankShift;

    private record Point(int x, int y) {}

    ChaotixGeometry(RomByteReader rom, ChaotixRaster image, int fixedBankShift) {
        this.rom = rom;
        this.image = image;
        this.fixedBankShift = fixedBankShift;
    }

    void draw(Actor actor) throws IOException {
        int[] args = actor.extra();
        if (actor.mode() == 2) {
            line((short) args[0], (short) args[1], (short) actor.scaleX(), (short) actor.scaleY(), actor.sheet());
        } else if (actor.mode() == 3) {
            var points = new ArrayList<Point>();
            for (int i = 0; i < args.length; i += 2) {
                points.add(new Point((short) args[i], (short) args[i + 1]));
            }
            points.add(new Point((short) actor.scaleX(), (short) actor.scaleY()));
            face(points, actor.sheet());
        } else {
            face(project(actor), actor.number());
        }
    }

    // SH2Program+$2E88..$3052. Clip X before Y, then start at the left
    // endpoint. A tie takes the diagonal step. Both endpoints are included.
    void line(int x0, int y0, int x1, int y1, int colour) {
        if (x0 > x1) {
            int x = x0, y = y0;
            x0 = x1;
            y0 = y1;
            x1 = x;
            y1 = y;
        }
        if (x1 < 0 || x0 >= WIDTH) return;
        if (x0 < 0) {
            y0 = y1 + (y0 - y1) * -x1 / (x0 - x1);
            x0 = 0;
        }
        if (x1 >= WIDTH) {
            y1 = y0 + (y1 - y0) * (WIDTH - 1 - x0) / (x1 - x0);
            x1 = WIDTH - 1;
        }
        if (y0 > y1) {
            int x = x0, y = y0;
            x0 = x1;
            y0 = y1;
            x1 = x;
            y1 = y;
        }
        if (y1 < 0 || y0 >= image.height()) return;
        if (y0 < 0) {
            x0 = x1 + (x0 - x1) * -y1 / (y0 - y1);
            y0 = 0;
        }
        if (y1 >= image.height()) {
            x1 = x0 + (x1 - x0) * (image.height() - 1 - y0) / (y1 - y0);
            y1 = image.height() - 1;
        }
        int dx = Math.abs(x1 - x0), dy = y1 - y0;
        int x = Math.min(x0, x1), y = x0 <= x1 ? y0 : y1;
        int sign = x0 <= x1 ? 1 : -1;
        int major = Math.max(dx, dy);
        int minor = Math.min(dx, dy);
        int error = major;
        for (int i = 0; i <= major; i++) {
            image.span(x, x + 1, y, colour);
            error -= 2 * minor;
            if (dx >= dy || error <= 0) x++;
            if (dy > dx || error <= 0) y += sign;
            if (error <= 0) error += 2 * major;
        }
    }

    // SH2Program+$42A0..$4468. These flat shapes rotate about Z at unit
    // depth. Their origins are offsets from (160,112), including on PAL.
    private List<Point> project(Actor actor) throws IOException {
        int[] args = actor.extra();
        int shape = args[0] >>> 8;
        if ((args[0] & 255) != 0 || (args[1] >>> 8) != 0 || actor.scaleY() != 256) {
            throw new IOException("Unsupported non-planar transformation");
        }
        int angle = args[1] & 255;
        int sine = rom.readS16BE(TRIG + angle * 2);
        int cosine = rom.readS16BE(TRIG + (angle + 64) * 2);
        int x = (short) args[2] + 160, y = (short) actor.scaleX() + 112;
        // loc_89F328, loc_89F8D0 and loc_89F9CE initialize each vertex
        // with three immediate words. The title faces use packed X/Y pairs.
        int start = switch (shape) {
            case 5 -> 0x1F328 + fixedBankShift;
            case 6 -> 0x1F8D0 + fixedBankShift;
            case 7 -> 0x1F9CE + fixedBankShift;
            case 8, 9 -> 0x78870 + (shape - 8) * 16;
            default -> throw new IOException("Unknown polygon " + shape);
        };
        int count = shape < 8 ? rom.readU8(start + 3) : 4;
        int step = shape < 8 ? 12 : 4;
        int pos = shape < 8 ? start + 12 : start;
        var points = new ArrayList<Point>();
        for (int i = 0; i < count; i++, pos += step) {
            int dx = rom.readS16BE(pos), dy = rom.readS16BE(pos + (shape < 8 ? 4 : 2));
            points.add(new Point(x + ((dx * cosine - dy * sine) >> 8),
                    y + ((dx * sine + dy * cosine) >> 8)));
        }
        return points;
    }

    // SH2Program+$4858..$4A80 clips against the bottom, top, right and
    // left limits in that order. Edge intersections round toward the next
    // vertex. Bottom is exclusive, the rightmost pixel is inclusive.
    private static List<Point> clip(List<Point> points, boolean vertical, int limit, boolean minimum) {
        if (points.isEmpty()) return points;
        List<Point> result = new ArrayList<>();
        Point a = points.getLast();
        for (Point b : points) {
            int from = vertical ? a.y : a.x;
            int to = vertical ? b.y : b.x;
            boolean in = minimum ? from >= limit : from <= limit;
            boolean next = minimum ? to >= limit : to <= limit;
            if (in != next) {
                int p = vertical ? a.x : a.y;
                int q = vertical ? b.x : b.y;
                int cut = q + (p - q) * (limit - to) / (from - to);
                result.add(vertical ? new Point(cut, limit) : new Point(limit, cut));
            }
            if (next) result.add(b);
            a = b;
        }
        return result;
    }

    // SH2Program+$4630..$4760. Accumulate edges in 8.8 with the ROM's
    // truncated reciprocal and $7F rounding bias. Fill through both edges.
    private void face(List<Point> vertices, int colour) {
        var points = clip(vertices, true, image.height(), false);
        points = clip(points, true, 0, true);
        points = clip(points, false, WIDTH - 1, false);
        points = clip(points, false, 0, true);
        if (points.size() < 3) return;
        int[] edge = new int[image.height()];
        Point previous = points.getLast();
        for (Point point : points) {
            Point a = previous.y < point.y ? previous : point;
            Point b = a == point ? previous : point;
            previous = point;
            int rows = b.y - a.y;
            if (rows == 0) continue;
            int slope = (b.x - a.x) * rom.readU16BE(RECIPROCAL + 2 * rows) >> 6;
            int x = (a.x << 8) + 127;
            for (int row = a.y; row < b.y; row++, x += slope) {
                int now = x >> 8;
                if (edge[row] == 0) {
                    edge[row] = now + 1;
                } else {
                    int other = edge[row] - 1;
                    image.span(Math.min(now, other), Math.max(now, other) + 1, row, colour);
                }
            }
        }
    }
}
