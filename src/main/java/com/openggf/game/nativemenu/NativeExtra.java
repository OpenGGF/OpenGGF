package com.openggf.game.nativemenu;

import com.openggf.data.RomIdentity;
import com.openggf.data.RomManager;

import java.io.IOException;

/**
 * A ROM-native mode listed under the master title's Extras. Opening it boots
 * the cartridge that supplies the mode and shows the extra's first screen.
 */
public interface NativeExtra {
    /** Stable identifier. */
    String id();

    /** The Extras list label, in the current UI language. */
    String label();

    /** Catalogue cartridge that supplies the extra's runtime and assets. */
    RomIdentity hostCartridge();

    /** True when every ROM the extra needs is in the user's catalogue. */
    boolean available(RomManager roms);

    /** Builds the extra's first screen once its host game has loaded. */
    NativeMenuScreen open(NativeMenuHostContext context) throws IOException;
}
