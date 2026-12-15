package com.openggf.game.sonic2.audio;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.AudioRules;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.data.Rom;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class TestSonic2SoundRequestPipeline {
    @Test
    void soundTestZeroLeavesTheDriverReadyForQueuedEffects() {
        var requests = new Sonic2SoundRequestPipeline<String>();
        requests.submitMusic(0x80, "Sound Test 00");
        requests.submitSound(Sonic2Sfx.RING_RIGHT.id, "ring");
        requests.bridge();
        requests.cycleQueue();
        assertEquals("ring", requests.dispatchQueuedRequest().payload());
        assertEquals(Sonic2SoundRequestPipeline.MusicBridgeKind.IDLE, requests.bridge().music().kind());
    }

    @Test
    void retriggeredOneUpRestoresTheOriginalSongsVoiceTableAfterRewind() {
        var requests = new Sonic2SoundRequestPipeline<String>();
        requests.onMusicPlaybackInitialized(0x1234);
        requests.onOneUpStarted();
        requests.onMusicPlaybackInitialized(0x5600);

        var restored = new Sonic2SoundRequestPipeline<String>();
        restored.restore(requests.snapshot());
        restored.onOneUpStarted();
        restored.onMusicPlaybackInitialized(0x5600);
        restored.onOneUpRestored();

        restored.submitMusic(Sonic2Music.HILL_TOP.nativeId, "song");
        restored.submitMusic(Sonic2Music.GOT_EMERALD.nativeId, "jingle");
        assertEquals("song", restored.bridge().music().payload());
        restored.dispatchQueuedRequest();
        assertEquals("jingle", restored.bridge().music().payload());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void previousSongHeaderProtectsTheEmeraldJingleUntilAStopClearsIt() {
        var audio = AudioManagerInternalAccess.createDeviceFreePresentation();
        try (var rom = new Rom()) {
            assertTrue(rom.open(RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath()));
            var transfers = new ArrayList<Sonic2SoundRequestService.Transfer>();
            var profile = new Sonic2AudioProfile(event -> {
                if (event instanceof Sonic2SoundRequestService.Transfer transfer && transfer.slot3Alias()) {
                    transfers.add(transfer);
                }
            });
            AudioManagerInternalAccess.installMatchedSource(audio, rom, profile, AudioRules.DEFAULT);

            // sndDriverInput (s2.asm:1306-1329), fixBugs=0. Before the first song,
            // the fourth SFX transfer consumes Music1 through the clear VoiceTblPtr byte.
            assertEquals(Sonic2Music.HILL_TOP.id, playLastSoundAndJingle(audio));
            assertEquals(Sonic2Music.GOT_EMERALD.nativeId, transfers.getFirst().rawRequestId());
            transfers.clear();

            // With a nonzero low byte the second request survives until the next service.
            assertEquals(Sonic2Music.GOT_EMERALD.id, playLastSoundAndJingle(audio));
            assertTrue(transfers.isEmpty());

            audio.playMusicMailboxNativeRequest(Sonic2SmpsConstants.CMD_STOP_ALL);
            audio.presentFrame(PresentationMode.FORWARD);
            assertEquals(Sonic2Music.HILL_TOP.id, playLastSoundAndJingle(audio));
            assertEquals(Sonic2Music.GOT_EMERALD.nativeId, transfers.getFirst().rawRequestId());
        } finally {
            audio.destroy();
        }
    }

    private static int playLastSoundAndJingle(AudioManager audio) {
        audio.playMusicMailboxNativeRequest(Sonic2Music.HILL_TOP.nativeId);
        audio.playMusic(Sonic2Music.GOT_EMERALD.id);
        for (int i = 0; i < 20; i++) audio.presentFrame(PresentationMode.FORWARD);
        return audio.captureLogicalSnapshot().presentation().activeMusic().musicId();
    }
}
