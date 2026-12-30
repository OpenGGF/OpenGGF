package com.openggf.android;

import android.app.Application;
import android.opengl.GLES30;
import android.os.Build;
import android.os.Debug;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import com.openggf.platform.PerformanceReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.LongSupplier;

/** Read on the EGL owner except for current-thread CPU time. No device identifiers. */
final class AndroidPerformance implements PerformanceReport.Device {
    private final Application app;
    private final AndroidSession session;
    private final LongSupplier underruns;
    private final Runnable saved;
    private long gcTime, gcCount, heapStart;
    private int thermalStart;
    private long processAge;
    private String hardware;
    private final StringBuilder samples = new StringBuilder();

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
        processAge = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime();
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
    }

    private static String field(String value) {
        return value != null && value.matches("[\\p{L}\\p{N} ._()+,@:-]{1,100}") ? value : "unknown";
    }

    // EXT_disjoint_timer_query is deliberately unused. On a Mali-G78 (Exynos 2100, Android 15),
    // reading a query after the engine resizes a framebuffer crashes inside the vendor driver.
    // The report shows graphics time as unavailable until this is proven on real phones.
    @Override public void beginGpu() { }
    @Override public void endGpu() { }
    @Override public void collectGpu(PerformanceReport report) { }
    @Override public void close() { }

    @Override public boolean save(String text) {
        boolean success = ReportProvider.save(app, text);
        if (success) saved.run();
        return success;
    }

    @Override public void sampleCore() {
        if (samples.length() > 0) samples.append(' ');
        samples.append(CoreSample.read(Paths.get("/proc/thread-self/stat"), Paths.get("/sys/devices/system/cpu")));
    }

    @Override public String finish() {
        String header = ProfileInstall.codeHeader(new java.io.File(app.getApplicationInfo().sourceDir));
        return "GPU timer unavailable"
                + "\nGL version " + field(GLES30.glGetString(GLES30.GL_VERSION))
                + "\nProcess age at start (ms) " + processAge + ", " + (Process.is64Bit() ? 64 : 32) + "-bit"
                + ", compiler filter " + field(ProfileInstall.setting(header, "compiler-filter"))
                + ", reason " + field(ProfileInstall.setting(header, "compilation-reason"))
                + "\nBlocking GC runs " + delta(gcCount, blocking("count"))
                + ", total blocking GC time (ms) " + delta(gcTime, blocking("time"))
                + "\nJava heap used (bytes) " + heapStart + " to " + heap() + ", max " + Runtime.getRuntime().maxMemory()
                + "\nThermal status (0 normal to 6 shutdown) " + thermalStart + " to " + thermal()
                + "\nCPU frequency limits (kHz) " + clocks()
                + "\nEngine core/kHz about once per second (* driver estimate, ? unavailable) " + samples;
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
