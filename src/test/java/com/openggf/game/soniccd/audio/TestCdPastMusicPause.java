package com.openggf.game.soniccd.audio;

import com.openggf.audio.StreamedMusicPort;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.Sonic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestCdPastMusicPause {
    @Test
    void pastPauseCommandsReachTheReplacementTrackAndStillGoToThePcmDriver() {
        var module = new SonicCdGameModule();
        var profile = (SonicCdAudioProfile) module.getAudioProfile();
        var player = new Sonic("sonic", (short) 0, (short) 0);
        var stream = mock(StreamedMusicPort.class);
        var stage = CdStagePayload.R11B;
        CdTimeTravel.of(module).levelStart(stage);
        int track = SonicCdAudioProfile.stageMusicCommand(stage);
        when(stream.hasStockOverride(track)).thenReturn(true);
        assertTrue(profile.routeMusicRequest(track, stream));
        var services = new TestObjectServices() {
            @Override public void playMusic(int command) {
                assertFalse(profile.routeMusicRequest(command, stream));
            }
        }.withGameModule(module);

        CdSoundRequests.setLevelMusicPaused(services, player, true);
        verify(stream).pause(StreamedMusicPort.PAUSE_APP);
        CdSoundRequests.setLevelMusicPaused(services, player, false);
        verify(stream).resume(StreamedMusicPort.PAUSE_APP);
        services.playMusic(CdSoundRequests.YES_VOICE);
        verifyNoMoreInteractions(ignoreStubs(stream));
    }
}
