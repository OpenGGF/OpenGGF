package com.openggf.net.hub;

import com.openggf.net.protocol.GhostPackets;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Spatially bucketed near/far classification with exit hysteresis. */
public final class RelevanceClassifier {
    public static final int BUCKET_PX = 512;
    public static final int NEAR_ENTER_PX = 480;
    public static final int NEAR_EXIT_PX = 800;
    public static final int NEAR_CAP = 8;

    // Prefetch while the centre is one 32px sprite footprint outside the picture.
    // Retain for another footprint of travel to absorb small camera/pose corrections.
    private static final int VIEWPORT_ENTER_MARGIN = 32;
    private static final int VIEWPORT_EXIT_MARGIN = 2 * VIEWPORT_ENTER_MARGIN;

    public record Pos(int x, int y) {
    }

    private int wrapWidth, wrapHeight;
    void geometry(TrackValidationProfile profile) {
        wrapWidth = profile == null ? 0 : profile.wrapWidthPx();
        wrapHeight = profile == null ? 0 : profile.wrapHeightPx();
        previousNear.clear();
    }
    private final Map<Integer, Pos> positions = new HashMap<>();
    private final Map<Integer, List<Integer>> buckets = new HashMap<>();
    private static final int[] NO_NEAR = new int[0];
    private final Map<Integer, int[]> previousNear = new HashMap<>();
    private final Set<Integer> excludedSenders = new HashSet<>();
    private final int[] nearestSlots = new int[NEAR_CAP];
    private final int[] nearestDistances = new int[NEAR_CAP];

    public void updatePosition(int slot, int x, int y) {
        positions.put(slot, new Pos(x, y));
    }

    public Pos positionOf(int slot) {
        return positions.get(slot);
    }

    public void remove(int slot) {
        positions.remove(slot);
        excludedSenders.remove(slot);
        previousNear.remove(slot);
        previousNear.replaceAll((recipient, near) -> without(near, slot));
    }

    /**
     * An excluded sender keeps its position, roster cell and own near set, but
     * is never another recipient's candidate, so the next-nearest eligible
     * sender takes its place. Leaving the result also leaves exit hysteresis:
     * once eligible again it re-enters only within {@link #NEAR_ENTER_PX}.
     */
    void setSenderExcluded(int slot, boolean excluded) {
        if (excluded) {
            excludedSenders.add(slot);
        } else {
            excludedSenders.remove(slot);
        }
    }

    public void rebucket() {
        buckets.clear();
        for (Map.Entry<Integer, Pos> entry : positions.entrySet()) {
            int bucket = Math.floorDiv(entry.getValue().x(), BUCKET_PX);
            buckets.computeIfAbsent(bucket, ignored -> new ArrayList<>())
                    .add(entry.getKey());
        }
    }

    public Set<Integer> nearSetFor(int slot) {
        int[] near = nearSlotsFor(slot);
        if (near.length == 0) {
            return Set.of();
        }
        LinkedHashSet<Integer> result = new LinkedHashSet<>();
        for (int peer : near) {
            result.add(peer);
        }
        return Collections.unmodifiableSet(result);
    }

    /** Nearest-first classifier-owned snapshot. Callers must not mutate the returned array. */
    int[] nearSlotsFor(int slot) {
        return nearSlotsFor(slot, null);
    }

    /** Camera-aware recipients prefer on-screen senders, then distance and slot. */
    int[] nearSlotsFor(int slot, GhostPackets.Viewport viewport) {
        Pos self = viewport == null ? positions.get(slot)
                : new Pos(viewport.left() + viewport.width() / 2, viewport.top() + viewport.height() / 2);
        if (self == null) {
            return NO_NEAR;
        }
        int[] wasNear = previousNear.getOrDefault(slot, NO_NEAR);
        int bucketRange = Math.floorDiv(NEAR_EXIT_PX, BUCKET_PX) + 1;
        int selfBucket = Math.floorDiv(self.x(), BUCKET_PX);
        int count = 0;
        for (int bucketIndex = wrapWidth > 0 ? 0 : selfBucket - bucketRange;
             bucketIndex <= (wrapWidth > 0 ? Math.floorDiv(wrapWidth + 1024, BUCKET_PX) : selfBucket + bucketRange); bucketIndex++) {
            // Reuse the bucket key for both lookups to avoid reboxing slots above 127.
            for (Integer peerKey : buckets.getOrDefault(bucketIndex, List.of())) {
                int peer = peerKey;
                if (peer == slot) {
                    continue;
                }
                Pos other = positions.get(peerKey);
                // A slow consumer can be removed after rebucketing, during the hub tick.
                if (other == null) {
                    continue;
                }
                if (excludedSenders.contains(peerKey)) {
                    continue;
                }
                int dx = TrackRules.delta(other.x() - self.x(), wrapWidth);
                int dy = TrackRules.delta(other.y() - self.y(), wrapHeight);
                int distance = Math.max(Math.abs(dx), Math.abs(dy));
                if (viewport == null) {
                    if (distance > NEAR_EXIT_PX
                            || (distance > NEAR_ENTER_PX && !contains(wasNear, peer))) {
                        continue;
                    }
                } else if (insideViewport(viewport, dx, dy, 0)) {
                    // The maximum viewport distance is smaller than NEAR_EXIT_PX.
                    // Negative scores sort on-screen centres ahead of margin candidates.
                    distance -= NEAR_EXIT_PX;
                } else {
                    int margin = contains(wasNear, peer) ? VIEWPORT_EXIT_MARGIN : VIEWPORT_ENTER_MARGIN;
                    if (!insideViewport(viewport, dx, dy, margin)) {
                        continue;
                    }
                }
                // Keep only the best eight, ordered by score then slot. This
                // avoids sorting/allocating every eligible peer in a crowded bucket.
                int index = count;
                while (index > 0 && (distance < nearestDistances[index - 1]
                        || (distance == nearestDistances[index - 1]
                        && peer < nearestSlots[index - 1]))) {
                    index--;
                }
                if (index < NEAR_CAP) {
                    int move = Math.min(count, NEAR_CAP - 1) - index;
                    System.arraycopy(nearestSlots, index, nearestSlots, index + 1, move);
                    System.arraycopy(nearestDistances, index, nearestDistances, index + 1, move);
                    nearestSlots[index] = peer;
                    nearestDistances[index] = distance;
                    count = Math.min(count + 1, NEAR_CAP);
                }
            }
        }
        int[] result = count == 0 ? NO_NEAR : Arrays.copyOf(nearestSlots, count);
        previousNear.put(slot, result);
        return result;
    }

    private static boolean contains(int[] slots, int slot) {
        for (int peer : slots) {
            if (peer == slot) {
                return true;
            }
        }
        return false;
    }

    private static int[] without(int[] slots, int slot) {
        for (int index = 0; index < slots.length; index++) {
            if (slots[index] == slot) {
                int[] result = new int[slots.length - 1];
                System.arraycopy(slots, 0, result, 0, index);
                System.arraycopy(slots, index + 1, result, index, result.length - index);
                return result;
            }
        }
        return slots;
    }

    private static boolean insideViewport(GhostPackets.Viewport viewport, int dx, int dy, int margin) {
        int x = dx + viewport.width() / 2;
        int y = dy + viewport.height() / 2;
        return x >= -margin && x < viewport.width() + margin
                && y >= -margin && y < viewport.height() + margin;
    }
}
