package com.openggf.platform;

import java.util.Objects;

/** Process-wide live host binding. Headless and tooling callers retain desktop storage defaults. */
public final class PlatformRuntime {
    private static PlatformHost host;
    private static HostWindow window;
    private static final StorageLocations DEFAULT_STORAGE = StorageLocations.desktopPaths();

    private PlatformRuntime() { }

    public static void install(PlatformHost next) {
        Objects.requireNonNull(next);
        if (host != null) throw new IllegalStateException("A live platform host is already installed");
        host = next;
    }

    public static PlatformHost host() { return host; }
    public static HostWindow window() { return window; }
    public static StorageLocations storage() { return host == null ? DEFAULT_STORAGE : host.storage(); }
    public static HostCapabilities capabilities() { return host == null ? HostCapabilities.DESKTOP : host.capabilities(); }
    public static void attachWindow(HostWindow next) { window = next; }
    public static void clear() { window = null; host = null; }
}
