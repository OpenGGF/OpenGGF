package com.openggf.level;

import com.openggf.game.Game;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameModule;
import com.openggf.game.GamePoses;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.LevelLoadCause;
import com.openggf.game.LevelLoadMode;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;
import java.util.logging.Logger;

/**
 * Owns module hooks at the decoded-level and native fresh-entry boundaries.
 * The load cause survives deferred assembly in the load context. Camera
 * focus is consumed once, by the same load that supplied the player centre.
 */
final class ModuleLevelLoadController {
    private boolean freshEntryCameraPending;

    void resetFreshEntryCamera() {
        freshEntryCameraPending = false;
    }

    boolean consumeFreshEntryCamera() {
        boolean retainedFreshEntry = freshEntryCameraPending;
        freshEntryCameraPending = false;
        return retainedFreshEntry;
    }

    void installPlacements(GameModule module, GameDataSource media, int levelIndex, Level loaded, boolean stockDecoded)
            throws java.io.IOException {
        if (loaded instanceof AbstractLevel level && GamePoses.needed(level.creations())) {
            LevelCreations.install(level, GamePoses.open(module, media).bind(level.creations()));
        }
        RegisteredLevelPlacements placements = module == null ? null
                : module.getGameService(RegisteredLevelPlacements.class);
        if (placements != null) placements.install(module.getGameCode(), levelIndex, loaded, stockDecoded);
    }

    /** Selects the native/additive start before applying an optional fresh-entry position. */
    int placeLevelStart(GameModule module, Game game, LevelLoadContext ctx,
            LevelTransitionCoordinator transitions, int zone, int act, Sprite player,
            LevelDescriptor descriptor, Logger logger) {
        boolean additiveAct = module.getZoneRegistry()
                .modZoneRuntimeContribution(ctx.getLevelIndex()) != null;
        int[] nativeStart = LevelSceneActAccess.nativeStart(game, zone, act, descriptor, additiveAct);
        int spawnX = nativeStart[0];
        int spawnY = nativeStart[1];
        boolean fresh = ctx.getLoadCause() == LevelLoadCause.FULL_LEVEL_ASSEMBLY
                || ctx.getLoadCause() == LevelLoadCause.FULL_RESTART;
        if (fresh && ctx.getLoadMode() == LevelLoadMode.FULL && !transitions.isLevelRoutineReentry()
                && !transitions.hasBigRingReturn() && !transitions.isBonusStageReturn()
                && transitions.sanctuaryReentryStage().isEmpty()) {
            var freshPosition = Objects.requireNonNull(module.freshLevelStartPosition(zone, act),
                    "freshLevelStartPosition must return an Optional");
            if (freshPosition.isPresent()) {
                spawnX = freshPosition.orElseThrow().centreX();
                spawnY = freshPosition.orElseThrow().centreY();
                freshEntryCameraPending = true;
            }
        }
        // Preserve the stock start's existing subpixel semantics. Only an
        // explicit module centre replaces the complete native position.
        if (freshEntryCameraPending && player instanceof AbstractPlayableSprite playable) {
            NativePositionOps.writeXPosResetSubpixel(playable, spawnX);
            NativePositionOps.writeYPosResetSubpixel(playable, spawnY);
        } else {
            player.setCentreX((short) spawnX);
            player.setCentreY((short) spawnY);
        }
        logger.info("Set player position from level start: X=" + spawnX
                + ", Y=" + spawnY + " (center coordinates), level: " + descriptor);
        return spawnY;
    }
}
