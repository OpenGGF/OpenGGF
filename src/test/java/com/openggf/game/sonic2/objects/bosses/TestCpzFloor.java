package com.openggf.game.sonic2.objects.bosses;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TestCpzFloor {
    @Test
    void theReturningContainerReusesItsFloorButRefillsTheLiquid() {
        var boss = mock(Sonic2CPZBossInstance.class);
        when(boss.isContainerMoving()).thenReturn(true);
        when(boss.isContainerReturning()).thenReturn(true);
        var services = new TestObjectServices().withIsolatedObjectManager();
        var container = new CPZBossContainer(new ObjectSpawn(160, 112, 0x5D, 0, 0, false, 0), boss);
        container.setServices(services);
        for (int pass = 0; pass < 3; pass++) container.update(pass, null);
        verify(boss).onContainerCycleComplete();
        var children = services.objectManager().getActiveObjects();
        assertEquals(2, children.stream().filter(CPZBossContainerExtend.class::isInstance).count());
        assertEquals(1, children.stream().filter(CPZBossContainerFloor.class::isInstance).count());
    }
}
