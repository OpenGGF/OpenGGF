package com.openggf.mods.marketplace;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable signed catalog document containing package releases, immutable dependency pins,
 * catalog monotonic version/expiry metadata, and SHA-256 digest revocations.
 */
public record ModCatalogDocument(
        int formatVersion,
        String catalogId,
        long catalogVersion,
        Instant publishedAt,
        Instant expiresAt,
        List<CatalogPackage> packages,
        List<RevokedDigest> revocations) {

    public static final int FORMAT_VERSION = 1;
    public static final int MAX_PACKAGES = 2048;
    public static final int MAX_REVOCATIONS = 4096;

    private static final Set<String> ROOT_FIELDS = Set.of(
            "formatVersion", "catalogId", "catalogVersion", "publishedAt", "expiresAt",
            "packages", "revocations");
    private static final Set<String> PACKAGE_FIELDS = Set.of(
            "modId", "displayName", "summary", "releases");
    private static final Set<String> RELEASE_FIELDS = Set.of(
            "version", "modApiRange", "artifact", "dependencies");
    private static final Set<String> ARTIFACT_FIELDS = Set.of(
            "fileName", "sha256", "sizeBytes", "downloadUri", "isolationMode");
    private static final Set<String> DEPENDENCY_FIELDS = Set.of(
            "modId", "version", "sha256", "sizeBytes");
    private static final Set<String> REVOCATION_FIELDS = Set.of(
            "sha256", "reason", "revokedAt");

    public ModCatalogDocument {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported catalog formatVersion: " + formatVersion);
        }
        catalogId = MarketplaceSyntax.requireCatalogId(catalogId);
        if (catalogVersion < 1) {
            throw new IllegalArgumentException("catalogVersion must be >= 1");
        }
        publishedAt = Objects.requireNonNull(publishedAt, "publishedAt");
        expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(publishedAt)) {
            throw new IllegalArgumentException("Catalog expiresAt must be strictly after publishedAt");
        }
        Objects.requireNonNull(packages, "packages");
        if (packages.size() > MAX_PACKAGES) {
            throw new IllegalArgumentException("Catalog exceeds " + MAX_PACKAGES + " packages");
        }
        List<CatalogPackage> sortedPackages = new ArrayList<>(packages.size());
        Set<String> seenModIds = new HashSet<>();
        for (CatalogPackage pkg : packages) {
            Objects.requireNonNull(pkg, "package");
            if (!seenModIds.add(pkg.modId())) {
                throw new IllegalArgumentException("Duplicate catalog package modId: " + pkg.modId());
            }
            sortedPackages.add(pkg);
        }
        sortedPackages.sort(Comparator.comparing(CatalogPackage::modId));
        packages = List.copyOf(sortedPackages);

        Objects.requireNonNull(revocations, "revocations");
        if (revocations.size() > MAX_REVOCATIONS) {
            throw new IllegalArgumentException("Catalog exceeds " + MAX_REVOCATIONS + " revocations");
        }
        List<RevokedDigest> sortedRevocations = new ArrayList<>(revocations.size());
        Set<String> seenDigests = new HashSet<>();
        for (RevokedDigest revocation : revocations) {
            Objects.requireNonNull(revocation, "revocation");
            if (!seenDigests.add(revocation.sha256())) {
                throw new IllegalArgumentException("Duplicate revoked digest in catalog: " + revocation.sha256());
            }
            sortedRevocations.add(revocation);
        }
        sortedRevocations.sort(Comparator.comparing(RevokedDigest::sha256));
        revocations = List.copyOf(sortedRevocations);
    }

    public Optional<CatalogPackage> findPackage(String modId) {
        Objects.requireNonNull(modId, "modId");
        for (CatalogPackage pkg : packages) {
            if (pkg.modId().equals(modId)) {
                return Optional.of(pkg);
            }
        }
        return Optional.empty();
    }

    public Optional<CatalogRelease> findRelease(String modId, SemanticVersion version) {
        return findPackage(modId).flatMap(pkg -> pkg.findRelease(version));
    }

    public boolean isDigestRevoked(String sha256) {
        Objects.requireNonNull(sha256, "sha256");
        for (RevokedDigest revocation : revocations) {
            if (MarketplaceSyntax.sha256Equals(revocation.sha256(), sha256)) {
                return true;
            }
        }
        return false;
    }

    public Set<String> revokedDigestSet() {
        Set<String> set = new HashSet<>(revocations.size());
        for (RevokedDigest revocation : revocations) {
            set.add(revocation.sha256());
        }
        return Set.copyOf(set);
    }

    /**
     * Strict bounded JSON parser rejecting duplicate keys, unknown fields, out-of-range artifact
     * sizes, and trailing content.
     */
    public static ModCatalogDocument parse(byte[] payloadBytes, int maxPayloadBytes, long maxArtifactBytes)
            throws PackageIntegrityException {
        Objects.requireNonNull(payloadBytes, "payloadBytes");
        if (payloadBytes.length == 0) {
            throw invalidMetadata("Catalog payload is empty");
        }
        if (payloadBytes.length > maxPayloadBytes) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Catalog payload exceeds maximum byte limit (" + maxPayloadBytes + ")");
        }
        JsonFactory factory = JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(16)
                        .maxDocumentLength(maxPayloadBytes)
                        .maxStringLength(1024)
                        .maxNameLength(64)
                        .maxNumberLength(20)
                        .maxTokenCount(200_000)
                        .build())
                .build();
        try (JsonParser parser = factory.createParser(payloadBytes)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT, "Catalog root must be a JSON object");
            Integer formatVersion = null;
            String catalogId = null;
            Long catalogVersion = null;
            Instant publishedAt = null;
            Instant expiresAt = null;
            List<CatalogPackage> packages = null;
            List<RevokedDigest> revocations = null;
            Set<String> seen = new HashSet<>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                if (!ROOT_FIELDS.contains(field) || !seen.add(field)) {
                    throw invalidMetadata("Unexpected or duplicate catalog field: " + field);
                }
                JsonToken token = parser.nextToken();
                switch (field) {
                    case "formatVersion" -> {
                        expect(token, JsonToken.VALUE_NUMBER_INT, "catalog.formatVersion must be an integer");
                        formatVersion = parser.getIntValue();
                    }
                    case "catalogId" -> {
                        expect(token, JsonToken.VALUE_STRING, "catalog.catalogId must be a string");
                        catalogId = parser.getText();
                    }
                    case "catalogVersion" -> {
                        expect(token, JsonToken.VALUE_NUMBER_INT, "catalog.catalogVersion must be an integer");
                        catalogVersion = parser.getLongValue();
                    }
                    case "publishedAt" -> {
                        expect(token, JsonToken.VALUE_STRING, "catalog.publishedAt must be a UTC ISO-8601 string");
                        publishedAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "publishedAt");
                    }
                    case "expiresAt" -> {
                        expect(token, JsonToken.VALUE_STRING, "catalog.expiresAt must be a UTC ISO-8601 string");
                        expiresAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "expiresAt");
                    }
                    case "packages" -> {
                        expect(token, JsonToken.START_ARRAY, "catalog.packages must be an array");
                        packages = new ArrayList<>();
                        while (parser.nextToken() == JsonToken.START_OBJECT) {
                            if (packages.size() >= MAX_PACKAGES) {
                                throw invalidMetadata("Catalog exceeds " + MAX_PACKAGES + " packages");
                            }
                            packages.add(parsePackage(parser, maxArtifactBytes));
                        }
                        expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of packages array");
                    }
                    case "revocations" -> {
                        expect(token, JsonToken.START_ARRAY, "catalog.revocations must be an array");
                        revocations = new ArrayList<>();
                        while (parser.nextToken() == JsonToken.START_OBJECT) {
                            if (revocations.size() >= MAX_REVOCATIONS) {
                                throw invalidMetadata("Catalog exceeds " + MAX_REVOCATIONS + " revocations");
                            }
                            revocations.add(parseRevocation(parser));
                        }
                        expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of revocations array");
                    }
                    default -> throw invalidMetadata("Unexpected catalog field: " + field);
                }
            }
            expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of catalog object");
            if (parser.nextToken() != null) {
                throw invalidMetadata("Trailing content after catalog document");
            }
            if (formatVersion == null || catalogId == null || catalogVersion == null
                    || publishedAt == null || expiresAt == null || packages == null || revocations == null) {
                throw invalidMetadata("Catalog document is missing one or more required root fields");
            }
            return new ModCatalogDocument(
                    formatVersion, catalogId, catalogVersion, publishedAt, expiresAt, packages, revocations);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.INVALID_METADATA,
                    ex.getMessage() == null ? "Invalid catalog metadata" : ex.getMessage(), ex);
        } catch (IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.INVALID_METADATA,
                    "Catalog document is not valid JSON: " + ex.getMessage(), ex);
        }
    }

    private static CatalogPackage parsePackage(JsonParser parser, long maxArtifactBytes)
            throws IOException, PackageIntegrityException {
        String modId = null;
        String displayName = null;
        String summary = "";
        List<ParsedRelease> releases = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!PACKAGE_FIELDS.contains(field) || !seen.add(field)) {
                throw invalidMetadata("Unexpected or duplicate package field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "modId" -> {
                    expect(token, JsonToken.VALUE_STRING, "package.modId must be a string");
                    modId = parser.getText();
                }
                case "displayName" -> {
                    expect(token, JsonToken.VALUE_STRING, "package.displayName must be a string");
                    displayName = parser.getText();
                }
                case "summary" -> {
                    expect(token, JsonToken.VALUE_STRING, "package.summary must be a string");
                    summary = parser.getText();
                }
                case "releases" -> {
                    expect(token, JsonToken.START_ARRAY, "package.releases must be an array");
                    releases = new ArrayList<>();
                    // Defer modId binding until after loop so field order inside package object does not matter.
                    while (parser.nextToken() == JsonToken.START_OBJECT) {
                        if (releases.size() >= CatalogPackage.MAX_RELEASES_PER_PACKAGE) {
                            throw invalidMetadata("Catalog package exceeds maximum releases");
                        }
                        releases.add(parseReleaseFields(parser, maxArtifactBytes));
                    }
                    expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of releases array");
                }
                default -> throw invalidMetadata("Unexpected package field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of package object");
        if (modId == null || displayName == null || releases == null) {
            throw invalidMetadata("Catalog package requires modId, displayName, and releases");
        }
        List<CatalogRelease> bound = new ArrayList<>(releases.size());
        for (ParsedRelease release : releases) {
            bound.add(new CatalogRelease(
                    modId, release.version(), release.modApiRange(),
                    release.artifact(), release.dependencies()));
        }
        return new CatalogPackage(modId, displayName, summary, bound);
    }

    private record ParsedRelease(
            SemanticVersion version,
            VersionRange modApiRange,
            ArtifactDescriptor artifact,
            List<PinnedDependency> dependencies) {
    }

    private static ParsedRelease parseReleaseFields(JsonParser parser, long maxArtifactBytes)
            throws IOException, PackageIntegrityException {
        SemanticVersion version = null;
        VersionRange modApiRange = null;
        ArtifactDescriptor artifact = null;
        List<PinnedDependency> dependencies = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!RELEASE_FIELDS.contains(field) || !seen.add(field)) {
                throw invalidMetadata("Unexpected or duplicate release field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "version" -> {
                    expect(token, JsonToken.VALUE_STRING, "release.version must be a string");
                    version = SemanticVersion.parse(parser.getText());
                }
                case "modApiRange" -> {
                    expect(token, JsonToken.VALUE_STRING, "release.modApiRange must be a string");
                    modApiRange = VersionRange.parse(parser.getText());
                }
                case "artifact" -> {
                    expect(token, JsonToken.START_OBJECT, "release.artifact must be an object");
                    artifact = parseArtifact(parser, maxArtifactBytes);
                }
                case "dependencies" -> {
                    expect(token, JsonToken.START_ARRAY, "release.dependencies must be an array");
                    dependencies = new ArrayList<>();
                    while (parser.nextToken() == JsonToken.START_OBJECT) {
                        if (dependencies.size() >= CatalogRelease.MAX_DEPENDENCIES) {
                            throw invalidMetadata("Release exceeds maximum dependencies");
                        }
                        dependencies.add(parseDependency(parser, maxArtifactBytes));
                    }
                    expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of dependencies array");
                }
                default -> throw invalidMetadata("Unexpected release field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of release object");
        if (version == null || modApiRange == null || artifact == null || dependencies == null) {
            throw invalidMetadata("Catalog release requires version, modApiRange, artifact, and dependencies");
        }
        return new ParsedRelease(version, modApiRange, artifact, dependencies);
    }

    private static ArtifactDescriptor parseArtifact(JsonParser parser, long maxArtifactBytes)
            throws IOException, PackageIntegrityException {
        String fileName = null;
        String sha256 = null;
        Long sizeBytes = null;
        String downloadUri = null;
        IsolationMode isolationMode = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!ARTIFACT_FIELDS.contains(field) || !seen.add(field)) {
                throw invalidMetadata("Unexpected or duplicate artifact field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "fileName" -> {
                    expect(token, JsonToken.VALUE_STRING, "artifact.fileName must be a string");
                    fileName = parser.getText();
                }
                case "sha256" -> {
                    expect(token, JsonToken.VALUE_STRING, "artifact.sha256 must be a string");
                    sha256 = parser.getText();
                }
                case "sizeBytes" -> {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "artifact.sizeBytes must be an integer");
                    sizeBytes = parser.getLongValue();
                }
                case "downloadUri" -> {
                    expect(token, JsonToken.VALUE_STRING, "artifact.downloadUri must be a string");
                    downloadUri = parser.getText();
                }
                case "isolationMode" -> {
                    expect(token, JsonToken.VALUE_STRING, "artifact.isolationMode must be a string");
                    isolationMode = IsolationMode.parse(parser.getText());
                }
                default -> throw invalidMetadata("Unexpected artifact field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of artifact object");
        if (fileName == null || sha256 == null || sizeBytes == null || isolationMode == null) {
            throw invalidMetadata("Artifact requires fileName, sha256, sizeBytes, and isolationMode");
        }
        if (sizeBytes <= 0 || sizeBytes > maxArtifactBytes) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Artifact sizeBytes (" + sizeBytes + ") exceeds policy limit (" + maxArtifactBytes + ")");
        }
        return new ArtifactDescriptor(fileName, sha256, sizeBytes, Optional.ofNullable(downloadUri), isolationMode);
    }

    private static PinnedDependency parseDependency(JsonParser parser, long maxArtifactBytes)
            throws IOException, PackageIntegrityException {
        String modId = null;
        SemanticVersion version = null;
        String sha256 = null;
        Long sizeBytes = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!DEPENDENCY_FIELDS.contains(field) || !seen.add(field)) {
                throw invalidMetadata("Unexpected or duplicate dependency field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "modId" -> {
                    expect(token, JsonToken.VALUE_STRING, "dependency.modId must be a string");
                    modId = parser.getText();
                }
                case "version" -> {
                    expect(token, JsonToken.VALUE_STRING, "dependency.version must be a string");
                    version = SemanticVersion.parse(parser.getText());
                }
                case "sha256" -> {
                    expect(token, JsonToken.VALUE_STRING, "dependency.sha256 must be a string");
                    sha256 = parser.getText();
                }
                case "sizeBytes" -> {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "dependency.sizeBytes must be an integer");
                    sizeBytes = parser.getLongValue();
                }
                default -> throw invalidMetadata("Unexpected dependency field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of dependency object");
        if (modId == null || version == null || sha256 == null || sizeBytes == null) {
            throw invalidMetadata("Pinned dependency requires modId, version, sha256, and sizeBytes");
        }
        if (sizeBytes <= 0 || sizeBytes > maxArtifactBytes) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.PAYLOAD_TOO_LARGE,
                    "Pinned dependency sizeBytes exceeds policy limit");
        }
        return new PinnedDependency(modId, version, sha256, sizeBytes);
    }

    private static RevokedDigest parseRevocation(JsonParser parser) throws IOException, PackageIntegrityException {
        String sha256 = null;
        String reason = null;
        Instant revokedAt = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!REVOCATION_FIELDS.contains(field) || !seen.add(field)) {
                throw invalidMetadata("Unexpected or duplicate revocation field: " + field);
            }
            JsonToken token = parser.nextToken();
            expect(token, JsonToken.VALUE_STRING, "revocation." + field + " must be a string");
            switch (field) {
                case "sha256" -> sha256 = parser.getText();
                case "reason" -> reason = parser.getText();
                case "revokedAt" -> revokedAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "revokedAt");
                default -> throw invalidMetadata("Unexpected revocation field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of revocation object");
        if (sha256 == null || reason == null || revokedAt == null) {
            throw invalidMetadata("Revocation entry requires sha256, reason, and revokedAt");
        }
        return new RevokedDigest(sha256, reason, revokedAt);
    }

    /** Deterministic UTF-8 JSON serialization suitable for offline signing and round-trip tests. */
    public byte[] toJson() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JsonGenerator gen = new JsonFactory().createGenerator(out)) {
            gen.useDefaultPrettyPrinter();
            gen.writeStartObject();
            gen.writeNumberField("formatVersion", formatVersion);
            gen.writeStringField("catalogId", catalogId);
            gen.writeNumberField("catalogVersion", catalogVersion);
            gen.writeStringField("publishedAt", publishedAt.toString());
            gen.writeStringField("expiresAt", expiresAt.toString());
            gen.writeArrayFieldStart("packages");
            for (CatalogPackage pkg : packages) {
                gen.writeStartObject();
                gen.writeStringField("modId", pkg.modId());
                gen.writeStringField("displayName", pkg.displayName());
                if (!pkg.summary().isEmpty()) {
                    gen.writeStringField("summary", pkg.summary());
                }
                gen.writeArrayFieldStart("releases");
                for (CatalogRelease release : pkg.releases()) {
                    gen.writeStartObject();
                    gen.writeStringField("version", release.version().toString());
                    gen.writeStringField("modApiRange", release.modApiRange().toString());
                    gen.writeObjectFieldStart("artifact");
                    gen.writeStringField("fileName", release.artifact().fileName());
                    gen.writeStringField("sha256", release.artifact().sha256());
                    gen.writeNumberField("sizeBytes", release.artifact().sizeBytes());
                    if (release.artifact().downloadUri().isPresent()) {
                        gen.writeStringField("downloadUri", release.artifact().downloadUri().get());
                    }
                    gen.writeStringField("isolationMode", release.artifact().isolationMode().name());
                    gen.writeEndObject();
                    gen.writeArrayFieldStart("dependencies");
                    for (PinnedDependency dep : release.dependencies()) {
                        gen.writeStartObject();
                        gen.writeStringField("modId", dep.modId());
                        gen.writeStringField("version", dep.version().toString());
                        gen.writeStringField("sha256", dep.sha256());
                        gen.writeNumberField("sizeBytes", dep.sizeBytes());
                        gen.writeEndObject();
                    }
                    gen.writeEndArray();
                    gen.writeEndObject();
                }
                gen.writeEndArray();
                gen.writeEndObject();
            }
            gen.writeEndArray();
            gen.writeArrayFieldStart("revocations");
            for (RevokedDigest revocation : revocations) {
                gen.writeStartObject();
                gen.writeStringField("sha256", revocation.sha256());
                gen.writeStringField("reason", revocation.reason());
                gen.writeStringField("revokedAt", revocation.revokedAt().toString());
                gen.writeEndObject();
            }
            gen.writeEndArray();
            gen.writeEndObject();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        out.write('\n');
        return out.toByteArray();
    }

    /**
     * Validates that every declared pinned dependency resolves to an existing catalog release with
     * matching SHA-256 and exact length, and that no release has cyclic or conflicting transitive
     * dependencies.
     */
    void validateDependencyIntegrity() throws PackageIntegrityException {
        Map<String, Map<SemanticVersion, CatalogRelease>> index = new HashMap<>();
        for (CatalogPackage pkg : packages) {
            Map<SemanticVersion, CatalogRelease> byVersion = new HashMap<>();
            for (CatalogRelease release : pkg.releases()) {
                byVersion.put(release.version(), release);
            }
            index.put(pkg.modId(), byVersion);
        }
        for (CatalogPackage pkg : packages) {
            for (CatalogRelease release : pkg.releases()) {
                resolveClosureInternal(release, index);
            }
        }
    }

    List<CatalogRelease> resolveClosure(CatalogRelease root) throws PackageIntegrityException {
        Map<String, Map<SemanticVersion, CatalogRelease>> index = new HashMap<>();
        for (CatalogPackage pkg : packages) {
            Map<SemanticVersion, CatalogRelease> byVersion = new HashMap<>();
            for (CatalogRelease release : pkg.releases()) {
                byVersion.put(release.version(), release);
            }
            index.put(pkg.modId(), byVersion);
        }
        return resolveClosureInternal(root, index);
    }

    private static List<CatalogRelease> resolveClosureInternal(
            CatalogRelease root,
            Map<String, Map<SemanticVersion, CatalogRelease>> index) throws PackageIntegrityException {
        List<CatalogRelease> ordered = new ArrayList<>();
        Map<String, CatalogRelease> selectedByModId = new HashMap<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        dfsResolve(root, index, visiting, visited, selectedByModId, ordered, 0);
        return List.copyOf(ordered);
    }

    private static void dfsResolve(
            CatalogRelease current,
            Map<String, Map<SemanticVersion, CatalogRelease>> index,
            Set<String> visiting,
            Set<String> visited,
            Map<String, CatalogRelease> selectedByModId,
            List<CatalogRelease> ordered,
            int depth) throws PackageIntegrityException {
        if (depth > 32) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                    "Dependency graph exceeds maximum depth (32) at " + current.modId());
        }
        CatalogRelease existing = selectedByModId.get(current.modId());
        if (existing != null) {
            if (!existing.version().equals(current.version())
                    || existing.artifact().sizeBytes() != current.artifact().sizeBytes()
                    || !MarketplaceSyntax.sha256Equals(existing.artifact().sha256(), current.artifact().sha256())) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                        "Conflicting transitive dependency versions for " + current.modId()
                                + ": " + existing.version() + " vs " + current.version());
            }
        } else {
            selectedByModId.put(current.modId(), current);
        }
        if (visited.contains(current.modId())) {
            return;
        }
        if (!visiting.add(current.modId())) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                    "Cyclic dependency detected involving " + current.modId());
        }
        for (PinnedDependency dep : current.dependencies()) {
            Map<SemanticVersion, CatalogRelease> versions = index.get(dep.modId());
            CatalogRelease target = versions == null ? null : versions.get(dep.version());
            if (target == null) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                        "Release " + current.modId() + "@" + current.version()
                                + " depends on missing release " + dep.modId() + "@" + dep.version());
            }
            if (!dep.matchesRelease(target)) {
                throw new PackageIntegrityException(
                        PackageIntegrityException.ErrorCode.DEPENDENCY_MISMATCH,
                        "Pinned dependency digest/size mismatch from " + current.modId() + "@" + current.version()
                                + " to " + dep.modId() + "@" + dep.version());
            }
            dfsResolve(target, index, visiting, visited, selectedByModId, ordered, depth + 1);
        }
        visiting.remove(current.modId());
        visited.add(current.modId());
        ordered.add(current);
    }

    private static void expect(JsonToken actual, JsonToken expected, String message) throws PackageIntegrityException {
        if (actual != expected) {
            throw invalidMetadata(message);
        }
    }

    private static PackageIntegrityException invalidMetadata(String message) {
        return new PackageIntegrityException(PackageIntegrityException.ErrorCode.INVALID_METADATA, message);
    }
}
