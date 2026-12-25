package com.openggf.editor.terrain;

import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.SolidTile;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * The foreground of one of the game's own acts, read as a grid of 16-pixel cells: what each cell
 * draws, where it is solid and whether a player could ever be there. It is a copy, so nothing that
 * happens to the level later changes what was learned from it.
 */
public final class ExampleAct {
    /** The parts of a cell's word: its chunk, how that is turned, and how solid it is on both tracks. */
    static final int CHUNK = 0x3FF, ACROSS = 0x400, DOWN = 0x800, LOOK = 0xFFF, SOLID = 0xF000;
    /** Where a player can be, what is solid or lies behind it, and what nobody ever sees. */
    static final byte OPEN = 0, GROUND = 1, UNKNOWN = 2;
    private static final int SIZE = 16;
    static final int PIXELS = SIZE * SIZE;
    /** A cell behind the ground counts as ground when it is mostly drawn; an empty one says nothing. */
    private static final int MOSTLY_DRAWN = PIXELS * 5 / 8;

    /** What one chunk looks like and where it is solid, turned as a cell turns it. */
    static final class Face {
        /** Palette line and colour of each pixel, 0 where it is clear. */
        final byte[] pixels = new byte[PIXELS];
        int drawn;
        /** First solid pixel of each column from the top, 16 where there is none, and the first clear one below it. */
        final int[] top = new int[SIZE], end = new int[SIZE];
        boolean solid, full, flat;
        /** How the surface leans, as the game stores it; 0 for level ground. */
        int angle;
        /** 1 for a surface you can jump up through. */
        int mode;
        /** Both tracks have this shape. */
        boolean bothTracks;

        boolean blank() { return drawn == 0 && !solid; }
        /** The height of the surface at a side, counted from the bottom. */
        int height(boolean right) { return SIZE - top[right ? SIZE - 1 : 0]; }
    }

    /** Cells along one side of a block, and the size of the act in cells. */
    final int side, width, height;
    private final int[] words;
    private final byte[] kinds;
    private final int[][] chunks;
    private final byte[][] tiles;
    private final SolidTile[] shapes;
    private final int[] colours = new int[64];
    private final Map<Integer, Face> faces = new HashMap<>();
    /** The shape that fills a whole cell, or 0 when the game has none. */
    final int fullShape;

    public ExampleAct(Level level) { this(level, line -> true); }

    /** @param lines palette lines that ground may be drawn with; nothing is learned from cells that use another */
    public ExampleAct(Level level, IntPredicate lines) {
        side = level.getChunksPerBlockSide();
        var map = level.getMap();
        width = map.getWidth() * side;
        height = map.getHeight() * side;
        chunks = new int[level.getChunkCount()][];
        for (int i = 0; i < chunks.length; i++) chunks[i] = level.getChunk(i).saveState();
        tiles = new byte[level.getPatternCount()][Pattern.PATTERN_SIZE_IN_MEM];
        for (int i = 0; i < tiles.length; i++) level.getPattern(i).copyInto(tiles[i], 0);
        shapes = new SolidTile[level.getSolidTileCount()];
        for (int i = 0; i < shapes.length; i++) shapes[i] = level.getSolidTile(i);
        for (int line = 0; line < Math.min(4, level.getPaletteCount()); line++) for (int c = 0; c < 16; c++) {
            var colour = level.getPalette(line).getColor(c);
            colours[line * 16 + c] = Byte.toUnsignedInt(colour.r) << 16 | Byte.toUnsignedInt(colour.g) << 8 | Byte.toUnsignedInt(colour.b);
        }
        int[][] blocks = new int[level.getBlockCount()][];
        for (int i = 0; i < blocks.length; i++) blocks[i] = level.getBlock(i).saveState();
        words = new int[width * height];
        for (int by = 0; by < map.getHeight(); by++) for (int bx = 0; bx < map.getWidth(); bx++) {
            int block = Byte.toUnsignedInt(map.getValue(0, bx, by));
            // A map may mark a block with its highest bit.
            if (block >= blocks.length) block &= 0x7F;
            if (block >= blocks.length) continue;
            for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) {
                int word = blocks[block][y * side + x];
                if ((word & CHUNK) < chunks.length) words[(by * side + y) * width + bx * side + x] = word;
            }
        }
        fullShape = fullShape();
        kinds = explore(level);
        for (int i = 0; i < kinds.length; i++) if (kinds[i] == GROUND && !drawnWith(lines, face(words[i]))) kinds[i] = UNKNOWN;
    }

    private static boolean drawnWith(IntPredicate lines, Face face) {
        for (byte pixel : face.pixels) if ((pixel & 15) != 0 && !lines.test(pixel >> 4 & 3)) return false;
        return true;
    }

    int word(int x, int y) { return words[y * width + x]; }
    boolean inside(int x, int y) { return x >= 0 && y >= 0 && x < width && y < height; }
    byte kind(int x, int y) { return inside(x, y) ? kinds[y * width + x] : UNKNOWN; }
    int[] chunk(int index) { return chunks[index]; }
    byte[] tile(int index) { return index < tiles.length ? tiles[index] : new byte[Pattern.PATTERN_SIZE_IN_MEM]; }
    int colour(int pixel) { return colours[pixel & 0x3F]; }

    Face face(int word) { return faces.computeIfAbsent(word & 0xFFFF, this::draw); }

    private Face draw(int word) {
        int index = word & CHUNK;
        return index < chunks.length ? face(chunks[index], word, this::tile, shape -> shape < shapes.length ? shapes[shape] : null) : new Face();
    }

    /** Chunks a player never sees from outside: drawn, not solid, and only ever deep in the ground. */
    java.util.BitSet inner() {
        java.util.BitSet inner = new java.util.BitSet(), seen = new java.util.BitSet();
        for (int i = 0; i < words.length; i++) {
            Face face = face(words[i]);
            if (!face.solid && face.drawn > 0) (kinds[i] == GROUND ? inner : seen).set(words[i] & CHUNK);
        }
        inner.andNot(seen);
        return inner;
    }

    int chunkCount() { return chunks.length; }

    /** Whether a level still has the tiles this act is drawn with; a few may have been drawn over. */
    public boolean drawnLike(Level level) {
        var used = new java.util.BitSet();
        for (int word : words) for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) used.set(new PatternDesc(chunks[word & CHUNK][i]).getPatternIndex());
        int same = 0;
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        for (int i = used.nextSetBit(0); i >= 0; i = used.nextSetBit(i + 1)) {
            if (i >= level.getPatternCount()) continue;
            level.getPattern(i).copyInto(pixels, 0);
            if (Arrays.equals(pixels, tile(i))) same++;
        }
        return same * 10 >= used.cardinality() * 9;
    }

    interface Tiles { byte[] at(int index); }
    interface Shapes { SolidTile at(int index); }

    static Face face(int[] chunk, int word, Tiles tiles, Shapes shapes) {
        var face = new Face();
        boolean across = (word & ACROSS) != 0, down = (word & DOWN) != 0;
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            int sx = across ? SIZE - 1 - x : x, sy = down ? SIZE - 1 - y : y;
            var tile = new PatternDesc(chunk[sy / 8 * 2 + sx / 8]);
            int px = tile.getHFlip() ? 7 - sx % 8 : sx % 8, py = tile.getVFlip() ? 7 - sy % 8 : sy % 8;
            int colour = tiles.at(tile.getPatternIndex())[py * 8 + px] & 0xF;
            if (colour == 0) continue;
            face.pixels[y * SIZE + x] = (byte) (tile.getPaletteIndex() << 4 | colour);
            face.drawn++;
        }
        var desc = new ChunkDesc(word);
        int first = chunk[Chunk.PATTERNS_PER_CHUNK], second = chunk[Chunk.PATTERNS_PER_CHUNK + 1];
        boolean main = desc.hasPrimarySolidity() && first != 0;
        SolidTile shape = main ? shapes.at(first) : desc.hasSecondarySolidity() && second != 0 ? shapes.at(second) : null;
        face.bothTracks = first == second;
        Arrays.fill(face.top, SIZE);
        if (shape == null) return face;
        face.mode = word >> (main ? 12 : 14) & 3;
        boolean full = true, flat = true;
        for (int x = 0; x < SIZE; x++) {
            int height = shape.heights[across ? SIZE - 1 - x : x];
            if (down) height = -height;
            int from = height > 0 ? SIZE - Math.min(SIZE, height) : 0, to = height > 0 ? SIZE : Math.min(SIZE, -height);
            // Sixteen pixels are the whole column, whichever end they are counted from.
            if (to > from) { face.top[x] = from; face.end[x] = to; face.solid = true; }
            full &= from == 0 && to == SIZE;
            flat &= to == SIZE && face.top[x] == face.top[0];
        }
        face.full = full;
        face.flat = flat && face.solid;
        int angle = Byte.toUnsignedInt(shape.getAngle(across, down));
        face.angle = (shape.getAngle() & 1) != 0 ? 0 : angle;
        return face;
    }

    private int fullShape() {
        int[] uses = new int[shapes.length];
        for (int word : words) { int shape = chunks.length == 0 ? 0 : chunks[word & CHUNK][Chunk.PATTERNS_PER_CHUNK]; if (shape < uses.length) uses[shape]++; }
        int best = 0;
        for (int i = 1; i < shapes.length; i++) if (whole(shapes[i]) && (best == 0 || uses[i] > uses[best]
                || uses[i] == uses[best] && level(shapes[i]) && !level(shapes[best]))) best = i;
        return best;
    }

    /** An odd angle means that the way the player stands decides. */
    private static boolean level(SolidTile shape) { return shape.getAngle() == 0 || (shape.getAngle() & 1) != 0; }

    static boolean whole(SolidTile shape) {
        for (byte height : shape.heights) if (Math.abs(height) < SIZE) return false;
        for (byte width : shape.widths) if (Math.abs(width) < SIZE) return false;
        return true;
    }

    /** Walks through the act from everything that waits for a player: what cannot be reached lies behind the ground. */
    private byte[] explore(Level level) {
        boolean[] solid = new boolean[words.length], reached = new boolean[words.length];
        for (int i = 0; i < words.length; i++) solid[i] = face(words[i]).solid;
        int[] queue = new int[words.length];
        int tail = 0;
        for (var ring : level.getRings()) tail = start(ring.x(), ring.y(), solid, reached, queue, tail);
        for (var object : level.getObjects()) tail = start(object.x(), object.y(), solid, reached, queue, tail);
        if (tail == 0) for (int i = 0; i < words.length; i++) if (!solid[i]) { reached[i] = true; queue[tail++] = i; }
        for (int head = 0; head < tail; head++) {
            int x = queue[head] % width, y = queue[head] / width;
            for (int way = 0; way < 4; way++) {
                int nx = x + (way == 0 ? 1 : way == 1 ? -1 : 0), ny = y + (way == 2 ? 1 : way == 3 ? -1 : 0);
                if (!inside(nx, ny) || reached[ny * width + nx] || solid[ny * width + nx]) continue;
                reached[ny * width + nx] = true;
                queue[tail++] = ny * width + nx;
            }
        }
        // A way through the ground is drawn just like the ground around it, so nothing begins or ends there.
        var ground = new java.util.BitSet();
        for (int i = 0; i < words.length; i++) if (solid[i] && face(words[i]).full && face(words[i]).drawn == PIXELS) ground.set(words[i] & LOOK);
        byte[] kinds = new byte[words.length];
        for (int i = 0; i < words.length; i++)
            kinds[i] = solid[i] ? GROUND : reached[i] ? hidden(i % width, i / width, ground) ? UNKNOWN : OPEN : face(words[i]).drawn >= MOSTLY_DRAWN ? GROUND : UNKNOWN;
        return kinds;
    }

    private boolean hidden(int x, int y, java.util.BitSet ground) {
        for (int cy = Math.max(0, y - 1); cy <= Math.min(height - 1, y + 1); cy++) for (int cx = Math.max(0, x - 1); cx <= Math.min(width - 1, x + 1); cx++)
            if (!ground.get(word(cx, cy) & LOOK)) return false;
        return true;
    }

    private int start(int x, int y, boolean[] solid, boolean[] reached, int[] queue, int tail) {
        int cx = x >> 4, cy = y >> 4;
        if (!inside(cx, cy) || solid[cy * width + cx] || reached[cy * width + cx]) return tail;
        reached[cy * width + cx] = true;
        queue[tail] = cy * width + cx;
        return tail + 1;
    }

    /** Whether two cells side by side, or one above the other, look like one drawing: 0 for a perfect fit, 1 for none. */
    double mismatch(int first, int second, boolean below) {
        Face a = face(first), b = face(second);
        double sum = 0;
        for (int i = 0; i < SIZE; i++) {
            int p = below ? a.pixels[(SIZE - 1) * SIZE + i] : a.pixels[i * SIZE + SIZE - 1];
            int q = below ? b.pixels[i] : b.pixels[i * SIZE];
            sum += difference(p, q);
        }
        return sum / SIZE;
    }

    private double difference(int p, int q) {
        if (p == q) return 0;
        if (p == 0 || q == 0) return 1;
        int a = colour(p), b = colour(q);
        return (Math.abs((a >> 16) - (b >> 16)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255))) / 765.0;
    }
}
