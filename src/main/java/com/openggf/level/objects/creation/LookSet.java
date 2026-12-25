package com.openggf.level.objects.creation;

import java.util.*;

/** Sparse, immutable edits. Coordinates are relative to the native mapping origin. */
public record LookSet(Map<String, Look> entries) {
    public static final LookSet EMPTY = new LookSet(Map.of());
    static final int MAX_PIXELS = 131072;
    static final int MAX_POSES = 512;

    public LookSet {
        if (entries.size() > 64) throw new IllegalArgumentException("Too many looks");
        entries = Collections.unmodifiableMap(new TreeMap<>(entries));
        int pixels = 0, poses = 0;
        for (var entry : entries.entrySet()) {
            if (!entry.getKey().matches("playable:(sonic|tails|knuckles)|[a-zA-Z0-9_-]{1,80}"))
                throw new IllegalArgumentException("Invalid look subject");
            for (var pose : entry.getValue().poses().values()) {
                pixels += pose.changes().size();
                if (++poses > MAX_POSES || pixels > MAX_PIXELS) throw new IllegalArgumentException("Too many look edits");
            }
        }
    }

    public Look find(String key) { return entries.get(key); }
    public LookSet with(String key, Look look) {
        var next = new TreeMap<>(entries);
        if (look == null) next.remove(key);
        else next.put(key, look);
        return new LookSet(next);
    }

    public record Look(Map<Integer, Pose> poses, CreationPalette colors) {
        public Look {
            if (poses.size() > 256 || poses.isEmpty() && colors == null)
                throw new IllegalArgumentException("Invalid look pose count");
            poses = Collections.unmodifiableMap(new TreeMap<>(poses));
            for (int index : poses.keySet()) if (index < 0 || index > 255)
                throw new IllegalArgumentException("Invalid look pose");
            if (colors != null) colors = new CreationPalette("Look", colors.colors());
        }
    }

    /** Each change is (row-major offset << 4) | colour, including explicit transparent erasures. */
    public record Pose(int x, int y, int width, int height, String hash, List<Integer> changes) {
        public Pose {
            if (x < -256 || x > 256 || y < -256 || y > 256 || width < 8 || width > 128
                    || height < 8 || height > 128 || (width | height) % 8 != 0
                    || !hash.matches("[a-f0-9]{64}") || changes.isEmpty() || changes.size() > width * height)
                throw new IllegalArgumentException("Invalid look canvas");
            changes = List.copyOf(changes);
            int previous = -1;
            for (int change : changes) {
                int offset = change >> 4;
                if (offset <= previous || offset >= width * height)
                    throw new IllegalArgumentException("Invalid look pixel");
                previous = offset;
            }
        }
    }
}
