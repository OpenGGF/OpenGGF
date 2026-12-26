package com.openggf.android;

import android.app.Application;
import android.opengl.GLES30;
import android.os.Build;
import android.os.Debug;
import android.os.PowerManager;
import com.openggf.platform.FrameDiagnostics;
import com.openggf.platform.PerformanceReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.LongSupplier;

/** Read on the EGL owner except for current-thread CPU time. No device identifiers. */
final class AndroidPerformance implements PerformanceReport.Device {
    private static final int TIME_ELAPSED = 0x88BF, DISJOINT = 0x8FBB;
    private final Application app;
    private final AndroidSession session;
    private final LongSupplier underruns;
    private final Runnable saved;
    private final int[] queries = new int[8];
    private final int[] value = new int[1];
    private boolean enabled, drawing;
    private int head, pending, invalid;
    private long gcTime, gcCount, heapStart;
    private int thermalStart;
    private String hardware;

    AndroidPerformance(Application app, AndroidSession session, LongSupplier underruns, Runnable saved) {
        this.saved = saved;
        this.app = app;
        this.session = session;
        this.underruns = underruns;
    }

    @Override public long cpuNanos() { return Debug.threadCpuTimeNanos(); }
    @Override public long underruns() { return underruns.getAsLong(); }
    @Override public String device() { return hardware; }

    @Override public void start() {
        var screen = session.current();
        hardware = "OpenGGF " + field(BuildConfig.VERSION_NAME) + " build " + BuildConfig.VERSION_CODE
                + " on " + field(Build.MANUFACTURER) + " " + field(Build.MODEL)
                + ", Android " + field(Build.VERSION.RELEASE) + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Chip " + field(Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : Build.HARDWARE)
                + ", GPU " + field(GLES30.glGetString(GLES30.GL_RENDERER))
                + ", screen " + screen.size().width() + "x" + screen.size().height()
                + " at " + Math.round(screen.refresh()) + " Hz.";
        gcCount = blocking("count");
        gcTime = blocking("time");
        heapStart = heap();
        thermalStart = thermal();
        String extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS);
        enabled = extensions != null && Arrays.asList(extensions.split(" ")).contains("GL_EXT_disjoint_timer_query");
        if (enabled) {
            GLES30.glGenQueries(queries.length, queries, 0);
            disjoint();
        }
    }

    private static String field(String value) {
        return value != null && value.matches("[\\p{L}\\p{N} ._()+,@:-]{1,100}") ? value : "unknown";
    }

    private boolean disjoint() {
        GLES30.glGetIntegerv(DISJOINT, value, 0);
        return value[0] != 0;
    }

    @Override public void beginGpu() {
        if (!enabled || pending == queries.length) return;
        GLES30.glBeginQuery(TIME_ELAPSED, queries[(head + pending) % queries.length]);
        drawing = true;
    }

    @Override public void endGpu() {
        if (!drawing) return;
        GLES30.glEndQuery(TIME_ELAPSED);
        drawing = false;
        pending++;
    }

    @Override public void collectGpu(PerformanceReport report) {
        if (!enabled) return;
        // Check after reading the result too. A reset can happen during the read.
        if (disjoint()) invalid = pending;
        while (pending > 0) {
            int query = queries[head];
            GLES30.glGetQueryObjectuiv(query, GLES30.GL_QUERY_RESULT_AVAILABLE, value, 0);
            if (value[0] == 0) return;
            GLES30.glGetQueryObjectuiv(query, GLES30.GL_QUERY_RESULT, value, 0);
            long nanos = Integer.toUnsignedLong(value[0]);
            if (disjoint()) invalid = pending;
            report.gpu(nanos, invalid > 0);
            if (invalid > 0) invalid--;
            pending--;
            head = (head + 1) % queries.length;
        }
    }

    @Override public void close() {
        if (enabled) {
            endGpu();
            GLES30.glDeleteQueries(queries.length, queries, 0);
            enabled = false;
        }
    }

    @Override public boolean save(String text) {
        boolean success = ReportProvider.save(app, text);
        if (success) saved.run();
        return success;
    }

    @Override public String finish() {
        return "GPU timer " + (enabled ? "EXT_disjoint_timer_query" : "unavailable")
                + "\nBlocking GC runs " + delta(gcCount, blocking("count"))
                + ", total blocking GC time (ms) " + delta(gcTime, blocking("time"))
                + "\nJava heap used (bytes) " + heapStart + " to " + heap() + ", max " + Runtime.getRuntime().maxMemory()
                + "\nThermal status (0 normal to 6 shutdown) " + thermalStart + " to " + thermal()
                + "\nCPU frequency limits (kHz) " + clocks();
    }

    private static String delta(long start, long end) {
        return start < 0 || end < start ? "unavailable" : Long.toString(end - start);
    }

    private static long heap() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private int thermal() {
        PowerManager power = app.getSystemService(PowerManager.class);
        return power == null ? -1 : power.getCurrentThermalStatus();
    }

    private static long blocking(String metric) {
        try { return Long.parseLong(Debug.getRuntimeStat("art.gc.blocking-gc-" + metric)); }
        catch (RuntimeException unavailable) { return -1; }
    }

    private static String clocks() {
        long min = Long.MAX_VALUE, max = 0;
        for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) {
            Path cpu = java.nio.file.Paths.get("/sys/devices/system/cpu/cpu" + i + "/cpufreq");
            try {
                long low = Long.parseLong(new String(Files.readAllBytes(cpu.resolve("cpuinfo_min_freq")), java.nio.charset.StandardCharsets.US_ASCII).trim());
                long high = Long.parseLong(new String(Files.readAllBytes(cpu.resolve("cpuinfo_max_freq")), java.nio.charset.StandardCharsets.US_ASCII).trim());
                min = Math.min(min, low);
                max = Math.max(max, high);
            } catch (IOException | RuntimeException denied) { /* Optional on Android. */ }
        }
        return max == 0 ? "unavailable" : min + " to " + max;
    }
}
