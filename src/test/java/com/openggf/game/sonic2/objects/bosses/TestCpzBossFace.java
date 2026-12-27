package com.openggf.game.sonic2.objects.bosses;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.junit.jupiter.api.Assertions.*;

class TestCpzBossFace {
    @Test
    void hitAndPartnerLaughReturnToNormalAfterTheScriptCommand() throws Exception {
        var spawn = new ObjectSpawn(0x2B80, 0x4B0, 0x5D, 0, 0, false, 0);
        var boss = new Sonic2CPZBossInstance(spawn);
        var face = new CPZBossRobotnik(spawn, boss);
        var partner = mock(AbstractPlayableSprite.class);
        face.setServices(new TestObjectServices().withSidekicks(java.util.List.of(partner)));
        var frame = CPZBossRobotnik.class.getDeclaredField("mappingFrame");
        frame.setAccessible(true);

        face.setAnim(2);
        for (int i = 1; i <= 49; i++) face.update(i, null);
        assertEquals(5, frame.getInt(face));
        face.update(50, null);
        assertEquals(1, frame.getInt(face));

        when(partner.isHurt()).thenReturn(true);
        face.update(51, null);
        assertEquals(3, frame.getInt(face));
        when(partner.isHurt()).thenReturn(false);
        for (int i = 52; i <= 99; i++) face.update(i, null);
        assertEquals(4, frame.getInt(face));
        face.update(100, null);
        assertEquals(1, frame.getInt(face));
    }
}
