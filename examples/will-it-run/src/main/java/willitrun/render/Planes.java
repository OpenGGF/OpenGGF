// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import java.util.Arrays;
import willitrun.core.Fixed;

/** r_plane.c: floors, ceilings and sky. Walls mark the columns each plane covers; the rows are drawn afterwards. */
final class Planes {
    /** One floor or ceiling height, picture and light, and the rows it covers in each column. */
    static final class Plane {
        int height, flat, light, first, last;
        /** Rows by column + 1, leaving a column to spare on both sides; NONE in {@code top} means not covered. */
        char[] top, bottom;

        void mark(int x, int from, int to) {
            top[x + 1] = (char) from;
            bottom[x + 1] = (char) to;
        }
    }

    private static final char NONE = 0xffff;

    private final View view;
    private final Textures textures;
    private Plane[] planes = new Plane[128];
    private int count;
    /** By row: where the span being gathered starts, and the distance worked out for the plane being drawn. */
    private int[] spanStart = {}, knownHeight = {}, distance = {}, uStep = {}, vStep = {};
    private int uScale, vScale;

    Planes(View view, Textures textures) {
        this.view = view;
        this.textures = textures;
    }

    void resize() {
        spanStart = new int[view.height];
        knownHeight = new int[view.height];
        distance = new int[view.height];
        uStep = new int[view.height];
        vStep = new int[view.height];
        for (Plane p : planes) {
            if (p == null) continue;
            p.top = new char[view.width + 2];
            p.bottom = new char[view.width + 2];
        }
        count = 0;
    }

    /** R_ClearPlanes. */
    void clear() {
        count = 0;
        Arrays.fill(knownHeight, 0);
        int right = view.angle - Fixed.ANG90;
        uScale = Fixed.div(view.tables.cos(right), view.focal << 16);
        vScale = -Fixed.div(view.tables.sin(right), view.focal << 16);
    }

    /** R_FindPlane. */
    Plane find(int height, int flat, int light) {
        if (flat == textures.skyFlat()) height = light = 0;
        for (int i = 0; i < count; i++) {
            Plane p = planes[i];
            if (height == p.height && flat == p.flat && light == p.light) return p;
        }
        return add(height, flat, light, view.width, -1);
    }

    private Plane add(int height, int flat, int light, int first, int last) {
        if (count == planes.length) planes = Arrays.copyOf(planes, count * 2);
        Plane p = planes[count];
        if (p == null) {
            p = planes[count] = new Plane();
            p.top = new char[view.width + 2];
            p.bottom = new char[view.width + 2];
        }
        count++;
        p.height = height;
        p.flat = flat;
        p.light = light;
        p.first = first;
        p.last = last;
        Arrays.fill(p.top, NONE);
        return p;
    }

    /** R_CheckPlane: the plane itself, or a copy when these columns already hold part of it. */
    Plane extend(Plane p, int start, int stop) {
        int until = Math.min(stop, p.last);
        for (int x = Math.max(start, p.first); x <= until; x++)
            if (p.top[x + 1] != NONE) return add(p.height, p.flat, p.light, start, stop);
        p.first = Math.min(start, p.first);
        p.last = Math.max(stop, p.last);
        return p;
    }

    /** R_DrawPlanes. */
    void draw() {
        for (int i = 0; i < count; i++) {
            Plane p = planes[i];
            if (p.first > p.last) continue;
            if (p.flat == textures.skyFlat()) drawSky(p);
            else drawFlat(p);
        }
    }

    /** The sky ignores light, even the inverted colours of an invulnerable player. */
    private void drawSky(Plane p) {
        byte[] sky = textures.walls(view.skyTexture);
        int mask = textures.widthMask(view.skyTexture);
        for (int x = p.first; x <= p.last; x++) {
            int top = p.top[x + 1];
            if (top == NONE) continue;
            int column = view.angle + view.xToAngle[x] >>> 22 & mask;
            view.canvas.column(x, top, p.bottom[x + 1], sky, column << Textures.COLUMN_SHIFT, view.skyMiddle,
                    view.flatStep, 0);
        }
    }

    /** Turns columns into rows (R_MakeSpans): a row's span ends where the next column no longer covers it. */
    private void drawFlat(Plane p) {
        byte[] pixels = textures.flatPixels(textures.flatTranslation()[p.flat]);
        int height = Math.abs(p.height - view.z);
        int[] lights = view.distanceLight[view.light(p.light)];
        int[] start = spanStart;
        char[] top = p.top, bottom = p.bottom;
        top[p.first] = top[p.last + 2] = NONE;
        for (int x = p.first; x <= p.last + 1; x++) {
            int oldTop = top[x], oldBottom = bottom[x], newTop = top[x + 1], newBottom = bottom[x + 1];
            for (; oldTop < newTop && oldTop <= oldBottom; oldTop++) row(oldTop, start[oldTop], x - 1, pixels, height, lights);
            for (; oldBottom > newBottom && oldBottom >= oldTop; oldBottom--)
                row(oldBottom, start[oldBottom], x - 1, pixels, height, lights);
            for (; newTop < oldTop && newTop <= newBottom; newTop++) start[newTop] = x;
            for (; newBottom > oldBottom && newBottom >= newTop; newBottom--) start[newBottom] = x;
        }
    }

    /** R_MapPlane. */
    private void row(int y, int x1, int x2, byte[] pixels, int height, int[] lights) {
        if (height != knownHeight[y]) {
            knownHeight[y] = height;
            distance[y] = Fixed.mul(height, view.rowSlope[y]);
            uStep[y] = Fixed.mul(distance[y], uScale);
            vStep[y] = Fixed.mul(distance[y], vScale);
        }
        int away = distance[y];
        int length = Fixed.mul(away, view.columnStretch[x1]);
        int angle = view.angle + view.xToAngle[x1];
        int u = view.x + Fixed.mul(view.tables.cos(angle), length);
        int v = -view.y - Fixed.mul(view.tables.sin(angle), length);
        int light = view.fixedLight >= 0 ? view.fixedLight : lights[Math.min(away >>> 20, View.DISTANCE_LIGHTS - 1)];
        view.canvas.span(y, x1, x2, pixels, u, v, uStep[y], vStep[y], light);
    }
}
