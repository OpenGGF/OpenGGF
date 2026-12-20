package com.openggf.mods.code;

import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.scene.ModSceneFactory;
import java.util.Collections;

/** Benchmark-only access to the same owner and callback fault boundary used by registered scenes. */
public final class BenchOwner {
    private BenchOwner() {}

    public static OwnedSceneFactory wrap(String id, ModSceneFactory factory) {
        var boundary = new ModFaultBoundary(Collections.emptyMap(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> {});
        return new OwnedSceneFactory(id, factory, boundary);
    }
}
