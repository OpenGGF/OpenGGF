package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestCpzFloorAnimation {
    @Test
    void cpzFloorAnimation() throws Exception {
        var item = new CPZBossContainerFloor(new ObjectSpawn(160, 112, 0x5D, 0, 0, false, 0),null,null,false);
        var anim = CPZBossContainerFloor.class.getDeclaredField("anim");
        anim.setAccessible(true);
        anim.set(item, 10);
        var step = CPZBossContainerFloor.class.getDeclaredMethod("animate");
        step.setAccessible(true);
        for (int i=0;i<256 && anim.getInt(item)==10;i++) step.invoke(item);
        assertEquals(9,anim.getInt(item));
    }
}
