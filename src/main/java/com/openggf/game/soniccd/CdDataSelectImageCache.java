package com.openggf.game.soniccd;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.dataselect.DataSelectPreviewCapture;
import com.openggf.game.dataselect.PreviewCacheFiles;
import com.openggf.game.dataselect.PreviewCacheGenerationTask;
import com.openggf.game.dataselect.PreviewImageFiles;
import com.openggf.game.internal.DataSelectPreviewSource;
import com.openggf.game.startup.DonatedDataSelectWarmupTask;
import com.openggf.graphics.RgbaImage;
import com.openggf.version.AppVersion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Generates one preview per native CD continue destination on the active disc. */
final class CdDataSelectImageCache implements DataSelectPreviewSource, DonatedDataSelectWarmupTask {
    // Version 1 captured the first frame of the incoming title card.
    private static final int FORMAT_VERSION = 2;
    private static final int WIDTH = 80;
    private static final int HEIGHT = 56;
    private static final List<Integer> ZONES = IntStream.range(0, CdZone.values().length).boxed().toList();
    private static final Set<String> ZONE_KEYS = ZONES.stream().map(CdDataSelectImageCache::zoneKey)
            .collect(Collectors.toUnmodifiableSet());
    private static final ObjectMapper MAPPER = EngineMappers.json();

    private final Path root;
    private final String discSha256;
    private final PreviewCacheGenerationTask generation;

    CdDataSelectImageCache(Path saveRoot, String discSha256) {
        this.root = saveRoot.resolve("image-cache").resolve("scd").resolve(discSha256);
        this.discSha256 = discSha256;
        generation = new PreviewCacheGenerationTask(Logger.getLogger(CdDataSelectImageCache.class.getName()),
                "Failed to generate Sonic CD Data Select previews at " + root);
    }

    @Override
    public void start() {
        generation.startIfNeeded(CrossGameFeatureProvider::isS3kDonorActive,
                () -> readValidManifest() != null, this::generate);
    }

    @Override
    public boolean isRunning() {
        return generation.isRunning();
    }

    @Override
    public Map<Integer, RgbaImage> loadCachedPreviews() {
        var manifest = readValidManifest();
        return manifest == null ? Map.of()
                : PreviewCacheFiles.load(root, manifest.zones(), ZONES, CdDataSelectImageCache::zoneKey);
    }

    private PreviewCacheFiles.Manifest readValidManifest() {
        try {
            var manifest = MAPPER.readValue(root.resolve("manifest.json").toFile(), PreviewCacheFiles.Manifest.class);
            return manifest != null && PreviewCacheFiles.valid(root, manifest, FORMAT_VERSION, () -> discSha256,
                    ZONE_KEYS, WIDTH, HEIGHT) ? manifest : null;
        } catch (IOException missingOrInvalid) {
            return null;
        }
    }

    private void generate() throws IOException {
        Files.createDirectories(root);
        Map<String, String> files = new LinkedHashMap<>();
        for (int zone : ZONES) {
            String key = zoneKey(zone);
            String name = key + ".png";
            var capture = DataSelectPreviewCapture.captureFromStart(zone, CdDataSelect.CONTINUE_ACT);
            PreviewImageFiles.writePng(PreviewImageFiles.scaleToPreview(capture, WIDTH, HEIGHT), root, key, name);
            files.put(key, name);
        }
        Path pending = Files.createTempFile(root, "manifest-", ".tmp");
        try {
            MAPPER.writeValue(pending.toFile(), new PreviewCacheFiles.Manifest(
                    AppVersion.get(), FORMAT_VERSION, discSha256, files));
            PreviewImageFiles.moveAtomically(pending, root.resolve("manifest.json"));
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static String zoneKey(int zone) {
        return CdZone.values()[zone].name().toLowerCase(Locale.ROOT);
    }
}
