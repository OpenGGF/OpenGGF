package com.openggf.level.rings;

import com.openggf.game.rewind.GenericFieldCapturer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestRewindableRingSpawns {
    @Test void detachedRecipeSurvivesCallerMutationCodecCopyAndRepeatedRestore() {
        var ring = new RingSpawn(16, 32, 7);
        var source = new ArrayList<>(Arrays.asList(ring, null, ring));
        var recipe = new RewindableRingSpawns(source, () -> null);
        var saved = recipe.captureRewindStateValue();
        source.clear();
        saved.values()[0] = null;
        saved.indices()[0] = 42;

        var copied = (RewindableRingSpawns.Snapshot) GenericFieldCapturer.deepCopySnapshotValue(saved);
        for (var snapshot : List.of(saved, copied)) {
            recipe.bind(List.of());
            recipe.restoreRewindStateValue(snapshot);
            assertEquals(Arrays.asList(ring, null, ring), recipe);
            assertArrayEquals(new int[]{-1, -1, -1}, snapshot.indices());
        }
    }

    @Test void publicSnapshotDoesNotRetainCallerArrays() {
        RingSpawn[] values = {new RingSpawn(32, 48)};
        int[] indices = {5};
        var saved = new RewindableRingSpawns.Snapshot(values, indices);
        values[0] = null;
        indices[0] = 6;
        assertArrayEquals(new RingSpawn[]{new RingSpawn(32, 48)}, saved.values());
        assertArrayEquals(new int[]{5}, saved.indices());
    }
}
