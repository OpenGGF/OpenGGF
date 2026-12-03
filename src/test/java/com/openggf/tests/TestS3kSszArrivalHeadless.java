package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesSszInstance;
import com.openggf.game.sonic3k.objects.SszArrivalControllerObjectInstance;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sky Sanctuary act 1 arrival: {@code SSZ1_ScreenInit} (sonic3k.asm:115897-115922) and
 * {@code Obj_57C1E} / {@code loc_57CD2} / {@code Obj_57D64} / {@code loc_57DA2}
 * (sonic3k.asm:116806-116904).
 *
 * <p>Every expectation below is a ROM constant from those routines, not a measurement of the
 * engine. On the no-starpost path the screen init forces {@code Camera_max_X = $200},
 * {@code Camera_max_Y = Camera_target_max_Y = $BC0}, the camera to {@code ($60,$F49)} and
 * {@code Scroll_lock}, allocates the controller at X {@code $100} with {@code $2D = $6C}, and
 * sets {@code Events_bg+$05}. The controller then sets {@code Events_bg+$04} and puts Player 1 at
 * {@code Camera_Y + $65} = {@code $FAE} under {@code object_control 3}.
 *
 * <p>The native fixture agrees: {@code s3k-sonic-tails-complete-emeralds/hpz} declares the segment
 * start as {@code ($100,$FAE)}, and its row 0 — recorded after one frame — reads camera
 * {@code ($60,$F41)} and player {@code ($100,$FA6)}, exactly one 8-pixel {@code loc_57D50} step
 * below the init values.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kSszArrivalHeadless {
    /** {@code SSZ1_ScreenInit}. */
    private static final int CAMERA_X = 0x60;
    private static final int CAMERA_Y = 0xF49;
    private static final int CAMERA_MAX_X = 0x200;
    private static final int CAMERA_MAX_Y = 0xBC0;
    private static final int CONTROLLER_X = 0x100;
    private static final int RISE_FRAMES = 0x6C;
    /** {@code loc_57CAC}: {@code Camera_Y_pos + $65}. */
    private static final int PLAYER_Y = CAMERA_Y + 0x65;
    private static final int RISE_STEP = 8;

    @AfterEach
    void reset() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
    }

    @Test
    void stationaryTailsUsesTheCutsceneBridgeNativeNoBalanceHeader() throws Exception {
        var settings=new com.openggf.tools.GameplayCaptureSession.Settings(320,"sonic","tails","off",null,null,null);
        var movie=new com.openggf.debug.playback.Bk2MovieLoader().loadMovieOrInputLog(java.nio.file.Path.of(
                "src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/s3k-sonic-tails-complete-emeralds.bk2"));
        try(var session=new com.openggf.tools.GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS,false);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(),Sonic3kZoneIds.ZONE_SSZ,0,settings);
            session.step(new com.openggf.debug.playback.Bk2FrameInput(0,0,0,false,"native initial ProcessSprites"));session.renderFrame();
            int witnesses=0;
            for(int frame=0;frame<1431;frame++) {
                var before=GameServices.sprites().getRegisteredSidekicks().getFirst();
                boolean standingAtDispatch=!before.getAir()&&before.getGSpeed()==0&&!before.getRolling();
                session.step(movie.getFrame(448920+frame));session.renderFrame();
                var tails=GameServices.sprites().getRegisteredSidekicks().getFirst();
                var ride=GameServices.level().getObjectManager().getRidingObject(tails);
                if(ride instanceof com.openggf.game.sonic3k.objects.SszCutsceneBridgeObjectInstance
                        &&standingAtDispatch&&!tails.getAir()&&tails.getGSpeed()==0&&!tails.getRolling()) {
                    witnesses++;
                    // Obj_SSZCutsceneBridge bset #7,status; Tails loc_14A16
                    // writes Wait before testing that negative object header.
                    assertEquals(5,tails.getAnimationId(),"stationary native bridge rider at input "+frame);
                    assertEquals(0,tails.getBalanceState());
                    assertEquals(1,tails.getTailsTailsController().captureRewindState().currentAnim(),
                            "Wait selects the separate Swish owner, not a blank balance appendage");
                }
                if(frame>=1341&&frame<=1343) {
                    // Native AD40 inputs 1341-1343 (comparison-only RAM observations):
                    // P2 anim5 map$AD and Obj_Tails_Tail anim1 map$22, timers 4,3,2.
                    int timer=1345-frame;
                    var tail=tails.getTailsTailsController().captureRewindState();
                    assertEquals(5,tails.getAnimationId());assertEquals(0xAD,tails.getMappingFrame());
                    assertEquals(timer,tails.getAnimationTick(),"P2 timer at input "+frame);
                    assertEquals(1,tail.currentAnim());assertEquals(0x22,tail.mappingFrame());
                    assertEquals(timer,tail.frameTick(),"tail timer at input "+frame);
                    assertTailBehindBodyInPublishedOrder(tails,frame);
                }
            }
            assertTrue(witnesses>0,"the real cold controller route must reach the native standing branch");
        }
    }

    /**
     * SSZ uses SAT collection. Tails_tails follows Player_2 with the parent's
     * copied priority, so native sprite-table order puts the body in front;
     * published painter order must therefore emit every tail tile first.
     */
    private static void assertTailBehindBodyInPublishedOrder(
            com.openggf.sprites.playable.AbstractPlayableSprite tails,int frame) {
        var tiles=com.openggf.level.LevelSpritePresentation.published(GameServices.level()).tiles();
        var body=tails.getSpriteRenderer();var tail=tails.getTailsTailsController().getRenderer();
        int lastTail=-1,firstBody=Integer.MAX_VALUE;
        for(int i=0;i<tiles.size();i++) {
            int id=tiles.get(i).patternId();
            if(id>=tail.patternBankBase()&&id<tail.patternBankBase()+tail.patternBankCapacity())lastTail=i;
            if(id>=body.patternBankBase()&&id<body.patternBankBase()+body.patternBankCapacity())firstBody=Math.min(firstBody,i);
        }
        assertTrue(lastTail>=0&&firstBody<Integer.MAX_VALUE,"both Tails parts are published at input "+frame);
        assertTrue(lastTail<firstBody,"the body covers its tail at input "+frame);
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 800})
    void screenInitForcesTheArrivalCameraBoundsAndControlLock(int width) {
        HeadlessTestFixture fixture = boot(width, "");
        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());

        var camera = GameServices.camera();
        assertEquals(CAMERA_MAX_X, camera.getMaxX() & 0xFFFF, "Camera_max_X_pos");
        assertEquals(CAMERA_MAX_Y, camera.getMaxY() & 0xFFFF, "Camera_max_Y_pos");
        assertEquals(CAMERA_MAX_Y, camera.getMaxYTarget() & 0xFFFF, "Camera_target_max_Y_pos");
        assertEquals(CAMERA_X, camera.getX() & 0xFFFF, "Camera_X_pos");

        SszZoneRuntimeState state = state();
        assertEquals(-1, state.eventsBgByte(0x05), "st (Events_bg+$05)");
        assertEquals(-1, state.eventsBgByte(0x04), "st (Events_bg+$04)");

        var controller = controller();
        assertNotNull(controller, "Obj_57C1E allocated at X $100");
        assertEquals(CONTROLLER_X, controller.getX(), "move.w #$100,x_pos(a1)");
        assertNotNull(controller.beamForTest(), "Obj_TeleporterBeamExpand child");

        var player = fixture.sprite();
        assertTrue(player.isObjectControlled(), "move.b #3,object_control(a1)");
        // The setup-only pass runs Obj_57C1E: it places the player and sets the flags but
        // takes no rise step, which loc_57CD2 only starts on the next pass.
        assertEquals(PLAYER_Y, player.getCentreY() & 0xFFFF, "Player_1 y_pos = Camera_Y + $65");
        assertEquals(CAMERA_Y, camera.getY() & 0xFFFF, "Camera_Y_pos");
        assertEquals(RISE_FRAMES, controller.riseRemainingForTest(), "move.b #$6C,$2D(a1)");
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 800})
    void presentedTitleCardPreservesTheScreenInitCameraLock(int width) throws Exception {
        var fixture = boot(width, "");
        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
        var loop = new com.openggf.GameLoop(new com.openggf.control.InputHandler());
        loop.setGameplayMode(fixture.gameplayMode());
        // The fixture already initialized the omitted title's art lease. Substitute only
        // presentation, retaining the real GameLoop entry and arrival objects.
        com.openggf.TitleCardLifecycleTestAccess.provider(loop, org.mockito.Mockito.mock(com.openggf.game.TitleCardProvider.class));
        loop.enterTitleCard(Sonic3kZoneIds.ZONE_SSZ, 0);

        assertEquals(com.openggf.game.GameMode.TITLE_CARD, loop.getCurrentGameMode());
        assertTrue(fixture.camera().getFrozen());
        assertEquals(CAMERA_X, fixture.camera().getX() & 0xFFFF);
        assertEquals(CAMERA_Y, fixture.camera().getY() & 0xFFFF,
                "SSZ1_ScreenInit retains camera ownership through title entry");
        assertEquals(PLAYER_Y, fixture.sprite().getCentreY() & 0xFFFF);
        fixture.stepIdleFrames(1);
        assertEquals(CAMERA_Y - RISE_STEP, fixture.camera().getY() & 0xFFFF);
    }

    /**
     * {@code loc_57D50} moves Player 1 and the camera up 8 px for {@code $2D} frames, except that
     * the frame the counter reaches zero skips the camera step.
     */
    @Test
    void theRiseMovesPlayerAndCameraEightPixelsForSixtySixFrames() {
        HeadlessTestFixture fixture = boot(320, "");
        // The runner consumes setup-only admission before counting $6C gameplay passes.
        fixture.stepIdleFrames(RISE_FRAMES);

        var camera = GameServices.camera();
        assertEquals(0, controller().riseRemainingForTest(), "$2D(a0) exhausted");
        assertEquals(PLAYER_Y - RISE_STEP * RISE_FRAMES, fixture.sprite().getCentreY() & 0xFFFF,
                "Player_1 rose 8 px per frame");
        assertEquals(CAMERA_Y - RISE_STEP * (RISE_FRAMES - 1), camera.getY() & 0xFFFF,
                "the last decrement skips subi.w #8,(Camera_Y_pos)");
        assertTrue(camera.getFrozen(), "Scroll_lock is cleared at loc_57D3C, not before");
    }

    /**
     * {@code loc_57D3C} clears {@code Scroll_lock} and tells the beam to contract;
     * {@code Obj_57D64} then holds the player on the swing until the speed turns non-negative and
     * clears {@code object_control} and {@code Events_bg+$04}.
     */
    @Test
    void theReleaseClearsScrollLockThenReturnsControlAfterTheSwing() {
        HeadlessTestFixture fixture = boot(320, "");
        fixture.stepIdleFrames(RISE_FRAMES + 1);

        assertFalse(GameServices.camera().getFrozen(), "clr.b (Scroll_lock).w at loc_57D3C");
        assertEquals(SszArrivalControllerObjectInstance.PHASE_SWING, controller().phaseForTest());
        assertTrue(fixture.sprite().isObjectControlled(), "object_control 1 through the swing");

        // Gradual_SwingOffset starts at -$20000 and adds $800 per frame, so the speed reaches zero
        // 65 frames after the first call.
        fixture.stepIdleFrames(80);
        assertFalse(fixture.sprite().isObjectControlled(), "clr.b object_control(a1) at Obj_57D64");
        assertEquals(0, state().eventsBgByte(0x04), "clr.b (Events_bg+$04).w");
    }

    @Test
    void beamReleaseQueuesTheSmallDeathEggArtBeforeTheFall() {
        HeadlessTestFixture fixture = boot(320, "");
        CutsceneKnucklesSszInstance knuckles = null;
        for (int i = 0; i < 256 && knuckles == null; i++) {
            fixture.stepIdleFrames(1);
            knuckles = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(CutsceneKnucklesSszInstance.class::isInstance)
                    .map(CutsceneKnucklesSszInstance.class::cast)
                    .filter(actor -> actor.routineForTest() == 2)
                    .findFirst().orElse(null);
        }
        assertNotNull(knuckles, "cutscene Knuckles enters the beam wait");
        assertEquals(0, smallDeathEggArtRequests());
        for (int i = 0; i < 128 && knuckles.routineForTest() == 2; i++) {
            fixture.stepIdleFrames(1);
        }
        assertEquals(4, knuckles.routineForTest(), "the beam releases Knuckles into the fall");
        assertEquals(1, smallDeathEggArtRequests(), "loc_6575E submits the ROM-backed archive");
        assertTrue(fixture.gameplayMode().getKosinskiModuleQueue().queuedArchives().stream()
                .anyMatch(archive -> archive.archiveAddress() == 0x17DBC2
                        && archive.destinationVramBytes() == 0xA000),
                "the paired physical FIFO holds the same archive and VRAM destination");
        fixture.stepIdleFrames(1);
        assertEquals(1, smallDeathEggArtRequests(), "the fall does not resubmit the archive");
    }

    private static long smallDeathEggArtRequests() {
        return GameServices.hardwareTiming().capture().jobs().stream()
                .filter(job -> job.kind() == HardwareWorkKind.KOS_MODULE_QUEUE)
                .filter(job -> job.romSourceAddress() == 0x17DBC2)
                .filter(job -> job.destinationAddress() == 0xA000)
                .count();
    }

    /**
     * {@code loc_13AB4}: {@code $A00} with no star post parks Player 2 at {@code ($7F00,0)} with
     * {@code object_control $83} until {@code Obj_57DCC} beams her in and writes
     * {@code Tails_CPU_routine = 6}. The native fixture's row 0 reads the same sidekick sentinel.
     */
    @Test
    void theSidekickParksOffScreenUntilTheArrivalHelperReleasesHer() {
        HeadlessTestFixture fixture = boot(320, "tails");
        fixture.stepIdleFrames(1);

        var sidekicks = GameServices.sprites().getRegisteredSidekicks();
        assertEquals(1, sidekicks.size(), "Player_2 present");
        var tails = sidekicks.get(0);
        assertEquals(0x7F00, tails.getCentreX() & 0xFFFF, "sub_13ECA move.w #$7F00,x_pos(a0)");
        assertEquals(0, tails.getCentreY() & 0xFFFF, "sub_13ECA move.w #0,y_pos(a0)");
        assertTrue(tails.getAir(), "sub_13ECA move.b #1<<Status_InAir,status(a0)");

        // The helper is allocated at loc_57D18 with a $C frame delay and releases on the same
        // swing the leader uses.
        for (int i = 0; i < 1 + RISE_FRAMES + 0x0C + 10
                && (tails.getCentreX() & 0xFFFF) == 0x7F00; i++) {
            fixture.stepIdleFrames(1);
        }
        // Obj_57DCC (sonic3k.asm:116935-116946) replaces object_control
        // $83 with 1: Animate_Tails must resume during the scripted swing.
        assertEquals(0x100, tails.getCentreX() & 0xFFFF);
        assertFalse(tails.isObjectMappingFrameControl(), "arrival releases the dormant animation lock");
        assertTrue(tails.isObjectControlled(), "movement remains owned by the helper");
        fixture.stepIdleFrames(1);
        assertEquals(2, tails.getAnimationId());
        assertTrue(tails.getMappingFrame() >= 0x96 && tails.getMappingFrame() <= 0x9A,
                "Animate_Tails selects the native roll frames while the helper owns movement");
        fixture.stepIdleFrames(90);
        assertFalse(tails.getAir() && (tails.getCentreX() & 0xFFFF) == 0x7F00,
                "Obj_57DCC moved Player_2 to the arrival column");
    }

    /**
     * {@code SSZ1_ScreenInit}'s whole forced block is behind {@code tst.b (Last_star_post_hit).w}:
     * a checkpoint restart gets no controller, no forced camera and no {@code Events_bg+$05}.
     */
    @Test
    void aStarPostRestartSkipsTheArrival() {
        HeadlessTestFixture fixture = boot(320, "");
        // SSZ1_ScreenInit reads Last_star_post_hit on the load's first pass, so writing the
        // pseudo-starpost before the first frame reproduces a checkpoint restart.
        var checkpoint = GameServices.level().getCheckpointState();
        assertNotNull(checkpoint);
        if (checkpoint instanceof com.openggf.game.CheckpointState state) {
            // Production death reload restores the saved index without re-activating a post.
            state.restoreFromSaved(0x140, 0xC6C, 0, 0, 1);
            assertEquals(-1, state.getStarPostActivationMark());
        }
        fixture.stepIdleFrames(1);

        assertEquals(0, state().eventsBgByte(0x05), "Events_bg+$05 stays clear");
        org.junit.jupiter.api.Assertions.assertNull(controller(), "no Obj_57C1E");
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 800})
    void releaseCameraTracksTheRomSwingAndSettlesAtTheArrivalFloor(int width) {
        var fixture = boot(width, "");
        // loc_57D50 ends at $BF1. Obj_57D64 rises by $41 pixels before
        // releasing Sonic; MoveCameraY follows his grounded roll at a $65 offset.
        // The native hpz recording corroborates $BA8 at the swing apex and $BC0
        // after landing. This slight upward-then-downward motion is ROM behavior.
        fixture.stepIdleFrames(171);
        assertEquals(0xBA8, fixture.camera().getY() & 0xFFFF);
        fixture.stepIdleFrames(40);
        assertEquals(CAMERA_MAX_Y, fixture.camera().getY() & 0xFFFF);
        assertFalse(fixture.sprite().isObjectControlled());
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> arrivalCases() {
        return java.util.Arrays.stream(WidescreenAspect.values()).flatMap(aspect ->
                java.util.stream.Stream.of(
                        org.junit.jupiter.params.provider.Arguments.of(aspect.pixelWidth(), "sonic", ""),
                        org.junit.jupiter.params.provider.Arguments.of(aspect.pixelWidth(), "sonic", "tails"),
                        org.junit.jupiter.params.provider.Arguments.of(aspect.pixelWidth(), "tails", "")));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("arrivalCases")
    void freshArrivalRestoresAndReplaysRiseSwingAndRelease(int width, String character, String sidekick) {
        var fixture = boot(width, character, sidekick);
        assertEquals(width, fixture.camera().getWidth());
        assertEquals(character, fixture.sprite().getCode());
        assertEquals(sidekick.isEmpty() ? 0 : 1, GameServices.sprites().getRegisteredSidekicks().size());
        var registry = fixture.gameplayMode().getRewindRegistry();
        int elapsed = 0;
        for (int spot : new int[] {40, RISE_FRAMES, RISE_FRAMES + 65}) {
            fixture.stepIdleFrames(spot - elapsed);
            elapsed = spot;
            var before = registry.capture();
            fixture.stepIdleFrames(45);
            var expected = registry.capture();
            registry.restore(before);
            same(before, registry.capture());
            fixture.stepIdleFrames(45);
            same(expected, registry.capture());
            registry.restore(before);
        }
        fixture.stepIdleFrames(240 - elapsed);
        assertFalse(GameServices.sprites().getMainPlayable().isObjectControlled());
        assertEquals(0, state().eventsBgByte(0x04));
        assertFalse(GameServices.camera().getFrozen());
        assertFalse(GameServices.sprites().getMainPlayable().getDead());
        for (var follower : GameServices.sprites().getRegisteredSidekicks()) {
            assertFalse(follower.isObjectControlled());
            assertFalse(follower.getDead());
        }
    }

    private static void same(com.openggf.game.rewind.CompositeSnapshot expected,
                             com.openggf.game.rewind.CompositeSnapshot actual) {
        assertEquals(expected.entries().keySet(), actual.entries().keySet());
        for (String key : expected.entries().keySet()) {
            var diff = com.openggf.game.rewind.RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(diff.isEmpty(), () -> key + ": " + diff);
        }
    }

    private static SszZoneRuntimeState state() {
        return S3kRuntimeStates.currentSsz(GameServices.zoneRuntimeRegistry()).orElseThrow();
    }

    private static SszArrivalControllerObjectInstance controller() {
        var manager = GameServices.level().getObjectManager();
        if (manager == null) {
            return null;
        }
        return manager.getActiveObjects().stream()
                .filter(SszArrivalControllerObjectInstance.class::isInstance)
                .map(SszArrivalControllerObjectInstance.class::cast)
                .filter(instance -> !instance.isDestroyed())
                .findFirst()
                .orElse(null);
    }

    private static HeadlessTestFixture boot(int width, String sidekick) {
        return boot(width, "sonic", sidekick);
    }

    private static HeadlessTestFixture boot(int width, String character, String sidekick) {
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, sidekick);
        config.setSessionOverride(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT,
                java.util.Arrays.stream(WidescreenAspect.values()).filter(a -> a.pixelWidth() == width)
                        .findFirst().orElseThrow().name());
        config.resolveDisplayAspect();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        return HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_SSZ, 0)
                .withFreshLevelStartLifecycle()
                .build();
    }
}
