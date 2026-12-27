package com.openggf.game.sonic2.specialstage;

import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageViewport;
import com.openggf.graphics.GraphicsManager;
import com.openggf.game.sonic2.competition.Sonic2CompetitiveSpecialStageAdapter;
import com.openggf.game.sonic2.competition.specialstage.CompetitiveHalfpipeRomData;
import com.openggf.game.sonic2.competition.specialstage.Sonic2CompetitiveHalfpipe;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_2)
class TestCompetitiveBombSound {
    @Test
    void oneAcceptedHitWithRingsPlaysOneSpillAcrossBothPlayers() throws Exception {
        var data = new CompetitiveHalfpipeRomData(GameServices.rom().getRom());
        var audio = mock(AudioManager.class);
        var input = mock(InputHandler.class);
        when(input.logical()).thenReturn(LogicalInputSnapshot.neutral());
        var graphics = new GraphicsManager();
        graphics.initHeadless();
        try (var pipe = new Sonic2CompetitiveHalfpipe(data, graphics,
                SpecialStageViewport.nativeViewport(), audio, () -> 0)) {
            pipe.setLiveLagSimulationEnabled(false);
            pipe.loadCompetitiveStage(0, mock(Sonic2CompetitiveSpecialStageAdapter.Events.class));
            try (var services = mockStatic(GameServices.class, CALLS_REAL_METHODS)) {
                services.when(GameServices::audio).thenReturn(audio);
                for (int i = 0; i < 600 && pipe.phase() != Sonic2CompetitiveHalfpipe.Phase.RUNNING; i++) {
                    pipe.step(input);
                }
                assertEquals(Sonic2CompetitiveHalfpipe.Phase.RUNNING, pipe.phase());
                pipe.player(1).collectRing();
                pipe.player(0).triggerHit();
                pipe.player(1).triggerHit();
                pipe.step(input);
                assertTrue(pipe.player(0).isHurt());
                assertTrue(pipe.player(1).isHurt());
                assertEquals(0, pipe.player(0).getRings());
                assertEquals(1, pipe.player(1).getRings());
                verify(audio).playSfx(GameSound.RING_SPILL);
            }
        }
    }
}
