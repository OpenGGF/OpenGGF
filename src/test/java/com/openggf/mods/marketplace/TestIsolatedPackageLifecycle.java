package com.openggf.mods.marketplace;

import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestIsolatedPackageLifecycle {
    private static final Instant T0 = Instant.parse("2026-12-21T12:00:00Z");
    private static final SemanticVersion HOST_API = SemanticVersion.parse("0.7.0");

    private static KeyPair ephemeralEd25519() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static CatalogRelease release(
            String modId, String version, String apiRange, byte[] bytes, List<PinnedDependency> deps) {
        return new CatalogRelease(
                modId,
                SemanticVersion.parse(version),
                VersionRange.parse(apiRange),
                new ArtifactDescriptor(
                        modId + "-" + version + ".jar",
                        MarketplaceSyntax.sha256Hex(bytes),
                        bytes.length,
                        Optional.of("blobs/" + modId + "-" + version + ".jar"),
                        IsolationMode.ISOLATED_CODE),
                deps);
    }

    private static PinnedDependency pin(CatalogRelease rel) {
        return new PinnedDependency(rel.modId(), rel.version(), rel.artifact().sha256(), rel.artifact().sizeBytes());
    }

    private static byte[] signEnvelope(ModCatalogDocument doc, KeyPair kp) throws Exception {
        byte[] payload = doc.toJson();
        CatalogSignature sig = CatalogVerifier.signPayload("key-1", kp.getPrivate(), payload);
        return SignedCatalogEnvelope.v1(payload, List.of(sig)).toJson();
    }

    @Test
    void installsUpdatesRollsBackUninstallsAndGarbageCollectsAtomically(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .build();
        Path storeRoot = tmp.resolve("isolated-packages");
        Path legacyMods = tmp.resolve("mods");
        Files.createDirectories(legacyMods);

        IsolatedPackageManager manager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .legacyModsRoot(legacyMods)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .maxRollbackHistory(4)
                .build();

        // Synthetic non-ZIP opaque bytes: proves host never attempts to parse JARs.
        byte[] depV1Bytes = "NOT-A-ZIP-dep-v1-payload".getBytes(StandardCharsets.UTF_8);
        byte[] depV2Bytes = "NOT-A-ZIP-dep-v2-payload-expanded".getBytes(StandardCharsets.UTF_8);
        byte[] appV1Bytes = "NOT-A-ZIP-app-v1-payload".getBytes(StandardCharsets.UTF_8);
        byte[] appV2Bytes = "NOT-A-ZIP-app-v2-payload-updated".getBytes(StandardCharsets.UTF_8);

        CatalogRelease dep1 = release("core-lib", "1.0.0", ">=0.7.0 <0.8.0", depV1Bytes, List.of());
        CatalogRelease dep2 = release("core-lib", "2.0.0", ">=0.7.0 <0.8.0", depV2Bytes, List.of());
        CatalogRelease app1 = release("cool-mod", "1.0.0", ">=0.7.0 <0.8.0", appV1Bytes, List.of(pin(dep1)));
        CatalogRelease app2 = release("cool-mod", "2.0.0", ">=0.7.0 <0.8.0", appV2Bytes, List.of(pin(dep2)));

        ModCatalogDocument doc = new ModCatalogDocument(
                1, "main-catalog", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(30)),
                List.of(
                        new CatalogPackage("core-lib", "Core Lib", "Shared library", List.of(dep1, dep2)),
                        new CatalogPackage("cool-mod", "Cool Mod", "Feature mod", List.of(app1, app2))),
                List.of());

        Map<String, byte[]> blobs = new HashMap<>();
        blobs.put(dep1.artifact().sha256(), depV1Bytes);
        blobs.put(dep2.artifact().sha256(), depV2Bytes);
        blobs.put(app1.artifact().sha256(), appV1Bytes);
        blobs.put(app2.artifact().sha256(), appV2Bytes);
        ArtifactStreamSource source = rel -> new ByteArrayInputStream(blobs.get(rel.artifact().sha256()));

        VerifiedCatalog catalog = manager.verifyAndRecordCatalog(signEnvelope(doc, kp));
        assertEquals(1L, manager.catalogWatermark("main-catalog").orElseThrow().catalogVersion());

        // Install cool-mod@1.0.0 enabled=true -> pulls core-lib@1.0.0 implicitly in topological order.
        VerifiedPackageSnapshot snap1 = manager.install(catalog, "cool-mod", SemanticVersion.parse("1.0.0"), true, source);
        assertEquals(2, snap1.orderedArtifacts().size());
        assertEquals("core-lib", snap1.orderedArtifacts().get(0).modId());
        assertEquals("cool-mod", snap1.orderedArtifacts().get(1).modId());
        assertTrue(snap1.primaryArtifact().verifiedPath().startsWith(storeRoot));
        assertFalse(snap1.primaryArtifact().verifiedPath().startsWith(legacyMods));
        assertEquals(0, Files.list(legacyMods).count());

        // VerifiedArtifactReader reverifies and reads exact bytes.
        assertArrayEquals(appV1Bytes, VerifiedArtifactReader.readVerifiedBytes(
                snap1.primaryArtifact(), 1024, storeRoot, Set.of()));
        ByteArrayOutputStream copied = new ByteArrayOutputStream();
        long copiedLen = VerifiedArtifactReader.copyVerifiedTo(
                snap1.primaryArtifact(), copied, storeRoot, Set.of());
        assertEquals(appV1Bytes.length, copiedLen);
        assertArrayEquals(appV1Bytes, copied.toByteArray());

        // Activation plan includes cool-mod and its topological dependency core-lib.
        ActivationPlan plan1 = manager.resolveActivationPlan();
        assertTrue(plan1.isHealthy());
        assertEquals(1, plan1.activePackages().size());
        assertEquals(List.of("core-lib", "cool-mod"),
                plan1.orderedArtifacts().stream().map(VerifiedArtifact::modId).toList());

        // Cannot uninstall core-lib while cool-mod depends on it.
        PackageIntegrityException depBlock = assertThrows(PackageIntegrityException.class, () ->
                manager.uninstall("core-lib", true));
        assertEquals(PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH, depBlock.errorCode());

        // Cannot re-install already installed package.
        PackageIntegrityException dupInstall = assertThrows(PackageIntegrityException.class, () ->
                manager.install(catalog, "cool-mod", SemanticVersion.parse("1.0.0"), true, source));
        assertEquals(PackageIntegrityException.ErrorCode.ALREADY_INSTALLED, dupInstall.errorCode());

        // Update cool-mod 1.0.0 -> 2.0.0 swaps implicit dependency core-lib 1.0.0 -> 2.0.0.
        VerifiedPackageSnapshot snap2 = manager.update(catalog, "cool-mod", SemanticVersion.parse("2.0.0"), source);
        assertEquals(SemanticVersion.parse("2.0.0"), snap2.version());
        assertEquals(SemanticVersion.parse("2.0.0"), snap2.dependencyArtifacts().get(0).version());

        // Downgrade via update is rejected.
        PackageIntegrityException downgradeEx = assertThrows(PackageIntegrityException.class, () ->
                manager.update(catalog, "cool-mod", SemanticVersion.parse("1.0.0"), source));
        assertEquals(PackageIntegrityException.ErrorCode.INVALID_UPDATE, downgradeEx.errorCode());

        // Rollback to previous generation restores cool-mod@1.0.0 + core-lib@1.0.0 atomically!
        ProfileSnapshot rolledBack = manager.rollbackToPreviousGeneration();
        assertEquals(2, rolledBack.packages().size());
        VerifiedPackageSnapshot restored = manager.readVerifiedPackage("cool-mod");
        assertEquals(SemanticVersion.parse("1.0.0"), restored.version());
        assertEquals(SemanticVersion.parse("1.0.0"), restored.dependencyArtifacts().get(0).version());

        // Uninstall cool-mod with pruneUnusedDependencies removes both cool-mod and implicit core-lib.
        ProfileSnapshot afterUninstall = manager.uninstall("cool-mod", true);
        assertTrue(afterUninstall.packages().isEmpty());
        assertTrue(manager.resolveActivationPlan().activePackages().isEmpty());

        // GC preserves blobs still referenced by rollback history.
        assertEquals(0, manager.garbageCollectUnreferencedBlobs());
    }

    @Test
    void enforcesBoundedStreamsAndAtomicRecoveryOnBadOrInterruptedUpdates(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .maxArtifactBytes(1024)
                .build();
        Path storeRoot = tmp.resolve("store");
        AtomicBoolean failNextStatePublish = new AtomicBoolean(false);

        IsolatedPackageManager manager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .ioHooks(new SafeStoreFs.StoreIoHooks() {
                    @Override
                    public void beforeAtomicStatePublish(Path targetPath, Path tempPath) throws IOException {
                        if (targetPath.getFileName().toString().equals("profile.json")
                                && failNextStatePublish.compareAndSet(true, false)) {
                            throw new IOException("Simulated power loss before atomic profile move");
                        }
                    }
                })
                .build();

        byte[] v1Bytes = "mod-v1-exact-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] v2Bytes = "mod-v2-exact-bytes-new".getBytes(StandardCharsets.UTF_8);
        CatalogRelease r1 = release("my-mod", "1.0.0", ">=0.7.0 <0.8.0", v1Bytes, List.of());
        CatalogRelease r2 = release("my-mod", "2.0.0", ">=0.7.0 <0.8.0", v2Bytes, List.of());
        ModCatalogDocument doc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(10)),
                List.of(new CatalogPackage("my-mod", "My Mod", "", List.of(r1, r2))),
                List.of());
        VerifiedCatalog catalog = manager.verifyAndRecordCatalog(signEnvelope(doc, kp));

        // 1. Oversized infinite stream is aborted immediately (never consumes unbounded bytes).
        AtomicLong bytesReadFromInfiniteStream = new AtomicLong(0);
        ArtifactStreamSource infiniteSource = rel -> new InputStream() {
            @Override
            public int read() {
                bytesReadFromInfiniteStream.incrementAndGet();
                return 0x41;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                int chunk = Math.min(len, 64);
                java.util.Arrays.fill(b, off, off + chunk, (byte) 0x41);
                bytesReadFromInfiniteStream.addAndGet(chunk);
                return chunk;
            }
        };
        PackageIntegrityException oversizeEx = assertThrows(PackageIntegrityException.class, () ->
                manager.install(catalog, "my-mod", SemanticVersion.parse("1.0.0"), true, infiniteSource));
        assertEquals(PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH, oversizeEx.errorCode());
        assertTrue(bytesReadFromInfiniteStream.get() <= 256,
                "Expected bounded early abort, read " + bytesReadFromInfiniteStream.get() + " bytes");
        assertTrue(manager.listInstalledPackages().isEmpty());

        // 2. Truncated stream rejected cleanly.
        ArtifactStreamSource truncated = rel -> new ByteArrayInputStream(new byte[]{1, 2, 3});
        PackageIntegrityException truncEx = assertThrows(PackageIntegrityException.class, () ->
                manager.install(catalog, "my-mod", SemanticVersion.parse("1.0.0"), true, truncated));
        assertEquals(PackageIntegrityException.ErrorCode.ARTIFACT_SIZE_MISMATCH, truncEx.errorCode());

        // 3. Wrong SHA-256 of exact same length rejected cleanly.
        byte[] wrongSameLen = new byte[v1Bytes.length];
        java.util.Arrays.fill(wrongSameLen, (byte) 'Z');
        PackageIntegrityException hashEx = assertThrows(PackageIntegrityException.class, () ->
                manager.install(catalog, "my-mod", SemanticVersion.parse("1.0.0"), true,
                        rel -> new ByteArrayInputStream(wrongSameLen)));
        assertEquals(PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH, hashEx.errorCode());

        // 4. Clean install v1 succeeds.
        manager.install(catalog, "my-mod", SemanticVersion.parse("1.0.0"), true,
                rel -> new ByteArrayInputStream(v1Bytes));
        assertEquals(1L, manager.currentProfileGeneration());

        // 5. Simulated crash during atomic publish of v2 update leaves v1 completely intact.
        failNextStatePublish.set(true);
        PackageIntegrityException ioEx = assertThrows(PackageIntegrityException.class, () ->
                manager.update(catalog, "my-mod", SemanticVersion.parse("2.0.0"),
                        rel -> new ByteArrayInputStream(v2Bytes)));
        assertEquals(PackageIntegrityException.ErrorCode.STORAGE_ERROR, ioEx.errorCode());

        assertEquals(1L, manager.currentProfileGeneration());
        VerifiedPackageSnapshot stillV1 = manager.readVerifiedPackage("my-mod");
        assertEquals(SemanticVersion.parse("1.0.0"), stillV1.version());
        assertArrayEquals(v1Bytes, VerifiedArtifactReader.readVerifiedBytes(
                stillV1.primaryArtifact(), 1024, storeRoot, Set.of()));
    }

    @Test
    void detectsOnDiskTamperingAndEnforcesRevocationsAcrossReadsActivationAndRollback(@TempDir Path tmp)
            throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .build();
        Path storeRoot = tmp.resolve("store");
        IsolatedPackageManager manager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();

        byte[] v1Bytes = "good-v1-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] v2Bytes = "good-v2-bytes-longer".getBytes(StandardCharsets.UTF_8);
        CatalogRelease r1 = release("tamper-mod", "1.0.0", ">=0.7.0 <0.8.0", v1Bytes, List.of());
        CatalogRelease r2 = release("tamper-mod", "2.0.0", ">=0.7.0 <0.8.0", v2Bytes, List.of());
        CatalogRelease incompatible = release("old-api-mod", "1.0.0", ">=0.6.0 <0.7.0", v1Bytes, List.of());

        ModCatalogDocument doc1 = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(10)),
                List.of(
                        new CatalogPackage("tamper-mod", "Tamper Mod", "", List.of(r1, r2)),
                        new CatalogPackage("old-api-mod", "Old API", "", List.of(incompatible))),
                List.of());
        VerifiedCatalog cat1 = manager.verifyAndRecordCatalog(signEnvelope(doc1, kp));

        // API-incompatible release is rejected on install.
        PackageIntegrityException apiEx = assertThrows(PackageIntegrityException.class, () ->
                manager.install(cat1, "old-api-mod", SemanticVersion.parse("1.0.0"), true,
                        rel -> new ByteArrayInputStream(v1Bytes)));
        assertEquals(PackageIntegrityException.ErrorCode.API_INCOMPATIBLE, apiEx.errorCode());

        // Install v1 then update to v2.
        manager.install(cat1, "tamper-mod", SemanticVersion.parse("1.0.0"), true,
                rel -> new ByteArrayInputStream(v1Bytes));
        VerifiedPackageSnapshot v2Snap = manager.update(cat1, "tamper-mod", SemanticVersion.parse("2.0.0"),
                rel -> new ByteArrayInputStream(v2Bytes));

        // Tamper 1 byte of v2 blob on disk (keeping exact length!).
        byte[] corrupted = v2Bytes.clone();
        corrupted[0] ^= 0x01;
        Files.write(v2Snap.primaryArtifact().verifiedPath(), corrupted);

        // Reader, readVerifiedPackage, listInstalledPackages, and resolveActivationPlan all catch tampering!
        PackageIntegrityException readerEx = assertThrows(PackageIntegrityException.class, () ->
                VerifiedArtifactReader.verify(v2Snap.primaryArtifact(), storeRoot, Set.of()));
        assertEquals(PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH, readerEx.errorCode());

        PackageIntegrityException readPkgEx = assertThrows(PackageIntegrityException.class, () ->
                manager.readVerifiedPackage("tamper-mod"));
        assertEquals(PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH, readPkgEx.errorCode());

        List<InstalledPackageStatus> statuses = manager.listInstalledPackages();
        assertEquals(1, statuses.size());
        assertEquals(PackageHealthStatus.TAMPERED, statuses.get(0).healthStatus());

        ActivationPlan tamperedPlan = manager.resolveActivationPlan();
        assertFalse(tamperedPlan.isHealthy());
        assertTrue(tamperedPlan.activePackages().isEmpty());
        assertEquals(PackageHealthStatus.TAMPERED, tamperedPlan.rejectedPackages().get(0).reason());

        // Restore v2 bytes, then publish catalog v2 revoking v1 (blocks rollback!) and later revoking v2!
        Files.write(v2Snap.primaryArtifact().verifiedPath(), v2Bytes);
        assertTrue(manager.resolveActivationPlan().isHealthy());

        ModCatalogDocument doc2RevokeV1 = new ModCatalogDocument(
                1, "cat", 2, T0.minusSeconds(30), T0.plus(Duration.ofDays(10)),
                List.of(new CatalogPackage("tamper-mod", "Tamper Mod", "", List.of(r1, r2))),
                List.of(new RevokedDigest(r1.artifact().sha256(), "Critical vuln in v1", T0)));
        manager.verifyAndRecordCatalog(signEnvelope(doc2RevokeV1, kp));

        // Rollback to generation containing revoked v1 must be rejected!
        PackageIntegrityException rollbackRevoked = assertThrows(PackageIntegrityException.class,
                manager::rollbackToPreviousGeneration);
        assertEquals(PackageIntegrityException.ErrorCode.DIGEST_REVOKED, rollbackRevoked.errorCode());

        // Catalog v3 revokes v2 -> live activation plan and readVerifiedPackage immediately block v2!
        ModCatalogDocument doc3RevokeV2 = new ModCatalogDocument(
                1, "cat", 3, T0.minusSeconds(10), T0.plus(Duration.ofDays(10)),
                List.of(new CatalogPackage("tamper-mod", "Tamper Mod", "", List.of(r1, r2))),
                List.of(
                        new RevokedDigest(r1.artifact().sha256(), "Critical vuln in v1", T0),
                        new RevokedDigest(r2.artifact().sha256(), "Critical vuln in v2", T0)));
        manager.verifyAndRecordCatalog(signEnvelope(doc3RevokeV2, kp));

        PackageIntegrityException revokedRead = assertThrows(PackageIntegrityException.class, () ->
                manager.readVerifiedPackage("tamper-mod"));
        assertEquals(PackageIntegrityException.ErrorCode.DIGEST_REVOKED, revokedRead.errorCode());

        ActivationPlan revokedPlan = manager.resolveActivationPlan();
        assertFalse(revokedPlan.isHealthy());
        assertTrue(revokedPlan.activePackages().isEmpty());
        assertEquals(PackageHealthStatus.REVOKED, revokedPlan.rejectedPackages().get(0).reason());
    }

    @Test
    void enforcesDependencyConflictsWatermarkPersistenceAcrossRestartsAndBlobGc(@TempDir Path tmp)
            throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .build();
        Path storeRoot = tmp.resolve("store-restart");

        byte[] libV1 = "lib-v1".getBytes(StandardCharsets.UTF_8);
        byte[] libV2 = "lib-v2-changed".getBytes(StandardCharsets.UTF_8);
        byte[] modA1 = "mod-a-v1".getBytes(StandardCharsets.UTF_8);
        byte[] modA2 = "mod-a-v2-needs-lib2".getBytes(StandardCharsets.UTF_8);
        byte[] modB1 = "mod-b-v1-pins-lib1".getBytes(StandardCharsets.UTF_8);

        CatalogRelease lib1 = release("shared-lib", "1.0.0", ">=0.7.0 <0.8.0", libV1, List.of());
        CatalogRelease lib2 = release("shared-lib", "2.0.0", ">=0.7.0 <0.8.0", libV2, List.of());
        CatalogRelease a1 = release("mod-a", "1.0.0", ">=0.7.0 <0.8.0", modA1, List.of(pin(lib1)));
        CatalogRelease a2 = release("mod-a", "2.0.0", ">=0.7.0 <0.8.0", modA2, List.of(pin(lib2)));
        CatalogRelease b1 = release("mod-b", "1.0.0", ">=0.7.0 <0.8.0", modB1, List.of(pin(lib1)));

        ModCatalogDocument docV2 = new ModCatalogDocument(
                1, "persist-cat", 2, T0.minusSeconds(30), T0.plus(Duration.ofDays(10)),
                List.of(
                        new CatalogPackage("shared-lib", "Shared", "", List.of(lib1, lib2)),
                        new CatalogPackage("mod-a", "Mod A", "", List.of(a1, a2)),
                        new CatalogPackage("mod-b", "Mod B", "", List.of(b1))),
                List.of());
        ModCatalogDocument docV1Old = new ModCatalogDocument(
                1, "persist-cat", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(10)),
                List.of(new CatalogPackage("shared-lib", "Shared", "", List.of(lib1))),
                List.of());

        Map<String, byte[]> blobs = Map.of(
                lib1.artifact().sha256(), libV1,
                lib2.artifact().sha256(), libV2,
                a1.artifact().sha256(), modA1,
                a2.artifact().sha256(), modA2,
                b1.artifact().sha256(), modB1);
        ArtifactStreamSource source = rel -> new ByteArrayInputStream(blobs.get(rel.artifact().sha256()));

        IsolatedPackageManager manager1 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .maxRollbackHistory(1)
                .build();
        VerifiedCatalog catV2 = manager1.verifyAndRecordCatalog(signEnvelope(docV2, kp));
        manager1.install(catV2, "mod-a", SemanticVersion.parse("1.0.0"), true, source);
        manager1.install(catV2, "mod-b", SemanticVersion.parse("1.0.0"), true, source);

        // Updating mod-a to 2.0.0 requires shared-lib@2.0.0, which conflicts with mod-b pinning shared-lib@1.0.0.
        PackageIntegrityException conflictEx = assertThrows(PackageIntegrityException.class, () ->
                manager1.update(catV2, "mod-a", SemanticVersion.parse("2.0.0"), source));
        assertEquals(PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH, conflictEx.errorCode());

        // Updating shared-lib directly is also blocked while mod-a and mod-b pin 1.0.0.
        PackageIntegrityException pinEx = assertThrows(PackageIntegrityException.class, () ->
                manager1.update(catV2, "shared-lib", SemanticVersion.parse("2.0.0"), source));
        assertEquals(PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH, pinEx.errorCode());

        // Disabling mod-b removes it from activation plan while keeping mod-a active.
        manager1.setEnabled("mod-b", false);
        ActivationPlan planAfterDisable = manager1.resolveActivationPlan();
        assertEquals(1, planAfterDisable.activePackages().size());
        assertEquals("mod-a", planAfterDisable.activePackages().get(0).modId());

        // Reopen fresh manager on same storeRoot: watermark blocks older catalog v1!
        IsolatedPackageManager manager2 = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .maxRollbackHistory(1)
                .build();
        PackageIntegrityException rollbackEx = assertThrows(PackageIntegrityException.class, () ->
                manager2.verifyAndRecordCatalog(signEnvelope(docV1Old, kp)));
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK, rollbackEx.errorCode());

        // Uninstall mod-b, then uninstall mod-a (pruning shared-lib); history depth 1 drops mod-b's blob!
        manager2.uninstall("mod-b", false);
        manager2.uninstall("mod-a", true);
        int deletedBlobs = manager2.garbageCollectUnreferencedBlobs();
        assertTrue(deletedBlobs >= 1, "Expected GC to delete unreferenced mod-b blob");
    }
}
