package com.openggf.isolation.catalog;

import com.openggf.mods.marketplace.ArtifactDescriptor;
import com.openggf.mods.marketplace.IsolationMode;
import com.openggf.mods.marketplace.TrustedCatalogKey;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestCatalogTransportAndConfig {

    private static KeyPair ephemeralEd25519() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static Properties baseProperties(KeyPair kp) {
        TrustedCatalogKey key = TrustedCatalogKey.fromPublicKey("dist-2026", kp.getPublic());
        Properties props = new Properties();
        props.setProperty("catalog.url", "https://github.com/example-org/example-mods/releases/download/v1/catalog.signed.json");
        props.setProperty("catalog.allowedOrigins",
                "https://github.com, https://release-assets.githubusercontent.com");
        props.setProperty("catalog.key.dist-2026", Base64.getEncoder().encodeToString(key.rawPublicKey()));
        return props;
    }

    @Test
    void loadsAbsentAndPresentDistributionConfigFromClasspath() throws Exception {
        ClassLoader emptyLoader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                return null;
            }
        };
        assertFalse(CatalogDistributionConfig.loadFromClasspath(emptyLoader).isPresent());

        KeyPair kp1 = ephemeralEd25519();
        KeyPair kp2 = ephemeralEd25519();
        TrustedCatalogKey k1 = TrustedCatalogKey.fromPublicKey("key-raw", kp1.getPublic());
        TrustedCatalogKey k2 = TrustedCatalogKey.fromPublicKey("key-spki", kp2.getPublic());
        String configText = String.join("\n",
                "catalog.url=https://downloads.example.invalid/catalog/v1/catalog.signed.json",
                "catalog.packageBaseUrl=https://cdn.example.invalid/assets",
                "catalog.allowedOrigins=https://downloads.example.invalid,https://cdn.example.invalid,https://release-assets.githubusercontent.com",
                "catalog.key.key-raw=" + Base64.getEncoder().encodeToString(k1.rawPublicKey()),
                "catalog.key.key-spki=" + Base64.getEncoder().encodeToString(k2.x509SpkiPublicKey()),
                "catalog.signatureThreshold=2",
                "catalog.maxValidityDays=30",
                "catalog.maxClockSkewSeconds=120",
                "catalog.maxRedirects=2");

        ClassLoader configuredLoader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                if (CatalogDistributionConfig.RESOURCE_PATH.equals(name)) {
                    return new ByteArrayInputStream(configText.getBytes(StandardCharsets.UTF_8));
                }
                return null;
            }
        };

        Optional<CatalogDistributionConfig> loaded = CatalogDistributionConfig.loadFromClasspath(configuredLoader);
        assertTrue(loaded.isPresent());
        CatalogDistributionConfig cfg = loaded.get();
        assertEquals(URI.create("https://downloads.example.invalid/catalog/v1/catalog.signed.json"), cfg.catalogUrl());
        assertEquals(URI.create("https://cdn.example.invalid/assets/"), cfg.packageBaseUrl());
        assertEquals(2, cfg.trustPolicy().signatureThreshold());
        assertEquals(2, cfg.maxRedirects());

        ArtifactDescriptor rel = new ArtifactDescriptor(
                "demo-1.0.0.jar",
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                128,
                Optional.of("mods/demo-1.0.0.jar"),
                IsolationMode.ISOLATED_CODE);
        assertEquals(URI.create("https://cdn.example.invalid/assets/mods/demo-1.0.0.jar"),
                cfg.resolveDownloadUri(rel));
    }

    @Test
    void rejectsMalformedOrWeakenedDistributionConfig() throws Exception {
        KeyPair kp = ephemeralEd25519();

        // Unknown property fails closed.
        Properties unknownProp = baseProperties(kp);
        unknownProp.setProperty("catalog.allowedOrigns", "https://github.com");
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(unknownProp));

        // Plain HTTP catalog URL rejected.
        Properties httpUrl = baseProperties(kp);
        httpUrl.setProperty("catalog.url", "http://github.com/org/repo/catalog.signed.json");
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(httpUrl));

        // Wildcard origin rejected.
        Properties wildcard = baseProperties(kp);
        wildcard.setProperty("catalog.allowedOrigins", "https://*.githubusercontent.com");
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(wildcard));

        // Origin containing path or userinfo rejected.
        Properties pathOrigin = baseProperties(kp);
        pathOrigin.setProperty("catalog.allowedOrigins", "https://github.com/org");
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(pathOrigin));

        Properties userinfoOrigin = baseProperties(kp);
        userinfoOrigin.setProperty("catalog.allowedOrigins", "https://user:pass@github.com");
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(userinfoOrigin));

        // Missing keys rejected.
        Properties noKeys = baseProperties(kp);
        noKeys.remove("catalog.key.dist-2026");
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(noKeys));

        // Artifact cap above SessionPlan limit (128 MiB) rejected.
        Properties hugeArtifactCap = baseProperties(kp);
        hugeArtifactCap.setProperty("catalog.maxArtifactBytes",
                Long.toString(CatalogDistributionConfig.MAX_SESSION_ARTIFACT_BYTES + 1L));
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(hugeArtifactCap));

        // Catalog URL origin missing from allowedOrigins rejected.
        Properties missingOrigin = baseProperties(kp);
        missingOrigin.setProperty("catalog.allowedOrigins", "https://release-assets.githubusercontent.com");
        assertThrows(IOException.class, () -> CatalogDistributionConfig.parse(missingOrigin));
    }

    @Test
    void enforcesAllowedRedirectsRejectsOffOriginDowngradesLoopsAndBudgetViolations() throws Exception {
        KeyPair kp = ephemeralEd25519();
        Properties props = baseProperties(kp);
        props.setProperty("catalog.maxRedirects", "2");
        CatalogDistributionConfig cfg = CatalogDistributionConfig.parse(props);

        URI githubAsset = URI.create("https://github.com/example-org/example-mods/releases/download/v1/mod.jar");
        URI cdnAsset = URI.create("https://release-assets.githubusercontent.com/github-production-release-asset/123?sig=ok");
        byte[] payload = "verified-opaque-mod-bytes".getBytes(StandardCharsets.UTF_8);

        // 1. Valid GitHub Releases -> release-assets.githubusercontent.com redirect succeeds.
        List<URI> visited = new ArrayList<>();
        TrustedHttpsClient.HopClient redirectHop = (uri, connectMs, readMs) -> {
            visited.add(uri);
            if (uri.equals(githubAsset)) {
                return new TrustedHttpsClient.HopResponse(302, cdnAsset.toString(), 0L, null, () -> {});
            }
            if (uri.equals(cdnAsset)) {
                return new TrustedHttpsClient.HopResponse(
                        200, null, payload.length, new ByteArrayInputStream(payload), () -> {});
            }
            throw new IOException("Unexpected URI: " + uri);
        };
        TrustedHttpsClient client = new TrustedHttpsClient(cfg, redirectHop, System::nanoTime);
        assertArrayEquals(payload, client.fetchBytes(githubAsset, 1024, Duration.ofSeconds(5)));
        assertEquals(List.of(githubAsset, cdnAsset), visited);

        // 2. Redirect to off-allowlist host is rejected before contacting that host.
        AtomicBoolean evilContacted = new AtomicBoolean();
        TrustedHttpsClient offAllowlist = new TrustedHttpsClient(cfg, (uri, c, r) -> {
            if ("evil.example".equalsIgnoreCase(uri.getHost())) {
                evilContacted.set(true);
            }
            return new TrustedHttpsClient.HopResponse(
                    302, "https://evil.example/payload.jar", 0L, null, () -> {});
        }, System::nanoTime);
        assertThrows(IOException.class, () -> offAllowlist.fetchBytes(githubAsset, 1024, Duration.ofSeconds(5)));
        assertFalse(evilContacted.get());

        // 3. HTTP protocol downgrade redirect is rejected.
        TrustedHttpsClient downgrade = new TrustedHttpsClient(cfg, (uri, c, r) ->
                new TrustedHttpsClient.HopResponse(
                        302, "http://release-assets.githubusercontent.com/mod.jar", 0L, null, () -> {}),
                System::nanoTime);
        assertThrows(IOException.class, () -> downgrade.fetchBytes(githubAsset, 1024, Duration.ofSeconds(5)));

        // 4. Redirect with embedded credentials is rejected.
        TrustedHttpsClient userinfoRedirect = new TrustedHttpsClient(cfg, (uri, c, r) ->
                new TrustedHttpsClient.HopResponse(
                        302, "https://token:secret@release-assets.githubusercontent.com/mod.jar", 0L, null, () -> {}),
                System::nanoTime);
        assertThrows(IOException.class, () -> userinfoRedirect.fetchBytes(githubAsset, 1024, Duration.ofSeconds(5)));

        // 5. Redirect loop exceeding maxRedirects is rejected.
        TrustedHttpsClient loop = new TrustedHttpsClient(cfg, (uri, c, r) ->
                new TrustedHttpsClient.HopResponse(302, cdnAsset.toString(), 0L, null, () -> {}),
                System::nanoTime);
        assertThrows(IOException.class, () -> loop.fetchBytes(githubAsset, 1024, Duration.ofSeconds(5)));

        // 6. Oversized Content-Length is rejected before reading stream.
        AtomicBoolean bodyRead = new AtomicBoolean();
        TrustedHttpsClient oversizedHeader = new TrustedHttpsClient(cfg, (uri, c, r) ->
                new TrustedHttpsClient.HopResponse(200, null, 2048L, new InputStream() {
                    @Override
                    public int read() {
                        bodyRead.set(true);
                        return 0;
                    }
                }, () -> {}),
                System::nanoTime);
        assertThrows(IOException.class, () -> oversizedHeader.fetchBytes(githubAsset, 1024, Duration.ofSeconds(5)));
        assertFalse(bodyRead.get());

        // 7. Chunked stream without Content-Length exceeding maxBytes is aborted immediately.
        TrustedHttpsClient oversizedStream = new TrustedHttpsClient(cfg, (uri, c, r) ->
                new TrustedHttpsClient.HopResponse(
                        200, null, -1L, new ByteArrayInputStream(new byte[1025]), () -> {}),
                System::nanoTime);
        assertThrows(IOException.class, () -> oversizedStream.fetchBytes(githubAsset, 1024, Duration.ofSeconds(5)));

        // 8. Wall-clock timeout is enforced deterministically via nanoClock.
        AtomicLong fakeNano = new AtomicLong(1_000_000_000L);
        TrustedHttpsClient slowStream = new TrustedHttpsClient(cfg, (uri, c, r) ->
                new TrustedHttpsClient.HopResponse(200, null, -1L, new InputStream() {
                    @Override
                    public int read() {
                        fakeNano.addAndGet(Duration.ofSeconds(2).toNanos());
                        return 'x';
                    }

                    @Override
                    public int read(byte[] b, int off, int len) {
                        fakeNano.addAndGet(Duration.ofSeconds(2).toNanos());
                        b[off] = 'x';
                        return 1;
                    }
                }, () -> {}),
                fakeNano::get);
        assertThrows(IOException.class, () -> slowStream.fetchBytes(githubAsset, 1024, Duration.ofSeconds(1)));
    }
}
