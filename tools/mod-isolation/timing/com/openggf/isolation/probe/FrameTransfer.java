package com.openggf.isolation.probe;

import com.openggf.isolation.SessionLauncher;
import com.openggf.isolation.SessionTransport;

import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

/**
 * Host-side timing for the Android instrumentation and desktop session check.
 * Origin: full-session qualification after the scene-only Android benchmark.
 * One instance per launch. No timestamp is supplied by the worker. The client
 * exchange thread performs all reads and flushes. Inspect only after finish.
 */
public final class FrameTransfer implements SessionLauncher {
    private final SessionLauncher launcher;
    private final int warmup;
    private final long[] replyMicros = new long[3600];
    private final long[] tailMicros = new long[3600];
    private long started, first, last;
    private int samples, pictures, tag = -1;
    private long bytes;

    public FrameTransfer(SessionLauncher launcher, int warmup) {
        this.launcher = launcher;
        this.warmup = warmup;
    }

    @Override public SessionTransport launch() throws IOException {
        SessionTransport service = launcher.launch();
        return new SessionTransport() {
            @Override public InputStream input() {
                return new FilterInputStream(service.input()) {
                    @Override public int read(byte[] block, int offset, int length) throws IOException {
                        int count = in.read(block, offset, length);
                        if (count > 0) received(block[offset] & 255, count);
                        return count;
                    }
                    @Override public int read() throws IOException {
                        int value = in.read();
                        if (value >= 0) received(value, 1);
                        return value;
                    }
                };
            }

            @Override public OutputStream output() {
                return new FilterOutputStream(service.output()) {
                    @Override public void write(byte[] block, int offset, int length) throws IOException {
                        out.write(block, offset, length);
                    }
                    @Override public void flush() throws IOException {
                        out.flush();
                        nextRequest();
                    }
                };
            }

            @Override public void close() { service.close(); }
        };
    }

    private void received(int value, int count) {
        long now = System.nanoTime();
        if (tag == -1) {
            tag = value;
            first = now;
        }
        bytes += count;
        last = now;
    }

    private void nextRequest() {
        long now = System.nanoTime();
        // The production client validates the previous frame before sending another
        // request. Skip HELLO, READY, checkpoints and any incomplete response.
        if (tag == 3 && bytes >= 10 + 320 * 224 * 4 && ++pictures > warmup && samples < tailMicros.length) {
            replyMicros[samples] = (last - started) / 1000;
            tailMicros[samples++] = (last - first) / 1000;
        }
        started = now;
        bytes = 0;
        tag = -1;
    }

    public String report() {
        if (samples == 0) throw new AssertionError("No complete frame samples");
        Arrays.sort(replyMicros, 0, samples);
        Arrays.sort(tailMicros, 0, samples);
        int p50 = (samples - 1) / 2, p95 = (samples * 95 + 99) / 100 - 1;
        return "Transfer frames=" + samples + " response_us=" + replyMicros[p50]
                + " response_p95_us=" + replyMicros[p95] + " tail_us=" + tailMicros[p50]
                + " tail_p95_us=" + tailMicros[p95];
    }
}
