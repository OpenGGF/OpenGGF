package com.openggf.isolation.catalog;

import com.openggf.mods.marketplace.ArtifactDescriptor;
import com.openggf.mods.marketplace.CatalogTrustPolicy;
import com.openggf.mods.marketplace.Ed25519SignatureProvider;
import com.openggf.mods.marketplace.TrustedCatalogKey;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Distribution-supplied trusted catalog configuration loaded from the fixed classpath resource
 * {@value #RESOURCE_PATH}. No keys or endpoints are hardcoded in the engine; absence of the
 * resource leaves the remote catalog unconfigured while keeping local installed mods usable.
 */
final class CatalogDistributionConfig {
    static final String RESOURCE_PATH = "META-INF/openggf/isolated-catalog.properties";

    static final long MAX_SESSION_ARTIFACT_BYTES = 128L << 20;
    static final int DEFAULT_CONNECT_TIMEOUT_MS = 10_000;
    static final int DEFAULT_READ_TIMEOUT_MS = 15_000;
    static final int DEFAULT_CATALOG_TIMEOUT_MS = 30_000;
    static final int DEFAULT_ARTIFACT_TIMEOUT_MS = 120_000;
    static final int DEFAULT_MAX_REDIRECTS = 3;

    private static final int MAX_PROPERTIES_BYTES = 64 * 1024;
    private static final int MAX_KEYS = 32;
    private static final int MAX_ALLOWED_ORIGINS = 32;
    private static final int MIN_TIMEOUT_MS = 100;
    private static final int MAX_CONNECT_TIMEOUT_MS = 60_000;
    private static final int MAX_READ_TIMEOUT_MS = 120_000;
    private static final int MAX_CATALOG_TIMEOUT_MS = 120_000;
    private static final int MAX_ARTIFACT_TIMEOUT_MS = 600_000;
    private static final int HARD_MAX_REDIRECTS = 5;

    private static final String KEY_PREFIX = "catalog.key.";
    private static final Set<String> KNOWN_KEYS = Set.of(
            "catalog.url",
            "catalog.packageBaseUrl",
            "catalog.allowedOrigins",
            "catalog.signatureThreshold",
            "catalog.revokedKeyIds",
            "catalog.maxClockSkewSeconds",
            "catalog.maxValidityDays",
            "catalog.maxCatalogBytes",
            "catalog.maxArtifactBytes",
            "catalog.connectTimeoutMillis",
            "catalog.readTimeoutMillis",
            "catalog.catalogTimeoutMillis",
            "catalog.artifactTimeoutMillis",
            "catalog.maxRedirects");

    private static final Pattern STRICT_BASE64 = Pattern.compile("[A-Za-z0-9+/]+={0,2}");

    private final URI catalogUrl;
    private final URI packageBaseUrl;
    private final CatalogOriginPolicy originPolicy;
    private final CatalogTrustPolicy trustPolicy;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;
    private final Duration catalogTotalTimeout;
    private final Duration artifactTotalTimeout;
    private final int maxRedirects;

    private CatalogDistributionConfig(
            URI catalogUrl,
            URI packageBaseUrl,
            CatalogOriginPolicy originPolicy,
            CatalogTrustPolicy trustPolicy,
            int connectTimeoutMillis,
            int readTimeoutMillis,
            Duration catalogTotalTimeout,
            Duration artifactTotalTimeout,
            int maxRedirects) {
        this.catalogUrl = catalogUrl;
        this.packageBaseUrl = packageBaseUrl;
        this.originPolicy = originPolicy;
        this.trustPolicy = trustPolicy;
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.readTimeoutMillis = readTimeoutMillis;
        this.catalogTotalTimeout = catalogTotalTimeout;
        this.artifactTotalTimeout = artifactTotalTimeout;
        this.maxRedirects = maxRedirects;
    }

    static Optional<CatalogDistributionConfig> loadFromClasspath(ClassLoader classLoader) throws IOException {
        return loadFromClasspath(classLoader, Ed25519SignatureProvider.jdkDefault());
    }

    static Optional<CatalogDistributionConfig> loadFromClasspath(
            ClassLoader classLoader, Ed25519SignatureProvider signatures) throws IOException {
        ClassLoader loader = classLoader != null ? classLoader : CatalogDistributionConfig.class.getClassLoader();
        InputStream stream = loader != null
                ? loader.getResourceAsStream(RESOURCE_PATH)
                : ClassLoader.getSystemResourceAsStream(RESOURCE_PATH);
        if (stream == null) {
            return Optional.empty();
        }
        byte[] rawBytes;
        try (InputStream in = stream) {
            rawBytes = readBounded(in, MAX_PROPERTIES_BYTES);
        }
        Properties properties = new Properties();
        try (InputStreamReader reader = new InputStreamReader(
                new ByteArrayInputStream(rawBytes), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return Optional.of(parse(properties, signatures));
    }

    static CatalogDistributionConfig parse(Properties properties) throws IOException {
        return parse(properties, Ed25519SignatureProvider.jdkDefault());
    }

    private static CatalogDistributionConfig parse(
            Properties properties, Ed25519SignatureProvider signatures) throws IOException {
        Objects.requireNonNull(properties, "properties");
        for (String name : properties.stringPropertyNames()) {
            if (!KNOWN_KEYS.contains(name) && !name.startsWith(KEY_PREFIX)) {
                throw new IOException("Unknown isolated catalog configuration property: " + name);
            }
        }

        String rawCatalogUrl = trimmed(properties.getProperty("catalog.url"));
        if (rawCatalogUrl == null) {
            throw new IOException("Isolated catalog configuration requires catalog.url");
        }
        URI catalogUrl = CatalogOriginPolicy.parseHttpsUrl(rawCatalogUrl, "catalog.url");

        String rawBaseUrl = trimmed(properties.getProperty("catalog.packageBaseUrl"));
        URI packageBaseUrl;
        if (rawBaseUrl != null) {
            packageBaseUrl = normalizePackageBaseUrl(rawBaseUrl);
        } else {
            packageBaseUrl = deriveDefaultPackageBaseUrl(catalogUrl);
        }

        CatalogOriginPolicy.Origin catalogOrigin = CatalogOriginPolicy.originOf(catalogUrl);
        CatalogOriginPolicy.Origin baseOrigin = CatalogOriginPolicy.originOf(packageBaseUrl);

        Set<CatalogOriginPolicy.Origin> allowedOrigins = new LinkedHashSet<>();
        String rawAllowed = trimmed(properties.getProperty("catalog.allowedOrigins"));
        if (rawAllowed == null) {
            allowedOrigins.add(catalogOrigin);
        } else {
            for (String token : rawAllowed.split(",", -1)) {
                String entry = token.trim();
                if (entry.isEmpty()) {
                    throw new IOException("catalog.allowedOrigins contains an empty entry");
                }
                if (allowedOrigins.size() >= MAX_ALLOWED_ORIGINS) {
                    throw new IOException("catalog.allowedOrigins exceeds " + MAX_ALLOWED_ORIGINS + " entries");
                }
                allowedOrigins.add(CatalogOriginPolicy.parseOrigin(entry));
            }
        }
        if (!allowedOrigins.contains(catalogOrigin)) {
            throw new IOException("catalog.url origin " + catalogOrigin + " is not in catalog.allowedOrigins");
        }
        if (!allowedOrigins.contains(baseOrigin)) {
            throw new IOException("catalog.packageBaseUrl origin " + baseOrigin + " is not in catalog.allowedOrigins");
        }
        CatalogOriginPolicy originPolicy = new CatalogOriginPolicy(allowedOrigins);

        CatalogTrustPolicy.Builder policyBuilder = CatalogTrustPolicy.builder().signatureProvider(signatures);
        int keyCount = 0;
        for (String name : properties.stringPropertyNames()) {
            if (!name.startsWith(KEY_PREFIX)) {
                continue;
            }
            if (++keyCount > MAX_KEYS) {
                throw new IOException("Isolated catalog configuration exceeds " + MAX_KEYS + " pinned keys");
            }
            String keyId = name.substring(KEY_PREFIX.length());
            String encodedKey = trimmed(properties.getProperty(name));
            if (encodedKey == null) {
                throw new IOException("Empty Ed25519 public key for property: " + name);
            }
            policyBuilder.addTrustedKey(parseTrustedKey(keyId, encodedKey));
        }
        if (keyCount == 0) {
            throw new IOException("Isolated catalog configuration requires at least one catalog.key.<keyId>");
        }

        String rawRevoked = trimmed(properties.getProperty("catalog.revokedKeyIds"));
        if (rawRevoked != null) {
            for (String token : rawRevoked.split(",", -1)) {
                String keyId = token.trim();
                if (keyId.isEmpty()) {
                    throw new IOException("catalog.revokedKeyIds contains an empty entry");
                }
                try {
                    policyBuilder.revokeKeyId(keyId);
                } catch (IllegalArgumentException ex) {
                    throw new IOException("Invalid revoked keyId in catalog.revokedKeyIds: " + keyId, ex);
                }
            }
        }

        int threshold = parseInt(properties, "catalog.signatureThreshold", 1, 1, MAX_KEYS);
        long maxClockSkewSeconds = parseLong(
                properties, "catalog.maxClockSkewSeconds",
                CatalogTrustPolicy.DEFAULT_MAX_CLOCK_SKEW.getSeconds(),
                0L,
                CatalogTrustPolicy.HARD_MAX_CLOCK_SKEW.getSeconds());
        long maxValidityDays = parseLong(
                properties, "catalog.maxValidityDays",
                CatalogTrustPolicy.DEFAULT_MAX_VALIDITY_WINDOW.toDays(),
                1L,
                CatalogTrustPolicy.HARD_MAX_VALIDITY_WINDOW.toDays());
        int maxCatalogBytes = parseInt(
                properties, "catalog.maxCatalogBytes",
                CatalogTrustPolicy.DEFAULT_MAX_CATALOG_BYTES,
                1,
                CatalogTrustPolicy.DEFAULT_MAX_CATALOG_BYTES);
        long maxArtifactBytes = parseLong(
                properties, "catalog.maxArtifactBytes",
                MAX_SESSION_ARTIFACT_BYTES,
                1L,
                MAX_SESSION_ARTIFACT_BYTES);

        int connectTimeoutMs = parseInt(
                properties, "catalog.connectTimeoutMillis",
                DEFAULT_CONNECT_TIMEOUT_MS, MIN_TIMEOUT_MS, MAX_CONNECT_TIMEOUT_MS);
        int readTimeoutMs = parseInt(
                properties, "catalog.readTimeoutMillis",
                DEFAULT_READ_TIMEOUT_MS, MIN_TIMEOUT_MS, MAX_READ_TIMEOUT_MS);
        int catalogTimeoutMs = parseInt(
                properties, "catalog.catalogTimeoutMillis",
                DEFAULT_CATALOG_TIMEOUT_MS, MIN_TIMEOUT_MS, MAX_CATALOG_TIMEOUT_MS);
        int artifactTimeoutMs = parseInt(
                properties, "catalog.artifactTimeoutMillis",
                DEFAULT_ARTIFACT_TIMEOUT_MS, MIN_TIMEOUT_MS, MAX_ARTIFACT_TIMEOUT_MS);
        int maxRedirects = parseInt(
                properties, "catalog.maxRedirects",
                DEFAULT_MAX_REDIRECTS, 0, HARD_MAX_REDIRECTS);

        CatalogTrustPolicy trustPolicy;
        try {
            trustPolicy = policyBuilder
                    .signatureThreshold(threshold)
                    .maxClockSkew(Duration.ofSeconds(maxClockSkewSeconds))
                    .maxValidityWindow(Duration.ofDays(maxValidityDays))
                    .maxCatalogBytes(maxCatalogBytes)
                    .maxArtifactBytes(maxArtifactBytes)
                    .build();
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid catalog trust policy: " + ex.getMessage(), ex);
        }

        return new CatalogDistributionConfig(
                catalogUrl,
                packageBaseUrl,
                originPolicy,
                trustPolicy,
                connectTimeoutMs,
                readTimeoutMs,
                Duration.ofMillis(catalogTimeoutMs),
                Duration.ofMillis(artifactTimeoutMs),
                maxRedirects);
    }

    URI catalogUrl() {
        return catalogUrl;
    }

    URI packageBaseUrl() {
        return packageBaseUrl;
    }

    CatalogOriginPolicy originPolicy() {
        return originPolicy;
    }

    CatalogTrustPolicy trustPolicy() {
        return trustPolicy;
    }

    int maxCatalogBytes() {
        return trustPolicy.maxCatalogBytes();
    }

    long maxArtifactBytes() {
        return trustPolicy.maxArtifactBytes();
    }

    int connectTimeoutMillis() {
        return connectTimeoutMillis;
    }

    int readTimeoutMillis() {
        return readTimeoutMillis;
    }

    Duration catalogTotalTimeout() {
        return catalogTotalTimeout;
    }

    Duration artifactTotalTimeout() {
        return artifactTotalTimeout;
    }

    int maxRedirects() {
        return maxRedirects;
    }

    URI resolveDownloadUri(ArtifactDescriptor artifact) throws IOException {
        Objects.requireNonNull(artifact, "artifact");
        if (!artifact.downloadUri().isPresent()) {
            throw new IOException("Artifact " + artifact.fileName() + " does not specify a downloadUri");
        }
        String raw = artifact.downloadUri().get();
        if (raw.startsWith("https://")) {
            URI parsed = CatalogOriginPolicy.parseHttpsUrl(raw, "artifact.downloadUri");
            return originPolicy.validateUrl(parsed);
        }
        if (raw.startsWith("/") || raw.contains("://") || raw.contains(":")) {
            throw new IOException("Artifact downloadUri must be an https:// URL or relative path");
        }
        CatalogOriginPolicy.rejectDotPathSegments(raw, "artifact.downloadUri");
        URI relative;
        try {
            relative = new URI(raw);
        } catch (URISyntaxException ex) {
            throw new IOException("Malformed artifact downloadUri: " + ex.getMessage(), ex);
        }
        if (relative.isAbsolute() || relative.getRawAuthority() != null
                || relative.getRawFragment() != null || relative.getRawUserInfo() != null) {
            throw new IOException("Unsafe relative artifact downloadUri");
        }
        URI resolved = packageBaseUrl.resolve(relative);
        CatalogOriginPolicy.rejectDotPathSegments(resolved.getRawPath(), "artifact.downloadUri");
        if (resolved.getPath() != null) {
            CatalogOriginPolicy.rejectDotPathSegments(resolved.getPath(), "artifact.downloadUri");
        }
        return originPolicy.validateUrl(resolved);
    }

    private static URI normalizePackageBaseUrl(String raw) throws IOException {
        URI parsed = CatalogOriginPolicy.parseHttpsUrl(raw, "catalog.packageBaseUrl");
        if (parsed.getRawQuery() != null) {
            throw new IOException("catalog.packageBaseUrl must not contain a query string");
        }
        String path = parsed.getRawPath();
        if (!path.endsWith("/")) {
            try {
                parsed = new URI(parsed.getScheme(), parsed.getRawAuthority(), path + "/", null, null);
            } catch (URISyntaxException ex) {
                throw new IOException("Unable to normalize catalog.packageBaseUrl", ex);
            }
        }
        return parsed;
    }

    private static URI deriveDefaultPackageBaseUrl(URI catalogUrl) throws IOException {
        String path = catalogUrl.getRawPath();
        int slash = path.lastIndexOf('/');
        String parentPath = slash >= 0 ? path.substring(0, slash + 1) : "/";
        try {
            return new URI(catalogUrl.getScheme(), catalogUrl.getRawAuthority(), parentPath, null, null);
        } catch (URISyntaxException ex) {
            throw new IOException("Unable to derive package base URL from catalog.url", ex);
        }
    }

    private static TrustedCatalogKey parseTrustedKey(String keyId, String encoded) throws IOException {
        byte[] decoded = decodeStrictBase64(encoded, "catalog.key." + keyId, TrustedCatalogKey.SPKI_KEY_BYTES);
        try {
            if (decoded.length == TrustedCatalogKey.RAW_KEY_BYTES) {
                return TrustedCatalogKey.fromRawEd25519(keyId, decoded);
            }
            if (decoded.length == TrustedCatalogKey.SPKI_KEY_BYTES) {
                return TrustedCatalogKey.fromX509Spki(keyId, decoded);
            }
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid Ed25519 key for catalog.key." + keyId + ": " + ex.getMessage(), ex);
        }
        throw new IOException("Ed25519 public key for catalog.key." + keyId
                + " must decode to 32 raw bytes or 44 X.509 SPKI bytes");
    }

    private static byte[] decodeStrictBase64(String encoded, String label, int maxDecodedBytes) throws IOException {
        if (encoded.isEmpty() || (encoded.length() & 3) != 0 || !STRICT_BASE64.matcher(encoded).matches()) {
            throw new IOException(label + " must be canonical Base64");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException ex) {
            throw new IOException(label + " is not valid Base64", ex);
        }
        if (decoded.length > maxDecodedBytes) {
            throw new IOException(label + " exceeds maximum key length");
        }
        if (!Base64.getEncoder().encodeToString(decoded).equals(encoded)) {
            throw new IOException(label + " must be canonical Base64");
        }
        return decoded;
    }

    private static int parseInt(Properties props, String key, int defaultValue, int min, int max) throws IOException {
        String raw = trimmed(props.getProperty(key));
        if (raw == null) {
            return defaultValue;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new IOException(key + " must be an integer: " + raw, ex);
        }
        if (parsed < min || parsed > max) {
            throw new IOException(key + " must be between " + min + " and " + max);
        }
        return parsed;
    }

    private static long parseLong(Properties props, String key, long defaultValue, long min, long max)
            throws IOException {
        String raw = trimmed(props.getProperty(key));
        if (raw == null) {
            return defaultValue;
        }
        long parsed;
        try {
            parsed = Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            throw new IOException(key + " must be an integer: " + raw, ex);
        }
        if (parsed < min || parsed > max) {
            throw new IOException(key + " must be between " + min + " and " + max);
        }
        return parsed;
    }

    private static String trimmed(String value) {
        if (value == null) {
            return null;
        }
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }

    private static byte[] readBounded(InputStream input, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("Isolated catalog configuration exceeds " + maxBytes + " bytes");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
