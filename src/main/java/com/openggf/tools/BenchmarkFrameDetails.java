package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.platform.gl.GlFrameProfile;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Optional detail columns for the two desktop level probes. Read the same
 * observables as ArtFeasibilityProbe (including the leader, not the camera's
 * current focus). No playback state is ever supplied by the measurement.
 * Write only after leaving the timed loop. All clocks are in nanoseconds.
 */
final class BenchmarkFrameDetails implements AutoCloseable {
    static final String HEADER = ",start_ns,work_ns,thread_ns,step_ns,step_cpu_ns,paint_ns,finish_ns,"
            + "upload_ns,upload_max_ns,upload_calls,texture_bytes,buffer_bytes,unpack_bytes,draw_calls,"
            + "mode,level_tick,main_x,main_y,x_speed,y_speed,ground_speed,rng,rings,score,has_player";

    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final GlFrameProfile gl;
    private final Sample[] frames;
    private long first, start, cpu, stepCpu, stepped, rendered;

    /** Identify what Java opened. The existing ROM catalogue uses SHA-1. */
    static void identify(Path rom) throws IOException {
        System.out.println("Benchmark cartridge: " + digest(rom, "SHA-1"));
    }

    static void identifyMovie(Path path) throws IOException {
        System.out.println("Benchmark recording: " + digest(path, "SHA-256"));
    }

    private static String digest(Path path, String algorithm) throws IOException {
        try {
            var digest = MessageDigest.getInstance(algorithm);
            try (var in = Files.newInputStream(path)) {
                byte[] block = new byte[65536];
                for (int n; (n = in.read(block)) != -1; ) digest.update(block, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    BenchmarkFrameDetails(int capacity) {
        if (!threads.isCurrentThreadCpuTimeSupported() || !threads.isThreadCpuTimeEnabled()) {
            throw new IllegalStateException("Frame details require current-thread CPU timing");
        }
        frames = new Sample[capacity];
        for (int i = 0; i < capacity; i++) frames[i] = new Sample();
        gl = GlFrameProfile.open();
        try {
            String target = System.getProperty("openggf.benchmark.gpuFrame");
            if (target != null) {
                gl.timeUploads(Integer.parseInt(target), BenchmarkFrameDetails::writeUpload);
                System.out.println("GL_UPLOAD frame,call,source,bytes,width,height,host_ns,gl_span_ns");
            }
        } catch (RuntimeException | Error problem) {
            gl.close();
            throw problem;
        }
    }

    private static void writeUpload(GlFrameProfile.Upload u) {
        System.out.println("GL_UPLOAD " + u.frame() + "," + u.call() + "," + u.source() + "," + u.bytes()
                + "," + u.width() + "," + u.height() + "," + u.hostNs() + "," + u.glSpanNs());
    }

    void begin(long now) {
        if (first == 0) first = now;
        gl.reset();
        start = now;
        cpu = threads.getCurrentThreadCpuTime();
    }

    void stepped(long now) {
        stepCpu = threads.getCurrentThreadCpuTime() - cpu;
        stepped = now;
    }

    void rendered(long now) {
        rendered = now;
    }

    void end(int index, GameLoop loop, long end) {
        long threadNs = threads.getCurrentThreadCpuTime() - cpu;
        gl.measured(index);
        Sample s = frames[index];
        s.start = start - first;
        s.work = end - start;
        s.thread = threadNs;
        s.step = stepped - start;
        s.stepCpu = stepCpu;
        s.paint = rendered - stepped;
        s.finish = gl.finishNs();
        s.upload = gl.uploadNs();
        s.max = gl.longestUploadNs();
        s.calls = gl.uploads();
        s.textures = gl.textureBytes();
        s.buffers = gl.bufferBytes();
        s.unpack = gl.unpackBytes();
        s.draws = gl.draws();
        s.mode = loop.getCurrentGameMode();
        var level = GameServices.levelOrNull();
        s.tick = level == null ? -1 : level.getFrameCounter();
        var player = GameServices.sprites().getMainPlayable();
        if (player != null) {
            s.present = true;
            s.x = player.getCentreX();
            s.y = player.getCentreY();
            s.vx = player.getXSpeed();
            s.vy = player.getYSpeed();
            s.ground = player.getGSpeed();
            s.rings = player.getRingCount();
        }
        s.seed = GameServices.rng().getSeed();
        s.score = GameServices.gameState().getScore();
    }

    void appendRow(StringBuilder out, int index) {
        Sample s = frames[index];
        out.append(',').append(s.start).append(',').append(s.work).append(',').append(s.thread)
                .append(',').append(s.step).append(',').append(s.stepCpu).append(',').append(s.paint)
                .append(',').append(s.finish).append(',').append(s.upload).append(',').append(s.max)
                .append(',').append(s.calls).append(',').append(s.textures).append(',').append(s.buffers)
                .append(',').append(s.unpack).append(',').append(s.draws)
                .append(',').append(s.mode.name()).append(',').append(s.tick)
                .append(',').append(s.x).append(',').append(s.y)
                .append(',').append(s.vx).append(',').append(s.vy).append(',').append(s.ground)
                .append(',').append(s.seed).append(',').append(s.rings).append(',').append(s.score)
                .append(',').append(s.present ? 1 : 0);
    }

    @Override public void close() {
        gl.close();
    }

    private static final class Sample {
        long start, work, thread, step, stepCpu, paint, finish, upload, max, textures, buffers, unpack, seed;
        int draws, calls, tick, x, y, vx, vy, ground, rings, score;
        boolean present;
        GameMode mode;
    }
}
