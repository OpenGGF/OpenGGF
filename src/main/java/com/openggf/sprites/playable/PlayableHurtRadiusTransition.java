package com.openggf.sprites.playable;

import com.openggf.game.rules.GameRules;

final class PlayableHurtRadiusTransition {
    private PlayableHurtRadiusTransition() {
    }

    static void apply(AbstractPlayableSprite sprite) {
        apply(sprite, false);
    }

    /** KillSonic/KillCharacter use the floor reset, not the sidekick hurt policy. */
    static void applyDeath(AbstractPlayableSprite sprite) {
        apply(sprite, true);
    }

    private static void apply(AbstractPlayableSprite sprite, boolean death) {
        // Hurt_Sidekick (s2.asm:85629-85632), KillCharacter (s2.asm:85671-85677).
        PlayableNativeFloorReset.resetChain(sprite);
        // Kill_Character calls Player_TouchFloor, which dispatches to Knux_TouchFloor
        // (sonic3k.asm:21172-21185,24375-24379,32869-32907). KiS2 KillCharacter
        // calls Sonic_ResetOnFloor_Part2 (docs/kis2disasm/s2.asm:88972-88982,40963-41016).
        if (death && sprite.getSecondaryAbility() == SecondaryAbility.GLIDE && sprite.getDoubleJumpFlag() == 3) {
            sprite.setDoubleJumpFlag(0);
        }
        boolean wasRolling = sprite.getRolling();
        // HurtPlayer and KillPlayer call Player_ResetOnFloor while still curled.
        // Use the ordinary queue so the simultaneous hurt sound can replace the stop.
        if (wasRolling && !com.openggf.game.CrossGameFeatureProvider.isActive()) {
            PlayerAbilityAudio.nativeRollStop(sprite, sprite.currentAudioManager());
        }
        int nativeXBeforeRadiusChange = sprite.getCentreX();
        int nativeYBeforeRadiusChange = sprite.getCentreY();
        int oldYRadius = sprite.getYRadius();
        sprite.setRolling(false);
        if (wasRolling) {
            sprite.setCentreXPreserveSubpixel((short) nativeXBeforeRadiusChange);
        }
        GameRules rules = sprite.getGameRules();
        boolean usesCurrentRadiusDelta = rules != null
                && rules.playerMovement() != null
                && rules.playerMovement().landing().landingRollClearUsesCurrentYRadiusDelta();
        boolean restoresSplitSidekickRadii = !(PlayableArchetype.isTails(sprite))
                || rules == null || rules.sidekickCpu() == null
                || rules.sidekickCpu().sidekickHurtRestoresRadiiWithoutRoll();
        // S1/S2 reset radii only in the ball branch. S3K Player_TouchFloor
        // restores default radii before that test, including Tails and Knuckles.
        if (death ? wasRolling || usesCurrentRadiusDelta : restoresSplitSidekickRadii) {
            sprite.applyStandingRadii(false);
        }
        if (wasRolling) {
            if (usesCurrentRadiusDelta) {
                int radiusDelta = oldYRadius - sprite.getStandYRadius();
                var gameState = sprite.currentGameStateOrNull();
                if (gameState != null && gameState.isReverseGravityActive()) {
                    radiusDelta = -radiusDelta;
                }
                int anglePlusQuarterTurn = ((sprite.getAngle() & 0xFF) + 0x40) & 0xFF;
                if ((anglePlusQuarterTurn & 0x80) != 0) {
                    radiusDelta = -radiusDelta;
                }
                sprite.setCentreYPreserveSubpixel((short) (nativeYBeforeRadiusChange + radiusDelta));
            } else {
                sprite.setY((short) (sprite.getY() - sprite.getRollHeightAdjustment()));
            }
        }
    }
}
