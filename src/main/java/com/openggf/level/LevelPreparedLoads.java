package com.openggf.level;

import com.openggf.game.Game;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameModule;
import com.openggf.game.GameStateManager;
import com.openggf.game.ZoneKey;
import com.openggf.level.resources.DeferredLevelResourceLoader;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.PreparableLevelLoader;
import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.level.rings.RingSpawn;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * {@link LevelManager}'s level builds prepared ahead of their install on the shared
 * {@link LevelLoadPreparer} thread: seamless act targets and full level builds
 * started during committed zone-entry and death fades. Preparation never moves an
 * install; the install takes a matching build or loads synchronously.
 */
final class LevelPreparedLoads {
    final LevelLoadPreparer preparer = new LevelLoadPreparer();
    private final LevelLoadPreparer hosted = new LevelLoadPreparer();
    private int hostedInstalls;
    private HostedGameHandoff.Entry entry;
    private boolean entryInstalled;
    private LevelRunway.Encounter pendingApproach;

    /** The approach has its own ring supply. Keep earlier ring groups out of it. */
    List<RingSpawn> approachRings(List<RingSpawn> layout) {
        return entry == null ? layout : layout.stream().filter(spawn -> !defersApproachPlacement(spawn.x())).toList();
    }

    // The initial sprite pass runs after loadCurrentLevel has consumed the
    // build, before the live approach takes over. An object placed here
    // could move its children into the temporary floor (Flying Battery).
    boolean defersApproachPlacement(int x) {
        return pendingApproach != null && x < pendingApproach.entranceX();
    }

    /** Admit the first placements at the leading edge, before any boss is in range. */
    void positionApproachCamera(LevelManager manager) {
        if (entry == null) return;
        var camera = manager.camera;
        int left = RunwayApproach.left(pendingApproach.joinX(), manager.cachedScreenWidth);
        camera.setX((short) (left + com.openggf.camera.CameraPresentationAccess.centredInset(camera)));
        camera.setXCopy(camera.getX());
    }

    boolean assemblingHostedEntry() { return entry != null; }

    /** Fresh world assembly consumes this exact build once. It may never decode a fallback. */
    void assembleHostedEntry(LevelManager manager, HostedGameHandoff.Entry prepared, LevelRunway.Encounter arrival) {
        if (manager.level != null || manager.activeGameModule() != prepared.module() || entry != null) {
            throw new IllegalStateException("Cartridge entry requires its own fresh world");
        }
        // Screen events can run after the build has been consumed and
        // before the first retry spawn is armed. Cover both load phases.
        LevelFrameRuntimeAccess.armEncounterEntry(manager);
        entry = prepared;
        pendingApproach = arrival;
        try {
            manager.setSuppressNextMusicChange(true);
            LevelSceneActAccess.prepareSpawn(manager, java.util.OptionalInt.of(arrival.centreX()),
                    java.util.OptionalInt.of(arrival.centreY()));
            manager.writeCurrentZone(arrival.zone());
            manager.writeCurrentAct(arrival.act());
            manager.writeApparentAct(arrival.act());
            manager.loadCurrentLevel(false, com.openggf.game.LevelLoadMode.FULL, false, false, false,
                    com.openggf.game.LevelLoadCause.SEAMLESS_HANDOFF, null);
            if (!entryInstalled) throw new IllegalStateException("Unconsumed hosted level");
        } finally {
            entry = null;
            entryInstalled = false;
        }
    }

    /** The session has changed. Its atlas, palette and planes now belong to the renderer. */
    static void installHostedGraphics(LevelManager manager, com.openggf.graphics.PreparedLevelGraphics art) {
        art.install(() -> {
            manager.tilemapManager.uploadForegroundTilemap();
            manager.tilemapManager.uploadBackgroundTilemap();
        });
    }

    static void publishHostedEntry(LevelManager manager, RunwayApproach approach) {
        manager.gameModule.onLevelLoad();
        manager.resizeBackgroundColumns();
        manager.initBackgroundRenderer();
        if (manager.graphicsManager.getUiRenderPipeline() != null) {
            manager.graphicsManager.getUiRenderPipeline().setHudRenderManager(manager.hudRenderManager);
        }
        approach.transferAfterTargetInit();
        manager.preparedLoads.pendingApproach = null;
    }

    Game hostedGame(GameModule module, GameDataSource source) {
        if (entry == null || entry.module() != module || entry.source() != source) {
            throw new IllegalStateException("No prepared game matches the hosted world");
        }
        return entry.game();
    }

    record EncounterTarget(int zone, int act, int levelIndex, PreparableLevelLoader loader) { }
    record EncounterBuild(EncounterTarget target, PreparedLevelBuild build) { }
    record ActData(Level level, PreparedLevelBuild prepared, boolean stockDecoded) {
        ActData(Level level, PreparedLevelBuild prepared) { this(level, prepared, true); }
    }

    EncounterTarget prepareHostedEncounter(LevelManager manager, int zone, int act, boolean preview) {
        if (!(manager.game instanceof PreparableLevelLoader loader) || !loader.isActTransitionBuildReadyOnly()) {
            return null;
        }
        int levelIndex = stockLevelIndex(manager, zone, act);
        var task = levelIndex < 0 ? null : loader.prepareHostedEncounter(levelIndex, preview);
        if (task == null || !hosted.prepareHostedEncounter(loader, levelIndex, task)) return null;
        return new EncounterTarget(zone, act, levelIndex, loader);
    }

    EncounterBuild readyHostedEncounter(LevelManager manager, EncounterTarget target) {
        if (target == null || manager.game != target.loader()) return null;
        var build = hosted.readyHostedEncounter(target.loader(), target.levelIndex());
        return build != null && build.levelIndex() == target.levelIndex()
                && target.loader().transitionInputsStillMatch(build, DeferredLevelResourceTracker.none())
                ? new EncounterBuild(target, build) : null;
    }

    void retireHostedEncounter() { hosted.retireHostedEncounter(); }

    void discard() {
        preparer.discard();
        hosted.discard();
    }

    int installedCount() { return preparer.installedFromPreparedCount() + hostedInstalls; }

    ActData loadActData(LevelManager manager, int levelIndex, String mutationKey,
                       DeferredLevelResourceTracker resources, EncounterBuild encounter) throws IOException {
        if (encounter != null) {
            var target = encounter.target();
            if (manager.game != target.loader() || levelIndex != target.levelIndex()) {
                throw new IllegalStateException("Reserved encounter build does not match the destination");
            }
            Level installed = Objects.requireNonNull(target.loader().installPreparedLevel(encounter.build()));
            hostedInstalls++;
            return new ActData(installed, encounter.build());
        }
        Level override = manager.gameModule != null ? manager.gameModule.loadLevelOverride(levelIndex) : null;
        if (override != null) {
            discard();
            return new ActData(override, null, false);
        }
        var prepared = takeActTransition(manager, levelIndex, mutationKey, resources);
        if (prepared != null) {
            return new ActData(((PreparableLevelLoader) manager.game).installPreparedLevel(prepared), prepared);
        }
        if (resources.hasExplicitPolicy() && manager.game instanceof DeferredLevelResourceLoader loader) {
            return new ActData(loader.loadLevelWithDeferredResources(levelIndex, resources), null);
        }
        if (!resources.isEmpty()) {
            throw new IllegalStateException(manager.game.getIdentifier() + " does not support deferred level resources");
        }
        return new ActData(manager.game.loadLevel(levelIndex), null);
    }

    /** See {@link LevelManager#prepareActTransitionLevelLoad}. */
    boolean prepareActTransition(LevelManager manager, int zone, int act, String mutationKey) {
        if (!(manager.game instanceof PreparableLevelLoader loader)) {
            return false;
        }
        int levelIndex = stockLevelIndex(manager, zone, act);
        if (levelIndex < 0) {
            return false;
        }
        // Resolve gameplay configuration on the frame thread. The submitted task
        // owns its ROM and immutable load inputs, never a live feature provider.
        var task = loader.prepareLevelBuildTask(levelIndex, mutationKey);
        if (task == null) {
            return false;
        }
        preparer.prepare(loader, LevelLoadPreparer.Purpose.ACT_TRANSITION, levelIndex, mutationKey,
                task, loader.isActTransitionBuildReadyOnly());
        return true;
    }

    boolean prepareResidentActTransition(LevelManager manager, int zone, int act,
                                         String mutationKey, boolean omitSecondaryLevelPlc) {
        if (!(manager.game instanceof PreparableLevelLoader loader)) {
            return false;
        }
        int levelIndex = stockLevelIndex(manager, zone, act);
        var task = levelIndex < 0 ? null : loader.prepareResidentActTransitionTask(levelIndex, omitSecondaryLevelPlc);
        if (task == null) {
            return false;
        }
        preparer.prepare(loader, LevelLoadPreparer.Purpose.ACT_TRANSITION, levelIndex, mutationKey, task, true);
        return true;
    }

    /**
     * Starts decoding the current act for a reload of it the game has committed to: a death
     * respawn whose fade to black has begun. The decode is pure ROM work, so it runs during
     * the fade instead of on the frame the fade completes. The reload happens exactly where
     * it did; it installs the build only if the inputs a synchronous load would use at that
     * moment equal those the build was made from (otherwise it loads synchronously).
     */
    boolean prepareReload(LevelManager manager) {
        return prepareFullLoad(manager, manager.currentZone, manager.currentAct, false);
    }

    /** A destination selected by the gameplay loop before its entry fade starts. */
    void prepareZoneEntry(LevelManager manager, int zone, int act) {
        if (!NativeLevelLoadAccess.hasPhaseAdmission(manager)) {
            prepareFullLoad(manager, zone, act, true);
        }
    }

    private boolean prepareFullLoad(LevelManager manager, int zone, int act, boolean readyOnly) {
        if (!(manager.game instanceof PreparableLevelLoader loader) || manager.level == null
                || manager.gameModule == null) {
            return false;
        }
        int levelIndex = stockLevelIndex(manager, zone, act);
        var task = levelIndex < 0 ? null : loader.prepareReloadBuildTask(levelIndex);
        if (task == null) {
            return false;
        }
        // Full entry creates a new Game for the same module (InitGameModule), so the build
        // belongs to the module; the new Game decides at install whether it still matches.
        // A loader that never waits for an act build must not join its worker
        // on a death fade either. Keep the existing join policy for other reloads.
        preparer.prepare(manager.gameModule, LevelLoadPreparer.Purpose.RELOAD, levelIndex, null,
                task, readyOnly || loader.isActTransitionBuildReadyOnly());
        return true;
    }

    /** A prepared full load of {@code levelIndex} whose inputs still match the synchronous load. */
    PreparedLevelBuild takeReload(LevelManager manager, int levelIndex) {
        if (entry != null) {
            if (entryInstalled || entry.game() != manager.game || entry.level().levelIndex() != levelIndex) {
                throw new IllegalStateException("Unexpected cartridge reload");
            }
            entryInstalled = true;
            hostedInstalls++;
            return entry.level();
        }
        if (!(manager.game instanceof PreparableLevelLoader loader) || manager.gameModule == null) {
            return null;
        }
        return preparer.take(manager.gameModule, LevelLoadPreparer.Purpose.RELOAD, levelIndex, null,
                loader::reloadInputsStillMatch);
    }

    PreparedLevelBuild takeActTransition(LevelManager manager, int levelIndex, String mutationKey,
                                         DeferredLevelResourceTracker deferredResources) {
        if (!(manager.game instanceof PreparableLevelLoader loader)) {
            return null;
        }
        return preparer.take(loader, LevelLoadPreparer.Purpose.ACT_TRANSITION, levelIndex, mutationKey,
                build -> loader.transitionInputsStillMatch(build, deferredResources));
    }

    /**
     * Builds whole-level tilemaps for an installed prepared act transition so its first
     * render does not, unless the foreground streams (a GPU renderer is present): then the
     * first draw streams the foreground from the camera out and builds the background, and
     * a whole-level build of both here would only move that cost onto the install frame.
     */
    void adoptTilemaps(LevelManager manager, GameStateManager gameState, PreparedLevelBuild prepared) {
        LevelTilemapManager tilemaps = manager.tilemapManager;
        if (prepared == null || !prepared.hasPostMutationLayout() || tilemaps == null || tilemaps.streamsForegroundBuild()) {
            return;
        }
        // Wrapping policy belongs to the installed target and its live zone state.
        // Build on the frame thread, after installation; ROM decoding remains async.
        PrebuiltTilemaps built = LevelTilemapPrebuilder.build(manager.level, manager.graphicsManager, gameState,
                manager.zoneFeatureProvider, manager.currentZone, manager.parallaxManager,
                manager.verticalWrapEnabled);
        if (built != null) {
            tilemaps.adoptPrebuiltTilemaps(built);
        }
    }

    /** The stock ROM level index of {@code zone}/{@code act}, or -1 (out of range or mod-owned). */
    private static int stockLevelIndex(LevelManager manager, int zone, int act) {
        var levels = manager.levels;
        if (zone < 0 || zone >= levels.size() || act < 0 || act >= levels.get(zone).size()) {
            return -1;
        }
        // Additive levels belong to the module override loader, not the stock ROM preparer.
        if (manager.gameModule != null
                && manager.gameModule.getZoneRegistry().zoneKey(zone) instanceof ZoneKey.Mod) {
            return -1;
        }
        return levels.get(zone).get(act).levelIndex();
    }
}
