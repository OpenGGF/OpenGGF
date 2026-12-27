package com.openggf.graphics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Differential pin for the row-bucketed SAT evaluation: randomized tables (markers and
 * companions, pre-mask front shells, ghosts, replay fragments, offscreen and clipped pieces,
 * line/pixel/table overflow) must admit exactly what the previous per-line full scan admitted.
 */
class TestSpriteSatMaskPostProcessorEquivalence {

    @Test
    void rowBucketedEvaluationMatchesFullScanOracle() {
        Random random = new Random(0x5A7_3B);
        var rasters = List.of(
                SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224)),
                SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(SpriteSatMaskPostProcessor.Raster.h32(40, 16, 224)),
                SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(
                        SpriteSatMaskPostProcessor.Raster.extended(-64, 100, 424, 240)),
                SpriteSatMaskPostProcessor.LogicalViewport.h40(12, -20, 397, 224));
        int cases = 0;
        for (int round = 0; round < 1500; round++) {
            var raster = rasters.get(round % rasters.size());
            List<SpriteSatEntry> entries = randomTable(random, round);
            for (boolean mask : new boolean[] {false, true}) {
                for (boolean limits : new boolean[] {false, true}) {
                    List<SpriteSatEntry> expected = LegacyOracle.process(entries, mask, raster, limits);
                    List<SpriteSatEntry> exact = new ArrayList<>(
                            SpriteSatMaskPostProcessor.processLogicalExact(entries, mask, raster, limits));
                    List<SpriteSatEntry> actual = new ArrayList<>(
                            SpriteSatMaskPostProcessor.processLogicalReusable(entries, mask, raster, limits));
                    assertEquals(expected, exact, "exact round " + round + " mask=" + mask + " limits=" + limits);
                    assertEquals(expected, actual, "fast/reusable round " + round + " mask=" + mask + " limits=" + limits);
                    cases++;
                }
            }
        }
        assertEquals(6000, cases);
    }

    @Test
    void fastPathAcceptsSafeTablesAndMatchesExactAcrossBoundariesAndModes() {
        var h40 = SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(SpriteSatMaskPostProcessor.Raster.h40(100, 50, 224));
        var h32 = SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(SpriteSatMaskPostProcessor.Raster.h32(100, 50, 224));
        var wide = SpriteSatMaskPostProcessor.LogicalViewport.h40(100, 50, 424, 224);

        // 1. Typical sparse gameplay table: HUD group with fragments, clipped piece, ghost, offscreen pieces,
        // and PRE_MASK_FRONT without any mask marker.
        var hudFrag1 = new SpriteSatEntry(RenderPriority.MIN,
                SpriteSatEntry.of(116, 58, 1, 1, 0x200, 0, false, false, true, true).piece(),
                58, 66, SpritePresentation.Subject.WORLD, null);
        var hudFrag2 = new SpriteSatEntry(RenderPriority.MIN,
                SpriteSatEntry.of(124, 58, 1, 1, 0x201, 0, true, false, true, true).piece(),
                58, 66, SpritePresentation.Subject.WORLD, null);
        var hudGroup = SpriteSatEntry.of(116, 58, 4, 2, 0, 0, false, false, true, true)
                .withReplayFragments(List.of(hudFrag1, hudFrag2));
        var sparse = List.of(
                hudGroup,
                SpriteSatEntry.of(160, 44, 2, 3, 0x100, 1, true, false, false, true), // top-clipped at rasterY=50
                SpriteSatEntry.of(180, 260, 2, 3, 0x110, 2, false, true, false, false), // bottom-clipped at 274
                SpriteSatEntry.of(40, 100, 2, 2, 0x120, 0, false, false, false, false), // left offscreen
                SpriteSatEntry.of(460, 100, 2, 2, 0x124, 0, false, false, false, false), // right offscreen on H40, inside on wide
                SpriteSatEntry.of(200, 120, 4, 2, 0x130, 1, false, false, false, false).clipRect(1, 2, 0, 2),
                SpriteSatEntry.of(220, 140, 2, 2, 0x140, 0, false, false, false, false)
                        .withMaskReplayRole(SpriteMaskReplayRole.PRE_MASK_FRONT),
                SpriteSatEntry.of(100 - 128, 160, 2, 2, 0x150, 0, false, false, false, false) // ghost at rawX=0 never arms/masks
                        .withGhost(new SpriteSatEntry.Ghost(0.5f, true)),
                SpriteSatEntry.of(240, 180, 2, 2, 0x7C0, 0, false, false, false, false) // trailing $07C0 with no companion
        );
        for (var viewport : List.of(h40, h32, wide)) {
            for (boolean mask : new boolean[] {false, true}) {
                for (boolean limits : new boolean[] {false, true}) {
                    org.junit.jupiter.api.Assertions.assertTrue(
                            SpriteSatMaskPostProcessor.acceptsFastPathForTest(sparse, mask, viewport, limits),
                            "expected fast path for sparse table viewport=" + viewport.width() + " mask=" + mask + " limits=" + limits);
                    assertMatchesExactAndOracle(sparse, mask, viewport, limits, "sparse");
                }
            }
        }

        // 2. More than 80 sprites (> table cap) with interleaved ghosts, staying under per-band limits.
        var over80 = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 95; i++) {
            int y = 50 + (i % 28) * 8;
            int x = 110 + (i / 28) * 24;
            over80.add(SpriteSatEntry.of(x, y, 2, 1, 0x100 + i, 0, false, false, false, false));
            if (i % 15 == 0) {
                over80.add(SpriteSatEntry.of(x + 8, y, 2, 1, 0x300 + i, 1, false, false, false, false)
                        .withGhost(new SpriteSatEntry.Ghost(0.4f, false)));
            }
        }
        for (var viewport : List.of(h40, wide)) {
            for (boolean limits : new boolean[] {false, true}) {
                org.junit.jupiter.api.Assertions.assertTrue(
                        SpriteSatMaskPostProcessor.acceptsFastPathForTest(over80, true, viewport, limits));
                assertMatchesExactAndOracle(over80, true, viewport, limits, "over80");
            }
        }

        // 3. S2 pause/title-style explicit X=0 mask sprite (x = rasterX - 128) and native 9-bit wrap (x = rasterX + 384).
        var s2ExplicitMask = List.of(
                SpriteSatEntry.of(120, 80, 2, 2, 0x100, 0, false, false, false, true),
                SpriteSatEntry.of(100 - 128, 80, 2, 2, 0x104, 0, false, false, false, false),
                SpriteSatEntry.of(160, 80, 2, 2, 0x108, 0, false, false, false, false));
        org.junit.jupiter.api.Assertions.assertFalse(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(s2ExplicitMask, false, h40, true));
        assertMatchesExactAndOracle(s2ExplicitMask, false, h40, true, "s2ExplicitMask");
        assertMatchesExactAndOracle(s2ExplicitMask, false, wide, false, "s2ExplicitMaskWide");

        var wrapMask = List.of(
                SpriteSatEntry.of(120, 80, 2, 2, 0x100, 0, false, false, false, true),
                SpriteSatEntry.of(100 + 384, 80, 2, 2, 0x104, 0, false, false, false, false), // biasedX=512 -> rawX=0 on H40, 512 on wide
                SpriteSatEntry.of(160, 80, 2, 2, 0x108, 0, false, false, false, false));
        org.junit.jupiter.api.Assertions.assertFalse(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(wrapMask, false, h40, true));
        org.junit.jupiter.api.Assertions.assertTrue(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(wrapMask, false, wide, true));
        assertMatchesExactAndOracle(wrapMask, false, h40, true, "wrapMaskH40");
        assertMatchesExactAndOracle(wrapMask, false, wide, true, "wrapMaskWide");

        // 4. S3K $07C0 mask sprite + companion + PRE_MASK_FRONT shell.
        var s3kMask = List.of(
                SpriteSatEntry.of(120, 80, 2, 2, 0x100, 0, false, false, false, true),
                SpriteSatEntry.of(140, 80, 1, 2, 0x7C0, 0, false, false, false, false),
                SpriteSatEntry.of(148, 80, 1, 2, 0x104, 0, false, false, false, false),
                SpriteSatEntry.of(160, 80, 2, 2, 0x108, 0, false, false, false, false),
                SpriteSatEntry.of(128, 80, 2, 2, 0x10C, 0, false, false, false, true)
                        .withMaskReplayRole(SpriteMaskReplayRole.PRE_MASK_FRONT));
        org.junit.jupiter.api.Assertions.assertFalse(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(s3kMask, true, h40, true));
        org.junit.jupiter.api.Assertions.assertTrue(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(s3kMask, false, h40, true));
        assertMatchesExactAndOracle(s3kMask, true, h40, true, "s3kMaskOn");
        assertMatchesExactAndOracle(s3kMask, false, h40, true, "s3kMaskOff");

        // 5. > 20 sprites on one line (line sprite cap) and >= 320px (pixel cap + carry-armed next line).
        var over20 = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 22; i++) {
            over20.add(SpriteSatEntry.of(110 + i * 8, 90, 1, 1, 0x100 + i, 0, false, false, false, false));
        }
        org.junit.jupiter.api.Assertions.assertFalse(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(over20, false, h40, true));
        org.junit.jupiter.api.Assertions.assertTrue(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(over20, false, h40, false));
        assertMatchesExactAndOracle(over20, false, h40, true, "over20Limited");
        assertMatchesExactAndOracle(over20, false, h40, false, "over20Unlimited");

        // Exactly 320px (40 tiles) on line 90 arms carry for line 91 (where an X=0 sprite sits).
        var exact320 = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 10; i++) {
            exact320.add(SpriteSatEntry.of(110 + i * 24, 90, 4, 1, 0x100 + i, 0, false, false, false, false));
        }
        exact320.add(SpriteSatEntry.of(120, 98, 2, 2, 0x200, 0, false, false, false, false));
        org.junit.jupiter.api.Assertions.assertFalse(
                SpriteSatMaskPostProcessor.acceptsFastPathForTest(exact320, false, h40, true));
        assertMatchesExactAndOracle(exact320, false, h40, true, "exact320");
    }

    private static void assertMatchesExactAndOracle(List<SpriteSatEntry> entries, boolean mask,
                                                    SpriteSatMaskPostProcessor.LogicalViewport viewport,
                                                    boolean limits, String label) {
        List<SpriteSatEntry> expected = LegacyOracle.process(entries, mask, viewport, limits);
        List<SpriteSatEntry> exact = new ArrayList<>(
                SpriteSatMaskPostProcessor.processLogicalExact(entries, mask, viewport, limits));
        List<SpriteSatEntry> actual = new ArrayList<>(
                SpriteSatMaskPostProcessor.processLogicalReusable(entries, mask, viewport, limits));
        assertEquals(expected, exact, label + " exact");
        assertEquals(expected, actual, label + " fast/reusable");
    }

    private static List<SpriteSatEntry> randomTable(Random random, int round) {
        int count = 1 + random.nextInt(round % 3 == 0 ? 130 : 40);
        // Dense rounds crowd a few lines so line, pixel and table budgets all overflow.
        int band = round % 2 == 0 ? 48 : 300;
        var entries = new ArrayList<SpriteSatEntry>(count);
        for (int i = 0; i < count; i++) {
            int x = -80 + random.nextInt(560);
            int y = -60 + random.nextInt(band + 60);
            int w = 1 + random.nextInt(4), h = 1 + random.nextInt(4);
            boolean marker = random.nextInt(12) == 0;
            int pattern = marker ? 0x7C0 : 0x100 + random.nextInt(0x600);
            SpriteSatEntry entry = SpriteSatEntry.of(marker && random.nextBoolean() ? 0 : x, y, w, h, pattern,
                    marker ? 0 : random.nextInt(4), !marker && random.nextInt(4) == 0,
                    !marker && random.nextInt(5) == 0, false, random.nextBoolean());
            if (random.nextInt(10) == 0) entry = entry.withMaskReplayRole(SpriteMaskReplayRole.PRE_MASK_FRONT);
            if (random.nextInt(8) == 0) {
                int top = y + random.nextInt(h * 8);
                entry = entry.withVisibleScanlines(top, top + random.nextInt(h * 8 + 1));
            }
            if (random.nextInt(6) == 0) {
                int col = random.nextInt(w), row = random.nextInt(h);
                entry = entry.clipRect(col, 1 + random.nextInt(w - col), row, 1 + random.nextInt(h - row));
            }
            if (random.nextInt(9) == 0) {
                var fragments = new ArrayList<SpriteSatEntry>();
                for (int f = random.nextInt(4); f >= 0; f--) {
                    int fy = y - 8 + random.nextInt(h * 8 + 8);
                    fragments.add(new SpriteSatEntry(RenderPriority.MIN,
                            SpriteSatEntry.of(x - 8 + random.nextInt(w * 8 + 8), fy, 1 + random.nextInt(2), 1,
                                    0x700 + f, 0, random.nextBoolean(), false, false, true).piece(),
                            fy, fy + 8, SpritePresentation.Subject.WORLD, null));
                }
                entry = entry.withReplayFragments(fragments);
            }
            if (random.nextInt(7) == 0) entry = entry.withGhost(new SpriteSatEntry.Ghost(0.5f, random.nextBoolean()));
            entries.add(entry);
        }
        return entries;
    }

    /** Verbatim pre-bucketing implementation (full scan of admitted entries per raster line). */
    private static final class LegacyOracle {
        private static final int MASK_TILE_WORD = 0x7C0;
        private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

        /** Presentation may relax sprite budgets; explicit masks remain native. */
        static List<SpriteSatEntry> process(List<SpriteSatEntry> entries, boolean spriteMaskEnabled,
                                                           SpriteSatMaskPostProcessor.LogicalViewport raster, boolean scanlineLimits) {
            Scratch scratch = SCRATCH.get();
            scratch.processed.clear();
            if (entries == null || entries.isEmpty()) return new ArrayList<>(scratch.processed);
            int size = entries.size();
            scratch.reset(size, raster.height());
            int firstMarker = -1;
            for (int i = 0; i < size; i++) {
                int companion = spriteMaskEnabled ? maskCompanion(entries, i) : -1;
                if (companion >= 0) {
                    scratch.control[i] = true;
                    scratch.control[companion] = true;
                    scratch.xOverride[i] = 1;
                    scratch.xOverride[companion] = 0;
                    if (firstMarker < 0) firstMarker = i;
                }
            }
            // Existing front-shell producers describe native entries preceding the mask,
            // although the object can submit them later. Place them before evaluation too:
            // they must compete for the same budgets as every other entry.
            int ordered = 0;
            for (int i = 0; i < size; i++) {
                if (i == firstMarker) {
                    for (int j = i + 1; j < size; j++) {
                        if (entries.get(j).piece().maskReplayRole() == SpriteMaskReplayRole.PRE_MASK_FRONT && !scratch.control[j]) {
                            scratch.order[ordered++] = j;
                        }
                    }
                }
                if (firstMarker >= 0 && i > firstMarker
                        && entries.get(i).piece().maskReplayRole() == SpriteMaskReplayRole.PRE_MASK_FRONT && !scratch.control[i]) continue;
                scratch.order[ordered++] = i;
            }
            int total = 0;
            int nativeEntries = 0;
            int tableSprites = raster.tableSprites();
            for (int slot = 0; slot < ordered; slot++) {
                int index = scratch.order[slot];
                if (!scanlineLimits || entries.get(index).isGhost() || nativeEntries++ < tableSprites) {
                    scratch.order[total++] = index;
                }
            }
            // Hoist admitted geometry into slot-ordered primitive arrays: the scanline loop
            // below visits every admitted entry on every raster line.
            int height = raster.height();
            int rasterX = raster.x();
            int rasterRight = raster.x() + raster.width();
            int rasterWidth = raster.width();
            int hardwareWidth = raster.hardwareWidth();
            int lineSprites = raster.lineSprites();
            int firstLine = Integer.MAX_VALUE;
            int endLine = Integer.MIN_VALUE;
            for (int slot = 0; slot < total; slot++) {
                int index = scratch.order[slot];
                SpriteSatEntry entry = entries.get(index);
                SpritePiece piece = entry.piece();
                int top = piece.y();
                int bottom = piece.endYExclusive();
                scratch.top[slot] = top;
                scratch.bottom[slot] = bottom;
                scratch.width[slot] = piece.widthTiles();
                scratch.ghost[slot] = entry.isGhost();
                scratch.inside[slot] = piece.endXExclusive() > rasterX && piece.x() < rasterRight;
                int rawX = scratch.xOverride[index];
                if (rawX < 0) {
                    int biasedX = piece.x() - rasterX + 128;
                    // Expanded raster coordinates exceed the native nine-bit SAT field.
                    rawX = rasterWidth <= 320 ? biasedX & 0x1FF : biasedX;
                }
                scratch.rawX[slot] = rawX;
                if (top < firstLine) firstLine = top;
                if (bottom > endLine) endLine = bottom;
            }
            // A line no entry covers only clears the carried mask arm, so evaluation may
            // start at the first covered line with nothing carried and stop after the last.
            int firstRow = (int) Math.max(0L, Math.min(height, (long) firstLine - raster.y()));
            int endRow = (int) Math.max(0L, Math.min(height, (long) endLine - raster.y()));
            boolean carry = false;
            for (int row = firstRow; row < endRow; row++) {
                int line = raster.y() + row;
                boolean armed = carry;
                boolean masked = false;
                carry = false;
                int count = 0;
                int pixels = 0;
                boolean nativeExhausted = false;
                for (int slot = 0; slot < total; slot++) {
                    if (line < scratch.top[slot] || line >= scratch.bottom[slot]) continue;
                    int index = scratch.order[slot];
                    if (scratch.ghost[slot]) {
                        if (!masked && scratch.inside[slot]) {
                            scratch.columns[index * height + row] = scratch.width[slot];
                        }
                        continue;
                    }
                    if (nativeExhausted) continue;
                    if (scanlineLimits && count++ == lineSprites) {
                        nativeExhausted = true;
                        continue;
                    }
                    if (scratch.rawX[slot] != 0) armed = true;
                    else if (armed) masked = true;
                    int widthTiles = scratch.width[slot];
                    int columns = scanlineLimits
                            ? Math.min(widthTiles, Math.max(0, (hardwareWidth - pixels) / 8))
                            : widthTiles;
                    pixels += widthTiles * 8;
                    if (!masked && !scratch.control[index] && scratch.inside[slot]) {
                        scratch.columns[index * height + row] = columns;
                    }
                    if (scanlineLimits && pixels >= hardwareWidth) {
                        carry = true;
                        nativeExhausted = true;
                    }
                }
            }
            for (int slot = 0; slot < total; slot++) {
                int index = scratch.order[slot];
                if (!scratch.control[index]) appendVisible(entries.get(index), index, raster, scratch);
            }
            return new ArrayList<>(scratch.processed);
        }

        private static int maskCompanion(List<SpriteSatEntry> entries, int index) {
            SpriteSatEntry entry = entries.get(index);
            if (entry.isGhost() || entry.piece().rawTileWordLow11() != MASK_TILE_WORD || entry.piece().hFlip() || entry.piece().vFlip()
                    || entry.piece().piecePriority() || (entry.piece().paletteIndex() & 3) != 0) return -1;
            // Ghosts do not occupy the native SAT link that selects the companion.
            for (int next = index + 1; next < entries.size(); next++) {
                if (!entries.get(next).isGhost()) return next;
            }
            return -1;
        }

        private static void appendVisible(SpriteSatEntry entry, int index, SpriteSatMaskPostProcessor.LogicalViewport raster, Scratch scratch) {
            int top = Math.max(Math.max(entry.piece().y(), entry.visibleTopY()), raster.y());
            int bottom = Math.min(Math.min(entry.piece().endYExclusive(), entry.visibleBottomY()), raster.y() + raster.height());
            int start = top;
            while (start < bottom) {
                int columns = scratch.columns[index * raster.height() + start - raster.y()];
                int end = start + 1;
                while (end < bottom && scratch.columns[index * raster.height() + end - raster.y()] == columns) end++;
                if (columns > 0) {
                    int left = entry.piece().hFlip() ? entry.piece().widthTiles() - columns : 0;
                    int right = entry.piece().hFlip() ? entry.piece().widthTiles() : columns;
                    left = Math.max(left, entry.piece().startColTile());
                    right = Math.min(right, entry.piece().startColTile() + entry.piece().colCountTiles());
                    if (right > left) {
                        boolean wholeColumns = left == entry.piece().startColTile()
                                && right - left == entry.piece().colCountTiles();
                        boolean wholeLines = start == Math.max(entry.piece().y(), entry.visibleTopY())
                                && end == Math.min(entry.piece().endYExclusive(), entry.visibleBottomY());
                        int visibleTop = wholeLines ? entry.visibleTopY() : start;
                        int visibleBottom = wholeLines ? entry.visibleBottomY() : end;
                        if (entry.replayFragments() != null) {
                            // Only the fragments are replayed. Intersect them with the admitted window directly.
                            appendReplayFragments(entry, left, right - left, visibleTop, visibleBottom, scratch.processed);
                        } else if (wholeColumns && wholeLines) {
                            scratch.processed.add(entry);
                        } else if (wholeColumns) {
                            scratch.processed.add(entry.withVisibleScanlines(start, end));
                        } else {
                            scratch.processed.add(entry.clipRectAndScanlines(left, right - left, entry.piece().startRowTile(),
                                    entry.piece().rowCountTiles(), visibleTop, visibleBottom));
                        }
                    }
                }
                start = end;
            }
        }

        private static void appendReplayFragments(SpriteSatEntry entry, int startColumn, int columnCount,
                int visibleTop, int visibleBottom, List<SpriteSatEntry> output) {
            SpritePiece admitted = entry.piece();
            int left = admitted.x() + (admitted.hFlip()
                    ? admitted.widthTiles() - startColumn - columnCount : startColumn) * 8;
            int right = left + columnCount * 8;
            int groupTop = Math.max(visibleTop, admitted.y());
            int groupBottom = Math.min(visibleBottom, admitted.endYExclusive());
            List<SpriteSatEntry> fragments = entry.replayFragments();
            for (int i = 0, n = fragments.size(); i < n; i++) {
                SpriteSatEntry fragment = fragments.get(i);
                int firstScreenCol = Math.max(0, Math.floorDiv(left - fragment.piece().x() + 7, 8));
                int endScreenCol = Math.min(fragment.piece().widthTiles(), Math.floorDiv(right - fragment.piece().x(), 8));
                int sourceLeft = fragment.piece().hFlip() ? fragment.piece().widthTiles() - endScreenCol : firstScreenCol;
                int sourceRight = fragment.piece().hFlip() ? fragment.piece().widthTiles() - firstScreenCol : endScreenCol;
                sourceLeft = Math.max(sourceLeft, fragment.piece().startColTile());
                sourceRight = Math.min(sourceRight, fragment.piece().startColTile() + fragment.piece().colCountTiles());
                int top = Math.max(groupTop, Math.max(fragment.piece().y(), fragment.visibleTopY()));
                int bottom = Math.min(groupBottom, Math.min(fragment.piece().endYExclusive(), fragment.visibleBottomY()));
                if (sourceRight > sourceLeft && bottom > top) {
                    output.add(fragment.clipRectAndScanlines(sourceLeft, sourceRight - sourceLeft,
                            fragment.piece().startRowTile(), fragment.piece().rowCountTiles(), top, bottom));
                }
            }
        }

        private static final class Scratch {
            final ArrayList<SpriteSatEntry> processed = new ArrayList<>();
            int[] columns = new int[0];
            int[] xOverride = new int[0];
            int[] order = new int[0];
            boolean[] control = new boolean[0];
            // Slot-ordered admitted geometry, valid for the current call only.
            int[] top = new int[0];
            int[] bottom = new int[0];
            int[] width = new int[0];
            int[] rawX = new int[0];
            boolean[] ghost = new boolean[0];
            boolean[] inside = new boolean[0];

            void reset(int size, int height) {
                int cells = Math.multiplyExact(size, height);
                if (columns.length < cells) columns = new int[cells];
                else Arrays.fill(columns, 0, cells, 0);
                if (order.length < size) {
                    order = new int[size];
                    xOverride = new int[size];
                    control = new boolean[size];
                    top = new int[size];
                    bottom = new int[size];
                    width = new int[size];
                    rawX = new int[size];
                    ghost = new boolean[size];
                    inside = new boolean[size];
                } else Arrays.fill(control, 0, size, false);
                Arrays.fill(xOverride, 0, size, -1);
            }
        }
    }
}
