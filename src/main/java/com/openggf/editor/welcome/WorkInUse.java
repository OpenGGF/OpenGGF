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
 * Tells the other editors which projects and recovery copies this one is working on. Each folder with such work holds
 * one empty file whose bytes the editors lock, a byte for each piece of work. The system lets go of the locks when an
 * editor ends, however it ends. Where a folder cannot be written or locked, nothing in it counts as in use.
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
        Path file() { return folder.resolve(FILE); }
    }

    private final Map<Work, FileLock> held = new HashMap<>();
    /** A system may drop every lock a program has on a file when it closes that file once, so each is opened once. */
    private final Map<Path, FileChannel> files = new HashMap<>();

    /** Makes {@code path} this editor's. Returns false when another editor has it. */
    boolean take(Path path) {
        Work work = null;
        try {
            Files.createDirectories(path.toAbsolutePath().normalize().getParent());
            work = Work.of(path);
            while (!held.containsKey(work)) {
                var lock = lock(work);
                if (lock == null) return false;
                // The last editor to leave the folder may have taken the file with it since it was opened here.
                if (Files.exists(work.file()) || worksIn(work.folder())) held.put(work, lock);
                else files.remove(work.folder()).close();
            }
            return true;
        } catch (IOException cannotLock) {
            return true;
        } finally { if (work != null) tidy(work.folder()); }
    }

    /** Whether another editor has {@code path}. */
    boolean elsewhere(Path path) {
        var work = Work.of(path);
        if (held.containsKey(work) || !Files.exists(work.file())) return false;
        try {
            var lock = lock(work);
            if (lock == null) return true;
            lock.release();
            return false;
        } catch (IOException cannotLock) {
            return false;
        } finally { tidy(work.folder()); }
    }

    void release(Path path) { release(Work.of(path)); }

    private void release(Work work) {
        var lock = held.remove(work);
        if (lock == null) return;
        try { lock.release(); }
        catch (IOException gone) { /* a lock that is gone holds nothing */ }
        tidy(work.folder());
    }

    /** Null when somebody else has it. */
    private FileLock lock(Work work) throws IOException {
        var file = files.get(work.folder());
        if (file == null) files.put(work.folder(), file = FileChannel.open(work.file(), StandardOpenOption.CREATE, StandardOpenOption.WRITE));
        try { return file.tryLock(work.place(), 1, false); }
        catch (OverlappingFileLockException inThisProgram) { return null; }
    }

    /** Closes the file of a folder without work of this editor. The last editor to leave takes the file with it. */
    private void tidy(Path folder) {
        if (worksIn(folder)) return;
        try (var file = files.remove(folder)) {
            if (file != null && file.tryLock() != null) Files.deleteIfExists(folder.resolve(FILE));
        } catch (IOException | OverlappingFileLockException inUse) { /* it stays for the editor that uses it */ }
    }

    private boolean worksIn(Path folder) { return held.keySet().stream().anyMatch(work -> work.folder().equals(folder)); }

    @Override public void close() { for (var work : List.copyOf(held.keySet())) release(work); }
}
