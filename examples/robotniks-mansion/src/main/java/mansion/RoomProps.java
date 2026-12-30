package mansion;

import static mansion.Tug.Phase.*;

/**
 * A roomful of loose objects, in sixteenths of a pixel. The horn blows them
 * out on a flash, draws them in on the pull and knocks them clear on a spin.
 * Ordinary clutter is harmless. Only the pieces a guest deliberately
 * lifts and marks in red can strike the player.
 */
final class RoomProps {
    enum Kind {
        LETTER(7, 2), BOOK(12, 5), HAT(10, 3), RED_HAT(10, 3), CUP(6, 5), POT(12, 6),
        CAKE(12, 5), COG(11, 5), QUILL(7, 2), VASE(15, 6), ROSES(12, 3), BELL(12, 5),
        BRUSH(10, 2), SCROLL(11, 3), SCORE(9, 2), SOCK(9, 2), SPANNER(12, 7), CHART(9, 3);

        final int radius, weight;
        Kind(int radius, int weight) { this.radius = radius; this.weight = weight; }
    }

    static final class Piece {
        Kind kind;
        int homeX, homeY, x, y, angle, impact;
        boolean loose;
        Volley.Shot shot;
        private int slot, fromX, fromY;
        private int px, py, dx, dy, rotation, spin, returnX, returnY, returnAngle;
        private int trip;

        private void place(Kind kind, int x, int y) {
            this.kind = kind;
            homeX = x;
            homeY = y;
            slot = -1;
            shot = null;
            settle();
        }

        private boolean possessed(Tug t) {
            Volley.Shot next = t.phase == DODGE && slot >= 0 && slot < t.volley.count
                    ? t.volley.shots[slot] : null;
            if (next != null && next.active()) {
                if (shot == null) {
                    shot = next;
                    fromX = x;
                    fromY = y;
                    loose = false;
                    trip = impact = 0;
                }
                x = Tug.ease(fromX, shot.x, shot.age, Volley.LIFT);
                y = Tug.ease(fromY, shot.y, shot.age, Volley.LIFT);
                angle = shot.angle;
                return true;
            }
            if (shot != null) {
                // The spell breaks. Give the actual object back to gravity.
                shot = null;
                if (t.phase == SNAG) toss(t.side * 83, 144);
                else toss(x > 240 ? -54 : 54, 61);
                impact = 7;
            }
            return false;
        }

        private void aim(int order) { slot = order; }

        private void settle() {
            loose = false;
            x = homeX;
            y = homeY;
            angle = impact = trip = rotation = 0;
        }

        private void toss(int force, int up) {
            if (!loose) {
                px = x * 16;
                py = y * 16;
                loose = true;
            }
            dx = force;
            dy = -up;
            spin = Integer.signum(force) * (6 + Math.abs(force) / 14);
            impact = 0;
        }

        private void fly(int jet, boolean suction) {
            int pull = jet - x;
            if (suction && Math.abs(pull) < 145 && Math.abs(pull) > 6) {
                int force = kind.weight < 4 ? 3 : 2;
                dx = Math.clamp(dx + Integer.signum(pull) * force, -76, 76);
                if (y > 143 && Math.abs(pull) < 68) dy -= force;
            }
            dy += kind.weight;
            px += dx;
            py += dy;
            rotation = Math.floorMod(rotation + spin, 256);
            angle = rotation >> 4;
            if (px < 22 * 16 || px > 458 * 16) {
                px = Math.clamp(px, 22 * 16, 458 * 16);
                dx = -dx * 2 / 3;
                spin = -spin;
            }
            int ceiling = (34 + kind.radius) * 16;
            if (py < ceiling) {
                py = ceiling;
                dy = Math.abs(dy) / 2;
            }
            int floor = (184 - kind.radius) * 16;
            if (py >= floor) {
                py = floor;
                if (dy > 38) impact = 7;
                dy = dy > 14 ? -dy * 5 / 9 : 0;
                dx = dx * 3 / 4;
                spin = spin * 2 / 3;
            }
            x = px >> 4;
            y = py >> 4;
        }

        private void tidy() {
            if (trip == 0) {
                returnX = x;
                returnY = y;
                returnAngle = angle;
            }
            trip++;
            x = Tug.ease(returnX, homeX, trip, 36);
            y = Tug.ease(returnY, homeY, trip, 36) - trip * (36 - trip) / 6;
            angle = (returnAngle + (32 - returnAngle) * trip / 36) & 15;
            if (trip == 36) settle();
        }

        boolean fromClock() { return homeY == 53 && (kind == Kind.COG || kind == Kind.BELL); }

        boolean returning() { return trip > 0; }
    }

    final Draught wind = new Draught();
    final Dust dust = new Dust();
    final Umbrella umbrella = new Umbrella();
    final Piece[] pieces = new Piece[9];
    int count, rocking, door, hands;
    private int swing, cool;

    RoomProps() {
        for (int i = 0; i < pieces.length; i++) pieces[i] = new Piece();
    }

    private Piece put(Kind kind, int x, int y) {
        Piece p = pieces[count++];
        p.place(kind, x, y);
        return p;
    }

    void set(Room room) {
        dust.set(room);
        wind.clear();
        umbrella.reset();
        count = rocking = swing = door = cool = hands = 0;
        switch (room) {
            case HALL -> {
                put(Kind.LETTER, 103, 123);
                put(Kind.LETTER, 125, 123);
                put(Kind.QUILL, 136, 114);
                put(Kind.COG, 220, 53);
                put(Kind.BELL, 220, 53);
                put(Kind.BOOK, 335, 121).aim(0);
                put(Kind.VASE, 312, 118).aim(2);
                put(Kind.ROSES, 312, 94).aim(1);
            }
            case CLOAK -> {
                put(Kind.HAT, 99, 47);
                put(Kind.RED_HAT, 128, 47);
                put(Kind.HAT, 123, 80);
                put(Kind.RED_HAT, Umbrella.X, Umbrella.HAT).aim(0);
                put(Kind.HAT, 239, 129);
                put(Kind.HAT, 356, 80);
            }
            case TEA -> {
                put(Kind.CUP, 194, 128);
                put(Kind.POT, 231, 122).aim(0);
                put(Kind.CUP, 269, 128);
                put(Kind.BOOK, 331, 57);
            }
            case DINING -> {
                put(Kind.POT, 117, 114).aim(0);
                put(Kind.CUP, 156, 120);
                put(Kind.CAKE, 190, 113);
                put(Kind.BELL, 240, 112);
                put(Kind.CAKE, 301, 113).aim(1);
                put(Kind.CUP, 335, 120);
                put(Kind.VASE, 369, 111);
                put(Kind.ROSES, 369, 87);
            }
            case GALLERY -> {
                put(Kind.BRUSH, 343, 118);
                put(Kind.SCROLL, 370, 119);
                put(Kind.VASE, 149, 156);
                put(Kind.ROSES, 149, 132);
                put(Kind.BRUSH, 233, 151).aim(0);
                put(Kind.LETTER, 214, 159);
            }
            case LIBRARY -> {
                put(Kind.BOOK, 121, 76).aim(0);
                put(Kind.BOOK, 148, 47);
                put(Kind.SCROLL, 112, 132);
                put(Kind.BOOK, 325, 104);
                put(Kind.BOOK, 380, 132);
                put(Kind.LETTER, 234, 137);
                put(Kind.QUILL, 252, 128);
            }
            case MUSIC -> {
                put(Kind.SCORE, 104, 98);
                put(Kind.SCORE, 377, 98);
                put(Kind.SCORE, 224, 95).aim(0);
                put(Kind.SCORE, 242, 95);
                put(Kind.SCORE, 260, 95).aim(1);
                put(Kind.BELL, 186, 95);
                put(Kind.BELL, 294, 95);
            }
            case LAUNDRY -> {
                put(Kind.SOCK, 139, 34);
                put(Kind.SOCK, 271, 39).aim(0);
                put(Kind.SOCK, 327, 36);
                put(Kind.RED_HAT, 222, 111);
                put(Kind.HAT, 258, 112);
                put(Kind.SOCK, 301, 163);
            }
            case BOILER -> {
                put(Kind.SPANNER, 132, 132);
                put(Kind.COG, 141, 156);
                put(Kind.SPANNER, 349, 102);
                put(Kind.POT, 361, 159);
                put(Kind.COG, 206, 158).aim(0);
                put(Kind.COG, 276, 159);
            }
            case TOWER -> {
                put(Kind.CHART, 355, 144);
                put(Kind.SCROLL, 380, 142);
                put(Kind.SPANNER, 293, 142).aim(2);
                put(Kind.COG, 147, 159).aim(0);
                put(Kind.COG, 308, 158);
                put(Kind.BELL, 176, 120);
                put(Kind.BELL, 304, 120).aim(1);
            }
        }
    }

    /** Returns the first audible impact. Limit clatter so the gold cue stays clear. */
    Kind step(Tug t, int clockTick, boolean haunted) {
        int age = t.age, side = t.side;
        wind.step(t, clockTick, haunted);
        boolean calm = t.phase == HIDDEN || t.phase == PEEK;
        boolean pull = t.phase == PULL;
        boolean flash = t.phase == FLASH;
        boolean heave = t.phase == HEAVE;
        boolean kick = pull && (age == 2 || t.tow.kickStarted());
        boolean gust = heave && age == 5 || t.phase == CROSS && age == Tug.TURN || t.phase == SNAG && age == 8;
        boolean pop = t.phase == POP;
        boolean suction = pull && t.braced();
        if (flash && age == 1 || kick) swing += side * 39;
        if (gust || pop && age == 1) swing -= side * 52;
        swing = (swing - rocking / 15) * 15 / 16;
        rocking = Math.clamp(rocking + swing, -192, 192);
        if (calm && swing == 0 && Math.abs(rocking) < 15) rocking = 0;
        door = Math.clamp(door + (calm || pop && age > 41 ? -1 : 1), 0, 7);
        if (flash || suction || gust) hands = (hands - side) & 127;
        if (cool > 0) cool--;
        Kind hit = null;
        for (int i = 0; i < count; i++) {
            Piece p = pieces[i];
            if (p.possessed(t)) continue;
            // Keep this particular hat on the spring until Swoosh lifts
            // it for the throw. After impact it tumbles like the others.
            if (t.stand && p.kind == Kind.RED_HAT && p.slot == 0 && !p.loose) {
                p.y = Umbrella.hatHeight(clockTick);
                p.angle = p.y == p.homeY ? 0 : RoomView.wave(clockTick, 18, 2) & 15;
                continue;
            }
            if (p.impact > 0) p.impact--;
            if (p.returning() || p.loose && (pop && age >= 11 + i * 2 || t.phase == HIDDEN)) {
                p.tidy();
                continue;
            }
            boolean clock = p.fromClock();
            // During the first catch the room still breathes, but the
            // furniture stays put. Nothing else crosses the new line.
            if (t.lesson && !calm && t.phase != DODGE) {
                int rise = t.phase == POP ? Math.max(0, 10 - age) : 5 + RoomView.wave(clockTick + i * 9, 50, 3);
                if (!clock) {
                    p.y = p.homeY - rise;
                    p.angle = 0;
                }
                continue;
            }
            if (!p.loose && !clock) {
                // A small levitation before the shutter opens. Even the china
                // lifts. On release the impulse starts at the floating position.
                int lift = Math.max(0, Math.min(16, age - 15 - i * 2));
                int range = Math.abs(p.x - t.home);
                if (t.phase == HIDDEN && wind.breath > 0 && range < 105 && (i & 1) == 0) {
                    p.y = p.homeY - wind.breath / 12;
                    p.angle = 0;
                } else if (t.phase == PEEK && range < 171) {
                    int height = 19 - p.kind.weight * 2 + RoomView.wave(age + i * 13, 41, 3);
                    p.y = p.homeY - lift * height / 16;
                    p.angle = lift >= 9 && i % 2 == 0 ? (i % 4 == 0 ? 1 : 15) : 0;
                } else if (t.phase != FLASH || age > 20) {
                    p.y = Math.min(p.homeY, p.y + 2);
                    p.angle = 0;
                }
            }
            int delta = p.x - t.nozzle();
            int distance = Math.abs(delta);
            if (clock && !p.loose) {
                if (flash && age == (p.kind == Kind.COG ? 8 : 19))
                    p.toss(p.kind == Kind.COG ? -65 : 56, 28);
            } else if (flash && age == 2 + distance / 14 + i % 4 && distance < 185
                    && (p.kind.weight <= 3 || i % 2 == 0)) {
                p.toss((delta < 0 ? -1 : 1) * (35 + 7 * (i % 4)), 53 + i * 5);
            } else if (gust && distance < 215 || kick && distance < 134 && (p.loose || i % 3 == 1)) {
                int towards = delta < 0 ? 1 : -1;
                int force = gust ? side * (42 + i * 4) : towards * (38 + 5 * (i % 4));
                p.toss(force, (p.kind.weight <= 3 ? 55 : 81) + i * 4);
            } else if (pull && !p.loose && (Math.abs(p.x - t.x) < 48 || distance < 58)) {
                p.toss((delta < 0 ? 1 : -1) * 42, 64);
            }
            if (p.loose) {
                p.fly(t.nozzle(), suction);
                if (p.impact == 7 && p.kind.weight >= 5 && cool == 0 && !t.canHeave()) {
                    hit = p.kind;
                    cool = 24;
                }
            }
        }
        return hit;
    }
}
