package com.openggf.game.session;

import com.openggf.camera.Camera;
import com.openggf.game.GameModule;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.animation.AnimatedTileChannelGraph;
import com.openggf.game.mutation.ZoneLayoutMutationPipeline;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.FadeManagerInternalAccess;
import com.openggf.game.rules.PaletteWhiteFadeModel;
import com.openggf.level.LevelManager;
import com.openggf.level.ParallaxManager;
import com.openggf.level.WaterSystem;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.TerrainCollisionManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.timer.TimerManager;
import com.openggf.ModSubsystem;

import java.util.Objects;

/**
 * Session-owned composition root for disposable gameplay managers.
 */
public final class GameplaySessionFactory {

    private GameplaySessionFactory() {
    }

    /** Creates a private terrain-only world without replacing or registering an active session. */
    public static LevelManager createCollisionOnlyLevel(
            GameModule module, com.openggf.level.Level terrain, int zone, int act,
            EngineContext services, Camera camera, SpriteManager sprites,
            CollisionSystem collision, WaterSystem water, GameStateManager gameState) {
        var level = new LevelManager(camera, sprites, new ParallaxManager(), collision, water,
                gameState, services, new WorldSession(module));
        level.initializeCollisionOnly(terrain, zone, act);
        return level;
    }

    /** Composes private collision-only managers over the supplied engine services. */
    public static LevelManager createCollisionOnlyLevel(GameModule module, com.openggf.level.Level terrain,
            int zone, int act, EngineContext services) {
        return createCollisionOnlyLevel(module, terrain, zone, act, services,
                new Camera(services.configuration()), new SpriteManager(services.configuration()),
                new CollisionSystem(new TerrainCollisionManager()), new WaterSystem(), new GameStateManager());
    }

    public static void attachManagers(GameplayModeContext gameplayMode,
                                      EngineContext services) {
        var roster = com.openggf.game.competition.NativeCompetitionRoster.from(gameplayMode.getWorldSession());
        attachManagers(gameplayMode, services, roster == null ? new Camera() : roster.camera(0));
    }

    public static void attachManagers(GameplayModeContext gameplayMode,
                                      EngineContext services,
                                      Camera camera) {
        Objects.requireNonNull(gameplayMode, "gameplayMode");
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(camera, "camera");
        TimerManager timers = new TimerManager();
        var roster = com.openggf.game.competition.NativeCompetitionRoster.from(gameplayMode.getWorldSession());
        GameStateManager gameState = roster == null ? new GameStateManager()
                : Objects.requireNonNull(roster.gameState(0), "native P1 game state");
        GameModule sessionModule = gameplayMode.getWorldSession() != null
                ? gameplayMode.getWorldSession().getGameModule()
                : null;
        var party = com.openggf.game.coop.CoopRoster.from(gameplayMode.getWorldSession());
        if (party != null && !SessionManager.preparing(gameplayMode)) {
            party.startCampaign(sessionModule, EngineTiming.vIntRunCounter(services));
        }
        if (sessionModule != null) {
            gameState.configureSpecialStageProgress(
                    sessionModule.getSpecialStageCycleCount(),
                    sessionModule.getChaosEmeraldCount());
        }
        FadeManager fadeManager = new FadeManager();
        var whiteFade = sessionModule == null ? PaletteWhiteFadeModel.SCREEN_OVERLAY
                : sessionModule.getPolicies().rules().paletteWhiteFade();
        FadeManagerInternalAccess.bindWhiteFadePresentation(fadeManager,
                whiteFade == PaletteWhiteFadeModel.ROM_PALETTE, whiteFade.fromWhiteVintsPerStep());
        GameRng rng = new GameRng(sessionModule != null
                ? sessionModule.rngFlavour()
                : GameRng.Flavour.S1_S2);
        SolidExecutionRegistry solidExecutionRegistry = new DefaultSolidExecutionRegistry();
        gameplayMode.attachGameplayManagers(camera, timers, gameState, fadeManager,
                rng, solidExecutionRegistry, services.profiler(), services.audio());

        WaterSystem waterSystem = new WaterSystem();
        ParallaxManager parallaxManager = new ParallaxManager();
        TerrainCollisionManager terrainCollisionManager = new TerrainCollisionManager();
        CollisionSystem collisionSystem = new CollisionSystem(terrainCollisionManager);
        SpriteManager spriteManager = new SpriteManager();
        if (roster != null) {
            // Install session-supplied humans before attachLevelManagers binds
            // policies. Ordinary team bootstrap would create CPU followers.
            for (int slot = 0; slot < 2; slot++) {
                var actor = roster.player(slot);
                if (actor == null) continue;
                if (actor.isCpuControlled()) throw new IllegalArgumentException("Native human slot is CPU controlled");
                spriteManager.addSprite(actor);
            }
        }
        LevelManager levelManager = new LevelManager(
                camera, spriteManager, parallaxManager, collisionSystem, waterSystem, gameState, services,
                gameplayMode.getWorldSession());
        levelManager.setRewindClassResolver(ModSubsystem.current().rewindClassResolver());
        gameplayMode.attachLevelManagers(waterSystem, parallaxManager, terrainCollisionManager,
                collisionSystem, spriteManager, levelManager);

        ZoneRuntimeRegistry zoneRuntimeRegistry = new ZoneRuntimeRegistry();
        PaletteOwnershipRegistry paletteOwnershipRegistry = new PaletteOwnershipRegistry();
        AnimatedTileChannelGraph animatedTileChannelGraph = new AnimatedTileChannelGraph();
        SpecialRenderEffectRegistry specialRenderEffectRegistry = new SpecialRenderEffectRegistry();
        AdvancedRenderModeController advancedRenderModeController = new AdvancedRenderModeController();
        ZoneLayoutMutationPipeline zoneLayoutMutationPipeline = new ZoneLayoutMutationPipeline();
        gameplayMode.attachSharedRegistries(zoneRuntimeRegistry, paletteOwnershipRegistry,
                animatedTileChannelGraph, specialRenderEffectRegistry,
                advancedRenderModeController, zoneLayoutMutationPipeline);
        gameplayMode.attachBackgroundPlaneCollisionProvider(
                gameplayMode.createDefaultBackgroundPlaneCollisionProvider());
        if (roster == null && party == null) {
            HeroesModeRuntime heroes = new HeroesModeRuntime(gameplayMode, services.configuration(), services.audio());
            gameplayMode.attachHeroesMode(heroes);
            SpriteManagerInternalAccess.setFrameBoundaryHook(spriteManager, heroes::onFrameBoundary);
            SpriteManagerInternalAccess.setPlayableDrawHook(spriteManager, heroes::drawMember);
            SpriteManagerInternalAccess.setTeamSwitchSource(spriteManager, heroes::enabled, heroes::active);
        }
        com.openggf.game.competition.NativeCompetitionCameras.register(gameplayMode);
        WorldSessionPolicyAccess.bindGameplay(gameplayMode);
    }
}
