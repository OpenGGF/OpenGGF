package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import java.util.List;
import static org.mockito.Mockito.*;

class TestBlueBalls {
    @Test
    void blueBalls() throws Exception {
        var item = new BlueBallsObjectInstance(new ObjectSpawn(160,112,0x1D,0,1,false,0),"block");
        var s=mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        item.setServices(s);
        var renderer = s.renderManager().getRenderer(com.openggf.game.sonic2.Sonic2ObjectArtKeys.BLUE_BALLS);
        when(renderer.isReady()).thenReturn(true);
        item.appendRenderCommands(List.of());
        verify(renderer,atLeastOnce()).drawFrameIndex(anyInt(),anyInt(),anyInt(),eq(false),eq(false));
    }
}
