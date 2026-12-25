package com.openggf.game.internal;

import com.openggf.graphics.RgbaImage;

import java.util.Map;

/** A host's generated images, keyed by its Data Select icon index. */
public interface DataSelectPreviewSource {
    Map<Integer, RgbaImage> loadCachedPreviews();
}
