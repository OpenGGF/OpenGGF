package com.openggf.mods.marketplace;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Strict, bounded JSON serialization for local store state files:
 * {@code profile.json}, {@code catalog-watermark.json}, {@code revocations.json}, and
 * {@code trial.json}. Rejects unknown fields, duplicate keys, and trailing tokens.
 */
final class StoreStateCodec {
    static final int FORMAT_VERSION = 1;
    static final int MAX_STATE_BYTES = (int) ModInputLimits.DEFAULT_MAX_METADATA_BYTES;
    static final int MAX_HISTORY_ENTRIES = 64;
    static final int MAX_WATERMARKS = 256;

    private static final Set<String> PROFILE_FIELDS = Set.of(
            "formatVersion", "generation", "updatedAt", "packages", "history");
    private static final Set<String> STORED_PACKAGE_FIELDS = Set.of(
            "modId", "version", "modApiRange", "artifact", "dependencies",
            "enabled", "explicitlyInstalled", "installedAt");
    private static final Set<String> ARTIFACT_FIELDS = Set.of(
            "fileName", "sha256", "sizeBytes", "downloadUri", "isolationMode");
    private static final Set<String> DEP_FIELDS = Set.of(
            "modId", "version", "sha256", "sizeBytes");
    private static final Set<String> HISTORY_FIELDS = Set.of(
            "generation", "recordedAt", "reason", "packages");
    private static final Set<String> WATERMARK_ROOT_FIELDS = Set.of("formatVersion", "watermarks");
    private static final Set<String> WATERMARK_FIELDS = Set.of(
            "catalogId", "catalogVersion", "publishedAt", "payloadSha256");
    private static final Set<String> REVOCATION_ROOT_FIELDS = Set.of("formatVersion", "revocations");
    private static final Set<String> REVOCATION_FIELDS = Set.of("sha256", "reason", "revokedAt");
    private static final Set<String> TRIAL_ROOT_FIELDS = Set.of(
            "formatVersion", "trialId", "modId", "version", "modApiRange",
            "createdAt", "expiresAt", "orderedArtifacts");
    private static final Set<String> TRIAL_ARTIFACT_FIELDS = Set.of(
            "modId", "version", "fileName", "sha256", "sizeBytes", "isolationMode");

    private StoreStateCodec() {
    }

    record StoredPackage(
            String modId,
            SemanticVersion version,
            VersionRange modApiRange,
            ArtifactDescriptor artifact,
            List<PinnedDependency> dependencies,
            boolean enabled,
            boolean explicitlyInstalled,
            Instant installedAt) {

        StoredPackage {
            modId = ModKeySyntax.requireManifestId(modId);
            version = Objects.requireNonNull(version, "version");
            modApiRange = Objects.requireNonNull(modApiRange, "modApiRange");
            artifact = Objects.requireNonNull(artifact, "artifact");
            dependencies = List.copyOf(Objects.requireNonNull(dependencies, "dependencies"));
            installedAt = Objects.requireNonNull(installedAt, "installedAt");
            Set<String> seen = new HashSet<>();
            for (PinnedDependency dep : dependencies) {
                Objects.requireNonNull(dep, "dependency");
                if (dep.modId().equals(modId) || !seen.add(dep.modId())) {
                    throw new IllegalArgumentException("Invalid or duplicate dependency on " + modId);
                }
            }
        }

        StoredPackage withEnabled(boolean nextEnabled) {
            return new StoredPackage(
                    modId, version, modApiRange, artifact, dependencies,
                    nextEnabled, explicitlyInstalled, installedAt);
        }

        StoredPackage withExplicitlyInstalled(boolean nextExplicit) {
            return new StoredPackage(
                    modId, version, modApiRange, artifact, dependencies,
                    enabled, nextExplicit, installedAt);
        }
    }

    record HistorySnapshot(
            long generation,
            Instant recordedAt,
            String reason,
            List<StoredPackage> packages) {

        HistorySnapshot {
            if (generation < 0) {
                throw new IllegalArgumentException("history generation must be non-negative");
            }
            recordedAt = Objects.requireNonNull(recordedAt, "recordedAt");
            reason = MarketplaceSyntax.requireSafeText(reason, "reason", 256, false);
            List<StoredPackage> copy = new ArrayList<>(Objects.requireNonNull(packages, "packages"));
            Set<String> ids = new HashSet<>();
            for (StoredPackage pkg : copy) {
                if (!ids.add(pkg.modId())) {
                    throw new IllegalArgumentException("Duplicate modId in history snapshot: " + pkg.modId());
                }
            }
            copy.sort(Comparator.comparing(StoredPackage::modId));
            packages = List.copyOf(copy);
        }
    }

    record ProfileDocument(
            int formatVersion,
            long generation,
            Instant updatedAt,
            List<StoredPackage> packages,
            List<HistorySnapshot> history) {

        static ProfileDocument empty(Instant now) {
            return new ProfileDocument(FORMAT_VERSION, 0L, now, List.of(), List.of());
        }

        ProfileDocument {
            if (formatVersion != FORMAT_VERSION) {
                throw new IllegalArgumentException("Unsupported profile formatVersion: " + formatVersion);
            }
            if (generation < 0) {
                throw new IllegalArgumentException("profile generation must be non-negative");
            }
            updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
            List<StoredPackage> sortedPackages = new ArrayList<>(Objects.requireNonNull(packages, "packages"));
            Set<String> seenIds = new HashSet<>();
            for (StoredPackage pkg : sortedPackages) {
                if (!seenIds.add(pkg.modId())) {
                    throw new IllegalArgumentException("Duplicate installed modId in profile: " + pkg.modId());
                }
            }
            sortedPackages.sort(Comparator.comparing(StoredPackage::modId));
            packages = List.copyOf(sortedPackages);

            List<HistorySnapshot> sortedHistory = new ArrayList<>(Objects.requireNonNull(history, "history"));
            if (sortedHistory.size() > MAX_HISTORY_ENTRIES) {
                throw new IllegalArgumentException("Profile history exceeds maximum entries");
            }
            Set<Long> seenGens = new HashSet<>();
            for (HistorySnapshot snapshot : sortedHistory) {
                if (!seenGens.add(snapshot.generation())) {
                    throw new IllegalArgumentException("Duplicate history generation: " + snapshot.generation());
                }
            }
            sortedHistory.sort(Comparator.comparingLong(HistorySnapshot::generation));
            history = List.copyOf(sortedHistory);
        }
    }

    record TrialArtifactRecord(
            String modId,
            SemanticVersion version,
            String fileName,
            String sha256,
            long sizeBytes,
            IsolationMode isolationMode) {

        TrialArtifactRecord {
            modId = ModKeySyntax.requireManifestId(modId);
            version = Objects.requireNonNull(version, "version");
            fileName = MarketplaceSyntax.requireArtifactFileName(fileName);
            sha256 = MarketplaceSyntax.requireSha256(sha256, "trial.sha256");
            if (sizeBytes <= 0 || sizeBytes > ModInputLimits.DEFAULT_MAX_JAR_BYTES) {
                throw new IllegalArgumentException("Trial artifact sizeBytes out of bounds");
            }
            isolationMode = Objects.requireNonNull(isolationMode, "isolationMode");
        }
    }

    record TrialRecordDocument(
            int formatVersion,
            String trialId,
            String modId,
            SemanticVersion version,
            VersionRange modApiRange,
            Instant createdAt,
            Instant expiresAt,
            List<TrialArtifactRecord> orderedArtifacts) {

        TrialRecordDocument {
            if (formatVersion != FORMAT_VERSION) {
                throw new IllegalArgumentException("Unsupported trial formatVersion: " + formatVersion);
            }
            trialId = MarketplaceSyntax.requireTrialId(trialId);
            modId = ModKeySyntax.requireManifestId(modId);
            version = Objects.requireNonNull(version, "version");
            modApiRange = Objects.requireNonNull(modApiRange, "modApiRange");
            createdAt = Objects.requireNonNull(createdAt, "createdAt");
            expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
            if (!expiresAt.isAfter(createdAt)) {
                throw new IllegalArgumentException("Trial expiresAt must be after createdAt");
            }
            orderedArtifacts = List.copyOf(Objects.requireNonNull(orderedArtifacts, "orderedArtifacts"));
            if (orderedArtifacts.isEmpty()) {
                throw new IllegalArgumentException("Trial must contain at least one artifact");
            }
            TrialArtifactRecord last = orderedArtifacts.get(orderedArtifacts.size() - 1);
            if (!last.modId().equals(modId) || !last.version().equals(version)) {
                throw new IllegalArgumentException("Trial orderedArtifacts must end with primary artifact");
            }
        }
    }

    private static JsonFactory createStrictFactory() {
        return JsonFactory.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(16)
                        .maxDocumentLength(MAX_STATE_BYTES)
                        .maxStringLength(1024)
                        .maxNameLength(64)
                        .maxNumberLength(20)
                        .maxTokenCount(200_000)
                        .build())
                .build();
    }

    static byte[] encodeProfile(ProfileDocument doc) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JsonGenerator gen = new JsonFactory().createGenerator(out)) {
            gen.useDefaultPrettyPrinter();
            gen.writeStartObject();
            gen.writeNumberField("formatVersion", doc.formatVersion());
            gen.writeNumberField("generation", doc.generation());
            gen.writeStringField("updatedAt", doc.updatedAt().toString());
            gen.writeArrayFieldStart("packages");
            for (StoredPackage pkg : doc.packages()) {
                writeStoredPackage(gen, pkg);
            }
            gen.writeEndArray();
            gen.writeArrayFieldStart("history");
            for (HistorySnapshot snap : doc.history()) {
                gen.writeStartObject();
                gen.writeNumberField("generation", snap.generation());
                gen.writeStringField("recordedAt", snap.recordedAt().toString());
                gen.writeStringField("reason", snap.reason());
                gen.writeArrayFieldStart("packages");
                for (StoredPackage pkg : snap.packages()) {
                    writeStoredPackage(gen, pkg);
                }
                gen.writeEndArray();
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

    private static void writeStoredPackage(JsonGenerator gen, StoredPackage pkg) throws IOException {
        gen.writeStartObject();
        gen.writeStringField("modId", pkg.modId());
        gen.writeStringField("version", pkg.version().toString());
        gen.writeStringField("modApiRange", pkg.modApiRange().toString());
        gen.writeObjectFieldStart("artifact");
        gen.writeStringField("fileName", pkg.artifact().fileName());
        gen.writeStringField("sha256", pkg.artifact().sha256());
        gen.writeNumberField("sizeBytes", pkg.artifact().sizeBytes());
        if (pkg.artifact().downloadUri().isPresent()) {
            gen.writeStringField("downloadUri", pkg.artifact().downloadUri().get());
        }
        gen.writeStringField("isolationMode", pkg.artifact().isolationMode().name());
        gen.writeEndObject();
        gen.writeArrayFieldStart("dependencies");
        for (PinnedDependency dep : pkg.dependencies()) {
            gen.writeStartObject();
            gen.writeStringField("modId", dep.modId());
            gen.writeStringField("version", dep.version().toString());
            gen.writeStringField("sha256", dep.sha256());
            gen.writeNumberField("sizeBytes", dep.sizeBytes());
            gen.writeEndObject();
        }
        gen.writeEndArray();
        gen.writeBooleanField("enabled", pkg.enabled());
        gen.writeBooleanField("explicitlyInstalled", pkg.explicitlyInstalled());
        gen.writeStringField("installedAt", pkg.installedAt().toString());
        gen.writeEndObject();
    }

    static ProfileDocument decodeProfile(byte[] bytes) throws PackageIntegrityException {
        if (bytes.length == 0 || bytes.length > MAX_STATE_BYTES) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Profile state file size out of bounds");
        }
        try (JsonParser parser = createStrictFactory().createParser(bytes)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT, "Profile root must be an object");
            Integer formatVersion = null;
            Long generation = null;
            Instant updatedAt = null;
            List<StoredPackage> packages = null;
            List<HistorySnapshot> history = null;
            Set<String> seen = new HashSet<>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                if (!PROFILE_FIELDS.contains(field) || !seen.add(field)) {
                    throw corruptState("Unexpected or duplicate profile field: " + field);
                }
                JsonToken token = parser.nextToken();
                switch (field) {
                    case "formatVersion" -> {
                        expect(token, JsonToken.VALUE_NUMBER_INT, "profile.formatVersion must be int");
                        formatVersion = parser.getIntValue();
                    }
                    case "generation" -> {
                        expect(token, JsonToken.VALUE_NUMBER_INT, "profile.generation must be long");
                        generation = parser.getLongValue();
                    }
                    case "updatedAt" -> {
                        expect(token, JsonToken.VALUE_STRING, "profile.updatedAt must be string");
                        updatedAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "updatedAt");
                    }
                    case "packages" -> packages = parseStoredPackageList(parser, token);
                    case "history" -> {
                        expect(token, JsonToken.START_ARRAY, "profile.history must be array");
                        history = new ArrayList<>();
                        while (parser.nextToken() == JsonToken.START_OBJECT) {
                            if (history.size() >= MAX_HISTORY_ENTRIES) {
                                throw corruptState("Profile history exceeds limit");
                            }
                            history.add(parseHistorySnapshot(parser));
                        }
                        expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of history array");
                    }
                    default -> throw corruptState("Unexpected profile field: " + field);
                }
            }
            expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of profile object");
            if (parser.nextToken() != null) {
                throw corruptState("Trailing tokens in profile state");
            }
            if (formatVersion == null || generation == null || updatedAt == null
                    || packages == null || history == null) {
                throw corruptState("Profile state missing required fields");
            }
            return new ProfileDocument(formatVersion, generation, updatedAt, packages, history);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IllegalArgumentException | IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Corrupt profile state: " + ex.getMessage(), ex);
        }
    }

    private static List<StoredPackage> parseStoredPackageList(JsonParser parser, JsonToken startToken)
            throws IOException, PackageIntegrityException {
        expect(startToken, JsonToken.START_ARRAY, "packages must be array");
        List<StoredPackage> list = new ArrayList<>();
        while (parser.nextToken() == JsonToken.START_OBJECT) {
            if (list.size() >= ModCatalogDocument.MAX_PACKAGES) {
                throw corruptState("Stored packages exceed limit");
            }
            list.add(parseStoredPackage(parser));
        }
        expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of packages array");
        return list;
    }

    private static StoredPackage parseStoredPackage(JsonParser parser)
            throws IOException, PackageIntegrityException {
        String modId = null;
        SemanticVersion version = null;
        VersionRange modApiRange = null;
        ArtifactDescriptor artifact = null;
        List<PinnedDependency> dependencies = null;
        Boolean enabled = null;
        Boolean explicitlyInstalled = null;
        Instant installedAt = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!STORED_PACKAGE_FIELDS.contains(field) || !seen.add(field)) {
                throw corruptState("Unexpected or duplicate stored package field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "modId" -> {
                    expect(token, JsonToken.VALUE_STRING, "modId must be string");
                    modId = parser.getText();
                }
                case "version" -> {
                    expect(token, JsonToken.VALUE_STRING, "version must be string");
                    version = SemanticVersion.parse(parser.getText());
                }
                case "modApiRange" -> {
                    expect(token, JsonToken.VALUE_STRING, "modApiRange must be string");
                    modApiRange = VersionRange.parse(parser.getText());
                }
                case "artifact" -> {
                    expect(token, JsonToken.START_OBJECT, "artifact must be object");
                    artifact = parseArtifact(parser);
                }
                case "dependencies" -> {
                    expect(token, JsonToken.START_ARRAY, "dependencies must be array");
                    dependencies = new ArrayList<>();
                    while (parser.nextToken() == JsonToken.START_OBJECT) {
                        dependencies.add(parseDependency(parser));
                    }
                    expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of dependencies");
                }
                case "enabled" -> {
                    if (token != JsonToken.VALUE_TRUE && token != JsonToken.VALUE_FALSE) {
                        throw corruptState("enabled must be boolean");
                    }
                    enabled = parser.getBooleanValue();
                }
                case "explicitlyInstalled" -> {
                    if (token != JsonToken.VALUE_TRUE && token != JsonToken.VALUE_FALSE) {
                        throw corruptState("explicitlyInstalled must be boolean");
                    }
                    explicitlyInstalled = parser.getBooleanValue();
                }
                case "installedAt" -> {
                    expect(token, JsonToken.VALUE_STRING, "installedAt must be string");
                    installedAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "installedAt");
                }
                default -> throw corruptState("Unexpected stored package field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of stored package");
        if (modId == null || version == null || modApiRange == null || artifact == null
                || dependencies == null || enabled == null || explicitlyInstalled == null || installedAt == null) {
            throw corruptState("Stored package missing required fields");
        }
        return new StoredPackage(modId, version, modApiRange, artifact, dependencies,
                enabled, explicitlyInstalled, installedAt);
    }

    private static ArtifactDescriptor parseArtifact(JsonParser parser)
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
                throw corruptState("Unexpected or duplicate artifact field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "fileName" -> {
                    expect(token, JsonToken.VALUE_STRING, "fileName must be string");
                    fileName = parser.getText();
                }
                case "sha256" -> {
                    expect(token, JsonToken.VALUE_STRING, "sha256 must be string");
                    sha256 = parser.getText();
                }
                case "sizeBytes" -> {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "sizeBytes must be long");
                    sizeBytes = parser.getLongValue();
                }
                case "downloadUri" -> {
                    expect(token, JsonToken.VALUE_STRING, "downloadUri must be string");
                    downloadUri = parser.getText();
                }
                case "isolationMode" -> {
                    expect(token, JsonToken.VALUE_STRING, "isolationMode must be string");
                    isolationMode = IsolationMode.parse(parser.getText());
                }
                default -> throw corruptState("Unexpected artifact field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of artifact");
        if (fileName == null || sha256 == null || sizeBytes == null || isolationMode == null) {
            throw corruptState("Stored artifact missing required fields");
        }
        return new ArtifactDescriptor(fileName, sha256, sizeBytes, Optional.ofNullable(downloadUri), isolationMode);
    }

    private static PinnedDependency parseDependency(JsonParser parser)
            throws IOException, PackageIntegrityException {
        String modId = null;
        SemanticVersion version = null;
        String sha256 = null;
        Long sizeBytes = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!DEP_FIELDS.contains(field) || !seen.add(field)) {
                throw corruptState("Unexpected or duplicate dependency field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "modId" -> {
                    expect(token, JsonToken.VALUE_STRING, "dep.modId must be string");
                    modId = parser.getText();
                }
                case "version" -> {
                    expect(token, JsonToken.VALUE_STRING, "dep.version must be string");
                    version = SemanticVersion.parse(parser.getText());
                }
                case "sha256" -> {
                    expect(token, JsonToken.VALUE_STRING, "dep.sha256 must be string");
                    sha256 = parser.getText();
                }
                case "sizeBytes" -> {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "dep.sizeBytes must be long");
                    sizeBytes = parser.getLongValue();
                }
                default -> throw corruptState("Unexpected dependency field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of dependency");
        if (modId == null || version == null || sha256 == null || sizeBytes == null) {
            throw corruptState("Stored dependency missing required fields");
        }
        return new PinnedDependency(modId, version, sha256, sizeBytes);
    }

    private static HistorySnapshot parseHistorySnapshot(JsonParser parser)
            throws IOException, PackageIntegrityException {
        Long generation = null;
        Instant recordedAt = null;
        String reason = null;
        List<StoredPackage> packages = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!HISTORY_FIELDS.contains(field) || !seen.add(field)) {
                throw corruptState("Unexpected or duplicate history field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "generation" -> {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "history.generation must be long");
                    generation = parser.getLongValue();
                }
                case "recordedAt" -> {
                    expect(token, JsonToken.VALUE_STRING, "history.recordedAt must be string");
                    recordedAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "recordedAt");
                }
                case "reason" -> {
                    expect(token, JsonToken.VALUE_STRING, "history.reason must be string");
                    reason = parser.getText();
                }
                case "packages" -> packages = parseStoredPackageList(parser, token);
                default -> throw corruptState("Unexpected history field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of history object");
        if (generation == null || recordedAt == null || reason == null || packages == null) {
            throw corruptState("History snapshot missing required fields");
        }
        return new HistorySnapshot(generation, recordedAt, reason, packages);
    }

    static byte[] encodeWatermarks(List<CatalogWatermark> watermarks) {
        List<CatalogWatermark> sorted = new ArrayList<>(watermarks);
        sorted.sort(Comparator.comparing(CatalogWatermark::catalogId));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JsonGenerator gen = new JsonFactory().createGenerator(out)) {
            gen.useDefaultPrettyPrinter();
            gen.writeStartObject();
            gen.writeNumberField("formatVersion", FORMAT_VERSION);
            gen.writeArrayFieldStart("watermarks");
            for (CatalogWatermark wm : sorted) {
                gen.writeStartObject();
                gen.writeStringField("catalogId", wm.catalogId());
                gen.writeNumberField("catalogVersion", wm.catalogVersion());
                gen.writeStringField("publishedAt", wm.publishedAt().toString());
                gen.writeStringField("payloadSha256", wm.payloadSha256());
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

    static List<CatalogWatermark> decodeWatermarks(byte[] bytes) throws PackageIntegrityException {
        if (bytes.length == 0 || bytes.length > MAX_STATE_BYTES) {
            throw corruptState("Watermark state size out of bounds");
        }
        try (JsonParser parser = createStrictFactory().createParser(bytes)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT, "Watermark root must be object");
            Integer formatVersion = null;
            List<CatalogWatermark> watermarks = null;
            Set<String> seenRoot = new HashSet<>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                if (!WATERMARK_ROOT_FIELDS.contains(field) || !seenRoot.add(field)) {
                    throw corruptState("Unexpected watermark root field: " + field);
                }
                JsonToken token = parser.nextToken();
                if (field.equals("formatVersion")) {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "watermark.formatVersion must be int");
                    formatVersion = parser.getIntValue();
                } else {
                    expect(token, JsonToken.START_ARRAY, "watermarks must be array");
                    watermarks = new ArrayList<>();
                    Set<String> seenIds = new HashSet<>();
                    while (parser.nextToken() == JsonToken.START_OBJECT) {
                        if (watermarks.size() >= MAX_WATERMARKS) {
                            throw corruptState("Watermark list exceeds limit");
                        }
                        CatalogWatermark wm = parseWatermarkEntry(parser);
                        if (!seenIds.add(wm.catalogId())) {
                            throw corruptState("Duplicate watermark catalogId: " + wm.catalogId());
                        }
                        watermarks.add(wm);
                    }
                    expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of watermarks");
                }
            }
            expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of watermark root");
            if (parser.nextToken() != null || formatVersion == null || formatVersion != FORMAT_VERSION
                    || watermarks == null) {
                throw corruptState("Invalid watermark state document");
            }
            return List.copyOf(watermarks);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IllegalArgumentException | IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Corrupt watermark state: " + ex.getMessage(), ex);
        }
    }

    private static CatalogWatermark parseWatermarkEntry(JsonParser parser)
            throws IOException, PackageIntegrityException {
        String catalogId = null;
        Long catalogVersion = null;
        Instant publishedAt = null;
        String payloadSha256 = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!WATERMARK_FIELDS.contains(field) || !seen.add(field)) {
                throw corruptState("Unexpected watermark entry field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "catalogId" -> {
                    expect(token, JsonToken.VALUE_STRING, "catalogId must be string");
                    catalogId = parser.getText();
                }
                case "catalogVersion" -> {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "catalogVersion must be long");
                    catalogVersion = parser.getLongValue();
                }
                case "publishedAt" -> {
                    expect(token, JsonToken.VALUE_STRING, "publishedAt must be string");
                    publishedAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "publishedAt");
                }
                case "payloadSha256" -> {
                    expect(token, JsonToken.VALUE_STRING, "payloadSha256 must be string");
                    payloadSha256 = parser.getText();
                }
                default -> throw corruptState("Unexpected watermark field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of watermark entry");
        if (catalogId == null || catalogVersion == null || publishedAt == null || payloadSha256 == null) {
            throw corruptState("Watermark entry missing required fields");
        }
        return new CatalogWatermark(catalogId, catalogVersion, publishedAt, payloadSha256);
    }

    static byte[] encodeRevocations(List<RevokedDigest> revocations) {
        List<RevokedDigest> sorted = new ArrayList<>(revocations);
        sorted.sort(Comparator.comparing(RevokedDigest::sha256));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JsonGenerator gen = new JsonFactory().createGenerator(out)) {
            gen.useDefaultPrettyPrinter();
            gen.writeStartObject();
            gen.writeNumberField("formatVersion", FORMAT_VERSION);
            gen.writeArrayFieldStart("revocations");
            for (RevokedDigest rev : sorted) {
                gen.writeStartObject();
                gen.writeStringField("sha256", rev.sha256());
                gen.writeStringField("reason", rev.reason());
                gen.writeStringField("revokedAt", rev.revokedAt().toString());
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

    static List<RevokedDigest> decodeRevocations(byte[] bytes) throws PackageIntegrityException {
        if (bytes.length == 0 || bytes.length > MAX_STATE_BYTES) {
            throw corruptState("Revocation state size out of bounds");
        }
        try (JsonParser parser = createStrictFactory().createParser(bytes)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT, "Revocation root must be object");
            Integer formatVersion = null;
            List<RevokedDigest> revocations = null;
            Set<String> seenRoot = new HashSet<>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                if (!REVOCATION_ROOT_FIELDS.contains(field) || !seenRoot.add(field)) {
                    throw corruptState("Unexpected revocation root field: " + field);
                }
                JsonToken token = parser.nextToken();
                if (field.equals("formatVersion")) {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "formatVersion must be int");
                    formatVersion = parser.getIntValue();
                } else {
                    expect(token, JsonToken.START_ARRAY, "revocations must be array");
                    revocations = new ArrayList<>();
                    Set<String> seenDigests = new HashSet<>();
                    while (parser.nextToken() == JsonToken.START_OBJECT) {
                        if (revocations.size() >= ModCatalogDocument.MAX_REVOCATIONS) {
                            throw corruptState("Revocations exceed limit");
                        }
                        RevokedDigest rev = parseRevocationEntry(parser);
                        if (!seenDigests.add(rev.sha256())) {
                            throw corruptState("Duplicate persisted revocation digest");
                        }
                        revocations.add(rev);
                    }
                    expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of revocations");
                }
            }
            expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of revocation root");
            if (parser.nextToken() != null || formatVersion == null || formatVersion != FORMAT_VERSION
                    || revocations == null) {
                throw corruptState("Invalid revocation state document");
            }
            return List.copyOf(revocations);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IllegalArgumentException | IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Corrupt revocation state: " + ex.getMessage(), ex);
        }
    }

    private static RevokedDigest parseRevocationEntry(JsonParser parser)
            throws IOException, PackageIntegrityException {
        String sha256 = null;
        String reason = null;
        Instant revokedAt = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!REVOCATION_FIELDS.contains(field) || !seen.add(field)) {
                throw corruptState("Unexpected revocation entry field: " + field);
            }
            JsonToken token = parser.nextToken();
            expect(token, JsonToken.VALUE_STRING, field + " must be string");
            switch (field) {
                case "sha256" -> sha256 = parser.getText();
                case "reason" -> reason = parser.getText();
                case "revokedAt" -> revokedAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "revokedAt");
                default -> throw corruptState("Unexpected revocation entry field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of revocation entry");
        if (sha256 == null || reason == null || revokedAt == null) {
            throw corruptState("Revocation entry missing required fields");
        }
        return new RevokedDigest(sha256, reason, revokedAt);
    }

    static byte[] encodeTrial(TrialRecordDocument doc) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JsonGenerator gen = new JsonFactory().createGenerator(out)) {
            gen.useDefaultPrettyPrinter();
            gen.writeStartObject();
            gen.writeNumberField("formatVersion", doc.formatVersion());
            gen.writeStringField("trialId", doc.trialId());
            gen.writeStringField("modId", doc.modId());
            gen.writeStringField("version", doc.version().toString());
            gen.writeStringField("modApiRange", doc.modApiRange().toString());
            gen.writeStringField("createdAt", doc.createdAt().toString());
            gen.writeStringField("expiresAt", doc.expiresAt().toString());
            gen.writeArrayFieldStart("orderedArtifacts");
            for (TrialArtifactRecord art : doc.orderedArtifacts()) {
                gen.writeStartObject();
                gen.writeStringField("modId", art.modId());
                gen.writeStringField("version", art.version().toString());
                gen.writeStringField("fileName", art.fileName());
                gen.writeStringField("sha256", art.sha256());
                gen.writeNumberField("sizeBytes", art.sizeBytes());
                gen.writeStringField("isolationMode", art.isolationMode().name());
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

    static TrialRecordDocument decodeTrial(byte[] bytes) throws PackageIntegrityException {
        if (bytes.length == 0 || bytes.length > MAX_STATE_BYTES) {
            throw corruptState("Trial record size out of bounds");
        }
        try (JsonParser parser = createStrictFactory().createParser(bytes)) {
            expect(parser.nextToken(), JsonToken.START_OBJECT, "Trial root must be object");
            Integer formatVersion = null;
            String trialId = null;
            String modId = null;
            SemanticVersion version = null;
            VersionRange modApiRange = null;
            Instant createdAt = null;
            Instant expiresAt = null;
            List<TrialArtifactRecord> orderedArtifacts = null;
            Set<String> seen = new HashSet<>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String field = parser.currentName();
                if (!TRIAL_ROOT_FIELDS.contains(field) || !seen.add(field)) {
                    throw corruptState("Unexpected trial field: " + field);
                }
                JsonToken token = parser.nextToken();
                switch (field) {
                    case "formatVersion" -> {
                        expect(token, JsonToken.VALUE_NUMBER_INT, "trial.formatVersion must be int");
                        formatVersion = parser.getIntValue();
                    }
                    case "trialId" -> {
                        expect(token, JsonToken.VALUE_STRING, "trial.trialId must be string");
                        trialId = parser.getText();
                    }
                    case "modId" -> {
                        expect(token, JsonToken.VALUE_STRING, "trial.modId must be string");
                        modId = parser.getText();
                    }
                    case "version" -> {
                        expect(token, JsonToken.VALUE_STRING, "trial.version must be string");
                        version = SemanticVersion.parse(parser.getText());
                    }
                    case "modApiRange" -> {
                        expect(token, JsonToken.VALUE_STRING, "trial.modApiRange must be string");
                        modApiRange = VersionRange.parse(parser.getText());
                    }
                    case "createdAt" -> {
                        expect(token, JsonToken.VALUE_STRING, "trial.createdAt must be string");
                        createdAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "createdAt");
                    }
                    case "expiresAt" -> {
                        expect(token, JsonToken.VALUE_STRING, "trial.expiresAt must be string");
                        expiresAt = MarketplaceSyntax.parseStrictUtcInstant(parser.getText(), "expiresAt");
                    }
                    case "orderedArtifacts" -> {
                        expect(token, JsonToken.START_ARRAY, "orderedArtifacts must be array");
                        orderedArtifacts = new ArrayList<>();
                        while (parser.nextToken() == JsonToken.START_OBJECT) {
                            orderedArtifacts.add(parseTrialArtifact(parser));
                        }
                        expect(parser.currentToken(), JsonToken.END_ARRAY, "Expected end of orderedArtifacts");
                    }
                    default -> throw corruptState("Unexpected trial field: " + field);
                }
            }
            expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of trial object");
            if (parser.nextToken() != null || formatVersion == null || trialId == null || modId == null
                    || version == null || modApiRange == null || createdAt == null || expiresAt == null
                    || orderedArtifacts == null) {
                throw corruptState("Trial record missing required fields");
            }
            return new TrialRecordDocument(
                    formatVersion, trialId, modId, version, modApiRange, createdAt, expiresAt, orderedArtifacts);
        } catch (PackageIntegrityException ex) {
            throw ex;
        } catch (IllegalArgumentException | IOException ex) {
            throw new PackageIntegrityException(
                    PackageIntegrityException.ErrorCode.STORAGE_ERROR,
                    "Corrupt trial record: " + ex.getMessage(), ex);
        }
    }

    private static TrialArtifactRecord parseTrialArtifact(JsonParser parser)
            throws IOException, PackageIntegrityException {
        String modId = null;
        SemanticVersion version = null;
        String fileName = null;
        String sha256 = null;
        Long sizeBytes = null;
        IsolationMode isolationMode = null;
        Set<String> seen = new HashSet<>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            if (!TRIAL_ARTIFACT_FIELDS.contains(field) || !seen.add(field)) {
                throw corruptState("Unexpected trial artifact field: " + field);
            }
            JsonToken token = parser.nextToken();
            switch (field) {
                case "modId" -> {
                    expect(token, JsonToken.VALUE_STRING, "modId must be string");
                    modId = parser.getText();
                }
                case "version" -> {
                    expect(token, JsonToken.VALUE_STRING, "version must be string");
                    version = SemanticVersion.parse(parser.getText());
                }
                case "fileName" -> {
                    expect(token, JsonToken.VALUE_STRING, "fileName must be string");
                    fileName = parser.getText();
                }
                case "sha256" -> {
                    expect(token, JsonToken.VALUE_STRING, "sha256 must be string");
                    sha256 = parser.getText();
                }
                case "sizeBytes" -> {
                    expect(token, JsonToken.VALUE_NUMBER_INT, "sizeBytes must be long");
                    sizeBytes = parser.getLongValue();
                }
                case "isolationMode" -> {
                    expect(token, JsonToken.VALUE_STRING, "isolationMode must be string");
                    isolationMode = IsolationMode.parse(parser.getText());
                }
                default -> throw corruptState("Unexpected trial artifact field: " + field);
            }
        }
        expect(parser.currentToken(), JsonToken.END_OBJECT, "Expected end of trial artifact");
        if (modId == null || version == null || fileName == null || sha256 == null
                || sizeBytes == null || isolationMode == null) {
            throw corruptState("Trial artifact missing required fields");
        }
        return new TrialArtifactRecord(modId, version, fileName, sha256, sizeBytes, isolationMode);
    }

    private static void expect(JsonToken actual, JsonToken expected, String message)
            throws PackageIntegrityException {
        if (actual != expected) {
            throw corruptState(message);
        }
    }

    private static PackageIntegrityException corruptState(String message) {
        return new PackageIntegrityException(PackageIntegrityException.ErrorCode.STORAGE_ERROR, message);
    }
}
