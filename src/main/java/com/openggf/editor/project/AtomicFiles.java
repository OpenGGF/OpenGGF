package com.openggf.editor.project;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Puts a finished file where it belongs. */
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

    /**
     * Where there is nothing yet. Anything that has appeared at {@code target} stays, and {@code finished} too
     * ({@link FileAlreadyExistsException}).
     */
    public static void create(Path finished, Path target) throws IOException {
        // A link is refused when the name is taken; a move looks first and moves afterwards.
        try { Files.createLink(target, finished); }
        catch (FileAlreadyExistsException taken) { throw taken; }
        catch (IOException | UnsupportedOperationException noLinks) {
            Files.move(finished, target);
            return;
        }
        try { Files.delete(finished); }
        catch (IOException stays) {
            Files.deleteIfExists(target);
            throw stays;
        }
    }
}
