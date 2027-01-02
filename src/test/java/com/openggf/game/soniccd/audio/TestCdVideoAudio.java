package com.openggf.game.soniccd.audio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TestCdVideoAudio {
    @Test
    void videoTakesTheDriveFromTheFinalBossAndLeavesOnlyItsOwnPcm() {
        // A sector of constant samples makes any surviving CD audio visible in the mix.
        var audio = new CdSubCpuAudio(() -> new CdCddaPlayer.TrackSource() {
            @Override public long programFrames(int track) { return 1; }
            @Override public byte[] readFrames(int track, long start, int count) {
                byte[] sector = new byte[2352];
                java.util.Arrays.fill(sector, (byte) 1);
                return sector;
            }
        });
        audio.bindOutputRate(44_100);
        audio.submit(CdSubCpuAudio.commandId("SCMD_FINALMUS"));
        var checkpoint = audio.rewindAdapter().capture();
        assertEquals(25, checkpoint.cdda().track());

        var film = audio.beginProgramPcm();
        assertEquals(0, audio.state().cdda().track());
        film.sample(0x00110022);
        film.sample(0);
        short[] mix = new short[4];
        audio.render(mix, 2);
        assertArrayEquals(new short[] {0, 0, 17, 34}, mix);
        audio.endProgramPcm();
        assertEquals(0, audio.state().cdda().track());
        audio.rewindAdapter().restore(checkpoint);
        assertEquals(checkpoint, audio.state());
    }
}
