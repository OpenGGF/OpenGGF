package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputHandler;
import com.openggf.data.Rom;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A direct S3K launch admits the team's worst-case shield owner banks: every CPU sidekick may
 * gain a shield (insta-shield, monitor, restored or granted) and needs its own bank, so a team
 * past {@link com.openggf.sprites.render.ShieldPatternBanks#OWNER_BANK_CAPACITY} is refused at
 * launch with the count that fits, and a team at that count launches.
 */
@RequiresRom(SonicGame.SONIC_3K)
@Isolated
class TestS3kShieldOwnerBankTeamAdmissionRom {
    private EngineContext services;
    private AudioManager audio;
    private GraphicsManager graphics;
    private Rom rom;
    private Engine engine;

    @BeforeEach
    void configureRealRomAndHeadlessGraphics() {
        TestEnvironment.resetAll();
        ModSubsystem.clearProcess();
        EngineContext bootstrap = EngineServices.current();
        graphics = new GraphicsManager();
        graphics.initHeadless();
        audio = bootstrap.audio();
        audio.destroy();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        services = new EngineContext(bootstrap.configuration(), graphics, audio,
                bootstrap.roms(), bootstrap.profiler(), bootstrap.debugOverlay(),
                bootstrap.playbackDebug(), bootstrap.romDetection(), bootstrap.crossGameFeatures());
        EngineServices.configure(services);
        var configuration = services.configuration();
        configuration.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, true);
        configuration.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
        configuration.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, false);
        configuration.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, true);
        configuration.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        configuration.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        configuration.setConfigValue(SonicConfiguration.DEFAULT_ROM, "s3k");
        configuration.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        configuration.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        rom = new Rom();
        assertTrue(rom.open(RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath()));
        services.roms().setRom(rom);
    }

    @AfterEach
    void releaseOwnedRuntime() throws Exception {
        try {
            if (engine != null) engine.closeConfiguredHeadlessSession();
        } finally {
            try {
                SessionManager.clear();
                if (audio != null) {
                    audio.destroy();
                    audio.resetState();
                    audio.setBackend(new NullAudioBackend());
                }
                if (services != null) services.roms().setRom(null);
                if (rom != null) rom.close();
                if (graphics != null) graphics.cleanup();
            } finally {
                Engine.clearGlobalInstance();
                ModSubsystem.clearProcess();
                TestEnvironment.resetAll();
            }
        }
    }

    @Test
    void aTeamNeedingMoreShieldOwnerBanksThanReservedIsRefusedWithTheCountThatFits() throws Exception {
        int capacity = com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY;
        launchWithTails(capacity + 1);

        assertEquals(GameMode.MASTER_TITLE_SCREEN, engine.getCurrentGameMode());
        assertNull(SessionManager.getCurrentWorldSession());
        var offerField = com.openggf.game.MasterTitleScreen.class.getDeclaredField("teamReduction");
        offerField.setAccessible(true);
        var offer = (com.openggf.game.launch.TeamCapacityReduction.Offer) offerField.get(engine.getMasterTitleScreen());
        assertEquals(capacity, offer.fittingSidekicks());
        assertTrue(offer.reducible());
    }

    @Test
    void aTeamExactlyAtShieldOwnerBankCapacityLaunches() {
        launchWithTails(com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY);

        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        assertEquals(com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY,
                GameServices.sprites().getSidekicks().size());
    }

    private void launchWithTails(int sidekicks) {
        var config = services.configuration();
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                String.join(",", java.util.Collections.nCopies(sidekicks, "tails")));
        engine = new Engine(services);
        engine.initializeConfiguredHeadlessSession(new InputHandler(), new NullAudioBackend());
    }
}
