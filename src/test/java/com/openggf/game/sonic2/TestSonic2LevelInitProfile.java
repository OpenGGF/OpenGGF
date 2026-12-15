package com.openggf.game.sonic2;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.RomTestUtils;
import com.openggf.data.Rom;
import com.openggf.level.LevelData;
import com.openggf.level.Palette;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.timing.Sonic2PreBgmTimingModel;
import com.openggf.tools.audio.completerun.s2.S2ProductionRequestProjector;

import com.openggf.game.InitStep;
import com.openggf.game.StaticFixup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import static com.openggf.audio.AudioTestSupport.installAudio;
import static org.junit.jupiter.api.Assertions.*;

public class TestSonic2LevelInitProfile {
    private Rom audioRom;

    private final Sonic2LevelInitProfile profile =
            new Sonic2LevelInitProfile(new Sonic2LevelEventManager());

    @BeforeEach
    public void setUp() {
        TestEnvironment.resetAll();
    }

    @AfterEach
    public void tearDown() {
        SessionManager.clear();
        if (audioRom != null) {
            audioRom.close();
        }
    }

    @Test
    public void teardownStepsMatchExpected14Steps() {
        List<InitStep> steps = profile.levelTeardownSteps();

        // 13 original teardown steps + 1 DebugOverlayManager reset = 14 total
        assertEquals(14, steps.size());

        // Verify ordering matches ROM teardown phases
        assertEquals("ResetAudio", steps.get(0).name());
        assertEquals("ResetCrossGameFeatures", steps.get(1).name());
        assertEquals("ResetS2LevelEvents", steps.get(2).name());
        assertEquals("ResetParallax", steps.get(3).name());
        assertEquals("ResetLevelManager", steps.get(4).name());
        assertEquals("ResetSprites", steps.get(5).name());
        assertEquals("ResetCollision", steps.get(6).name());
        assertEquals("ResetCamera", steps.get(7).name());
        assertEquals("ResetGraphics", steps.get(8).name());
        assertEquals("ResetFade", steps.get(9).name());
        assertEquals("ResetGameState", steps.get(10).name());
        assertEquals("ResetTimers", steps.get(11).name());
        assertEquals("ResetWater", steps.get(12).name());
        assertEquals("ResetDebugOverlay", steps.get(13).name());
    }

    @Test
    public void perTestResetOmitsAudioLevelManagerAndGraphics() {
        List<InitStep> steps = profile.perTestResetSteps();

        // Per-test reset: 12 operations (no audio, no level manager, no graphics).
        // ResetWater is followed by ReloadWater because per-test reset reuses
        // the loaded Level rather than running the full InitWater load step.
        assertEquals(12, steps.size());

        assertEquals("ResetS2LevelEvents", steps.get(0).name());
        assertEquals("ResetCrossGameFeatures", steps.get(1).name());
        assertEquals("ResetParallax", steps.get(2).name());
        assertEquals("ResetSprites", steps.get(3).name());
        assertEquals("ResetCollision", steps.get(4).name());
        assertEquals("ResetCamera", steps.get(5).name());
        assertEquals("ResetFade", steps.get(6).name());
        assertEquals("ResetGameState", steps.get(7).name());
        assertEquals("ResetTimers", steps.get(8).name());
        assertEquals("ResetWater", steps.get(9).name());
        assertEquals("ReloadWater", steps.get(10).name());
        assertEquals("ResetDebugOverlay", steps.get(11).name());
    }

    @Test
    public void postTeardownFixupsContainGroundSensorWiring() {
        List<StaticFixup> fixups = profile.postTeardownFixups();

        // GroundSensor no longer needs wiring â€” it resolves the active runtime level directly.
        assertEquals(0, fixups.size());
    }

    @Test
    public void levelLoadStepsContainsInitialPlcStepWithoutPostLoad() {
        List<InitStep> steps = profile.levelLoadSteps(new com.openggf.game.LevelLoadContext());
        assertEquals(18, steps.size());
        assertEquals("InitGameModule", steps.get(0).name());
        assertEquals("ConfigureAudio", steps.get(1).name());
        assertEquals("QueueLevelEntryFadeOut", steps.get(2).name());
        assertEquals("ScheduleLevelMusic", steps.get(3).name(),
                "the timing model must capture prior live state before load mutations");
        assertEquals("LoadLevelData", steps.get(4).name());
        assertEquals("InitBackgroundRenderer", steps.get(16).name());
        // Level_ChkWater fills the two reserved surface slots (s2.asm:4954-4959).
        assertEquals("InstallWaterSurfaceObjects", steps.get(17).name());
    }

    @Test
    void titleShowsBackgroundLinesUntilZoneMapsInstallTheLevelPalette() throws Exception {
        audioRom = new Rom();
        assertTrue(audioRom.open(requireSonic2Rom().getAbsolutePath()));
        TestEnvironment.configureRomFixture(audioRom);
        int index = LevelData.CHEMICAL_PLANT_2.getLevelIndex();
        GameServices.level().initGameModule(index);
        var game = assertInstanceOf(Sonic2.class, GameServices.level().getGame());
        var program = game.nativeLevelProgram();
        assertNotNull(program.maps());
        var prefix = game.loadFreshLevelPrefix(index, true);
        var expected = new Palette();
        for (int line = 0; line < 2; line++) {
            expected.fromSegaFormat(audioRom.readBytes(Sonic2Constants.SONIC_TAILS_PALETTE_ADDR
                    + line * Palette.PALETTE_SIZE_IN_ROM, Palette.PALETTE_SIZE_IN_ROM));
            assertTrue(prefix.getPalette(line).dataEquals(expected), "title line " + line);
        }
        prefix.materializeTitlePatterns();
        var empty = new Palette();
        assertTrue(prefix.getPalette(1).dataEquals(expected));
        assertTrue(prefix.getPalette(2).dataEquals(empty));
        assertTrue(prefix.getPalette(3).dataEquals(empty));

        prefix.materializeTerrain();
        var loaded = game.loadLevel(index);
        assertFalse(prefix.getPalette(1).dataEquals(expected));
        for (int line = 0; line < 4; line++) {
            assertTrue(prefix.getPalette(line).dataEquals(loaded.getPalette(line)), "loaded line " + line);
        }
    }

    @Test
    public void scheduledLevelMusicResolvesTheRomZoneNotTheProgressionIndex()
            throws Exception {
        // Chemical Plant is progression index 1 in Sonic2ZoneRegistry but ROM
        // zone 0x0D. ScheduleLevelMusic must resolve the timing model with the
        // ROM pair, because the model indexes the ROM level-data directory and
        // branches on Current_Zone/Current_Act. Feeding it the progression
        // index reads another zone's PLC and title-card data and silently
        // drops the CPZ act 2 water arm.
        java.io.File romFile = RomTestUtils.ensureSonic2RomAvailable();
        org.junit.jupiter.api.Assumptions.assumeTrue(romFile != null,
                "Sonic 2 REV01 ROM not available — skipping test");
        audioRom = new Rom();
        assertTrue(audioRom.open(romFile.getAbsolutePath()));

        int cpz2LevelIndex = LevelData.CHEMICAL_PLANT_2.getLevelIndex();
        int entry = Sonic2Constants.LEVEL_SELECT_ADDR + cpz2LevelIndex * 2;
        int romZoneId = Byte.toUnsignedInt(audioRom.readByte(entry));
        int romActId = Byte.toUnsignedInt(audioRom.readByte(entry + 1));
        assertEquals(Sonic2ZoneConstants.ROM_ZONE_CPZ, romZoneId,
                "the ROM LevelOrder table must supply CPZ's ROM zone id");
        assertEquals(1, romActId);
        assertNotEquals(romZoneId, 1,
                "the ROM zone id and the progression index must not coincide, "
                        + "otherwise this test cannot detect the confusion");

        var resolved = assertInstanceOf(Sonic2PreBgmTimingModel.Resolved.class,
                Sonic2PreBgmTimingModel.resolve(audioRom, romZoneId, romActId,
                        java.util.OptionalInt.empty(),
                        Sonic2PreBgmTimingModel.Region.NTSC, false));
        assertEquals(Sonic2PreBgmTimingModel.WaterPath.CPZ,
                resolved.evidence().levelEntry().waterPath(),
                "CPZ act 2 must select the underwater arm");

        // The same call with the progression index resolves a different zone's
        // work, so the confusion is silent rather than an error. The terminal
        // bucket is a whole row and can coincide by chance, so assert the
        // modelled work instead of the countdown it happens to land on.
        var wrong = assertInstanceOf(Sonic2PreBgmTimingModel.Resolved.class,
                Sonic2PreBgmTimingModel.resolve(audioRom, 1, romActId,
                        java.util.OptionalInt.empty(),
                        Sonic2PreBgmTimingModel.Region.NTSC, false));
        assertEquals(Sonic2PreBgmTimingModel.WaterPath.NONE,
                wrong.evidence().levelEntry().waterPath(),
                "the progression index silently drops CPZ's underwater arm");
        assertNotEquals(
                resolved.evidence().levelEntry().plcCalls(),
                wrong.evidence().levelEntry().plcCalls(),
                "the progression index walks another zone's PLC queue");
    }

    @Test
    void unregisteredOpaqueIndexCancelsStockMusicInsteadOfPublishingEagerly() throws Exception {
        audioRom = new Rom();
        assertTrue(audioRom.open(requireSonic2Rom().getAbsolutePath()));
        TestEnvironment.configureRomFixture(audioRom);
        var level = GameServices.level();
        var activeProfile = GameServices.module().getLevelInitProfile();
        var audio = GameServices.audio();
        audio.setBackend(new NullAudioBackend());
        int stockIndex = LevelData.EMERALD_HILL_1.getLevelIndex();
        level.initGameModule(stockIndex);
        level.configureAudio();

        var stock = new LevelLoadContext();
        stock.setLevelIndex(stockIndex);
        var stockSteps = activeProfile.levelLoadSteps(stock);
        stockSteps.get(stepIndex(stockSteps, "ScheduleLevelMusic")).execute();
        assertTrue(activeProfile.isLevelMusicPublicationPending());

        // The same opaque value allocated to the first additive level has no
        // authored meaning in this stock registry. Its accidental LevelOrder
        // bytes must still be rejected by the native model.
        int unregisteredIndex = 0x400;
        assertNull(GameServices.module().getZoneRegistry()
                .modZoneRuntimeContribution(unregisteredIndex));
        int entry = Sonic2Constants.LEVEL_SELECT_ADDR + unregisteredIndex * 2;
        assertInstanceOf(Sonic2PreBgmTimingModel.Unresolved.class,
                Sonic2PreBgmTimingModel.resolve(audioRom,
                        Byte.toUnsignedInt(audioRom.readByte(entry)),
                        Byte.toUnsignedInt(audioRom.readByte(entry + 1)),
                        java.util.OptionalInt.empty(),
                        Sonic2PreBgmTimingModel.Region.NTSC, false));
        var invalid = new LevelLoadContext();
        invalid.setLevelIndex(unregisteredIndex);
        var invalidSteps = activeProfile.levelLoadSteps(invalid);
        invalidSteps.get(stepIndex(invalidSteps, "ScheduleLevelMusic")).execute();

        assertFalse(activeProfile.isLevelMusicPublicationPending());
        for (int frame = 0; frame < 12; frame++) {
            activeProfile.serviceLevelLoadVBlank();
            audio.presentFrame(PresentationMode.FORWARD);
        }
        assertNull(audio.captureLogicalSnapshot().presentation().activeMusic(),
                "an unknown index must neither bypass native guards nor release stale stock music");
    }

    @Test
    public void levelEntryTransfersFadeOutThroughPlaySoundBeforeLaterRequests() {
        S2ProductionRequestProjector projector = new S2ProductionRequestProjector();
        Sonic2AudioProfile audioProfile = new Sonic2AudioProfile(projector);
        AudioManager audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        audioRom = new Rom();
        assertTrue(audioRom.open(requireSonic2Rom().getAbsolutePath()));
        audio.setRom(audioRom);
        installAudio(audio, audioProfile);
        audio.setSoundMap(audioProfile.getSoundMap());

        List<InitStep> steps = profile.levelLoadSteps(new LevelLoadContext());
        int entryRequestIndex = stepIndex(steps, "QueueLevelEntryFadeOut");
        assertTrue(stepIndex(steps, "ConfigureAudio") < entryRequestIndex,
                "the production request service must exist before PlaySound writes SFX0");
        assertTrue(entryRequestIndex < stepIndex(steps, "ScheduleLevelMusic"),
                "Level-entry fade-out precedes the later level-music request");
        assertTrue(entryRequestIndex < stepIndex(steps, "QueueInitialPlcs"),
                "Level-entry PlaySound must precede ClearPLC and the initial PLC loads");

        steps.get(entryRequestIndex).execute();
        audio.presentFrame(PresentationMode.FORWARD);
        assertEquals(1, projector.requests().size());
        assertEquals(0xF9, projector.requests().getFirst().nativeId());
        assertEquals(0, projector.requests().getFirst().queueSlot(),
                "PlaySound writes Sound_Queue.SFX0");

        steps.get(entryRequestIndex).execute();
        audio.presentFrame(PresentationMode.FORWARD);
        assertEquals(1, projector.requests().size(),
                "the same level-entry boundary publishes F9 exactly once");

        assertTrue(audio.playSfx(0xA0));
        audio.presentFrame(PresentationMode.FORWARD);
        assertEquals(List.of(0xF9, 0xA0), projector.requests().stream()
                .map(request -> request.nativeId()).toList(),
                "the route-independent Level entry request must stay ahead of later SFX");
    }

    private static int stepIndex(List<InitStep> steps, String name) {
        for (int i = 0; i < steps.size(); i++) {
            if (name.equals(steps.get(i).name())) {
                return i;
            }
        }
        fail("Missing level-load step: " + name);
        return -1;
    }

    @Test
    public void levelLoadStepsContains20Steps() {
        com.openggf.game.LevelLoadContext ctx = new com.openggf.game.LevelLoadContext();
        ctx.setIncludePostLoadAssembly(true);
        List<InitStep> steps = profile.levelLoadSteps(ctx);

        assertEquals(28, steps.size());

        // Original 12 ROM-aligned resource loading steps
        // (InitObjectManager + InitCameraBounds merged into InitObjectSystem)
        assertEquals("InitGameModule", steps.get(0).name());
        assertEquals("ConfigureAudio", steps.get(1).name());
        assertEquals("QueueLevelEntryFadeOut", steps.get(2).name());
        assertEquals("ScheduleLevelMusic", steps.get(3).name());
        assertEquals("LoadLevelData", steps.get(4).name());
        assertEquals("QueueInitialPlcs", steps.get(5).name());
        assertTrue(steps.stream().anyMatch(s -> s.name().equals("QueueInitialPlcs")),
                "S2 Level must queue its ROM primary, Std2, and selected life PLC before title-card admission");
        // Level_ClrRam zeroes RNG_seed after the level's LoadPLC calls
        // (docs/s2disasm/s2.asm:4802-4809).
        assertEquals("ResetRng", steps.get(6).name());
        assertEquals("DiscardPendingPlayerDma", steps.get(7).name());
        // Level_ClrRam clears both player slots (docs/s2disasm/s2.asm:4806-4809), then
        // InitPlayers fixes the roster before any art loads (docs/s2disasm/s2.asm:5177-5196).
        assertEquals("AssembleNativeSidekickRoster", steps.get(8).name());
        assertEquals("InitAnimatedContent", steps.get(9).name());
        assertEquals("InitObjectSystem", steps.get(10).name());
        assertEquals("InitGameplayState", steps.get(11).name());
        assertEquals("InitRings", steps.get(12).name());
        assertEquals("InitZoneFeatures", steps.get(13).name());
        assertEquals("InitArt", steps.get(14).name());
        assertEquals("InitPlayerAndCheckpoint", steps.get(15).name());
        assertEquals("InitWater", steps.get(16).name());
        assertEquals("InitBackgroundRenderer", steps.get(17).name());

        // Seven existing assembly steps plus the coalesced native speed-word initializer
        assertEquals("RestoreCheckpoint", steps.get(18).name());
        assertEquals("SpawnPlayer", steps.get(19).name());
        assertEquals("ResetPlayerState", steps.get(20).name());
        assertEquals("InitCamera", steps.get(21).name());
        // LevelSizeLoad / InitCam_SCZ clears the Sky Chase scroll state with the camera
        // (docs/s2disasm/s2.asm:14665-14688, 15090-15093).
        assertEquals("ResetSkyChaseScroll", steps.get(22).name());
        assertEquals("InitLevelEvents", steps.get(23).name());
        assertEquals("SpawnSidekick", steps.get(24).name());
        assertEquals("InitNativePlayerSpeedWords", steps.get(25).name());
        assertEquals("RequestTitleCard", steps.get(26).name());
        // Level_ChkWater fills the two reserved surface slots (s2.asm:4954-4959).
        assertEquals("InstallWaterSurfaceObjects", steps.get(27).name());
    }

    @Test
    void nativeSpeedInitializationIsOnlyAnAssembledNonPreviewBoundary() {
        var unassembled = new LevelLoadContext();
        assertFalse(profile.levelLoadSteps(unassembled).stream().anyMatch(step -> step.name().equals("InitNativePlayerSpeedWords")));
        var preview = new LevelLoadContext();
        preview.setIncludePostLoadAssembly(true);
        preview.setLoadMode(com.openggf.game.LevelLoadMode.PREVIEW_CAPTURE);
        assertFalse(profile.levelLoadSteps(preview).stream().anyMatch(step -> step.name().equals("InitNativePlayerSpeedWords")));
        TestEnvironment.configureGameModuleFixture(com.openggf.tests.rules.SonicGame.SONIC_2);
        var sonic = new com.openggf.sprites.playable.Sonic("sonic", (short) 100, (short) 200);
        var tails = new com.openggf.sprites.playable.Tails("tails", (short) 100, (short) 200);
        GameServices.sprites().addSprite(sonic); tails.setCpuControlled(true); GameServices.sprites().addSprite(tails);
        sonic.giveSpeedShoes(8); tails.giveSpeedShoes(8);
        sonic.resetState(); tails.resetState();
        assertEquals(-1, com.openggf.sprites.playable.PlayableSpriteInternalAccess.nativeMaximumSpeedWord(sonic));
        assertEquals(-1, com.openggf.sprites.playable.PlayableSpriteInternalAccess.nativeMaximumSpeedWord(tails));
        var assembled = new LevelLoadContext(); assembled.setIncludePostLoadAssembly(true);
        var steps = profile.levelLoadSteps(assembled);
        int init = stepIndex(steps, "InitNativePlayerSpeedWords");
        assertEquals(stepIndex(steps, "SpawnSidekick") + 1, init);
        assertEquals(init + 1, stepIndex(steps, "RequestTitleCard"));
        com.openggf.game.LevelLoadRuntimeAccess.bindWorld(assembled, GameServices.level().getWorldSession());
        assertThrows(NullPointerException.class, () -> steps.get(init).execute(),
                "assembled init requires its actual participants, with no global manager fallback");
        com.openggf.game.LevelLoadRuntimeAccess.bindParticipants(assembled,
                GameServices.level().getWorldSession(), GameServices.sprites());
        steps.get(init).execute();
        for (var actor : List.of(sonic, tails)) {
            assertEquals(0x600, com.openggf.sprites.playable.PlayableSpriteInternalAccess.nativeMaximumSpeedWord(actor));
            assertEquals(0xC, com.openggf.sprites.playable.PlayableSpriteInternalAccess.nativeAccelerationWord(actor));
            assertEquals(0x80, com.openggf.sprites.playable.PlayableSpriteInternalAccess.nativeDecelerationWord(actor));
        }
    }

    @Test
    public void teardownStepsAreImmutable() {
        try {
            profile.levelTeardownSteps().add(null);
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException e) {
            // expected
        }
    }

    @Test
    public void levelLoadStepsAreImmutable() {
        try {
            com.openggf.game.LevelLoadContext ctx = new com.openggf.game.LevelLoadContext();
            ctx.setIncludePostLoadAssembly(true);
            profile.levelLoadSteps(ctx).add(null);
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException e) {
            // expected
        }
    }

    private static java.io.File requireSonic2Rom() {
        java.io.File romFile = RomTestUtils.ensureSonic2RomAvailable();
        org.junit.jupiter.api.Assumptions.assumeTrue(romFile != null,
                "Sonic 2 REV01 ROM not available — skipping test");
        return romFile;
    }
}
