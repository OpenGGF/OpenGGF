package com.openggf.platform;

import com.openggf.platform.gl.GlAside;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/** One opt-in gameplay capture. Only the sound accumulator crosses threads. */
public final class PerformanceReport extends FrameDiagnostics {
    public interface Host {
        Device openReport();
        boolean reportSaved();
        ShareOffer pauseOffer();
        void shareReport();
    }

    /** Process-local shortcut. A late chooser result cannot dismiss a newer report. */
    public static final class ShareOffer {
        private String pending;

        public synchronized void saved(String generation) { pending = generation; }
        public synchronized boolean available() { return pending != null; }
        public synchronized void shared(String generation) {
            if (pending != null && pending.equals(generation)) pending = null;
        }
    }

    public interface Device {
        long cpuNanos();
        long underruns();
        String device();
        void start();
        default void sampleCore() { }
        void beginGpu();
        void endGpu();
        void collectGpu(PerformanceReport report);
        String finish();
        void close();
        boolean save(String text);
    }

    private static volatile PerformanceReport currentReport;
    private static long noticeUntil;
    private static boolean failed;
    private static final int DETAIL_INTERVAL = 11;
    private static final long DURATION = 30_000_000_000L;
    private final Device device;
    private final AtomicLong worker = new AtomicLong();
    private long previousSwap, duration, update, draw, audio, hostAudio, swapStart;
    private long previousCpu, engineCpu, nextCoreSample, swapWallStart;
    private long wait, totalWait, totalSwapWall, totalSwapOffCpu;
    private long updateStart, drawStart, updateWall;
    private boolean cpuUnavailable;
    private boolean detail, overlay;
    private long texture, buffer, submit, overlays;
    private long initialUnderruns, skipped, previousSkipped;
    private int pictures, services, late, hz, target;
    private long totalUpdate;
    private int batchSize;
    private final int[] batches = new int[5];
    private volatile boolean measuring;
    private boolean started;
    private String scene;

    public static Host host() {
        return PlatformRuntime.host() instanceof Host host ? host : null;
    }

    public static PerformanceReport active() { return currentReport; }

    public static void arm(Host host) {
        cancel();
        currentReport = new PerformanceReport(host.openReport());
    }

    public static void cancel() {
        var old = currentReport;
        currentReport = null;
        noticeUntil = 0;
        if (old != null) old.device.close();
    }

    /** EGL loss ends the engine. The lost context owns the queries and cannot delete them now. */
    public static void contextLost() {
        var old = currentReport;
        currentReport = null;
        if (old != null) old.measuring = false;
    }

    public static boolean notice() {
        if (noticeUntil == 0) return false;
        if (System.nanoTime() < noticeUntil) return true;
        noticeUntil = 0;
        return false;
    }

    public static boolean failed() { return failed; }

    public PerformanceReport(Device device) { this.device = device; }

    public int remaining() { return (int) ((DURATION - duration + 999_999_999) / 1_000_000_000); }
    public boolean needsScene() { return scene == null; }

    public void scene(String description, int regionHz, int cap) {
        scene = description;
        hz = regionHz;
        target = Math.min(hz, cap);
    }

    public void play(boolean playing, long skippedTotal) {
        if (playing == measuring) return;
        measuring = playing;
        previousSwap = 0;
        wait = updateWall = 0;
        batchSize = 0;
        detail = overlay = false;
        texture = buffer = submit = overlays = 0;
        previousSkipped = skippedTotal;
        worker.set(0);
        update = draw = audio = hostAudio = 0;
        if (playing && !started) {
            started = true;
            device.start();
            initialUnderruns = device.underruns();
        }
    }

    public void gpu(long nanos, boolean disjoint) {
        if (!disjoint && nanos > 0 && nanos < 0xffffffffL) sample(Phase.GPU, nanos);
    }

    public long cpu() { return measuring ? device.cpuNanos() : 0; }

    public void sound(long start) {
        if (!measuring) return;
        long elapsed = device.cpuNanos() - start;
        hostAudio += elapsed;
        audio += elapsed;
    }

    public void workerSound(long elapsed) { worker.addAndGet(elapsed); }

    /** Several polls or services can contribute to a single picture. */
    public void waited(long nanos) {
        if (measuring) wait += nanos;
    }

    public long beginUpdate() {
        if (!measuring) return 0;
        updateStart = System.nanoTime();
        return device.cpuNanos();
    }

    public void updated(long start) {
        if (!measuring) return;
        updateWall += System.nanoTime() - updateStart;
        long cost = Math.max(0, device.cpuNanos() - start - hostAudio);
        update += cost;
        totalUpdate += cost;
        batchSize++;
        hostAudio = 0;
        services++;
    }

    public long beginDraw() {
        if (!measuring) return 0;
        device.collectGpu(this);
        device.beginGpu();
        drawStart = System.nanoTime();
        // Sample sparsely and walk through common two/four/eight-picture animation cycles.
        detail = pictures % DETAIL_INTERVAL == 0;
        return device.cpuNanos();
    }

    /** The engine's own GL thread only. Overlay time includes its GL calls, so suppress nested samples. */
    public static long beginGl() {
        var report = currentReport;
        return report != null && report.detail && !report.overlay && !GlAside.here() ? report.device.cpuNanos() : -1;
    }

    public static void endGl(long start, Phase phase) {
        var report = currentReport;
        if (start < 0 || report == null) return;
        long cost = report.device.cpuNanos() - start;
        switch (phase) {
            case DRAW_TEXTURE -> report.texture += cost;
            case DRAW_BUFFER -> report.buffer += cost;
            case DRAW_SUBMIT -> report.submit += cost;
            default -> throw new IllegalArgumentException(phase.name());
        }
    }

    /** Times overlay drawing when a report is running, and costs nothing otherwise. */
    public static long beginOverlays() {
        PerformanceReport report = active();
        return report == null ? -1 : report.beginOverlay();
    }

    public static void endOverlays(long start) {
        PerformanceReport report = active();
        if (report != null) report.endOverlay(start);
    }

    public long beginOverlay() {
        if (!detail) return -1;
        overlay = true;
        return device.cpuNanos();
    }

    public void endOverlay(long start) {
        overlay = false;
        if (start >= 0) overlays += device.cpuNanos() - start;
    }

    public void drawn(long start) {
        if (!measuring) return;
        draw += device.cpuNanos() - start;
        sample(Phase.DRAW_WALL, System.nanoTime() - drawStart);
        detail = overlay = false;
        device.endGpu();
    }

    public void beginSwap() {
        if (!measuring) return;
        swapStart = device.cpuNanos();
        swapWallStart = System.nanoTime();
    }

    public void swapped(long skippedTotal) {
        if (!measuring) return;
        long cpuNow = device.cpuNanos();
        long now = System.nanoTime();
        long wall = now - swapWallStart;
        sample(Phase.SWAP_WALL, wall);
        totalSwapWall += wall;
        if (swapStart >= 0 && cpuNow >= swapStart) {
            long offCpu = Math.max(0, wall - (cpuNow - swapStart));
            sample(Phase.SWAP_OFF_CPU, offCpu);
            totalSwapOffCpu += offCpu;
        }
        sample(Phase.ENGINE_WAIT, wait);
        sample(Phase.UPDATE_WALL, updateWall);
        totalWait += wait;
        wait = updateWall = 0;
        swappedAt(skippedTotal, cpuNow - swapStart, now, cpuNow);
    }

    void swappedAt(long skippedTotal, long swap, long now, long cpuNow) {
        if (previousSwap != 0) {
            long gap = now - previousSwap;
            duration += gap;
            if (previousCpu < 0 || cpuNow < previousCpu) cpuUnavailable = true;
            else engineCpu += cpuNow - previousCpu;
            if (gap > 1_500_000_000L / target) late++;
            sample(Phase.SWAP_GAP, gap);
        }
        previousSwap = now;
        previousCpu = cpuNow;
        if (duration >= nextCoreSample && duration < DURATION) {
            device.sampleCore();
            nextCoreSample = duration + 1_000_000_000L;
        }
        skipped += Math.max(0, skippedTotal - previousSkipped);
        previousSkipped = skippedTotal;
        if (pictures % DETAIL_INTERVAL == 0) {
            sample(Phase.DRAW_TEXTURE, texture);
            sample(Phase.DRAW_BUFFER, buffer);
            sample(Phase.DRAW_SUBMIT, submit);
            sample(Phase.DRAW_OVERLAY, overlays);
            sample(Phase.DRAW_OTHER, draw - texture - buffer - submit - overlays);
            texture = buffer = submit = overlays = 0;
        }
        long work = update + draw + swap + audio;
        if (batchSize == 1) sample(Phase.CPU_ONE_UPDATE, work);
        batches[Math.min(batchSize, 4)]++;
        batchSize = 0;
        pictures++;
        sample(Phase.UPDATE, update);
        sample(Phase.DRAW, draw);
        sample(Phase.SWAP, swap);
        sample(Phase.CPU, work);
        sample(Phase.AUDIO, audio + worker.getAndSet(0));
        update = draw = audio = 0;
        if (duration >= DURATION) complete();
    }

    private void complete() {
        currentReport = null;
        failed = true;
        try {
            device.collectGpu(this);
            String details = device.finish();
            long drops = Math.max(0, device.underruns() - initialUnderruns);
            failed = !device.save(format(details, drops));
        } finally {
            device.close();
            noticeUntil = System.nanoTime() + 5_000_000_000L;
        }
    }

    static String verdict(double fps, double steps, int hz, int cpu, int gpu, int samples, int pictures) {
        if (fps >= hz * .97 && steps >= hz * .97) return "The game ran at full speed.";
        double budget = 1_000_000.0 / hz;
        boolean gpuKnown = samples >= pictures / 2 && gpu > 0;
        if (gpuKnown && gpu >= budget && gpu > cpu * 1.2) return "Your graphics chip is holding the game back.";
        if (cpu >= budget && (!gpuKnown || cpu > gpu * 1.2)) return "Your processor is holding the game back.";
        return "Couldn't tell. Try again somewhere slower.";
    }

    String format(String details, long drops) {
        double seconds = duration / 1e9;
        double fps = pictures / seconds;
        double steps = services / seconds;
        var text = new StringBuilder(steps >= hz * .97 && fps >= target * .97
                ? "The game ran at full speed." : verdict(fps, steps, hz, upperMicros(Phase.CPU, 50),
                upperMicros(Phase.GPU, 50), sampleCount(Phase.GPU), pictures));
        // Keep the first six lines readable on the phone, before the technical settings.
        int settings = scene.indexOf('\n');
        text.append('\n').append(device.device()).append('\n')
                .append(settings < 0 ? scene : scene.substring(0, settings)).append('\n');
        text.append(String.format(Locale.ROOT, "%.1f pictures and %.1f game updates per second (targets %d and %d).%n", fps, steps, target, hz));
        text.append("Late pictures ").append(late).append(", skipped ").append(skipped)
                .append(", audio underruns ").append(drops).append(".\n\n");
        if (settings >= 0) text.append(scene.substring(settings + 1)).append('\n');
        text.append("Play time (ms) ").append(duration / 1_000_000).append(", pictures ").append(pictures)
                .append(", updates ").append(services).append("\nLate means a gap above 1.5 target picture periods.\n");
        text.append("Mean UPDATE CPU per game update (us) ")
                .append(services == 0 ? "unavailable" : Long.toString(totalUpdate / services / 1000))
                .append("\nPictures with 0/1/2/3/4+ updates ")
                .append(batches[0]).append('/').append(batches[1]).append('/').append(batches[2])
                .append('/').append(batches[3]).append('/').append(batches[4]).append('\n');
        text.append("Engine thread CPU as a share of play time (one core) ")
                .append(cpuUnavailable || duration == 0 ? "unavailable"
                        : String.format(Locale.ROOT, "%.1f%%", 100.0 * engineCpu / duration)).append('\n');
        if (sampleCount(Phase.SWAP_WALL) > 0) {
            text.append("Mean us ENGINE_WAIT / SWAP_WALL / SWAP_OFF_CPU ")
                    .append(totalWait / sampleCount(Phase.ENGINE_WAIT) / 1000).append(" / ")
                    .append(totalSwapWall / sampleCount(Phase.SWAP_WALL) / 1000).append(" / ")
                    .append(sampleCount(Phase.SWAP_OFF_CPU) == 0 ? "unavailable"
                            : Long.toString(totalSwapOffCpu / sampleCount(Phase.SWAP_OFF_CPU) / 1000)).append('\n');
        }
        text.append("Per picture p50 / p95 in microseconds, rounded up to 100 us\n");
        for (Phase phase : new Phase[]{Phase.UPDATE, Phase.DRAW, Phase.SWAP, Phase.AUDIO, Phase.CPU, Phase.GPU, Phase.SWAP_GAP,
                Phase.SWAP_WALL, Phase.CPU_ONE_UPDATE, Phase.SWAP_OFF_CPU, Phase.ENGINE_WAIT, Phase.UPDATE_WALL, Phase.DRAW_WALL,
                Phase.DRAW_TEXTURE, Phase.DRAW_BUFFER, Phase.DRAW_SUBMIT, Phase.DRAW_OVERLAY, Phase.DRAW_OTHER}) {
            text.append(phase).append("  ");
            if (sampleCount(phase) == 0) text.append("unavailable");
            else text.append(percentile(phase.ordinal(), 50)).append(" / ").append(percentile(phase.ordinal(), 95))
                    .append("  n=").append(sampleCount(phase));
            text.append('\n');
        }
        return text.append("CPU sums timed engine work. The share includes work between phases. AUDIO includes both threads.\n")
                .append("SWAP_WALL includes waiting in swap. CPU_ONE_UPDATE covers single-update pictures.\n")
                .append("ENGINE_WAIT includes deadline sleep, spin and polling. SWAP_OFF_CPU can include descheduling.\n")
                .append("DRAW split samples every 11th picture. OVERLAY includes touch and its GL calls.\n")
                .append("SUBMIT covers draws, clears and targets. OTHER includes state changes and uniforms.\n")
                .append(details).append('\n').toString();
    }

    @Override protected void publish(String summary) { }
}
