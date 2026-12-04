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
                    List<SpriteSatEntry> actual = new ArrayList<>(
                            SpriteSatMaskPostProcessor.processLogicalReusable(entries, mask, raster, limits));
                    assertEquals(expected, actual, "round " + round + " mask=" + mask + " limits=" + limits);
                    cases++;
                }
            }
        }
        assertEquals(6000, cases);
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
