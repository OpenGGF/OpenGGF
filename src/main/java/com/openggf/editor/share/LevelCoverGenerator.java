package com.openggf.editor.share;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.game.GameModule;
import com.openggf.game.LookArt;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelCreations;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.metadata.ObjectPreview;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpriteMappingRasterizer;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Software-renders a deterministic 320x224 Genesis-style cover picture from a level's map,
 * wrapped background, foreground terrain, rings, custom creations, and ROM object art, framed
 * cleanly around the player's starting area so covers show horizon, terrain, rings and objects
 * rather than plain sky or solid ground.
 *
 * <p>Requires no OpenGL context or AWT, so sharing works identically headless, on desktop,
 * and on Android.
 */
public final class LevelCoverGenerator {
    public static final int COVER_WIDTH = 320;
    public static final int COVER_HEIGHT = 224;
    private static final int RING_GOLD = 0xFFFFD840;
    private static final int RING_OUTLINE = 0xFF8C4C00;
    private static final int START_ACCENT = 0xFF38A8FF;

    private LevelCoverGenerator() { }

    /** Renders a cover {@link PixelImage} framed near {@code (startX, startY)} without host object art. */
    public static PixelImage render(Level level, int startX, int startY) {
        return render(level, startX, startY, null);
    }

    /**
     * Renders a cover {@link PixelImage} framed near {@code (startX, startY)}, including real
     * ROM object sprites when {@code host} and {@link LevelObjectArt} are present.
     */
    public static PixelImage render(Level level, int startX, int startY, GameModule host) {
        return renderInternal(level, startX, startY, host, false);
    }

    /**
     * Renders a cover centred on an explicit editor camera view {@code (centerX, centerY)} when
     * the creator explicitly chooses "Use this view".
     */
    public static PixelImage renderAtView(Level level, int centerX, int centerY, GameModule host) {
        return renderInternal(level, centerX, centerY, host, true);
    }

    private static PixelImage renderInternal(Level level, int focusX, int focusY,
                                             GameModule host, boolean exactView) {
        Objects.requireNonNull(level, "level");
        int[] pixels = new int[COVER_WIDTH * COVER_HEIGHT];
        int backdrop = backdropArgb(level);
        Arrays.fill(pixels, backdrop);

        var map = level.getMap();
        int blockSize = level.getBlockPixelSize();
        int mapPixelW = map.getWidth() * blockSize;
        int mapPixelH = map.getHeight() * blockSize;
        if (mapPixelW <= 0 || mapPixelH <= 0 || level.getBlockCount() == 0 || level.getChunkCount() == 0) {
            return new PixelImage(COVER_WIDTH, COVER_HEIGHT, pixels);
        }

        int[] cam = exactView
                ? clampCamera(level, focusX - COVER_WIDTH / 2, focusY - COVER_HEIGHT / 2, mapPixelW, mapPixelH)
                : chooseFramingCamera(level, focusX, focusY, mapPixelW, mapPixelH);
        int camX = cam[0];
        int camY = cam[1];

        int[] paletteCache = buildPaletteCache(level);
        if (map.getLayerCount() > 1) {
            drawBackgroundLayer(level, camX / 2, camY / 4, pixels, paletteCache);
        }
        drawForegroundLayer(level, camX, camY, pixels, paletteCache, false);
        int drawnObjects = drawObjects(level, host, camX, camY, pixels, paletteCache);
        int drawnRings = drawRings(level, camX, camY, pixels, paletteCache);
        drawForegroundLayer(level, camX, camY, pixels, paletteCache, true);

        // Draw subtle start marker only when the area has no objects or rings yet (e.g. blank template).
        if (!exactView && drawnObjects == 0 && drawnRings == 0) {
            drawStartMarker(focusX - camX, focusY - camY, pixels);
        }
        return new PixelImage(COVER_WIDTH, COVER_HEIGHT, pixels);
    }

    /** Encodes the generated cover picture directly to PNG bytes. */
    public static byte[] renderPng(Level level, int startX, int startY) {
        return PngCodec.encode(render(level, startX, startY, null));
    }

    private static int[] clampCamera(Level level, int desiredX, int desiredY, int mapPixelW, int mapPixelH) {
        int maxCamX = Math.max(0, mapPixelW - COVER_WIDTH);
        int maxCamY = Math.max(0, mapPixelH - COVER_HEIGHT);
        int boundMinX = Math.max(0, Math.min(level.getMinX(), maxCamX));
        int boundMaxX = Math.max(boundMinX, Math.min(level.getMaxX(), maxCamX));
        int boundMinY = Math.max(0, Math.min(level.getMinY(), maxCamY));
        int boundMaxY = Math.max(boundMinY, Math.min(level.getMaxY(), maxCamY));
        return new int[]{
                Math.clamp(desiredX, boundMinX, boundMaxX),
                Math.clamp(desiredY, boundMinY, boundMaxY)
        };
    }

    /**
     * Picks the most inviting camera window near {@code (startX, startY)}: balances foreground
     * terrain (avoiding plain sky and solid underground) while capturing nearby rings and objects
     * ahead of the player start.
     */
    private static int[] chooseFramingCamera(Level level, int startX, int startY, int mapPixelW, int mapPixelH) {
        int maxCamX = Math.max(0, mapPixelW - COVER_WIDTH);
        int maxCamY = Math.max(0, mapPixelH - COVER_HEIGHT);
        int minCamX = Math.max(0, Math.min(level.getMinX(), maxCamX));
        int maxBoundX = Math.max(minCamX, Math.min(level.getMaxX(), maxCamX));
        int minCamY = Math.max(0, Math.min(level.getMinY(), maxCamY));
        int maxBoundY = Math.max(minCamY, Math.min(level.getMaxY(), maxCamY));

        // Candidate camera origins keeping the start area in view while allowing modest look-ahead
        // when the player spawns in a narrow shaft or drop-in chute.
        int[] xOffsets = {-96, -64, -32, 0, 32, 64, 96, 128};
        int[] yOffsets = {-168, -148, -132, -112, -92, -72, -32, 16};

        int bestX = Math.clamp(startX - COVER_WIDTH / 3, minCamX, maxBoundX);
        int bestY = Math.clamp(startY - COVER_HEIGHT / 2, minCamY, maxBoundY);
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int dx : xOffsets) {
            int cx = Math.clamp(startX + dx, minCamX, maxBoundX);
            for (int dy : yOffsets) {
                int cy = Math.clamp(startY + dy, minCamY, maxBoundY);
                double score = scoreWindow(level, cx, cy, startX, startY);
                if (score > bestScore) {
                    bestScore = score;
                    bestX = cx;
                    bestY = cy;
                }
            }
        }

        // If the start region itself is pure empty sky, pan toward the nearest ring or object.
        if (sampleForegroundCoverage(level, bestX, bestY) < 0.03) {
            int[] fallback = nearestPopulatedPoint(level, startX, startY);
            if (fallback != null) {
                int cx = Math.clamp(fallback[0] - COVER_WIDTH / 2, minCamX, maxBoundX);
                int cy = Math.clamp(fallback[1] - COVER_HEIGHT / 2, minCamY, maxBoundY);
                if (scoreWindow(level, cx, cy, startX, startY) > bestScore) {
                    bestX = cx;
                    bestY = cy;
                }
            }
        }
        return new int[]{bestX, bestY};
    }

    private static double scoreWindow(Level level, int camX, int camY, int startX, int startY) {
        double fgCoverage = sampleForegroundCoverage(level, camX, camY);
        double topHalfCoverage = sampleBandCoverage(level, camX, camY, 0, COVER_HEIGHT / 2);
        double bottomHalfCoverage = sampleBandCoverage(level, camX, camY, COVER_HEIGHT / 2, COVER_HEIGHT);

        double score = 0.0;
        // Sweet spot: ~25%-62% foreground terrain; penalise empty sky and solid walls heavily.
        if (fgCoverage < 0.08) {
            score -= 80.0 * (0.08 - fgCoverage) / 0.08;
        } else if (fgCoverage > 0.78) {
            score -= 80.0 * (fgCoverage - 0.78) / 0.22;
        } else {
            double distFromIdeal = Math.abs(fgCoverage - 0.42);
            score += 45.0 - distFromIdeal * 70.0;
        }

        // Prefer open sky/air in the upper half and solid terrain in the lower half.
        if (bottomHalfCoverage > topHalfCoverage) {
            score += Math.min(20.0, (bottomHalfCoverage - topHalfCoverage) * 35.0);
        }
        if (topHalfCoverage > 0.75) {
            score -= 25.0; // Avoid burying the camera inside a ceiling/underground block.
        }

        // Reward visible rings and objects in frame.
        int visibleRings = 0;
        if (level.getRings() != null) {
            for (RingSpawn ring : level.getRings()) {
                int sx = ring.x() - camX;
                int sy = ring.y() - camY;
                if (sx >= 16 && sx <= COVER_WIDTH - 16 && sy >= 16 && sy <= COVER_HEIGHT - 16) {
                    visibleRings++;
                }
            }
        }
        score += Math.min(36.0, visibleRings * 4.5);

        int visibleObjects = 0;
        if (level.getObjects() != null) {
            for (ObjectSpawn obj : level.getObjects()) {
                int sx = obj.x() - camX;
                int sy = obj.y() - camY;
                if (sx >= 16 && sx <= COVER_WIDTH - 16 && sy >= 16 && sy <= COVER_HEIGHT - 16) {
                    visibleObjects++;
                }
            }
        }
        score += Math.min(40.0, visibleObjects * 8.0);

        // Keep the player start comfortably visible in the left-to-middle portion of the cover.
        int startScreenX = startX - camX;
        int startScreenY = startY - camY;
        if (startScreenX >= 24 && startScreenX <= 176 && startScreenY >= 40 && startScreenY <= 196) {
            score += 22.0 - Math.abs(startScreenX - 88) * 0.07 - Math.abs(startScreenY - 144) * 0.06;
        } else {
            score -= 10.0;
        }
        return score;
    }

    private static double sampleForegroundCoverage(Level level, int camX, int camY) {
        return sampleBandCoverage(level, camX, camY, 0, COVER_HEIGHT);
    }

    private static double sampleBandCoverage(Level level, int camX, int camY, int yStart, int yEnd) {
        var map = level.getMap();
        int blockSize = level.getBlockPixelSize();
        int chunksPerSide = level.getChunksPerBlockSide();
        int mapW = map.getWidth();
        int mapH = map.getHeight();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();
        int patternCount = level.getPatternCount();

        int hits = 0;
        int total = 0;
        for (int sy = yStart + 4; sy < yEnd; sy += 8) {
            int wy = camY + sy;
            if (wy < 0) { total += COVER_WIDTH / 8; continue; }
            int by = wy / blockSize;
            int inBlockY = wy - by * blockSize;
            int cy = inBlockY / 16;
            int inChunkY = inBlockY & 15;
            for (int sx = 4; sx < COVER_WIDTH; sx += 8) {
                total++;
                int wx = camX + sx;
                if (wx < 0 || by >= mapH) continue;
                int bx = wx / blockSize;
                if (bx >= mapW) continue;
                int blockIdx = Byte.toUnsignedInt(map.getValue(0, bx, by));
                if (blockIdx >= blockCount) continue;
                Block block = level.getBlock(blockIdx);
                if (block == null) continue;
                int inBlockX = wx - bx * blockSize;
                int cx = inBlockX / 16;
                if (cx >= chunksPerSide || cy >= chunksPerSide) continue;
                ChunkDesc chunkDesc = block.getChunkDesc(cx, cy);
                int chunkIdx = chunkDesc.getChunkIndex();
                if (chunkIdx < 0 || chunkIdx >= chunkCount) continue;
                Chunk chunk = level.getChunk(chunkIdx);
                if (chunk == null) continue;
                int lx = chunkDesc.getHFlip() ? 15 - (inBlockX & 15) : (inBlockX & 15);
                int ly = chunkDesc.getVFlip() ? 15 - inChunkY : inChunkY;
                PatternDesc pDesc = chunk.getPatternDesc(lx >> 3, ly >> 3);
                int pIdx = pDesc.getPatternIndex();
                if (pIdx < 0 || pIdx >= patternCount) continue;
                Pattern pat = level.getPattern(pIdx);
                if (pat == null) continue;
                int px = pDesc.getHFlip() ? 7 - (lx & 7) : (lx & 7);
                int py = pDesc.getVFlip() ? 7 - (ly & 7) : (ly & 7);
                if (Byte.toUnsignedInt(pat.getPixel(px, py)) != 0) hits++;
            }
        }
        return total == 0 ? 0.0 : (double) hits / total;
    }

    private static int[] nearestPopulatedPoint(Level level, int startX, int startY) {
        int bestX = -1, bestY = -1;
        long bestDist = Long.MAX_VALUE;
        if (level.getObjects() != null) {
            for (ObjectSpawn obj : level.getObjects()) {
                long dx = obj.x() - startX;
                long dy = obj.y() - startY;
                long d = dx * dx + dy * dy;
                if (d < bestDist) { bestDist = d; bestX = obj.x(); bestY = obj.y(); }
            }
        }
        if (level.getRings() != null) {
            for (RingSpawn ring : level.getRings()) {
                long dx = ring.x() - startX;
                long dy = ring.y() - startY;
                long d = dx * dx + dy * dy;
                if (d < bestDist) { bestDist = d; bestX = ring.x(); bestY = ring.y(); }
            }
        }
        return bestX >= 0 ? new int[]{bestX, bestY} : null;
    }

    private static void drawBackgroundLayer(Level level, int camX, int camY, int[] pixels, int[] paletteCache) {
        var map = level.getMap();
        int mapW = map.getWidth();
        int mapH = map.getHeight();
        if (mapW <= 0 || mapH <= 0) return;

        // Find active non-zero BG columns/rows so smaller BG maps wrap seamlessly across the full 320px width.
        int activeW = mapW;
        while (activeW > 1 && isColumnEmpty(map, 1, activeW - 1)) activeW--;
        int activeH = mapH;
        while (activeH > 1 && isRowEmpty(map, 1, activeH - 1, activeW)) activeH--;

        int blockSize = level.getBlockPixelSize();
        int chunksPerSide = level.getChunksPerBlockSide();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();
        int patternCount = level.getPatternCount();
        int bgPixelW = activeW * blockSize;
        int bgPixelH = activeH * blockSize;
        int maxBgY = Math.max(0, bgPixelH - COVER_HEIGHT);
        int bgCamY = Math.clamp(camY / 8, 0, maxBgY);

        for (int screenY = 0; screenY < COVER_HEIGHT; screenY++) {
            int worldY = bgCamY + screenY;
            if (worldY < 0 || worldY >= bgPixelH) continue;
            int by = worldY / blockSize;
            int inBlockY = worldY - by * blockSize;
            int cy = inBlockY / 16;
            int inChunkY = inBlockY & 15;
            int rowBase = screenY * COVER_WIDTH;

            for (int screenX = 0; screenX < COVER_WIDTH; screenX++) {
                int worldX = Math.floorMod(camX + screenX, bgPixelW);
                int bx = worldX / blockSize;
                int blockIdx = Byte.toUnsignedInt(map.getValue(1, bx, by));
                if (blockIdx >= blockCount) continue;
                Block block = level.getBlock(blockIdx);
                if (block == null) continue;

                int inBlockX = worldX - bx * blockSize;
                int cx = inBlockX / 16;
                if (cx >= chunksPerSide || cy >= chunksPerSide) continue;
                ChunkDesc chunkDesc = block.getChunkDesc(cx, cy);
                int chunkIdx = chunkDesc.getChunkIndex();
                if (chunkIdx < 0 || chunkIdx >= chunkCount) continue;
                Chunk chunk = level.getChunk(chunkIdx);
                if (chunk == null) continue;

                int localX = chunkDesc.getHFlip() ? 15 - (inBlockX & 15) : (inBlockX & 15);
                int localY = chunkDesc.getVFlip() ? 15 - inChunkY : inChunkY;

                PatternDesc pDesc = chunk.getPatternDesc(localX >> 3, localY >> 3);
                int patternIdx = pDesc.getPatternIndex();
                if (patternIdx < 0 || patternIdx >= patternCount) continue;
                Pattern pattern = level.getPattern(patternIdx);
                if (pattern == null) continue;

                int px = pDesc.getHFlip() ? 7 - (localX & 7) : (localX & 7);
                int py = pDesc.getVFlip() ? 7 - (localY & 7) : (localY & 7);

                int colorIndex = Byte.toUnsignedInt(pattern.getPixel(px, py));
                if (colorIndex == 0) continue;
                int palIndex = pDesc.getPaletteIndex() & 3;
                pixels[rowBase + screenX] = paletteCache[(palIndex << 4) | (colorIndex & 15)];
            }
        }
    }

    private static boolean isColumnEmpty(com.openggf.level.Map map, int layer, int bx) {
        for (int by = 0; by < map.getHeight(); by++) {
            if (map.getValue(layer, bx, by) != 0) return false;
        }
        return true;
    }

    private static boolean isRowEmpty(com.openggf.level.Map map, int layer, int by, int maxW) {
        for (int bx = 0; bx < maxW; bx++) {
            if (map.getValue(layer, bx, by) != 0) return false;
        }
        return true;
    }

    private static void drawForegroundLayer(Level level, int camX, int camY, int[] pixels,
                                            int[] paletteCache, boolean highPriorityPass) {
        var map = level.getMap();
        int blockSize = level.getBlockPixelSize();
        int chunksPerSide = level.getChunksPerBlockSide();
        int mapW = map.getWidth();
        int mapH = map.getHeight();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();
        int patternCount = level.getPatternCount();

        for (int screenY = 0; screenY < COVER_HEIGHT; screenY++) {
            int worldY = camY + screenY;
            if (worldY < 0) continue;
            int by = worldY / blockSize;
            if (by >= mapH) continue;
            int inBlockY = worldY - by * blockSize;
            int cy = inBlockY / 16;
            int inChunkY = inBlockY & 15;
            int rowBase = screenY * COVER_WIDTH;

            for (int screenX = 0; screenX < COVER_WIDTH; screenX++) {
                int worldX = camX + screenX;
                if (worldX < 0) continue;
                int bx = worldX / blockSize;
                if (bx >= mapW) continue;
                int blockIdx = Byte.toUnsignedInt(map.getValue(0, bx, by));
                if (blockIdx >= blockCount) continue;
                Block block = level.getBlock(blockIdx);
                if (block == null) continue;

                int inBlockX = worldX - bx * blockSize;
                int cx = inBlockX / 16;
                if (cx >= chunksPerSide || cy >= chunksPerSide) continue;
                ChunkDesc chunkDesc = block.getChunkDesc(cx, cy);
                int chunkIdx = chunkDesc.getChunkIndex();
                if (chunkIdx < 0 || chunkIdx >= chunkCount) continue;
                Chunk chunk = level.getChunk(chunkIdx);
                if (chunk == null) continue;

                int localX = chunkDesc.getHFlip() ? 15 - (inBlockX & 15) : (inBlockX & 15);
                int localY = chunkDesc.getVFlip() ? 15 - inChunkY : inChunkY;

                PatternDesc pDesc = chunk.getPatternDesc(localX >> 3, localY >> 3);
                if (pDesc.getPriority() != highPriorityPass) continue;
                int patternIdx = pDesc.getPatternIndex();
                if (patternIdx < 0 || patternIdx >= patternCount) continue;
                Pattern pattern = level.getPattern(patternIdx);
                if (pattern == null) continue;

                int px = pDesc.getHFlip() ? 7 - (localX & 7) : (localX & 7);
                int py = pDesc.getVFlip() ? 7 - (localY & 7) : (localY & 7);

                int colorIndex = Byte.toUnsignedInt(pattern.getPixel(px, py));
                if (colorIndex == 0) continue;
                int palIndex = pDesc.getPaletteIndex() & 3;
                pixels[rowBase + screenX] = paletteCache[(palIndex << 4) | (colorIndex & 15)];
            }
        }
    }

    private static int drawObjects(Level level, GameModule host, int camX, int camY,
                                   int[] pixels, int[] paletteCache) {
        if (level.getObjects() == null || level.getObjects().isEmpty()) return 0;
        CreationLibrary creations = LevelCreations.library(level);
        LookSet looks = LevelCreations.looks(level);
        Map<String, ObjectSpriteSheet> art = Map.of();
        EditorStockObjectPalette stockPalette = null;
        if (host != null) {
            Map<String, ObjectSpriteSheet> sourceArt = LevelObjectArt.sheets(level);
            if (!sourceArt.isEmpty()) {
                Map<String, ObjectSpriteSheet> overlaid = new HashMap<>(sourceArt);
                looks.entries().forEach((key, look) -> overlaid.computeIfPresent(key,
                        (ignored, sheet) -> LookArt.sheet(sheet, look, 0)));
                art = overlaid;
                stockPalette = new EditorStockObjectPalette(host.createObjectRegistry());
            }
        }
        ObjectSpriteSheet ringSheet = buildRingSheet(level);
        int drawn = 0;

        for (ObjectSpawn spawn : level.getObjects()) {
            int sx = spawn.x() - camX;
            int sy = spawn.y() - camY;
            if (sx < -64 || sx >= COVER_WIDTH + 64 || sy < -64 || sy >= COVER_HEIGHT + 64) continue;

            if (spawn.authoredProperties() instanceof AuthoredObjectProperties.Creation ref) {
                CreationDefinition def = creations.find(ref.creationId());
                if (def != null && !def.frames().isEmpty()) {
                    drawCreation(def, creations, paletteCache, sx, sy,
                            (spawn.renderFlags() & 1) != 0, (spawn.renderFlags() & 2) != 0, pixels);
                    drawn++;
                    continue;
                }
            }
            if (stockPalette != null) {
                if (drawStockObject(spawn, stockPalette, art, ringSheet, looks, paletteCache, sx, sy, pixels)) {
                    drawn++;
                }
            }
        }
        return drawn;
    }

    private static boolean drawStockObject(ObjectSpawn spawn, EditorStockObjectPalette stockPalette,
                                           Map<String, ObjectSpriteSheet> art, ObjectSpriteSheet ringSheet,
                                           LookSet looks, int[] basePalette, int sx, int sy, int[] pixels) {
        ObjectPreview pose = stockPalette.preview(spawn);
        if (pose == null || pose.parts().isEmpty()) return false;

        List<SpriteMappingPiece> pieces = new ArrayList<>();
        List<Pattern> tiles = new ArrayList<>();
        IdentityHashMap<ObjectSpriteSheet, Integer> offsets = new IdentityHashMap<>();
        int[] palette = basePalette;

        for (ObjectPreview.Part part : pose.parts()) {
            ObjectSpriteSheet sheet = "ring".equals(part.artKey()) ? ringSheet : art.get(part.artKey());
            if (sheet == null || part.frame() < 0 || part.frame() >= sheet.getFrameCount()
                    || sheet.getFrame(part.frame()).pieces().isEmpty()) {
                return false;
            }
            int offset = offsets.computeIfAbsent(sheet, source -> {
                int base = tiles.size();
                Collections.addAll(tiles, source.getPatterns());
                return base;
            });
            int paletteLine = part.paletteLine() < 0 ? sheet.getPaletteIndex() : part.paletteLine();
            LookSet.Look look = looks.find(part.artKey());
            if (look != null && look.colors() != null) {
                if (palette == basePalette) palette = basePalette.clone();
                int line = (Math.max(0, paletteLine)
                        + sheet.getFrame(part.frame()).pieces().getFirst().paletteIndex()) & 3;
                for (int n = 1; n < 16; n++) {
                    palette[line * 16 + n] = 0xFF000000 | CreationPalette.rgb(look.colors().color(n));
                }
            }
            for (SpriteMappingPiece piece : sheet.getFrame(part.frame()).pieces()) {
                int x = part.x() + (part.hFlip() ? -piece.xOffset() - piece.widthTiles() * 8 : piece.xOffset());
                int y = part.y() + (part.vFlip() ? -piece.yOffset() - piece.heightTiles() * 8 : piece.yOffset());
                pieces.add(new SpriteMappingPiece(x, y, piece.widthTiles(), piece.heightTiles(),
                        piece.tileIndex() + offset, part.hFlip() ^ piece.hFlip(), part.vFlip() ^ piece.vFlip(),
                        (paletteLine + piece.paletteIndex()) & 3, piece.priority()));
            }
        }
        var raster = SpriteMappingRasterizer.rasterize(new SpriteMappingFrame(pieces),
                tiles.toArray(Pattern[]::new), palette, 0, 0);
        if (raster.width() <= 0 || raster.height() <= 0 || raster.width() > 256 || raster.height() > 256) {
            return false;
        }
        boolean hFlip = (spawn.renderFlags() & 1) != 0;
        boolean vFlip = (spawn.renderFlags() & 2) != 0;
        int originX = hFlip ? raster.width() - raster.originX() : raster.originX();
        int originY = vFlip ? raster.height() - raster.originY() : raster.originY();
        int left = sx - originX;
        int top = sy - originY;
        boolean paintedAny = false;
        for (int y = 0; y < raster.height(); y++) {
            int dy = top + y;
            if (dy < 0 || dy >= COVER_HEIGHT) continue;
            int srcY = vFlip ? raster.height() - 1 - y : y;
            for (int x = 0; x < raster.width(); x++) {
                int dx = left + x;
                if (dx < 0 || dx >= COVER_WIDTH) continue;
                int srcX = hFlip ? raster.width() - 1 - x : x;
                int argb = raster.argb()[srcY * raster.width() + srcX];
                if ((argb >>> 24) != 0) {
                    pixels[dy * COVER_WIDTH + dx] = argb;
                    paintedAny = true;
                }
            }
        }
        return paintedAny;
    }

    private static void drawCreation(CreationDefinition sprite, CreationLibrary library, int[] paletteCache,
                                     int sx, int sy, boolean hFlip, boolean vFlip, int[] pixels) {
        int frameIdx = sprite.animation(CreationDefinition.Role.IDLE).steps().getFirst().frame();
        var frame = sprite.frames().get(Math.clamp(frameIdx, 0, sprite.frames().size() - 1)).authored();
        int w = sprite.width();
        int h = sprite.height();
        int left = sx - w / 2;
        int top = sy - h / 2;
        for (int y = 0; y < h; y++) {
            int dy = top + y;
            if (dy < 0 || dy >= COVER_HEIGHT) continue;
            int srcY = vFlip ? h - 1 - y : y;
            for (int x = 0; x < w; x++) {
                int dx = left + x;
                if (dx < 0 || dx >= COVER_WIDTH) continue;
                int srcX = hFlip ? w - 1 - x : x;
                int color = frame.pixel(srcY * w + srcX);
                if (color == 0) continue;
                int argb = sprite.usesCustomPalette()
                        ? 0xFF000000 | CreationPalette.rgb(library.palettes().get(sprite.palette() - 4).color(color))
                        : paletteCache[((sprite.palette() & 3) << 4) | (color & 15)];
                pixels[dy * COVER_WIDTH + dx] = argb;
            }
        }
    }

    private static ObjectSpriteSheet buildRingSheet(Level level) {
        var rings = level.getRingSpriteSheet();
        if (rings == null || rings.getFrameCount() == 0) return null;
        return new ObjectSpriteSheet(rings.getPatterns(),
                List.of(new SpriteMappingFrame(rings.getFrame(0).pieces().stream()
                        .map(p -> new SpriteMappingPiece(p.xOffset(), p.yOffset(), p.widthTiles(),
                                p.heightTiles(), p.tileIndex(), p.hFlip(), p.vFlip(), p.paletteIndex())).toList())),
                rings.getPaletteIndex(), 0);
    }

    private static int drawRings(Level level, int camX, int camY, int[] pixels, int[] paletteCache) {
        if (level.getRings() == null || level.getRings().isEmpty()) return 0;
        ObjectSpriteSheet ringSheet = buildRingSheet(level);
        SpriteMappingRasterizer.RasterizedFrame ringRaster = null;
        if (ringSheet != null && !ringSheet.getFrame(0).pieces().isEmpty()) {
            int line = ringSheet.getPaletteIndex() & 3;
            List<SpriteMappingPiece> pieces = ringSheet.getFrame(0).pieces().stream()
                    .map(p -> new SpriteMappingPiece(p.xOffset(), p.yOffset(), p.widthTiles(), p.heightTiles(),
                            p.tileIndex(), p.hFlip(), p.vFlip(), (line + p.paletteIndex()) & 3, p.priority()))
                    .toList();
            ringRaster = SpriteMappingRasterizer.rasterize(new SpriteMappingFrame(pieces),
                    ringSheet.getPatterns(), paletteCache, 0, 0);
        }

        int drawn = 0;
        for (RingSpawn ring : level.getRings()) {
            int sx = ring.x() - camX;
            int sy = ring.y() - camY;
            if (sx < -12 || sx >= COVER_WIDTH + 12 || sy < -12 || sy >= COVER_HEIGHT + 12) continue;
            drawn++;
            if (ringRaster != null && ringRaster.width() > 0 && ringRaster.height() > 0) {
                int left = sx - ringRaster.originX();
                int top = sy - ringRaster.originY();
                for (int y = 0; y < ringRaster.height(); y++) {
                    int dy = top + y;
                    if (dy < 0 || dy >= COVER_HEIGHT) continue;
                    for (int x = 0; x < ringRaster.width(); x++) {
                        int dx = left + x;
                        if (dx < 0 || dx >= COVER_WIDTH) continue;
                        int argb = ringRaster.argb()[y * ringRaster.width() + x];
                        if ((argb >>> 24) != 0) pixels[dy * COVER_WIDTH + dx] = argb;
                    }
                }
            } else {
                for (int dy = -4; dy <= 4; dy++) {
                    for (int dx = -4; dx <= 4; dx++) {
                        int distSq = dx * dx + dy * dy;
                        if (distSq >= 6 && distSq <= 16) {
                            plot(pixels, sx + dx, sy + dy, distSq >= 13 ? RING_OUTLINE : RING_GOLD);
                        }
                    }
                }
            }
        }
        return drawn;
    }

    private static void drawStartMarker(int cx, int cy, int[] pixels) {
        if (cx < 0 || cx >= COVER_WIDTH || cy < 0 || cy >= COVER_HEIGHT) return;
        for (int dy = -2; dy <= 2; dy++) {
            int span = 2 - Math.abs(dy);
            for (int dx = -span; dx <= span; dx++) {
                plot(pixels, cx + dx, cy + dy, (dx == 0 && dy == 0) ? 0xFFFFFFFF : START_ACCENT);
            }
        }
    }

    private static void plot(int[] pixels, int x, int y, int argb) {
        if (x >= 0 && x < COVER_WIDTH && y >= 0 && y < COVER_HEIGHT) {
            pixels[y * COVER_WIDTH + x] = argb;
        }
    }

    private static int backdropArgb(Level level) {
        for (int palIndex : new int[]{2, 0, 1, 3}) {
            if (level.getPaletteCount() > palIndex && level.getPalette(palIndex) != null) {
                Palette.Color c = level.getPalette(palIndex).getColor(0);
                int r = Byte.toUnsignedInt(c.r);
                int g = Byte.toUnsignedInt(c.g);
                int b = Byte.toUnsignedInt(c.b);
                if ((r | g | b) != 0) {
                    return 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
        }
        return 0xFF182848;
    }

    private static int[] buildPaletteCache(Level level) {
        int[] cache = new int[64];
        int count = Math.min(4, level.getPaletteCount());
        for (int p = 0; p < count; p++) {
            Palette palette = level.getPalette(p);
            if (palette == null) continue;
            for (int c = 0; c < 16; c++) {
                Palette.Color color = palette.getColor(c);
                cache[(p << 4) | c] = 0xFF000000
                        | (Byte.toUnsignedInt(color.r) << 16)
                        | (Byte.toUnsignedInt(color.g) << 8)
                        | Byte.toUnsignedInt(color.b);
            }
        }
        return cache;
    }
}
