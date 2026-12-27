package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import java.util.List;
import static org.mockito.Mockito.*;

class TestFragmentArt {
    @Test
    void fragmentArt() throws Exception {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var fragment = new CollapsingPlatformObjectInstance.CollapsingPlatformFragmentInstance(new ObjectSpawn(160, 112, 0x1F, 0, 0, false, 0));
        fragment.setServices(services);
        fragment.appendRenderCommands(new java.util.ArrayList<>());
        verify(services.renderManager()).getRenderer(anyString());
    }
}
