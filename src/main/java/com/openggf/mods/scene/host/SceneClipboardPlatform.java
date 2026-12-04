package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneClipboard.Result;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import com.openggf.platform.HostWindow;

/** Engine-internal platform owner. Native handles and clipboard reads never enter the scene API. */
public final class SceneClipboardPlatform {
    private final Thread owner = Thread.currentThread();
    private final Consumer<String> writer;
    private final LongSupplier clock;
    private boolean focused = true;
    private boolean iconified;

    SceneClipboardPlatform(Consumer<String> writer, LongSupplier clock) {
        this.writer = writer;
        this.clock = java.util.Objects.requireNonNull(clock);
    }

    public static SceneClipboardPlatform unavailable() {
        return new SceneClipboardPlatform(null, System::nanoTime);
    }

    public static SceneClipboardPlatform forWindow(HostWindow window) {
        var platform = new SceneClipboardPlatform(text -> {
            if (!window.writeClipboard(text)) throw new IllegalStateException("Clipboard unavailable");
        }, System::nanoTime);
        platform.focused = window.focused();
        platform.iconified = window.iconified();
        return platform;
    }

    boolean isOwnerThread() { return Thread.currentThread() == owner; }
    boolean foreground() { return focused && !iconified; }
    boolean available() { return writer != null; }
    long nanoTime() { return clock.getAsLong(); }

    boolean focusChanged(boolean value) {
        requireOwner();
        boolean wasForeground = foreground();
        focused = value;
        return wasForeground && !foreground();
    }

    boolean iconifyChanged(boolean value) {
        requireOwner();
        boolean wasForeground = foreground();
        iconified = value;
        return wasForeground && !foreground();
    }

    Result write(String text) {
        requireOwner();
        if (!foreground()) return Result.DENIED;
        if (writer == null) return Result.UNAVAILABLE;
        try {
            writer.accept(text);
            return Result.SUCCESS;
        } catch (RuntimeException | LinkageError unavailable) {
            // Native exception messages can contain clipboard text. Never propagate or log them.
            return Result.UNAVAILABLE;
        }
    }

    private void requireOwner() {
        if (!isOwnerThread()) throw new IllegalStateException("Clipboard requires the platform thread");
    }
}
