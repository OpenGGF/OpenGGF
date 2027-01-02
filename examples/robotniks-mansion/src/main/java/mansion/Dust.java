package mansion;

import static mansion.Tug.Phase.*;

/**
 * Dust lives in room coordinates. Slow motes stay airborne. The rest start at
 * the rug, the clock or a landing object and settle over several seconds.
 * Light decays at the last position, so turning away leaves a short glimmer.
 */
final class Dust {
    static final int FLOATING = 56, TOTAL = FLOATING + 52;
    static final int BLUE = 0, GOLD = 1, VIOLET = 2;
    static final class Mote {
        int x, y, life, light, hue, glint;
        private int dx, dy;
    }
    final Mote[] motes = new Mote[TOTAL];
    private int seed, next, previous;

    Dust() {
        for (int i = 0; i < TOTAL; i++) motes[i] = new Mote();
    }

    private int pick(int n) {
        seed = seed * 1664525 + 1013904223;
        return (seed >>> 2) % n;
    }

    void set(Room room) {
        seed = 521 + room.ordinal();
        next = FLOATING;
        previous = -1;
        for (int i = 0; i < TOTAL; i++) {
            Mote p = motes[i];
            p.x = (i < 10 ? room.moon - 25 + pick(64) : pick(480)) << 5;
            p.y = (34 + pick(147)) << 5;
            p.dx = p.dy = p.glint = 0;
            p.life = i < FLOATING ? 1 : 0;
            p.light = 20;
            p.hue = VIOLET;
        }
    }

    private void lift(int x, int y, int drift, int amount) {
        for (int i = 0; i < amount; i++) {
            Mote p = motes[next];
            next = next == TOTAL - 1 ? FLOATING : next + 1;
            p.x = (x - 7 + pick(15)) << 5;
            p.y = (y - pick(6)) << 5;
            p.dx = drift * (4 + pick(23)) + pick(28) - 14;
            p.dy = -24 - pick(66);
            p.life = 140 + pick(128);
            p.hue = VIOLET;
            p.light = 116;
            p.glint = 0;
        }
    }

    void step(House h) {
        Tug t = h.tug;
        Room room = h.place();
        int move = previous < 0 ? 0 : h.x - previous;
        previous = h.x;
        int time = h.clock;
        Draught wind = h.props.wind;
        int jet = h.x + h.face * Light.offset(h);
        boolean blast = t.phase == FLASH && t.age == 1 || t.phase == HEAVE && t.age == 5;
        boolean suction = t.phase == PULL || t.phase == SIP;
        if (move != 0 && time % 3 == 0) {
            int sign = Integer.signum(move);
            lift(h.x - sign * 9, 182, -sign, Math.abs(move) > 2 ? 2 : 1);
        }
        if (blast) lift(jet, 169, h.face, 6);
        if (room == Room.HALL && t.phase == FLASH && t.age == 7) lift(220, 65, -1, 5);
        for (int i = 0; i < h.props.count; i++) {
            var p = h.props.pieces[i];
            if (p.impact == 7) lift(p.x, 182, p.x > jet ? 1 : -1, 2);
        }
        for (int i = 0; i < TOTAL; i++) {
            Mote p = motes[i];
            if (p.life == 0) continue;
            boolean floating = i < FLOATING;
            int x = p.x >> 5, y = p.y >> 5;
            int u = jet - x, v = 167 - y;
            int range = Math.abs(u) + Math.abs(v);
            if (blast && range < 125) {
                p.dx -= u / 2;
                p.dy -= v / 2;
            }
            if (wind.breath > 16 && Math.abs(t.home - x) < 61 && y > 80) {
                p.dx += Integer.signum(t.home - x);
                p.dy -= 2;
            }
            if (wind.strength > 0 && (range > 121 || !suction)) {
                p.dx += wind.windAt(x) / 4;
                p.dy += RoomView.wave(time + i * 5, 32, wind.strength / 5);
            }
            if (suction && range < 145 && range > 8) {
                p.dx += (u + h.face * v) / 18;
                p.dy += (v - h.face * u) / 19;
            }
            if (Math.abs(x - h.x) < 28 && y > 123 && move != 0) {
                p.dx += move * 2;
                p.dy -= Math.abs(move) * 2;
            }
            p.dx = Math.clamp(p.dx * 31 / 32, -84, 84);
            p.dy = Math.clamp(p.dy * 31 / 32, -84, 84);
            int sway = Math.abs(((time + i * 13) & 127) - 64) / 4 - 8;
            p.x += p.dx + sway;
            p.y += p.dy + (floating ? -2 : 4) + (i % 2 == 0 ? sway : -sway) / 2;
            if (floating) {
                if (p.y < 32 * 32 || p.x < 0 || p.x >= 480 * 32 || p.y > 184 * 32) {
                    p.x = pick(480) << 5;
                    p.y = (171 + pick(13)) << 5;
                    p.dx = p.dy = p.light = 0;
                }
            } else if (--p.life == 0 || p.y >= 185 * 32 || p.y < 31 * 32) {
                p.life = 0;
                continue;
            }
            x = p.x >> 5;
            y = p.y >> 5;
            boolean on = Light.on(h, x);
            boolean beam = Light.beam(h, x, y);
            boolean moon = Light.moon(room, x, y);
            boolean warm = on && Light.flame(room, x, y);
            boolean charged = wind.strength > 0 && Math.abs(t.x - x) + Math.abs(t.y - y) < 88;
            int energy = beam || warm ? 160 : charged ? 147 : moon ? 129 : on ? 66 : 32 + wind.strength;
            if (energy > p.light) {
                if (p.light < 75 && energy >= 120 && i % 4 == 0) p.glint = 8;
                p.hue = beam || warm || charged && t.canHeave() ? GOLD : moon || charged ? BLUE : VIOLET;
            }
            if (p.glint > 0) p.glint--;
            p.light = Math.max(energy, p.light - 3);
            if (!floating) p.light = Math.min(p.light, 3 * p.life);
        }
    }
}
