package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestSceneFrameCodec {
    private final ByteBuffer shared = ByteBuffer.allocateDirect(8192);
    private final SceneFrameCodec.Writer writer = new SceneFrameCodec.Writer();
    private final SceneFrameCodec.Reader reader = new SceneFrameCodec.Reader(320, 224);

    private static RecordingCanvas canvas() { return new RecordingCanvas(320, 224, null); }

    @Test void keepsImageIdentityButOwnsItsPixelsAndDecodesOnlyRequestedRevisions() {
        var src = canvas();
        var still = new SceneImage(1, 1, new int[]{0xff008080});
        var stream = SceneImage.streaming(1, 1);
        src.clear(0);
        src.clip(1, 2, 30, 40);
        src.draw(still, 7, 9, SceneDraw.plain().withFlipX(true));
        src.draw(stream, 1, 2, SceneDraw.plain());
        src.draw(stream, 3, 4, SceneDraw.plain());
        int firstBytes = writer.write(shared, src.ops());
        var first = reader.read(shared, firstBytes);
        shared.clear();
        while (shared.hasRemaining()) shared.put((byte) 0);
        assertEquals(0xff008080, first.get(1).image().pixel(0, 0));
        assertNotSame(still, first.get(1).image());
        assertFalse(first.get(1).image().isStreaming());
        assertTrue(first.get(2).image().isStreaming());
        assertSame(first.get(2).image(), first.get(3).image());
        assertArrayEquals(new int[]{1, 2, 30, 40}, first.get(1).clip());
        assertEquals(1, first.get(1).u0());
        stream.update(new int[]{101});
        stream.update(new int[]{202});
        int nextBytes = writer.write(shared, src.ops());
        var next = reader.read(shared, nextBytes);
        assertTrue(nextBytes < firstBytes);
        assertSame(first.get(2).image(), next.get(2).image());
        assertEquals(202, next.get(2).image().pixel(0, 0));
        int repeated = writer.write(shared, src.ops());
        assertTrue(repeated < nextBytes);
        assertSame(next.get(2).image(), reader.read(shared, repeated).get(2).image());
        for (int i = 0; i < 180; i++) {
            assertTrue(reader.read(shared, writer.write(shared, List.of())).isEmpty());
        }
        var afterEviction = reader.read(shared, writer.write(shared, src.ops()));
        assertNotSame(first.get(2).image(), afterEviction.get(2).image());
        assertEquals(202, afterEviction.get(2).image().pixel(0, 0));
    }

    @Test void anInvalidTailNeverPublishesAPartialPictureOrPermitsReuse() {
        var src = canvas();
        src.clear(0);
        src.fill(2, 3, 4, 5, -1);
        int size = writer.write(shared, src.ops());
        var dest = canvas();
        shared.putInt(size - 4, 2);
        assertThrows(IllegalArgumentException.class, () -> reader.replay(dest, shared, size));
        assertTrue(dest.ops().isEmpty());
        shared.putInt(size - 4, 0);
        assertThrows(IllegalArgumentException.class, () -> reader.replay(dest, shared, size));
    }

    @Test void rejectsMissingHandlesTruncationNaNsOverdrawAndOversizedPixels() {
        var src = canvas();
        src.clear(1);
        int bytes = writer.write(shared, src.ops());
        bad(bytes - 4);
        bad(bytes + 4);
        shared.putInt(4, 42);
        bad(bytes);
        shared.putInt(4, Integer.MIN_VALUE);
        bad(bytes);
        shared.putInt(4, 0);
        shared.putFloat(8, Float.NaN);
        bad(bytes);
        shared.putInt(4, -1).putInt(8, Integer.MAX_VALUE).putInt(12, 100).putInt(16, 0);
        bad(bytes);
        for (int i = 0; i < 64; i++) src.clear(2);
        bad(writer.write(shared, src.ops()));
    }

    @Test void neverReplacesAStillOrChangesTheExtentOfALiveTexture() {
        for (boolean streaming : List.of(false, true)) {
            var source = canvas();
            var image = streaming ? SceneImage.streaming(2, 1) : new SceneImage(2, 1, new int[2]);
            source.draw(image, 1, 1, SceneDraw.plain());
            var input = new SceneFrameCodec.Reader(320, 224);
            int size = new SceneFrameCodec.Writer().write(shared, source.ops());
            input.read(shared, size);
            if (streaming) shared.putInt(8, 1).putInt(12, 2);
            assertThrows(IllegalArgumentException.class, () -> input.read(shared, size));
        }
    }

    @Test void livePixelBudgetCountsImagesAcrossIndividuallyValidPackets() {
        var src = canvas();
        src.draw(new SceneImage(1024, 1024, new int[1024 * 1024]), 0, 0);
        var packet = ByteBuffer.allocate(SceneFrameCodec.CAPACITY);
        int bytes = writer.write(packet, src.ops());
        // Each packet fits on its own. Announce a fresh handle each time so the
        // reader has to account for all the other pictures still in its cache.
        for (int id = 1; id <= 4; id++) {
            packet.putInt(4, -id);
            assertEquals(1, reader.read(packet, bytes).size());
        }
        packet.putInt(4, -5);
        assertThrows(IllegalArgumentException.class, () -> reader.read(packet, bytes));
    }

    @Test void thousandsOfSmallGlyphRunsFitButTinyQuadsCannotEvadeTheOperationLimit() {
        var source = canvas();
        source.fill(1, 2, 3, 1, -1);
        var run = source.ops().getFirst();
        var buffer = ByteBuffer.allocate(2 << 20);
        var many = java.util.Collections.nCopies(32 * 1024, run);
        int size = writer.write(buffer, many);
        assertEquals(many, reader.read(buffer, size));
        int repeated = writer.write(buffer, many);
        assertEquals(12, repeated);
        assertEquals(many, reader.read(buffer, repeated));
        buffer.putInt(0, many.size() + 1);
        assertThrows(IllegalArgumentException.class, () -> reader.read(buffer, size + 48));
        assertThrows(IllegalArgumentException.class, () ->
                writer.write(buffer, java.util.Collections.nCopies(many.size() + 1, run)));
    }

    @Test void shiftedRunsKeepOrderAndUseOnlyThePreviousPicturesImmutableFills() {
        var src = canvas();
        src.fill(0, 1, 2, 3, -1);
        src.fill(2, 3, 4, 5, -1);
        var ops = src.ops();
        var first = reader.read(shared, writer.write(shared, ops));
        assertThrows(UnsupportedOperationException.class, first::clear);
        // A new background layer shifts the two label runs, then the second label changes colour.
        ops.addFirst(ops.getLast());
        var next = reader.read(shared, writer.write(shared, ops));
        assertEquals(ops, next);
        assertSame(first.getFirst(), next.get(1));
        assertSame(first.getLast(), next.getLast());
        ops.removeLast();
        src.fill(2, 3, 4, 5, 0xffaaff00);
        assertEquals(ops, reader.read(shared, writer.write(shared, ops)));
    }

    @Test void repeatPacketsCannotReuseImagesExceedThePreviousListOrBypassOverdraw() {
        var src = canvas();
        src.clear(1);
        var full = src.ops().getFirst();
        var many = java.util.Collections.nCopies(64, full);
        reader.read(shared, writer.write(shared, many));
        assertThrows(IllegalArgumentException.class, () -> reader.read(shared,
                writer.write(shared, java.util.Collections.nCopies(65, full))));

        src.draw(SceneImage.streaming(1, 1), 0, 0);
        for (int length : new int[]{0, 1, 2, Integer.MAX_VALUE}) {
            var input = new SceneFrameCodec.Reader(320, 224);
            input.read(shared, new SceneFrameCodec.Writer().write(shared, src.ops()));
            // A single operation at the end would point at the image.
            shared.clear();
            shared.putInt(1).putInt(Integer.MIN_VALUE).putInt(length);
            assertThrows(IllegalArgumentException.class, () -> input.read(shared, shared.position()));
        }
    }

    private void bad(int bytes) {
        var input = new SceneFrameCodec.Reader(320, 224);
        assertThrows(IllegalArgumentException.class, () -> input.read(shared, bytes));
    }
}
