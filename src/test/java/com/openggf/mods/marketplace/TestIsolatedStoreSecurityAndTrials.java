package com.openggf.mods.marketplace;

import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestIsolatedStoreSecurityAndTrials {
    private static final Instant T0 = Instant.parse("2026-12-21T12:00:00Z");
    private static final SemanticVersion HOST_API = SemanticVersion.parse("0.7.0");

    private static KeyPair ephemeralEd25519() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static CatalogRelease release(
            String modId, String version, byte[] bytes, List<PinnedDependency> deps) {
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
                deps);
    }

    private static byte[] signEnvelope(ModCatalogDocument doc, KeyPair kp) throws Exception {
        byte[] payload = doc.toJson();
        CatalogSignature sig = CatalogVerifier.signPayload("key-1", kp.getPrivate(), payload);
        return SignedCatalogEnvelope.v1(payload, List.of(sig)).toJson();
    }

    @Test
    void enforcesSeparationFromLegacyModsAndRejectsSymlinksAndUnsafePaths(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .build();

        Path legacyMods = tmp.resolve("mods");
        Files.createDirectories(legacyMods);

        // 1. Store root literally named "mods" is rejected.
        PackageIntegrityException namedMods = assertThrows(PackageIntegrityException.class, () ->
                IsolatedPackageManager.builder(legacyMods, policy, HOST_API).build());
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, namedMods.errorCode());

        // 2. Store root nested inside legacyModsRoot is rejected.
        PackageIntegrityException insideMods = assertThrows(PackageIntegrityException.class, () ->
                IsolatedPackageManager.builder(legacyMods.resolve("isolated"), policy, HOST_API)
                        .legacyModsRoot(legacyMods)
                        .build());
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, insideMods.errorCode());

        // 3. Store root containing legacy modstate.json is rejected.
        Path polluted = tmp.resolve("polluted-store");
        Files.createDirectories(polluted);
        Files.writeString(polluted.resolve("modstate.json"), "{}");
        PackageIntegrityException hasModState = assertThrows(PackageIntegrityException.class, () ->
                IsolatedPackageManager.builder(polluted, policy, HOST_API).build());
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, hasModState.errorCode());

        // 4. Symlinked store root is rejected.
        Path realTarget = tmp.resolve("real-dir");
        Files.createDirectories(realTarget);
        Path symlinkRoot = tmp.resolve("link-store");
        Files.createSymbolicLink(symlinkRoot, realTarget);
        PackageIntegrityException symRoot = assertThrows(PackageIntegrityException.class, () ->
                IsolatedPackageManager.builder(symlinkRoot, policy, HOST_API).build());
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, symRoot.errorCode());

        // 5. Symlinked blob inside an initialized store is rejected on read and activation.
        Path storeRoot = tmp.resolve("good-store");
        IsolatedPackageManager manager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .legacyModsRoot(legacyMods)
                .clock(Clock.fixed(T0, ZoneOffset.UTC))
                .build();
        byte[] modBytes = "opaque-mod-bytes".getBytes(StandardCharsets.UTF_8);
        CatalogRelease rel = release("safe-mod", "1.0.0", modBytes, List.of());
        ModCatalogDocument doc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(new CatalogPackage("safe-mod", "Safe Mod", "", List.of(rel))), List.of());
        VerifiedCatalog catalog = manager.verifyAndRecordCatalog(signEnvelope(doc, kp));
        VerifiedPackageSnapshot snap = manager.install(
                catalog, "safe-mod", SemanticVersion.parse("1.0.0"), true,
                r -> new ByteArrayInputStream(modBytes));

        // Assert no modstate.json exists anywhere in storeRoot or legacyMods.
        assertFalse(Files.exists(storeRoot.resolve("modstate.json")));
        assertFalse(Files.exists(legacyMods.resolve("modstate.json")));
        assertEquals(0, Files.list(legacyMods).count());

        // Replace installed blob with a symlink pointing to a decoy file with identical content!
        Path externalDecoy = tmp.resolve("decoy.jar");
        Files.write(externalDecoy, modBytes);
        Files.delete(snap.primaryArtifact().verifiedPath());
        Files.createSymbolicLink(snap.primaryArtifact().verifiedPath(), externalDecoy);

        PackageIntegrityException symBlobEx = assertThrows(PackageIntegrityException.class, () ->
                manager.readVerifiedPackage("safe-mod"));
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, symBlobEx.errorCode());

        PackageIntegrityException readerSymEx = assertThrows(PackageIntegrityException.class, () ->
                VerifiedArtifactReader.verify(snap.primaryArtifact(), storeRoot, Set.of()));
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, readerSymEx.errorCode());

        // Path traversal trialId is rejected.
        PackageIntegrityException badTrialId = assertThrows(PackageIntegrityException.class, () ->
                manager.consumeTrial("../../etc/passwd"));
        assertEquals(PackageIntegrityException.ErrorCode.UNSAFE_PATH, badTrialId.errorCode());
    }

    @Test
    void trialStagingIsOneUseReverifiesFilesAndNeverMutatesActiveProfile(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .build();
        Path storeRoot = tmp.resolve("isolated-store");
        AtomicReference<Instant> currentTime = new AtomicReference<>(T0);
        Clock mutableClock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return currentTime.get(); }
        };

        IsolatedPackageManager manager = IsolatedPackageManager.builder(storeRoot, policy, HOST_API)
                .clock(mutableClock)
                .build();

        byte[] installedBytes = "installed-profile-mod".getBytes(StandardCharsets.UTF_8);
        byte[] depBytes = "trial-dep-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] trialBytes = "trial-mod-bytes".getBytes(StandardCharsets.UTF_8);

        CatalogRelease installedRel = release("installed-mod", "1.0.0", installedBytes, List.of());
        CatalogRelease depRel = release("trial-dep", "1.0.0", depBytes, List.of());
        PinnedDependency depPin = new PinnedDependency(
                "trial-dep", SemanticVersion.parse("1.0.0"),
                MarketplaceSyntax.sha256Hex(depBytes), depBytes.length);
        CatalogRelease trialRel = release("trial-mod", "1.0.0", trialBytes, List.of(depPin));

        ModCatalogDocument doc1 = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(
                        new CatalogPackage("installed-mod", "Installed", "", List.of(installedRel)),
                        new CatalogPackage("trial-dep", "Trial Dep", "", List.of(depRel)),
                        new CatalogPackage("trial-mod", "Trial Mod", "", List.of(trialRel))),
                List.of());
        Map<String, byte[]> blobs = Map.of(
                installedRel.artifact().sha256(), installedBytes,
                depRel.artifact().sha256(), depBytes,
                trialRel.artifact().sha256(), trialBytes);
        ArtifactStreamSource source = r -> new ByteArrayInputStream(blobs.get(r.artifact().sha256()));

        VerifiedCatalog cat1 = manager.verifyAndRecordCatalog(signEnvelope(doc1, kp));
        manager.install(cat1, "installed-mod", SemanticVersion.parse("1.0.0"), true, source);

        // Snapshot exact bytes of profile.json before any trial operations.
        Path profilePath = storeRoot.resolve("state").resolve("profile.json");
        byte[] profileBeforeTrials = Files.readAllBytes(profilePath);
        long genBeforeTrials = manager.currentProfileGeneration();

        // 1. Stage trial -> consume once -> second consume fails -> discard.
        StagedTrial staged = manager.stageTrial(cat1, "trial-mod", SemanticVersion.parse("1.0.0"),
                Duration.ofMinutes(10), source);
        assertEquals(2, staged.stagedArtifacts().size());
        assertArrayEquals(profileBeforeTrials, Files.readAllBytes(profilePath));
        assertEquals(genBeforeTrials, manager.currentProfileGeneration());

        VerifiedTrialSnapshot consumed = manager.consumeTrial(staged.trialId());
        assertEquals("trial-mod", consumed.packageSnapshot().modId());
        assertEquals(List.of("trial-dep", "trial-mod"),
                consumed.packageSnapshot().orderedArtifacts().stream().map(VerifiedArtifact::modId).toList());
        assertArrayEquals(trialBytes, VerifiedArtifactReader.readVerifiedBytes(
                consumed.packageSnapshot().primaryArtifact(), 1024, storeRoot, Set.of()));
        assertArrayEquals(profileBeforeTrials, Files.readAllBytes(profilePath));

        // Second consume on same trialId MUST fail!
        PackageIntegrityException replayEx = assertThrows(PackageIntegrityException.class, () ->
                manager.consumeTrial(staged.trialId()));
        assertEquals(PackageIntegrityException.ErrorCode.TRIAL_ALREADY_CONSUMED, replayEx.errorCode());
        assertTrue(manager.discardTrial(staged.trialId()));
        assertArrayEquals(profileBeforeTrials, Files.readAllBytes(profilePath));

        // 2. Tampering with staged trial artifact before consume fails verification.
        StagedTrial tamperedTrial = manager.stageTrial(cat1, "trial-mod", SemanticVersion.parse("1.0.0"),
                Duration.ofMinutes(10), source);
        Path trialPrimaryBlob = tamperedTrial.stagedArtifacts().get(1).verifiedPath();
        byte[] bad = trialBytes.clone();
        bad[0] ^= 0x55;
        Files.write(trialPrimaryBlob, bad);
        PackageIntegrityException tamperConsume = assertThrows(PackageIntegrityException.class, () ->
                manager.consumeTrial(tamperedTrial.trialId()));
        assertEquals(PackageIntegrityException.ErrorCode.ARTIFACT_HASH_MISMATCH, tamperConsume.errorCode());
        manager.discardTrial(tamperedTrial.trialId());

        // 3. Expired trial is rejected and cleaned up.
        StagedTrial expiringTrial = manager.stageTrial(cat1, "trial-mod", SemanticVersion.parse("1.0.0"),
                Duration.ofSeconds(30), source);
        currentTime.set(T0.plus(Duration.ofSeconds(31)));
        PackageIntegrityException expiredEx = assertThrows(PackageIntegrityException.class, () ->
                manager.consumeTrial(expiringTrial.trialId()));
        assertEquals(PackageIntegrityException.ErrorCode.TRIAL_EXPIRED, expiredEx.errorCode());

        // 4. Staged trial whose digest is later revoked before consume is rejected!
        currentTime.set(T0.plus(Duration.ofMinutes(1)));
        StagedTrial soonRevoked = manager.stageTrial(cat1, "trial-mod", SemanticVersion.parse("1.0.0"),
                Duration.ofMinutes(10), source);
        ModCatalogDocument doc2RevokeDep = new ModCatalogDocument(
                1, "cat", 2, currentTime.get(), currentTime.get().plus(Duration.ofDays(5)),
                List.of(
                        new CatalogPackage("installed-mod", "Installed", "", List.of(installedRel)),
                        new CatalogPackage("trial-dep", "Trial Dep", "", List.of(depRel)),
                        new CatalogPackage("trial-mod", "Trial Mod", "", List.of(trialRel))),
                List.of(new RevokedDigest(depRel.artifact().sha256(), "Revoked dependency", currentTime.get())));
        manager.verifyAndRecordCatalog(signEnvelope(doc2RevokeDep, kp));
        PackageIntegrityException revConsume = assertThrows(PackageIntegrityException.class, () ->
                manager.consumeTrial(soonRevoked.trialId()));
        assertEquals(PackageIntegrityException.ErrorCode.DIGEST_REVOKED, revConsume.errorCode());

        // Active profile must still be byte-for-byte identical after every trial scenario!
        assertArrayEquals(profileBeforeTrials, Files.readAllBytes(profilePath));
        assertEquals(genBeforeTrials, manager.currentProfileGeneration());
    }

    @Test
    void marketplaceProductionSourcesNeverParseJarsOrTouchLegacyModState() throws Exception {
        Path marketplaceSrc = Path.of("src/main/java/com/openggf/mods/marketplace").toAbsolutePath().normalize();
        if (!Files.isDirectory(marketplaceSrc)) {
            return;
        }
        List<String> forbidden = List.of(
                "java.util.jar", "java.util.zip", "JarFile", "ZipFile",
                "JarInputStream", "ZipInputStream", "URLClassLoader",
                "ModStateStore", "ModState ");
        try (var files = Files.list(marketplaceSrc)) {
            for (Path javaFile : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String content = Files.readString(javaFile);
                for (String token : forbidden) {
                    assertFalse(content.contains(token),
                            javaFile.getFileName() + " must not reference forbidden host token: " + token);
                }
            }
        }
    }
}
