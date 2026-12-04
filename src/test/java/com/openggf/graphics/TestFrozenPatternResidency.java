package com.openggf.graphics;

import com.openggf.level.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

/** Physical bytes, rather than a virtual-ID version cache, own frozen art residency. */
class TestFrozenPatternResidency {
    private final PatternAtlas atlas = new PatternAtlas(16, 8);
    private final TestPatternAtlasDirtyUploads.RecordingSink sink = new TestPatternAtlasDirtyUploads.RecordingSink();
    private static SpritePresentation.PatternVersion version(int value) {
        byte[] pixels = new byte[64]; java.util.Arrays.fill(pixels, (byte) value);
        return SpritePresentation.patternVersion(pixels);
    }
    private void resident() {
        atlas.cachePatternHeadless(null, 0);
        atlas.beginBatch(); atlas.endBatch();
        atlas.assignHeadlessTextureIdsForTesting(); atlas.setUploadSink(sink);
    }
    @Test void unchangedSkipsAndChangedAndABAUploadExactPixels() {
        resident();
        atlas.restoreFrozenPattern(version(1), 0, false);
        atlas.restoreFrozenPattern(version(1), 0, false);
        assertEquals(1, sink.uploads.size());
        assertEquals(version(1), atlas.scenePatternSample(0));
        atlas.restoreFrozenPattern(version(2), 0, false);
        atlas.restoreFrozenPattern(version(1), 0, false);
        assertEquals(3, sink.uploads.size());
        for (int i = 0; i < 3; i++) {
            byte[] expected = new byte[64]; java.util.Arrays.fill(expected, (byte) (i == 1 ? 2 : 1));
            assertArrayEquals(expected, sink.uploads.get(i).pixels());
        }
        atlas.cleanupHeadless();
    }
    @Test void sampleOnlyHeadlessPublicationDoesNotCertifyPhysicalBytes() {
        atlas.restoreFrozenPattern(version(7), 0, true);
        resident();
        atlas.restoreFrozenPattern(version(7), 0, false);
        assertEquals(1, sink.uploads.size());
        atlas.cleanupHeadless();
    }
    @Test void aliasesAndReusedSlotsReadCurrentPhysicalOccupant() {
        resident();
        atlas.restoreFrozenPattern(version(1), 0, false);
        assertTrue(atlas.aliasEntry(1, 0));
        atlas.restoreFrozenPattern(version(2), 1, false);
        atlas.restoreFrozenPattern(version(1), 0, false);
        assertEquals(3, sink.uploads.size(), "alias writes invalidate the other entry’s slot match");
        int slot = atlas.getEntry(0).slot();
        atlas.removeEntry(0); atlas.removeEntry(1);
        atlas.cachePatternHeadless(null, 2);
        assertEquals(slot, atlas.getEntry(2).slot());
        atlas.restoreFrozenPattern(version(1), 2, false);
        assertEquals(3, sink.uploads.size(), "equal bytes in a reused slot need no upload");
        atlas.restoreFrozenPattern(version(3), 2, false);
        assertEquals(4, sink.uploads.size());
        atlas.cleanupHeadless();
    }
    @Test void sampleOnlyPublicationAfterLiveUploadDoesNotCertifyChangedArt() {
        resident();
        atlas.init();
        var pattern = new Pattern();
        pattern.setPixel(0, 0, (byte) 1);
        atlas.cachePattern(pattern, 0);
        var first = atlas.scenePatternSample(0);
        atlas.restoreFrozenPattern(new SpritePresentation.PatternVersion(1, 0, 0, 0), 0, false);
        assertSame(first, atlas.scenePatternSample(0), "a matching live write skips sample replacement");
        assertEquals(1, sink.uploads.size());

        pattern.setPixel(0, 0, (byte) 2);
        atlas.cachePatternHeadless(pattern, 0);
        var second = atlas.scenePatternSample(0);
        assertEquals(new SpritePresentation.PatternVersion(2, 0, 0, 0), second);
        assertEquals(1, sink.uploads.size());

        atlas.restoreFrozenPattern(second, 0, false);
        assertEquals(2, sink.uploads.size());
        assertEquals(2, sink.uploads.getLast().pixels()[0]);
        atlas.restoreFrozenPattern(new SpritePresentation.PatternVersion(2, 0, 0, 0), 0, false);
        assertSame(second, atlas.scenePatternSample(0));
        assertEquals(2, sink.uploads.size());

        pattern.setPixel(0, 0, (byte) 18);
        atlas.updatePattern(pattern, 0);
        assertEquals(18, sink.uploads.getLast().pixels()[0]);
        atlas.restoreFrozenPattern(second, 0, false);
        assertEquals(4, sink.uploads.size(), "raw bytes with equal nibbles still require restoration");
        assertEquals(2, sink.uploads.getLast().pixels()[0]);
    }

    @Test void uninitializedPublicationDoesNotCertifyEvenWhenTheSampleAlreadyExists() {
        resident();
        var pattern = new Pattern();
        pattern.setPixel(0, 0, (byte) 4);
        atlas.cachePattern(pattern, 0);
        assertEquals(new SpritePresentation.PatternVersion(4, 0, 0, 0), atlas.scenePatternSample(0));
        assertTrue(sink.uploads.isEmpty());

        atlas.init();
        atlas.restoreFrozenPattern(new SpritePresentation.PatternVersion(4, 0, 0, 0), 0, false);
        assertEquals(1, sink.uploads.size());
        assertEquals(4, sink.uploads.getFirst().pixels()[0]);
    }

    @Test void samplesStayIndependentAcrossAliasesAndRelease() {
        resident();
        int alias = PatternAtlasRange.OBJECTS.base();
        atlas.restoreFrozenPattern(version(1), 0, false);
        assertTrue(atlas.aliasEntry(alias, 0));
        assertNull(atlas.scenePatternSample(alias));
        atlas.restoreFrozenPattern(version(2), alias, false);
        assertEquals(version(1), atlas.scenePatternSample(0));
        assertEquals(version(2), atlas.scenePatternSample(alias));

        assertTrue(atlas.removeEntry(alias));
        assertEquals(version(2), atlas.scenePatternSample(alias), "entry removal retains CPU art");
        atlas.releaseScenePatternSample(alias);
        assertNull(atlas.scenePatternSample(alias));
        assertEquals(version(1), atlas.scenePatternSample(0));
        assertTrue(atlas.aliasEntry(alias, 0));
        atlas.restoreFrozenPattern(version(1), 0, false);
        assertEquals(3, sink.uploads.size(), "the alias had overwritten the shared slot");
        atlas.restoreFrozenPattern(version(2), alias, false);
        assertEquals(4, sink.uploads.size());
        assertEquals(version(2), atlas.scenePatternSample(alias));
    }

    @Test void fullPageDirtySurvivesEqualRestoreAndNestedBatch() {
        resident(); atlas.restoreFrozenPattern(version(1), 0, false); sink.reset();
        atlas.markPageFullyDirty(0);
        atlas.beginBatch(); atlas.beginBatch();
        atlas.restoreFrozenPattern(version(1), 0, false);
        atlas.endBatch(); assertTrue(sink.uploads.isEmpty());
        atlas.endBatch();
        assertEquals(1, sink.uploads.size()); assertEquals(16 * 8, sink.bytesUploaded);
        atlas.cleanupHeadless();
    }
    @Test void equalRestoreRetriesFailedUpload() {
        resident();
        atlas.setUploadSink(new PatternAtlas.AtlasUploadSink() {
            public void begin(int texture) { }
            public void upload(byte[] bytes, int offset, int stride, int x, int y, int width, int height) {
                throw new IllegalStateException("upload failed");
            }
            public void end() { }
        });
        assertThrows(IllegalStateException.class, () -> atlas.restoreFrozenPattern(version(9), 0, false));
        var failedSample = atlas.scenePatternSample(0);
        atlas.setUploadSink(sink);
        var retrySample = version(9);
        atlas.restoreFrozenPattern(retrySample, 0, false);
        assertNotSame(failedSample, atlas.scenePatternSample(0), "a failed upload must take the slow path");
        assertSame(retrySample, atlas.scenePatternSample(0));
        assertEquals(1, sink.uploads.size());
        atlas.restoreFrozenPattern(version(9), 0, false);
        assertSame(retrySample, atlas.scenePatternSample(0), "the successful retry certifies the sample");
        assertEquals(1, sink.uploads.size());
        atlas.cleanupHeadless();
    }
    @Test void ordinaryWritesRemainImmediateAndCleanupDropsPhysicalAuthority() {
        resident();
        var pattern = new Pattern(); pattern.setPixel(0, 0, (byte) 17);
        // Ordinary uploads retain byte values; nibble equality alone must not skip frozen replay.
        atlas.uploadPattern(pattern, atlas.getEntry(0));
        atlas.uploadPattern(pattern, atlas.getEntry(0));
        atlas.restoreFrozenPattern(new SpritePresentation.PatternVersion(1, 0, 0, 0), 0, false);
        assertEquals(3, sink.uploads.size()); assertEquals(1, sink.uploads.getLast().pixels()[0]);
        atlas.cleanupHeadless(); resident();
        atlas.restoreFrozenPattern(new SpritePresentation.PatternVersion(1, 0, 0, 0), 0, false);
        assertEquals(4, sink.uploads.size());
        atlas.cleanupHeadless();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void frozenRestoreRetriesFailedOrdinaryUpload(int failurePhase) {
        resident();
        atlas.restoreFrozenPattern(version(1), 0, false);
        sink.reset();
        atlas.setUploadSink(new PatternAtlas.AtlasUploadSink() {
            public void begin(int texture) { if (failurePhase == 0) throw new IllegalStateException("begin failed"); }
            public void upload(byte[] bytes, int offset, int stride, int x, int y, int width, int height) {
                if (failurePhase == 1) throw new IllegalStateException("upload failed");
            }
            public void end() { if (failurePhase == 2) throw new IllegalStateException("end failed"); }
        });
        var pattern = new Pattern();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) pattern.setPixel(x, y, (byte) 9);
        assertThrows(IllegalStateException.class, () -> atlas.uploadPattern(pattern, atlas.getEntry(0)));
        atlas.setUploadSink(sink);
        atlas.restoreFrozenPattern(version(9), 0, false);
        assertEquals(1, sink.uploads.size(), "failed ordinary write must remain physically dirty");
        byte[] expected = new byte[64]; java.util.Arrays.fill(expected, (byte) 9);
        assertArrayEquals(expected, sink.uploads.getFirst().pixels());
        atlas.restoreFrozenPattern(version(9), 0, false);
        assertEquals(1, sink.uploads.size(), "successful recovery restores the unchanged-version fast path");
        atlas.cleanupHeadless();
    }
}
