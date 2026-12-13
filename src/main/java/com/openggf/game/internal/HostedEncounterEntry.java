package com.openggf.game.internal;

/**
 * Optional zone event capability for a hosted encounter which starts partway
 * through an act. Restore the results of earlier terrain and boundary events
 * before the first draw. The normal player and camera gates still start combat.
 * A prepared entry runs on the loader thread with the destination world bound.
 */
public interface HostedEncounterEntry {
    void prepareEncounterEntry(int apparentAct, int centreX, int centreY);
}
