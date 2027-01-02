package com.openggf.desktop.update;

import com.openggf.platform.AppUpdates;
import com.openggf.platform.EngineThreads;
import com.openggf.version.AppVersion;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static com.openggf.desktop.update.DesktopPackage.Installation;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** One background operation at a time. A cancelled worker can never publish a later result. */
public final class DesktopUpdates implements AppUpdates, AutoCloseable {
    private static final System.Logger LOG = System.getLogger(DesktopUpdates.class.getName());
    private final Installation install;
    private final ReleaseVersion current;
    private final ReleaseFeed feed;
    private final Set<Thread> outstanding = new HashSet<>();
    private FileChannel channel;
    private boolean installing;
    private Set<Path> abandoned = Set.of();
    private Path preference;
    private Thread worker;
    private ReleaseFeed.Offer offer;
    private UpdateInstaller.Pending pending;
    private Mode mode = Mode.ASK;
    private Step step = Step.IDLE;
    private int percent;
    private boolean announced;
    private boolean closed;

    public static DesktopUpdates open() {
        var version = ReleaseVersion.installed(AppVersion.engineBuild());
        if (version == null) return null;
        try {
            var install = DesktopPackage.running();
            if (install != null) return new DesktopUpdates(install, version, new ReleaseFeed());
        } catch (IOException | SecurityException unavailable) {
            LOG.log(System.Logger.Level.WARNING, "Cannot locate this release", unavailable);
        }
        return null;
    }

    DesktopUpdates(Installation install, ReleaseVersion current, ReleaseFeed feed) {
        this.install = install;
        this.current = current;
        this.feed = feed;
        try {
            Path cache = UpdateInstaller.home(install);
            channel = UpdateInstaller.lockFile(cache);
            try {
                abandoned = UpdateInstaller.abandonedJobs(cache, channel);
            } catch (IOException | DirectoryIteratorException | SecurityException unavailable) {
                // A vanished job or an unreadable directory must never bypass the player lock.
                LOG.log(System.Logger.Level.WARNING, "Skipping update recovery", unavailable);
            }
            // Waiting would leave this old executable running with the new libraries and bundled mods.
            var lease = channel.tryLock(0, Long.MAX_VALUE, true);
            if (lease == null) {
                installing = true;
                return;
            }
            if (!lease.isShared()) throw new IOException("Cannot share the update lock");
            preference = cache.resolve("mode");
            if (!Files.notExists(preference, NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(preference, NOFOLLOW_LINKS) || Files.size(preference) > 32)
                    throw new IOException("Cannot read update preference");
                mode = Mode.valueOf(Files.readString(preference).trim());
            }
            if (UpdateInstaller.lastInstallFailed(cache)) step = Step.FAILED;
            else if (mode != Mode.MANUAL) check();
            if (worker == null) begin(this::tidy);
        } catch (IOException | OverlappingFileLockException | IllegalArgumentException | SecurityException unavailable) {
            step = Step.BLOCKED;
            LOG.log(System.Logger.Level.WARNING, "Cannot start updates", unavailable);
        }
    }

    public boolean installing() { return installing; }

    private void tidy() {
        try {
            UpdateInstaller.tidy(install, abandoned);
        } catch (IOException | DirectoryIteratorException | SecurityException unavailable) {
            LOG.log(System.Logger.Level.WARNING, "Skipping update cleanup", unavailable);
        }
    }

    @Override public synchronized Status status() {
        return new Status(mode, step, current.toString(), offer == null ? "" : offer.version().toString(),
                offer != null && !offer.version().sameLine(current), offer == null ? 0 : offer.size(), percent,
                offer == null ? Highlights.NONE : offer.highlights());
    }

    @Override public synchronized boolean takeNotice() {
        if (announced || step != Step.AVAILABLE && step != Step.READY && step != Step.FAILED) return false;
        announced = true;
        return true;
    }

    @Override public synchronized void setMode(Mode next) {
        if (closed || step == Step.BLOCKED || next == mode) return;
        try {
            UpdateFiles.writeSetting(preference, next.name());
            mode = next;
        } catch (IOException | SecurityException failure) {
            cancel();
            fail(Step.BLOCKED, failure);
        }
    }

    @Override public synchronized void check() {
        if (closed || busy() || pending != null || step == Step.BLOCKED) return;
        boolean retry = step == Step.FAILED;
        step = Step.CHECKING;
        offer = null;
        begin(() -> {
            if (retry) UpdateInstaller.acknowledgeFailure(preference.getParent());
            tidy();
            var found = feed.check(current, install.kind());
            synchronized (this) {
                if (obsolete()) return;
                offer = found;
                if (found == null) { step = Step.CURRENT; return; }
                // A release line can change the Mod API. Ask even when same-line fixes install automatically.
                if (mode != Mode.AUTOMATIC || !found.version().sameLine(current)) { step = Step.AVAILABLE; return; }
                step = Step.DOWNLOADING;
            }
            prepare(found);
        });
    }

    @Override public synchronized void download() {
        if (closed || step != Step.AVAILABLE) return;
        step = Step.DOWNLOADING;
        var selected = offer;
        begin(() -> prepare(selected));
    }

    private void prepare(ReleaseFeed.Offer selected) throws IOException {
        var next = UpdateInstaller.prepare(install, feed, selected, value -> {
            synchronized (this) {
                if (!obsolete()) percent = value;
            }
        });
        synchronized (this) {
            if (!obsolete()) {
                pending = next;
                step = Step.READY;
                return;
            }
        }
        next.discard();
    }

    private boolean busy() { return step == Step.CHECKING || step == Step.DOWNLOADING; }
    private boolean obsolete() { return closed || worker != Thread.currentThread(); }

    @Override public synchronized void cancel() {
        if (closed || !busy() && pending == null) return;
        if (worker != null) worker.interrupt();
        worker = null;
        var abandoned = pending;
        pending = null;
        step = offer == null ? Step.IDLE : Step.AVAILABLE;
        percent = 0;
        if (abandoned != null) begin(abandoned::discard);
    }

    @FunctionalInterface private interface Work { void run() throws IOException; }

    private synchronized void begin(Work work) {
        percent = 0;
        worker = EngineThreads.unstarted("OpenGGF updates", () -> {
            try {
                work.run();
            } catch (IOException | SecurityException failure) {
                synchronized (this) {
                    if (!obsolete()) fail(failure instanceof ReleaseFeed.InvalidPackage ? Step.INVALID
                            : step == Step.CHECKING ? Step.OFFLINE : Step.FAILED, failure);
                }
            } finally {
                synchronized (this) { outstanding.remove(Thread.currentThread()); }
            }
        });
        outstanding.add(worker);
        worker.start();
    }

    private void fail(Step reason, Exception failure) {
        step = reason;
        LOG.log(System.Logger.Level.WARNING, "OpenGGF update failed", failure);
    }

    public synchronized void cleanExit() {
        if (pending == null || closed) return;
        var ready = pending;
        pending = null;
        try {
            ready.handOff();
        } catch (IOException | SecurityException failure) {
            fail(Step.FAILED, failure);
        }
    }

    @Override public void close() {
        Set<Thread> finishing;
        synchronized (this) {
            if (closed) return;
            closed = true;
            if (busy()) worker.interrupt();
            finishing = Set.copyOf(outstanding);
        }
        // Give interrupted downloads and cancelled stages time to dispose of their own files.
        // Never wait for a network timeout on the way out of the game.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        try {
            for (Thread task : finishing) {
                long remaining = deadline - System.nanoTime();
                if (remaining > 0) TimeUnit.NANOSECONDS.timedJoin(task, remaining);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        try (var lease = channel) {
            if (pending != null) pending.discard();
        } catch (IOException | SecurityException failure) {
            LOG.log(System.Logger.Level.WARNING, "Cannot finish update cleanup", failure);
        }
    }
}
