package com.openggf.mods;

import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.DacData;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * A song a scene made while running, read and checked exactly like a packaged one. Engine-internal.
 *
 * @param driver the game whose sound driver plays it
 */
public record SceneSmpsSong(String driver, AbstractSmpsData data, DacData dac) {
    /** @throws IOException when the files are not a complete, self-contained SMPS package */
    public static SceneSmpsSong read(Map<String, byte[]> files) throws IOException {
        // Read the map once: the caller keeps it and may change it at any time.
        Map<String, byte[]> entries = new HashMap<>(files);
        ModInputLimits limits = ModInputLimits.production();
        try (ModAssetRoot root = ModAssetRoot.inMemory("a scene's song", entries, limits)) {
            var song = new SmpsPackageReader(root, entries.keySet(), "", limits, null, warning -> { }).read(null);
            if (song == null) throw new IOException("The song must embed every asset it uses");
            return new SceneSmpsSong(song.driver(), song.data(), song.dac());
        }
    }
}
