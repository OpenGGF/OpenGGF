// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

/** Plays songs and effects from the player's Sonic ROMs. */
public interface RomSounds {
    /** The game whose effects can be played now ("s1", "s2" or "s3k"), or null for none. */
    String effectsGame();
    void effect(int id);
    /** False when the song could not start. */
    boolean song(String game, int id);
    void stopSong();
}
