package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestRuinsRaft {
    @Test
    void detachedRaftLandsAtTheLiveSurfaceAndDriftsRight() throws Exception {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.currentLevel().getZoneIndex()).thenReturn(Sonic2ZoneConstants.ROM_ZONE_ARZ);
        when(services.featureZoneId()).thenReturn(Sonic2ZoneConstants.ROM_ZONE_ARZ);
        when(services.featureActId()).thenReturn(1);
        when(services.waterSystem().getWaterLevelY(Sonic2ZoneConstants.ROM_ZONE_ARZ, 1)).thenReturn(300);
        var parent = ObjectConstructionContext.construct(services, () -> new SwingingPlatformObjectInstance(
                new ObjectSpawn(160, 301, 0x15, 0x86, 0, false, 0), "raft"));
        var child = SwingingPlatformObjectInstance.class.getDeclaredConstructor(
                SwingingPlatformObjectInstance.class, int.class);
        child.setAccessible(true);
        var raft = child.newInstance(parent, -0x200);
        raft.setServices(services);
        raft.update(1, null);
        assertEquals(300, raft.getY());
        int landingX = raft.getX();
        raft.update(2, null);
        assertEquals(landingX + 1, raft.getX());
    }
}
