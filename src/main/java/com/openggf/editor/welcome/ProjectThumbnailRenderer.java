package com.openggf.editor.welcome;

import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.game.GameId;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelCreations;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Objects;

/**
 * Pure-Java software thumbnail renderer for editor projects and original starter template previews.
 * Runs safely off the main/GL thread during save and autosave, decoding real terrain colours,
 * rings, objects, and placed custom sprites framed on an interesting region near the start.
 */
public final class ProjectThumbnailRenderer {
    public static final int WIDTH = 160;
    public static final int HEIGHT = 90;
    private static final int WORLD_SAMPLE_SCALE = 2; // 320x180 world pixels -> 160x90 thumbnail

    private ProjectThumbnailRenderer() { }

    public static PixelImage render(EditorProjectMetadata metadata, Level level) {
        return render(metadata, level, LevelCreations.library(level));
    }

    public static PixelImage render(EditorProjectMetadata metadata, Level level, CreationLibrary creations) {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(level, "level");
        CreationLibrary library = creations != null ? creations : CreationLibrary.EMPTY;
        int[] pixels = new int[WIDTH * HEIGHT];

        int skyTop = backdropColor(level);
        int skyBottom = brighten(skyTop, 30);
        for (int y = 0; y < HEIGHT; y++) {
            int rowColor = lerpRgb(skyTop, skyBottom, y / (float) Math.max(1, HEIGHT - 1));
            Arrays.fill(pixels, y * WIDTH, (y + 1) * WIDTH, 0xFF000000 | rowColor);
        }

        int blockPx = Math.max(16, level.getBlockPixelSize());
        int mapW = level.getMap().getWidth();
        int mapH = level.getMap().getHeight();
        int worldW = mapW * blockPx;
        int worldH = mapH * blockPx;
        int viewW = WIDTH * WORLD_SAMPLE_SCALE;
        int viewH = HEIGHT * WORLD_SAMPLE_SCALE;

        int[] cam = chooseInterestingCamera(metadata, level, worldW, worldH, viewW, viewH);
        int camX = cam[0];
        int camY = cam[1];
        boolean hasTerrainNearCam = cam[2] != 0;

        if (!hasTerrainNearCam) {
            // Subtle studio grid when the level is empty so blank projects look intentional.
            for (int y = 0; y < HEIGHT; y += 10) {
                for (int x = 0; x < WIDTH; x++) {
                    pixels[y * WIDTH + x] = 0xFF000000 | brighten(pixels[y * WIDTH + x] & 0xFFFFFF, 14);
                }
            }
            for (int x = 0; x < WIDTH; x += 10) {
                for (int y = 0; y < HEIGHT; y++) {
                    pixels[y * WIDTH + x] = 0xFF000000 | brighten(pixels[y * WIDTH + x] & 0xFFFFFF, 14);
                }
            }
        }

        int[][] pal = extractPalette(level);

        if (level.getMap().getLayerCount() > 1) {
            drawLayer(pixels, level, pal, 1, camX, camY, true);
        }
        drawLayer(pixels, level, pal, 0, camX, camY, false);

        // Crisp golden rings with dark outlines.
        for (RingSpawn ring : level.getRings()) {
            int tx = (ring.x() - camX) / WORLD_SAMPLE_SCALE;
            int ty = (ring.y() - camY) / WORLD_SAMPLE_SCALE;
            drawRing(pixels, tx, ty);
        }

        // Objects: real pixel art for placed custom sprites, signpost for goal, distinct badge for stock objects.
        for (ObjectSpawn obj : level.getObjects()) {
            int tx = (obj.x() - camX) / WORLD_SAMPLE_SCALE;
            int ty = (obj.y() - camY) / WORLD_SAMPLE_SCALE;
            if (obj.authoredProperties() instanceof AuthoredObjectProperties.Creation ref) {
                CreationDefinition def = library.find(ref.creationId());
                if (def != null) {
                    drawCreationSprite(pixels, def, library, pal, tx, ty);
                    continue;
                }
            }
            if (EditorLevelCheck.isGoal(metadata.gameId(), obj)) {
                drawGoalSign(pixels, tx, ty);
            } else {
                drawStockObjectMarker(pixels, tx, ty);
            }
        }

        // Clear hero start marker.
        int sx = (metadata.startX() - camX) / WORLD_SAMPLE_SCALE;
        int sy = (metadata.startY() - camY) / WORLD_SAMPLE_SCALE;
        fillRect(pixels, sx - 3, sy - 5, 7, 9, 0xFF0B142E);
        fillRect(pixels, sx - 2, sy - 4, 5, 7, 0xFF3378FF);
        fillRect(pixels, sx - 1, sy - 3, 3, 3, 0xFFFFFFFF);

        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    /**
     * Original procedural diorama previews for the New project & empty-hub starter cards.
     * Never derives pixels from any ROM.
     */
    public static PixelImage renderTemplatePreview(EditorStarterTemplates.Template template) {
        Objects.requireNonNull(template, "template");
        int[] pixels = new int[WIDTH * HEIGHT];
        return switch (template) {
            case FLAT_GROUND -> drawFlatGroundPreview(pixels);
            case HILLS -> drawHillsPreview(pixels);
            case SKY_PLATFORMS -> drawSkyPlatformsPreview(pixels);
            case LOOP_RUN -> drawLoopRunPreview(pixels);
            case EMPTY -> drawEmptyPreview(pixels);
            case STOCK_COPY -> drawStockCopyPreview(pixels);
        };
    }

    /** Generates a clean non-ROM fallback card picture when a project's thumbnail is missing. */
    public static PixelImage renderPlaceholder(GameId gameId) {
        int[] pixels = new int[WIDTH * HEIGHT];
        drawSkyWithClouds(pixels, 0x2456A8, 0x58A6E8);
        drawDistantHills(pixels, 0x2B7062, 62);
        drawGrassBand(pixels, 0, WIDTH, 66, 24);
        drawRing(pixels, 54, 55);
        drawRing(pixels, 68, 55);
        drawRing(pixels, 82, 55);
        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    public static void writePngAtomic(Path target, PixelImage image) throws IOException {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(image, "image");
        Path abs = target.toAbsolutePath().normalize();
        Path parent = abs.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = Files.createTempFile(parent, ".thumb-", ".png.tmp");
        try {
            Files.write(tmp, PngCodec.encode(image));
            Files.move(tmp, abs, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    // ------------------------------------------------------------------ Interesting camera framing

    private static int[] chooseInterestingCamera(
            EditorProjectMetadata metadata, Level level, int worldW, int worldH, int viewW, int viewH) {
        int maxCamX = Math.max(0, worldW - viewW);
        int maxCamY = Math.max(0, worldH - viewH);
        int focusX = metadata.startX();
        int focusY = metadata.startY();

        // Anchor start near the left quarter so the level ahead fills the card.
        int camX = Math.clamp(focusX - viewW / 4, 0, maxCamX);

        // Scan visible columns ahead of start for the topmost solid/visible surface so we frame ground + sky cleanly.
        int surfaceSum = 0;
        int surfaceSamples = 0;
        int blockPx = Math.max(16, level.getBlockPixelSize());
        int mapW = level.getMap().getWidth();
        int mapH = level.getMap().getHeight();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();

        for (int wx = camX; wx < Math.min(worldW, camX + viewW); wx += 16) {
            int topY = findFirstVisibleChunkY(level, wx, blockPx, mapW, mapH, blockCount, chunkCount);
            if (topY >= 0) {
                surfaceSum += topY;
                surfaceSamples++;
            }
        }

        // If the start region itself is completely empty, look for the nearest populated terrain or object.
        if (surfaceSamples == 0) {
            int bestX = -1, bestY = -1;
            long bestDist = Long.MAX_VALUE;
            for (ObjectSpawn obj : level.getObjects()) {
                long d = (long) (obj.x() - focusX) * (obj.x() - focusX) + (long) (obj.y() - focusY) * (obj.y() - focusY);
                if (d < bestDist) { bestDist = d; bestX = obj.x(); bestY = obj.y(); }
            }
            for (RingSpawn ring : level.getRings()) {
                long d = (long) (ring.x() - focusX) * (ring.x() - focusX) + (long) (ring.y() - focusY) * (ring.y() - focusY);
                if (d < bestDist) { bestDist = d; bestX = ring.x(); bestY = ring.y(); }
            }
            if (bestX >= 0) {
                camX = Math.clamp(bestX - viewW / 2, 0, maxCamX);
                int camY = Math.clamp(bestY - viewH / 2, 0, maxCamY);
                return new int[]{camX, camY, 1};
            }
            // Scan map for first non-empty block.
            for (int bx = 0; bx < mapW; bx++) {
                int wx = bx * blockPx + blockPx / 2;
                int topY = findFirstVisibleChunkY(level, wx, blockPx, mapW, mapH, blockCount, chunkCount);
                if (topY >= 0) {
                    camX = Math.clamp(wx - viewW / 2, 0, maxCamX);
                    int camY = Math.clamp(topY - (int) (viewH * 0.62f), 0, maxCamY);
                    return new int[]{camX, camY, 1};
                }
            }
            int camY = Math.clamp(focusY - viewH / 2, 0, maxCamY);
            return new int[]{camX, camY, 0};
        }

        int avgSurfaceY = surfaceSum / surfaceSamples;
        // Keep the player start visible while framing the ground horizon comfortably in the lower third.
        int desiredCamY = avgSurfaceY - (int) (viewH * 0.64f);
        if (focusY < desiredCamY + 20) desiredCamY = focusY - 28;
        if (focusY > desiredCamY + viewH - 20) desiredCamY = focusY - viewH + 28;
        int camY = Math.clamp(desiredCamY, 0, maxCamY);
        return new int[]{camX, camY, 1};
    }

    private static int findFirstVisibleChunkY(
            Level level, int wx, int blockPx, int mapW, int mapH, int blockCount, int chunkCount) {
        int bx = wx / blockPx;
        if (bx < 0 || bx >= mapW) return -1;
        int localCx = (wx % blockPx) / 16;
        for (int by = 0; by < mapH; by++) {
            int blockIdx = Byte.toUnsignedInt(level.getMap().getValue(0, bx, by));
            if (blockIdx >= blockCount) continue;
            Block block = level.getBlock(blockIdx);
            int side = level.getChunksPerBlockSide();
            for (int localCy = 0; localCy < side; localCy++) {
                ChunkDesc cd = block.getChunkDesc(localCx, localCy);
                int chunkIdx = cd.getChunkIndex();
                if (chunkIdx <= 0 || chunkIdx >= chunkCount) continue;
                if (cd.hasPrimarySolidity() || cd.hasSecondarySolidity()) {
                    return by * blockPx + localCy * 16;
                }
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ Layer & sprite drawing

    private static int[][] extractPalette(Level level) {
        int[][] pal = new int[4][16];
        for (int line = 0; line < Math.min(4, level.getPaletteCount()); line++) {
            Palette p = level.getPalette(line);
            for (int c = 0; c < 16; c++) {
                Palette.Color col = p.getColor(c);
                pal[line][c] = ((col.r & 0xFF) << 16) | ((col.g & 0xFF) << 8) | (col.b & 0xFF);
            }
        }
        return pal;
    }

    private static void drawLayer(
            int[] pixels, Level level, int[][] pal, int layer, int camX, int camY, boolean dimBg) {
        int blockPx = level.getBlockPixelSize();
        int mapW = level.getMap().getWidth();
        int mapH = level.getMap().getHeight();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();
        int patternCount = level.getPatternCount();

        for (int ty = 0; ty < HEIGHT; ty++) {
            int wy = camY + ty * WORLD_SAMPLE_SCALE;
            if (wy < 0) continue;
            int by = wy / blockPx;
            if (by >= mapH) continue;
            int localCy = (wy % blockPx) / 16;
            int inChunkY = wy % 16;
            for (int tx = 0; tx < WIDTH; tx++) {
                int wx = camX + tx * WORLD_SAMPLE_SCALE;
                if (wx < 0) continue;
                int bx = wx / blockPx;
                if (bx >= mapW) continue;
                int blockIdx = Byte.toUnsignedInt(level.getMap().getValue(layer, bx, by));
                if (blockIdx >= blockCount) continue;
                Block block = level.getBlock(blockIdx);
                int localCx = (wx % blockPx) / 16;
                ChunkDesc cd = block.getChunkDesc(localCx, localCy);
                int chunkIdx = cd.getChunkIndex();
                if (chunkIdx < 0 || chunkIdx >= chunkCount) continue;
                Chunk chunk = level.getChunk(chunkIdx);

                int cx = cd.getHFlip() ? 15 - (wx % 16) : (wx % 16);
                int cy = cd.getVFlip() ? 15 - inChunkY : inChunkY;
                PatternDesc pd = chunk.getPatternDesc(cx / 8, cy / 8);
                int patIdx = pd.getPatternIndex();
                if (patIdx < 0 || patIdx >= patternCount) continue;
                Pattern pattern = level.getPattern(patIdx);
                int px = pd.getHFlip() ? 7 - (cx % 8) : (cx % 8);
                int py = pd.getVFlip() ? 7 - (cy % 8) : (cy % 8);
                int colorIdx = Byte.toUnsignedInt(pattern.getPixel(px, py));
                if (colorIdx == 0 || colorIdx >= 16) continue;
                int palLine = Math.clamp(pd.getPaletteIndex(), 0, 3);
                int rgb = pal[palLine][colorIdx];
                if (dimBg) rgb = lerpRgb(pixels[ty * WIDTH + tx] & 0xFFFFFF, rgb, 0.45f);
                pixels[ty * WIDTH + tx] = 0xFF000000 | rgb;
            }
        }
    }

    private static void drawCreationSprite(
            int[] pixels, CreationDefinition def, CreationLibrary library, int[][] levelPal, int cx, int cy) {
        if (def.frames().isEmpty()) return;
        CreationDefinition.Frame frame = def.frames().getFirst();
        int sw = def.width();
        int sh = def.height();
        int[] spritePal = resolveCreationPalette(def, library, levelPal);
        int drawW = Math.max(4, (sw + WORLD_SAMPLE_SCALE - 1) / WORLD_SAMPLE_SCALE);
        int drawH = Math.max(4, (sh + WORLD_SAMPLE_SCALE - 1) / WORLD_SAMPLE_SCALE);
        int x0 = cx - drawW / 2;
        int y0 = cy - drawH / 2;
        for (int dy = 0; dy < drawH; dy++) {
            int sy = Math.min(sh - 1, dy * sw / Math.max(1, drawW));
            if (sh != sw) sy = Math.min(sh - 1, dy * sh / Math.max(1, drawH));
            int py = y0 + dy;
            if (py < 0 || py >= HEIGHT) continue;
            for (int dx = 0; dx < drawW; dx++) {
                int sx = Math.min(sw - 1, dx * sw / Math.max(1, drawW));
                int px = x0 + dx;
                if (px < 0 || px >= WIDTH) continue;
                int idx = frame.pixel(sy * sw + sx) & 0xFF;
                if (idx <= 0 || idx >= spritePal.length) continue;
                pixels[py * WIDTH + px] = 0xFF000000 | spritePal[idx];
            }
        }
    }

    private static int[] resolveCreationPalette(CreationDefinition def, CreationLibrary library, int[][] levelPal) {
        int palIndex = def.palette();
        if (palIndex >= CreationDefinition.CUSTOM_PALETTE) {
            int customIdx = palIndex - CreationDefinition.CUSTOM_PALETTE;
            if (customIdx >= 0 && customIdx < library.palettes().size()) {
                CreationPalette cp = library.palettes().get(customIdx);
                int[] rgb = new int[CreationPalette.SIZE];
                for (int i = 1; i < CreationPalette.SIZE; i++) {
                    rgb[i] = CreationPalette.rgb(cp.color(i));
                }
                return rgb;
            }
        }
        return levelPal[Math.clamp(palIndex, 0, 3)];
    }

    private static void drawRing(int[] pixels, int cx, int cy) {
        fillRect(pixels, cx - 2, cy - 3, 5, 7, 0xFF3E2600);
        fillRect(pixels, cx - 3, cy - 2, 7, 5, 0xFF3E2600);
        fillRect(pixels, cx - 2, cy - 2, 5, 5, 0xFFFFD845);
        fillRect(pixels, cx - 1, cy - 1, 3, 3, 0xFFFFF5A8);
        fillRect(pixels, cx, cy, 1, 1, 0xFF3E2600);
    }

    private static void drawGoalSign(int[] pixels, int cx, int cy) {
        fillRect(pixels, cx - 1, cy - 2, 3, 12, 0xFF1A2238);
        fillRect(pixels, cx, cy - 2, 1, 11, 0xFFC5D2EC);
        fillRect(pixels, cx - 6, cy - 11, 13, 10, 0xFF141B30);
        fillRect(pixels, cx - 5, cy - 10, 11, 8, 0xFFFFC845);
        fillRect(pixels, cx - 4, cy - 9, 9, 6, 0xFF4CD68A);
        fillRect(pixels, cx - 2, cy - 7, 5, 2, 0xFFFFFFFF);
    }

    private static void drawStockObjectMarker(int[] pixels, int cx, int cy) {
        fillRect(pixels, cx - 3, cy - 3, 7, 7, 0xFF101830);
        fillRect(pixels, cx - 2, cy - 2, 5, 5, 0xFFFF6B57);
        fillRect(pixels, cx - 1, cy - 1, 2, 2, 0xFFFFE5B4);
    }

    // ------------------------------------------------------------------ Original template previews

    private static PixelImage drawFlatGroundPreview(int[] pixels) {
        drawSkyWithClouds(pixels, 0x2662BF, 0x6BB9F5);
        drawDistantHills(pixels, 0x2B7A69, 58);
        drawGrassBand(pixels, 0, WIDTH, 62, 28);
        for (int x = 36; x <= 96; x += 15) drawRing(pixels, x, 50);
        drawGoalSign(pixels, 136, 54);
        fillRect(pixels, 16, 52, 6, 10, 0xFF2E6CFF);
        fillRect(pixels, 17, 53, 4, 4, 0xFFFFFFFF);
        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    private static PixelImage drawHillsPreview(int[] pixels) {
        drawSkyWithClouds(pixels, 0x255EB8, 0x74C0F7);
        drawDistantHills(pixels, 0x2A7868, 56);
        for (int x = 0; x < WIDTH; x++) {
            double h1 = Math.sin((x - 16) * Math.PI / 52.0);
            int crest = x >= 24 && x <= 136 ? (int) Math.round(Math.max(0, h1) * 20) : 0;
            int topY = 66 - crest;
            drawGrassColumn(pixels, x, topY);
        }
        for (int i = 0; i < 5; i++) {
            int rx = 38 + i * 16;
            int ry = 42 - (int) Math.round(Math.sin(i * Math.PI / 4.0) * 14);
            drawRing(pixels, rx, ry);
        }
        drawGoalSign(pixels, 144, 58);
        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    private static PixelImage drawSkyPlatformsPreview(int[] pixels) {
        drawSkyWithClouds(pixels, 0x1F4DA8, 0x78C8FF);
        // Three floating sunlit islands with jump arcs between them.
        drawFloatingIsland(pixels, 8, 66, 38, 12);
        drawFloatingIsland(pixels, 58, 52, 42, 12);
        drawFloatingIsland(pixels, 112, 42, 40, 12);
        drawRing(pixels, 48, 46);
        drawRing(pixels, 54, 40);
        drawRing(pixels, 102, 34);
        drawRing(pixels, 108, 30);
        drawGoalSign(pixels, 138, 34);
        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    private static PixelImage drawLoopRunPreview(int[] pixels) {
        drawSkyWithClouds(pixels, 0x245EB8, 0x67B6F2);
        drawDistantHills(pixels, 0x2A7868, 60);
        drawGrassBand(pixels, 0, WIDTH, 68, 22);
        // Bold grassy 360-degree loop in the centre of the runway.
        int lcx = 82, lcy = 44, outerR = 25, innerR = 16;
        for (int y = lcy - outerR; y <= lcy + outerR; y++) {
            for (int x = lcx - outerR; x <= lcx + outerR; x++) {
                if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) continue;
                double d = Math.hypot(x - lcx, y - lcy);
                if (d <= outerR && d >= innerR) {
                    boolean checker = ((x / 5) + (y / 5)) % 2 == 0;
                    int color = d >= outerR - 3 ? 0xFF4CD672 : (checker ? 0xFF9C6634 : 0xFF7B4D25);
                    pixels[y * WIDTH + x] = color;
                }
            }
        }
        drawRing(pixels, 34, 58);
        drawRing(pixels, 82, 24);
        drawRing(pixels, 104, 44);
        drawGoalSign(pixels, 140, 60);
        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    private static PixelImage drawEmptyPreview(int[] pixels) {
        for (int y = 0; y < HEIGHT; y++) {
            int row = lerpRgb(0x132245, 0x1D3566, y / (float) Math.max(1, HEIGHT - 1));
            Arrays.fill(pixels, y * WIDTH, (y + 1) * WIDTH, 0xFF000000 | row);
        }
        for (int y = 0; y < HEIGHT; y += 12) fillRect(pixels, 0, y, WIDTH, 1, 0xFF2B4882);
        for (int x = 0; x < WIDTH; x += 12) fillRect(pixels, x, 0, 1, HEIGHT, 0xFF2B4882);
        // Glowing crosshair and start marker inviting scratch building.
        fillRect(pixels, 74, 45, 13, 1, 0xFF55C6FF);
        fillRect(pixels, 80, 39, 1, 13, 0xFF55C6FF);
        fillRect(pixels, 76, 41, 9, 9, 0xFF162B54);
        fillRect(pixels, 78, 43, 5, 5, 0xFFFFC845);
        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    private static PixelImage drawStockCopyPreview(int[] pixels) {
        drawSkyWithClouds(pixels, 0x20479A, 0x56A0E0);
        drawDistantHills(pixels, 0x266B70, 52);
        // Two layered stage snapshots to convey copying a full stock act.
        fillRect(pixels, 24, 18, 92, 54, 0xFF0F1B3A);
        fillRect(pixels, 26, 20, 88, 50, 0xFF397ED6);
        drawGrassBand(pixels, 26, 88, 52, 18);
        fillRect(pixels, 42, 26, 94, 54, 0xFFFFC845);
        fillRect(pixels, 44, 28, 90, 50, 0xFF4CA2EA);
        drawGrassBand(pixels, 44, 90, 58, 20);
        drawRing(pixels, 74, 48);
        drawRing(pixels, 90, 48);
        drawGoalSign(pixels, 118, 50);
        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    private static void drawSkyWithClouds(int[] pixels, int topRgb, int bottomRgb) {
        for (int y = 0; y < HEIGHT; y++) {
            int row = lerpRgb(topRgb, bottomRgb, y / (float) Math.max(1, HEIGHT - 1));
            Arrays.fill(pixels, y * WIDTH, (y + 1) * WIDTH, 0xFF000000 | row);
        }
        // Soft sunlit clouds.
        fillRect(pixels, 18, 12, 26, 7, 0xFFD9EEFF);
        fillRect(pixels, 23, 9, 16, 4, 0xFFF2F9FF);
        fillRect(pixels, 102, 16, 30, 7, 0xFFD9EEFF);
        fillRect(pixels, 108, 13, 18, 4, 0xFFF2F9FF);
    }

    private static void drawDistantHills(int[] pixels, int rgb, int baseY) {
        for (int x = 0; x < WIDTH; x++) {
            int h = (int) Math.round((Math.sin(x * 0.055) * 0.5 + 0.5) * 14 + (Math.cos(x * 0.03) * 0.5 + 0.5) * 6);
            int top = Math.max(10, baseY - h);
            fillRect(pixels, x, top, 1, HEIGHT - top, 0xFF000000 | rgb);
        }
    }

    private static void drawGrassBand(int[] pixels, int x0, int w, int y0, int h) {
        for (int x = x0; x < Math.min(WIDTH, x0 + w); x++) {
            for (int y = y0; y < Math.min(HEIGHT, y0 + h); y++) {
                if (y < y0 + 4) {
                    pixels[y * WIDTH + x] = y == y0 ? 0xFF7BE885 : 0xFF3CB85B;
                } else {
                    boolean checker = ((x / 6) + (y / 6)) % 2 == 0;
                    pixels[y * WIDTH + x] = checker ? 0xFF9C6634 : 0xFF7A4B24;
                }
            }
        }
    }

    private static void drawGrassColumn(int[] pixels, int x, int topY) {
        for (int y = Math.max(0, topY); y < HEIGHT; y++) {
            if (y < topY + 4) {
                pixels[y * WIDTH + x] = y == topY ? 0xFF7BE885 : 0xFF3CB85B;
            } else {
                boolean checker = ((x / 6) + (y / 6)) % 2 == 0;
                pixels[y * WIDTH + x] = checker ? 0xFF9C6634 : 0xFF7A4B24;
            }
        }
    }

    private static void drawFloatingIsland(int[] pixels, int x, int y, int w, int h) {
        drawGrassBand(pixels, x, w, y, h);
        fillRect(pixels, x + 3, y + h, w - 6, 4, 0xFF6B401E);
        fillRect(pixels, x + 8, y + h + 4, w - 16, 3, 0xFF543216);
    }

    private static int backdropColor(Level level) {
        if (level.getPaletteCount() > 0) {
            Palette.Color c = level.getPalette(0).getColor(0);
            int rgb = ((c.r & 0xFF) << 16) | ((c.g & 0xFF) << 8) | (c.b & 0xFF);
            if (rgb != 0) return rgb;
        }
        return 0x2456A8;
    }

    private static void fillRect(int[] pixels, int x, int y, int w, int h, int argb) {
        int x0 = Math.max(0, x), y0 = Math.max(0, y);
        int x1 = Math.min(WIDTH, x + w), y1 = Math.min(HEIGHT, y + h);
        if (x0 >= x1 || y0 >= y1) return;
        for (int py = y0; py < y1; py++) {
            Arrays.fill(pixels, py * WIDTH + x0, py * WIDTH + x1, argb);
        }
    }

    private static int brighten(int rgb, int delta) {
        int r = Math.clamp(((rgb >> 16) & 0xFF) + delta, 0, 255);
        int g = Math.clamp(((rgb >> 8) & 0xFF) + delta, 0, 255);
        int b = Math.clamp((rgb & 0xFF) + delta, 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static int lerpRgb(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (Math.clamp(r, 0, 255) << 16) | (Math.clamp(g, 0, 255) << 8) | Math.clamp(bl, 0, 255);
    }
}
