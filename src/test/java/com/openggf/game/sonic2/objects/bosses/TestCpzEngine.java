package com.openggf.game.sonic2.objects.bosses;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import java.util.List;
import static org.mockito.Mockito.*;

class TestCpzEngine {
    @Test
    void cpzEngine() throws Exception {
        var boss = mock(Sonic2CPZBossInstance.class);
        when(boss.isBossDefeated()).thenReturn(true);
        var flame = new CPZBossFlame(new ObjectSpawn(160, 112, 0x5D, 0, 0, false, 0),boss);
        var s = mock(ObjectServices.class);
        flame.setServices(s);
        flame.appendRenderCommands(List.of());
        verify(s,never()).renderManager();
    }
}
