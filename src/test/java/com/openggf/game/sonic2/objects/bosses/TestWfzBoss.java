package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import static org.mockito.Mockito.*;

class TestWfzBoss {
    @Test
    void childPrioritiesLaserAimAndDefeatClock() throws Exception {
        int[] count = {0};
        var boss = ObjectConstructionContext.construct(new TestObjectServices().withIsolatedObjectManager(),
                () -> new Sonic2WFZBossInstance(new ObjectSpawn(160, 112, 0xC5, 0, 0, false, 0)) {
            @Override protected void spawnDefeatExplosion() { count[0]++; }
        });
        boss.getState().x = 160;
        var services = mock(ObjectServices.class);
        boss.setServices(services);
        var left = mock(AbstractPlayableSprite.class);
        var right = mock(AbstractPlayableSprite.class);
        when(left.getCentreX()).thenReturn((short) 40);
        when(right.getCentreX()).thenReturn((short) 161);
        when(services.playerQuery()).thenReturn(new ObjectPlayerQuery(() -> left, () -> List.of(right)));
        boss.signalLaserExtended();
        var laser = Sonic2WFZBossInstance.class.getDeclaredMethod("updateSpawnLaser", AbstractPlayableSprite.class);
        laser.setAccessible(true);
        laser.invoke(boss, left);
        int direction = boss.getState().xVel;
        var timer = Sonic2WFZBossInstance.class.getDeclaredField("defeatTimer");
        timer.setAccessible(true);
        timer.setInt(boss, 42);
        var step = Sonic2WFZBossInstance.class.getDeclaredMethod("updateDefeat", int.class);
        step.setAccessible(true);
        step.invoke(boss, 8);
        assertAll(
                () -> assertEquals(1, new Sonic2WFZBossInstance.WFZLaserWall(boss, 0, 0).getPriorityBucket()),
                () -> assertEquals(5, new Sonic2WFZBossInstance.WFZPlatformReleaser(boss).getPriorityBucket()),
                () -> assertEquals(5, new Sonic2WFZBossInstance.WFZFloatingPlatform(boss, 0, 0).getPriorityBucket()),
                () -> assertTrue(direction > 0),
                () -> assertEquals(1, count[0]));
    }
}
