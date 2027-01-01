package com.openggf.graphics;

import java.util.function.LongSupplier;

import static com.openggf.platform.gl.GL.*;

/**
 * Times what the graphics chip does. It waits until the chip is idle before and after, which holds the game up, so use
 * it for a picture now and then. Timer queries wouldn't do that, but the drivers of some phones crash on them.
 */
public final class GpuStopwatch {
    private static final int GL_SYNC_FLUSH_COMMANDS_BIT = 1;

    private GpuStopwatch() { }

    /**
     * @param seconds     how long the chip was busy
     * @param heldUpNanos how long the game waited for it
     */
    public record Reading(double seconds, long heldUpNanos) { }

    public static Reading time(LongSupplier nanoseconds, Runnable drawing) {
        long asked = nanoseconds.getAsLong();
        awaitIdle();
        long begun = nanoseconds.getAsLong();
        drawing.run();
        long told = nanoseconds.getAsLong();
        awaitIdle();
        long done = nanoseconds.getAsLong();
        // The chip began somewhere between the first command and the last.
        return new Reading((done - (begun + told) / 2.0) / 1e9, begun - asked + done - told);
    }

    /** Some drivers only pretend to finish. They all have to keep a promise like this one. */
    private static void awaitIdle() {
        long done = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        glClientWaitSync(done, GL_SYNC_FLUSH_COMMANDS_BIT, 1_000_000_000L);
        glDeleteSync(done);
    }
}
