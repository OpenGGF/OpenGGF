// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneRomArt;
import willitrun.skin.RomSounds;

/** Songs come from any supplied ROM; effects only from the game that is running. */
final class RomSound implements RomSounds {
    private final SceneAudio audio;
    private final String game;

    RomSound(SceneAudio audio, SceneArt art) {
        this.audio = audio;
        SceneRomArt running = art.rom();
        String id = running == null ? "" : running.gameId();
        game = id.equals("s1") || id.equals("s2") || id.equals("s3k") ? id : null;
    }

    @Override public String effectsGame() { return game; }
    @Override public void effect(int id) { audio.playSfx(id); }
    @Override public boolean song(String from, int id) { return audio.playMusic(from, id); }
    @Override public void stopSong() { audio.stopMusic(); }
}
