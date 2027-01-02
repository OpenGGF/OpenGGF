package com.openggf.game.rules;

import com.openggf.game.DonorCapabilities;

/**
 * Rule-level composition helpers.
 *
 * <p>{@link #withPlayerRules} and {@link #withPlayerAndCameraRules} define a stock
 * game's rules from a base game's constants (KiS2 over Sonic 2, Sonic CD over
 * Sonic 1); they are not cross-game donation, and a guard limits their callers to
 * the stock rule factories. Donation goes through
 * {@link CrossGamePolicyComposer#donatePlayerCapabilities}; {@link #compose} is its
 * rule-level implementation with the same capability-only contract, and a guard
 * limits its production caller to that composer.
 */
public final class CrossGameRuleComposer {

    private CrossGameRuleComposer() {
    }

    /**
     * Copies {@code base} with its movement, interaction, collision and ring
     * policies replaced. Game patches use this to express shipped rule differences
     * (for example the lock-on program's landing form) without positional
     * construction outside the owned rule factories.
     */
    public static GameRules withPlayerRules(GameRules base, PlayerMovementRules playerMovement,
            ObjectInteractionRules objectInteraction, CollisionRules collision, RingRules ring) {
        return withPlayerRules(base, playerMovement, objectInteraction, collision, ring,
                base == null ? null : base.playerCapability());
    }

    public static GameRules withPlayerRules(GameRules base, PlayerMovementRules playerMovement,
            ObjectInteractionRules objectInteraction, CollisionRules collision, RingRules ring,
            PlayerCapabilityRules playerCapability) {
        if (base == null) {
            throw new IllegalArgumentException("Base GameRules are required");
        }
        if (playerMovement == null || objectInteraction == null || collision == null
                || ring == null || playerCapability == null) {
            throw new IllegalArgumentException("Replacement rules are required");
        }
        return new GameRules(
                playerMovement,
                playerCapability,
                collision,
                base.playerAnimation(),
                base.camera(),
                ring,
                objectInteraction,
                base.sidekickCpu(),
                base.powerUp(),
                base.drowningBubble(),
                base.dynamicArtDmaService(),
                base.paletteWhiteFade());
    }

    /**
     * Copies {@code base} with its player movement, capability, animation and camera
     * policies replaced and every other group kept. A game whose routines are another
     * game's with routine-level differences (Sonic CD over Sonic 1) uses this instead
     * of positional construction outside the owned rule factories.
     */
    public static GameRules withPlayerAndCameraRules(GameRules base, PlayerMovementRules playerMovement,
            PlayerCapabilityRules playerCapability, PlayerAnimationRules playerAnimation, CameraRules camera) {
        if (base == null) {
            throw new IllegalArgumentException("Base GameRules are required");
        }
        if (playerMovement == null || playerCapability == null || playerAnimation == null || camera == null) {
            throw new IllegalArgumentException("Replacement rules are required");
        }
        return new GameRules(
                playerMovement,
                playerCapability,
                base.collision(),
                playerAnimation,
                camera,
                base.ring(),
                base.objectInteraction(),
                base.sidekickCpu(),
                base.powerUp(),
                base.drowningBubble(),
                base.dynamicArtDmaService(),
                base.paletteWhiteFade());
    }

    // A custom choice replaces the entire charge model (including a timed host's peel-out).
    // The legacy preset below deliberately retains the timed host's standing input routine.
    static GameRules composeSelected(GameRules host, GameRules moves, GameRules charge, GameRules shield,
                                     GameRules groundSpeed, GameRules airSpeed, GameRules steering) {
        var base = host.playerCapability();
        var abilities = moves.playerCapability();
        var dash = charge.playerCapability();
        var capability = moves == host && charge == host && shield == host ? base : new PlayerCapabilityRules(
                dash.spindashEnabled(), dash.spindashSpeedTable(), abilities.elementalShieldsEnabled(),
                shield.playerCapability().instaShieldEnabled(), abilities.tailsFlightEnabled(),
                base.jumpRepressClearsRollJumpBeforeAbility(), abilities.lightningShieldEnabled(),
                dash.superSpindashSpeedTable(), abilities.glideAttacksEnabled(), dash.timedChargeMoves(),
                base.rollEntryRaisesForwardSpeedToMinimum());
        var movement = selectMovement(host.playerMovement(), groundSpeed.playerMovement().inputAlwaysCapsGroundSpeed(),
                airSpeed.playerMovement().air().airSuperspeedPreserved(),
                steering.playerMovement().air().rollJumpKeepsAirControl());
        return new GameRules(movement, capability, host.collision(), host.playerAnimation(), host.camera(),
                host.ring(), host.objectInteraction(), host.sidekickCpu(), host.powerUp(), host.drowningBubble(),
                host.dynamicArtDmaService(), host.paletteWhiteFade());
    }

    static GameRules carryMoves(GameRules host, GameRules moves) {
        var move = moves.playerMovement();
        var movement = new PlayerMovementRules(move.fixedAnglePosThreshold(), move.inputAlwaysCapsGroundSpeed(),
                move.angleDiffCardinalSnap(), move.groundPose(), move.air(), move.slopeResistStartsFromRest(),
                move.slopeRepelChecksOnObject(), move.slopeRepelUsesS3kSlipKick(), move.landing(),
                host.playerMovement().levelBoundary(), move.rollingJumpPinballGateRequiresSpindashFlag(),
                move.rollStopsBelowMinimumSpeed(), move.rollControlledDecelUsesEffectiveDecelQuarter(),
                move.controlLockLatchesLogicalInput(), move.hurtRoutineLatchesLogicalInput(),
                move.waterExitBoostSkipsFastUpwardVelocity(), move.slopeResistAppliesAtZeroInertia(),
                move.tailsRollSpeedUsesEffectiveDecelQuarter(), move.waterVelocityChangeGatedByObjectControl(),
                move.poweredRollFriction());
        return withPlayerRules(host, movement, host.objectInteraction(), host.collision(), host.ring(),
                moves.playerCapability());
    }

    private static PlayerMovementRules selectMovement(PlayerMovementRules host, boolean cap,
                                                       boolean preserveAir, boolean steer) {
        var air = host.air();
        if (preserveAir != air.airSuperspeedPreserved() || steer != air.rollJumpKeepsAirControl()) {
            air = new PlayerAirMovementRules(preserveAir, air.glideRestoresStandingRadiiAfterCollision(),
                    air.idleWallClimbChecksFloor(), air.airAbilityAcceptsOverlappingJumpPress(),
                    air.glideFloorContactPrecedesWallGrab(), steer, air.fallSpeedCap(), air.rollJumpKeepsRollRadii());
        }
        if (cap == host.inputAlwaysCapsGroundSpeed() && air == host.air()) return host;
        return new PlayerMovementRules(host.fixedAnglePosThreshold(), cap, host.angleDiffCardinalSnap(),
                host.groundPose(), air, host.slopeResistStartsFromRest(), host.slopeRepelChecksOnObject(),
                host.slopeRepelUsesS3kSlipKick(), host.landing(), host.levelBoundary(),
                host.rollingJumpPinballGateRequiresSpindashFlag(), host.rollStopsBelowMinimumSpeed(),
                host.rollControlledDecelUsesEffectiveDecelQuarter(), host.controlLockLatchesLogicalInput(),
                host.hurtRoutineLatchesLogicalInput(), host.waterExitBoostSkipsFastUpwardVelocity(),
                host.slopeResistAppliesAtZeroInertia(), host.tailsRollSpeedUsesEffectiveDecelQuarter(),
                host.waterVelocityChangeGatedByObjectControl(), host.poweredRollFriction());
    }

    public static GameRules compose(GameRules host, GameRules donor, DonorCapabilities donorCapabilities) {
        if (host == null) {
            throw new IllegalArgumentException("Host GameRules are required");
        }
        if (donor == null) {
            throw new IllegalArgumentException("Donor GameRules are required");
        }
        if (donorCapabilities == null) {
            return host;
        }

        PlayerCapabilityRules hostCapability = host.playerCapability();
        PlayerCapabilityRules donorCapability = donor.playerCapability();
        boolean donatesTimedDash = donorCapabilities.hasSpindash() && donorCapability.timedChargeMoves();
        boolean donatesRevDash = donorCapabilities.hasSpindash() && !donatesTimedDash;
        short[] spindashSpeedTable = donatesRevDash ? donorCapability.spindashSpeedTable() : null;
        PlayerCapabilityRules hybridCapability = new PlayerCapabilityRules(
                donatesRevDash,
                spindashSpeedTable,
                donorCapabilities.hasElementalShields(),
                donorCapabilities.hasInstaShield(),
                donorCapabilities.hasTailsFlight(),
                hostCapability.jumpRepressClearsRollJumpBeforeAbility(),
                donorCapabilities.hasElementalShields(),
                hostCapability.superSpindashSpeedTable(),
                hostCapability.glideAttacksEnabled()
                        || (donorCapability.glideAttacksEnabled()
                        && donorCapabilities.getPlayableCharacters().contains(com.openggf.game.PlayerCharacter.KNUCKLES)),
                // A timed donor brings its charge moves. A timed host keeps its standing
                // tail and peel-out available with any donor, including those without a dash.
                hostCapability.timedChargeMoves() || donatesTimedDash,
                hostCapability.rollEntryRaisesForwardSpeedToMinimum());

        return new GameRules(
                host.playerMovement(),
                hybridCapability,
                host.collision(),
                host.playerAnimation(),
                host.camera(),
                host.ring(),
                host.objectInteraction(),
                host.sidekickCpu(),
                host.powerUp(),
                host.drowningBubble(),
                host.dynamicArtDmaService(),
                host.paletteWhiteFade());
    }
}
