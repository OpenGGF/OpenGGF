package com.openggf.net.client;

import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.net.protocol.GhostPackets;

import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Adaptive jitter-buffered playback for one remote cosmetic ghost. */
@com.openggf.game.ModApi
public final class RemoteGhostPlayback {
    public static final int INITIAL_DELAY_FRAMES = 9;
    public static final int MIN_DELAY_FRAMES = 6;
    public static final int MAX_DELAY_FRAMES = 30;
    public static final int CATCHUP_SLACK_FRAMES = 15;
    public static final int SNAP_BACKLOG_FRAMES = 60;
    public static final int EXTRAPOLATE_MAX_FRAMES = 6;
    public static final int DELAY_GROW_FRAMES = 3;
    public static final int DELAY_SHRINK_CLEAN_STREAK = 600;
    private static final int MAX_BUFFERED_FRAMES = 128;

    @com.openggf.game.ModApi
    public record RenderState(GhostFrame frame, float opacityScale, boolean snapped) {
    }

    private final NavigableMap<Integer, GhostFrame> frames = new TreeMap<>();
    private int attemptId = Integer.MIN_VALUE;
    private int newestIndex = -1;
    private int cursor = -1;
    private int delay = INITIAL_DELAY_FRAMES;
    private int extrapolated;
    private int velocityX;
    private int velocityY;
    private int cleanStreak;
    private boolean stalled;
    private int wrapWidth, wrapHeight;
    void geometry(int width, int height) { wrapWidth = width; wrapHeight = height; }
    private static int delta(int value, int wrap) {
        return wrap > 0 ? Math.floorMod(value + wrap / 2, wrap) - wrap / 2 : value;
    }
    private static int position(int value, int wrap) { return wrap > 0 ? Math.floorMod(value, wrap) : clampU16(value); }

    public void onEntry(GhostPackets.AggregateEntry entry) {
        if (entry.startFrameIndex() < 0 || entry.frameCount() < 1
                || entry.startFrameIndex() > Integer.MAX_VALUE - entry.frameCount()) {
            return;
        }
        if (entry.attemptId() < attemptId) {
            return;
        }
        if (entry.attemptId() > attemptId) {
            attemptId = entry.attemptId();
            frames.clear();
            newestIndex = -1;
            cursor = -1;
            extrapolated = 0;
            velocityX = 0;
            velocityY = 0;
            // The old attempt's end ran dry and grew the delay; a retry is
            // fresh jitter evidence, not a reason to show it up to 30 frames late.
            delay = INITIAL_DELAY_FRAMES;
            cleanStreak = 0;
            stalled = false;
        }
        byte[] data = entry.frameData();
        for (int i = 0; i < entry.frameCount(); i++) {
            int index = entry.startFrameIndex() + i;
            frames.put(index, GhostFrameCodec.decode(data, i * GhostFrameCodec.BYTES));
            newestIndex = Math.max(newestIndex, index);
        }
        while (frames.size() > MAX_BUFFERED_FRAMES) {
            frames.pollFirstEntry();
        }
    }

    public Optional<RenderState> advance() {
        return advance(null);
    }

    Optional<RenderState> advance(Consumer<GhostFrame> onSample) {
        if (cursor < 0) {
            if (newestIndex + 1 < delay) {
                return Optional.empty();
            }
            cursor = frames.containsKey(0) ? 0 : frames.firstKey();
            return clean(cursor, false, onSample);
        }
        if (stalled && newestIndex > cursor && !frames.containsKey(cursor + 1)) {
            // Relevance can skip a span of the stream. Resume from the first
            // available sample instead of projecting across the missing span.
            cursor = frames.higherKey(cursor);
            return clean(cursor, true, onSample);
        }
        int backlog = newestIndex - cursor;
        if (backlog > SNAP_BACKLOG_FRAMES) {
            cursor = newestIndex - delay;
            return clean(cursor, true, onSample);
        }
        int step = backlog > delay + CATCHUP_SLACK_FRAMES ? 2 : 1;
        if (cursor + step <= newestIndex) {
            // A two-frame catch-up still crosses both samples. A snap skips stale events.
            if (step == 2 && onSample != null && frames.containsKey(cursor + 1)) {
                onSample.accept(frames.get(cursor + 1));
            }
            cursor += step;
            return clean(cursor, false, onSample);
        }
        return dry();
    }

    public int delayFrames() {
        return delay;
    }

    public boolean isStalled() {
        return stalled;
    }

    /**
     * Frames of the current attempt are buffered ahead of the cursor. A late
     * tail can arrive while {@link #isStalled()} is still set, because only
     * the next {@link #advance()} clears the stall.
     */
    boolean hasPendingFrames() {
        return newestIndex > cursor;
    }

    private Optional<RenderState> clean(int index, boolean snapped, Consumer<GhostFrame> onSample) {
        GhostFrame frame = frames.get(index);
        if (frame == null) {
            return dry();
        }
        if (onSample != null) onSample.accept(frame);
        GhostFrame previous = frames.get(index - 1);
        if (previous != null) {
            velocityX = delta(frame.x() - previous.x(), wrapWidth);
            velocityY = delta(frame.y() - previous.y(), wrapHeight);
        }
        extrapolated = 0;
        stalled = false;
        if (++cleanStreak >= DELAY_SHRINK_CLEAN_STREAK) {
            cleanStreak = 0;
            delay = Math.max(MIN_DELAY_FRAMES, delay - 1);
        }
        frames.keySet().removeIf(frameIndex -> frameIndex < index - 4);
        return Optional.of(new RenderState(frame, 1.0f, snapped));
    }

    private Optional<RenderState> dry() {
        GhostFrame last = frames.get(cursor);
        if (last == null) {
            return Optional.empty();
        }
        cleanStreak = 0;
        delay = Math.min(MAX_DELAY_FRAMES, delay + DELAY_GROW_FRAMES);
        if (extrapolated < EXTRAPOLATE_MAX_FRAMES) {
            extrapolated++;
            GhostFrame projected = new GhostFrame(
                    position(last.x() + velocityX * extrapolated, wrapWidth),
                    position(last.y() + velocityY * extrapolated, wrapHeight),
                    last.mappingFrame(), last.hFlip(), last.vFlip(), last.finished(),
                    last.priorityBucket(), last.highPriority(), last.hurt(), last.progress(), last.secondaryPath(), last.shoeKind());
            return Optional.of(new RenderState(projected, 1.0f, false));
        }
        stalled = true;
        return Optional.of(new RenderState(last, 0.5f, false));
    }

    private static int clampU16(int value) {
        return Math.min(Math.max(value, 0), 0xFFFF);
    }
}
