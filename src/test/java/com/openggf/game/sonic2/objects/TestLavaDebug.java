package com.openggf.game.sonic2.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.sonic2.runtime.HtzRuntimeState;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import java.util.ArrayList;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;

class TestLavaDebug {
    @ParameterizedTest
    @CsvSource({"4,0", "6,0", "2,0.5"})
    void debugViewMarksOnlyHarmfulSubtypesRed(int subtype, float green) throws Exception {
        var lava = new RisingLavaObjectInstance(new ObjectSpawn(160, 112, 0x30, subtype, 0, false, 0), "lava");
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        lava.setServices(services);
        var routeEnabled = RisingLavaObjectInstance.class.getDeclaredField("routeEnabled");
        routeEnabled.setAccessible(true);
        routeEnabled.set(lava, true);
        when(services.configuration().getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED)).thenReturn(true);
        var zone = mock(HtzRuntimeState.class);
        when(zone.earthquakeActive()).thenReturn(true);
        when(services.zoneRuntimeRegistry().currentAs(HtzRuntimeState.class)).thenReturn(Optional.of(zone));
        var commands = new ArrayList<GLCommand>();
        lava.appendRenderCommands(commands);
        assertFalse(commands.isEmpty());
        assertEquals(green, commands.getFirst().getColour2());
    }
}
