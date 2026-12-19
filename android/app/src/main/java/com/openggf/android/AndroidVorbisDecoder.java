package com.openggf.android;

import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import com.openggf.platform.VorbisDecoder;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** One in-memory Vorbis stream per request. The engine checks PCM budgets before decode. */
final class AndroidVorbisDecoder implements VorbisDecoder {
    private MediaExtractor extractor;
    private MediaFormat format;

    @Override public ByteBuffer allocateInput(int bytes) { return ByteBuffer.allocate(bytes); }
    @Override public ShortBuffer allocatePcm(int samples) { return ShortBuffer.allocate(samples); }
    @Override public void freeInput(ByteBuffer input) { }
    @Override public void freePcm(ShortBuffer pcm) { }

    @Override public OpenResult open(ByteBuffer input) {
        extractor = new MediaExtractor();
        try {
            extractor.setDataSource(new MediaDataSource() {
                @Override public int readAt(long position, byte[] buffer, int offset, int size) {
                    if (position < 0 || position >= input.limit()) return -1;
                    int count = Math.min(size, input.limit() - (int) position);
                    System.arraycopy(input.array(), input.arrayOffset() + (int) position, buffer, offset, count);
                    return count;
                }
                @Override public long getSize() { return input.limit(); }
                @Override public void close() { }
            });
            format = extractor.getTrackFormat(0);
            if (!MediaFormat.MIMETYPE_AUDIO_VORBIS.equals(format.getString(MediaFormat.KEY_MIME))) {
                throw new IOException("Expected a Vorbis stream");
            }
            extractor.selectTrack(0);
            return new OpenResult(1, 0);
        } catch (IOException | RuntimeException e) {
            Log.w("OpenGGF", "Cannot open Vorbis stream", e);
            close(0);
            return new OpenResult(0, -1);
        }
    }

    @Override public Info info(long handle) {
        return new Info(format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
    }

    @Override public int streamLength(long handle) {
        return Math.toIntExact(Math.round(format.getLong(MediaFormat.KEY_DURATION) * 1e-6 * info(handle).sampleRate()));
    }

    @Override public int decode(long handle, int channels, ShortBuffer target) {
        try {
            MediaCodec codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_VORBIS);
            try {
                codec.configure(format, null, null, 0);
                codec.start();
                decodeFrames(codec, target);
                return target.position() / channels;
            } finally {
                codec.release();
            }
        } catch (IOException | RuntimeException e) {
            Log.w("OpenGGF", "Cannot decode Vorbis stream", e);
            return -1;
        }
    }

    private void decodeFrames(MediaCodec codec, ShortBuffer target) throws IOException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean finishedInput = false;
        long progress = SystemClock.elapsedRealtime();
        while (target.hasRemaining()) {
            int in = finishedInput ? -1 : codec.dequeueInputBuffer(0);
            if (in >= 0) {
                int size = extractor.readSampleData(codec.getInputBuffer(in), 0);
                if (size < 0) {
                    codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    finishedInput = true;
                } else {
                    codec.queueInputBuffer(in, 0, size, extractor.getSampleTime(), 0);
                    extractor.advance();
                }
            }
            int out = codec.dequeueOutputBuffer(info, in < 0 ? 1_000 : 0);
            if (out >= 0) {
                if (info.size > 0) {
                    ShortBuffer pcm = codec.getOutputBuffer(out).order(ByteOrder.nativeOrder()).asShortBuffer();
                    pcm.limit(Math.min(pcm.remaining(), target.remaining()));
                    target.put(pcm);
                }
                codec.releaseOutputBuffer(out, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 && target.hasRemaining()) {
                    throw new IOException("Truncated Vorbis stream");
                }
            }
            if (in >= 0 || out >= 0) progress = SystemClock.elapsedRealtime();
            else if (SystemClock.elapsedRealtime() - progress > 5000) throw new IOException("Vorbis decoder stalled");
        }
    }

    @Override public void close(long handle) {
        extractor.release();
    }
}
