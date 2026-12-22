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
        return mayScanAtBoot() && com.openggf.platform.PlatformRuntime.capabilities().codeMods()
                && com.openggf.game.session.EngineCallerInspectionBootstrap.allowsExternalCode();
    }

    /** Separate data-only gate. This never permits arbitrary files or dynamic code loading. */
    public boolean mayImportCatalogueData() {
        return mode == ExternalContentMode.NORMAL && com.openggf.platform.PlatformRuntime.capabilities().catalogueData();
    }

    public boolean mayUseInSession() {
        return mode == ExternalContentMode.NORMAL;
    }
}
