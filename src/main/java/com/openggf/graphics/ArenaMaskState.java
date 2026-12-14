package com.openggf.graphics;

/** Immutable presentation sample derived from native camera bounds, never a level-owned switch.
 * The original games expose only a 320px window. A wider viewport can show world outside
 * the union of those native windows. Only a room narrower than the output needs sides.
 * Camera position and shake determine where they go, never whether the room can fit.
 * Capture alongside scroll registers so rewind and delayed presentation use the same frame.
 */
public record ArenaMaskState(int left, int right, int noiseFrame, float[] opacity) {
    public ArenaMaskState(int left, int right, int noiseFrame) { this(left, right, noiseFrame, null); }
    public ArenaMaskState { opacity = opacity == null ? null : Rows.share(opacity); }
    @Override public float[] opacity() { return opacity == null ? null : opacity.clone(); }
    /** Refresh metadata while reusing the cached immutable opacity row. */
    public ArenaMaskState withGeometry(ArenaMaskState geometry) {
        return new ArenaMaskState(geometry.left, geometry.right, geometry.noiseFrame, opacity);
    }
    public float opacityAt(int x) { return opacity == null ? targetOpacity(x) : opacity[x]; }
    public float targetOpacity(int x) {
        // Exact pixel boundary. A 12px spatial feather made the apparent left edge
        // sit about 6–8px outside the derived bound. Fade over time, not across
        // playable geometry, so the settled edge and the camera interval agree.
        return x >= left && x < right ? 0 : 1;
    }
    @Override public boolean equals(Object other) {
        return other instanceof ArenaMaskState state && left == state.left && right == state.right
                && noiseFrame == state.noiseFrame && java.util.Arrays.equals(opacity, state.opacity);
    }
    @Override public int hashCode() {
        return java.util.Objects.hash(left, right, noiseFrame, java.util.Arrays.hashCode(opacity));
    }
    public static final int NATIVE_WIDTH = 320;

    public static ArenaMaskState fromBounds(int minX, int maxX, int cameraX,
                                           int viewportWidth, int noiseFrame, boolean wraps) {
        // Inverted ROM bounds can describe a transient/wrapped domain. Never normalize
        // them into an invented finite arena. Native output remains entirely untouched.
        if (viewportWidth <= NATIVE_WIDTH || wraps || maxX < minX
                || (long) maxX - minX + NATIVE_WIDTH >= viewportWidth) {
            return new ArenaMaskState(0, viewportWidth, noiseFrame);
        }
        return new ArenaMaskState(clamp(minX - cameraX, viewportWidth),
                clamp(maxX + NATIVE_WIDTH - cameraX, viewportWidth), noiseFrame);
    }

    public boolean visible(int viewportWidth) {
        if (viewportWidth <= NATIVE_WIDTH) return false;
        if (opacity == null) return left > 0 || right < viewportWidth;
        for (float value : opacity) if (value > 0) return true;
        return false;
    }
    private static int clamp(int value, int width) { return Math.max(0, Math.min(width, value)); }

    /**
     * Private immutable opacity rows. A row never aliases the caller's array, and the accessor
     * still returns a copy, so states (and rewind snapshots of them) cannot be mutated through
     * each other. Rows are never written after construction, so states with bitwise-equal
     * contents may share one: a mask transition builds seven rows per frame and in steady play
     * they repeat, which made the defensive clones about 6% of all allocation.
     */
    private static final class Rows {
        private static final java.util.concurrent.atomic.AtomicReferenceArray<float[]> RECENT =
                new java.util.concurrent.atomic.AtomicReferenceArray<>(8);
        private static final java.util.concurrent.atomic.AtomicInteger NEXT =
                new java.util.concurrent.atomic.AtomicInteger();

        static float[] share(float[] source) {
            // Metadata-only updates pass in a row we already own. Find it
            // by identity before comparing any pixels in the cache.
            for (int i = 0; i < RECENT.length(); i++) {
                if (RECENT.get(i) == source) return source;
            }
            for (int i = 0; i < RECENT.length(); i++) {
                float[] row = RECENT.get(i);
                // Arrays.equals(float[]) compares floatToIntBits, so a shared row is bitwise identical.
                if (row != null && java.util.Arrays.equals(row, source)) return row;
            }
            float[] copy = source.clone();
            RECENT.set(Math.floorMod(NEXT.getAndIncrement(), RECENT.length()), copy);
            return copy;
        }
    }
}
