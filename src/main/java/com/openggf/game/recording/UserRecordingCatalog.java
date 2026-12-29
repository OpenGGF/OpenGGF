package com.openggf.game.recording;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.version.BuildIdentity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CancellationException;

public final class UserRecordingCatalog {
    private static final String BK2_EXTENSION = ".bk2";
    private static final ObjectMapper MANIFEST_MAPPER = EngineMappers.json();

    private final Path root;
    private final Bk2MovieLoader movieLoader;

    public sealed interface InspectedMovie {
        Path path();

        record Recording(UserRecordingEntry entry) implements InspectedMovie {
            @Override public Path path() { return entry.path(); }
        }

        record Movie(Path path, int rowCount, String loadError) implements InspectedMovie { }
    }

    public UserRecordingCatalog() {
        this(com.openggf.platform.PlatformRuntime.storage().recordingReadRoot());
    }

    public UserRecordingCatalog(Path root) {
        this(root, new Bk2MovieLoader());
    }

    UserRecordingCatalog(Path root, Bk2MovieLoader movieLoader) {
        this.root = Objects.requireNonNull(root, "root");
        this.movieLoader = Objects.requireNonNull(movieLoader, "movieLoader");
    }

    public static List<UserRecordingEntry> scan(String gameId, BuildIdentity currentIdentity) throws IOException {
        return new UserRecordingCatalog().scanFromRoot(gameId, currentIdentity);
    }

    public static List<UserRecordingEntry> scan(Path root, String gameId, BuildIdentity currentIdentity)
            throws IOException {
        return new UserRecordingCatalog(root).scanFromRoot(gameId, currentIdentity);
    }

    /** @throws CancellationException if Playback cancels the scan between archives */
    public static List<InspectedMovie> scanMovies(Path root, String gameId, BuildIdentity currentIdentity)
            throws IOException {
        checkCancelled();
        List<InspectedMovie> entries = new ArrayList<>();
        for (Path path : recordingPaths(root, gameId)) {
            checkCancelled();
            entries.add(inspectMovie(path, currentIdentity));
        }
        checkCancelled();
        return List.copyOf(entries);
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Recording scan interrupted");
        }
    }

    public static InspectedMovie inspectMovie(Path path, BuildIdentity currentIdentity) {
        Objects.requireNonNull(path, "path");
        Bk2MovieLoader loader = new Bk2MovieLoader();
        try {
            // Presence is classified before parsing so invalid private metadata cannot become a bare movie.
            if (UserRecordingImport.hasManifest(path)) {
                return new InspectedMovie.Recording(new UserRecordingCatalog().readEntry(path, currentIdentity));
            }
            return new InspectedMovie.Movie(path, UserRecordingImport.countBareFrames(loader, path), null);
        } catch (IOException | SecurityException ex) {
            return new InspectedMovie.Movie(path, 0, loadError(path, ex));
        }
    }

    private List<UserRecordingEntry> scanFromRoot(String gameId, BuildIdentity currentIdentity) throws IOException {
        Objects.requireNonNull(gameId, "gameId");
        List<UserRecordingEntry> entries = new ArrayList<>();
        for (Path path : recordingPaths(root, gameId)) {
            entries.add(readEntry(path, currentIdentity));
        }
        entries.sort(Comparator.comparing(UserRecordingEntry::modifiedAt).reversed()
                .thenComparing(entry -> entry.path().getFileName().toString()));
        return List.copyOf(entries);
    }

    private static List<Path> recordingPaths(Path root, String gameId) throws IOException {
        Path gameRecordingDir = root.resolve("recordings").resolve(gameId);
        if (!Files.isDirectory(gameRecordingDir)) return List.of();
        try (var paths = Files.list(gameRecordingDir)) {
            return paths.filter(Files::isRegularFile).filter(UserRecordingCatalog::isBk2)
                    .sorted(Comparator.comparing(UserRecordingCatalog::modifiedAt).reversed()
                            .thenComparing(path -> path.getFileName().toString()))
                    .toList();
        }
    }

    private UserRecordingEntry readEntry(Path path, BuildIdentity currentIdentity) {
        Instant modifiedAt = modifiedAt(path);
        UserRecordingManifest manifest = null;
        int frameCount = 0;
        String loadError = null;

        try {
            manifest = UserRecordingImport.readManifest(path);
            frameCount = UserRecordingImport.countFrames(movieLoader, path, manifest);
        } catch (IOException ex) {
            loadError = loadError(path, ex);
        }

        return new UserRecordingEntry(
                path,
                displayName(path, manifest),
                manifest,
                frameCount,
                modifiedAt,
                classifyVersionWarning(manifest, currentIdentity),
                loadError);
    }

    static UserRecordingManifest readCatalogManifest(String json) throws IOException {
        try {
            return UserRecordingJson.readManifest(json);
        } catch (IOException ex) {
            if (!isMissingEngineIdentityError(ex)) {
                throw ex;
            }
            return readManifestWithoutEngineIdentity(json, ex);
        }
    }

    private static boolean isMissingEngineIdentityError(IOException ex) {
        return "Missing required manifest field: engineIdentity".equals(ex.getMessage());
    }

    private static UserRecordingManifest readManifestWithoutEngineIdentity(String json, IOException original)
            throws IOException {
        JsonNode root = MANIFEST_MAPPER.readTree(json);
        if (!(root instanceof ObjectNode objectNode) || objectNode.hasNonNull("engineIdentity")) {
            throw original;
        }

        objectNode.set("engineIdentity", MANIFEST_MAPPER.createObjectNode()
                .put("baseVersion", "unknown")
                .put("commit", "")
                .put("dirty", false));
        UserRecordingManifest validated = UserRecordingJson.readManifest(MANIFEST_MAPPER.writeValueAsString(objectNode));
        return new UserRecordingManifest(
                validated.schemaVersion(),
                validated.movieName(),
                null,
                validated.launchContext(),
                validated.sidecar(),
                validated.determinism(),
                validated.jumpActionButton(),
                validated.frameCount(),
                validated.stopReason(),
                validated.createdAt());
    }

    private static RecordingVersionWarning classifyVersionWarning(UserRecordingManifest manifest,
            BuildIdentity currentIdentity) {
        if (manifest == null || manifest.engineIdentity() == null || currentIdentity == null) {
            return RecordingVersionWarning.MISSING_METADATA;
        }

        BuildIdentity recordedIdentity = manifest.engineIdentity();
        if (recordedIdentity.dirty() || currentIdentity.dirty()) {
            return RecordingVersionWarning.DIRTY_BUILD;
        }

        boolean recordedPrerelease = recordedIdentity.isPrerelease();
        boolean currentPrerelease = currentIdentity.isPrerelease();
        if (!recordedPrerelease && !currentPrerelease
                && !normalized(recordedIdentity.baseVersion()).equals(normalized(currentIdentity.baseVersion()))) {
            return RecordingVersionWarning.OFFICIAL_VERSION_MISMATCH;
        }

        if ((recordedPrerelease || currentPrerelease) && !recordedIdentity.isCompatibleWith(currentIdentity)) {
            return RecordingVersionWarning.PRERELEASE_BUILD_MISMATCH;
        }

        return RecordingVersionWarning.NONE;
    }

    private static boolean isBk2(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(BK2_EXTENSION);
    }

    private static Instant modifiedAt(Path path) {
        try {
            return Files.getLastModifiedTime(path).toInstant();
        } catch (IOException ex) {
            return Instant.EPOCH;
        }
    }

    private static String displayName(Path path, UserRecordingManifest manifest) {
        if (manifest != null && manifest.movieName() != null && !manifest.movieName().isBlank()) {
            return manifest.movieName();
        }
        String fileName = path.getFileName().toString();
        if (fileName.toLowerCase(Locale.ROOT).endsWith(BK2_EXTENSION)) {
            return fileName.substring(0, fileName.length() - BK2_EXTENSION.length());
        }
        return fileName;
    }

    private static String loadError(Path path, Exception ex) {
        return path.getFileName() + ": " + ex.getMessage();
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim();
    }
}
