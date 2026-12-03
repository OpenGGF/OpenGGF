package com.openggf.game.sonic3k.events;

import com.openggf.camera.Camera;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.snapshot.LevelEventSnapshot;
import com.openggf.game.sonic3k.S3kCollisionLayoutRewindAdapter;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kMonitorObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kPointsObjectInstance;
import com.openggf.game.sonic3k.objects.SongFadeTransitionInstance;
import com.openggf.game.sonic3k.objects.MhzShipPropellerInstance;
import com.openggf.game.sonic3k.objects.MhzShipSequenceControllerInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossArenaHelperInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance;
import com.openggf.game.sonic3k.resources.S3kKosDecompressionDescriptor;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.sonic3k.scroll.SwScrlMhz;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.level.scroll.M68KMath;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.AnimalObjectInstance;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.level.resources.LoadOp;
import com.openggf.level.resources.ResourceLoader;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static com.openggf.level.scroll.M68KMath.negWord;
import static com.openggf.level.scroll.M68KMath.unpackBG;
import static com.openggf.level.scroll.M68KMath.unpackFG;

@RequiresRom(SonicGame.SONIC_3K)
class TestSonic3kMHZEvents {
    @Test
    void act1ScreenEventAppliesRomDynamicMinXAndMaxY() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x0800, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        camera.setMinX((short) 0);
        camera.setMaxY((short) 0);
        events.update(0, 0);

        assertEquals(0x00C0, camera.getMinX() & 0xFFFF,
                "MHZ1 sub_54B80 should clamp Camera_min_X_pos to $00C0 while player Y < $580");
        assertEquals(0x0AA0, camera.getMaxY() & 0xFFFF,
                "MHZ1_ScreenEvent should leave Camera_max_Y_pos at $0AA0 before the lower end path");

        fixture.sprite().setCentreY((short) 0x0580);
        fixture.sprite().setCentreX((short) 0x4100);
        events.update(0, 1);

        assertEquals(0x0000, camera.getMinX() & 0xFFFF,
                "MHZ1 sub_54B80 should reopen Camera_min_X_pos to 0 after player Y >= $580");
        assertEquals(0x0710, camera.getMaxY() & 0xFFFF,
                "MHZ1_ScreenEvent should lower Camera_max_Y_pos to $0710 once player X >= $4100");
    }

    @Test
    void act1LevelLoadPinsCameraAndMinXToRomMhzStart() {
        // ROM Get_LevelSizeStart loc_1BF1E (sonic3k.asm:38254-38265): MHZ1
        // (Current_zone_and_act==$0700) played as Sonic/Tails (Player_mode<3)
        // with Sonic 3 locked on (SK_alone_flag==0) overrides Camera_min_X_pos
        // to $00C0 and forces the initial Camera_X_pos to $00C0.
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");

        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .build();

        Camera camera = fixture.camera();
        assertEquals(0x00C0, camera.getMinX() & 0xFFFF,
                "MHZ1 Get_LevelSizeStart should set Camera_min_X_pos to $00C0 at level load");
        assertEquals(0x00C0, camera.getX() & 0xFFFF,
                "MHZ1 Get_LevelSizeStart should force the initial Camera_X_pos to $00C0 at level load");
    }

    @Test
    void act1LevelLoadKeepsLevelSizesMinXForKnuckles() {
        // ROM loc_1BF1E skips the $00C0 override when Player_mode >= 3
        // (Knuckles, cmpi.w #3 / bhs.s), leaving Camera_min_X_pos at MHZ1's
        // LevelSizes xstart of 0 (sonic3k.asm:38151,38257-38258).
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");

        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .build();

        Level level = GameServices.level().getCurrentLevel();
        assertNotNull(level, "MHZ1 level should load for Knuckles");
        assertEquals(0x0000, level.getMinX() & 0xFFFF,
                "MHZ1 loaded as Knuckles should keep the LevelSizes xstart of 0 (no $00C0 override)");
    }

    @Test
    void act1FreshKnucklesFallsOnTheFirstGameplayPass() {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .withFreshLevelStartLifecycle()
                .build();
        var knuckles = fixture.sprite();

        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
        assertTrue(knuckles.getAir(), "loc_693E sets the airborne bit before Knuckles_Init");
        assertEquals(Sonic3kAnimationIds.HURT_FALL.id(), knuckles.getAnimationId());
        assertEquals(0, knuckles.getYSpeed(), "initial assembly does not apply gravity");

        fixture.stepIdleFrames(1);

        assertEquals(0x0038, knuckles.getYSpeed(), "the first LevelLoop pass applies gravity");
        assertEquals(Sonic3kAnimationIds.HURT_FALL.id(), knuckles.getAnimationId());
    }

    @Test
    void act1LockedOnKnucklesUsesHeightBasedMinX() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x0800, (short) 0x0700)
                .startPositionIsCentre()
                .build();
        GameServices.zoneRuntimeRegistry().install(new MhzZoneRuntimeState(0, PlayerCharacter.KNUCKLES));

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        camera.setMinX((short) 0);
        fixture.sprite().setCentreY((short) 0x0700);

        events.update(0, 0);

        assertEquals(0, camera.getMinX() & 0xFFFF,
                "sub_54B80 uses the locked-on branch for Knuckles too; SK_alone_flag is not player mode");
        fixture.sprite().setCentreY((short) 0x057F);
        events.update(0, 1);
        assertEquals(0xC0, camera.getMinX() & 0xFFFF);
        fixture.sprite().setCentreY((short) 0x0580);
        events.update(0, 2);
        assertEquals(0, camera.getMinX() & 0xFFFF);
    }

    @Test
    void act1ScreenEventArmsMinibossArenaAtRomCameraThreshold() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x4100, (short) 0x0580)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        camera.setX((short) 0x4298);
        camera.setY((short) 0x0710);

        events.update(0, 0);

        assertTrue(events.isBossFlag(),
                "MHZ1_ScreenEvent should set Events_bg+$00/Boss_flag when camera reaches the miniboss arena");
        assertEquals(0x08, events.getSpecialEventsRoutine(),
                "MHZ1_ScreenEvent should publish Special_events_routine=$08 for the miniboss arena");
        assertEquals(0x0710, camera.getMinY() & 0xFFFF,
                "MHZ1_ScreenEvent should lock Camera_min_Y_pos to $0710 at the miniboss arena");
    }

    @Test
    void act1MinibossSpecialEventLoopsArenaAtRomThreshold() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x4410, (short) 0x0710)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        camera.setX((short) 0x4400);
        events.setBossFlag(true);
        events.setSpecialEventsRoutine(0x08);
        RepeatShiftProbeObject probe = new RepeatShiftProbeObject(0x4308, 0x0710);
        GameServices.level().getObjectManager().addDynamicObject(probe);

        events.updateSpecialEvents(0);

        assertEquals(0x0200, events.getLevelRepeatOffset(),
                "MHZ1 loc_54CB0 should publish Level_repeat_offset=$0200 at Camera_X_pos >= $4400");
        assertEquals(0x4200, camera.getX() & 0xFFFF,
                "loc_54CB0 subtracts $200 from Camera_X_pos when the loop threshold is reached");
        assertEquals(0x4200, camera.getMinX() & 0xFFFF,
                "loc_54CB0 mirrors the wrapped Camera_X_pos into Camera_min_X_pos");
        assertEquals(0x4298, camera.getMaxX() & 0xFFFF,
                "loc_54CB0 clamps Camera_max_X_pos back to the miniboss arena lock");
        assertEquals(0x4210, fixture.sprite().getCentreX() & 0xFFFF,
                "loc_54CB0 subtracts $200 from Player_1.x_pos during the loop wrap");
        assertEquals(0x4108, probe.getX(),
                "active level-space objects should shift back with the same $200 repeat offset");
    }

    @Test
    void act1MinibossRepeatSkipsObjectsWithoutExplicitRepeatParticipation() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x4410, (short) 0x0710)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        camera.setX((short) 0x4400);
        events.setBossFlag(true);
        events.setSpecialEventsRoutine(0x08);
        GameServices.level().getObjectManager().addDynamicObject(new SpawnlessDynamicProbeObject());

        events.updateSpecialEvents(0);

        assertEquals(0x0200, events.getLevelRepeatOffset(),
                "MHZ1 loc_54CB0 should still publish Level_repeat_offset while spawnless helpers are present");
        assertEquals(0x4200, camera.getX() & 0xFFFF,
                "spawnless dynamic helpers must not abort the MHZ1 repeat wrap");
    }

    @Test
    void act1ScreenEventAllocatesMhzMinibossAtRomCameraThreshold() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x4100, (short) 0x0580)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        camera.setX((short) 0x4298);
        camera.setY((short) 0x0710);

        events.update(0, 0);

        long minibossCount = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(com.openggf.game.sonic3k.objects.MhzMinibossInstance.class::isInstance)
                .count();
        assertEquals(1, minibossCount,
                "MHZ1_ScreenEvent should AllocateObject and install Obj_MHZMiniboss when the camera reaches $4298/$0710");
    }

    @Test
    void act1BackgroundEventRequestsRomSeamlessAct2ReloadWhenResultsSignalArrives() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x4400, (short) 0x0710)
                .startPositionIsCentre()
                .build();

        Sonic3kLevelEventManager manager =
                (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        manager.signalActTransition();
        Sonic3kMHZEvents events = spy(getMhzEvents());
        LevelManager level = mock(LevelManager.class, delegatesTo(GameServices.level()));
        doReturn(level).when(events).levelManager();
        // Inspect the request at the synchronous ScreenEvents handoff.
        // The separate reload test executes the request on the real level.
        doNothing().when(level).applySynchronousScreenEventTransition(any());
        assertTrue(events.isActTransitionFlagActive(),
                "Obj_LevelResultsCreate should route Events_fg_5 through the MHZ event handler");

        events.update(0, 1);

        var requestCaptor = ArgumentCaptor.forClass(SeamlessLevelTransitionRequest.class);
        verify(level).applySynchronousScreenEventTransition(requestCaptor.capture());
        SeamlessLevelTransitionRequest request = requestCaptor.getValue();
        assertNotNull(request,
                "MHZ1_BackgroundEvent should request the seamless act reload when Events_fg_5 is set");
        assertEquals(SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL, request.type(),
                "MHZ1_BackgroundEvent should reload the target level data like Current_zone_and_act=$0701");
        assertEquals(Sonic3kZoneIds.ZONE_MHZ, request.targetZone(),
                "MHZ1_BackgroundEvent should keep the current zone when moving to Act 2");
        assertEquals(1, request.targetAct(),
                "MHZ1_BackgroundEvent should request Mushroom Hill Act 2");
        assertEquals(-0x4200, request.playerOffsetX(),
                "MHZ1_BackgroundEvent should subtract $4200 from both players during the reload");
        assertEquals(-0x4200, request.cameraOffsetX(),
                "MHZ1_BackgroundEvent should subtract $4200 from camera X during the reload");
        assertEquals(0, request.playerOffsetY(),
                "MHZ1_BackgroundEvent should not vertically offset players during the reload");
        assertTrue(request.preserveMusic(),
                "MHZ1_BackgroundEvent should preserve the Act 2 music already started by the results path");
        assertTrue(request.preserveLevelGamestate(),
                "Load_Level must retain the live Obj_LevelResults ring/time globals");
        assertTrue(request.preserveEndOfLevelActive(),
                "the carried results owner keeps _unkFAA8 active across Load_Level");
        assertTrue(request.preserveOffsetCameraPosition(),
                "MHZ subtracts $4200 from the live camera and does not recenter it from Player_1");
        assertEquals(request.postTransitionMinX(), request.postTransitionMinXTarget(),
                "the engine target must mirror ROM's single Camera_Min_X_pos word");
        assertEquals(request.postTransitionMaxX(), request.postTransitionMaxXTarget(),
                "the engine target must mirror ROM's single Camera_Max_X_pos word");
        assertTrue(request.resetLevelGamestateAtInLevelTitleCardDisplay(),
                "the carried results globals reset only when the in-level Act 2 title card is displayed");
        assertEquals(com.openggf.game.TitleCardResetGates.NATIVE_WAIT_GATE,
                request.inLevelTitleCardResetAdditionalDispatches(),
                "the retained title waits for its own children's movement latch");
        assertEquals(0, request.inLevelTitleCardExitAdditionalDispatches(),
                "retained title retirement publishes the flag directly");
        assertFalse(request.showInLevelTitleCard(),
                "the reload must leave title publication to the carried results object");
        assertTrue(request.preserveEndOfLevelFlag(),
                "Load_Level preserves the results and title completion flags");
        assertFalse(events.isActTransitionFlagActive(),
                "MHZ1_BackgroundEvent should clear Events_fg_5 after consuming the transition signal");
        assertFalse(events.isBossFlag(),
                "MHZ1_BackgroundEvent should clear Boss_flag after queuing the Act 2 reload");
        assertEquals(0, events.getSpecialEventsRoutine(),
                "MHZ1_BackgroundEvent should clear Special_events_routine after queuing the Act 2 reload");
    }

    @Test
    void resultsSignalRebasesInScreenEventsAndRetainsCameraBoundsUntilTitleEnd() {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x43C0, (short) 0x07AC)
                .startPositionIsCentre()
                .build();

        var level = GameServices.level();
        var state = GameServices.gameState();
        var camera = fixture.camera();
        var tails = GameServices.sprites().getSidekicks().getFirst();
        tails.setCentreX((short) 0x4387);
        tails.setCentreY((short) 0x07B0);
        camera.setX((short) 0x4298);
        camera.setXCopy((short) 0x4299);
        camera.setY((short) 0x0710);
        camera.setMinX((short) 0x4298);
        camera.setMaxX((short) 0x4298);
        camera.setMinY((short) 0x0710);
        camera.setMinYTarget((short) 0x0710);
        camera.setMaxY((short) 0x0710);
        camera.setMaxYTarget((short) 0x0710);
        state.setEndOfLevelActive(true);
        level.getLevelGamestate().setRings(87);
        int levelFrameCounter = level.getFrameCounter();

        var outgoing = getMhzEvents();
        outgoing.setBossFlag(true);
        outgoing.setSpecialEventsRoutine(8);
        var manager = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        manager.signalActTransition();
        assertTrue(outgoing.isActTransitionFlagActive());

        outgoing.update(0, levelFrameCounter);

        assertNull(level.consumeSeamlessTransitionRequest(), "ScreenEvents completes the reload itself");
        assertEquals(1, level.getCurrentAct());
        assertEquals(0, level.getApparentAct(), "the carried results owner still owns apparent act");
        assertEquals(0x01C0, fixture.sprite().getCentreX());
        assertEquals(0x07AC, fixture.sprite().getCentreY());
        assertEquals(0x0187, tails.getCentreX());
        assertEquals(0x07B0, tails.getCentreY());
        assertEquals(0x0098, camera.getX());
        assertEquals(0x0099, camera.getXCopy());
        assertEquals(0x0098, camera.getMinX());
        assertEquals(0x0098, camera.getMaxX());
        assertEquals(0x0098, camera.getMinXTarget());
        assertEquals(0x0098, camera.getMaxXTarget());
        assertEquals(0x0710, camera.getY());
        assertEquals(0x0710, camera.getYCopy());
        assertEquals(levelFrameCounter, level.getFrameCounter());
        assertFalse(level.isSidekickRomVisibleReloadFrameCounterBridgeActive());
        assertTrue(state.isEndOfLevelActive());
        assertFalse(state.isEndOfLevelFlag());
        assertEquals(87, level.getLevelGamestate().getRings());
        assertFalse(level.consumeInLevelTitleCardRequest());
        assertFalse(outgoing.isActTransitionFlagActive());
        assertFalse(outgoing.isBossFlag());
        assertEquals(0, outgoing.getSpecialEventsRoutine());

        var incoming = getMhzEvents();
        assertNotSame(outgoing, incoming);
        incoming.update(1, levelFrameCounter + 1);
        assertEquals(0, incoming.getEventRoutine());
        assertEquals(0x0710, camera.getMinY());
        assertEquals(0x0710, camera.getMaxY());
        assertEquals(0x0710, camera.getMinYTarget());
        assertEquals(0x0710, camera.getMaxYTarget());

        state.setEndOfLevelFlag(true);
        incoming.update(1, levelFrameCounter + 2);
        assertEquals(4, incoming.getEventRoutine(), "loc_54DB0 observes title completion");
        assertEquals(0x0710, camera.getMaxY(), "normal Act 2 bounds start on the following dispatch");
        incoming.update(1, levelFrameCounter + 3);
        assertEquals(0x09A0, camera.getMaxY(), "loc_54DBE now owns the vertical bounds");
    }

    @Test
    void seamlessReloadRetainsTheDirectBackgroundDmaUntilTheNextAnimationPass() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x43C0, (short) 0x07AC)
                .startPositionIsCentre().build();
        fixture.stepFrame(false, false, false, false, false);
        var levelManager = GameServices.level();
        var previous = levelManager.getCurrentLevel();
        var oldState = com.openggf.game.sonic3k.runtime.S3kRuntimeStates.currentMhz(GameServices.zoneRuntimeRegistry()).orElseThrow();
        int retainedBgX = oldState.publishedBgCameraX();
        int retainedMiddleX = oldState.middleBgCameraX();
        int retainedNearX = oldState.nearBgCameraX();
        // AnimateTiles_MHZ transfers $80 words at tile $1B8 and $200 words at
        // tile $1D5. MHZ1_BackgroundEvent calls Load_Level, never a VRAM clear.
        int[] starts = {0x1B8, 0x1D5};
        int[] counts = {8, 32};
        byte[][] expected = new byte[2][];
        for (int range = 0; range < starts.length; range++) {
            expected[range] = new byte[counts[range] * Pattern.PATTERN_SIZE_IN_MEM];
            for (int tile = 0; tile < counts[range]; tile++)
                previous.getPattern(starts[range] + tile).copyInto(expected[range], tile * Pattern.PATTERN_SIZE_IN_MEM);
        }
        ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).signalActTransition();
        var request = captureSynchronousAct2Reload(getMhzEvents(), levelManager, 1);
        assertNotNull(request);
        assertEquals(1, levelManager.getCurrentAct());
        var newState = com.openggf.game.sonic3k.runtime.S3kRuntimeStates.currentMhz(GameServices.zoneRuntimeRegistry()).orElseThrow();
        assertEquals(retainedBgX, newState.publishedBgCameraX(), "MHZ1_BackgroundEvent retains Events_fg_1 across camera rebase");
        assertEquals(retainedMiddleX, newState.middleBgCameraX());
        assertEquals(retainedNearX, newState.nearBgCameraX());
        for (int range = 0; range < starts.length; range++) {
            byte[] actual = new byte[expected[range].length];
            for (int tile = 0; tile < counts[range]; tile++)
                levelManager.getCurrentLevel().getPattern(starts[range] + tile)
                        .copyInto(actual, tile * Pattern.PATTERN_SIZE_IN_MEM);
            assertArrayEquals(expected[range], actual,
                    "Load_Level retains the displayed background DMA, without advancing its animation clock");
        }
    }

    @Test
    void act2ScreenInitLoadsGreenSeasonForLowerEarlyStart() throws IOException {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x0800, (short) 0x0600)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.GREEN, events.getSeasonPaletteMode(),
                "MHZ2_ScreenInit should choose Pal_MHZ1+$20 for X < $09C0 and Y >= $0600");
        assertFalse(events.isSeasonFlagSet(), "MHZ2_ScreenInit should clear _unkF7C1 for the green season");
        assertFalse(events.isAutumnTriggerFlagSet(),
                "MHZ2_ScreenInit should clear Events_bg+$04 for the green season");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ1_LINE3_ADDR);
    }

    @Test
    void act2ScreenInitLoadsAutumnSeasonForMiddleStart() throws IOException {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.AUTUMN, events.getSeasonPaletteMode(),
                "MHZ2_ScreenInit should choose Pal_MHZ2+$20 for $09C0 <= X < $2940");
        assertTrue(events.isSeasonFlagSet(), "MHZ2_ScreenInit should set _unkF7C1 for autumn");
        assertTrue(events.isAutumnTriggerFlagSet(), "MHZ2_ScreenInit should set Events_bg+$04 for autumn");
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());
        assertEquals(events.getSeasonPaletteMode(), runtimeState.seasonPaletteMode());
        assertTrue(runtimeState.isSeasonFlagSet(),
                "MHZ runtime state should expose _unkF7C1 for object/event consumers");
        assertTrue(runtimeState.isAutumnTriggerFlagSet(),
                "MHZ runtime state should expose Events_bg+$04 for object/event consumers");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_LINE3_ADDR);
    }

    @Test
    void act2ScreenInitLoadsGoldSeasonForLateStart() throws IOException {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x2940, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.GOLD, events.getSeasonPaletteMode(),
                "MHZ2_ScreenInit should choose Pal_MHZ2Gold for X >= $2940");
        assertTrue(events.isSeasonFlagSet(), "MHZ2_ScreenInit should set _unkF7C1 for gold");
        assertFalse(events.isAutumnTriggerFlagSet(),
                "MHZ2_ScreenInit should leave Events_bg+$04 clear for gold");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_GOLD_ADDR);
    }

    @Test
    void act2SeasonTriggerEntersAutumnFromGreenAtRomRegionOne() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x0800, (short) 0x0600)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x09C0);
        fixture.sprite().setCentreY((short) 0x07E0);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.AUTUMN, events.getSeasonPaletteMode(),
                "sub_55008 region 1 should enter autumn once player X reaches $09C0");
        assertTrue(events.isSeasonFlagSet(), "loc_55098 should set _unkF7C1");
        assertTrue(events.isAutumnTriggerFlagSet(), "loc_55098 should set Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_LINE3_ADDR);
    }

    @Test
    void act2SeasonTriggerLeavesAutumnForGreenAtRomRegionZero() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x0440);
        fixture.sprite().setCentreY((short) 0x0680);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.GREEN, events.getSeasonPaletteMode(),
                "sub_55008 region 0 should return to green when Events_bg+$04 is set and player Y reaches $0680");
        assertFalse(events.isSeasonFlagSet(), "loc_550A8 should clear _unkF7C1");
        assertFalse(events.isAutumnTriggerFlagSet(), "loc_550A8 should clear Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ1_LINE3_ADDR);
    }

    @Test
    void act2SeasonTriggerExcludesRomRegionZeroUpperYBoundary() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x0440);
        fixture.sprite().setCentreY((short) 0x06C0);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.AUTUMN, events.getSeasonPaletteMode(),
                "sub_55008 enters a trigger only when player Y is below the region max; Y=$06C0 must stay autumn");
        assertTrue(events.isSeasonFlagSet(), "loc_550A8 must not run at the exclusive region boundary");
        assertTrue(events.isAutumnTriggerFlagSet(),
                "Events_bg+$04 must stay set when the exclusive Y boundary prevents the region from matching");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_LINE3_ADDR);
    }

    @Test
    void act2SeasonTriggerLeavesAutumnForGreenAtRomRegionOne() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x09BF);
        fixture.sprite().setCentreY((short) 0x07E0);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.GREEN, events.getSeasonPaletteMode(),
                "sub_55008 region 1 should return to green when Events_bg+$04 is set and player X is below $09C0");
        assertFalse(events.isSeasonFlagSet(), "loc_550A8 should clear _unkF7C1");
        assertFalse(events.isAutumnTriggerFlagSet(), "loc_550A8 should clear Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ1_LINE3_ADDR);
    }

    @Test
    void act2SeasonTriggerLeavesAutumnForGoldAtRomRegionTwo() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x2940);
        fixture.sprite().setCentreY((short) 0x02C0);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.GOLD, events.getSeasonPaletteMode(),
                "sub_55008 region 2 should enter gold once autumn player X reaches $2940");
        assertTrue(events.isSeasonFlagSet(), "loc_550B8 should leave _unkF7C1 set");
        assertFalse(events.isAutumnTriggerFlagSet(), "loc_550B8 should clear Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_GOLD_ADDR);
    }

    @Test
    void act2SeasonTriggerEntersAutumnFromGreenAtRomRegionTwo() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x0800, (short) 0x0600)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x293F);
        fixture.sprite().setCentreY((short) 0x02C0);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.AUTUMN, events.getSeasonPaletteMode(),
                "sub_55008 region 2 should enter autumn when Events_bg+$04 is clear and player X is below $2940");
        assertTrue(events.isSeasonFlagSet(), "loc_55098 should set _unkF7C1");
        assertTrue(events.isAutumnTriggerFlagSet(), "loc_55098 should set Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_LINE3_ADDR);
    }

    @Test
    void act2SeasonTriggerEntersAutumnFromGreenAtRomRegionZero() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x0800, (short) 0x0600)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x0440);
        fixture.sprite().setCentreY((short) 0x067F);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.AUTUMN, events.getSeasonPaletteMode(),
                "sub_55008 region 0 should enter autumn when Events_bg+$04 is clear and player Y is below $0680");
        assertTrue(events.isSeasonFlagSet(), "loc_55098 should set _unkF7C1");
        assertTrue(events.isAutumnTriggerFlagSet(), "loc_55098 should set Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_LINE3_ADDR);
    }

    @Test
    void act2SeasonTriggerLeavesAutumnForGoldAtRomRegionThree() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x2B40);
        fixture.sprite().setCentreY((short) 0x0560);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.GOLD, events.getSeasonPaletteMode(),
                "sub_55008 region 3 should enter gold when Events_bg+$04 is set and player X reaches $2B40");
        assertTrue(events.isSeasonFlagSet(), "loc_550B8 should leave _unkF7C1 set");
        assertFalse(events.isAutumnTriggerFlagSet(), "loc_550B8 should clear Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_GOLD_ADDR);
    }

    @Test
    void act2SeasonTriggerEntersAutumnFromGreenAtRomRegionThree() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x0800, (short) 0x0600)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x2B3F);
        fixture.sprite().setCentreY((short) 0x0560);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.AUTUMN, events.getSeasonPaletteMode(),
                "sub_55008 region 3 should enter autumn when Events_bg+$04 is clear and player X is below $2B40");
        assertTrue(events.isSeasonFlagSet(), "loc_55098 should set _unkF7C1");
        assertTrue(events.isAutumnTriggerFlagSet(), "loc_55098 should set Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_LINE3_ADDR);
    }

    @Test
    void act2SeasonTriggerLeavesAutumnForGoldAtRomRegionFour() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x2900);
        fixture.sprite().setCentreY((short) 0x0800);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.GOLD, events.getSeasonPaletteMode(),
                "sub_55008 region 4 should enter gold when Events_bg+$04 is set and player Y reaches $0800");
        assertTrue(events.isSeasonFlagSet(), "loc_550B8 should leave _unkF7C1 set");
        assertFalse(events.isAutumnTriggerFlagSet(), "loc_550B8 should clear Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_GOLD_ADDR);
    }

    @Test
    void act2SeasonTriggerEntersAutumnFromGreenAtRomRegionFour() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x0800, (short) 0x0600)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        fixture.sprite().setCentreX((short) 0x2900);
        fixture.sprite().setCentreY((short) 0x07FF);

        events.update(1, 1);

        assertEquals(Sonic3kMHZEvents.SeasonPaletteMode.AUTUMN, events.getSeasonPaletteMode(),
                "sub_55008 region 4 should enter autumn when Events_bg+$04 is clear and player Y is below $0800");
        assertTrue(events.isSeasonFlagSet(), "loc_55098 should set _unkF7C1");
        assertTrue(events.isAutumnTriggerFlagSet(), "loc_55098 should set Events_bg+$04");
        assertPaletteBlockMatchesRom(Sonic3kConstants.PAL_MHZ2_LINE3_ADDR);
    }

    @Test
    void act2ScreenEventAppliesEarlyRouteCameraBounds() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x0800, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        camera.setX((short) 0x037F);
        camera.setY((short) 0x0200);
        camera.setMinX((short) 0);
        camera.setMinY((short) 0);
        camera.setMaxY((short) 0);
        fixture.sprite().setCentreX((short) 0x0800);
        fixture.sprite().setCentreY((short) 0x05BF);

        events.update(1, 1);

        assertEquals(0x0380, camera.getMinX() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should clamp Camera_min_X_pos to $0380 while player Y < $05C0");
        assertEquals(0x0620, camera.getMinY() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should set Camera_min_Y_pos to $0620 while camera X < $0380");
        assertEquals(0x09A0, camera.getMaxY() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should use Camera_max_Y_pos $09A0 before the end slope");
    }

    @Test
    void act2ScreenEventReopensMiddleRouteCameraBounds() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x1000, (short) 0x05C0)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        camera.setX((short) 0x1000);
        camera.setMinX((short) 0x0380);
        camera.setMinY((short) 0x0620);
        fixture.sprite().setCentreY((short) 0x05C0);

        events.update(1, 1);

        assertEquals(0x0098, camera.getMinX() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should lower Camera_min_X_pos to $0098 once player Y >= $05C0");
        assertEquals(0x0000, camera.getMinY() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should reopen Camera_min_Y_pos between camera X $0380 and $35FF");
    }

    @Test
    void act2ScreenEventAppliesLateRouteTopAndBottomBounds() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3AC0, (short) 0x02FF)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        camera.setX((short) 0x3600);
        camera.setMinY((short) 0);
        camera.setMaxY((short) 0x09A0);
        fixture.sprite().setCentreX((short) 0x3AC0);
        fixture.sprite().setCentreY((short) 0x02FF);

        events.update(1, 1);

        assertEquals(0x01A8, camera.getMinY() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should set Camera_min_Y_pos to $01A8 once camera X >= $3600");
        assertEquals(0x0280, camera.getMaxY() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should lower Camera_max_Y_pos to $0280 at the final upper path");
        assertEquals(0x0280, camera.getMaxYTarget() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should mirror Camera_target_max_Y_pos to $0280");
    }

    @Test
    void act2ScreenEventLocksFinalGateAtExactRomCameraThreshold() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        camera.setX((short) 0x3C90);
        camera.setY((short) 0x0280);
        camera.setMinX((short) 0);
        camera.setMinY((short) 0);

        events.update(1, 1);

        assertEquals(0x3C90, camera.getMinX() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should lock Camera_min_X_pos at exact camera X $3C90");
        assertEquals(0x0280, camera.getMinY() & 0xFFFF,
                "MHZ2_ScreenEvent routine $04 should lock Camera_min_Y_pos once camera Y >= $0280 at the gate");
    }

    @Test
    void act2BackgroundEventRoutine0StagesRomEndBossRedrawAtGate() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x36F0, (short) 0x0400)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        fixture.sprite().setCentreX((short) 0x3700);
        fixture.sprite().setCentreY((short) 0x0400);
        camera.setY((short) 0x0120);

        events.update(1, 1);

        assertEquals(0x04, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_551EE should advance Events_routine_bg to $04 when player crosses x=$3700 with y < $0500");
        assertEquals(0x0200, events.getEndBossArenaDrawPosition(),
                "loc_551EE should prime Draw_delayed_position to (Camera_Y_pos_BG_copy+$E0)&Camera_Y_pos_mask");
        assertEquals(0x000F, events.getEndBossArenaDrawRowCount(),
                "loc_551EE should prime Draw_delayed_rowcount=$000F for the bottom-up redraw");
        assertFalse(events.isEndBossCustomLayoutQueued(),
                "routine $00 should only stage the redraw; MHZ_Custom_Layout is copied later from routine $08");
    }

    @Test
    void act2BackgroundEventRoutine8QueuesCustomLayoutBeforeEndBossArena() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x0400)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setAct2BackgroundRoutineForTest(0x08);
        camera.setX((short) 0x3E00);
        camera.setFrozen(false);

        var art = S3kRuntimeArtCoordinator.current();
        int previousDirectCount = art.directQueue().physicalQueueSize();
        var previousArchives = pendingModuleSources(art);

        events.update(1, 1);

        var directEntries = art.directQueue().capture().entries().stream().skip(previousDirectCount)
                .map(entry -> entry.descriptor()).toList();
        assertEquals(List.of(
                new S3kKosDecompressionDescriptor(0x1A30E8, 1148, 0xFFFF2280, 2432),
                new S3kKosDecompressionDescriptor(0x1A1B36, 891, 0xFFFF9B28, 1016)), directEntries);
        assertEquals(List.of(0x1A1EB6),
                pendingModuleSources(art).stream().skip(previousArchives.size()).toList());

        assertTrue(events.isEndBossCustomLayoutQueued(),
                "MHZ2 BackgroundEvent loc_5528A should queue MHZ_Custom_Layout and custom chunk/block/art loads");
        assertEquals(0x10, events.getAct2BackgroundRoutine(),
                "loc_5528A should add 8 to Events_routine_bg, entering the end-boss arena setup routine");
        assertFalse(events.isEndBossPillarArtQueued(),
                "loc_55312 should not queue ArtKosM_MHZEndBossPillar until Camera_X_pos reaches $3F00");
        assertFalse(camera.getFrozen(),
                "Scroll_lock should remain clear when loc_55312 branches to loc_55486 below the arena threshold");
    }

    @Test
    void endBossEnqueuesNativeBodyArchiveOnceAfterCameraAdmission() {
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x02C0).startPositionIsCentre().build();
        var camera = GameServices.camera();
        camera.setY((short) 0x0280);
        var manager = GameServices.level().getObjectManager();
        var boss = manager.createDynamicObject(() -> new MhzEndBossInstance(new ObjectSpawn(
                0x3CD0, 0x0324, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0)));
        var art = S3kRuntimeArtCoordinator.current();
        var previousArchives = pendingModuleSources(art);
        camera.setX((short) 0x3A9F);
        boss.update(0, null);
        assertEquals(previousArchives, pendingModuleSources(art));

        camera.setX((short) 0x3AA0);
        boss.update(1, null);
        var submitted = GameServices.hardwareTiming().pendingHandles().stream()
                .filter(handle -> handle.kind() == HardwareWorkKind.KOS_MODULE_QUEUE)
                .skip(previousArchives.size())
                .map(art.moduleQueue()::descriptor)
                .toList();
        assertEquals(1, submitted.size());
        assertEquals(0x16A104, submitted.getFirst().sourceAddress());
        assertEquals(0x7D80, submitted.getFirst().destinationAddress());
        assertEquals(2, submitted.getFirst().moduleCount());

        boss.update(2, null);
        assertEquals(List.of(0x16A104),
                pendingModuleSources(art).stream().skip(previousArchives.size()).toList());
    }

    private static List<Integer> pendingModuleSources(S3kRuntimeArtCoordinator art) {
        return GameServices.hardwareTiming().pendingHandles().stream()
                .filter(handle -> handle.kind() == HardwareWorkKind.KOS_MODULE_QUEUE)
                .map(handle -> art.moduleQueue().descriptor(handle).sourceAddress())
                .toList();
    }

    @Test
    void act2BackgroundEventRoutine8AppliesRomCustomLayoutThroughMutationPipeline() throws IOException {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x0400)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x08);
        GameServices.camera().setX((short) 0x3E00);

        LevelManager manager = GameServices.level();
        Level level = manager.getCurrentLevel();
        int[] changedCell = firstCustomLayoutDifference(level.getMap());
        assertTrue(changedCell[3] != changedCell[4],
                "test fixture must choose a cell where MHZ2 normal layout differs from MHZ_Custom_Layout");
        int probeX = 0x37C5;
        int probeY = 0x06C6;
        int stockDescriptor = manager.getChunkDescAt((byte) 0, probeX, probeY).get();
        int emptyDescriptor = level.getBlock(0).getChunkDesc(4, 4).get();
        assertTrue(stockDescriptor != emptyDescriptor,
                "the stock foreground floor still occupies the omitted custom row");
        var layoutRewind = new S3kCollisionLayoutRewindAdapter();
        var stockLayout = layoutRewind.capture();

        events.update(1, 1);
        manager.flushQueuedLayoutMutations();

        assertEquals(changedCell[4], level.getMap().getValue(changedCell[0], changedCell[1], changedCell[2]) & 0xFF,
                "MHZ2 loc_5528A copies MHZ_Custom_Layout into Level_layout_header before the end-boss arena setup");
        assertEquals(emptyDescriptor, manager.getChunkDescAt((byte) 0, probeX, probeY).get(),
                "the omitted foreground row must resolve through the replacement layout's zero pointer");

        var arenaLayout = layoutRewind.capture();
        layoutRewind.restore(stockLayout);
        assertEquals(stockDescriptor, manager.getChunkDescAt((byte) 0, probeX, probeY).get());
        layoutRewind.restore(arenaLayout);
        assertEquals(emptyDescriptor, manager.getChunkDescAt((byte) 0, probeX, probeY).get());
    }

    @Test
    void unregisteredPollenRetirementWrapsPastTheSpawnGate() {
        var state = new MhzZoneRuntimeState(1, PlayerCharacter.SONIC_AND_TAILS);

        state.releasePollenParticle();

        assertEquals(0xFF, state.pollenParticleCount());
        assertFalse(state.tryReservePollenParticle());
    }

    @Test
    void act2BackgroundEventRoutine8AppliesRomCustomChunkBlockAndArtLoads() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x0400)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x08);
        GameServices.camera().setX((short) 0x3E00);

        Level level = GameServices.level().getCurrentLevel();
        ResourceLoader loader = new ResourceLoader(GameServices.rom().getRom());
        byte[] customBlocks16x16 = loader.loadSingle(
                LoadOp.kosinskiBase(Sonic3kConstants.MHZ_CUSTOM_BLOCKS_16X16_KOS_ADDR));
        byte[] customChunks128x128 = loader.loadSingle(
                LoadOp.kosinskiBase(Sonic3kConstants.MHZ_CUSTOM_CHUNKS_128X128_KOS_ADDR));
        byte[] customArt = loader.loadSingle(
                LoadOp.kosinskiMBase(Sonic3kConstants.MHZ_CUSTOM_ART_KOSM_ADDR));

        int chunkIndex = Sonic3kConstants.MHZ_CUSTOM_BLOCK_TABLE_DEST_OFFSET
                / com.openggf.level.Chunk.CHUNK_SIZE_IN_ROM;
        int blockIndex = Sonic3kConstants.MHZ_CUSTOM_CHUNK_TABLE_DEST_OFFSET
                / com.openggf.level.LevelConstants.BLOCK_SIZE_IN_ROM;
        Pattern expectedPattern = segaPattern(customArt, 0);

        assertFalse(chunkMatchesRawWords(level, chunkIndex, customBlocks16x16),
                "test fixture should start before the MHZ_16x16_Custom_Kos patch is applied");
        assertFalse(blockMatchesRawWords(level, blockIndex, customChunks128x128),
                "test fixture should start before the MHZ_128x128_Custom_Kos patch is applied");
        assertFalse(patternPixelsMatch(level.getPattern(Sonic3kConstants.MHZ_CUSTOM_ART_TILE), expectedPattern),
                "test fixture should start before ArtKosM_MHZ_Custom is loaded at tile $222");

        events.update(1, 1);
        GameServices.level().flushQueuedLayoutMutations();

        assertFalse(chunkMatchesRawWords(level, chunkIndex, customBlocks16x16),
                "Block_table stays unchanged until its direct FIFO job completes");
        assertFalse(blockMatchesRawWords(level, blockIndex, customChunks128x128),
                "Chunk_table stays unchanged until its direct FIFO job completes");
        assertFalse(patternPixelsMatch(level.getPattern(Sonic3kConstants.MHZ_CUSTOM_ART_TILE), expectedPattern),
                "The pattern stays unchanged until its module DMA completes");

        fixture.stepIdleFrames(24);

        assertChunkMatchesRawWords(level, chunkIndex, customBlocks16x16,
                "loc_5528A should queue MHZ_16x16_Custom_Kos to Block_table+$B28");
        assertBlockMatchesRawWords(level, blockIndex, customChunks128x128,
                "loc_5528A should queue MHZ_128x128_Custom_Kos to Chunk_table+$2280");
        assertPatternPixelsMatch(level.getPattern(Sonic3kConstants.MHZ_CUSTOM_ART_TILE), expectedPattern,
                "loc_5528A should queue ArtKosM_MHZ_Custom to VRAM tile $222");
    }

    @Test
    void act2BackgroundEventRoutine8WaitsForAirborneMidHeightPlayerBeforeCustomLayout() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x0450)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x08);
        fixture.sprite().setCentreY((short) 0x0450);
        fixture.sprite().setAir(true);
        GameServices.camera().setX((short) 0x3F00);

        events.update(1, 1);

        assertFalse(events.isEndBossCustomLayoutQueued(),
                "MHZ2 loc_5527A should wait at routine $08 while Player_1 is airborne between y=$421 and y=$4FF");
        assertEquals(0x08, events.getAct2BackgroundRoutine(),
                "loc_552E0 should leave Events_routine_bg at $08 instead of copying MHZ_Custom_Layout");
        assertFalse(events.isEndBossArenaBackgroundActive(),
                "loc_552E0 should not fall through to loc_55312/end-boss arena setup on the wait path");
    }

    @Test
    void act2BackgroundEventRoutine8HighPlayerYStartsRomRedrawInsteadOfCustomLayout() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x08);
        fixture.sprite().setCentreY((short) 0x0500);
        GameServices.camera().setX((short) 0x3F00);

        events.update(1, 1);

        assertFalse(events.isEndBossCustomLayoutQueued(),
                "MHZ2 loc_55250 should not copy MHZ_Custom_Layout when Player_1+y_pos >= $0500");
        assertEquals(0x0C, events.getAct2BackgroundRoutine(),
                "loc_55250 should advance Events_routine_bg to $0C for the bottom-up redraw path");
        assertEquals(0x000F, events.getEndBossArenaDrawRowCount(),
                "loc_55250 should prime Draw_delayed_rowcount=$0F for the redraw path");
        assertFalse(events.isEndBossArenaBackgroundActive(),
                "loc_55250 should not fall through to loc_55312/end-boss arena setup in the same frame");
    }

    @Test
    void act2BackgroundEventRoutine8FallthroughRunsShakeSetupInTheSameDispatch() {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x0400)
                .startPositionIsCentre().build();
        var events = getMhzEvents();
        fixture.sprite().setCentreY((short) 0x400);
        fixture.sprite().setAir(false);
        GameServices.camera().setX((short) 0x3E00);
        events.setAct2BackgroundRoutineForTest(8);
        events.requestScreenShake(-1);
        events.setScreenShakeOffsetForTest(2);
        events.update(1, 3);
        assertEquals(0x10, events.getAct2BackgroundRoutine(), "loc_5528A falls into loc_55312 below $3F00");
        assertEquals(2, events.getScreenShakeLastOffset(), "loc_554B4 saves the preceding offset");
        assertEquals(3, events.getScreenShakeOffset(), "same dispatch samples Level_frame_counter=3");
    }

    @Test
    void realActHandoffCarriesLoopHistoryAndRebuildsTheScrollOutput() {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x43C0, (short) 0x07AC)
                .startPositionIsCentre().build();
        fixture.stepIdleFrames(1);
        var level = GameServices.level();
        var outgoing = getMhzEvents();
        int logical = outgoing.loopAdjustedCameraX();
        // Reverse $200 image change: Adjust_BGDuringLoop retains Events_fg_1.
        // Declare a component camera displacement, never import trace state.
        fixture.camera().setX((short) (fixture.camera().getX() + 0x200));
        outgoing.update(0, level.getFrameCounter());
        assertEquals(logical, outgoing.loopAdjustedCameraX());
        int background = outgoing.publishedBgCameraX();
        ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).signalActTransition();
        var request = captureSynchronousAct2Reload(outgoing, level, level.getFrameCounter() + 1);
        assertNotNull(request);
        assertNotNull(request.resourceHandoffId(), "production request carries MhzActTransitionHandoff");
        assertEquals(1, level.getCurrentAct());
        var runtime = assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeState());
        assertEquals(0, runtime.mushroomCapPositionCounter(),
                "Clear_Switches clears the cap counter before the old loop's Animate_Tiles tail");
        var incoming = getMhzEvents();
        assertNotSame(outgoing, incoming);
        assertEquals(logical, incoming.loopAdjustedCameraX());
        assertEquals(background, incoming.publishedBgCameraX());
        var handler = GameServices.parallax().getHandler(Sonic3kZoneIds.ZONE_MHZ);
        int[] output = new int[224];
        handler.update(output, fixture.camera().getX(), fixture.camera().getY(), level.getFrameCounter(), 1);
        assertEquals(com.openggf.level.scroll.M68KMath.packScrollWords(
                negWord(fixture.camera().getX()), negWord(background)), output[0]);
        byte[] saved = incoming.captureMhzState();
        level.recomputeParallaxOnlyForCurrentFrame();
        level.recomputeParallaxOnlyForCurrentFrame();
        assertArrayEquals(saved, incoming.captureMhzState(), "rebuild cannot consume the carried history");
        level.getAnimatedPatternManager().update();
        assertEquals(2, runtime.mushroomCapPositionCounter(),
                "the first ordinary AnimateTiles_MHZ pass advances from zero");
    }

    private SeamlessLevelTransitionRequest captureSynchronousAct2Reload(
            Sonic3kMHZEvents outgoing, LevelManager level, int frameCounter) {
        var observedLevel = mock(LevelManager.class, delegatesTo(level));
        var observedEvents = spy(outgoing);
        doReturn(observedLevel).when(observedEvents).levelManager();
        observedEvents.update(0, frameCounter);
        var requestCaptor = ArgumentCaptor.forClass(SeamlessLevelTransitionRequest.class);
        verify(observedLevel).applySynchronousScreenEventTransition(requestCaptor.capture());
        return requestCaptor.getValue();
    }

    @Test
    void actHandoffCarriesSettledRingMonitorInItsSlotAndRewindsItsPosition() {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x43C0, (short) 0x07AC)
                .startPositionIsCentre().build();
        fixture.stepIdleFrames(1);
        var level = GameServices.level();
        // The signpost has already revealed this monitor and it has landed.
        // Start the component test with a solid, nonpersistent ring monitor.
        var monitor = new Sonic3kMonitorObjectInstance(
                new ObjectSpawn(0x43A8, 0x07B0, Sonic3kObjectIds.MONITOR, 3, 0, false, 0));
        var outgoingManager = level.getObjectManager();
        int slot = outgoingManager.firstFreeDynamicSlot();
        assertTrue(slot >= 4 && slot < 94);
        outgoingManager.addDynamicObjectAtSlot(monitor, slot);
        int previousY = monitor.getY();

        ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).signalActTransition();
        captureSynchronousAct2Reload(getMhzEvents(), level, level.getFrameCounter() + 1);

        assertEquals(1, level.getCurrentAct());
        var manager = level.getObjectManager();
        assertTrue(manager.getActiveObjects().contains(monitor));
        assertEquals(slot, monitor.getSlotIndex());
        assertEquals(0x01A8, monitor.getX());
        assertEquals(previousY, monitor.getY());

        var registry = fixture.gameplayMode().getRewindRegistry();
        var boundary = registry.capture();
        monitor.offsetNativePositionWordsPreserveSubpixel(0x20, -0x10);
        registry.restore(boundary);
        var restored = manager.activeObjectsOfType(Sonic3kMonitorObjectInstance.class).stream()
                .filter(object -> object.getSlotIndex() == slot).findFirst().orElseThrow();
        assertEquals(0x01A8, restored.getX());
        assertEquals(previousY, restored.getY());
    }

    @Test
    void actHandoffCarriesAndShiftsLiveTransientObjectsWithoutThrowing() {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .startPosition((short) 0x43C0, (short) 0x07AC)
                .startPositionIsCentre().build();
        fixture.stepIdleFrames(1);
        var level = GameServices.level();
        var outgoingManager = level.getObjectManager();
        var services = outgoingManager.getObjectServices();

        var explosion = outgoingManager.createDynamicObject(() -> new ExplosionObjectInstance(
                0x27, 0x4360, 0x07A0, services.renderManager()));
        var points = outgoingManager.createDynamicObject(() -> new Sonic3kPointsObjectInstance(
                new ObjectSpawn(0x4370, 0x0790, 0x29, 0, 0, false, 0), services, 100));
        var animal = outgoingManager.createDynamicObject(() -> AnimalObjectInstance.deferredArtVariant(
                new ObjectSpawn(0x4380, 0x0798, 0x28, 0, 0, false, 0), services, null));
        var lostRing = outgoingManager.createDynamicObject(() -> LostRingObjectInstance.spawn(
                0x4390, 0x0794, 0x140, -0x220, 0, 0xFF, null));
        var songFade = outgoingManager.createDynamicObject(() -> SongFadeTransitionInstance.toLevelMusic(0x07));
        assertNotNull(explosion);
        assertNotNull(points);
        assertNotNull(animal);
        assertNotNull(lostRing);
        assertNotNull(songFade);

        // Step one frame so deferred-init objects (e.g. Obj_Animal) set render_flags bit 2
        // and moving objects accumulate non-zero subpixels before the handoff.
        fixture.stepIdleFrames(1);
        assertFalse(explosion.isDestroyed());
        assertFalse(points.isDestroyed());
        assertFalse(animal.isDestroyed());
        assertFalse(lostRing.isDestroyed());
        assertFalse(songFade.isDestroyed());

        int explosionSlot = explosion.getSlotIndex();
        int pointsSlot = points.getSlotIndex();
        int animalSlot = animal.getSlotIndex();
        int lostRingSlot = lostRing.getSlotIndex();
        int songFadeSlot = songFade.getSlotIndex();
        assertTrue(explosionSlot >= 4 && explosionSlot < 94);
        assertTrue(pointsSlot >= 4 && pointsSlot < 94);
        assertTrue(animalSlot >= 4 && animalSlot < 94);
        assertTrue(lostRingSlot >= 4 && lostRingSlot < 94);
        assertTrue(songFadeSlot >= 4 && songFadeSlot < 94);

        int preExplosionX = explosion.getX();
        int preExplosionY = explosion.getY();
        int prePointsX = points.getX();
        int prePointsY = points.getY();
        int preAnimalX = animal.getX();
        int preAnimalY = animal.getY();
        int preLostRingX = lostRing.getX();
        int preLostRingY = lostRing.getY();
        int preLostRingXSubLow = lostRing.getXSubpixelForTest() & 0xFF;
        int preLostRingYSubLow = lostRing.getYSubpixelForTest() & 0xFF;

        ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).signalActTransition();
        captureSynchronousAct2Reload(getMhzEvents(), level, level.getFrameCounter() + 1);

        assertEquals(1, level.getCurrentAct());
        var manager = level.getObjectManager();
        assertTrue(manager.getActiveObjects().contains(explosion));
        assertTrue(manager.getActiveObjects().contains(points));
        assertTrue(manager.getActiveObjects().contains(animal));
        assertTrue(manager.getActiveObjects().contains(lostRing));
        assertTrue(manager.getActiveObjects().contains(songFade));

        assertEquals(explosionSlot, explosion.getSlotIndex());
        assertEquals((preExplosionX - 0x4200) & 0xFFFF, explosion.getX());
        assertEquals(preExplosionY, explosion.getY());

        assertEquals(pointsSlot, points.getSlotIndex());
        assertEquals((prePointsX - 0x4200) & 0xFFFF, points.getX());
        assertEquals(prePointsY, points.getY());

        assertEquals(animalSlot, animal.getSlotIndex());
        assertEquals((preAnimalX - 0x4200) & 0xFFFF, animal.getX());
        assertEquals(preAnimalY, animal.getY());

        assertEquals(lostRingSlot, lostRing.getSlotIndex());
        assertEquals((preLostRingX - 0x4200) & 0xFFFF, lostRing.getX());
        assertEquals(preLostRingY, lostRing.getY());
        assertEquals(preLostRingXSubLow, lostRing.getXSubpixelForTest() & 0xFF);
        assertEquals(preLostRingYSubLow, lostRing.getYSubpixelForTest() & 0xFF);

        assertEquals(songFadeSlot, songFade.getSlotIndex());
    }

    @Test
    void act2BackgroundEventRoutine8ReturnsWithoutShakeSetupWhileWaitingBelowArenaThreshold() {
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3700, (short) 0x0450)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x08);
        fixture.sprite().setCentreY((short) 0x0450);
        fixture.sprite().setAir(true);
        events.setScreenShakeFlagForTest(-1);
        events.setScreenShakeOffsetForTest(2);
        GameServices.camera().setX((short) 0x3E00);

        events.update(1, 3);

        assertEquals(8, events.getAct2BackgroundRoutine(), "native airborne wait branch remains selected");
        assertEquals(0, events.getScreenShakeLastOffset(),
                "loc_552E0 returns through loc_552E4/PlainDeformation, bypassing loc_554B4");
        assertEquals(2, events.getScreenShakeOffset(), "no setup on the early redraw/wait branch");
    }

    @Test
    void act2BackgroundEventArmsEndBossArenaAtRomCameraThreshold() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);
        camera.setFrozen(false);

        events.update(1, 1);

        assertTrue(events.isEndBossArenaBackgroundActive(),
                "MHZ2 BackgroundEvent loc_55312 should set Events_bg+$00 when Camera_X_pos reaches $3F00");
        assertTrue(camera.getFrozen(),
                "MHZ2 BackgroundEvent loc_55312 should set Scroll_lock for the end-boss arena");
        assertEquals(0x0C, events.getSpecialEventsRoutine(),
                "MHZ2 BackgroundEvent loc_55312 should publish Special_events_routine=$0C");
        assertEquals(0x01A0, events.getEndBossArenaDrawPosition(),
                "MHZ2 BackgroundEvent loc_55312 should set Draw_delayed_position=$01A0");
        assertEquals(0x0002, events.getEndBossArenaDrawRowCount(),
                "MHZ2 BackgroundEvent loc_55312 should set Draw_delayed_rowcount=2");
        assertEquals(0x14, events.getEventRoutine(),
                "MHZ2 BackgroundEvent loc_55312 should advance Events_routine_fg by four");
        assertEquals(0x10, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_55312 should stay on routine $10 until the delayed column draw completes");
        assertEquals(0x01, events.getEndBossArenaScrollDataByte(),
                "MHZ2 BackgroundEvent loc_55312 should copy the first byte from word_558E8 into Events_bg+$07");
        assertTrue(events.isEndBossPillarArtQueued(),
                "MHZ2 BackgroundEvent loc_55312 should queue ArtKosM_MHZEndBossPillar for the arena");
    }

    @Test
    void act2EndBossSpecialEventWrapsRepeatingArenaAtRomThreshold() {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        Object oldMainCharacter = config.getConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE);
        Object oldSidekickCharacter = config.getConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
        try {
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");

            HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                    .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                    .startPosition((short) 0x4300, (short) 0x0280)
                    .startPositionIsCentre()
                    .build();

            Sonic3kMHZEvents events = getMhzEvents();
            Camera camera = fixture.camera();
            events.setEventRoutine(0x10);
            events.setAct2BackgroundRoutineForTest(0x10);
            camera.setX((short) 0x3F00);
            camera.setMinX((short) 0x3F00);
            camera.setMaxX((short) 0x3F00);
            events.update(1, 1);

            camera.setX((short) 0x427C);
            camera.setMinX((short) 0x427C);
            camera.setMaxX((short) 0x427C);

            var sidekicks = GameServices.sprites().getSidekicks();
            assertFalse(sidekicks.isEmpty(), "Test must exercise the ROM Player_2+x_pos branch in loc_5564A");
            var sidekick = sidekicks.getFirst();
            sidekick.setCentreX((short) 0x4300);
            sidekick.setCentreY((short) 0x0280);

            events.updateSpecialEvents(1);

            assertEquals(0x4080, camera.getX() & 0xFFFF,
                    "MHZ2 loc_5560C should subtract $0200 from Camera_X_pos once Camera_X_pos+4 reaches $4280");
            assertEquals(0x4080, camera.getMinX() & 0xFFFF,
                    "MHZ2 loc_5560C should keep Camera_min_X_pos locked to the repeated arena camera X");
            assertEquals(0x4080, camera.getMaxX() & 0xFFFF,
                    "MHZ2 loc_5560C should mirror Camera_max_X_pos to the wrapped camera X before boss defeat");
            assertEquals(0x4100, fixture.sprite().getCentreX() & 0xFFFF,
                    "MHZ2 loc_5560C should subtract $0200 from Player_1+x_pos during the arena repeat");
            assertEquals(0x4100, sidekick.getCentreX() & 0xFFFF,
                    "MHZ2 loc_5564A should also subtract $0200 from Player_2+x_pos during the arena repeat");
            assertEquals(0x02, events.getEndBossArenaScrollDataByte(),
                    "MHZ2 loc_5564A should increment Events_bg+$08 and reload Events_bg+$07 from word_558E8 on each wrap");
        } finally {
            config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, oldMainCharacter);
            config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, oldSidekickCharacter);
        }
    }

    @Test
    void act2FatalHitWrapAcknowledgesSharedSignalThenGroundedWalkoffEndsRepeat() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280).startPositionIsCentre().build();
        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);
        events.update(1, 1);
        events.setShipControllerSignalFlag(true); // loc_7683E, fatal hit
        camera.setX((short) 0x427C);
        events.updateSpecialEvents(1);
        assertEquals(0x4080, camera.getX() & 0xFFFF);
        assertFalse(events.isShipControllerSignalFlagSet(), "loc_55686 acknowledges the fatal hit");
        assertFalse(events.isEndBossArenaRestoreRequested());
        events.signalEndBossWalkoffPrep(); // loc_768D2, after landing
        camera.setX((short) 0x427C);
        events.updateSpecialEvents(1);
        assertEquals(0x4280, camera.getX() & 0xFFFF, "walkoff stops the next wrap");
        assertEquals(0xFF55, events.getEndBossWalkoffPrepEventFlag(), "ST writes the high byte of Events_fg_5");
        assertTrue(events.isEndBossArenaRestoreRequested(), "negative event word releases background redraw");
        camera.setX((short) 0x441C);
        events.updateSpecialEvents(1);
        assertEquals(0x4420, camera.getX() & 0xFFFF);
        assertEquals(0x45A0, camera.getMaxX() & 0xFFFF);
    }

    @Test
    void act2EndBossRepeatOffsetRewindsWithLevelEventSnapshot() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kLevelEventManager manager =
                (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        events.setEventRoutine(0x14);
        events.setSpecialEventsRoutine(0x0C);
        camera.setX((short) 0x427C);
        camera.setMinX((short) 0x427C);
        camera.setMaxX((short) 0x427C);

        events.updateSpecialEvents(1);
        assertEquals(0x0200, events.getLevelRepeatOffset(),
                "MHZ2 loc_5560C should publish Level_repeat_offset for same-frame boss object processing");

        LevelEventSnapshot snapshot = manager.capture();
        events.updateSpecialEvents(1);
        assertEquals(0, events.getLevelRepeatOffset(),
                "MHZ clears Level_repeat_offset at the start of each event update");

        manager.restore(snapshot);
        assertEquals(0x0200, events.getLevelRepeatOffset(),
                "MHZ Level_repeat_offset must rewind so the boss sees the same same-frame arena-wrap delta");
    }

    @Test
    void act2EndBossSpecialEventClearsWaitAnimationDuringArenaClamp() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        events.setEventRoutine(0x14);
        events.setSpecialEventsRoutine(0x0C);
        camera.setX((short) 0x427C);
        fixture.sprite().setAnimationId(5);

        events.updateSpecialEvents(1);

        assertEquals(0, fixture.sprite().getAnimationId(),
                "MHZ2 sub_556B8 should clear anim=$05 before applying the arena player clamp");
    }

    @Test
    void act2EndBossSpecialEventOpensEscapeAfterBossRestoreSignal() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4400, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setEventRoutine(0x14);
        events.setSpecialEventsRoutine(0x0C);
        events.setEndBossArenaRestoreRequested(true);
        camera.setX((short) 0x441C);
        camera.setMinX((short) 0x441C);
        camera.setMaxX((short) 0x441C);
        camera.setFrozen(false);

        events.updateSpecialEvents(1);

        assertEquals(0x4420, camera.getX() & 0xFFFF,
                "MHZ2 loc_5560C should clamp Camera_X_pos to $4420 once the restored arena reaches the escape edge");
        assertEquals(0x4420, camera.getMinX() & 0xFFFF,
                "MHZ2 loc_5560C should keep Camera_min_X_pos at the escape edge");
        assertEquals(0x45A0, camera.getMaxX() & 0xFFFF,
                "MHZ2 loc_5560C should open Camera_max_X_pos to $45A0 after the boss restore signal");
        assertTrue(camera.getFrozen(),
                "MHZ2 loc_5560C should set Scroll_lock when opening the escape");
        assertEquals(0, events.getSpecialEventsRoutine(),
                "MHZ2 loc_5560C should clear Special_events_routine after opening the escape");
    }

    @Test
    void act2BackgroundEventAdvancesToEndBossArenaObjectDrawAfterDelayedColumns() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);

        events.update(1, 1);
        events.update(1, 2);
        events.update(1, 3);
        events.update(1, 4);

        assertEquals(0x14, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_55380 should advance Events_routine_bg to $14 after the delayed bottom-up draw");
        assertEquals(0x0080, events.getEndBossArenaDrawPosition(),
                "MHZ2 BackgroundEvent loc_55380 should prime Draw_delayed_position=$0080 for the top-down arena draw");
        assertEquals(0x0002, events.getEndBossArenaDrawRowCount(),
                "MHZ2 BackgroundEvent loc_55380 should prime Draw_delayed_rowcount=2 for the top-down arena draw");
        assertTrue(events.isEndBossArenaForegroundRefreshActive(),
                "MHZ2 BackgroundEvent loc_55380 should set Events_bg+$01 when switching to routine $14");
    }

    @Test
    void act2BackgroundEventAllocatesEndBossArenaHelpersAfterTopDownDraw() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);

        events.update(1, 1);
        events.update(1, 2);
        events.update(1, 3);
        events.update(1, 4);
        events.update(1, 5);
        events.update(1, 6);
        events.update(1, 7);

        assertEquals(0x18, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_553B6 should advance Events_routine_bg to $18 after top-down draw completion");
        assertTrue(events.isEndBossArenaHScrollCleared(),
                "MHZ2 BackgroundEvent loc_553B6 should clear HScroll_table+$008 before helper allocation");
        assertEquals(1, events.getEndBossArenaPillarControllerCount(),
                "MHZ2 BackgroundEvent loc_553B6 should allocate one loc_556F8 pillar controller");
        assertEquals(1, events.getEndBossArenaTallSupportCount(),
                "MHZ2 BackgroundEvent loc_553B6 should allocate one loc_55732 tall arena support");
        assertEquals(6, events.getEndBossArenaSpikeHelperCount(),
                "MHZ2 BackgroundEvent loc_553B6 should allocate six loc_5577C spike helpers");
        assertArrayEquals(new int[] {2, 2, 1, 1, 0, 0}, events.getEndBossArenaSpikeTiersForTest(),
                "MHZ2 BackgroundEvent loc_553F0 should assign spike helper tiers from d1=2 down to 0");
        assertArrayEquals(new boolean[] {false, true, false, true, false, true},
                events.getEndBossArenaSpikeAlternateSidesForTest(),
                "MHZ2 BackgroundEvent loc_553F0 should set Events_bg side flag on every second spike helper");
    }

    @Test
    void act2BackgroundEventAllocatesRuntimeEndBossArenaHelperObjects() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);

        for (int frame = 1; frame <= 7; frame++) {
            events.update(1, frame);
        }

        List<MhzEndBossArenaHelperInstance> helpers = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzEndBossArenaHelperInstance.class::isInstance)
                .map(MhzEndBossArenaHelperInstance.class::cast)
                .toList();

        assertEquals(8, helpers.size(),
                "MHZ2 loc_553B6 should allocate one pillar, one support, and six loc_5577C spike helper objects");
        assertEquals(1, helpers.stream()
                        .filter(helper -> helper.getRole() == MhzEndBossArenaHelperInstance.Role.PILLAR)
                        .count(),
                "loc_556F8 should occupy one dynamic object slot");
        assertEquals(1, helpers.stream()
                        .filter(helper -> helper.getRole() == MhzEndBossArenaHelperInstance.Role.TALL_SUPPORT)
                        .count(),
                "loc_55732 should occupy one dynamic object slot");
        assertEquals(6, helpers.stream()
                        .filter(helper -> helper.getRole() == MhzEndBossArenaHelperInstance.Role.SPIKE)
                        .count(),
                "loc_553F0 should allocate six loc_5577C spike helper slots");
        assertTrue(helpers.stream().anyMatch(helper ->
                        helper.getRole() == MhzEndBossArenaHelperInstance.Role.PILLAR
                                && helper.getX() == 0x4238
                                && helper.getY() == 0x02F0
                                && helper.getPriorityBucket() == 1),
                "loc_556F8 should spawn the pillar at x_pos=$4238,y_pos=$02F0,priority=$80");
        assertTrue(helpers.stream().anyMatch(helper ->
                        helper.getRole() == MhzEndBossArenaHelperInstance.Role.TALL_SUPPORT
                                && helper.getY() == 0x0300
                                && helper.getMappingFrame() == 1
                                && helper.getPriorityBucket() == 7),
                "loc_55732 should spawn the tall support with mapping_frame=1,priority=$380");
    }

    @Test
    void act2EndBossArenaSetupLoadsRomPillarArtAtVramTile580() throws IOException {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);

        Level level = GameServices.level().getCurrentLevel();
        ResourceLoader loader = new ResourceLoader(GameServices.rom().getRom());
        byte[] pillarArt = loader.loadSingle(
                LoadOp.kosinskiMBase(Sonic3kConstants.ART_KOSM_MHZ_END_BOSS_PILLAR_ADDR));
        Pattern expectedPattern = segaPattern(pillarArt, 0);

        assertFalse(patternPixelsMatch(level.getPattern(Sonic3kConstants.ART_TILE_MHZ_END_BOSS_PILLAR),
                        expectedPattern),
                "fixture should start before ArtKosM_MHZEndBossPillar is loaded at tile $580");

        events.update(1, 1);
        GameServices.level().flushQueuedLayoutMutations();

        assertFalse(patternPixelsMatch(level.getPattern(Sonic3kConstants.ART_TILE_MHZ_END_BOSS_PILLAR),
                        expectedPattern),
                "the arena setup must wait for the native KosM upload to write the pattern");
        fixture.stepIdleFrames(12);
        assertPatternPixelsMatch(level.getPattern(Sonic3kConstants.ART_TILE_MHZ_END_BOSS_PILLAR), expectedPattern,
                "loc_5535A should queue ArtKosM_MHZEndBossPillar to ArtTile_MHZEndBossPillar ($580)");
    }

    @ParameterizedTest
    @CsvSource({"sonic,tails", "sonic,''", "tails,''", "knuckles,''"})
    void act2EndBossArenaQueuesPillarThenSpikesAtNativeThresholds(String main, String sidekick) {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, main);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, sidekick);
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280).startPositionIsCentre().build();
        assertEquals(main, fixture.sprite().getCode());
        assertEquals(sidekick.isEmpty() ? 0 : 1, GameServices.sprites().getSidekicks().size());
        Sonic3kMHZEvents events = getMhzEvents();
        var camera = GameServices.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        var art = S3kRuntimeArtCoordinator.current();
        var services = GameServices.level().getObjectManager().getObjectServices();
        int previousLogical = pendingModuleSources(art).size();
        int previousPhysical = services.kosinskiModuleQueue().queuedArchiveCount();
        var boss = GameServices.level().getObjectManager().createDynamicObject(
                () -> new MhzEndBossInstance(new ObjectSpawn(
                        0x4200, 0x0300, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0)));
        boss.getState().routine = 0x0A;
        boss.setCustomFlag(0x2E, 0);

        camera.setX((short) NativeViewportFraming.visibleLeft(0x3EFF, camera.getWidth()));
        events.update(1, 0);
        boss.update(0, null);
        assertEquals(previousLogical, pendingModuleSources(art).size());

        camera.setX((short) NativeViewportFraming.visibleLeft(0x3F00, camera.getWidth()));
        events.update(1, 1);
        assertEquals(List.of(0x159CFE), pendingModuleSources(art).stream().skip(previousLogical).toList());
        assertEquals(previousPhysical + 1, services.kosinskiModuleQueue().queuedArchiveCount());

        camera.setX((short) NativeViewportFraming.visibleLeft(0x400F, camera.getWidth()));
        boss.update(2, null);
        assertEquals(previousPhysical + 1, services.kosinskiModuleQueue().queuedArchiveCount());
        camera.setX((short) NativeViewportFraming.visibleLeft(0x4010, camera.getWidth()));
        boss.update(3, null);
        boss.update(4, null);
        events.update(1, 4);

        var submissions = GameServices.hardwareTiming().pendingHandles().stream()
                .filter(handle -> handle.kind() == HardwareWorkKind.KOS_MODULE_QUEUE)
                .skip(previousLogical).map(art.moduleQueue()::descriptor).toList();
        assertEquals(List.of(0x159CFE, 0x16942E),
                submissions.stream().map(descriptor -> descriptor.sourceAddress()).toList());
        assertEquals(List.of(0xB000, 0x75E0),
                submissions.stream().map(descriptor -> descriptor.destinationAddress()).toList());
        assertEquals(previousPhysical + 2, services.kosinskiModuleQueue().queuedArchiveCount());
    }

    @Test
    void act2EndBossArenaSpikeHelpersUseRomScrollDataYTable() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);
        events.update(1, 1);
        events.update(1, 2);
        events.update(1, 3);
        events.update(1, 4);
        events.update(1, 5);
        events.update(1, 6);
        events.update(1, 7);

        camera.setX((short) 0x427C);
        events.updateSpecialEvents(1);
        events.update(1, 8);

        assertArrayEquals(new boolean[] {true, false, true, false, true, false},
                events.getEndBossArenaSpikeActiveForTest(),
                "loc_557DA should draw only non-alternate spike helpers while Events_bg+$06 is not 4");
        assertArrayEquals(new int[] {0x02FA, -1, 0x02F8, -1, 0x02F6, -1},
                events.getEndBossArenaSpikeYForTest(),
                "loc_557EC should index word_558C2 as Events_bg+$06*4 + spike tier");
    }

    @Test
    void act2EndBossArenaWrapTransfersShipSignalToSpikeDeletionFlag() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);
        events.update(1, 1);
        events.update(1, 2);
        events.update(1, 3);
        events.update(1, 4);
        events.update(1, 5);
        events.update(1, 6);
        events.update(1, 7);
        events.applyShipControllerFrame(0x03E60000, 0);
        assertTrue(events.isShipControllerSignalFlagSet(),
                "loc_5583E should publish _unkFAA9 when the ship controller reaches its scroll-lock threshold");

        camera.setX((short) 0x427C);
        events.updateSpecialEvents(1);
        events.update(1, 8);

        assertFalse(events.isShipControllerSignalFlagSet(),
                "MHZ2 loc_55686 should clear _unkFAA9 after transferring it into Events_bg+$0A");
        assertArrayEquals(new boolean[] {false, false, false, false, false, false},
                events.getEndBossArenaSpikeActiveForTest(),
                "loc_557C8 should delete all arena spike helpers once Events_bg+$0A is nonzero");
    }

    @Test
    void act2EndBossArenaWrapOffsetsActiveLevelObjectsLikeRomSub54cf4() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x4300, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);
        events.update(1, 1);
        events.update(1, 2);
        events.update(1, 3);
        events.update(1, 4);
        events.update(1, 5);
        events.update(1, 6);
        events.update(1, 7);

        RepeatShiftProbeObject probe = new RepeatShiftProbeObject(0x4308, 0x02D0);
        GameServices.level().getObjectManager().addDynamicObject(probe);

        camera.setX((short) 0x427C);
        events.updateSpecialEvents(1);
        events.update(1, 8);

        assertEquals(0x4108, probe.getX(),
                "MHZ2 forced-scroll wrap should subtract $200 from active level-space object x_pos");
        assertEquals(0x02D0, probe.getY(),
                "MHZ2 forced-scroll wrap should leave object y_pos unchanged for d1=0");
    }

    @Test
    void act2BackgroundEventWaitsForEndBossSignalBeforeRestoreRedraw() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x18);

        events.update(1, 1);

        assertEquals(0x18, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_55424 should stay on routine $18 while Events_fg_5 is non-negative");

        events.setEndBossArenaRestoreRequested(true);
        events.update(1, 2);

        assertEquals(0x1C, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_55424 should advance Events_routine_bg to $1C once Events_fg_5 is negative");
        assertEquals(0x0180, events.getEndBossArenaDrawPosition(),
                "MHZ2 BackgroundEvent loc_55424 should prime Draw_delayed_position=$0180 for the restore redraw");
        assertEquals(0x0002, events.getEndBossArenaDrawRowCount(),
                "MHZ2 BackgroundEvent loc_55424 should prime Draw_delayed_rowcount=2 for the restore redraw");
    }

    @Test
    void act2BackgroundEventRestoreRedrawClearsForegroundRefreshAndPrimesFinalDraw() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x18);
        events.setEndBossArenaRestoreRequested(true);
        events.setEndBossArenaForegroundRefreshActiveForTest(true);

        events.update(1, 1);
        events.update(1, 2);
        events.update(1, 3);

        assertEquals(0x1C, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_5543A should stay on routine $1C until Draw_delayed_rowcount underflows");
        assertTrue(events.isEndBossArenaForegroundRefreshActive(),
                "MHZ2 BackgroundEvent loc_5543A should keep Events_bg+$01 set while the top-down redraw is still active");

        events.update(1, 4);

        assertEquals(0x20, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_5543A should advance Events_routine_bg to $20 after the restore redraw");
        assertFalse(events.isEndBossArenaForegroundRefreshActive(),
                "MHZ2 BackgroundEvent loc_5543A should clear Events_bg+$01 after the restore redraw");
        assertEquals(0x0280, events.getEndBossArenaDrawPosition(),
                "MHZ2 BackgroundEvent loc_5543A should prime Draw_delayed_position=$0280 for the final redraw");
        assertEquals(0x0002, events.getEndBossArenaDrawRowCount(),
                "MHZ2 BackgroundEvent loc_5543A should prime Draw_delayed_rowcount=2 for the final redraw");
    }

    @Test
    void act2BackgroundEventFinalRedrawClearsEndBossArenaAndForegroundRoutine() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = GameServices.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);

        events.update(1, 1);
        events.update(1, 2);
        events.update(1, 3);
        events.update(1, 4);
        events.update(1, 5);
        events.update(1, 6);
        events.update(1, 7);
        events.setEndBossArenaRestoreRequested(true);
        events.update(1, 8);
        events.update(1, 9);
        events.update(1, 10);
        events.update(1, 11);

        assertEquals(0x20, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_5545A should stay on routine $20 until Draw_delayed_rowcount underflows");
        assertTrue(events.isEndBossArenaBackgroundActive(),
                "MHZ2 BackgroundEvent loc_5545A should keep Events_bg+$00 set while the final redraw is active");

        events.update(1, 12);
        events.update(1, 13);
        events.update(1, 14);

        assertEquals(0x24, events.getAct2BackgroundRoutine(),
                "MHZ2 BackgroundEvent loc_5545A should advance Events_routine_bg to $24 after the final redraw");
        assertFalse(events.isEndBossArenaBackgroundActive(),
                "MHZ2 BackgroundEvent loc_5545A should clear Events_bg+$00 after the final redraw");
        assertEquals(0, events.getEventRoutine(),
                "MHZ2 BackgroundEvent loc_5545A should clear Events_routine_fg after the final redraw");
    }

    @Test
    void act2ShipTransitionFlagStartsRomShipSequence() throws IOException {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        var manager = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        var art = S3kRuntimeArtCoordinator.current();
        var queue = GameServices.level().getObjectManager().getObjectServices().kosinskiModuleQueue();
        int propellerSource = 0x159F10;
        events.setShipTransitionFlag(true);

        for (int pass = 1; pass <= 5; pass++) {
            events.update(1, pass);
            assertFalse(events.isShipTransitionFlagSet());
            assertEquals(0x0C, events.getEventRoutine());
            assertEquals(0x0320 - pass * 0x20, events.getShipRedrawPosition());
            assertEquals(10 - pass * 2, events.getShipRedrawRowCount());
            assertTrue(queue.queuedArchives().stream()
                    .noneMatch(archive -> archive.archiveAddress() == propellerSource));
            assertFalse(pendingModuleSources(art).contains(propellerSource));
            assertFalse(events.isShipHIntActive(), "zero rows still requires the last redraw dispatch");
            assertFalse(GameServices.level().getObjectManager().getActiveObjects().stream()
                    .anyMatch(MhzShipSequenceControllerInstance.class::isInstance));
            if (pass == 3) {
                LevelEventSnapshot snapshot = manager.capture();
                events.update(1, pass + 1);
                manager.restore(snapshot);
                assertEquals(4, events.getShipRedrawRowCount());
                assertEquals(0x02C0, events.getShipRedrawPosition());
            }
        }

        events.update(1, 6);

        var propellerArchives = queue.queuedArchives().stream()
                .filter(archive -> archive.archiveAddress() == propellerSource)
                .toList();
        assertEquals(1, propellerArchives.size());
        assertEquals(0xA000, propellerArchives.getFirst().destinationVramBytes());
        assertEquals(1, pendingModuleSources(art).stream().filter(source -> source == propellerSource).count());
        assertEquals(0x10, events.getEventRoutine());
        assertEquals(0x0270, events.getShipRedrawPosition());
        assertEquals(-1, events.getShipRedrawRowCount());
        assertTrue(events.isShipHIntActive(),
                "MHZ2_ScreenEvent should install the ship H-int handler after the redraw handoff");
        assertEquals(0x80, events.getShipHIntCounter(),
                "MHZ2_ScreenEvent should set H_int_counter=$80 for the ship effect");
        assertPaletteLineMatchesRom(
                GameServices.level().getCurrentLevel().getPalette(1),
                GameServices.rom().getRom().readBytes(Sonic3kConstants.PAL_MHZ2_SHIP_ADDR, 32),
                0);

        events.update(1, 7);
        assertEquals(1, queue.queuedArchives().stream()
                        .filter(archive -> archive.archiveAddress() == propellerSource).count(),
                "The active foreground must not submit the propeller archive again");
    }

    private static void startShipSequence(Sonic3kMHZEvents events) {
        events.setShipTransitionFlag(true);
        for (int pass = 1; pass <= 6; pass++) {
            events.update(1, pass);
        }
    }

    @Test
    void act2ShipTransitionAllocatesControllerAndTwoPropellers() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);

        List<MhzShipSequenceControllerInstance> controllers = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipSequenceControllerInstance.class::isInstance)
                .map(MhzShipSequenceControllerInstance.class::cast)
                .toList();
        List<MhzShipPropellerInstance> propellers = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipPropellerInstance.class::isInstance)
                .map(MhzShipPropellerInstance.class::cast)
                .toList();

        assertEquals(1, controllers.size(),
                "MHZ2 loc_54E9C should allocate one loc_5583E ship sequence controller");
        assertEquals(0x04C0, controllers.getFirst().getInitialSwingSpeed(),
                "MHZ2 loc_54E9C should initialize controller $30 to $04C0");
        assertEquals(0x4000, controllers.getFirst().getInitialShipMotion(),
                "MHZ2 loc_54E9C should initialize controller $3A to $4000");
        assertEquals(2, propellers.size(),
                "MHZ2 loc_54E9C should allocate two loc_55814 propeller sprites");
    }

    @Test
    void act2ShipPropellerArtUsesRomEndBossMiscMappingsAndAnimation() {
        HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        ObjectRenderManager renderManager = GameServices.level().getObjectRenderManager();
        ObjectSpriteSheet sheet = renderManager.getSheet(Sonic3kObjectArtKeys.MHZ_SHIP_PROPELLER);
        SpriteAnimationScript animation = renderManager
                .getAnimations(Sonic3kObjectArtKeys.MHZ_SHIP_PROPELLER)
                .getScript(0);

        assertNotNull(sheet, "MHZ2 ship propeller should load ArtKosM_MHZShipPropeller from ROM");
        assertEquals(8, sheet.getFrameCount(),
                "Map_MHZEndBossMisc should expose all eight misc frames; propellers animate frames 5-7");
        assertTrue(sheet.getPatterns().length >= 0x1B,
                "Propeller art must cover the highest tile used by frames 5-7 of Map_MHZEndBossMisc");
        assertNotNull(animation, "Ani_MHZEndPropellers should be registered with the propeller sheet");
        assertEquals(2, animation.delay(),
                "Ani_MHZEndPropellers byte_55A3E starts with delay $02");
        assertEquals(List.of(5, 6, 7), animation.frames(),
                "Ani_MHZEndPropellers should cycle the three propeller mapping frames");
    }

    @Test
    void act2ShipControllerPublishesRomMotionAndScrollLockSignal() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);
        MhzShipSequenceControllerInstance controller = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipSequenceControllerInstance.class::isInstance)
                .map(MhzShipSequenceControllerInstance.class::cast)
                .findFirst()
                .orElseThrow();
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());

        controller.update(1, fixture.sprite());

        assertEquals(0x000040C0, controller.getMotionAccumulator(),
                "MHZ ship controller should start from loc_54E9C $3A=$4000, then add $C0 to object long $38 on its first frame");
        assertEquals(0x003FBF40, runtimeState.shipSecondaryBgCameraXFixed(),
                "MHZ ship controller should subtract the seeded object long $38 from _unkEE98 after the first frame");
        assertEquals(0x0085, runtimeState.shipEffectiveBgY(),
                "MHZ ship controller should publish _unkEE9C = _unkEEA2 + swing offset + 5");
        assertFalse(runtimeState.isShipScrollLockSet(),
                "MHZ ship controller should not set Scroll_lock until _unkEE98 high word reaches -$3E6");

        for (int frame = 2; frame <= 900; frame++) {
            controller.update(frame, fixture.sprite());
        }

        assertTrue(runtimeState.isShipScrollLockSet(),
                "MHZ ship controller should set Scroll_lock once _unkEE98 reaches the ROM threshold");
        assertTrue(events.isShipControllerSignalFlagSet(),
                "MHZ ship controller should set Events_fg_4 together with Scroll_lock at the ROM threshold");
    }

    @Test
    void act2ShipControllerUsesRomPostScrollLockRiseTiming() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);
        MhzShipSequenceControllerInstance controller = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipSequenceControllerInstance.class::isInstance)
                .map(MhzShipSequenceControllerInstance.class::cast)
                .findFirst()
                .orElseThrow();
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());

        for (int frame = 1; frame < 770; frame++) {
            controller.update(frame, fixture.sprite());
        }
        assertFalse(runtimeState.isShipControllerSignalFlagSet(),
                "loc_55888 leaves the boss launch gated above the signed threshold");
        controller.update(770, fixture.sprite());

        assertTrue(runtimeState.isShipControllerSignalFlagSet(),
                "loc_5583E should set Events_fg_4 when seeded _unkEE98 reaches the scroll-lock threshold");
        assertEquals(0x0085, runtimeState.shipEffectiveBgY(),
                "the $3A=$4000 seed makes loc_5583E reach the scroll-lock threshold as the swing returns to center");

        controller.update(771, fixture.sprite());
        assertEquals(0x0085, runtimeState.shipEffectiveBgY(),
                "the ROM still holds the centered offset on the next non-fourth frame");

        controller.update(772, fixture.sprite());
        assertEquals(0x0085, runtimeState.shipEffectiveBgY(),
                "loc_5583E increments $32 after using it when Level_frame_counter&3 == 0");

        controller.update(773, fixture.sprite());
        assertEquals(0x0086, runtimeState.shipEffectiveBgY(),
                "the one-pixel post-lock rise becomes visible on the following frame");
    }

    @Test
    void act2ShipActiveRoutinePublishesRomHScrollAndPropellerOffsets() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);
        MhzShipSequenceControllerInstance controller = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipSequenceControllerInstance.class::isInstance)
                .map(MhzShipSequenceControllerInstance.class::cast)
                .findFirst()
                .orElseThrow();
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());
        fixture.camera().setX((short) 0x3C90);
        controller.update(1, fixture.sprite());

        events.update(1, 7);

        assertEquals(0x3C90, runtimeState.shipHScrollCameraCopy(),
                "MHZ2 sub_54F8C should mirror Camera_X_pos_copy into HScroll_table+$008");
        assertEquals(0x3EAF, runtimeState.shipPrimaryHScroll(),
                "MHZ2 sub_54F8C should publish Camera_X_pos_copy+$1E0+_unkEE98.w into HScroll_table");
        assertEquals(0x0065, runtimeState.shipPropellerOneX(),
                "MHZ2 sub_54FEC should derive propeller one X from $46B8 minus ship primary H-scroll");
        assertEquals(0x0165, runtimeState.shipPropellerTwoX(),
                "MHZ2 sub_54FEC should derive propeller two X from $45B8 minus ship primary H-scroll");
        assertEquals(0x00D3, runtimeState.shipPropellerY(),
                "MHZ2 sub_54F8C should publish -_unkEE9C+$158 for both propeller Y offsets");
    }

    @Test
    void act2ShipActiveRoutineAppliesScreenShakeOffsetToCameraCopyBeforeHScroll() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);
        MhzShipSequenceControllerInstance controller = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipSequenceControllerInstance.class::isInstance)
                .map(MhzShipSequenceControllerInstance.class::cast)
                .findFirst()
                .orElseThrow();
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());
        fixture.camera().setX((short) 0x3C90);
        controller.update(1, fixture.sprite());
        events.setScreenShakeOffsetForTest(4);

        events.update(1, 7);

        assertEquals(0x3C94, runtimeState.shipHScrollCameraCopy(),
                "MHZ2_ScreenEvent should add Screen_shake_offset to Camera_X_pos_copy before sub_54F8C");
        assertEquals(0x3EB3, runtimeState.shipPrimaryHScroll(),
                "sub_54F8C should use the shaken Camera_X_pos_copy for the primary ship H-scroll word");
        assertEquals(0x0061, runtimeState.shipPropellerOneX(),
                "sub_54FEC should derive propeller one X from the shaken ship H-scroll word");
        assertEquals(0x0161, runtimeState.shipPropellerTwoX(),
                "sub_54FEC should derive propeller two X from the shaken ship H-scroll word");
    }

    @Test
    void act2ShipActiveRoutineCarriesObjectControlledPlayerByShipScrollDelta() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);
        fixture.camera().setX((short) 0x3C90);
        events.applyShipControllerFrame(0x00C0, 0);
        events.update(1, 7);
        fixture.sprite().setCentreX((short) 0x4000);
        fixture.sprite().setCentreY((short) 0x0300);
        ObjectControlState.nativeBit7FullControl().applyTo(fixture.sprite());

        events.applyShipControllerFrame(0x00010000, 4);
        events.update(1, 8);

        assertEquals(0x4001, fixture.sprite().getCentreX() & 0xFFFF,
                "sub_54F8C should add old HScroll_table minus new ship H-scroll to object_control=$81 player x_pos");
        assertEquals(0x02FC, fixture.sprite().getCentreY() & 0xFFFF,
                "sub_54F8C should add old Events_bg+$0C minus new _unkEE9C to object_control=$81 player y_pos");
    }

    @Test
    void act2ShipScrollOverridesTopHIntRegionWithShipHScrollWord() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);
        MhzShipSequenceControllerInstance controller = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipSequenceControllerInstance.class::isInstance)
                .map(MhzShipSequenceControllerInstance.class::cast)
                .findFirst()
                .orElseThrow();
        fixture.camera().setX((short) 0x3C90);
        controller.update(1, fixture.sprite());
        events.update(1, 7);
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());
        int[] hScroll = new int[M68KMath.VISIBLE_LINES];

        new SwScrlMhz().update(hScroll, 0x3C90, 0x0280, 2, 1);

        assertEquals(negWord(runtimeState.shipPrimaryHScroll()), unpackFG(hScroll[0]),
                "MHZ2 sub_5550C writes -HScroll_table into the first word of the H-int region");
        assertEquals(negWord(runtimeState.shipPrimaryHScroll()), unpackFG(hScroll[127]),
                "the ROM loop writes 128 scanlines for the ship H-int region");
        assertEquals(negWord(0x3C90), unpackFG(hScroll[128]),
                "lines below the H-int region should keep PlainDeformation's foreground camera scroll");
        assertEquals(unpackBG(hScroll[128]), unpackBG(hScroll[0]),
                "sub_5550C only replaces the first H-scroll word; BG keeps MHZ_Deform's normal value");
        var provider = new com.openggf.game.sonic3k.Sonic3kZoneFeatureProvider();
        var split = provider.foregroundVerticalScrollSplit();
        assertNotNull(split, "The live ship must publish its VSRAM split to rendering");
        assertEquals(128, split.scanline());
        assertEquals(runtimeState.shipEffectiveBgY(), split.upperScrollY());
        var modes = new com.openggf.game.render.AdvancedRenderModeController();
        provider.registerAdvancedRenderModes(modes, Sonic3kZoneIds.ZONE_MHZ, 1);
        assertTrue(modes.resolve(new com.openggf.game.render.AdvancedRenderModeContext(
                fixture.camera(), 2, GameServices.level(), Sonic3kZoneIds.ZONE_MHZ, 1, 0x3C90))
                .enablePerLineForegroundScroll(), "The renderer must consume the ship HScroll words");
        events.init(1);
        org.junit.jupiter.api.Assertions.assertNull(provider.foregroundVerticalScrollSplit(),
                "A reload must clear the ship render mode");
    }

    @Test
    void act2EndBossArenaScrollOverridesTopRegionWithBossBgScroll() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x10);
        fixture.camera().setX((short) 0x3F00);
        events.update(1, 1);
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());
        int[] hScroll = new int[M68KMath.VISIBLE_LINES];

        new SwScrlMhz().update(hScroll, 0x3F00, 0x0500, 1, 1);

        assertTrue(events.isEndBossArenaBackgroundActive(),
                "MHZ2 BackgroundEvent loc_55312 should set Events_bg+$00 at Camera_X_pos $3F00");
        assertEquals(negWord(runtimeState.publishedBgCameraX()), unpackFG(hScroll[0]),
                "sub_5550C loc_55534 writes -Camera_X_pos_BG_copy into the top foreground H-scroll word");
        assertEquals(negWord(runtimeState.publishedBgCameraX()), unpackFG(hScroll[47]),
                "the Events_bg+$00 loop covers the first 48 scanlines before the pillar foreground ramp");
        assertEquals(negWord(0x3F00), unpackFG(hScroll[48]),
                "scanlines below the Events_bg+$00 region should keep PlainDeformation's foreground scroll");
        assertEquals(unpackBG(hScroll[48]), unpackBG(hScroll[0]),
                "loc_55534 only replaces the first H-scroll word; BG keeps MHZ_Deform's normal value");
    }

    @Test
    void act2EndBossArenaForegroundRefreshStartsPillarHScrollRampAtCameraCopyMinus80() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        events.setAct2BackgroundRoutineForTest(0x10);
        fixture.camera().setX((short) 0x3F00);
        events.update(1, 1);
        events.setEndBossArenaForegroundRefreshActiveForTest(true);
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());
        int[] hScroll = new int[M68KMath.VISIBLE_LINES];

        new SwScrlMhz().update(hScroll, 0x4080, 0x0500, 1, 1);

        assertTrue(events.isEndBossArenaForegroundRefreshActive(),
                "MHZ2 BackgroundEvent loc_55380 should set Events_bg+$01 for the pillar H-scroll ramp");
        assertEquals(negWord(0x4080 - 0x80), unpackBG(hScroll[0]),
                "sub_5550C loc_555A4 writes -(Camera_X_pos_copy-$80) to the first pillar ramp BG word");
        assertEquals(expectedMhzEndBossPillarRampBg(0x4080, 0x4080, 47), unpackBG(hScroll[47]),
                "sub_5550C loc_555B8 should advance the pillar BG H-scroll word by the ROM 16.16 step");
        assertEquals(negWord(runtimeState.publishedBgCameraX()), unpackFG(hScroll[0]),
                "Events_bg+$01 should not replace the foreground word written by the Events_bg+$00 top-region override");
        assertEquals(negWord(0x4080), unpackFG(hScroll[48]),
                "line 48 sits below the 48-line pillar ramp and keeps PlainDeformation's foreground scroll");
    }

    @Test
    void act2EndBossArenaTallSupportXTracksPillarHScrollTableSlot() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3F00, (short) 0x0500)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        Camera camera = fixture.camera();
        events.setEventRoutine(0x10);
        events.setAct2BackgroundRoutineForTest(0x10);
        camera.setX((short) 0x3F00);
        for (int frame = 1; frame <= 7; frame++) {
            events.update(1, frame);
        }
        MhzEndBossArenaHelperInstance tallSupport = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzEndBossArenaHelperInstance.class::isInstance)
                .map(MhzEndBossArenaHelperInstance.class::cast)
                .filter(helper -> helper.getRole() == MhzEndBossArenaHelperInstance.Role.TALL_SUPPORT)
                .findFirst()
                .orElseThrow();
        camera.setX((short) 0x4080);
        events.update(1, 8);

        assertEquals(expectedMhzEndBossArenaHelperX(0x4080, 47), tallSupport.getX(),
                "loc_555D2 should publish the tall support X from H_scroll_buffer+$BE before object dispatch");
    }

    @Test
    void act2ShipPropellerObjectsFollowRuntimeOffsetsAndRomAnimation() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1)
                .startPosition((short) 0x3C90, (short) 0x0280)
                .startPositionIsCentre()
                .build();

        Sonic3kMHZEvents events = getMhzEvents();
        startShipSequence(events);
        MhzShipSequenceControllerInstance controller = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipSequenceControllerInstance.class::isInstance)
                .map(MhzShipSequenceControllerInstance.class::cast)
                .findFirst()
                .orElseThrow();
        List<MhzShipPropellerInstance> propellers = GameServices.level().getObjectManager()
                .getActiveObjects()
                .stream()
                .filter(MhzShipPropellerInstance.class::isInstance)
                .map(MhzShipPropellerInstance.class::cast)
                .sorted(Comparator.comparingInt(MhzShipPropellerInstance::getPropellerIndex))
                .toList();
        MhzZoneRuntimeState runtimeState =
                assertInstanceOf(MhzZoneRuntimeState.class, GameServices.zoneRuntimeRegistry().current());

        fixture.camera().setX((short) 0x3C90);
        controller.update(1, fixture.sprite());
        events.update(1, 7);
        propellers.forEach(propeller -> propeller.update(2, fixture.sprite()));

        assertEquals(2, propellers.size(),
                "MHZ2 ship sequence should keep two distinct propeller objects active");
        assertEquals(0, propellers.get(0).getPropellerIndex(),
                "first loc_55814 allocation should track the first propeller offset");
        assertEquals(1, propellers.get(1).getPropellerIndex(),
                "second loc_55814 allocation should track the second propeller offset");
        assertEquals(runtimeState.shipPropellerOneX(), propellers.get(0).getX(),
                "first propeller should mirror the ROM sub_54FEC X offset");
        assertEquals(runtimeState.shipPropellerTwoX(), propellers.get(1).getX(),
                "second propeller should mirror the ROM sub_54FEC X offset");
        assertEquals(runtimeState.shipPropellerY(), propellers.get(0).getY(),
                "first propeller should mirror the ROM sub_54F8C Y offset");
        assertEquals(runtimeState.shipPropellerY(), propellers.get(1).getY(),
                "second propeller should mirror the ROM sub_54F8C Y offset");
        assertEquals(5, propellers.get(0).getMappingFrame(),
                "loc_55814 should start Ani_MHZEndPropellers on mapping frame 5");
        assertEquals(5, propellers.get(1).getMappingFrame(),
                "both propellers run the same Ani_MHZEndPropellers script");
        fixture.stepIdleFrames(3);
        assertFalse(controller.isDestroyed(), "loc_5583E survives real object-manager range checks");
        assertTrue(propellers.stream().noneMatch(MhzShipPropellerInstance::isDestroyed),
                "hardware screen-space propellers are not culled against world X");
    }

    private static Sonic3kMHZEvents getMhzEvents() {
        Sonic3kLevelEventManager manager =
                (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
        Sonic3kMHZEvents events = manager.getMhzEvents();
        assertNotNull(events, "MHZ events should be installed for MHZ levels");
        return events;
    }

    private static int[] firstCustomLayoutDifference(com.openggf.level.Map map) throws IOException {
        Rom rom = GameServices.rom().getRom();
        byte[] customLayout = rom.readBytes(Sonic3kConstants.MHZ_CUSTOM_LAYOUT_ADDR,
                Sonic3kConstants.LEVEL_LAYOUT_TOTAL_SIZE);
        int fgCols = segaWord(customLayout, 0);
        int bgCols = segaWord(customLayout, 2);
        int fgRows = segaWord(customLayout, 4);
        int bgRows = segaWord(customLayout, 6);

        int[] fg = firstCustomLayoutDifferenceInLayer(map, customLayout, 0, 8, fgCols, fgRows);
        if (fg != null) {
            return fg;
        }
        int[] bg = firstCustomLayoutDifferenceInLayer(map, customLayout, 1, 10, bgCols, bgRows);
        if (bg != null) {
            return bg;
        }
        throw new AssertionError("MHZ_Custom_Layout should differ from the normal MHZ2 layout in at least one cell");
    }

    private static int[] firstCustomLayoutDifferenceInLayer(com.openggf.level.Map map, byte[] layoutData,
                                                            int layer, int rowPtrOffset, int cols, int rows) {
        int maxRows = Math.min(rows, map.getHeight());
        int maxCols = Math.min(cols, map.getWidth());
        for (int row = 0; row < maxRows; row++) {
            int ptrPos = rowPtrOffset + row * 4;
            if (ptrPos + 1 >= layoutData.length) {
                break;
            }
            int rowDataAddr = decodeLayoutRowOffset(segaWord(layoutData, ptrPos));
            if (rowDataAddr < 0 || rowDataAddr >= layoutData.length) {
                continue;
            }
            for (int col = 0; col < maxCols; col++) {
                int srcIdx = rowDataAddr + col;
                if (srcIdx >= layoutData.length) {
                    break;
                }
                int current = map.getValue(layer, col, row) & 0xFF;
                int expected = layoutData[srcIdx] & 0xFF;
                if (current != expected) {
                    return new int[] {layer, col, row, current, expected};
                }
            }
        }
        return null;
    }

    private static int decodeLayoutRowOffset(int rowPointerWord) {
        int pointer = rowPointerWord & Sonic3kConstants.LEVEL_LAYOUT_ROW_POINTER_MASK;
        if (pointer == 0) {
            return -1;
        }
        if (pointer >= Sonic3kConstants.LEVEL_LAYOUT_RAM_BASE) {
            return pointer - Sonic3kConstants.LEVEL_LAYOUT_RAM_BASE;
        }
        return pointer;
    }

    private static boolean chunkMatchesRawWords(Level level, int chunkIndex, byte[] rawChunkData) {
        com.openggf.level.Chunk chunk = level.getChunk(chunkIndex);
        return (chunk.getPatternDesc(0, 0).get() == segaWord(rawChunkData, 0))
                && (chunk.getPatternDesc(1, 0).get() == segaWord(rawChunkData, 2))
                && (chunk.getPatternDesc(0, 1).get() == segaWord(rawChunkData, 4))
                && (chunk.getPatternDesc(1, 1).get() == segaWord(rawChunkData, 6));
    }

    private static boolean blockMatchesRawWords(Level level, int blockIndex, byte[] rawBlockData) {
        com.openggf.level.Block block = level.getBlock(blockIndex);
        for (int y = 0; y < block.getGridSide(); y++) {
            for (int x = 0; x < block.getGridSide(); x++) {
                int offset = (y * block.getGridSide() + x) * 2;
                if (block.getChunkDesc(x, y).get() != segaWord(rawBlockData, offset)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void assertChunkMatchesRawWords(Level level, int chunkIndex, byte[] rawChunkData, String message) {
        assertTrue(chunkMatchesRawWords(level, chunkIndex, rawChunkData), message);
    }

    private static void assertBlockMatchesRawWords(Level level, int blockIndex, byte[] rawBlockData, String message) {
        assertTrue(blockMatchesRawWords(level, blockIndex, rawBlockData), message);
    }

    private static Pattern segaPattern(byte[] rawPatternData, int offset) {
        Pattern pattern = new Pattern();
        pattern.fromSegaFormat(Arrays.copyOfRange(rawPatternData, offset, offset + Pattern.PATTERN_SIZE_IN_ROM));
        return pattern;
    }

    private static boolean patternPixelsMatch(Pattern actual, Pattern expected) {
        for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
            for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                if (actual.getPixel(x, y) != expected.getPixel(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void assertPatternPixelsMatch(Pattern actual, Pattern expected, String message) {
        assertTrue(patternPixelsMatch(actual, expected), message);
    }

    private static void assertPaletteBlockMatchesRom(int romAddr) throws IOException {
        Rom rom = GameServices.rom().getRom();
        Level level = GameServices.level().getCurrentLevel();
        byte[] expected = rom.readBytes(romAddr, 64);
        assertPaletteLineMatchesRom(level.getPalette(2), expected, 0);
        assertPaletteLineMatchesRom(level.getPalette(3), expected, 32);
    }

    private static void assertPaletteLineMatchesRom(Palette palette, byte[] expected, int offset) {
        assertColorWord(palette, 0, segaWord(expected, offset));
        assertColorWord(palette, 1, segaWord(expected, offset + 2));
        assertColorWord(palette, 15, segaWord(expected, offset + 30));
    }

    private static int segaWord(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private static void assertColorWord(Palette palette, int colorIndex, int segaWord) {
        byte highByte = (byte) ((segaWord >> 8) & 0xFF);
        byte lowByte = (byte) (segaWord & 0xFF);
        int r3 = (lowByte >> 1) & 0x07;
        int g3 = (lowByte >> 5) & 0x07;
        int b3 = (highByte >> 1) & 0x07;
        int expectedR = (r3 * 255 + 3) / 7;
        int expectedG = (g3 * 255 + 3) / 7;
        int expectedB = (b3 * 255 + 3) / 7;
        assertEquals(expectedR, palette.getColor(colorIndex).r & 0xFF);
        assertEquals(expectedG, palette.getColor(colorIndex).g & 0xFF);
        assertEquals(expectedB, palette.getColor(colorIndex).b & 0xFF);
    }

    private static short expectedMhzEndBossPillarRampBg(int cameraX, int cameraXCopy, int line) {
        int step = expectedMhzEndBossPillarRampStep(cameraX);
        int accumulator = (negWord(cameraXCopy - 0x80) & 0xFFFF) << 16;
        for (int i = 0; i < line; i++) {
            accumulator += step;
        }
        return (short) (accumulator >> 16);
    }

    private static int expectedMhzEndBossArenaHelperX(int cameraX, int hScrollLine) {
        int hScrollWord = expectedMhzEndBossPillarRampBg(cameraX, cameraX, hScrollLine);
        return ((hScrollWord - 0x48) & 0x1FF) + cameraX;
    }

    private static int expectedMhzEndBossPillarRampStep(int cameraX) {
        int distance = (short) (cameraX - 0x4180);
        int scaled = distance * 0x5600;
        scaled += scaled;
        int scaledSwapped = swapWords(scaled);
        int deltaWord = (short) (distance - (short) scaledSwapped);
        deltaWord = (short) (deltaWord - 0x18);
        int magnitude = deltaWord << 16;
        boolean negative = magnitude < 0;
        if (negative) {
            magnitude = -magnitude;
        }
        // The two DIVU operations in loc_55586 carry the first remainder.
        // Use a single unsigned division as an independent arithmetic oracle;
        // the old test duplicated the port's lost-remainder defect.
        int step = (int) (Integer.toUnsignedLong(magnitude) / 0x30);
        return negative ? -step : step;
    }

    private static int swapWords(int value) {
        return (value << 16) | ((value >>> 16) & 0xFFFF);
    }

    private static final class RepeatShiftProbeObject extends AbstractObjectInstance {
        private RepeatShiftProbeObject(int x, int y) {
            super(new ObjectSpawn(x, y, 0x00, 0, 0, false, 0), "RepeatShiftProbe");
        }

        @Override
        public boolean participatesInLevelRepeatOffset() {
            return true;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class SpawnlessDynamicProbeObject extends AbstractObjectInstance {
        private SpawnlessDynamicProbeObject() {
            super(null, "SpawnlessDynamicProbe");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}
