package com.openggf.game.sonic3k.objects;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.events.S3kIczEventWriteSupport;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.List;

/** Obj_LevelIntroICZ1Tails (sonic3k.asm:77367-77422). */
public final class IczTailsIntroInstance extends AbstractObjectInstance implements SpawnRewindRecreatable {
    private final PlayerControlOwners visualControlOwners = new PlayerControlOwners();
    private int holdFrames = -1;

    public IczTailsIntroInstance(ObjectSpawn spawn) {
        super(spawn, "ICZ1TailsIntro");
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // The intro draws through Tails' existing playable art owner.
    }

    @Override
    public boolean isPersistent() {
        // The fixed-slot controller has no world position. Only loc_39BEE
        // (sonic3k.asm:77399-77418) retires it.
        return true;
    }

    @Override
    public void releasePlayersForVisualDirection() {
        for (AbstractPlayableSprite player : visualControlOwners.players()) {
            if (holdFrames > 0) {
                ObjectControlState.none().applyTo(player);
                player.setObjectMappingFrameControl(false);
            }
            player.setControlLocked(false);
        }
        visualControlOwners.clear();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = services().spriteManager().getMainPlayable();
        if (player == null) {
            return;
        }
        if (holdFrames < 0) {
            player.setXSpeed((short) 0x800);
            player.setYSpeed((short) 0x480);
            player.setGSpeed((short) 0x800);
            player.setAir(true);
            player.setJumping(false);
            player.applyCustomRadii(7, 14);
            player.setRollingFlagPreserveRadii(true);
            player.setAnimationId(2);
            holdFrames = 30;
        }
        CutsceneControl.takingInput(player);
        if (holdFrames > 0 && visualControlOwners.isEmpty()) {
            // A suspended controller can return before its native hold expires.
            ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(player);
            player.setObjectMappingFrameControl(true);
        }

        visualControlOwners.acquire(player).setControlLocked(true);
        player.clearLogicalInputState();
        if (holdFrames > 0) {
            if (--holdFrames > 0) {
                return;
            }
            // loc_39BDE releases object_control but keeps Ctrl_1 locked.
            ObjectControlState.none().applyTo(player);
            player.setObjectMappingFrameControl(false);
        }

        // loc_39BEE runs on the expiry dispatch and after each subsequent
        // player slot until Tails reaches the wall.
        if ((player.getCentreX() & 0xFFFF) < 0x38F0) {
            return;
        }
        player.setAir(true);
        player.setXSpeed((short) -0x200);
        player.setYSpeed((short) -0x400);
        player.setAnimationId(com.openggf.game.sonic3k.constants.Sonic3kAnimationIds.HURT_INTRO);
        visualControlOwners.relinquish(player).setControlLocked(false);
        services().camera().setMinY((short) -0x100);
        S3kIczEventWriteSupport.triggerScreenShake(services(), 0x14);
        services().playSfx(Sonic3kSfx.CRASH.id);
        ObjectLifetimeOps.deleteNoRespawn(this);
    }
}
