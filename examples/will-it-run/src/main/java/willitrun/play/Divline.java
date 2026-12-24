// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.div;
import static willitrun.core.Fixed.mul;
import static willitrun.world.Defs.*;

import willitrun.world.Line;

/** A trace or partition line: divline_t and the side tests of p_maputl.c. Sides are 0 (front) and 1 (back). */
final class Divline {
    int x, y, dx, dy;

    void set(int x, int y, int dx, int dy) {
        this.x = x;
        this.y = y;
        this.dx = dx;
        this.dy = dy;
    }

    /** P_PointOnDivlineSide. */
    int side(int px, int py) {
        if (dx == 0) return (px <= x ? dy > 0 : dy < 0) ? 1 : 0;
        if (dy == 0) return (py <= y ? dx < 0 : dx > 0) ? 1 : 0;
        int ox = px - x, oy = py - y;
        if ((dy ^ dx ^ ox ^ oy) < 0) return (dy ^ ox) < 0 ? 1 : 0;
        return mul(oy >> 8, dx >> 8) < mul(dy >> 8, ox >> 8) ? 0 : 1;
    }

    /** P_InterceptVector: how far along this line {@code other} crosses it, in fixed point. */
    int intercept(Divline other) {
        int den = mul(other.dy >> 8, dx) - mul(other.dx >> 8, dy);
        if (den == 0) return 0;
        int num = mul((other.x - x) >> 8, other.dy) + mul((y - other.y) >> 8, other.dx);
        return div(num, den);
    }

    /** P_PointOnLineSide. */
    static int side(int x, int y, Line line) {
        if (line.dx == 0) return (x <= line.v1.x ? line.dy > 0 : line.dy < 0) ? 1 : 0;
        if (line.dy == 0) return (y <= line.v1.y ? line.dx < 0 : line.dx > 0) ? 1 : 0;
        int left = mul(line.dy >> 16, x - line.v1.x);
        int right = mul(y - line.v1.y, line.dx >> 16);
        return right < left ? 0 : 1;
    }

    /** P_BoxOnLineSide: -1 when the box straddles the (endless) line. */
    static int boxSide(int[] box, Line line) {
        int a, b;
        switch (line.slopetype) {
            case ST_HORIZONTAL -> {
                a = box[BOXTOP] > line.v1.y ? 1 : 0;
                b = box[BOXBOTTOM] > line.v1.y ? 1 : 0;
                if (line.dx < 0) { a ^= 1; b ^= 1; }
            }
            case ST_VERTICAL -> {
                a = box[BOXRIGHT] < line.v1.x ? 1 : 0;
                b = box[BOXLEFT] < line.v1.x ? 1 : 0;
                if (line.dy < 0) { a ^= 1; b ^= 1; }
            }
            case ST_POSITIVE -> {
                a = side(box[BOXLEFT], box[BOXTOP], line);
                b = side(box[BOXRIGHT], box[BOXBOTTOM], line);
            }
            default -> {
                a = side(box[BOXRIGHT], box[BOXTOP], line);
                b = side(box[BOXLEFT], box[BOXBOTTOM], line);
            }
        }
        return a == b ? a : -1;
    }
}
