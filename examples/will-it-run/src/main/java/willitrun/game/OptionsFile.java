// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import java.nio.charset.StandardCharsets;
import willitrun.api.Options;
import willitrun.api.SaveStore;

/** doom.cfg: "name value" lines, with the original's names where it has them. */
final class OptionsFile {
    private static final String NAME = "doom.cfg";
    /** Wait for a slider to stop before writing. */
    private static final int SETTLE_TICS = 35;

    private final SaveStore store;
    private final Options options;
    private String saved;
    /** The options packed into one number, and the tics until a change is written. */
    private int latest, wait;

    OptionsFile(SaveStore store, Options options) {
        this.store = store;
        this.options = options;
        byte[] data = store.read(NAME);
        if (data != null) new String(data, StandardCharsets.US_ASCII).lines().forEach(this::read);
        saved = text();
    }

    private void read(String line) {
        String[] pair = line.trim().split("\\s+");
        if (pair.length != 2) return;
        int value;
        try {
            value = Integer.parseInt(pair[1]);
        } catch (NumberFormatException e) {
            return; // keep the default
        }
        switch (pair[0]) {
            case "sfx_volume" -> options.sfxVolume = Math.clamp(value, 0, 15);
            case "music_volume" -> options.musicVolume = Math.clamp(value, 0, 15);
            case "screenblocks" -> options.screenBlocks = Math.clamp(value, 3, 11);
            case "usegamma" -> options.gamma = Math.clamp(value, 0, 4);
            case "show_messages" -> options.messages = value != 0;
            case "always_run" -> options.alwaysRun = value != 0;
            case "smooth" -> options.smooth = value != 0;
            case "sonic_look" -> options.sonic = value != 0;
            default -> { }
        }
    }

    private String text() {
        return "sfx_volume " + options.sfxVolume + "\nmusic_volume " + options.musicVolume + "\nscreenblocks "
                + options.screenBlocks + "\nusegamma " + options.gamma + "\nshow_messages " + (options.messages ? 1 : 0)
                + "\nalways_run " + (options.alwaysRun ? 1 : 0) + "\nsmooth " + (options.smooth ? 1 : 0)
                + "\nsonic_look " + (options.sonic ? 1 : 0) + "\n";
    }

    /** Every tic: options change from the menu and from shortcut keys. */
    void tick() {
        int now = options.sfxVolume | options.musicVolume << 4 | options.screenBlocks << 8 | options.gamma << 12
                | (options.messages ? 1 << 16 : 0) | (options.alwaysRun ? 1 << 17 : 0) | (options.smooth ? 1 << 18 : 0)
                | (options.sonic ? 1 << 19 : 0);
        if (now != latest) {
            latest = now;
            wait = SETTLE_TICS;
        } else if (wait > 0 && --wait == 0) {
            flush();
        }
    }

    void flush() {
        String now = text();
        if (!now.equals(saved) && store.write(NAME, now.getBytes(StandardCharsets.US_ASCII))) saved = now;
    }
}
