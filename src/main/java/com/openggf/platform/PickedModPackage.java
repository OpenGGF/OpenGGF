package com.openggf.platform;

import java.nio.file.Path;

/** Caller closes this after the import worker finishes reading, even on failure or cancellation. */
public interface PickedModPackage extends AutoCloseable {
    Path file();

    /** The desktop browser returns the original file, which belongs to the player. */
    @Override default void close() { }
}
