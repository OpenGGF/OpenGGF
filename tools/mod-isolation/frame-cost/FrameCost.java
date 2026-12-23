package com.openggf.isolation;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.platform.HostWindow;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Paths;
import java.util.function.Consumer;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.locks.LockSupport;

import static com.openggf.isolation.SessionWire.*;
import static com.openggf.platform.gl.GL.*;

/**
 * Matched Linux and Android frame-cost control for the December 2026 worker.
 * Run only in a disposable test image. This fixture never
 * accepts a game, package, save or path. The ordinary worker entry point
 * and the installed runtime are left untouched.
 */
public final class FrameCost {
    private FrameCost() { }

    private static final int WARMUP = 120;
    private static final int COUNT = 720;

    private static void draw(int index) {
        glClearColor(0, 0, 1, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_SCISSOR_TEST);
        glScissor(index % (WIDTH - 14), (index * 3) % (HEIGHT - 42), 14, 42);
        glClearColor(1, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        glDisable(GL_SCISSOR_TEST);
    }

    public static void serve(WorkerPlatform platform, java.io.InputStream source, java.io.OutputStream sink) throws Exception {
        var audio = new WorkerAudio();
        var in = new DataInputStream(new BufferedInputStream(source, 65536));
        var out = new DataOutputStream(new BufferedOutputStream(sink, 65536));
        var config = SonicConfigurationService.createStandalone(Paths.get("."));
        try (var window = new WorkerWindow(platform, new HostWindow.Events() { },
                in, out, audio, config, Paths.get("saves"))) {
            glViewport(0, 0, WIDTH, HEIGHT);
            var pcm = new short[1600];
            for (int i = 0; i < WARMUP + COUNT; i++) {
                window.pollEvents();
                draw(i);
                pcm[0] = (short) i;
                audio.enqueue(pcm, 800, AUDIO_RATE);
                window.swapBuffers();
            }
        }
    }

    public static void measure(SessionTransport transport, Consumer<String> report) throws Exception {
        new Player().measure(new DataInputStream(new BufferedInputStream(transport.input(), 65536)),
                new DataOutputStream(new BufferedOutputStream(transport.output(), 65536)), report);
    }

    /** Direct control and isolated run use the same host clock, GL completion and synthetic pixels. */
    private static final class Player {
        private final Picture frame = new Picture();
        private final byte[] front = new byte[VIDEO_BYTES];
        private final ByteBuffer upload = ByteBuffer.allocateDirect(VIDEO_BYTES);
        private final TexturedQuadRenderer quad = new TexturedQuadRenderer();
        private int texture;

        private void receive(int i, DataInputStream in, DataOutputStream out) throws IOException {
            request(out, i, SessionInput.NONE);
            frame.read(in, i);
            if (frame.frames != 800 || frame.pcm[0] != (short) i) throw new IOException("PCM mismatch");
            // The same two publication copies and texture upload as SessionClient and SessionPicture.
            System.arraycopy(frame.rgba, 0, front, 0, VIDEO_BYTES);
            // Android's public NIO stubs return Buffer from clear(), flip() and rewind().
            upload.clear();
            upload.put(front);
            upload.flip();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, upload);
            quad.drawTexture(texture, 0, 0, WIDTH, HEIGHT);
        }

        private void measure(DataInputStream in, DataOutputStream out, Consumer<String> report) throws Exception {
            glViewport(0, 0, WIDTH, HEIGHT);
            quad.init();
            quad.setProjectionMatrix(OrthoMatrix.ortho2D(0, WIDTH, 0, HEIGHT));
            glDisable(GL_BLEND);
            texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, WIDTH, HEIGHT, 0, GL_RGBA, GL_UNSIGNED_BYTE, upload);
            expect(in.readInt(), READY);
            long[][] samples = { new long[COUNT], new long[COUNT], new long[COUNT] };
            ByteBuffer[] check = { ByteBuffer.allocateDirect(VIDEO_BYTES), ByteBuffer.allocateDirect(VIDEO_BYTES) };
            long next = System.nanoTime();
            for (int i = 0; i < WARMUP + COUNT; i++) {
                int k = i - WARMUP;
                for (int pass = 0; pass < 2; pass++) {
                    int path = (i + pass) & 1;
                    // Poison the prior image so a missing draw cannot pass by retaining its pair.
                    glClearColor(0, 1, 0, 1);
                    glClear(GL_COLOR_BUFFER_BIT);
                    glFinish();
                    long start = System.nanoTime();
                    if (path == 0) draw(i);
                    else receive(i, in, out);
                    glFinish();
                    long elapsed = System.nanoTime() - start;
                    if (k >= 0) samples[path][k] = elapsed;
                    check[path].clear();
                    glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, check[path]);
                    if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error");
                }
                int red = (i * 3 % (HEIGHT - 42) * WIDTH + i % (WIDTH - 14)) * 4;
                int blue = VIDEO_BYTES - 4;
                check[0].rewind();
                check[1].rewind();
                if (check[0].get(red) != (byte) 255 || check[0].get(blue + 2) != (byte) 255
                        || !check[0].equals(check[1])) {
                    throw new AssertionError("Unexpected image on frame " + i);
                }
                if (k >= 0) samples[2][k] = samples[1][k] - samples[0][k];
                if (Boolean.getBoolean("probe.smoke") && i == 11) {
                    report.accept("PASS twelve matching calibration pairs");
                    break;
                }
                next += 16_666_667L;
                LockSupport.parkNanos(next - System.nanoTime());
            }
            if (!Boolean.getBoolean("probe.smoke")) {
                report.accept("Matching pixel pairs " + (WARMUP + COUNT) + ", measured " + COUNT);
                String[] names = {"direct", "isolated", "paired increment"};
                for (int row = 0; row < samples.length; row++) {
                    long[] ns = samples[row];
                    Arrays.sort(ns);
                    report.accept(String.format(Locale.ROOT, "%s p50=%.3f ms p95=%.3f ms p99=%.3f ms",
                            names[row], ns[(COUNT - 1) / 2] / 1e6, ns[(COUNT * 95 - 1) / 100] / 1e6,
                            ns[(COUNT * 99 - 1) / 100] / 1e6));
                }
            }
            quad.cleanup();
            glDeleteTextures(texture);
        }
    }
}
