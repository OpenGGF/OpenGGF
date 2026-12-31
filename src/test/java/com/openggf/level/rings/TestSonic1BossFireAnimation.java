package com.openggf.level.rings;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1ObjectRegistry;
import com.openggf.game.sonic1.objects.bosses.S1EggmanVisualComponent;
import com.openggf.game.sonic1.objects.bosses.Sonic1BossFireInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1MZBossInstance;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.ObjectSpriteCapture;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** BossFire_Delete2 returns through AnimateSprite in the shipped game. */
class TestSonic1BossFireAnimation {
    private ObjectManager objects;
    private RingManager rings;
    private GraphicsManager graphics;

    @AfterEach void cleanUp() { TestEnvironment.resetAll(); }

    private void setup() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_1);
        graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
        Camera camera = mock(Camera.class);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.getMaxY()).thenReturn((short) 1024);
        LevelManager level = mock(LevelManager.class);
        var services = new TestObjectServices() {
            @Override public com.openggf.data.RomByteReader romReader() { return null; }
        }.withLevelManager(level).withCamera(camera)
                .withGraphicsManager(graphics).withGameModule(GameServices.currentOrBootstrapGameModule());
        objects = new ObjectManager(List.of(), new Sonic1ObjectRegistry(), 0, null, null, graphics, camera, services);
        when(level.getObjectManager()).thenReturn(objects);
        var frames = new ArrayList<RingFrame>();
        var patterns = new Pattern[8];
        for (int i = 0; i < patterns.length; i++) {
            patterns[i] = new Pattern();
            patterns[i].setPixel(0, 0, (byte) 1);
            frames.add(new RingFrame(List.of(new RingFramePiece(0, 0, 1, 1, i, false, false, 0))));
        }
        // One distinguishable tile per mapping lets us observe native draws without a ROM.
        var render = mock(ObjectRenderManager.class);
        when(level.getObjectRenderManager()).thenReturn(render);
        var renderer = new PatternSpriteRenderer(new RingSpriteSheet(patterns, frames, 0, 8, 4, 4), graphics);
        renderer.ensurePatternsCached(graphics, 400);
        when(render.getRenderer(ObjectArtKeys.MZ_FIREBALL)).thenReturn(renderer);
        when(render.getRenderer(ObjectArtKeys.BOSS_WEAPONS)).thenReturn(renderer);
        rings = new RingManager(List.of(), new RingSpriteSheet(patterns, frames, 1, 8, 6, 4, 4),
                level, null, mock(AudioManager.class));
        when(level.getRingManager()).thenReturn(rings);
        rings.ensurePatternsCached(graphics, 300);
        objects.reset(0);
        objects.setRewindInPlaceRestoreEnabledForTest(false);
    }

    private void tick() {
        objects.update(0, null, List.of(), objects.getFrameCounter() + 1, false);
    }

    private Sonic1BossFireInstance fire(int subtype) {
        var fire = new Sonic1BossFireInstance(new ObjectSpawn(128, 64, Sonic1ObjectIds.BOSS_FIRE,
                subtype, 0, false, 0));
        objects.addDynamicObject(fire);
        return fire;
    }

    private org.mockito.MockedStatic<ObjectTerrainUtils> ledge() {
        var floor = mockStatic(ObjectTerrainUtils.class);
        floor.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
            int x = call.getArgument(0), y = call.getArgument(1);
            return new TerrainCheckResult((x < 136 ? 60 : 74) - y, (byte) 0, 0);
        });
        return floor;
    }

    private int leaveVacancy(boolean checkMotion) {
        setup();
        try (var floor = ledge()) {
            var fire = fire(1);
            int slot = fire.getSlotIndex();
            for (int i = 0; i < 60; i++) tick();
            // First impact at 145.5 resets the word to 128, then adds $A0/256.
            if (checkMotion) assertEquals(129, fire.getX());
            for (int i = 60; i < 120 && !fire.isDestroyed(); i++) tick();
            assertTrue(fire.isDestroyed());
            if (checkMotion) assertEquals(112, objects.getFrameCounter());
            return slot;
        }
    }

    private LostRingObjectInstance collect(int slot) {
        var spin = rings.getSpillAnimationState();
        spin.restore(new int[]{255, 0x200, 1});
        var ring = LostRingObjectInstance.spawn(100, 64, 0, -256, 0, 255, spin);
        objects.addDynamicObject(ring);
        assertEquals(slot, ring.getSlotIndex());
        tick();
        spin.restore(new int[]{254, 0x400, 2});
        ring.markCollected(objects.getFrameCounter());
        tick();
        return ring;
    }

    private int mapping(LostRingObjectInstance ring) {
        return SpritePresentationRenderer.prepare(graphics, 0, 0,
                () -> ring.appendRenderCommands(new ArrayList<>())).tiles().getFirst().patternId() - 300;
    }

    private ObjectSpriteCapture.Draw drawing(ObjectInstance object) {
        var draws = new ArrayList<ObjectSpriteCapture.Draw>();
        ObjectSpriteCapture.observe(draws::add, () -> object.appendRenderCommands(new ArrayList<>()));
        assertEquals(1, draws.size());
        return draws.getFirst();
    }

    @Test void bothMovingFlamesContinueTheVerticalScriptAboveTheFloor() {
        setup();
        try (var floor = ledge()) {
            var drop = fire(1);
            for (int i = 0; i < 31; i++) tick();
            assertFalse(drop.isHighPriority());
            tick(); // BossFire_MakeFlame copies the running script before either side animates.
            var pair = objects.activeObjectsOfType(Sonic1BossFireInstance.class);
            assertEquals(2, pair.size());
            for (int age = 32; age <= 43; age++) {
                for (var side : pair) {
                    var draw = drawing(side);
                    assertEquals(age <= 36 ? 0 : 1, draw.defaultPose(), "tick " + age);
                    assertEquals(age <= 36 || age == 43, draw.flipX(), "tick " + age);
                    assertFalse(draw.flipY());
                    assertTrue(side.isHighPriority());
                }
                tick();
            }
            var stationary = objects.activeObjectsOfType(Sonic1BossFireInstance.class).stream()
                    .filter(f -> !pair.contains(f)).findFirst().orElseThrow();
            assertTrue(stationary.isHighPriority());
            assertEquals(0, drawing(stationary).defaultPose(), "a new trail flame starts its own script");
        }
    }

    @Test void marbleNozzleUsesTheFlashingShipPalette() {
        setup();
        objects.addDynamicObject(new Sonic1MZBossInstance(new ObjectSpawn(128, 64,
                Sonic1ObjectIds.MZ_BOSS, 0, 0, false, 0)));
        tick();
        var nozzle = objects.activeObjectsOfType(S1EggmanVisualComponent.class).stream()
                .filter(o -> o.getPriorityBucket() == 3)
                .findFirst().orElseThrow();
        var draw = drawing(nozzle);
        assertEquals(4, draw.defaultPose());
        assertEquals(1, draw.palette());
    }

    @Test void stationaryFlameStopsHurtingOnFlameOutAndRetiresAfterTheRoutineAdvance() {
        setup();
        try (var floor = ledge()) {
            fire(1);
            // The mirrored wave crosses a tile boundary on its second pass.
            for (int i = 0; i < 33; i++) tick();
            var flame = objects.getActiveObjects().stream().filter(Sonic1BossFireInstance.class::isInstance)
                    .map(Sonic1BossFireInstance.class::cast).filter(f -> f.getX() == 127).findFirst().orElseThrow();
            // The first of $67 TempFire ticks ran on creation.
            for (int i = 1; i < 0x67 - 1; i++) tick();
            assertTrue(flame.getCollisionFlags() != 0);
            int y = flame.getY();
            tick();
            assertEquals(y - 4, flame.getY());
            assertEquals(0, flame.getCollisionFlags());
            for (int i = 0; i < 6; i++) tick();
            assertTrue(objects.getActiveObjects().contains(flame), "afRoutine still owns the slot");
            tick();
            assertTrue(flame.isDestroyed());
        }
    }

    @Test void wordPositionResetsKeepFractionThroughAllThreeFalls() {
        leaveVacancy(true);
    }

    @Test void nextRingKeepsLastBounceFrameThenAdvancesToTheSecondSparkleEvenAcrossRecreation() {
        int slot = leaveVacancy(false);
        var rewind = objects.rewindSnapshottable();
        var vacancy = rewind.capture();
        var ring = collect(slot);
        assertEquals(1, mapping(ring));
        rewind.restore(vacancy);
        ring = collect(slot);
        for (int age = 0; age <= 23; age++) {
            if (age == 2) {
                var mid = rewind.capture();
                tick();
                rewind.restore(mid);
                ring = objects.getActiveObjects().stream().filter(LostRingObjectInstance.class::isInstance)
                        .map(LostRingObjectInstance.class::cast).findFirst().orElseThrow();
            }
            int expected = age < 5 ? 1 : age < 11 ? 5 : age < 17 ? 6 : 7;
            assertEquals(expected, mapping(ring), "age " + age);
            tick();
        }
        assertTrue(ring.isDestroyed());
        assertOrdinary(slot);
    }

    @Test void unrelatedAllocationOrStageResetDiscardsTheStep() {
        int slot = leaveVacancy(false);
        var rewind = objects.rewindSnapshottable();
        var vacancy = rewind.capture();
        var unrelated = fire(0); // immediate ordinary retirement, no fall-edge action
        assertEquals(slot, unrelated.getSlotIndex());
        tick();
        assertTrue(unrelated.isDestroyed());
        assertOrdinary(slot);
        rewind.restore(vacancy);
        objects.reset(0);
        assertOrdinary(slot);
    }

    private void assertOrdinary(int slot) {
        var next = collect(slot);
        assertEquals(4, mapping(next));
        for (int age = 0; age < 24; age++) tick();
        assertFalse(next.isDestroyed());
        tick();
        assertTrue(next.isDestroyed());
    }

    @Test void onlyTheContinuousSpinHostRestartsTheTimerWithoutClearingItsPhase() {
        for (var game : List.of(SonicGame.SONIC_1, SonicGame.SONIC_2, SonicGame.SONIC_3K)) {
            TestEnvironment.configureGameModuleFixture(game);
            var manager = new RingManager(List.of(), TestRingNativeSlotDispatch.sheet(), null, null, mock(AudioManager.class));
            var spin = manager.getSpillAnimationState();
            spin.restore(new int[]{7, 0x501, 2});
            manager.spawnLostRings(new Sonic("sonic", (short) 0, (short) 0), 2, 0);
            assertArrayEquals(game == SonicGame.SONIC_1 ? new int[]{255, 0x501, 2} : new int[]{255, 0, 0},
                    spin.snapshot(), game.name());
            if (game == SonicGame.SONIC_1) {
                manager.reset(0);
                assertArrayEquals(new int[3], spin.snapshot(), "a new stage clears the previous phase");
            }
        }
    }
}
