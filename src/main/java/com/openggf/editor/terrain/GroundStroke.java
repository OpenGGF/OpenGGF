package com.openggf.editor.terrain;

import com.openggf.editor.commands.EditGroundCommand;
import com.openggf.editor.terrain.DrawnGround.Kind;
import com.openggf.editor.terrain.DrawnGround.Mark;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.MutableLevel;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.openggf.editor.terrain.GroundKit.EMPTY;

/**
 * One stroke of the ground brush while it is being drawn. It knows the level as it was before, where
 * ground was added or taken away, and works out what that makes of every cell nearby. Ground drawn by
 * hand changes only where the stroke gave it another edge.
 */
final class GroundStroke {
    private static final byte NOTHING = 0, SOLID_GROUND = 1, DECORATION = 2, FROM_BRUSH = 3;

    private final MutableLevel level;
    private final GroundKit kit;
    private final DrawnGround drawn;
    private final GroundWriter.Held held;
    private final GroundWriter.Library library;
    private final int side, width, height;
    /** What every cell of the front layer held when the stroke began, and what that is; filled in as it is asked for. */
    private final int[][] blocks;
    private final byte[] contents;
    private final Map<Integer, Byte> looks = new HashMap<>();
    /** Chunks that only ever lie inside the ground in the game's own act, by their number in this level. */
    private final java.util.BitSet inner = new java.util.BitSet();

    private enum Paint { GENTLE, SQUARE, NOTHING }
    private record Target(int word, Kind kind) { }

    private final Map<Integer, Paint> painted = new HashMap<>();
    private Map<Integer, Target> targets = new HashMap<>();
    private Set<Integer> adopted = new HashSet<>();
    private int room = Integer.MAX_VALUE;

    GroundStroke(MutableLevel level, GroundKit kit, DrawnGround drawn, GroundWriter.Held held) {
        this.level = level;
        this.kit = kit;
        this.drawn = drawn;
        this.held = held;
        library = new GroundWriter.Library(level);
        side = level.getChunksPerBlockSide();
        width = level.getMap().getWidth() * side;
        height = level.getMap().getHeight() * side;
        contents = new byte[width * height];
        Arrays.fill(contents, (byte) -1);
        blocks = new int[Math.min(256, level.getBlockCount())][];
        var known = kit.inner();
        for (int i = 0; i < Math.min(1024, level.getChunkCount()); i++) if (known.contains(Arrays.stream(level.getChunk(i).saveState()).boxed().toList())) inner.set(i);
    }

    // ------------------------------------------------------------------ the level before the stroke

    private int word(int x, int y) {
        int block = Byte.toUnsignedInt(level.getMap().getValue(0, x / side, y / side));
        if (block >= blocks.length) block &= 0x7F;
        if (block >= blocks.length) return 0;
        if (blocks[block] == null) blocks[block] = level.getBlock(block).saveState();
        return blocks[block][y % side * side + x % side];
    }

    private Mark mark(int cell) { return drawn.at(cell, word(cell % width, cell / width)); }

    /** What stands in a cell; beside and below the map the level goes on as it ends, above it is open air. */
    private byte content(int x, int y) {
        if (y < 0) return NOTHING;
        int cell = Math.clamp(y, 0, height - 1) * width + Math.clamp(x, 0, width - 1);
        if (contents[cell] < 0) contents[cell] = mark(cell) != null ? FROM_BRUSH : looks.computeIfAbsent(word(cell % width, cell / width), this::look);
        return contents[cell];
    }

    private byte look(int word) {
        int index = word & ExampleAct.CHUNK;
        if (index >= level.getChunkCount()) return NOTHING;
        var desc = new ChunkDesc(word);
        int[] chunk = level.getChunk(index).saveState();
        if (desc.hasPrimarySolidity() && chunk[Chunk.PATTERNS_PER_CHUNK] != 0 || desc.hasSecondarySolidity() && chunk[Chunk.PATTERNS_PER_CHUNK + 1] != 0
                || inner.get(index)) return SOLID_GROUND;
        for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) {
            int tile = chunk[i] & 0x7FF;
            if (tile >= level.getPatternCount()) continue;
            var pattern = level.getPattern(tile);
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) if (pattern.getPixel(x, y) != 0) return DECORATION;
        }
        return NOTHING;
    }

    private boolean wasGround(int x, int y) {
        byte content = content(x, y);
        return content == SOLID_GROUND || content == FROM_BRUSH && drawnKind(x, y) != Kind.EXTRA;
    }

    private Kind drawnKind(int x, int y) {
        return content(x, y) == FROM_BRUSH ? drawn.at(Math.clamp(y, 0, height - 1) * width + Math.clamp(x, 0, width - 1)).kind() : null;
    }

    private Paint paint(int x, int y) { return y < 0 ? null : painted.get(Math.clamp(y, 0, height - 1) * width + Math.clamp(x, 0, width - 1)); }

    private final GroundShaper.Site before = new GroundShaper.Site() {
        @Override public boolean ground(int x, int y) { return wasGround(x, y); }
        @Override public boolean free(int x, int y) { return inside(x, y) && (content(x, y) == NOTHING || drawnKind(x, y) == Kind.EXTRA); }
        @Override public boolean gentle(int x, int y) { return drawnKind(x, y) == Kind.GENTLE; }
        @Override public boolean drawn(int x, int y) { return inside(x, y) && content(x, y) == FROM_BRUSH; }
    };

    private final GroundShaper.Site after = new GroundShaper.Site() {
        @Override public boolean ground(int x, int y) { Paint paint = paint(x, y); return paint == null ? wasGround(x, y) : paint != Paint.NOTHING; }
        @Override public boolean free(int x, int y) { return inside(x, y) && (paint(x, y) == Paint.NOTHING || before.free(x, y)); }
        @Override public boolean gentle(int x, int y) { Paint paint = paint(x, y); return paint == null ? before.gentle(x, y) : paint == Paint.GENTLE; }
        @Override public boolean drawn(int x, int y) { return inside(x, y) && (paint(x, y) != null || before.drawn(x, y)); }
    };

    private boolean inside(int x, int y) { return x >= 0 && y >= 0 && x < width && y < height; }

    // ------------------------------------------------------------------ drawing

    private static Paint paint(boolean erase, boolean gentle) { return erase ? Paint.NOTHING : gentle ? Paint.GENTLE : Paint.SQUARE; }

    /** Whether the stroke has yet to cover some of an area. */
    boolean missing(int x0, int y0, int x1, int y1, boolean erase, boolean gentle) {
        Paint paint = paint(erase, gentle);
        for (int y = Math.max(0, y0); y < Math.min(height, y1); y++) for (int x = Math.max(0, x0); x < Math.min(width, x1); x++)
            if (painted.get(y * width + x) != paint) return true;
        return false;
    }

    /**
     * Adds or takes away ground in some areas, each given by its left, top, right and bottom, and returns
     * the change that makes the level so, everything drawn before included. The level must be as it was
     * before the stroke.
     *
     * @throws GroundWriter.Full when the level has no room for it; the stroke is then as it was
     */
    DrawGroundCommand draw(List<int[]> areas, boolean erase, boolean gentle) {
        Paint paint = paint(erase, gentle);
        var added = new HashMap<Integer, Paint>();
        int left = width, top = height, right = 0, bottom = 0;
        for (int[] at : areas) for (int y = Math.max(0, at[1]); y < Math.min(height, at[3]); y++) for (int x = Math.max(0, at[0]); x < Math.min(width, at[2]); x++) {
            int cell = y * width + x;
            if (painted.get(cell) == paint) continue;
            added.put(cell, painted.put(cell, paint));
            left = Math.min(left, x); top = Math.min(top, y); right = Math.max(right, x + 1); bottom = Math.max(bottom, y + 1);
        }
        var oldTargets = new HashMap<>(targets);
        var oldAdopted = new HashSet<>(adopted);
        try {
            if (!added.isEmpty()) shape(Math.max(0, left - GroundShaper.REACH_X), Math.max(0, top - GroundShaper.REACH_Y),
                    Math.min(width, right + GroundShaper.REACH_X), Math.min(height, bottom + GroundShaper.REACH_Y));
            return write();
        } catch (GroundWriter.Full full) {
            added.forEach((cell, was) -> { if (was == null) painted.remove(cell); else painted.put(cell, was); });
            targets = oldTargets;
            adopted = oldAdopted;
            throw full;
        }
    }

    private void shape(int x0, int y0, int x1, int y1) {
        var was = new GroundShaper(kit, before, x0, y0, x1, y1);
        var now = new GroundShaper(kit, after, x0, y0, x1, y1);
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            int cell = y * width + x;
            Paint paint = painted.get(cell);
            byte content = content(x, y);
            boolean mine = paint != null || content == FROM_BRUSH;
            boolean adopt = !mine && content == SOLID_GROUND && now.changedSince(was, x, y);
            boolean grows = !mine && content == NOTHING && now.word(x, y) != was.word(x, y);
            if (adopt) adopted.add(cell); else adopted.remove(cell);
            if (!mine && !adopt && !grows) { targets.remove(cell); continue; }
            int word = now.word(x, y);
            Kind kind = after.ground(x, y) ? paint == null ? content == FROM_BRUSH ? drawnKind(x, y) : Kind.SQUARE : paint == Paint.GENTLE ? Kind.GENTLE : Kind.SQUARE
                    : word == EMPTY ? null : Kind.EXTRA;
            targets.put(cell, new Target(word, kind));
        }
    }

    private DrawGroundCommand write() {
        var writer = new GroundWriter(level, library, kit.act(), drawn, held);
        var words = new HashMap<Integer, Integer>();
        var marks = new HashMap<Integer, Mark>();
        targets.forEach((cell, target) -> {
            int word = writer.word(target.word);
            // A cell that already shows nothing keeps its own way of doing so.
            if (target.word == EMPTY && content(cell % width, cell / width) == NOTHING) word = word(cell % width, cell / width);
            words.put(cell, word);
            marks.put(cell, target.kind == null ? null : new Mark(target.kind, word));
        });
        var change = writer.write(words);
        room = writer.room();
        drawn.made(writer.madeBlocks(), writer.madeChunks());
        return new DrawGroundCommand(new EditGroundCommand(level, change), !change.isEmpty(), drawn, marks);
    }

    /** Cells of ground placed by hand that the stroke draws anew, as x + y * width. */
    Set<Integer> adopted() { return adopted; }
    int room() { return room; }
}
