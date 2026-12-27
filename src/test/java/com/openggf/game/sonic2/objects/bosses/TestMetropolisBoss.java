package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.objects.bosses.Sonic2MTZBossInstance.MTZBossLaser;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestMetropolisBoss {
    private static final ObjectSpawn SPAWN = new ObjectSpawn(0x2B00, 100, 0x54, 0, 0, false, 0);

    @Test
    void partnerLaughAlternatesThenReturnsToIdle() throws Exception {
        var partner = mock(AbstractPlayableSprite.class);
        var services = new TestObjectServices().withSidekicks(List.of(partner)).withIsolatedObjectManager();
        var boss = ObjectConstructionContext.construct(services, () -> new Sonic2MTZBossInstance(SPAWN));
        boss.setServices(services);
        var lead = mock(AbstractPlayableSprite.class);
        when(partner.isHurt()).thenReturn(true, false);
        var tick = Sonic2MTZBossInstance.class.getDeclaredMethod("checkHit", AbstractPlayableSprite.class);
        tick.setAccessible(true);
        var face = Sonic2MTZBossInstance.class.getDeclaredField("faceFrame");
        face.setAccessible(true);
        for (int i = 0; i <= 64; i++) {
            tick.invoke(boss, lead);
            assertEquals(i == 64 ? 12 : 14 + ((i / 8) & 1), face.getInt(boss));
        }
    }

    @Test
    void restoredLaserReadsTheLiveMuzzleOnce() throws Exception {
        var services = new TestObjectServices().withCamera(new Camera()).withIsolatedObjectManager();
        var objects = services.objectManager();
        var boss = objects.createDynamicObject(() -> new Sonic2MTZBossInstance(SPAWN));
        for (String name : List.of("bossCountdown", "laserFireCount")) {
            var field = Sonic2MTZBossInstance.class.getDeclaredField(name);
            field.setAccessible(true);
            field.setInt(boss, 1);
        }
        var fire = Sonic2MTZBossInstance.class.getDeclaredMethod("fireLaser");
        fire.setAccessible(true);
        fire.invoke(boss);
        var original = objects.activeObjectsOfType(MTZBossLaser.class).getFirst();
        var rewind = objects.rewindSnapshottable();
        rewind.restore(rewind.capture());
        var restored = objects.activeObjectsOfType(Sonic2MTZBossInstance.class).getFirst();
        var laser = objects.activeObjectsOfType(MTZBossLaser.class).getFirst();
        assertNotSame(original, laser);
        restored.getState().x = 0x2B02;
        restored.getState().y = 104;
        restored.getState().renderFlags = 1;
        laser.update(1, null);
        assertEquals(111, laser.getY());
        assertEquals(0x2B0A, laser.getX());
        restored.getState().y = 120;
        laser.update(2, null);
        assertEquals(111, laser.getY());
        assertEquals(0x2B0E, laser.getX());
    }
}
