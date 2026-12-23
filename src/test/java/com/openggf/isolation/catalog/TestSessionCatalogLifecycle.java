package com.openggf.isolation.catalog;

import com.openggf.isolation.SessionPlan;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.marketplace.ArtifactDescriptor;
import com.openggf.mods.marketplace.CatalogPackage;
import com.openggf.mods.marketplace.CatalogRelease;
import com.openggf.mods.marketplace.CatalogSignature;
import com.openggf.mods.marketplace.CatalogVerifier;
import com.openggf.mods.marketplace.IsolationMode;
import com.openggf.mods.marketplace.ModCatalogDocument;
import com.openggf.mods.marketplace.PinnedDependency;
import com.openggf.mods.marketplace.RevokedDigest;
import com.openggf.mods.marketplace.SignedCatalogEnvelope;
import com.openggf.mods.marketplace.TrustedCatalogKey;
import com.openggf.platform.HexBytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TestSessionCatalogLifecycle {
    private static final Instant T0 = Instant.parse("2026-12-21T12:00:00Z");
    private static final SemanticVersion HOST_API = SemanticVersion.parse("0.7.0");
    private static final URI CATALOG_URL = URI.create(
            "https://github.com/example-org/example-mods/releases/download/catalog/catalog.signed.json");
    private static final URI CDN_CATALOG_URL = URI.create(
            "https://release-assets.githubusercontent.com/catalog/catalog.signed.json?sig=catalog");

    private static KeyPair ephemeralEd25519() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static CatalogDistributionConfig distributionConfig(KeyPair kp) throws IOException {
        TrustedCatalogKey key = TrustedCatalogKey.fromPublicKey("release-key-1", kp.getPublic());
        Properties props = new Properties();
        props.setProperty("catalog.url", CATALOG_URL.toString());
        props.setProperty("catalog.packageBaseUrl",
                "https://github.com/example-org/example-mods/releases/download/packages/");
        props.setProperty("catalog.allowedOrigins",
                "https://github.com,https://release-assets.githubusercontent.com");
        props.setProperty("catalog.key.release-key-1",
                Base64.getEncoder().encodeToString(key.x509SpkiPublicKey()));
        return CatalogDistributionConfig.parse(props);
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexBytes.format(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static CatalogRelease release(
            String modId, String version, String apiRange, byte[] bytes, List<PinnedDependency> deps)
            throws Exception {
        return new CatalogRelease(
                modId,
                SemanticVersion.parse(version),
                VersionRange.parse(apiRange),
                new ArtifactDescriptor(
                        modId + "-" + version + ".jar",
                        sha256(bytes),
                        bytes.length,
                        Optional.of(modId + "/" + version + "/" + modId + "-" + version + ".jar"),
                        IsolationMode.ISOLATED_CODE),
                deps);
    }

    private static PinnedDependency pin(CatalogRelease rel) {
        return new PinnedDependency(rel.modId(), rel.version(), rel.artifact().sha256(), rel.artifact().sizeBytes());
    }

    private static byte[] signEnvelope(ModCatalogDocument doc, String keyId, KeyPair kp) throws Exception {
        byte[] payload = doc.toJson();
        CatalogSignature sig = CatalogVerifier.signPayload(keyId, kp.getPrivate(), payload);
        return SignedCatalogEnvelope.v1(payload, List.of(sig)).toJson();
    }

    private static byte[] readAll(SessionPlan.Artifact artifact) throws IOException {
        try (InputStream in = artifact.source().open()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void set(Instant next) {
            this.current = next;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    private static final class FakeCatalogOrigin implements TrustedHttpsClient.HopClient {
        final AtomicInteger requestCount = new AtomicInteger();
        final AtomicReference<byte[]> catalogEnvelope = new AtomicReference<>();
        final Map<URI, URI> redirects = new HashMap<>();
        final Map<URI, byte[]> assets = new HashMap<>();

        void putAssetViaRedirect(CatalogRelease release, byte[] bytes) {
            String relPath = release.artifact().downloadUri().orElseThrow();
            URI githubUrl = URI.create(
                    "https://github.com/example-org/example-mods/releases/download/packages/" + relPath);
            URI cdnUrl = URI.create(
                    "https://release-assets.githubusercontent.com/assets/" + relPath + "?sig=pinned");
            redirects.put(githubUrl, cdnUrl);
            assets.put(cdnUrl, bytes);
        }

        @Override
        public TrustedHttpsClient.HopResponse executeGet(URI uri, int connectTimeoutMs, int readTimeoutMs)
                throws IOException {
            requestCount.incrementAndGet();
            if (uri.equals(CATALOG_URL)) {
                return new TrustedHttpsClient.HopResponse(302, CDN_CATALOG_URL.toString(), 0L, null, () -> {});
            }
            if (uri.equals(CDN_CATALOG_URL)) {
                byte[] env = catalogEnvelope.get();
                if (env == null) {
                    return new TrustedHttpsClient.HopResponse(404, null, 0L, null, () -> {});
                }
                return new TrustedHttpsClient.HopResponse(
                        200, null, env.length, new ByteArrayInputStream(env), () -> {});
            }
            URI redirected = redirects.get(uri);
            if (redirected != null) {
                return new TrustedHttpsClient.HopResponse(302, redirected.toString(), 0L, null, () -> {});
            }
            byte[] asset = assets.get(uri);
            if (asset != null) {
                return new TrustedHttpsClient.HopResponse(
                        200, null, asset.length, new ByteArrayInputStream(asset), () -> {});
            }
            return new TrustedHttpsClient.HopResponse(404, null, 0L, null, () -> {});
        }
    }

    /** Use the same verified redirect and transport path from the player menu tests. */
    public record Feed(SessionCatalog catalog, AtomicInteger requests, Runnable disconnect) { }

    public static SessionCatalog withoutFeed(Path root, Path mods) throws IOException {
        return SessionCatalog.openForTesting(root, mods, null, null, HOST_API, Clock.systemUTC(), System::nanoTime);
    }

    public static Feed menuFeed(Path root, String id) throws Exception {
        var origin = new FakeCatalogOrigin();
        byte[] bytes = "opaque marketplace package".getBytes(StandardCharsets.UTF_8);
        var release = release(id, "2.0.0", ">=0.7.0 <0.8.0", bytes, List.of());
        origin.putAssetViaRedirect(release, bytes);
        return menuFeed(root, origin, List.of(new CatalogPackage(id, "Hill Climb", "Race to the summit.", List.of(release))));
    }

    public static Feed emptyMenuFeed(Path root) throws Exception {
        return menuFeed(root, new FakeCatalogOrigin(), List.of());
    }

    private static Feed menuFeed(Path root, FakeCatalogOrigin origin, List<CatalogPackage> packages) throws Exception {
        var key = ephemeralEd25519();
        var doc = new ModCatalogDocument(1, "openggf-test", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(1)),
                packages, List.of());
        origin.catalogEnvelope.set(signEnvelope(doc, "release-key-1", key));
        var catalog = SessionCatalog.openForTesting(root, root.resolve("mods"), distributionConfig(key), origin,
                HOST_API, Clock.fixed(T0, ZoneOffset.UTC), System::nanoTime);
        return new Feed(catalog, origin.requestCount, () -> origin.catalogEnvelope.set(null));
    }

    @Test
    void unconfiguredCatalogAllowsLocalStoreAndNeverTouchesNetwork(@TempDir Path tmp) throws Exception {
        Path appFiles = tmp.resolve("app-files");
        Path modsDir = tmp.resolve("mods");
        Files.createDirectories(modsDir);

        try (SessionCatalog catalog = withoutFeed(appFiles, modsDir)) {
            assertFalse(catalog.configured());
            assertEquals(List.of(), catalog.list());
            assertFalse(catalog.canRollback());
            assertThrows(IOException.class, catalog::refresh);
            assertThrows(IOException.class, () -> catalog.installOrUpdate("cool-mod"));
            assertThrows(IOException.class, () -> catalog.prepare("cool-mod", true));
            catalog.releaseTrial();
        }
    }

    @Test
    void refreshCacheInstallUpdateRollbackUninstallAndOfflineReopen(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogDistributionConfig config = distributionConfig(kp);
        FakeCatalogOrigin origin = new FakeCatalogOrigin();
        MutableClock clock = new MutableClock(T0);

        byte[] libV1 = "NOT-A-ZIP-shared-lib-v1".getBytes(StandardCharsets.UTF_8);
        byte[] libV2 = "NOT-A-ZIP-shared-lib-v2-expanded".getBytes(StandardCharsets.UTF_8);
        byte[] appV1 = "NOT-A-ZIP-app-mod-v1".getBytes(StandardCharsets.UTF_8);
        byte[] appV2 = "NOT-A-ZIP-app-mod-v2-updated".getBytes(StandardCharsets.UTF_8);

        CatalogRelease dep1 = release("core-lib", "1.0.0", ">=0.7.0 <0.8.0", libV1, List.of());
        CatalogRelease dep2 = release("core-lib", "2.0.0", ">=0.7.0 <0.8.0", libV2, List.of());
        CatalogRelease app1 = release("cool-mod", "1.0.0", ">=0.7.0 <0.8.0", appV1, List.of(pin(dep1)));
        CatalogRelease app2 = release("cool-mod", "2.0.0", ">=0.7.0 <0.8.0", appV2, List.of(pin(dep2)));

        origin.putAssetViaRedirect(dep1, libV1);
        origin.putAssetViaRedirect(dep2, libV2);
        origin.putAssetViaRedirect(app1, appV1);
        origin.putAssetViaRedirect(app2, appV2);

        ModCatalogDocument docV1 = new ModCatalogDocument(
                1, "openggf-test", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(10)),
                List.of(
                        new CatalogPackage("core-lib", "Core Library", "Shared lib", List.of(dep1)),
                        new CatalogPackage("cool-mod", "Cool Mod", "Main mod", List.of(app1))),
                List.of());
        origin.catalogEnvelope.set(signEnvelope(docV1, "release-key-1", kp));

        Path appFiles = tmp.resolve("app-files");
        Path modsDir = tmp.resolve("mods");
        Files.createDirectories(modsDir);

        try (SessionCatalog catalog = SessionCatalog.openForTesting(
                appFiles, modsDir, config, origin, HOST_API, clock, System::nanoTime)) {
            assertTrue(catalog.configured());
            // open() and list() must never issue network requests.
            assertEquals(List.of(), catalog.list());
            assertEquals(0, origin.requestCount.get());

            catalog.refresh();
            assertEquals(2, origin.requestCount.get()); // catalog URL + allowed CDN redirect

            List<SessionCatalog.Item> remoteItems = catalog.list();
            assertEquals(2, remoteItems.size());
            assertEquals(new SessionCatalog.Offer("Main mod", "1.0.0", appV1.length + libV1.length, true, true),
                    catalog.listings().getFirst().offer());
            assertEquals(2, origin.requestCount.get(), "describing the dependency set requires no downloads");
            assertEquals(new SessionCatalog.Item("cool-mod", "Cool Mod", "1.0.0", false, false, false),
                    remoteItems.get(0));
            assertEquals(new SessionCatalog.Item("core-lib", "Core Library", "1.0.0", false, false, false),
                    remoteItems.get(1));

            // Install cool-mod@1.0.0 -> pulls core-lib@1.0.0 transitively via allowed CDN redirect.
            assertThrows(IOException.class, () -> catalog.installOrUpdate("cool-mod", pins -> {
                assertEquals(List.of(dep1.artifact().sha256(), app1.artifact().sha256()),
                        pins.stream().map(SessionPlan.Artifact::sha256).toList());
                throw new IOException("Dependency has no Android bytecode");
            }));
            assertFalse(catalog.canRollback());
            assertFalse(catalog.list().getFirst().installed());
            catalog.installOrUpdate("core-lib");
            origin.assets.entrySet().removeIf(entry -> entry.getKey().getPath().contains("/core-lib/1.0.0/"));
            int beforeInstall = origin.requestCount.get();
            catalog.installOrUpdate("cool-mod", pins -> assertEquals(2, pins.size()));
            assertEquals(beforeInstall + 2, origin.requestCount.get(), "only the root needs a download");
            assertEquals(0, Files.list(modsDir).count());
            assertTrue(catalog.canRollback());

            // prepare(id, false) works with zero network and yields deps first, primary last.
            int requestsBeforePrepare = origin.requestCount.get();
            List<SessionPlan.Artifact> playArtifacts = catalog.prepare("cool-mod", false);
            assertEquals(requestsBeforePrepare, origin.requestCount.get());
            assertEquals(2, playArtifacts.size());
            assertTrue(playArtifacts.stream().allMatch(pin -> Boolean.TRUE.equals(pin.expectedCode())));
            assertEquals(sha256(libV1), playArtifacts.get(0).sha256());
            assertEquals(sha256(appV1), playArtifacts.get(1).sha256());
            assertArrayEquals(libV1, readAll(playArtifacts.get(0)));
            assertArrayEquals(appV1, readAll(playArtifacts.get(1)));
            // Validated artifact list fits SessionPlan directly.
            SessionPlan plan = new SessionPlan(playArtifacts, List.of(), true);
            assertEquals(64, plan.profile().length());

            // Restore an implicit dependency for the update and pruning cases.
            catalog.uninstall("cool-mod");
            catalog.uninstall("core-lib");
            catalog.installOrUpdate("cool-mod");

            // Publish v2 catalog with cool-mod@2.0.0 -> refresh shows update=true.
            var other = release("other-mod", "1.0.0", ">=0.7.0 <0.8.0", "other".getBytes(StandardCharsets.UTF_8),
                    List.of(pin(dep2)));
            ModCatalogDocument docV2 = new ModCatalogDocument(
                    1, "openggf-test", 2, T0.plusSeconds(10), T0.plus(Duration.ofDays(20)),
                    List.of(
                            new CatalogPackage("core-lib", "Core Library", "Shared lib", List.of(dep1, dep2)),
                            new CatalogPackage("cool-mod", "Cool Mod", "Main mod", List.of(app1, app2)),
                            new CatalogPackage("other-mod", "Other", "", List.of(other))),
                    List.of());
            origin.catalogEnvelope.set(signEnvelope(docV2, "release-key-1", kp));
            clock.set(T0.plusSeconds(20));
            catalog.refresh();

            List<SessionCatalog.Item> withUpdate = catalog.list();
            assertEquals(new SessionCatalog.Item("cool-mod", "Cool Mod", "1.0.0", true, true, false),
                    withUpdate.get(0));
            // core-lib is pinned by installed cool-mod@1.0.0, so independent update must be false.
            assertEquals(new SessionCatalog.Item("core-lib", "Core Library", "1.0.0", true, false, false),
                    withUpdate.get(1));

            assertFalse(catalog.listings().get(2).offer().installable(), "trial only while core-lib v1 is installed");

            // A review page cannot silently follow an update in another window.
            var reviewed = catalog.listings().getFirst();
            assertEquals(sha256(libV1), catalog.prepare(reviewed).getFirst().sha256());
            var wrongDependency = new SessionCatalog.Listing(reviewed.item(), reviewed.offer(),
                    List.of(sha256(libV2), sha256(appV1)));
            assertThrows(IOException.class, () -> catalog.prepare(wrongDependency));

            // Update cool-mod to 2.0.0 -> replaces dep with core-lib@2.0.0.
            catalog.installOrUpdate("cool-mod");
            assertThrows(IOException.class, () -> catalog.prepare(reviewed));
            List<SessionPlan.Artifact> v2Artifacts = catalog.prepare(catalog.listings().getFirst());
            assertTrue(catalog.listings().get(2).offer().installable());
            assertEquals(sha256(libV2), v2Artifacts.get(0).sha256());
            assertEquals(sha256(appV2), v2Artifacts.get(1).sha256());

            // Rollback restores 1.0.0 + core-lib@1.0.0 atomically.
            catalog.rollback();
            List<SessionPlan.Artifact> rolledBack = catalog.prepare("cool-mod", false);
            assertEquals(sha256(libV1), rolledBack.get(0).sha256());
            assertEquals(sha256(appV1), rolledBack.get(1).sha256());

            // Uninstall removes cool-mod and prunes orphaned core-lib; rollback restores both.
            catalog.uninstall("cool-mod");
            assertFalse(catalog.list().get(0).installed());
            assertThrows(IOException.class, () -> catalog.prepare("cool-mod", false));

            catalog.rollback();
            assertEquals(sha256(appV1), catalog.prepare("cool-mod", false).get(1).sha256());
        }

        // Reopen with zero network: atomic signed cache restores remote items AND local installed mods.
        int countBeforeReopen = origin.requestCount.get();
        try (SessionCatalog reopened = SessionCatalog.openForTesting(
                appFiles, modsDir, config, origin, HOST_API, clock, System::nanoTime)) {
            assertEquals(countBeforeReopen, origin.requestCount.get());
            List<SessionCatalog.Item> items = reopened.list();
            assertEquals(3, items.size());
            assertTrue(items.get(0).installed());
            assertTrue(items.get(0).update());
            assertEquals(countBeforeReopen, origin.requestCount.get());
            try (var files = Files.walk(appFiles)) {
                Path cached = files.filter(path -> path.endsWith(app2.artifact().sha256() + ".jar"))
                        .findFirst().orElseThrow();
                for (byte[] damaged : List.of(new byte[appV2.length], new byte[1])) {
                    Files.write(cached, damaged);
                    assertArrayEquals(appV2, readAll(reopened.prepare("cool-mod", true).getLast()));
                    reopened.releaseTrial();
                    assertArrayEquals(damaged, Files.readAllBytes(cached), "trials leave the store untouched");
                }
            }
        }

        // Reopen in unconfigured mode: local installed mods still list and prepare cleanly.
        try (SessionCatalog unconfigured = SessionCatalog.openForTesting(
                appFiles, modsDir, null, null, HOST_API, clock, System::nanoTime)) {
            assertFalse(unconfigured.configured());
            List<SessionCatalog.Item> localOnly = unconfigured.list();
            assertEquals(2, localOnly.size());
            assertTrue(localOnly.get(0).installed());
            assertEquals(sha256(appV1), unconfigured.prepare("cool-mod", false).get(1).sha256());
            try (var files = Files.walk(appFiles)) {
                Files.delete(files.filter(path -> path.getFileName().toString().contains(dep1.artifact().sha256()))
                        .filter(Files::isRegularFile).findFirst().orElseThrow());
            }
            assertTrue(unconfigured.list().stream().allMatch(SessionCatalog.Item::unavailable));
        }
    }

    @Test
    void oneTimeTrialStagesHandlesUntilReleaseWithoutMutatingInstalledProfile(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogDistributionConfig config = distributionConfig(kp);
        FakeCatalogOrigin origin = new FakeCatalogOrigin();
        MutableClock clock = new MutableClock(T0);

        byte[] libBytes = "NOT-A-ZIP-trial-lib".getBytes(StandardCharsets.UTF_8);
        byte[] modBytes = "NOT-A-ZIP-trial-mod".getBytes(StandardCharsets.UTF_8);
        CatalogRelease dep = release("trial-lib", "1.0.0", ">=0.7.0 <0.8.0", libBytes, List.of());
        CatalogRelease mod = release("trial-mod", "1.0.0", ">=0.7.0 <0.8.0", modBytes, List.of(pin(dep)));
        origin.putAssetViaRedirect(dep, libBytes);
        origin.putAssetViaRedirect(mod, modBytes);

        ModCatalogDocument doc = new ModCatalogDocument(
                1, "trial-catalog", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(5)),
                List.of(
                        new CatalogPackage("trial-lib", "Trial Lib", "", List.of(dep)),
                        new CatalogPackage("trial-mod", "Trial Mod", "", List.of(mod))),
                List.of());
        origin.catalogEnvelope.set(signEnvelope(doc, "release-key-1", kp));

        Path appFiles = tmp.resolve("app-files");
        Path modsDir = tmp.resolve("mods");
        Files.createDirectories(modsDir);

        try (SessionCatalog catalog = SessionCatalog.openForTesting(
                appFiles, modsDir, config, origin, HOST_API, clock, System::nanoTime)) {
            catalog.refresh();
            List<SessionPlan.Artifact> trialArtifacts = catalog.prepare("trial-mod", true);
            assertEquals(2, trialArtifacts.size());
            assertTrue(trialArtifacts.stream().allMatch(pin -> Boolean.TRUE.equals(pin.expectedCode())));
            assertEquals(sha256(libBytes), trialArtifacts.get(0).sha256());
            assertEquals(sha256(modBytes), trialArtifacts.get(1).sha256());

            // Trial must never install into the active profile.
            assertFalse(catalog.canRollback());
            assertFalse(catalog.list().get(1).installed());

            // File handles remain valid until releaseTrial().
            assertArrayEquals(libBytes, readAll(trialArtifacts.get(0)));
            assertArrayEquals(modBytes, readAll(trialArtifacts.get(1)));
            // Reading a second time before releaseTrial still works on the pinned handle.
            assertArrayEquals(modBytes, readAll(trialArtifacts.get(1)));

            Path trialsDir = appFiles.resolve("isolated-packages").resolve("trials");
            assertEquals(1L, Files.list(trialsDir).count());

            catalog.releaseTrial();
            assertEquals(0L, Files.list(trialsDir).count());

            // After releaseTrial(), opening the released trial handles must fail closed.
            assertThrows(IOException.class, () -> readAll(trialArtifacts.get(0)));
            assertThrows(IOException.class, () -> readAll(trialArtifacts.get(1)));
            // Idempotent cleanup throws no checked exception.
            catalog.releaseTrial();
        }
    }

    @Test
    void enforcesApiIncompatibilityExactIdsExpiryTamperedCacheAndPersistentRevocations(@TempDir Path tmp)
            throws Exception {
        KeyPair kp = ephemeralEd25519();
        KeyPair untrustedKp = ephemeralEd25519();
        CatalogDistributionConfig config = distributionConfig(kp);
        FakeCatalogOrigin origin = new FakeCatalogOrigin();
        MutableClock clock = new MutableClock(T0);

        byte[] compatV1 = "NOT-A-ZIP-compat-v1".getBytes(StandardCharsets.UTF_8);
        byte[] compatV2 = "NOT-A-ZIP-compat-v2".getBytes(StandardCharsets.UTF_8);
        byte[] futureOnly = "NOT-A-ZIP-future-only".getBytes(StandardCharsets.UTF_8);
        byte[] badRevoked = "NOT-A-ZIP-bad-revoked".getBytes(StandardCharsets.UTF_8);

        CatalogRelease mod1 = release("hero-mod", "1.0.0", ">=0.7.0 <0.8.0", compatV1, List.of());
        CatalogRelease mod2Clean = release("hero-mod", "1.1.0", ">=0.7.0 <0.8.0", compatV2, List.of());
        CatalogRelease mod3Future = release("hero-mod", "2.0.0", ">=0.8.0 <0.9.0", futureOnly, List.of());
        CatalogRelease onlyFuture = release("next-api-mod", "1.0.0", ">=0.8.0 <0.9.0", futureOnly, List.of());
        CatalogRelease revokedRemote = release("bad-mod", "1.0.0", ">=0.7.0 <0.8.0", badRevoked, List.of());

        origin.putAssetViaRedirect(mod1, compatV1);
        origin.putAssetViaRedirect(mod2Clean, compatV2);
        origin.putAssetViaRedirect(mod3Future, futureOnly);
        origin.putAssetViaRedirect(onlyFuture, futureOnly);
        origin.putAssetViaRedirect(revokedRemote, badRevoked);

        ModCatalogDocument docV1 = new ModCatalogDocument(
                1, "sec-catalog", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(2)),
                List.of(
                        new CatalogPackage("hero-mod", "Hero Mod", "", List.of(mod1, mod3Future)),
                        new CatalogPackage("next-api-mod", "Next API Mod", "", List.of(onlyFuture)),
                        new CatalogPackage("bad-mod", "Bad Mod", "", List.of(revokedRemote))),
                List.of(new RevokedDigest(sha256(badRevoked), "Malicious package", T0.minusSeconds(30))));
        origin.catalogEnvelope.set(signEnvelope(docV1, "release-key-1", kp));

        Path appFiles = tmp.resolve("app-files");
        Path modsDir = tmp.resolve("mods");
        Files.createDirectories(modsDir);

        try (SessionCatalog catalog = SessionCatalog.openForTesting(
                appFiles, modsDir, config, origin, HOST_API, clock, System::nanoTime)) {
            catalog.refresh();

            // Incompatible-only package is excluded from available releases; hero-mod picks compatible 1.0.0;
            // revoked remote package is flagged revoked=true.
            List<SessionCatalog.Item> items = catalog.list();
            assertEquals(2, items.size());
            assertEquals(new SessionCatalog.Item("bad-mod", "Bad Mod", "1.0.0", false, false, true), items.get(0));
            assertEquals(new SessionCatalog.Item("hero-mod", "Hero Mod", "1.0.0", false, false, false), items.get(1));

            // Incompatible and revoked packages cannot be installed or trialed.
            assertThrows(IOException.class, () -> catalog.installOrUpdate("next-api-mod"));
            assertThrows(IOException.class, () -> catalog.prepare("next-api-mod", true));
            assertThrows(IOException.class, () -> catalog.installOrUpdate("bad-mod"));
            assertThrows(IOException.class, () -> catalog.prepare("bad-mod", true));

            // Exact ID matching rejects wrong case, traversal, prefixes, and unknown IDs.
            assertThrows(IOException.class, () -> catalog.installOrUpdate("Hero-Mod"));
            assertThrows(IOException.class, () -> catalog.installOrUpdate("../hero-mod"));
            assertThrows(IOException.class, () -> catalog.installOrUpdate("hero"));
            assertThrows(IOException.class, () -> catalog.uninstall("Hero-Mod"));
            assertThrows(IOException.class, () -> catalog.prepare("Hero-Mod", false));

            // Install compatible hero-mod@1.0.0 (2.0.0 is API-incompatible, so update remains false).
            catalog.installOrUpdate("hero-mod");
            SessionCatalog.Item installedHero = catalog.list().stream()
                    .filter(i -> i.id().equals("hero-mod")).findFirst().orElseThrow();
            assertEquals(new SessionCatalog.Item("hero-mod", "Hero Mod", "1.0.0", true, false, false), installedHero);

            // Bad signature on refresh is rejected without corrupting cached catalog.
            origin.catalogEnvelope.set(signEnvelope(docV1, "release-key-1", untrustedKp));
            assertThrows(IOException.class, catalog::refresh);

            // Publish v2 revoking hero-mod@1.0.0 and offering clean hero-mod@1.1.0.
            ModCatalogDocument docV2 = new ModCatalogDocument(
                    1, "sec-catalog", 2, T0.plusSeconds(10), T0.plus(Duration.ofDays(5)),
                    List.of(new CatalogPackage("hero-mod", "Hero Mod", "", List.of(mod1, mod2Clean, mod3Future))),
                    List.of(
                            new RevokedDigest(sha256(badRevoked), "Malicious package", T0.minusSeconds(30)),
                            new RevokedDigest(sha256(compatV1), "Compromised 1.0.0 release", T0.plusSeconds(5))));
            origin.catalogEnvelope.set(signEnvelope(docV2, "release-key-1", kp));
            clock.set(T0.plusSeconds(20));
            catalog.refresh();

            // Revoked installed version is flagged revoked=true, update=true (to clean 1.1.0), and cannot play!
            SessionCatalog.Item revokedHero = catalog.list().get(0);
            assertEquals(new SessionCatalog.Item("hero-mod", "Hero Mod", "1.0.0", true, true, true), revokedHero);
            assertThrows(IOException.class, () -> catalog.prepare("hero-mod", false));
            Path renamed = appFiles.resolve("another-name.jar");
            Files.write(renamed, compatV1);
            var local = SessionPlan.Artifact.local(renamed);
            assertThrows(IOException.class, () -> catalog.checkRevocations(List.of(local)));

            // Catalog rollback (replaying v1 after v2 watermark) is rejected!
            origin.catalogEnvelope.set(signEnvelope(docV1, "release-key-1", kp));
            assertThrows(IOException.class, catalog::refresh);

            // Update to clean 1.1.0 succeeds and plays cleanly.
            catalog.installOrUpdate("hero-mod");
            assertEquals(sha256(compatV2), catalog.prepare("hero-mod", false).get(0).sha256());

            // Persistent revocation blocks rolling back to revoked 1.0.0!
            assertThrows(IOException.class, catalog::rollback);

            // Advancing clock past catalog expiry drops remote availability while keeping local play working.
            clock.set(T0.plus(Duration.ofDays(6)));
            assertEquals(sha256(compatV2), catalog.prepare("hero-mod", false).get(0).sha256());
            assertThrows(IOException.class, () -> catalog.prepare("hero-mod", true));
        }

        // Tampering with local cached envelope on disk is ignored on reopen without breaking installed play.
        Path cacheFile = appFiles.resolve("isolated-packages").resolve("catalog-cache").resolve("catalog-envelope.json");
        assertTrue(Files.isRegularFile(cacheFile));
        Files.write(cacheFile, "{\"tampered\":true}".getBytes(StandardCharsets.UTF_8));
        clock.set(T0.plusSeconds(30));
        try (SessionCatalog afterTamper = SessionCatalog.openForTesting(
                appFiles, modsDir, config, origin, HOST_API, clock, System::nanoTime)) {
            List<SessionCatalog.Item> items = afterTamper.list();
            assertEquals(1, items.size());
            assertEquals("hero-mod", items.get(0).id());
            assertTrue(items.get(0).installed());
            assertEquals(sha256(compatV2), afterTamper.prepare("hero-mod", false).get(0).sha256());

            // Tampering with an installed blob on disk causes prepare(id, false) to fail closed.
            String digest = sha256(compatV2);
            Path blob = appFiles.resolve("isolated-packages")
                    .resolve("blobs")
                    .resolve(digest.substring(0, 2))
                    .resolve(digest + ".jar");
            byte[] corrupted = compatV2.clone();
            corrupted[0] ^= 0x5A;
            Files.write(blob, corrupted);
            assertThrows(IOException.class, () -> afterTamper.prepare("hero-mod", false));
        }
    }

    @Test
    void rejectsMismatchedDownloadDigestWithoutInstalling(@TempDir Path tmp) throws Exception {
        KeyPair kp = ephemeralEd25519();
        CatalogDistributionConfig config = distributionConfig(kp);
        FakeCatalogOrigin origin = new FakeCatalogOrigin();
        MutableClock clock = new MutableClock(T0);

        byte[] expectedBytes = "NOT-A-ZIP-honest-mod".getBytes(StandardCharsets.UTF_8);
        byte[] maliciousBytes = "NOT-A-ZIP-tamper-mod".getBytes(StandardCharsets.UTF_8);
        CatalogRelease rel = release("honest-mod", "1.0.0", ">=0.7.0 <0.8.0", expectedBytes, List.of());
        // Serve wrong bytes of identical length from the CDN.
        origin.putAssetViaRedirect(rel, maliciousBytes);

        ModCatalogDocument doc = new ModCatalogDocument(
                1, "integrity-catalog", 1, T0.minusSeconds(60), T0.plus(Duration.ofDays(5)),
                List.of(new CatalogPackage("honest-mod", "Honest Mod", "", List.of(rel))),
                List.of());
        origin.catalogEnvelope.set(signEnvelope(doc, "release-key-1", kp));

        Path appFiles = tmp.resolve("app-files");
        Path modsDir = tmp.resolve("mods");
        Files.createDirectories(modsDir);

        try (SessionCatalog catalog = SessionCatalog.openForTesting(
                appFiles, modsDir, config, origin, HOST_API, clock, System::nanoTime)) {
            catalog.refresh();
            assertThrows(IOException.class, () -> catalog.installOrUpdate("honest-mod"));
            assertThrows(IOException.class, () -> catalog.prepare("honest-mod", true));
            assertFalse(catalog.list().get(0).installed());
            assertFalse(catalog.canRollback());
        }
    }
}
