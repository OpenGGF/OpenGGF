package com.openggf.sprites.playable;

import com.openggf.game.session.GameplayRunRouting;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

/**
 * A scene declares which existing control write takes the player out of play.
 * Its ordinary release ends that ownership. A tube, hurt lock or scripted
 * input by itself says nothing about whether a scene is running.
 */
public final class CutsceneControl {
    private CutsceneControl() {}

    static final int INPUT = 1;
    static final int OBJECT = 2;

    public static void lockInput(AbstractPlayableSprite player) {
        begin(player, INPUT);
        player.setControlLocked(true);
    }

    /** For owners that queue the pad lock or publish their own logical word. */
    public static void takingInput(AbstractPlayableSprite player) {
        begin(player, INPUT);
    }

    /** Declare before writing the scene's object control and pose. */
    public static void takingMovement(AbstractPlayableSprite player) {
        begin(player, OBJECT);
    }

    public static boolean active(AbstractPlayableSprite player) {
        if (player.controller.cutsceneControl != 0) return true;
        var sprites = player.currentSpriteManagerOrNull();
        var leader = sprites == null ? null : sprites.getMainPlayable();
        return leader != null && leader.controller.cutsceneControl != 0;
    }

    private static void begin(AbstractPlayableSprite player, int owner) {
        if ((player.controller.cutsceneControl & owner) != 0) return;
        var level = player.currentLevelManagerIfAvailable();
        var objects = level == null ? null : level.getObjectManager();
        var services = objects == null ? null : objects.getObjectServices();
        if (services != null && GameplayRunRouting.usesOriginalCutsceneBehaviour(services)) return;

        // Reverting a transformation can release its movement lock. Do it
        // before the scene installs its own lock, even on the very first tick.
        var sprites = player.currentSpriteManagerOrNull();
        cancelAbilities(player, true);
        if (sprites != null && sprites.getMainPlayable() == player) {
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                if (member != player) cancelAbilities(member, false);
            }
        }
        player.controller.cutsceneControl |= owner;
    }

    private static void cancelAbilities(AbstractPlayableSprite player, boolean takingControl) {
        PlayerAbilityAudio.stopRoll(player);
        var form = player.getSuperStateController();
        if (form != null) form.revertWithTeam();
        // Heroes can grant invincibility to a teammate without a form.
        if (player.isSuperSonic()) player.setSuperSonic(false);
        // A locked follower may still have its own player dispatch before the
        // scene poses it (Check_TailsEndPose, sonic3k.asm:182015-182035).
        // Let that dispatch finish the charge pose without launching.
        if (takingControl || !player.isControlLocked() || !player.getSpindash()) {
            SpinDashState.cancelCharge(player);
        }
        var carry = player.getTailsCarryController();
        if (carry.getContext() == TailsCarryController.CarryContext.MANUAL) carry.clearAndReleaseMain();
        if (player.getDoubleJumpFlag() != 0 && !carry.isCarryingMainCharacter()) {
            if (player.getSecondaryAbility() == SecondaryAbility.GLIDE) {
                player.setAbilityMappingFrameControl(false);
                player.setForcedAnimationId(-1);
            }
            player.setDoubleJumpFlag(0);
            player.setDoubleJumpProperty((byte) 0);
        }
    }
}
