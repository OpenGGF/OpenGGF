package com.openggf.editor.welcome;

import com.openggf.editor.EditorPlacementIdAllocator;
import com.openggf.editor.EditorSpawnFactory;
import com.openggf.editor.project.EditorProjectSpawnValidator;
import com.openggf.editor.selection.EditorRegionOperations;
import com.openggf.editor.stamp.ReadyPieces;
import com.openggf.editor.stamp.Stamps;
import com.openggf.editor.terrain.ExampleAct;
import com.openggf.editor.terrain.GroundKit;
import com.openggf.editor.terrain.GroundPlan;
import com.openggf.editor.terrain.GroundPlan.Area;
import com.openggf.game.GameModule;
import com.openggf.game.internal.ReadyMadePieces;
import com.openggf.game.internal.ReadyMadePieces.Kind;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.level.Level;
import com.openggf.level.MutableLevel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * The ground of the starting points, drawn by what the ground brush knows of the zone. What the zone
 * cannot draw everywhere comes from the ready pieces of the act. Places are cells of 16 pixels.
 */
final class StarterGround {
    /** The usual row of the floor, the highest hill, and how thick an island is. */
    private static final int FLOOR = 32, HIGHEST = 6, THICK = 4;
    /** Two stretches for hills; the start and the goal stand on the flat. */
    private static final int[][] HILLS = {{16, 62}, {66, 110}};
    /** The lowest row for a floor: a start on it is still inside the bounds of the camera. */
    private static final int LOWEST = 34;
    /** Rows up that are an easy hop. */
    private static final int HOP = 2;
    /** Islands from left to right with gaps of 64 pixels: first column, the one after the last, and hops above the floor. */
    private static final int[][] ISLANDS = {{0, 22, 0}, {26, 36, 0}, {40, 50, 1}, {54, 64, 1}, {68, 78, 2}, {82, 92, 1}, {96, 1 << 12, 0}};
    /** Pixels a player needs above the ground. */
    private static final int HEADROOM = 40;

    private final GameModule module;
    private final MutableLevel level;
    private final Level act;
    private final int zone, number, side, width, height;
    private final GroundPlan plan;

    /** @param act the act {@code zone}, {@code number} whose art the level has */
    StarterGround(GameModule module, MutableLevel level, Level act, int zone, int number) {
        this.module = module;
        this.level = level;
        this.act = act;
        this.zone = zone;
        this.number = number;
        side = level.getChunksPerBlockSide();
        width = level.getMap().getWidth() * side;
        height = level.getMap().getHeight() * side;
        plan = new GroundPlan(level, GroundKit.learn(new ExampleAct(act, ModZoneStockObjects.of(module)::groundMayUse), module, zone, number));
    }

    void flat() {
        plan.draw(false, List.of(new Area(0, plan.row(FLOOR), width, height)));
    }

    /**
     * Hills to run over; one of the game's own where the zone has no slope that fits everywhere. False
     * when it has neither, and the hills are steps to hop up.
     */
    boolean hills() {
        int floor = plan.row(FLOOR);
        var hills = new ArrayList<Area>();
        for (int[] at : HILLS) {
            Area hill = plan.hill(at[0], at[1], floor, HIGHEST);
            if (hill != null) hills.add(hill);
        }
        if (hills.isEmpty() && (piece(Kind.HILL) || piece(Kind.DIP))) return true;
        flat();
        if (!hills.isEmpty()) {
            plan.draw(true, hills);
            return true;
        }
        var steps = new ArrayList<Area>();
        for (int[] at : HILLS) for (int step = 1; step <= 2; step++)
            steps.add(new Area(plan.column(at[0] + 6 * step), floor - HOP * step, plan.column(at[1] - 6 * step), floor));
        plan.draw(false, steps);
        return false;
    }

    void islands() {
        int floor = plan.row(FLOOR);
        var islands = new ArrayList<Area>();
        for (int[] at : ISLANDS) {
            int top = floor - HOP * at[2];
            islands.add(new Area(plan.column(at[0]), top, Math.min(width, plan.column(at[1])), top + THICK));
        }
        plan.draw(false, islands);
    }

    /** A run-up into a loop of the game; false, with nothing drawn, when the act has none that works in another level. */
    boolean loop() { return piece(Kind.LOOP); }

    // ------------------------------------------------------------------ ready pieces

    /** Puts a ready piece of the act in the middle and brings the ground up to its way in and its way out. */
    private boolean piece(Kind kind) {
        var shelf = module.getGameService(ReadyMadePieces.class);
        if (shelf == null) return false;
        var places = shelf.places(zone, number).stream().filter(place -> place.kind() == kind && place.act() == number).toList();
        var collector = new ReadyPieces.Collector(module, zone, places);
        collector.read(number, act);
        var placements = new EditorSpawnFactory(module.getObjectPlacementEncoding(), new EditorPlacementIdAllocator(level));
        for (var stamp : collector.pieces().fitting(level, placements::canCreateObject)) {
            var from = stamp.area();
            int size = side * 16, top = from.y() * size, bottom = top + from.height() * size;
            int in = standing(from.x() * size, 16, top, bottom), out = standing((from.x() + from.width()) * size - 1, -16, top, bottom);
            if (in < 0) continue;
            int inRow = Math.round((in - top) / 16f), outRow = out < 0 ? from.height() * side : Math.round((out - top) / 16f), low = Math.max(inRow, outRow);
            // As near to the usual floor as the blocks allow, and never so low that the camera cannot show it.
            int down = (LOWEST - low) / side;
            if (low > LOWEST || down * side + from.height() * side > height && (down = height / side - from.height()) < 0) continue;
            int left = (width / side - from.width()) / 2 * side, right = left + from.width() * side, foot = (down + from.height()) * side, hidden = side / 2;
            // The ground goes on a little way behind the piece, so that none of its edges shows beside it.
            plan.draw(false, List.of(new Area(0, down * side + inRow, left + hidden, height), new Area(right - hidden, down * side + outRow, width, height),
                    new Area(left, foot - hidden, right, height)));
            var operations = new EditorRegionOperations(level, placements);
            operations.paste(Stamps.clipboard(stamp, level, operations), 0, left / side, down).apply();
            plan.draw(false, hollows(left, down * side, right, foot));
            return true;
        }
        return false;
    }

    /**
     * The lowest place to stand at an edge of a piece, or next to it where a post stands on the edge.
     */
    private int standing(int edge, int inward, int top, int bottom) {
        int found = -1;
        for (int i = 0; i < 3 && found < 0; i++) found = standing(edge + i * inward, top, bottom);
        return found;
    }

    /**
     * The lowest place to stand in a column of the act: a way under a roof is the way in, not the roof.
     * Deep ground is often hollow behind its picture, so a player must be able to get there and be seen.
     */
    private int standing(int x, int top, int bottom) {
        int clear = 0, found = -1;
        for (int y = top; y < bottom; y++) {
            if (!EditorProjectSpawnValidator.insideTerrain(act, x, y)) { clear++; continue; }
            if (clear >= HEADROOM && plan.reached(x / 16, (y - HEADROOM / 2) / 16)) found = y;
            clear = 0;
        }
        return found;
    }

    /** The open cells of an area that can only be reached from below: the piece hung over a drop where it comes from. */
    private List<Area> hollows(int left, int top, int right, int bottom) {
        int wide = right - left;
        var hollows = new ArrayList<Area>();
        var seen = new BitSet();
        for (int start = left; start < right; start++) {
            var next = new ArrayDeque<int[]>(List.of(new int[] {start, bottom - 1}));
            var found = new ArrayList<Area>();
            boolean sky = false;
            while (!next.isEmpty()) {
                int[] at = next.pop();
                if (at[0] < left || at[0] >= right || at[1] >= bottom) continue;
                if (at[1] < top) { sky = true; continue; }
                int cell = (at[1] - top) * wide + at[0] - left;
                if (seen.get(cell) || !plan.open(at[0], at[1])) continue;
                seen.set(cell);
                found.add(new Area(at[0], at[1], at[0] + 1, at[1] + 1));
                for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) next.push(new int[] {at[0] + step[0], at[1] + step[1]});
            }
            if (!sky) hollows.addAll(found);
        }
        return hollows;
    }

    // ------------------------------------------------------------------ what stands on it

    /** The first ground below the top of the level in a column of pixels, or the bottom of the level. */
    int surface(int x) {
        int y = 0;
        while (y < height * 16 && !EditorProjectSpawnValidator.insideTerrain(level, x, y)) y++;
        return y;
    }
}
