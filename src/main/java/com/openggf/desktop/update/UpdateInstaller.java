package com.openggf.desktop.update;

import com.openggf.version.AppVersion;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntConsumer;

import static com.openggf.desktop.update.DesktopPackage.Installation;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.*;

/**
 * The staged release does the swap. In particular no running Windows executable, JAR or DLL has
 * to overwrite itself. No paths or commands come from a saved update request or the network.
 */
public final class UpdateInstaller {
    private static final String HOME = ".openggf-updates";
    private static final String BUILD = "package";
    private static final String FAILED = "incomplete";
    private static final String DONE = "finished";
    private static final System.Logger LOG = System.getLogger(UpdateInstaller.class.getName());

    private UpdateInstaller() { }

    static Path home(Installation install) throws IOException {
        Path cache = install.root().resolve(HOME);
        Files.createDirectories(cache);
        if (!Files.isDirectory(cache, NOFOLLOW_LINKS) || !cache.toRealPath().equals(cache))
            throw new IOException("Unsafe update directory");
        return cache;
    }

    static FileChannel lockFile(Path cache) throws IOException {
        return FileChannel.open(cache.resolve("in-use"), CREATE, READ, WRITE, NOFOLLOW_LINKS);
    }

    static boolean lastInstallFailed(Path cache) {
        return Files.exists(cache.resolve(FAILED), NOFOLLOW_LINKS);
    }

    static void acknowledgeFailure(Path cache) throws IOException {
        if (Files.isRegularFile(cache.resolve(FAILED), NOFOLLOW_LINKS)) Files.deleteIfExists(cache.resolve(FAILED));
    }

    record Pending(UpdateTransaction transaction, ReleaseVersion target) {
        Path job() { return transaction.staged().getParent(); }

        void discard() throws IOException {
            if (!realJob(job()) || !realDirectory(transaction.staged())) throw new IOException("Unsafe stage");
            UpdateFiles.exactContents(transaction.staged(), transaction.after());
            UpdateFiles.discard(transaction.staged());
            Files.delete(job());
        }

        /** Only a normal return from the engine gets here. A shutdown hook would also run after a crash. */
        void handOff() throws IOException {
            var kind = transaction.install().kind();
            Path stage = transaction.staged();
            Path cache = home(transaction.install());
            UpdateFiles.writeSetting(cache.resolve(FAILED), target.toString());
            if (!stage.getParent().getParent().equals(cache) || !realJob(job()) || !realDirectory(stage))
                throw new IOException("Invalid staging directory");
            UpdateFiles.exactContents(stage, transaction.after());
            if (!UpdateFiles.verified(stage, kind).equals(transaction.after()))
                throw new IOException("Staged update has changed");
            Path program = stage.resolve(kind.program);
            List<String> command = kind == DesktopPackage.JAR
                    ? List.of(Path.of(System.getProperty("java.home"), "bin", isWindows() ? "java.exe" : "java").toString(),
                    "-cp", kind.program, UpdateInstaller.class.getName())
                    : List.of(program.toString(), "--finish-update");
            Process child = new ProcessBuilder(command).directory(stage.toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            // Bind both ends to the inspected bytes. Never replay a request found on disk.
            try (var pipe = new DataOutputStream(child.getOutputStream())) {
                pipe.writeLong(ProcessHandle.current().pid());
                pipe.writeUTF(target.toString());
                pipe.writeUTF(fingerprint(kind, transaction.before()));
                pipe.writeUTF(fingerprint(kind, transaction.after()));
            }
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name").startsWith("Windows");
    }

    private static String fingerprint(DesktopPackage kind, Map<String, String> files) {
        return files.get(kind == DesktopPackage.JAR ? kind.program : UpdateFiles.INVENTORY);
    }

    static Pending prepare(Installation install, ReleaseFeed feed, ReleaseFeed.Offer offer,
                           IntConsumer progress) throws IOException {
        Path cache = home(install);
        var before = UpdateFiles.verified(install.root(), install.kind());
        Path job = Files.createTempDirectory(cache, "job-");
        boolean keep = false;
        try {
            Path archive = job.resolve("download");
            try (var output = Files.newOutputStream(archive, CREATE_NEW)) {
                feed.download(offer, output, progress);
            }
            if (offer.kind() != install.kind() || !UpdateFiles.hash(archive).equals(offer.sha256()))
                throw new ReleaseFeed.InvalidPackage("Staged archive changed");
            Path stage = job.resolve(BUILD);
            var after = install.kind() == DesktopPackage.JAR
                    ? PackageArchive.stageJar(archive, stage, offer.version())
                    : PackageArchive.unpack(install.kind(), archive, stage);
            if (install.kind() == DesktopPackage.JAR && !after.get(install.kind().program).equals(offer.sha256()))
                throw new ReleaseFeed.InvalidPackage("Staged JAR changed");
            Files.deleteIfExists(archive);
            var transaction = new UpdateTransaction(install, stage, before, after);
            transaction.checkDestinations();
            keep = true;
            return new Pending(transaction, offer.version());
        } finally {
            if (!keep) UpdateFiles.discard(job);
        }
    }

    private static boolean realDirectory(Path path) throws IOException {
        return Files.isDirectory(path, NOFOLLOW_LINKS) && path.toRealPath().equals(path);
    }

    private static boolean realJob(Path job) throws IOException {
        return job.getFileName().toString().matches("job-[0-9]+") && realDirectory(job);
    }

    /** Release smoke gate. Read the actual native archive without starting it or contacting GitHub. */
    public static void checkPackage(Path archive) throws IOException {
        var kind = java.util.Arrays.stream(DesktopPackage.values())
                .filter(item -> item != DesktopPackage.JAR && archive.endsWith(item.asset)).findFirst().orElseThrow();
        Path temp = Files.createTempDirectory(archive.toRealPath().getParent(), "update-smoke-");
        try {
            PackageArchive.unpack(kind, archive, temp.resolve(BUILD));
        } finally {
            UpdateFiles.discard(temp);
        }
    }

    /** Separate JVM / native process. The only possible destination is the installation above this stage. */
    public static void main(String[] args) throws IOException {
        var staged = DesktopPackage.running();
        var version = ReleaseVersion.installed(AppVersion.engineBuild());
        if (args.length != 0 || version == null || staged == null || !staged.root().endsWith(BUILD)
                || !realJob(staged.root().getParent())) throw new IOException("Not a staged release");
        Path job = staged.root().getParent();
        Path cache = job.getParent();
        if (!cache.endsWith(HOME) || !lastInstallFailed(cache)) throw new IOException("Not an active update");
        var install = new Installation(staged.kind(), cache.getParent());
        try (var pipe = new DataInputStream(System.in)) {
            long pid = pipe.readLong();
            if (!version.toString().equals(pipe.readUTF())) throw new IOException("Wrong staged version");
            String from = pipe.readUTF();
            String to = pipe.readUTF();
            var parent = ProcessHandle.of(pid);
            if (parent.isPresent()) parent.get().onExit().get(90, TimeUnit.SECONDS);
            try (var channel = lockFile(cache); var lock = channel.tryLock()) {
                if (lock == null) throw new IOException("Another game is open");
                var before = UpdateFiles.verified(install.root(), install.kind());
                var after = UpdateFiles.verified(staged.root(), staged.kind());
                if (!fingerprint(staged.kind(), before).equals(from) || !fingerprint(staged.kind(), after).equals(to))
                    throw new IOException("Update no longer matches this installation");
                new UpdateTransaction(install, staged.root(), before, after).install(cache, UpdateTransaction::replace);
                Files.delete(cache.resolve(FAILED));
            }
        } catch (ExecutionException | TimeoutException wait) {
            throw new IOException("Game still running", wait);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Update interrupted", interrupted);
        } finally {
            // Windows keeps the running helper open. The next launch can reclaim it.
            Files.createFile(job.resolve(DONE));
        }
    }

    /**
     * Only the first player can identify work abandoned by a previous process. Snapshot the names
     * before taking the shared lease, leaving the expensive verification and deletion to the worker.
     * An incomplete handoff may still have a helper waiting for its parent process to exit.
     */
    static Set<Path> abandonedJobs(Path cache, FileChannel channel) throws IOException {
        // Don't contend with another launch for an exclusive lock when there is no work to recover.
        try (var jobs = Files.newDirectoryStream(cache, "job-*")) {
            if (!jobs.iterator().hasNext()) return Set.of();
        }
        try (var lock = channel.tryLock()) {
            if (lock == null || lastInstallFailed(cache)) return Set.of();
            try (var jobs = Files.newDirectoryStream(cache, "job-*")) {
                var abandoned = new java.util.HashSet<Path>();
                for (var job : jobs) if (realJob(job)) abandoned.add(job);
                return Set.copyOf(abandoned);
            }
        }
    }

    static void tidy(Installation install, Set<Path> abandoned) throws IOException {
        Path cache = home(install);
        try (var jobs = Files.newDirectoryStream(cache, "job-*")) {
            for (Path job : jobs) {
                if (!realJob(job)) continue;
                boolean finished = Files.isRegularFile(job.resolve(DONE), NOFOLLOW_LINKS);
                if (!finished && !abandoned.contains(job)) continue;
                Path stage = job.resolve(BUILD);
                try {
                    var download = job.resolve("download");
                    if (!finished && Files.isRegularFile(download, NOFOLLOW_LINKS)) Files.delete(download);
                    if (!Files.notExists(stage, NOFOLLOW_LINKS)) {
                        if (!realDirectory(stage)) continue;
                        UpdateFiles.exactContents(stage, UpdateFiles.verified(stage, install.kind()));
                        UpdateFiles.discard(stage);
                    }
                    if (finished) Files.delete(job.resolve(DONE));
                    Files.delete(job);
                } catch (IOException failure) {
                    LOG.log(System.Logger.Level.WARNING, "Kept update files in " + job, failure);
                }
            }
        }
    }
}
