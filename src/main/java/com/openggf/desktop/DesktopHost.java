package com.openggf.desktop;

import com.openggf.platform.HostGamepads;
import com.openggf.platform.memory.NativePointers;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.RuntimeMemory;
import com.openggf.platform.VorbisDecoder;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.isolation.PlayerPlatform;
import com.openggf.isolation.SessionLauncher;
import com.openggf.mods.code.ModExecutionHost;
import com.openggf.platform.StorageLocations;

public final class DesktopHost implements PlayerPlatform {
    private final Role role;
    private com.openggf.desktop.update.DesktopUpdates updates;

    @Override public com.openggf.platform.AppUpdates updates() { return updates; }

    @Override public void runPlayer(Runnable play) {
        try (var session = com.openggf.desktop.update.DesktopUpdates.open()) {
            if (session != null && session.installing()) {
                System.err.println("OpenGGF is finishing an update. Start it again in a moment.");
                return;
            }
            updates = session;
            play.run();
            if (session != null) session.cleanExit();
        } finally {
            updates = null;
        }
    }

    public DesktopHost() { this(ModExecutionHost.ordinaryRole()); }
    private DesktopHost(Role role) { this.role = role; }

    /** Runs every mod in a separate restricted process. Without an installed worker, mods cannot play. */
    public static DesktopHost forIsolatedMods() { return new DesktopHost(Role.PLAYER); }

    public static DesktopHost forAuthor() {
        if (!com.openggf.mods.DevelopmentModSource.isConfigured()) {
            throw new IllegalStateException("Missing developer input");
        }
        return new DesktopHost(Role.AUTHORING);
    }
    @Override public Role modRole() { return role; }

    /** An author run differs from an ordinary launch only once ordinary launches isolate mods. */
    private static boolean unusualAccess(Role role) {
        return role == Role.AUTHORING && ModExecutionHost.ordinaryRole() == Role.PLAYER;
    }

    /** Developer entry point for the isolated player. No menu, setting or fallback starts it. */
    public static final class IsolatedRun {
        private IsolatedRun() { }

        public static void main(String[] args) { com.openggf.Engine.run(forIsolatedMods()); }
    }

    /** SDK-only entry point. Supplying a JVM property to the game cannot select this role. */
    public static final class AuthorRun {
        private AuthorRun() { }

        public static void main(String[] args) {
            if (args.length != 1 || !java.nio.file.Files.isDirectory(java.nio.file.Path.of(args[0]))) {
                throw new IllegalArgumentException("An author build directory is required");
            }
            System.setProperty(com.openggf.mods.DevelopmentModSource.PROPERTY, args[0]);
            var host = forAuthor();
            if (unusualAccess(host.role)) System.err.println("UNSANDBOXED author session. Run only your own code here.");
            com.openggf.Engine.run(host);
        }
    }
    @Override public SessionLauncher sessionLauncher() { return DesktopSessionLauncher.installed(); }
    @Override public boolean acceptsExternalPackages() { return true; }
    @Override public boolean allowsCatalogueProperties() { return true; }
    @Override public com.openggf.isolation.SessionPairing pairing() { return new DesktopPairing(); }
    private final boolean mouseTouch = Boolean.getBoolean("openggf.touch.mouse");
    private final StorageLocations storage = StorageLocations.desktopPaths();

    @Override public void applyWindowIcon(long window) {
        WindowIconLoader.apply(window);
    }

    @Override public boolean writeLegacyClipboard(long window, String text) {
        return GlfwHostWindow.writeClipboard(window, text);
    }

    @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
        return new GlfwHostWindow(unusualAccess(role) ? "[UNSANDBOXED SDK] " + title : title,
                width, height, events, mouseTouch);
    }
    @Override public StorageLocations storage() { return storage; }
    @Override public HostCapabilities capabilities() {
        return mouseTouch ? new HostCapabilities(true, true, true, true, true, true, true) : HostCapabilities.DESKTOP;
    }
    @Override public HostGamepads gamepads() { return new GlfwGamepadStateSource(); }
    @Override public PcmDevice openPcmDevice(boolean isolated) { return new OpenAlDevice(isolated); }
    @Override public NativePointers nativePointers() { return new LwjglNativeMemory(); }
    @Override public RuntimeMemory runtimeMemory() { return new DesktopRuntimeMemory(); }
    @Override public VorbisDecoder vorbisDecoder() { return new StbVorbisDecoder(); }
    @Override public String executableCommand() { return DesktopProcess.command(); }
    @Override public long processId() { return DesktopProcess.pid(); }
    @Override public Thread virtualWorker(String name, Runnable task) { return DesktopThreads.virtual(name, task); }
}
