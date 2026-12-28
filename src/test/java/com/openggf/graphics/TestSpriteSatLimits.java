package com.openggf.graphics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Independent boundary examples from Mode-5 SAT evaluation, not gameplay fixtures. */
class TestSpriteSatLimits {
    private static SpriteSatEntry piece(int x, int y, int width, int height, int pattern) {
        return SpriteSatEntry.of(x, y, width, height, pattern, 0, false, false, false, false);
    }

    @Test void disabledLineLimitsRetainEveryPieceAndFullWidthOnNativeAndWideRasters() {
        for (var raster : List.of(SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224),
                SpriteSatMaskPostProcessor.Raster.h32(0, 0, 224),
                SpriteSatMaskPostProcessor.Raster.extended(0, 0, 528, 224))) {
            var entries = new ArrayList<SpriteSatEntry>();
            int count = raster.hardwareWidth() / 16 + 1;
            for (int i = 0; i < count; i++) entries.add(piece(40, 20, 1, 1, i));
            assertEquals(count - 1, SpriteSatMaskPostProcessor.process(entries, false, raster).size());
            assertEquals(count, withoutLineLimits(entries, false, raster).size());

            entries.clear();
            for (int i = 0; i < 10; i++) entries.add(piece(400, 20, 4, 1, i));
            entries.add(piece(100, 20, 4, 2, 200));
            var body = withoutLineLimits(entries, false, raster).stream()
                    .filter(e -> e.piece().firstPatternIndex() == 200).findFirst().orElseThrow();
            assertEquals(4, body.piece().colCountTiles());
            assertEquals(2, body.piece().rowCountTiles());
            assertEquals(SpriteSatEntry.UNCLIPPED_TOP, body.visibleTopY());
        }
    }

    @Test void disabledLimitsRetainExplicitMaskingWithoutTotalTableCap() {
        var raster = SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224);
        var masked = List.of(piece(8, 20, 1, 1, 1), piece(40, 20, 1, 1, 0x7C0),
                piece(48, 20, 1, 1, 2), piece(80, 20, 1, 1, 200));
        var result = withoutLineLimits(masked, true, raster);
        assertEquals(1, result.size());
        assertEquals(1, result.getFirst().piece().firstPatternIndex());

        var crowded = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 100; i++) crowded.add(piece(40, i * 2, 1, 1, i));
        for (var mode : List.of(raster, SpriteSatMaskPostProcessor.Raster.h32(0, 0, 224),
                SpriteSatMaskPostProcessor.Raster.extended(0, 0, 528, 224))) {
            assertEquals(mode.tableSprites(), SpriteSatMaskPostProcessor.process(crowded, false, mode).size());
            assertEquals(crowded, withoutLineLimits(crowded, false, mode));
        }
    }

    @Test void disabledPixelBudgetDoesNotArmAMaskOnTheFollowingLine() {
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 10; i++) entries.add(piece(8, 20, 4, 1, i));
        entries.add(piece(-128, 28, 1, 1, 100));
        entries.add(piece(80, 28, 1, 1, 200));
        var raster = SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224);
        var nativeBody = SpriteSatMaskPostProcessor.process(entries, false, raster).stream()
                .filter(e -> e.piece().firstPatternIndex() == 200).findFirst().orElseThrow();
        assertEquals(29, nativeBody.visibleTopY());
        var unlimitedBody = withoutLineLimits(entries, false, raster).stream()
                .filter(e -> e.piece().firstPatternIndex() == 200).findFirst().orElseThrow();
        assertEquals(SpriteSatEntry.UNCLIPPED_TOP, unlimitedBody.visibleTopY());
    }

    @Test void partnersBeyondTheNativeRosterTakeNoBudgetButStayMasked() {
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 90; i++) entries.add(partner(piece(40, 20, 4, 1, i)));
        entries.add(piece(100, 20, 4, 1, 200));
        var result = SpriteSatMaskPostProcessor.process(entries, false);
        assertEquals(entries, result, "the partners and the object behind them all draw in full");

        // A mask still hides a partner submitted behind it, and a partner never arms one.
        var masked = List.of(partner(piece(8, 20, 1, 1, 1)), piece(-128, 20, 1, 1, 2), piece(80, 20, 1, 1, 3));
        assertTrue(SpriteSatMaskPostProcessor.process(masked, false).contains(masked.getLast()));
        var armed = List.of(piece(8, 20, 1, 1, 1), piece(-128, 20, 1, 1, 2), partner(piece(80, 20, 1, 1, 3)));
        assertFalse(SpriteSatMaskPostProcessor.process(armed, false).contains(armed.getLast()));
    }

    private static SpriteSatEntry partner(SpriteSatEntry e) {
        return new SpriteSatEntry(e.priorityBucket(), e.piece(), e.visibleTopY(), e.visibleBottomY(),
                e.presentationSubject(), null, e.tileOcclusionPaletteMask(), e.pixelOperation(), null, null, true);
    }

    private static List<SpriteSatEntry> withoutLineLimits(List<SpriteSatEntry> entries, boolean masks,
            SpriteSatMaskPostProcessor.Raster raster) {
        return SpriteSatMaskPostProcessor.processLogicalReusable(entries, masks,
                SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(raster), false);
    }

    @Test void countIsPerLineAndIndependentOfMaskFlagOrTilePriority() {
        for (boolean mask : new boolean[]{false, true}) {
            var entries = new ArrayList<SpriteSatEntry>();
            for (int i = 0; i < 20; i++) entries.add(piece(0, 16, 1, 1, i));
            assertEquals(20, SpriteSatMaskPostProcessor.process(entries, mask).size());
            entries.add(SpriteSatEntry.of(80, 20, 1, 1, 100, 0, false, false, true, true));
            var result = SpriteSatMaskPostProcessor.process(entries, mask);
            var last = result.stream().filter(e -> e.piece().firstPatternIndex() == 100).findFirst().orElseThrow();
            assertEquals(24, last.visibleTopY());
            assertEquals(28, last.visibleBottomY());
            assertTrue(last.piece().effectiveHighPriority(), "tile priority must not rescue the overflowing lines");
        }
    }

    @Test void pixelBudgetCountsOverlappingTransparentAndOffscreenWidths() {
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 9; i++) entries.add(piece(i % 2 == 0 ? -80 : 400, 20, 4, 1, i * 4));
        entries.add(piece(40, 20, 3, 1, 100)); // 288 + 24 = 312
        entries.add(piece(100, 20, 4, 1, 200)); // only the first 8 pixels fit
        entries.add(piece(200, 20, 1, 1, 300));
        var result = SpriteSatMaskPostProcessor.process(entries, false);
        var finalPiece = result.stream().filter(e -> e.piece().firstPatternIndex() == 200).findFirst().orElseThrow();
        assertEquals(0, finalPiece.piece().startColTile()); assertEquals(1, finalPiece.piece().colCountTiles());
        assertFalse(result.stream().anyMatch(e -> e.piece().firstPatternIndex() == 300));
    }

    @Test void overflowKeepsScreenLeftColumnsUnderBothFlipsAndPreexistingSourceClip() {
        for (boolean h : new boolean[]{false, true}) for (boolean v : new boolean[]{false, true}) {
            var entries = new ArrayList<SpriteSatEntry>();
            for (int i = 0; i < 9; i++) entries.add(piece(0, 20, 4, 1, 0));
            entries.add(piece(0, 20, 3, 1, 0)); // 312 pixels, 10 sprites
            entries.add(SpriteSatEntry.of(100, 20, 4, 2, 100, 0, h, v, false, false));
            var result = SpriteSatMaskPostProcessor.process(entries, false).stream()
                    .filter(e -> e.piece().firstPatternIndex() == 100).toList();
            assertEquals(2, result.size(), "overflow clips only the overlapping scanlines");
            var top = result.getFirst();
            assertEquals(h ? 3 : 0, top.piece().startColTile()); assertEquals(1, top.piece().colCountTiles());
            var draws = new ArrayList<Integer>();
            top.piece().forEachTile( (p, hf, vf, pal, x, y) -> {
                assertEquals(100, x); draws.add(p);
            });
            assertTrue(draws.contains(h ? 106 : 100));
            assertEquals(28, top.visibleBottomY());
            assertEquals(4, result.getLast().piece().colCountTiles());
        }
        var clipped = piece(100, 20, 4, 1, 100).clipRect(1, 3, 0, 1);
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 9; i++) entries.add(piece(0, 20, 4, 1, 0));
        entries.add(piece(0, 20, 3, 1, 0)); entries.add(clipped);
        assertFalse(SpriteSatMaskPostProcessor.process(entries, false).stream().anyMatch(e -> e.piece().firstPatternIndex() == 100));
    }

    @Test void exactlyFullPixelBudgetArmsFirstXZeroOnNextLineAndEmptyLineClearsIt() {
        var entries = overflowPrelude(10, 4); // ten 32px pieces cover lines 10..17
        entries.add(piece(-128, 18, 1, 1, 100)); // first X=0, with no same-line arming sprite
        entries.add(piece(20, 18, 1, 1, 200));
        entries.add(piece(-128, 27, 1, 1, 300)); // an empty line intervenes
        entries.add(piece(20, 27, 1, 1, 400));
        var result = SpriteSatMaskPostProcessor.process(entries, false);
        var hidden = result.stream().filter(e -> e.piece().firstPatternIndex() == 200).findFirst().orElseThrow();
        assertEquals(19, hidden.visibleTopY(), "only line 18 inherits the previous line's pixel overflow");
        assertSame(entries.getLast(), result.getLast(), "empty line clears carry");
    }

    @Test void countOverflowAloneDoesNotArmNextLineMask() {
        var entries = overflowPrelude(10, 1);
        for (int i = 10; i < 21; i++) entries.add(piece(0, 10, 1, 1, i));
        entries.add(piece(-128, 18, 1, 1, 100));
        entries.add(piece(20, 18, 1, 1, 200));
        var result = SpriteSatMaskPostProcessor.process(entries, false);
        assertSame(entries.getLast(), result.getLast());
    }

    @Test void maskedPiecesStillConsumeWidthAndArmCarry() {
        var entries = new ArrayList<SpriteSatEntry>();
        entries.add(piece(0, 10, 1, 1, 1)); // 8px arms current line
        entries.add(piece(-128, 10, 1, 1, 2)); // 8px masks the rest
        for (int i = 0; i < 9; i++) entries.add(piece(0, 10, 4, 1, 10 + i)); // 288px
        entries.add(piece(0, 10, 2, 1, 30)); // 16px reaches 320 while masked
        entries.add(piece(-128, 18, 1, 1, 100));
        entries.add(piece(20, 18, 1, 1, 200));
        var result = SpriteSatMaskPostProcessor.process(entries, false);
        assertEquals(2, result.size());
        assertEquals(1, result.getFirst().piece().firstPatternIndex());
        assertEquals(19, result.getLast().visibleTopY());
    }

    @Test void helperBehindCountLimitCannotMaskLaterLines() {
        var entries = overflowPrelude(10, 1);
        for (int i = 10; i < 20; i++) entries.add(piece(0, 10, 1, 1, i));
        entries.add(piece(0, 10, 1, 1, 0x7C0));
        entries.add(piece(0, 10, 1, 2, 0));
        entries.add(piece(20, 18, 1, 1, 200));
        // On lines 18..25 the zero-X companion has no arming piece and no carry.
        assertSame(entries.getLast(), SpriteSatMaskPostProcessor.process(entries, true).getLast());
    }

    @Test void markerAndCompanionConsumeCountAndPixels() {
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 18; i++) entries.add(piece(0, 10, 1, 1, i));
        entries.add(piece(0, 10, 1, 1, 0x7C0));
        entries.add(piece(0, 10, 1, 1, 0));
        entries.add(piece(40, 10, 1, 1, 200));
        assertEquals(18, SpriteSatMaskPostProcessor.process(entries, true).size());
        assertEquals(20, SpriteSatMaskPostProcessor.process(entries, false).size());
    }

    @Test void h32UsesSixteenPiecesAnd256PixelsRegardlessOfOuterViewport() {
        var raster = SpriteSatMaskPostProcessor.Raster.h32(32, 0, 224);
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 17; i++) entries.add(piece(40, 10, 1, 1, i));
        assertEquals(16, SpriteSatMaskPostProcessor.process(entries, false, raster).size());
        entries.clear();
        for (int i = 0; i < 10; i++) entries.add(piece(40, 10, 3, 1, i * 3));
        entries.add(piece(80, 10, 3, 1, 100));
        var last = SpriteSatMaskPostProcessor.process(entries, false, raster).getLast();
        assertEquals(100, last.piece().firstPatternIndex()); assertEquals(2, last.piece().colCountTiles());
    }

    @Test void nativeTableWalkStopsAt80Or64EvenWhenEarlierEntriesAreOnOtherLines() {
        for (int width : new int[]{256, 320}) {
            var entries = new ArrayList<SpriteSatEntry>();
            for (int i = 0; i < width / 4; i++) entries.add(piece(0, 100, 1, 1, 0));
            entries.add(piece(0, 10, 1, 1, 100));
            assertFalse(SpriteSatMaskPostProcessor.process(entries, false,
                    new SpriteSatMaskPostProcessor.Raster(0, 0, width, 224)).stream().anyMatch(e -> e.piece().firstPatternIndex() == 100));
        }
    }

    @Test void extendedRasterKeepsNativeCapacityAndMaskCarryWithoutNineBitWrapping() {
        var raster = SpriteSatMaskPostProcessor.Raster.extended(0, 0, 800, 224);
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 21; i++) entries.add(piece(0, 10, 1, 1, i));
        assertEquals(20, SpriteSatMaskPostProcessor.process(entries, false, raster).size());
        entries.clear();
        entries.add(piece(384, 10, 1, 1, 1)); // raw 512 must NOT turn into an X=0 mask
        entries.add(piece(600, 10, 1, 1, 2));
        assertEquals(2, SpriteSatMaskPostProcessor.process(entries, false, raster).size());
        entries.clear();
        for (int i = 0; i < 10; i++) entries.add(piece(0, 10, 4, 1, i));
        entries.add(piece(-128, 18, 1, 1, 100)); entries.add(piece(600, 18, 1, 1, 200));
        assertEquals(19, SpriteSatMaskPostProcessor.process(entries, false, raster).getLast().visibleTopY());
    }

    @Test void frameOriginAndPriorCallsCannotChangeAdmissionOrCarry() {
        var entries = overflowPrelude(10, 4);
        var baseline = SpriteSatMaskPostProcessor.process(entries, false);
        SpriteSatMaskPostProcessor.process(entries, true);
        assertEquals(baseline, SpriteSatMaskPostProcessor.process(entries, false));
        var origin = SpriteSatMaskPostProcessor.Raster.h40(1000, 2000, 224);
        var translated = List.of(piece(1020, 2020, 1, 1, 1), piece(872, 2020, 1, 1, 2), piece(1040, 2020, 1, 1, 3));
        var result = SpriteSatMaskPostProcessor.process(translated, false, origin);
        assertEquals(List.of(translated.getFirst()), result);
        assertEquals(baseline, SpriteSatMaskPostProcessor.process(entries, false));
    }

    @Test void clippedCompositeFragmentsRetainTheirOwnPresentationAndIndexedOperation() {
        var subject = new SpritePresentation.Subject("fragment", SpritePresentation.Part.BODY, false, 100);
        var ghost = new SpriteSatEntry.Ghost(0.375f, true);
        var fragment = SpriteSatEntry.of(100, 20, 4, 2, 100, 3, true, true, false, false)
                .withGhost(ghost).withTileOcclusionPaletteMask(5)
                .withPixelOperation(SpriteSatEntry.PixelOperation.SHADOW_15)
                .withPresentationSubject(subject).withVisibleScanlines(22, 34)
                .clipRows(0, 2).withMaskReplayRole(SpriteMaskReplayRole.PRE_MASK_FRONT);
        var fragments = new ArrayList<>(List.of(fragment));
        var group = piece(100, 20, 4, 2, 900).withReplayFragments(fragments);
        fragments.clear(); // Admission retains its own immutable art topology.
        var entries = overflowPrelude(20, 4);
        entries.removeLast(); // 288 pixels.
        entries.add(piece(0, 20, 3, 1, 0)); // 312 pixels before the native group.
        entries.add(group);
        var replay = SpriteSatMaskPostProcessor.process(entries, false).stream()
                .filter(entry -> entry.presentationSubject() == subject).toList();
        assertEquals(2, replay.size());
        assertEquals(List.of(22, 28), replay.stream().map(SpriteSatEntry::visibleTopY).toList());
        assertEquals(List.of(28, 34), replay.stream().map(SpriteSatEntry::visibleBottomY).toList());
        assertEquals(3, replay.getFirst().piece().startColTile(), "HFlip keeps the screen-left source column");
        assertEquals(1, replay.getFirst().piece().colCountTiles());
        assertEquals(4, replay.getLast().piece().colCountTiles());
        for (var entry : replay) {
            assertSame(subject, entry.presentationSubject());
            assertSame(ghost, entry.ghost());
            assertEquals(5, entry.tileOcclusionPaletteMask());
            assertEquals(SpriteSatEntry.PixelOperation.SHADOW_15, entry.pixelOperation());
            assertEquals(SpriteMaskReplayRole.PRE_MASK_FRONT, entry.piece().maskReplayRole());
            assertTrue(entry.piece().hFlip()); assertTrue(entry.piece().vFlip());
            assertEquals(3, entry.piece().paletteIndex());
        }
    }

    @Test void emptyFragmentsConsumeNativeAdmissionWhileNullFragmentsReplayThePiece() {
        var nativePiece = piece(20, 20, 1, 1, 100);
        assertNull(nativePiece.replayFragments());
        assertEquals(List.of(nativePiece), SpriteSatMaskPostProcessor.process(List.of(nativePiece), false));
        var empty = nativePiece.withReplayFragments(List.of());
        assertTrue(empty.replayFragments().isEmpty());
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 20; i++) entries.add(empty);
        entries.add(piece(40, 20, 1, 1, 200));
        assertTrue(SpriteSatMaskPostProcessor.process(entries, false).isEmpty(),
                "empty art still occupies the first twenty native line slots");
        assertEquals(List.of(nativePiece), SpriteSatMaskPostProcessor.process(
                List.of(empty.withReplayFragments(null)), false));
        assertThrows(UnsupportedOperationException.class, () -> empty.replayFragments().add(nativePiece));
    }

    @Test void logicalViewportPreservesAlignedContractsWithoutRounding350() {
        assertThrows(IllegalArgumentException.class, () -> new SpriteSatMaskPostProcessor.Raster(0, 0, 350, 224));
        assertThrows(IllegalArgumentException.class, () -> new SpriteSatMaskPostProcessor.Raster(0, 0, 350, 224, 320));
        assertThrows(IllegalArgumentException.class, () -> SpriteSatMaskPostProcessor.Raster.extended(0, 0, 350, 224));
        assertThrows(IllegalArgumentException.class, () -> SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 319, 224));
        assertThrows(IllegalArgumentException.class, () -> SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 350, 0));
        var logical = SpriteSatMaskPostProcessor.LogicalViewport.h40(17, 19, 350, 37);
        assertEquals(17, logical.x()); assertEquals(19, logical.y());
        assertEquals(350, logical.width()); assertEquals(37, logical.height());
        assertEquals(320, logical.hardwareWidth()); assertEquals(20, logical.lineSprites());
        assertEquals(80, logical.tableSprites());
        for (var raster : List.of(SpriteSatMaskPostProcessor.Raster.h32(17, 19, 37),
                SpriteSatMaskPostProcessor.Raster.h40(17, 19, 37),
                SpriteSatMaskPostProcessor.Raster.extended(17, 19, 640, 37),
                new SpriteSatMaskPostProcessor.Raster(17, 19, 640, 37, 256))) {
            var adapted = SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(raster);
            assertEquals(raster.x(), adapted.x()); assertEquals(raster.y(), adapted.y());
            assertEquals(raster.width(), adapted.width()); assertEquals(raster.height(), adapted.height());
            assertEquals(raster.hardwareWidth(), adapted.hardwareWidth());
            assertEquals(raster.lineSprites(), adapted.lineSprites()); assertEquals(raster.tableSprites(), adapted.tableSprites());
            var entries = List.of(piece(20, 20, 1, 1, 10), piece(344, 20, 1, 1, 20), piece(384, 20, 1, 1, 30));
            var expected = SpriteSatMaskPostProcessor.process(entries, false, raster);
            var actual = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, adapted));
            assertEquals(expected, actual);
        }
        assertTrue(SpriteSatMaskPostProcessor.process(null, false, null).isEmpty());
        assertTrue(SpriteSatMaskPostProcessor.process(List.of(), false, null).isEmpty());
    }

    @Test void logical350RetainsWholeIntersectingTileAndExcludesPieceStartingAt350() {
        for (int origin : new int[]{0, 1000}) {
            var viewport = SpriteSatMaskPostProcessor.LogicalViewport.h40(origin, 2000, 350, 224);
            var edge = piece(origin + 344, 2020, 1, 1, 100);
            var outside = piece(origin + 350, 2020, 1, 1, 200);
            var replay = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(List.of(edge, outside), false, viewport));
            assertEquals(List.of(edge), replay);
            assertSame(edge, replay.getFirst(), "destination clipping must retain the whole [344,352) source tile");
            var destinations = new ArrayList<Integer>();
            replay.getFirst().piece().forEachTile((p, h, v, pal, x, y) -> destinations.add(x));
            assertEquals(List.of(origin + 344), destinations);
        }
    }

    @Test void logical350ChargesWholeDeclaredWidthsForOffscreenEmptyAndSourceClippedArt() {
        var viewport = SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 350, 224);
        for (var charged : List.of(piece(350, 20, 4, 1, 0),
                piece(20, 20, 4, 1, 0).withReplayFragments(List.of()),
                piece(20, 20, 4, 1, 0).clipRect(2, 1, 0, 1),
                piece(20, 20, 4, 1, 0).clipRect(4, 0, 0, 1))) {
            var entries = new ArrayList<SpriteSatEntry>();
            for (int i = 0; i < 9; i++) entries.add(charged); // 288 declared pixels, independent of resident art.
            entries.add(piece(350, 20, 3, 1, 10)); // Offscreen still brings the total to 312.
            entries.add(piece(344, 20, 4, 1, 100));
            entries.add(piece(40, 20, 1, 1, 200));
            var replay = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport));
            var edge = replay.stream().filter(e -> e.piece().firstPatternIndex() == 100).findFirst().orElseThrow();
            assertEquals(0, edge.piece().startColTile()); assertEquals(1, edge.piece().colCountTiles());
            assertFalse(replay.stream().anyMatch(e -> e.piece().firstPatternIndex() == 200));
        }
    }

    @Test void logical350OverflowKeepsScreenLeftSourceColumnsUnderBothFlips() {
        var viewport = SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 350, 224);
        for (boolean h : new boolean[]{false, true}) for (boolean v : new boolean[]{false, true}) {
            var entries = overflowPrelude(20, 4);
            entries.removeLast(); entries.add(piece(350, 20, 3, 1, 0)); // 312 pixels.
            var edge = SpriteSatEntry.of(344, 20, 4, 2, 100, 0, h, v, false, false);
            entries.add(edge);
            var replay = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport));
            var slices = replay.stream().filter(e -> e.piece().firstPatternIndex() == 100).toList();
            assertEquals(2, slices.size());
            assertEquals(h ? 3 : 0, slices.getFirst().piece().startColTile());
            assertEquals(1, slices.getFirst().piece().colCountTiles());
            assertEquals(28, slices.getFirst().visibleBottomY());
            assertEquals(4, slices.getLast().piece().colCountTiles());
            assertEquals(28, slices.getLast().visibleTopY());
            var firstRowDestinations = new ArrayList<Integer>();
            slices.getFirst().piece().forEachTile((p, hf, vf, pal, x, y) -> firstRowDestinations.add(x));
            assertEquals(List.of(344, 344), firstRowDestinations);
            entries.set(entries.size() - 1, edge.clipRect(h ? 0 : 1, 3, 0, 2));
            var clipped = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport));
            var remaining = clipped.stream().filter(e -> e.piece().firstPatternIndex() == 100).toList();
            assertEquals(1, remaining.size(), "a source clip cannot reassign the sole admitted screen-left column");
            assertEquals(28, remaining.getFirst().visibleTopY());
        }
    }

    @Test void logical350UsesWideRawXWhileNativeRasterKeepsNineBitWrapping() {
        var entries = List.of(piece(20, 20, 1, 1, 10), piece(384, 20, 1, 1, 20), piece(40, 20, 1, 1, 30));
        var nativeReplay = SpriteSatMaskPostProcessor.process(entries, false);
        var wideReplay = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false,
                SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 350, 224)));
        assertEquals(List.of(entries.getFirst()), nativeReplay, "native raw X=512 wraps to an armed X=0 mask");
        assertEquals(List.of(entries.getFirst(), entries.getLast()), wideReplay, "wide raw X=512 stays nonzero even offscreen");
        assertEquals(nativeReplay, SpriteSatMaskPostProcessor.process(entries, false));
    }

    @Test void logical350RetainsPixelCarryCountOnlyAndEmptyLineReset() {
        var viewport = SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 350, 224);
        for (boolean fullPixels : new boolean[]{false, true}) {
            var entries = new ArrayList<SpriteSatEntry>();
            for (int i = 0; i < (fullPixels ? 10 : 21); i++) entries.add(piece(350, 10, fullPixels ? 4 : 1, 1, 0));
            entries.add(piece(-128, 18, 1, 1, 100)); entries.add(piece(344, 18, 1, 1, 200));
            entries.add(piece(-128, 27, 1, 1, 300)); entries.add(piece(344, 27, 1, 1, 400));
            var replay = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport));
            var first = replay.getFirst();
            assertEquals(fullPixels ? 19 : 18, Math.max(first.piece().y(), first.visibleTopY()));
            assertEquals(18, first.piece().y());
            if (fullPixels) {
                assertEquals(19, first.visibleTopY());
            } else {
                assertSame(entries.get(entries.size() - 3), first);
                assertEquals(SpriteSatEntry.UNCLIPPED_TOP, first.visibleTopY());
                assertEquals(SpriteSatEntry.UNCLIPPED_BOTTOM, first.visibleBottomY());
            }
            assertEquals(200, replay.getFirst().piece().firstPatternIndex());
            assertSame(entries.getLast(), replay.getLast(), "an empty scanline clears carry");
            assertEquals(replay, List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport)));
        }
    }

    @Test void logical350PreservesMarkerGhostDuplicateAndFifoSemantics() {
        var viewport = SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 350, 224);
        var ghost = piece(344, 20, 1, 1, 100).withGhost(new SpriteSatEntry.Ghost(.375f, true));
        var markerEntries = List.of(piece(20, 20, 1, 1, 0x7C0), ghost, piece(20, 20, 1, 1, 0), piece(40, 20, 1, 1, 200));
        var masked = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(markerEntries, true, viewport));
        assertEquals(List.of(ghost), masked, "the native companion skips ghosts without masking preceding ghosts");
        var unmasked = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(markerEntries, false, viewport));
        assertEquals(markerEntries, unmasked);
        assertEquals(masked, List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(markerEntries, true, viewport)));
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 20; i++) entries.add(piece(20 + i, 40, 1, 1, i));
        var laterGhost = piece(344, 40, 1, 1, 300).withGhost(ghost.ghost());
        entries.add(laterGhost); entries.add(piece(100, 40, 1, 1, 400)); entries.add(laterGhost);
        var replay = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport));
        assertEquals(22, replay.size());
        assertEquals(entries.subList(0, 20), replay.subList(0, 20));
        assertSame(laterGhost, replay.get(20)); assertSame(laterGhost, replay.get(21));
        var table = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 80; i++) table.add(piece(350, 100, 1, 1, 0));
        table.add(ghost); table.add(piece(344, 20, 1, 1, 500));
        assertEquals(List.of(ghost), List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(table, false, viewport)));
    }

    @Test void alignedH32AdapterKeepsItsInnerRasterInside350Presentation() {
        int presentationWidth = 350;
        var inner = SpriteSatMaskPostProcessor.Raster.h32((presentationWidth - 256) / 2, 7, 100);
        var viewport = SpriteSatMaskPostProcessor.LogicalViewport.fromAligned(inner);
        assertEquals(47, viewport.x()); assertEquals(256, viewport.width()); assertEquals(7, viewport.y());
        assertEquals(100, viewport.height()); assertEquals(256, viewport.hardwareWidth());
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 17; i++) entries.add(piece(55, 20, 1, 1, i));
        assertEquals(16, List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport)).size());
        entries.clear();
        for (int i = 0; i < 10; i++) entries.add(piece(55, 20, 3, 1, i));
        entries.add(piece(100, 20, 3, 1, 100));
        var pixels = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport));
        assertEquals(2, pixels.getLast().piece().colCountTiles());
        assertEquals(SpriteSatMaskPostProcessor.process(entries, false, inner), pixels);
        entries.clear();
        for (int i = 0; i < 64; i++) entries.add(piece(55, 80, 1, 1, i));
        entries.add(piece(55, 20, 1, 1, 100));
        assertFalse(List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(entries, false, viewport)).stream()
                .anyMatch(e -> e.piece().firstPatternIndex() == 100));
    }

    @Test void logical350CompositeEdgeRetainsFragmentMetadataAndSourceClips() {
        var subject = new SpritePresentation.Subject("logical-edge", SpritePresentation.Part.BODY, false, 100);
        var ghost = new SpriteSatEntry.Ghost(.375f, true);
        var source = SpriteSatEntry.of(336, 20, 2, 3, 100, 3, true, true, false, false);
        var fragment = new SpriteSatEntry(4, source.piece().withDebugSource("edge-fragment"))
                .withGhost(ghost).withPresentationSubject(subject).withTileOcclusionPaletteMask(5)
                .withPixelOperation(SpriteSatEntry.PixelOperation.SHADOW_15)
                .withMaskReplayRole(SpriteMaskReplayRole.PRE_MASK_FRONT)
                .clipRect(0, 1, 1, 1).withVisibleScanlines(29, 35);
        var outside = piece(352, 20, 1, 3, 200);
        var group = piece(344, 20, 1, 3, 900).withReplayFragments(List.of(fragment, outside));
        var replay = List.copyOf(SpriteSatMaskPostProcessor.processLogicalReusable(List.of(group), false,
                SpriteSatMaskPostProcessor.LogicalViewport.h40(0, 0, 350, 224)));
        assertEquals(List.of(fragment), replay, "[344,352) must reach fragment expansion whole before destination clipping");
        var edge = replay.getFirst();
        assertSame(subject, edge.presentationSubject()); assertSame(ghost, edge.ghost());
        assertEquals(4, edge.priorityBucket()); assertEquals(5, edge.tileOcclusionPaletteMask());
        assertEquals(SpriteSatEntry.PixelOperation.SHADOW_15, edge.pixelOperation());
        assertEquals(SpriteMaskReplayRole.PRE_MASK_FRONT, edge.piece().maskReplayRole());
        assertEquals("edge-fragment", edge.piece().debugSource()); assertEquals(3, edge.piece().paletteIndex());
        assertTrue(edge.piece().hFlip()); assertTrue(edge.piece().vFlip());
        assertEquals(0, edge.piece().startColTile()); assertEquals(1, edge.piece().colCountTiles());
        assertEquals(1, edge.piece().startRowTile()); assertEquals(1, edge.piece().rowCountTiles());
        assertEquals(29, edge.visibleTopY()); assertEquals(35, edge.visibleBottomY());
        var destinations = new ArrayList<Integer>();
        edge.piece().forEachTile((p, h, v, pal, x, y) -> {
            assertEquals(101, p); assertEquals(28, y); destinations.add(x);
        });
        assertEquals(List.of(344), destinations);
    }

    private static ArrayList<SpriteSatEntry> overflowPrelude(int y, int width) {
        var entries = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 10; i++) entries.add(piece(0, y, width, 1, i * width));
        return entries;
    }
}
