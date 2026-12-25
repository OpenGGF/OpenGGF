package com.openggf.tools.modsdk;

import com.openggf.tools.modpack.ArtConverter;
import com.openggf.tools.modpack.NoClobberPublisher;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.objects.PlayableSheetReader;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpriteMappingRasterizer;
import com.openggf.level.render.SpritePieceRenderer;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Stateful in-place reload session for local PNG/YAML sprite sheets (.ggfs) and
 * playable sheets (.ggfp). Reuses {@link ArtConverter}, {@link PlayableArtConverter},
 * {@link SpriteMappingRasterizer} and {@link PngCodec} with zero AWT dependencies.
 */
final class SpritePreviewSession implements AutoCloseable {
    static final int DEFAULT_SCALE = 4;
    static final int MIN_SCALE = 1;
    static final int MAX_SCALE = 8;

    private static final int CHECKER_LIGHT = 0xFF3E4252;
    private static final int CHECKER_DARK = 0xFF2E3240;
    private static final int ORIGIN_MAGENTA = 0xFFFF00FF;
    private static final int BORDER_COLOR = 0xFF565C70;
    private static final int SWATCH_SIZE = 12;
    private static final int SWATCH_BAR_HEIGHT = 18;
    private static final int MAX_ANSI_DIMENSION = 48;

    record RenderedFrame(int index, int delay, int width, int height,
                         int originX, int originY, int[] argb) {
        RenderedFrame {
            argb = argb.clone();
        }

        @Override public int[] argb() { return argb.clone(); }

        int pixel(int x, int y) {
            return argb[y * width + x];
        }
    }

    record AnimationSummary(String name, List<Integer> frames, List<Integer> durations,
                            boolean speedDriven, String endAction, String nextAnimation) {
        AnimationSummary {
            frames = List.copyOf(frames);
            durations = List.copyOf(durations);
        }
    }

    record Snapshot(int generation,
                    boolean playable,
                    BakedSheetReader.BakedSheet bakedSheet,
                    Optional<PlayableSheetReader.PlayableSheet> playableSheet,
                    byte[] encodedBytes,
                    int patternCount,
                    int frameCount,
                    int bankSize,
                    int paletteLine,
                    int[] paletteArgb,
                    List<RenderedFrame> frames,
                    Map<String, AnimationSummary> animations,
                    PixelImage contactSheet,
                    int scale,
                    String encodedSha256,
                    String pixelsSha256,
                    Path previewPngPath,
                    boolean usesSecondaryPaletteLines) {
        Snapshot {
            encodedBytes = encodedBytes.clone();
            paletteArgb = paletteArgb.clone();
            frames = List.copyOf(frames);
            animations = Map.copyOf(animations);
        }

        @Override public byte[] encodedBytes() { return encodedBytes.clone(); }
        @Override public int[] paletteArgb() { return paletteArgb.clone(); }
    }

    sealed interface ReloadOutcome permits ReloadOutcome.Updated, ReloadOutcome.Failed {
        record Updated(Snapshot snapshot, boolean contentChanged) implements ReloadOutcome {}
        record Failed(String message, Optional<Snapshot> retained) implements ReloadOutcome {}
    }

    private final Path imagePath;
    private final Path sheetPath;
    private final boolean playable;
    private final Path previewPngPath;
    private final boolean ownsTempPreviewPng;
    private final ModInputLimits limits;
    private int scale;
    private Snapshot current;
    private String lastError;
    private int generation;
    private boolean closed;

    SpritePreviewSession(Path imagePath, Path sheetPath, boolean playable,
                         Path previewPngPath, boolean ownsTempPreviewPng,
                         int scale, ModInputLimits limits) throws IOException {
        this.imagePath = Objects.requireNonNull(imagePath, "imagePath").toAbsolutePath().normalize();
        this.sheetPath = Objects.requireNonNull(sheetPath, "sheetPath").toAbsolutePath().normalize();
        this.playable = playable;
        this.previewPngPath = previewPngPath == null ? null : previewPngPath.toAbsolutePath().normalize();
        this.ownsTempPreviewPng = ownsTempPreviewPng;
        this.scale = requireScale(scale);
        this.limits = Objects.requireNonNull(limits, "limits");
        if (this.previewPngPath != null) {
            rejectSourceClobber(this.previewPngPath, this.imagePath, "source image");
            rejectSourceClobber(this.previewPngPath, this.sheetPath, "sheet manifest");
            if (!ownsTempPreviewPng && Files.exists(this.previewPngPath, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Choose a new --out file. Already exists: " + this.previewPngPath);
            }
        }
    }

    static int requireScale(int value) {
        if (value < MIN_SCALE || value > MAX_SCALE) {
            throw new IllegalArgumentException("Scale must be in " + MIN_SCALE + ".." + MAX_SCALE);
        }
        return value;
    }

    synchronized ReloadOutcome reload() {
        ensureOpen();
        try {
            rejectSymlink(imagePath, "PNG image");
            rejectSymlink(sheetPath, "sheet manifest");

            BakedSheetReader.BakedSheet baked;
            Optional<PlayableSheetReader.PlayableSheet> playableSheet;
            byte[] encoded;
            int bankSize;
            Map<String, AnimationSummary> animations;

            if (playable) {
                PlayableArtConverter.BuiltPlayable built =
                        new PlayableArtConverter(limits).buildPlayable(imagePath, sheetPath);
                baked = built.baseSheet();
                playableSheet = Optional.of(built.sheet());
                encoded = built.encodedGgfp();
                bankSize = built.bankSize();
                animations = summarizeAnimations(built.sheet());
            } else {
                ArtConverter.BuiltSheet built = new ArtConverter(limits).buildSheet(imagePath, sheetPath);
                baked = built.sheet();
                playableSheet = Optional.empty();
                encoded = built.encodedGgfs();
                bankSize = 0;
                animations = Map.of();
            }

            BakedSheetReader.Palette sheetPalette = baked.palette().orElseThrow(
                    () -> new IllegalArgumentException("Sprite sheet requires a 16-color palette"));
            int paletteLine = sheetPalette.line();
            int[] palette16 = decodeGenesisPalette(sheetPalette.colors());
            int[] palette64 = expandToAllLines(palette16);
            boolean usesSecondaryLines = hasSecondaryPaletteIndex(baked.frames());

            ContactLayout layout = contactLayout(baked, scale);
            List<RenderedFrame> renderedFrames = new ArrayList<>(baked.frames().size());
            Pattern[] basePatterns = baked.patterns();
            for (int i = 0; i < baked.frames().size(); i++) {
                BakedSheetReader.Frame frame = baked.frames().get(i);
                Pattern[] tiles = playableSheet.isPresent()
                        ? buildDplcBank(playableSheet.get().frames().get(i), basePatterns, bankSize)
                        : basePatterns;
                SpriteMappingRasterizer.RasterizedFrame raster = SpriteMappingRasterizer.rasterize(
                        frame.mapping(), tiles, palette64, paletteLine, 0);
                renderedFrames.add(new RenderedFrame(i, frame.delay(),
                        raster.width(), raster.height(), raster.originX(), raster.originY(), raster.argb()));
            }

            PixelImage contactSheet = renderContactSheet(renderedFrames, palette16, scale, layout);
            if (previewPngPath != null) {
                writePreviewPngAtomically(previewPngPath, contactSheet);
            }

            String encodedSha = AudioConverter.sha256(encoded);
            String pixelsSha = hashRenderedFrames(renderedFrames);
            boolean changed = current == null
                    || !current.encodedSha256().equals(encodedSha)
                    || !current.pixelsSha256().equals(pixelsSha);
            int nextGeneration = ++generation;
            Snapshot next = new Snapshot(nextGeneration, playable, baked, playableSheet, encoded,
                    basePatterns.length, renderedFrames.size(), bankSize, paletteLine, palette16,
                    renderedFrames, animations, contactSheet, scale, encodedSha, pixelsSha,
                    previewPngPath, usesSecondaryLines);
            current = next;
            lastError = null;
            return new ReloadOutcome.Updated(next, changed);
        } catch (IOException | IllegalArgumentException | ArithmeticException
                 | SecurityException | YAMLException failure) {
            lastError = safeMessage(failure);
            return new ReloadOutcome.Failed(lastError, Optional.ofNullable(current));
        }
    }

    synchronized Snapshot setScale(int newScale) throws IOException {
        ensureOpen();
        requireScale(newScale);
        if (current == null) {
            scale = newScale;
            return null;
        }
        PixelImage contactSheet = renderContactSheet(current.frames(), current.paletteArgb(), newScale,
                contactLayout(current.bakedSheet(), newScale));
        if (previewPngPath != null) {
            writePreviewPngAtomically(previewPngPath, contactSheet);
        }
        scale = newScale;
        current = new Snapshot(current.generation(), current.playable(), current.bakedSheet(),
                current.playableSheet(), current.encodedBytes(), current.patternCount(), current.frameCount(),
                current.bankSize(), current.paletteLine(), current.paletteArgb(), current.frames(),
                current.animations(), contactSheet, scale, current.encodedSha256(), current.pixelsSha256(),
                current.previewPngPath(), current.usesSecondaryPaletteLines());
        return current;
    }

    synchronized Optional<Snapshot> current() {
        return Optional.ofNullable(current);
    }

    synchronized Optional<String> lastError() {
        return Optional.ofNullable(lastError);
    }

    List<Path> watchedFiles() {
        return List.of(imagePath, sheetPath);
    }

    Path previewPngPath() {
        return previewPngPath;
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        if (ownsTempPreviewPng && previewPngPath != null) {
            Files.deleteIfExists(previewPngPath);
        }
    }

    static String renderFrameAnsi(RenderedFrame frame) {
        Objects.requireNonNull(frame, "frame");
        int step = Math.max(1, (Math.max(frame.width(), frame.height()) + MAX_ANSI_DIMENSION - 1)
                / MAX_ANSI_DIMENSION);
        int sampledW = (frame.width() + step - 1) / step;
        int sampledH = (frame.height() + step - 1) / step;
        StringBuilder out = new StringBuilder();
        for (int row = 0; row < sampledH; row += 2) {
            for (int col = 0; col < sampledW; col++) {
                int top = sampleRgbOverChecker(frame, col * step, row * step);
                int bottom = row + 1 < sampledH
                        ? sampleRgbOverChecker(frame, col * step, (row + 1) * step)
                        : CHECKER_DARK;
                out.append("\u001B[38;2;")
                        .append((top >>> 16) & 0xFF).append(';')
                        .append((top >>> 8) & 0xFF).append(';')
                        .append(top & 0xFF)
                        .append(";48;2;")
                        .append((bottom >>> 16) & 0xFF).append(';')
                        .append((bottom >>> 8) & 0xFF).append(';')
                        .append(bottom & 0xFF)
                        .append("m\u2580");
            }
            out.append("\u001B[0m\n");
        }
        return out.toString();
    }

    private static int sampleRgbOverChecker(RenderedFrame frame, int x, int y) {
        int clampedX = Math.min(x, frame.width() - 1);
        int clampedY = Math.min(y, frame.height() - 1);
        int argb = frame.pixel(clampedX, clampedY);
        if ((argb >>> 24) != 0) {
            return argb & 0x00FFFFFF;
        }
        return (((clampedX / 4) + (clampedY / 4)) & 1) == 0 ? (CHECKER_LIGHT & 0xFFFFFF) : (CHECKER_DARK & 0xFFFFFF);
    }

    private static int[] decodeGenesisPalette(int[] genesisWords) {
        int[] argb = new int[16];
        Palette.Color decoded = new Palette.Color();
        argb[0] = 0x00000000;
        for (int i = 1; i < 16 && i < genesisWords.length; i++) {
            decoded.fromSegaFormat(genesisWords[i]);
            argb[i] = 0xFF000000
                    | ((decoded.r & 0xFF) << 16)
                    | ((decoded.g & 0xFF) << 8)
                    | (decoded.b & 0xFF);
        }
        return argb;
    }

    private static int[] expandToAllLines(int[] line16) {
        int[] full = new int[64];
        for (int line = 0; line < 4; line++) {
            System.arraycopy(line16, 0, full, line * 16, 16);
        }
        return full;
    }

    private static boolean hasSecondaryPaletteIndex(List<BakedSheetReader.Frame> frames) {
        for (BakedSheetReader.Frame frame : frames) {
            for (SpriteMappingPiece piece : frame.mapping().pieces()) {
                if (piece.paletteIndex() != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Pattern[] buildDplcBank(PlayableSheetReader.Frame frame, Pattern[] patterns, int bankSize) {
        Pattern[] bank = new Pattern[Math.max(1, bankSize)];
        for (PlayableSheetReader.DplcRun run : frame.runs()) {
            for (int i = 0; i < run.tileCount(); i++) {
                int src = run.sourceTile() + i;
                int dst = run.bankOffset() + i;
                if (src >= 0 && src < patterns.length && dst >= 0 && dst < bank.length) {
                    bank[dst] = patterns[src];
                }
            }
        }
        return bank;
    }

    private static Map<String, AnimationSummary> summarizeAnimations(PlayableSheetReader.PlayableSheet sheet) {
        Map<String, AnimationSummary> result = new LinkedHashMap<>();
        for (var entry : sheet.animations().entrySet()) {
            PlayableSheetReader.Animation animation = entry.getValue();
            List<Integer> frameIndices = animation.steps().stream()
                    .map(PlayableSheetReader.AnimationStep::frameIndex).toList();
            List<Integer> durations = animation.steps().stream()
                    .map(PlayableSheetReader.AnimationStep::duration).toList();
            result.put(entry.getKey(), new AnimationSummary(entry.getKey(), frameIndices, durations,
                    animation.speedDriven(), animation.endAction().name(), animation.nextAnimation()));
        }
        return result;
    }

    private record ContactLayout(int cellW, int cellH, int cols, int width, int height) { }

    // Even a tiny PNG can describe pieces thousands of pixels apart. Bound the entire
    // scaled grid before the rasterizer allocates a single frame.
    private ContactLayout contactLayout(BakedSheetReader.BakedSheet baked, int scale) {
        int maxW = 8;
        int maxH = 8;
        for (var frame : baked.frames()) {
            var bounds = SpritePieceRenderer.computeFrameBounds(frame.mapping().pieces(), false, false);
            maxW = Math.max(maxW, bounds.width());
            maxH = Math.max(maxH, bounds.height());
        }
        int cellW = Math.addExact(Math.multiplyExact(maxW, scale), 16);
        int cellH = Math.addExact(Math.multiplyExact(maxH, scale), 20);
        int count = Math.max(1, baked.frames().size());
        int cols = Math.min(8, count);
        int rows = (count + cols - 1) / cols;
        long width = Math.max((long) cols * cellW, 16 * (SWATCH_SIZE + 2) + 8);
        long height = SWATCH_BAR_HEIGHT + (long) rows * cellH;
        if (width > limits.maxImageWidth() || height > limits.maxImageHeight()
                || width * height > limits.maxImagePixels()) {
            throw new IllegalArgumentException("Preview " + width + "x" + height
                    + " exceeds image limits. Check piece offsets or lower --scale.");
        }
        return new ContactLayout(cellW, cellH, cols, (int) width, (int) height);
    }

    private static PixelImage renderContactSheet(List<RenderedFrame> frames, int[] palette16, int scale,
                                                 ContactLayout layout) {
        int width = layout.width(), height = layout.height();
        int cellW = layout.cellW(), cellH = layout.cellH(), cols = layout.cols();
        PixelImage sheet = PixelImage.blank(width, height);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = y < SWATCH_BAR_HEIGHT
                        ? 0xFF1E222C
                        : (((x / 8) + ((y - SWATCH_BAR_HEIGHT) / 8)) & 1) == 0 ? CHECKER_LIGHT : CHECKER_DARK;
                sheet.setRGB(x, y, color);
            }
        }

        // Palette swatch strip at the top; index 0 shows checkerboard for transparency.
        for (int i = 0; i < 16; i++) {
            int sx = 4 + i * (SWATCH_SIZE + 2);
            int sy = 3;
            for (int dy = 0; dy < SWATCH_SIZE; dy++) {
                for (int dx = 0; dx < SWATCH_SIZE; dx++) {
                    int color = i == 0
                            ? (((dx / 4) + (dy / 4)) & 1) == 0 ? CHECKER_LIGHT : CHECKER_DARK
                            : palette16[i];
                    sheet.setRGB(sx + dx, sy + dy, color);
                }
            }
        }

        for (int i = 0; i < frames.size(); i++) {
            RenderedFrame frame = frames.get(i);
            int cellX = (i % cols) * cellW;
            int cellY = SWATCH_BAR_HEIGHT + (i / cols) * cellH;
            drawCellBorder(sheet, cellX, cellY, cellW, cellH);
            SpriteSheetDump.digits(sheet, frame.index(), cellX + 3, cellY + 3);

            int drawX = cellX + (cellW - frame.width() * scale) / 2;
            int drawY = cellY + 12 + (cellH - 16 - frame.height() * scale) / 2;
            for (int py = 0; py < frame.height(); py++) {
                for (int px = 0; px < frame.width(); px++) {
                    int argb = frame.pixel(px, py);
                    if ((argb >>> 24) == 0) {
                        continue;
                    }
                    for (int sy = 0; sy < scale; sy++) {
                        for (int sx = 0; sx < scale; sx++) {
                            int tx = drawX + px * scale + sx;
                            int ty = drawY + py * scale + sy;
                            if (tx >= 0 && ty >= 0 && tx < width && ty < height) {
                                sheet.setRGB(tx, ty, argb);
                            }
                        }
                    }
                }
            }
            int ox = drawX + frame.originX() * scale;
            int oy = drawY + frame.originY() * scale;
            drawOriginMarker(sheet, ox, oy);
        }
        return sheet;
    }

    private static void drawCellBorder(PixelImage sheet, int x, int y, int w, int h) {
        for (int dx = 0; dx < w; dx++) {
            setIfInBounds(sheet, x + dx, y, BORDER_COLOR);
            setIfInBounds(sheet, x + dx, y + h - 1, BORDER_COLOR);
        }
        for (int dy = 0; dy < h; dy++) {
            setIfInBounds(sheet, x, y + dy, BORDER_COLOR);
            setIfInBounds(sheet, x + w - 1, y + dy, BORDER_COLOR);
        }
    }

    private static void drawOriginMarker(PixelImage sheet, int ox, int oy) {
        for (int d = -2; d <= 2; d++) {
            setIfInBounds(sheet, ox + d, oy, ORIGIN_MAGENTA);
            setIfInBounds(sheet, ox, oy + d, ORIGIN_MAGENTA);
        }
    }

    private static void setIfInBounds(PixelImage sheet, int x, int y, int argb) {
        if (x >= 0 && y >= 0 && x < sheet.getWidth() && y < sheet.getHeight()) {
            sheet.setRGB(x, y, argb);
        }
    }

    private void writePreviewPngAtomically(Path target, PixelImage image) throws IOException {
        byte[] encoded = PngCodec.encode(image);
        Path parent = Objects.requireNonNull(target.getParent(), "preview PNG parent");
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, ".ggfmod-preview-", ".png");
        boolean moved = false;
        try {
            Files.write(temp, encoded);
            if (current == null && !ownsTempPreviewPng) {
                NoClobberPublisher.publish(temp, target, () -> { });
            } else {
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException fallback) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            moved = true;
        } finally {
            if (!moved) {
                Files.deleteIfExists(temp);
            }
        }
    }

    private static String hashRenderedFrames(List<RenderedFrame> frames) {
        java.security.MessageDigest digest;
        try {
            digest = java.security.MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
        ByteBuffer header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(frames.size());
        digest.update(header.array(), 0, Integer.BYTES);
        byte[] chunk = new byte[8192];
        for (RenderedFrame frame : frames) {
            header.clear();
            header.putInt(frame.index()).putInt(frame.delay())
                    .putInt(frame.width()).putInt(frame.height())
                    .putInt(frame.originX()).putInt(frame.originY());
            digest.update(header.array(), 0, 24);
            int[] pixels = frame.argb();
            int offset = 0;
            while (offset < pixels.length) {
                int count = Math.min(pixels.length - offset, chunk.length / Integer.BYTES);
                ByteBuffer buffer = ByteBuffer.wrap(chunk, 0, count * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
                buffer.asIntBuffer().put(pixels, offset, count);
                digest.update(chunk, 0, count * Integer.BYTES);
                offset += count;
            }
        }
        return com.openggf.platform.HexBytes.format(digest.digest());
    }

    private static void rejectSymlink(Path path, String label) throws IOException {
        if (Files.isSymbolicLink(path)) {
            throw new IOException("Symlinked " + label + " is not allowed: " + path);
        }
    }

    private static void rejectSourceClobber(Path output, Path source, String label) throws IOException {
        if (output.equals(source) || (Files.exists(output) && Files.exists(source) && Files.isSameFile(output, source))) {
            throw new IllegalArgumentException("Preview --out must not overwrite " + label + ": " + source);
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Sprite preview session is closed");
        }
    }

    private static String safeMessage(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }
}
