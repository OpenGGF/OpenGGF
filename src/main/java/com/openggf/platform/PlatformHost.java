package com.openggf.platform;

import com.openggf.platform.memory.NativePointers;
import com.openggf.platform.text.FontShaper;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Live process services installed before creating the engine's runtime services. */
public interface PlatformHost {
    /** Read a local cartridge or archive without importing it into the stock library. */
    @FunctionalInterface
    interface CartridgeFiles {
        java.io.InputStream open(Path file) throws java.io.IOException;
    }

    default CartridgeFiles localCartridges() { return null; }

    /** Null uses the in-game browser. A native picker completes with null when dismissed. */
    default CompletableFuture<PickedModPackage> pickModPackage() { return null; }

    default FrameDiagnostics diagnostics() { return null; }
    /** A one-time step which prepares the game's code before play, or null when the host has none. */
    default SpeedSetup speedSetup() { return null; }
    HostWindow openWindow(String title, int width, int height, HostWindow.Events events);
    StorageLocations storage();
    HostCapabilities capabilities();
    /** Optional host-pinned HTTPS source for platforms without desktop key providers. */
    record CatalogueFeed(String url, java.util.function.BiPredicate<byte[], byte[]> verifies) { }
    default CatalogueFeed catalogueFeed() { return null; }
    /**
     * OpenGGF's own signed mods, separate from the data packs above. No released build has one yet.
     * The list keys list and withdraw. Only the code keys can introduce code.
     */
    record MarketplaceFeed(String url, java.util.Set<String> redirectHosts,
                           java.util.function.BiPredicate<byte[], byte[]> list,
                           java.util.function.BiPredicate<byte[], byte[]> code) { }
    default MarketplaceFeed marketplaceFeed() { return null; }
    /**
     * Loads one verified mod's own bytecode, on a platform which cannot run its Java classes.
     *
     * @param packages the mod's own packages. The app may hold an older copy of the same mod, so
     *                 classes in these come from {@code code} first. The engine's are never among them.
     */
    default ClassLoader modClasses(String sha256, byte[] code, java.util.Set<String> packages) throws java.io.IOException {
        throw new UnsupportedOperationException("This host cannot load downloaded code");
    }
    PcmDevice openPcmDevice(boolean isolated);

    default NativePointers nativePointers() {
        throw new UnsupportedOperationException("No host native pointer operations are installed");
    }
    default RuntimeMemory runtimeMemory() { return new RuntimeMemory() { }; }
    default String executableCommand() { return ""; }
    default long processId() { return -1; }
    /** Decorate an existing tool window when the host supports native window icons. */
    default void applyWindowIcon(long window) { }
    default boolean writeLegacyClipboard(long window, String text) { return false; }
    default VorbisDecoder vorbisDecoder() {
        throw new UnsupportedOperationException("No host Vorbis decoder is installed");
    }

    /** The host's own OpenType shaper, or null to use the desktop HarfBuzz and FreeType natives. */
    default FontShaper fontShaper() { return null; }

    /** Create a host worker when the runtime supports virtual threads. */
    default Thread virtualWorker(String name, Runnable task) { return null; }

    /** A short touch acknowledgement, when the host offers haptic feedback. */
    default void touchPulse() { }

    default TouchPreferences touchPreferences() { return TouchPreferences.DEFAULT; }
    default boolean saveTouchPreferences(TouchPreferences settings) { return false; }

    /** The system picker rejects protected roots such as Downloads for folder access. */
    default boolean gameFolderPickerRestricted() { return false; }

    default HostGamepads gamepads() { return List::of; }

    /**
     * Starts the host file picker if available. Deliver private local copies, or an empty
     * list on cancellation, on the engine thread through its event pump.
     */
    default boolean pickGameFiles(boolean folder, Consumer<List<Path>> result) { return false; }

    /** Games added through {@link #pickGameFiles} become private copies; the originals are not touched. */
    default boolean importsGameCopies() { return false; }
}
