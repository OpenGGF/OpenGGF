package com.openggf.game.sonic2.objects.bosses;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.junit.jupiter.api.Assertions.*;

class TestCnzBossDive {
    @Test
    void lowerFieldSurvivesReturnToPatrol() {
        var boss = new Sonic2CNZBossInstance(new ObjectSpawn(0x2A46, 0x654, 0x51, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());
        var player = mock(AbstractPlayableSprite.class);
        when(player.getCentreX()).thenReturn((short) 0x2980);
        when(player.getCentreY()).thenReturn((short) 0x690);
        int tick = 1;
        while (tick < 180 && boss.getState().routine == 0) boss.update(tick++, player);
        assertEquals(4, boss.getState().routine);
        while (tick < 300 && boss.getState().routine == 4) boss.update(tick++, player);
        assertEquals(0, boss.getState().routine);
        var regions = boss.getMultiTouchRegions();
        assertNotNull(regions);
        assertEquals(2, regions.length);
        assertEquals(0x8A, regions[0].collisionFlags());
        assertEquals(0x0F, regions[1].collisionFlags());
    }
}
