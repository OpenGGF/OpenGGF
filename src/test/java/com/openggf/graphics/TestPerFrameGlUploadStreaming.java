package com.openggf.graphics;

import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING;

/**
 * Per-frame GL upload paths that skip unchanged data and stage changed data through
 * persistent buffers must still leave every texture holding exactly the last
 * submitted values, across repeats, changes, many stream rollovers and recreation.
 * Run with {@code -Dopenggf.headless.gl=surfaceless-egl}.
 */
@org.junit.jupiter.api.parallel.Isolated
class TestPerFrameGlUploadStreaming {

    @Test
    void instanceStreamRangesAppendUntilTheStoreIsFull() {
        long batch = 40L * 100;
        long capacity = InstancedPatternRenderer.INSTANCE_STREAM_BYTES;
        assertEquals(0, InstancedPatternRenderer.reserveInstanceRange(0, batch, capacity));
        assertEquals(batch, InstancedPatternRenderer.reserveInstanceRange(batch, batch, capacity));
        assertEquals(capacity - batch,
                InstancedPatternRenderer.reserveInstanceRange(capacity - batch, batch, capacity));
        assertEquals(-1, InstancedPatternRenderer.reserveInstanceRange(capacity - batch + 4, batch, capacity));
        // A full batch always fits a fresh store.
        assertTrue(capacity >= 4096L * 10 * Float.BYTES);
    }

    @Test
    void verticalScrollSkipsUnchangedEntriesAndStreamsEveryChange() {
        assumeTrue(PresentationOffscreenTestContext.requested(), "requires owned surfaceless EGL");
        try (var context = PresentationOffscreenTestContext.openConfigured(
                32, 32, PresentationOffscreenTestContext.LegacyProfile.CORE_41)) {
            VScrollBuffer buffer = new VScrollBuffer(224);
            try {
                buffer.init();
                Random random = new Random(7);
                short[] previous = null;
                // Enough distinct uploads to roll the unpack stream over several times.
                for (int frame = 0; frame < 300; frame++) {
                    short[] values = previous != null && frame % 3 == 0 ? previous.clone() : random(random, 224);
                    buffer.upload(values);
                    assertVertical(buffer, values);
                    previous = values;
                }
                buffer.cleanup();
                buffer.init();
                buffer.upload(previous);
                assertVertical(buffer, previous);
                assertEquals(0, glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                buffer.cleanup();
            }
        }
    }

    @Test
    void horizontalScrollStreamsAcrossManyRollovers() {
        assumeTrue(PresentationOffscreenTestContext.requested(), "requires owned surfaceless EGL");
        try (var context = PresentationOffscreenTestContext.openConfigured(
                32, 32, PresentationOffscreenTestContext.LegacyProfile.CORE_41)) {
            HScrollBuffer buffer = new HScrollBuffer();
            try {
                buffer.init();
                Random random = new Random(3);
                for (int frame = 0; frame < 400; frame++) {
                    int[] packed = new int[frame % 50 == 49 ? 448 : HScrollBuffer.VISIBLE_LINES];
                    for (int i = 0; i < packed.length; i++) packed[i] = random.nextInt();
                    buffer.upload(packed);
                    float[] actual = read(buffer.getTextureId(), packed.length);
                    for (int i = 0; i < packed.length; i++) {
                        float expected = Math.max(-1f, Math.min(1f, (short) packed[i] / 32767f));
                        assertEquals(expected, actual[i], "frame " + frame + " line " + i);
                    }
                }
                assertEquals(0, glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                buffer.cleanup();
            }
        }
    }

    @Test
    void patternLookupSkipsIdenticalTablesAndUploadsChangesAndResizes() {
        assumeTrue(PresentationOffscreenTestContext.requested(), "requires owned surfaceless EGL");
        try (var context = PresentationOffscreenTestContext.openConfigured(
                32, 32, PresentationOffscreenTestContext.LegacyProfile.CORE_41)) {
            PatternLookupBuffer lookup = new PatternLookupBuffer();
            try {
                Random random = new Random(5);
                byte[] first = new byte[64 * 4];
                random.nextBytes(first);
                lookup.upload(first, 64);
                assertLookup(lookup, first, 64);
                lookup.upload(first.clone(), 64);
                assertLookup(lookup, first, 64);
                byte[] changed = first.clone();
                changed[17] ^= 0x5A;
                lookup.upload(changed, 64);
                assertLookup(lookup, changed, 64);
                byte[] larger = new byte[300 * 4];
                random.nextBytes(larger);
                lookup.upload(larger, 300);
                assertLookup(lookup, larger, 300);
                // Shrinking back reallocates the texture, so equal bytes must still upload.
                lookup.upload(changed, 64);
                assertLookup(lookup, changed, 64);
                lookup.cleanup();
                lookup.upload(changed, 64);
                assertLookup(lookup, changed, 64);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                lookup.cleanup();
            }
        }
    }

    private static short[] random(Random random, int count) {
        short[] values = new short[count];
        for (int i = 0; i < count; i++) values[i] = (short) random.nextInt();
        return values;
    }

    private static void assertVertical(VScrollBuffer buffer, short[] values) {
        float[] actual = read(buffer.getTextureId(), buffer.getEntryCount());
        for (int i = 0; i < values.length; i++) {
            float expected = Math.max(-1f, Math.min(1f, values[i] / 32767.0f));
            assertEquals(expected, actual[i], "entry " + i);
        }
    }

    private static void assertLookup(PatternLookupBuffer lookup, byte[] expected, int size) {
        assertEquals(size, lookup.getSize());
        glBindTexture(GL_TEXTURE_1D, lookup.getTextureId());
        assertEquals(size, glGetTexLevelParameteri(GL_TEXTURE_1D, 0, GL_TEXTURE_WIDTH));
        var texels = org.lwjgl.BufferUtils.createByteBuffer(size * 4);
        glGetTexImage(GL_TEXTURE_1D, 0, GL_RGBA, GL_UNSIGNED_BYTE, texels);
        glBindTexture(GL_TEXTURE_1D, 0);
        for (int i = 0; i < size * 4; i++) assertEquals(expected[i], texels.get(i), "byte " + i);
    }

    private static float[] read(int texture, int entries) {
        assertEquals(0, glGetInteger(GL_TEXTURE_BINDING_1D), "upload must unbind");
        glBindTexture(GL_TEXTURE_1D, texture);
        assertEquals(entries, glGetTexLevelParameteri(GL_TEXTURE_1D, 0, GL_TEXTURE_WIDTH));
        float[] values = new float[entries];
        glGetTexImage(GL_TEXTURE_1D, 0, GL_RED, GL_FLOAT, values);
        glBindTexture(GL_TEXTURE_1D, 0);
        return values;
    }
}
