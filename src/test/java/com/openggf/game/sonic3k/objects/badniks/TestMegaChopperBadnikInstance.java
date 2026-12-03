package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.game.GameServices;
import com.openggf.game.LevelGamestate;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.rules.SonicGame;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;

public class TestMegaChopperBadnikInstance {

    @BeforeEach
    public void setUp() throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);

        Field levelStateField = GameServices.level().getClass().getDeclaredField("levelGamestate");
        levelStateField.setAccessible(true);
        levelStateField.set(GameServices.level(), new LevelGamestate());
    }

    @AfterEach
    public void tearDown() {
        SessionManager.clear();
    }

    @Test
    public void declaresContinuousTouchResponseProfile() {
        MegaChopperBadnikInstance megaChopper = new MegaChopperBadnikInstance(
                new ObjectSpawn(0x208, 0x180, Sonic3kObjectIds.MEGA_CHOPPER, 0, 0, false, 0));

        TouchResponseProfile expected = new TouchResponseProfile(
                TouchCategoryDecodeMode.NORMAL,
                true,
                true,
                false,
                TouchShieldDeflectCapability.NONE,
                0,
                TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
                TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
                TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);

        assertEquals(expected, megaChopper.getTouchResponseProfile());
        assertEquals(expected, megaChopper.getTouchResponseProfile(false));
        assertDoesNotThrow(() -> MegaChopperBadnikInstance.class
                .getDeclaredMethod("getTouchResponseProfile"));
        assertDoesNotThrow(() -> MegaChopperBadnikInstance.class
                .getDeclaredMethod("getTouchResponseProfile", boolean.class));
    }

    @Test
    public void captureKeepsPlayerMobileAndDrainsOneRingAfterSixtyFrames() throws Exception {
        RecordingServices services = new RecordingServices();
        MegaChopperBadnikInstance megaChopper = new MegaChopperBadnikInstance(
                new ObjectSpawn(0x208, 0x180, Sonic3kObjectIds.MEGA_CHOPPER, 0, 0, false, 0));
        megaChopper.setServices(services);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0x200, (short) 0x180);
        player.setRingCount(3);
        GameServices.camera().setFocusedSprite(player);

        // Obj_MegaChopper (sonic3k.asm:184325-184326) begins with its offscreen-wait call,
        // so no routine runs until Render_Sprites has drawn the placeholder. These
        // cases exercise post-Init behaviour directly, so release the gate here as
        // production does once render_flags bit 7 is set.
        megaChopper.testReleaseOffscreenWait();

        megaChopper.onTouchResponse(player, new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
        megaChopper.update(0, player);

        assertTrue(player.isControlLocked());
        assertFalse(player.isObjectControlled());
        assertEquals("CARRY", readState(megaChopper));
        assertEquals(0x208, megaChopper.getX());
        assertEquals(0x180, megaChopper.getY());

        player.setCentreX((short) 0x218);
        player.setCentreY((short) 0x184);
        megaChopper.update(1, player);

        assertEquals(0x220, megaChopper.getX());
        assertEquals(0x184, megaChopper.getY());

        for (int frame = 2; frame <= 61; frame++) {
            megaChopper.update(frame, player);
        }

        assertEquals(2, player.getRingCount());
        assertTrue(services.playedSfx.contains(Sonic3kSfx.RING_RIGHT.id));
    }

    @Test
    @com.openggf.tests.rules.RequiresRom(SonicGame.SONIC_3K)
    void overlapCountsThePressedDirectionEvenWhenTheOtherDirectionIsHeld() throws Exception {
        var fixture = com.openggf.tests.HeadlessTestFixture.builder().withZoneAndAct(1, 0).build();
        var player = fixture.sprite();
        player.setRingCount(10);
        var chopper = new MegaChopperBadnikInstance(new ObjectSpawn(player.getCentreX(),
                player.getCentreY(), Sonic3kObjectIds.MEGA_CHOPPER, 0, 0, false, 0));
        GameServices.level().getObjectManager().addDynamicObject(chopper);
        chopper.testReleaseOffscreenWait();
        chopper.onTouchResponse(player, new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
        chopper.update(0, player);
        assertTrue(player.isControlLocked(), "capture precondition");

        // loc_64DC marks every non-Start button held in Ctrl_1 before the first LevelLoop
        // poll (sonic3k.asm:7905-7911), so that frame reports no press edge. Spend it neutral.
        fixture.stepFrame(false, false, false, false, false);
        // Ctrl_1 presses are R, L, none, R, none, R. Only the first three presses change direction.
        for (int held : new int[] {8, 12, 4, 12, 4, 12}) {
            fixture.stepFrame(false, false, (held & 4) != 0, (held & 8) != 0, false);
        }
        assertTrue(player.isControlLocked(), "releasing the overlapping R is not a new L press");
        for (int held : new int[] {8, 4, 8, 4}) {
            fixture.stepFrame(false, false, (held & 4) != 0, (held & 8) != 0, false);
        }
        assertFalse(player.isControlLocked(), "the sixth changed press releases the player");
        assertEquals("RELEASED", readState(chopper));
    }

    @Test
    public void mainOnlyCaptureLocksControlsAndRepublishesOnlyLeftRight() throws Exception {
        MegaChopperBadnikInstance megaChopper = capturingChopper();
        TestablePlayableSprite player = mainPlayer();
        player.setLogicalInputState(false, true, false, true, true, true);

        megaChopper.onTouchResponse(player, new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
        megaChopper.update(0, player);

        // MegaChopper_CheckCapture: clr.w (Ctrl_1_logical).w / st (Ctrl_1_locked).w
        // when collision_property is exactly 1 (sonic3k.asm:184524-184528).
        assertEquals("CARRY", readState(megaChopper));
        assertTrue(player.isControlLocked());
        assertEquals(0, player.getLogicalInputState());
        assertEquals(0, player.getForcedInputMask());

        // MegaChopper_CarryFollowPlayer: Ctrl_1 & $8C8C -> Ctrl_1_logical, so
        // the next player pass sees left/right only; down, up and A/B/C drop out
        // (sonic3k.asm:184449-184453).
        player.recordFollowerHistoryForTick();
        int recordedInput = player.getInputHistory(0);
        player.setDirectionalInputPressed(true, true, true, false);
        player.setJumpInputPressed(true, true);
        megaChopper.update(1, player);

        assertEquals("CARRY", readState(megaChopper));
        assertEquals(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT, player.getForcedInputMask());
        assertEquals(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT,
                player.getLogicalInputState(), "late native Ctrl_1_logical write is live immediately");
        assertEquals(recordedInput, player.getInputHistory(0),
                "Sonic_RecordPos precedes this object's late logical write");

        player.setDirectionalInputPressed(false, true, false, false);
        megaChopper.update(2, player);
        assertEquals(0, player.getForcedInputMask(),
                "a pass with no left/right held publishes an empty logical word");
        assertEquals(0, player.getLogicalInputState());
    }

    @Test
    public void bothDirectionsSurviveObjectThenProductionPlayerPassAndRewind() throws Exception {
        var gameplay = TestEnvironment.activeGameplayMode();
        var sprites = GameServices.sprites();
        var level = org.mockito.Mockito.mock(com.openggf.level.LevelManager.class);
        gameplay.attachLevelManagers(new com.openggf.level.WaterSystem(), new com.openggf.level.ParallaxManager(),
                org.mockito.Mockito.mock(com.openggf.physics.TerrainCollisionManager.class),
                org.mockito.Mockito.mock(com.openggf.physics.CollisionSystem.class), sprites, level);
        GameServices.camera().setMaxX((short) 0x4000);
        GameServices.camera().setMaxY((short) 0x2000);
        GameServices.camera().setMaxYTarget((short) 0x2000);
        var player = new com.openggf.sprites.playable.Sonic("sonic", (short) 0x200, (short) 0x180);
        player.setCentreX((short) 0x200);
        player.setCentreY((short) 0x180);
        player.setRingCount(10);
        GameServices.camera().setFocusedSprite(player);
        sprites.addSprite(player);
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        MegaChopperBadnikInstance chopper = capturingChopper();
        chopper.onTouchResponse(player, new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
        chopper.update(0, player);
        player.recordFollowerHistoryForTick();
        int oldHistory = player.getInputHistory(0);
        player.endOfTick(); // preceding player slot completed before this late object write
        player.setDirectionalInputPressed(false, true, true, true);
        chopper.update(1, player);
        assertEquals(oldHistory, player.getInputHistory(0));
        assertEquals("CARRY", readState(chopper));
        assertEquals(12, player.getLogicalInputState());
        var snapshot = player.captureRewindState();
        for (int replay = 0; replay < 2; replay++) {
            if (replay != 0) player.restoreRewindState(snapshot);
            var input = new com.openggf.control.InputHandler();
            input.setLogicalOverride(com.openggf.control.LogicalInputSnapshot.ofPlayers(
                    com.openggf.control.PlayerInputState.of(0, 0, 0, 0, false, false),
                    com.openggf.control.PlayerInputState.neutral()));
            sprites.update(input);
            assertEquals(0, player.getXSpeed(), "native Sonic_ChgJumpDir executes left then right");
            assertEquals(12, player.getLogicalInputState());
            assertEquals(12, player.getInputHistory(0));
            Field rawLeft = com.openggf.sprites.playable.AbstractPlayableSprite.class.getDeclaredField("leftInputPressed");
            rawLeft.setAccessible(true);
            assertFalse(rawLeft.getBoolean(player), "raw controller is independent of the retained logical word");
            assertTrue(player.isControlLocked());
        }
        player.setForceInputRight(true);
        sprites.update(new com.openggf.control.InputHandler());
        assertTrue(player.getXSpeed() > 0, "legacy deliberate forced-right still overrides left");
    }

    @Test
    public void releaseClearsTheMainControlLock() throws Exception {
        MegaChopperBadnikInstance megaChopper = capturingChopper();
        TestablePlayableSprite player = mainPlayer();
        megaChopper.onTouchResponse(player, new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
        megaChopper.update(0, player);
        player.setDirectionalInputPressed(false, false, false, true);
        megaChopper.update(1, player);
        assertTrue(player.isControlLocked());

        // anim 2 (roll) releases; MegaChopper_ReleasePlayer clears
        // Ctrl_1_locked when $38 bit 2 is set (sonic3k.asm:184441-184446, 184486-184489).
        player.setAnimationId(Sonic3kAnimationIds.ROLL.id());
        megaChopper.update(2, player);

        assertEquals("RELEASED", readState(megaChopper));
        assertFalse(player.isControlLocked());
        assertEquals(0, player.getForcedInputMask());
    }

    @Test
    void foreignPoseNineAllowsCaptureAndSemanticRollReleases() throws Exception {
        var chopper = capturingChopper();
        var player = mainPlayer();
        player.setAnimationProfile(new ScriptedVelocityAnimationProfile().setSpindashAnimId(2));
        player.setAnimationId(9);
        touch(chopper, player);
        chopper.update(0, player);
        assertEquals("CARRY", readState(chopper));

        chopper.update(1, player);
        assertTrue(player.isControlLocked());

        player.setRolling(true);
        player.setAnimationId(3);
        chopper.update(2, player);
        assertEquals("RELEASED", readState(chopper));
        assertFalse(player.isControlLocked());
    }

    @Test
    public void controlLockLatchSurvivesRewindAndForwardReplay() throws Exception {
        MegaChopperBadnikInstance megaChopper = capturingChopper();
        TestablePlayableSprite player = mainPlayer();
        megaChopper.onTouchResponse(player, new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
        megaChopper.update(0, player);
        com.openggf.game.rewind.identity.RewindIdentityTable identities =
                new com.openggf.game.rewind.identity.RewindIdentityTable();
        identities.registerPlayer(player, com.openggf.game.rewind.identity.PlayerRefId.mainPlayer());
        com.openggf.game.rewind.schema.RewindCaptureContext context =
                com.openggf.game.rewind.schema.RewindCaptureContext.withIdentityTable(identities);
        var registry = new com.openggf.game.rewind.RewindRegistry();
        registry.register(new com.openggf.game.rewind.RewindSnapshottable<com.openggf.level.objects.PerObjectRewindSnapshot>() {
            @Override public String key() { return "chopper"; }
            @Override public com.openggf.level.objects.PerObjectRewindSnapshot capture() {
                return megaChopper.captureRewindState(context);
            }
            @Override public void restore(com.openggf.level.objects.PerObjectRewindSnapshot snapshot) {
                megaChopper.restoreRewindState(snapshot, context);
            }
        });
        registry.register(new com.openggf.game.rewind.RewindSnapshottable<com.openggf.level.objects.PerObjectRewindSnapshot>() {
            @Override public String key() { return "player"; }
            @Override public com.openggf.level.objects.PerObjectRewindSnapshot capture() {
                return player.captureRewindState();
            }
            @Override public void restore(com.openggf.level.objects.PerObjectRewindSnapshot snapshot) {
                player.restoreRewindState(snapshot);
            }
        });
        var carrying = registry.capture();

        for (int cycle = 0; cycle < 2; cycle++) {
            if (cycle != 0) {
                registry.restore(carrying);
                assertTrue(player.isControlLocked());
            }
            player.setDirectionalInputPressed(false, true, false, true);
            megaChopper.update(1, player);
            assertEquals("CARRY", readState(megaChopper));
            assertEquals(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT,
                    player.getForcedInputMask(), "restored $38 bit 2 still republishes Ctrl_1 & $8C8C");
            assertEquals(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT,
                    player.getLogicalInputState());

            player.setAnimationId(Sonic3kAnimationIds.ROLL.id());
            megaChopper.update(2, player);
            assertEquals("RELEASED", readState(megaChopper));
            assertFalse(player.isControlLocked(), "restored latch still owns the Ctrl_1_locked release");
            assertEquals(0, player.getForcedInputMask());
        }
    }

    @Test
    public void simultaneousTouchCapturesMainWithoutLockingControls() throws Exception {
        MegaChopperBadnikInstance megaChopper = capturingChopper();
        TestablePlayableSprite main = mainPlayer();

        megaChopper.onTouchResponse(main, new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
        // Player_2 touched in the same Touch_Special pass: collision_property 3.
        writeIntField(megaChopper, "pendingCollisionProperty", 3);
        megaChopper.update(0, main);

        // collision_property 3 selects Player_1 but skips the cmpi.w #1,d2 lock
        // arm (sonic3k.asm:184524-184530).
        assertEquals("CARRY", readState(megaChopper));
        assertFalse(main.isControlLocked());
        main.setDirectionalInputPressed(false, false, true, false);
        megaChopper.update(1, main);
        assertEquals(0, main.getForcedInputMask());
    }

    @Test
    public void visualReleaseDropsOnlyAcquiredChannelsAndPreservesNativeCarry() throws Exception {
        var chopper = capturingChopper();
        var player = spy(mainPlayer());
        var unrelated = spy(new TestablePlayableSprite("tails", (short) 0x200, (short) 0x180));
        GameServices.camera().setFocusedSprite(player);
        unrelated.setControlLocked(true);
        unrelated.setForcedInputMask(TestablePlayableSprite.INPUT_DOWN);
        touch(chopper, player);
        chopper.update(0, player);
        player.setDirectionalInputPressed(false, false, true, false);
        chopper.update(1, player);
        assertEquals(TestablePlayableSprite.INPUT_LEFT, player.getForcedInputMask());
        player.setForcedJumpPress(true);
        var nativeBefore = nativeScalars(chopper);
        int logicalBefore = player.getLogicalInputState();
        clearInvocations(player, unrelated);

        chopper.releasePlayersForVisualDirection();

        verify(player).setForcedInputMask(0);
        verify(player).setControlLocked(false);
        verify(player, never()).clearForcedInputMask();
        verify(player, never()).clearLogicalInputState();
        verifyNoInteractions(unrelated);
        assertTrue(player.isForcedJumpPress(), "visual release cannot reset another input latch");
        assertEquals(logicalBefore, player.getLogicalInputState());
        assertEquals(nativeBefore, nativeScalars(chopper));
        assertSame(player, readField(chopper, "capturedPlayer"));
        assertEquals(true, readField(chopper, "mainControlsLocked"));
        assertTrue(unrelated.isControlLocked());
        assertEquals(TestablePlayableSprite.INPUT_DOWN, unrelated.getForcedInputMask());
        clearInvocations(player, unrelated);
        chopper.releasePlayersForVisualDirection();
        verifyNoInteractions(player, unrelated);
    }

    @Test
    public void sidekickAndSimultaneousSelectorsDoNotOwnPreexistingControls() throws Exception {
        for (int selector : List.of(2, 3)) {
            var chopper = capturingChopper();
            var main = spy(mainPlayer());
            var sidekick = spy(new TestablePlayableSprite("tails", (short) 0x200, (short) 0x180));
            sidekick.setRingCount(10);
            GameServices.camera().setFocusedSprite(main);
            chopper.setServices(new RecordingServices() {
                @Override public com.openggf.camera.Camera camera() { return GameServices.camera(); }
            });
            var selected = selector == 2 ? sidekick : main;
            selected.setControlLocked(true);
            selected.setForcedInputMask(TestablePlayableSprite.INPUT_DOWN);
            if (selector == 3) touch(chopper, main);
            touch(chopper, sidekick);
            chopper.update(0, main);
            assertEquals("CARRY", readState(chopper));
            assertSame(selected, readField(chopper, "capturedPlayer"));
            assertEquals(false, readField(chopper, "mainControlsLocked"));
            var nativeBefore = nativeScalars(chopper);
            clearInvocations(main, sidekick);

            chopper.releasePlayersForVisualDirection();
            chopper.releasePlayersForVisualDirection();

            verifyNoInteractions(main, sidekick);
            assertEquals(nativeBefore, nativeScalars(chopper));
            assertTrue(selected.isControlLocked());
            assertEquals(TestablePlayableSprite.INPUT_DOWN, selected.getForcedInputMask());
            clearInvocations(main, sidekick);
            chopper.onUnload();
            verifyNoInteractions(main, sidekick);
            assertNull(readField(chopper, "capturedPlayer"));
            assertEquals(nativeBefore, nativeScalars(chopper));
        }
    }

    @Test
    public void resumedForcedInputDoesNotReacquireSomebodyElsesControlLock() throws Exception {
        var chopper = capturingChopper();
        var player = spy(mainPlayer());
        GameServices.camera().setFocusedSprite(player);
        touch(chopper, player);
        chopper.update(0, player);
        player.setDirectionalInputPressed(false, false, true, false);
        chopper.update(1, player);
        chopper.releasePlayersForVisualDirection();
        assertEquals(true, readField(chopper, "mainControlsLocked"));

        // Free resumes CARRY. Only its existing forced-mask writer runs again.
        player.setControlLocked(true); // A different owner acquired the lock.
        player.setDirectionalInputPressed(false, false, false, true);
        chopper.update(2, player);
        assertEquals(TestablePlayableSprite.INPUT_RIGHT, player.getForcedInputMask());
        var nativeBefore = nativeScalars(chopper);
        clearInvocations(player);
        chopper.releasePlayersForVisualDirection();
        verify(player).setForcedInputMask(0);
        verify(player, never()).setControlLocked(anyBoolean());
        assertTrue(player.isControlLocked());
        assertEquals(nativeBefore, nativeScalars(chopper));
        clearInvocations(player);
        chopper.releasePlayersForVisualDirection();
        verifyNoInteractions(player);
    }

    @Test
    public void nativeZeroPublicationAndNativeReleaseRelinquishTheirMetadata() throws Exception {
        var chopper = capturingChopper();
        var player = spy(mainPlayer());
        GameServices.camera().setFocusedSprite(player);
        touch(chopper, player);
        chopper.update(0, player);
        player.setDirectionalInputPressed(false, false, true, false);
        chopper.update(1, player);
        player.setDirectionalInputPressed(false, false, false, false);
        chopper.update(2, player);
        player.setForcedInputMask(TestablePlayableSprite.INPUT_DOWN);
        clearInvocations(player);
        chopper.releasePlayersForVisualDirection();
        verify(player).setControlLocked(false);
        verify(player, never()).setForcedInputMask(anyInt());
        assertEquals(TestablePlayableSprite.INPUT_DOWN, player.getForcedInputMask());

        player.setAnimationId(Sonic3kAnimationIds.ROLL.id());
        chopper.update(3, player);
        assertEquals("RELEASED", readState(chopper));
        assertEquals(false, readField(chopper, "mainControlsLocked"));
        assertNull(readField(chopper, "capturedPlayer"));
        assertFalse(player.isControlLocked());
        assertEquals(0, player.getForcedInputMask());
        player.setControlLocked(true);
        player.setForcedInputMask(TestablePlayableSprite.INPUT_UP);
        clearInvocations(player);
        chopper.releasePlayersForVisualDirection();
        verifyNoInteractions(player);
    }

    @Test
    public void neverAcquiredAndNativeUnloadKeepTheirDistinctContracts() throws Exception {
        var chopper = capturingChopper();
        var player = spy(mainPlayer());
        GameServices.camera().setFocusedSprite(player);
        player.setControlLocked(true);
        player.setForcedInputMask(TestablePlayableSprite.INPUT_DOWN);
        clearInvocations(player);
        chopper.releasePlayersForVisualDirection();
        verifyNoInteractions(player);
        touch(chopper, player);
        chopper.update(0, player);
        player.setDirectionalInputPressed(false, false, true, false);
        chopper.update(1, player);
        var beforeUnload = nativeScalars(chopper);
        chopper.onUnload();
        assertNull(readField(chopper, "capturedPlayer"));
        assertEquals(false, readField(chopper, "mainControlsLocked"));
        assertEquals("CARRY", readState(chopper), "native unload does not start released flight");
        var expected = new java.util.LinkedHashMap<>(beforeUnload);
        expected.put("MegaChopperBadnikInstance.mainControlsLocked", false);
        assertEquals(expected, nativeScalars(chopper));
        assertFalse(player.isControlLocked());
        assertEquals(0, player.getForcedInputMask());
        clearInvocations(player);
        chopper.releasePlayersForVisualDirection();
        verifyNoInteractions(player);
    }

    @Test
    public void freshIdentityRestoreDistinguishesBothChannelsBeforeDuringAndAfterOwnershipTwice() throws Exception {
        var source = capturingChopper();
        var original = spy(mainPlayer());
        GameServices.camera().setFocusedSprite(original);
        var captureContext = playerContext(original);
        var before = source.captureRewindState(captureContext);
        touch(source, original);
        source.update(0, original);
        var controlOnly = source.captureRewindState(captureContext);
        original.setDirectionalInputPressed(false, false, true, false);
        source.update(1, original);
        var both = source.captureRewindState(captureContext);
        var nativeCarrying = nativeScalars(source);
        source.releasePlayersForVisualDirection();
        var neither = source.captureRewindState(captureContext);
        original.setDirectionalInputPressed(false, false, false, true);
        source.update(2, original);
        var forcedOnly = source.captureRewindState(captureContext);
        var nativeResumed = nativeScalars(source);
        original.setAnimationId(Sonic3kAnimationIds.ROLL.id());
        source.update(3, original);
        var nativeReleased = source.captureRewindState(captureContext);
        record Phase(com.openggf.level.objects.PerObjectRewindSnapshot snapshot,
                boolean controlLock, boolean forcedInput, boolean carrying) {}
        var phases = List.of(new Phase(before, false, false, false),
                new Phase(controlOnly, true, false, true), new Phase(both, true, true, true),
                new Phase(neither, false, false, true), new Phase(forcedOnly, false, true, true),
                new Phase(nativeReleased, false, false, false));

        for (int replay = 0; replay < 2; replay++) {
            for (var phase : phases) {
                var restored = capturingChopper();
                var replacement = spy(new TestablePlayableSprite("sonic", (short) 0x200, (short) 0x180));
                var unrelated = spy(new TestablePlayableSprite("tails", (short) 0x200, (short) 0x180));
                replacement.setRingCount(10);
                replacement.setControlLocked(true);
                replacement.setForcedInputMask(TestablePlayableSprite.INPUT_DOWN);
                var restoreContext = playerContext(replacement);
                restored.restoreRewindState(phase.snapshot(), restoreContext);
                assertSame(phase.carrying() ? replacement : null,
                        readField(restored, "capturedPlayer"));
                var nativeBefore = nativeScalars(restored);
                clearInvocations(original, replacement, unrelated);
                restored.releasePlayersForVisualDirection();
                verify(replacement, times(phase.forcedInput() ? 1 : 0)).setForcedInputMask(0);
                verify(replacement, times(phase.controlLock() ? 1 : 0)).setControlLocked(false);
                verify(replacement, never()).clearForcedInputMask();
                verifyNoInteractions(original, unrelated);
                assertEquals(nativeBefore, nativeScalars(restored));
                assertEquals(!phase.controlLock(), replacement.isControlLocked());
                assertEquals(phase.forcedInput() ? 0 : TestablePlayableSprite.INPUT_DOWN,
                        replacement.getForcedInputMask());
                clearInvocations(replacement);
                restored.releasePlayersForVisualDirection();
                verifyNoInteractions(replacement);
            }
            var replayed = capturingChopper();
            var replacement = spy(new TestablePlayableSprite("sonic", (short) 0x200, (short) 0x180));
            replacement.setRingCount(10);
            GameServices.camera().setFocusedSprite(replacement);
            replayed.restoreRewindState(before, playerContext(replacement));
            touch(replayed, replacement);
            replayed.update(0, replacement);
            replacement.setDirectionalInputPressed(false, false, true, false);
            replayed.update(1, replacement);
            assertEquals(nativeCarrying, nativeScalars(replayed));
            assertTrue(replacement.isControlLocked());
            assertEquals(TestablePlayableSprite.INPUT_LEFT, replacement.getForcedInputMask());
            replayed.releasePlayersForVisualDirection();
            replacement.setControlLocked(true);
            replacement.setDirectionalInputPressed(false, false, false, true);
            replayed.update(2, replacement);
            assertEquals(nativeResumed, nativeScalars(replayed));
            clearInvocations(replacement);
            replayed.releasePlayersForVisualDirection();
            verify(replacement).setForcedInputMask(0);
            verify(replacement, never()).setControlLocked(anyBoolean());
            replacement.setAnimationId(Sonic3kAnimationIds.ROLL.id());
            replayed.update(3, replacement);
            assertEquals("RELEASED", readState(replayed));
            assertFalse(replacement.isControlLocked());
            assertEquals(0, replacement.getForcedInputMask());
        }
    }

    private static com.openggf.game.rewind.schema.RewindCaptureContext playerContext(TestablePlayableSprite player) {
        var identities = new com.openggf.game.rewind.identity.RewindIdentityTable();
        identities.registerPlayer(player, com.openggf.game.rewind.identity.PlayerRefId.mainPlayer());
        return com.openggf.game.rewind.schema.RewindCaptureContext.withIdentityTable(identities);
    }

    private static void touch(MegaChopperBadnikInstance chopper, TestablePlayableSprite player) {
        chopper.onTouchResponse(player,
                new TouchResponseResult(0x17, 0x20, 0x20, TouchCategory.SPECIAL), 0);
    }

    private static Object readField(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static java.util.Map<String, Object> nativeScalars(Object target) throws Exception {
        var state = new java.util.LinkedHashMap<String, Object>();
        for (Class<?> type = target.getClass(); type != Object.class; type = type.getSuperclass()) {
            for (var field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                if (!field.getType().isPrimitive() && !field.getType().isEnum()) continue;
                field.setAccessible(true);
                state.put(type.getSimpleName() + "." + field.getName(), field.get(target));
            }
        }
        return state;
    }

    private MegaChopperBadnikInstance capturingChopper() {
        MegaChopperBadnikInstance megaChopper = new MegaChopperBadnikInstance(
                new ObjectSpawn(0x208, 0x180, Sonic3kObjectIds.MEGA_CHOPPER, 0, 0, false, 0));
        megaChopper.setServices(new RecordingServices());
        megaChopper.testReleaseOffscreenWait();
        return megaChopper;
    }

    private static TestablePlayableSprite mainPlayer() {
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0x200, (short) 0x180);
        player.setRingCount(10);
        GameServices.camera().setFocusedSprite(player);
        return player;
    }

    @Test
    public void nativeP2CollisionFallbackUsesObjectPlayerQueryWhenRawSidekickListIsEmpty() throws Exception {
        TestablePlayableSprite nativeP2 = new TestablePlayableSprite("tails", (short) 0x210, (short) 0x180);
        nativeP2.setRingCount(3);
        MegaChopperBadnikInstance megaChopper = new MegaChopperBadnikInstance(
                new ObjectSpawn(0x210, 0x180, Sonic3kObjectIds.MEGA_CHOPPER, 0, 0, false, 0));
        megaChopper.setServices(new QueryOnlyPlayerServices(null, List.of(nativeP2), List.of()));

        // Obj_MegaChopper (sonic3k.asm:184325-184326) begins with its offscreen-wait call,
        // so no routine runs until Render_Sprites has drawn the placeholder. These
        // cases exercise post-Init behaviour directly, so release the gate here as
        // production does once render_flags bit 7 is set.
        megaChopper.testReleaseOffscreenWait();

        writeIntField(megaChopper, "pendingCollisionProperty", 2);
        megaChopper.update(0, new TestablePlayableSprite("sonic", (short) 0x300, (short) 0x180));

        assertEquals("CARRY", readState(megaChopper),
                "MegaChopper native P2 fallback should resolve through ObjectPlayerQuery");
        assertFalse(nativeP2.isControlLocked(),
                "only collision_property 1 writes Ctrl_1_locked (sonic3k.asm:184431-184435)");

        assertFalse(nativeP2.isControlLocked(), "only P1-alone capture locks controls");
        nativeP2.setCentreX((short) 0x220);
        nativeP2.setCentreY((short) 0x184);
        megaChopper.update(1, new TestablePlayableSprite("sonic", (short) 0x300, (short) 0x180));

        assertEquals(0x220, megaChopper.getX(),
                "Captured native P2 should drive carry follow even when raw sidekicks() is empty");
        assertEquals(0x184, megaChopper.getY());
    }

    private static String readState(MegaChopperBadnikInstance megaChopper) throws Exception {
        Field field = MegaChopperBadnikInstance.class.getDeclaredField("state");
        field.setAccessible(true);
        return String.valueOf(field.get(megaChopper));
    }

    private static void writeIntField(MegaChopperBadnikInstance megaChopper, String fieldName, int value)
            throws Exception {
        Field field = MegaChopperBadnikInstance.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setInt(megaChopper, value);
    }

    private static class RecordingServices extends StubObjectServices {
        private final List<Integer> playedSfx = new ArrayList<>();

        private RecordingServices() {
            withPlayerQuery(new ObjectPlayerQuery(() -> null, List::of));
        }

        @Override
        public void playSfx(int soundId) {
            playedSfx.add(soundId);
        }
    }

    private static final class QueryOnlyPlayerServices extends RecordingServices {
        private final TestablePlayableSprite main;
        private final List<? extends TestablePlayableSprite> queriedSidekicks;
        private final List<com.openggf.game.PlayableEntity> rawSidekicks;

        private QueryOnlyPlayerServices(TestablePlayableSprite main,
                List<? extends TestablePlayableSprite> queriedSidekicks,
                List<com.openggf.game.PlayableEntity> rawSidekicks) {
            this.main = main;
            this.queriedSidekicks = List.copyOf(queriedSidekicks);
            this.rawSidekicks = List.copyOf(rawSidekicks);
        }

        @Override
        public ObjectPlayerQuery playerQuery() {
            return new ObjectPlayerQuery(() -> main, () -> queriedSidekicks);
        }

        @Override
        public List<com.openggf.game.PlayableEntity> sidekicks() {
            return rawSidekicks;
        }
    }
}


