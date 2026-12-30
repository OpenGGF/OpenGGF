package com.openggf.game.soniccd.program;

import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The Sonic CD title rewrites about 200 cloud tiles a frame and scrolls its water on every line.
 * Uploading each tile alone, or flushing each line whether or not it holds a tile, held an Android
 * phone at 28 frames a second and starved its audio. GL-free: a recording {@link GraphicsManager}
 * logs the calls the renderer makes.
 */
@Isolated
class TestCdProgramScreenDrawCost {
    private static final int BASE = PatternAtlasRange.RESULTS_SCREENS.base();
    private static final int CLOUD_TILES = 192;

    private final RecordingGraphics graphics = new RecordingGraphics();
    private final CdProgramScreenRenderer renderer = new CdProgramScreenRenderer();
    private EngineContext previous;

    @BeforeEach
    void installRecorder() {
        previous = EngineServices.current();
        EngineContext engine = mock(EngineContext.class);
        when(engine.graphics()).thenReturn(graphics);
        when(engine.configuration()).thenReturn(previous.configuration());
        EngineServices.configure(engine);
    }

    @AfterEach
    void restoreEngine() {
        EngineServices.configure(previous);
    }

    @Test
    void aFramesChangedTilesShareOneAtlasBatchThatClosesBeforeDrawing() {
        BitSet dirty = new BitSet();
        CdProgramScreenRenderer.Frame frame = frame(dirty, plane(4), line -> 0);
        renderer.draw(frame);
        graphics.events.clear();

        dirty.set(0x100, 0x100 + CLOUD_TILES);
        renderer.draw(frame);

        List<String> uploads = new ArrayList<>();
        uploads.add("atlas begin");
        for (int tile = 0; tile < CLOUD_TILES; tile++) uploads.add("update " + (BASE + 0x100 + tile));
        uploads.add("atlas end");
        assertEquals(uploads, graphics.events.subList(0, uploads.size()));
        assertEquals(1, count("atlas begin"));
        assertEquals(CLOUD_TILES, count("update"));
        assertTrue(count("draw") > 0);
        assertTrue(dirty.isEmpty());
    }

    @Test
    void lineScrolledWaterDrawsOnlyTheLinesAndPrioritiesThatHoldTiles() {
        // Four rows of tiles at low priority, each of the 224 lines at its own scroll.
        renderer.draw(frame(new BitSet(), plane(4), line -> line));

        List<String> expected = new ArrayList<>();
        for (int line = 0; line < 32; line++) expected.add("clip " + (223 - line) + " 1");
        expected.add("clip 0 224"); // low sprites
        expected.add("clip 0 224"); // high sprites
        assertEquals(expected, graphics.events.stream().filter(event -> event.startsWith("clip")).toList());
        assertEquals(expected.size(), count("flush"));
        for (int i = 0; i < graphics.events.size(); i++) {
            if (graphics.events.get(i).startsWith("clip")) {
                // Planes inspect the active batch before choosing a clip. Sprites always use the full clip.
                int open = graphics.events.get(i).equals("clip 0 224") ? i + 1 : i - 1;
                assertEquals("open", graphics.events.get(open));
            }
        }
    }

    @Test
    void adjacentScrollLinesCoverEveryPixelAtFractionalWindowScales() {
        graphics.viewportY = 17;
        for (int height : new int[]{720, 765, 1440}) {
            graphics.viewportHeight = height;
            graphics.bands.clear();
            renderer.draw(frame(new BitSet(), plane(28), line -> line));

            // The 224 one-line bands come first, then the two full-height sprite passes.
            assertEquals(226, graphics.bands.size());
            int edge = graphics.viewportY + height;
            for (int i = 0; i < 224; i++) {
                Band band = graphics.bands.get(i);
                // Neighbours meet, or both include a row whose centre is exactly on the tile edge between them.
                int shared = band.y() + band.height() - edge;
                assertTrue(shared == 0 || shared == 1, "viewport " + height + ", line " + i + ", shared " + shared);
                edge = band.y();
            }
            assertEquals(graphics.viewportY, edge);
        }
    }

    @Test
    void highPriorityTilesStillDrawAfterTheLowOnes() {
        int[] map = plane(1);
        map[64] = 0x8000 | 2;
        renderer.draw(frame(new BitSet(), map, line -> 0));

        List<String> draws = graphics.events.stream().filter(event -> event.startsWith("draw")).toList();
        assertEquals(40, Collections.frequency(draws, "draw " + (BASE + 1)));
        assertEquals("draw " + (BASE + 2), draws.get(40));
        assertEquals(41, draws.size());
    }

    @Test
    void aWideSpecialStageRepeatsTheFixedBackdropBehindTheFloorOutToBothEdges() {
        graphics.projection = 400;
        int[] planeB = new int[64 * 32];
        for (int row = 16; row < 28; row++) {
            for (int column = 0; column < 32; column++) planeB[row * 64 + column] = 3;
        }
        renderer.drawWideSpecialStage(new CdProgramScreenRenderer.Frame(new byte[0x800 * 32], new BitSet(),
                new int[64 * 32], planeB, new int[64], line -> 0, line -> 0, List.of(), 256, true), false, () -> { });

        assertEquals(400 / 8 * 12, count("draw " + (BASE + 3)));
    }

    @Test
    void aFixedOneScreenSceneryCarriesItsEdgeTilesOutwards() {
        graphics.projection = 400;
        int[] planeB = new int[64 * 32];
        planeB[5 * 64] = 4;
        planeB[5 * 64 + 1] = 5;
        planeB[5 * 64 + 31] = 6;
        renderer.drawWideSpecialStage(new CdProgramScreenRenderer.Frame(new byte[0x800 * 32], new BitSet(),
                new int[64 * 32], planeB, new int[64], line -> 0, line -> 0, List.of(), 256, true), true, () -> { });

        int side = (400 - 256) / 2 / 8;
        assertEquals(1 + side, count("draw " + (BASE + 4)));
        assertEquals(1, count("draw " + (BASE + 5)));
        assertEquals(1 + side, count("draw " + (BASE + 6)));
    }

    @Test
    void sideCellsReachBothEdgesOfAWideWindowInOneBatch() {
        renderer.draw(frame(new BitSet(), plane(0), line -> 0), (column, row) -> 7);
        assertEquals(0, count("draw"), "a native-width window has no sides");

        graphics.projection = 528;
        graphics.events.clear();
        List<Integer> columns = new ArrayList<>();
        renderer.draw(frame(new BitSet(), plane(0), line -> 0), (column, row) -> {
            if (row == 27) columns.add(column);
            return 7;
        });

        Collections.sort(columns);
        List<Integer> expected = new ArrayList<>();
        for (int column = -13; column < 0; column++) expected.add(column);
        for (int column = 40; column < 53; column++) expected.add(column);
        assertEquals(expected, columns);
        assertEquals(26 * 28, count("draw " + (BASE + 7)));
        assertEquals(1, graphics.events.subList(graphics.events.indexOf("draw " + (BASE + 7)), graphics.events.size())
                .stream().filter("flush"::equals).count());
    }

    @Test
    void theNativePictureMeetsItsSidesAtFractionalWindowScales() {
        graphics.projection = 528;
        graphics.viewportX = 9;
        // At 1023, 2145 and 3201 the left edge falls exactly on a pixel's centre.
        for (int width : new int[]{1023, 1697, 2145, 2560, 3200, 3201}) {
            graphics.viewportWidth = width;
            graphics.spans.clear();
            renderer.draw(frame(new BitSet(), plane(28), line -> 0), (column, row) -> 7);

            // The picture owns every pixel whose centre is in columns 104 to 424, counting the left edge only.
            int left = 9, right = 9;
            while ((left - 9 + 0.5) * 528 < 104.0 * width) left++;
            while ((right - 9 + 0.5) * 528 < 424.0 * width) right++;
            assertFalse(graphics.spans.isEmpty());
            for (Span span : graphics.spans) assertEquals(new Span(left, right), span, "window " + width);
        }
    }

    @Test
    void everyPixelRowIsPaintedOnceWhicheverTileTheGpuGivesATiedRowTo() {
        // 16:9 and 21:9 pictures on 1080p, 1440p, 4K and phone screens, then heights whose tile edges never tie.
        for (int height : new int[]{815, 1018, 1075, 1086, 1358, 1434, 2150, 720, 1080, 1440}) {
            for (int vscroll : new int[]{0, 3}) {
                graphics.viewportHeight = height;
                graphics.rows.clear();
                renderer.draw(new CdProgramScreenRenderer.Frame(new byte[0x800 * 32], new BitSet(), plane(32),
                        new int[64 * 32], new int[64], line -> line, line -> 0, List.of(), 320, true, vscroll, 0));
                for (boolean upperTileWins : new boolean[]{true, false}) {
                    int[] painted = new int[height];
                    for (TileRow tile : graphics.rows) tile.paint(painted, height, upperTileWins);
                    for (int row = 0; row < height; row++)
                        assertEquals(1, painted[row], "height " + height + ", vscroll " + vscroll + ", row " + row);
                }
            }
        }
    }

    private long count(String prefix) {
        return graphics.events.stream().filter(event -> event.startsWith(prefix)).count();
    }

    /** A plane whose first {@code rows} rows are tile 1. */
    private static int[] plane(int rows) {
        int[] map = new int[64 * 32];
        for (int cell = 0; cell < rows * 64; cell++) map[cell] = 1;
        return map;
    }

    private static CdProgramScreenRenderer.Frame frame(BitSet dirty, int[] planeA, IntUnaryOperator scrollA) {
        return new CdProgramScreenRenderer.Frame(new byte[0x800 * 32], dirty, planeA, new int[64 * 32],
                new int[64], scrollA, line -> 0, List.of(), 320, true);
    }

    private record Band(int y, int height) { }

    private record Span(int left, int right) { }

    /** One row of tiles at native line {@code top}, drawn through a scissor of {@code height} rows from {@code y} up. */
    private record TileRow(int y, int height, int top) {
        void paint(int[] painted, int viewport, boolean upperTileWins) {
            for (int row = y; row < y + height; row++) {
                // A row's centre, from the bottom, against the tile's edges; all in 1/448ths of a pixel.
                int centre = (2 * row + 1) * 224, low = 2 * (216 - top) * viewport, high = 2 * (224 - top) * viewport;
                if (centre > low && centre < high || centre == (upperTileWins ? low : high)) painted[row]++;
            }
        }
    }

    private static final class RecordingGraphics extends GraphicsManager {
        final List<Band> bands = new ArrayList<>();
        final List<Span> spans = new ArrayList<>();
        final Set<TileRow> rows = new LinkedHashSet<>();
        int viewportX, viewportWidth;
        private int clipY, clipHeight;
        int viewportY, viewportHeight = 224;
        final List<String> events = new ArrayList<>();
        int projection = 320;

        @Override public boolean isHeadlessMode() { return false; }
        @Override public int getProjectionWidth() { return projection; }
        @Override public int getViewportX() { return viewportX; }
        @Override public int getViewportY() { return viewportY; }
        @Override public int getViewportWidth() { return viewportWidth > 0 ? viewportWidth : projection; }
        @Override public int getViewportHeight() { return viewportHeight; }
        @Override public void beginPatternAtlasBatch() { events.add("atlas begin"); }
        @Override public void endPatternAtlasBatch() { events.add("atlas end"); }
        @Override public void cachePatternTexture(Pattern pattern, int id) { events.add("cache " + id); }
        @Override public void updatePatternTexture(Pattern pattern, int id) { events.add("update " + id); }
        @Override public void cachePaletteTexture(Palette palette, int line) { }
        @Override public void enableScissor(int x, int y, int width, int height) {
            bands.add(new Band(y, height));
            spans.add(new Span(x, x + width));
            clipY = y - getViewportY();
            clipHeight = height;
            events.add("clip " + y + " " + height);
        }
        @Override public void disableScissor() { }
        @Override public void beginPatternBatch() { events.add("open"); }
        @Override public void renderPatternWithId(int id, PatternDesc desc, int x, int y) {
            rows.add(new TileRow(clipY, clipHeight, y));
            events.add("draw " + id);
        }
        @Override public void flushPatternBatch() { events.add("flush"); }
        @Override public void flushScreenSpace() { }
    }
}
