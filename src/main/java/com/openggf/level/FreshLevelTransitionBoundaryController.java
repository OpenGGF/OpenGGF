package com.openggf.level;

import com.openggf.game.internal.FreshLevelTitleBoundaryPublication;
import com.openggf.game.internal.LevelStartCameraPosition;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.graphics.FadeManagerInternalAccess;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Owns the transient player/camera boundary around a fresh level title card. */
final class FreshLevelTransitionBoundaryController {
    private Boundary pending;
    private boolean initialPublished;
    private boolean nativeContinuationPending;

    void load(LevelManager level, int zone, int act) throws IOException {
        boolean completed = false;
        try {
            loadBoundary(level, zone, act);
            completed = true;
        } finally {
            if (!completed) level.revokeNativePlcTargetAdmission();
        }
    }

    private void loadBoundary(LevelManager level, int zone, int act) throws IOException {
        if (pending != null || nativeContinuationPending) {
            throw new IllegalStateException("a fresh title-card transition boundary is already pending");
        }
        short previousCameraX = level.camera.getX();
        short previousCameraY = level.camera.getY();
        int previousRings = level.levelGamestate != null ? level.levelGamestate.getRings() : 0;

        level.loadZoneAndActWithTitleCard(zone, act);
        if (NativeLevelLoadAccess.isPending(level)) {
            // The destination has not assembled players yet. Capturing their
            // source states here would later overwrite the real native assembly.
            beginNativeContinuation();
            return;
        }
        if (!level.getTransitions().isTitleCardRequested()) {
            // A game-owned continuation can bypass the title loop entirely.
            // Keep the destination assembly; there is no title owner to publish
            // or release a deferred player boundary.
            return;
        }
        hold(level, previousCameraX, previousCameraY, previousRings, true);
    }

    /**
     * Opens the same boundary for a load whose caller positions the destination
     * players itself after the load (a bonus-stage return restoring its saved
     * position). The destination camera is the one that setup established.
     */
    void beginAfterSetup(LevelManager level, short previousCameraX,
                         short previousCameraY, int previousRings) {
        if (pending != null) {
            throw new IllegalStateException("a fresh title-card transition boundary is already pending");
        }
        hold(level, previousCameraX, previousCameraY, previousRings, false);
    }

    private void hold(LevelManager level, short previousCameraX, short previousCameraY,
                      int previousRings, boolean focusDestinationCamera) {
        // The profile has already performed the destination's counter setup.
        // Rings live in LevelState, not in the playable snapshots below. Keep
        // that value while the pre-title boundary borrows the source HUD count.
        int destinationRings = level.levelGamestate != null ? level.levelGamestate.getRings() : 0;

        List<PlayableState> playableStates = new ArrayList<>();
        for (Sprite sprite : level.spriteManager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable) {
                playableStates.add(new PlayableState(
                        playable.getCode(), playable.captureRewindState(false)));
            }
        }
        AbstractPlayableSprite destinationPlayer = mainPlayable(level);
        var playerAssemblyY = level.nativeLoads.takePrimaryPlayerAssemblyY();
        Short initialPlayerY = null;
        // The caller can place its own destination player after loading. The
        // earlier profile publication applies only to the placement it assembled.
        if (destinationPlayer != null && playerAssemblyY != null
                && destinationPlayer.getCentreY() == playerAssemblyY.assembledPosition()) {
            initialPlayerY = playerAssemblyY.startPosition();
        }
        if (focusDestinationCamera && destinationPlayer != null
                && !(level.getZoneFeatureProvider() instanceof LevelStartCameraPosition)) {
            level.camera.setFocusedSprite(destinationPlayer);
            level.camera.updatePosition(true);
        }
        short destinationCameraX = level.camera.getX();
        short destinationCameraY = level.camera.getY();

        level.camera.setX(previousCameraX);
        level.camera.setY(previousCameraY);
        if (level.levelGamestate != null) {
            level.levelGamestate.setRings(com.openggf.game.mutators.LevelMutatorPolicyAccess.mainLevelRingRestore(level, previousRings));
        }
        clearPlayableSlots(level);
        var initialPass = level.capturePendingInitialProcessSpritesLifecycleForRewind();
        level.discardPendingInitialProcessSpritesForStateRestoration();
        pending = new Boundary(destinationCameraX, destinationCameraY, destinationRings,
                playableStates, initialPass, initialPlayerY);
        initialPublished = false;
    }

    /** loc_60DE clears native player slots before the locked title loop. */
    static void clearPlayableSlots(LevelManager level) {
        AbstractPlayableSprite player = mainPlayable(level);
        if (player != null) {
            player.setRolling(false);
            player.setCentreX((short) 0);
            player.setCentreY((short) 0);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
            player.setGSpeed((short) 0);
            player.setAir(false);
            player.setJumping(false);
            player.setAnimationId(0);
            player.setMappingFrame(0);
            player.setObjectRoutineOverride(0);
            player.setNativeSlotPresent(true);
        }
        // loc_60DE clears both player slots (sonic3k.asm:7649-7654).
        // The destination can already suppress a registered follower.
        for (AbstractPlayableSprite sidekick : level.spriteManager.getRegisteredSidekicks()) {
            sidekick.setCentreX((short) 0);
            sidekick.setCentreY((short) 0);
            sidekick.setXSpeed((short) 0);
            sidekick.setYSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            sidekick.setAir(false);
            sidekick.setNativeSlotPresent(false);
        }
    }

    void complete(LevelManager level) {
        completeReportingInitialPass(level);
    }

    void completeSkipped(LevelManager level, GameplayModeContext context) {
        boolean fresh = isPending();
        complete(level);
        // The visible title releases revealLoadedLevel's hold when it installs
        // the palette at loc_61DA (sonic3k.asm:7697-7701). A skipped title never
        // enters that loop, so leaving the hold active blocks later level exits.
        if (fresh && context != null && context.getLevelManager() == level
                && level.activeGameModule().getTitleCardProvider() instanceof FreshLevelTitleBoundaryPublication title
                && title.installsImmediateFreshLevelPalette()) {
            FadeManagerInternalAccess.releaseHeldOverlayForImmediatePaletteLoad(context.getFadeManager());
        }
    }

    /** {@link #complete}, reporting whether loc_6468's initial pass ran. */
    boolean completeReportingInitialPass(LevelManager level) {
        if (nativeContinuationPending) {
            NativeLevelLoadAccess.requireComplete(level);
            nativeContinuationPending = false;
            return false;
        }
        if (pending == null) {
            return false;
        }
        // S3K loc_63B4 (sonic3k.asm:7826-7834) resets the destination
        // counters after the locked title loop, not when its first player
        // boundary is published. Restore the profile-selected destination value
        // here for every fresh load, including checkpoint-owned values.
        publishDestinationRings(level);
        restorePlayables(level);
        applyDestinationCamera(level);
        // loc_6468's Process_Sprites has no VInt of its own. Run it only
        // after destination players are assembled, before LevelLoop admission,
        // rather than inserting another setup-only ordinary iteration.
        level.restorePendingInitialProcessSpritesLifecycleForRewind(pending.initialPass());
        boolean ranInitialPass = level.consumePendingInitialProcessSpritesPass();
        pending = null;
        initialPublished = false;
        return ranInitialPass;
    }

    void publishInitial(LevelManager level) {
        if (pending == null || initialPublished) {
            return;
        }
        restorePlayables(level);
        AbstractPlayableSprite player = mainPlayable(level);
        if (player != null) {
            player.clearAirForNativeControlRestore();
            // loc_1BE7A (sonic3k.asm:38205-38212) publishes the start position.
            // loc_6468 (sonic3k.asm:7880-7885) assembles the player afterwards.
            short centreY = pending.initialPlayerY() == null ? player.getCentreY() : pending.initialPlayerY();
            player.setRolling(false);
            player.setCentreYPreserveSubpixel(centreY);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
            player.setGSpeed((short) 0);
            player.setJumping(false);
            player.setAnimationId(0);
            player.setMappingFrame(0);
            player.setAnimationFrameIndex(0);
            player.setAnimationTick(0);
            player.setForcedAnimationId(-1);
            player.setObjectMappingFrameControl(false);
            player.setTopSolidBit((byte) 0);
            player.setLrbSolidBit((byte) 0);
            player.setObjectRoutineOverride(0);
        }
        for (AbstractPlayableSprite sidekick : level.spriteManager.getRegisteredSidekicks()) {
            sidekick.setNativeSlotPresent(false);
        }
        applyDestinationCamera(level);
        initialPublished = true;
    }

    void publishCamera(LevelManager level) {
        if (pending != null) {
            applyDestinationCamera(level);
        }
    }

    boolean isPending() {
        return pending != null || nativeContinuationPending;
    }

    void beginNativeContinuation() {
        if (isPending()) throw new IllegalStateException("Overlapping fresh title-card boundaries");
        nativeContinuationPending = true;
    }
    void abortNativeContinuation() { nativeContinuationPending = false; }
    void completeNativeContinuation() { nativeContinuationPending = false; }

    RewindState captureForRewind() {
        if (nativeContinuationPending) throw new IllegalStateException("Active native Level load cannot be captured");
        return new RewindState(pending, initialPublished);
    }

    void restoreForRewind(RewindState state) {
        if (nativeContinuationPending) throw new IllegalStateException("Active native Level load cannot be restored");
        java.util.Objects.requireNonNull(state, "state");
        pending = state.pending();
        initialPublished = state.initialPublished();
    }

    /** Retain the deferred native player assembly and its publication boundary. */
    record RewindState(Boundary pending, boolean initialPublished) {}

    private void restorePlayables(LevelManager level) {
        for (PlayableState playableState : pending.playableStates()) {
            Sprite sprite = level.spriteManager.getSprite(playableState.code());
            if (sprite instanceof AbstractPlayableSprite playable) {
                // This boundary republishes native player state; the live host
                // owns its title lock, including a release before final assembly.
                boolean controlLocked = playable.isControlLocked();
                playable.restoreRewindState(playableState.state());
                playable.setControlLocked(controlLocked);
                playable.setObjectRoutineOverride(null);
                playable.setNativeSlotPresent(true);
            }
        }
    }

    private void applyDestinationCamera(LevelManager level) {
        AbstractPlayableSprite player = mainPlayable(level);
        if (player != null) {
            level.camera.setFocusedSprite(player);
        }
        level.camera.setX(pending.destinationCameraX());
        level.camera.setY(pending.destinationCameraY());
    }

    private void publishDestinationRings(LevelManager level) {
        if (level.levelGamestate != null) {
            // S3K loc_63B4 clears Ring_count after the locked title loop.
            // Publish the profile's actual value once, rather than imposing a
            // reset: checkpoint and other semantic load owners choose it.
            level.levelGamestate.setRings(com.openggf.game.mutators.LevelMutatorPolicyAccess
                    .mainLevelRingRestore(level, pending.destinationRings()));
        }
    }

    private static AbstractPlayableSprite mainPlayable(LevelManager level) {
        Sprite player = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(level.spriteManager, level.transitionMainCharacterCode());
        return player instanceof AbstractPlayableSprite playable ? playable : null;
    }

    private record Boundary(
            short destinationCameraX,
            short destinationCameraY,
            int destinationRings,
            List<PlayableState> playableStates,
            com.openggf.game.InitialProcessSpritesLifecycle initialPass,
            Short initialPlayerY) {
        private Boundary {
            playableStates = List.copyOf(playableStates);
        }
    }

    private record PlayableState(String code, PerObjectRewindSnapshot state) {}
}
