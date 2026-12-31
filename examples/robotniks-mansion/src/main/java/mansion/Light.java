package mansion;

import static mansion.Tug.Phase.*;

/** World-space light sources shared by the wall plate, loose objects and dust. */
final class Light {
    private Light() { }

    static int offset(House h) {
        return (h.tug.phase == HIDDEN || h.tug.phase == PEEK ? 30 : 34) + (h.journal.hose() ? 10 : 0);
    }

    static int height(House h) { return h.tug.phase == HIDDEN || h.tug.phase == PEEK ? 166 : 170; }

    static int radius(int d, int length, boolean flash) {
        int width = 9 + d * (flash ? 6 : 3) / 8;
        int arc = length == 165 ? 38 : 28;
        int cap = Math.max(0, d - (length - arc));
        return width - width * cap * cap / (arc * arc);
    }

    static boolean beam(House h, int x, int y) {
        return exposure(h, x, y, 0) > 0;
    }

    /** Cross-section of the lamp in the room. The background uses the
     * widest slice. A mote can pass in front of that slice without lighting. */
    static int exposure(House h, int x, int y, int depth) {
        if (h.arrival.bare() || h.tug.phase != HIDDEN && h.tug.phase != FLASH || h.missTime > 0 || h.lit()) return 0;
        int d = (x - h.x) * h.face - offset(h) + 1;
        int length = h.journal.hose() ? 165 : 114;
        if (d < 0 || d >= length) return 0;
        int sample = Math.min(length - 1, (d & ~3) + 2);
        int radius = radius(sample, length, h.tug.phase == FLASH && h.tug.age < 16);
        int dy = y - (height(h) - sample / 3);
        int r2 = radius * radius;
        int distance = dy * dy + depth * depth;
        return distance >= r2 ? 0 : 30 + (r2 - distance) * 143 / r2;
    }

    static boolean on(House h, int x) {
        if (h.lit()) return true;
        var t = h.tug;
        return t.phase == POP && h.page != House.Page.ENCORE && h.journal.progress(h.place()) + 1 == h.place().end
                && t.age >= 8 && Math.abs(h.x - x) <= (t.age - 8) * 13 + 32;
    }

    static boolean moon(Room room, int x, int y) {
        // The shafts follow the mullions, then angle across the carpet.
        int dx = x - Math.max(0, y - 110) / 2;
        int d = Math.abs(dx - room.moon);
        if (room == Room.DINING) d = Math.min(d, Math.abs(dx - 123));
        if (room == Room.MUSIC) d = Math.min(d, Math.abs(dx - 366));
        return d > 2 && d < 28;
    }

    static boolean flame(Room room, int x, int y) {
        int d = Math.abs(x - room.lamp);
        if (room == Room.DINING || room == Room.LIBRARY || room == Room.MUSIC || room == Room.LAUNDRY)
            d = Math.min(d, Math.abs(x - (480 - room.lamp)));
        return Math.abs(d - 11) + Math.abs(y - room.lampY + 14) < 41;
    }
}
