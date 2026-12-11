package com.openggf.mods.ui;

import com.openggf.audio.GameSound;
import com.openggf.game.GameServices;
import java.util.Objects;

/**
 * Native ROM sounds for creator menus: title-screen providers and level input
 * overlays, which run outside a gameplay observation callback (the title has no
 * gameplay world at all). The host plays the request on the current game's
 * sound driver immediately; creators receive no audio manager, session or
 * service locator, and gameplay objects keep using their own services.
 */
@com.openggf.game.ModApi
public final class MenuSounds {
    private MenuSounds() { }

    /**
     * Plays a native sound request ID of the current game, such as S3K
     * {@code sfx_Switch} ($5B) for a cursor move.
     *
     * @param nativeId native sound queue ID (1..255)
     * @throws IllegalArgumentException when the ID is outside 1..255
     */
    public static void playNative(int nativeId) {
        if (nativeId < 1 || nativeId > 255)
            throw new IllegalArgumentException("Native menu sound IDs must be 1..255: " + nativeId);
        GameServices.audio().playSfx(nativeId);
    }

    /**
     * Plays the current game's mapping of a semantic sound.
     *
     * @param sound semantic sound, resolved by the current game's audio profile
     */
    public static void play(GameSound sound) {
        GameServices.audio().playSfx(Objects.requireNonNull(sound, "sound"));
    }
}
