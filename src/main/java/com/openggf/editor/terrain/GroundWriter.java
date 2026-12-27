package com.openggf.editor.terrain;

import com.openggf.editor.commands.EditGroundCommand.Cell;
import com.openggf.editor.commands.EditGroundCommand.Change;
import com.openggf.level.Chunk;
import com.openggf.level.MutableLevel;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntPredicate;

import static com.openggf.editor.terrain.ExampleAct.CHUNK;

/**
 * Puts cells of ground into a level that is built from shared blocks: a block of the map gets one that
 * looks as it should, taken from the library when there is one and made in a free place when not.
 */
final class GroundWriter {
    /** Nothing is free for another block or chunk. */
    static final class Full extends RuntimeException {
        Full() { super("full", null, false, false); }
    }

    /** Blocks and chunks something outside the level still points at, such as the clipboard. */
    record Held(Set<Integer> blocks, Set<Integer> chunks) { }

    private static final int MAX_CHUNKS = 1024, MAX_BLOCKS = 256;

    /** The library of a level as a stroke found it. Every move of the stroke starts from there again. */
    static final class Library {
        private final int empty, emptyBlock;
        private final int[][] chunks, blocks;
        private final Map<List<Integer>, Integer> chunkOf = new HashMap<>(), blockOf = new HashMap<>();
        /** How often blocks show a chunk, and how often the map shows a block. */
        private final int[] chunkUses = new int[MAX_CHUNKS], blockUses = new int[MAX_BLOCKS];

        Library(MutableLevel level) {
            chunks = new int[Math.min(MAX_CHUNKS, level.getChunkCount())][];
            for (int i = chunks.length - 1; i >= 0; i--) { chunks[i] = level.getChunk(i).saveState(); chunkOf.put(list(chunks[i]), i); }
            blocks = new int[Math.min(MAX_BLOCKS, level.getBlockCount())][];
            for (int i = blocks.length - 1; i >= 0; i--) { blocks[i] = level.getBlock(i).saveState(); blockOf.put(list(blocks[i]), i); }
            for (int[] block : blocks) for (int word : block) chunkUses[word & CHUNK]++;
            var map = level.getMap();
            for (int layer = 0; layer < map.getLayerCount(); layer++) for (int y = 0; y < map.getHeight(); y++) for (int x = 0; x < map.getWidth(); x++)
                blockUses[block(map, layer, x, y)]++;
            int none = -1, clear = -1;
            for (int i = 0; i < chunks.length && none < 0; i++) if (blank(level, chunks[i])) none = i;
            for (int i = 0; i < blocks.length && clear < 0; i++) {
                boolean blank = true;
                for (int word : blocks[i]) blank &= (word & ExampleAct.SOLID) == 0 && (word & CHUNK) < chunks.length && blank(level, chunks[word & CHUNK]);
                if (blank) clear = i;
            }
            empty = Math.max(0, none);
            emptyBlock = clear;
        }

        /** The block a cell of the map shows. A map may mark a block with its highest bit, as loops do. */
        int block(com.openggf.level.Map map, int layer, int x, int y) {
            int block = Byte.toUnsignedInt(map.getValue(layer, x, y));
            if (block >= blocks.length) block &= 0x7F;
            return block < blocks.length ? block : 0;
        }

        private static boolean blank(MutableLevel level, int[] chunk) {
            if (chunk[Chunk.PATTERNS_PER_CHUNK] != 0 || chunk[Chunk.PATTERNS_PER_CHUNK + 1] != 0) return false;
            for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) {
                int tile = chunk[i] & 0x7FF;
                if (tile >= level.getPatternCount()) continue;
                var pattern = level.getPattern(tile);
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) if (pattern.getPixel(x, y) != 0) return false;
            }
            return true;
        }
    }

    private final MutableLevel level;
    private final Library library;
    private final ExampleAct act;
    private final DrawnGround drawn;
    private final Held held;
    private final int side, width;
    /** Chunks made for this change, by what they are. */
    private final Map<List<Integer>, Integer> made = new HashMap<>();
    private final Map<Integer, Integer> words = new HashMap<>();
    private final Map<Integer, int[]> newChunks = new TreeMap<>(), newBlocks = new TreeMap<>();
    private final BitSet claimed = new BitSet();
    private int room;

    GroundWriter(MutableLevel level, Library library, ExampleAct act, DrawnGround drawn, Held held) {
        this.level = level;
        this.library = library;
        this.act = act;
        this.drawn = drawn;
        this.held = held;
        side = level.getChunksPerBlockSide();
        width = level.getMap().getWidth() * side;
    }

    private static List<Integer> list(int[] state) { return Arrays.stream(state).boxed().toList(); }

    /** The word this level uses for one the kit gave, making the chunk when the level has none like it. */
    int word(int wanted) {
        if (wanted == GroundKit.EMPTY) return library.empty;
        return words.computeIfAbsent(wanted, ignored -> {
            int[] state = act.chunk(wanted & CHUNK).clone();
            int first = Chunk.PATTERNS_PER_CHUNK, second = first + 1;
            if ((wanted & GroundKit.WHOLE) != 0) state[first] = state[second] = act.fullShape;
            if ((wanted & GroundKit.BOTH) != 0) state[first] = state[second] = state[first] != 0 ? state[first] : state[second];
            Integer same = library.chunkOf.get(list(state));
            if (same != null && newChunks.containsKey(same)) same = null;
            int chunk = same != null ? same : made.computeIfAbsent(list(state), missing -> newChunk(state));
            claimed.set(chunk);
            return wanted & 0xFFFF & ~CHUNK | chunk;
        });
    }

    private int newChunk(int[] state) {
        IntPredicate unused = index -> index != library.empty && library.chunkUses[index] == 0 && !claimed.get(index) && !newChunks.containsKey(index) && !held.chunks.contains(index);
        int slot = slot(library.chunks.length, unused, index -> drawn.madeChunk(level, index), index -> uniform(library.chunks[index]));
        newChunks.put(slot, state);
        return slot;
    }

    /** What the brush made and nothing shows any more, then an empty place, then the last piece of the library the level does not use. */
    private static int slot(int count, IntPredicate unused, IntPredicate made, IntPredicate blank) {
        int last = -1, clear = -1;
        for (int index = 1; index < count; index++) {
            if (!unused.test(index)) continue;
            if (made.test(index)) return index;
            if (clear < 0 && blank.test(index)) clear = index;
            last = index;
        }
        if (last < 0) throw new Full();
        return clear >= 0 ? clear : last;
    }

    private static boolean uniform(int[] state) { for (int word : state) if (word != state[0]) return false; return true; }

    /** Works out the change that gives every cell of the front layer the word it has in {@code cells}. */
    Change write(Map<Integer, Integer> cells) {
        var wanted = new TreeMap<Cell, int[]>();
        var map = level.getMap();
        cells.forEach((cell, word) -> {
            int x = cell % width, y = cell / width;
            int[] state = wanted.computeIfAbsent(new Cell(0, x / side, y / side), at -> library.blocks[block(at)].clone());
            state[y % side * side + x % side] = word;
        });
        wanted.entrySet().removeIf(entry -> Arrays.equals(entry.getValue(), library.blocks[block(entry.getKey())]));
        int[] uses = library.blockUses.clone();
        for (Cell at : wanted.keySet()) uses[block(at)]--;
        var same = new HashMap<List<Integer>, Integer>();
        // Ready blocks first, so that none of them is taken for a new one.
        var placed = new TreeMap<Cell, Integer>();
        wanted.forEach((at, state) -> { Integer ready = library.blockOf.get(list(state)); if (ready != null) { placed.put(at, ready); uses[ready]++; } });
        IntPredicate unused = index -> index != library.emptyBlock && uses[index] == 0 && !held.blocks.contains(index) && !newBlocks.containsKey(index);
        wanted.forEach((at, state) -> {
            if (placed.containsKey(at)) return;
            Integer slot = same.get(list(state));
            if (slot == null) {
                slot = slot(library.blocks.length, unused, index -> drawn.madeBlock(level, index), index -> uniform(library.blocks[index]));
                newBlocks.put(slot, state);
                same.put(list(state), slot);
            }
            placed.put(at, slot);
        });
        for (int index = 1; index < library.blocks.length; index++) if (unused.test(index)) room++;
        return new Change(Map.of(), Map.of(), newChunks, newBlocks, placed);
    }

    private int block(Cell at) { return library.block(level.getMap(), at.layer(), at.x(), at.y()); }

    /** How many more blocks could be made after this change. */
    int room() { return room; }
    Map<Integer, int[]> madeBlocks() { return newBlocks; }
    Map<Integer, int[]> madeChunks() { return newChunks; }
}
