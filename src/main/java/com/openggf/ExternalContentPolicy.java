package com.openggf;

import java.util.Objects;

/** Explicit gate selected before boot discovery and before each gameplay session. */
public record ExternalContentPolicy(ExternalContentMode mode) {
    public ExternalContentPolicy {
        Objects.requireNonNull(mode, "mode");
    }

    public boolean mayScanAtBoot() {
        return mode != ExternalContentMode.STARTUP_DETERMINISTIC;
    }

    /** A host with only prelinked mods can manage its bundle but cannot import other code. */
    public boolean mayImportMods() {
        return mayScanAtBoot() && !(com.openggf.platform.PlatformRuntime.host() instanceof com.openggf.isolation.WorkerHost)
                && com.openggf.game.session.EngineCallerInspectionBootstrap.allowsExternalCode();
    }

    public boolean mayUseInSession() {
        return mode == ExternalContentMode.NORMAL;
    }
}
