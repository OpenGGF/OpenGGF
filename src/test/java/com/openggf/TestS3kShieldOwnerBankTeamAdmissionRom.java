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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A direct S3K launch admits the team's shield owner banks. Sidekicks never hold shields,
 * but each CPU follower with the insta-shield (follower Sonics) needs its own bank, so a team
 * with more of them than {@link com.openggf.sprites.render.ShieldPatternBanks#OWNER_BANK_CAPACITY}
 * is refused at launch with the count that fits, a team at that count launches, and followers
 * without the insta-shield do not count.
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
    void moreFollowerSonicsThanShieldOwnerBanksAreRefusedWithTheCountThatFits() throws Exception {
        int capacity = com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY;
        launchWith(capacity + 1, "sonic");

        assertEquals(GameMode.MASTER_TITLE_SCREEN, engine.getCurrentGameMode());
        assertNull(SessionManager.getCurrentWorldSession());
        var offerField = com.openggf.game.MasterTitleScreen.class.getDeclaredField("teamReduction");
        offerField.setAccessible(true);
        var offer = (com.openggf.game.launch.TeamCapacityReduction.Offer) offerField.get(engine.getMasterTitleScreen());
        assertEquals(capacity, offer.fittingSidekicks());
        assertTrue(offer.reducible());
    }

    @Test
    void followerSonicsExactlyAtShieldOwnerBankCapacityLaunchAndAllShowTheirInstaShield() {
        int capacity = com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY;
        launchWith(capacity, "sonic");

        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        var sidekicks = GameServices.sprites().getSidekicks();
        assertEquals(capacity, sidekicks.size());
        // Frames register each owner's dormant insta-shield with the object manager. Every owner
        // then claims its bank through that object's own art binding: the attack (its lazy art
        // fetch), live frames and drawing.
        for (int frame = 0; frame < 2; frame++) engine.getGameLoop().step();
        var owners = new java.util.ArrayList<com.openggf.sprites.playable.AbstractPlayableSprite>();
        owners.add((com.openggf.sprites.playable.AbstractPlayableSprite) GameServices.camera().getFocusedSprite());
        owners.addAll(sidekicks);
        var commands = new java.util.ArrayList<com.openggf.graphics.GLCommand>();
        for (var owner : owners) {
            assertNotNull(owner.getInstaShieldObject(), owner.getCode() + " has its insta-shield object");
            var insta = (com.openggf.game.sonic3k.objects.InstaShieldObjectInstance) owner.getInstaShieldObject();
            insta.triggerAttack();
        }
        for (int frame = 0; frame < 3; frame++) {
            engine.getGameLoop().step();
            for (var owner : owners) {
                ((com.openggf.game.sonic3k.objects.InstaShieldObjectInstance) owner.getInstaShieldObject())
                        .appendRenderCommands(commands);
            }
        }
        // The main took the native bank; the followers filled the virtual pool exactly.
        var provider = (com.openggf.game.sonic3k.Sonic3kObjectArtProvider) GameServices.module().getObjectArtProvider();
        var extra = new com.openggf.sprites.playable.Sonic("sonic", (short) 0, (short) 0);
        extra.setCpuControlled(true);
        var full = assertThrows(IllegalStateException.class, () -> provider.getShieldDplcRenderer(
                com.openggf.game.sonic3k.Sonic3kObjectArtKeys.INSTA_SHIELD, extra));
        assertEquals("Shield owner banks exceed reserved effects range", full.getMessage());
    }

    @Test
    void followersWithoutTheInstaShieldDoNotCountTowardShieldOwnerBanks() {
        int sidekicks = com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY + 37;
        launchWith(sidekicks, "tails");

        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        assertEquals(sidekicks, GameServices.sprites().getSidekicks().size());
    }

    private void launchWith(int sidekicks, String character) {
        var config = services.configuration();
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                String.join(",", java.util.Collections.nCopies(sidekicks, character)));
        engine = new Engine(services);
        engine.initializeConfiguredHeadlessSession(new InputHandler(), new NullAudioBackend());
    }
}
