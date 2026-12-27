package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import static org.mockito.Mockito.*;

class TestLavaAnimation {
    @Test
    void lavaAnimation() throws Exception {
        var smoke = new HTZBossSmokeParticle(160,112);
        var f = HTZBossSmokeParticle.class.getDeclaredField("animFrame");
        f.setAccessible(true);
        for(int i=0;i<17;i++) smoke.update(i, null);
        assertEquals(0,f.getInt(smoke));
        smoke.update(17, null);
        assertEquals(1,f.getInt(smoke));
    }

    @Test
    void lavaBallHoldsEachPoseForFourMoves() throws Exception {
        var boss = new Sonic2HTZBossInstance(new ObjectSpawn(0x3040, 0x580, 0x52, 0, 0, false, 0));
        var ball = new HTZBossLavaBall(boss, 0x3040, 0x580, true, false);
        var frame = HTZBossLavaBall.class.getDeclaredField("animFrame");
        frame.setAccessible(true);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(TerrainCheckResult.noCollision());
            for (int move = 1; move <= 12; move++) {
                boss.getState().lastUpdatedVIntRunCount = move;
                ball.update(move, null);
                assertEquals(((move - 1) / 4) % 2, frame.getInt(ball), "move " + move);
            }
        }
    }
}
