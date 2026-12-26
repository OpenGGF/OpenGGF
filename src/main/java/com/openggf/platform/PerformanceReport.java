package com.openggf.platform;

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
    private static final long DURATION = 30_000_000_000L;
    private final Device device;
    private final AtomicLong worker = new AtomicLong();
    private long previousSwap, duration, update, draw, audio, hostAudio, swapStart;
    private long initialUnderruns, skipped, previousSkipped;
    private int pictures, services, late, hz, target;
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

    public void updated(long start) {
        if (!measuring) return;
        update += Math.max(0, device.cpuNanos() - start - hostAudio);
        hostAudio = 0;
        services++;
    }

    public long beginDraw() {
        if (!measuring) return 0;
        device.collectGpu(this);
        device.beginGpu();
        return device.cpuNanos();
    }

    public void drawn(long start) {
        if (!measuring) return;
        draw += device.cpuNanos() - start;
        device.endGpu();
    }

    public void beginSwap() { swapStart = cpu(); }

    public void swapped(long skippedTotal) {
        if (!measuring) return;
        long swap = device.cpuNanos() - swapStart;
        swappedAt(skippedTotal, swap, System.nanoTime());
    }

    void swappedAt(long skippedTotal, long swap, long now) {
        if (previousSwap != 0) {
            long gap = now - previousSwap;
            duration += gap;
            if (gap > 1_500_000_000L / target) late++;
            sample(Phase.SWAP_GAP, gap);
        }
        previousSwap = now;
        skipped += Math.max(0, skippedTotal - previousSkipped);
        previousSkipped = skippedTotal;
        pictures++;
        sample(Phase.UPDATE, update);
        sample(Phase.DRAW, draw);
        sample(Phase.SWAP, swap);
        sample(Phase.CPU, update + draw + swap + audio);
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
        text.append("Per picture p50 / p95 in microseconds, rounded up to 100 us\n");
        for (Phase phase : new Phase[]{Phase.UPDATE, Phase.DRAW, Phase.SWAP, Phase.AUDIO, Phase.CPU, Phase.GPU, Phase.SWAP_GAP}) {
            text.append(phase).append("  ");
            if (sampleCount(phase) == 0) text.append("unavailable");
            else text.append(percentile(phase.ordinal(), 50)).append(" / ").append(percentile(phase.ordinal(), 95))
                    .append("  n=").append(sampleCount(phase));
            text.append('\n');
        }
        return text.append("CPU is engine work, excluding the sound worker. AUDIO includes both threads.\n")
                .append(details).append('\n').toString();
    }

    @Override protected void publish(String summary) { }
}
