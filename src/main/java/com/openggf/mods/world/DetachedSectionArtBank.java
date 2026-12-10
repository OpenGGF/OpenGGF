package com.openggf.mods.world;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.ModApi;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.sonic3k.S3kSpriteDataLoader;
import com.openggf.game.sonic3k.Sonic3kObjectArt;
import com.openggf.game.sonic3k.Sonic3kPlcArtRegistry;
import com.openggf.game.sonic3k.Sonic3kPlcLoader;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ObjectVisualGraphicsAccess;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.metadata.ObjectArtPreviewSource;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.resources.CompressionType;
import com.openggf.level.resources.PlcParser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Supported detached ROM sprite-sheet resolver and presentation art-bank owner for directed
 * creator sections. Decodes stock/preview/S3K boss/standalone sheets and foreground crops into
 * private CPU sheets and caches them in an owned GPU presentation bank without submitting PLCs
 * or mutating native VRAM.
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
     * preview sheets, and (for S3K) standalone/boss ROM archives and DDZ foreground hull crops,
     * without submitting native PLCs or mutating live VRAM.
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
            if (!sources.keySet().containsAll(wanted) && provider instanceof ObjectArtPreviewSource preview) {
                preview.editorPreviewSheets(services.currentLevel()).forEach((key, sheet) -> {
                    if (wanted.contains(key) && sheet != null) sources.putIfAbsent(key, sheet);
                });
            }
            if ("s3k".equals(game)) {
                loadS3k(sources, wanted, services.currentLevel(), services.rom(), services.romReader(), zone, act);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot prepare " + game + ":" + zone + ":" + act + " ROM art", failure);
        }
        return sources;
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

    private static void loadS3k(Map<String, ObjectSpriteSheet> sheets, Set<String> wanted, Level level,
            Rom rom, RomByteReader reader, int zone, int act) throws IOException {
        var art = new Sonic3kObjectArt(level, reader);
        for (var entry : Sonic3kPlcArtRegistry.getPlan(zone, act).standaloneArt()) {
            if (wanted.contains(entry.key())) sheets.put(entry.key(), art.loadStandaloneSheet(rom, entry));
        }
        if (wanted.contains("robotnik_ship")) {
            standalone(sheets, art, rom, "robotnik_ship", Sonic3kConstants.ART_NEM_ROBOTNIK_SHIP_ADDR,
                    CompressionType.NEMESIS, Sonic3kConstants.MAP_ROBOTNIK_SHIP_ADDR, 0, -1);
        }
        if (wanted.contains("cnz_end_boss")) {
            var parts = PlcParser.decompressAll(rom,
                    Sonic3kPlcLoader.parsePlc(rom, Sonic3kConstants.PLC_CNZ_END_BOSS));
            if (!parts.isEmpty()) sheets.put("cnz_end_boss", new ObjectSpriteSheet(parts.getFirst(),
                    S3kSpriteDataLoader.loadMappingFrames(reader, Sonic3kConstants.MAP_CNZ_END_BOSS_ADDR), 1, 1));
        }
        if (wanted.contains("lrz_end_boss")) {
            for (var entry : Sonic3kPlcArtRegistry.getPlan(0x16, 0).standaloneArt()) {
                if (entry.key().equals("lrz_end_boss")) sheets.put(entry.key(), art.loadStandaloneSheet(rom, entry));
            }
        }
        if (wanted.contains("dez_end_boss")) {
            standalone(sheets, art, rom, "dez_end_boss", Sonic3kConstants.ART_KOSM_DEZ_END_BOSS_ADDR,
                    CompressionType.KOSINSKI_MODULED, Sonic3kConstants.MAP_DEZ_END_BOSS_ADDR, 1, 40);
        }
        if (wanted.contains("dez_miniboss")) {
            standalone(sheets, art, rom, "dez_miniboss", Sonic3kConstants.ART_KOSM_DEZ_MINIBOSS_ADDR,
                    CompressionType.KOSINSKI_MODULED, Sonic3kConstants.MAP_DEZ_MINIBOSS_ADDR, 1, 39);
        }
        if (wanted.contains("dez_robotnik_run")) {
            standalone(sheets, art, rom, "dez_robotnik_run", Sonic3kConstants.ART_NEM_FBZ_ROBOTNIK_RUN_ADDR,
                    CompressionType.NEMESIS, Sonic3kConstants.MAP_FBZ_ROBOTNIK_RUN_ADDR, 0, 7);
        }
        if (wanted.contains("typing_ddz_hull")) sheets.put("typing_ddz_hull", ddzHull(level));
        if (zone == 0x0C && wanted.contains("ddz_misc")) {
            ObjectSpriteSheet misc = sheets.get("ddz_misc");
            sheets.put("ddz_misc", new ObjectSpriteSheet(misc.getPatterns(), frames(misc), 2, misc.getFrameDelay()));
        }
        if (wanted.contains("typing_ddz_asteroid")) {
            ObjectSpriteSheet misc = art.loadStandaloneSheet(rom,
                    Sonic3kPlcArtRegistry.getPlan(0x0C, 0).standaloneArt().stream()
                            .filter(entry -> entry.key().equals("ddz_misc")).findFirst().orElseThrow());
            sheets.put("typing_ddz_asteroid", new ObjectSpriteSheet(misc.getPatterns(),
                    frames(misc), 1, misc.getFrameDelay()));
        }
    }

    private record Tile(Pattern pixels, boolean flipX, boolean flipY, int palette, boolean priority) { }

    private static ObjectSpriteSheet ddzHull(Level level) {
        List<Pattern> patterns = new ArrayList<>();
        List<SpriteMappingFrame> frames = new ArrayList<>();
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            int sourceX = 0x200 + (quadrant & 1) * 128;
            int sourceY = 0x100 + (quadrant >> 1) * 128;
            List<SpriteMappingPiece> pieces = new ArrayList<>();
            for (int py = 0; py < 128; py += 32) for (int px = 0; px < 128; px += 32) {
                Tile[][] tiles = new Tile[4][4];
                Set<Integer> attributes = new LinkedHashSet<>();
                for (int tx = 0; tx < 4; tx++) for (int ty = 0; ty < 4; ty++) {
                    Tile tile = planeTile(level, sourceX + px + tx * 8, sourceY + py + ty * 8);
                    tiles[tx][ty] = tile;
                    if (hasPixels(tile.pixels())) attributes.add(tile.palette() | (tile.priority() ? 4 : 0));
                }
                for (int attribute : attributes) {
                    int base = patterns.size();
                    for (int tx = 0; tx < 4; tx++) for (int ty = 0; ty < 4; ty++) {
                        Tile tile = tiles[tx][ty];
                        Pattern packed = new Pattern();
                        if (tile.pixels() != null && (tile.palette() | (tile.priority() ? 4 : 0)) == attribute) {
                            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                                packed.setPixel(x, y, tile.pixels().getPixel(tile.flipX() ? 7 - x : x,
                                        tile.flipY() ? 7 - y : y));
                            }
                        }
                        patterns.add(packed);
                    }
                    pieces.add(new SpriteMappingPiece(px, py, 4, 4, base, false, false,
                            attribute & 3, (attribute & 4) != 0));
                }
            }
            frames.add(new SpriteMappingFrame(List.copyOf(pieces)));
        }
        return new ObjectSpriteSheet(patterns.toArray(Pattern[]::new), List.copyOf(frames), 0, 1);
    }

    private static Tile planeTile(Level level, int x, int y) {
        int block = level.getMap().getValue(0, x / 128, y / 128) & 0xFF;
        var chunk = level.getBlock(block).getChunkDesc((x & 127) / 16, (y & 127) / 16);
        int tx = (x & 15) / 8, ty = (y & 15) / 8;
        var pattern = level.getChunk(chunk.getChunkIndex()).getPatternDesc(
                chunk.getHFlip() ? 1 - tx : tx, chunk.getVFlip() ? 1 - ty : ty);
        return new Tile(level.getPattern(pattern.getPatternIndex()),
                chunk.getHFlip() ^ pattern.getHFlip(), chunk.getVFlip() ^ pattern.getVFlip(),
                pattern.getPaletteIndex(), pattern.getPriority());
    }

    private static boolean hasPixels(Pattern pattern) {
        if (pattern == null) return false;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) if (pattern.getPixel(x, y) != 0) return true;
        return false;
    }

    private static List<SpriteMappingFrame> frames(ObjectSpriteSheet sheet) {
        List<SpriteMappingFrame> frames = new ArrayList<>();
        for (int i = 0; i < sheet.getFrameCount(); i++) frames.add(sheet.getFrame(i));
        return List.copyOf(frames);
    }

    private static void standalone(Map<String, ObjectSpriteSheet> sheets, Sonic3kObjectArt art, Rom rom,
            String key, int address, CompressionType compression, int map, int palette,
            int frames) throws IOException {
        sheets.put(key, art.loadStandaloneSheet(rom, new Sonic3kPlcArtRegistry.StandaloneArtEntry(
                key, address, compression, 0, map, palette, -1, frames)));
    }
}
