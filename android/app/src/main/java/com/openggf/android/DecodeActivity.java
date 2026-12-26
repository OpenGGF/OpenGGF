package com.openggf.android;

import android.os.SystemClock;

/**
 * Codec decodes run one after another on the game thread while mods prepare their voice clips.
 * The UI thread reads this to show a spinner once a run of decodes has lasted about a second.
 */
final class DecodeActivity {
    private static final long SHOW_AFTER_MS = 1_000;
    private static final long GAP_MS = 400;
    private static int active;
    private static long streakStart;
    private static long lastEnd;

    private DecodeActivity() { }

    static synchronized void begin() {
        long now = SystemClock.elapsedRealtime();
        if (active == 0 && now - lastEnd > GAP_MS) streakStart = now;
        active++;
    }

    static synchronized void end() {
        active = Math.max(0, active - 1);
        lastEnd = SystemClock.elapsedRealtime();
    }

    /** True while a run of decodes (with short gaps between clips) has lasted over a second. */
    static synchronized boolean showSpinner() {
        long now = SystemClock.elapsedRealtime();
        boolean running = active > 0 || now - lastEnd <= GAP_MS;
        return running && now - streakStart >= SHOW_AFTER_MS;
    }
}
