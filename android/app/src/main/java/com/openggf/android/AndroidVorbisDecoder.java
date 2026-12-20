package com.openggf.android;

import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;

import com.openggf.platform.VorbisDecoder;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** One in-memory Vorbis stream per request. The engine checks PCM budgets before decode. */
final class AndroidVorbisDecoder implements VorbisDecoder {
    private static final long STALL_MS = 5_000;
    private MediaExtractor extractor;
    private MediaFormat format;
    private ByteBuffer encoded;

    @Override public ByteBuffer allocateInput(int bytes) { return ByteBuffer.allocate(bytes); }
    @Override public ShortBuffer allocatePcm(int samples) { return ShortBuffer.allocate(samples); }
    @Override public void freeInput(ByteBuffer input) { }
    @Override public void freePcm(ShortBuffer pcm) { }

    @Override public OpenResult open(ByteBuffer input) {
        encoded = input;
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
        int start = target.position();
        try {
            CodecSlot reused = CodecSlot.take();
            if (reused != null) {
                try {
                    decodeWith(reused, target);
                    return (target.position() - start) / channels;
                } catch (IllegalStateException failedReuse) { // Includes MediaCodec.CodecException.
                    // A device can reject a second session even after stop(). Restart both streams
                    // from the beginning in case it rejected the codec after accepting some packets.
                    ByteBuffer original = encoded;
                    close(handle);
                    target.position(start);
                    if (open(original).handle() == 0) return -1;
                }
            }
            decodeWith(new CodecSlot(), target);
            return (target.position() - start) / channels;
        } catch (IOException | RuntimeException e) {
            Log.w("OpenGGF", "Cannot decode Vorbis stream", e);
            return -1;
        }
    }

    private void decodeWith(CodecSlot slot, ShortBuffer target) throws IOException {
        boolean complete = false;
        try {
            new Decode(slot, target).await();
            complete = true;
        } finally {
            if (complete) slot.recycle();
            else slot.release();
        }
    }

    // A request owns its callbacks. The engine waits for completion, not for each packet.
    // The monitor also fences cancellation against callbacks borrowing the extractor and PCM.
    private final class Decode extends MediaCodec.Callback implements Runnable {
        private final CodecSlot slot;
        private final ShortBuffer target;
        private long progress = SystemClock.elapsedRealtime();
        private boolean finishedInput;
        private boolean done;
        private Throwable failure;

        Decode(CodecSlot slot, ShortBuffer target) {
            this.slot = slot;
            this.target = target;
        }

        synchronized void await() throws IOException {
            if (!slot.handler.post(this)) throw new IllegalStateException("Vorbis worker stopped");
            try {
                while (!done) {
                    long remaining = STALL_MS - (SystemClock.elapsedRealtime() - progress);
                    if (remaining <= 0) throw new IOException("Vorbis decoder stalled");
                    wait(remaining);
                }
                if (failure instanceof Error error) throw error;
                if (failure instanceof RuntimeException error) throw error;
                if (failure != null) throw new IOException("Vorbis decode failed", failure);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Vorbis decode interrupted", interrupted);
            } finally {
                done = true;
            }
        }

        @Override public synchronized void run() {
            if (done) return;
            try {
                if (slot.codec == null) {
                    slot.codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_VORBIS);
                }
                slot.codec.setCallback(this, slot.handler);
                slot.codec.configure(format, null, null, 0);
                slot.codec.start();
                progress = SystemClock.elapsedRealtime();
            } catch (Throwable error) {
                finish(error);
            }
        }

        @Override public synchronized void onInputBufferAvailable(MediaCodec codec, int in) {
            if (done || finishedInput) return;
            try {
                int size = extractor.readSampleData(codec.getInputBuffer(in), 0);
                if (size < 0) {
                    codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    finishedInput = true;
                } else {
                    codec.queueInputBuffer(in, 0, size, extractor.getSampleTime(), 0);
                    extractor.advance();
                }
                progress = SystemClock.elapsedRealtime();
            } catch (Throwable error) {
                finish(error);
            }
        }

        @Override public synchronized void onOutputBufferAvailable(MediaCodec codec, int out,
                                                                    MediaCodec.BufferInfo info) {
            if (done) return;
            try {
                if (info.size > 0) {
                    ShortBuffer pcm = codec.getOutputBuffer(out).order(ByteOrder.nativeOrder()).asShortBuffer();
                    pcm.limit(Math.min(pcm.remaining(), target.remaining()));
                    target.put(pcm);
                }
                codec.releaseOutputBuffer(out, false);
                progress = SystemClock.elapsedRealtime();
                if (!target.hasRemaining()) finish(null);
                else if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    finish(new IOException("Truncated Vorbis stream"));
                }
            } catch (Throwable error) {
                finish(error);
            }
        }

        @Override public synchronized void onError(MediaCodec codec, MediaCodec.CodecException error) {
            if (!done) finish(error);
        }

        @Override public void onOutputFormatChanged(MediaCodec codec, MediaFormat output) { }

        private void finish(Throwable error) {
            failure = error;
            done = true;
            notifyAll();
        }
    }

    @Override public void close(long handle) {
        if (extractor != null) extractor.release();
        extractor = null;
        format = null;
        encoded = null;
    }

    // AndroidHost creates a decoder per clip. Keep at most one stopped codec between requests.
    // Its worker serializes startup, buffer callbacks and idle expiry independently of the UI.
    private static final class CodecSlot {
        private static final long IDLE_MS = 1_000;
        private static CodecSlot idle;
        private final HandlerThread worker = new HandlerThread("OpenGGF Vorbis");
        private final Handler handler;
        private final Runnable expiry = this::expire;
        private MediaCodec codec;

        CodecSlot() {
            worker.start();
            handler = new Handler(worker.getLooper());
        }

        static synchronized CodecSlot take() {
            CodecSlot slot = idle;
            idle = null;
            if (slot != null) slot.handler.removeCallbacks(slot.expiry);
            return slot;
        }

        void recycle() {
            try {
                // stop returns a healthy codec to Uninitialized for a new configure/start.
                codec.stop();
                synchronized (CodecSlot.class) {
                    if (idle == null && handler.postDelayed(expiry, IDLE_MS)) {
                        idle = this;
                        return;
                    }
                }
            } catch (RuntimeException failure) {
                Log.w("OpenGGF", "Cannot reuse Vorbis decoder", failure);
            }
            release();
        }

        private void expire() {
            synchronized (CodecSlot.class) {
                if (idle != this) return;
                idle = null;
            }
            release();
        }

        void release() {
            try {
                if (codec != null) codec.release();
            } catch (RuntimeException failure) {
                Log.w("OpenGGF", "Cannot release Vorbis decoder", failure);
            } finally {
                worker.quitSafely();
            }
        }
    }
}
