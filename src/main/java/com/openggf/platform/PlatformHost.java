package com.openggf.platform;

import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.control.GamepadStateSource;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Live process services installed before creating the engine's runtime services. */
public interface PlatformHost {
    HostWindow openWindow(String title, int width, int height, HostWindow.Events events);
    StorageLocations storage();
    HostCapabilities capabilities();
    AudioPresentationSink openSound(Consumer<Throwable> failure, Consumer<String> warning);

    default GamepadStateSource gamepads() { return GamepadStateSource.noop(); }

    /**
     * Starts the host file picker if available. Deliver private local copies, or an empty
     * list on cancellation, on the engine thread through its event pump.
     */
    default boolean pickGameFiles(boolean folder, Consumer<List<Path>> result) { return false; }
}
