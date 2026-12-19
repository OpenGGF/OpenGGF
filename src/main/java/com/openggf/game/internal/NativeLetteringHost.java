package com.openggf.game.internal;

import com.openggf.data.Rom;

/**
 * Engine-side view of scene ROM art that can supply the game's own lettering: the game's
 * {@link NativeLetteringSource} and the ROM it decodes from. Implemented by the scene host's
 * ROM art; mods reach it only through {@code NativeLettering.load(SceneRomArt, Face)}.
 */
public interface NativeLetteringHost {
    /** The game's lettering, or null when the game ships none. */
    NativeLetteringSource letteringSource();

    /** The ROM the lettering decodes from, or null when none is open. */
    Rom letteringRom();
}
