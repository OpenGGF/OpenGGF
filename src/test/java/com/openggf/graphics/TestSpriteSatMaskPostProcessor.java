package com.openggf.graphics;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSpriteSatMaskPostProcessor {

    @Test
    void interleavedGhostsLeaveNativeTableLineAndPixelAdmissionUnchanged() {
        var raster = SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224);
        var line = new java.util.ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 21; i++) line.add(SpriteSatEntry.of(8 + i * 8, 0, 1, 1, 0x100 + i, 0,
                false, false, false, false));
        var pixels = new java.util.ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 11; i++) pixels.add(SpriteSatEntry.of(i * 24, 0, 4, 1, 0x200 + i * 4, 0,
                false, false, false, false));
        var table = new java.util.ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 80; i++) table.add(SpriteSatEntry.of(8, -32, 1, 1, 0x300 + i, 0,
                false, false, false, false));
        table.add(SpriteSatEntry.of(8, 0, 1, 1, 0x400, 0, false, false, false, false));
        for (var nativeEntries : List.of(line, pixels, table)) {
            List<SpriteSatEntry> expected = SpriteSatMaskPostProcessor.process(nativeEntries, false, raster);
            var augmented = new java.util.ArrayList<SpriteSatEntry>();
            for (SpriteSatEntry entry : nativeEntries) {
                augmented.add(SpriteSatEntry.of(16, 0, 4, 1, 0x500, 0, false, false, false, false)
                        .withGhost(new SpriteSatEntry.Ghost(0.5f, true)));
                augmented.add(entry);
            }
            List<SpriteSatEntry> actual = SpriteSatMaskPostProcessor.process(augmented, false, raster);
            assertEquals(expected, actual.stream().filter(entry -> !entry.isGhost()).toList());
            assertFalse(actual.stream().filter(SpriteSatEntry::isGhost).toList().isEmpty());
        }
    }

    @Test
    void ghostBetweenNativeMarkerAndCompanionDoesNotChangeTheirLinkOrLoseItsStyle() {
        SpriteSatEntry marker = SpriteSatEntry.of(0, 0, 1, 1, 0x7C0, 0, false, false, false, false);
        SpriteSatEntry companion = SpriteSatEntry.of(8, 0, 1, 1, 0x100, 0, false, false, false, false);
        SpriteSatEntry later = SpriteSatEntry.of(16, 0, 1, 2, 0x200, 0, false, false, false, false);
        SpriteSatEntry ghost = later.withGhost(new SpriteSatEntry.Ghost(0.25f, true));
        List<SpriteSatEntry> expected = SpriteSatMaskPostProcessor.process(List.of(marker, companion, later), true);
        List<SpriteSatEntry> actual = SpriteSatMaskPostProcessor.process(List.of(marker, ghost, companion, ghost, later), true);
        assertEquals(expected, actual.stream().filter(entry -> !entry.isGhost()).toList());
        List<SpriteSatEntry> ghosts = actual.stream().filter(SpriteSatEntry::isGhost).toList();
        assertEquals(2, ghosts.size(), "the earlier ghost is visible; the later ghost loses the mask band");
        assertEquals(8, ghosts.get(1).visibleTopY());
        assertEquals(ghost.ghost(), ghosts.get(1).ghost());
    }

    @Test
    void publicMaskedPassReturnsFreshRetainableResult() {
        SpriteSatEntry marker = SpriteSatEntry.of(108, 24, 2, 2, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry companion = SpriteSatEntry.of(100, 24, 2, 2, 0x25F, 0,
                false, false, false, false);
        SpriteSatEntry visible = SpriteSatEntry.of(100, 16, 4, 4, 0x200, 0,
                false, false, false, false);

        List<SpriteSatEntry> first = SpriteSatMaskPostProcessor.process(
                List.of(marker, companion, visible), true);
        List<SpriteSatEntry> retained = List.copyOf(first);
        SpriteSatEntry otherVisible = SpriteSatEntry.of(200, 16, 1, 1, 0x300, 0,
                false, false, false, false);
        List<SpriteSatEntry> second = SpriteSatMaskPostProcessor.process(
                List.of(marker, companion, otherVisible), true);

        assertFalse(first == second, "public results may be retained across later calls");
        assertEquals(retained, first);
        assertEquals(1, second.size());
    }

    @Test
    void reusableMaskedPassReusesEphemeralStorageAndNextCallInvalidatesContent() {
        SpriteSatEntry marker = SpriteSatEntry.of(108, 24, 2, 2, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry companion = SpriteSatEntry.of(100, 24, 2, 2, 0x25F, 0,
                false, false, false, false);
        SpriteSatEntry firstVisible = SpriteSatEntry.of(100, 16, 4, 4, 0x200, 0,
                false, false, false, false);
        SpriteSatEntry secondVisible = SpriteSatEntry.of(200, 16, 1, 1, 0x300, 0,
                false, false, false, false);

        List<SpriteSatEntry> first = SpriteSatMaskPostProcessor.processReusable(
                List.of(marker, companion, firstVisible), true);
        List<SpriteSatEntry> second = SpriteSatMaskPostProcessor.processReusable(
                List.of(marker, companion, secondVisible), true);

        assertSame(first, second);
        assertEquals(1, first.size());
        assertEquals(0x300, first.get(0).piece().firstPatternIndex());
    }

    @Test
    void maskPair_convertsToMaskBand_andClipsLaterPieceScanlines() {
        SpriteSatEntry earlierPiece = SpriteSatEntry.of(100, 0, 2, 2, 0x100, 0,
                false, false, false, false);
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 24, 2, 2, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 24, 2, 2, 0x25F, 0,
                false, false, false, false);
        SpriteSatEntry laterPiece = SpriteSatEntry.of(100, 16, 4, 4, 0x200, 0,
                false, false, false, false);

        List<SpriteSatEntry> processed = SpriteSatMaskPostProcessor.process(
                List.of(earlierPiece, maskMarker, maskCompanion, laterPiece), true);

        assertEquals(3, processed.size());
        assertSame(earlierPiece, processed.get(0), "entries before the mask are untouched");
        assertEquals(0x200, processed.get(1).piece().firstPatternIndex());
        assertEquals(16, processed.get(1).visibleTopY());
        assertEquals(24, processed.get(1).visibleBottomY());
        assertEquals(0x200, processed.get(2).piece().firstPatternIndex());
        assertEquals(40, processed.get(2).visibleTopY());
        assertEquals(48, processed.get(2).visibleBottomY());
        assertEquals(rows(16, 24, 40, 48), visibleScanlines(processed.subList(1, 3)).keySet());
    }

    @Test
    void bandStartingAndEndingMidTile_hidesOnlyThoseScanlines() {
        // One-tile mask pair at y=20..27; the later piece's tiles start at 16 and 24.
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 20, 1, 1, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 20, 1, 1, 0, 0,
                false, false, false, false);
        SpriteSatEntry laterPiece = SpriteSatEntry.of(100, 16, 1, 2, 0x200, 0,
                false, false, false, false);

        List<SpriteSatEntry> processed = SpriteSatMaskPostProcessor.process(
                List.of(maskMarker, maskCompanion, laterPiece), true);

        // Whole-tile clipping would have hidden rows 16..31 entirely.
        assertEquals(rows(16, 20, 28, 32), visibleScanlines(processed).keySet());
    }

    @Test
    void verticallyFlippedPiece_keepsSourceRowsOnTheirFlippedScanlines() {
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 24, 1, 1, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 24, 1, 1, 0, 0,
                false, false, false, false);
        SpriteSatEntry flipped = SpriteSatEntry.of(100, 16, 1, 4, 0x200, 0,
                false, true, false, false);

        Map<Integer, Integer> scanlines = visibleScanlines(SpriteSatMaskPostProcessor.process(
                List.of(maskMarker, maskCompanion, flipped), true));

        assertEquals(rows(16, 24, 32, 48), scanlines.keySet());
        // vFlip draws source row 3 at the top, row 0 at the bottom; screen row 24..31
        // (source row 2) is the one the mask removes.
        assertEquals(0x203, scanlines.get(16));
        assertEquals(0x201, scanlines.get(32));
        assertEquals(0x200, scanlines.get(47));
    }

    @Test
    void anyEarlierSpriteOnTheLineArmsTheMask_notOnlyTheMarker() {
        SpriteSatEntry earlier = SpriteSatEntry.of(10, 30, 1, 1, 0x100, 0,
                false, false, false, false);
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 24, 1, 1, 0x7C0, 0,
                false, false, false, false);
        // X=0 companion is two tiles tall: lines 24..39.
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 24, 1, 2, 0, 0,
                false, false, false, false);
        SpriteSatEntry laterPiece = SpriteSatEntry.of(100, 16, 1, 4, 0x200, 0,
                false, false, false, false);

        List<SpriteSatEntry> withEarlier = SpriteSatMaskPostProcessor.process(
                List.of(earlier, maskMarker, maskCompanion, laterPiece), true);
        // Marker arms 24..31, the earlier sprite 30..37; 38..39 have no earlier sprite.
        assertSame(earlier, withEarlier.get(0));
        assertEquals(rows(16, 24, 38, 48),
                visibleScanlines(withEarlier.subList(1, withEarlier.size())).keySet());

        List<SpriteSatEntry> markerOnly = SpriteSatMaskPostProcessor.process(
                List.of(maskMarker, maskCompanion, laterPiece), true);
        assertEquals(rows(16, 24, 32, 48), visibleScanlines(markerOnly).keySet());
    }

    @Test
    void sozEndBossNativeSat_masksBossPiecesThroughLine203() {
        // soz_completerun row 56840 (BK2 frame 339036), native SAT in link order.
        List<SpriteSatEntry> sat = List.of(
                SpriteSatEntry.of(16, 200, 2, 2, 0x7D4, 0, false, false, true, false),   // idx 6
                SpriteSatEntry.of(32, 200, 4, 2, 0x7D8, 1, false, false, true, false),   // idx 7 HUD lives
                SpriteSatEntry.of(-127, 192, 1, 4, 0x7C0, 0, false, false, false, false), // idx 8 marker
                SpriteSatEntry.of(-128, 192, 1, 4, 0, 0, false, false, false, false),     // idx 9 X=0
                SpriteSatEntry.of(212, 172, 4, 4, 0x3DC, 3, false, false, true, false),  // idx 19 boss
                SpriteSatEntry.of(244, 172, 4, 4, 0x3EC, 3, false, false, true, false),  // idx 20 boss
                SpriteSatEntry.of(276, 172, 1, 4, 0x3FC, 3, false, false, true, false)); // idx 21 boss

        List<SpriteSatEntry> processed = SpriteSatMaskPostProcessor.process(sat, true);

        assertEquals(5, processed.size());
        assertSame(sat.get(0), processed.get(0));
        assertSame(sat.get(1), processed.get(1));
        for (SpriteSatEntry boss : processed.subList(2, 5)) {
            assertEquals(rows(172, 192), visibleScanlines(List.of(boss)).keySet(),
                    "lines 192-223 are masked, so the boss's bottom rows 200-203 must not draw");
        }
    }

    @Test
    void tileWordWithFlipOrPaletteBitsIsNotAMaskMarker() {
        SpriteSatEntry flippedMarker = SpriteSatEntry.of(108, 24, 1, 1, 0x7C0, 0,
                true, false, false, false);
        SpriteSatEntry paletteMarker = SpriteSatEntry.of(108, 24, 1, 1, 0x7C0, 1,
                false, false, false, false);
        SpriteSatEntry next = SpriteSatEntry.of(100, 24, 1, 1, 0, 0,
                false, false, false, false);
        SpriteSatEntry laterPiece = SpriteSatEntry.of(100, 16, 1, 4, 0x200, 0,
                false, false, false, false);

        for (SpriteSatEntry marker : List.of(flippedMarker, paletteMarker)) {
            List<SpriteSatEntry> input = List.of(marker, next, laterPiece);
            assertEquals(input, SpriteSatMaskPostProcessor.process(input, true));
        }
    }

    @Test
    void disabledMask_keepsEntriesUnchanged() {
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 24, 2, 2, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 24, 2, 2, 0x25F, 0,
                false, false, false, false);

        List<SpriteSatEntry> processed = SpriteSatMaskPostProcessor.process(
                List.of(maskMarker, maskCompanion), false);

        assertEquals(2, processed.size());
        assertEquals(maskMarker, processed.get(0));
        assertEquals(maskCompanion, processed.get(1));
    }

    @Test
    void maskBand_clipsLaterHighPriorityPieceToo() {
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 24, 2, 2, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 24, 2, 2, 0x25F, 0,
                false, false, false, false);
        SpriteSatEntry laterHighPiece = SpriteSatEntry.of(100, 16, 4, 4, 0x220, 0,
                false, false, true, false);

        List<SpriteSatEntry> processed = SpriteSatMaskPostProcessor.process(
                List.of(maskMarker, maskCompanion, laterHighPiece), true);

        assertEquals(2, processed.size());
        assertEquals(rows(16, 24, 40, 48), visibleScanlines(processed).keySet());
        assertEquals(0x220, processed.get(0).piece().firstPatternIndex());
        assertEquals(0x220, processed.get(1).piece().firstPatternIndex());
    }

    @Test
    void helperPair_isConsumedAsMaskControl_andNotReplayedAsVisibleArt() {
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 24, 2, 2, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 24, 2, 2, 0x25F, 0,
                false, false, false, false);
        SpriteSatEntry laterPiece = SpriteSatEntry.of(100, 16, 4, 4, 0x200, 0,
                false, false, false, false);

        List<SpriteSatEntry> processed = SpriteSatMaskPostProcessor.process(
                List.of(maskMarker, maskCompanion, laterPiece), true);

        assertFalse(processed.stream().anyMatch(entry -> entry.piece().rawTileWordLow11() == 0x7C0));
        assertFalse(processed.stream().anyMatch(entry -> entry.piece().rawTileWordLow11() == 0x25F));
    }

    @Test
    void pixelOverflowArmsOnlyTheNextLineAcrossUncoveredLines() {
        var raster = SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224);
        for (int gap : new int[] {0, 8}) {
            var entries = new java.util.ArrayList<SpriteSatEntry>();
            // 11 x 32px on lines 0-7 reach the 320px budget on every line.
            for (int i = 0; i < 11; i++) entries.add(SpriteSatEntry.of(i * 24, 0, 4, 1, 0x200 + i * 4, 0,
                    false, false, false, false));
            int top = 8 + gap;
            // X=0 (biased 128) followed by a visible entry on the following covered lines.
            entries.add(SpriteSatEntry.of(-128, top, 1, 1, 0x300, 0, false, false, false, false));
            SpriteSatEntry later = SpriteSatEntry.of(40, top, 1, 1, 0x301, 0, false, false, false, false);
            entries.add(later);
            List<SpriteSatEntry> result = SpriteSatMaskPostProcessor.process(entries, false, raster);
            var visibleLater = result.stream().filter(entry -> entry.piece().firstPatternIndex() == 0x301).toList();
            if (gap == 0) {
                // Overflow on line 7 masks line 8 only.
                assertEquals(1, visibleLater.size());
                assertEquals(top + 1, visibleLater.getFirst().visibleTopY());
            } else {
                // An uncovered line clears the carried arm.
                assertEquals(List.of(later), visibleLater);
            }
        }
    }

    @Test
    void reusableUnclippedPassAllocatesNothingOnceWarm() {
        var raster = SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 320, 224);
        var entries = new java.util.ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 64; i++) entries.add(SpriteSatEntry.of((i % 16) * 16, (i / 16) * 40, 2, 2,
                0x100 + i * 4, 0, false, false, false, false));
        for (int i = 0; i < 2000; i++) SpriteSatMaskPostProcessor.processLogicalReusable(entries, true, raster, true);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 100; i++) SpriteSatMaskPostProcessor.processLogicalReusable(entries, true, raster, true);
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        assertEquals(64, SpriteSatMaskPostProcessor.processLogicalReusable(entries, true, raster, true).size());
        org.junit.jupiter.api.Assertions.assertTrue(allocated < 4096,
                "unclipped admission should reuse thread scratch, allocated " + allocated + " bytes");
    }

    @Test
    void fullyAdmittedCompositeFragmentsReuseTheirNormalizedEnvelopes() {
        var raster = SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 320, 224);
        var geometry = SpriteSatEntry.of(32, 40, 4, 2, 0, 0, false, false, false, false);
        var fragment = SpriteSatEntry.of(40, 48, 1, 1, 16, 0, false, false, false, false);
        var normalized = fragment.withVisibleScanlines(48, 56);
        var ordinary = List.of(geometry.withReplayFragments(List.of(fragment)));
        var bounded = List.of(geometry.withReplayFragments(List.of(normalized)));

        for (int i = 0; i < 2000; i++) {
            SpriteSatMaskPostProcessor.processLogicalReusable(ordinary, false, raster);
            SpriteSatMaskPostProcessor.processLogicalReusable(bounded, false, raster);
        }
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long ordinaryBytes = replayAllocatedBytes(threads, ordinary, raster);
        long boundedBytes = replayAllocatedBytes(threads, bounded, raster);
        assertTrue(boundedBytes * 2 < ordinaryBytes,
                "normalized fragments allocated " + boundedBytes + " bytes vs " + ordinaryBytes);
        assertEquals(List.of(normalized), SpriteSatMaskPostProcessor.processLogicalReusable(ordinary, false, raster));
        assertSame(normalized, SpriteSatMaskPostProcessor.processLogicalReusable(bounded, false, raster).getFirst());
    }

    private static long replayAllocatedBytes(com.sun.management.ThreadMXBean threads, List<SpriteSatEntry> entries,
            SpriteSatMaskPostProcessor.LogicalViewport raster) {
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1000; i++) SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, raster);
        return threads.getCurrentThreadAllocatedBytes() - before;
    }

    @Test
    void preMaskFrontPieces_areReplayedAheadOfMaskedPileEvenWhenCollectedLater() {
        SpriteSatEntry maskMarker = SpriteSatEntry.of(108, 24, 2, 2, 0x7C0, 0,
                false, false, false, false);
        SpriteSatEntry maskCompanion = SpriteSatEntry.of(100, 24, 2, 2, 0x25F, 0,
                false, false, false, false);
        SpriteSatEntry frontGlass = SpriteSatEntry.of(100, 16, 4, 4, 0x180, 0,
                false, false, true, false).withMaskReplayRole(SpriteMaskReplayRole.PRE_MASK_FRONT);
        SpriteSatEntry pile = SpriteSatEntry.of(100, 16, 4, 4, 0x200, 0,
                false, false, false, false);

        List<SpriteSatEntry> processed = SpriteSatMaskPostProcessor.process(
                List.of(maskMarker, maskCompanion, frontGlass, pile), true);

        assertEquals(3, processed.size());
        assertEquals(0x180, processed.get(0).piece().firstPatternIndex());
        assertEquals(0x200, processed.get(1).piece().firstPatternIndex());
        assertEquals(24, processed.get(1).visibleBottomY());
        assertEquals(0x200, processed.get(2).piece().firstPatternIndex());
        assertEquals(40, processed.get(2).visibleTopY());
    }

    /** Screen scanline to the source pattern drawn on it (first column only). */
    static Map<Integer, Integer> visibleScanlines(List<SpriteSatEntry> entries) {
        Map<Integer, Integer> lines = new TreeMap<>();
        for (SpriteSatEntry entry : entries) {
            entry.piece().forEachTile(
                    (patternIndex, hFlip, vFlip, paletteIndex, drawX, drawY) -> {
                        if (drawX != entry.piece().x()) {
                            return;
                        }
                        for (int row = entry.visibleTileRowStart(drawY); row < entry.visibleTileRowEnd(drawY); row++) {
                            lines.put(drawY + row, patternIndex);
                        }
                    });
        }
        return lines;
    }

    /** Union of half-open scanline ranges given as start/end pairs. */
    static TreeSet<Integer> rows(int... ranges) {
        TreeSet<Integer> rows = new TreeSet<>();
        for (int i = 0; i < ranges.length; i += 2) {
            for (int line = ranges[i]; line < ranges[i + 1]; line++) {
                rows.add(line);
            }
        }
        return rows;
    }
}
