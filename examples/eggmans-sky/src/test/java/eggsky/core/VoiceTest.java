package eggsky.core;

import com.openggf.mods.scene.SceneAudio;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The system voice's queue: what the player hears, and when. */
class VoiceTest {
    /** Records the announcements the host accepted. */
    private static final class Heard implements SceneAudio {
        final List<String> clips = new ArrayList<>();
        @Override public void playMusic(int musicId) { }
        @Override public void playSfx(int sfxId) { }
        @Override public boolean playSfx(String localName) { clips.add(localName); return true; }
        @Override public void fadeOutMusic() { }
        @Override public void stopMusic() { }
    }

    private static void run(Voice voice, Heard audio, long from, long to) {
        for (long t = from; t < to; t++) {
            voice.update(audio, t);
        }
    }

    @Test void speaksByDefaultAndTheSettingSilencesIt() {
        Voice voice = new Voice();
        assertTrue(voice.enabled(), "the system voice is on unless the player turns it off");
        Heard audio = new Heard();
        voice.say(VoiceLine.LANDED);
        run(voice, audio, 0, 2);
        assertEquals(List.of("voice-landed"), audio.clips);
        voice.enabled(false);
        voice.say(VoiceLine.LAUNCHING);
        run(voice, audio, 200, 600);
        assertEquals(List.of("voice-landed"), audio.clips, "muted: nothing more is spoken");
    }

    @Test void launchingDropsTheLandingsWaitingNews() {
        // Measured on a quick launch: "planet discovered" waited behind "landed", lost to the higher-priority
        // "launching" and was then spoken during the climb out.
        Voice voice = new Voice();
        Heard audio = new Heard();
        voice.say(VoiceLine.LANDED);
        run(voice, audio, 0, 1);
        voice.say(VoiceLine.PLANET_DISCOVERED);
        voice.say(VoiceLine.HEAT);
        run(voice, audio, 1, 60);
        voice.leftSurface();
        voice.say(VoiceLine.LAUNCHING);
        run(voice, audio, 60, 1200);
        assertEquals(List.of("voice-landed", "voice-launching"), audio.clips);
    }
}
