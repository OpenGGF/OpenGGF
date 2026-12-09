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
import com.openggf.sprites.render.SharedPlayableArt;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A direct S3K launch admits the team's art and shield owner banks. Sidekicks never hold
 * shields. The main player and the first sidekick always claim private banks; every later
 * follower draws shared art, insta-shield included, once that is cheaper than private banks,
 * so a team far larger than {@link com.openggf.sprites.render.ShieldPatternBanks#OWNER_BANK_CAPACITY}
 * follower Sonics launches, and shared followers draw exactly the first sidekick's tiles.
 * TestTeamArtAdmission keeps the refusal path itself covered.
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
    void fourHundredFollowerSonicsLaunchOnSharedArtAndAllShowTheirInstaShield() {
        int followers = 400;
        launchWith(followers, "sonic");

        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        var sidekicks = GameServices.sprites().getSidekicks();
        assertEquals(followers, sidekicks.size());
        var main = (com.openggf.sprites.playable.AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
        // The main character and the first sidekick keep their private, ROM-faithful banks:
        // the main at its native ArtTile, the first sidekick at the start of the sidekick range.
        var range = com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS;
        assertFalse(SharedPlayableArt.isShared(main.getSpriteRenderer()));
        assertFalse(range.contains(main.getSpriteRenderer().patternBankBase()));
        assertFalse(SharedPlayableArt.isShared(sidekicks.getFirst().getSpriteRenderer()));
        assertEquals(range.base(), sidekicks.getFirst().getSpriteRenderer().patternBankBase());
        assertTrue(sidekicks.getFirst().getSpriteRenderer().patternBankCapacity() > 0);
        // Every later follower draws one shared resident copy of the same art.
        int sharedBase = sidekicks.get(1).getSpriteRenderer().patternBankBase();
        for (var follower : sidekicks.subList(1, followers)) {
            assertTrue(SharedPlayableArt.isShared(follower.getSpriteRenderer()), follower.getCode());
            assertEquals(sharedBase, follower.getSpriteRenderer().patternBankBase());
            // Dust art has a piece some DPLC writes only in part, so followers keep its bank.
            assertFalse(SharedPlayableArt.isShared(follower.getSpindashDustController().getRenderer()));
        }

        // Frames register each owner's dormant insta-shield with the object manager; every owner
        // then binds its art through that object's own lazy fetch, live frames and drawing.
        for (int frame = 0; frame < 2; frame++) engine.getGameLoop().step();
        var owners = new java.util.ArrayList<com.openggf.sprites.playable.AbstractPlayableSprite>();
        owners.add(main);
        owners.addAll(sidekicks);
        var commands = new java.util.ArrayList<com.openggf.graphics.GLCommand>();
        for (var owner : owners) {
            assertNotNull(owner.getInstaShieldObject(), owner.getCode() + " has its insta-shield object");
            ((com.openggf.game.sonic3k.objects.InstaShieldObjectInstance) owner.getInstaShieldObject()).triggerAttack();
        }
        for (int frame = 0; frame < 3; frame++) {
            engine.getGameLoop().step();
            for (var owner : owners) {
                ((com.openggf.game.sonic3k.objects.InstaShieldObjectInstance) owner.getInstaShieldObject())
                        .appendRenderCommands(commands);
            }
        }
        var provider = (com.openggf.game.sonic3k.Sonic3kObjectArtProvider) GameServices.module().getObjectArtProvider();
        String insta = com.openggf.game.sonic3k.Sonic3kObjectArtKeys.INSTA_SHIELD;
        assertFalse(SharedPlayableArt.isShared(provider.getShieldDplcRenderer(insta, main)));
        assertFalse(SharedPlayableArt.isShared(provider.getShieldDplcRenderer(insta, sidekicks.getFirst())));
        int sharedShield = provider.getShieldDplcRenderer(insta, sidekicks.get(1)).patternBankBase();
        for (var follower : sidekicks.subList(1, followers)) {
            var shield = provider.getShieldDplcRenderer(insta, follower);
            assertTrue(SharedPlayableArt.isShared(shield), follower.getCode());
            assertEquals(sharedShield, shield.patternBankBase());
        }
    }

    @Test
    void followersWithoutTheInstaShieldDoNotCountTowardShieldOwnerBanks() {
        int sidekicks = com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY + 37;
        launchWith(sidekicks, "tails");

        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        var team = GameServices.sprites().getSidekicks();
        assertEquals(sidekicks, team.size());
        // This many Tails make shared body and tail art cheaper than private banks; the shared
        // follower draws exactly what the first sidekick's private banks draw. Dust art cannot
        // be drawn from resident tiles, so it keeps private banks.
        var first = team.getFirst();
        var follower = team.get(1);
        assertSameTiles(first.getSpriteRenderer(), follower.getSpriteRenderer(), "body");
        assertSameTiles(first.getTailsTailsController().getRenderer(),
                follower.getTailsTailsController().getRenderer(), "tail");
        assertFalse(SharedPlayableArt.isShared(follower.getSpindashDustController().getRenderer()));
    }

    @Test
    void aFewFollowersKeepPrivateBanksWhereSharingWouldCostMore() {
        launchWith(3, "sonic");

        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        for (var sidekick : GameServices.sprites().getSidekicks()) {
            assertFalse(SharedPlayableArt.isShared(sidekick.getSpriteRenderer()), sidekick.getCode());
            assertFalse(SharedPlayableArt.isShared(sidekick.getSpindashDustController().getRenderer()));
        }
    }

    private static void assertSameTiles(com.openggf.sprites.render.PlayerSpriteRenderer privateBank,
                                        com.openggf.sprites.render.PlayerSpriteRenderer shared, String name) {
        assertFalse(SharedPlayableArt.isShared(privateBank), name);
        assertTrue(SharedPlayableArt.isShared(shared), name);
        com.openggf.sprites.render.SharedArtTestAccess.assertSameTiles(privateBank, shared, 0x7A11, name);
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
