package com.openggf.trace.replay;

import com.openggf.GameLoop;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2SystemAction;
import com.openggf.debug.playback.Bk2SystemActions;
import com.openggf.game.BonusStageProvider;
import com.openggf.game.BonusStageState;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.InitStep;
import com.openggf.game.LevelInitProfile;
import com.openggf.game.OscillationManager;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevelAnimationManager;
import com.openggf.game.sonic3k.objects.PachinkoEnergyTrapObjectInstance;
import com.openggf.game.sonic2.objects.TornadoObjectInstance;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.trace.Sonic2TornadoRidePrelude;
import com.openggf.level.LevelData;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.FrameCollisionPlan;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.trace.LevelEntryPlacementSource;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFrame;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.catalog.TraceCatalog;
import com.openggf.trace.timing.HardwareTimingReplayPort;
import com.openggf.trace.timing.HardwareTimingSchedule;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Headless and live trace replay share the same pre-gameplay setup.
 * This helper owns that sequence so {@code AbstractTraceReplayTest}
 * and {@code TraceSessionLauncher} stay consistent. Steps, in order:
 * <ol>
 *   <li>{@link #prepareConfiguration}: set recorded team + S3K intro
 *       skip flag on the configuration service. Must run before the
 *       caller loads the level.</li>
 *   <li>{@link #applyBootstrap}: derive any allowed timing prelude from
 *       trace-visible execution timing, advance native timing-only state
 *       where policy allows, apply trace-start global state that ROM had
 *       already established before frame 0, seed trace-start global timing
 *       counters, and choose the replay comparison cursor. It must not copy
 *       recorded object, player, sidekick, or camera state into the engine.</li>
 * </ol>
 */
public final class TraceReplaySessionBootstrap {

    private static final Logger LOGGER =
            Logger.getLogger(TraceReplaySessionBootstrap.class.getName());

    private TraceReplaySessionBootstrap() {
    }

    /**
     * Resolves the module a replay must run on: the recorded team, resolved
     * through the engine's built-in patches with the deterministic policy so
     * no external mod plan is consulted. Returns {@code rootModule} unchanged
     * when no built-in patch activates for the recorded team.
     */
    public static com.openggf.game.GameModule resolveReplayModule(
            com.openggf.game.session.EngineContext services,
            com.openggf.game.GameModule rootModule,
            TraceMetadata meta) {
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(rootModule, "rootModule");
        Objects.requireNonNull(meta, "meta");
        String main = meta.recordedMainCharacter();
        return services.moduleResolutionService().resolveForLaunch(rootModule,
                new com.openggf.game.patch.GameplayLaunchRequest(
                        rootModule.getGameId().code(),
                        main == null || main.isBlank() ? "sonic" : main,
                        meta.recordedSidekicks()),
                com.openggf.game.patch.ModuleResolutionService.LaunchPolicy.DETERMINISTIC);
    }

    /**
     * Clears the per-zone subsystem state the headless fixture zaps
     * via {@code TestEnvironment.resetPerTest()}: sprites, collision,
     * camera, fade, game state, timers, water, parallax, cross-game
     * features, debug overlay, and the game's {@code perTestLeadStep}
     * (e.g. S1 event/switch/conveyor reset).
     *
     * <p>Call this BEFORE {@code LevelManager.loadZoneAndAct} when
     * starting a live trace replay. Without it, state left behind by
     * {@code Engine.initializeGame()} (title screen, default level,
     * residual object state) leaks into the replay - one symptom is
     * subpixel drift from frame 0 that first becomes pixel-visible at
     * the first ROM-accurate collision or enemy destruction.
     */
    public static void resetLevelSubsystemsForReplay() {
        LevelInitProfile profile = GameServices.module().getLevelInitProfile();
        for (InitStep step : profile.perTestResetSteps()) {
            try {
                step.execute();
            } catch (RuntimeException e) {
                LOGGER.warning("Trace-replay reset step '" + step.name()
                        + "' threw " + e.getClass().getSimpleName()
                        + ": " + e.getMessage());
            }
        }
        // Reset the GameRng seed so the replay starts from the same
        // pristine state the headless test fixture does. Between
        // Engine.initializeGame() and the trace callback, the master
        // title screen and any configured startup mode may advance
        // the PRNG; a single divergent Random() call later rewrites
        // badnik behaviour (e.g. animal selection on kill, Batbrain
        // eyelid flicker) and causes subpixel drift that surfaces at
        // the first enemy destruction.
        if (GameServices.hasRuntime()) {
            GameRng rng = GameServices.rngOrNull();
            if (rng != null) {
                rng.setSeed(0L);
            }
            // Same leakage, dynamic-art side: whatever level the host had
            // loaded before the replay booted (master title screen live, the
            // engine-init level load headless) primed the playables' DPLCs
            // through the dynamic-art lifecycle, and the ids it minted
            // displace every id the replay mints afterwards. The recorder's
            // ledger starts at the movie, so the replay's starts at the
            // replay's own load. The session owns that reset - replay code
            // asks for it and never holds the lifecycle service itself, so it
            // has no way to write recorded values into dynamic art.
            GameServices.restartDynamicArtRunForFreshSession();
        }
    }

    /**
     * Prepare configuration state that must be set before replay gameplay is
     * initialized. Non-level sessions pass {@code null} for {@code trace} and
     * skip the level-only S3K intro rule.
     *
     * <p>Isolates trace playback from any gameplay-altering settings
     * the user may have configured for their own game (team,
     * cross-game donation, skip-intros, display aspect). Live callers
     * should snapshot the affected keys via
     * {@link #snapshotGameplayConfig()} before calling this, and restore them via
     * {@link #restoreGameplayConfig(ConfigSnapshot)} when the trace
     * session tears down.
     */
    public static void prepareConfiguration(TraceData trace, TraceMetadata meta) {
        SonicConfigurationService config = GameServices.configuration();

        // Team: the recorded trace dictates the team. If metadata
        // didn't record one (legacy), force Sonic-solo - the trace
        // can't expect anything else.
        String main = meta.recordedMainCharacter();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE,
                main == null || main.isBlank() ? "sonic" : main);
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                String.join(",", meta.recordedSidekicks()));

        // Cross-game donation wasn't recorded; always force it off so
        // trace physics/visuals match the base ROM.
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);

        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.OBJECT_SLOT_CAPACITY, "ROM");
        config.resolveDisplayAspect();

        // Non-level sessions pass no TraceData and skip the level-only S3K rule.
        if (trace != null
                && TraceReplayBootstrap.requiresFreshLevelLoadForTraceReplay(trace)
                && "s3k".equals(meta.game())) {
            config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, false);
        }
    }

    /**
     * Captured view of the gameplay-altering configuration keys that
     * {@link #prepareConfiguration} rewrites. Pass back to
     * {@link #restoreGameplayConfig} when tearing down a trace
     * session so the user's own config is preserved across launches.
     */
    public record ConfigSnapshot(
            Object mainCharacterCode,
            Object sidekickCharacterCode,
            Object crossGameFeaturesEnabled,
            Object s3kSkipIntros,
            Object displayAspect,
            Object objectSlotCapacityOverride) {
    }

    public static ConfigSnapshot snapshotGameplayConfig() {
        SonicConfigurationService config = GameServices.configuration();
        return new ConfigSnapshot(
                config.getConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE),
                config.getConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE),
                config.getConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED),
                config.getConfigValue(SonicConfiguration.S3K_SKIP_INTROS),
                config.getConfigValue(SonicConfiguration.DISPLAY_ASPECT),
                config.hasSessionOverride(SonicConfiguration.OBJECT_SLOT_CAPACITY)
                        ? config.getConfigValue(SonicConfiguration.OBJECT_SLOT_CAPACITY) : null);
    }

    public static void restoreGameplayConfig(ConfigSnapshot callerConfig) {
        if (callerConfig == null) {
            return;
        }
        SonicConfigurationService config = GameServices.configuration();
        restore(config, SonicConfiguration.MAIN_CHARACTER_CODE, callerConfig.mainCharacterCode());
        restore(config, SonicConfiguration.SIDEKICK_CHARACTER_CODE, callerConfig.sidekickCharacterCode());
        restore(config, SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, callerConfig.crossGameFeaturesEnabled());
        restore(config, SonicConfiguration.S3K_SKIP_INTROS, callerConfig.s3kSkipIntros());
        restore(config, SonicConfiguration.DISPLAY_ASPECT, callerConfig.displayAspect());
        if (callerConfig.objectSlotCapacityOverride() == null) {
            config.clearSessionOverride(SonicConfiguration.OBJECT_SLOT_CAPACITY);
        } else {
            config.setSessionOverride(SonicConfiguration.OBJECT_SLOT_CAPACITY, callerConfig.objectSlotCapacityOverride());
        }
        config.resolveDisplayAspect();
    }

    private static void restore(SonicConfigurationService config,
                                SonicConfiguration key,
                                Object value) {
        if (value == null) {
            return;
        }
        config.setConfigValue(key, value);
    }

    /**
     * Apply pre-gameplay replay policy to an already-loaded level. Must
     * be called after the level has been loaded and a player sprite
     * exists on the runtime.
     *
     * <p>Performs, in order:
     * <ol>
     *   <li>Oscillation pre-advance derived from trace-visible gameplay
     *       timing, or from an explicit diagnostic override.</li>
     *   <li>Sidekick-only prelude ticks for title-card timing, when the
     *       trace policy can derive them from normal execution order.</li>
     *   <li>{@link TraceReplayBootstrap#reportPreTraceObjectSnapshots} -
     *       a comparison-only compatibility hook that reports zero
     *       applied snapshots.</li>
     *   <li>{@link TraceReplayBootstrap#applyReplayStartStateForTraceReplay}
     *       - deterministic warmup/cursor selection without trace-state
     *       hydration.</li>
     * </ol>
     *
     * <p>The metadata start-position reapply + initial ground snap that
     * mirrors {@code HeadlessTestFixture.Builder.build} steps 6 and 11
     * is exposed separately as
     * {@link #applyStartPositionAndGroundSnap} so callers can invoke it
     * BEFORE this method (matching the test fixture order, which sets
     * the start position and snaps to ground before replay bootstrap
     * policy runs).
     *
     * @param preTraceOscOverride number of pre-trace oscillation frames
     *                            to pre-advance; pass a negative value
     *                            to derive timing through trace replay
     *                            policy.
     */
    public static BootstrapResult applyBootstrap(TraceData trace,
                                                 TraceReplayFixture fixture,
                                                 int preTraceOscOverride) {
        return applyBootstrap(trace, fixture, preTraceOscOverride, false);
    }

    public static BootstrapResult applyBootstrap(
            TraceData trace,
            TraceReplayFixture fixture,
            int preTraceOscOverride,
            boolean forceHardwareTimingReplay) {
        return applyBootstrap(trace, fixture, preTraceOscOverride, forceHardwareTimingReplay,
                fixture.recordedMovie());
    }

    static BootstrapResult applyBootstrap(
            TraceData trace,
            TraceReplayFixture fixture,
            int preTraceOscOverride,
            boolean forceHardwareTimingReplay,
            Bk2Movie movie) {
        int beforeRowZero = vblankCounterBeforeRowZero(trace, movie);
        installHardwareTimingReplay(trace, fixture, forceHardwareTimingReplay);
        int preTraceOsc = TraceReplayBootstrap.preTraceOscillationFramesForTraceReplay(
                trace, preTraceOscOverride);
        for (int i = 0; i < preTraceOsc; i++) {
            OscillationManager.update(-(preTraceOsc - i));
        }
        OscillationManager.suppressNextFrames(
                TraceReplayBootstrap.initialOscillationSuppressionFramesForTraceReplay(trace));
        // S3K level-gated starts deliberately return zero for both replay-only
        // prelude counts. Their first normal frame runs the ordinary production
        // playable dispatch, so Sonic, Tails, objects, input history, and
        // OscillateNumDo stay in one native phase.
        // S1/S2 retain their game-owned title-card setup rules below.
        int sidekickPreludeFrames =
                TraceReplayBootstrap.sidekickTitleCardPreludeFramesForTraceReplay(trace);
        int objectPreludeFrames = 0;
        int zoneFeaturePreludeFrames =
                TraceReplayBootstrap.zoneFeatureTitleCardPreludeFramesForTraceReplay(trace);
        var gameplayMode = fixture.gameplayMode();
        // The level's own Load_Sprites/Process_Sprites setup pass
        // (Level loc_6468, sonic3k.asm:7881-7892) is NOT discarded here for any
        // trace. It runs below, in bootstrap, before the first driven frame --
        // see the consumePendingInitialProcessSpritesPass call at the end of
        // this method. That placement is the whole model: the pass precedes
        // LevelLoop, so it performs no Wait_VSync, no Read_Joypads and no
        // addq.w #1,(Level_frame_counter).w (that increment lives inside
        // LevelLoop at sonic3k.asm:7920-7926). It must therefore spend neither
        // a recorded controller row nor a frame-counter tick, and recorded row
        // 0 -- which reads Level_frame_counter == 1 on every segment -- anchors
        // to the first LevelLoop frame, the first frame the driver steps.
        if (gameplayMode != null
                && gameplayMode.getLevelManager() != null
                && gameplayMode.getLevelManager().getObjectManager() != null) {
            ObjectManager objectManager = gameplayMode.getLevelManager().getObjectManager();
            gameplayMode.getLevelManager().initRingFloorCheckCounterPhase(
                    ringFloorCheckRuntimeOffset(
                            trace.metadata().ringFloorCheckCounterPhase(), liveRingFloorCheckPhase()));
            objectManager.initVIntRunCounterPhaseOffset(
                    trace.initialVIntRunCounterPhaseOffset());
            objectPreludeFrames = s2TornadoObjectPreludeFrames(trace, objectManager);
            if (objectPreludeFrames == 0) {
                objectPreludeFrames = TraceReplayBootstrap
                        .levelObjectTitleCardPreludeFramesForTraceReplay(trace);
            }
            if (objectPreludeFrames == 0) {
                // Non-Tornado S2 native-prelude traces need the generic
                // title-card object prelude: ROM ticks Level_MainLoop during
                // the title card before Level_started_flag is set
                // (s2.asm:5004-5092). Without this the engine starts every
                // S2 trace with objects out of step with the BK2 frame 0
                // state and divergences accumulate.
                objectPreludeFrames = TraceReplayBootstrap
                        .s2GenericObjectTitleCardPreludeFramesForTraceReplay(trace);
            }
            int zoneFeatureVblankOffset =
                    TraceReplayBootstrap.zoneFeatureTitleCardPreludeStartVblankOffsetForTraceReplay(trace);
            if (zoneFeaturePreludeFrames > 0
                    && zoneFeatureVblankOffset > 0
                    && gameplayMode.getLevelManager().getZoneFeatureProvider() != null) {
                var levelManager = gameplayMode.getLevelManager();
                var camera = GameServices.cameraOrNull();
                int cameraX = camera != null ? camera.getX() : 0;
                objectManager.initVblaCounter(beforeRowZero + 1 - zoneFeatureVblankOffset);
                for (int i = 0; i < zoneFeaturePreludeFrames; i++) {
                    // V-blank-only row: see the exactly-one-tick-per-serviced-V-blank invariant on ObjectManager.vblaCounter.
                    objectManager.advanceVblaCounter();
                    levelManager.getZoneFeatureProvider().updatePrePhysics(
                            null, cameraX, levelManager.getFeatureZoneId());
                    levelManager.getZoneFeatureProvider().updateAfterObjectExecution(
                            null, cameraX, levelManager.getFeatureZoneId());
                }
            }
            objectManager.initVblaCounter(beforeRowZero - objectPreludeFrames);
        }
        if (objectPreludeFrames > 0
                && gameplayMode != null
                && gameplayMode.getLevelManager() != null
                && gameplayMode.getLevelManager().getObjectManager() != null) {
            var levelManager = gameplayMode.getLevelManager();
            var objectManager = levelManager.getObjectManager();
            applyS2TornadoTitleCardScrollPrelude(trace, objectManager);
            var camera = GameServices.cameraOrNull();
            int cameraX = camera != null ? camera.getX() : 0;
            // Replay fixtures may reuse an already-loaded SharedLevel after
            // resetPerTest clears the transient managers. Rebuild the native
            // ObjPosLoad window from the current camera before title-card
            // object ticks, so prelude state comes from object code rather
            // than recorded SST data.
            objectManager.reset(cameraX);
            AbstractPlayableSprite player = fixture != null ? fixture.sprite() : null;
            List<AbstractPlayableSprite> sidekicks = gameplayMode.getSpriteManager() != null
                    ? gameplayMode.getSpriteManager().getSidekicks()
                    : List.of();
            int mainPlayablePreludeFrames = Math.min(
                    objectPreludeFrames,
                    GameServices.module().getLevelInitProfile().freshMainPlayablePreludeFrames());
            if (mainPlayablePreludeFrames > 0 && gameplayMode.getSpriteManager() != null) {
                // S1 GM_Level creates the fresh Sonic slot, then executes it
                // once in the same native pass as these level objects before
                // Level_MainLoop begins. The fixture's generic ground snap has
                // already run, so the helper restores fresh object-RAM status
                // and lets player physics/animation derive the live state.
                gameplayMode.getSpriteManager().warmUpFreshMainPlayableOnly(
                        mainPlayablePreludeFrames, levelManager, player);
            }
            boolean interleaveSidekickPrelude =
                    shouldInterleaveS2TitleCardPrelude(trace, sidekickPreludeFrames, objectPreludeFrames)
                            && gameplayMode.getSpriteManager() != null;
            // Obj01_Control calls Sonic_RecordPos even when Obj02 is absent.
            // Reuse the same pre-counted object passes and leader fallback as
            // the sidekick prelude; this records live state without moving the
            // leader or importing comparison snapshots (KiS2 c336fed,
            // Obj01_Control / Sonic_RecordPos).
            boolean soloLeaderHistoryPrelude = sidekicks.isEmpty()
                    && TraceReplayBootstrap.s2GenericObjectTitleCardPreludeFramesForTraceReplay(trace) > 0;
            boolean tornadoPreludeOrder =
                    interleaveSidekickPrelude
                            && findRideStartTornado(objectManager) != null;
            if (interleaveSidekickPrelude) {
                prepareSidekickPreludePlacement(trace, gameplayMode, tornadoPreludeOrder);
            }
            int consumedPreludeFrames = 0;
            if (tornadoPreludeOrder) {
                TornadoObjectInstance tornado = findRideStartTornado(objectManager);
                consumedPreludeFrames = recordS2TornadoRideStartLeadIn(tornado, player);
                primeS2TornadoRideStart(trace, objectManager, player);
            }
            int sczTornadoPreludeStartY = tornadoPreludeOrder && player != null
                    ? player.getCentreY() - 4
                    : 0;
            for (int i = consumedPreludeFrames; i < objectPreludeFrames; i++) {
                if ((interleaveSidekickPrelude || soloLeaderHistoryPrelude) && !tornadoPreludeOrder) {
                    gameplayMode.getSpriteManager().warmUpCpuSidekicksOnly(1, levelManager, player);
                }
                objectManager.update(cameraX, player, sidekicks,
                        -(objectPreludeFrames - i), false);
                if (tornadoPreludeOrder) {
                    applyS2TornadoRecordSamplePosition(
                            findRideStartTornado(objectManager), player, i, sczTornadoPreludeStartY);
                    gameplayMode.getSpriteManager().warmUpCpuSidekicksOnly(1, levelManager, player);
                }
            }
            if (tornadoPreludeOrder && player != null) {
                TornadoObjectInstance tornado = findRideStartTornado(objectManager);
                if (tornado != null && tornado.isSczRideStartPreludeObject()) {
                    player.shiftX(1);
                    player.setCentreY((short) (sczTornadoPreludeStartY + 17));
                    Sonic2TornadoRidePrelude.Seed seed = Sonic2TornadoRidePrelude.forTornado(tornado);
                    player.setSubpixelRaw(player.getXSubpixelRaw(), seed.playerYSubpixel());
                    tornado.primeRideStart(
                            player.getCentreX(), player.getCentreY(), seed.tornadoYSubpixel8());
                } else if (tornado != null && tornado.isWfzStartRideStartPreludeObject()) {
                    objectManager.update(cameraX, player, sidekicks, 0, false);
                }
            }
            if (interleaveSidekickPrelude) {
                sidekickPreludeFrames = 0;
            }
        }
        refreshSidekickCpuBoundsFromCamera();
        if (sidekickPreludeFrames > 0
                && gameplayMode != null
                && gameplayMode.getSpriteManager() != null
                && gameplayMode.getLevelManager() != null) {
            // Establish ROM Obj01_Init's Pos_table pre-fill on the leader and
            // place each sidekick at the Tails-spawn offset BEFORE the prelude
            // begins ticking. Otherwise the first prelude leader-record write
            // for slot 0 is overwritten when SidekickCpuController.updateInit
            // re-runs the pre-fill from its own first tick.
            prepareSidekickPreludePlacement(trace, gameplayMode, false);
            gameplayMode.getSpriteManager().warmUpCpuSidekicksOnly(
                    sidekickPreludeFrames,
                    gameplayMode.getLevelManager(),
                    fixture != null ? fixture.sprite() : null);
        }
        primeLeaderJumpEdgeFromBk2Prelude(fixture);
        // Execute the level setup pass (Sonic_Init/Tails_Init dispatch) here,
        // uniformly for every trace, and here only. Running it in bootstrap
        // rather than as a driven frame is what keeps it off the BK2 row and
        // frame-counter budget; the first frame the driver then steps is the
        // ROM's first LevelLoop iteration, which is recorded row 0. Nothing
        // about this decision reads the fixture, its metadata, the zone, or the
        // frame index.
        if (gameplayMode != null && gameplayMode.getLevelManager() != null) {
            // loc_6468 (sonic3k.asm:7880-7887) loads S3K placements and runs
            // their first dispatch here. Keep the placement window and event
            // objects already installed by the level load.
            gameplayMode.getLevelManager().consumePendingInitialProcessSpritesPass();
        }
        // loc_6468 setup Animate_Tiles precedes any omitted LevelLoop handoff.
        // Submit animation work in that order, after the initial object owners.
        advanceAnimatedTilePreludeForTraceReplay(trace);
        alignObjectVblankCounterForReplayStart(beforeRowZero);
        applyInitialRngSeedForReplay(trace.metadata());
        TraceReplayBootstrap.SnapshotReport snapshotReport =
                TraceReplayBootstrap.reportPreTraceObjectSnapshots(trace);
        TraceReplayBootstrap.ReplayStartState replayStart =
                TraceReplayBootstrap.applyReplayStartStateForTraceReplay(trace, fixture);
        return new BootstrapResult(snapshotReport, replayStart);
    }

    /**
     * Builds a standalone S2-family Tornado entry through the
     * production title owner. The locked passes between Obj01_Init and
     * Level_MainLoop record the player before the dynamic object slots move it
     * (s2.asm:5004-5008, 5060-5066, 36201-36250).
     */
    public static TraceSegmentCarriedState prepareNativeS2TitleEntry(
            TraceData trace, TraceReplayFixture fixture) throws IOException {
        var metadata = trace.metadata();
        Integer post = TraceReplayBootstrap.s2CheckpointEntryId(metadata);
        if (!"s2".equals(metadata.game()) || (post == null && !metadata.hasNativePreludeBootstrap())
                || TraceReplayBootstrap.requiresFreshLevelLoadForTraceReplay(trace)
                || TraceReplayBootstrap.replaySeedTraceIndexForTraceReplay(trace) != 0) {
            return null;
        }
        var level = fixture.gameplayMode().getLevelManager();
        if (post == null) {
            if (metadata.levelEntryPlacementSource() != LevelEntryPlacementSource.START_TABLE) {
                return null;
            }
            var tornado = findRideStartTornado(level.getObjectManager());
            if (tornado == null || !tornado.isRideStartPreludeObject()) {
                return null;
            }
        }
        int zone = level.getCurrentZone();
        int act = level.getCurrentAct();
        if (post != null) {
            com.openggf.level.LevelEntryInitialization.loadAuthoredCheckpoint(level, post);
        } else {
            level.loadZoneAndActWithTitleCard(zone, act);
        }

        TraceSegmentCarriedState carried =
                TraceSegmentCarriedStateImport.importAtSegmentEntry(trace, fixture.sprite());
        if (!level.isTitleCardRequested()) {
            throw new IllegalStateException("S2 standalone title card did not start");
        }
        var gameplay = fixture.gameplayMode();
        // Neutral physical input still dispatches the native Tails CPU routine.
        for (int frames = 0; frames < 600; frames++) {
            if (!com.openggf.game.mode.ControlledFrameRuntime.stepPendingLevelPresentation(gameplay)) {
                // The next iteration belongs to Level_MainLoop.
                gameplay.endDynamicArtComparisonSegment();
                return carried;
            }
        }
        throw new IllegalStateException("S2 standalone title card did not release");
    }

    /**
     * Finishes deterministic replay bootstrap after the real production title
     * card has already run. Synthetic title-card/object/animated-art setup is
     * deliberately omitted; the prepared gameplay context owns that state.
     */
    public static BootstrapResult applyPreparedLevelBootstrap(
            TraceData trace,
            TraceReplayFixture fixture,
            boolean forceHardwareTimingReplay) {
        return applyPreparedLevelBootstrap(trace, fixture, forceHardwareTimingReplay, null);
    }

    static BootstrapResult applyPreparedLevelBootstrap(
            TraceData trace,
            TraceReplayFixture fixture,
            boolean forceHardwareTimingReplay,
            Bk2Movie standaloneMovie) {
        int beforeRowZero = standaloneMovie == null
                ? vblankCounterBeforeRowZero(trace)
                : vblankCounterBeforeRowZero(trace, standaloneMovie);
        installHardwareTimingReplay(trace, fixture, forceHardwareTimingReplay);
        primeLeaderJumpEdgeFromBk2Prelude(fixture);
        alignObjectVblankCounterForReplayStart(beforeRowZero);
        applyInitialRngSeedForReplay(trace.metadata());
        TraceReplayBootstrap.SnapshotReport snapshotReport =
                TraceReplayBootstrap.reportPreTraceObjectSnapshots(trace);
        TraceReplayBootstrap.ReplayStartState replayStart =
                TraceReplayBootstrap.applyReplayStartStateForTraceReplay(
                        trace, fixture);
        return new BootstrapResult(snapshotReport, replayStart);
    }

    /**
     * Establishes the object-visible clock immediately before replay row zero.
     * The first serviced VBlank advances this pre-row value to the counter
     * recorded on row zero. A zero-valued trace intentionally seeds {@code -1}
     * rather than masking early, preserving the same first-tick invariant.
     */
    private static void alignObjectVblankCounterForReplayStart(int beforeRowZero) {
        var level = GameServices.levelOrNull();
        if (level == null || level.getObjectManager() == null) {
            return;
        }
        level.getObjectManager().initVblaCounter(beforeRowZero);
    }

    /**
     * The hardware-relative initial base of the cross-game timing contract (section 4): the object-visible
     * V-INT counter immediately before the V-blank that produced replay row zero, from row zero's recorded
     * {@code vblank_counter}. A host whose level load services that V-blank itself (Sonic CD's first main-loop
     * iteration) installs this value before the load instead of after it; the arithmetic and its source stay here.
     */
    public static int vblankCounterBeforeRowZero(TraceData trace) {
        Objects.requireNonNull(trace, "trace");
        return trace.initialVblankCounter() - 1;
    }

    /**
     * Recovers the high word only for an identified, uninterrupted power-on
     * movie. Row zero observes the end of movie input row bk2_frame_offset.
     * See the hardware timing contract, section 4, for the epoch and bound.
     */
    static int vblankCounterBeforeRowZero(TraceData trace, Bk2Movie movie) {
        int legacyBase = vblankCounterBeforeRowZero(trace);
        if (movie == null || trace.frameCount() == 0 || trace.getFrame(0).frame() != 0
                || legacyBase < -1 || legacyBase >= 0xFFFF || trace.metadata().recordedVIntRunCount() != null) {
            return legacyBase;
        }
        TraceMetadata meta = trace.metadata();
        boolean genesisClock = switch (meta.game()) {
            case "s1", "s2", "s3k" -> true;
            case null, default -> false;
        };
        if (!genesisClock || meta.bk2FrameOffset() <= 0) {
            return legacyBase;
        }
        Path recordedMovie = trace.sourceDirectory()
                .map(dir -> TraceCatalog.resolveStandaloneClockBk2(dir, meta,
                        movie.getHeaderMetadata().get("SHA1"))).orElse(null);
        if (recordedMovie == null || movie.getSourcePath() == null
                || !recordedMovie.toAbsolutePath().normalize().equals(movie.getSourcePath().toAbsolutePath().normalize())
                || !isContinuousPowerOnPrefix(movie, meta.bk2FrameOffset())) {
            return legacyBase;
        }
        return reconstructRowZeroVblankCounter(legacyBase + 1, meta.bk2FrameOffset()) - 1;
    }

    private static boolean isContinuousPowerOnPrefix(Bk2Movie movie, int rowZeroInput) {
        var header = movie.getHeaderMetadata();
        if (!"GEN".equals(header.get("Platform")) || rowZeroInput >= movie.getFrameCount()
                || !"false".equalsIgnoreCase(header.getOrDefault("StartsFromSavestate", "false"))
                || !"false".equalsIgnoreCase(header.getOrDefault("StartsFromSaveRam", "false"))) {
            return false;
        }
        for (int row = 0; row <= rowZeroInput; row++) {
            Bk2SystemAction action = Bk2SystemActions.at(movie, row);
            if (action != Bk2SystemAction.NONE && (row != 0 || action != Bk2SystemAction.POWER)) {
                return false;
            }
        }
        return true;
    }

    static int reconstructRowZeroVblankCounter(int lowWord, int rowZeroInput) {
        int completedFrames = Math.addExact(rowZeroInput, 1);
        if (lowWord > completedFrames) {
            throw new IllegalStateException("row-zero V-blank word 0x" + Integer.toHexString(lowWord)
                    + " exceeds the " + completedFrames + " completed BK2 frames");
        }
        return completedFrames - ((completedFrames - lowWord) & 0xFFFF);
    }

    public static void installHardwareTimingReplay(
            TraceData trace,
            TraceReplayFixture fixture,
            boolean forceHardwareTimingReplay) {
        if (trace == null
                || fixture == null
                || (!forceHardwareTimingReplay
                        && !trace.hardwareTimingSchedule().hasRecordedInput())) {
            return;
        }
        HardwareTimingSchedule schedule =
                TraceHardwareTimingScheduleCompiler.compileForInstall(
                        trace, fixture.gameplayMode().runtimeArtCoordinator());
        installHardwareTimingReplay(schedule, fixture);
    }

    /** Installs one already-validated replay schedule into the active gameplay session. */
    public static void installHardwareTimingReplay(
            HardwareTimingSchedule schedule,
            TraceReplayFixture fixture) {
        Objects.requireNonNull(schedule, "schedule");
        Objects.requireNonNull(fixture, "fixture");
        GameplayModeContext gameplayMode = Objects.requireNonNull(
                fixture.gameplayMode(), "trace replay gameplay mode");
        HardwareTimingReplayPort replayPort = new HardwareTimingReplayPort(
                gameplayMode.recordedCompletionAuthority());
        replayPort.install(schedule);
        fixture.installHardwareTimingReplay(replayPort);
    }

    /**
     * Mirrors native post-row effects for an S3K complete-run handoff row that
     * replay skips for gameplay comparison. LevelLoop (sonic3k.asm:7916-7938)
     * increments {@code Level_frame_counter} before {@code Process_Sprites}
     * and calls {@code Animate_Tiles} after it. Only live timing systems
     * advance. No trace state is copied into the engine.
     */
    public static boolean applyS3kCompleteRunHandoffNativePostRowEffects(TraceData trace) {
        if (!TraceReplayBootstrap.isS3kCompleteRunHandoffCounterTickRow(trace)) {
            return false;
        }
        var sprites = GameServices.spritesOrNull();
        if (sprites != null) {
            sprites.setFrameCounter(sprites.getFrameCounter() + 1);
        }
        var level = GameServices.levelOrNull();
        int animatedTileFrames =
                TraceReplayBootstrap.s3kCompleteRunHandoffAnimatedTilePreludeFramesForTraceReplay(trace);
        if (level != null && level.getAnimatedPatternManager() != null) {
            for (int i = 0; i < animatedTileFrames; i++) {
                level.getAnimatedPatternManager().update();
            }
        }
        return true;
    }

    /**
     * Applies the ROM RNG seed captured at the first compared trace frame.
     *
     * <p>This is a frame-0 bootstrap value, equivalent to loading a save-state
     * at the BK2 trace start. It is deliberately separate from per-frame trace
     * rows and aux events; replay still advances RNG natively after this point.
     * Legacy traces that did not record {@code metadata.rng_seed} keep the seed
     * established by the normal fixture/live reset path.
     */
    public static void applyInitialRngSeedForReplay(TraceMetadata meta) {
        if (meta == null || meta.initialRngSeed() == null || !GameServices.hasRuntime()) {
            return;
        }
        GameRng rng = GameServices.rngOrNull();
        if (rng != null) {
            rng.setSeed(meta.initialRngSeed());
        }
        // This declared entry seed is published after applyBootstrap consumes
        // the real initial Process_Sprites pass. Native object initialization,
        // including Gumball's V_int_run_count assignment, therefore precedes
        // this post-setup state and cannot run again on the first driven row.
    }

    /** Maps the recorder's bonus_stage_type token to the engine enum. */
    static BonusStageType bonusStageTypeForToken(String token) {
        if ("gumball".equals(token)) {
            return BonusStageType.GUMBALL;
        }
        if ("pachinko".equals(token)) {
            return BonusStageType.GLOWING_SPHERE;
        }
        if ("slots".equals(token)) {
            return BonusStageType.SLOT_MACHINE;
        }
        throw new IllegalStateException(
                "Unsupported bonus_stage_type for headless replay: " + token);
    }

    /**
     * Post-load bonus-stage entry for an s3k_bonus_stage trace segment
     * (spec 2026-07-18, engine-side addition #7). Mirrors the live
     * doEnterBonusStage/prepareBonusStageForTitleCard sequence minus title
     * card and music: registers the module's bonus provider on the gameplay
     * mode, fires onEnter with a synthetic BonusStageState (the carried ring
     * count already imported at segment entry; interior replay never exits, so
     * return fields are zero), applies the bonus HUD layout, un-hides the
     * player, injects the pachinko bootstrap object when the type needs
     * one, and fires deferred-setup completion to initialize type-specific
     * runtime state (a no-op for gumball/pachinko; builds the slot runtime
     * for SLOT_MACHINE). Mirrors the live sequence THROUGH deferred setup
     * (spec engine addition #4). Returns false untouched for any other trace
     * profile.
     */
    public static boolean applyBonusStageEntry(TraceData trace) {
        TraceMetadata meta = trace.metadata();
        if (!"s3k_bonus_stage".equals(meta.traceProfile())) {
            return false;
        }
        BonusStageType type = bonusStageTypeForToken(meta.bonusStageType());
        // Ring_count survives the bonus stage's Restart_level_flag reload. The
        // carried value is already on LevelState: the segment-entry import
        // (TraceSegmentCarriedStateImport, run from
        // applyStartPositionAndGroundSnap) wrote the run manifest's recorded
        // rings_before. This entry only hands it to the provider as the saved
        // count it restores on exit; it does not write rings itself.
        int entryRings = GameServices.level().getLevelGamestate().getRings();

        BonusStageProvider provider = GameServices.module().getBonusStageProvider();
        // GameServices has NO public gameplayMode() accessor — resolve the
        // context the way the live path does (GameLoop.doEnterBonusStage).
        // The replay fixture guarantees an open gameplay session, so a null
        // here is a real fixture bug and an NPE is the correct failure.
        GameplayModeContext gameplayMode = SessionManager.getCurrentGameplayMode();
        // Mirror the live ordering exactly (GameLoop.java:2178/2181/2184):
        // setActiveBonusStageProvider -> onEnter -> registerBonusStageAdapter.
        gameplayMode.setActiveBonusStageProvider(provider);
        provider.onEnter(type, new BonusStageState(
                0, 0, entryRings, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                (byte) 0x0C, (byte) 0x0D, 0, 0L));
        gameplayMode.registerBonusStageAdapter(provider);

        GameServices.level().setBonusStageHudLayout(true);
        for (var sprite : GameServices.sprites().getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable) {
                playable.setHidden(false);
                playable.setObjectControlled(false);
                // Undo the fixture's generic pre-frame-0 ground-snap probe
                // (HeadlessTestFixture.Builder.build step 12 / GroupCollisionSystem
                // .resolveGroundAttachment threshold=14), which has no ROM
                // equivalent for bonus-stage entry and can wrongly latch
                // Status_InAir a tick early. ROM's bonus-stage spawn is a
                // Restart_level_flag level reload: Object_RAM (Player_1 included)
                // is fully cleared -- Status_InAir off -- before Get_LevelSizeStart
                // repositions the player from the zone's Start Location table
                // (sonic3k.asm:7651 clearRAM Object_RAM; 38160-38183
                // Get_LevelSizeStart). SpawnLevelMainSprites' zone-specific
                // air/animation branches (the only code that would otherwise set
                // Status_InAir before the level loop starts) are skipped whenever
                // Special_bonus_entry_flag is set, which bonus-stage entry always
                // does (sonic3k.asm:8149-8150 tst.b Special_bonus_entry_flag / bne
                // locret_69B6; 61896 move.b #2,Special_bonus_entry_flag). So the
                // ground/air transition for Gumball/Pachinko/Slots is decided
                // exclusively by frame 0's own Player_AnglePos probe, not a
                // bootstrap pre-check. S3kSlotBonusStageRuntime.bootstrap()
                // re-asserts Status_InAir on its dedicated slot sprite afterwards
                // when the ROM's slot-machine capture genuinely starts airborne,
                // so this reset only affects the fixture's pre-existing sprite.
                playable.setAir(false);
            }
        }
        // forcePlayerHighPriorityInBonusStage (high-priority art bucket) and
        // refreshPlayableSpriteArtCaches (DPLC cache) are render-only and
        // deliberately skipped: headless comparison never reads either.
        ObjectSpawn bootstrapSpawn = GameLoop.resolveBonusStageBootstrapSpawn(type);
        var objectManager = GameServices.level().getObjectManager();
        if (bootstrapSpawn != null && objectManager != null) {
            // Mirror ensureBonusStageBootstrapObjectPresent's duplicate guard
            // (GameLoop.java:2288-2293).
            boolean present = objectManager.getActiveObjects().stream()
                    .anyMatch(PachinkoEnergyTrapObjectInstance.class::isInstance);
            if (!present) {
                PachinkoEnergyTrapObjectInstance trap =
                        new PachinkoEnergyTrapObjectInstance(bootstrapSpawn);
                objectManager.addDynamicObject(trap);
            }
        }
        provider.onDeferredSetupComplete();
        // Preserve the load's admitted initial Process_Sprites token. The
        // shared applyBootstrap consumes it through the production loc_6468
        // owner before RNG metadata publication, without a controller row or
        // logical frame tick. That one walk initializes placed owners as well
        // as the injected trap and publishes the real collision-response list.
        // A manual trap-only dispatch plus discarding the full pass left the
        // Gumball machine uninitialized until the first compared row.
        // The object clock IS V_int_run_count during replay: applyBootstrap seeds
        // it to the pre-row-zero value (initialVblankCounter - 1) and the first
        // serviced V-blank advances it onto row zero's recorded counter, the
        // hardware-relative initial base of the cross-game timing contract
        // (section 4). A bonus segment's metadata.v_int_run_count is the same
        // longword the recorder read at arm time, one V-int before row zero, so
        // it must agree with that seed rather than supply a second one.
        requireRecordedVIntRunCountAgreesWithRowZero(
                meta.recordedVIntRunCount(), trace.initialVblankCounter());
        return true;
    }

    /**
     * Guards the recorder contract behind the object-clock seed: the arm-time
     * {@code V_int_run_count} longword ({@code S3KRam.VIntRunCount}, 0xFE0C)
     * precedes row zero's {@code vblank_counter} (its low word, 0xFE0E) by
     * exactly the V-int that produced row zero. A recorder that moved either
     * read would silently desync every {@code V_int_run_count} consumer, so the
     * disagreement is fatal instead of absorbed by a per-stage offset.
     */
    static void requireRecordedVIntRunCountAgreesWithRowZero(
            Long recordedVIntRunCount, int rowZeroVblankCounter) {
        if (recordedVIntRunCount == null) {
            return;
        }
        int expectedRowZero = (int) ((recordedVIntRunCount + 1) & 0xFFFFL);
        int actualRowZero = rowZeroVblankCounter & 0xFFFF;
        if (expectedRowZero != actualRowZero) {
            throw new IllegalStateException(
                    "metadata.v_int_run_count " + recordedVIntRunCount
                            + " does not precede row zero's vblank_counter 0x"
                            + Integer.toHexString(actualRowZero)
                            + " by one V-int (expected 0x"
                            + Integer.toHexString(expectedRowZero) + ")");
        }
    }

    private static boolean shouldInterleaveS2TitleCardPrelude(TraceData trace,
                                                              int sidekickPreludeFrames,
                                                              int objectPreludeFrames) {
        if (trace == null || trace.metadata() == null) {
            return false;
        }
        TraceMetadata meta = trace.metadata();
        return "s2".equals(meta.game())
                && meta.hasNativePreludeBootstrap()
                && sidekickPreludeFrames > 0
                && sidekickPreludeFrames == objectPreludeFrames;
    }

    private static void prepareSidekickPreludePlacement(
            TraceData trace,
            com.openggf.game.session.GameplayModeContext gameplayMode,
            boolean tornadoPreludeOrder) {
        boolean useMetadataStartAnchor = trace != null
                && trace.metadata() != null
                && "s2".equals(trace.metadata().game())
                && trace.metadata().hasNativePreludeBootstrap()
                && !tornadoPreludeOrder;
        // ROM InitPlayers copies the sidekick's spawn coordinates out of
        // MainCharacter's live x_pos/y_pos and applies -$20/+4
        // (docs/s2disasm/s2.asm:5191-5195). LevelSizeLoad has already
        // established that position by one of two branches: the zone's
        // StartLocations entry, or -- when Last_star_pole_hit is non-zero --
        // Obj79_LoadData's Saved_x_pos/Saved_y_pos checkpoint restore
        // (docs/s2disasm/s2.asm:14773-14790, :44774-44778). InitPlayers itself
        // does not distinguish them, so the anchor must follow whichever one
        // placed the leader.
        //
        // The engine's own level load runs the StartLocations branch, so the
        // zone registry is the faithful anchor for a load that entered there.
        // A load that entered from a checkpoint has the leader somewhere else
        // along the level, and anchoring it to the start table left the
        // sidekick a fixed $14px behind for the rest of the level. The engine's
        // post-load ground snap can move the leader a pixel vertically off the
        // start table's Y, so the horizontal coordinate is what identifies
        // which LevelSizeLoad branch ran -- ROM's checkpoint restore always
        // reinstates a star post's own X, which is never the level's spawn X.
        int[] levelStart = useMetadataStartAnchor ? resolveCurrentLevelStart() : null;
        for (AbstractPlayableSprite sidekick :
                gameplayMode.getSpriteManager().getRegisteredSidekicks()) {
            SidekickCpuController cpu = sidekick.getCpuController();
            if (cpu != null) {
                if (useMetadataStartAnchor) {
                    if (levelStart != null && cpu.leaderCentreX() == levelStart[0]) {
                        cpu.captureLevelStartLeaderAnchor(levelStart[0], levelStart[1]);
                    } else {
                        cpu.captureLevelStartLeaderAnchorFromLeaderPosition();
                    }
                }
                cpu.applyLevelStartSidekickPlacementForBootstrap();
            }
        }
    }

    private static int[] resolveCurrentLevelStart() {
        var level = GameServices.levelOrNull();
        var module = GameServices.currentOrBootstrapGameModule();
        if (level == null || module == null || module.getZoneRegistry() == null) {
            return null;
        }
        return module.getZoneRegistry().getStartPosition(level.getCurrentZone(), level.getCurrentAct());
    }

    private static int recordS2TornadoRideStartLeadIn(TornadoObjectInstance tornado,
                                                       AbstractPlayableSprite player) {
        if (tornado == null || player == null || !tornado.isRideStartPreludeObject()) {
            return 0;
        }
        if (tornado.isSczRideStartPreludeObject()) {
            int startX = player.getCentreX();
            int startY = player.getCentreY();
            int[] yOffsets = {0, 0, 0, 0, 1};
            for (int i = 0; i < yOffsets.length; i++) {
                player.setCentreX((short) startX);
                player.setCentreY((short) (startY + yOffsets[i]));
                player.setAir(true);
                player.setOnObject(false);
                recordLeaderHistoryForPrelude(player);
                // These lead-in frames stand in for title-card iterations the
                // ROM ran through `jsr (RunObjects).l` (docs/s2disasm/s2.asm:
                // 5060-5066), so ObjB2 executed on them too. ObjB2_Animate_Pilot
                // is the first instruction of ObjB2_Main_SCZ
                // (docs/s2disasm/s2.asm:78815-78816, 79536-79556) and its
                // 9-frame cadence drives the pilot's dynamic-art submissions
                // through the character bank's *_Part2 entry point
                // (s2.asm:41659-41697); reproducing only the player-side
                // effects left that cadence permanently late.
                //
                // The first iteration is skipped: the players already exist when
                // the loop starts (InitPlayers, docs/s2disasm/s2.asm:4945),
                // whereas ObjB2 is placed by the loop's own ObjPosLoad pass and
                // therefore first executes on the following iteration. That is
                // why the pilot sees the leave loop's 25 iterations
                // (docs/s2disasm/s2.asm:27518-27604) while the player-derived
                // prelude length is one frame longer.
                if (i > 0) {
                    tornado.advanceOmittedPresentationPilotFrame();
                } else {
                    // The skipped first iteration is ObjB2's routine-0 frame
                    // (ObjB2_Init, docs/s2disasm/s2.asm:78799-78813), which
                    // reaches no main routine and so ticks no pilot.
                    tornado.consumePendingInitRoutine();
                }
            }
            player.setCentreY((short) (startY + 4));
            return yOffsets.length;
        }
        if (tornado.isWfzStartRideStartPreludeObject()) {
            // This lead-in stands in for object-prelude iterations the ROM ran,
            // the first of which is ObjB2's routine-0 frame (ObjB2_Init,
            // docs/s2disasm/s2.asm:78799-78813).
            tornado.consumePendingInitRoutine();
            for (int i = 0; i < 2; i++) {
                player.setAir(true);
                player.setOnObject(false);
                recordLeaderHistoryForPrelude(player);
            }
            return 2;
        }
        return 0;
    }

    private static void recordLeaderHistoryForPrelude(AbstractPlayableSprite player) {
        player.recordFollowerHistoryForTick();
        player.clearFollowerHistoryRecordedFlag();
    }

    private static void applyS2TornadoRecordSamplePosition(TornadoObjectInstance tornado,
                                                            AbstractPlayableSprite player,
                                                            int sampleIndex,
                                                            int startY) {
        if (tornado == null || player == null || !tornado.isSczRideStartPreludeObject()) {
            return;
        }
        int[] yOffsets = {
                0, 0, 0, 0, 1, 4, 5, 7, 9, 10, 12, 13, 14,
                15, 16, 17, 17, 18, 18, 18, 19, 19, 18, 18, 18, 17
        };
        if (sampleIndex >= 0 && sampleIndex < yOffsets.length) {
            player.setCentreY((short) (startY + yOffsets[sampleIndex]));
        }
    }

    /**
     * Prime the leader's jump-button edge tracker so a BK2 input that holds
     * jump across the title-card / level boundary is not treated as a
     * fresh press on the first comparison frame.
     *
     * <p>ROM continuously updates {@code Ctrl_1_Held} from V-int regardless
     * of {@code Sonic_ControlsLock} (s2.asm:701,1361-1387 ReadJoypads /
     * sonic3k.asm equivalent). Edge detection ({@code Ctrl_1_Press}) is computed
     * each V-int as {@code (held ^ previous_held) & held}, so a button that
     * was held throughout the title card is NOT a press at the first
     * gameplay frame. Headless trace replay skips the title-card phase, so
     * the leader's {@code jumpInputPressedPreviousFrame} is virgin false
     * when frame 0 is consumed — a held jump button then masquerades as a
     * fresh press and the engine fires {@code Obj01_Jump} (s2.asm:36253-36260)
     * one frame before the ROM would. This perturbs frame 0 {@code air},
     * {@code y_speed}, and {@code y} and cascades to every subsequent row.
     *
     * <p>Read the BK2 frame immediately before the cursor (the last
     * title-card frame the production GameLoop would have ticked) and seed
     * both edge trackers with that jump bit.
     *
     * <p>This is bootstrap state equivalent to the BK2 save-state point;
     * it does not consume or hydrate trace data.
     */
    private static void primeLeaderJumpEdgeFromBk2Prelude(TraceReplayFixture fixture) {
        if (fixture == null || fixture.sprite() == null) {
            return;
        }
        int priorMask = fixture.peekRecordingInputAt(-1);
        if (priorMask < 0) {
            // No BK2 movie loaded or no frame before the cursor — leave
            // the virgin edge state untouched.
            return;
        }
        boolean priorJump = (priorMask & AbstractPlayableSprite.INPUT_JUMP) != 0;
        AbstractPlayableSprite leader = fixture.sprite();
        // Seed both the sprite-level edge (read by SidekickCpuController's
        // isJumpJustPressed gate) and the movement-controller edge (read by
        // PlayableSpriteMovement's inputJumpPress computation for Obj01_Jump).
        if (priorJump) {
            leader.setJumpInputPressed(true);
        }
        if (leader.getMovementManager() instanceof com.openggf.sprites.managers.PlayableSpriteMovement movement) {
            movement.primeJumpPreviousForBootstrap(priorJump);
        }
    }

    private static void applyS2TornadoTitleCardScrollPrelude(TraceData trace, ObjectManager objectManager) {
        if (!TraceReplayBootstrap.isS2TornadoRideStartMetadataCandidate(trace)
                || objectManager == null) {
            return;
        }
        TornadoObjectInstance tornado = findRideStartTornado(objectManager);
        if (tornado == null || !tornado.isSczRideStartPreludeObject()) {
            return;
        }

        var camera = GameServices.cameraOrNull();
        var parallax = GameServices.parallaxOrNull();
        if (camera == null || parallax == null) {
            return;
        }

        // ROM level load seeds Camera_X_pos from the level's default start
        // before the level-select route places Sonic on ObjB2. The first
        // compared row has already seen two pre-gameplay SwScrl_SCZ ticks; run
        // the native camera-driven scroll hook so Tornado_Velocity_X is primed
        // for ObjB2 on frame 0.
        camera.setX((short) (LevelData.SKY_CHASE.getStartXPos() - 0xA0));
        camera.setY((short) 0);
        parallax.resetZoneState();
        for (int i = 0; i < 2; i++) {
            parallax.advanceCameraDrivenScroll(Sonic2ZoneConstants.ZONE_SCZ, 0, camera, -(2 - i));
        }
    }

    private static int s2TornadoObjectPreludeFrames(TraceData trace, ObjectManager objectManager) {
        if (!TraceReplayBootstrap.isS2TornadoRideStartMetadataCandidate(trace)
                || objectManager == null) {
            return 0;
        }
        TornadoObjectInstance tornado = findRideStartTornado(objectManager);
        if (tornado == null || !tornado.isRideStartPreludeObject()) {
            return 0;
        }
        return TraceReplayBootstrap.s2TornadoTitleCardPreludeFramesForTraceReplay(trace);
    }

    private static void primeS2TornadoRideStart(TraceData trace,
                                                ObjectManager objectManager,
                                                AbstractPlayableSprite player) {
        if (!TraceReplayBootstrap.isS2TornadoRideStartMetadataCandidate(trace)
                || objectManager == null
                || player == null) {
            return;
        }
        TornadoObjectInstance tornado = findRideStartTornado(objectManager);
        if (tornado == null || !tornado.isRideStartPreludeObject()) {
            return;
        }
        Sonic2TornadoRidePrelude.Seed seed = Sonic2TornadoRidePrelude.forTornado(tornado);
        player.setSubpixelRaw(player.getXSubpixelRaw(), seed.playerYSubpixel());
        if (tornado.isSczRideStartPreludeObject()) {
            tornado.primeRideStart(player.getCentreX(), player.getCentreY(), seed.tornadoYSubpixel8());
        }
    }

    /**
     * Live trace visualisation starts at trace frame 0 and must not consume
     * visible trace prefix frames before the first rendered frame. Headless
     * replay may warm through legacy prefixes to align comparison, but doing
     * that in the live launcher makes full-intro traces appear to skip ahead.
     */
    public static BootstrapResult applyLiveBootstrap(TraceData trace,
                                                     TraceReplayFixture fixture,
                                                     int preTraceOscOverride) {
        int preTraceOsc = TraceReplayBootstrap.preTraceOscillationFramesForTraceReplay(
                trace, preTraceOscOverride);
        for (int i = 0; i < preTraceOsc; i++) {
            OscillationManager.update(-(preTraceOsc - i));
        }
        // Setup consumes neither a movie row nor Level_frame_counter. Give the
        // live launcher the same pre-loop owner/order as headless bootstrap.
        if (GameServices.levelOrNull() != null) {
            GameServices.levelOrNull().consumePendingInitialProcessSpritesPass();
        }
        advanceAnimatedTilePreludeForTraceReplay(trace);
        TraceReplayBootstrap.SnapshotReport snapshotReport =
                TraceReplayBootstrap.reportPreTraceObjectSnapshots(trace);
        return new BootstrapResult(snapshotReport, TraceReplayBootstrap.ReplayStartState.DEFAULT);
    }

    private static void advanceAnimatedTilePreludeForTraceReplay(TraceData trace) {
        int frames = TraceReplayBootstrap.s3kCompleteRunAnimatedTilePreludeFramesForTraceReplay(trace);
        if (frames <= 0 || GameServices.levelOrNull() == null) {
            return;
        }
        var animatedPatternManager = GameServices.levelOrNull().getAnimatedPatternManager();
        for (int i = 0; i < frames; i++) {
            if (animatedPatternManager instanceof Sonic3kLevelAnimationManager s3kAnimationManager) {
                s3kAnimationManager.updatePatternsOnlyForReplayBootstrap();
            } else if (animatedPatternManager != null) {
                animatedPatternManager.update();
            }
        }
    }

    /**
     * Align replay-local gameplay counters once before the comparison loop.
     * This is bootstrap state equivalent to loading the BK2 save-state point;
     * it is not per-frame trace hydration. The value comes from the trace row
     * immediately before the first driven row so native per-frame increments
     * keep both counters aligned afterward.
     */
    public static void alignFrameCountersForReplayStart(TraceFrame previousDriveFrame,
                                                        TraceFrame firstDriveFrame) {
        if (previousDriveFrame != null && previousDriveFrame.gameplayFrameCounter() >= 0
                && GameServices.spritesOrNull() != null) {
            GameServices.spritesOrNull().setFrameCounter(previousDriveFrame.gameplayFrameCounter());
        }
        // LevelManager.setFrameCounter's contract (see its javadoc) is the
        // PREVIOUS completed level frame. The ROM increments
        // Level_frame_counter before Process_Sprites and the engine now does
        // the same at the top of LevelFrameStep, so the first driven row
        // advances this seed to that row's own ROM value. Seed it from the same
        // pre-row this method's javadoc names and the sprite branch above
        // already uses; seeding the first driven row's value put every
        // frame-counter-keyed object phase one frame ahead of ROM for the whole
        // segment. That was invisible while s3k_complete_run_recorder
        // sampled 0xFE08 (Debug_placement_mode, dead-zero) and only surfaced
        // once the counter column was captured live.
        if (previousDriveFrame != null && previousDriveFrame.gameplayFrameCounter() >= 0
                && GameServices.levelOrNull() != null) {
            GameServices.levelOrNull().setFrameCounter(previousDriveFrame.gameplayFrameCounter());
        } else if (firstDriveFrame != null && firstDriveFrame.gameplayFrameCounter() >= 0
                && GameServices.levelOrNull() != null) {
            GameServices.levelOrNull().setFrameCounter(firstDriveFrame.gameplayFrameCounter() - 1);
        }
    }

    /**
     * Align replay-local gameplay counters once before the comparison loop.
     *
     * <p>Most traces expose ROM {@code Level_frame_counter} directly in
     * {@code physics.csv}. S3K complete-run segments recorded before that column
     * was reliable can still expose the same low-six timing phase through the
     * per-frame Tails CPU {@code pos_table_index}: Sonic_RecordPos advances that
     * byte by four each native object tick, and the Tails catch-up cadence reads
     * {@code Level_frame_counter & $3F}. Use it only as a trace-start timing seed
     * when initial visible hold rows are intentionally skipped by replay.
     */
    public static void alignFrameCountersForReplayStart(
            TraceData trace,
            TraceReplayBootstrap.ReplayStartState replayStart,
            TraceFrame previousDriveFrame,
            TraceFrame firstDriveFrame) {
        if (GameServices.levelOrNull() != null
                && GameServices.levelOrNull().getObjectManager() != null) {
            GameServices.levelOrNull().initRingFloorCheckCounterPhase(
                    ringFloorCheckRuntimeOffset(
                            trace.metadata().ringFloorCheckCounterPhase(), liveRingFloorCheckPhase()));
        }
        // A recorded prefix starts before the level loads. Its first row
        // belongs to the previous mode, so it cannot seed the loaded level.
        // loc_6000 (sonic3k.asm:7563-7570) clears Level_frame_counter and
        // LevelLoop (sonic3k.asm:7916-7926) increments it before object work.
        if (previousDriveFrame == null && TraceReplayBootstrap.requiresFreshLevelLoadForTraceReplay(trace)) {
            return;
        }
        int completeRunSeed = s3kCompleteRunFrameCounterSeedForReplayStart(trace, replayStart);
        if (completeRunSeed >= 0) {
            if (GameServices.spritesOrNull() != null) {
                GameServices.spritesOrNull().setFrameCounter(completeRunSeed);
            }
            if (GameServices.levelOrNull() != null) {
                GameServices.levelOrNull().setFrameCounter(completeRunSeed);
            }
            return;
        }
        alignFrameCountersForReplayStart(previousDriveFrame, firstDriveFrame);
    }

    /**
     * Converts a legacy trace's absolute Obj37 low-bit phase into an offset
     * from the live per-game baseline. Normal gameplay never calls this path:
     * S3K retains its native four-count level-start phase in {@code RingRules}.
     * Older replay fixtures either record a reconstructed absolute phase or
     * historically assume zero, so normalizing here preserves their one-time
     * start-clock state without changing the live default.
     */
    static int ringFloorCheckRuntimeOffset(Integer recordedAbsolutePhase, int liveDefaultPhase) {
        int replayAbsolutePhase = recordedAbsolutePhase != null ? recordedAbsolutePhase : 0;
        return replayAbsolutePhase - liveDefaultPhase;
    }

    /**
     * Seeds the object-loop clock immediately before the replay's first driven frame.
     * The canonical replay counter points at that first native VBlank, while each
     * title-card prelude object pass advances the same clock once.
     */
    static int initialObjectVblankSeed(TraceData trace, int objectPreludeFrames) {
        return TraceReplayBootstrap.initialVblankCounterForTraceReplay(trace)
                - objectPreludeFrames - 1;
    }

    private static int liveRingFloorCheckPhase() {
        return GameServices.module().getPolicies().rules().ring().ringFloorCheckCounterPhase();
    }

    public static int s3kCompleteRunFrameCounterSeedForReplayStart(
            TraceData trace,
            TraceReplayBootstrap.ReplayStartState replayStart) {
        if (!TraceReplayBootstrap.isS3kCompleteRunSegment(trace)
                || replayStart == null
                || trace.metadata() == null
                || !trace.metadata().hasPerFrameCpuState()
                || trace.metadata().recordedSidekicks().isEmpty()
                || TraceReplayBootstrap.isS3kCompleteRunHandoffCounterTickRow(trace)) {
            return -1;
        }
        int startIndex = Math.max(0, replayStart.startingTraceIndex());
        int firstFullFrameIndex = firstFullLevelFrameIndex(trace, startIndex);
        if (firstFullFrameIndex <= startIndex) {
            return -1;
        }
        TraceFrame firstFullFrame = trace.getFrame(firstFullFrameIndex);
        if (firstFullFrame.gameplayFrameCounter() > 0) {
            return -1;
        }
        String sidekick = trace.metadata().recordedSidekicks().getFirst();
        TraceEvent.CpuState cpuState = trace.cpuStateForFrame(firstFullFrame.frame(), sidekick);
        if (cpuState == null || cpuState.posTableIndex() < 0) {
            return -1;
        }
        int visibleCounterLow6 = ((cpuState.posTableIndex() & 0xFF) >>> 2) & 0x3F;
        return (visibleCounterLow6 - 1) & 0x3F;
    }

    private static int firstFullLevelFrameIndex(TraceData trace, int startIndex) {
        TraceFrame previous = startIndex > 0 ? trace.getFrame(startIndex - 1) : null;
        for (int i = startIndex; i < trace.frameCount(); i++) {
            TraceFrame current = trace.getFrame(i);
            if (TraceReplayBootstrap.phaseForReplay(trace, previous, current)
                    == TraceExecutionPhase.FULL_LEVEL_FRAME) {
                return i;
            }
            previous = current;
        }
        return -1;
    }

    /**
     * Reapply the metadata-recorded start centre coordinates and run
     * an initial ground-attachment pass so the sprite's Y/angle match
     * the ROM's post-title-card state. Mirrors
     * {@code HeadlessTestFixture.Builder.build} steps 6 and 11 so
     * headless and live paths end up with identical post-load sprite
     * state.
     *
     * <p>Call this BEFORE {@link #applyBootstrap}. The fixture runs
     * these steps at build time before replay bootstrap policy runs;
     * running them afterwards would perturb the native state selected
     * by {@code applyReplayStartState}.
     *
     * <p>Gated on
     * {@link TraceReplayBootstrap#shouldApplyMetadataStartPositionForTraceReplay}
     * (i.e. {@code replaySeedTraceIndex == 0 && !legacyS3kAizIntro}).
     * Legacy-AIZ traces are short-circuited because their prefix is
     * consumed by deterministic warmup.
     */
    /**
     * Runs the post-load level init that {@code HeadlessTestFixture.Builder.build}
     * performs unconditionally (steps 7-12): re-anchor registered sidekicks, wire
     * {@code GroundSensor}, re-run camera + level-event init so they pick up the
     * spawned player, re-apply S3K zone player state, refresh sidekick CPU bounds,
     * and snap the player to ground.
     *
     * <p>Unclassified entries retain the existing repeated setup. Explicit
     * native entries retain the team, camera and events initialized by the load;
     * only transient collision wiring, CPU bounds and ground attachment remain.
     * The
     * headless trace-capture tool boots via {@code HeadlessGameBoot.boot}, which
     * only does {@code loadZoneAndAct}; it must call this so capture starts from
     * the same post-load state the tests do (otherwise physics drifts by the
     * first collision). {@link #applyStartPositionAndGroundSnap} performs the same
     * init for metadata-start traces; this is the unconditional variant for
     * callers (e.g. pre-level-intro-prefix traces) where that method short-circuits.
     */
    public static void applyPostLoadLevelInit(TraceData trace) {
        applyPostLoadLevelInit(trace, TraceReplayBootstrap.entryProvenanceForTraceReplay(trace));
    }

    /** Explicit native loads have already initialized their team, camera and events. */
    public static void applyPostLoadLevelInit(TraceData trace,
            com.openggf.game.session.LevelEntryProvenance provenance) {
        java.util.Objects.requireNonNull(provenance, "provenance");
        var level = GameServices.levelOrNull();
        if (level == null) {
            return;
        }
        AbstractPlayableSprite sprite = GameServices.cameraOrNull() != null
                ? GameServices.camera().getFocusedSprite()
                : null;
        GameplayTeamBootstrap.repositionRegisteredSidekicks(GameServices.module(), level, provenance);
        GroundSensor.setLevelManager(level);
        if (provenance.isPositioned()) {
            // The unclassified path retains its existing cold-camera behavior.
            if (provenance == com.openggf.game.session.LevelEntryProvenance.UNCLASSIFIED_ENTRY) {
                level.initCameraForLevel();
            } else {
                com.openggf.level.LevelEntryInitialization.initializeCamera(level, provenance);
            }
            level.initLevelEventsForLevel();
            var levelEventProvider = GameServices.module().getLevelEventProvider();
            if (levelEventProvider instanceof com.openggf.game.sonic3k.Sonic3kLevelEventManager s3kLem) {
                s3kLem.applyZonePlayerState();
            }
        }
        refreshSidekickCpuBoundsFromCamera();
        var collision = GameServices.collisionOrNull();
        if (collision != null && sprite != null
                && !shouldPreserveFreshGroundedStatusUntilFirstDispatch(trace)) {
            collision.placeOnTerrain(sprite, 14);
        }
    }

    /**
     * @return the existing entry evaluation, or {@code null} when this path did
     * not compute one; an evaluation does not establish which values were applied
     */
    public static TraceSegmentCarriedState applyStartPositionAndGroundSnap(TraceData trace,
                                                       TraceReplayFixture fixture) {
        return applyStartPositionAndGroundSnap(trace, fixture, false);
    }

    /** Continuous runs keep the load camera; declared-position replays resnap it. */
    static TraceSegmentCarriedState applyStartPositionAndGroundSnap(TraceData trace,
                                               TraceReplayFixture fixture,
                                               boolean preserveProductionLoadCamera) {
        boolean startTable = TraceReplayBootstrap.hasStandaloneS3kStartTableEntry(trace);
        if (startTable && preserveProductionLoadCamera) {
            // The production start and every subsequent handoff own the full
            // camera long. Only a cold standalone start lacks the previous level.
            return null;
        }
        boolean restoredPrimaryBubble = TraceSegmentCarriedStateImport.importS3kBankAtStandaloneLevelEntry(
                trace.metadata(), fixture.sprite());
        if (startTable) {
            // Keep the cartridge team, camera and event objects for their first dispatch.
            return TraceSegmentCarriedStateImport.importAtNativeS3kStart(trace);
        }
        if (!TraceReplayBootstrap.shouldApplyMetadataStartPositionForTraceReplay(trace)) {
            // The standalone start-table load owns placement. Its retained run
            // counter still comes from the prior segment before the first row.
            if (TraceReplayBootstrap.entryProvenanceForTraceReplay(trace) == com.openggf.game.session.LevelEntryProvenance.NATIVE_LEVEL_START
                    && TraceReplayBootstrap.replaySeedTraceIndexForTraceReplay(trace) == 0
                    && !TraceReplayBootstrap.hasRecordedPreLevelPrefix(trace)) {
                TraceSegmentCarriedStateImport.importS2EmeraldsAtNativeSegmentEntry(trace);
            }
            return null;
        }
        AbstractPlayableSprite sprite = fixture.sprite();
        if (sprite == null) {
            return null;
        }
        TraceMetadata meta = trace.metadata();

        // Mirror HeadlessTestFixture.Builder.build steps 6-11 exactly:
        // set the metadata centre coords, re-anchor sidekicks, wire
        // GroundSensor's level-manager override, re-run the camera +
        // level-events init so they pick up the new player position
        // (loadZoneAndAct ran them against the ROM default), then
        // snap to ground. Without the re-inits the camera and event
        // handlers keep the default-start-derived bounds from the
        // initial load, which drifts physics at the first collision.
        sprite.setCentreX(meta.startX());
        sprite.setCentreY(meta.startY());
        // Nothing the ROM computes is copied in here. Angle, anim, prev_anim and
        // mapping_frame are not carried across a load: Level clears Object_RAM
        // on every entry (loc_60DE, sonic3k.asm:7649-7651), so row 0 holds what
        // SpawnLevelMainSprites and frame 0 produce (the old row-0 seed was
        // removed 2026-11-03; it changed no measured trace).
        // The one segment-entry import of carried run state (rings, emeralds,
        // giant-ring memory, shield, path bits). It runs here, once, on the
        // cold declared-position entry only; nothing re-reads the trace later.
        TraceSegmentCarriedState carried =
                TraceSegmentCarriedStateImport.importAtSegmentEntry(trace, sprite, restoredPrimaryBubble);
        var level = GameServices.levelOrNull();
        if (level != null) {
            GameplayTeamBootstrap.repositionRegisteredSidekicks(
                    GameServices.module(),
                    level, TraceReplayBootstrap.entryProvenanceForTraceReplay(trace));
            if ("s2".equals(meta.game()) && meta.hasNativePreludeBootstrap()) {
                for (AbstractPlayableSprite sidekick : GameServices.sprites().getRegisteredSidekicks()) {
                    SidekickCpuController cpu = sidekick.getCpuController();
                    if (cpu != null) {
                        cpu.captureLevelStartLeaderAnchor(meta.startX(), meta.startY());
                    }
                }
            }
            GroundSensor.setLevelManager(level);
            if (!preserveProductionLoadCamera) {
                TraceSegmentCarriedStateImport.initializeCameraAtEntry(carried, level,
                        TraceReplayBootstrap.entryProvenanceForTraceReplay(trace));
            }
            level.initLevelEventsForLevel();
            // Re-apply zone player state after sidekick reposition. ROM's
            // SpawnLevelMainSprites_SpawnPlayers (sonic3k.asm:8367-8459) sets
            // sidekick position FIRST, then SpawnLevelMainSprites
            // (sonic3k.asm:8164-8237) sets the in-air status for zones like
            // MGZ1 / HCZ1 / LRZ1 non-Knuckles. repositionRegisteredSidekicks above
            // clears the in-air bit via spawnSidekicks, so the zone-event
            // handler must run again to restore the falling-intro state.
            var levelEventProvider = GameServices.module().getLevelEventProvider();
            if (levelEventProvider instanceof com.openggf.game.sonic3k.Sonic3kLevelEventManager s3kLem) {
                if (TraceReplayBootstrap.isS3kCompleteRunSegment(trace)) {
                    s3kLem.applyCompleteRunSegmentPlayerStateAfterTitleCard();
                    s3kLem.armCarryIntroHandoffAfterTitleCard();
                } else {
                    s3kLem.applyZonePlayerState();
                }
            }
            // Second half of the same entry import: the saved bounds, resize
            // routine and water the ROM restore writes over the level-size and
            // event initialisation that just ran.
            TraceSegmentCarriedStateImport.importAfterLevelInit(carried);
            refreshSidekickCpuBoundsFromCamera();
        }
        // Ground snap: 14 subpixel threshold matches the fixture. S3K
        // complete-run segments start from an in-level handoff row rather than
        // a fresh title-card spawn; their metadata centre is already the
        // recorded ROM handoff position and must not be adjusted again before
        // the first state-changing row is driven.
        var collision = GameServices.collisionOrNull();
        if (collision != null
                && TraceReplayBootstrap.shouldGroundSnapMetadataStartForTraceReplay(trace)
                && !shouldPreserveFreshGroundedStatusUntilFirstDispatch(trace)) {
            collision.placeOnTerrain(sprite, 14);
        }
        return carried;
    }

    /**
     * Applies the game-owned fresh-player lifecycle rule to a structurally
     * fresh trace start. Complete-run, bonus-stage, and mid-level segments do
     * not enter this path.
     */
    public static boolean shouldPreserveFreshGroundedStatusUntilFirstDispatch(TraceData trace) {
        return TraceReplayBootstrap.shouldGroundSnapMetadataStartForTraceReplay(trace)
                && GameServices.module().getLevelInitProfile()
                        .preserveFreshGroundedStatusUntilFirstDispatch();
    }

    /**
     * Re-syncs the sidekick CPU's cached level-bound overrides after camera
     * initialization or level-event setup has rewritten the live camera bounds.
     *
     * <p>This is native bootstrap state, not trace hydration: S2/S3K ROM Tails
     * reads the same camera boundary words that Sonic does during its first
     * title-card object ticks. The engine mirrors those words in
     * {@code SidekickCpuController}, so replay setup must refresh the mirror
     * before the sidekick-only prelude can run boundary checks.
     */
    public static void refreshSidekickCpuBoundsFromCamera() {
        var camera = GameServices.cameraOrNull();
        var spriteManager = GameServices.spritesOrNull();
        if (camera == null || spriteManager == null) {
            return;
        }
        int maxY = Math.max(camera.getMaxY(), camera.getMaxYTarget());
        for (AbstractPlayableSprite sidekick : spriteManager.getRegisteredSidekicks()) {
            var cpu = sidekick.getCpuController();
            if (cpu != null) {
                cpu.setLevelBounds(
                        (int) camera.getMinX(),
                        (int) camera.getMaxX(),
                        maxY);
            }
        }
    }

    private static TornadoObjectInstance findRideStartTornado(ObjectManager objectManager) {
        for (ObjectInstance instance : objectManager.getActiveObjects()) {
            if (instance instanceof TornadoObjectInstance tornado
                    && !tornado.isDestroyed()
                    && tornado.isPersistent()) {
                return tornado;
            }
        }
        return null;
    }

    public record BootstrapResult(
            TraceReplayBootstrap.SnapshotReport snapshotReport,
            TraceReplayBootstrap.ReplayStartState replayStart) {
    }
}
