package com.openggf.tests.trace;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.HeadlessGameBoot;

import java.io.IOException;
import java.nio.file.Path;

/** Logic-only hosted-stage boot shared by the trace suite and native fixture diagnostics. */
public final class HostedTraceTestBoot {
    private HostedTraceTestBoot() { }

    @FunctionalInterface
    public interface StagePreparation {
        void beforeLoad(GameModule host) throws IOException;
    }

    public static AbstractPlayableSprite boot(
            Path configDir, GameModule root, GameDataSource source, HostedGameMedia.Level level,
            String loadTimeSimulation, StagePreparation preparation) throws IOException {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(configDir);
        config.setConfigValue(SonicConfiguration.LOAD_TIME_SIMULATION, loadTimeSimulation);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        EngineContext old = EngineServices.current();
        EngineContext injected = new EngineContext(config, old.graphics(), old.audio(), old.roms(),
                old.profiler(), old.debugOverlay(), old.playbackDebug(), old.romDetection(),
                old.crossGameFeatures());
        EngineServices.configure(injected);

        var gameplay = HeadlessGameBoot.openResolvedSessionForBoot(
                injected, root, ModuleResolutionService.LaunchPolicy.DETERMINISTIC, source);
        com.openggf.game.session.GameplayRunRouting.beginOriginalRecordingReplay(gameplay.getWorldSession());
        GameplaySessionFactory.attachManagers(gameplay, injected);
        injected.graphics().initHeadless();
        var host = SessionManager.requireCurrentGameModule();
        GameModuleRegistry.setCurrent(host);
        var team = GameplayTeamBootstrap.registerActiveTeam(host, GameServices.sprites(), config);
        AbstractPlayableSprite sonic = team.mainSprite();
        GameServices.camera().setFocusedSprite(sonic);
        preparation.beforeLoad(host);
        GameServices.level().loadZoneAndAct(level.zone(), level.act());
        GroundSensor.setLevelManager(GameServices.level());
        return sonic;
    }
}
