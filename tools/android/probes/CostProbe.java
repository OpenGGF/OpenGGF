// ROM-free release DEX comparisons. See tools/android/cost_probe.py (January 2027).
package com.openggf.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Process;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Run one ROM-free measurement group per process. */
public abstract class CostProbe extends Instrumentation {
    private final StringBuilder output = new StringBuilder();
    protected abstract void exercise();

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        var result = new Bundle();
        try {
            line("DEVICE sdk=" + Build.VERSION.SDK_INT + " is64=" + Process.is64Bit()
                    + " heap=" + Runtime.getRuntime().maxMemory() + " model=" + Build.MODEL);
            measure("empty", 1, 2, 3, n -> n);
            exercise();
            line("PROBE_OK");
            result.putString("stream", "\n" + output);
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            var trace = new StringWriter();
            failure.printStackTrace(new PrintWriter(trace));
            result.putString("stream", "\n" + output + trace);
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    protected final void line(String line) {
        output.append(line).append('\n');
    }

    public interface Work {
        long run(int count);
    }

    private static long counter(String key) {
        String value = Debug.getRuntimeStat(key);
        return value == null ? -1 : Long.parseLong(value);
    }

    /** Count work units inside each round. Warm-up and reporting stay outside the measured section. */
    protected final void measure(String name, int count, int warm, int rounds, Work task) {
        long check = task.run(count);
        for (int i = -warm; i < rounds; i++) {
            long gc = counter("art.gc.gc-count");
            long allocated = counter("art.gc.bytes-allocated");
            long start = System.nanoTime();
            long cpu = Debug.threadCpuTimeNanos();
            long digest = task.run(count);
            cpu = Debug.threadCpuTimeNanos() - cpu;
            long wall = System.nanoTime() - start;
            long bytes = allocated < 0 ? -1 : counter("art.gc.bytes-allocated") - allocated;
            long collections = gc < 0 ? -1 : counter("art.gc.gc-count") - gc;
            if (digest != check) throw new AssertionError(name + " changed digest: " + digest + " vs " + check);
            if (i >= 0) {
                line("SAMPLE " + name + " " + count + " " + i + " " + cpu + " " + wall + " " + bytes
                        + " " + collections + " " + Long.toHexString(digest));
            }
        }
    }
}
