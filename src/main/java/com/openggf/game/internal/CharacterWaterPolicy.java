package com.openggf.game.internal;

import com.openggf.level.Palette;

/** Optional host rule for liquids that replace even a donor's own underwater colours. */
public interface CharacterWaterPolicy {
    /** A private character row for palette cycling, or null to keep the supplied row. */
    Palette replaceDonorWater(int zone, int act, Palette stageWater);
}
