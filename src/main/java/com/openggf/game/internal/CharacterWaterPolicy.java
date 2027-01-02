package com.openggf.game.internal;

import com.openggf.game.WaterDataProvider;
import com.openggf.level.Palette;

/** Host rules for matching character colours independently of the current leader. */
public interface CharacterWaterPolicy {
    /** The provider paired with the host's stock Sonic line, before any game patch. */
    WaterDataProvider stockWaterProvider();

    /** A private character row for palette cycling, or null to keep the supplied row. */
    Palette replaceDonorWater(int zone, int act, String donorGameId, Palette sonicWater);
}
