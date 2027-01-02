package com.openggf.level;

import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.graphics.ArenaMaskState;

/** Widescreen-only presentation: the ROM has no mask or fade. Each edge crossfades two
 * world-space mask shapes with one progress value, rather than giving each
 * newly covered column its own fade age. Native camera/player bounds remain unchanged. */
final class LevelBoundsMaskTransition implements RewindSnapshottable<LevelBoundsMaskTransition.State> {
    static final int FADE_FRAMES = 23;
    record Edge(ArenaMaskState sample, ArenaMaskState source, ArenaMaskState target, int elapsed) { }
    record State(int cameraX, int width, int tick, ArenaMaskState sample, Edge left, Edge right) { }
    private static final State EMPTY = new State(0, 0, 0, null, null, null);
    private State state;
    // Working rows only: ArenaMaskState copies its opacity, so published (and rewind
    // captured) states never alias these per-frame buffers.
    private float[] previousRow = new float[0];
    private float[] sourceRow = new float[0];
    private float[] targetRow = new float[0];
    private float[] opacityRow = new float[0];

    void advance(ArenaMaskState geometry, int cameraX, int width) {
        advance(geometry, cameraX, width, false);
    }

    void advance(ArenaMaskState geometry, int cameraX, int width, boolean roomSpansView) {
        advance(geometry, cameraX, width, roomSpansView, false);
    }

    void advance(ArenaMaskState geometry, int cameraX, int width, boolean roomSpansView, boolean keepRightFade) {
        if (state != null && state.tick() == geometry.noiseFrame() && state.width() == width) return;
        boolean sameWidth = state != null && state.width() == width;
        boolean history = sameWidth && Math.abs((long) cameraX - state.cameraX()) < width;
        boolean settled = sameWidth
                && state.left().elapsed() == FADE_FRAMES && state.right().elapsed() == FADE_FRAMES;
        boolean settledClear = settled && unmasked(state.sample(), width);
        // A pan can open the room in a single tick. Clearing both rows now
        // prevents a previous lock from painting noise across playable space
        // for the next 23 frames, including after a rewind.
        if (unmasked(geometry, width) && !keepRightFade) {
            ArenaMaskState clear = settledClear ? state.sample().withGeometry(geometry)
                    : mask(geometry, new float[width]);
            Edge edge = settledEdge(clear);
            state = new State(cameraX, width, geometry.noiseFrame(), clear, edge, edge);
            return;
        }
        if (history && settled && state.cameraX() == cameraX
                && state.sample().left() == geometry.left() && state.sample().right() == geometry.right()) {
            state = new State(cameraX, width, geometry.noiseFrame(), state.sample().withGeometry(geometry),
                    settledEdge(state.left().sample().withGeometry(geometry)),
                    settledEdge(state.right().sample().withGeometry(geometry)));
            return;
        }
        // The wall ahead can open while the view still hangs over the rear
        // edge. Drop the released wing immediately. Its old fade would cover
        // playable terrain throughout the first part of the pan.
        boolean keepLeft = history && (!roomSpansView || geometry.left() > 0);
        boolean keepRight = history && (keepRightFade || !roomSpansView || geometry.right() < width);
        Edge left = advanceEdge(geometry, cameraX, width, true, keepLeft ? state.left() : null);
        Edge right = advanceEdge(geometry, cameraX, width, false, keepRight ? state.right() : null);
        float[] opacity = opacityRow = row(opacityRow, width);
        for (int x = 0; x < width; x++) {
            opacity[x] = Math.max(left.sample().opacityAt(x), right.sample().opacityAt(x));
        }
        state = new State(cameraX, width, geometry.noiseFrame(),
                mask(geometry, opacity), left, right);
    }

    private Edge advanceEdge(ArenaMaskState geometry, int cameraX, int width, boolean left, Edge old) {
        float[] previous = previousRow = row(previousRow, width);
        float[] source = sourceRow = row(sourceRow, width);
        float[] target = targetRow = row(targetRow, width);
        boolean changed = false;
        for (int x = 0; x < width; x++) {
            target[x] = width > ArenaMaskState.NATIVE_WIDTH
                    && (left ? x < geometry.left() : x >= geometry.right()) ? 1 : 0;
            int oldX = old == null ? x : (int) Math.clamp((long) cameraX + x - state.cameraX(), 0, width - 1);
            // Project both shapes in world space. Beyond the previous viewport,
            // extend its nearest sample: the old camera edge is the starting
            // boundary when no mask was visible, not a new opaque screen-space wing.
            previous[x] = old == null ? target[x] : old.sample().opacityAt(oldX);
            source[x] = old == null ? target[x] : old.source().opacityAt(oldX);
            changed |= old != null && target[x] != old.target().opacityAt(oldX);
        }
        // A new effective lock interrupts the old blend, regardless of direction.
        // Snapshot what was actually displayed as the new source. In particular,
        // do not give a newly locked strip the old fade's almost-expired deadline:
        // that caused it to snap opaque while neighbouring strips were still fading.
        // Continuous native ratcheting may retarget each frame; once it stops the
        // entire edge reaches its new shape within FADE_FRAMES, with no queued work.
        int elapsed = old == null ? FADE_FRAMES : changed ? 1 : Math.min(FADE_FRAMES, old.elapsed() + 1);
        if (elapsed == FADE_FRAMES) {
            // Once settled, the next retarget uses the displayed row as its source.
            // Keep only the target so a clear edge stays clear even when reprojected.
            return settledEdge(mask(geometry, target));
        }
        if (changed) source = previous;
        float progress = (float) elapsed / FADE_FRAMES;
        float[] opacity = opacityRow = row(opacityRow, width);
        for (int x = 0; x < width; x++) {
            opacity[x] = source[x] + (target[x] - source[x]) * progress;
        }
        return new Edge(mask(geometry, opacity), mask(geometry, source), mask(geometry, target), elapsed);
    }

    private static boolean unmasked(ArenaMaskState geometry, int width) {
        return width <= ArenaMaskState.NATIVE_WIDTH || geometry.left() <= 0 && geometry.right() >= width;
    }

    private static Edge settledEdge(ArenaMaskState sample) {
        return new Edge(sample, sample, sample, FADE_FRAMES);
    }

    private static ArenaMaskState mask(ArenaMaskState geometry, float[] opacity) {
        return new ArenaMaskState(geometry.left(), geometry.right(), geometry.noiseFrame(), opacity);
    }

    /** An exact-width working row; every element is overwritten before it is read. */
    private static float[] row(float[] row, int width) {
        return row.length == width ? row : new float[width];
    }

    ArenaMaskState sample() { return state == null ? null : state.sample(); }
    void reset() { state = null; }
    @Override public String key() { return "level-bounds-mask"; }
    @Override public State capture() { return state == null ? EMPTY : state; }
    @Override public void restore(State snapshot) { state = snapshot.sample() == null ? null : snapshot; }
    @Override public void resetForMissingSnapshot() { reset(); }
}
