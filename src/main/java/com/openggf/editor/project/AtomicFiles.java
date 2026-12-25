package com.openggf.editor.project;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Puts a finished temporary file in place of another. */
public final class AtomicFiles {
    private AtomicFiles() { }

    /** In one step where the file system can do that; some network and synced folders can't. */
    public static void replace(Path finished, Path target) throws IOException {
        try {
            Files.move(finished, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(finished, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
