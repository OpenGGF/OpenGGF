package com.openggf.audio;

/** One envelope per movement type, shared by every remote performer. Time is in 60 Hz steps. */
final class MovementDucking {
    private static final double STEP_DB = 2;
    private static final double FLOOR_DB = -12;
    private static final int IDLE_STEPS = 6;
    private static final int RECOVERY_STEPS = 120;
    private long last;
    private double db;
    private boolean played;

    float trigger(long step) {
        if (played) {
            long idle = Math.max(0, step - last - IDLE_STEPS);
            double repeat = Math.max(FLOOR_DB, db - STEP_DB);
            db = repeat * (1 - Math.min(1.0, (double) idle / RECOVERY_STEPS));
        }
        last = step;
        played = true;
        return (float) Math.pow(10, db / 20);
    }
}
