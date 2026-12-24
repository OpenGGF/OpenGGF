package com.openggf.platform;

import java.util.Objects;
import java.util.ServiceLoader;

/** Process-wide live host binding. Headless and tooling callers retain desktop storage defaults. */
public final class PlatformRuntime {
    private static volatile PlatformHost host;
    private static volatile HostWindow window;
    private static final StorageLocations DEFAULT_STORAGE = StorageLocations.desktopPaths();

    private PlatformRuntime() { }

    public static synchronized void install(PlatformHost next) {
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
        PlatformHost current = host;
        if (current != null) return current;
        PlatformHost desktop = Standalone.HOST;
        if (desktop == null) throw new IllegalStateException("No desktop platform host is packaged");
        return desktop;
    }

    static Thread virtualWorker(String name, Runnable task) {
        PlatformHost current = host;
        if (current == null) current = Standalone.HOST;
        return current == null ? null : current.virtualWorker(name, task);
    }

    static RuntimeMemory runtimeMemory() {
        PlatformHost current = host;
        if (current == null) current = Standalone.HOST;
        return current == null ? new RuntimeMemory() { } : current.runtimeMemory();
    }
    public static StorageLocations storage() {
        PlatformHost current = host;
        return current == null ? DEFAULT_STORAGE : current.storage();
    }

    public static HostCapabilities capabilities() {
        PlatformHost current = host;
        return current == null ? HostCapabilities.DESKTOP : current.capabilities();
    }

    public static void attachWindow(HostWindow next) { window = next; }
    public static synchronized void clear() {
        window = null;
        host = null;
        VorbisDecoder.clear();
    }
}
