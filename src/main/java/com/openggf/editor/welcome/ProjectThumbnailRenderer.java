package com.openggf.editor.welcome;

import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.game.GameId;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpawn;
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
 * Pure-Java software thumbnail renderer for editor projects. Runs safely off the main/GL thread
 * during save and autosave, decoding the authored terrain around the level start directly from
 * the immutable level snapshot into a crisp 160x90 PNG.
 */
public final class ProjectThumbnailRenderer {
    public static final int WIDTH = 160;
    public static final int HEIGHT = 90;
    private static final int WORLD_SAMPLE_SCALE = 2; // 320x180 world pixels -> 160x90 thumbnail

    private ProjectThumbnailRenderer() { }

    public static PixelImage render(EditorProjectMetadata metadata, Level level) {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(level, "level");
        int[] pixels = new int[WIDTH * HEIGHT];

        // Fill with a pleasant sky gradient derived from palette 0 backdrop colour.
        int skyTop = backdropColor(level);
        int skyBottom = brighten(skyTop, 26);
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
        int camX = Math.clamp(metadata.startX() - viewW / 3, 0, Math.max(0, worldW - viewW));
        int camY = Math.clamp(metadata.startY() - viewH / 2, 0, Math.max(0, worldH - viewH));

        // Precompute palette RGB table (4 lines x 16 entries).
        int[][] pal = new int[4][16];
        for (int line = 0; line < Math.min(4, level.getPaletteCount()); line++) {
            Palette p = level.getPalette(line);
            for (int c = 0; c < 16; c++) {
                Palette.Color col = p.getColor(c);
                pal[line][c] = ((col.r & 0xFF) << 16) | ((col.g & 0xFF) << 8) | (col.b & 0xFF);
            }
        }

        // Draw BG layer subtly if present, then FG layer crisply.
        if (level.getMap().getLayerCount() > 1) {
            drawLayer(pixels, level, pal, 1, camX, camY, true);
        }
        drawLayer(pixels, level, pal, 0, camX, camY, false);

        // Draw rings, goal and start position markers so sparse levels remain readable at a glance.
        for (RingSpawn ring : level.getRings()) {
            int tx = (ring.x() - camX) / WORLD_SAMPLE_SCALE;
            int ty = (ring.y() - camY) / WORLD_SAMPLE_SCALE;
            fillRect(pixels, tx - 1, ty - 1, 3, 3, 0xFFFFD845);
        }
        for (ObjectSpawn obj : level.getObjects()) {
            int tx = (obj.x() - camX) / WORLD_SAMPLE_SCALE;
            int ty = (obj.y() - camY) / WORLD_SAMPLE_SCALE;
            if (EditorLevelCheck.isGoal(metadata.gameId(), obj)) {
                fillRect(pixels, tx - 2, ty - 5, 5, 10, 0xFF5BD68A);
                fillRect(pixels, tx - 1, ty - 4, 3, 4, 0xFFFFD845);
            } else {
                fillRect(pixels, tx - 2, ty - 2, 4, 4, 0xFF5EC2FF);
            }
        }
        int sx = (metadata.startX() - camX) / WORLD_SAMPLE_SCALE;
        int sy = (metadata.startY() - camY) / WORLD_SAMPLE_SCALE;
        fillRect(pixels, sx - 2, sy - 4, 5, 7, 0xFF2E6CFF);
        fillRect(pixels, sx - 1, sy - 3, 3, 3, 0xFFFFFFFF);

        return new PixelImage(WIDTH, HEIGHT, pixels);
    }

    /** Generates a clean non-ROM fallback card picture when a project's thumbnail is missing. */
    public static PixelImage renderPlaceholder(GameId gameId) {
        int[] pixels = new int[WIDTH * HEIGHT];
        int top = 0x1D3B74;
        int bottom = brighten(top, 30);
        for (int y = 0; y < HEIGHT; y++) {
            int row = lerpRgb(top, bottom, y / (float) Math.max(1, HEIGHT - 1));
            for (int x = 0; x < WIDTH; x++) {
                boolean checker = ((x / 8) + (y / 8)) % 2 == 0;
                int c = checker ? row : brighten(row, 8);
                pixels[y * WIDTH + x] = 0xFF000000 | c;
            }
        }
        // Subtle stylized horizon floor band.
        fillRect(pixels, 0, HEIGHT - 22, WIDTH, 4, 0xFF5BD68A);
        fillRect(pixels, 0, HEIGHT - 18, WIDTH, 18, 0xFF523926);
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

    private static void drawLayer(
            int[] pixels, Level level, int[][] pal, int layer, int camX, int camY, boolean dimBg) {
        int blockPx = level.getBlockPixelSize();
        int side = level.getChunksPerBlockSide();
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

    private static int backdropColor(Level level) {
        if (level.getPaletteCount() > 0) {
            Palette.Color c = level.getPalette(0).getColor(0);
            int rgb = ((c.r & 0xFF) << 16) | ((c.g & 0xFF) << 8) | (c.b & 0xFF);
            if (rgb != 0) return rgb;
        }
        return 0x1D3B74;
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
