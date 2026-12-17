package com.openggf.desktop;

import com.openggf.platform.HostGamepads;
import com.openggf.platform.memory.NativePointers;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.RuntimeMemory;
import com.openggf.platform.VorbisDecoder;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.StorageLocations;

public final class DesktopHost implements PlatformHost {
    private final boolean mouseTouch = Boolean.getBoolean("openggf.touch.mouse");
    private final StorageLocations storage = StorageLocations.desktopPaths();

    @Override public void applyWindowIcon(long window) {
        WindowIconLoader.apply(window);
    }

    @Override public boolean writeLegacyClipboard(long window, String text) {
        return GlfwHostWindow.writeClipboard(window, text);
    }

    @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
        return new GlfwHostWindow(title, width, height, events, mouseTouch);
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
