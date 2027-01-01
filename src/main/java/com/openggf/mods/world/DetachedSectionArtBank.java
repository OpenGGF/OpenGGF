package com.openggf.mods.world;

import com.openggf.game.ModApi;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.ObjectArtProvider;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ObjectVisualGraphicsAccess;
import com.openggf.level.Pattern;
import com.openggf.level.metadata.ObjectArtPreviewSource;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Supported detached ROM sprite-sheet resolver and presentation art-bank owner for directed
 * creator sections. Decodes stock/preview/game-specific standalone sheets and foreground crops
 * into private CPU sheets and caches them in an owned GPU presentation bank without submitting
 * PLCs or mutating native VRAM.
 */
@ModApi
public final class DetachedSectionArtBank implements AutoCloseable {
    private final Map<String, ObjectSpriteSheet> sheets;
    private final Map<String, PatternSpriteRenderer> renderers = new LinkedHashMap<>();
    private ObjectVisualGraphicsAccess.ArtBank bank;
    private GraphicsManager graphics;
    private boolean closed;

    private DetachedSectionArtBank(Map<String, ObjectSpriteSheet> sheets) {
        this.sheets = Map.copyOf(sheets);
    }

    /** Opens an owned GPU presentation art bank for the supplied detached sprite sheets. */
    public static DetachedSectionArtBank open(Map<String, ObjectSpriteSheet> sheets) {
        return new DetachedSectionArtBank(Objects.requireNonNull(sheets, "sheets"));
    }

    /**
     * Resolves detached ROM sprite sheets for {@code wanted} keys from the active provider,
     * preview sheets, and game-module standalone/boss ROM archives, without submitting native
     * PLCs or mutating live VRAM.
     */
    public static Map<String, ObjectSpriteSheet> resolveSheets(
            ObjectServices services, String game, int zone, int act, Set<String> wanted) {
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(game, "game");
        Objects.requireNonNull(wanted, "wanted");
        ObjectArtProvider provider = services.renderManager().getArtProvider();
        Map<String, ObjectSpriteSheet> sources = new LinkedHashMap<>();
        for (String key : wanted) {
            ObjectSpriteSheet sheet = provider.getSheet(key);
            if (sheet != null) sources.put(key, sheet);
        }
        try {
            if (!sources.keySet().containsAll(wanted) && ObjectArtOverlayProvider.owner(provider)
                    instanceof ObjectArtPreviewSource preview) {
                preview.editorPreviewSheets(services.currentLevel()).forEach((key, sheet) -> {
                    if (wanted.contains(key) && sheet != null) sources.putIfAbsent(key, sheet);
                });
            }
            var module = services.gameModule();
            if (module != null && game.equals(module.getGameCode())) {
                module.resolveDetachedSectionSheets(
                        services.currentLevel(), services.rom(), services.romReader(), zone, act, wanted, sources);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot prepare " + game + ":" + zone + ":" + act + " ROM art", failure);
        }
        Map<String, ObjectSpriteSheet> detached = new LinkedHashMap<>();
        for (var entry : sources.entrySet()) {
            detached.put(entry.getKey(), copyDetachedSheet(entry.getValue()));
        }
        return detached;
    }

    private static ObjectSpriteSheet copyDetachedSheet(ObjectSpriteSheet source) {
        Pattern[] srcPatterns = source.getPatterns();
        Pattern[] copiedPatterns = new Pattern[srcPatterns.length];
        for (int i = 0; i < srcPatterns.length; i++) {
            Pattern copy = new Pattern();
            copy.copyFrom(srcPatterns[i]);
            copiedPatterns[i] = copy;
        }
        int frameCount = source.getFrameCount();
        List<SpriteMappingFrame> frames = new ArrayList<>(frameCount);
        for (int i = 0; i < frameCount; i++) {
            SpriteMappingFrame frame = source.getFrame(i);
            frames.add(frame != null ? new SpriteMappingFrame(List.copyOf(frame.pieces())) : null);
        }
        return new ObjectSpriteSheet(copiedPatterns, List.copyOf(frames),
                source.getPaletteIndex(), source.getFrameDelay());
    }

    /** Returns the lazily cached renderer for {@code key}, reacquiring the art bank after a graphics reset. */
    public PatternSpriteRenderer renderer(String key, GraphicsManager host) {
        if (closed || host == null || !sheets.containsKey(key)) return null;
        if (!ObjectVisualGraphicsAccess.validArt(bank, host, this)) {
            release();
            graphics = host;
            int count = sheets.values().stream().mapToInt(sheet -> sheet.getPatterns().length).sum();
            bank = ObjectVisualGraphicsAccess.acquireArt(host, this, count);
            int base = ObjectVisualGraphicsAccess.artBase(bank, host, this);
            host.beginPatternAtlasBatch();
            try {
                for (var entry : sheets.entrySet()) {
                    var renderer = new PatternSpriteRenderer(entry.getValue(), host);
                    renderer.ensurePatternsCached(host, base);
                    renderers.put(entry.getKey(), renderer);
                    base += entry.getValue().getPatterns().length;
                }
            } catch (RuntimeException failure) {
                release();
                throw failure;
            } finally {
                host.endPatternAtlasBatch();
            }
        }
        return renderers.get(key);
    }

    private void release() {
        if (ObjectVisualGraphicsAccess.validArt(bank, graphics, this)) {
            int base = ObjectVisualGraphicsAccess.artBase(bank, graphics, this);
            int count = sheets.values().stream().mapToInt(sheet -> sheet.getPatterns().length).sum();
            for (int i = 0; i < count; i++) graphics.uncachePattern(base + i);
        }
        for (PatternSpriteRenderer renderer : renderers.values()) {
            renderer.invalidatePatternBase();
        }
        ObjectVisualGraphicsAccess.releaseArt(bank, this);
        bank = null;
        graphics = null;
        renderers.clear();
    }

    @Override
    public void close() {
        release();
        closed = true;
    }
}
