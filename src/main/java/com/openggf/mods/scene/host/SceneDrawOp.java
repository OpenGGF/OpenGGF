package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneImage;
import java.util.Arrays;

/**
 * One recorded canvas call: a textured axis-aligned quad. Source coordinates are image
 * pixels; destination coordinates are logical screen pixels (y down). A null image means a
 * solid fill. {@code clip} is {@code {x, y, w, h}} or null. Engine-internal.
 */
public record SceneDrawOp(
        SceneImage image,
        float u0, float v0, float u1, float v1,
        float x0, float y0, float x1, float y1,
        int tint,
        int flash,
        int[] clip) {
    public SceneDrawOp {
        clip = clip == null ? null : clip.clone();
    }

    @Override
    public int[] clip() {
        return clip == null ? null : clip.clone();
    }

    boolean sameClip(SceneDrawOp other) {
        return Arrays.equals(clip, other.clip);
    }

    boolean clipped() { return clip != null; }
    int clipX() { return clip[0]; }
    int clipY() { return clip[1]; }
    int clipWidth() { return clip[2]; }
    int clipHeight() { return clip[3]; }

    /** Out-of-image sources need the dedicated texture's full GL_CLAMP_TO_EDGE semantics. */
    boolean sourceInBounds() {
        return u0 >= 0 && u0 <= image.width() && u1 >= 0 && u1 <= image.width()
                && v0 >= 0 && v0 <= image.height() && v1 >= 0 && v1 <= image.height();
    }
}
