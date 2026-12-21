package com.openggf.io;

/** The admitted scenes register without asset files. Never give a worker an APK cache path. */
public final class WorkerAssets {
    private WorkerAssets() { }

    public static ModAssetRoot empty(String owner) {
        return new InMemoryModAssetRoot(owner, ModInputLimits.production());
    }
}
