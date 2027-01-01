package com.openggf.audio.smps;

/** A program's note range in a shared DAC bank. Native track and listener notes stay unchanged. */
public interface SmpsDacBank {
    int dacNoteOffset();

    static int offsetOf(AbstractSmpsData program) {
        return program instanceof SmpsDacBank bank ? bank.dacNoteOffset() : 0;
    }
}
