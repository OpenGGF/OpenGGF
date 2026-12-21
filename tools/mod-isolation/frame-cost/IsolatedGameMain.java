package com.openggf.isolation;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.desktop.DesktopSessionLauncher;
import com.openggf.desktop.DesktopWorker;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.platform.HostWindow;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.locks.LockSupport;

import static com.openggf.isolation.SessionWire.*;
import static com.openggf.platform.gl.GL.*;

/**
 * Paired Linux frame-cost control for the December 2026 worker.
 * Run only in the disposable image built by run.py. This fixture never
 * accepts a game, package, save or path. The ordinary worker entry point
 * and the installed runtime are left untouched.
 */
public final class IsolatedGameMain {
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

    public static void main(String[] args) throws Exception {
        System.setProperty("org.lwjgl.librarypath", Path.of(System.getProperty("java.home"), "bin").toString());
        var source = new FileInputStream(FileDescriptor.in);
        var sink = new FileOutputStream(FileDescriptor.out);
        System.setOut(System.err);
        var audio = new WorkerAudio();
        var in = new DataInputStream(new BufferedInputStream(source, 65536));
        var out = new DataOutputStream(new BufferedOutputStream(sink, 65536));
        var config = SonicConfigurationService.createStandalone(Path.of("."));
        try (var window = new WorkerWindow(new DesktopWorker(), new HostWindow.Events() { },
                in, out, audio, config, Path.of("saves"))) {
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

    /** Direct control and isolated run use the same host clock, GL completion and synthetic pixels. */
    public static final class Player {
        private final Picture frame = new Picture();
        private final byte[] front = new byte[VIDEO_BYTES];
        private final ByteBuffer upload = ByteBuffer.allocateDirect(VIDEO_BYTES);
        private final TexturedQuadRenderer quad = new TexturedQuadRenderer();
        private int texture;

        public static void main(String[] args) throws Exception {
            var launcher = DesktopSessionLauncher.installed();
            if (launcher == null) throw new IOException("Missing calibration runtime");
            try (var context = new DesktopWorker().openOffscreen(WIDTH, HEIGHT);
                 var transport = launcher.launch()) {
                new Player().measure(new DataInputStream(new BufferedInputStream(transport.input(), 65536)),
                        new DataOutputStream(new BufferedOutputStream(transport.output(), 65536)));
            }
        }

        private void receive(int i, DataInputStream in, DataOutputStream out) throws IOException {
            request(out, i, SessionInput.NONE);
            frame.read(in, i);
            if (frame.frames != 800 || frame.pcm[0] != (short) i) throw new IOException("PCM mismatch");
            // The same two publication copies and texture upload as SessionClient and SessionPicture.
            System.arraycopy(frame.rgba, 0, front, 0, VIDEO_BYTES);
            upload.clear().put(front).flip();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, upload);
            quad.drawTexture(texture, 0, 0, WIDTH, HEIGHT);
        }

        private void measure(DataInputStream in, DataOutputStream out) throws Exception {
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
                    glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, check[path].clear());
                    if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error");
                }
                if (check[0].mismatch(check[1]) >= 0) throw new AssertionError("Pixels differ on frame " + i);
                if (k >= 0) samples[2][k] = samples[1][k] - samples[0][k];
                if (Boolean.getBoolean("probe.smoke") && i == 11) {
                    System.out.println("PASS twelve matching calibration pairs");
                    break;
                }
                next += 16_666_667L;
                LockSupport.parkNanos(next - System.nanoTime());
            }
            if (!Boolean.getBoolean("probe.smoke")) {
                System.out.println("Matching pixel pairs " + (WARMUP + COUNT) + ", measured " + COUNT);
                String[] names = {"direct", "isolated", "paired increment"};
                for (int row = 0; row < samples.length; row++) {
                    long[] ns = samples[row];
                    Arrays.sort(ns);
                    System.out.printf(Locale.ROOT, "%s p50=%.3f ms p95=%.3f ms p99=%.3f ms%n",
                            names[row], ns[(COUNT - 1) / 2] / 1e6, ns[(COUNT * 95 - 1) / 100] / 1e6,
                            ns[(COUNT * 99 - 1) / 100] / 1e6);
                }
            }
            quad.cleanup();
            glDeleteTextures(texture);
        }
    }
}
