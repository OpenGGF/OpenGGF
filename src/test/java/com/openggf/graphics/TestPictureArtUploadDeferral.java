package com.openggf.graphics;

import com.openggf.level.Pattern;
import com.openggf.level.render.DynamicPatternBank;
import com.openggf.level.render.TileLoadRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A playable's tile load made while a sprite picture is collected shares the upload
 * of the picture restore that follows, and still reaches the texture before anything
 * else can sample or measure the page.
 */
class TestPictureArtUploadDeferral {
    private static final int BASE = 16, TILES = 4;

    private final PatternAtlas atlas = new PatternAtlas(64, 16);
    private final TestPatternAtlasDirtyUploads.RecordingSink sink = new TestPatternAtlasDirtyUploads.RecordingSink();
    private final GraphicsManager graphics = new GraphicsManager();
    private final DynamicPatternBank bank = new DynamicPatternBank(BASE, TILES);
    private final Pattern[] art = new Pattern[3 * TILES];

    TestPictureArtUploadDeferral() {
        atlas.cachePatternHeadless(null, 0);
        atlas.beginBatch();
        atlas.endBatch();
        atlas.assignHeadlessTextureIdsForTesting();
        atlas.setUploadSink(sink);
        atlas.init();
        graphics.installLevelAtlas(atlas);
        graphics.setGlInitialized(true);
        for (int i = 0; i < art.length; i++) {
            art[i] = new Pattern();
            for (int pixel = 0; pixel < 64; pixel++) {
                art[i].setPixel(pixel & 7, pixel >> 3, (byte) (1 + i / TILES));
            }
        }
        bank.ensureCached(graphics);
        load(0);
        sink.reset();
    }

    /** Loads pose {@code pose}: every tile holds the value {@code pose + 1}. */
    private void load(int pose) {
        bank.applyRequests(List.of(new TileLoadRequest(pose * TILES, TILES, 0)), art);
    }

    private void loadWhileCollectingPicture(int pose) {
        SpritePresentation.prepare(graphics, 0, 0, () -> load(pose), descriptor -> null);
    }

    private void restorePicture(int pose) {
        byte[] pixels = new byte[64];
        java.util.Arrays.fill(pixels, (byte) (pose + 1));
        graphics.beginPatternAtlasBatch();
        try {
            for (int tile = 0; tile < TILES; tile++) {
                graphics.restoreFrozenPattern(SpritePresentation.patternVersion(pixels), BASE + tile);
            }
        } finally {
            graphics.endPatternAtlasBatch();
        }
    }

    private void assertUploaded(int upload, int value) {
        for (byte pixel : sink.uploads.get(upload).pixels()) assertEquals(value, pixel);
    }

    @Test
    void loadDuringCollectionSharesTheDisplayedPicturesRestore() {
        loadWhileCollectingPicture(1);
        assertEquals(0, sink.begins, "the load waits for the picture that shows it");

        // The displayed picture is the previous one: its restore replaces the loaded tiles.
        restorePicture(0);
        assertEquals(1, sink.begins, "one upload session instead of load plus restore");
        assertEquals(1, sink.uploads.size());
        assertUploaded(0, 1);

        // Next frame shows the loaded pose; nothing is pending, so only the restore uploads.
        restorePicture(1);
        assertEquals(2, sink.begins);
        assertUploaded(1, 2);

        restorePicture(1);
        assertEquals(2, sink.begins, "an unchanged picture uploads nothing");
    }

    @Test
    void loadOutsideCollectionUploadsAtOnce() {
        load(1);
        assertEquals(1, sink.begins);
        assertUploaded(0, 2);
    }

    @Test
    void unrelatedWriteSendsPendingArtFirstInItsOwnSession() {
        loadWhileCollectingPicture(1);
        var other = new Pattern();
        other.setPixel(0, 0, (byte) 9);

        graphics.beginPatternAtlasBatch();
        graphics.cachePatternTexture(other, 40);
        assertEquals(1, sink.begins, "pending art must not widen an unrelated batch");
        assertUploaded(0, 2);
        graphics.endPatternAtlasBatch();

        assertEquals(2, sink.begins);
        assertEquals(9, sink.uploads.getLast().pixels()[0]);
    }

    @Test
    void queuedCommandsSampleArtThatNoPictureRestored() {
        loadWhileCollectingPicture(1);
        int[] sessionsAtDraw = {-1};
        graphics.registerCommand((cameraX, cameraY, width, height) -> sessionsAtDraw[0] = sink.begins);
        graphics.flushWithCamera((short) 0, (short) 0, (short) 320, (short) 224);
        assertEquals(1, sessionsAtDraw[0], "the load is uploaded before the first command runs");
        assertUploaded(0, 2);

        graphics.registerCommand((cameraX, cameraY, width, height) -> sessionsAtDraw[0] = sink.begins);
        graphics.flushWithCamera((short) 0, (short) 0, (short) 320, (short) 224);
        assertEquals(1, sessionsAtDraw[0], "nothing is sent twice");
    }

    @Test
    void failedUploadDiscardsTheQueueAndRetriesBeforeACapturedDraw() {
        loadWhileCollectingPicture(1);
        atlas.setUploadSink(new PatternAtlas.AtlasUploadSink() {
            public void begin(int texture) { }
            public void upload(byte[] bytes, int offset, int stride, int x, int y, int width, int height) {
                throw new IllegalStateException("upload failed");
            }
            public void end() { }
        });
        graphics.registerCommand((x, y, w, h) -> fail("the failed frame was replayed"));
        var error = assertThrows(IllegalStateException.class, () ->
                graphics.flushWithCamera((short) 0, (short) 0, (short) 320, (short) 224));
        assertEquals("upload failed", error.getMessage());
        atlas.setUploadSink(sink);

        int[] sessionsAtDraw = {-1};
        graphics.executeCapturedCommands(() -> graphics.registerCommand(
                (x, y, w, h) -> sessionsAtDraw[0] = sink.begins), 0, 0, 320, 224);
        assertEquals(1, sessionsAtDraw[0]);
        assertUploaded(0, 2);
        graphics.flushWithCamera((short) 0, (short) 0, (short) 320, (short) 224);
        assertEquals(1, sink.begins);
    }

    @Test
    void pictureLoadInsideAnOrdinaryBatchRespectsTheOuterUploadBoundary() {
        graphics.beginPatternAtlasBatch();
        loadWhileCollectingPicture(1);
        assertEquals(0, sink.begins);
        graphics.endPatternAtlasBatch();
        assertEquals(1, sink.begins);
        assertUploaded(0, 2);
    }

    @Test
    void solidColourProofSeesPendingArt() {
        loadWhileCollectingPicture(2);
        assertEquals(3, atlas.solidColourIndex(BASE, TILES));
        assertEquals(1, sink.begins);
        assertUploaded(0, 3);
    }
}
