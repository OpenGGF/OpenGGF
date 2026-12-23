package com.openggf.mods.marketplace;

import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestIsolatedPackageManagerLocking {
    private static final Instant T0 = Instant.parse("2026-12-21T12:00:00Z");
    private static final SemanticVersion HOST_API = SemanticVersion.parse("0.7.0");

    private static KeyPair ephemeralEd25519() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static CatalogTrustPolicy trustPolicy(KeyPair kp) {
        return CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .build();
    }

    private static CatalogRelease release(String modId, String version, byte[] bytes) {
        return new CatalogRelease(
                modId,
                SemanticVersion.parse(version),
                VersionRange.parse(">=0.7.0 <0.8.0"),
                new ArtifactDescriptor(
                        modId + "-" + version + ".jar",
                        MarketplaceSyntax.sha256Hex(bytes),
                        bytes.length,
                        Optional.empty(),
                        IsolationMode.ISOLATED_CODE),
                List.of());
    }

    private static byte[] signEnvelope(ModCatalogDocument doc, KeyPair kp) throws Exception {
        byte[] payload = doc.toJson();
        CatalogSignature sig = CatalogVerifier.signPayload("key-1", kp.getPrivate(), payload);
        return SignedCatalogEnvelope.v1(payload, List.of(sig)).toJson();
    }

    private static void awaitThreadWaiting(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Thread.State state = thread.getState();
            if (state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING) {
                return;
            }
            if (state == Thread.State.TERMINATED) {
                return;
            }
            Thread.sleep(5);
        }
        throw new AssertionError("Timed out waiting for thread to block on lock; state=" + thread.getState());
    }

    private static void assertNoLockRetained(Path storeRoot) throws IOException {
        assertEquals(0, SafeStoreFs.activeInJvmLockCount(), "In-JVM lock registry must be empty when idle");
        Path lockFile = storeRoot.resolve(".store.lock");
        if (Files.exists(lockFile, LinkOption.NOFOLLOW_LINKS)
                && Files.isRegularFile(lockFile, LinkOption.NOFOLLOW_LINKS)) {
            try (FileChannel ch = FileChannel.open(
                    lockFile, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 FileLock lock = ch.tryLock()) {
                assertNotNull(lock, "Expected no OS FileLock retained on " + lockFile);
            }
        }
    }

    @Test
    void serializesConcurrentTwoManagerInstallsAndReadsWithoutLostUpdatesOrOverlapErrors(@TempDir Path tmp)
            throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = trustPolicy(kp);
        Path storeRoot = tmp.resolve("shared-store");

        byte[] modABytes = "mod-a-v1-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] modBBytes = "mod-b-v1-bytes".getBytes(StandardCharsets.UTF_8);
        CatalogRelease relA = release("mod-a", "1.0.0", modABytes);
        CatalogRelease relB = release("mod-b", "1.0.0", modBBytes);
        ModCatalogDocument doc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(10)),
                List.of(
                        new CatalogPackage("mod-a", "Mod A", "", List.of(relA)),
                        new CatalogPackage("mod-b", "Mod B", "", List.of(relB))),
                List.of());
        Map<String, byte[]> blobs = Map.of(
                relA.artifact().sha256(), modABytes,
                relB.artifact().sha256(), modBBytes);
        ArtifactStreamSource source = r -> new ByteArrayInputStream(blobs.get(r.artifact().sha256()));

        CountDownLatch m1InsidePublish = new CountDownLatch(1);
        CountDownLatch releaseM1 = new CountDownLatch(1);
        AtomicBoolean pauseNextPublish = new AtomicBoolean(true);

        IsolatedPackageManager manager1 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .ioHooks(new SafeStoreFs.StoreIoHooks() {
                    @Override
                    public void beforeAtomicStatePublish(Path targetPath, Path tempPath) throws IOException {
                        if (targetPath.getFileName().toString().equals("profile.json")
                                && pauseNextPublish.compareAndSet(true, false)) {
                            m1InsidePublish.countDown();
                            try {
                                if (!releaseM1.await(5, TimeUnit.SECONDS)) {
                                    throw new IOException("Timed out waiting for releaseM1");
                                }
                            } catch (InterruptedException ex) {
                                Thread.currentThread().interrupt();
                                throw new IOException("Interrupted in hook", ex);
                            }
                        }
                    }
                })
                .build();
        IsolatedPackageManager manager2 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();

        VerifiedCatalog catalog = manager1.verifyAndRecordCatalog(signEnvelope(doc, kp));

        AtomicReference<Throwable> t1Err = new AtomicReference<>();
        AtomicReference<Throwable> t2Err = new AtomicReference<>();
        AtomicReference<Throwable> t3Err = new AtomicReference<>();
        AtomicReference<List<InstalledPackageStatus>> concurrentRead = new AtomicReference<>();
        AtomicBoolean m2Completed = new AtomicBoolean(false);

        Thread t1 = new Thread(() -> {
            try {
                manager1.install(catalog, "mod-a", SemanticVersion.parse("1.0.0"), source);
            } catch (Throwable ex) {
                t1Err.set(ex);
            }
        }, "mgr1-install");
        Thread t2 = new Thread(() -> {
            try {
                manager2.install(catalog, "mod-b", SemanticVersion.parse("1.0.0"), source);
                m2Completed.set(true);
            } catch (Throwable ex) {
                t2Err.set(ex);
            }
        }, "mgr2-install");
        Thread t3 = new Thread(() -> {
            try {
                concurrentRead.set(manager2.listInstalledPackages());
            } catch (Throwable ex) {
                t3Err.set(ex);
            }
        }, "mgr2-read");

        t1.start();
        assertTrue(m1InsidePublish.await(5, TimeUnit.SECONDS), "manager1 should enter publish under lock");

        // Start second manager's write and read while manager1 holds the store lock.
        t2.start();
        awaitThreadWaiting(t2);
        assertFalse(m2Completed.get(), "manager2 install must wait while manager1 holds lock");

        t3.start();
        awaitThreadWaiting(t3);

        releaseM1.countDown();
        t1.join(5000);
        t2.join(5000);
        t3.join(5000);

        if (t1Err.get() != null) {
            throw new AssertionError("manager1 install failed", t1Err.get());
        }
        if (t2Err.get() != null) {
            throw new AssertionError("manager2 install failed", t2Err.get());
        }
        if (t3Err.get() != null) {
            throw new AssertionError("manager2 read failed", t3Err.get());
        }

        // Both installs must be committed cleanly in order (generation 2, both mods present).
        assertEquals(2L, manager1.currentProfileGeneration());
        assertEquals(2L, manager2.currentProfileGeneration());
        Set<String> installedIds = manager2.listInstalledPackages().stream()
                .map(InstalledPackageStatus::modId)
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(Set.of("mod-a", "mod-b"), installedIds);
        assertFalse(concurrentRead.get().isEmpty());
        assertTrue(concurrentRead.get().stream().allMatch(pkg -> pkg.healthStatus() == PackageHealthStatus.VERIFIED));
        assertNoLockRetained(storeRoot);
    }

    @Test
    void serializesConcurrentCatalogWatermarksRevocationsAndBlobGcAcrossManagers(@TempDir Path tmp)
            throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = trustPolicy(kp);
        Path storeRoot = tmp.resolve("wm-rev-store");

        byte[] modBytes = "good-mod-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] bad1 = "revoked-blob-1".getBytes(StandardCharsets.UTF_8);
        byte[] bad2 = "revoked-blob-2".getBytes(StandardCharsets.UTF_8);
        String revSha1 = MarketplaceSyntax.sha256Hex(bad1);
        String revSha2 = MarketplaceSyntax.sha256Hex(bad2);
        CatalogRelease modRel = release("steady-mod", "1.0.0", modBytes);

        ModCatalogDocument doc1 = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(30), T0.plus(Duration.ofDays(10)),
                List.of(new CatalogPackage("steady-mod", "Steady", "", List.of(modRel))),
                List.of());
        ModCatalogDocument doc2 = new ModCatalogDocument(
                1, "cat", 2, T0.minusSeconds(20), T0.plus(Duration.ofDays(10)),
                List.of(new CatalogPackage("steady-mod", "Steady", "", List.of(modRel))),
                List.of(new RevokedDigest(revSha1, "Revocation 1", T0)));
        ModCatalogDocument doc3 = new ModCatalogDocument(
                1, "cat", 3, T0.minusSeconds(10), T0.plus(Duration.ofDays(10)),
                List.of(new CatalogPackage("steady-mod", "Steady", "", List.of(modRel))),
                List.of(new RevokedDigest(revSha2, "Revocation 2", T0)));

        byte[] env1 = signEnvelope(doc1, kp);
        byte[] env2 = signEnvelope(doc2, kp);
        byte[] env3 = signEnvelope(doc3, kp);

        CountDownLatch m1WritingRevocations = new CountDownLatch(1);
        CountDownLatch releaseM1 = new CountDownLatch(1);
        AtomicBoolean pauseRevWrite = new AtomicBoolean(true);
        CountDownLatch m1BeforeProfilePublish = new CountDownLatch(1);
        CountDownLatch releaseM1Install = new CountDownLatch(1);
        AtomicBoolean pauseProfileWrite = new AtomicBoolean(false);

        IsolatedPackageManager manager1 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .ioHooks(new SafeStoreFs.StoreIoHooks() {
                    @Override
                    public void beforeAtomicStatePublish(Path targetPath, Path tempPath) throws IOException {
                        String name = targetPath.getFileName().toString();
                        if (name.equals("revocations.json") && pauseRevWrite.compareAndSet(true, false)) {
                            m1WritingRevocations.countDown();
                            awaitLatch(releaseM1, "releaseM1");
                        } else if (name.equals("profile.json") && pauseProfileWrite.compareAndSet(true, false)) {
                            m1BeforeProfilePublish.countDown();
                            awaitLatch(releaseM1Install, "releaseM1Install");
                        }
                    }
                })
                .build();
        IsolatedPackageManager manager2 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();

        // Keep the verified v1 object in an open window while another player advances the floor.
        VerifiedCatalog old = manager1.verifyAndRecordCatalog(env1);

        AtomicReference<Throwable> t1Err = new AtomicReference<>();
        AtomicReference<Throwable> t2Err = new AtomicReference<>();
        AtomicReference<PackageIntegrityException> staleErr = new AtomicReference<>();

        Thread t1 = new Thread(() -> {
            try {
                manager1.verifyAndRecordCatalog(env2);
            } catch (Throwable ex) {
                t1Err.set(ex);
            }
        });
        Thread t2 = new Thread(() -> {
            try {
                manager2.verifyAndRecordCatalog(env3);
            } catch (Throwable ex) {
                t2Err.set(ex);
            }
        });
        Thread t3 = new Thread(() -> {
            try {
                manager2.verifyAndRecordCatalog(env1);
            } catch (PackageIntegrityException ex) {
                staleErr.set(ex);
            } catch (Throwable ex) {
                t2Err.set(ex);
            }
        });

        t1.start();
        assertTrue(m1WritingRevocations.await(5, TimeUnit.SECONDS));

        t2.start();
        awaitThreadWaiting(t2);
        t3.start();
        awaitThreadWaiting(t3);

        releaseM1.countDown();
        t1.join(5000);
        t2.join(5000);
        t3.join(5000);

        if (t1Err.get() != null) {
            throw new AssertionError("manager1 catalog update failed", t1Err.get());
        }
        if (t2Err.get() != null) {
            throw new AssertionError("manager2 catalog update failed", t2Err.get());
        }

        // Watermark advanced cleanly to v3, BOTH revocations preserved, and stale v1 rejected as rollback.
        assertEquals(3L, manager2.catalogWatermark("cat").orElseThrow().catalogVersion());
        assertEquals(Set.of(revSha1, revSha2), manager2.revokedDigests());
        assertNotNull(staleErr.get(), "Older catalog v1 must be rejected after v2/v3 watermark advance");
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK, staleErr.get().errorCode());

        ArtifactStreamSource unused = release -> { throw new AssertionError("Stale metadata reached download"); };
        var rollback = PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK;
        assertEquals(rollback, assertThrows(PackageIntegrityException.class,
                () -> manager1.install(old, modRel.modId(), modRel.version(), unused)).errorCode());
        assertEquals(rollback, assertThrows(PackageIntegrityException.class,
                () -> manager1.update(old, modRel.modId(), modRel.version(), unused)).errorCode());
        assertEquals(rollback, assertThrows(PackageIntegrityException.class,
                () -> manager1.stageTrial(old, modRel.modId(), modRel.version(), unused)).errorCode());

        // Now verify GC waits for an in-flight install on manager1 so newly published blobs are not deleted!
        VerifiedCatalog cat3 = manager2.verifyCatalogReadOnly(env3);
        pauseProfileWrite.set(true);
        AtomicReference<Throwable> installErr = new AtomicReference<>();
        AtomicInteger gcDeleted = new AtomicInteger(-1);
        AtomicReference<Throwable> gcErr = new AtomicReference<>();

        Thread installThread = new Thread(() -> {
            try {
                manager1.install(cat3, "steady-mod", SemanticVersion.parse("1.0.0"),
                        r -> new ByteArrayInputStream(modBytes));
            } catch (Throwable ex) {
                installErr.set(ex);
            }
        });
        Thread gcThread = new Thread(() -> {
            try {
                gcDeleted.set(manager2.garbageCollectUnreferencedBlobs());
            } catch (Throwable ex) {
                gcErr.set(ex);
            }
        });

        installThread.start();
        assertTrue(m1BeforeProfilePublish.await(5, TimeUnit.SECONDS));
        gcThread.start();
        awaitThreadWaiting(gcThread);

        releaseM1Install.countDown();
        installThread.join(5000);
        gcThread.join(5000);

        if (installErr.get() != null) {
            throw new AssertionError("install failed", installErr.get());
        }
        if (gcErr.get() != null) {
            throw new AssertionError("gc failed", gcErr.get());
        }
        assertEquals(0, gcDeleted.get(), "GC must wait for install commit and keep referenced blob");
        assertEquals("steady-mod", manager2.readVerifiedPackage("steady-mod").modId());
        assertNoLockRetained(storeRoot);
    }

    @Test
    void enforcesStrictOneUseTrialConsumptionAcrossConcurrentManagers(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = trustPolicy(kp);
        Path storeRoot = tmp.resolve("trial-store");

        byte[] trialBytes = "concurrent-trial-mod-bytes".getBytes(StandardCharsets.UTF_8);
        CatalogRelease trialRel = release("trial-mod", "1.0.0", trialBytes);
        ModCatalogDocument doc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(new CatalogPackage("trial-mod", "Trial Mod", "", List.of(trialRel))),
                List.of());

        IsolatedPackageManager manager1 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();
        IsolatedPackageManager manager2 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();
        VerifiedCatalog catalog = manager1.verifyAndRecordCatalog(signEnvelope(doc, kp));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                StagedTrial staged = manager1.stageTrial(
                        catalog, "trial-mod", SemanticVersion.parse("1.0.0"),
                        Duration.ofMinutes(10), r -> new ByteArrayInputStream(trialBytes));
                CyclicBarrier barrier = new CyclicBarrier(2);
                List<Callable<Optional<PackageIntegrityException.ErrorCode>>> tasks = List.of(
                        () -> {
                            barrier.await(5, TimeUnit.SECONDS);
                            try {
                                VerifiedTrialSnapshot snap = manager1.consumeTrial(staged.trialId());
                                assertEquals("trial-mod", snap.packageSnapshot().modId());
                                return Optional.empty();
                            } catch (PackageIntegrityException ex) {
                                return Optional.of(ex.errorCode());
                            }
                        },
                        () -> {
                            barrier.await(5, TimeUnit.SECONDS);
                            try {
                                VerifiedTrialSnapshot snap = manager2.consumeTrial(staged.trialId());
                                assertEquals("trial-mod", snap.packageSnapshot().modId());
                                return Optional.empty();
                            } catch (PackageIntegrityException ex) {
                                return Optional.of(ex.errorCode());
                            }
                        });
                List<Future<Optional<PackageIntegrityException.ErrorCode>>> futures = pool.invokeAll(tasks);
                List<Optional<PackageIntegrityException.ErrorCode>> outcomes = new ArrayList<>();
                for (Future<Optional<PackageIntegrityException.ErrorCode>> f : futures) {
                    outcomes.add(f.get(5, TimeUnit.SECONDS));
                }
                long successes = outcomes.stream().filter(Optional::isEmpty).count();
                long alreadyConsumed = outcomes.stream()
                        .filter(o -> o.isPresent()
                                && o.get() == PackageIntegrityException.ErrorCode.TRIAL_ALREADY_CONSUMED)
                        .count();
                assertEquals(1, successes, "Exactly one manager may consume trial in round " + round);
                assertEquals(1, alreadyConsumed, "Second manager must see TRIAL_ALREADY_CONSUMED in round " + round);
                assertTrue(manager2.discardTrial(staged.trialId()));
            }
        } finally {
            pool.shutdownNow();
        }
        assertNoLockRetained(storeRoot);
    }

    @Test
    void supportsNestedReentrantCallsAcrossSameAndSiblingManagersOnSameThread(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = trustPolicy(kp);
        Path storeRoot = tmp.resolve("reentrant-store");

        byte[] v1Bytes = "nested-mod-v1".getBytes(StandardCharsets.UTF_8);
        byte[] v2Bytes = "nested-mod-v2-updated".getBytes(StandardCharsets.UTF_8);
        CatalogRelease r1 = release("nested-mod", "1.0.0", v1Bytes);
        CatalogRelease r2 = release("nested-mod", "2.0.0", v2Bytes);
        ModCatalogDocument doc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(new CatalogPackage("nested-mod", "Nested", "", List.of(r1, r2))),
                List.of());

        IsolatedPackageManager manager1 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();
        IsolatedPackageManager manager2 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();

        // verifyAndRecordCatalog(byte[]) nests into verifyAndRecordCatalog(byte[], List).
        VerifiedCatalog catalog = manager1.verifyAndRecordCatalog(signEnvelope(doc, kp));

        // Nested read calls on both manager1 and sibling manager2 from inside ArtifactStreamSource callback.
        AtomicBoolean nestedChecksRan = new AtomicBoolean(false);
        ArtifactStreamSource reentrantSource = rel -> {
            try {
                assertEquals(0L, manager1.currentProfileGeneration());
                assertEquals(1L, manager2.catalogWatermark("cat").orElseThrow().catalogVersion());
                assertTrue(manager1.revokedDigests().isEmpty());
                assertTrue(manager2.listInstalledPackages().isEmpty());
                assertTrue(manager2.listInstalledPackages().isEmpty());
                nestedChecksRan.set(true);
            } catch (PackageIntegrityException ex) {
                throw new IOException("Nested call failed", ex);
            }
            return new ByteArrayInputStream(rel.version().equals(SemanticVersion.parse("1.0.0")) ? v1Bytes : v2Bytes);
        };

        manager1.install(catalog, "nested-mod", SemanticVersion.parse("1.0.0"), reentrantSource);
        assertTrue(nestedChecksRan.get());
        manager2.update(catalog, "nested-mod", SemanticVersion.parse("2.0.0"),
                r -> new ByteArrayInputStream(v2Bytes));

        // rollbackToPreviousGeneration nests into rollbackToGeneration(long).
        ProfileSnapshot rolled = manager1.rollbackToPreviousGeneration();
        assertEquals(SemanticVersion.parse("1.0.0"), rolled.packages().get(0).version());

        // stageTrial(4 args) nests into stageTrial(5 args).
        StagedTrial staged = manager1.stageTrial(catalog, "nested-mod", SemanticVersion.parse("1.0.0"),
                r -> new ByteArrayInputStream(v1Bytes));
        assertEquals("nested-mod", manager2.consumeTrial(staged.trialId()).packageSnapshot().modId());

        assertNoLockRetained(storeRoot);
    }

    @Test
    void failsSafelyOnSameJvmExternalOverlappedLockIoErrorsAndSymlinkLockFiles(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = trustPolicy(kp);
        Path storeRoot = tmp.resolve("fail-safe-store");

        byte[] modBytes = "safe-mod-bytes".getBytes(StandardCharsets.UTF_8);
        CatalogRelease rel = release("safe-mod", "1.0.0", modBytes);
        ModCatalogDocument doc1 = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(20), T0.plus(Duration.ofDays(5)),
                List.of(new CatalogPackage("safe-mod", "Safe", "", List.of(rel))),
                List.of());
        ModCatalogDocument doc2 = new ModCatalogDocument(
                1, "cat", 2, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(new CatalogPackage("safe-mod", "Safe", "", List.of(rel))),
                List.of());
        byte[] env2 = signEnvelope(doc2, kp);

        IsolatedPackageManager manager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();
        VerifiedCatalog cat1 = manager.verifyAndRecordCatalog(signEnvelope(doc1, kp));
        manager.install(cat1, "safe-mod", SemanticVersion.parse("1.0.0"),
                r -> new ByteArrayInputStream(modBytes));
        StagedTrial trial = manager.stageTrial(cat1, "safe-mod", SemanticVersion.parse("1.0.0"),
                r -> new ByteArrayInputStream(modBytes));
        assertNoLockRetained(storeRoot);

        Path lockPath = storeRoot.resolve(".store.lock");
        assertTrue(Files.isRegularFile(lockPath, LinkOption.NOFOLLOW_LINKS));

        // 1. Same-JVM external FileLock held directly on .store.lock -> OverlappingFileLockException handled safely!
        try (FileChannel externalChannel = FileChannel.open(
                lockPath, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
             FileLock externalLock = externalChannel.lock()) {
            assertNotNull(externalLock);

            PackageIntegrityException readEx = assertThrows(PackageIntegrityException.class, () ->
                    manager.readVerifiedPackage("safe-mod"));
            assertEquals(PackageIntegrityException.ErrorCode.STORAGE_ERROR, readEx.errorCode());
            assertInstanceOf(OverlappingFileLockException.class, readEx.getCause());

            PackageIntegrityException wmEx = assertThrows(PackageIntegrityException.class, () ->
                    manager.verifyAndRecordCatalog(env2));
            assertEquals(PackageIntegrityException.ErrorCode.STORAGE_ERROR, wmEx.errorCode());
            assertInstanceOf(OverlappingFileLockException.class, wmEx.getCause());

            PackageIntegrityException trialEx = assertThrows(PackageIntegrityException.class, () ->
                    manager.consumeTrial(trial.trialId()));
            assertEquals(PackageIntegrityException.ErrorCode.STORAGE_ERROR, trialEx.errorCode());
            assertInstanceOf(OverlappingFileLockException.class, trialEx.getCause());
        }
        assertEquals(0, SafeStoreFs.activeInJvmLockCount());
        // Store must still be completely intact and usable once external lock is released.
        assertEquals(1L, manager.catalogWatermark("cat").orElseThrow().catalogVersion());
        assertEquals("safe-mod", manager.readVerifiedPackage("safe-mod").modId());
        assertNoLockRetained(storeRoot);

        // 2. Lock I/O error fails safely with STORAGE_ERROR and retains no lock.
        IsolatedPackageManager failingLockManager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .ioHooks(new SafeStoreFs.StoreIoHooks() {
                    @Override
                    public void beforeLockAcquire(Path path) throws IOException {
                        throw new IOException("Simulated lock open failure");
                    }
                })
                .build();
        PackageIntegrityException ioEx = assertThrows(PackageIntegrityException.class, () ->
                failingLockManager.verifyAndRecordCatalog(env2));
        assertEquals(PackageIntegrityException.ErrorCode.STORAGE_ERROR, ioEx.errorCode());
        assertNoLockRetained(storeRoot);

        // 3. Symlinked .store.lock pointing to an external file is rejected with UNSAFE_PATH.
        Path externalDecoy = tmp.resolve("decoy-lock");
        Files.writeString(externalDecoy, "untouched");
        Files.delete(lockPath);
        Files.createSymbolicLink(lockPath, externalDecoy);

        PackageIntegrityException symReadEx = assertThrows(PackageIntegrityException.class, () ->
                manager.readVerifiedPackage("safe-mod"));
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, symReadEx.errorCode());

        PackageIntegrityException symWriteEx = assertThrows(PackageIntegrityException.class, () ->
                manager.verifyAndRecordCatalog(env2));
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, symWriteEx.errorCode());

        PackageIntegrityException symTrialEx = assertThrows(PackageIntegrityException.class, () ->
                manager.consumeTrial(trial.trialId()));
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, symTrialEx.errorCode());
        assertEquals("untouched", Files.readString(externalDecoy));
        assertEquals(0, SafeStoreFs.activeInJvmLockCount());

        // 4. Dangling symlink at .store.lock is rejected without creating target.
        Path nonexistentTarget = tmp.resolve("must-not-be-created");
        Files.delete(lockPath);
        Files.createSymbolicLink(lockPath, nonexistentTarget);
        PackageIntegrityException danglingEx = assertThrows(PackageIntegrityException.class, () ->
                manager.listInstalledPackages());
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, danglingEx.errorCode());
        assertFalse(Files.exists(nonexistentTarget, LinkOption.NOFOLLOW_LINKS));
        assertEquals(0, SafeStoreFs.activeInJvmLockCount());

        // 5. Directory at .store.lock is rejected with UNSAFE_PATH.
        Files.delete(lockPath);
        Files.createDirectory(lockPath);
        PackageIntegrityException dirLockEx = assertThrows(PackageIntegrityException.class, () ->
                manager.currentProfileGeneration());
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, dirLockEx.errorCode());
        assertEquals(0, SafeStoreFs.activeInJvmLockCount());

        // Restoring normal lock state allows trial consumption to succeed cleanly.
        Files.delete(lockPath);
        assertEquals("safe-mod", manager.consumeTrial(trial.trialId()).packageSnapshot().modId());
        assertNoLockRetained(storeRoot);
    }

    @Test
    void blocksUntilCrossProcessFileLockReleasesAndThenCompletes(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = trustPolicy(kp);
        Path storeRoot = tmp.resolve("cross-proc-store");

        byte[] modBytes = "cross-proc-mod-bytes".getBytes(StandardCharsets.UTF_8);
        CatalogRelease rel = release("cross-proc-mod", "1.0.0", modBytes);
        ModCatalogDocument doc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(new CatalogPackage("cross-proc-mod", "Cross Proc", "", List.of(rel))),
                List.of());

        CountDownLatch enteredLockAcquire = new CountDownLatch(1);
        CountDownLatch installCompleted = new CountDownLatch(1);
        AtomicBoolean notifyNextLockAcquire = new AtomicBoolean(false);

        IsolatedPackageManager manager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .ioHooks(new SafeStoreFs.StoreIoHooks() {
                    @Override
                    public void beforeLockAcquire(Path lockPath) {
                        if (notifyNextLockAcquire.compareAndSet(true, false)) {
                            enteredLockAcquire.countDown();
                        }
                    }
                })
                .build();
        VerifiedCatalog catalog = manager.verifyAndRecordCatalog(signEnvelope(doc, kp));
        Path lockFile = storeRoot.resolve(".store.lock");

        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String codeSourcePath = Path.of(
                CrossProcessLockHolder.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        String inheritedCp = System.getProperty("java.class.path", "");
        String classpath = inheritedCp.isEmpty()
                ? codeSourcePath
                : codeSourcePath + java.io.File.pathSeparator + inheritedCp;
        Process child = new ProcessBuilder(
                javaBin, "-cp", classpath, CrossProcessLockHolder.class.getName(), lockFile.toString())
                .start();

        try {
            BufferedReader childOut = new BufferedReader(
                    new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8));
            String readyLine = childOut.readLine();
            assertEquals("LOCKED", readyLine, () -> {
                try {
                    String err = new String(child.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
                    return "Child process failed to acquire OS FileLock; stderr=" + err;
                } catch (IOException ex) {
                    return "Child process failed to acquire OS FileLock: " + ex.getMessage();
                }
            });

            notifyNextLockAcquire.set(true);
            AtomicReference<Throwable> installErr = new AtomicReference<>();
            Thread installer = new Thread(() -> {
                try {
                    manager.install(catalog, "cross-proc-mod", SemanticVersion.parse("1.0.0"),
                            r -> new ByteArrayInputStream(modBytes));
                    installCompleted.countDown();
                } catch (Throwable ex) {
                    installErr.set(ex);
                }
            }, "cross-proc-installer");
            installer.start();

            assertTrue(enteredLockAcquire.await(5, TimeUnit.SECONDS),
                    "Manager should reach OS FileChannel.lock()");
            assertFalse(installCompleted.await(150, TimeUnit.MILLISECONDS),
                    "Manager must remain blocked while another OS process holds .store.lock");

            // Tell child process to release the OS lock and exit.
            child.getOutputStream().write("RELEASE\n".getBytes(StandardCharsets.UTF_8));
            child.getOutputStream().flush();
            child.getOutputStream().close();
            assertTrue(child.waitFor(5, TimeUnit.SECONDS), "Child lock holder should exit promptly");
            assertEquals(0, child.exitValue(), "Child lock holder should exit cleanly");

            assertTrue(installCompleted.await(5, TimeUnit.SECONDS),
                    "Manager should complete install once cross-process lock is released");
            installer.join(5000);
            if (installErr.get() != null) {
                throw new AssertionError("Cross-process install failed", installErr.get());
            }
        } finally {
            child.destroyForcibly();
        }

        assertEquals("cross-proc-mod", manager.readVerifiedPackage("cross-proc-mod").modId());
        assertNoLockRetained(storeRoot);
    }

    private static void awaitLatch(CountDownLatch latch, String name) throws IOException {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IOException("Timed out waiting for " + name);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted waiting for " + name, ex);
        }
    }

    /** Standalone helper main used by {@link #blocksUntilCrossProcessFileLockReleasesAndThenCompletes}. */
    public static final class CrossProcessLockHolder {
        public static void main(String[] args) throws Exception {
            Path lockFile = Path.of(args[0]);
            try (FileChannel channel = FileChannel.open(
                    lockFile,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.READ,
                    StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS);
                 FileLock lock = channel.lock()) {
                if (!lock.isValid()) {
                    throw new IOException("Lock was not valid");
                }
                System.out.println("LOCKED");
                System.out.flush();
                BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                in.readLine();
            }
        }
    }
}
