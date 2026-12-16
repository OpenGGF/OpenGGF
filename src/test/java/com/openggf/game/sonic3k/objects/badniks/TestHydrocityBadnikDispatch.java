package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.HczHarmfulExplosionObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBlade;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBladeImpactExplosion;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBladeSplash;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBladeWaterChute;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossInstance;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestHydrocityBadnikDispatch {
    private TestablePlayableSprite player;
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private ObjectManager objects;
    private TestObjectServices services;
    private final ObjectRenderManager art = mock(ObjectRenderManager.class);

    @BeforeEach
    void setUp() {
        // HCZEndBossExplosion_Anim (sonic3k.asm:142446-142448) for ROM-free checks.
        var rom = mock(RomByteReader.class);
        when(rom.slice(0x6BF02, 8)).thenReturn(new byte[] {7, 0, 0, 1, 2, 3, 4, (byte) 0xF4});
        services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return art; }
            @Override public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> player, List::of);
            }
        }.withCamera(camera).withWaterSystem(new WaterSystem()).withRomReader(rom)
                .withGameModule(new Sonic3kGameModule());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    void firstVisiblePassReleasesThePlaceholderBeforeAllocatingItsChild() {
        var adult = parent(12, 192, 256);
        step(0);
        assertNull(at(13), "outside the lower edge of the placeholder");
        assertEquals(0, adult.getCollisionFlags());
        camera.setY((short) 1);
        step(1);
        step(2);
        assertNull(at(13));
        step(3);
        var baby = assertInstanceOf(BuggernautBabyInstance.class, at(13));
        assertEquals(224, baby.getX());
        assertEquals(256, baby.getY());
        assertNotEquals(0, adult.getCollisionFlags());
        step(4);
        assertEquals(223, baby.getX(), "chase begins one dispatch after the baby is created");
    }

    @Test
    void verticalExitHoldsOnlyTheChildForOneDeletePassAndSurvivesRewind() {
        camera.setY((short) 260);
        parent(12, 192, 385);
        step(0);
        step(1);
        step(2);
        var baby = assertInstanceOf(BuggernautBabyInstance.class, at(13));
        camera.setY((short) 1);
        step(3); // Y difference $180 is inclusive.
        assertSame(baby, at(13));
        camera.setY((short) 0);
        step(4);
        assertSame(baby, at(13));
        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) rewind.restore(state);
            assertInstanceOf(BuggernautBabyInstance.class, at(13));
            camera.setY((short) 260);
            step(5);
            assertNull(at(13));
            assertNotNull(at(12), "the adult uses the horizontal range only");
        }
    }

    @Test
    void returningCameraCannotCancelDeletionAndTheOrphanStillMovesAfterRecreation() {
        parent(12, 250, 120);
        step(0);
        step(1);
        step(2);
        camera.setX((short) 384);
        step(3);
        var adult = assertInstanceOf(BuggernautBadnikInstance.class, at(12));
        assertEquals(0, adult.getCollisionFlags());
        camera.setX((short) 0);
        step(4);
        assertNull(at(12));
        var child = assertInstanceOf(BuggernautBabyInstance.class, at(13));
        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        objects.removeDynamicObject(child);
        rewind.restore(state);
        int before = at(13).getX();
        step(5);
        assertEquals(before - 2, at(13).getX());
    }

    @Test
    void chaseFreezesWhileThePreviousDrawWasVerticallyOffscreen() {
        player = new TestablePlayableSprite("sonic", (short) 40, (short) 40);
        var adult = parent(12, 160, 120);
        step(0);
        step(1);
        step(2);
        camera.setY((short) 133);
        // Stay outside the 12-pixel draw margin for longer than a full
        // hover and chase. Only hover can use up its timer out of view.
        for (int i = 3; i < 198; i++) step(i);
        assertEquals(160, adult.getX());
        assertEquals(120, adult.getY());
        camera.setY((short) 131);
        step(198);
        assertEquals(160, adult.getX());
        step(199);
        assertEquals(159, adult.getX());
        assertEquals(119, adult.getY());
    }

    @Test
    void jawzExplosionLeavesTheParentSlotOccupiedUntilTheNextObjectPass() {
        player = new TestablePlayableSprite("sonic", (short) 100, (short) 100);
        var spawn = new ObjectSpawn(140, 100, Sonic3kObjectIds.JAWZ, 0, 0, false, 100);
        var jawz = objects.createDynamicObjectAtSlot(() -> new JawzBadnikInstance(spawn), 12);
        step(0);
        step(1);
        step(2);
        step(3);
        assertTrue(jawz.publishesTouchResponseListEntryThisFrame());
        jawz.onTouchResponse(player, new TouchResponseResult(0x17, 20, 16, TouchCategory.SPECIAL, 0), 4);
        step(4);
        assertInstanceOf(HczHarmfulExplosionObjectInstance.class, at(13));
        assertSame(jawz, at(12));
        assertFalse(jawz.publishesTouchResponseListEntryThisFrame());
        assertEquals(0, jawz.getCollisionFlags());

        var rewind = objects.rewindSnapshottable();
        var state = rewind.capture();
        step(5);
        assertNull(at(12));
        rewind.restore(state);
        assertInstanceOf(JawzBadnikInstance.class, at(12));
        step(5);
        assertNull(at(12));
        var explosion = assertInstanceOf(HczHarmfulExplosionObjectInstance.class, at(13));
        camera.setX((short) 0x300);
        step(6);
        assertSame(explosion, at(13), "leaving the camera window cannot cancel the animation");
        for (int frame = 7; frame <= 45; frame++) step(frame);
        assertSame(explosion, at(13));
        step(46);
        assertNull(at(13));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void jawzAndBladeImpactKeepTheLastDrawAndOnlyHurtOnTheFirstThreeFrames(boolean blade) {
        var renderer = mock(PatternSpriteRenderer.class);
        when(art.getExplosionRenderer()).thenReturn(renderer);
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        AbstractObjectInstance impact;
        if (blade) {
            var boss = objects.createDynamicObjectAtSlot(() -> new HczEndBossInstance(
                    new ObjectSpawn(160, 120, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 120)), 10);
            impact = objects.createDynamicObjectAtSlot(() -> new HczEndBossBladeImpactExplosion(boss, 144, 100), 13);
        } else {
            impact = objects.createDynamicObjectAtSlot(() -> new HczHarmfulExplosionObjectInstance(144, 100), 13);
        }
        // Setup draws zero. Animate_Raw then holds each of frames 0..4 for
        // eight dispatches, and the callback draws 4 once more before deletion.
        for (int age = 0; age <= 41; age++) {
            impact.update(age, player);
            assertFalse(impact.isDestroyed(), "impact age " + age);
            int frame = Math.min(4, Math.max(0, age - 1) / 8);
            assertEquals(frame < 3 ? 0x8B : 0,
                    ((TouchResponseProvider) impact).getCollisionFlags(), "impact age " + age);
            if (age == 24 || age == 41) {
                var state = objects.rewindSnapshottable().capture();
                objects.resetForSynchronousActTransition(0);
                objects.rewindSnapshottable().restore(state);
                var restored = assertInstanceOf(AbstractObjectInstance.class, at(13));
                assertNotSame(impact, restored);
                impact = restored;
            }
            impact.appendRenderCommands(List.of());
            verify(renderer).drawFrameIndex(frame, 144, 100, false, false);
            clearInvocations(renderer);
        }
        impact.update(42, player);
        assertTrue(impact.isDestroyed());
        impact.appendRenderCommands(List.of());
        verifyNoInteractions(renderer);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void offscreenBladeHitsTheFloorAndCreatesItsColumnAndExplosion(boolean underwater) {
        if (underwater) {
            var water = mock(WaterSystem.class);
            when(water.hasWater(anyInt(), anyInt())).thenReturn(true);
            when(water.getWaterLevelY(anyInt(), anyInt())).thenReturn(64);
            services.withWaterSystem(water);
        }
        var boss = objects.createDynamicObjectAtSlot(() -> new HczEndBossInstance(
                new ObjectSpawn(448, 100, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 100)), 10);
        var blade = objects.createDynamicObjectAtSlot(() -> new HczEndBossBlade(boss, 0, 0x23, 0x12), 11);
        boss.setBladeFireSignal(true);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(call -> new TerrainCheckResult(150 - call.<Integer>getArgument(1), (byte) 0, 0));
            for (int tick = 0; tick < 100 && !blade.isDestroyed(); tick++) blade.update(tick, player);
        }
        assertTrue(blade.isDestroyed());
        assertTrue(blade.getX() > camera.getWidth() + 32);
        assertEquals(150, blade.getY());
        assertEquals(underwater ? 1 : 0, objects.activeObjectsOfType(HczEndBossBladeSplash.class).size());
        assertEquals(5, objects.activeObjectsOfType(HczEndBossBladeWaterChute.class).size());
        var impact = objects.activeObjectsOfType(HczEndBossBladeImpactExplosion.class).getFirst();
        assertEquals(blade.getX(), impact.getX());
        assertEquals(150, impact.getY());
    }

    private BuggernautBadnikInstance parent(int slot, int x, int y) {
        var spawn = new ObjectSpawn(x, y, Sonic3kObjectIds.BUGGERNAUT, 0, 0, false, y);
        return objects.createDynamicObjectAtSlot(() -> new BuggernautBadnikInstance(spawn), slot);
    }

    private ObjectInstance at(int slot) {
        return NativeSstSlotAccess.currentOwner(objects, slot);
    }

    private void step(int frame) {
        objects.update(camera.getX(), player, List.of(), frame, false);
        objects.refreshPostCameraRenderState();
    }
}
