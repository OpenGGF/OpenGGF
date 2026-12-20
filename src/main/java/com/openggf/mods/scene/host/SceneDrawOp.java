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

    /**
     * Remapping UVs to a larger texture can change nearest sampling when a fragment
     * centre lands on a texel boundary. Only pack whole, pixel-aligned texels.
     * Sources beyond the image also need the standalone texture's full edge clamp.
     */
    boolean atlasCompatible() {
        return alignedAxis(u0, u1, image.width(), x0, x1) && alignedAxis(v0, v1, image.height(), y0, y1);
    }

    private static boolean alignedAxis(float from, float to, int size, float start, float end) {
        if (from < 0 || from > size || to < 0 || to > size || from == to) return false;
        float step = (end - start) / (to - from);
        return from == (int) from && to == (int) to && start == (int) start
                && end == (int) end && step == (int) step;
    }
}
