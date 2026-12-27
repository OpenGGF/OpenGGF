package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestMczBossCycle {
    @Test
    void offscreenEscapeLeavesTheCapsuleToTheLevelLayout() {
        Camera camera = mock(Camera.class);
        when(camera.getMaxX()).thenReturn((short) 0x2240);
        var services = new TestObjectServices().withCamera(camera).withIsolatedObjectManager();
        var boss = new Sonic2MCZBossInstance(new ObjectSpawn(0x2440, 0x660, 0x57, 0, 0, false, 0)) {
            @Override protected boolean isOnScreen() { return false; }
        };
        boss.setServices(services);
        boss.update(0, null);
        boss.getState().routineSecondary = 0xC;
        boss.getState().defeated = true;
        boss.update(1, null);
        assertTrue(boss.isDestroyed());
        assertTrue(services.objectManager().getActiveObjects().isEmpty());
    }

    @Test
    void sideDrillPersistsThroughTheFirstSixtyRisingPasses() {
        var boss = new Sonic2MCZBossInstance(new ObjectSpawn(0x21A0, 0x560, 0x57, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());
        boss.update(0, null);
        var state = boss.getState();
        state.routineSecondary = 4;
        state.yFixed = 0x660 << 16;
        state.yVel = 0;
        boss.update(1, null);
        // 100 stationary passes and 64 steps of -2 from $21A0 to $2120.
        for (int i = 2; i <= 165; i++) boss.update(i, null);
        assertEquals(0, state.routineSecondary);
        assertEquals(0x2120, state.x);
        for (int i = 166; i <= 225; i++) {
            var regions = boss.getMultiTouchRegions();
            assertEquals(2, regions.length);
            assertEquals(0x20F0, regions[0].x());
            assertEquals(0x664, regions[0].y());
            boss.update(i, null);
        }
        assertEquals(3, boss.getMultiTouchRegions().length);
        assertEquals(0x640, boss.getMultiTouchRegions()[0].y());
    }

    @Test
    void flippedDrillsCrossAtTheShippedSpeed() throws Exception {
        var boss = new Sonic2MCZBossInstance(new ObjectSpawn(0x21A0, 0x560, 0x57, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withGameState(mock(GameStateManager.class)));
        boss.update(0, null);
        var state = boss.getState();
        state.routineSecondary = 8;
        state.defeated = true;
        state.y = 0x660;
        state.yFixed = state.y << 16;
        field("flipped").setBoolean(boss, true);
        field("countdown").setInt(boss, 0x7A);
        boss.update(1, null);
        assertEquals(0x21C8 << 16, field("leftDiggerXFixed").getInt(boss));
        boss.update(2, null);
        assertEquals(0x21C7 << 16, field("leftDiggerXFixed").getInt(boss));
        assertEquals(0x21A1 << 16, field("rightDiggerXFixed").getInt(boss));
        assertEquals(0x65C8000, field("leftDiggerYFixed").getInt(boss));
        boss.update(3, null);
        assertEquals(0x6593800, field("rightDiggerYFixed").getInt(boss));
    }

    private static java.lang.reflect.Field field(String name) throws Exception {
        var result = Sonic2MCZBossInstance.class.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }
}
