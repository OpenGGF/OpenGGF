package com.openggf.game.sonic3k.events;

import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.rules.GameRules;
import com.openggf.game.sonic3k.objects.FbzMovingSqueezeTraversal;
import com.openggf.game.sonic3k.runtime.FbzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.FbzZoneRuntimeState.S1DonationSqueezeAssistState;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;

/**
 * S1-donation-only compatibility for FBZ2's rising-car squeeze.
 *
 * <p>The locked-on route releases a {@code $0800} rightward spindash while
 * riding the authored elevator car beneath a normal Obj28 full solid. Sonic 1
 * donation deliberately removes spindash. The runtime adapter therefore lets
 * an ordinary rightward roll receive the same one-shot speed floor, but only
 * when exact live object geometry proves that the native floor clears the
 * squeeze and the donor's current speed does not.
 */
final class FbzS1DonationSqueezeAssist {
    static final int NATIVE_SPINDASH_RELEASE_SPEED = 0x0800;

    private FbzS1DonationSqueezeAssist() {
    }

    /** Applies the S1-only rule to P1 after the live object pass. */
    static void applyToMainPlayer(AbstractPlayableSprite player,
                                  FbzZoneRuntimeState runtime,
                                  ObjectManager objects) {
        if (player == null || runtime == null || objects == null
                || player.getDead() || player.isHurt()) {
            return;
        }
        GameRules rules = player.getGameRules();
        if (rules == null || rules.playerCapability() == null) return;

        var state = runtime.s1DonationSqueezeAssistState();
        // CONSUMED rearming depends only on the same exact live episode search,
        // even after donor, capability, input or speed changes.
        if (state == S1DonationSqueezeAssistState.CONSUMED) {
            if (FbzMovingSqueezeTraversal.findEpisode(objects, player).isEmpty()) {
                runtime.setS1DonationSqueezeAssistState(S1DonationSqueezeAssistState.ARMED);
            }
            return;
        }
        boolean donationActive = CrossGameFeatureProvider.isActive();
        boolean spindashEnabled = rules.playerCapability().spindashEnabled()
                || rules.playerCapability().timedChargeMoves();
        boolean ordinaryRightDownRolling = !player.getAir()
                && player.getRolling() && !player.getSpindash()
                && player.isRightPressed() && player.isDownPressed();
        int currentSpeed = player.getGSpeed();
        // These ARMED cases cannot apply a floor. Nonpositive speed also makes
        // exact episode discovery empty; the native floor is an exclusive ceiling.
        if (!donationActive || spindashEnabled || !ordinaryRightDownRolling
                || currentSpeed <= 0 || currentSpeed >= NATIVE_SPINDASH_RELEASE_SPEED) {
            return;
        }
        var projected = FbzMovingSqueezeTraversal.findProjectedEpisode(objects, player);
        boolean beforeLaunchFrontier = projected
                .map(value -> FbzMovingSqueezeTraversal.beforeLaunchFrontier(value.episode(), player))
                .orElse(false);
        Decision decision = resolve(state, donationActive, spindashEnabled,
                projected.isPresent(), ordinaryRightDownRolling, beforeLaunchFrontier,
                projected.map(value -> value.current().clears()).orElse(false),
                projected.map(value -> value.nativeFloor().clears()).orElse(false), currentSpeed);
        if (decision.nextState() != runtime.s1DonationSqueezeAssistState()) {
            runtime.setS1DonationSqueezeAssistState(decision.nextState());
        }
        if (decision.groundSpeed() != currentSpeed) {
            player.setGSpeed((short) decision.groundSpeed());
        }
    }

    static boolean isFullSolidGapSafe(int gap, int defaultYRadius,
                                      int currentYRadius) {
        // Locked-on SolidObject_cont loc_1DFD6: the +4 overlap bias means
        // contact remains live while gap < default_y_radius+y_radius-4.
        return gap >= defaultYRadius + currentYRadius - 4;
    }

    static Decision resolve(S1DonationSqueezeAssistState state,
                            boolean donationActive, boolean spindashEnabled,
                            boolean exactEpisodeActive,
                            boolean ordinaryRightDownRolling,
                            boolean beforeLaunchFrontier,
                            boolean currentProjectionSafe,
                            boolean nativeFloorProjectionSafe,
                            int groundSpeed) {
        Objects.requireNonNull(state, "state");
        if (state == S1DonationSqueezeAssistState.CONSUMED) {
            return new Decision(groundSpeed, exactEpisodeActive
                    ? S1DonationSqueezeAssistState.CONSUMED
                    : S1DonationSqueezeAssistState.ARMED);
        }
        boolean eligible = donationActive && !spindashEnabled
                && exactEpisodeActive && ordinaryRightDownRolling
                && beforeLaunchFrontier
                && !currentProjectionSafe && nativeFloorProjectionSafe;
        if (!eligible || groundSpeed >= NATIVE_SPINDASH_RELEASE_SPEED) {
            return new Decision(groundSpeed, S1DonationSqueezeAssistState.ARMED);
        }
        return new Decision(NATIVE_SPINDASH_RELEASE_SPEED,
                S1DonationSqueezeAssistState.CONSUMED);
    }

    record Decision(int groundSpeed, S1DonationSqueezeAssistState nextState) {
        Decision {
            Objects.requireNonNull(nextState, "nextState");
        }
    }
}
