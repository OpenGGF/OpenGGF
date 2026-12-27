package com.openggf.game.sonic2.competition.state;

import com.openggf.game.GameServices;
import com.openggf.game.GameStateManager;
import com.openggf.game.nativemenu.NativeMenuHostContext;
import com.openggf.game.sonic2.competition.Sonic2CompetitionVisit;
import com.openggf.game.sonic2.options.Sonic2OptionsState;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_2)
class TestPauseUnlock {
    @Test
    void competitionInheritsTheUnlockedPauseControl() throws Exception {
        var context = mock(NativeMenuHostContext.class, RETURNS_DEEP_STUBS);
        when(context.engine().roms().getRom()).thenReturn(GameServices.rom().getRom());
        var options = mock(Sonic2OptionsState.class);
        when(options.isSlowMotionUnlocked()).thenReturn(true);
        var visit = new Sonic2CompetitionVisit(context, options, true, false, zone -> true,
                mock(Sonic2TeleportPorts.ObjectFields.class), new GameStateManager());
        try {
            assertTrue(visit.controls().getAsBoolean());
        } finally {
            visit.reset();
        }
    }
}
