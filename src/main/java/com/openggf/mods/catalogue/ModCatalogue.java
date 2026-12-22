package com.openggf.mods.catalogue;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;
import com.openggf.level.objects.HostObjectKeyRegistry;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The distribution index. A listing carries no local path, download URL, enablement or code trust.
 * The installed-mod catalogue is still built exclusively from the packages on the player's machine.
 */
public record ModCatalogue(int formatVersion, long revision, String expires,
                           List<Release> releases, List<String> revokedSha256) {
    public static final int FORMAT = 1;
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_RELEASES = 512;
    public static final long MAX_PACKAGE_BYTES = 32L * 1024 * 1024;
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final ObjectMapper JSON = mapper();

    public ModCatalogue {
        if (formatVersion != FORMAT) throw new IllegalArgumentException("Unsupported catalogue format");
        if (revision < 1 || revision > 9_007_199_254_740_991L)
            throw new IllegalArgumentException("Catalogue revision must be a positive JSON safe integer");
        if (!Instant.parse(expires).toString().equals(expires) || !Character.isDigit(expires.charAt(0)))
            throw new IllegalArgumentException("Catalogue expiry must use canonical UTC");
        releases = List.copyOf(releases);
        revokedSha256 = List.copyOf(revokedSha256);
        if (releases.size() > MAX_RELEASES || revokedSha256.size() > 4096)
            throw new IllegalArgumentException("Too many catalogue entries");

        var ids = new HashSet<String>();
        var hashes = new HashSet<String>();
        for (String hash : revokedSha256) {
            requireHash(hash);
            if (!hashes.add(hash)) throw new IllegalArgumentException("Duplicate revocation");
        }
        long bytes = 0;
        for (Release release : releases) {
            if (!ids.add(release.id())) throw new IllegalArgumentException("Duplicate catalogue id " + release.id());
            if (!hashes.add(release.sha256())) throw new IllegalArgumentException("Revoked or duplicate package " + release.id());
            bytes += release.size();
        }
        if (bytes > ModInputLimits.production().maxRepositoryValidationBytes())
            throw new IllegalArgumentException("Catalogue exceeds the repository byte budget");
    }

    public enum Kind { MUSIC, RESKIN, CAMPAIGN }

    public record Release(String id, String version, String name, List<String> authors, String description,
                          String baseGame, String engineApiRange, Kind kind, long size, String sha256) {
        public Release {
            ModKeySyntax.requireManifestId(id);
            if (HostObjectKeyRegistry.RESERVED_OWNER.equals(id))
                throw new IllegalArgumentException("Reserved catalogue id");
            SemanticVersion.parse(version);
            display(name, 192);
            authors = List.copyOf(authors);
            if (authors.isEmpty() || authors.size() > 32) throw new IllegalArgumentException("Invalid author count");
            authors.forEach(author -> display(author, 192));
            display(description, 4096);
            if (!StockGameCatalog.isStockCode(baseGame)) throw new IllegalArgumentException("Invalid base game");
            if (!VersionRange.parse(engineApiRange).toString().equals(engineApiRange))
                throw new IllegalArgumentException("Expected canonical engine API range");
            Objects.requireNonNull(kind, "kind");
            if (size <= 0 || size > MAX_PACKAGE_BYTES) throw new IllegalArgumentException("Invalid package size");
            requireHash(sha256);
        }

        public String fileName() { return sha256 + ".jar"; }
    }

    private static void requireHash(String value) {
        if (!HASH.matcher(value).matches()) throw new IllegalArgumentException("Invalid catalogue SHA-256");
    }

    private static void display(String value, int limit) {
        if (value.isBlank() || value.length() > limit || value.codePoints().anyMatch(c ->
                Character.getType(c) == Character.SURROGATE
                        || (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')))
            throw new IllegalArgumentException("Invalid catalogue display text");
    }

    public byte[] encode() throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(this);
        if (bytes.length > MAX_BYTES) throw new IOException("Catalogue exceeds the metadata byte limit");
        return bytes;
    }

    // Only the signature verifier accepts external bytes. Decode strictly as UTF-8, without encoding sniffing.
    static ModCatalogue decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("Catalogue exceeds the metadata byte limit");
        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        ModCatalogue catalogue = JSON.readValue(json, ModCatalogue.class);
        if (catalogue == null) throw new IOException("Missing catalogue");
        return catalogue;
    }

    private static ObjectMapper mapper() {
        JsonFactory factory = JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder().maxDocumentLength(MAX_BYTES)
                        .maxNestingDepth(5).maxTokenCount(50_000).maxNameLength(64)
                        .maxNumberLength(16).maxStringLength(4096).build()).build();
        ObjectMapper mapper = EngineMappers.jsonBuilder(factory)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                        DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                        DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                        DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS).build();
        mapper.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        return mapper;
    }
}
