package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestLavaDebug {
    @Test
    void debugViewMarksBothHarmfulSubtypesRed() throws Exception {
        var item = new RisingLavaObjectInstance(new ObjectSpawn(160,112,0x30,4,0,false,0),"lava");
        var s=mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        item.setServices(s);
        var routeEnabled = RisingLavaObjectInstance.class.getDeclaredField("routeEnabled");
        routeEnabled.setAccessible(true);
        routeEnabled.set(item, true);
        when(s.configuration().getBoolean(com.openggf.configuration.SonicConfiguration.DEBUG_VIEW_ENABLED)).thenReturn(true);
        var zone=mock(com.openggf.game.sonic2.runtime.HtzRuntimeState.class);
        when(zone.earthquakeActive()).thenReturn(true);
        when(s.zoneRuntimeRegistry().currentAs(com.openggf.game.sonic2.runtime.HtzRuntimeState.class))
                .thenReturn(java.util.Optional.of(zone));
        var out=new java.util.ArrayList<com.openggf.graphics.GLCommand>();
        item.appendRenderCommands(out);
        assertFalse(out.isEmpty());
        assertEquals(0f,out.getFirst().getColour2());
    }
}
