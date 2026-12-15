package com.openggf.game.internal;

/** Production owner for a ROM-backed special-stage setup and its first native wait. */
public interface NativeSpecialStageStartup {
    enum Phase { NONE, MASKED_SETUP, FIRST_WAIT }

    void installSpecialStageStartupAdmission(NativeLevelLoadPhaseAdmission admission);

    Phase startupPhase();

    void continueMaskedSetup();

    /**
     * Admits the observed tail of the completed first wait. The caller owns
     * the ordinary first service and any independently admitted routine-zero service.
     */
    boolean completeFirstWait();
}
