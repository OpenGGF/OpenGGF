package com.openggf.game.sonic2.specialstage;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestResultsColors {
    @Test
    @com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_2)
    void resultsColors() throws Exception {
        var item=new Sonic2SpecialStageResultsScreen(0,true,0,1,mock(ObjectServices.class, RETURNS_DEEP_STUBS));
        var rom = com.openggf.game.GameServices.rom().getRom();
        var m=Sonic2SpecialStageResultsScreen.class.getDeclaredMethod("loadPalette",com.openggf.data.Rom.class);
        m.setAccessible(true);
        m.invoke(item,rom);
        var resultsPalettes = Sonic2SpecialStageResultsScreen.class.getDeclaredField("resultsPalettes");
        resultsPalettes.setAccessible(true);
        var palettes = (com.openggf.level.Palette[]) resultsPalettes.get(item);
        assertTrue(java.util.Arrays.stream(palettes).flatMap(line -> java.util.Arrays.stream(line.colors))
                .anyMatch(c -> (c.r & 255) == 255 && (c.g & 255) == 255 && (c.b & 255) == 255));
    }

    @Test
    void resultsEmeraldsAreVisibleOnOddInterruptsOnly() throws Exception {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        when(services.gameState().hasEmerald(0)).thenReturn(true);
        var screen = new Sonic2SpecialStageResultsScreen(0, true, 0, 1, services);
        var clock = screen.getClass().getDeclaredField("vIntRunCount");
        clock.setAccessible(true);
        var draw = screen.getClass().getDeclaredMethod("renderEmeraldsPlaceholder",
                java.util.List.class, int.class, int.class, float.class);
        draw.setAccessible(true);
        var commands = new java.util.ArrayList<com.openggf.graphics.GLCommand>();
        clock.setInt(screen, 1);
        draw.invoke(screen, commands, 0, 0, 1f);
        assertFalse(commands.isEmpty());
        commands.clear();
        clock.setInt(screen, 2);
        draw.invoke(screen, commands, 0, 0, 1f);
        assertTrue(commands.isEmpty());
    }
}
