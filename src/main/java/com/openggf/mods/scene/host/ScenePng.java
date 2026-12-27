package com.openggf.mods.scene.host;

import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.mods.scene.SceneImage;
import java.io.IOException;

/** PNG decoding for scene images through the engine's pure-Java codec. Engine-internal. */
final class ScenePng {
    private ScenePng() {
    }

    static SceneImage decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Empty PNG data");
        }
        try {
            // Enforce SceneImage's bounds before allocating the decoder's scanlines.
            var info = PngCodec.info(bytes);
            if (info.width() > 4096 || info.height() > 4096) {
                throw new IllegalArgumentException("Image size out of range: " + info.width() + "x" + info.height());
            }
            PixelImage img = PngCodec.decode(bytes);
            return new SceneImage(img.getWidth(), img.getHeight(), img.pixels());
        } catch (IOException e) {
            throw new IllegalArgumentException("Unreadable PNG: " + e.getMessage(), e);
        }
    }
}
