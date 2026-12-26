package com.openggf.mods.scene;

/**
 * Plays ROM music/effects by driver ID and this scene owner's declared creator SFX.
 * For Sonic 3 &amp; Knuckles, music 0x01 is Angel Island Act 1 and SFX 0x33 is the ring sound.
 */
@com.openggf.game.ModApi
public interface SceneAudio {
    void playMusic(int musicId);

    /**
     * Plays a song from any supplied stock ROM ({@code "s1"}, {@code "s2"} or {@code "s3k"})
     * as the base game's music. The running game's own songs take their normal route.
     * Another game's song plays through the same sound driver by its own game's
     * sequencer rules, as cross-game donation plays donor music, so it loops at its own
     * loop point and this scene's sound effects stay audible over it. It is the current
     * music: {@code playMusic}, {@code stopMusic} and {@code fadeOutMusic} replace, stop
     * or fade it. Like any song change, starting it stops active sound effects.
     * Leaving the scene stops another game's song that is still playing.
     * A scene opened from the title menu has no running game, so every song is another game's.
     *
     * @return false, changing nothing, when that game's ROM was not supplied or has no
     *         such song; hosts without this capability also return false
     * @throws IllegalArgumentException for an unknown game id or a negative music id
     */
    default boolean playMusic(String gameId, int musicId) {
        java.util.Objects.requireNonNull(gameId, "gameId");
        return false;
    }

    /**
     * Plays a song the scene makes or loads while it runs, on the same sound driver and
     * chips as a ROM's songs. It is the current music, with the same rules as
     * {@link #playMusic(String, int)}.
     *
     * <p>The song is an SMPS package (schema 4, for any of the three drivers) given as its
     * files: {@code manifest.json}, {@code track.bin} and the voices, envelopes and samples
     * the manifest lists, by their names inside the package. It must embed everything it
     * uses: stock references and retail patch banks are refused. The host copies what it
     * needs. The package limits apply, so keep a prepared song if you will play it again.
     *
     * @return false, changing nothing, when the scene is inactive or has no sound driver
     * @throws IllegalArgumentException when the package is not valid; the message says why
     */
    default boolean playMusic(java.util.Map<String, byte[]> smpsPackage) {
        java.util.Objects.requireNonNull(smpsPackage, "smpsPackage");
        return false;
    }

    /**
     * Sets how loud this scene's music plays, from 0 to 100 percent of the player's own
     * music volume. It applies to the current and later songs until the scene closes, and
     * never changes the player's setting. Hosts without this capability may ignore it.
     */
    default void setMusicVolumePercent(int percent) {
        if (percent < 0 || percent > 100)
            throw new IllegalArgumentException("music volume must be between 0 and 100 percent");
    }

    /**
     * Sets ROM music to 25–100 percent of its original pace (100 is normal).
     * Applies to current and subsequent songs, including native acts entered by
     * a retained scene. Note pitch, DAC sample pitch, SFX and gameplay clocks
     * are unchanged. The production host restores normal pacing on final exit.
     * Creator WAV/OGG playback is unaffected. Hosts without this capability
     * may retain the validated silent default.
     */
    default void setMusicTempoPercent(int percent) {
        if (percent < 25 || percent > 100)
            throw new IllegalArgumentException("music tempo must be between 25 and 100 percent");
    }

    void playSfx(int sfxId);

    /**
     * Plays a sound effect from any supplied stock ROM ({@code "s1"}, {@code "s2"} or
     * {@code "s3k"}) by that game's own driver ID, under that game's rules. It needs no
     * running game, so it also works in a scene opened from the title menu.
     *
     * @return false when that game's ROM was not supplied or has no such effect; hosts
     *         without this capability also return false
     * @throws IllegalArgumentException for an unknown game id or a negative effect id
     */
    default boolean playSfx(String gameId, int sfxId) {
        java.util.Objects.requireNonNull(gameId, "gameId");
        return false;
    }

    /**
     * Plays a WAV/OGG SFX declared in this scene owner's audio manifest by local id.
     * The host supplies the owner; this cannot address another mod's assets.
     * Returns false when the clip is unavailable or playback is suppressed (including
     * headless contexts without audio). Existing contexts may retain the silent default.
     * Invalid local ids throw {@link IllegalArgumentException}.
     */
    default boolean playSfx(String localName) {
        com.openggf.game.ModKeySyntax.requireLocalName(localName);
        return false;
    }

    /**
     * A short procedurally generated scene cue. Supply up to 500 ms of signed mono PCM
     * at 8,000 to 48,000 Hz. The host snapshots the samples for this visit only, on the
     * engine thread and applies the current SFX volume. Returns false without audio,
     * when inactive or when voices are full.
     * For files, use the owner-scoped audio manifest and {@link #playSfx(String)}.
     */
    default boolean playGeneratedSfx(int sampleRate, short[] mono) {
        if (sampleRate < 8_000 || sampleRate > 48_000 || mono == null
                || mono.length == 0 || mono.length > sampleRate / 2) {
            throw new IllegalArgumentException("Scene cues require up to 500 ms of 8-48 kHz mono PCM");
        }
        return false;
    }

    /**
     * Plays a mono sample of up to ten seconds that the scene can turn up, down or to either
     * side while it sounds, for example as its source moves. The host copies the samples and
     * applies the player's sound-effect volume on top.
     *
     * @param sampleRate 8,000 to 48,000 Hz
     * @param volume     0 to 1
     * @param pan        -1 (left) to 1 (right)
     * @return the playing sample, or empty without audio, when inactive or when all 32 voices are busy
     * @throws IllegalArgumentException when a value is out of range
     */
    default java.util.Optional<SceneVoice> playSample(int sampleRate, short[] mono, float volume, float pan) {
        if (sampleRate < 8_000 || sampleRate > 48_000 || mono == null
                || mono.length == 0 || mono.length > 10 * sampleRate) {
            throw new IllegalArgumentException("Scene samples require up to ten seconds of 8-48 kHz mono PCM");
        }
        if (!(volume >= 0 && volume <= 1 && pan >= -1 && pan <= 1)) {
            throw new IllegalArgumentException("Volume must be 0 to 1 and pan -1 to 1");
        }
        return java.util.Optional.empty();
    }

    /** Fades the current music out over about a second. */
    void fadeOutMusic();

    void stopMusic();
}
