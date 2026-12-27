package com.openggf.mods.ui;

import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PackedModAssetRoot;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.platform.EngineThreads;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads optional local {@code cover.png} pictures from installed mod JARs off the main thread,
 * enforcing the existing {@link ModInputLimits} and {@link ModCatalogue.Screenshot} bounds, and
 * keeping a small LRU cache released when the Mod Manager closes.
 */
final class ModLocalCoverLoader {
    private static final Logger LOG = Logger.getLogger(ModLocalCoverLoader.class.getName());
    private static final String COVER_ENTRY = "cover.png";
    private static final int MAX_CACHED = 16;
    private static final Image ABSENT = new Image(1, 1, new byte[4]);

    private final Executor executor;
    private final Object lock = new Object();
    private final LinkedHashMap<String, Image> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
            return size() > MAX_CACHED;
        }
    };
    private final Set<String> inFlight = new HashSet<>();
    private long generation;

    ModLocalCoverLoader() {
        this(command -> EngineThreads.start("mod-cover-load", command));
    }

    ModLocalCoverLoader(Executor executor) {
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    /**
     * Returns the decoded cover for {@code descriptor} if ready, or {@code null} if absent or still
     * loading off the main thread. Never performs file I/O on the calling thread.
     */
    Image coverFor(ModDescriptor descriptor) {
        if (descriptor == null) return null;
        String key = descriptor.sha256();
        Path jar = descriptor.jarPath();
        long myGen;
        synchronized (lock) {
            Image cached = cache.get(key);
            if (cached != null) return cached == ABSENT ? null : cached;
            if (jar == null || !inFlight.add(key)) return null;
            myGen = generation;
        }
        executor.execute(() -> loadAsync(key, jar, myGen));
        return null;
    }

    /** Releases cached covers and ignores any in-flight reads when the Mod Manager closes. */
    void close() {
        synchronized (lock) {
            generation++;
            cache.clear();
            inFlight.clear();
        }
    }

    private void loadAsync(String key, Path jar, long expectedGen) {
        Image loaded = ABSENT;
        try {
            loaded = readCoverFromJar(jar);
        } catch (IOException | IllegalArgumentException unreadable) {
            LOG.log(Level.FINE, "Mod JAR cover unavailable for " + jar, unreadable);
        }
        synchronized (lock) {
            inFlight.remove(key);
            if (generation == expectedGen) {
                cache.put(key, loaded == null ? ABSENT : loaded);
            }
        }
    }

    static Image readCoverFromJar(Path jar) throws IOException {
        Path normalized = jar.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(normalized) || !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        Path parent = normalized.getParent();
        if (parent == null) return null;
        try (PackedModAssetRoot assets = ModAssetRoot.jar(parent, normalized, ModInputLimits.production())) {
            if (!assets.validatedEntryNames().contains(COVER_ENTRY)) {
                return null;
            }
            byte[] png = assets.readBounded(COVER_ENTRY, ModCatalogue.Screenshot.MAX_SIZE);
            PngCodec.Info info = PngCodec.info(png);
            ModCatalogue.Screenshot.checkDimensions(info.width(), info.height());
            PixelImage decoded = PngCodec.decode(png);
            byte[] rgba = new byte[Math.multiplyExact(decoded.pixels().length, 4)];
            int dst = 0;
            for (int argb : decoded.pixels()) {
                rgba[dst++] = (byte) (argb >> 16);
                rgba[dst++] = (byte) (argb >> 8);
                rgba[dst++] = (byte) argb;
                rgba[dst++] = (byte) (argb >> 24);
            }
            return new Image(decoded.getWidth(), decoded.getHeight(), rgba);
        }
    }
}
