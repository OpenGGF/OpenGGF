package com.openggf.android;

import com.openggf.platform.VorbisDecoder;

import de.jarnbjo.ogg.BasicStream;
import de.jarnbjo.ogg.LogicalOggStream;
import de.jarnbjo.ogg.OggPage;
import de.jarnbjo.vorbis.VorbisStream;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;

/** One in-memory clip. Isolated UIDs cannot use Android's media extractor service. */
final class WorkerVorbisDecoder implements VorbisDecoder {
    private final ByteBuffer block = ByteBuffer.allocate(8192);
    private VorbisStream stream;
    private int frames;

    @Override public ByteBuffer allocateInput(int bytes) { return ByteBuffer.allocate(bytes); }
    @Override public ShortBuffer allocatePcm(int samples) { return ShortBuffer.allocate(samples); }
    @Override public void freeInput(ByteBuffer input) { }
    @Override public void freePcm(ShortBuffer pcm) { }

    @Override public OpenResult open(ByteBuffer input) {
        var bytes = new ByteArrayInputStream(input.array(), input.arrayOffset() + input.position(), input.remaining());
        try {
            // Report the final granule so OggPcmDecoder can enforce its duration and PCM
            // budgets before decoding. A chained stream has no single length or format.
            OggPage page = OggPage.create(bytes);
            if (!page.isBos()) return new OpenResult(0, -1);
            int serial = page.getStreamSerialNumber();
            int index = 0;
            while (true) {
                if (ByteBuffer.wrap(page.getHeader()).getInt() != 0x4f676753
                        || page.getStreamSerialNumber() != serial || page.getPageSequenceNumber() != index++) {
                    return new OpenResult(0, -1);
                }
                if (page.isEos()) break;
                page = OggPage.create(bytes);
            }
            if (bytes.available() != 0) return new OpenResult(0, -1);
            frames = Math.toIntExact(page.getAbsoluteGranulePosition());
            bytes.reset();
            var ogg = new BasicStream(bytes);
            stream = new VorbisStream((LogicalOggStream) ogg.getLogicalStreams().iterator().next());
            return new OpenResult(1, 0);
        } catch (IOException | RuntimeException malformed) {
            return new OpenResult(0, -1);
        }
    }

    @Override public Info info(long handle) {
        var header = stream.getIdentificationHeader();
        return new Info(header.getSampleRate(), header.getChannels());
    }

    @Override public int streamLength(long handle) { return frames; }

    @Override public int decode(long handle, int channels, ShortBuffer target) {
        // J-Ogg emits interleaved, big-endian signed samples. Stop at the final granule,
        // which can fall partway through the last decoded block.
        int bytes = Math.min(target.remaining(), block.capacity() / 2) * 2;
        try {
            int count = stream.readPcm(block.array(), 0, bytes);
            if (count <= 0 || count % (channels * 2) != 0) return 0;
            block.limit(count);
            target.put(block.asShortBuffer());
            return count / (channels * 2);
        } catch (IOException | RuntimeException malformed) {
            return 0;
        }
    }

    @Override public void close(long handle) {
        // BasicStream and the decoder borrow only the caller's heap buffer.
        stream = null;
    }
}
