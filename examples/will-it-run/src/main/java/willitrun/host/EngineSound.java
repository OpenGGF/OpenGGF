// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneVoice;
import java.util.Map;
import willitrun.api.AudioOut;
import willitrun.skin.RomSounds;

/** Hands Doom's sound, and the Sonic look's, to OpenGGF's audio engine. */
final class EngineSound implements AudioOut, RomSounds {
    /** Doom's samples use the whole 8 bits and the chips play far below that, so guns at full level drown the song. */
    private static final float SAMPLES = 0.5f;

    private record Playing(SceneVoice voice) implements Voice {
        @Override public boolean playing() { return voice.playing(); }
        @Override public void set(float volume, float pan) { voice.set(volume * SAMPLES, pan); }
        @Override public void stop() { voice.stop(); }
    }

    private final SceneAudio audio;

    EngineSound(SceneAudio audio) { this.audio = audio; }

    @Override public Voice play(int sampleRate, short[] mono, float volume, float pan) {
        return audio.playSample(sampleRate, mono, volume * SAMPLES, pan).map(Playing::new).orElse(null);
    }

    @Override public void song(Map<String, byte[]> smpsPackage) { audio.playMusic(smpsPackage); }
    @Override public void stopSong() { audio.stopMusic(); }
    @Override public void songVolume(int percent) { audio.setMusicVolumePercent(percent); }

    @Override public boolean song(String game, int id) { return audio.playMusic(game, id); }
    @Override public void effect(String game, int id) { audio.playSfx(game, id); }
    @Override public void sample(int sampleRate, short[] mono, float volume) { audio.playSample(sampleRate, mono, volume * SAMPLES, 0); }
}
