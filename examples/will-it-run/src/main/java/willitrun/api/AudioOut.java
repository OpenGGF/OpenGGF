// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

import java.util.Map;

/** OpenGGF's own audio engine, which plays everything: songs on its sound driver and chips, effects as its voices. */
public interface AudioOut {
    /** A sound effect while it plays. */
    interface Voice {
        boolean playing();
        void set(float volume, float pan);
        void stop();
    }

    /**
     * Starts a sound: signed mono samples, a volume from 0 to 1 and a position from -1 (left) to 1 (right). Null when it
     * could not be played.
     */
    Voice play(int sampleRate, short[] mono, float volume, float pan);

    /** Starts a song in place of the last, from the files of an SMPS package. */
    void song(Map<String, byte[]> smpsPackage);
    void stopSong();
    /** 0-100. */
    void songVolume(int percent);
}
