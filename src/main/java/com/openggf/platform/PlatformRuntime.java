package com.openggf.platform;

import java.util.Objects;
import java.util.ServiceLoader;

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

    /** Select the packaged desktop provider for standalone desktop and test entry points. */
    public static PlatformHost desktopHost() {
        PlatformHost desktop = discoverDesktopHost();
        if (desktop == null) throw new IllegalStateException("No desktop platform host is packaged");
        return desktop;
    }

    private static PlatformHost discoverDesktopHost() {
        var providers = ServiceLoader.load(PlatformHost.class, PlatformHost.class.getClassLoader()).iterator();
        return providers.hasNext() ? providers.next() : null;
    }

    private static final class Standalone {
        private static final PlatformHost HOST = discoverDesktopHost();
    }

    public static PlatformHost host() { return host; }
    public static HostWindow window() { return window; }
    public static PlatformHost hostOrDesktop() {
        return host == null ? desktopHost() : host;
    }

    static Thread virtualWorker(String name, Runnable task) {
        PlatformHost current = host == null ? Standalone.HOST : host;
        return current == null ? null : current.virtualWorker(name, task);
    }

    static RuntimeMemory runtimeMemory() {
        PlatformHost current = host == null ? Standalone.HOST : host;
        return current == null ? new RuntimeMemory() { } : current.runtimeMemory();
    }
    public static StorageLocations storage() { return host == null ? DEFAULT_STORAGE : host.storage(); }
    public static HostCapabilities capabilities() { return host == null ? HostCapabilities.DESKTOP : host.capabilities(); }
    public static void attachWindow(HostWindow next) { window = next; }
    public static void clear() { window = null; host = null; }
}
