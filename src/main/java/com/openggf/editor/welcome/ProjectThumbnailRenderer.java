package com.openggf.editor.welcome;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.render.EditorObjectPreviewCache;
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
 *
 * <p>Runs safely off the main/GL thread: renders a 2x ({@code 320x180}) scene from the level's own
 * tiles, palettes, background plane, {@link EditorObjectPreviewCache} object sprites, round shining
 * rings, placed custom sprites, and a clear start flag, then cleanly 2x2 box-filters down to
 * {@code 160x90}. Template cards are 100% original procedural art and support gentle focus
 * animation (turning rings and drifting clouds) when reduced motion is off.
 */
public final class ProjectThumbnailRenderer {
    public static final int WIDTH = 160;
    public static final int HEIGHT = 90;
    public static final int TEMPLATE_ANIM_FRAMES = 8;

    private static final int HI_W = WIDTH * 2;   // 320 (native Genesis width)
    private static final int HI_H = HEIGHT * 2;  // 180 (16:9 framing)

    /** The game's screen is higher than the picture, which shows its middle. */
    private static final int SCREEN_H = 224, SCREEN_TOP = (SCREEN_H - HI_H) / 2;

    private ProjectThumbnailRenderer() { }

    public static PixelImage render(EditorProjectMetadata metadata, Level level) {
        return render(metadata, level, LevelCreations.library(level), null);
    }

    public static PixelImage render(EditorProjectMetadata metadata, Level level, CreationLibrary creations) {
        return render(metadata, level, creations, null);
    }

    public static PixelImage render(
            EditorProjectMetadata metadata,
            Level level,
            CreationLibrary creations,
            EditorStockObjectPalette objectPalette) {
        return render(metadata, level, creations, objectPalette, null);
    }

    /** What stands behind a level when the camera is at a place. */
    @FunctionalInterface
    interface Backdrop {
        /** Writes how far right of the background's corner each line of the screen begins; returns the top line's height in it. */
        int at(int cameraX, int cameraY, int[] left);
    }

    /** A picture of what a level is about: its loop, a hill or a gap, with the background as the game shows it there. */
    static PixelImage renderFeature(EditorProjectMetadata metadata, Level level, CreationLibrary creations, Backdrop backdrop) {
        return render(metadata, level, creations, null, Objects.requireNonNull(backdrop, "backdrop"));
    }

    private static PixelImage render(EditorProjectMetadata metadata, Level level, CreationLibrary creations,
            EditorStockObjectPalette objectPalette, Backdrop backdrop) {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(level, "level");
        CreationLibrary library = creations != null ? creations : CreationLibrary.EMPTY;
        int[] hi = new int[HI_W * HI_H];

        int sky = backdropColor(level);
        int skyBottom = brighten(sky, 16);
        for (int y = 0; y < HI_H; y++) {
            int rowColor = lerpRgb(sky, skyBottom, y / (float) Math.max(1, HI_H - 1));
            Arrays.fill(hi, y * HI_W, (y + 1) * HI_W, 0xFF000000 | rowColor);
        }

        int blockPx = Math.max(16, level.getBlockPixelSize());
        int mapW = level.getMap().getWidth();
        int mapH = level.getMap().getHeight();
        int worldW = mapW * blockPx;
        int worldH = mapH * blockPx;

        int[] cam = backdrop == null ? null : featureCamera(metadata, level, worldW, worldH);
        if (cam == null) cam = chooseInterestingCamera(metadata, level, worldW, worldH, HI_W, HI_H);
        int camX = cam[0];
        int camY = cam[1];
        boolean hasTerrainNearCam = cam[2] != 0;

        if (!hasTerrainNearCam) {
            drawStudioGridHi(hi);
        }

        int[][] pal = extractPalette(level);

        // Background plane (layer 1) with gentle parallax & safe wrapping for smaller BG maps.
        if (level.getMap().getLayerCount() > 1 && mapW > 0 && mapH > 0) {
            int[] left = new int[SCREEN_H];
            int top = camY / 4;
            if (backdrop == null) Arrays.fill(left, camX / 2);
            else top = SCREEN_TOP + backdrop.at(camX, Math.max(0, camY - SCREEN_TOP), left);
            drawLayerHi(hi, level, pal, 1, left, top, true);
        }
        // Foreground plane (layer 0) at exact 1:1 world pixels.
        if (mapW > 0 && mapH > 0) {
            int[] left = new int[SCREEN_H];
            Arrays.fill(left, camX);
            drawLayerHi(hi, level, pal, 0, left, camY, false);
        }

        EditorObjectPreviewCache.SoftwareRasterizer rasterizer =
                EditorObjectPreviewCache.softwareRasterizer(level, objectPalette);
        EditorObjectPreviewCache.Raster romRing = rasterizer.ring();

        // Rings: real ROM ring art when loaded, otherwise crisp round shining golden rings.
        if (level.getRings() != null) {
            for (RingSpawn ring : level.getRings()) {
                int sx = ring.x() - camX;
                int sy = ring.y() - camY;
                if (sx < -24 || sx >= HI_W + 24 || sy < -24 || sy >= HI_H + 24) continue;
                if (romRing != null) {
                    blitRasterHi(hi, romRing, sx, sy);
                } else {
                    drawRoundRingHi(hi, sx, sy, 6.2f, 0f);
                }
            }
        }

        // Objects: real ROM object art (via EditorObjectPreviewCache), recoloured looks, and custom sprites.
        if (level.getObjects() != null) {
            for (ObjectSpawn obj : level.getObjects()) {
                int sx = obj.x() - camX;
                int sy = obj.y() - camY;
                if (sx < -64 || sx >= HI_W + 64 || sy < -64 || sy >= HI_H + 64) continue;
                if (obj.authoredProperties() instanceof AuthoredObjectProperties.Creation ref) {
                    CreationDefinition def = library.find(ref.creationId());
                    if (def != null) {
                        drawCreationSpriteHi(hi, def, library, pal, sx, sy,
                                (obj.renderFlags() & 1) != 0, (obj.renderFlags() & 2) != 0);
                        continue;
                    }
                }
                EditorObjectPreviewCache.Raster sprite = rasterizer.sprite(obj);
                if (sprite != null) {
                    blitRasterHi(hi, sprite, sx, sy);
                    continue;
                }
                if (EditorLevelCheck.isGoal(metadata.gameId(), obj)) {
                    drawGoalSignHi(hi, sx, sy);
                }
            }
        }

        // Clear, unmistakable Start Flag marker at the player's starting spot.
        drawStartFlagHi(hi, metadata.startX() - camX, metadata.startY() - camY);

        return new PixelImage(WIDTH, HEIGHT, downsample2x2(hi));
    }

    /**
     * Original procedural diorama previews for the New project & empty-hub starter cards.
     * Never derives pixels from any ROM.
     */
    public static PixelImage renderTemplatePreview(EditorStarterTemplates.Template template) {
        return renderTemplatePreview(template, 0f);
    }

    /**
     * Renders an original procedural starter template card at normalized animation phase
     * {@code animPhase} in {@code [0, 1)}. Phase {@code 0} is the calm resting frame used when
     * unfocused or when reduced motion is active; non-zero phases turn rings and drift clouds.
     */
    public static PixelImage renderTemplatePreview(EditorStarterTemplates.Template template, float animPhase) {
        Objects.requireNonNull(template, "template");
        float phase = animPhase - (float) Math.floor(animPhase);
        int[] hi = new int[HI_W * HI_H];
        switch (template) {
            case FLAT_GROUND -> drawFlatGroundPreview(hi, phase);
            case HILLS -> drawHillsPreview(hi, phase);
            case SKY_PLATFORMS -> drawSkyPlatformsPreview(hi, phase);
            case LOOP_RUN -> drawLoopRunPreview(hi, phase);
            case EMPTY -> drawEmptyPreview(hi, phase);
            case STOCK_COPY -> drawStockCopyPreview(hi, phase);
        }
        return new PixelImage(WIDTH, HEIGHT, downsample2x2(hi));
    }

    /** Generates a clean non-ROM fallback card picture when a project's thumbnail is missing. */
    public static PixelImage renderPlaceholder(GameId gameId) {
        int[] hi = new int[HI_W * HI_H];
        drawSkyWithCloudsHi(hi, 0x2456A8, 0x58A6E8, 0f);
        drawDistantHillsHi(hi, 0x2B7062, 124);
        drawGrassBandHi(hi, 0, HI_W, 132, 48);
        drawStartFlagHi(hi, 48, 126);
        drawRoundRingHi(hi, 118, 108, 6.2f, 0f);
        drawRoundRingHi(hi, 148, 108, 6.2f, 0.12f);
        drawRoundRingHi(hi, 178, 108, 6.2f, 0.24f);
        drawGoalSignHi(hi, 256, 114);
        return new PixelImage(WIDTH, HEIGHT, downsample2x2(hi));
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

    // ------------------------------------------------------------------ 2x2 clean box downsample

    private static int[] downsample2x2(int[] hi) {
        int[] out = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            int row0 = (y * 2) * HI_W;
            int row1 = row0 + HI_W;
            int dstRow = y * WIDTH;
            for (int x = 0; x < WIDTH; x++) {
                int x2 = x * 2;
                int c00 = hi[row0 + x2];
                int c10 = hi[row0 + x2 + 1];
                int c01 = hi[row1 + x2];
                int c11 = hi[row1 + x2 + 1];
                int r = (((c00 >> 16) & 0xFF) + ((c10 >> 16) & 0xFF) + ((c01 >> 16) & 0xFF) + ((c11 >> 16) & 0xFF) + 2) >> 2;
                int g = (((c00 >> 8) & 0xFF) + ((c10 >> 8) & 0xFF) + ((c01 >> 8) & 0xFF) + ((c11 >> 8) & 0xFF) + 2) >> 2;
                int b = ((c00 & 0xFF) + (c10 & 0xFF) + (c01 & 0xFF) + (c11 & 0xFF) + 2) >> 2;
                out[dstRow + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ Interesting camera framing

    private static int[] chooseInterestingCamera(
            EditorProjectMetadata metadata, Level level, int worldW, int worldH, int viewW, int viewH) {
        int maxCamX = Math.max(0, worldW - viewW);
        int maxCamY = Math.max(0, worldH - viewH);
        int focusX = metadata.startX();
        int focusY = metadata.startY();

        // Anchor start near the left third so the level vista ahead fills the card.
        int camX = Math.clamp(focusX - viewW / 3, 0, maxCamX);

        int blockPx = Math.max(16, level.getBlockPixelSize());
        int mapW = level.getMap().getWidth();
        int mapH = level.getMap().getHeight();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();

        // Scan visible columns near the start Y band for the ground surface right under/around the player.
        int surfaceSum = 0;
        int surfaceSamples = 0;
        int scanMinY = Math.max(0, focusY - 128);
        int scanMaxY = Math.min(worldH, focusY + 192);
        for (int wx = camX; wx < Math.min(worldW, camX + viewW); wx += 16) {
            int topY = findSurfaceNearY(level, wx, scanMinY, scanMaxY, blockPx, mapW, mapH, blockCount, chunkCount);
            if (topY >= 0) {
                surfaceSum += topY;
                surfaceSamples++;
            }
        }

        if (surfaceSamples == 0) {
            // Broader scan across full height in view.
            for (int wx = camX; wx < Math.min(worldW, camX + viewW); wx += 16) {
                int topY = findSurfaceNearY(level, wx, 0, worldH, blockPx, mapW, mapH, blockCount, chunkCount);
                if (topY >= 0) {
                    surfaceSum += topY;
                    surfaceSamples++;
                }
            }
        }

        if (surfaceSamples == 0) {
            int bestX = -1, bestY = -1;
            long bestDist = Long.MAX_VALUE;
            if (level.getObjects() != null) {
                for (ObjectSpawn obj : level.getObjects()) {
                    long d = (long) (obj.x() - focusX) * (obj.x() - focusX) + (long) (obj.y() - focusY) * (obj.y() - focusY);
                    if (d < bestDist) { bestDist = d; bestX = obj.x(); bestY = obj.y(); }
                }
            }
            if (level.getRings() != null) {
                for (RingSpawn ring : level.getRings()) {
                    long d = (long) (ring.x() - focusX) * (ring.x() - focusX) + (long) (ring.y() - focusY) * (ring.y() - focusY);
                    if (d < bestDist) { bestDist = d; bestX = ring.x(); bestY = ring.y(); }
                }
            }
            if (bestX >= 0) {
                camX = Math.clamp(bestX - viewW / 2, 0, maxCamX);
                int camY = Math.clamp(bestY - viewH / 2, 0, maxCamY);
                return new int[]{camX, camY, 1};
            }
            for (int bx = 0; bx < mapW; bx++) {
                int wx = bx * blockPx + blockPx / 2;
                int topY = findSurfaceNearY(level, wx, 0, worldH, blockPx, mapW, mapH, blockCount, chunkCount);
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
        int desiredCamY = avgSurfaceY - (int) (viewH * 0.64f);
        if (focusY < desiredCamY + 28) desiredCamY = focusY - 36;
        if (focusY > desiredCamY + viewH - 24) desiredCamY = focusY - viewH + 32;
        int camY = Math.clamp(desiredCamY, 0, maxCamY);
        return new int[]{camX, camY, 1};
    }

    /**
     * The first place where the ground rises, falls or stops the most, or null for a level that is flat or empty.
     * Where several places in a row are equal, the middle one has the loop or hill in the middle.
     */
    private static int[] featureCamera(EditorProjectMetadata metadata, Level level, int worldW, int worldH) {
        int blockPx = Math.max(16, level.getBlockPixelSize()), columns = worldW / 16, view = HI_W / 16;
        int[] ground = new int[columns];
        for (int x = 0; x < columns; x++) ground[x] = findSurfaceNearY(level, x * 16, 0, worldH, blockPx,
                level.getMap().getWidth(), level.getMap().getHeight(), level.getBlockCount(), level.getChunkCount());
        int best = 0, first = -1, last = -1, high = 0, low = 0;
        for (int from = Math.max(0, metadata.startX() / 16 - 4); from + view <= columns; from++) {
            int top = Integer.MAX_VALUE, bottom = -1, gaps = 0;
            for (int x = from; x < from + view; x++) {
                if (ground[x] < 0) { gaps++; continue; }
                top = Math.min(top, ground[x]);
                bottom = Math.max(bottom, ground[x]);
            }
            if (bottom < 0) continue;
            int score = bottom - top + Math.min(gaps, view / 3) * 8;
            if (score > best) { best = score; first = last = from; high = top; low = bottom; }
            else if (score == best && last == from - 1) last = from;
        }
        if (best == 0) return null;
        int camX = Math.clamp((first + last) / 2 * 16, 0, Math.max(0, worldW - HI_W));
        // A loop is a little higher than the picture; the ground it stands on matters more than its top.
        int camY = Math.clamp(low - (low - high > 120 ? HI_H - 20 : HI_H - 44), 0, Math.max(0, worldH - HI_H));
        return new int[] {camX, camY, 1};
    }

    private static int findSurfaceNearY(
            Level level, int wx, int minY, int maxY, int blockPx, int mapW, int mapH, int blockCount, int chunkCount) {
        int bx = wx / blockPx;
        if (bx < 0 || bx >= mapW) return -1;
        int localCx = (wx % blockPx) / 16;
        int side = level.getChunksPerBlockSide();
        int firstNonSolid = -1;
        int startBy = Math.max(0, minY / blockPx);
        int endBy = Math.min(mapH - 1, Math.max(0, maxY - 1) / blockPx);
        for (int by = startBy; by <= endBy; by++) {
            int blockIdx = Byte.toUnsignedInt(level.getMap().getValue(0, bx, by));
            if (blockIdx >= blockCount) continue;
            Block block = level.getBlock(blockIdx);
            if (block == null) continue;
            for (int localCy = 0; localCy < side; localCy++) {
                int wy = by * blockPx + localCy * 16;
                if (wy < minY || wy >= maxY) continue;
                ChunkDesc cd = block.getChunkDesc(localCx, localCy);
                int chunkIdx = cd.getChunkIndex();
                if (chunkIdx <= 0 || chunkIdx >= chunkCount) continue;
                if (cd.hasPrimarySolidity() || cd.hasSecondarySolidity()) {
                    return wy;
                }
                if (firstNonSolid < 0) firstNonSolid = wy;
            }
        }
        return firstNonSolid;
    }

    // ------------------------------------------------------------------ Layer & sprite drawing (320x180)

    private static int[][] extractPalette(Level level) {
        int[][] pal = new int[4][16];
        for (int line = 0; line < Math.min(4, level.getPaletteCount()); line++) {
            Palette p = level.getPalette(line);
            if (p == null) continue;
            for (int c = 0; c < 16; c++) {
                Palette.Color col = p.getColor(c);
                pal[line][c] = ((col.r & 0xFF) << 16) | ((col.g & 0xFF) << 8) | (col.b & 0xFF);
            }
        }
        return pal;
    }

    private static void drawLayerHi(
            int[] hi, Level level, int[][] pal, int layer, int[] left, int camY, boolean wrapBg) {
        int blockPx = level.getBlockPixelSize();
        int mapW = level.getMap().getWidth();
        int mapH = level.getMap().getHeight();
        int blockCount = level.getBlockCount();
        int chunkCount = level.getChunkCount();
        int patternCount = level.getPatternCount();
        int chunksPerSide = level.getChunksPerBlockSide();
        int worldW = mapW * blockPx;
        int worldH = mapH * blockPx;
        if (worldW <= 0 || worldH <= 0) return;

        for (int sy = 0; sy < HI_H; sy++) {
            int wy = camY + sy;
            if (wrapBg) wy = Math.floorMod(wy, worldH);
            else if (wy < 0 || wy >= worldH) continue;
            int by = wy / blockPx;
            int inBlockY = wy - by * blockPx;
            int localCy = inBlockY / 16;
            if (localCy >= chunksPerSide) continue;
            int inChunkY = inBlockY & 15;
            int rowBase = sy * HI_W;

            for (int sx = 0; sx < HI_W; sx++) {
                int wx = left[SCREEN_TOP + sy] + sx;
                if (wrapBg) wx = Math.floorMod(wx, worldW);
                else if (wx < 0 || wx >= worldW) continue;
                int bx = wx / blockPx;
                int blockIdx = Byte.toUnsignedInt(level.getMap().getValue(layer, bx, by));
                if (blockIdx >= blockCount) continue;
                Block block = level.getBlock(blockIdx);
                if (block == null) continue;
                int inBlockX = wx - bx * blockPx;
                int localCx = inBlockX / 16;
                if (localCx >= chunksPerSide) continue;
                ChunkDesc cd = block.getChunkDesc(localCx, localCy);
                int chunkIdx = cd.getChunkIndex();
                if (chunkIdx < 0 || chunkIdx >= chunkCount) continue;
                Chunk chunk = level.getChunk(chunkIdx);
                if (chunk == null) continue;

                int cx = cd.getHFlip() ? 15 - (inBlockX & 15) : (inBlockX & 15);
                int cy = cd.getVFlip() ? 15 - inChunkY : inChunkY;
                PatternDesc pd = chunk.getPatternDesc(cx >> 3, cy >> 3);
                int patIdx = pd.getPatternIndex();
                if (patIdx < 0 || patIdx >= patternCount) continue;
                Pattern pattern = level.getPattern(patIdx);
                if (pattern == null) continue;
                int px = pd.getHFlip() ? 7 - (cx & 7) : (cx & 7);
                int py = pd.getVFlip() ? 7 - (cy & 7) : (cy & 7);
                int colorIdx = Byte.toUnsignedInt(pattern.getPixel(px, py));
                if (colorIdx == 0 || colorIdx >= 16) continue;
                int palLine = pd.getPaletteIndex() & 3;
                int rgb = pal[palLine][colorIdx];
                if (wrapBg) rgb = lerpRgb(hi[rowBase + sx] & 0xFFFFFF, rgb, 0.72f);
                hi[rowBase + sx] = 0xFF000000 | rgb;
            }
        }
    }

    private static void blitRasterHi(int[] hi, EditorObjectPreviewCache.Raster sprite, int worldScreenX, int worldScreenY) {
        int x0 = worldScreenX - sprite.originX();
        int y0 = worldScreenY - sprite.originY();
        int sw = sprite.width();
        int sh = sprite.height();
        int[] src = sprite.argb();
        for (int dy = 0; dy < sh; dy++) {
            int py = y0 + dy;
            if (py < 0 || py >= HI_H) continue;
            int dstRow = py * HI_W;
            int srcRow = dy * sw;
            for (int dx = 0; dx < sw; dx++) {
                int px = x0 + dx;
                if (px < 0 || px >= HI_W) continue;
                int argb = src[srcRow + dx];
                if ((argb >>> 24) == 0) continue;
                hi[dstRow + px] = argb;
            }
        }
    }

    private static void drawCreationSpriteHi(
            int[] hi, CreationDefinition def, CreationLibrary library, int[][] levelPal,
            int cx, int cy, boolean hFlip, boolean vFlip) {
        if (def.frames().isEmpty()) return;
        var idle = def.animation(CreationDefinition.Role.IDLE);
        int frameIdx = (idle != null && !idle.steps().isEmpty())
                ? Math.clamp(idle.steps().getFirst().frame(), 0, def.frames().size() - 1) : 0;
        CreationDefinition.Frame frame = def.frames().get(frameIdx);
        int sw = def.width();
        int sh = def.height();
        int[] spritePal = resolveCreationPalette(def, library, levelPal);
        int x0 = cx - sw / 2;
        int y0 = cy - sh / 2;
        for (int dy = 0; dy < sh; dy++) {
            int sy = vFlip ? (sh - 1 - dy) : dy;
            int py = y0 + dy;
            if (py < 0 || py >= HI_H) continue;
            int dstRow = py * HI_W;
            for (int dx = 0; dx < sw; dx++) {
                int sx = hFlip ? (sw - 1 - dx) : dx;
                int px = x0 + dx;
                if (px < 0 || px >= HI_W) continue;
                int idx = frame.pixel(sy * sw + sx) & 0xFF;
                if (idx <= 0 || idx >= spritePal.length) continue;
                hi[dstRow + px] = 0xFF000000 | spritePal[idx];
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

    /**
     * Draws a crisp, round, shining golden ring on the 320x180 canvas. When {@code spinPhase}
     * advances through {@code [0, 1)}, the ring smoothly turns in 3D and a specular glint travels
     * around the rim.
     */
    private static void drawRoundRingHi(int[] hi, int cx, int cy, float radius, float spinPhase) {
        float cos = (float) Math.cos(spinPhase * Math.PI * 2.0);
        float rx = Math.max(2.1f, radius * Math.abs(cos));
        float ry = radius;
        float innerRx = Math.max(0.0f, rx - 2.6f);
        float innerRy = Math.max(0.0f, ry - 2.6f);
        int spanX = (int) Math.ceil(rx) + 2;
        int spanY = (int) Math.ceil(ry) + 2;
        float glintAngle = (float) (-Math.PI * 0.72 + spinPhase * Math.PI * 2.0);
        float gx = (float) Math.cos(glintAngle);
        float gy = (float) Math.sin(glintAngle);

        for (int dy = -spanY; dy <= spanY; dy++) {
            int py = cy + dy;
            if (py < 0 || py >= HI_H) continue;
            for (int dx = -spanX; dx <= spanX; dx++) {
                int px = cx + dx;
                if (px < 0 || px >= HI_W) continue;
                float ox = dx / (rx + 1.0f);
                float oy = dy / (ry + 1.0f);
                float outerDist = ox * ox + oy * oy;
                if (outerDist > 1.0f) continue;

                boolean inHole = innerRx > 0.7f && innerRy > 0.7f
                        && ((dx * dx) / (innerRx * innerRx) + (dy * dy) / (innerRy * innerRy)) < 1.0f;
                if (inHole) continue;

                float bodyDist = (dx * dx) / (rx * rx) + (dy * dy) / (ry * ry);
                boolean rimEdge = bodyDist > 0.86f
                        || (innerRx > 0.7f && ((dx * dx) / ((innerRx + 0.95f) * (innerRx + 0.95f))
                        + (dy * dy) / ((innerRy + 0.95f) * (innerRy + 0.95f))) < 1.0f);
                int color;
                if (rimEdge) {
                    color = (dy < 0 && dx <= 0) ? 0xFFB86B00 : 0xFF633200;
                } else {
                    float len = (float) Math.hypot(dx, dy);
                    float dot = len > 0.1f ? (dx * gx + dy * gy) / len : 1f;
                    if (dot > 0.58f) color = 0xFFFFFCE0;        // bright shining specular highlight
                    else if (dot > 0.12f) color = 0xFFFFDF40;   // bright sunlit gold
                    else if (dot > -0.35f) color = 0xFFF2AE18;  // rich mid gold
                    else color = 0xFFCF7C08;                    // warm shaded bronze-gold
                }
                hi[py * HI_W + px] = color;
            }
        }
    }

    /** Draws a clear, friendly emerald-and-gold Start Flag pennant on a silver pole (never a blue box). */
    private static void drawStartFlagHi(int[] hi, int cx, int cy) {
        int baseY = cy + 12;
        int topY = cy - 18;
        // Ground base plate.
        fillRectHi(hi, cx - 7, baseY - 2, 15, 4, 0xFF101A30);
        fillRectHi(hi, cx - 5, baseY - 1, 11, 2, 0xFFE6EEFF);
        // Metallic pole with crisp dark outline and finial ball.
        fillRectHi(hi, cx - 2, topY, 5, baseY - topY, 0xFF101A30);
        fillRectHi(hi, cx - 1, topY + 1, 3, baseY - topY - 2, 0xFFD9E6FF);
        fillRectHi(hi, cx - 1, topY + 1, 1, baseY - topY - 2, 0xFFFFFFFF);
        fillCircleHi(hi, cx, topY - 1, 3.2f, 0xFF101A30);
        fillCircleHi(hi, cx, topY - 1, 2.0f, 0xFFFFD845);
        // Bright emerald-and-gold pennant pointing right (direction of play!).
        for (int dy = 0; dy <= 14; dy++) {
            int span = (int) Math.round(20.0 * (1.0 - Math.abs(dy - 7.0) / 8.0));
            if (span <= 0) continue;
            int y = topY + 2 + dy;
            fillRectHi(hi, cx + 2, y, span + 2, 1, 0xFF101A30);
            int inner = Math.max(1, span - 1);
            int fill = (dy >= 5 && dy <= 9) ? 0xFFFFD845 : (dy < 5 ? 0xFF56E394 : 0xFF2CC26F);
            fillRectHi(hi, cx + 2, y, inner, 1, fill);
        }
    }

    private static void drawGoalSignHi(int[] hi, int cx, int cy) {
        fillRectHi(hi, cx - 3, cy - 2, 7, 22, 0xFF141D36);
        fillRectHi(hi, cx - 1, cy - 2, 3, 20, 0xFFC5D2EC);
        fillRectHi(hi, cx - 13, cy - 22, 27, 20, 0xFF141B30);
        fillRectHi(hi, cx - 11, cy - 20, 23, 16, 0xFFFFC845);
        fillRectHi(hi, cx - 9, cy - 18, 19, 12, 0xFF3CCF7F);
        // Crisp star emblem inside goal plate.
        fillRectHi(hi, cx - 4, cy - 13, 9, 2, 0xFFFFFFFF);
        fillRectHi(hi, cx - 1, cy - 16, 3, 8, 0xFFFFFFFF);
    }

    // ------------------------------------------------------------------ Original animated template previews (320x180)

    private static void drawFlatGroundPreview(int[] hi, float phase) {
        drawSkyWithCloudsHi(hi, 0x2662BF, 0x6BB9F5, phase);
        drawDistantHillsHi(hi, 0x2B7A69, 116);
        drawGrassBandHi(hi, 0, HI_W, 124, 56);
        drawStartFlagHi(hi, 38, 112);
        for (int i = 0; i < 5; i++) {
            drawRoundRingHi(hi, 86 + i * 28, 100, 6.4f, phase + i * 0.08f);
        }
        drawGoalSignHi(hi, 272, 106);
    }

    private static void drawHillsPreview(int[] hi, float phase) {
        drawSkyWithCloudsHi(hi, 0x255EB8, 0x74C0F7, phase);
        drawDistantHillsHi(hi, 0x2A7868, 112);
        for (int x = 0; x < HI_W; x++) {
            double h1 = Math.sin((x - 32) * Math.PI / 104.0);
            int crest = x >= 48 && x <= 272 ? (int) Math.round(Math.max(0, h1) * 40) : 0;
            drawGrassColumnHi(hi, x, 132 - crest);
        }
        drawStartFlagHi(hi, 28, 120);
        for (int i = 0; i < 5; i++) {
            int rx = 78 + i * 32;
            int ry = 84 - (int) Math.round(Math.sin(i * Math.PI / 4.0) * 28);
            drawRoundRingHi(hi, rx, ry, 6.4f, phase + i * 0.10f);
        }
        drawGoalSignHi(hi, 286, 116);
    }

    private static void drawSkyPlatformsPreview(int[] hi, float phase) {
        drawSkyWithCloudsHi(hi, 0x1F4DA8, 0x78C8FF, phase);
        drawFloatingIslandHi(hi, 16, 132, 76, 24);
        drawFloatingIslandHi(hi, 116, 104, 84, 24);
        drawFloatingIslandHi(hi, 224, 84, 80, 24);
        drawStartFlagHi(hi, 42, 120);
        drawRoundRingHi(hi, 96, 94, 6.4f, phase);
        drawRoundRingHi(hi, 110, 82, 6.4f, phase + 0.12f);
        drawRoundRingHi(hi, 204, 68, 6.4f, phase + 0.24f);
        drawRoundRingHi(hi, 218, 60, 6.4f, phase + 0.36f);
        drawGoalSignHi(hi, 276, 66);
    }

    private static void drawLoopRunPreview(int[] hi, float phase) {
        drawSkyWithCloudsHi(hi, 0x245EB8, 0x67B6F2, phase);
        drawDistantHillsHi(hi, 0x2A7868, 120);
        drawGrassBandHi(hi, 0, HI_W, 136, 44);
        // Bold grassy 360-degree loop in the centre of the runway.
        int lcx = 164, lcy = 88, outerR = 50, innerR = 32;
        for (int y = lcy - outerR; y <= lcy + outerR; y++) {
            for (int x = lcx - outerR; x <= lcx + outerR; x++) {
                if (x < 0 || x >= HI_W || y < 0 || y >= HI_H) continue;
                double d = Math.hypot(x - lcx, y - lcy);
                if (d <= outerR && d >= innerR) {
                    boolean checker = ((x / 10) + (y / 10)) % 2 == 0;
                    int color = d >= outerR - 6 ? (d >= outerR - 2 ? 0xFF7BE885 : 0xFF3FC264)
                            : (checker ? 0xFF9C6634 : 0xFF7B4D25);
                    hi[y * HI_W + x] = color;
                }
            }
        }
        drawStartFlagHi(hi, 32, 124);
        drawRoundRingHi(hi, 78, 116, 6.4f, phase);
        drawRoundRingHi(hi, 164, 48, 6.4f, phase + 0.15f);
        drawRoundRingHi(hi, 208, 88, 6.4f, phase + 0.30f);
        drawGoalSignHi(hi, 280, 118);
    }

    private static void drawEmptyPreview(int[] hi, float phase) {
        for (int y = 0; y < HI_H; y++) {
            int row = lerpRgb(0x132245, 0x1D3566, y / (float) Math.max(1, HI_H - 1));
            Arrays.fill(hi, y * HI_W, (y + 1) * HI_W, 0xFF000000 | row);
        }
        drawStudioGridHi(hi);
        // Gentle pulsing crosshair & start flag inviting scratch building.
        float pulse = 0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2.0);
        int glow = lerpRgb(0x55C6FF, 0xB8EEFF, pulse);
        fillRectHi(hi, 142, 90, 37, 2, 0xFF000000 | glow);
        fillRectHi(hi, 160, 72, 2, 37, 0xFF000000 | glow);
        drawStartFlagHi(hi, 160, 96);
    }

    private static void drawStockCopyPreview(int[] hi, float phase) {
        drawSkyWithCloudsHi(hi, 0x20479A, 0x56A0E0, phase);
        drawDistantHillsHi(hi, 0x266B70, 104);
        // Two layered stage snapshots to convey copying a level from the game.
        fillRectHi(hi, 48, 36, 184, 108, 0xFF0F1B3A);
        fillRectHi(hi, 52, 40, 176, 100, 0xFF397ED6);
        drawGrassBandHi(hi, 52, 176, 104, 36);
        fillRectHi(hi, 84, 52, 188, 108, 0xFFFFC845);
        fillRectHi(hi, 88, 56, 180, 100, 0xFF4CA2EA);
        drawGrassBandHi(hi, 88, 180, 116, 40);
        drawStartFlagHi(hi, 116, 104);
        drawRoundRingHi(hi, 158, 96, 6.0f, phase);
        drawRoundRingHi(hi, 188, 96, 6.0f, phase + 0.16f);
        drawGoalSignHi(hi, 236, 100);
    }

    private static void drawStudioGridHi(int[] hi) {
        for (int y = 0; y < HI_H; y += 20) {
            for (int x = 0; x < HI_W; x++) {
                hi[y * HI_W + x] = 0xFF000000 | brighten(hi[y * HI_W + x] & 0xFFFFFF, 16);
            }
        }
        for (int x = 0; x < HI_W; x += 20) {
            for (int y = 0; y < HI_H; y++) {
                hi[y * HI_W + x] = 0xFF000000 | brighten(hi[y * HI_W + x] & 0xFFFFFF, 16);
            }
        }
    }

    private static void drawSkyWithCloudsHi(int[] hi, int topRgb, int bottomRgb, float phase) {
        for (int y = 0; y < HI_H; y++) {
            int row = lerpRgb(topRgb, bottomRgb, y / (float) Math.max(1, HI_H - 1));
            Arrays.fill(hi, y * HI_W, (y + 1) * HI_W, 0xFF000000 | row);
        }
        int drift = Math.round(phase * HI_W);
        drawCloudWrappedHi(hi, (36 + drift) % HI_W, 24, 52, 14);
        drawCloudWrappedHi(hi, (204 + drift) % HI_W, 32, 60, 14);
    }

    private static void drawCloudWrappedHi(int[] hi, int cx, int y, int w, int h) {
        for (int wrap = -HI_W; wrap <= HI_W; wrap += HI_W) {
            int x = cx + wrap;
            if (x + w < 0 || x >= HI_W) continue;
            fillCircleHi(hi, x + w * 0.28f, y + h * 0.55f, h * 0.62f, 0xFFD9EEFF);
            fillCircleHi(hi, x + w * 0.52f, y + h * 0.35f, h * 0.78f, 0xFFF4FAFF);
            fillCircleHi(hi, x + w * 0.74f, y + h * 0.58f, h * 0.58f, 0xFFD9EEFF);
            fillRectHi(hi, x + 6, y + h / 2, w - 12, h / 2 + 2, 0xFFD9EEFF);
        }
    }

    private static void drawDistantHillsHi(int[] hi, int rgb, int baseY) {
        for (int x = 0; x < HI_W; x++) {
            int h = (int) Math.round((Math.sin(x * 0.0275) * 0.5 + 0.5) * 28 + (Math.cos(x * 0.015) * 0.5 + 0.5) * 12);
            int top = Math.max(20, baseY - h);
            fillRectHi(hi, x, top, 1, HI_H - top, 0xFF000000 | rgb);
        }
    }

    private static void drawGrassBandHi(int[] hi, int x0, int w, int y0, int h) {
        for (int x = Math.max(0, x0); x < Math.min(HI_W, x0 + w); x++) {
            for (int y = Math.max(0, y0); y < Math.min(HI_H, y0 + h); y++) {
                if (y < y0 + 8) {
                    hi[y * HI_W + x] = y < y0 + 2 ? 0xFF7BE885 : 0xFF3CB85B;
                } else {
                    boolean checker = ((x / 12) + (y / 12)) % 2 == 0;
                    hi[y * HI_W + x] = checker ? 0xFF9C6634 : 0xFF7A4B24;
                }
            }
        }
    }

    private static void drawGrassColumnHi(int[] hi, int x, int topY) {
        for (int y = Math.max(0, topY); y < HI_H; y++) {
            if (y < topY + 8) {
                hi[y * HI_W + x] = y < topY + 2 ? 0xFF7BE885 : 0xFF3CB85B;
            } else {
                boolean checker = ((x / 12) + (y / 12)) % 2 == 0;
                hi[y * HI_W + x] = checker ? 0xFF9C6634 : 0xFF7A4B24;
            }
        }
    }

    private static void drawFloatingIslandHi(int[] hi, int x, int y, int w, int h) {
        drawGrassBandHi(hi, x, w, y, h);
        fillRectHi(hi, x + 6, y + h, w - 12, 8, 0xFF6B401E);
        fillRectHi(hi, x + 16, y + h + 8, w - 32, 6, 0xFF543216);
    }

    private static int backdropColor(Level level) {
        Palette.Color vdpBackdrop = level.getBackdropColor();
        if (vdpBackdrop != null) {
            int rgb = ((vdpBackdrop.r & 0xFF) << 16) | ((vdpBackdrop.g & 0xFF) << 8) | (vdpBackdrop.b & 0xFF);
            if (rgb != 0) return rgb;
        }
        for (int line : new int[]{2, 0}) {
            if (level.getPaletteCount() > line && level.getPalette(line) != null) {
                Palette.Color c = level.getPalette(line).getColor(0);
                int rgb = ((c.r & 0xFF) << 16) | ((c.g & 0xFF) << 8) | (c.b & 0xFF);
                if (rgb != 0) return rgb;
            }
        }
        return 0x2456A8;
    }

    private static void fillRectHi(int[] hi, int x, int y, int w, int h, int argb) {
        int x0 = Math.max(0, x), y0 = Math.max(0, y);
        int x1 = Math.min(HI_W, x + w), y1 = Math.min(HI_H, y + h);
        if (x0 >= x1 || y0 >= y1) return;
        for (int py = y0; py < y1; py++) {
            Arrays.fill(hi, py * HI_W + x0, py * HI_W + x1, argb);
        }
    }

    private static void fillCircleHi(int[] hi, float cx, float cy, float r, int argb) {
        int x0 = Math.max(0, (int) Math.floor(cx - r));
        int x1 = Math.min(HI_W - 1, (int) Math.ceil(cx + r));
        int y0 = Math.max(0, (int) Math.floor(cy - r));
        int y1 = Math.min(HI_H - 1, (int) Math.ceil(cy + r));
        float r2 = r * r;
        for (int py = y0; py <= y1; py++) {
            float dy = py - cy;
            int row = py * HI_W;
            for (int px = x0; px <= x1; px++) {
                float dx = px - cx;
                if (dx * dx + dy * dy <= r2) hi[row + px] = argb;
            }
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
