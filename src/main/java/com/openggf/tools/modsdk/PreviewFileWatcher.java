package com.openggf.tools.modsdk;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Debounced {@link WatchService} wrapper over a set of local creator source files.
 * Watches parent directories so both in-place saves and atomic temp-rename saves trigger reloads.
 */
final class PreviewFileWatcher implements AutoCloseable {
    private final WatchService watchService;
    private final long debounceMillis;
    private final Consumer<PreviewFileWatcher> onChange;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Set<Path> watchedFiles = new HashSet<>();
    private final Map<Path, WatchKey> directoryKeys = new HashMap<>();
    private final Map<WatchKey, Path> keyDirectories = new HashMap<>();
    private final Thread thread;

    PreviewFileWatcher(List<Path> files, long debounceMillis, Consumer<PreviewFileWatcher> onChange) throws IOException {
        Objects.requireNonNull(files, "files");
        if (debounceMillis < 0) {
            throw new IllegalArgumentException("debounceMillis must be nonnegative");
        }
        this.debounceMillis = debounceMillis;
        this.onChange = Objects.requireNonNull(onChange, "onChange");
        this.watchService = FileSystems.getDefault().newWatchService();
        try {
            updateWatchedFiles(files);
        } catch (IOException | IllegalArgumentException failure) {
            try {
                watchService.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        this.thread = new Thread(this::watchLoop, "ggfmod-preview-watcher");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    synchronized void updateWatchedFiles(List<Path> files) throws IOException {
        if (closed.get()) {
            return;
        }
        Set<Path> nextFiles = new HashSet<>();
        Set<Path> nextDirs = new HashSet<>();
        for (Path file : files) {
            if (file == null) {
                continue;
            }
            Path trigger = file.toAbsolutePath().normalize();
            Path parent = trigger.getParent();
            // A manifest may name a folder before it is saved. Each reload moves the
            // watch down to the next missing component, then to the recording itself.
            while (parent != null && Files.notExists(parent)) {
                trigger = parent;
                parent = parent.getParent();
            }
            if (parent != null && Files.isDirectory(parent)) {
                // WatchService can return one key for two names of the same directory.
                // Use that directory's real path for events, leaving the session's inputs intact.
                Path directory = parent.toRealPath();
                nextFiles.add(directory.resolve(trigger.getFileName()));
                nextDirs.add(directory);
            }
        }
        watchedFiles.clear();
        watchedFiles.addAll(nextFiles);

        Iterator<Map.Entry<Path, WatchKey>> iterator = directoryKeys.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Path, WatchKey> entry = iterator.next();
            if (!nextDirs.contains(entry.getKey())) {
                entry.getValue().cancel();
                keyDirectories.remove(entry.getValue());
                iterator.remove();
            }
        }
        for (Path dir : nextDirs) {
            if (!directoryKeys.containsKey(dir)) {
                WatchKey key = dir.register(watchService,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY,
                        StandardWatchEventKinds.ENTRY_DELETE);
                directoryKeys.put(dir, key);
                keyDirectories.put(key, dir);
            }
        }
    }

    boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() throws IOException {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        synchronized (this) {
            for (WatchKey key : directoryKeys.values()) {
                key.cancel();
            }
            directoryKeys.clear();
            keyDirectories.clear();
        }
        try {
            watchService.close();
        } finally {
            thread.interrupt();
            try {
                thread.join(2_000L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void watchLoop() {
        boolean pending = false;
        long deadlineNanos = 0L;
        while (!closed.get()) {
            WatchKey key;
            try {
                if (pending) {
                    long remainingNanos = deadlineNanos - System.nanoTime();
                    if (remainingNanos <= 0L) {
                        pending = false;
                        onChange.accept(this);
                        continue;
                    }
                    key = watchService.poll(Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos)),
                            TimeUnit.MILLISECONDS);
                    if (key == null) {
                        pending = false;
                        onChange.accept(this);
                        continue;
                    }
                } else {
                    key = watchService.take();
                }
            } catch (ClosedWatchServiceException stopped) {
                return;
            } catch (InterruptedException interrupted) {
                if (closed.get()) {
                    return;
                }
                Thread.currentThread().interrupt();
                return;
            }

            boolean matched = matchesWatchedFile(key);
            boolean valid = key.reset();
            if (!valid) {
                removeInvalidKey(key);
            }
            if (matched) {
                pending = true;
                deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(debounceMillis);
            }
        }
    }

    private synchronized boolean matchesWatchedFile(WatchKey key) {
        Path dir = keyDirectories.get(key);
        boolean matched = false;
        for (WatchEvent<?> event : key.pollEvents()) {
            WatchEvent.Kind<?> kind = event.kind();
            if (kind == StandardWatchEventKinds.OVERFLOW) {
                matched = true;
                continue;
            }
            if (dir != null && event.context() instanceof Path relative) {
                Path candidate = dir.resolve(relative).toAbsolutePath().normalize();
                if (watchedFiles.contains(candidate)) {
                    matched = true;
                }
            }
        }
        return matched;
    }

    private synchronized void removeInvalidKey(WatchKey key) {
        Path dir = keyDirectories.remove(key);
        if (dir != null) {
            directoryKeys.remove(dir, key);
        }
    }
}
