package com.openggf.platform;

/**
 * A one-time step that lets the device prepare the game's code before play. Only a host whose
 * system skipped that work offers it.
 */
public interface SpeedSetup {
    /** How the latest attempt stands. Everything after {@link #WORKING} means nothing was changed. */
    enum Step { IDLE, WORKING, NOT_ALLOWED, CANCELLED, BLOCKED, NO_SPACE, FAILED }

    /** Whether this device still needs the step. Cheap enough to ask on every frame. */
    boolean available();

    /** Whether to offer it without being asked. Never again for the same version once the player answered. */
    boolean askNow();

    /** Remembers "no", so the offer never opens by itself again. */
    void decline();

    /** Remembers "yes" and starts. Success closes the program. */
    void start();

    /** Gives up an attempt. Does nothing once the system has it: {@link #step} stays {@code WORKING}. */
    void cancel();

    Step step();

    /** The host's step while the device needs it, otherwise null. */
    static SpeedSetup offered() {
        var host = PlatformRuntime.host();
        var setup = host == null ? null : host.speedSetup();
        return setup != null && setup.available() ? setup : null;
    }
}
