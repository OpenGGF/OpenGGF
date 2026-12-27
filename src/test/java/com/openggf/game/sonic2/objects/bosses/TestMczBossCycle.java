package com.openggf.game.sonic2.objects.bosses;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;
import com.openggf.camera.Camera;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.junit.jupiter.api.Assertions.*;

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
}
