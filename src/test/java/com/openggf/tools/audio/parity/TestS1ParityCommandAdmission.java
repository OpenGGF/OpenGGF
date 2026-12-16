package com.openggf.tools.audio.parity;

import com.openggf.audio.session.SmpsChipWrite;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.game.sonic1.audio.Sonic1SmpsCompatibilityPolicy;
import com.openggf.game.sonic1.audio.Sonic1SmpsConstants;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_1)
class TestS1ParityCommandAdmission {
    @Test
    void oneUpRetainsRequestsButRefusesBothNormalAndSpecialEffects() {
        var ordinary = capture(Sonic1Music.GHZ, Map.of());
        var extraLife = capture(Sonic1Music.EXTRA_LIFE, Map.of());
        for (var effect : List.of(Sonic1Sfx.JUMP, Sonic1Sfx.WATERFALL)) {
            var requests = Map.of(1, List.of(effect.id));
            var refused = capture(Sonic1Music.EXTRA_LIFE, requests);
            assertEquals(requests.get(1), refused.get(1).dispatches());
            for (int i = 1; i < refused.size(); i++) {
                assertEquals(extraLife.get(i).tracks(), refused.get(i).tracks());
                assertEquals(extraLife.get(i).events(), refused.get(i).events());
            }
            assertNotEquals(ordinary.get(1).events(), capture(Sonic1Music.GHZ, requests).get(1).events());
        }
    }

    @Test
    void globalStopUsesTheLiveProgramWithoutVoiceRestoresAndReleasesTheBlock() {
        var ticks = capture(Sonic1Music.FZ, Map.of(1, List.of(Sonic1Sfx.RING.id),
                2, List.of(Sonic1SmpsConstants.CMD_STOP_ALL)));
        assertTrue(ticks.get(1).tracks().stream().anyMatch(t -> Boolean.TRUE.equals(t.overridden())));
        var program = Sonic1SmpsCompatibilityPolicy.INSTANCE.stopAll().writes().stream()
                .map(write -> switch (write) {
                    case SmpsChipWrite.Ym2612(int port, int register, int value) ->
                            AudioParityChipWrite.ym2612(port, register, value);
                    case SmpsChipWrite.Psg(int value) -> AudioParityChipWrite.psg(value);
                }).toList();
        assertEquals(program, ticks.get(2).events());
        assertFalse(ticks.get(2).tracks().stream().anyMatch(AudioParityTrackState::active));
        assertEquals(0, ticks.get(2).global().tempoTimeout());
        assertTrue(ticks.get(3).events().isEmpty());
        var interrupted = capture(Sonic1Music.EXTRA_LIFE, Map.of(1, List.of(Sonic1SmpsConstants.CMD_STOP_ALL),
                2, List.of(Sonic1Sfx.JUMP.id)));
        assertFalse(interrupted.get(2).events().isEmpty());
    }

    private static List<AudioParityTick> capture(Sonic1Music music, Map<Integer, List<Integer>> requests) {
        try (var rom = S1OpenGgfAudioCapture.openRom(RomTestUtils.ensureSonic1RomAvailable().toPath());
                var ticks = new S1OpenGgfSfxAudioCapture.CaptureIterator(rom, music.id, 4, requests)) {
            return List.of(ticks.next(), ticks.next(), ticks.next(), ticks.next());
        }
    }
}
