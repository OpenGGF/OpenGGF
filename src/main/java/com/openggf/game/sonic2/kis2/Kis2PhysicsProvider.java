package com.openggf.game.sonic2.kis2;

import com.openggf.game.PhysicsModifiers;
import com.openggf.game.PhysicsProfile;
import com.openggf.game.PhysicsProvider;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Physics for the Knuckles in Sonic 2 lock-on patch
 * ({@code docs/kis2/BRANCH_DIFFS.md} §Physics constants).
 *
 * <p>Knuckles receives {@link Kis2Physics#KNUCKLES}; every other character
 * code falls through to the stock Sonic 2 profiles. Stateless per call: it
 * does not copy {@code Sonic3kPhysicsProvider}'s last-character caching.
 */
public final class Kis2PhysicsProvider implements PhysicsProvider, com.openggf.game.internal.PlayerStageRoutines {
    private final java.util.function.BooleanSupplier demoMode;

    public Kis2PhysicsProvider() {
        this(() -> false);
    }

    Kis2PhysicsProvider(java.util.function.BooleanSupplier demoMode) {
        this.demoMode = demoMode;
    }

    @Override
    public boolean locksCameraOnDeadPlayerDispatch() {
        // KiS2 keeps CheckGameOver's Scroll_lock write in Obj01_Dead
        // (docs/kis2disasm/s2.asm:41117-41139).
        return true;
    }

    @Override
    public int jumpImpulse(com.openggf.sprites.playable.AbstractPlayableSprite player, int impulse) {
        // KiS2 c336fede Sonic_Jump :39968-39980 adds $80 even underwater.
        return demoMode.getAsBoolean() ? impulse + 0x80 : impulse;
    }

    @Override
    public boolean allowsMidairAbility(com.openggf.sprites.playable.AbstractPlayableSprite player) {
        // KiS2 c336fede Sonic_CheckGoSuper :40086-40095 skips both Glide and Super.
        return !demoMode.getAsBoolean();
    }

    @Override
    public boolean allowsGlideMovement(AbstractPlayableSprite player) {
        // Obj01_Modes (docs/kis2disasm/s2.asm:37853-37889) selects the status mode
        // first. Only Obj01_MdAir tests double_jump_flag (38126-38135). Obj01_MdJump
        // (39042-39053) runs ordinary air control even after Obj84 forces a roll.
        return player.getAir() && !player.getRolling();
    }

    @Override
    public boolean wallGrabLedgeUsesTopSolidity() {
        // Knuckles_BeginClimb.checkFloorCommon calls ChkFloorEdge_Part3
        // (docs/kis2disasm/s2.asm:38327-38338, 47293-47307), which reloads d5.
        return true;
    }

    @Override
    public boolean alwaysCapsAirSpeed(com.openggf.sprites.playable.AbstractPlayableSprite player) {
        // KiS2 c336fede Sonic_ChgJumpDir :39763-39796 retains the stock cap in demos.
        return demoMode.getAsBoolean();
    }

    @Override
    public boolean fallFromGlideUsesGlideProbes() {
        // KiS2 c336fede Knuckles_FallingFromGlide, s2.asm lines 38362–38377.
        return true;
    }

    @Override
    public boolean playsGlideFallLandingSound() {
        // Knuckles_FallingFromGlide goes directly to the floor reset
        // without the S3K sound request (docs/kis2disasm/s2.asm:38362-38406).
        return false;
    }

    @Override
    public boolean clearRollingOnTerrainLanding(AbstractPlayableSprite player) {
        // KiS2 c336fede Sonic_ResetOnFloor_Part2, s2.asm lines 40963–40995.
        // gameRevision=3 uses the previous radius, with no angle test.
        int centreX = player.getCentreX();
        int centreY = player.getCentreY();
        int radiusDelta = (byte) (player.getYRadius() - player.getStandYRadius());
        player.setRolling(false);
        NativePositionOps.writeXPosPreserveSubpixel(player, centreX);
        NativePositionOps.writeYPosPreserveSubpixel(player, centreY + radiusDelta);
        return true;
    }

    @Override
    public PhysicsProfile getProfile(String characterType) {
        if ("knuckles".equalsIgnoreCase(characterType)) {
            return Kis2Physics.KNUCKLES;
        }
        if ("tails".equalsIgnoreCase(characterType)) {
            return PhysicsProfile.SONIC_2_TAILS;
        }
        return PhysicsProfile.SONIC_2_SONIC;
    }

    /**
     * KiS2 {@code Sonic_Jump}: {@code move.w #$300,d2} when underwater. The
     * lock-on program has exactly one player object, so the modifiers are
     * module-wide; a configured sidekick (an engine-only divergence) shares
     * them.
     */
    @Override
    public PhysicsModifiers getModifiers() {
        return PhysicsModifiers.KNUCKLES;
    }
}
