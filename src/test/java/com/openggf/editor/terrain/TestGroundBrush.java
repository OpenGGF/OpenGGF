package com.openggf.editor.terrain;

import com.openggf.editor.LevelEditorController;
import com.openggf.game.session.EditorCursorState;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Map;
import com.openggf.level.MutableLevel;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The ground brush in a zone whose every edge is drawn differently, so that a wrong piece shows. */
class TestGroundBrush {
    private static final int SIDE = 8, ACROSS = 8, DOWN = 4, WIDTH = ACROSS * SIDE, HEIGHT = DOWN * SIDE;
    /** Which neighbours of a cell are ground, as bits; what a cell looks like depends on nothing else. */
    private static final int[][] AROUND = {{0, -1}, {-1, 0}, {1, 0}, {0, 1}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}};

    private final LevelEditorController controller = new LevelEditorController();
    private MutableLevel level;
    private GroundBrush brush;

    @BeforeEach
    void setUp() { open(200); }

    /** An empty level in the art of the example act, with some free blocks. */
    private void open(int blocks) {
        level = MutableLevel.snapshot(new Zone(new boolean[HEIGHT][WIDTH], blocks));
        controller.attachLevel(level);
        var act = new ExampleAct(new Zone(example(), 256));
        brush = new GroundBrush(controller, () -> GroundKit.learn(act));
        brush.take();
        assertTrue(brush.active(), controller.statusText());
        assertFalse(brush.offersSlopes());
        while (brush.size() > 1) brush.resize(-1);
    }

    /** Floor, a high step, and islands with every corner there is. */
    private static boolean[][] example() {
        var ground = new boolean[HEIGHT][WIDTH];
        fill(ground, 0, 26, WIDTH, HEIGHT);
        fill(ground, 44, 18, WIDTH, 26);
        fill(ground, 4, 6, 20, 14);
        fill(ground, 8, 14, 16, 20);
        fill(ground, 26, 4, 34, 10);
        fill(ground, 24, 10, 40, 16);
        return ground;
    }

    private static void fill(boolean[][] ground, int left, int top, int right, int bottom) {
        for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) ground[y][x] = true;
    }

    @Test
    void whatIsDrawnJoinsUpWhateverTheOrder() {
        int[][] strokes = {{16, 12, 40, 12}, {16, 20, 40, 20}, {28, 8, 28, 24}, {44, 16, 52, 16}};
        for (int[] at : strokes) stroke(false, at);
        int[] once = shown();
        assertJoined();
        open(200);
        for (int i = strokes.length - 1; i >= 0; i--) stroke(false, strokes[i][2], strokes[i][3], strokes[i][0], strokes[i][1]);
        assertArrayEquals(once, shown());
        stroke(true, 28, 8, 28, 24);
        assertJoined();
        assertTrue(ground(24, 12) && !ground(28, 12) && ground(34, 12), "the eraser cuts it in two");
    }

    @Test
    void aStrokeIsOneStepAndCancellingLeavesNoTrace() {
        stroke(false, 8, 16, 24, 16);
        byte[] map = level.getMap().getData().clone();
        int[] before = shown();
        brush.press(false);
        moveTo(40, 8);
        brush.follow();
        assertFalse(java.util.Arrays.equals(before, shown()), "the level shows the stroke while it is drawn");
        brush.cancel();
        assertArrayEquals(map, level.getMap().getData());
        assertArrayEquals(before, shown());
        controller.undo();
        assertArrayEquals(new int[WIDTH * HEIGHT], shown());
        assertFalse(controller.hasUndoHistory(), "the whole drag was one step");
        controller.redo();
        assertArrayEquals(before, shown());
        assertJoined();
    }

    @Test
    void aStrokeThroughSomethingLockedLeavesItAndItsLock() {
        var spring = new ObjectSpawn(20 * 16, 16 * 16, 0x41, 0, 0, false, 16 * 16, 3);
        controller.executeCommand(new com.openggf.editor.commands.PlaceObjectSpawnCommand(level, spring));
        controller.selectPlacements(com.openggf.editor.selection.PlacementSelection.ofObject(3));
        controller.reach().toggleLock();
        stroke(false, 8, 16, 32, 16);
        stroke(true, 18, 16, 22, 16);
        assertFalse(ground(20, 16));
        assertEquals(List.of(spring), level.getObjects());
        assertTrue(controller.reach().locked(spring));
    }

    @Test
    void blocksPlacedByHandChangeOnlyWhereTheStrokeShowsIt() {
        int block = 7;
        for (int y = 0; y < SIDE; y++) for (int x = 0; x < SIDE; x++) level.setChunkInBlock(block, x, y, new ChunkDesc(0x3000 | number(255)));
        level.setBlockInMap(0, 4, 1, block);
        level.setBlockInMap(0, 6, 3, block);
        int[] before = shown();
        moveTo(26, 12);
        brush.press(false);
        moveTo(30, 12);
        brush.follow();
        var marked = new ArrayList<Integer>();
        for (int cell : brush.redrawn()) marked.add(cell);
        assertFalse(marked.isEmpty(), "ground that is joined to the block takes away some of its edge");
        int[] after = shown();
        for (int y = 0; y < HEIGHT; y++) for (int x = 32; x < WIDTH; x++)
            if (before[y * WIDTH + x] != after[y * WIDTH + x]) assertTrue(marked.contains(y * WIDTH + x), "cell " + x + "," + y + " changed unmarked");
        assertEquals(block, Byte.toUnsignedInt(level.getMap().getValue(0, 6, 3)), "a block further away is left alone");
        brush.release();
        controller.undo();
        assertEquals(block, Byte.toUnsignedInt(level.getMap().getValue(0, 4, 1)));
        assertArrayEquals(before, shown());
    }

    @Test
    void groundAtTheTopOfTheLevelHasASurfaceToStandOn() {
        stroke(false, 16, 0, 32, 0);
        stroke(false, 16, 2, 32, 2);
        assertTrue(ground(24, 0) && ground(24, 2));
        assertJoined();
    }

    @Test
    void aBlockThatOnlyALoopShowsIsNotTakenForAFreeOne() {
        open(6);
        for (int y = 0; y < SIDE; y++) for (int x = 0; x < SIDE; x++) level.setChunkInBlock(5, x, y, new ChunkDesc(0x3000 | number(255)));
        level.setBlockInMap(0, 7, 3, 0x80 | 5);
        int[] loop = level.getBlock(5).saveState();
        moveTo(10, 4);
        brush.press(false);
        moveTo(40, 14);
        brush.follow();
        brush.release();
        assertArrayEquals(loop, level.getBlock(5).saveState());
        assertEquals(0x80 | 5, Byte.toUnsignedInt(level.getMap().getValue(0, 7, 3)));
    }

    @Test
    void aFullLevelSaysSoAndKeepsWhatFitted() {
        open(5);
        moveTo(12, 12);
        brush.press(false);
        moveTo(52, 28);
        brush.follow();
        brush.release();
        assertTrue(controller.statusText().startsWith("The level has no room"), controller.statusText());
        assertJoined();
        controller.undo();
        assertArrayEquals(new int[WIDTH * HEIGHT], shown());
    }

    // ------------------------------------------------------------------ the brush

    private void moveTo(int x, int y) { controller.setWorldCursor(new EditorCursorState(x * 16, y * 16)); }

    /** Drags from one cell to another. */
    private void stroke(boolean erase, int... at) {
        moveTo(at[0], at[1]);
        brush.press(erase);
        moveTo(at[2], at[3]);
        brush.follow();
        brush.release();
    }

    // ------------------------------------------------------------------ what is in the level

    /** What each cell shows, as the number of the chunk that belongs there plus one; 0 for nothing. */
    private int[] shown() {
        int[] cells = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            var cell = level.getBlock(Byte.toUnsignedInt(level.getMap().getValue(0, x / SIDE, y / SIDE))).getChunkDesc(x % SIDE, y % SIDE);
            int[] chunk = level.getChunk(cell.getChunkIndex()).saveState();
            if (chunk[4] == 0) continue;
            assertEquals(3, cell.get() >> 12 & 3, "solid from every side at " + x + "," + y);
            // Tiles are numbered by the look they belong to, so a mirrored cell is told apart too.
            cells[y * WIDTH + x] = 1 + (chunk[0] & 0x7FF) / 4 + (cell.getHFlip() ? 1000 : 0) + (cell.getVFlip() ? 2000 : 0);
        }
        return cells;
    }

    private boolean ground(int x, int y) { return shown()[Math.clamp(y, 0, HEIGHT - 1) * WIDTH + Math.clamp(x, 0, WIDTH - 1)] != 0; }

    /** Every cell has the look that its neighbours ask for. */
    private void assertJoined() {
        int[] cells = shown();
        var ground = new boolean[HEIGHT][WIDTH];
        for (int i = 0; i < cells.length; i++) ground[i / WIDTH][i % WIDTH] = cells[i] != 0;
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++)
            if (ground[y][x]) assertEquals(look(ground, x, y), look(cells[y * WIDTH + x]), "cell " + x + "," + y);
    }

    /** The picture of a cell, mirrored or not. */
    private static String look(int shown) {
        return picture(LOOKS.get(shown % 1000 - 1), shown / 1000 % 2 == 1, shown / 2000 == 1);
    }
    private static String look(boolean[][] ground, int x, int y) { return picture(around(ground, x, y), false, false); }

    // ------------------------------------------------------------------ the art

    /** Everything that can stand around a cell, first the ground in the middle of ground. */
    private static final List<Integer> LOOKS = new ArrayList<>();
    static {
        boolean[][] ground = example();
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) if (ground[y][x] && !LOOKS.contains(around(ground, x, y))) LOOKS.add(around(ground, x, y));
    }

    private static int number(int around) { return LOOKS.indexOf(around) + 1; }

    /** Corners only count between two sides that are ground; beside and below the map the level goes on as it ends. */
    private static int around(boolean[][] ground, int x, int y) {
        int found = 0;
        for (int i = 0; i < AROUND.length; i++)
            if (y + AROUND[i][1] >= 0 && ground[Math.clamp(y + AROUND[i][1], 0, HEIGHT - 1)][Math.clamp(x + AROUND[i][0], 0, WIDTH - 1)]) found |= 1 << i;
        if ((found & 3) != 3) found |= 1 << 4;
        if ((found & 5) != 5) found |= 1 << 5;
        if ((found & 10) != 10) found |= 1 << 6;
        if ((found & 12) != 12) found |= 1 << 7;
        return found;
    }

    private static String picture(int around, boolean across, boolean down) {
        var picture = new StringBuilder();
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) picture.append((char) ('0' + colour(around, across ? 15 - x : x, down ? 15 - y : y)));
        return picture.toString();
    }

    /** Grass on top, bark at the sides, roots below and a stone in every inner corner. */
    private static int colour(int around, int x, int y) {
        if ((around & 1) == 0 && y < 4) return 5;
        if ((around & 8) == 0 && y > 12) return 7;
        if ((around & 2) == 0 && x < 3 || (around & 4) == 0 && x > 12) return 6;
        if ((around & 16) == 0 && x < 3 && y < 4 || (around & 32) == 0 && x > 12 && y < 4) return 9;
        if ((around & 64) == 0 && x < 3 && y > 12 || (around & 128) == 0 && x > 12 && y > 12) return 11;
        return 1;
    }

    private static final class Zone extends AbstractLevel {
        Zone(boolean[][] ground, int room) {
            super(0);
            patternCount = LOOKS.size() * 4 + 4;
            patterns = new Pattern[patternCount];
            for (int i = 0; i < patternCount; i++) patterns[i] = new Pattern();
            chunkCount = LOOKS.size() + 1;
            chunks = new Chunk[chunkCount];
            for (int i = 0; i < chunkCount; i++) chunks[i] = new Chunk();
            for (int look = 0; look < LOOKS.size(); look++) {
                for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++)
                    patterns[look * 4 + y / 8 * 2 + x / 8].setPixel(x % 8, y % 8, (byte) colour(LOOKS.get(look), x, y));
                chunks[look + 1].restoreState(new int[] {look * 4, look * 4 + 1, look * 4 + 2, look * 4 + 3, 1, 1});
            }
            chunks[0].restoreState(new int[] {patternCount - 1, patternCount - 1, patternCount - 1, patternCount - 1, 0, 0});
            blockCount = room;
            blocks = new Block[room];
            for (int i = 0; i < room; i++) blocks[i] = new Block(SIDE);
            map = new Map(1, ACROSS, DOWN);
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
                if (!ground[y][x]) continue;
                int block = 1 + y / SIDE * ACROSS + x / SIDE;
                map.setValue(0, x / SIDE, y / SIDE, (byte) block);
                blocks[block].setChunkDesc(x % SIDE, y % SIDE, new ChunkDesc(0x3000 | number(around(ground, x, y))));
            }
            byte[] whole = new byte[16];
            java.util.Arrays.fill(whole, (byte) 16);
            solidTileCount = 2;
            solidTiles = new SolidTile[] {new SolidTile(0, new byte[16], new byte[16], (byte) 0), new SolidTile(1, whole, whole.clone(), (byte) 0xFF)};
            palettes = new Palette[] {new Palette(), new Palette(), new Palette(), new Palette()};
            for (int i = 0; i < 16; i++) { var colour = palettes[0].getColor(i); colour.r = (byte) (i * 16); colour.g = (byte) (255 - i * 16); }
            objects = List.of();
            rings = List.of();
        }

        @Override public int getChunksPerBlockSide() { return SIDE; }
        @Override public int getBlockPixelSize() { return SIDE * 16; }
        @Override public int getPaletteCount() { return palettes.length; }
        @Override public Palette getPalette(int index) { return palettes[index]; }
        @Override public int getPatternCount() { return patternCount; }
        @Override public Pattern getPattern(int index) { return patterns[index]; }
        @Override public int getChunkCount() { return chunkCount; }
        @Override public Chunk getChunk(int index) { return chunks[index]; }
        @Override public int getBlockCount() { return blockCount; }
        @Override public Block getBlock(int index) { return blocks[index]; }
        @Override public SolidTile getSolidTile(int index) { return solidTiles[index]; }
        @Override public Map getMap() { return map; }
        @Override public List<ObjectSpawn> getObjects() { return objects; }
        @Override public List<RingSpawn> getRings() { return rings; }
        @Override public RingSpriteSheet getRingSpriteSheet() { return null; }
        @Override public int getMinX() { return 0; }
        @Override public int getMaxX() { return ACROSS * SIDE * 16 - 320; }
        @Override public int getMinY() { return 0; }
        @Override public int getMaxY() { return DOWN * SIDE * 16 - 224; }
        @Override public int getZoneIndex() { return 0; }
    }
}
