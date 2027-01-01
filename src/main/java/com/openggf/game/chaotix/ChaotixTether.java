package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

/** Terrain contacts of the retail rubber band, evaluated before applying tension. */
final class ChaotixTether {
    record Point(int x, int y) {
        Point translated(int dx, int dy) {
            return new Point((short) (x + dx), (short) (y + dy));
        }
    }
    record Corner(Point point, int turn) {
        Corner translated(int dx, int dy) {
            return new Corner(point.translated(dx, dy), turn);
        }
    }

    // Positions run from player one to player two. A single corner normally occupies
    // the first slot. The game can retain only the second after a change of path.
    record Route(Corner first, Corner second) {
        static final Route STRAIGHT = new Route(null, null);
    }

    record Lengths(int first, int middle, int last) {
        // sub_9286D0 (main.asm:121853-121959) returns $100 if the squared
        // length exceeds a word. Floor each leg before summing in loc_891370.
        private static int distance(Point a, Point b) {
            long dx = (short) (b.x - a.x);
            long dy = (short) (b.y - a.y);
            return Math.min(256, (int) Math.sqrt(dx * dx + dy * dy));
        }

        static Lengths along(Route route, Point a, Point b) {
            if (route.first == null) return new Lengths(distance(a, b), 0, 0);
            Point c = route.first.point;
            if (route.second == null) return new Lengths(distance(a, c), 0, distance(c, b));
            Point d = route.second.point;
            return new Lengths(distance(a, c), distance(c, d), distance(d, b));
        }
    }

    record State(Route route, Lengths lengths) {
        static final State INITIAL = new State(Route.STRAIGHT, new Lengths(0, 0, 0));

        State translated(int dx, int dy) {
            var first = route.first == null ? null : route.first.translated(dx, dy);
            var second = route.second == null ? null : route.second.translated(dx, dy);
            return new State(new Route(first, second), lengths);
        }
    }

    record Player(Point centre, boolean alternate) {}

    @FunctionalInterface
    interface Terrain {
        boolean catches(int x, int y, boolean alternate);
    }

    private final Terrain terrain;
    private final RomByteReader shifts;

    ChaotixTether(Terrain terrain, RomByteReader shifts) {
        this.terrain = terrain;
        this.shifts = shifts;
    }

    static ChaotixTether forStage(ChaotixMap map, RomByteReader rom) {
        return new ChaotixTether(map::catches, rom.window(0x228A34, 32));
    }

    State step(State prior, Player a, Player b, int partnerRoutine, boolean armed, boolean active) {
        // loc_891296 / loc_8912AC. The game disarms contact with the terrain
        // while the partner is being recalled. The measured lengths stay live.
        if (partnerRoutine == 0x1A || !active || !armed) {
            return new State(new Route(null, prior.route.second), prior.lengths);
        }
        Route route = update(prior.route, a.centre, a.alternate, b.centre, b.alternate);
        return new State(route, Lengths.along(route, a.centre, b.centre));
    }

    // sub_928780 (main.asm:121965-122106). Follow the two slots in their original
    // order. On different paths loc_928820 clears only the first slot.
    Route update(Route prior, Point a, boolean pathA, Point b, boolean pathB) {
        if (pathA != pathB) return new Route(null, prior.second);
        if (prior.first == null && prior.second != null) {
            return new Route(null, single(prior.second, a, b, pathA).first);
        }
        if (prior.second == null) return single(prior.first, a, b, pathA);

        // loc_92898A tests the first turn against the second corner, then the
        // second against the first. Losing one immediately rechecks both free legs.
        if (!holds(prior.first, a, prior.second.point)) {
            return extend(prior.second, a, b, pathA);
        }
        if (!holds(prior.second, prior.first.point, b)) {
            return extend(prior.first, a, b, pathA);
        }
        return prior;
    }

    private Route single(Corner existing, Point a, Point b, boolean alternate) {
        // loc_928830 leaves a corner belonging to an enemy alone.
        if (existing != null && existing.turn == 0x454E) return new Route(existing, null);
        if (existing != null && holds(existing, a, b)) return extend(existing, a, b, alternate);
        return new Route(find(a, b, alternate), null);
    }

    private Route extend(Corner current, Point a, Point b, boolean alternate) {
        // loc_92888A tries the player-one side first. loc_92889E walks from
        // player two *towards* the corner but assigns the sign in route order.
        Point c = current.point;
        Corner earlier = find(a, c, alternate);
        if (earlier != null) return new Route(earlier, current);
        Point later = contact(b, c, alternate);
        return new Route(current, corner(c, b, later));
    }

    private Corner find(Point a, Point b, boolean alternate) {
        return corner(a, b, contact(a, b, alternate));
    }

    private static boolean holds(Corner c, Point a, Point b) {
        return turn(a, b, c.point) == c.turn;
    }

    private static Corner corner(Point a, Point b, Point c) {
        if (c == null || c.x == 0) return null;
        int sign = turn(a, b, c);
        return sign == 0 ? null : new Corner(c, sign);
    }

    private static int turn(Point a, Point b, Point c) {
        int cross = (short) (b.x - a.x) * (short) (c.y - b.y)
                - (short) (b.y - a.y) * (short) (c.x - b.x);
        return cross >= 0x60 ? 1 : cross <= -0x60 ? -1 : 0;
    }

    // sub_928A54 (main.asm:122331-122452). Sample in 16.16 including the far
    // endpoint. Arithmetic shifts matter for a negative fractional step.
    private Point contact(Point a, Point b, boolean alternate) {
        int dx = (short) (b.x - a.x);
        int dy = (short) (b.y - a.y);
        int bucket = Math.max(Math.abs(dx), Math.abs(dy)) >>> 4;
        if (bucket == 0) return null;
        if (bucket >= shifts.size()) throw new IllegalArgumentException("Tether exceeds subdivision table");
        int shift = shifts.readU8(bucket);
        int stepX = (dx << 16) >> shift;
        int stepY = (dy << 16) >> shift;
        boolean descending = (dx ^ dy) >= 0;
        for (int i = 1; i <= 1 << shift; i++) {
            int x = a.x + ((stepX * i) >> 16);
            int y = a.y + ((stepY * i) >> 16);
            if (!terrain.catches(x, y, alternate)) continue;
            boolean right = terrain.catches(x + 16, y, alternate);
            boolean vertical = terrain.catches(x, y + (descending ? 16 : -16), alternate);
            if (right == vertical) continue;
            return new Point(right ? x & ~15 : x | 15, right == descending ? y | 15 : y & ~15);
        }
        return null;
    }
}
