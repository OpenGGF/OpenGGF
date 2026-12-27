package com.openggf.audio;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.AudioKeyframeStore;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2AudioRules;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** Real songs, samples and load times: Sonic 2 unpacks most songs before it plays them. */
@RequiresRom(SonicGame.SONIC_2)
class TestSonic2RewindDuringMusicLoad {
    private final AudioManager audio = AudioManagerInternalAccess.createDeviceFreePresentation();

    @BeforeEach
    void install() throws IOException {
        var profile = new Sonic2AudioProfile();
        AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                profile, Sonic2AudioRules.RULES);
        audio.setSoundMap(profile.getSoundMap());
    }

    @AfterEach
    void close() { audio.destroy(); }

    @Test
    void lettingGoWhileTheSongIsStillLoadingReplaysWhatFollowedAndThenPlaysTheSong() {
        int song = Sonic2Music.CHEMICAL_PLANT.id;
        var keyframes = new AudioKeyframeStore();
        long frame = 10;
        audio.beginCommandTimelineFrame(frame);
        audio.playMusic(song);
        audio.presentFrame(PresentationMode.FORWARD);
        while (!loading()) {
            assertTrue(frame < 20, "the song has to spend some frames loading");
            audio.beginCommandTimelineFrame(++frame);
            audio.presentFrame(PresentationMode.FORWARD);
        }
        keyframes.capture(frame, audio);
        audio.beginCommandTimelineFrame(frame + 1);
        audio.setSpeedShoes(true);
        audio.presentFrame(PresentationMode.FORWARD);

        // Sound effects wait for the driver to finish loading; the speed shoes' tempo is noted at once.
        audio.beginReverseAudioPresentation();
        assertEquals(1, keyframes.replayToLogicalState(audio, frame + 1));
        assertTrue(audio.commitDeferredReverseLogicalRestore());
        audio.endReverseAudioPresentation();

        assertTrue(loading(), "the song goes on loading from where it was");
        for (int i = 0; i < 60 && loading(); i++) audio.presentFrame(PresentationMode.FORWARD);
        assertFalse(loading());
        assertTrue(audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                .anyMatch(entry -> !entry.sfx() && entry.source().id() == song), "the song starts");
    }

    private boolean loading() {
        return audio.captureLogicalSnapshot().presentation().smpsLogical().pendingService() != null;
    }
}
