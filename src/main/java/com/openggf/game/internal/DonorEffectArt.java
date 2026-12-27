package com.openggf.game.internal;

import com.openggf.data.Rom;
import com.openggf.game.ObjectArtProvider;
import com.openggf.sprites.render.ShieldPatternBanks;

import java.io.IOException;

/** Donor effects decoded independently of the host level's object sheets and pattern queues. */
public interface DonorEffectArt {
    ObjectArtProvider loadEffectArt(Rom rom, ShieldPatternBanks shieldBanks) throws IOException;
}
