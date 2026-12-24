package com.openggf.mods.scene;

/**
 * A sample a scene started with {@link SceneAudio#playSample}. Use it on the engine thread. Once the
 * sample has ended, or the scene has closed or been suspended, these calls do nothing.
 */
@com.openggf.game.ModApi
public interface SceneVoice {
    /** Whether the sample is still sounding. */
    boolean playing();

    /**
     * Changes the volume and stereo position, smoothly over one sixtieth of a second.
     *
     * @param volume 0 (silent) to 1, before the player's sound-effect volume
     * @param pan    -1 (left) to 1 (right)
     */
    void set(float volume, float pan);

    /** Fades the sample out over one sixtieth of a second. */
    void stop();
}
