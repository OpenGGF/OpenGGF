package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import java.util.List;
import static org.mockito.Mockito.*;

class TestPlatformFlips {
    @Test
    void platformFlips() throws Exception {
        var item = new MTZPlatformObjectInstance(new ObjectSpawn(160,112,0x6B,0,3,false,0),"platform");
        var xFlip = MTZPlatformObjectInstance.class.getDeclaredField("xFlip");
        xFlip.setAccessible(true);
        xFlip.set(item, true);
        var flipState = MTZPlatformObjectInstance.class.getDeclaredField("flipState");
        flipState.setAccessible(true);
        flipState.set(item, 3);
        var s = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        item.setServices(s);
        when(s.currentZone()).thenReturn(com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ROM_ZONE_CPZ);
        var renderer = s.renderManager().getRenderer(com.openggf.game.sonic2.Sonic2ObjectArtKeys.CPZ_STAIR_BLOCK);
        when(renderer.isReady()).thenReturn(true);
        item.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(eq(2), anyInt(), anyInt(), eq(false),eq(false));
    }
}
