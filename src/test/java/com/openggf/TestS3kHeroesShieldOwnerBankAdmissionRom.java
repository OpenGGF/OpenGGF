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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Heroes mode: team admission counts the shield owner banks a switchable S3K team can claim.
 * A switch moves the elemental shield to the new leader, the native bank stays with its first
 * human owner, and members without a Super form draw the gold team shield through presentation
 * banks of the same pool, so every member may hold one real-shield bank and one presentation
 * bank. A Heroes team past that worst case is refused through develop's launch flow with the
 * count that fits; a team at it launches and never runs out at a switch or at team Super.
 */
@RequiresRom(SonicGame.SONIC_3K)
@Isolated
class TestS3kHeroesShieldOwnerBankAdmissionRom {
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

    /** Members a switchable team may have: two banks each must fit the pool. */
    private static final int FITTING_MEMBERS = com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY / 2;

    @Test
    void aHeroesTeamPastTheWorstCaseIsRefusedWithTheCountThatFits() throws Exception {
        // Followers without the insta-shield never count with Heroes mode off (develop's
        // followersWithoutTheInstaShieldDoNotCountTowardShieldOwnerBanks launches far more).
        launchWith(FITTING_MEMBERS, "tails", true);

        assertEquals(GameMode.MASTER_TITLE_SCREEN, engine.getCurrentGameMode());
        assertNull(SessionManager.getCurrentWorldSession());
        var offerField = com.openggf.game.MasterTitleScreen.class.getDeclaredField("teamReduction");
        offerField.setAccessible(true);
        var offer = (com.openggf.game.launch.TeamCapacityReduction.Offer) offerField.get(engine.getMasterTitleScreen());
        assertEquals(FITTING_MEMBERS - 1, offer.fittingSidekicks());
        assertTrue(offer.reducible());
    }

    @Test
    void aHeroesTeamAtTheWorstCaseNeverRunsOutAtASwitchOrTeamSuper() {
        int sidekicks = FITTING_MEMBERS - 1;
        launchWith(sidekicks, "tails", true);
        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        var heroes = SessionManager.getCurrentGameplayMode().getHeroesMode();
        for (int frame = 0; frame < 120; frame++) engine.getGameLoop().step();
        assertTrue(heroes.active(), "Heroes mode admits switching");
        var team = heroes.team();
        assertEquals(sidekicks + 1, team.size());
        var sprites = GameServices.sprites();
        var sonic = team.getFirst();

        // A real shield travels round the whole team: each new leader binds a bank of its own.
        sonic.giveShield(com.openggf.game.ShieldType.FIRE);
        int committed = 0;
        var refusals = new java.util.TreeMap<String, Integer>();
        for (int i = 0; i < team.size(); i++) {
            if (switchOnce(heroes, sprites, "switch " + i) == com.openggf.game.session.HeroesModeRuntime.OutcomeKind.COMMITTED) {
                committed++;
            } else if (heroes.lastOutcome() != null) {
                refusals.merge(String.valueOf(heroes.lastOutcome().refusal()), 1, Integer::sum);
            }
        }
        assertTrue(committed > team.size() / 2, "most switches committed: " + committed + " refusals " + refusals);

        // Team Super with only the Chaos Emeralds: every Tails joins without a form and draws the
        // gold shield through a presentation bank.
        for (int i = 0; i < team.size() && sprites.getMainPlayable() != sonic; i++) {
            switchOnce(heroes, sprites, "back to Sonic " + i);
        }
        for (int emerald = 0; emerald < 7; emerald++) GameServices.gameState().markEmeraldCollected(emerald);
        sprites.getMainPlayable().addRings(60);
        sprites.getMainPlayable().getSuperStateController().debugActivate();
        for (int frame = 0; frame < 4; frame++) {
            assertDoesNotThrow(() -> engine.getGameLoop().step(), "team Super frame " + frame);
            assertDoesNotThrow(sprites::draw, "team Super draw " + frame);
        }
        long goldShields = team.stream().filter(member -> member.isSuperSonic()
                && !member.getSuperStateController().isSuper()).count();
        assertTrue(goldShields >= sidekicks - 1, "the Tails draw the gold shield: " + goldShields);

        // The worst case outright: every member also holds a real shield bank.
        var provider = (com.openggf.game.sonic3k.Sonic3kObjectArtProvider) GameServices.module().getObjectArtProvider();
        for (var member : team) {
            assertDoesNotThrow(() -> provider.getShieldDplcRenderer(
                    com.openggf.game.sonic3k.Sonic3kObjectArtKeys.FIRE_SHIELD, member), member.getCode());
        }
    }

    @Test
    void aFixedTeamSharesFollowerArtWhereAHeroesTeamKeepsPrivateBanks() {
        // Negative control: without Heroes mode this many Tails make shared tail art cheaper
        // (from 18 followers; the body needs far more).
        launchWith(FITTING_MEMBERS - 1, "tails", false);
        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        var fixed = GameServices.sprites().getSidekicks();
        assertTrue(com.openggf.sprites.render.SharedPlayableArt.isShared(
                        fixed.get(1).getTailsTailsController().getRenderer()),
                "a later follower of a fixed team draws shared tail art");
    }

    @Test
    void aHeroesTeamSharesNoFollowerArt() {
        // Any member can become the leader, so every member keeps its private banks.
        launchWith(FITTING_MEMBERS - 1, "tails", true);
        assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
        for (var sidekick : GameServices.sprites().getSidekicks()) {
            assertFalse(com.openggf.sprites.render.SharedPlayableArt.isShared(sidekick.getSpriteRenderer()),
                    sidekick.getCode() + " body");
            assertFalse(com.openggf.sprites.render.SharedPlayableArt.isShared(
                    sidekick.getTailsTailsController().getRenderer()), sidekick.getCode() + " tail");
        }
    }

    /** Requests one forward switch and steps, drawing every frame, until it commits or drops. */
    private com.openggf.game.session.HeroesModeRuntime.OutcomeKind switchOnce(
            com.openggf.game.session.HeroesModeRuntime heroes, com.openggf.sprites.managers.SpriteManager sprites,
            String label) {
        var before = heroes.lastOutcome();
        heroes.requestSwitch(1);
        for (int frame = 0; frame < com.openggf.game.session.HeroesModeRuntime.BUFFER_FRAMES + 4; frame++) {
            assertDoesNotThrow(() -> engine.getGameLoop().step(), label);
            assertDoesNotThrow(sprites::draw, label);
            var outcome = heroes.lastOutcome();
            if (outcome != null && outcome != before
                    && outcome.kind() != com.openggf.game.session.HeroesModeRuntime.OutcomeKind.WAITING) {
                return outcome.kind();
            }
        }
        return com.openggf.game.session.HeroesModeRuntime.OutcomeKind.WAITING;
    }

    private void launchWith(int sidekicks, String character, boolean heroesMode) {
        services.configuration().setConfigValue(SonicConfiguration.HEROES_MODE, heroesMode);
        // Start where the intro hands Sonic control, so switches are not refused by its cutscene.
        services.configuration().setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, true);
        launchWith(sidekicks, character);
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
