package com.openggf.game.sonic3k;

import com.openggf.data.RomByteReader;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.sonic2.Sonic2PlayerArt;
import com.openggf.game.sonic2.Sonic2RomAddresses;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;

/** Presentation for earlier Sonic sheets with S3K moves. The host still owns control and progression. */
record BorrowedSuperSonic(SpriteAnimationSet scripts, byte[] cycle) {
    // PalCycle_SuperSonic.normal (s2.asm:3199-3221). fixBugs=0 skips the last
    // entry at $78. The fixed branch includes it. Six fade frames precede the loop.
    static final int CYCLE_END_FRAME = 0x78 / 8;
    static final int CYCLE_TIMER = 7;

    static BorrowedSuperSonic load(AbstractPlayableSprite player) {
        // Isolated runs (Time Attack and racing) retain their original animation state.
        if (!CrossGameFeatureInternalAccess.separateMoveArt(player)
                || !CrossGameFeatureInternalAccess.donatedArt(player)
                || !GameplayRunRouting.currentPolicy().teamSwitch()) return null;
        String donor = player.currentCrossGameFeatures().getDonorGameId();
        if (GameId.S1.code().equals(donor) || GameId.SCD.code().equals(donor)) {
            return new BorrowedSuperSonic(null, null);
        }
        if (!GameId.S2.code().equals(donor)) return null;
        try {
            // Obj01 uses the same mappings and DPLCs. SuperSonicAniData
            // (s2.asm:38773-38819) points into them, sharing the roll scripts.
            var reader = RomByteReader.fromRom(GameServices.rom().getSecondaryRom(donor));
            var scripts = new Sonic2PlayerArt(reader).loadSuperSonicAnimationSet();
            int start = Sonic2RomAddresses.address(reader, Sonic2Constants.CYCLING_PAL_SS_TRANSFORMATION_ADDR);
            return new BorrowedSuperSonic(scripts, reader.slice(start, Sonic2Constants.CYCLING_PAL_SS_TRANSFORMATION_LEN));
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not read Sonic 2 Super presentation", failure);
        }
    }

    byte[] sonic2Frame(int frame) {
        // PalCycle_SuperSonic (s2.asm:3131-3143) writes four words from Normal_palette+4.
        return cycle != null && frame >= 0 && frame < CYCLE_END_FRAME
                ? Arrays.copyOfRange(cycle, frame * 8, frame * 8 + 8) : null;
    }

    static byte[] expandHostRamp(byte[] host) {
        // PalCycle_SuperSonic (sonic3k.asm:4865-4875) runs light to dark.
        // All three earlier sheets run dark to light. For Hyper, and for S1/CD
        // which have no Super art, map both middle slots to the ROM midtone.
        return new byte[] {host[4], host[5], host[2], host[3], host[2], host[3], host[0], host[1]};
    }
}
