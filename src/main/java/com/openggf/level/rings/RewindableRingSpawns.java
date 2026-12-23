package com.openggf.level.rings;

import com.openggf.game.rewind.RewindStateful;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * An object-backed ring's ordered placement recipe, including its capture-time canonical
 * indices. The initial list remains caller-owned; only snapshots and restored
 * recipes are detached. A singleton also carries the current ring's placement.
 */
public final class RewindableRingSpawns extends AbstractList<RingSpawn>
        implements RewindStateful<RewindableRingSpawns.Snapshot> {
    private List<RingSpawn> spawns;
    private final Supplier<RingManager> ringManager;

    public RewindableRingSpawns(List<RingSpawn> spawns, Supplier<RingManager> ringManager) {
        this.spawns = spawns;
        this.ringManager = ringManager;
    }

    /** A layout entry resolves its group when its placement is first activated. */
    public void bind(List<RingSpawn> placements) {
        spawns = List.copyOf(placements);
    }

    @Override
    public RingSpawn get(int index) {
        return spawns.get(index);
    }

    @Override
    public int size() {
        return spawns.size();
    }

    @Override
    public Snapshot captureRewindStateValue() {
        RingManager manager = ringManager.get();
        int size = spawns.size();
        if (size == 0) return EMPTY;
        RingSpawn[] values = new RingSpawn[size];
        int[] indices = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            values[i] = spawns.get(i);
            indices[i] = manager == null ? -1 : manager.spawnIndexForRewind(values[i]);
        }
        return new Snapshot(new Storage(values, indices));
    }

    @Override
    public void restoreRewindStateValue(Snapshot snapshot) {
        RingManager manager = ringManager.get();
        RingSpawn[] values = snapshot.storage.values;
        int[] indices = snapshot.storage.indices;
        List<RingSpawn> restored = new ArrayList<>(values.length);
        for (int i = 0; i < values.length; i++) {
            restored.add(manager == null ? values[i]
                    : manager.resolveSpawnForRewind(values[i], indices[i]));
        }
        // Keep accepted null entries; this fresh list has no mutable aliases.
        spawns = Collections.unmodifiableList(restored);
    }

    // Both capture and the default record codec create fresh arrays. Keep those
    // private so neither path needs another copy on entry or internal read.
    private record Storage(RingSpawn[] values, int[] indices) { }
    private static final Snapshot EMPTY = new Snapshot(new Storage(new RingSpawn[0], new int[0]));

    /** Indices distinguish equal, independently collectible legacy placements. */
    public record Snapshot(Storage storage) {
        public Snapshot(RingSpawn[] values, int[] indices) {
            this(new Storage(values.clone(), indices.clone()));
        }

        public RingSpawn[] values() { return storage.values.clone(); }
        public int[] indices() { return storage.indices.clone(); }
    }
}
