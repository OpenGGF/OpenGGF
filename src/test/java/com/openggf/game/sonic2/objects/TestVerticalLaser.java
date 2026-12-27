package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.*;

class TestVerticalLaser {
    @Test
    void firstVisiblePassFollowsInitializationAndOneHiddenTick() {
        var laser = new VerticalLaserObjectInstance(new ObjectSpawn(160, 112, 0xB6, 0, 0, false, 0), 160, 112);
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        laser.setServices(services);
        var renderer = services.renderManager().getRenderer(Sonic2ObjectArtKeys.WFZ_VERTICAL_LASER);
        when(renderer.isReady()).thenReturn(true);
        for (int tick = 1; tick <= 5; tick++) {
            laser.update(tick, null);
            laser.appendRenderCommands(List.of());
            verify(renderer, times((tick - 1) / 2)).drawFrameIndex(0, 160, 112, false, false);
        }
    }
}
