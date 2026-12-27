package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.level.LevelManager;
import com.openggf.level.render.PatternSpriteRenderer;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestWingFortressLaser {
    @Test
    void boundaryRetainsOvershootAndExpiryRetiresBeam() throws Exception {
        var item = ObjectConstructionContext.construct(new TestObjectServices().withIsolatedObjectManager(),
                () -> new Sonic2WFZBossInstance(new ObjectSpawn(160, 112, 0xC5, 0, 0, false, 0)));
        var rightBound = Sonic2WFZBossInstance.class.getDeclaredField("rightBound");
        rightBound.setAccessible(true);
        rightBound.set(item, 200);
        var actionTimer = Sonic2WFZBossInstance.class.getDeclaredField("actionTimer");
        actionTimer.setAccessible(true);
        actionTimer.set(item, 0);
        var laser = Sonic2WFZBossInstance.class.getDeclaredField("laser");
        laser.setAccessible(true);
        laser.set(item, new Sonic2WFZBossInstance.WFZLaser(item));
        item.getState().x = 201;
        item.getState().xVel = 0x180;
        var bounce = Sonic2WFZBossInstance.class.getDeclaredMethod("bounceAtBounds");
        bounce.setAccessible(true);
        bounce.invoke(item);
        int x = item.getState().x;
        var beam = (Sonic2WFZBossInstance.WFZLaser)laser.get(item);
        var step = Sonic2WFZBossInstance.class.getDeclaredMethod("updateBounceWithLaser");
        step.setAccessible(true);
        step.invoke(item);
        assertAll(() -> assertEquals(201, x), () -> assertTrue(beam.isDestroyed()));
    }

    @Test
    void flashUsesThePreviousBitAndExtensionWaitsOneMoreTurn() throws Exception {
        var level = mock(LevelManager.class, RETURNS_DEEP_STUBS);
        when(level.getObjectManager()).thenReturn(null);
        var renderer = mock(PatternSpriteRenderer.class);
        when(level.getObjectRenderManager().getRenderer(Sonic2ObjectArtKeys.WFZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var services = new TestObjectServices().withLevelManager(level).withIsolatedObjectManager();
        var boss = ObjectConstructionContext.construct(services, () -> new Sonic2WFZBossInstance(
                new ObjectSpawn(160, 112, 0xC5, 0, 0, false, 0)));
        var beam = new Sonic2WFZBossInstance.WFZLaser(boss);
        beam.setServices(services);
        for (int tick = 1; tick <= 4; tick++) {
            beam.update(tick, null);
            beam.appendRenderCommands(new ArrayList<>());
        }
        verify(renderer, times(4)).drawFrameIndex(eq(0x0D), anyInt(), anyInt(), eq(false), eq(false));
        var timer = beam.getClass().getDeclaredField("waitTimer");
        timer.setAccessible(true);
        int tick = 4;
        while (timer.getInt(beam) == 0 && tick < 200) beam.update(++tick, null);
        assertEquals(0x40, timer.getInt(beam));
        for (int i = 0; i < 65; i++) beam.update(++tick, null);
        var mapping = beam.getClass().getDeclaredField("currentMappingFrame");
        mapping.setAccessible(true);
        assertEquals(0x0D, mapping.getInt(beam));
        assertEquals(0, beam.getCollisionFlags());
        beam.update(++tick, null);
        assertEquals(0x0F, mapping.getInt(beam));
        assertEquals(0xAB, beam.getCollisionFlags());
    }

    @Test
    void platformCyclesFromItsFirstAnimationCallAcrossRewind() {
        var level = mock(LevelManager.class, RETURNS_DEEP_STUBS);
        when(level.getObjectManager()).thenReturn(null);
        var renderer = mock(PatternSpriteRenderer.class);
        when(level.getObjectRenderManager().getRenderer(Sonic2ObjectArtKeys.WFZ_BOSS)).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var services = new TestObjectServices().withCamera(new Camera()).withLevelManager(level)
                .withIsolatedObjectManager();
        var objects = new ObjectManager(java.util.List.of(), null, 0, null, null, null, services.camera(), services);
        when(level.getObjectManager()).thenReturn(objects);
        objects.reset(0);
        var boss = objects.createDynamicObject(() -> new Sonic2WFZBossInstance(
                new ObjectSpawn(160, 112, 0xC5, 0, 0, false, 0)));
        var platform = objects.createDynamicObject(() -> new Sonic2WFZBossInstance.WFZFloatingPlatform(boss, 160, 112));
        for (int i = 1; i <= 5; i++) platform.update(i, null);
        platform.appendRenderCommands(new ArrayList<>());
        verify(renderer).drawFrameIndex(eq(7), anyInt(), anyInt(), eq(false), eq(false));
        var rewind = objects.rewindSnapshottable();
        rewind.restore(rewind.capture());
        var restored = objects.activeObjectsOfType(Sonic2WFZBossInstance.WFZFloatingPlatform.class).getFirst();
        restored.update(6, null);
        restored.appendRenderCommands(new ArrayList<>());
        verify(renderer).drawFrameIndex(eq(8), anyInt(), anyInt(), eq(false), eq(false));
    }
}
