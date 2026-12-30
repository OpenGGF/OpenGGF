package com.openggf.android;

import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntConsumer;

/** The hub and game have separate PCM queues but play under one host's audio focus. */
final class AndroidAudioFocus {
    interface SystemFocus {
        boolean request(IntConsumer listener);
        void abandon();
    }

    private final SystemFocus system;
    private final Set<Runnable> streams = new HashSet<>();
    private volatile boolean granted;
    private boolean suspended;
    private boolean requested;
    private volatile Runnable recovery;
    private int routeChange;
    private int generation;

    AndroidAudioFocus(AudioManager manager, Handler handler, AudioAttributes attributes) {
        this(new SystemFocus() {
            private AudioFocusRequest request;

            @Override public boolean request(IntConsumer listener) {
                request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attributes)
                        .setWillPauseWhenDucked(false)
                        .setOnAudioFocusChangeListener(listener::accept, handler)
                        .build();
                return manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }

            @Override public void abandon() {
                manager.abandonAudioFocusRequest(request);
                request = null;
            }
        });
    }

    AndroidAudioFocus(SystemFocus system) {
        this.system = system;
    }

    boolean canPlay() { return granted; }

    synchronized void start(Runnable interrupt) {
        // A preview may finish opening after a disconnect. Only a new user gesture,
        // a private output or app resume can allow the streams to play again.
        if (streams.add(interrupt) && !requested && !suspended && recovery == null) request();
    }

    void noisyRoute() {
        Runnable[] active;
        synchronized (this) {
            int change = ++routeChange;
            recovery = () -> recover(change);
            abandon();
            active = streams.toArray(new Runnable[0]);
        }
        for (var interrupt : active) interrupt.run();
    }

    Runnable recovery() { return recovery; }

    void controlPressed() {
        var pending = recovery;
        if (pending != null) pending.run();
    }

    private synchronized void recover(int change) {
        if (recovery == null || change != routeChange || suspended) return;
        if (!streams.isEmpty()) {
            request();
            if (!granted) {
                abandon();
                return;
            }
        }
        recovery = null;
    }

    synchronized void stop(Runnable interrupt) {
        if (streams.remove(interrupt) && streams.isEmpty()) abandon();
    }

    void suspend() {
        Runnable[] remaining;
        synchronized (this) {
            if (suspended) return;
            suspended = true;
            abandon();
            remaining = streams.toArray(new Runnable[0]);
        }
        for (var interrupt : remaining) interrupt.run();
    }

    synchronized void resume(Runnable atResume) {
        if (!suspended) return;
        suspended = false;
        if (atResume != null) atResume.run();
        else if (recovery == null && !streams.isEmpty()) request();
    }

    private void request() {
        int current = generation;
        requested = true;
        granted = system.request(change -> changed(current, change));
    }

    private void abandon() {
        if (!requested) return;
        generation++;
        granted = requested = false;
        system.abandon();
    }

    private void changed(int current, int change) {
        Runnable[] active;
        synchronized (this) {
            if (generation != current || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) return;
            granted = change == AudioManager.AUDIOFOCUS_GAIN;
            if (granted) return;
            active = streams.toArray(new Runnable[0]);
        }
        // Device calls take their track lock before entering this group. Never reverse that order.
        for (var interrupt : active) interrupt.run();
    }
}
