package com.openggf.mods.marketplace;

import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSignedCatalogVerifier {
    private static final Instant T0 = Instant.parse("2026-12-21T12:00:00Z");

    private static KeyPair ephemeralEd25519() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static CatalogPackage samplePackage(String modId, String version, byte[] bytes, List<PinnedDependency> deps) {
        String sha = MarketplaceSyntax.sha256Hex(bytes);
        ArtifactDescriptor artifact = new ArtifactDescriptor(
                modId + "-" + version + ".jar",
                sha,
                bytes.length,
                Optional.of("packages/" + modId + "/" + version + "/" + modId + "-" + version + ".jar"),
                IsolationMode.ISOLATED_CODE);
        CatalogRelease release = new CatalogRelease(
                modId,
                SemanticVersion.parse(version),
                VersionRange.parse(">=0.7.0 <0.8.0"),
                artifact,
                deps);
        return new CatalogPackage(modId, "Mod " + modId, "Synthetic test mod", List.of(release));
    }

    private static ModCatalogDocument sampleCatalog(long version, Instant publishedAt, Instant expiresAt) {
        byte[] libBytes = "synthetic-lib-artifact-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] modBytes = "synthetic-mod-artifact-bytes".getBytes(StandardCharsets.UTF_8);
        CatalogPackage libPkg = samplePackage("shared-lib", "1.0.0", libBytes, List.of());
        PinnedDependency pin = new PinnedDependency(
                "shared-lib",
                SemanticVersion.parse("1.0.0"),
                MarketplaceSyntax.sha256Hex(libBytes),
                libBytes.length);
        CatalogPackage modPkg = samplePackage("alpha-mod", "1.0.0", modBytes, List.of(pin));
        return new ModCatalogDocument(
                ModCatalogDocument.FORMAT_VERSION,
                "openggf-test-catalog",
                version,
                publishedAt,
                expiresAt,
                List.of(modPkg, libPkg),
                List.of());
    }

    @Test
    void verifiesSignedEnvelopeWithPinnedKeyAndRawKeyEquivalence() throws Exception {
        KeyPair kp = ephemeralEd25519();
        TrustedCatalogKey fromPub = TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic());
        TrustedCatalogKey fromRaw = TrustedCatalogKey.fromRawEd25519("key-1", fromPub.rawPublicKey());
        assertEquals(fromPub, fromRaw);
        assertEquals(fromPub.fingerprintSha256(), fromRaw.fingerprintSha256());

        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(fromRaw)
                .build();

        ModCatalogDocument doc = sampleCatalog(1, T0.minusSeconds(60), T0.plus(Duration.ofDays(30)));
        byte[] payload = doc.toJson();
        CatalogSignature sig = CatalogVerifier.signPayload("key-1", kp.getPrivate(), payload);
        byte[] envelopeJson = SignedCatalogEnvelope.v1(payload, List.of(sig)).toJson();

        VerifiedCatalog verified = CatalogVerifier.verifyEnvelopeJson(envelopeJson, policy, T0, Optional.empty());
        assertEquals("openggf-test-catalog", verified.document().catalogId());
        assertEquals(1L, verified.document().catalogVersion());
        assertEquals(java.util.Set.of("key-1"), verified.verifiedKeyIds());
        assertEquals(2, verified.resolveDependencyClosure("alpha-mod", SemanticVersion.parse("1.0.0")).size());
    }

    @Test
    void enforcesExactPayloadBytesAndDomainSeparation() throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("key-1", kp.getPublic()))
                .build();

        byte[] payload = sampleCatalog(1, T0.minusSeconds(60), T0.plus(Duration.ofDays(7))).toJson();
        CatalogSignature sig = CatalogVerifier.signPayload("key-1", kp.getPrivate(), payload);

        // Appending a single space changes exact bytes while remaining equivalent JSON.
        byte[] mutatedPayload = new byte[payload.length + 1];
        System.arraycopy(payload, 0, mutatedPayload, 0, payload.length);
        mutatedPayload[payload.length] = ' ';
        assertNotEquals(MarketplaceSyntax.sha256Hex(payload), MarketplaceSyntax.sha256Hex(mutatedPayload));

        PackageIntegrityException mutatedEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(mutatedPayload, List.of(sig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.SIGNATURE_INVALID, mutatedEx.errorCode());

        // Signing raw payload without domain separation must be rejected.
        Signature rawSigner = Signature.getInstance("Ed25519");
        rawSigner.initSign(kp.getPrivate());
        rawSigner.update(payload);
        CatalogSignature noDomainSig = CatalogSignature.ed25519("key-1", rawSigner.sign());
        PackageIntegrityException domainEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(payload, List.of(noDomainSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.SIGNATURE_INVALID, domainEx.errorCode());
    }

    @Test
    void eachSignerMustHaveItsOwnPublicKeyAcrossEncodingsAndRevocations() throws Exception {
        var original = TrustedCatalogKey.fromPublicKey("primary", ephemeralEd25519().getPublic());
        var alias = TrustedCatalogKey.fromRawEd25519("backup", original.rawPublicKey());
        assertThrows(IllegalArgumentException.class, () -> CatalogTrustPolicy.builder()
                .addTrustedKey(original).addTrustedKey(alias).signatureThreshold(2).build());
        assertThrows(IllegalArgumentException.class, () -> CatalogTrustPolicy.builder()
                .addTrustedKey(original).addTrustedKey(alias).revokeKeyId("primary").build());
    }

    @Test
    void enforcesMultiKeyThresholdRevokedKeysAndDuplicateSignerRejection() throws Exception {
        KeyPair k1 = ephemeralEd25519();
        KeyPair k2 = ephemeralEd25519();
        KeyPair k3 = ephemeralEd25519();
        KeyPair rogue = ephemeralEd25519();

        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("k1", k1.getPublic()))
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("k2", k2.getPublic()))
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("k3", k3.getPublic()))
                .revokeKeyId("k3")
                .signatureThreshold(2)
                .build();

        byte[] payload = sampleCatalog(1, T0.minusSeconds(60), T0.plus(Duration.ofDays(7))).toJson();
        CatalogSignature s1 = CatalogVerifier.signPayload("k1", k1.getPrivate(), payload);
        CatalogSignature s2 = CatalogVerifier.signPayload("k2", k2.getPrivate(), payload);
        CatalogSignature s3Revoked = CatalogVerifier.signPayload("k3", k3.getPrivate(), payload);
        CatalogSignature sRogue = CatalogVerifier.signPayload("rogue", rogue.getPrivate(), payload);

        // 2-of-2 active trusted keys passes.
        VerifiedCatalog ok = CatalogVerifier.verifyDetached(payload, List.of(s1, s2), policy, T0, Optional.empty());
        assertEquals(java.util.Set.of("k1", "k2"), ok.verifiedKeyIds());

        // 1 trusted + 1 revoked fails threshold.
        PackageIntegrityException revokedEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(payload, List.of(s1, s3Revoked), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.SIGNATURE_INVALID, revokedEx.errorCode());

        // 1 trusted + 1 unpinned rogue fails threshold.
        PackageIntegrityException rogueEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(payload, List.of(s1, sRogue), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.SIGNATURE_INVALID, rogueEx.errorCode());

        // Same key signing twice fails duplicate keyId check.
        PackageIntegrityException dupEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(payload, List.of(s1, s1), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.SIGNATURE_INVALID, dupEx.errorCode());
    }

    @Test
    void enforcesExpiryClockSkewValidityWindowAndWatermarkRollbackProtection() throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("k1", kp.getPublic()))
                .maxClockSkew(Duration.ofMinutes(5))
                .maxValidityWindow(Duration.ofDays(30))
                .build();

        // Expired catalog.
        byte[] expiredPayload = sampleCatalog(1, T0.minus(Duration.ofDays(2)), T0.minusSeconds(1)).toJson();
        CatalogSignature expiredSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), expiredPayload);
        PackageIntegrityException expiredEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(expiredPayload, List.of(expiredSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_EXPIRED, expiredEx.errorCode());

        // Future publishedAt past clock skew.
        byte[] futurePayload = sampleCatalog(1, T0.plus(Duration.ofMinutes(10)), T0.plus(Duration.ofDays(5))).toJson();
        CatalogSignature futureSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), futurePayload);
        PackageIntegrityException futureEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(futurePayload, List.of(futureSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_NOT_YET_VALID, futureEx.errorCode());

        // Validity window exceeds policy max (31 days > 30 days).
        byte[] longPayload = sampleCatalog(1, T0, T0.plus(Duration.ofDays(31))).toJson();
        CatalogSignature longSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), longPayload);
        PackageIntegrityException windowEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(longPayload, List.of(longSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_VALIDITY_EXCEEDED, windowEx.errorCode());

        // Watermark rollback & equivocation checks.
        byte[] v2Payload = sampleCatalog(2, T0.minusSeconds(30), T0.plus(Duration.ofDays(10))).toJson();
        CatalogSignature v2Sig = CatalogVerifier.signPayload("k1", kp.getPrivate(), v2Payload);
        VerifiedCatalog v2 = CatalogVerifier.verifyDetached(v2Payload, List.of(v2Sig), policy, T0, Optional.empty());
        CatalogWatermark wm = v2.watermark();

        // Idempotent refresh of exact same v2 passes.
        VerifiedCatalog v2Again = CatalogVerifier.verifyDetached(v2Payload, List.of(v2Sig), policy, T0, Optional.of(wm));
        assertEquals(v2.payloadSha256(), v2Again.payloadSha256());

        // Lower version (v1) rejected.
        byte[] v1Payload = sampleCatalog(1, T0.minusSeconds(60), T0.plus(Duration.ofDays(10))).toJson();
        CatalogSignature v1Sig = CatalogVerifier.signPayload("k1", kp.getPrivate(), v1Payload);
        PackageIntegrityException rollbackEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(v1Payload, List.of(v1Sig), policy, T0, Optional.of(wm)));
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK, rollbackEx.errorCode());

        // Same version (v2) with different payload bytes (equivocation) rejected.
        byte[] v2AltPayload = sampleCatalog(2, T0.minusSeconds(29), T0.plus(Duration.ofDays(10))).toJson();
        CatalogSignature v2AltSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), v2AltPayload);
        PackageIntegrityException equivEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(v2AltPayload, List.of(v2AltSig), policy, T0, Optional.of(wm)));
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK, equivEx.errorCode());

        // Higher version (v3) with backdated publishedAt rejected.
        byte[] v3Backdated = sampleCatalog(3, T0.minusSeconds(120), T0.plus(Duration.ofDays(10))).toJson();
        CatalogSignature v3Sig = CatalogVerifier.signPayload("k1", kp.getPrivate(), v3Backdated);
        PackageIntegrityException backdatedEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(v3Backdated, List.of(v3Sig), policy, T0, Optional.of(wm)));
        assertEquals(PackageIntegrityException.ErrorCode.CATALOG_ROLLBACK, backdatedEx.errorCode());
    }

    @Test
    void rejectsDuplicateUnknownTrailingJsonAndUnsafeMetadata() throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("k1", kp.getPublic()))
                .maxCatalogBytes(4096)
                .build();

        // Duplicate field in signed payload JSON.
        byte[] dupJson = """
                {
                  "formatVersion": 1,
                  "catalogId": "cat",
                  "catalogId": "cat",
                  "catalogVersion": 1,
                  "publishedAt": "2026-12-21T11:00:00Z",
                  "expiresAt": "2026-12-22T11:00:00Z",
                  "packages": [],
                  "revocations": []
                }
                """.getBytes(StandardCharsets.UTF_8);
        CatalogSignature dupSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), dupJson);
        PackageIntegrityException dupEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(dupJson, List.of(dupSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.INVALID_METADATA, dupEx.errorCode());

        // Unknown field in signed payload JSON.
        byte[] unknownJson = """
                {
                  "formatVersion": 1,
                  "catalogId": "cat",
                  "catalogVersion": 1,
                  "publishedAt": "2026-12-21T11:00:00Z",
                  "expiresAt": "2026-12-22T11:00:00Z",
                  "packages": [],
                  "revocations": [],
                  "extra": true
                }
                """.getBytes(StandardCharsets.UTF_8);
        CatalogSignature unknownSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), unknownJson);
        PackageIntegrityException unknownEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(unknownJson, List.of(unknownSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.INVALID_METADATA, unknownEx.errorCode());

        // Trailing garbage after JSON root.
        byte[] trailingJson = """
                {
                  "formatVersion": 1,
                  "catalogId": "cat",
                  "catalogVersion": 1,
                  "publishedAt": "2026-12-21T11:00:00Z",
                  "expiresAt": "2026-12-22T11:00:00Z",
                  "packages": [],
                  "revocations": []
                } {}
                """.getBytes(StandardCharsets.UTF_8);
        CatalogSignature trailingSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), trailingJson);
        PackageIntegrityException trailingEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(trailingJson, List.of(trailingSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.INVALID_METADATA, trailingEx.errorCode());

        // Oversized payload rejected before verification.
        byte[] oversized = new byte[5000];
        CatalogSignature oversizedSig = CatalogVerifier.signPayload("k1", kp.getPrivate(), oversized);
        PackageIntegrityException sizeEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(oversized, List.of(oversizedSig), policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE, sizeEx.errorCode());

        // Unsafe file names and download URIs rejected by record invariants.
        String validSha = MarketplaceSyntax.sha256Hex("x".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () ->
                new ArtifactDescriptor("../evil.jar", validSha, 10, Optional.empty(), IsolationMode.ISOLATED_CODE));
        assertThrows(IllegalArgumentException.class, () ->
                new ArtifactDescriptor("sub/evil.jar", validSha, 10, Optional.empty(), IsolationMode.ISOLATED_CODE));
        assertThrows(IllegalArgumentException.class, () ->
                new ArtifactDescriptor("ok.jar", validSha, 10, Optional.of("file:///etc/passwd"), IsolationMode.ISOLATED_CODE));
        assertThrows(IllegalArgumentException.class, () ->
                new ArtifactDescriptor("ok.jar", validSha, 10, Optional.of("http://insecure.example/a.jar"), IsolationMode.ISOLATED_CODE));
        assertThrows(IllegalArgumentException.class, () ->
                new ArtifactDescriptor("ok.jar", validSha, 10, Optional.of("a/../b.jar"), IsolationMode.ISOLATED_CODE));
        assertTrue(new ArtifactDescriptor("ok.jar", validSha, 10, Optional.of("https://cdn.example.invalid/mods/ok.jar"), IsolationMode.ISOLATED_CODE)
                .downloadUri().isPresent());
    }

    @Test
    void rejectsMismatchedCyclicAndConflictingDependenciesInCatalog() throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("k1", kp.getPublic()))
                .build();

        byte[] libV1 = "lib-v1".getBytes(StandardCharsets.UTF_8);
        byte[] libV2 = "lib-v2".getBytes(StandardCharsets.UTF_8);
        byte[] aBytes = "mod-a".getBytes(StandardCharsets.UTF_8);
        byte[] bBytes = "mod-b".getBytes(StandardCharsets.UTF_8);
        byte[] rootBytes = "mod-root".getBytes(StandardCharsets.UTF_8);

        // 1. Mismatched SHA-256 dependency pin.
        CatalogPackage libPkg = samplePackage("lib-x", "1.0.0", libV1, List.of());
        PinnedDependency wrongPin = new PinnedDependency(
                "lib-x", SemanticVersion.parse("1.0.0"), MarketplaceSyntax.sha256Hex(libV2), libV1.length);
        CatalogPackage badConsumer = samplePackage("app-x", "1.0.0", aBytes, List.of(wrongPin));
        ModCatalogDocument mismatchedDoc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(libPkg, badConsumer), List.of());
        byte[] mismatchedJson = mismatchedDoc.toJson();
        PackageIntegrityException mismatchEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(mismatchedJson,
                        List.of(CatalogVerifier.signPayload("k1", kp.getPrivate(), mismatchedJson)),
                        policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH, mismatchEx.errorCode());

        // 2. Cyclic dependency (a -> b -> a).
        PinnedDependency pinB = new PinnedDependency("mod-b", SemanticVersion.parse("1.0.0"),
                MarketplaceSyntax.sha256Hex(bBytes), bBytes.length);
        PinnedDependency pinA = new PinnedDependency("mod-a", SemanticVersion.parse("1.0.0"),
                MarketplaceSyntax.sha256Hex(aBytes), aBytes.length);
        ModCatalogDocument cyclicDoc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(samplePackage("mod-a", "1.0.0", aBytes, List.of(pinB)),
                        samplePackage("mod-b", "1.0.0", bBytes, List.of(pinA))),
                List.of());
        byte[] cyclicJson = cyclicDoc.toJson();
        PackageIntegrityException cycleEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(cyclicJson,
                        List.of(CatalogVerifier.signPayload("k1", kp.getPrivate(), cyclicJson)),
                        policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH, cycleEx.errorCode());

        // 3. Diamond version conflict (root -> a -> shared@1.0.0 and root -> b -> shared@2.0.0).
        CatalogRelease shared1 = new CatalogRelease("shared", SemanticVersion.parse("1.0.0"),
                VersionRange.parse(">=0.7.0 <0.8.0"),
                new ArtifactDescriptor("shared-1.0.0.jar", MarketplaceSyntax.sha256Hex(libV1), libV1.length,
                        Optional.empty(), IsolationMode.ISOLATED_CODE),
                List.of());
        CatalogRelease shared2 = new CatalogRelease("shared", SemanticVersion.parse("2.0.0"),
                VersionRange.parse(">=0.7.0 <0.8.0"),
                new ArtifactDescriptor("shared-2.0.0.jar", MarketplaceSyntax.sha256Hex(libV2), libV2.length,
                        Optional.empty(), IsolationMode.ISOLATED_CODE),
                List.of());
        CatalogPackage sharedPkg = new CatalogPackage("shared", "Shared", "", List.of(shared1, shared2));
        CatalogPackage branchA = samplePackage("branch-a", "1.0.0", aBytes, List.of(
                new PinnedDependency("shared", SemanticVersion.parse("1.0.0"),
                        MarketplaceSyntax.sha256Hex(libV1), libV1.length)));
        CatalogPackage branchB = samplePackage("branch-b", "1.0.0", bBytes, List.of(
                new PinnedDependency("shared", SemanticVersion.parse("2.0.0"),
                        MarketplaceSyntax.sha256Hex(libV2), libV2.length)));
        CatalogPackage rootPkg = samplePackage("root-mod", "1.0.0", rootBytes, List.of(
                new PinnedDependency("branch-a", SemanticVersion.parse("1.0.0"),
                        MarketplaceSyntax.sha256Hex(aBytes), aBytes.length),
                new PinnedDependency("branch-b", SemanticVersion.parse("1.0.0"),
                        MarketplaceSyntax.sha256Hex(bBytes), bBytes.length)));
        ModCatalogDocument diamondDoc = new ModCatalogDocument(
                1, "cat", 1, T0.minusSeconds(10), T0.plus(Duration.ofDays(5)),
                List.of(sharedPkg, branchA, branchB, rootPkg), List.of());
        byte[] diamondJson = diamondDoc.toJson();
        PackageIntegrityException diamondEx = assertThrows(PackageIntegrityException.class, () ->
                CatalogVerifier.verifyDetached(diamondJson,
                        List.of(CatalogVerifier.signPayload("k1", kp.getPrivate(), diamondJson)),
                        policy, T0, Optional.empty()));
        assertEquals(PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH, diamondEx.errorCode());
    }

    @Test
    void exampleCatalogSchemaFixtureParsesAndVerifiesWithEphemeralKey() throws Exception {
        java.nio.file.Path examplePath = java.nio.file.Path.of("tools/mod-isolation/catalog/example-catalog-v1.json");
        byte[] payload = java.nio.file.Files.readAllBytes(examplePath);
        KeyPair kp = ephemeralEd25519();
        CatalogTrustPolicy policy = CatalogTrustPolicy.builder()
                .addTrustedKey(TrustedCatalogKey.fromPublicKey("example-key", kp.getPublic()))
                .build();
        CatalogSignature sig = CatalogVerifier.signPayload("example-key", kp.getPrivate(), payload);
        VerifiedCatalog verified = CatalogVerifier.verifyDetached(
                payload, List.of(sig), policy, T0, Optional.empty());
        assertEquals("openggf-isolated-example", verified.document().catalogId());
        assertEquals(2, verified.document().packages().size());
        assertEquals(1, verified.document().revocations().size());
        assertEquals(2, verified.resolveDependencyClosure(
                "example-isolated-mod", SemanticVersion.parse("1.0.0")).size());
    }
}
