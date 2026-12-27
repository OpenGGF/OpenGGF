package com.openggf.desktop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestX11Display {
    @Test void onlyLocalDisplayWithAnIdentifiedXvfbServerIsVirtual(@TempDir Path locks) throws IOException {
        assertFalse(X11Display.isXvfb(":99", locks, pid -> "/usr/bin/Xvfb"));
        Path lock = Files.writeString(locks.resolve(".X99-lock"), "       123\n");
        assertTrue(X11Display.isXvfb(":99.0", locks, pid -> pid == 123 ? "/usr/bin/Xvfb" : null));
        assertFalse(X11Display.isXvfb(":99", locks, pid -> "/usr/bin/Xwayland"));
        assertFalse(X11Display.isXvfb("localhost:99.0", locks, pid -> "/usr/bin/Xvfb"));
        assertFalse(X11Display.isXvfb(":99", locks, pid -> null));
        Files.writeString(lock, "invalid");
        assertFalse(X11Display.isXvfb(":99", locks, pid -> "/usr/bin/Xvfb"));
    }
}
