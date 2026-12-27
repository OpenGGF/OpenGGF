package com.openggf.game.sonic2;

import com.openggf.game.GameServices;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageDataLoader;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageManager;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStagePlayer;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_2)
class TestDebugRings {
    @Test
    void debugCompletionUsesTheEmeraldGateForTheActiveRoster() throws Exception {
        var manager = mock(Sonic2SpecialStageManager.class);
        when(manager.getDataLoader()).thenReturn(new Sonic2SpecialStageDataLoader(GameServices.rom().getRom()));
        var sonic = mock(Sonic2SpecialStagePlayer.class);
        var tails = mock(Sonic2SpecialStagePlayer.class);
        var provider = new Sonic2SpecialStageProvider(manager);
        when(manager.getSonicPlayer()).thenReturn(sonic);
        assertEquals(130, provider.getDebugCompletionRingCount(0));
        when(manager.getTailsPlayer()).thenReturn(tails);
        assertEquals(140, provider.getDebugCompletionRingCount(0));
        when(manager.getSonicPlayer()).thenReturn(null);
        assertEquals(130, provider.getDebugCompletionRingCount(0));
    }
}
