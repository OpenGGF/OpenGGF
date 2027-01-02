package com.openggf.game;

import com.openggf.GameLoop;
import com.openggf.InputBindingFactory;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.AudioCommand;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.data.RomGame;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.game.dataselect.DataSelectSessionController;
import com.openggf.game.dataselect.NativeDataSelectLaunchFlow;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileApplier;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.HeroesModeRuntime;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.badniks.BuzzerBadnikInstance;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.badniks.BatbotBadnikInstance;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.game.soniccd.player.CdSonicAnimation;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RecordingUnderwaterPaletteUploadOps;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.RomCatalogueFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.sonic3k.objects.AizPlaneIntroInstance;
import com.openggf.game.sonic3k.objects.SuperTailsFlickyFlockObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_1;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/** Production boot, animation binding and Heroes control transfers with real cartridge and disc sources. */
@RequiresRom(SonicGame.SONIC_1)
class TestTeamDonations {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private final Map<SonicConfiguration, Object> overrides = new EnumMap<>(SonicConfiguration.class);
    private RomCatalogueFixture media;

    @BeforeEach
    void installMedia() {
        var config = GameServices.configuration();
        for (var key : SonicConfiguration.values()) {
            if (config.hasSessionOverride(key)) overrides.put(key, config.getConfigValue(key));
        }
        config.clearSessionOverrides();
        var s1 = RomTestUtils.ensureSonic1RomAvailable();
        var s2 = RomTestUtils.ensureSonic2RomAvailable();
        var s3k = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(s2 != null && s3k != null, "Sonic 2 and Sonic 3&K donor cartridges");
        media = RomCatalogueFixture.bind(config, GameServices.rom(),
                Map.of(RomGame.S1, s1.toPath(), RomGame.S2, s2.toPath(), RomGame.S3K, s3k.toPath()));
    }

    @AfterEach
    void restore() {
        GameServices.crossGameFeatures().resetState();
        GameServices.audio().clearDonorAudio();
        if (media != null) media.close();
        var config = GameServices.configuration();
        config.clearSessionOverrides();
        overrides.forEach(config::setSessionOverride);
        SessionManager.clear();
    }

    private HeadlessTestFixture boot(List<String> team, String choices) {
        return boot(SONIC_1, team, choices);
    }

    private HeadlessTestFixture boot(MasterTitleScreen.GameEntry game, List<String> team, String choices) {
        return boot(game, team, choices, 0, 0);
    }

    private HeadlessTestFixture boot(MasterTitleScreen.GameEntry game, List<String> team, String choices,
                                     int zone, int act) {
        var config = GameServices.configuration();
        var profile = LaunchProfile.stockFor(game).withDonations(DonationPlan.parse(GameId.fromCode(game.gameId), team, choices));
        new LaunchProfileApplier(config).apply(profile, game);
        config.setSessionOverride(SonicConfiguration.HEROES_MODE, true);
        return HeadlessTestFixture.builder().withZoneAndAct(zone, act).withCrossGameDonation(DonationPlan.CUSTOM).build();
    }

    @Test
    void portraitsReadTheChosenMediaAndReuseTheDecodedIcon() throws Exception {
        CdTestMedia.usaCue();
        var config = GameServices.configuration();
        var portraits = new TeamPortraits(config, com.openggf.data.RomImageCatalogue.forCurrentWorkingDirectory(config));
        for (GameId game : List.of(GameId.S1, GameId.S2, GameId.S3K, GameId.SCD)) {
            var stock = GameModuleRegistry.createStockModule(game);
            assertSame(stock.getPolicies().rules(), portraits.preview(game).rules());
            assertEquals(stock.supportsSidekick(), portraits.preview(game).supportsSidekick());
            for (String code : DonationPlan.stockCharacters(game)) {
                CharacterKey key = CharacterKey.builtin(code);
                var request = portraits.request(game, key);
                var icon = request.get(30, java.util.concurrent.TimeUnit.SECONDS);
                assertNotNull(icon, game + " " + code);
                assertTrue(icon.tiles().length >= 4);
                assertNotNull(icon.palette());
                assertSame(request, portraits.request(game, key));
            }
        }
    }

    @Test
    void sonic1PortraitIsTheSameFromBothRetailRevisions() throws Exception {
        String rev00 = System.getProperty("sonic1.rev00.rom.path");
        assumeTrue(rev00 != null, "Sonic 1 REV00 cartridge");
        var config = GameServices.configuration();
        var expected = sonic1Portrait(config);
        config.setSessionOverride(RomGame.S1.configurationKey(), rev00);
        var icon = sonic1Portrait(config);
        assertNotNull(icon, "REV00 keeps its life icon at its own address");
        for (int tile = 0; tile < 4; tile++) {
            for (int pixel = 0; pixel < 64; pixel++) {
                assertEquals(expected.tiles()[tile].getPixel(pixel % 8, pixel / 8),
                        icon.tiles()[tile].getPixel(pixel % 8, pixel / 8), "tile " + tile + " pixel " + pixel);
            }
        }
    }

    private static com.openggf.game.internal.DonorLifeArt.Portrait sonic1Portrait(
            com.openggf.configuration.SonicConfigurationService config) throws Exception {
        return new TeamPortraits(config, com.openggf.data.RomImageCatalogue.forCurrentWorkingDirectory(config))
                .request(GameId.S1, CharacterKey.SONIC).get(30, java.util.concurrent.TimeUnit.SECONDS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"s2", "s3k"})
    void borrowedTailsStandsOnGreenHillGrass(String donor) {
        var fixture = boot(List.of("tails"), donor);
        for (int i = 0; i < 40; i++) fixture.stepFrame(false, false, false, true, false);
        fixture.stepIdleFrames(150);

        var tails = fixture.sprite();
        assertFalse(tails.getAir());
        assertEquals(118, tails.getCentreX());
        var pose = PlayerResidentBanks.displayedBounds(tails.getSpriteRenderer(),
                PlayableSpriteInternalAccess.drawnMappingFrame(tails), false, false);
        // Green Hill 1 at X=118 has its floor at Y=961 (Sonic stands at 942).
        assertEquals(961, tails.getCentreY() + pose.maxY());
    }

    @Test
    void tailsAndKnucklesKeepTheirOwnArtAndAbilitiesOnTheSameTeam() {
        var fixture = boot(List.of("tails", "knuckles"), "s2,s3k;save=s3k");
        var team = fixture.gameplayMode().getHeroesMode().team();
        assertEquals(List.of(CharacterKey.TAILS, CharacterKey.KNUCKLES),
                team.stream().map(player -> player.characterKey()).toList());
        var tails = team.getFirst();
        var knuckles = team.getLast();
        assertEquals("s2", tails.currentCrossGameFeatures().getDonorGameId());
        assertEquals("s3k", knuckles.currentCrossGameFeatures().getDonorGameId());
        assertFalse(tails.getGameRules().playerCapability().tailsFlightEnabled());
        assertTrue(knuckles.getGameRules().playerCapability().glideAttacksEnabled());
        assertNotNull(tails.getTailsTailsController());
        assertNull(tails.getSuperStateController(), "Sonic 2 Tails has no Super form");
        assertNotNull(knuckles.getSuperStateController());
        assertNotSame(tails.getSpriteRenderer().getRenderContext(), knuckles.getSpriteRenderer().getRenderContext());
        assertTrue(CrossGameFeatureProvider.isS3kDonorActive());
        var menu = new DataSelectSessionController(GameServices.module().getDataSelectHostProfile());
        NativeDataSelectLaunchFlow.loadAvailableTeams(menu, "sonic,tails");
        assertEquals(new SelectedTeam("tails", List.of("knuckles")), menu.noSaveTeam());
        fixture.stepIdleFrames(12);
    }

    @ParameterizedTest
    @ValueSource(strings = {"oil", "time over"})
    @RequiresRom(SonicGame.SONIC_2)
    void borrowedSonicUsesTheNormalSonic2DeathSound(String cause) {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s3k",
                Sonic2ZoneConstants.ZONE_OOZ, 0);
        fixture.stepIdleFrames(10);
        var player = fixture.sprite();
        if (cause.equals("oil")) {
            player.setCentreX((short) 0x200);
            player.setCentreY((short) 0x700);
            player.setAir(true);
            fixture.camera().updatePosition(true);
        } else {
            GameServices.level().getLevelGamestate().setTimerFrames(10 * 3600 - 65);
        }
        var timeline = GameServices.audio().commandTimeline();
        int start = timeline.entryCount();
        for (int i = 0; i < 150 && !player.getDead(); i++) fixture.stepIdleFrames(1);
        assertTrue(player.getDead());
        assertEquals(cause.equals("time over"), GameServices.level().getLevelGamestate().isTimeOver());
        fixture.stepIdleFrames(5);
        var sounds = new java.util.ArrayList<Integer>();
        for (int i = start; i < timeline.entryCount(); i++) {
            if (timeline.entryAt(i).command() instanceof AudioCommand.PlaySfx sfx) sounds.add(sfx.sfxId());
        }
        assertTrue(sounds.contains(Sonic2Sfx.HURT.id), sounds::toString);
        assertFalse(sounds.contains(Sonic2Sfx.DROWN.id), sounds::toString);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void nativeTailsCanLeadADonatedKnucklesInSonic2() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("tails", "knuckles"), "s2,s3k");
        var team = fixture.gameplayMode().getHeroesMode().team();
        assertEquals(GameId.S2, GameServices.module().getGameId());
        assertEquals(2, team.size());
        assertEquals(CharacterKey.TAILS, team.getFirst().characterKey());
        assertFalse(CrossGameFeatureInternalAccess.donatedArt(team.getFirst()));
        assertFalse(team.getFirst().getGameRules().playerCapability().tailsFlightEnabled());
        assertEquals(CharacterKey.KNUCKLES, team.getLast().characterKey());
        assertTrue(team.getLast().getGameRules().playerCapability().glideAttacksEnabled());
        assertEquals("s3k", team.getLast().currentCrossGameFeatures().getDonorGameId());
        assertNotNull(team.getLast().getSuperStateController());
        assertFalse(CrossGameFeatureProvider.isS3kDonorActive());
        fixture.stepIdleFrames(12);
    }

    /** Sonic 2's art queue never serves S3K's separate tail sheet, so the tails must load when drawn. */
    @ParameterizedTest
    @CsvSource({"tails, sonic, 0", "sonic, tails, 1"})
    @RequiresRom(SonicGame.SONIC_2)
    void tailsBorrowedFromSonic3kShowsHisTailsInSonic2(String leader, String partner, int slot) {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of(leader, partner), "s3k,s3k");
        var tails = fixture.gameplayMode().getHeroesMode().team().get(slot);
        assertEquals(CharacterKey.TAILS, tails.characterKey());
        fixture.stepIdleFrames(12);
        tails.setAnimationId(5); // Wait: the tails swish as a separate sprite.
        var controller = tails.getTailsTailsController();
        controller.update();
        assertNotNull(controller.presentation(), "standing Tails has a separate tail pose");
        controller.draw();
        var bank = PlayerResidentBanks.capture(controller.getRenderer());
        boolean loaded = bank.sharedSlots() != null
                ? Arrays.stream(bank.sharedSlots()).anyMatch(source -> source >= 0)
                : Arrays.stream(bank.tiles()).anyMatch(TestTeamDonations::hasPixels);
        assertTrue(loaded, "drawing the tails loads their tiles");
    }

    private static boolean hasPixels(Pattern tile) {
        for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
            for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                if (tile.getPixel(x, y) != 0) return true;
            }
        }
        return false;
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void donatedTailsCanLeadANativeKnucklesInSonic3k() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("tails", "knuckles"), "s2,s3k");
        var team = fixture.gameplayMode().getHeroesMode().team();
        assertEquals(GameId.S3K, GameServices.module().getGameId());
        assertEquals(2, team.size());
        assertEquals("s2", team.getFirst().currentCrossGameFeatures().getDonorGameId());
        assertFalse(team.getFirst().getGameRules().playerCapability().tailsFlightEnabled());
        assertEquals(CharacterKey.KNUCKLES, team.getLast().characterKey());
        assertFalse(CrossGameFeatureInternalAccess.donatedArt(team.getLast()));
        assertTrue(team.getLast().getGameRules().playerCapability().glideAttacksEnabled());
        fixture.stepIdleFrames(12);
    }

    @Test
    void fourVersionsOfSonicKeepTheirOwnMovesAcrossControlTransfersAndRewind() throws java.io.IOException {
        CdTestMedia.usaCue();
        var fixture = boot(List.of("sonic", "sonic", "sonic", "sonic"), "s1,s2,s3k,scd");
        var heroes = fixture.gameplayMode().getHeroesMode();
        var team = heroes.team();
        assertEquals(4, team.size());
        assertFalse(CrossGameFeatureProvider.isS3kDonorActive(), "An S3K player does not select Data Select");
        assertFalse(team.getFirst().getGameRules().playerCapability().spindashEnabled());
        assertTrue(team.get(1).getGameRules().playerCapability().spindashEnabled());
        assertFalse(team.get(1).getGameRules().playerCapability().instaShieldEnabled());
        assertTrue(team.get(2).getGameRules().playerCapability().instaShieldEnabled());
        assertNotNull(team.get(2).getInstaShieldObject());
        assertTrue(team.getLast().getGameRules().playerCapability().timedChargeMoves());
        assertTrue(team.getFirst().getGameRules().playerMovement().inputAlwaysCapsGroundSpeed());
        assertFalse(team.getLast().getGameRules().playerMovement().inputAlwaysCapsGroundSpeed());
        assertFalse(team.getLast().getGameRules().playerCapability().spindashEnabled());
        for (int i = 0; i < team.size(); i++) {
            var member = team.get(i);
            assertEquals(i, PlayableSpriteInternalAccess.launchTeamSlot(member));
            assertNotNull(member.getSpriteRenderer());
            assertNotNull(member.getAnimationSet().getScript(member.resolveAnimationId(CanonicalAnimation.WALK)));
        }
        assertEquals(List.of("s2", "s3k", "scd"), team.stream().skip(1)
                .map(body -> body.currentCrossGameFeatures().getDonorGameId()).toList());
        fixture.stepIdleFrames(30);
        var registry = fixture.gameplayMode().getRewindRegistry();
        var snapshot = registry.capture();
        for (int i = 1; i < team.size(); i++) {
            heroes.requestSwitch(1);
            fixture.stepIdleFrames(1);
            assertNotNull(heroes.lastOutcome());
            assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, heroes.lastOutcome().kind(), heroes.lastOutcome().toString());
            assertSame(team.get(i), GameServices.sprites().getMainPlayable());
            assertEquals(i, PlayableSpriteInternalAccess.launchTeamSlot(heroes.lastOutcome().newLeader()));
        }
        registry.restore(snapshot);
        assertSame(team.getFirst(), GameServices.sprites().getMainPlayable());
        assertTrue(team.getLast().getGameRules().playerCapability().timedChargeMoves());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void aDifferentNativeSaveRosterGetsOnlyTheSharedRules() throws java.io.IOException {
        boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s2");
        // The profile would use the native Knuckles patch, with charge moves switched off.
        // This slot was saved as Sonic and Tails, so it runs on the regular Sonic 2 module.
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, "s2+charge=s1;speed=s1;save=s3k");
        var saved = new SelectedTeam("sonic", List.of("tails"));
        var save = SaveSessionContext.forSlot("s2", 1, saved, 0, 0);
        var world = SessionManager.getCurrentWorldSession();
        var root = world.rootGameModule();
        var gameplay = SessionManager.openGameplaySession(root, root, world.getDataSource(), save);
        GameplaySessionFactory.attachManagers(gameplay, EngineServices.current());
        GameServices.crossGameFeatures().initialize(DonationPlan.CUSTOM);
        var team = GameplayTeamBootstrap.registerActiveTeam(root, GameServices.sprites(), config);

        assertSame(team.mainSprite().getGameRules(), GameServices.crossGameFeatures().getHybridPolicies().rules());
        assertEquals(CharacterKey.SONIC, team.mainSprite().characterKey());
        assertEquals(CharacterKey.TAILS, team.sidekicks().getFirst().characterKey());
        for (var player : List.of(team.mainSprite(), team.sidekicks().getFirst())) {
            assertTrue(player.getGameRules().playerMovement().inputAlwaysCapsGroundSpeed());
            assertTrue(player.getGameRules().playerCapability().spindashEnabled());
            assertFalse(CrossGameFeatureInternalAccess.donatedArt(player));
        }
        var outsideTeam = new com.openggf.sprites.playable.Sonic("sonic", (short) 100, (short) 600);
        assertFalse(outsideTeam.getGameRules().playerMovement().inputAlwaysCapsGroundSpeed());
    }

    @Test
    void movementSoundsFollowTheirOwnSlotAndMissingCuesFollowTheMove() {
        var fixture = boot(List.of("sonic", "sonic"), "s1+sound=s3k,s1+charge=s2");
        var team = fixture.gameplayMode().getHeroesMode().team();
        var audio = org.mockito.Mockito.mock(com.openggf.audio.AudioManager.class);
        var jump = com.openggf.audio.GameSound.JUMP;
        var charge = com.openggf.audio.GameSound.SPINDASH_CHARGE;
        com.openggf.sprites.playable.PlayerAbilityAudio.play(team.getFirst(), jump, audio);
        org.mockito.Mockito.verify(audio).playDonorSfx("s3k",
                GameModuleRegistry.createStockModule(GameId.S3K).getAudioProfile().getSoundMap().get(jump));
        assertFalse(CrossGameFeatureInternalAccess.playDonatedAbilitySound(team.getLast(), audio, jump),
                "The second player's jump is native even when another member borrows the same cue");
        com.openggf.sprites.playable.PlayerAbilityAudio.play(team.getLast(), charge, audio);
        org.mockito.Mockito.verify(audio).playDonorSfx("s2",
                GameModuleRegistry.createStockModule(GameId.S2).getAudioProfile().getSoundMap().get(charge));
    }

    @Test
    void borrowedRollReleasesTheHeldCdVoiceOnceWithCartridgeMoves() throws Exception {
        CdTestMedia.usaCue();
        var fixture = boot(List.of("sonic"), "s3k+sound=scd");
        var audio = GameServices.audio();
        var module = GameServices.module();
        AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                module.getAudioProfile(), module.getPolicies().audio());
        fixture.stepIdleFrames(60);
        var timeline = audio.commandTimeline();
        int start = timeline.entryCount();
        for (int i = 0; i < 50; i++) fixture.stepFrame(false, false, false, true, false);
        fixture.stepFrame(false, true, false, false, false);
        assertTrue(fixture.sprite().getRolling());
        audio.presentFrame(PresentationMode.FORWARD);
        fixture.stepIdleFrames(360);
        assertFalse(fixture.sprite().getRolling());
        audio.presentFrame(PresentationMode.FORWARD);
        assertEquals(List.of(0x9C, 0xAB), timeline.entries().stream().skip(start)
                .map(entry -> entry.command()).filter(AudioCommand.PlaySfx.class::isInstance)
                .map(AudioCommand.PlaySfx.class::cast).filter(effect -> "scd".equals(effect.donorGameId()))
                .map(AudioCommand.PlaySfx::sfxId).toList());
        assertTrue(audio.captureLogicalSnapshot().presentation().voices().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void clearingSpindashStopsTheCdChargeUnlessTheDashReleases(boolean launch) throws Exception {
        CdTestMedia.usaCue();
        var fixture = boot(List.of("sonic"), "s3k+sound=scd");
        var audio = GameServices.audio();
        var module = GameServices.module();
        AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                module.getAudioProfile(), module.getPolicies().audio());
        fixture.stepIdleFrames(60);
        var timeline = audio.commandTimeline();
        int start = timeline.entryCount();
        fixture.stepFrame(false, true, false, false, false);
        fixture.stepFrame(false, true, false, false, true);
        assertTrue(fixture.sprite().getSpindash());
        if (launch) fixture.sprite().setSpindash(false); // Catapult, plunger and cloud launch.
        fixture.stepIdleFrames(3);
        assertFalse(fixture.sprite().getSpindash());
        assertEquals(List.of(0x9C, launch ? 0xAB : 0x91), timeline.entries().stream().skip(start)
                .map(entry -> entry.command()).filter(AudioCommand.PlaySfx.class::isInstance)
                .map(AudioCommand.PlaySfx.class::cast).filter(effect -> "scd".equals(effect.donorGameId()))
                .map(AudioCommand.PlaySfx::sfxId).toList());
    }

    @Test
    void borrowedPeelOutStopsOnceOnCancellationAndLeavesIdleMusicAlone() throws Exception {
        CdTestMedia.usaCue();
        var fixture = boot(List.of("sonic"), "s1+charge=scd");
        var audio = GameServices.audio();
        var module = GameServices.module();
        AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                module.getAudioProfile(), module.getPolicies().audio());
        fixture.stepIdleFrames(60);
        var timeline = audio.commandTimeline();
        int start = timeline.entryCount();
        fixture.stepIdleFrames(3);
        fixture.stepFrame(true, false, false, false, false);
        fixture.stepFrame(true, false, false, false, true);
        fixture.stepFrame(true, false, false, false, false);
        audio.presentFrame(PresentationMode.FORWARD);
        var held = audio.captureLogicalSnapshot().presentation();
        fixture.stepIdleFrames(4);
        audio.presentFrame(PresentationMode.FORWARD);
        assertEquals(List.of(0x9C, 0xAB), timeline.entries().stream().skip(start)
                .map(entry -> entry.command()).filter(AudioCommand.PlaySfx.class::isInstance)
                .map(AudioCommand.PlaySfx.class::cast).filter(effect -> "scd".equals(effect.donorGameId()))
                .map(AudioCommand.PlaySfx::sfxId).toList());
        assertTrue(held.voices().stream().anyMatch(voice -> voice instanceof
                com.openggf.audio.presentation.PresentationVoiceSnapshot.Sample sample && sample.looping()));
        assertTrue(held.smpsLogical().sequencers().stream().noneMatch(entry -> entry.sfx()),
                "The charge must leave cartridge music channels alone");
        assertTrue(audio.captureLogicalSnapshot().presentation().voices().isEmpty());
    }

    @Test
    void nativeSonicCanChargeAndReleaseACdPeelOutWithoutBorrowingCdArt() throws Exception {
        CdTestMedia.usaCue();
        var fixture = boot(List.of("sonic"), "s1+charge=scd");
        var player = fixture.sprite();
        assertFalse(CrossGameFeatureInternalAccess.donatedArt(player));
        var movement = assertInstanceOf(com.openggf.sprites.managers.PlayableSpriteMovement.class,
                player.getMovementManager());
        fixture.stepIdleFrames(60);
        fixture.stepFrame(true, false, false, false, false);
        fixture.stepFrame(true, false, false, false, true);
        assertEquals(1, movement.timedChargeTimer());
        for (int i = 0; i < 32; i++) fixture.stepFrame(true, false, false, false, false);
        assertEquals(30, movement.timedChargeTimer());
        fixture.stepIdleFrames(1);
        assertEquals(0, movement.timedChargeTimer());
        assertTrue(player.getGSpeed() > player.getMax());
    }

    @Test
    void tailsCanUseFlightWithTheSonic2SheetAndItsRevDash() {
        var fixture = boot(List.of("tails"), "s2+moves=s3k+charge=s2");
        var player = fixture.sprite();
        assertEquals("s2", player.currentCrossGameFeatures().getDonorGameId());
        assertTrue(player.getGameRules().playerCapability().tailsFlightEnabled());
        assertNotNull(player.getTailsTailsController());
        fixture.stepIdleFrames(60);
        fixture.stepFrame(false, false, false, false, true);
        fixture.stepIdleFrames(6);
        fixture.stepFrame(false, false, false, false, true);
        fixture.stepIdleFrames(6);
        assertTrue(player.getTailsFlightController().isActive());
        assertNotNull(player.getSpriteRenderer());
        var pose = player.getAnimationId();
        player.getSuperStateController().debugActivate();
        assertEquals(com.openggf.sprites.playable.SuperState.TRANSFORMING, player.getSuperStateController().getState());
        assertEquals(pose, player.getForcedAnimationId(), "The S2 sheet has no Super Tails transformation");
    }

    @ParameterizedTest
    @ValueSource(strings = {"s2", "s3k"})
    void borrowedSuperLeavesTheLockedSonic1BossSongPlaying(String moves) {
        var fixture = boot(List.of("sonic"), "s1+moves=" + moves);
        GameServices.gameState().setScreenLocked(true);
        try {
            assertBorrowedFormKeepsBossMusic(fixture.sprite(), () -> fixture.stepIdleFrames(1));
        } finally {
            GameServices.gameState().setScreenLocked(false);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"s2", "s3k"})
    void borrowedSuperLeavesThePalmtreePanicBossSongPlaying(String moves) throws Exception {
        configureCdTeam("scd+moves=" + moves + ",scd");
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var stage = CdStagePayload.R13D;
            var loop = boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            for (int i = 0; i < 240; i++) loop.step();
            var player = GameServices.sprites().getMainPlayable();
            var flags = ((com.openggf.game.soniccd.level.CdLevel) GameServices.level().getCurrentLevel()).flags();
            com.openggf.sprites.NativePositionOps.writeXPosResetSubpixel(player, 0xB60);
            com.openggf.sprites.NativePositionOps.writeYPosResetSubpixel(player, 0x90);
            GameServices.camera().setX((short) 0xAC0);
            for (int i = 0; i < 180 && !flags.bossMusic; i++) loop.step();
            assertTrue(flags.bossMusic, "Eggman has raised the camera and issued SCMD_BOSSMUS");
            assertBorrowedFormKeepsBossMusic(player, loop::step);
        }
    }

    private static void assertBorrowedFormKeepsBossMusic(
            com.openggf.sprites.playable.AbstractPlayableSprite player, Runnable step) {
        var timeline = GameServices.audio().commandTimeline();
        int start = timeline.entryCount();
        List<Integer> music = new java.util.ArrayList<>();
        GameServices.audio().setRequestObserver((kind, id) -> {
            if (kind == com.openggf.audio.AudioRequestObserver.RequestClass.MUSIC) music.add(id);
        });
        try {
            player.giveInvincibility(1);
            for (int tick = 0; tick < 8; tick++) step.run();
            assertEquals(0, player.getInvincibleFrames());
            var controller = player.getSuperStateController();
            controller.debugActivate();
            for (int i = 0; i < 60; i++) step.run();
            assertTrue(player.isSuperSonic());
            controller.debugDeactivate();
            for (int i = 0; i < 16; i++) step.run();
            assertFalse(player.isSuperSonic());
            assertEquals(List.of(), timeline.entries().stream().skip(start).map(entry -> entry.command())
                    .filter(command -> command instanceof AudioCommand.PlayMusic || command instanceof AudioCommand.StopMusic)
                    .toList());
            assertEquals(List.of(), music, "No stage or stop-disc request during either expiry");
        } finally {
            GameServices.audio().setRequestObserver(null);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"s2", "s3k"})
    void borrowedSuperPhysicsKeepTheSonic1Sheet(String moves) {
        var fixture = boot(List.of("sonic"), "s1+moves=" + moves);
        var player = fixture.sprite();
        var scripts = player.getAnimationSet();
        var art = player.getSpriteRenderer();
        var controller = player.getSuperStateController();
        controller.debugActivate();
        assertSame(art, player.getSpriteRenderer());
        assertSame(scripts, player.getAnimationSet());
        fixture.stepIdleFrames(60);
        assertEquals(com.openggf.sprites.playable.SuperState.SUPER, controller.getState());
        assertSame(art, player.getSpriteRenderer());
        assertSame(scripts, player.getAnimationSet());
        var powered = controller.captureRewindState();
        controller.debugDeactivate();
        controller.restoreRewindState(powered);
        assertSame(art, player.getSpriteRenderer());
        assertSame(scripts, player.getAnimationSet());
        if (moves.equals("s3k")) {
            GameServices.level().refreshPlayableSpriteArt();
            assertSame(controller, player.getSuperStateController());
            assertEquals(com.openggf.sprites.playable.SuperState.SUPER, controller.getState());
            assertEquals(scripts.getScriptCount(), player.getAnimationSet().getScriptCount());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void soloSonicKeepsHisBluesWhenTransformingAgainMidFade() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic"),
                "s3k", Sonic3kZoneIds.ZONE_CNZ, 1);
        fixture.stepIdleFrames(120);
        var normal = sonicBlues();
        var form = fixture.sprite().getSuperStateController();
        form.debugActivate();
        fixture.stepIdleFrames(60);
        form.debugDeactivate();
        fixture.stepIdleFrames(16);
        assertNotEquals(normal, sonicBlues());

        form.debugActivate();
        fixture.stepIdleFrames(60);
        form.debugDeactivate();
        fixture.stepIdleFrames(40);
        assertEquals(normal, sonicBlues());
    }

    @Test
    void stoppedTimerEndsTeamSuperEvenWhenOneMemberMissedReversion() {
        var fixture = boot(List.of("sonic", "sonic", "sonic"), "s2,s2,s1+moves=s3k");
        var team = fixture.gameplayMode().getHeroesMode().team();
        fixture.stepIdleFrames(60);
        var leader = team.getFirst();
        var colours = team.getLast().getSpriteRenderer().getRenderContext().getPalette(0);
        var normal = colours.deepCopy();
        var progress = leader.currentGameState();
        for (int i = 0; i < progress.getChaosEmeraldCount(); i++) progress.markEmeraldCollected(i);
        leader.getSuperStateController().debugActivate();
        fixture.stepIdleFrames(90);
        assertTrue(team.stream().allMatch(AbstractPlayableSprite::isSuperSonic));
        assertFalse(normal.dataEquals(colours));

        // Rejoining before the fade completes must keep the original colours.
        team.getLast().getSuperStateController().debugDeactivate();
        fixture.stepIdleFrames(60);
        assertTrue(team.getLast().isSuperSonic());

        // Only the returning partner missed control. The other two have
        // started fading back before the next Heroes frame boundary.
        leader.currentLevelState().pauseTimer();
        leader.getSuperStateController().update();
        team.getLast().getSuperStateController().update();
        assertTrue(team.get(1).isSuperSonic());
        fixture.stepIdleFrames(60);
        for (var member : team) {
            assertFalse(member.isSuperSonic());
            assertFalse(member.isObjectControlled());
            assertFalse(member.isControlLocked());
        }
        assertTrue(normal.dataEquals(colours));
    }

    /** The level's own Sonic colours also draw the lives icon, whichever sheet or moves the player has. */
    @ParameterizedTest
    @ValueSource(strings = {"s3k", "s3k+sprites=s1", "s3k+moves=s2"})
    @RequiresRom(SonicGame.SONIC_3K)
    void theAngelIslandIntroHandsBackTheLevelsSonicColours(String choices) {
        GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic"), choices);
        var normal = sonicBlues();
        for (int i = 0; i < 1_200 && sonicBlues().equals(normal); i++) fixture.stepIdleFrames(1);
        assertNotEquals(normal, sonicBlues(), "the intro turns Sonic gold");
        for (int i = 0; i < 1_200 && AizPlaneIntroInstance.getActiveIntroInstance() != null; i++) fixture.stepIdleFrames(1);
        assertNull(AizPlaneIntroInstance.getActiveIntroInstance(), "the intro ends");
        fixture.stepIdleFrames(60);
        assertEquals(normal, sonicBlues());
    }

    /** The intro's fade ends on S3K Sonic's blues, which are in a different order in Sonic 1's palette. */
    @ParameterizedTest
    @ValueSource(strings = {"s1+moves=s3k", "s2+moves=s3k"})
    @RequiresRom(SonicGame.SONIC_3K)
    void theAngelIslandIntroHandsBackABorrowedSonicsOwnColours(String choices) {
        GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic"), choices);
        var own = fixture.sprite().getSpriteRenderer().getRenderContext().getPalette(0);
        assertNotSame(GameServices.level().getCurrentLevel().getPalette(0), own);
        var normal = blues(own);
        assertNotEquals(sonicBlues(), normal, "the two games order Sonic's blues differently");
        boolean faded = false;
        for (int i = 0; i < 2_400 && AizPlaneIntroInstance.getActiveIntroInstance() != null; i++) {
            fixture.stepIdleFrames(1);
            faded |= !blues(own).equals(normal);
        }
        assertNull(AizPlaneIntroInstance.getActiveIntroInstance(), "the intro ends");
        for (int i = 0; i < 60; i++) {
            fixture.stepIdleFrames(1);
            faded |= !blues(own).equals(normal);
        }
        assertTrue(faded, "the fade reaches the player's own palette");
        assertEquals(normal, blues(fixture.sprite().getSpriteRenderer().getRenderContext().getPalette(0)));
    }

    /** A borrowed leader's face is drawn with the donor's palette, so it must be the donor's face. */
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void theLivesIconAfterAHeroesSwitchMatchesABorrowedTailsInSonic2() throws Exception {
        assertBorrowedFace(MasterTitleScreen.GameEntry.SONIC_2, "sonic", "s2", "tails", "s3k", 0, 0);
    }

    @ParameterizedTest
    @CsvSource({"tails, s2", "sonic, s1"})
    @RequiresRom(SonicGame.SONIC_3K)
    void theLivesIconAfterAHeroesSwitchMatchesTheBorrowedPaletteInSonic3k(String character, String donor) throws Exception {
        assertBorrowedFace(MasterTitleScreen.GameEntry.SONIC_3K, "knuckles", "s3k", character, donor, 0, 0);
    }

    /** #1987: the same team in the two games that kept the starting character's icon. */
    @Test
    void theLivesIconFollowsTheLeaderInSonic1() throws Exception {
        var fixture = boot(SONIC_1, ICON_TEAM, "s1,s2,s3k,s3k");
        fixture.stepIdleFrames(12);
        assertLivesIconFollows(ICON_TEAM.size(), () -> fixture.stepIdleFrames(1), TestTeamDonations::hudFace);
    }

    /** The level load gives these starters the host's own face. */
    @Test
    void aBorrowedStarterShowsTheirOwnLivesIconInSonic1() throws Exception {
        assertBorrowedFace(SONIC_1, "sonic", "s3k", "sonic", "s1", 0, 0);
    }

    @ParameterizedTest
    @CsvSource({"sonic, s1", "tails, s3k"})
    @RequiresRom(SonicGame.SONIC_2)
    void aBorrowedStarterShowsTheirOwnLivesIconInSonic2(String first, String donor) throws Exception {
        assertBorrowedFace(MasterTitleScreen.GameEntry.SONIC_2, first, donor, "sonic", "s2", 0, 0);
    }

    /** Angel Island's opening holds the controls, so this starts in Carnival Night 2. */
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void aBorrowedStarterShowsTheirOwnLivesIconInSonic3k() throws Exception {
        assertBorrowedFace(MasterTitleScreen.GameEntry.SONIC_3K, "sonic", "s2", "sonic", "s3k",
                com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_CNZ, 1);
    }

    private static com.openggf.level.Pattern[] hudFace() {
        var art = com.openggf.level.LevelHudCoverAccess.staticArt(GameServices.level());
        int face = art.livesFrame().pieces().getFirst().tileIndex();
        return Arrays.copyOfRange(art.patterns(), face, face + 4);
    }

    @Test
    void theLivesIconFollowsTheLeaderInSonicCd() throws Exception {
        configureCdTeam(ICON_TEAM, "scd,s2,s3k,s3k");
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(disc, new SonicCdGameModule(), 0, 0);
            for (int i = 0; i < 240; i++) loop.step();
            assertLivesIconFollows(ICON_TEAM.size(), loop::step, () -> {
                var sheet = GameServices.level().getObjectRenderManager().getSheet(
                        com.openggf.game.soniccd.objects.art.CdObjectArtProvider.HUD);
                var icon = sheet.getFrame(1).pieces().getFirst();
                var leader = GameServices.sprites().getMainPlayable();
                assertEquals(CrossGameFeatureInternalAccess.donatedArt(leader)
                        ? leader.getSpriteRenderer().getRenderContext().getEffectivePaletteLine(0) : 0, icon.paletteIndex());
                return Arrays.copyOfRange(sheet.getPatterns(), icon.tileIndex(), icon.tileIndex() + 4);
            });
        }
    }

    private static final List<String> ICON_TEAM = List.of("sonic", "tails", "knuckles", "sonic");

    private static void assertLivesIconFollows(int members, Runnable step,
                                               java.util.function.Supplier<com.openggf.level.Pattern[]> icon) throws Exception {
        var mode = SessionManager.getCurrentGameplayMode();
        var heroes = mode.getHeroesMode();
        var start = pixels(icon.get());
        assertOwnFace(start);
        for (int i = 1; i <= members; i++) {
            var previous = pixels(icon.get());
            var before = mode.getRewindRegistry().capture();
            for (int idle = 0; idle < 5; idle++) step.run();
            heroes.requestSwitch(1);
            step.run();
            assertSame(heroes.team().get(i % members), GameServices.sprites().getMainPlayable());
            var shown = pixels(icon.get());
            assertNotEquals(previous, shown, "leader " + i);
            assertOwnFace(shown);
            if (i == members) assertEquals(start, shown);
            for (int idle = 0; idle < 40; idle++) step.run();
            var after = mode.getRewindRegistry().capture();
            // Held rewind draws the restored frame before the level runs again.
            mode.getRewindRegistry().restore(before);
            assertEquals(previous, pixels(icon.get()), "rewound to before leader " + i);
            mode.getRewindRegistry().restore(after);
            assertEquals(shown, pixels(icon.get()), "forward again to leader " + i);
        }
    }

    /** A borrowed leader shows their own cartridge's face. */
    private static void assertOwnFace(List<Integer> shown) throws Exception {
        var leader = GameServices.sprites().getMainPlayable();
        if (CrossGameFeatureInternalAccess.donatedArt(leader)) {
            assertEquals(pixels(Arrays.copyOf(CrossGameFeatureInternalAccess.loadLifeArt(
                    leader.currentCrossGameFeatures(), leader.characterKey().persisted()), 4)), shown);
        }
    }

    private static List<Integer> pixels(com.openggf.level.Pattern[] tiles) {
        return Arrays.stream(tiles).flatMap(tile -> java.util.stream.IntStream.range(0, 64)
                .mapToObj(i -> (int) tile.getPixel(i % 8, i / 8))).toList();
    }

    private void assertBorrowedFace(MasterTitleScreen.GameEntry game, String first, String firstGame,
                                    String second, String secondGame, int zone, int act) throws Exception {
        var fixture = boot(game, List.of(first, second), firstGame + "," + secondGame, zone, act);
        assertEquals(game.gameId, GameServices.module().getGameId().code());
        fixture.stepIdleFrames(12);
        assertLivesIconFollows(2, () -> fixture.stepIdleFrames(1), TestTeamDonations::hudFace);
    }

    private static List<Integer> sonicBlues() {
        return blues(GameServices.level().getCurrentLevel().getPalette(0));
    }

    private static List<Integer> blues(com.openggf.level.Palette line) {
        return java.util.stream.IntStream.rangeClosed(2, 4)
                .mapToObj(i -> PaletteWriteSupport.segaWordFromColor(line.getColor(i))).toList();
    }

    @Test
    void liveHeroesSwitchesOncePerBoundXOrZPressAndRespectsProtectedInput() {
        var fixture = boot(List.of("sonic", "sonic", "sonic"), "s1,s2,s3k");
        var heroes = fixture.gameplayMode().getHeroesMode();
        var team = heroes.team();
        fixture.stepIdleFrames(30);
        assertTrue(heroes.usesSwitchControls());
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.P1_X, GLFW_KEY_X);
        config.setSessionOverride(SonicConfiguration.P1_Z, GLFW_KEY_Z);
        var input = new InputHandler(InputBindingFactory.supplier(config));
        var loop = new GameLoop(input);
        loop.setGameplayMode(fixture.gameplayMode());
        loop.setGameMode(GameMode.LEVEL);
        var sprites = GameServices.sprites();
        input.handleKeyEvent(GLFW_KEY_Z, GLFW_PRESS);
        loop.step();
        assertSame(team.get(1), sprites.getMainPlayable());
        loop.step();
        assertSame(team.get(1), sprites.getMainPlayable(), "a held Z does not switch again");
        input.handleKeyEvent(GLFW_KEY_Z, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
        loop.step();
        assertSame(team.getFirst(), sprites.getMainPlayable());
        assertEquals(0, input.logical().player1().heldMask(), "no native movement or jump");

        // The game loop protects user recordings, movie playback, traces and demos.
        SpriteManagerInternalAccess.suppressLiveDebugInput(sprites, true);
        input.handleKeyEvent(GLFW_KEY_Z, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        assertEquals(1, input.heroesSwitchPress(-1, -1), "the input still carries a forward press");
        sprites.publishHeldInputForLevelEvents(input);
        assertSame(team.getFirst(), sprites.getMainPlayable(), "protected input cannot switch leaders");
    }

    @Test
    void switchingToASonicWithBorrowedMovesDoesNotRecolourTheFirstSonic() {
        var fixture = boot(List.of("sonic", "sonic"), "s1,s1+moves=s2");
        var heroes = fixture.gameplayMode().getHeroesMode();
        var second = heroes.team().getLast();
        fixture.stepIdleFrames(30);
        heroes.requestSwitch(1);
        fixture.stepIdleFrames(1);
        assertSame(second, GameServices.sprites().getMainPlayable());
        var firstPalette = GameServices.level().getCurrentLevel().getPalette(0);
        var normal = firstPalette.deepCopy();
        second.getSuperStateController().debugActivate();
        fixture.stepIdleFrames(50);
        assertTrue(normal.dataEquals(firstPalette), "Only the second Sonic can transform");
        assertFalse(normal.dataEquals(second.getSpriteRenderer().getRenderContext().getPalette(0)));
    }

    @ParameterizedTest
    @CsvSource({Sonic1ZoneConstants.ZONE_LZ + ", 0", Sonic1ZoneConstants.ZONE_SBZ + ", 2"})
    void cdSonicUsesSonic1StageWaterAsAPartner(int zone, int act) throws Exception {
        CdTestMedia.usaCue();
        var fixture = boot(SONIC_1, List.of("sonic", "sonic"), "s1,scd", zone, act);
        var partner = fixture.gameplayMode().getHeroesMode().team().getLast();
        var level = GameServices.level();
        var water = GameServices.water().getUnderwaterPalette(level.getFeatureZoneId(), level.getFeatureActId())[0];
        var row = partner.getSpriteRenderer().getRenderContext().getUnderwaterPalette(0);
        assertTrue(water.dataEquals(assertInstanceOf(Palette.class, row)));
        assertNotSame(water, row, "Super colours must not change the stage palette");
    }

    @Test
    void rewindRestoresTheScrapBrainAct3WaterPalette() {
        var fixture = boot(SONIC_1, List.of("sonic"), "s1+moves=s2",
                Sonic1ZoneConstants.ZONE_SBZ, 2);
        var level = GameServices.level();
        assertNotEquals(level.getRomZoneId(), level.getFeatureZoneId());
        var row = GameServices.waterOrNull().getUnderwaterPalette(
                level.getFeatureZoneId(), level.getFeatureActId())[0];
        var normal = row.deepCopy();
        var rewind = fixture.gameplayMode().getRewindRegistry();
        var snapshot = rewind.capture();
        fixture.sprite().getSuperStateController().debugActivate();
        fixture.stepIdleFrames(50);
        assertFalse(normal.dataEquals(row));
        rewind.restore(snapshot);
        assertTrue(normal.dataEquals(row), "Restore the water row the stage is displaying");
    }

    private void configureCdTeam(String choices) {
        configureCdTeam(List.of("sonic", "sonic"), choices);
    }

    private void configureCdTeam(List<String> team, String choices) {
        var config = GameServices.configuration();
        var game = MasterTitleScreen.GameEntry.SONIC_CD;
        var plan = DonationPlan.parse(GameId.SCD, team, choices);
        new LaunchProfileApplier(config).apply(LaunchProfile.stockFor(game).withDonations(plan), game);
        config.setSessionOverride(SonicConfiguration.HEROES_MODE, true);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2}) // Up for Peel-Out, Down for Spin Dash
    void hurtReleasesTheCdChargeEvenWhenTailsBorrowsMoves(int direction) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.enableAudio();
            configureCdTeam(List.of("sonic", "tails"), "scd,s2");
            game.boot(DISC.borrow(), new SonicCdGameModule(), 0, 0, settings);
            var audio = GameServices.audio();
            var player = game.player();
            for (int i = 0; i < 180; i++) game.step(null);
            var timeline = audio.commandTimeline();
            int start = timeline.entryCount();
            for (int i = 0; i < 20; i++) {
                boolean press = i == 8;
                game.step(new Bk2FrameInput(i, direction | (press ? 16 : 0), press ? 1 : 0, false, ""));
                game.loop().presentOuterFrame(false, false);
            }
            assertTrue(SpinDashState.chargeUnderWay(player));
            player.addRings(3);
            assertTrue(player.applyHurt(player.getCentreX() + 10));
            for (int i = 0; i < 6; i++) {
                game.step(null);
                game.loop().presentOuterFrame(false, false);
            }
            assertFalse(SpinDashState.chargeUnderWay(player));
            var effects = timeline.entries().stream().skip(start).map(entry -> entry.command())
                    .filter(AudioCommand.PlaySfx.class::isInstance).map(AudioCommand.PlaySfx.class::cast)
                    .map(AudioCommand.PlaySfx::sfxId).toList();
            assertTrue(effects.contains(0x93), "The hit must still sound");
            assertEquals(List.of(0x9C, 0xAB), effects.stream().filter(id -> id == 0x9C || id == 0xAB).toList());
        }
    }

    @Test
    void cdShoesWaitForTheBorrowedSuperTrackToFinish() throws Exception {
        configureCdTeam("scd+moves=s3k,scd");
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(DISC.borrow(), new SonicCdGameModule(), 0, 0);
            for (int i = 0; i < 240; i++) loop.step();
            var team = SessionManager.getCurrentGameplayMode().getHeroesMode().team();
            var leader = team.getFirst();
            leader.addRings(99);
            com.openggf.game.internal.HostedSuperForm.forPlayer(leader).giveAllCollectibles();
            assertTrue(leader.getSuperStateController().activateFromAirAbility());
            for (int i = 0; i < 100; i++) loop.step();
            var requests = new java.util.ArrayList<Integer>();
            var audio = GameServices.audio();
            audio.setRequestObserver((kind, id) -> {
                if (kind == com.openggf.audio.AudioRequestObserver.RequestClass.MUSIC) requests.add(id);
            });
            try {
                for (var wearer : team) {
                    wearer.giveSpeedShoes(8);
                    for (int i = 0; i < 10; i++) loop.step();
                    assertTrue(leader.isSuperSonic());
                    assertFalse(wearer.hasSpeedShoes());
                    assertEquals(List.of(), requests);
                }
                // The reverse order must not start the stage a second time.
                team.getLast().giveSpeedShoes(12);
                leader.giveSpeedShoes(8);
                leader.getSuperStateController().debugDeactivate();
                assertEquals(List.of(GameServices.level().getCurrentLevelMusicId()), requests);
                var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
                var restored = rewind.capture();
                for (int pass = 0; pass < 2; pass++) {
                    if (pass != 0) rewind.restore(restored);
                    requests.clear();
                    for (int i = 0; i < 14; i++) loop.step();
                    assertFalse(team.getLast().hasSpeedShoes());
                    assertTrue(requests.isEmpty(), "The stage song must continue across both expiries");
                }
            } finally {
                audio.setRequestObserver(null);
            }
        }
    }

    @Test
    void twoCdSonicsHaveIndependentStageColoursWhenOneBorrowsSuperMoves() throws Exception {
        configureCdTeam("scd,scd+moves=s2");
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(disc, new SonicCdGameModule(), 0, 0);
            var heroes = SessionManager.getCurrentGameplayMode().getHeroesMode();
            var second = heroes.team().getLast();
            assertEquals(2, heroes.team().size());
            for (int i = 0; i < 240; i++) loop.step();
            heroes.requestSwitch(1);
            loop.step();
            assertSame(second, GameServices.sprites().getMainPlayable());
            var firstPalette = GameServices.level().getCurrentLevel().getPalette(0);
            var normal = firstPalette.deepCopy();
            var ownPalette = second.getSpriteRenderer().getRenderContext().getPalette(0);
            assertTrue(normal.dataEquals(ownPalette));
            second.getSuperStateController().debugActivate();
            for (int i = 0; i < 50; i++) loop.step();
            assertTrue(normal.dataEquals(firstPalette), "The CD stage line still belongs to the first Sonic");
            assertFalse(normal.dataEquals(ownPalette));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"scd+moves=s2,scd", "scd+moves=s3k,scd", "scd,scd+moves=s2", "scd,scd+moves=s3k"})
    void tidalTempestOnlyChangesTheTransformingSonicsColours(String team) throws Exception {
        configureCdTeam(team);
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            int zone = SonicCdZoneRegistry.zoneIndex(CdStagePayload.R41A);
            int act = SonicCdZoneRegistry.actIndex(CdStagePayload.R41A);
            var loop = boot.boot(disc, new SonicCdGameModule(), zone, act);
            for (int i = 0; i < 240; i++) loop.step();
            var heroes = SessionManager.getCurrentGameplayMode().getHeroesMode();
            var second = heroes.team().getLast();
            var follower = second.getSpriteRenderer().getRenderContext();
            int row = follower.getEffectivePaletteLine(0);
            var first = GameServices.level().getCurrentLevel().getPalette(0);
            var water = GameServices.waterOrNull().getUnderwaterPalette(zone, act);
            var graphics = new GraphicsManager();
            graphics.initHeadless();
            var upload = RecordingUnderwaterPaletteUploadOps.install(graphics);
            graphics.cacheUnderwaterPaletteTexture(water, first);
            var before = upload.paletteLine(0);
            assertArrayEquals(before, upload.paletteLine(row), "Both Sonics start with Tidal Tempest's colours");

            boolean switchLeader = team.startsWith("scd,");
            if (switchLeader) {
                heroes.requestSwitch(1);
                loop.step();
                assertSame(second, GameServices.sprites().getMainPlayable());
            }
            var controller = GameServices.sprites().getMainPlayable().getSuperStateController();
            var dry = switchLeader ? follower.getPalette(0) : first;
            var normal = dry.deepCopy();
            controller.debugActivate();
            for (int i = 0; i < 50; i++) loop.step();
            graphics.cacheUnderwaterPaletteTexture(water, first);
            assertFalse(normal.dataEquals(dry), "The controlled Sonic changed colour above water");
            assertArrayEquals(before, upload.paletteLine(switchLeader ? 0 : row), "The other Sonic keeps his colours");
            assertFalse(java.util.Arrays.equals(before, upload.paletteLine(switchLeader ? row : 0)),
                    "The controlled Sonic changes colour under water");
            var powered = dry.deepCopy();
            var poweredWater = upload.paletteLine(switchLeader ? row : 0);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = rewind.capture();
            controller.debugDeactivate();
            for (int i = 0; i < 56; i++) loop.step();
            graphics.cacheUnderwaterPaletteTexture(water, first);
            assertTrue(normal.dataEquals(dry), "Reversion restores CD colours, including after a borrowed fade");
            assertArrayEquals(before, upload.paletteLine(row));
            assertArrayEquals(before, upload.paletteLine(0));

            rewind.restore(snapshot);
            graphics.cacheUnderwaterPaletteTexture(water, first);
            assertTrue(powered.dataEquals(dry), "Rewind restores the controlled slot's surface colours");
            assertArrayEquals(poweredWater, upload.paletteLine(switchLeader ? row : 0));
            assertArrayEquals(before, upload.paletteLine(switchLeader ? 0 : row));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void borrowedTailsUsesAngelIslandsWaterColoursEvenWhenTheSlotsDiffer() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic", "tails"), "s3k,s2");
        fixture.stepIdleFrames(60);
        var tails = fixture.gameplayMode().getHeroesMode().team().getLast();
        var context = tails.getSpriteRenderer().getRenderContext();
        var host = GameServices.level().getCurrentLevel().getPalette(0);
        var water = GameServices.water().getUnderwaterPalette(Sonic3kZoneIds.ZONE_AIZ, 0);
        var graphics = new GraphicsManager();
        graphics.initHeadless();
        var upload = RecordingUnderwaterPaletteUploadOps.install(graphics);
        graphics.cacheUnderwaterPaletteTexture(water, host);

        // Sonic 2 stores Tails' two oranges at 14-15. Angel Island stores them at 8-9.
        assertArrayEquals(java.util.Arrays.copyOfRange(upload.paletteLine(0), 8 * 4, 10 * 4),
                java.util.Arrays.copyOfRange(upload.paletteLine(context.getEffectivePaletteLine(0)), 14 * 4, 16 * 4));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void aquaticRuinKeepsKnucklesRedsAndTailsOrangesWithBorrowedKnucklesLeading() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("knuckles", "tails"), "s3k,s3k",
                Sonic2ZoneConstants.ZONE_ARZ, 0);
        var team = fixture.gameplayMode().getHeroesMode().team();
        var knuckles = team.getFirst().getSpriteRenderer().getRenderContext().getUnderwaterPalette(0);
        var tails = team.getLast().getSpriteRenderer().getRenderContext().getUnderwaterPalette(0);
        var stage = GameServices.water().getUnderwaterPalette(Sonic2ZoneConstants.ROM_ZONE_ARZ, 0)[0];
        assertTrue(Byte.toUnsignedInt(knuckles.red(2)) > Byte.toUnsignedInt(knuckles.blue(2)));
        assertEquals(stage.red(14), tails.red(8));
        assertEquals(stage.green(14), tails.green(8));
        assertEquals(stage.blue(14), tails.blue(8));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void superSonicsCycleLeavesBorrowedTailsWaterColoursAlone() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic", "tails"), "s2,s3k",
                Sonic2ZoneConstants.ZONE_ARZ, 0);
        var tails = fixture.gameplayMode().getHeroesMode().team().getLast().getSpriteRenderer().getRenderContext();
        var host = GameServices.level().getCurrentLevel().getPalette(0);
        var normal = host.deepCopy();
        var white = tails.getUnderwaterPalette(0).red(1);
        fixture.sprite().setRingCount(100);
        fixture.sprite().getSuperStateController().debugActivate();
        fixture.stepIdleFrames(50);
        assertFalse(normal.dataEquals(host));
        assertEquals(white, tails.getUnderwaterPalette(0).red(1));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void chemicalPlantReplacesLabyrinthColoursAndKeepsTheFourBlueSteps() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s1",
                Sonic2ZoneConstants.ZONE_CPZ, 1);
        var stage = GameServices.water().getUnderwaterPalette(Sonic2ZoneConstants.ROM_ZONE_CPZ, 1)[0];
        var context = fixture.sprite().getSpriteRenderer().getRenderContext();
        var row = assertInstanceOf(Palette.class, context.getUnderwaterPalette(0));
        assertNotSame(stage, row);
        for (int i = 2; i <= 5; i++) {
            assertEquals(PaletteWriteSupport.segaWordFromColor(stage.getColor(i)),
                    PaletteWriteSupport.segaWordFromColor(row.getColor(i)));
        }
        assertEquals(stage.green(13), row.green(14), "dark shoe, not Tails' fur");
    }

    @ParameterizedTest
    @ValueSource(ints = {Sonic3kZoneIds.ZONE_CNZ, Sonic3kZoneIds.ZONE_ICZ})
    void nativeKnucklesFollowsTheHostsWaterDecisionAcrossLoads(int zone) throws Exception {
        var config = GameServices.configuration();
        var game = MasterTitleScreen.GameEntry.SONIC_3K;
        var plan = DonationPlan.parse(GameId.S3K, List.of("sonic", "knuckles"), "s3k+sound=s2,s3k");
        new LaunchProfileApplier(config).apply(LaunchProfile.stockFor(game).withDonations(plan), game);
        config.setSessionOverride(SonicConfiguration.HEROES_MODE, true);
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boolean transition = zone == Sonic3kZoneIds.ZONE_ICZ;
            boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), zone, transition ? 0 : 1);
            var knuckles = SessionManager.getCurrentGameplayMode().getHeroesMode().team().getLast();
            var context = knuckles.getSpriteRenderer().getRenderContext();
            if (transition) {
                assertNull(context.getUnderwaterPalette(0));
                GameServices.level().executeActTransition(SeamlessLevelTransitionRequest
                        .builder(SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                        .targetZoneAct(zone, 1).preserveMusic(true).build());
                assertSame(context, knuckles.getSpriteRenderer().getRenderContext());
            }
            assertTrue(GameServices.waterOrNull().hasWater(zone, 1));
            var expected = GameServices.module().getWaterDataProvider().getUnderwaterPalette(
                    GameServices.rom().getRom(), zone, 1, PlayerCharacter.KNUCKLES)[0];
            var actual = context.getUnderwaterPalette(0);
            assertNotNull(actual);
            for (int i = 0; i < expected.getColorCount(); i++) {
                assertEquals(expected.red(i), actual.red(i));
                assertEquals(expected.green(i), actual.green(i));
                assertEquals(expected.blue(i), actual.blue(i));
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2ServicesTheBorrowedEffectAfterSuperMusic() throws Exception {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s2+sound=s3k");
        var audio = GameServices.audio();
        var module = GameServices.module();
        AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                module.getAudioProfile(), module.getPolicies().audio());
        fixture.sprite().getSuperStateController().debugActivate();
        audio.presentFrame(PresentationMode.FORWARD);
        var pending = audio.captureLogicalSnapshot();
        assertEquals(Sonic2Music.SUPER_SONIC.id, pending.presentation().activeMusic().musicId());
        assertBorrowedEffectOverSuperMusic(audio);
        audio.restoreLogicalSnapshot(pending);
        assertBorrowedEffectOverSuperMusic(audio);
    }

    private static void assertBorrowedEffectOverSuperMusic(com.openggf.audio.AudioManager audio) {
        // The driver holds the queued effect until the music has loaded.
        for (int i = 0; i < 30; i++) {
            audio.presentFrame(PresentationMode.FORWARD);
            var playing = audio.captureLogicalSnapshot().presentation().smpsLogical().sequencers();
            if (playing.stream().anyMatch(entry -> entry.sfx() && "s3k".equals(entry.source().donorGameId())
                    && entry.source().id() == Sonic3kSfx.SUPER_TRANSFORM.id)) {
                assertTrue(playing.stream().anyMatch(entry -> !entry.sfx() && entry.source().id() == Sonic2Music.SUPER_SONIC.id));
                return;
            }
        }
        fail("The Sonic 3&K transformation sound never played over Sonic 2 Super music");
    }

    @ParameterizedTest
    @CsvSource({"s3k+sound=s2, s2", "s2+sound=s3k, s3k", "s3k+sound=s1, s3k"})
    void transformationUsesTheSelectedCueOrFallsBackToTheMove(String selection, String source) {
        var player = boot(List.of("sonic"), selection).sprite();
        var timeline = GameServices.audio().commandTimeline();
        int start = timeline.entryCount();
        player.getSuperStateController().debugActivate();
        var effect = timeline.entries().stream().skip(start).map(entry -> entry.command())
                .filter(AudioCommand.PlaySfx.class::isInstance).map(AudioCommand.PlaySfx.class::cast)
                .findFirst().orElseThrow();
        assertEquals(source, effect.donorGameId());
        assertEquals(source.equals("s2") ? com.openggf.game.sonic2.audio.Sonic2Sfx.SUPER_TRANSFORM.id
                : com.openggf.game.sonic3k.audio.Sonic3kSfx.SUPER_TRANSFORM.id, effect.sfxId());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void unavailableTransformationAudioDoesNotInterruptNativeSuperActivation() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var controller = fixture.sprite().getSuperStateController();
        var requests = new java.util.ArrayList<Integer>();
        var audio = GameServices.audio();
        try {
            audio.setRequestObserver((kind, id) -> {
                if (id == com.openggf.game.sonic3k.audio.Sonic3kSfx.SUPER_TRANSFORM.id) {
                    requests.add(id);
                    throw new IllegalStateException("Unavailable transformation cue");
                }
            });
            controller.debugActivate();
        } finally {
            audio.setRequestObserver(com.openggf.audio.AudioRequestObserver.NONE);
        }
        assertEquals(1, requests.size());
        assertEquals(com.openggf.sprites.playable.SuperState.TRANSFORMING, controller.getState());
    }

    @Test
    void cosmeticAndAbilityOverridesStayIndependent() {
        var fixture = boot(List.of("sonic", "sonic"), "s1+sprites=s3k,s1+charge=s2+shield=s3k;speed=s2");
        var team = fixture.gameplayMode().getHeroesMode().team();
        var main = team.getFirst();
        var sidekick = team.getLast();
        assertEquals("s3k", main.currentCrossGameFeatures().getDonorGameId());
        assertFalse(main.getGameRules().playerCapability().instaShieldEnabled());
        assertFalse(main.getGameRules().playerCapability().spindashEnabled());
        assertNull(main.getSuperStateController());
        assertFalse(CrossGameFeatureInternalAccess.donatedArt(sidekick));
        assertTrue(sidekick.getGameRules().playerCapability().instaShieldEnabled());
        assertTrue(sidekick.getGameRules().playerCapability().spindashEnabled());
        assertNotNull(sidekick.getSpindashDustController());
        assertNotNull(sidekick.getInstaShieldObject());
        assertFalse(CrossGameFeatureProvider.isS3kDonorActive());
        var host = GameServices.module().getPolicies().rules();
        for (var body : team) {
            assertFalse(body.getGameRules().playerMovement().inputAlwaysCapsGroundSpeed());
            assertSame(host.collision(), body.getGameRules().collision());
            assertSame(host.camera(), body.getGameRules().camera());
        }
        fixture.stepIdleFrames(12);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_2)
    void dropDashUsesHeldAAndOneReleaseOnTheLandingInEitherDirection(boolean left) {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s2+special=drop_dash");
        var player = fixture.sprite();
        fixture.stepIdleFrames(30);
        for (int i = 0; i < 5; i++) fixture.stepFrame(false, false, left, !left, false);
        try (var cues = AudioManagerInternalAccess.prepareMovementAudio(GameServices.audio(), () -> player)) {
            fixture.stepFrame(false, false, false, false, true);
            assertTrue(player.isJumping());
            assertNotEquals(GameSound.ROLLING, cues.localSound(), "the jump itself cannot charge");
            int charged = 0, released = 0;
            for (int frame = 1; player.getAir() && frame <= 100; frame++) {
                cues.beginStep();
                fixture.stepFrame(false, false, false, false, true);
                if (cues.localSound() == GameSound.ROLLING) {
                    assertTrue(player.getAir());
                    assertEquals(12, frame);
                    charged++;
                }
                if (cues.localSound() == GameSound.SPINDASH_RELEASE) {
                    assertFalse(player.getAir());
                    released++;
                }
            }
            assertEquals(1, charged);
            assertEquals(1, released);
            assertTrue(player.getRolling());
            assertFalse(SpinDashState.isCharging(player));
            int expected = (left ? -1 : 1) * player.getGameRules().playerCapability().spindashSpeedTable()[0];
            assertEquals(expected, player.getGSpeed());
            int x = player.getCentreX();
            cues.beginStep();
            fixture.stepFrame(false, false, false, false, true);
            assertTrue(left ? player.getCentreX() < x : player.getCentreX() > x);
            assertNotEquals(GameSound.SPINDASH_RELEASE, cues.localSound());
        }
    }

    @Test
    void dropDashOnANativeTeamRestoresTheHoldOnRewindAndCancelsOnRelease() {
        var fixture = boot(List.of("sonic"), "s1+special=drop_dash");
        fixture.stepIdleFrames(30);
        var player = fixture.sprite();
        for (int i = 0; i < 16; i++) fixture.stepFrame(false, false, false, false, true);
        assertTrue(player.getAir());
        var charged = player.captureRewindState();
        fixture.stepIdleFrames(80);
        assertFalse(player.getAir());
        assertFalse(player.getRolling());
        assertEquals(0, player.getGSpeed());
        player.restoreRewindState(charged);
        for (int i = 0; i < 80 && player.getAir(); i++) fixture.stepFrame(false, false, false, false, true);
        assertFalse(player.getAir());
        assertTrue(player.getRolling());
        assertEquals(0x800, player.getGSpeed(), "no spin dash donor is required");
    }

    @Test
    void rewindingAcrossCutsceneEntryRestoresEitherTheControlLockOrTheCharge() {
        var fixture = boot(List.of("sonic"), "s1+special=drop_dash");
        fixture.stepIdleFrames(30);
        var player = fixture.sprite();
        for (int i = 0; i < 16; i++) fixture.stepFrame(false, false, false, false, true);
        var charged = player.captureRewindState();
        assertTrue(SpinDashState.dropDashProgress(player) > 0);

        CutsceneControl.lockInput(player);
        var locked = player.captureRewindState();
        assertEquals(0, SpinDashState.dropDashProgress(player));
        player.restoreRewindState(charged);
        assertFalse(CutsceneControl.active(player));
        assertFalse(player.isControlLocked());
        for (int i = 0; i < 80 && player.getAir(); i++) fixture.stepFrame(false, false, false, false, true);
        assertEquals(0x800, player.getGSpeed());

        player.restoreRewindState(locked);
        assertTrue(CutsceneControl.active(player));
        assertTrue(player.isControlLocked());
        assertEquals(0, SpinDashState.dropDashProgress(player));
    }

    @Test
    void bAndCKeepTheNativeJumpAndOnlyAHeldAfterTakeoffSelectsTheDash() {
        var original = recordedJump("s1", InputActionMasks.ACTION_A);
        assertFalse(original.rolling());
        // Green Hill starts on a slope. Compare the actual contact point and signed
        // velocities with Default instead of assuming a vertical jump or zero speed.
        for (int other : List.of(InputActionMasks.ACTION_B, InputActionMasks.ACTION_C)) {
            SessionManager.clear();
            assertEquals(original, recordedJump("s1+special=drop_dash", other));
        }
        SessionManager.clear();
        var switched = recordedJump("s1+special=drop_dash", InputActionMasks.ACTION_A);
        assertTrue(switched.rolling());
        assertEquals(0x800, switched.speed());
    }

    private record Landing(int frame, int x, int y, int speed, boolean rolling) { }

    private Landing recordedJump(String choices, int hold) {
        var fixture = boot(List.of("sonic"), choices);
        fixture.stepIdleFrames(30);
        // Jump on B, then hand the held action to A, B or C without a neutral gap.
        var frames = java.util.stream.IntStream.range(0, 100)
                .mapToObj(i -> new Bk2FrameInput(i, AbstractPlayableSprite.INPUT_JUMP,
                        i < 6 ? InputActionMasks.ACTION_B : hold, false, "held"))
                .toList();
        fixture.runner().setBk2Movie(new Bk2Movie(
                java.nio.file.Path.of("buttons.bk2"), "logkey", Map.of(), frames, 1), 0);
        var player = fixture.sprite();
        fixture.stepFrameFromRecording();
        assertTrue(player.getAir());
        int frame = 1;
        while (frame < frames.size() && player.getAir()) {
            fixture.stepFrameFromRecording();
            frame++;
        }
        assertFalse(player.getAir());
        return new Landing(frame, player.getCentreX(), player.getCentreY(), player.getGSpeed(), player.getRolling());
    }

    @ParameterizedTest
    @ValueSource(strings = {"insta_shield", "homing_attack"})
    void jumpRepressUsesSelectedMoveInGreenHill(String selection) {
        var fixture = boot(List.of("sonic"), "s1+special=" + selection);
        var player = fixture.sprite();
        fixture.stepIdleFrames(30);
        fixture.stepFrame(false, false, false, false, true);
        fixture.stepIdleFrames(12);
        assertTrue(player.isJumping());
        fixture.stepFrame(false, false, false, false, true);
        if (selection.equals("insta_shield")) {
            assertNotNull(player.getInstaShieldObject());
            assertEquals(1, player.getDoubleJumpFlag());
            assertFalse(PlayableSpriteInternalAccess.homingAttack(player).capture().spent());
        } else {
            // With no enemy in reach the world consumes the dash phase during this very step.
            assertTrue(PlayableSpriteInternalAccess.homingAttack(player).capture().spent());
            assertTrue(player.getXSpeed() > 0, "no target, so dash forward");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void dropDashCanChargeOnARepressWithoutSpendingTheInstaShield() {
        GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, true);
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic"), "s3k+special=drop_dash");
        fixture.stepIdleFrames(120);
        var player = fixture.sprite();
        fixture.stepFrame(false, false, false, false, true);
        fixture.stepIdleFrames(5);
        assertTrue(player.isJumping());
        for (int i = 0; i < 100 && player.getAir(); i++) {
            fixture.stepFrame(false, false, false, false, true);
            assertEquals(0, player.getDoubleJumpFlag());
        }
        assertFalse(player.getAir());
        assertTrue(player.getRolling());
        assertEquals(player.getGameRules().playerCapability().spindashSpeedTable()[0], Math.abs(player.getGSpeed()));
    }

    @Test
    void dropDashFollowsTheCardWhenHeroesSwitchesBetweenTwoSonics() {
        var fixture = boot(List.of("sonic", "sonic"), "s1,s1+special=drop_dash");
        fixture.stepIdleFrames(30);
        var first = GameServices.sprites().getMainPlayable();
        assertEquals(DonationPlan.SpecialMove.ORIGINAL, CrossGameFeatureInternalAccess.specialMoveFor(first));
        fixture.gameplayMode().getHeroesMode().requestSwitch(1);
        fixture.stepIdleFrames(4);
        var second = GameServices.sprites().getMainPlayable();
        assertNotSame(first, second);
        assertEquals(DonationPlan.SpecialMove.DROP_DASH, CrossGameFeatureInternalAccess.specialMoveFor(second));
        fixture.stepFrame(false, false, false, false, true);
        assertTrue(second.isJumping());
        for (int i = 0; i < 100 && second.getAir(); i++) fixture.stepFrame(false, false, false, false, true);
        assertFalse(second.getAir());
        assertTrue(second.getRolling());
        assertEquals(0x800, Math.abs(second.getGSpeed()));
        assertEquals(DonationPlan.SpecialMove.ORIGINAL, CrossGameFeatureInternalAccess.specialMoveFor(first));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void homingOnTheTeamCardHitsAnEnemyWithoutLeavingAScriptPreviewBehind() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s2+special=homing_attack");
        var player = fixture.sprite();
        fixture.stepIdleFrames(30);
        fixture.stepFrame(false, false, false, false, true);
        fixture.stepIdleFrames(8);
        var spawn = new ObjectSpawn(player.getCentreX() + 88, player.getCentreY() - 24,
                Sonic2ObjectIds.BUZZER, 0, 0, false, 0);
        var enemy = GameServices.level().getObjectManager().createDynamicObject(() -> new BuzzerBadnikInstance(spawn));
        fixture.stepIdleFrames(2);
        int score = player.currentGameState().getScore();
        assertFalse(enemy.isDestroyed());
        var attack = PlayableSpriteInternalAccess.homingAttack(player);
        assertFalse(attack.capture().previewRequested());
        fixture.stepFrame(false, false, false, false, true);
        assertTrue(attack.capture().spent());
        for (int i = 0; i < 18 && !enemy.isDestroyed(); i++) fixture.stepIdleFrames(1);
        assertTrue(enemy.isDestroyed());
        assertTrue(player.currentGameState().getScore() > score);
        assertFalse(player.isHurt());
        assertFalse(attack.capture().previewRequested());
    }

    @Test
    void artWithoutASpinDashPoseChargesAsABallAndKeepsItsGameplayPose() {
        assertChargesAsABall(SONIC_1, "s1+charge=s2");
        SessionManager.clear();
        assertChargesAsABall(MasterTitleScreen.GameEntry.SONIC_2, "s2+sprites=s1");
    }

    private void assertChargesAsABall(MasterTitleScreen.GameEntry game, String choices) {
        var fixture = boot(game, List.of("sonic"), choices);
        var player = GameServices.sprites().getMainPlayable();
        fixture.stepIdleFrames(20);
        for (int i = 0; i < 8; i++) fixture.stepFrame(false, true, false, false, false);
        int ducking = PlayableSpriteInternalAccess.drawnMappingFrame(player);
        assertEquals(player.getMappingFrame(), ducking, choices);
        fixture.stepFrame(false, true, false, false, true);
        assertTrue(player.getSpindash(), choices);
        var profile = (com.openggf.sprites.animation.ScriptedVelocityAnimationProfile) player.getAnimationProfile();
        var ball = player.getAnimationSet().getScript(profile.getRoll2AnimId()).frames();
        var drawn = new java.util.HashSet<Integer>();
        for (int i = 0; i < 12; i++) {
            fixture.stepFrame(false, true, false, false, false);
            drawn.add(PlayableSpriteInternalAccess.drawnMappingFrame(player));
            assertFalse(ball.contains(player.getMappingFrame()), "Touch boxes read this frame: " + choices);
        }
        assertEquals(java.util.Set.copyOf(ball), drawn, choices);

        var renderer = org.mockito.Mockito.spy(player.getSpriteRenderer());
        org.mockito.Mockito.doNothing().when(renderer).drawFrame(org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean());
        player.setSpriteRenderer(renderer);
        player.draw();
        // The ball is 5 pixels shorter below its centre, so it is lowered to stay on the ground.
        org.mockito.Mockito.verify(renderer).drawFrame(PlayableSpriteInternalAccess.drawnMappingFrame(player),
                player.getCentreX(), player.getCentreY() + 5, player.getRenderHFlip(), player.getRenderVFlip());
    }

    @Test
    void artWithItsOwnSpinDashPoseKeepsIt() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s2");
        var player = GameServices.sprites().getMainPlayable();
        fixture.stepIdleFrames(20);
        for (int i = 0; i < 8; i++) fixture.stepFrame(false, true, false, false, false);
        fixture.stepFrame(false, true, false, false, true);
        for (int i = 0; i < 12; i++) {
            assertTrue(player.getSpindash());
            assertEquals(player.getMappingFrame(), PlayableSpriteInternalAccess.drawnMappingFrame(player));
            fixture.stepFrame(false, true, false, false, false);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_3K)
    void heroesKeepOneClockAndTheirOwnFormsAcrossSwitchesAndRewind(boolean superEmeralds) {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic", "tails", "knuckles"),
                "s3k+sprites=s2,s3k,s3k", Sonic3kZoneIds.ZONE_CNZ, 1);
        var heroes = fixture.gameplayMode().getHeroesMode();
        var team = heroes.team();
        var sonic = team.getFirst();
        var tails = team.get(1);
        fixture.stepIdleFrames(120);
        sonic.addRings(100);
        var states = java.util.Collections.nCopies(7, superEmeralds ? 3 : 1);
        sonic.currentGameState().restoreS3kEmeraldProgress(states, superEmeralds);
        var rewind = fixture.gameplayMode().getRewindRegistry();
        var normal = rewind.capture();
        var scripts = sonic.getAnimationSet();
        var colours = sonic.getSpriteRenderer().getRenderContext().getPalette(0);
        var normalColours = colours.deepCopy();
        var tailsColours = tails.getSpriteRenderer().getRenderContext().getPalette(0);
        var normalTails = tailsColours.deepCopy();
        assertTrue(sonic.getSuperStateController().activateFromAirAbility());
        fixture.stepIdleFrames(12);
        var transforming = rewind.capture();
        fixture.stepIdleFrames(47);
        assertEquals(100, sonic.getRingCount());
        assertTrue(sonic.getMappingFrame() >= 0x72 && sonic.getMappingFrame() <= 0x74);
        assertNotEquals(normalColours.red(5), colours.red(5));
        assertFalse(tailsColours.dataEquals(normalTails));
        var powered = rewind.capture();
        for (int leader = 0; leader < 3; leader++) {
            assertSame(team.get(leader), GameServices.sprites().getMainPlayable());
            for (var member : team) {
                assertTrue(member.getInvulnerable());
                checkMovement(member, true, false);
                member.updateWaterState(member.getCentreY() - 1);
                checkMovement(member, true, true);
                member.updateWaterState(member.getCentreY() + 1);
                checkMovement(member, true, false);
            }
            assertEquals(superEmeralds, GameServices.level().getObjectManager().getActiveObjects().stream()
                    .anyMatch(o -> o instanceof SuperTailsFlickyFlockObjectInstance flock && flock.isBoundTo(tails)));
            heroes.requestSwitch(1);
            fixture.stepIdleFrames(1);
            assertEquals(99 - leader, sonic.getRingCount());
            fixture.stepIdleFrames(59);
            assertEquals(99 - leader, sonic.getRingCount());
        }
        sonic.addRings(1 - sonic.getRingCount());
        fixture.stepIdleFrames(1);
        for (var member : team) {
            assertFalse(member.isSuperSonic());
            checkMovement(member, false, false);
            member.updateWaterState(member.getCentreY() - 1);
            checkMovement(member, false, true);
            member.updateWaterState(member.getCentreY() + 1);
        }
        fixture.stepIdleFrames(40);
        assertSame(scripts, sonic.getAnimationSet());
        assertTrue(normalColours.dataEquals(colours));
        assertTrue(normalTails.dataEquals(tailsColours));
        rewind.restore(powered);
        assertNotSame(scripts, sonic.getAnimationSet());
        fixture.stepIdleFrames(1);
        assertEquals(99, sonic.getRingCount());
        rewind.restore(transforming);
        fixture.stepIdleFrames(47);
        assertEquals(100, sonic.getRingCount());
        for (var member : team) checkMovement(member, true, false);
        rewind.restore(normal);
        assertSame(scripts, sonic.getAnimationSet());
        assertTrue(normalColours.dataEquals(colours));
        for (var member : team) checkMovement(member, false, false);
    }

    private static void checkMovement(AbstractPlayableSprite player, boolean powered, boolean wet) {
        // Sonic_Transform (sonic3k.asm:23542-23546), Tails_Transform (sonic3k.asm:28720-28724),
        // Knux_Transform (sonic3k.asm:32651-32655). Water entry replaces all three words in
        // Sonic_InWater (sonic3k.asm:22261-22268), Tails_Water (sonic3k.asm:27480-27487)
        // and loc_166F6 (sonic3k.asm:30601-30608). Only Sonic_Jump (sonic3k.asm:23342-23350)
        // raises the dry impulse. See Tails_Jump (sonic3k.asm:28578-28581) and Knux_Jump (sonic3k.asm:32494-32497).
        boolean sonic = player.characterKey().equals(CharacterKey.SONIC);
        boolean knuckles = player.characterKey().equals(CharacterKey.KNUCKLES);
        int divisor = wet ? 2 : 1;
        int jump = wet ? (knuckles ? 0x300 : 0x380) : knuckles ? 0x600 : powered && sonic ? 0x800 : 0x680;
        assertEquals((!powered ? 0x600 : sonic ? 0xA00 : 0x800) / divisor, player.getMax());
        assertEquals((!powered ? 0xC : sonic ? 0x30 : 0x18) / divisor, player.getRunAccel());
        assertEquals((!powered ? 0x80 : sonic ? 0x100 : 0xC0) / divisor, player.getRunDecel());
        assertEquals(jump, player.getJump());
    }

    @ParameterizedTest
    @ValueSource(strings = {"s1", "s2", "scd"})
    @RequiresRom(SonicGame.SONIC_3K)
    void borrowedSonicUsesOnlyHisSheetsPoweredFramesAndRestoresAllFourShades(String sheet) throws Exception {
        if (sheet.equals("scd")) CdTestMedia.usaCue();
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic"),
                "s3k+sprites=" + sheet, Sonic3kZoneIds.ZONE_CNZ, 1);
        fixture.stepIdleFrames(120);
        var sonic = fixture.sprite();
        var renderer = sonic.getSpriteRenderer();
        var scripts = sonic.getAnimationSet();
        var context = renderer.getRenderContext();
        var palette = context.getPalette(0);
        var normal = palette.deepCopy();
        var water = context.getUnderwaterPalette(0) instanceof com.openggf.level.Palette row ? row : null;
        var normalWater = water == null ? null : water.deepCopy();
        sonic.addRings(100);
        sonic.currentGameState().restoreS3kEmeraldProgress(java.util.Collections.nCopies(7, 1), false);
        sonic.setAir(true);
        com.openggf.sprites.NativePositionOps.writeYPosPreserveSubpixel(sonic, sonic.getCentreY() - 20);
        assertTrue(sonic.getSuperStateController().activateFromAirAbility());
        fixture.stepIdleFrames(12);
        if (sheet.equals("s2")) {
            assertEquals(0x1F, sonic.getAnimationId());
            assertTrue(sonic.getMappingFrame() >= 0x6D && sonic.getMappingFrame() <= 0x71);
        }
        fixture.stepIdleFrames(67);
        assertSame(renderer, sonic.getSpriteRenderer());
        assertNotEquals(normal.red(5), palette.red(5));
        if (water != null) assertFalse(water.dataEquals(normalWater));
        if (sheet.equals("s2")) {
            // SAnim_Super (s2.asm:38517-38542) and SuperSonicAniData (s2.asm:38773-38819).
            assertTrue(sonic.getMappingFrame() >= 0x72 && sonic.getMappingFrame() <= 0x74);
            assertEquals(scripts.getScript(2), sonic.getAnimationSet().getScript(2));
            checkSonic2Cycle(fixture, palette);
            fixture.stepFrame(false, false, false, true, false);
            assertEquals(0x30, sonic.getGSpeed());
            for (int i = 1; i < 10; i++) fixture.stepFrame(false, false, false, true, false);
            int walk = sonic.getMappingFrame();
            assertTrue(walk >= 0x75 && walk <= 0x7C || walk >= 0x95 && walk <= 0x9C, "normal or bright Super walk");
            for (int i = 0; i < 50; i++) fixture.stepFrame(false, false, false, true, false);
            assertEquals(0xA00, sonic.getGSpeed());
            assertTrue(sonic.getMappingFrame() == 0xB5 || sonic.getMappingFrame() == 0xB9);
            for (int i = 0; i < 8; i++) fixture.stepFrame(false, true, false, false, false);
            assertTrue(sonic.getRolling());
            assertTrue(scripts.getScript(sonic.getAnimationId()).frames().contains(sonic.getMappingFrame()));
        } else {
            assertSame(scripts, sonic.getAnimationSet());
        }
        sonic.getSuperStateController().debugDeactivate();
        fixture.stepIdleFrames(40);
        assertSame(scripts, sonic.getAnimationSet());
        assertTrue(normal.dataEquals(palette));
        if (water != null) assertTrue(water.dataEquals(normalWater));
    }

    private static void checkSonic2Cycle(HeadlessTestFixture fixture, com.openggf.level.Palette palette)
            throws Exception {
        // PalCycle_SuperSonic (s2.asm:3199-3221), fixBugs=0 excludes $78.
        var rom = com.openggf.data.RomByteReader.fromRom(GameServices.rom().getSecondaryRom("s2"));
        int base = com.openggf.game.sonic2.Sonic2RomAddresses.address(rom,
                com.openggf.game.sonic2.constants.Sonic2Constants.CYCLING_PAL_SS_TRANSFORMATION_ADDR);
        var cycle = new java.util.ArrayList<List<Integer>>();
        for (int offset = 0x30; offset < 0x78; offset += 8) {
            int frame = base + offset;
            cycle.add(java.util.stream.IntStream.range(0, 4).mapToObj(i -> rom.readU16BE(frame + i * 2)).toList());
        }
        var observed = new java.util.ArrayList<List<Integer>>();
        for (int i = 0; i < cycle.size(); i++) {
            observed.add(java.util.stream.IntStream.rangeClosed(2, 5)
                    .mapToObj(index -> PaletteWriteSupport.segaWordFromColor(palette.getColor(index))).toList());
            fixture.stepIdleFrames(8);
        }
        // The starting phase depends on the host fade. Compare a full rotation, including wrap.
        assertTrue(java.util.Collections.indexOfSubList(java.util.stream.Stream.concat(
                cycle.stream(), cycle.stream()).toList(), observed) >= 0, observed::toString);
    }

    @ParameterizedTest
    @CsvSource({"SONIC_2,sonic,s2+moves=s3k", "SONIC_2,tails,s3k", "SONIC_2,knuckles,s3k",
                "SONIC_3K,sonic,s3k", "SONIC_3K,tails,s3k", "SONIC_3K,knuckles,s3k",
                "SONIC_2,tails,s2"})
    @RequiresRom(SonicGame.SONIC_3K)
    void heroesCpuRunnerAttacksWithTheTeam(MasterTitleScreen.GameEntry host, String partner,
                                           String source) throws Exception {
        boolean s3k = host == MasterTitleScreen.GameEntry.SONIC_3K;
        boolean sonic = partner.equals("sonic");
        String main = sonic ? "tails" : "sonic";
        var plan = DonationPlan.parse(s3k ? GameId.S3K : GameId.S2, List.of(main, partner),
                (s3k || sonic ? "s3k," : "s2+moves=s3k,") + source);
        var settings = new GameplayCaptureSession.Settings(
                320, main, partner, "off", null, null, null, "1111111", false, false);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            new LaunchProfileApplier(config).apply(LaunchProfile.stockFor(host).withDonations(plan), host);
            config.setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            var rom = s3k ? RomTestUtils.ensureSonic3kRomAvailable() : RomTestUtils.ensureSonic2RomAvailable();
            session.boot(rom.toPath(), s3k ? Sonic3kZoneIds.ZONE_CNZ
                    : Sonic2ZoneConstants.ZONE_CNZ, s3k ? 1 : 0, settings);
            for (int i = 0; i < 120; i++) session.step(null);
            var heroes = SessionManager.getCurrentGameplayMode().getHeroesMode();
            var leader = session.player();
            var cpu = heroes.team().getLast();
            var scripts = cpu.getAnimationSet();
            var colours = cpu.getSpriteRenderer().getRenderContext().getPalette(0).deepCopy();
            leader.addRings(100);
            assertTrue(leader.getSuperStateController().activateFromAirAbility());
            for (int i = 0; i < 72; i++) session.step(null);
            assertTrue(heroes.active());
            assertTrue(cpu.isCpuControlled());
            assertTrue(cpu.isSuperSonic());
            // Native Sonic 2 Tails has no powered form, even as leader. He shares the team's
            // protection and contact attack, but keeps his own speed and palette.
            boolean hasForm = !source.equals("s2");
            checkMovement(cpu, hasForm, false);
            assertEquals(!hasForm, colours.dataEquals(cpu.getSpriteRenderer().getRenderContext().getPalette(0)));
            if (sonic) {
                assertNotSame(scripts, cpu.getAnimationSet());
                if (!s3k) assertTrue(cpu.getMappingFrame() >= 0x72 && cpu.getMappingFrame() <= 0x74);
            }
            assertFalse(cpu.applyHurt(cpu.getCentreX() - 1));

            // Only the leader receives input. Wait for the follower to run into open space behind it.
            int start = cpu.getCentreX();
            var right = new Bk2FrameInput(0, 8, 0, false, "");
            boolean accelerated = false;
            for (int i = 0; i < 70; i++) {
                int previous = cpu.getGSpeed();
                session.step(right);
                if (cpu.getGSpeed() - previous == cpu.getEffectiveRunAccel()) accelerated = true;
                if (cpu.getCentreX() > start + 6 && cpu.getGSpeed() > 0 && !cpu.getAir()
                        && leader.getCentreX() - cpu.getCentreX() > 40) break;
            }
            assertTrue(accelerated);
            assertTrue(cpu.getCentreX() > start + 6 && cpu.getGSpeed() > 0 && !cpu.getAir());
            assertTrue(leader.getCentreX() - cpu.getCentreX() > 40);
            assertFalse(cpu.getRolling());
            assertTrue(cpu.isCpuControlled());
            assertTrue(cpu.getInvulnerable());
            assertEquals(cpu.getMax(), cpu.getEffectiveMax());
            assertEquals(cpu.getRunAccel(), cpu.getEffectiveRunAccel());
            // Only the running partner is close enough to score. Exercise Touch_Enemy
            // (s2.asm:85479-85486) and Touch_EnemyNormal (sonic3k.asm:20981-21026).
            var objects = GameServices.level().getObjectManager();
            int id = s3k ? Sonic3kObjectIds.BATBOT
                    : Sonic2ObjectIds.BUZZER;
            var spawn = new ObjectSpawn(cpu.getCentreX() + 8, cpu.getCentreY(), id, 0, 0, false, 0);
            var enemy = objects.createDynamicObject(() -> s3k
                    ? new BatbotBadnikInstance(spawn)
                    : new BuzzerBadnikInstance(spawn));
            int score = leader.currentGameState().getScore();
            for (int i = 0; i < 8 && !enemy.isDestroyed(); i++) {
                session.step(right);
                assertTrue(cpu.isCpuControlled());
                assertFalse(cpu.getRolling());
                assertTrue(leader.getCentreX() > spawn.x() + 32);
            }
            assertTrue(enemy.isDestroyed());
            assertTrue(leader.currentGameState().getScore() > score);
            assertFalse(cpu.isHurt());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2SheetKeepsItsSuperPosesAndFourShadesWithBorrowedMoves() {
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), "s3k+sprites=s2",
                Sonic2ZoneConstants.ZONE_CNZ, 0);
        fixture.stepIdleFrames(120);
        var sonic = fixture.sprite();
        var palette = GameServices.level().getCurrentLevel().getPalette(0);
        var normal = palette.deepCopy();
        var scripts = sonic.getAnimationSet();
        sonic.addRings(100);
        sonic.currentGameState().restoreS3kEmeraldProgress(java.util.Collections.nCopies(7, 1), false);
        assertTrue(sonic.getSuperStateController().activateFromAirAbility());
        fixture.stepIdleFrames(72);
        assertTrue(sonic.getMappingFrame() >= 0x72 && sonic.getMappingFrame() <= 0x74);
        assertNotEquals(normal.red(5), palette.red(5));
        for (int i = 0; i < 10; i++) fixture.stepFrame(false, false, false, true, false);
        int walk = sonic.getMappingFrame();
        assertTrue(walk >= 0x75 && walk <= 0x7C || walk >= 0x95 && walk <= 0x9C);
        sonic.getSuperStateController().debugDeactivate();
        fixture.stepIdleFrames(40);
        assertSame(scripts, sonic.getAnimationSet());
        assertTrue(normal.dataEquals(palette));
    }

    @ParameterizedTest
    @ValueSource(strings = {"s1+moves=scd", "s1+charge=scd", "scd", "s1+charge=s2", "s1+charge=s3k",
            "scd+charge=s2", "scd+charge=s3k", "s2", "s3k"})
    void chargingAtAGreenHillMonitorKeepsTheChargePose(String choices) throws Exception {
        if (choices.contains("scd")) CdTestMedia.usaCue();
        var fixture = boot(List.of("sonic"), choices);
        var sonic = fixture.sprite();
        fixture.stepIdleFrames(90);
        var level = GameServices.level();
        var monitor = level.getCurrentLevel().getObjects().stream()
                .filter(o -> o.objectId() == Sonic1ObjectIds.MONITOR).findFirst().orElseThrow();
        NativePositionOps.writeXPosPreserveSubpixel(sonic, monitor.x() - 42);
        NativePositionOps.writeYPosPreserveSubpixel(sonic, monitor.y() - 6);
        GameServices.camera().updatePosition(true);
        level.getObjectManager().reset(GameServices.camera().getX());
        for (int i = 0; i < 40; i++) fixture.stepFrame(false, false, false, true, false);
        assertTrue(sonic.getPushing());
        for (int i = 0; i < 12; i++) fixture.stepFrame(false, true, false, false, false);
        assertTrue(sonic.getPushing(), "Mon_Solid still has a push to release on charge entry");

        var profile = (ScriptedVelocityAnimationProfile) sonic.getAnimationProfile();
        var scripts = sonic.getAnimationSet();
        // Only the Sonic 2 and 3&K sheets in this selection have dedicated charge frames.
        var frames = new java.util.HashSet<Integer>();
        if (choices.equals("s2") || choices.equals("s3k")) {
            frames.addAll(scripts.getScript(profile.getSpindashAnimId()).frames());
        } else {
            frames.addAll(scripts.getScript(profile.getRollAnimId()).frames());
            frames.addAll(scripts.getScript(profile.getRoll2AnimId()).frames());
        }
        for (int i = 0; i < 48; i++) {
            fixture.stepFrame(false, true, false, false, i == 0);
            assertTrue(SpinDashState.isCharging(sonic), "charge tick " + i);
            int drawn = PlayableSpriteInternalAccess.drawnMappingFrame(sonic);
            assertTrue(frames.contains(drawn), "charge tick " + i + " drew " + drawn + " instead of " + frames);
            assertFalse(level.getObjectManager().isRemembered(monitor));
        }
        fixture.stepIdleFrames(5);
        assertFalse(SpinDashState.isCharging(sonic));
        assertTrue(level.getObjectManager().isRemembered(monitor), "release breaks the monitor");
    }

    @ParameterizedTest
    @CsvSource({"s3k, 12, 6", "s1, 6, 6", "scd, 6, 50"})
    @RequiresRom(SonicGame.SONIC_2)
    void borrowedBalanceFacesTheDrop(String donor, int precarious, int backwards) throws Exception {
        if (donor.equals("scd")) CdTestMedia.usaCue();
        var sonic = boot(MasterTitleScreen.GameEntry.SONIC_2, List.of("sonic"), donor).sprite();
        assertEquals(GameId.S2, GameServices.module().getGameId());
        assertEquals(donor, sonic.currentCrossGameFeatures().getDonorGameId());
        sonic.setAir(false);
        int forward = checkBalance(sonic, 1, Direction.LEFT, 6, true);
        assertEquals(10, forward);
        int away = checkBalance(sonic, 3, Direction.RIGHT, backwards, backwards == 6);
        if (backwards == 6) assertEquals(forward, away, "ticks per wobble step");
        // Sonic 2 turns towards the drop before state 4.
        checkBalance(sonic, 4, Direction.LEFT, precarious, true);
        checkBalance(sonic, 2, Direction.LEFT, precarious, true);
    }

    @ParameterizedTest
    @CsvSource({"sonic, s1, 6", "sonic, s2, 29", "sonic, s3k, 6",
            "tails, s2, 6", "tails, s3k, 6", "knuckles, s3k, 6"})
    void borrowedBalanceAtRightEdgeInCd(String character, String donor, int backwards) throws Exception {
        configureCdTeam(List.of(character), donor);
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(DISC.borrow(), new SonicCdGameModule(), 0, 0);
            for (int i = 0; i < 240; i++) loop.step();
            var player = GameServices.sprites().getMainPlayable();
            assertEquals(character, player.characterKey().persisted());
            assertEquals(donor, player.currentCrossGameFeatures().getDonorGameId());
            player.setAir(false);
            player.setGSpeed((short) 0);
            int forward = checkBalance(player, 1, Direction.RIGHT, 6, false);
            if (character.equals("sonic")) assertEquals(16, forward);
            int away = checkBalance(player, 3, Direction.LEFT, backwards, backwards != 6);
            if (backwards == 6) assertEquals(forward, away, "ticks per wobble step");
        }
    }

    private static int checkBalance(AbstractPlayableSprite player, int state, Direction facing,
                                    int script, boolean flip) {
        player.setDirection(facing);
        player.setBalanceState(state);
        player.getAnimationManager().resetLastAnimationId();
        var poses = player.getAnimationSet().getScript(script).frames();
        int hold = 0;
        for (int tick = 0; tick < 48; tick++) {
            player.getAnimationManager().update(tick);
            // Consecutive steps can share a drawing when the donor lacks a phase.
            if (hold == 0 && player.getAnimationFrameIndex() == 2) hold = tick;
            int frame = PlayableSpriteInternalAccess.drawnMappingFrame(player);
            assertTrue(poses.contains(frame), () -> "state " + state + " drew " + frame + " outside " + poses);
            assertEquals(flip, player.getRenderHFlip(), "state " + state);
            assertEquals(facing, player.getDirection());
        }
        assertTrue(hold > 0, "wobble must advance");
        return hold;
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void borrowedCdSonicShowsHisBallThroughoutASpinningSpringLaunch() throws Exception {
        CdTestMedia.usaCue();
        var sonic = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic"), "scd").sprite();
        var art = PlayerResidentBanks.presentationArt(sonic.getSpriteRenderer());
        var roll = sonic.getAnimationSet().getScript(CdSonicAnimation.ROLL).frames();
        // Spinning springs launch in Walk. Only the picture should change.
        sonic.setAir(true);
        sonic.setAnimationId(CdSonicAnimation.WALK);
        sonic.setGSpeed((short) 1);
        for (int angle = 1; angle < 256; angle += 4) {
            sonic.setFlipAngle(angle);
            sonic.getAnimationManager().update(angle / 4);
            int drawn = PlayableSpriteInternalAccess.drawnMappingFrame(sonic);
            assertTrue(roll.stream().anyMatch(frame ->
                    art.mappingFrames().get(frame).equals(art.mappingFrames().get(drawn))
                            && art.dplcFrames().get(frame).equals(art.dplcFrames().get(drawn))),
                    "Expected a CD ball frame, got 0x" + Integer.toHexString(drawn));
            assertEquals(CdSonicAnimation.WALK.id(), sonic.getAnimationId());
            assertFalse(sonic.getRolling());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void cdSonicHangsOnTheHydrocityBeltAndUsesHisDiscPosesAndColours() throws Exception {
        var stage = CdStagePayload.R41A;
        var image = new CdStageLoader(DISC.borrow()).readStage(stage);
        var entry = image.entry();
        var fixture = boot(MasterTitleScreen.GameEntry.SONIC_3K, List.of("sonic", "sonic", "sonic"),
                "s3k,scd,s1", Sonic3kZoneIds.ZONE_HCZ, 0);
        fixture.stepIdleFrames(90);
        var team = fixture.gameplayMode().getHeroesMode().team();
        var level = GameServices.level();
        var belt = level.getCurrentLevel().getObjects().stream()
                .filter(o -> o.objectId() == Sonic3kObjectIds.HCZ_CONVEYOR_BELT).findFirst().orElseThrow();
        for (int i = 0; i < team.size(); i++) {
            var player = team.get(i);
            NativePositionOps.writeXPosPreserveSubpixel(player, belt.x() + 150 - 60 * i);
            NativePositionOps.writeYPosPreserveSubpixel(player, belt.y() + 25);
            player.setAir(true);
            player.setGSpeed((short) 0);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
        }
        GameServices.camera().updatePosition(true);
        level.getObjectManager().reset(GameServices.camera().getX());
        fixture.stepIdleFrames(10);
        var cd = team.get(1);
        assertTrue(cd.isObjectMappingFrameControl());
        var renderer = cd.getSpriteRenderer();
        var art = PlayerResidentBanks.presentationArt(renderer);
        var hang = cd.getAnimationSet().getScript(CdAnimationIds.HANG_POLE);
        int held = PlayableSpriteInternalAccess.drawnMappingFrame(cd);
        assertTrue(hang.frames().stream().anyMatch(frame ->
                art.mappingFrames().get(frame).equals(art.mappingFrames().get(held))
                        && art.dplcFrames().get(frame).equals(art.dplcFrames().get(held))));
        var context = renderer.getRenderContext();
        var expected = new Palette();
        expected.fromSegaFormat(image.paletteEntryFirstLine(entry.paletteTable(), 3));
        assertTrue(expected.dataEquals(context.getPalette(0)));
        expected.fromSegaFormat(image.paletteEntryFirstLine(entry.paletteTable(), 0));
        assertTrue(expected.dataEquals(assertInstanceOf(Palette.class, context.getUnderwaterPalette(0))));

        // The same draw-time resolver serves vines, the rotating bar, chains and the other object poses.
        var poses = cd.currentGameModule().getDonorCapabilities().getNativeFramePoses();
        for (var pose : poses.entrySet()) {
            cd.setMappingFrame(pose.getKey());
            int drawn = PlayableSpriteInternalAccess.drawnMappingFrame(cd);
            var key = pose.getValue().key();
            assertEquals(pose.getKey().intValue(), cd.getMappingFrame(), key);
            assertFalse(art.mappingFrames().get(drawn).pieces().isEmpty(), key);
            assertFalse(art.dplcFrames().get(drawn).requests().isEmpty(), key);
            if (key.startsWith("pole/") || key.equals("hang/crane")) {
                assertTrue(cd.getAnimationSet().getScript(CdSonicAnimation.HANG).frames().contains(drawn), key);
            } else if (pose.getValue().fallback() == CanonicalAnimation.HANG) {
                assertTrue(drawn > 0xFF, key + " uses a grip or swing derived from the bar frames");
            } else {
                var animation = key.startsWith("twist/") ? CanonicalAnimation.FLOAT2 : pose.getValue().fallback();
                var script = cd.getAnimationSet().getScript(cd.resolveAnimationId(animation));
                assertTrue(script.frames().contains(drawn), key);
            }
        }
        cd.setMappingFrame(0);
        assertEquals(0, PlayableSpriteInternalAccess.drawnMappingFrame(cd));
    }
}
