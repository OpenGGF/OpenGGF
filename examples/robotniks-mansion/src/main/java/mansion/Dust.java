package mansion;

import static mansion.Tug.Phase.*;

/**
 * A roomful of air, in 32nds of a pixel on all three axes. Positive Z is
 * towards the viewer. Walk through it, kick some off the rug, light a slice
 * with the lamp. Exposure travels with the mote as the light passes.
 */
final class Dust {
    private static final int DEPTH = 48 * 32;
    static final int FLOATING = 272, TOTAL = FLOATING + 52;
    static final int BACK = 0, MIDDLE = 1, FRONT = 2;
    static final int BLUE = 0, GOLD = 1, VIOLET = 2;
    static final class Mote {
        int x, y, z, life, light, hue, glint;
        private int dx, dy, dz;

        int layer() { return z < -16 * 32 ? BACK : z > 20 * 32 ? FRONT : MIDDLE; }

        // A small perspective shift around the middle of the viewport.
        // Project at subpixel precision so a slow pan never snaps a layer.
        int project(int position, int centre) {
            int delta = position - centre * 32;
            return centre + ((delta + ((delta * z) >> 14) + 16) >> 5);
        }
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

    private void scatter(Mote p, Room room, int i) {
        // Fill the side bays too. A pan must reveal air already moving.
        // Dust is thickest over the runner, along the path worn by feet.
        int x = i < 16 ? room.moon - 25 + pick(64) : i < 224 ? ((i - 16) * 480 + pick(480)) / 208
                : (i % 2 == 0 ? -160 : 480) + pick(160);
        boolean rug = i >= 16 && i < 224 && i % 2 == 0;
        int reach = rug ? DEPTH / 3 : DEPTH;
        p.x = x << 5;
        p.y = (rug ? 85 + pick(96) : 34 + pick(147)) << 5;
        p.z = pick(2 * reach) - reach;
        p.dx = p.dy = p.dz = p.glint = 0;
        p.light = 20;
        p.hue = VIOLET;
    }

    void set(Room room) {
        seed = 521 + room.ordinal();
        next = FLOATING;
        previous = -1;
        for (int i = 0; i < TOTAL; i++) {
            Mote p = motes[i];
            p.life = i < FLOATING ? 1 : 0;
            if (i < FLOATING) scatter(p, room, i);
        }
    }

    private void lift(int x, int y, int drift, int amount) {
        for (int i = 0; i < amount; i++) {
            Mote p = motes[next];
            next = next == TOTAL - 1 ? FLOATING : next + 1;
            p.x = (x - 7 + pick(15)) << 5;
            p.y = (y - pick(6)) << 5;
            p.z = pick(18 * 32) - 9 * 32;
            p.dx = drift * (4 + pick(23)) + pick(28) - 14;
            p.dy = -24 - pick(66);
            p.dz = pick(49) - 24;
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
        boolean suction = t.phase == PULL || t.phase == SIP || t.phase == SNAG;
        if (move != 0 && time % 3 == 0) {
            int sign = Integer.signum(move);
            lift(h.x - sign * 9, 182, -sign, Math.abs(move) > 2 ? 2 : 1);
        }
        if (blast) lift(jet, 169, h.face, 6);
        if (t.phase == SNAG && t.age == 4) {
            lift(Umbrella.X, 167, -1, 5);
            lift(Umbrella.X, 167, 1, 5);
        }
        if (room == Room.HALL && t.phase == FLASH && t.age == 7) lift(220, 65, -1, 5);
        for (int i = 0; i < h.props.count; i++) {
            var p = h.props.pieces[i];
            if (p.impact == 7) lift(p.x, 182, p.x > jet ? 1 : -1, 2);
        }
        for (int i = 0; i < TOTAL; i++) {
            Mote p = motes[i];
            if (p.life == 0) continue;
            boolean floating = i < FLOATING;
            int x = p.x >> 5, y = p.y >> 5, z = p.z >> 5;
            int u = jet - x, v = 167 - y;
            int range = Math.abs(u) + Math.abs(v) + Math.abs(z);
            if (blast && range < 125) {
                p.dx -= u / 2;
                p.dy -= v / 2;
                p.dz += z;
            }
            if (wind.breath > 16 && Math.abs(t.home - x) < 61 && Math.abs(z) < 21 && y > 80) {
                p.dx += Integer.signum(t.home - x);
                p.dy -= 2;
            }
            if (wind.strength > 0 && (range > 121 || !suction)) {
                p.dx += wind.windAt(x + z) / 4;
                p.dy += RoomView.wave(time + i * 5, 32, wind.strength / 5);
                p.dz += RoomView.wave(time + x, 38, wind.strength / 8);
            }
            if (suction && range <= 8) {
                if (floating) scatter(p, room, i);
                else p.life = 0;
                continue;
            }
            if (suction && range < 145) {
                p.dx += (u + h.face * v) / 18;
                p.dy += (v - h.face * u) / 19;
                p.dz -= z / 7;
            }
            if (Math.abs(x - h.x) < 28 && Math.abs(z) < 26 && y > 123 && move != 0) {
                p.dx += move * 2;
                p.dy -= Math.abs(move) * 2;
                p.dz += z < 0 ? -Math.abs(move) : Math.abs(move);
            }
            p.dx = Math.clamp(p.dx * 31 / 32, -84, 84);
            p.dy = Math.clamp(p.dy * 31 / 32, -84, 84);
            p.dz = Math.clamp(p.dz * 31 / 32, -44, 44);
            p.x += p.dx + RoomView.wave(time + i * 13, 137 + i % 31, 6);
            // A slow eddy keeps the suspended dust circulating even if
            // the player stays put. Only the heavier flecks settle.
            int drift = floating ? RoomView.wave(time + i * 89, 671, 3) : 4;
            p.y += p.dy + drift + RoomView.wave(time + i * 41, 97 + i % 49, 4);
            p.z += p.dz + RoomView.wave(time + i * 17, 153 + i % 57, 6);
            if (Math.abs(p.z) > DEPTH) {
                p.z = Integer.signum(p.z) * DEPTH;
                p.dz = -Integer.signum(p.z) * 15;
            }
            if (floating) {
                if (p.y < 32 * 32 || p.x < -160 * 32 || p.x >= 640 * 32 || p.y > 184 * 32) {
                    scatter(p, room, i);
                    continue;
                }
            } else if (--p.life == 0 || p.y >= 185 * 32 || p.y < 31 * 32) {
                p.life = 0;
                continue;
            }
            x = p.x >> 5;
            y = p.y >> 5;
            z = p.z >> 5;
            boolean on = Light.on(h, x);
            int beam = Light.exposure(h, x, y, z);
            boolean moon = Light.moon(room, x - z / 4, y) && z < 30;
            boolean warm = on && z < 25 && Light.flame(room, x, y);
            boolean charged = wind.strength > 0 && Math.abs(t.x - x) + Math.abs(t.y - y) + Math.abs(z) < 88;
            int ambient = warm ? 160 : charged ? 145 : moon ? 122 - z / 2 : on ? 66 : 39 + wind.strength / 2;
            int energy = Math.max(beam, ambient);
            if (energy >= p.light - 3) {
                if (p.light < 105 && energy >= 105 && i % 4 == 0) p.glint = 8;
                p.hue = beam > ambient || warm || charged && t.canHeave() ? GOLD : moon || charged ? BLUE : VIOLET;
            }
            if (p.glint > 0) p.glint--;
            p.light = Math.max(energy, p.light - 3);
            if (!floating) p.light = Math.min(p.light, 3 * p.life);
        }
    }
}
