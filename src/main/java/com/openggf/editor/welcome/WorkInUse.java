package com.openggf.editor.welcome;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lets editors tell each other what they are working on, so that a creator hears of it in time. No work depends on
 * it: a folder may refuse to be locked and a file can have several names, so what may be replaced is decided by what is
 * in the file, when it is written ({@link com.openggf.editor.project.EditorProjectStore#save}).
 *
 * <p>Each folder with such work has one file whose bytes the editors lock, a byte for each piece of work. The system
 * lets go of the locks when an editor ends, however it ends. The file itself is never written to and stays there.
 */
final class WorkInUse implements AutoCloseable {
    static final String FILE = ".openggf-in-use";

    private record Work(Path folder, long place) {
        static Work of(Path path) {
            Path full = path.toAbsolutePath().normalize(), folder = full.getParent();
            try { folder = folder.toRealPath(); }
            catch (IOException notThere) { /* nobody works in a folder that is not there */ }
            // Some systems take Hill and hill for one name.
            return new Work(folder, Integer.toUnsignedLong(full.getFileName().toString().toLowerCase(Locale.ROOT).hashCode()));
        }
    }

    /** @param lock null where the folder could not be locked, so that only editors in this program know */
    private record Hold(WorkInUse editor, FileLock lock) { }

    // Shared by all editors in this program: a system may drop every lock it has on a file when it closes that file once.
    private static final Map<Work, Hold> HOLDS = new HashMap<>();
    private static final Map<Path, FileChannel> FILES = new HashMap<>();

    /** Tells the others that this editor works on {@code path}. Returns false when another one is known to. */
    boolean take(Path path) {
        synchronized (HOLDS) {
            FileLock lock = null;
            Work work = null;
            try {
                Files.createDirectories(path.toAbsolutePath().normalize().getParent());
                work = Work.of(path);
                var hold = HOLDS.get(work);
                if (hold != null && (hold.editor() != this || hold.lock() != null)) return hold.editor() == this;
                HOLDS.remove(work);
                lock = lock(work);
                if (lock == null) return false;
            } catch (IOException cannotTell) {
                if (work == null) work = Work.of(path);
            } finally { if (lock == null) tidy(work); }
            HOLDS.put(work, new Hold(this, lock));
            return true;
        }
    }

    /** Whether another editor is known to work on {@code path}. */
    boolean elsewhere(Path path) {
        synchronized (HOLDS) {
            var work = Work.of(path);
            var hold = HOLDS.get(work);
            if (hold != null) return hold.editor() != this;
            if (!Files.exists(work.folder().resolve(FILE))) return false;
            try {
                var lock = lock(work);
                if (lock == null) return true;
                lock.release();
                return false;
            } catch (IOException cannotTell) {
                return false;
            } finally { tidy(work); }
        }
    }

    void release(Path path) { release(Work.of(path)); }

    /** This editor goes on with {@code path}, which may be null, and nothing else. */
    void keepOnly(Path path) {
        synchronized (HOLDS) {
            var kept = path == null ? null : Work.of(path);
            for (var work : List.copyOf(HOLDS.keySet())) if (!work.equals(kept)) release(work);
            if (path != null) take(path);
        }
    }

    private void release(Work work) {
        synchronized (HOLDS) {
            var hold = HOLDS.get(work);
            if (hold == null || hold.editor() != this) return;
            HOLDS.remove(work);
            try { if (hold.lock() != null) hold.lock().release(); }
            catch (IOException gone) { /* a lock that is gone holds nothing */ }
            tidy(work);
        }
    }

    /** Null when somebody else has it. */
    private static FileLock lock(Work work) throws IOException {
        var file = FILES.get(work.folder());
        if (file == null) FILES.put(work.folder(), file = FileChannel.open(work.folder().resolve(FILE), StandardOpenOption.CREATE, StandardOpenOption.WRITE));
        try { return file.tryLock(work.place(), 1, false); }
        catch (OverlappingFileLockException inThisProgram) { return null; }
    }

    /** Closes the file of a folder that no editor in this program works in any more. */
    private static void tidy(Work left) {
        if (left == null || HOLDS.entrySet().stream().anyMatch(hold -> hold.getValue().lock() != null && hold.getKey().folder().equals(left.folder()))) return;
        try (var file = FILES.remove(left.folder())) { /* only to close it */ }
        catch (IOException gone) { /* it is closed either way */ }
    }

    @Override public void close() { keepOnly(null); }
}
