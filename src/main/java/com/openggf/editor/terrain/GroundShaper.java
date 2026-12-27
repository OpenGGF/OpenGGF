package com.openggf.editor.terrain;

import com.openggf.editor.terrain.GroundKit.Side;
import com.openggf.editor.terrain.GroundKit.Slope;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.editor.terrain.GroundKit.EMPTY;

/**
 * Works out what every cell of an area should show when ground is where a {@link Site} says it is.
 * A cell depends only on the ground a few cells around it and, near a step, on the slope that fits there.
 */
final class GroundShaper {
    /** The level as it should become. */
    interface Site {
        boolean ground(int x, int y);
        /** Nothing stands here, or only what an earlier stroke hung over an edge, so a slope may use the place. */
        boolean free(int x, int y);
        /** Steps between cells drawn with slopes become slopes. */
        boolean gentle(int x, int y);
        /** Whether everything here is up to the brush. */
        default boolean drawn(int x, int y) { return true; }
    }

    /** What a cell is for: two cells with the same job next to the same edges need no change. */
    private enum Job { FILL, SURFACE, UNDERSIDE, WALL, OUTER_TOP, OUTER_BOTTOM, INNER_TOP, INNER_BOTTOM, SLOPE, NOTHING }

    private record Role(Job job, boolean right, int column, int row, int in, int deep) {
        /** The same job seen from the edge, without where in the level that is. */
        int code() { return job.ordinal() << 16 | (right ? 1 << 15 : 0) | (in + 1) << 8 | deep + 1; }
    }

    private static final Role FILL = new Role(Job.FILL, false, 0, 0, 0, 0), NOTHING = new Role(Job.NOTHING, false, 0, 0, 0, 0);
    /** How far a change can be seen: a slope beside it may no longer have the room it had. */
    static final int REACH_X = GroundKit.LONGEST_SLOPE + 20, REACH_Y = 32;
    private static final int TALLEST = 16;

    private final GroundKit kit;
    private final Site site;
    final int x0, y0, x1, y1;
    private final int left, top, width, height;
    private final boolean[] ground;
    private final List<Slope> slopes = new ArrayList<>();
    /** Blocks of the map that lie deep enough inside to show something else there, as far as anybody asked. */
    private final Map<Long, Boolean> deep = new HashMap<>();

    /** Shapes the area from {@code x0, y0} to just before {@code x1, y1}. */
    GroundShaper(GroundKit kit, Site site, int x0, int y0, int x1, int y1) {
        this.kit = kit;
        this.site = site;
        this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1;
        left = x0 - REACH_X;
        top = y0 - REACH_Y;
        width = x1 - x0 + 2 * REACH_X;
        height = y1 - y0 + 2 * REACH_Y;
        ground = new boolean[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) ground[y * width + x] = site.ground(left + x, top + y);
        placeSlopes();
    }

    private boolean ground(int x, int y) {
        int cx = Math.clamp(x - left, 0, width - 1), cy = Math.clamp(y - top, 0, height - 1);
        return ground[cy * width + cx];
    }

    /** Whether ground is here once slopes have taken their place. */
    boolean filled(int x, int y) { return ground(x, y); }

    /** Whether a slope covers this cell. */
    boolean sloped(int x, int y) { return slopeAt(x, y) != null; }

    private Slope slopeAt(int x, int y) {
        for (Slope slope : slopes) if (slope.covers(x, y)) return slope;
        return null;
    }

    /** The word for a cell, or {@link GroundKit#EMPTY} where nothing should be. */
    int word(int x, int y) {
        Slope slope = slopeAt(x, y);
        if (slope != null) {
            return ground(x, y) && shell(x, y) ? kit.solid(slope.at(x, y)) : slope.at(x, y);
        }
        if (ground(x, y)) {
            Role role = role(x, y);
            int side = kit.act().side, bx = Math.floorDiv(x, side), by = Math.floorDiv(y, side);
            int[] other = role.job == Job.FILL ? kit.instead(bx, by) : null;
            if (other != null && deep.computeIfAbsent((long) by << 32 | bx & 0xFFFFFFFFL, ignored -> deep(bx * side, by * side, side)))
                return other[(y - by * side) * side + x - bx * side];
            int word = word(role, x, y);
            return shell(x, y) ? kit.solid(word) : word;
        }
        // What grows on the ground below.
        return ground(x, y + 1) && slopeAt(x, y + 1) == null ? growing(role(x, y + 1), x, y) : EMPTY;
    }

    /** Whether a whole block is nothing but the inside of drawn ground. */
    private boolean deep(int x, int y, int side) {
        for (int cy = y; cy < y + side; cy++) for (int cx = x; cx < x + side; cx++)
            if (!ground(cx, cy) || shell(cx, cy) || slopeAt(cx, cy) != null || role(cx, cy).job != Job.FILL || !site.drawn(cx, cy)) return false;
        return true;
    }

    private boolean open(int x, int y) { return !ground(x, y); }

    /** The outer two cells of the ground carry the player, however fast they arrive; zones often leave the inside hollow. */
    private boolean shell(int x, int y) {
        for (int i = 1; i <= 2; i++) if (open(x, y - i) || open(x, y + i) || open(x - i, y) || open(x + i, y)) return true;
        return false;
    }

    /** Tells whether a cell's place in the ground is another one in {@code before}. */
    boolean changedSince(GroundShaper before, int x, int y) { return code(x, y) != before.code(x, y); }

    private int code(int x, int y) {
        if (slopeAt(x, y) != null) return Job.SLOPE.ordinal() << 16;
        return ground(x, y) ? role(x, y).code() : NOTHING.code();
    }

    private int growing(Role role, int x, int y) {
        if (role.job != Job.SURFACE && role.job != Job.OUTER_TOP) return EMPTY;
        return word(new Role(role.job, role.right, role.column, role.row, role.in, -1), x, y);
    }

    private int word(Role role, int x, int y) {
        Side side = kit.side(role.right);
        return switch (role.job) {
            case SURFACE -> kit.surface(role.row, x, role.deep);
            case UNDERSIDE -> kit.underside(role.row, x, role.deep);
            case WALL -> side.wall(role.column, role.in, y);
            case OUTER_TOP -> side.outerTop(role.column, role.row, role.in, role.deep);
            case OUTER_BOTTOM -> side.outerBottom(role.column, role.row, role.in, role.deep);
            case INNER_TOP -> side.innerTop(role.column, role.row, role.in, role.deep);
            case INNER_BOTTOM -> side.innerBottom(role.column, role.row, role.in, role.deep);
            case FILL -> kit.fill(x, y);
            case SLOPE, NOTHING -> EMPTY;
        };
    }

    /** Cells of ground between here and the open in one direction, or {@code limit} when it is further. */
    private int run(int x, int y, int dx, int dy, int limit) {
        for (int i = 0; i < limit; i++) if (open(x + (i + 1) * dx, y + (i + 1) * dy)) return i;
        return limit;
    }

    private Role role(int x, int y) {
        int depth = kit.depth(), soffit = kit.soffit(), wall = kit.wall();
        int up = run(x, y, 0, -1, depth), down = run(x, y, 0, 1, soffit), west = run(x, y, -1, 0, wall), east = run(x, y, 1, 0, wall);
        boolean surface = up < depth, underside = down < soffit && !(surface && up <= down);
        // Thin ground keeps its whole surface unless the act has something else to show at the lower edge.
        if (underside && surface && !kit.hasUnderside(y + down)) underside = false;
        if (underside) surface = false;
        boolean right = east < west;
        int in = Math.min(east, west), column = right ? x + east : x - west;
        if (in < wall) {
            int out = right ? column + 1 : column - 1;
            if (surface && ground(column, y - up) && open(column, y - up - 1) && open(out, y - up))
                return inner(x, y, new Role(Job.OUTER_TOP, right, column, y - up, in, up), Math.min(in, up));
            if (underside && ground(column, y + down) && open(column, y + down + 1) && open(out, y + down))
                return inner(x, y, new Role(Job.OUTER_BOTTOM, right, column, y + down, in, down), Math.min(in, down));
            if (!surface && !underside || in < (surface ? up : down)) return inner(x, y, new Role(Job.WALL, right, column, 0, in, 0), in);
        }
        if (surface) return inner(x, y, new Role(Job.SURFACE, false, 0, y - up, 0, up), up);
        if (underside) return inner(x, y, new Role(Job.UNDERSIDE, false, 0, y + down, 0, down), down);
        return inner(x, y, FILL, Integer.MAX_VALUE - 2);
    }

    /** The nearest place where two edges meet inside the ground, or {@code edge} when that is {@code away} cells away and no further. */
    private Role inner(int x, int y, Role edge, int away) {
        if (away == 0) return edge;
        int depth = kit.depth(), soffit = kit.soffit(), wall = kit.wall();
        Role best = edge;
        int nearest = away + 2;
        for (int i = 1; i <= wall; i++) for (int j = 1; j <= Math.max(depth, soffit); j++) {
            if (i + j >= nearest) continue;
            for (int turn = 0; turn < 4; turn++) {
                boolean right = (turn & 1) != 0, below = (turn & 2) != 0;
                if (j > (below ? soffit : depth)) continue;
                int dx = right ? 1 : -1, dy = below ? 1 : -1, cx = x + i * dx, cy = y + j * dy;
                if (!open(cx, cy) || open(cx - dx, cy) || open(cx, cy - dy)) continue;
                if (below && edge.job == Job.SURFACE && !kit.hasUnderside(cy - dy)) continue;
                nearest = i + j;
                best = new Role(below ? Job.INNER_BOTTOM : Job.INNER_TOP, right, cx - dx, cy - dy, i - 1, j - 1);
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ slopes

    /**
     * Puts a slope against every step the act has one for, if the ground below is long enough. Two
     * steps that face each other share it. A step without room stays a ledge.
     */
    private void placeSlopes() {
        if (!kit.hasSlopes()) return;
        List<Placed> found = new ArrayList<>();
        for (int y = 2; y < height - 2; y++) for (int x = 2; x < width - 2; x++) {
            int cx = left + x, cy = top + y;
            if (!ground(cx, cy) || ground(cx, cy - 1)) continue;
            step(cx, cy, false, found);
            step(cx, cy, true, found);
        }
        List<Placed> placed = new ArrayList<>();
        for (Placed next : found) if (placed.stream().noneMatch(next::touches)) placed.add(next);
        for (Placed next : placed) {
            Slope slope = next.slope;
            slopes.add(slope);
            for (int y = next.row; y < next.foot; y++) for (int x = next.gap; x < next.gapEnd; x++) set(x, y, true);
            for (int y = slope.top(); y < slope.top() + slope.height(); y++) for (int x = slope.x(); x < slope.x() + slope.width(); x++)
                set(x, y, slope.ground(x, y));
        }
    }

    /** A slope against a step, and the columns from {@code gap} that raise the ground when it ends a little before the step. */
    private record Placed(Slope slope, int gap, int gapEnd, int row, int foot) {
        boolean touches(Placed other) {
            return from() < other.to() && other.from() < to() && slope.top() < other.slope.top() + other.slope.height()
                    && other.slope.top() < slope.top() + slope.height();
        }
        private int from() { return Math.min(slope.x(), gap == gapEnd ? slope.x() : gap); }
        private int to() { return Math.max(slope.x() + slope.width(), gapEnd == gap ? 0 : gapEnd); }
    }

    private void set(int x, int y, boolean value) {
        if (x >= left && y >= top && x < left + width && y < top + height) ground[(y - top) * width + x - left] = value;
    }

    /** Looks for a step down from the surface at {@code x, y} on one side of it. */
    private void step(int x, int y, boolean right, List<Placed> found) {
        int out = right ? 1 : -1, foot = y;
        while (foot - y <= TALLEST && open(x + out, foot)) foot++;
        int rise = foot - y;
        if (rise < 1 || rise > TALLEST) return;
        if (!site.gentle(x, y) && !site.gentle(x + out, foot)) return;
        int room = 0;
        while (room < GroundKit.LONGEST_SLOPE + 12 && level(x + (room + 1) * out, foot, y - 1)) room++;
        // The ground beyond either drops, goes on another way, or climbs again and wants its half.
        if (!open(x + (room + 1) * out, foot - 1)) room /= 2;
        Slope slope = kit.side(right).slope(right ? x + 1 : x, foot, rise, room);
        if (slope == null) return;
        int near = right ? slope.x() : slope.x() + slope.width() - 1, inside = right ? x + 1 - near : near - x + 1;
        int gap = inside >= 0 ? 0 : right ? x + 1 : near + 1, end = inside >= 0 ? 0 : right ? near : x;
        if (fits(slope, x, y, foot, inside, right) && clear(gap, end, y, foot)) found.add(new Placed(slope, gap, end, y, foot));
    }

    private boolean level(int x, int foot, int roof) {
        if (!ground(x, foot)) return false;
        for (int y = roof; y < foot; y++) if (ground(x, y)) return false;
        return true;
    }

    private boolean fits(Slope slope, int x, int y, int foot, int inside, boolean right) {
        // A slope that starts a little inside the step needs level ground there.
        for (int i = 0; i < inside; i++) { int cx = right ? x - i : x + i; if (!ground(cx, y) || ground(cx, y - 1)) return false; }
        for (int cy = foot; cy < slope.top() + slope.height(); cy++) for (int cx = slope.x(); cx < slope.x() + slope.width(); cx++)
            if (!ground(cx, cy)) return false;
        return clear(slope.x(), slope.x() + slope.width(), slope.top(), foot);
    }

    private boolean clear(int from, int to, int row, int foot) {
        for (int cy = row; cy < foot; cy++) for (int cx = from; cx < to; cx++) if (!ground(cx, cy) && !site.free(cx, cy)) return false;
        return true;
    }
}
