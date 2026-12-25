package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import java.util.List;

/**
 * {@code loc_863C0} / {@code loc_863D6} (sonic3k.asm:181445-181463) issue
 * the positive P2 lock once, clear its logical input while locked, and
 * clear its raw input and delete when another routine unlocks P2.
 * Engine-only extra sidekicks receive the same safety lock but never
 * control the helper's lifetime.
 */
public final class S3kNativeP2LockInstance extends AbstractObjectInstance
        implements ZeroArgRewindRecreatable {

    private final PlayerControlOwners directedControlPlayers =
            new PlayerControlOwners();

    private boolean lockIssued;
    // Captured with the other live scalars so zero-argument recreation preserves the caller's scope.
    private boolean includeExtraSidekicks = true;

    public S3kNativeP2LockInstance() {
        super(new ObjectSpawn(0, 0, 0, 0, 0, false, 0), "S3kNativeP2Lock");
    }

    public static S3kNativeP2LockInstance forNativeSidekick() {
        var helper = new S3kNativeP2LockInstance();
        helper.includeExtraSidekicks = false;
        return helper;
    }

    @Override public void update(int vIntRunCount, PlayableEntity player) {
        PlayableEntity nativeP2 = services().playerQuery().nativeP2OrNull();
        if (!(nativeP2 instanceof AbstractPlayableSprite nativeSidekick)) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!lockIssued) {
            forEachSidekick(sprite -> {
                directedControlPlayers.add(sprite);
                // loc_13830 (sonic3k.asm:26237-26247) skips the pad copy
                // for a positive lock but still runs the CPU before this slot.
                if (sprite == nativeSidekick) {
                    PlayableSpriteInternalAccess.lockControllerCopy(sprite);
                } else {
                    sprite.setControlLocked(true);
                }
                if (sprite.getCpuController() != null) {
                    sprite.getCpuController().setController2SignedLocked(false);
                }
            });
            if (nativeSidekick.getCpuController() != null) {
                // loc_863C0 writes positive 1, replacing any preceding signed lock
                // (sonic3k.asm:181446-181451).
                nativeSidekick.getCpuController().setController2SignedLocked(false);
                nativeSidekick.getCpuController().clearManualControlTimer();
            }
            lockIssued = true;
        }
        if (nativeSidekick.isControlLocked()) {
            if (nativeSidekick.getCpuController() != null) {
                nativeSidekick.getCpuController().clearController2LogicalLatch();
            }
            forEachSidekick(sprite -> {
                sprite.setForcedInputMask(0);
                sprite.clearLogicalInputState();
            });
            return;
        }
        for (AbstractPlayableSprite sprite : directedControlPlayers.players()) {
            if (sprite != nativeSidekick) {
                sprite.setControlLocked(false);
                sprite.clearForcedInputMask();
                sprite.clearLogicalInputState();
            }
        }
        if (nativeSidekick.getCpuController() != null) {
            nativeSidekick.getCpuController().setController2Input(0, 0);
        }
        directedControlPlayers.clear();
        ObjectLifetimeOps.expireDynamic(this);
    }

    @Override
    public void releasePlayersForVisualDirection() {
        for (AbstractPlayableSprite player : directedControlPlayers.players()) {
            player.setControlLocked(false);
            player.clearForcedInputMask();
            player.clearLogicalInputState();
            if (player.getCpuController() != null)
                player.getCpuController().setController2Input(0, 0);
        }
        directedControlPlayers.clear();
    }

    private void forEachSidekick(java.util.function.Consumer<AbstractPlayableSprite> action) {
        PlayableEntity main = services().playerQuery().mainPlayerOrNull();
        var participants = includeExtraSidekicks
                ? ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS : ObjectPlayerParticipationPolicy.NATIVE_P1_P2;
        for (PlayableEntity entity : services().playerQuery().playersFor(participants)) {
            if (entity != main && entity instanceof AbstractPlayableSprite sprite) action.accept(sprite);
        }
    }

    @Override public int getX() { return 0; }
    @Override public int getY() { return 0; }
    @Override public boolean isPersistent() { return true; }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }
}
