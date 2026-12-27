package com.openggf.editor.ground;

import com.openggf.editor.commands.EditGroundCommand.Cell;
import com.openggf.editor.commands.EditGroundCommand.Change;
import com.openggf.level.Chunk;
import com.openggf.level.MutableLevel;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.SolidTile;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntPredicate;

/**
 * One finished edit while it is being worked out: the level as it will be. A level is built from
 * shared pieces, so changing one place gives it pieces of its own, reuses equal ones that exist
 * already and takes free slots only for what is new.
 */
final class GroundPlan {
    /** The level has no free slot for another piece of its own. */
    static final class Full extends RuntimeException {
        final GroundSession.Refusal refusal;
        Full(GroundSession.Refusal refusal) { super(refusal.name(), null, false, false); this.refusal = refusal; }
    }

    /**
     * Pieces that something outside the level still points at, such as the clipboard; {@code kept} ones may change but are
     * not free. The game may redraw the {@code moving} pictures in play, so nothing new may take their slots or be shown with them.
     */
    record Held(Set<Integer> blocks, Set<Integer> chunks, Set<Integer> kept, BitSet pictures, BitSet moving) {
        boolean takes(int picture) { return pictures.get(picture) || moving.get(picture); }
    }

    static final int CHUNK = 0x3FF, ACROSS = 0x400, DOWN = 0x800;
    static final int ACROSS_TILE = 0x800, DOWN_TILE = 0x1000;
    static final int PICTURE = 0x7FF, LINE = 0x6000;
    private static final int TURNS = ACROSS_TILE | DOWN_TILE;
    private static final int MAX_PATTERNS = 2048, MAX_CHUNKS = 1024, MAX_BLOCKS = 256, MAX_SHAPES = 256;
    /** A shape of the game within this many steps is taken with the angle its makers gave it. */
    static final int CLOSE = 10;

    private final MutableLevel level;
    private final Held held;
    private final Map<Integer, byte[]> pictures = new TreeMap<>();
    private final Map<Integer, SolidTile> shapes = new TreeMap<>();
    private final Map<Integer, int[]> chunks = new TreeMap<>(), blocks = new TreeMap<>();
    private final Map<Cell, Integer> cells = new TreeMap<>();
    /** Slots this plan points at now, although nothing in the level did before. */
    private final BitSet claimedChunks = new BitSet(), claimedBlocks = new BitSet(), claimedShapes = new BitSet();
    private final int[][] chunkStates, blockStates;
    /** How often each block stands on the map as it will be. */
    private int[] blockUses;
    /** Every picture there is, each way it can be turned. */
    private Map<ByteBuffer, Integer> known;

    GroundPlan(MutableLevel level, Held held) {
        this.level = level;
        this.held = held;
        chunkStates = new int[chunkCount()][];
        blockStates = new int[blockCount()][];
    }

    Change change() { return new Change(pictures, shapes, chunks, blocks, cells); }

    // ------------------------------------------------------------------ the level as it will be

    int block(Cell cell) {
        Integer planned = cells.get(cell);
        return planned != null ? planned : Byte.toUnsignedInt(level.getMap().getValue(cell.layer(), cell.x(), cell.y()));
    }

    int[] blockState(int index) {
        if (blockStates[index] == null) blockStates[index] = level.getBlock(index).saveState();
        return blockStates[index];
    }

    int[] chunkState(int index) {
        if (chunkStates[index] == null) chunkStates[index] = level.getChunk(index).saveState();
        return chunkStates[index];
    }

    private void block(int index, int[] state) { blocks.put(index, state); blockStates[index] = state; }
    private void chunk(int index, int[] state) { chunks.put(index, state); chunkStates[index] = state; }

    byte[] picture(int index) {
        byte[] planned = pictures.get(index);
        if (planned != null) return planned;
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        level.getPattern(index).copyInto(pixels, 0);
        return pixels;
    }

    SolidTile shape(int index) { SolidTile planned = shapes.get(index); return planned != null ? planned : level.getSolidTile(index); }

    // ------------------------------------------------------------------ changing it everywhere

    void picture(int index, byte[] pixels) { pictures.put(index, pixels); }

    /** Gives a chunk another surface wherever it is, and {@code solidity} to every place that shows it. */
    void surface(int chunk, Surface surface) {
        int[] state = chunkState(chunk).clone();
        surface.write(state);
        chunk(chunk, state);
        for (int block = 0; block < blockCount(); block++) {
            int[] words = blockState(block).clone();
            boolean changed = false;
            for (int i = 0; i < words.length; i++) if ((words[i] & CHUNK) == chunk) {
                int word = surface.solid(words[i]);
                changed |= word != words[i];
                words[i] = word;
            }
            if (changed) block(block, words);
        }
    }

    // ------------------------------------------------------------------ changing one place

    /** A shape for the tracks in {@code paths} (bit 0 first, bit 1 second), or -1 to keep each one's own, and how solid they are, 0 to 3. */
    record Surface(int shape, int solidity, int paths) {
        void write(int[] chunk) { for (int path = 0; path < 2; path++) if (shape >= 0 && (paths >> path & 1) != 0) chunk[Chunk.PATTERNS_PER_CHUNK + path] = shape; }
        int solid(int word) {
            for (int path = 0; path < 2; path++) if ((paths >> path & 1) != 0) word = word & ~(3 << 12 + 2 * path) | solidity << 12 + 2 * path;
            return word;
        }
    }

    /** What becomes of one 16x16 piece: pictures for its four tiles as the tiles store them, their colour rows, and its surface. */
    static final class Piece {
        final byte[][] pictures = new byte[Chunk.PATTERNS_PER_CHUNK][];
        final int[] lines = {-1, -1, -1, -1};
        Surface surface;
    }

    /** Changes pieces of one block of the map without touching any other place that looked the same. */
    void here(Cell cell, Map<Integer, Piece> pieces) {
        int now = block(cell);
        int[] state = blockState(now).clone();
        boolean own = !held.blocks().contains(now) && uses()[now] == 1;
        pieces.forEach((at, piece) -> {
            int chunk = state[at] & CHUNK;
            int[] uses = chunkUses(), next = chunkState(chunk).clone();
            boolean ownChunk = own && uses[chunk] == 1 && !held.chunks().contains(chunk);
            for (int tile = 0; tile < next.length - 2; tile++) {
                if (piece.lines[tile] >= 0) next[tile] = next[tile] & ~LINE | piece.lines[tile] << 13;
                if (piece.pictures[tile] == null) continue;
                int found = pictureLike(next[tile] & PICTURE, piece.pictures[tile], ownChunk);
                next[tile] = (next[tile] & ~PICTURE | found & PICTURE) ^ found & TURNS;
            }
            if (piece.surface != null) { piece.surface.write(next); state[at] = piece.surface.solid(state[at]); }
            state[at] = state[at] & ~CHUNK | chunkLike(chunk, next, ownChunk, uses);
        });
        place(cell, now, state, own);
    }

    private void place(Cell cell, int now, int[] state, boolean own) {
        if (Arrays.equals(blockState(now), state)) return;
        int slot = find(state, blockCount(), this::blockState);
        if (slot < 0 && own) { block(now, state); return; }
        if (slot < 0) {
            slot = free(blockCount(), index -> !held.blocks().contains(index) && !held.kept().contains(index) && !claimedBlocks.get(index) && uses()[index] == 0,
                    index -> uniform(blockState(index)), GroundSession.Refusal.NO_BLOCKS);
            block(slot, state);
        }
        claimedBlocks.set(slot);
        cells.put(cell, slot);
        uses()[now]--;
        uses()[slot]++;
    }

    private int chunkLike(int now, int[] state, boolean own, int[] uses) {
        if (Arrays.equals(chunkState(now), state)) return now;
        int slot = find(state, chunkCount(), this::chunkState);
        if (slot < 0 && own) { chunk(now, state); return now; }
        if (slot < 0) {
            slot = free(chunkCount(), index -> uses[index] == 0 && !claimedChunks.get(index) && !held.chunks().contains(index),
                    index -> uniform(chunkState(index)), GroundSession.Refusal.NO_CHUNKS);
            chunk(slot, state);
        }
        claimedChunks.set(slot);
        return slot;
    }

    /** The index of a tile that shows {@code pixels}, with the turns that make it do so. */
    private int pictureLike(int now, byte[] pixels, boolean own) {
        if (held.moving().get(now) && Arrays.equals(picture(now), pixels)) return now;
        if (known == null) {
            known = new HashMap<>();
            for (int index = 0; index < patternCount(); index++) if (!held.moving().get(index)) know(index, picture(index));
        }
        Integer same = known.get(ByteBuffer.wrap(pixels));
        if (same != null && Arrays.equals(turned(picture(same & PICTURE), (same & ACROSS_TILE) != 0, (same & DOWN_TILE) != 0), pixels)) return same;
        int[] uses = pictureUses();
        int slot = own && now != 0 && uses[now] == 1 && !held.takes(now) ? now : -1;
        for (int index = 1; slot < 0 && index < patternCount(); index++)
            if (uses[index] == 0 && !held.takes(index) && blank(picture(index))) slot = index;
        if (slot < 0) throw new Full(GroundSession.Refusal.NO_TILES);
        pictures.put(slot, pixels);
        know(slot, pixels);
        return slot;
    }

    private void know(int index, byte[] pixels) {
        for (int turn = 0; turn < 4; turn++)
            known.putIfAbsent(ByteBuffer.wrap(turned(pixels, (turn & 1) != 0, (turn & 2) != 0)), index | turn << 11);
    }

    /** The shape for a surface; {@code angle} is the creator's own, or -1 to work it out. */
    int shapeLike(GroundProfile profile, int angle) {
        if (profile.empty()) return 0;
        byte[] heights = profile.heights(), widths = profile.widths();
        int wanted = angle < 0 ? profile.angle() : angle, best = -1, closest = Integer.MAX_VALUE;
        for (int index = 1; index < shapeCount(); index++) {
            SolidTile tile = shape(index);
            if (!Arrays.equals(tile.heights, heights) || !Arrays.equals(tile.widths, widths)) continue;
            int off = Math.abs((byte) (Byte.toUnsignedInt(tile.getAngle()) - wanted));
            if (off < closest) { closest = off; best = index; }
        }
        if (best >= 0 && closest <= (angle < 0 && wanted != GroundProfile.STRAIGHT ? CLOSE : 0)) { claimedShapes.set(best); return best; }
        var used = (BitSet) claimedShapes.clone();
        for (int chunk = 0; chunk < chunkCount(); chunk++) {
            int[] state = chunkState(chunk);
            used.set(state[Chunk.PATTERNS_PER_CHUNK]);
            used.set(state[Chunk.PATTERNS_PER_CHUNK + 1]);
        }
        for (int index = shapeCount() - 1; index > 0; index--) if (!used.get(index)) {
            claimedShapes.set(index);
            shapes.put(index, new SolidTile(index, heights, widths, (byte) wanted));
            return index;
        }
        throw new Full(GroundSession.Refusal.NO_SHAPES);
    }

    // ------------------------------------------------------------------ slots

    int patternCount() { return Math.min(MAX_PATTERNS, level.getPatternCount()); }
    int chunkCount() { return Math.min(MAX_CHUNKS, level.getChunkCount()); }
    int blockCount() { return Math.min(MAX_BLOCKS, level.getBlockCount()); }
    private int shapeCount() { return Math.min(MAX_SHAPES, level.getSolidTileCount()); }

    private int[] uses() {
        if (blockUses != null) return blockUses;
        blockUses = new int[256];
        var map = level.getMap();
        for (int layer = 0; layer < map.getLayerCount(); layer++) for (int y = 0; y < map.getHeight(); y++) for (int x = 0; x < map.getWidth(); x++)
            blockUses[Byte.toUnsignedInt(map.getValue(layer, x, y))]++;
        return blockUses;
    }

    private int[] chunkUses() {
        int[] uses = new int[MAX_CHUNKS];
        for (int block = 0; block < blockCount(); block++) for (int word : blockState(block)) uses[word & CHUNK]++;
        return uses;
    }

    private int[] pictureUses() {
        int[] uses = new int[MAX_PATTERNS];
        for (int chunk = 0; chunk < chunkCount(); chunk++) {
            int[] state = chunkState(chunk);
            for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) uses[state[i] & PICTURE]++;
        }
        return uses;
    }

    private static boolean uniform(int[] state) { for (int word : state) if (word != state[0]) return false; return true; }

    private interface States { int[] at(int index); }

    private static int find(int[] state, int count, States states) {
        for (int index = 0; index < count; index++) if (Arrays.equals(states.at(index), state)) return index;
        return -1;
    }

    /** An empty unused slot, or else the last unused one, whose library piece the level does not show. */
    private static int free(int count, IntPredicate unused, IntPredicate empty, GroundSession.Refusal refusal) {
        int last = -1;
        for (int index = 1; index < count; index++) if (unused.test(index)) {
            if (empty.test(index)) return index;
            last = index;
        }
        if (last < 0) throw new Full(refusal);
        return last;
    }

    static boolean blank(byte[] pixels) {
        for (byte pixel : pixels) if (pixel != 0) return false;
        return true;
    }

    static byte[] turned(byte[] pixels, boolean across, boolean down) {
        if (!across && !down) return pixels;
        byte[] next = new byte[pixels.length];
        for (int i = 0; i < next.length; i++) next[i] = pixels[(down ? 7 - i / 8 : i / 8) * 8 + (across ? 7 - i % 8 : i % 8)];
        return next;
    }
}
