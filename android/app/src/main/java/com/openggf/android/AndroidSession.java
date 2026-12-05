package com.openggf.android;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import com.openggf.Engine;
import com.openggf.game.crash.CrashReport;
import com.openggf.game.crash.CrashReportFile;
import com.openggf.platform.HostWindow;

import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/** The process owns the engine. Activities supply replaceable surfaces and UI services. */
final class AndroidSession {
    record Drawable(Surface surface, HostWindow.Size size, HostWindow.Insets insets, double refresh, double pixelsPerMillimetre) {}

    private static AndroidSession instance;

    static AndroidSession get(Application application) {
        if (instance == null) instance = new AndroidSession(application);
        return instance;
    }

    final Handler ui = new Handler(Looper.getMainLooper());
    final AndroidHost host;
    final AndroidGamepads gamepads = new AndroidGamepads();
    final ConcurrentLinkedQueue<Consumer<HostWindow.Events>> events = new ConcurrentLinkedQueue<>();

    private MainActivity activity;
    private Drawable drawable;
    private Surface claimed;
    private boolean started;
    private volatile boolean ended;
    private String failure;
    private volatile double requestedRate;

    private AndroidSession(Application application) {
        host = new AndroidHost(this, application);
    }

    void attach(MainActivity next) {
        activity = next;
        if (failure != null) next.showCrash(failure);
    }

    void detach(MainActivity previous) {
        if (activity == previous) activity = null;
    }

    void withActivity(Consumer<MainActivity> command) {
        ui.post(() -> {
            if (activity != null) command.accept(activity);
        });
    }

    synchronized void publish(Drawable next) {
        drawable = next;
        notifyAll();
        if (!started) {
            started = true;
            new Thread(this::run, "OpenGGF engine").start();
        }
    }

    synchronized void withdraw(Surface surface) {
        if (drawable != null && drawable.surface() == surface) drawable = null;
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

    synchronized Drawable claim(boolean waitForSurface) {
        while (drawable == null && waitForSurface) {
            try {
                wait();
            } catch (InterruptedException interruption) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for the game surface", interruption);
            }
        }
        if (claimed != null) throw new IllegalStateException("Previous game surface still claimed");
        if (drawable != null) claimed = drawable.surface();
        return drawable;
    }

    synchronized Drawable current() { return drawable; }

    synchronized void release() {
        claimed = null;
        notifyAll();
    }

    void requestFrameRate(double hz) {
        requestedRate = hz;
        withActivity(current -> current.applyFrameRate(requestedRate));
    }

    double requestedRate() { return requestedRate; }

    private void run() {
        try {
            Engine.run(host);
            ui.post(() -> {
                if (instance == this) instance = null;
                if (activity != null) activity.finish();
            });
        } catch (Throwable fault) {
            Log.e("OpenGGF", "Engine stopped", fault);
            String detail = fault.toString();
            try {
                var report = CrashReport.capture(fault, Collections.emptyList());
                detail += CrashReportFile.write(report, host.storage().crashReports())
                        .map(Path::getFileName).map(name -> "\n\nReport saved in crash-reports/" + name)
                        .orElse("\n\nThe crash report could not be saved.");
            } catch (Throwable reportingFailure) {
                Log.e("OpenGGF", "Could not save crash report", reportingFailure);
            }
            String message = detail;
            ui.post(() -> {
                failure = message;
                if (activity != null) activity.showCrash(message);
            });
        } finally {
            ended = true;
            release();
        }
    }
}
