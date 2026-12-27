package com.openggf.android;

import android.app.Application;
import android.opengl.GLES30;
import android.os.Build;
import android.os.Debug;
import android.os.PerformanceHintManager;
import android.os.PowerManager;
import android.os.Process;
import android.util.Log;

import com.openggf.platform.FrameDiagnostics;

/** Only local measurement builds can opt into a scheduling experiment. */
final class AndroidDiagnostics extends FrameDiagnostics implements AutoCloseable {
    private final AndroidSession session;
    private final PowerManager power;
    private final long started;
    private long lastPhase;
    private long workNanos;
    private Hints hints;

    AndroidDiagnostics(AndroidSession session, Application application, long started) {
        this.session = session;
        this.started = lastPhase = started;
        power = application.getSystemService(PowerManager.class);
        if ("priority".equals(BuildConfig.PERF_TRIAL)) {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND);
            } catch (SecurityException denied) {
                Log.w("OpenGGF", "Foreground priority unavailable", denied);
            }
        } else if ("adpf".equals(BuildConfig.PERF_TRIAL) && Build.VERSION.SDK_INT >= 31) {
            hints = Hints.open(application);
        }
        Log.i("OpenGGF", "perf trial=" + BuildConfig.PERF_TRIAL + " hints=" + (hints != null)
                + " priority=" + Process.getThreadPriority(Process.myTid()) + " variant=" + BuildConfig.BUILD_TYPE);
    }

    @Override public void startup(String phase) {
        long now = System.nanoTime();
        Log.i("OpenGGF", "startup " + phase + " phaseMs=" + (now - lastPhase) / 1_000_000
                + " totalMs=" + (now - started) / 1_000_000);
        lastPhase = now;
    }

    @Override protected void work(long nanos) { workNanos += nanos; }

    @Override public void iteration(int hz) {
        if (hints != null && workNanos > 0 && hz > 0) hints.report(workNanos, hz);
        workNanos = 0;
    }

    @Override protected void publish(String summary) {
        var current = session.current();
        Runtime runtime = Runtime.getRuntime();
        Log.i("OpenGGF", "perf " + summary + " surface=" + current.size().width() + "x" + current.size().height()
                + " refresh=" + current.refresh() + " heapBytes=" + (runtime.totalMemory() - runtime.freeMemory())
                + " gc=" + Debug.getRuntimeStat("art.gc.gc-count") + " thermal=" + power.getCurrentThermalStatus()
                + " renderer=" + GLES30.glGetString(GLES30.GL_RENDERER));
    }

    @Override public void close() {
        if (hints != null) hints.session.close();
    }

    @android.annotation.TargetApi(31)
    private static final class Hints {
        private final PerformanceHintManager.Session session;
        private int rate = 60;

        private Hints(PerformanceHintManager.Session session) { this.session = session; }

        static Hints open(Application app) {
            var manager = app.getSystemService(PerformanceHintManager.class);
            if (manager == null) return null;
            var session = manager.createHintSession(new int[]{ Process.myTid() }, 1_000_000_000L / 60);
            return session == null ? null : new Hints(session);
        }

        void report(long nanos, int hz) {
            if (rate != hz) {
                session.updateTargetWorkDuration(1_000_000_000L / hz);
                rate = hz;
            }
            session.reportActualWorkDuration(nanos);
        }
    }
}
