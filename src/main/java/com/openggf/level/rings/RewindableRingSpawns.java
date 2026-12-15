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
        RingSpawn[] values = spawns.toArray(RingSpawn[]::new);
        int[] indices = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            indices[i] = manager == null ? -1
                    : manager.spawnIndexForRewind(values[i]);
        }
        return new Snapshot(values, indices);
    }

    @Override
    public void restoreRewindStateValue(Snapshot snapshot) {
        RingManager manager = ringManager.get();
        RingSpawn[] values = snapshot.values();
        int[] indices = snapshot.indices();
        List<RingSpawn> restored = new ArrayList<>(values.length);
        for (int i = 0; i < values.length; i++) {
            restored.add(manager == null ? values[i]
                    : manager.resolveSpawnForRewind(values[i], indices[i]));
        }
        // Keep accepted null entries; this fresh list has no mutable aliases.
        spawns = Collections.unmodifiableList(restored);
    }

    // Record values are deep-copied by the default codec. Indices, not their Java
    // identity or just coordinates, recover distinct canonical legacy placements.
    public record Snapshot(RingSpawn[] values, int[] indices) {
        public Snapshot {
            values = values.clone();
            indices = indices.clone();
        }

        @Override public RingSpawn[] values() { return values.clone(); }
        @Override public int[] indices() { return indices.clone(); }
    }
}
