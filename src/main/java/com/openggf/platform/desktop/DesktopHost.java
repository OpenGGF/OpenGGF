package com.openggf.platform.desktop;

import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.audio.output.OpenAlPcmSink;
import com.openggf.control.GamepadStateSource;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.StorageLocations;

import java.util.function.Consumer;

public final class DesktopHost implements PlatformHost {
    private final boolean mouseTouch = Boolean.getBoolean("openggf.touch.mouse");
    private final StorageLocations storage = StorageLocations.desktopPaths();

    public static boolean writeLegacyClipboard(long window, String text) {
        return GlfwHostWindow.writeClipboard(window, text);
    }

    @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
        return new GlfwHostWindow(title, width, height, events, mouseTouch);
    }
    @Override public StorageLocations storage() { return storage; }
    @Override public HostCapabilities capabilities() {
        return mouseTouch ? new HostCapabilities(true, true, true, true, true, true, true) : HostCapabilities.DESKTOP;
    }
    @Override public GamepadStateSource gamepads() { return new GlfwGamepadStateSource(); }
    @Override public AudioPresentationSink openSound(Consumer<Throwable> failure, Consumer<String> warning) {
        return OpenAlPcmSink.openDefault(failure, warning);
    }
}
