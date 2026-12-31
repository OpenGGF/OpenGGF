package com.openggf.game;

import com.openggf.platform.PlatformRuntime;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** One outstanding system picker per menu. Results arrive on the engine thread. */
final class MenuGamePicker {
    private Object pending;

    static boolean importsCopies() {
        var host = PlatformRuntime.host();
        return host != null && host.importsGameCopies();
    }

    boolean active() { return pending != null; }

    /** Only a desktop host may fall back to the in-game path browser. */
    boolean open(boolean folder, Consumer<List<Path>> result) {
        var host = PlatformRuntime.host();
        if (host == null || !host.importsGameCopies()) return false;
        if (active()) return true;
        Object request = new Object();
        pending = request;
        if (host.pickGameFiles(folder, files -> {
            if (pending != request) return;
            pending = null;
            result.accept(List.copyOf(files));
        })) return true;
        pending = null;
        // Android may still be copying a previous selection. Leave this page ready to retry.
        result.accept(List.of());
        return true;
    }

    void cancel() { pending = null; }
}
