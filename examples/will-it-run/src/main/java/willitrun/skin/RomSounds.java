// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

/** Plays songs and effects from the player's Sonic ROMs, by the ids their own sound drivers use. */
public interface RomSounds {
    void effect(String game, int id);
    /** Starts a song in place of the last. False, and silent, when it could not. */
    boolean song(String game, int id);
    /** Plays a sound of the look's own: signed mono samples and a volume from 0 to 1. */
    void sample(int sampleRate, short[] mono, float volume);
}
