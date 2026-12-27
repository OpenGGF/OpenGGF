package com.openggf.game.sonic2.objects.bosses;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;
import com.openggf.game.GameStateManager;
import static org.mockito.Mockito.mock;

import static org.junit.jupiter.api.Assertions.*;

class TestArzHammerFall {
    @Test
    void hammerUsesItsLaunchVelocityBeforeGravity() throws Exception {
        var boss = new Sonic2ARZBossInstance(new ObjectSpawn(0x2AE0, 0x430, 0x89, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withGameState(mock(GameStateManager.class)));
        var init = Sonic2ARZBossInstance.class.getDeclaredMethod("finishInitialization");
        init.setAccessible(true);
        init.invoke(boss);
        boss.getState().routine = 8;
        boss.getState().defeated = true;
        field("hammerYPos").setInt(boss, 0x430 << 16);
        field("bossCountdown").setInt(boss, 0x79);
        for (int tick = 1; tick <= 4; tick++) boss.update(tick, null);
        assertEquals(0x423, field("sub3Y").getInt(boss));
        assertEquals(0x4235000, field("hammerYPos").getInt(boss));
    }

    private static java.lang.reflect.Field field(String name) throws Exception {
        var result = Sonic2ARZBossInstance.class.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }
}
