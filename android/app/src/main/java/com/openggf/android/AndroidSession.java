package com.openggf.android;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.Surface;

import com.openggf.Engine;
import com.openggf.game.crash.CrashReport;
import com.openggf.game.crash.CrashReportFile;
import com.openggf.game.session.EngineServices;
import com.openggf.platform.HostWindow;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.function.Consumer;

/** The process owns the engine. Activities supply replaceable surfaces and UI services. */
final class AndroidSession {
    record Drawable(Surface surface, HostWindow.Size size, HostWindow.Insets insets, double refresh, double pixelsPerMillimetre) {
        Drawable withoutSurface() {
            return new Drawable(null, size, insets, refresh, pixelsPerMillimetre);
        }
    }

    private static AndroidSession instance;

    static synchronized AndroidSession attach(Application application, MainActivity activity) {
        if (instance == null) instance = new AndroidSession(application);
        instance.bindActivity(activity);
        return instance;
    }

    static synchronized AndroidSession running() { return instance; }

    final Handler ui = new Handler(Looper.getMainLooper());
    final AndroidHost host;
    private final AndroidAudioRoutes routes;
    final AndroidGamepads gamepads;
    private final ArrayDeque<Consumer<HostWindow.Events>> events = new ArrayDeque<>();

    private MainActivity activity;
    private Drawable drawable;
    private Surface claimed;
    private final long created = System.nanoTime();
    private volatile boolean loading = true;
    private boolean started;

    boolean loading() { return loading; }

    void presented() {
        if (!loading) return;
        loading = false;
        if (host.diagnostics() != null) host.diagnostics().startup("firstSwap");
    }
    private boolean ended;
    private boolean exitRequested;
    private volatile double requestedRate;

    private AndroidSession(Application application) {
        host = new AndroidHost(this, application);
        // The process working directory is "/", so Time Attack keeps ghosts and identity in the
        // app's files folder (TimeAttackScene.DATA_DIR_PROPERTY). Set before any mod loads.
        System.setProperty("openggf.timeAttack.dataDir", host.storage().files().toString());
        // AudioTrackDevice locks every call, so sound may run beside the drawing.
        System.setProperty(Engine.AUDIO_THREAD_PROPERTY, "true");
        gamepads = new AndroidGamepads(application, ui);
        routes = new AndroidAudioRoutes(application, ui, host.audioFocus);
    }

    private synchronized void bindActivity(MainActivity next) {
        activity = next;
        gamepads.open();
    }

    synchronized void detach(MainActivity previous) {
        if (activity == previous) {
            activity = null;
            gamepads.close();
        }
    }

    private synchronized MainActivity activity() { return activity; }

    private synchronized MainActivity activeActivity() { return ended ? null : activity; }

    void withActivity(Consumer<MainActivity> command) {
        withActivity(command, () -> {});
    }

    void withActivity(Consumer<MainActivity> command, Runnable unavailable) {
        ui.post(() -> {
            MainActivity current = activeActivity();
            if (current != null && !current.isFinishing()) command.accept(current);
            else unavailable.run();
        });
    }

    synchronized void postEvent(Consumer<HostWindow.Events> event) {
        if (ended) return;
        events.addLast(event);
        notifyAll();
    }

    synchronized Consumer<HostWindow.Events> nextEvent() { return events.pollFirst(); }

    synchronized void publish(MainActivity source, Drawable next) {
        if (ended || activity != source) return;
        drawable = next;
        notifyAll();
        if (!started) {
            started = true;
            new Thread(this::run, "OpenGGF engine").start();
        }
    }

    synchronized void withdraw(Surface surface) {
        if (drawable != null && drawable.surface() == surface) drawable = drawable.withoutSurface();
        notifyAll();
        // SurfaceHolder permits drawing only until surfaceDestroyed returns.
        boolean interrupted = false;
        while (claimed == surface && !ended) {
            try {
                wait();
            } catch (InterruptedException interruption) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    synchronized boolean claim(Drawable next) {
        if (next != drawable || next.surface() == null || exitRequested) return false;
        if (claimed != null) throw new IllegalStateException("Previous game surface still claimed");
        claimed = next.surface();
        return true;
    }

    synchronized Drawable current() { return drawable; }

    synchronized void release() {
        claimed = null;
        notifyAll();
    }

    synchronized void waitForWork(Drawable observed) {
        while (!ended && !exitRequested && events.isEmpty() && drawable == observed) {
            try {
                wait();
            } catch (InterruptedException interruption) {
                requestExit();
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    synchronized boolean exitRequested() { return exitRequested; }

    synchronized void requestExit() {
        exitRequested = true;
        notifyAll();
    }

    void requestFrameRate(double hz) {
        requestedRate = hz;
        withActivity(current -> current.applyFrameRate(requestedRate));
    }

    double requestedRate() { return requestedRate; }

    private void run() {
        String failure = null;
        try {
            // At Android's usual priority this thread waits for a processor twice as often, and then a picture comes late.
            // The sound thread stays ahead of it.
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
            try (var diagnostics = host.startDiagnostics(created)) {
                Engine.run(host);
            }
        } catch (Throwable fault) {
            Log.e("OpenGGF", "Engine stopped", fault);
            failure = fault.toString();
            try {
                var report = CrashReport.capture(fault, Collections.emptyList());
                failure += CrashReportFile.write(report, host.storage().crashReports())
                        .map(Path::getFileName).map(name -> "\n\nReport saved in crash-reports/" + name)
                        .orElse("\n\nThe crash report could not be saved.");
            } catch (Throwable reportingFailure) {
                Log.e("OpenGGF", "Could not save crash report", reportingFailure);
            }
        } finally {
            ui.post(routes::close);
            EngineServices.releaseProfilerOwnerThread();
            MainActivity target;
            synchronized (AndroidSession.class) {
                synchronized (this) {
                    target = activity;
                    ended = true;
                    events.clear();
                    release();
                }
                if (instance == this) instance = null;
            }
            gamepads.close();
            String message = failure;
            if (target != null) {
                ui.post(() -> {
                    if (activity() != target || target.isFinishing()) return;
                    if (message == null) target.finish();
                    else target.showCrash(message);
                });
            }
        }
    }
}
