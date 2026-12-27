package com.openggf.editor.terrain;

import com.openggf.editor.commands.EditGroundCommand;
import com.openggf.editor.terrain.GroundKit.Slope;
import com.openggf.level.MutableLevel;
import com.openggf.level.Pattern;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Whole areas of ground for a level that is being made, drawn as the ground brush draws them. All
 * places are cells of 16 pixels. Nothing here can be undone.
 */
public final class GroundPlan {
    /** An area of ground; {@code right} and {@code bottom} are just outside it. */
    public record Area(int left, int top, int right, int bottom) { }

    private static final GroundWriter.Held NOTHING = new GroundWriter.Held(Set.of(), Set.of());

    private final MutableLevel level;
    private final GroundKit kit;
    private final DrawnGround drawn = new DrawnGround();

    public GroundPlan(MutableLevel level, GroundKit kit) {
        this.level = level;
        this.kit = kit;
    }

    /** The first row from {@code row} down where the zone has a surface. */
    public int row(int row) { return row + Math.floorMod(kit.offsetY() - row, kit.stepY()); }

    /** The first column from {@code column} on where the zone has a wall. */
    public int column(int column) { return column + Math.floorMod(kit.offsetX() - column, kit.stepX()); }

    /**
     * Ground to put on a floor at row {@code floor} so that it can be walked over: as high as the zone
     * has slopes for, up to {@code most} rows, with both slopes between the columns {@code from} and
     * {@code to}. Null when the zone has no such slopes.
     */
    public Area hill(int from, int to, int floor, int most) {
        if (!kit.hasSlopes()) return null;
        for (int rise = most - most % kit.stepY(); rise > 0; rise -= kit.stepY()) {
            int left = -1, right = -1;
            for (int x = column(from); x < to && left < 0; x += kit.stepX()) {
                Slope up = kit.side(false).slope(x, floor, rise, GroundKit.LONGEST_SLOPE);
                if (up != null && up.x() >= from) left = x;
            }
            for (int x = column(to); x > from && right < 0; x -= kit.stepX()) {
                Slope down = kit.side(true).slope(x, floor, rise, GroundKit.LONGEST_SLOPE);
                if (down != null && down.x() + down.width() <= to) right = x;
            }
            if (left >= 0 && right - left >= 2 * kit.wall()) return new Area(left, floor - rise, right, floor);
        }
        return null;
    }

    /** Whether a player can be at a cell of the act the zone's ground was learned from, and is seen there. */
    public boolean reached(int x, int y) {
        ExampleAct act = kit.act();
        return act.kind(x, y) == ExampleAct.OPEN && act.face(act.word(x, y)).drawn < ExampleAct.MOSTLY_DRAWN;
    }

    /** Whether a cell of the front layer shows nothing and is not solid; places outside the level are open too. */
    public boolean open(int x, int y) {
        int side = level.getChunksPerBlockSide();
        if (x < 0 || y < 0 || x >= level.getMap().getWidth() * side || y >= level.getMap().getHeight() * side) return true;
        int word = level.getBlock(Byte.toUnsignedInt(level.getMap().getValue(0, x / side, y / side))).getChunkDesc(x % side, y % side).get();
        int[] chunk = level.getChunk(word & ExampleAct.CHUNK).saveState();
        return ExampleAct.face(chunk, word, tile -> {
            byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
            if (tile < level.getPatternCount()) level.getPattern(tile).copyInto(pixels, 0);
            return pixels;
        }, shape -> shape < level.getSolidTileCount() ? level.getSolidTile(shape) : null).blank();
    }

    /** Draws ground, with slopes at its steps or without; false when the level has no room for it. */
    public boolean draw(boolean slopes, List<Area> areas) {
        try {
            if (kit.skill() == GroundKit.Skill.NONE) return plain(areas);
            new GroundStroke(level, kit, drawn, NOTHING)
                    .draw(areas.stream().map(area -> new int[] {area.left, area.top, area.right, area.bottom}).toList(), false, slopes).apply();
            return true;
        } catch (GroundWriter.Full full) {
            return false;
        }
    }

    /** A stage that has no ground, such as a bonus stage, gets its fullest chunk to stand on. */
    private boolean plain(List<Area> areas) {
        ExampleAct act = kit.act();
        int fullest = 0, most = 0;
        for (int chunk = 0; chunk < act.chunkCount(); chunk++) {
            int seen = act.face(chunk).drawn;
            if (seen > most) { most = seen; fullest = chunk; }
        }
        if (most == 0 || act.fullShape == 0) return false;
        var writer = new GroundWriter(level, new GroundWriter.Library(level), act, drawn, NOTHING);
        int word = writer.word(fullest | ExampleAct.SOLID | GroundKit.WHOLE), width = level.getMap().getWidth() * level.getChunksPerBlockSide();
        Map<Integer, Integer> cells = new HashMap<>();
        for (Area area : areas) for (int y = area.top; y < area.bottom; y++) for (int x = area.left; x < area.right; x++) cells.put(y * width + x, word);
        new EditGroundCommand(level, writer.write(cells)).apply();
        return true;
    }
}
