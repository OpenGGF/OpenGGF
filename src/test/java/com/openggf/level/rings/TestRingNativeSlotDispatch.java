package com.openggf.level.rings;

import com.openggf.camera.Camera;
import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.game.GameServices;
import com.openggf.game.LevelGamestate;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ShieldType;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.rewind.snapshot.RingSnapshot;
import com.openggf.game.sonic1.objects.badniks.Sonic1YadrinBadnikInstance;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.IczHarmfulIceObjectInstance;
import com.openggf.game.soniccd.zones.wwz.WwzPlayerProfile;
import com.openggf.graphics.*;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.level.objects.*;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.NativeCompetitionRuntimeFixture;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.level.objects.NativeSpriteSubmissionAccess.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real slot walk + numeric DisplaySprite queue; independent native motion/animation edges. */
class TestRingNativeSlotDispatch {
    private static final int BASE = 300;
    private GraphicsManager graphics;
    private LevelManager level;
    private ObjectManager objects;
    private TestObjectServices services;
    private RingManager rings;
    private AudioManager audio;
    private Sonic player;
    private final AtomicInteger levelClock = new AtomicInteger(100);

    @BeforeEach void setup() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var ledger = new LevelGamestate();
        GameServices.level().resetLevelGamestate(ledger);
        graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
        level = mock(LevelManager.class);
        when(level.getLevelGamestate()).thenReturn(ledger);
        when(level.getFrameCounter()).thenAnswer(ignored -> levelClock.get());
        Camera camera = mock(Camera.class);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.getMaxY()).thenReturn((short) 1024);
        services = new TestObjectServices() {
            @Override public void spawnLostRings(PlayableEntity target, int clock) {
                rings.spawnLostRings((AbstractPlayableSprite) target, target.getRingCount(), clock);
            }
        }.withLevelManager(level).withCamera(camera)
                .withGraphicsManager(graphics).withGameModule(GameServices.currentOrBootstrapGameModule());
        objects = new ObjectManager(List.of(), new EmptyRegistry(), 0, null, null, graphics, camera, services);
        when(level.getObjectManager()).thenReturn(objects);
        audio = mock(AudioManager.class);
        rings = new RingManager(List.of(new RingSpawn(144, 64)), sheet(), level, null, audio);
        when(level.getRingManager()).thenReturn(rings);
        rings.ensurePatternsCached(graphics, BASE);
        rings.reset(0);
        player = new Sonic("sonic", (short) 0, (short) 0);
        NativePositionOps.writeXPosResetSubpixel(player, 128);
        NativePositionOps.writeYPosResetSubpixel(player, 64);
        player.giveShield(ShieldType.LIGHTNING);
    }

    @AfterEach void cleanup() { TestEnvironment.resetAll(); }

    @Test void lightningRingAdmissionUsesTheOrdinarySlotsBeyondThirtyTwoAndRewinds() {
        var placements = java.util.stream.IntStream.range(0, 36)
                .mapToObj(i -> new RingSpawn(144 + i, 64)).toList();
        rings = new RingManager(placements, sheet(), level, null, audio);
        when(level.getRingManager()).thenReturn(rings);
        rings.reset(0);
        var registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        registry.register(rings);
        registerRewind(objects, registry);
        var before = registry.capture();
        for (int pass = 0; pass < placements.size(); pass++) {
            rings.attractStageRings(player);
            rings.assignPendingAttractedRingSlots();
            assertEquals(pass + 1, rings.capture().attractedRings().length);
        }
        var attracted = rings.capture();
        assertEquals(36, attracted.attractedRings().length);
        assertEquals(36, java.util.Arrays.stream(attracted.attractedRings())
                .mapToInt(RingSnapshot.AttractedRingEntry::objectSlotIndex)
                .filter(slot -> slot >= 0).distinct().count());
        var after = registry.capture();
        registry.restore(before);
        assertEquals(0, rings.capture().attractedRings().length);
        registry.restore(after);
        assertArrayEquals(attracted.attractedRings(), rings.capture().attractedRings());
    }

    @Test void lightningPlacementScanTreatsThePlayerEdgeAsAnUnsignedWord() {
        NativePositionOps.writeYPosResetSubpixel(player, 0x3F);
        rings.attractStageRings(player);
        assertEquals(0, rings.capture().attractedRings().length, "the wrapped lower edge misses Y=64");

        NativePositionOps.writeYPosResetSubpixel(player, 0x40);
        rings.attractStageRings(player);
        assertEquals(1, rings.capture().attractedRings().length, "the unwrapped scan finds the same ring");
    }

    @Test void liveAttractionSurvivesActPlacementWithoutRepeatingTheCompletedSlotWalk() {
        rings.attractStageRings(player);
        rings.assignPendingAttractedRingSlots();
        step();
        var before = rings.capture().attractedRings()[0];
        int slot = before.objectSlotIndex();
        assertTrue(slot >= 0);
        assertNotEquals(0, before.xSub());

        RingManager previous = rings;
        objects.reset(0);
        rings = new RingManager(List.of(), sheet(), level, null, audio);
        when(level.getRingManager()).thenReturn(rings);
        rings.inheritAttractedRings(previous, SeamlessLevelTransitionRequest.builder(
                        SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .objectSurvivalPolicy(SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.ALL_LIVE_SST)
                .romWorldObjectOffsetRange(slot, slot + 1).playerOffset(-32, 16).build());
        rings.initializeActPlacement(0);
        assertTrue(rings.reservesNativeSlot(slot));
        assertFalse(objects.reserveDynamicSlot(slot));
        var carried = rings.capture().attractedRings()[0];
        assertEquals(before.x() - 32, carried.x());
        assertEquals(before.y() + 16, carried.y());
        assertEquals(before.xSub(), carried.xSub());
        assertEquals(before.xVel(), carried.xVel());
        rings.update(0, player, 101, false);
        assertEquals(carried, rings.capture().attractedRings()[0]);

        RewindRegistry registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        registry.register(rings);
        registerRewind(objects, registry);
        var snapshot = registry.capture();
        nextClock();
        step();
        var advanced = rings.capture().attractedRings()[0];
        assertNotEquals(carried, advanced);
        assertEquals(List.of(new Admission(slot, 2)), admissions(objects));
        registry.restore(snapshot);
        step();
        assertEquals(advanced, rings.capture().attractedRings()[0]);
        rings.reset(0);
        assertEquals(0, rings.capture().attractedRings().length);
        assertTrue(objects.reserveDynamicSlot(slot));
    }

    @Test void retainedSparkleOutsideTheOffsetRangeKeepsItsPositionAndClock() {
        restoreRings(attracted(0, 9, 144, true, 5, 4, 1));
        var before = rings.capture().attractedRings();
        objects.reset(0);
        var next = new RingManager(List.of(), sheet(), level, null, audio);
        next.inheritAttractedRings(rings, SeamlessLevelTransitionRequest.builder(
                        SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .playerOffset(10, 10).build());
        assertEquals(0, next.capture().attractedRings().length);
        next.inheritAttractedRings(rings, SeamlessLevelTransitionRequest.builder(
                        SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL)
                .objectSurvivalPolicy(SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.ALL_LIVE_SST)
                .romWorldObjectOffsetRange(4, 9).playerOffset(10, 10).build());
        assertArrayEquals(before, next.capture().attractedRings());
    }

    @Test void retainedAttractedRingMissClearsFractionOnlyDuringAnAdmittedTouchPass() {
        GameServices.sprites().addSprite(player);
        restoreRings(attracted(0, 9, 300, false, 0, 0, 0));
        rings.prepareAttractedRingTouchSnapshot();
        ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, 0xFD00);
        rings.collectAttractedRing(player, 100);
        assertEquals(0, ObjectManagerInternalAccess.sineCosineInputFraction(objects));
        assertFalse(rings.capture().attractedRings()[0].collected());
        assertEquals(0, player.getRingCount());

        ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, 0xFD00);
        player.setObjectControlled(true);
        rings.collectAttractedRing(player, 100);
        assertEquals(0xFD00, ObjectManagerInternalAccess.sineCosineInputFraction(objects),
                "object control returns before Touch_Width");
    }

    @Test void pendingDeadPlayerAwardWaitsForItsVisitedNativeSlot() {
        assertPendingAwardWaitsForItsNativeSlot(true);
    }

    @Test void pendingLivePlayerAwardWaitsForItsVisitedNativeSlot() {
        assertPendingAwardWaitsForItsNativeSlot(false);
    }

    private void assertPendingAwardWaitsForItsNativeSlot(boolean dead) {
        restoreRings(new RingSnapshot.AttractedRingEntry(true, 0, 144, 64,
                0, 0, 0, 0, 0, 9, true, -1, 2, 3, 0));
        player.setDead(dead);
        int before = player.getRingCount();
        var pending = rings.capture().attractedRings()[0];
        assertEquals(2, rings.resolveNativeSlot(9).bucket(), "touch retains the old spin priority");
        final Probe[] cutoff = new Probe[1];
        cutoff[0] = add(4, () -> objects.overrideRemainingObjectLoopSlots(cutoff[0], 0));

        step();
        rings.update(0, player, 101, false);
        rings.update(0, player, 101, false);
        assertEquals(before, player.getRingCount(), "a truncated native walk cannot late-award its tail");
        assertEquals(pending, rings.capture().attractedRings()[0]);
        assertEquals(List.of(), admissions(objects));
        verifyNoInteractions(audio);

        objects.removeDynamicObject(cutoff[0]);
        nextClock();
        step();
        assertEquals(before + 1, player.getRingCount(), "the actual ring invocation owns GiveRing");
        assertEquals(102, rings.capture().attractedRings()[0].sparkleStartFrame());
        assertEquals(List.of(new Admission(9, 1)), admissions(objects));
        rings.update(0, player, 102, false);
        assertEquals(before + 1, player.getRingCount(), "the late phase cannot repeat the same award");
        verify(audio, times(1)).playSecondarySfx(GameSound.RING);
        verifyNoMoreInteractions(audio);
    }

    @Test void deadPlayerStillAllowsFlyingAndSparklingNativeSlotsToExecuteAndRewind() {
        restoreRings(attracted(0, 6, 144, false, 0, 0, 0),
                attracted(1, 9, 160, true, 6, 0, 3));
        player.setDead(true);
        RewindRegistry registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        registry.register(rings);
        registerRewind(objects, registry);
        var before = registry.capture();

        step();
        var moved = rings.capture().attractedRings();
        assertEquals(-0xC0, moved[0].xVel(), "loc_1A88C moves toward P1 even while P1 is dead");
        assertEquals(143, moved[0].x());
        assertEquals(4, moved[1].sparkleAnimationFrame(), "$FC still executes in the dead-player pass");
        assertEquals(List.of(new Admission(6, 2), new Admission(9, 1)), admissions(objects));
        var firstPicture = draw();
        assertEquals(2, firstPicture.tiles().size());

        nextClock(); step();
        var forward = registry.capture();
        var forwardRings = rings.capture().attractedRings();
        var forwardCalls = admissions(objects);
        var forwardPicture = draw();
        assertEquals(1, forwardRings.length, "loc_1A934 deletes on the following actual SST invocation");
        assertEquals(1, objects.getAllocatedSlotCount());
        assertEquals(List.of(new Admission(6, 2)), forwardCalls);
        assertEquals(1, forwardPicture.tiles().size());

        registry.restore(before);
        levelClock.set(100);
        step();
        assertArrayEquals(moved, rings.capture().attractedRings());
        assertEquals(firstPicture, draw());
        nextClock(); step();
        assertArrayEquals(forwardRings, rings.capture().attractedRings());
        assertEquals(forwardCalls, admissions(objects));
        assertEquals(forwardPicture, draw());
        var replayed = registry.capture();
        for (String key : List.of("rings", "object-manager", REWIND_KEY)) {
            var differences = RewindSnapshotDiff.diffKey(key, forward.get(key), replayed.get(key));
            assertTrue(differences.isEmpty(), key + ": " + differences);
        }
    }

    @Test void iceBreakReleasesOnlyTheRingsThatHaveYetToRun() {
        restoreRings(attracted(0, 6, 96, false, 0, 0, 0),
                attracted(1, 9, 80, false, 0, 0, 0));
        var ice = addBreakableIce(7);
        player.setInvulnerableFrames(10); // FixBugs=0 ignores flashing
        ice.onTouchResponse(player, ICE_TOUCH, 100);
        assertEquals(ShieldType.LIGHTNING, player.getShieldType());

        step();
        assertTrue(player.isHurt());
        var flying = rings.capture().attractedRings();
        assertEquals(1, flying.length);
        assertEquals(6, flying[0].objectSlotIndex());
        assertEquals(0x30, flying[0].xVel());
        var late = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        assertEquals(9, late.getSlotIndex());
        assertEquals(0x30, late.getXVelForTest());
        assertEquals(0x30, late.getYVelForTest());
        assertFalse(ice.isDestroyed(), "Go_Delete_Sprite retains the slot until its next invocation");
        assertEquals(0, ice.getCollisionFlags());
        assertEquals(12, objects.activeObjectsOfType(IczHarmfulIceObjectInstance.IceDebris.class).size());

        nextClock(); step();
        assertTrue(ice.isDestroyed());
        assertEquals(0, rings.capture().attractedRings().length);
        var early = objects.activeObjectsOfType(LostRingObjectInstance.class).stream()
                .filter(ring -> ring.getSlotIndex() == 6).findFirst().orElseThrow();
        assertEquals(0x60, early.getXVelForTest(), "the earlier ring gets another attraction step");
        assertEquals(0x60, early.getYVelForTest());
        assertEquals((96 << 8) + 0x30 + 0x60, early.getXSubpixelForTest());
        assertEquals((64 << 8) + 0x30 + 0x60, early.getYSubpixelForTest());
        assertEquals((80 << 8) + 0x30 + 0x30, late.getXSubpixelForTest());
        assertEquals((64 << 8) + 0x30 + 0x30, late.getYSubpixelForTest());
        assertEquals(0x48, late.getYVelForTest(), "only the later ring has started bouncing");
    }

    @ParameterizedTest
    @ValueSource(strings = {"cpu", "lead", "manual", "recording", "race"})
    void yadrinSpillsTheSharedRingsOnlyForPlayerHitsOrLegacyRuns(String mode) {
        player.removeShield();
        player.setRingCount(3);
        var tails = new Tails("tails", (short) 100, (short) 64);
        tails.setCpuControlled(true);
        services.withSidekicks(List.of(tails));
        if (mode.equals("manual")) {
            var cpu = new SidekickCpuController(tails, player);
            cpu.update(0);
            cpu.setController2Input(AbstractPlayableSprite.INPUT_RIGHT, AbstractPlayableSprite.INPUT_RIGHT);
            cpu.update(1);
            assertTrue(cpu.isUnderManualControl());
        } else if (mode.equals("recording")) {
            services.withWorldSession(services.worldSession());
            com.openggf.game.session.GameplayRunRouting.beginUserRecording(services.worldSession());
        } else if (mode.equals("race")) {
            services.withRunPolicy(com.openggf.game.session.GameplayRunPolicy.competition());
        }
        var yadrin = new Sonic1YadrinBadnikInstance(new ObjectSpawn(128, 64, 0x50, 0, 0, false, 0));
        yadrin.setServices(services);
        var victim = mode.equals("lead") ? player : tails;
        yadrin.onTouchResponse(victim, new TouchResponseResult(0x0C, 20, 16, TouchCategory.SPECIAL), 100);
        assertTrue(victim.isHurt());
        assertEquals(mode.equals("cpu") ? 3 : 0, player.getRingCount());
        assertEquals(mode.equals("cpu") ? 0 : 3, objects.activeObjectsOfType(LostRingObjectInstance.class).size());
    }

    @Test void wackyWorkbenchHurtsARinglessPartnerEvenDuringRecovery() {
        var tails = new Tails("tails", (short) 100, (short) 64);
        tails.setCpuControlled(true);
        tails.setInvulnerableFrames(10);
        WwzPlayerProfile.hurtPlayer(tails, 128);
        assertTrue(tails.isHurt());
        assertFalse(tails.getDead());
    }

    @Test void simultaneousIceTouchesSelectPlayerTwoAtDispatchEvenAfterRecreation() {
        var sidekick = new Sonic("sidekick", (short) 0, (short) 0);
        sidekick.setCpuControlled(true);
        services.withSidekicks(List.of(sidekick));
        var ice = addBreakableIce(7);
        ice.onTouchResponse(player, ICE_TOUCH, 100);
        ice.onTouchResponse(sidekick, ICE_TOUCH, 100);
        var registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        var touched = registry.capture();
        sidekick.setInvincibleFrames(10);
        step();
        assertFalse(player.isHurt());
        assertFalse(sidekick.isHurt(), "invincibility is tested by the ice slot");
        assertEquals(12, objects.activeObjectsOfType(IczHarmfulIceObjectInstance.IceDebris.class).size());

        objects.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(touched);
        sidekick.setInvincibleFrames(0);
        step();
        assertFalse(player.isHurt());
        assertTrue(sidekick.isHurt(), "word_8B52C maps collision property 3 to Player_2");
        assertEquals(12, objects.activeObjectsOfType(IczHarmfulIceObjectInstance.IceDebris.class).size());
    }

    @Test void unshieldedIceHitAllocatesBeforeDebrisAndDelaysSpillUntilTheOwnersTurn() {
        player.removeShield();
        player.setRingCount(3);
        player.setInvulnerableFrames(10);
        var ice = addBreakableIce(7);
        ice.onTouchResponse(player, ICE_TOUCH, 100);
        step();
        assertTrue(player.isHurt());
        var pending = objects.activeObjectsOfType(LostRingObjectInstance.class);
        assertEquals(1, pending.size());
        var owner = pending.getFirst();
        assertTrue(owner.isPendingSpillOwner());
        assertEquals(4, owner.getSlotIndex());
        assertEquals(3, player.getRingCount());
        nextClock(); step();
        assertEquals(0, player.getRingCount());
        assertEquals(3, objects.activeObjectsOfType(LostRingObjectInstance.class).size());
    }

    @Test void iceKillsAFlashingPlayerWithoutRingsButAShieldSparesTheSameHit() {
        player.giveShield(ShieldType.FIRE);
        var first = addBreakableIce(7);
        first.onTouchResponse(player, ICE_TOUCH, 100);
        step();
        assertFalse(player.hasShield());
        assertTrue(player.isHurt());
        assertFalse(player.getDead());
        var second = addBreakableIce(6);
        second.onTouchResponse(player, ICE_TOUCH, 101);
        nextClock(); step();
        assertTrue(player.getDead());
        assertTrue(objects.activeObjectsOfType(LostRingObjectInstance.class).isEmpty());
    }

    @Test void competitionPlayerTwoTakesTheHitAgainstTheirOwnRingBank() {
        var competition = new NativeCompetitionRuntimeFixture();
        services.withWorldSession(competition.world);
        competition.p1.setRingCount(4);
        competition.p2.setRingCount(0);
        var ice = addBreakableIce(7);
        ice.onTouchResponse(competition.p2, ICE_TOUCH, 100);
        objects.update(0, competition.p1, List.of(), levelClock.get(), false);
        assertTrue(competition.p2.getDead());
        assertFalse(competition.p1.isHurt());
        assertEquals(4, competition.p1.getRingCount());
    }

    private static final TouchResponseResult ICE_TOUCH = new TouchResponseResult(0x17, 8, 8, TouchCategory.SPECIAL);
    private IczHarmfulIceObjectInstance addBreakableIce(int slot) {
        var ice = new IczHarmfulIceObjectInstance(
                new ObjectSpawn(128, 64, Sonic3kObjectIds.ICZ_HARMFUL_ICE, 2, 0, false, 64));
        objects.addDynamicObjectAtSlot(ice, slot);
        return ice;
    }

    @Test void actualSlotTargetsAndLateClockSuppressExactlyOneFallbackStep() {
        restoreRings(attracted(0, 6, 128, false, 0, 0, 0),
                attracted(1, 9, 128, false, 0, 0, 0));
        NativePositionOps.writeXPosResetSubpixel(player, 80);
        add(7, () -> NativePositionOps.writeXPosResetSubpixel(player, 200));
        step();
        var moved = rings.capture().attractedRings();
        assertEquals(-0xC0, moved[0].xVel(), "slot6 sees Player1 before slot7 carries him");
        assertEquals(0x30, moved[1].xVel(), "slot9 sees the earlier slot's carry");
        assertEquals(List.of(new Admission(6, 2), new Admission(9, 2)), admissions(objects));
        rings.update(0, player, 101, false); // LM100+1, while OM local counter is only1
        assertArrayEquals(moved, rings.capture().attractedRings(), "the old late phase cannot move them twice");
        assertTrue(RingDrawInternalAccess.slottedAttracted(rings, 2).isEmpty());
        assertNotNull(rings.resolveNativeSlot(6), "late lookup still exposes admitted current art");
        var picture = draw();
        assertEquals(2, picture.tiles().size());
        assertTrue(picture.tiles().stream().allMatch(tile -> tile.layer() == SpritePresentation.Layer.RINGS));
        var noObjects = SpritePresentationRenderer.prepare(graphics, 0, 0, () ->
                SpritePresentationRenderer.drawNative(graphics, picture, 0, 0,
                        layer -> layer != SpritePresentation.Layer.OBJECT));
        var noRings = SpritePresentationRenderer.prepare(graphics, 0, 0, () ->
                SpritePresentationRenderer.drawNative(graphics, picture, 0, 0,
                        layer -> layer != SpritePresentation.Layer.RINGS));
        assertEquals(2, noObjects.tiles().size(), "attracted art is independent of object visibility");
        assertTrue(noRings.tiles().isEmpty(), "ring visibility owns the actual queued attracted art");
    }

    @Test void shortenedAndEmptyWalksNeverAdvanceUnvisitedRingsInLateFallback() {
        restoreRings(attracted(0, 9, 144, false, 0, 0, 0));
        final Probe[] cutoff = new Probe[1];
        cutoff[0] = add(4, () -> objects.overrideRemainingObjectLoopSlots(cutoff[0], 0));
        step();
        var untouched = rings.capture().attractedRings()[0];
        rings.update(0, player, 101, false);
        assertEquals(untouched, rings.capture().attractedRings()[0]);
        assertEquals(List.of(), admissions(objects));
        assertTrue(RingDrawInternalAccess.slottedAttracted(rings, 2).isEmpty());
        objects.removeDynamicObject(cutoff[0]);
        rings.restore(with(rings.capture(), new RingSnapshot.AttractedRingEntry[0]));
        step(); // beginPass must stamp even when there was no live ring at any slot
        rings.attractStageRings(player);
        var createdAfter = rings.capture().attractedRings()[0];
        rings.update(0, player, 101, false);
        assertEquals(createdAfter, rings.capture().attractedRings()[0]);
        assertEquals(List.of(), admissions(objects));
    }

    @Test void rejectedOverflowStillHasNoLegacyEmission() {
        restoreRings(attracted(0, 5, 144, false, 0, 0, 0));
        add(4, () -> {
            for (int bucket = 2; bucket <= 7; bucket++)
                for (int call = 0; call < 63; call++) assertTrue(submit(objects, 4, bucket));
        });
        step();
        assertEquals(378, admissions(objects).size());
        assertTrue(admissions(objects).stream().noneMatch(entry -> entry.slot() == 5));
        assertNotNull(rings.resolveNativeSlot(5));
        assertTrue(RingDrawInternalAccess.slottedAttracted(rings, 2).isEmpty(),
                "a live ring rejected by every Draw_Sprite bucket cannot bypass admission");
        assertTrue(draw().tiles().isEmpty());
    }

    @Test void restoredEmptyNativeAdmissionCannotTurnItsUnvisitedTailIntoLegacyArt() {
        restoreRings(attracted(0, 9, 144, false, 0, 0, 0));
        final Probe[] cutoff = new Probe[1];
        cutoff[0] = add(4, () -> objects.overrideRemainingObjectLoopSlots(cutoff[0], 0));
        step();
        objects.removeDynamicObject(cutoff[0]);
        assertTrue(draw().tiles().isEmpty());
        RewindRegistry registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        registry.register(rings);
        registerRewind(objects, registry);
        var captured = registry.capture();
        objects.reset(0);
        rings.reset(0);
        registry.restore(captured);
        assertEquals(List.of(), admissions(objects));
        assertEquals(1, rings.capture().attractedRings().length);
        assertTrue(draw().tiles().isEmpty(),
                "a captured empty native pass must retain admission ownership after transient phase reset");
    }

    @Test void rejectedConversionAndItsFutureBouncerFramesNeverReceiveInferredLegacyDraws() {
        restoreRings(attracted(0, 5, 144, false, 0, 0, 0));
        add(4, () -> {
            for (int bucket = 2; bucket <= 7; bucket++)
                for (int call = 0; call < 63; call++) assertTrue(submit(objects, 4, bucket));
        });
        player.giveShield(ShieldType.FIRE);
        step();
        var converted = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        assertTrue(converted.nativeSpriteSubmissionsAuthoritative());
        assertTrue(admissions(objects).stream().noneMatch(entry -> entry.slot() == 5));
        assertTrue(draw().tiles().isEmpty(), "rejected conversion cannot fall through to inferred draw");
        nextClock(); step();
        assertEquals(378, admissions(objects).size());
        assertTrue(admissions(objects).stream().noneMatch(entry -> entry.slot() == 5));
        assertTrue(draw().tiles().isEmpty(), "future bouncer Draw_Sprite rejection also disables fallback");
    }

    @Test void convertedDeferredOwnerAndSparkleDeleteBranchesMakeNoNativeCall() {
        int slot = objects.allocateDynamicSlot();
        var converted = LostRingObjectInstance.fromAttractedRing(144, 64, 0, 0, 0, 0,
                0, rings.getSpillAnimationState(), new LostRingRenderState(2, 1, true));
        converted.deferFirstUpdateUntilOwnerPass();
        objects.spawnLostRingObjectAtSlot(converted, slot);
        step();
        assertEquals(List.of(), admissions(objects));
        assertTrue(draw().tiles().isEmpty(), "the behind-cursor owner has no inferred rescue draw");
        nextClock(); step();
        assertEquals(List.of(new Admission(slot, 2)), admissions(objects));
        converted.markCollected(objects.getFrameCounter());
        // Three art frames plus the native $FC invocation still submit; the following dispatch deletes.
        for (int sparkle = 0; sparkle < 4; sparkle++) {
            nextClock(); step();
            assertEquals(List.of(new Admission(slot, 1)), admissions(objects));
        }
        nextClock(); step();
        assertTrue(converted.isDestroyed());
        assertEquals(List.of(), admissions(objects), "the successful delete branch never calls Draw_Sprite");
        assertTrue(draw().tiles().isEmpty());
    }

    @Test void shieldLossResetsSpillBeforeOutOfRangeDeletionAndRestoreForwardRepeatsThatWrite() {
        restoreRings(attracted(0, 6, 0x280, false, 3, 0, 0));
        NativePositionOps.writeXPosResetSubpixel(player, 0x500);
        player.giveShield(ShieldType.FIRE);
        rings.getSpillAnimationState().restore(new int[]{7, 0x1234, 2});
        RewindRegistry registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        registry.register(rings);
        registerRewind(objects, registry);
        var before = registry.capture();
        for (int replay = 0; replay < 2; replay++) {
            step();
            assertArrayEquals(new int[]{255, 0x1234, 2}, rings.getSpillAnimationState().snapshot(),
                    "loc_1A88C resets only the counter before loc_1A8C6 deletes");
            assertEquals(0, rings.capture().attractedRings().length);
            assertTrue(objects.activeObjectsOfType(LostRingObjectInstance.class).isEmpty());
            assertEquals(0, objects.getAllocatedSlotCount());
            assertEquals(List.of(), admissions(objects));
            assertTrue(draw().tiles().isEmpty());
            if (replay == 0) {
                registry.restore(before);
                assertArrayEquals(new int[]{7, 0x1234, 2}, rings.getSpillAnimationState().snapshot());
            }
        }
    }

    @Test void coarseRangeIncludes280AndSpinRunsOnItsLastAdmittedNativeInvocation() throws Exception {
        NativePositionOps.writeXPosResetSubpixel(player, 0x500);
        for (boolean shieldLost : List.of(false, true)) {
            for (int x : new int[]{0x200, 0x280}) {
                objects.reset(0);
                rings.reset(0);
                restoreRings(attracted(0, 6, x, false, 3, 0, 0));
                rings.getSpillAnimationState().restore(new int[]{7, 0x1234, 2});
                player.giveShield(shieldLost ? ShieldType.FIRE : ShieldType.LIGHTNING);
                step();
                assertEquals(shieldLost ? 255 : 7, rings.getSpillAnimationState().counter());
                if (x == 0x200) { // coarseBack=$FF80: ($0200-$FF80)&$FFFF ==$280
                    assertEquals(List.of(new Admission(6, 2)), admissions(objects));
                    if (shieldLost) {
                        var converted = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
                        var art = SpritePresentationRenderer.prepare(graphics, 0, 0,
                                () -> converted.appendRenderCommands(new ArrayList<>()));
                        assertTrue(art.tiles().isEmpty(),
                                "the coarse-range Draw_Sprite call survives, but its offscreen mappings do not");
                        var mapping = LostRingObjectInstance.class.getDeclaredField("retainedMappingFrame");
                        mapping.setAccessible(true);
                        assertEquals(0, mapping.getInt(converted),
                                "conversion retains spin3->0 from this same native invocation");
                        assertEquals(2, converted.getPriorityBucket());
                    } else {
                        assertEquals(0, rings.capture().attractedRings()[0].mappingFrame());
                    }
                } else {
                    assertEquals(List.of(), admissions(objects));
                    assertEquals(0, rings.capture().attractedRings().length);
                    assertTrue(objects.activeObjectsOfType(LostRingObjectInstance.class).isEmpty());
                }
            }
        }
    }

    @Test void nativeRangeCheckUsesThePositionAfterItsUnchangedMotionStep() {
        NativePositionOps.writeXPosResetSubpixel(player, 0x500);
        player.giveShield(ShieldType.FIRE);
        for (int x : new int[]{0x1FF, 0x27F}) {
            objects.reset(0);
            rings.reset(0);
            restoreRings(new RingSnapshot.AttractedRingEntry(true, 0, x, 64,
                    0, 0, 0xD0, 0, 0, 6, false, -1, 3, 0, 0));
            step(); // +$30 acceleration makes x_vel=$100, advancing exactly one pixel
            if (x == 0x1FF) {
                var converted = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
                assertEquals(0x200, converted.getX());
                assertEquals(0x100, converted.getXVelForTest());
                assertEquals(List.of(new Admission(6, 2)), admissions(objects));
            } else {
                assertTrue(objects.activeObjectsOfType(LostRingObjectInstance.class).isEmpty());
                assertEquals(0, rings.capture().attractedRings().length);
                assertEquals(List.of(), admissions(objects));
            }
        }
    }

    @Test void nonLightningCapabilityDoesNotSelectNativeSpillResetFromTheCurrentDrawProfile() {
        // Keep the current S3K draw provider while the ring field's player lacks
        // the semantic lightning capability; presentation never selects gameplay.
        player = new Sonic("sonic", (short) 0, (short) 0) {
            @Override public GameRules getGameRules() { return GameRules.SONIC_2; }
        };
        NativePositionOps.writeXPosResetSubpixel(player, 0x500);
        NativePositionOps.writeYPosResetSubpixel(player, 64);
        player.giveShield(ShieldType.FIRE);
        restoreRings(attracted(0, 6, 0x280, false, 3, 0, 0));
        rings.getSpillAnimationState().restore(new int[]{7, 0x1234, 2});
        step();
        assertArrayEquals(new int[]{7, 0x1234, 2}, rings.getSpillAnimationState().snapshot());
        assertEquals(0, rings.capture().attractedRings().length);
        assertTrue(objects.activeObjectsOfType(LostRingObjectInstance.class).isEmpty());
        assertEquals(List.of(), admissions(objects));
    }

    /**
     * loc_1A8C6 adds the attracted ring's word in slot order (sonic3k.asm:35780-35787), so
     * Obj_SuperTailsBirds_FindTarget in a later slot counts it in the list's byte count
     * (sonic3k.asm:35333-35360).
     */
    @Test void laterSlotsInTheSamePassSeeTheAttractedRingsListWord() {
        restoreRings(attracted(0, 9, 144, false, 0, 0, 0));
        List<List<Integer>> seen = new ArrayList<>();
        add(10, () -> seen.add(List.copyOf(ObjectManagerInternalAccess.currentCollisionResponseEntrySlots(objects))));
        // S3K's frame keeps the previous list for the player slots and rebuilds it in this pass.
        objects.snapshotTouchResponseState(true);
        step();
        nextClock();
        objects.snapshotTouchResponseState(true);
        step();
        assertTrue(seen.stream().anyMatch(entries -> entries.contains(-1)),
                "slot 10 reads the list after slot 9's ring published itself: " + seen);
    }

    @Test void sparkleFcStillDrawsAndItsSlotIsReusableOnlyAfterNextDeleteDispatch() {
        restoreRings(attracted(0, 5, 144, true, 6, 0, 3));
        for (int slot = 4; slot <= 92; slot++) if (slot != 5) add(slot, () -> { });
        add(94, () -> objects.queueDynamicObjectAfterExec(new Probe(() -> { })));
        step();
        assertEquals(4, rings.capture().attractedRings()[0].sparkleAnimationFrame());
        assertEquals(List.of(new Admission(5, 1)), admissions(objects));
        assertEquals(List.of(BASE + 6), draw().tiles().stream().map(SpritePresentation.Tile::patternId).toList());
        assertEquals(-1, objects.firstFreeDynamicSlot(), "post-exec fixed-tail creation cannot steal the $FC slot");
        nextClock(); step();
        assertEquals(0, rings.capture().attractedRings().length);
        assertTrue(objects.objectIdInSlot(5) >= 0, "next-pass Delete frees slot5 before fixed-tail allocation");
        assertEquals(List.of(), admissions(objects));
    }

    @Test void conversionRetainsBucketMappingAndArtUntilTheFirstActualBouncerUpdate() {
        restoreRings(attracted(0, 6, 144, false, 0, 0, 0));
        rings.getSpillAnimationState().restore(new int[]{255, 0, 2});
        player.giveShield(ShieldType.FIRE);
        step();
        LostRingObjectInstance converted = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        assertEquals(-0xC0, converted.getXVelForTest());
        assertEquals((144 << 8) - 0xC0, converted.getXSubpixelForTest(), "conversion must not execute bounce physics twice");
        assertEquals(2, converted.getPriorityBucket());
        assertTrue(converted.isHighPriority());
        assertEquals(List.of(new Admission(6, 2)), admissions(objects));
        for (int pausedDraw = 0; pausedDraw < 3; pausedDraw++) {
            assertEquals(List.of(BASE + 1), draw().tiles().stream().map(SpritePresentation.Tile::patternId).toList());
            assertEquals(2, converted.getPriorityBucket());
        }
        nextClock(); step();
        assertEquals((144 << 8) - 0x180, converted.getXSubpixelForTest());
        assertEquals(List.of(new Admission(6, 2)), admissions(objects), "every actual converted routine2 tail submits once");
        assertEquals(2, converted.getPriorityBucket(), "routine2 never reruns priority$180 Init");
        // Slot6 has phase103: the native routine copies shared frame2 directly,
        // rather than adding this separate floor-probe cadence phase.
        var direct = SpritePresentationRenderer.prepare(graphics, 0, 0,
                () -> converted.appendRenderCommands(new ArrayList<>()));
        assertEquals(List.of(BASE + 2), direct.tiles().stream().map(SpritePresentation.Tile::patternId).toList());
        converted.markCollected(objects.getFrameCounter());
        assertEquals(2, converted.getPriorityBucket(), "touch alone does not execute GiveRing");
        nextClock(); step();
        assertEquals(1, converted.getPriorityBucket());
    }

    @Test void convertedBouncerLatchesMappingBeforeLateGlobalSpinAndRestoresItsDisplayedFrame() {
        restoreRings(attracted(0, 6, 144, false, 0, 0, 0));
        player.giveShield(ShieldType.FIRE);
        step();
        assertEquals(List.of(BASE + 1), draw().tiles().stream().map(SpritePresentation.Tile::patternId).toList(),
                "the code-pointer conversion still displays its own attracted spin");
        var animation = rings.getSpillAnimationState();
        animation.restore(new int[]{255, 0x501, 2});
        nextClock(); step(); // loc_1A75C copies frame2 into this SST before MoveSprite2
        rings.updateLostRingPhysics(102); // LevelLoop ChangeRingFrame then changes GLOBAL frame2 ->3
        assertArrayEquals(new int[]{254, 0x600, 3}, animation.snapshot());
        for (int pausedDraw = 0; pausedDraw < 3; pausedDraw++) {
            assertEquals(List.of(BASE + 2), draw().tiles().stream().map(SpritePresentation.Tile::patternId).toList(),
                    "BuildSprites reads this SST's mapping word, not the newer global frame");
        }
        // Advance the global owner to frame0 without another execution of this
        // ring. This makes the captured SST frame differ from the captured global.
        for (int tick = 0; tick < 3; tick++) rings.updateLostRingPhysics(102 + tick);
        assertEquals(0, animation.frame());
        assertEquals(List.of(BASE + 2), draw().tiles().stream().map(SpritePresentation.Tile::patternId).toList());

        RewindRegistry registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        registry.register(rings);
        registerRewind(objects, registry);
        var displayed = registry.capture();
        var displayedPicture = draw();
        var original = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        nextClock(); step(); // next genuine bouncer invocation latches the CURRENT frame0
        rings.updateLostRingPhysics(103);
        var forward = registry.capture();
        var forwardPicture = draw();
        assertEquals(List.of(BASE), forwardPicture.tiles().stream().map(SpritePresentation.Tile::patternId).toList());
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(displayed);
        levelClock.set(101);
        var restored = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        assertNotSame(original, restored);
        assertEquals(2, restored.getPriorityBucket());
        assertEquals(0, animation.frame());
        assertEquals(displayedPicture, draw(), "generic capture retains the copied per-SST mapping scalar");
        nextClock(); step();
        rings.updateLostRingPhysics(103);
        assertEquals(forwardPicture, draw());
        var replayed = registry.capture();
        for (String key : List.of("rings", "object-manager", REWIND_KEY)) {
            var differences = RewindSnapshotDiff.diffKey(key, forward.get(key), replayed.get(key));
            assertTrue(differences.isEmpty(), key + ": " + differences);
        }
    }

    @Test void queuedRingUsesRealReplacementAndResetRebindsFreshStateWithoutReleasingItsSlot() {
        restoreRings(attracted(0, 5, 144, false, 0, 0, 0));
        step();
        objects.releaseDynamicSlot(5);
        Probe replacement = add(5, () -> { });
        assertTrue(draw().tiles().isEmpty(), "real replacement wins over the external ring resolver");
        nextClock(); step();
        assertEquals(0, rings.capture().attractedRings().length);
        assertEquals(replacement, objects.getActiveObjects().stream()
                .filter(object -> object instanceof Probe probe && probe.getSlotIndex() == 5).findFirst().orElseThrow());
        assertFalse(5 == objects.allocateDynamicSlot(), "retiring the stale external DTO must preserve replacement ownership");
        objects.reset(0);
        rings.reset(0); // actual reset clears OM bindings, so the ring owner must bind again
        restoreRings(attracted(0, 6, 160, false, 0, 0, 0));
        step();
        assertEquals(List.of(new Admission(6, 2)), admissions(objects));
        assertNotNull(rings.resolveNativeSlot(6));
        assertNull(rings.resolveNativeSlot(5));
    }

    @Test void captureRestoreForwardRepeatsLiveDtoMovementQueueAndRecreatedConversionRenderState() {
        restoreRings(attracted(0, 5, 144, false, 0, 0, 0));
        RewindRegistry registry = new RewindRegistry();
        registry.register(objects.rewindSnapshottable());
        registry.register(rings);
        registerRewind(objects, registry);
        var before = registry.capture();
        step();
        var moved = rings.capture().attractedRings();
        var calls = admissions(objects);
        var picture = draw();
        nextClock(); step();
        registry.restore(before);
        levelClock.set(100);
        step();
        assertArrayEquals(moved, rings.capture().attractedRings());
        assertEquals(calls, admissions(objects));
        assertEquals(picture, draw());
        player.giveShield(ShieldType.FIRE);
        nextClock(); step();
        var conversion = registry.capture();
        var convertedPicture = draw();
        var first = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        nextClock(); step();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(conversion);
        levelClock.set(101);
        var restored = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        assertNotSame(first, restored);
        assertEquals(2, restored.getPriorityBucket());
        assertTrue(restored.isHighPriority());
        assertEquals(convertedPicture, draw(), "generic primitive capture must retain the pending conversion mapping");
        nextClock(); step();
        assertEquals(2, restored.getPriorityBucket());
        assertEquals(0, rings.capture().attractedRings().length);
    }

    private void nextClock() { levelClock.incrementAndGet(); }
    private void step() { objects.update(0, player, List.of(), levelClock.get(), false); }
    private Probe add(int slot, Runnable action) {
        Probe object = new Probe(action);
        objects.addDynamicObjectAtSlot(object, slot);
        return object;
    }
    private void restoreRings(RingSnapshot.AttractedRingEntry... entries) { rings.restore(with(rings.capture(), entries)); }
    private SpritePresentation.Frame draw() {
        return SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            SpriteSatInternalAccess.beginCollection(graphics, SpriteSatMaskPostProcessor.Raster.h40(0, 0, 224));
            for (int bucket = 0; bucket < 8; bucket++) {
                graphics.setCurrentSpriteSatBucket(bucket);
                ObjectDrawInternalAccess.drawBucket(objects, bucket, graphics,
                        RingDrawInternalAccess.slottedAttracted(rings, bucket));
            }
            graphics.endSpriteSatCollectionAndReplay();
        });
    }
    private static RingSnapshot.AttractedRingEntry attracted(int pool, int slot, int x, boolean collected,
                                                              int mapping, int timer, int animationFrame) {
        return new RingSnapshot.AttractedRingEntry(true, pool, x, 64, 0, 0, 0, 0,
                pool, slot, collected, collected ? 100 : -1, mapping, timer, animationFrame);
    }
    private static RingSnapshot with(RingSnapshot base, RingSnapshot.AttractedRingEntry[] entries) {
        return new RingSnapshot(base.collectedWords(), base.sparkleTimers(), base.placementCursorIndex(),
                base.placementLastCameraX(), base.activeSpawnIndices(), base.lostRingActiveCount(),
                base.spillAnimCounter(), base.spillAnimAccum(), base.spillAnimFrame(), base.lostRingFrameCounter(),
                base.lostRings(), entries);
    }
    static RingSpriteSheet sheet() {
        Pattern[] patterns = new Pattern[7];
        List<RingFrame> frames = new ArrayList<>();
        for (int frame = 0; frame < 7; frame++) {
            patterns[frame] = new Pattern();
            patterns[frame].setPixel(0, 0, (byte) 1);
            frames.add(new RingFrame(List.of(new RingFramePiece(0, 0, 1, 1, frame, false, false, 0))));
        }
        return new RingSpriteSheet(patterns, frames, 1, 8, 1, 4, 3);
    }
    private static final class EmptyRegistry implements ObjectRegistry {
        @Override public ObjectInstance create(ObjectSpawn spawn) { return null; }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
        @Override public String getPrimaryName(int id) { return "Probe"; }
        @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_3K; }
    }
    private static final class Probe extends AbstractObjectInstance implements NativeSpriteSubmissionSource {
        private final Runnable action;
        Probe(Runnable action) { super(new ObjectSpawn(128, 64, 0x70, 0, 0, false, 0), "Probe"); this.action = action; }
        @Override public void update(int vIntRunCount, PlayableEntity player) { action.run(); }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
