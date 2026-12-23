package com.openggf.android;

import com.openggf.mods.SemanticVersion;
import com.openggf.mods.marketplace.ArtifactStreamSource;
import com.openggf.mods.marketplace.CatalogSignature;
import com.openggf.mods.marketplace.CatalogTrustPolicy;
import com.openggf.mods.marketplace.IsolatedPackageManager;
import com.openggf.mods.marketplace.PackageIntegrityException;
import com.openggf.mods.marketplace.TrustedCatalogKey;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

/** Verify a JDK-signed fixture and exercise the real Android file provider without a live distribution. */
final class SessionCatalogCheck {
    private SessionCatalogCheck() { }

    static void run(Path root) throws Exception {
        // Signed once by CatalogVerifier.signPayload with an ephemeral JDK key. The only
        // public test key is in the instrumentation APK. The artifact is three opaque bytes.
        var key = TrustedCatalogKey.fromRawEd25519("probe",
                Base64.getDecoder().decode("5GM9tcGP52bRfmUXBpQg/aBAKXpbcSsNWcYNy4l8TkM="));
        byte[] signature = Base64.getDecoder().decode(
                "fOA9nnb4dP5In/dwvpaVTSJOfsvmh4h5px4aWxmbb+BxAlcuTlreYuASRMXl/YOHVES/Tv9GKvb96gkoHtcTAQ==");
        byte[] payload = """
                {
                  "formatVersion": 1,
                  "catalogId": "android-fixture",
                  "catalogVersion": 1,
                  "publishedAt": "2026-12-21T00:00:00Z",
                  "expiresAt": "2026-12-22T00:00:00Z",
                  "packages": [
                    {
                      "modId": "sample",
                      "displayName": "Sample",
                      "summary": "Test archive",
                      "releases": [
                        {
                          "version": "1.0.0",
                          "modApiRange": ">=0.7.0 <0.8.0",
                          "artifact": {
                            "fileName": "sample.jar",
                            "sha256": "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                            "sizeBytes": 3,
                            "downloadUri": "sample.jar",
                            "isolationMode": "ISOLATED_CODE"
                          },
                          "dependencies": []
                        }
                      ]
                    }
                  ],
                  "revocations": []
                }
                """.getBytes(StandardCharsets.UTF_8);
        var verifier = IsolatedSessionLauncher.catalogSignatures();
        var policy = CatalogTrustPolicy.builder().addTrustedKey(key).signatureProvider(verifier).build();
        var manager = IsolatedPackageManager.builder(root.resolve("packages"), policy, SemanticVersion.parse("0.7.0"))
                .legacyModsRoot(root.resolve("legacy"))
                .clock(Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC))
                .build();
        var catalog = manager.verifyAndRecordCatalog(payload, List.of(new CatalogSignature("probe", "Ed25519", signature)));
        signature[0] ^= 1;
        try {
            manager.verifyAndRecordCatalog(payload, List.of(new CatalogSignature("probe", "Ed25519", signature)));
            throw new AssertionError("Accepted an invalid catalogue signature");
        } catch (PackageIntegrityException expected) {
            if (expected.errorCode() != PackageIntegrityException.ErrorCode.SIGNATURE_INVALID) throw expected;
        }
        var version = SemanticVersion.parse("1.0.0");
        ArtifactStreamSource bytes = ignored -> new ByteArrayInputStream(new byte[] {'a', 'b', 'c'});
        var trial = manager.stageTrial(catalog, "sample", version, bytes);
        manager.consumeTrial(trial.trialId());
        try {
            manager.consumeTrial(trial.trialId());
            throw new AssertionError("Reused a trial");
        } catch (PackageIntegrityException expected) {
            if (expected.errorCode() != PackageIntegrityException.ErrorCode.TRIAL_ALREADY_CONSUMED) throw expected;
        }
        manager.discardTrial(trial.trialId());
        manager.install(catalog, "sample", version, true, bytes);
        manager.readVerifiedPackage("sample");
        manager.uninstall("sample", true);
        manager.rollbackToPreviousGeneration();
        manager.readVerifiedPackage("sample");
    }
}
