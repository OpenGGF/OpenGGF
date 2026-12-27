package com.openggf.data.cd.chd;

import com.openggf.data.cd.SyntheticChd;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Codec checks beyond the small CHD fixtures, against standard encoders run on generated input
 * (no third-party content): {@code text.bin} is 40,000 bytes of words, random runs and back-references
 * from a seeded generator; {@code audio.raw} is 22,050 stereo 16-bit frames of tones, noise and silence.
 * Encoded with zstd 1.5 ({@code -19 --no-check}, {@code -1 --check}), xz ({@code --format=raw
 * --lzma1=preset=9,lc=3,lp=0,pb=2}) and flac ({@code -8 --blocksize=1176}, raw little-endian input).
 */
class TestChdCodecs {
    private static final String TEXT_SHA256 = "f7943b46974bab772e91c5676b3e0a8b35a6442d734f2e1f72a42b2ae9bef423";
    /** SHA-256 of audio.raw with every sample swapped to big-endian, the CHD's stored order. */
    private static final String AUDIO_BIG_ENDIAN_SHA256 = "c38d4c6e5593eb146a8335c07e9c7f6fa2dccf4facd376d8a168c3eeac4bbb3f";

    private static byte[] resource(String name) throws IOException {
        return Files.readAllBytes(Path.of("src/test/resources/cd/chd/codec", name));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"text-19.zst", "text-1-check.zst"})
    void zstdFramesDecode(String name) throws Exception {
        byte[] src = resource(name);
        byte[] out = new byte[40_000];
        new ZstdDecoder().decode(src, 0, src.length, out, out.length);
        assertEquals(TEXT_SHA256, sha256(out));
        assertThrows(ChdFormatException.class, () -> new ZstdDecoder().decode(src, 0, src.length, new byte[39_999], 39_999));
        assertThrows(ChdFormatException.class, () -> new ZstdDecoder().decode(src, 0, src.length - 7, out, out.length));
    }

    @Test
    void rawLzmaDecodes() throws Exception {
        byte[] src = resource("text.lzma");
        byte[] out = new byte[40_000];
        new LzmaDecoder().decode(src, 0, src.length, out);
        assertEquals(TEXT_SHA256, sha256(out));
        assertThrows(ChdFormatException.class, () -> new LzmaDecoder().decode(src, 0, src.length / 2, new byte[40_000]));
    }

    @Test
    void flacFramesDecodeToBigEndianSamples() throws Exception {
        byte[] file = resource("audio.flac");
        int frames = framesStart(file);
        byte[] out = new byte[22_050 * 4];
        int used = new FlacDecoder().decode(file, frames, file.length - frames, out, out.length);
        assertEquals(file.length - frames, used, "the decoder reports where the frames end");
        assertEquals(AUDIO_BIG_ENDIAN_SHA256, sha256(out));
        byte[] corrupt = file.clone();
        corrupt[frames + 5000] ^= 0x04;
        assertThrows(ChdFormatException.class,
                () -> new FlacDecoder().decode(corrupt, frames, corrupt.length - frames, new byte[out.length], out.length));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cdfl", "cdlz", "cdzl", "cdzs"})
    void aBatchRechecksEachFailedHunkAtMostOnce(String codec) throws IOException {
        byte[] image = Files.readAllBytes(Path.of("src/test/resources/cd/chd/mixed-" + codec + ".chd"));
        int first = SyntheticChd.firstHunkOffset(image);
        ByteBuffer header = ByteBuffer.wrap(image);
        int hunkBytes = header.getInt(56);
        long logical = header.getLong(32), map = header.getLong(40);
        int count = Math.toIntExact((logical + hunkBytes - 1) / hunkBytes);
        int[] tags = new int[4];
        header.position(16).asIntBuffer().get(tags);

        // Corrupt the FLAC residual method or the CD base-stream length in the read buffer alone.
        int badByte = codec.equals("cdfl") ? 9 : 1;
        var interrupt = new AtomicBoolean();
        var faults = new AtomicInteger();
        var neighbourFaults = new AtomicInteger();
        var neighbourReads = new AtomicInteger();
        var failedInput = new AtomicReference<byte[]>();
        var caller = Thread.currentThread();
        var channel = mock(FileChannel.class);
        when(channel.read(any(ByteBuffer.class), anyLong())).thenAnswer(call -> {
            ByteBuffer buffer = call.getArgument(0);
            int at = Math.toIntExact(call.<Long>getArgument(1));
            int length = buffer.remaining();
            buffer.put(image, at, length);
            if (at == first) {
                if (interrupt.getAndSet(false)) throw new InterruptedIOException();
                if (faults.getAndDecrement() > 0) {
                    failedInput.set(buffer.array());
                    buffer.put(badByte, (byte) (buffer.get(badByte) | 0x80));
                } else if (failedInput.get() != null) {
                    assertSame(caller, Thread.currentThread(), "retry runs on the caller");
                    assertNotSame(failedInput.getAndSet(null), buffer.array(), "retry uses a fresh input buffer");
                }
            }
            if (at > first && at < map) {
                neighbourReads.incrementAndGet();
                if (neighbourFaults.getAndDecrement() > 0) buffer.put(0, (byte) (buffer.get(0) ^ 1));
            }
            return length;
        });
        var decoder = ChdHunkDecoder.open(channel, image.length, tags, hunkBytes, count, logical, map);
        try {
            int[] batch = {1, 0};
            byte[][] expected = decoder.readMany(batch);
            faults.set(1);
            assertArrayEquals(expected, decoder.readMany(batch));
            assertEquals(2, neighbourReads.get(), "a successful sibling is never read twice");
            faults.set(3);
            var failed = assertThrows(ChdFormatException.class, () -> decoder.readMany(batch));
            assertTrue(failed.getMessage().startsWith("CHD hunk 0 (" + codec + "): "), failed.getMessage());
            assertEquals(1, failed.getSuppressed().length, "retain the first failure");
            assertInstanceOf(ChdFormatException.class, failed.getSuppressed()[0]);
            assertEquals(1, faults.get(), "one initial read and one retry");
            assertEquals(3, neighbourReads.get(), "a refusal still finishes the batch");

            faults.set(2);
            assertThrows(ChdFormatException.class, () -> decoder.readMany(new int[] {0, 0}));
            assertEquals(0, faults.get(), "a hunk that already failed twice gets no third read");
            interrupt.set(true);
            assertThrows(InterruptedIOException.class, () -> decoder.readMany(batch));

            // Two reads fail together, but the stored blocks are intact.
            faults.set(1);
            neighbourFaults.set(1);
            int before = neighbourReads.get();
            assertArrayEquals(expected, decoder.readMany(batch));
            assertEquals(before + 2, neighbourReads.get());
            assertEquals(-1, faults.get(), "one initial fault and one successful recheck");

            // Two earlier format errors must not hide a later cancellation.
            interrupt.set(true);
            neighbourFaults.set(2);
            assertThrows(InterruptedIOException.class, () -> decoder.readMany(new int[] {1, 1, 0}));
            assertEquals(0, neighbourFaults.get(), "no retry after cancellation");
        } finally {
            decoder.close();
        }
    }

    /** Random corruption must fail as a format error, never as an unchecked exception. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"text-19.zst", "text.lzma", "audio.flac"})
    void corruptStreamsFailCleanly(String name) throws Exception {
        byte[] src = resource(name);
        int start = name.endsWith(".flac") ? framesStart(src) : 0;
        Random random = new Random(name.hashCode());
        for (int round = 0; round < 300; round++) {
            byte[] copy = src.clone();
            copy[start + random.nextInt(copy.length - start)] ^= (byte) (1 << random.nextInt(8));
            int length = random.nextInt(4) == 0 ? random.nextInt(copy.length - start) : copy.length - start;
            try {
                if (name.endsWith(".zst")) {
                    new ZstdDecoder().decode(copy, start, length, new byte[40_000], 40_000);
                } else if (name.endsWith(".lzma")) {
                    new LzmaDecoder().decode(copy, start, length, new byte[40_000]);
                } else {
                    new FlacDecoder().decode(copy, start, length, new byte[22_050 * 4], 22_050 * 4);
                }
            } catch (ChdFormatException expected) {
                // Corruption may also decode to different bytes; only a crash is a failure.
            }
        }
    }

    @Test
    void crc16IsCcittFalse() {
        assertEquals(0x29B1, Crc16.of("123456789".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, 9));
    }

    @Test
    void slicedCrcsMatchBitwiseChecksWithUnalignedRanges() {
        byte[] data = new byte[271];
        new Random(9639).nextBytes(data);
        for (int offset = 0; offset < 8; offset++) {
            for (int length = 0; length <= data.length - offset; length++) {
                assertEquals(bitwiseCrc16(data, offset, length, 0x1021, 0xFFFF), Crc16.of(data, offset, length));
                assertEquals(bitwiseCrc16(data, offset, length, 0x8005, 0), Crc16.ofFlac(data, offset, length));
            }
        }
    }

    private static int bitwiseCrc16(byte[] data, int offset, int length, int polynomial, int initial) {
        int crc = initial;
        for (int i = offset; i < offset + length; i++) {
            crc ^= (data[i] & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                boolean feedback = (crc & 0x8000) != 0;
                crc = ((crc << 1) & 0xFFFF) ^ (feedback ? polynomial : 0);
            }
        }
        return crc;
    }

    /**
     * The uncompressed fixture stores its sectors verbatim, with parity from the fixture generator's
     * independent ECMA-130 encoder; stripping and regenerating must reproduce them, and a changed
     * user byte must change the parity.
     */
    @Test
    void eccRegenerationReproducesIndependentlyEncodedSectors() throws IOException {
        try (var disc = com.openggf.data.cd.ChdDiscImage.open(Path.of("src/test/resources/cd/chd/mixed-none.chd"))) {
            for (int frame : new int[] {0, 16, 25}) {
                byte[] stored = disc.readRawFrames(1, frame, 1);
                byte[] sector = stored.clone();
                java.util.Arrays.fill(sector, 0, 12, (byte) 0);
                java.util.Arrays.fill(sector, 0x81C, 2352, (byte) 0);
                CdEcc.regenerate(sector, 0);
                assertArrayEquals(stored, sector, "sector " + frame);
                sector[100] ^= 1;
                CdEcc.regenerate(sector, 0);
                assertFalse(java.util.Arrays.equals(java.util.Arrays.copyOfRange(stored, 0x81C, 2352),
                        java.util.Arrays.copyOfRange(sector, 0x81C, 2352)), "parity must depend on the data");
            }
        }
    }

    /** Skips "fLaC" and the metadata blocks to the first frame. */
    private static int framesStart(byte[] file) {
        assertEquals("fLaC", new String(file, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
        int at = 4;
        while (true) {
            boolean last = (file[at] & 0x80) != 0;
            int length = ((file[at + 1] & 0xFF) << 16) | ((file[at + 2] & 0xFF) << 8) | (file[at + 3] & 0xFF);
            at += 4 + length;
            if (last) {
                return at;
            }
        }
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
