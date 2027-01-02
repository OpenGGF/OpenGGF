package com.openggf.editor.share;

import com.openggf.i18n.LocaleView;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Pure-Java picture import and export for custom sprites.
 *
 * <p>Validates PNG headers and chunk framing before pixel allocation, detects sprite-sheet cells
 * across transparent gaps, supports nearest-pixel 1x..4x downscaling, reduces colours to 15
 * Genesis 9-bit colours in perceptual Oklab space (or matches an existing palette), and exports
 * single frames, sprite sheets, and animated PNG (APNG) previews without AWT or third-party codecs.
 */
public final class SpritePictures {
    public static final int MAX_PNG_BYTES = 16 * 1024 * 1024;
    public static final int MAX_SOURCE_DIMENSION = 4096;
    public static final long MAX_SOURCE_PIXELS = 4_194_304L;
    public static final int MIN_SCALE = 1;
    public static final int MAX_SCALE = 4;

    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    /** 4x4 Bayer ordered-dither thresholds in 0..15. */
    private static final int[][] BAYER_4X4 = {
            {0, 8, 2, 10},
            {12, 4, 14, 6},
            {3, 11, 1, 9},
            {15, 7, 13, 5}
    };
    private static final double DITHER_SPREAD_SRGB = 24.0;
    private static final int KMEANS_ITERATIONS = 12;

    private SpritePictures() { }

    /** Typed picture-import failure carrying a localized creator-facing explanation. */
    public static final class PictureException extends IOException implements ShareUserMessages.LocalizableFailure {
        public enum Kind { WRONG_FILE, TOO_BIG, DAMAGED, TOO_MANY_FRAMES, FRAME_TOO_LARGE }

        private final Kind kind;

        public PictureException(Kind kind, String technicalMessage) {
            super(technicalMessage);
            this.kind = Objects.requireNonNull(kind, "kind");
        }

        public PictureException(Kind kind, String technicalMessage, Throwable cause) {
            super(technicalMessage, cause);
            this.kind = Objects.requireNonNull(kind, "kind");
        }

        public Kind kind() { return kind; }

        @Override
        public String userMessage(LocaleView messages) {
            return switch (kind) {
                case WRONG_FILE -> messages.text("share.error.png_wrong_file");
                case TOO_BIG -> messages.text("share.error.png_too_big");
                case DAMAGED -> messages.text("share.error.png_damaged");
                case TOO_MANY_FRAMES -> messages.text("share.error.png_too_many_frames",
                        Map.of("max", CreationDefinition.MAX_FRAMES));
                case FRAME_TOO_LARGE -> messages.text("share.error.png_frame_too_large");
            };
        }
    }

    /** How transparent pixels are distinguished from visible ink. */
    public sealed interface Transparency permits Transparency.Auto, Transparency.Alpha,
            Transparency.Corner, Transparency.ColorKey {
        record Auto() implements Transparency { }
        record Alpha() implements Transparency { }
        record Corner(CornerPosition position) implements Transparency {
            public Corner { Objects.requireNonNull(position, "position"); }
        }
        record ColorKey(int rgb) implements Transparency {
            public ColorKey { rgb = rgb & 0x00FFFFFF; }
        }
    }

    public enum CornerPosition { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    /** How a source picture is sliced into frames. */
    public sealed interface SheetMode permits SheetMode.Single, SheetMode.AutoSheet, SheetMode.Grid {
        record Single() implements SheetMode { }
        record AutoSheet() implements SheetMode { }
        record Grid(int cellWidth, int cellHeight) implements SheetMode {
            public Grid {
                if (cellWidth < 1 || cellWidth > MAX_SOURCE_DIMENSION
                        || cellHeight < 1 || cellHeight > MAX_SOURCE_DIMENSION) {
                    throw new IllegalArgumentException("Sheet cell size must be in 1.." + MAX_SOURCE_DIMENSION);
                }
            }
        }
    }

    /** Complete import configuration for {@link #importPng}. */
    public record ImportOptions(
            SheetMode sheetMode,
            int scale,
            Transparency transparency,
            boolean orderedDither,
            CreationPalette existingPalette,
            String paletteName) {
        public ImportOptions {
            Objects.requireNonNull(sheetMode, "sheetMode");
            Objects.requireNonNull(transparency, "transparency");
            if (scale < MIN_SCALE || scale > MAX_SCALE) {
                throw new IllegalArgumentException("Scale must be 1, 2, 3 or 4");
            }
            if (paletteName == null || paletteName.isBlank()) {
                paletteName = "Imported";
            }
        }

        public static ImportOptions defaults() {
            return new ImportOptions(new SheetMode.AutoSheet(), 1, new Transparency.Auto(),
                    false, null, "Imported");
        }

        public ImportOptions withSheetMode(SheetMode mode) {
            return new ImportOptions(mode, scale, transparency, orderedDither, existingPalette, paletteName);
        }

        public ImportOptions withScale(int nextScale) {
            return new ImportOptions(sheetMode, nextScale, transparency, orderedDither, existingPalette, paletteName);
        }

        public ImportOptions withTransparency(Transparency nextTransparency) {
            return new ImportOptions(sheetMode, scale, nextTransparency, orderedDither, existingPalette, paletteName);
        }

        public ImportOptions withOrderedDither(boolean nextDither) {
            return new ImportOptions(sheetMode, scale, transparency, nextDither, existingPalette, paletteName);
        }

        public ImportOptions withExistingPalette(CreationPalette palette) {
            return new ImportOptions(sheetMode, scale, transparency, orderedDither, palette, paletteName);
        }

        public ImportOptions withPaletteName(String name) {
            return new ImportOptions(sheetMode, scale, transparency, orderedDither, existingPalette, name);
        }
    }

    /** Source-pixel rectangle for one detected or sliced frame cell. */
    public record CellRect(int x, int y, int width, int height) { }

    /** Detected sheet geometry before quantisation. */
    public record DetectedSheet(int cellWidth, int cellHeight, List<CellRect> cells) {
        public DetectedSheet { cells = List.copyOf(cells); }
    }

    /** Validated PNG header information read before allocating pixel storage. */
    public record PngHeader(int width, int height, int bitDepth, int colorType, int byteLength) { }

    /**
     * Quantised import preview that the Sprite Studio or file-drop flow can display before accepting.
     */
    public record ImportPreview(
            int frameWidth,
            int frameHeight,
            int detectedCellWidth,
            int detectedCellHeight,
            int scale,
            int sourceWidth,
            int sourceHeight,
            CreationPalette palette,
            List<CreationDefinition.Frame> frames,
            int distinctSourceColors,
            int paletteColorsUsed) {
        public ImportPreview {
            Objects.requireNonNull(palette, "palette");
            frames = List.copyOf(Objects.requireNonNull(frames, "frames"));
        }

        /** Renders one quantised preview frame as an ARGB {@link PixelImage}. */
        public PixelImage renderFrame(int frameIndex) {
            return SpritePictures.renderFrame(frames.get(frameIndex), frameWidth, frameHeight, palette);
        }

        /** Builds a complete {@link CreationDefinition} with a default idle animation and tight hitbox. */
        public CreationDefinition toCreation(String id, String name, int paletteSlot, CreationBehaviour behaviour) {
            List<CreationDefinition.Step> steps = new ArrayList<>(frames.size());
            for (int i = 0; i < frames.size(); i++) {
                steps.add(new CreationDefinition.Step(i, 8));
            }
            var animation = new CreationDefinition.Animation(
                    CreationDefinition.Role.IDLE, CreationDefinition.Loop.LOOP, steps);
            return new CreationDefinition(id, name, frameWidth, frameHeight, paletteSlot,
                    frames, List.of(animation), tightHitbox(frames, frameWidth, frameHeight), behaviour);
        }
    }

    /** Reads and validates a PNG file header without allocating pixel buffers. */
    public static PngHeader inspectHeader(Path file) throws IOException {
        return inspectHeader(readBoundedPng(file));
    }

    /** Validates PNG signature, IHDR CRC, bounded dimensions, total pixels, and chunk framing. */
    public static PngHeader inspectHeader(byte[] encoded) throws IOException {
        Objects.requireNonNull(encoded, "encoded");
        if (encoded.length > MAX_PNG_BYTES) {
            throw new PictureException(PictureException.Kind.TOO_BIG, "PNG file exceeds the " + (MAX_PNG_BYTES / (1024 * 1024))
                    + " MiB limit (got " + formatMiB(encoded.length) + ")");
        }
        if (encoded.length < PNG_SIGNATURE.length + 25) {
            throw new PictureException(PictureException.Kind.DAMAGED, "File is too short to be a valid PNG");
        }
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (encoded[i] != PNG_SIGNATURE[i]) {
                throw new PictureException(PictureException.Kind.WRONG_FILE, "File is not a PNG image");
            }
        }
        int ihdrLength = readInt(encoded, 8);
        if (ihdrLength != 13 || !"IHDR".equals(ascii(encoded, 12, 4))) {
            throw new PictureException(PictureException.Kind.DAMAGED, "PNG header is missing or malformed");
        }
        verifyChunkCrc(encoded, 12, 13, "IHDR");
        int width = readInt(encoded, 16);
        int height = readInt(encoded, 20);
        int bitDepth = encoded[24] & 0xFF;
        int colorType = encoded[25] & 0xFF;
        int compression = encoded[26] & 0xFF;
        int filter = encoded[27] & 0xFF;
        int interlace = encoded[28] & 0xFF;
        if (width <= 0 || height <= 0) {
            throw new PictureException(PictureException.Kind.DAMAGED, "PNG dimensions must be positive");
        }
        if (width > MAX_SOURCE_DIMENSION || height > MAX_SOURCE_DIMENSION) {
            throw new PictureException(PictureException.Kind.TOO_BIG, "PNG image " + width + "x" + height
                    + " exceeds the maximum " + MAX_SOURCE_DIMENSION + "x" + MAX_SOURCE_DIMENSION + " pixels");
        }
        long pixels = (long) width * (long) height;
        if (pixels > MAX_SOURCE_PIXELS) {
            throw new PictureException(PictureException.Kind.TOO_BIG, "PNG image has " + pixels + " pixels, exceeding the "
                    + MAX_SOURCE_PIXELS + "-pixel limit");
        }
        if (compression != 0 || filter != 0 || interlace > 1) {
            throw new PictureException(PictureException.Kind.DAMAGED, "Unsupported PNG compression, filter or interlace method");
        }
        // Walk every chunk header before allocating any pixel buffer to reject truncated or crafted files.
        boolean sawIdat = false;
        boolean sawIend = false;
        int cursor = PNG_SIGNATURE.length;
        int chunkCount = 0;
        while (cursor < encoded.length) {
            if (cursor + 12L > encoded.length) {
                throw new PictureException(PictureException.Kind.DAMAGED, "PNG file is truncated mid-chunk");
            }
            if (++chunkCount > 4096) {
                throw new PictureException(PictureException.Kind.DAMAGED, "PNG contains too many chunks");
            }
            int length = readInt(encoded, cursor);
            if (length < 0 || cursor + 12L + length > encoded.length) {
                throw new PictureException(PictureException.Kind.DAMAGED, "PNG chunk length exceeds file bounds");
            }
            String type = ascii(encoded, cursor + 4, 4);
            if ("IDAT".equals(type)) {
                sawIdat = true;
            } else if ("IEND".equals(type)) {
                if (length != 0) {
                    throw new PictureException(PictureException.Kind.DAMAGED, "PNG IEND chunk must be empty");
                }
                verifyChunkCrc(encoded, cursor + 4, 0, "IEND");
                sawIend = true;
                break;
            }
            cursor += 12 + length;
        }
        if (!sawIdat) {
            throw new PictureException(PictureException.Kind.DAMAGED, "PNG contains no image data");
        }
        if (!sawIend) {
            throw new PictureException(PictureException.Kind.DAMAGED, "PNG file is truncated before IEND");
        }
        return new PngHeader(width, height, bitDepth, colorType, encoded.length);
    }

    /** Imports a PNG file from disk with full header-first hostile-input protection. */
    public static ImportPreview importPng(Path file, ImportOptions options) throws IOException {
        Objects.requireNonNull(options, "options");
        return importPng(readBoundedPng(file), options);
    }

    /** Imports an encoded PNG byte array into quantised Genesis frames and a palette. */
    public static ImportPreview importPng(byte[] encoded, ImportOptions options) throws IOException {
        Objects.requireNonNull(options, "options");
        inspectHeader(encoded);
        PixelImage image;
        try {
            image = PngCodec.decode(encoded);
        } catch (IOException | IllegalArgumentException badPng) {
            throw new PictureException(PictureException.Kind.DAMAGED, "PNG pixel decode failed: " + badPng.getMessage(), badPng);
        }
        return importImage(image, options);
    }

    /** Imports an already-decoded bounded {@link PixelImage} using the supplied options. */
    public static ImportPreview importImage(PixelImage image, ImportOptions options) throws IOException {
        Objects.requireNonNull(image, "image");
        Objects.requireNonNull(options, "options");
        int width = image.getWidth();
        int height = image.getHeight();
        if (width > MAX_SOURCE_DIMENSION || height > MAX_SOURCE_DIMENSION
                || (long) width * height > MAX_SOURCE_PIXELS) {
            throw new PictureException(PictureException.Kind.TOO_BIG, "Image exceeds maximum pixel dimensions");
        }

        boolean[] opaque = buildOpaqueMask(image, options.transparency());
        DetectedSheet sheet = sliceSheet(width, height, opaque, options.sheetMode(), options.scale());
        if (sheet.cells().size() > CreationDefinition.MAX_FRAMES) {
            throw new PictureException(PictureException.Kind.TOO_MANY_FRAMES,
                    "Detected " + sheet.cells().size() + " frames, which exceeds the maximum of "
                    + CreationDefinition.MAX_FRAMES + " frames per sprite. Set a larger cell size or split the sheet.");
        }

        int scale = options.scale();
        int downW = Math.max(1, (sheet.cellWidth() + scale - 1) / scale);
        int downH = Math.max(1, (sheet.cellHeight() + scale - 1) / scale);
        int frameW = roundUp8(downW);
        int frameH = roundUp8(downH);
        if (frameW > CreationDefinition.MAX_SIZE || frameH > CreationDefinition.MAX_SIZE) {
            throw new PictureException(PictureException.Kind.FRAME_TOO_LARGE,
                    "Frame size " + downW + "x" + downH + " (rounded to " + frameW + "x" + frameH
                    + ") exceeds the 128x128 sprite limit. Try 2x/3x/4x downscale or set a smaller sheet cell size.");
        }

        List<int[]> frameRgb = new ArrayList<>(sheet.cells().size());
        List<boolean[]> frameOpaque = new ArrayList<>(sheet.cells().size());
        Map<Integer, Integer> histogram = new TreeMap<>();

        for (CellRect cell : sheet.cells()) {
            int[] rgbOut = new int[frameW * frameH];
            boolean[] opaqueOut = new boolean[frameW * frameH];
            int cellDownW = Math.max(1, (cell.width() + scale - 1) / scale);
            int cellDownH = Math.max(1, (cell.height() + scale - 1) / scale);
            int offsetX = (frameW - cellDownW) / 2;
            int offsetY = sheet.cells().size() > 1 ? (frameH - cellDownH) : (frameH - cellDownH) / 2;
            for (int dy = 0; dy < cellDownH; dy++) {
                int sy = cell.y() + Math.min(cell.height() - 1, dy * scale + (scale - 1) / 2);
                for (int dx = 0; dx < cellDownW; dx++) {
                    int sx = cell.x() + Math.min(cell.width() - 1, dx * scale + (scale - 1) / 2);
                    int srcIndex = sy * width + sx;
                    if (!opaque[srcIndex]) {
                        continue;
                    }
                    int dstIndex = (offsetY + dy) * frameW + (offsetX + dx);
                    int rgb = image.pixels()[srcIndex] & 0x00FFFFFF;
                    opaqueOut[dstIndex] = true;
                    rgbOut[dstIndex] = rgb;
                    histogram.merge(rgb, 1, Integer::sum);
                }
            }
            frameRgb.add(rgbOut);
            frameOpaque.add(opaqueOut);
        }

        CreationPalette palette = options.existingPalette() != null
                ? options.existingPalette()
                : quantiseGenesisPalette(histogram, options.paletteName());

        boolean[] usedSlots = new boolean[CreationPalette.SIZE];
        List<CreationDefinition.Frame> frames = new ArrayList<>(frameRgb.size());
        Oklab[] paletteLab = paletteOklab(palette);
        for (int f = 0; f < frameRgb.size(); f++) {
            byte[] indexed = mapFrameToPalette(frameRgb.get(f), frameOpaque.get(f),
                    frameW, frameH, palette, paletteLab, options.orderedDither(), usedSlots);
            frames.add(new CreationDefinition.Frame(indexed));
        }

        int colorsUsed = 0;
        for (int i = 1; i < CreationPalette.SIZE; i++) {
            if (usedSlots[i]) {
                colorsUsed++;
            }
        }
        return new ImportPreview(frameW, frameH, sheet.cellWidth(), sheet.cellHeight(), scale,
                width, height, palette, frames, histogram.size(), colorsUsed);
    }

    /** Detects sprite cells separated by transparent gutters for preview or studio adjustment. */
    public static DetectedSheet detectSheet(PixelImage image, Transparency transparency, int scale) {
        Objects.requireNonNull(image, "image");
        Objects.requireNonNull(transparency, "transparency");
        boolean[] opaque = buildOpaqueMask(image, transparency);
        return sliceSheet(image.getWidth(), image.getHeight(), opaque, new SheetMode.AutoSheet(), scale);
    }

    /** Quantises a weighted RGB histogram to up to 15 Genesis 9-bit colours in Oklab space. */
    public static CreationPalette quantiseGenesisPalette(Map<Integer, Integer> rgbWeights, String paletteName) {
        Objects.requireNonNull(rgbWeights, "rgbWeights");
        String safeName = sanitisePaletteName(paletteName);
        int[] colors = new int[CreationPalette.SIZE];
        if (rgbWeights.isEmpty()) {
            return new CreationPalette(safeName, colors);
        }

        // Fast exact path: if the image already uses <= 15 distinct Genesis colours, keep every one.
        TreeMap<Integer, Long> genesisWeights = new TreeMap<>();
        for (Map.Entry<Integer, Integer> entry : rgbWeights.entrySet()) {
            if (entry.getValue() <= 0) continue;
            int word = CreationPalette.nearest(entry.getKey());
            genesisWeights.merge(word, entry.getValue().longValue(), Long::sum);
        }
        if (genesisWeights.size() <= CreationPalette.SIZE - 1) {
            List<Integer> exact = new ArrayList<>(genesisWeights.keySet());
            sortGenesisColors(exact);
            for (int i = 0; i < exact.size(); i++) {
                colors[i + 1] = exact.get(i);
            }
            return new CreationPalette(safeName, colors);
        }

        // Build deterministic sorted buckets in perceptual Oklab space.
        TreeMap<Integer, Long> sortedRgb = new TreeMap<>();
        for (Map.Entry<Integer, Integer> entry : rgbWeights.entrySet()) {
            if (entry.getValue() > 0) {
                sortedRgb.merge(entry.getKey() & 0x00FFFFFF, entry.getValue().longValue(), Long::sum);
            }
        }
        List<ColorBucket> buckets = new ArrayList<>(sortedRgb.size());
        for (Map.Entry<Integer, Long> entry : sortedRgb.entrySet()) {
            int rgb = entry.getKey();
            buckets.add(new ColorBucket(rgb, entry.getValue(), srgbToOklab(rgb)));
        }

        // Step 1: Deterministic Oklab median cut to initialize 15 well-spread clusters.
        int maxColors = CreationPalette.SIZE - 1;
        List<List<ColorBucket>> boxes = new ArrayList<>(maxColors);
        boxes.add(new ArrayList<>(buckets));
        while (boxes.size() < maxColors) {
            int splitIndex = -1;
            double bestScore = -1.0;
            for (int i = 0; i < boxes.size(); i++) {
                List<ColorBucket> box = boxes.get(i);
                if (box.size() < 2) continue;
                double score = weightedVariance(box);
                if (score > bestScore) {
                    bestScore = score;
                    splitIndex = i;
                }
            }
            if (splitIndex < 0 || bestScore <= 1e-12) {
                break;
            }
            List<ColorBucket> box = boxes.remove(splitIndex);
            int axis = widestAxis(box);
            box.sort(axisComparator(axis));
            long halfWeight = 0;
            for (ColorBucket b : box) halfWeight += b.weight;
            halfWeight /= 2;
            long running = 0;
            int splitAt = 1;
            for (int i = 0; i < box.size() - 1; i++) {
                running += box.get(i).weight;
                if (running >= halfWeight) {
                    splitAt = i + 1;
                    break;
                }
            }
            boxes.add(new ArrayList<>(box.subList(0, splitAt)));
            boxes.add(new ArrayList<>(box.subList(splitAt, box.size())));
        }

        int k = boxes.size();
        Oklab[] centroids = new Oklab[k];
        for (int i = 0; i < k; i++) {
            centroids[i] = weightedMean(boxes.get(i));
        }

        // Step 2: Deterministic Oklab k-means refinement.
        int[] assignments = new int[buckets.size()];
        Arrays.fill(assignments, -1);
        for (int iter = 0; iter < KMEANS_ITERATIONS; iter++) {
            boolean changed = false;
            double[] sumL = new double[k];
            double[] sumA = new double[k];
            double[] sumB = new double[k];
            long[] sumW = new long[k];
            for (int i = 0; i < buckets.size(); i++) {
                ColorBucket bucket = buckets.get(i);
                int nearest = 0;
                double bestDist = Double.POSITIVE_INFINITY;
                for (int c = 0; c < k; c++) {
                    double dist = bucket.lab.distSq(centroids[c]);
                    if (dist < bestDist) {
                        bestDist = dist;
                        nearest = c;
                    }
                }
                if (assignments[i] != nearest) {
                    assignments[i] = nearest;
                    changed = true;
                }
                sumL[nearest] += bucket.lab.l * bucket.weight;
                sumA[nearest] += bucket.lab.a * bucket.weight;
                sumB[nearest] += bucket.lab.b * bucket.weight;
                sumW[nearest] += bucket.weight;
            }
            for (int c = 0; c < k; c++) {
                if (sumW[c] > 0) {
                    centroids[c] = new Oklab(sumL[c] / sumW[c], sumA[c] / sumW[c], sumB[c] / sumW[c]);
                }
            }
            if (!changed) {
                break;
            }
        }

        // Step 3: Snap centroids to distinct 9-bit Genesis colours; fill any duplicate slots by max residual error.
        List<Integer> chosen = new ArrayList<>(maxColors);
        for (Oklab centroid : centroids) {
            int word = CreationPalette.nearest(oklabToSrgb(centroid));
            if (!chosen.contains(word)) {
                chosen.add(word);
            }
        }

        if (chosen.size() < maxColors) {
            List<GenesisCandidate> candidates = new ArrayList<>(genesisWeights.size());
            for (Map.Entry<Integer, Long> entry : genesisWeights.entrySet()) {
                int word = entry.getKey();
                candidates.add(new GenesisCandidate(word, entry.getValue(), srgbToOklab(CreationPalette.rgb(word))));
            }
            while (chosen.size() < maxColors && chosen.size() < candidates.size()) {
                int bestWord = -1;
                double bestErr = -1.0;
                Oklab[] chosenLab = new Oklab[chosen.size()];
                for (int i = 0; i < chosen.size(); i++) {
                    chosenLab[i] = srgbToOklab(CreationPalette.rgb(chosen.get(i)));
                }
                for (GenesisCandidate cand : candidates) {
                    if (chosen.contains(cand.word)) continue;
                    double minDist = Double.POSITIVE_INFINITY;
                    for (Oklab existing : chosenLab) {
                        double d = cand.lab.distSq(existing);
                        if (d < minDist) minDist = d;
                    }
                    double weightedErr = minDist * cand.weight;
                    if (weightedErr > bestErr) {
                        bestErr = weightedErr;
                        bestWord = cand.word;
                    }
                }
                if (bestWord < 0) break;
                chosen.add(bestWord);
            }
        }

        sortGenesisColors(chosen);
        for (int i = 0; i < chosen.size(); i++) {
            colors[i + 1] = chosen.get(i);
        }
        return new CreationPalette(safeName, colors);
    }

    /** Renders one indexed frame to an ARGB {@link PixelImage} using the given palette. */
    public static PixelImage renderFrame(CreationDefinition.Frame frame, int width, int height,
                                         CreationPalette palette) {
        Objects.requireNonNull(frame, "frame");
        Objects.requireNonNull(palette, "palette");
        if (frame.length() != width * height) {
            throw new IllegalArgumentException("Frame pixel count does not match " + width + "x" + height);
        }
        int[] argb = new int[width * height];
        for (int i = 0; i < argb.length; i++) {
            int index = frame.pixel(i);
            argb[i] = index == 0 ? 0 : (0xFF000000 | CreationPalette.rgb(palette.color(index)));
        }
        return new PixelImage(width, height, argb);
    }

    private static void requireDrawing(CreationDefinition.Frame frame) {
        if (frame.reference() != null) throw new IllegalArgumentException("Share game poses as sprites, not images");
    }

    /** Encodes a single sprite frame as a PNG byte array. */
    public static byte[] encodeFramePng(CreationDefinition.Frame frame, int width, int height,
                                        CreationPalette palette) {
        requireDrawing(frame);
        return PngCodec.encode(renderFrame(frame, width, height, palette));
    }

    /** Writes a single sprite frame PNG atomically (temp file then move). */
    public static void exportFramePng(Path output, CreationDefinition.Frame frame, int width, int height,
                                      CreationPalette palette) throws IOException {
        writeAtomic(output, encodeFramePng(frame, width, height, palette));
    }

    /** Encodes a list of frames as a horizontal or grid sprite sheet PNG with optional transparent padding. */
    public static byte[] encodeSheetPng(List<CreationDefinition.Frame> frames, int frameWidth, int frameHeight,
                                        CreationPalette palette, int columns, int padding) {
        Objects.requireNonNull(frames, "frames");
        frames.forEach(SpritePictures::requireDrawing);
        Objects.requireNonNull(palette, "palette");
        if (frames.isEmpty()) {
            throw new IllegalArgumentException("At least one frame is required to export a sheet");
        }
        if (padding < 0 || padding > 64) {
            throw new IllegalArgumentException("Sheet padding must be in 0..64");
        }
        int cols = columns <= 0 ? frames.size() : Math.min(columns, frames.size());
        int rows = (frames.size() + cols - 1) / cols;
        int sheetW = cols * frameWidth + Math.max(0, cols - 1) * padding;
        int sheetH = rows * frameHeight + Math.max(0, rows - 1) * padding;
        int[] argb = new int[sheetW * sheetH];
        for (int index = 0; index < frames.size(); index++) {
            CreationDefinition.Frame frame = frames.get(index);
            if (frame.length() != frameWidth * frameHeight) {
                throw new IllegalArgumentException("Every frame must match " + frameWidth + "x" + frameHeight);
            }
            int col = index % cols;
            int row = index / cols;
            int baseX = col * (frameWidth + padding);
            int baseY = row * (frameHeight + padding);
            for (int y = 0; y < frameHeight; y++) {
                for (int x = 0; x < frameWidth; x++) {
                    int colorIdx = frame.pixel(y * frameWidth + x);
                    if (colorIdx != 0) {
                        argb[(baseY + y) * sheetW + (baseX + x)] =
                                0xFF000000 | CreationPalette.rgb(palette.color(colorIdx));
                    }
                }
            }
        }
        return PngCodec.encode(new PixelImage(sheetW, sheetH, argb));
    }

    /** Writes a sprite sheet PNG atomically. */
    public static void exportSheetPng(Path output, List<CreationDefinition.Frame> frames, int frameWidth,
                                      int frameHeight, CreationPalette palette, int columns, int padding)
            throws IOException {
        writeAtomic(output, encodeSheetPng(frames, frameWidth, frameHeight, palette, columns, padding));
    }

    /**
     * Encodes an animated preview as a spec-compliant indexed APNG (no external dependencies).
     * Frame durations map directly to Genesis 60 Hz ticks ({@code duration / 60} seconds).
     */
    public static byte[] encodeAnimatedPng(List<CreationDefinition.Frame> frames, int width, int height,
                                           CreationPalette palette, List<CreationDefinition.Step> steps,
                                           boolean loop) {
        Objects.requireNonNull(frames, "frames");
        frames.forEach(SpritePictures::requireDrawing);
        Objects.requireNonNull(palette, "palette");
        Objects.requireNonNull(steps, "steps");
        if (frames.isEmpty() || steps.isEmpty()) {
            throw new IllegalArgumentException("Animated preview requires at least one frame and step");
        }
        for (CreationDefinition.Frame frame : frames) {
            if (frame.length() != width * height) {
                throw new IllegalArgumentException("Every frame must match " + width + "x" + height);
            }
        }
        for (CreationDefinition.Step step : steps) {
            if (step.frame() >= frames.size()) {
                throw new IllegalArgumentException("Animation step references missing frame " + step.frame());
            }
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(PNG_SIGNATURE, 0, PNG_SIGNATURE.length);

        // IHDR: 8-bit indexed (colorType = 3)
        ByteBuffer ihdr = ByteBuffer.allocate(13);
        ihdr.putInt(width).putInt(height).put((byte) 8).put((byte) 3)
                .put((byte) 0).put((byte) 0).put((byte) 0);
        writeChunk(out, "IHDR", ihdr.array());

        // PLTE: 16 entries * 3 bytes
        byte[] plte = new byte[CreationPalette.SIZE * 3];
        for (int i = 0; i < CreationPalette.SIZE; i++) {
            int rgb = i == 0 ? 0 : CreationPalette.rgb(palette.color(i));
            plte[i * 3] = (byte) ((rgb >> 16) & 0xFF);
            plte[i * 3 + 1] = (byte) ((rgb >> 8) & 0xFF);
            plte[i * 3 + 2] = (byte) (rgb & 0xFF);
        }
        writeChunk(out, "PLTE", plte);

        // tRNS: palette index 0 is transparent, 1..15 default to 255
        writeChunk(out, "tRNS", new byte[]{0});

        // acTL: num_frames, num_plays (0 = infinite loop, 1 = once)
        ByteBuffer actl = ByteBuffer.allocate(8);
        actl.putInt(steps.size()).putInt(loop ? 0 : 1);
        writeChunk(out, "acTL", actl.array());

        int sequence = 0;
        for (int i = 0; i < steps.size(); i++) {
            CreationDefinition.Step step = steps.get(i);
            CreationDefinition.Frame frame = frames.get(step.frame());
            // fcTL: seq, w, h, x, y, delay_num, delay_den (60 Hz), dispose=BACKGROUND(1), blend=SOURCE(0)
            ByteBuffer fctl = ByteBuffer.allocate(26);
            fctl.putInt(sequence++)
                    .putInt(width).putInt(height)
                    .putInt(0).putInt(0)
                    .putShort((short) Math.clamp(step.duration(), 1, 65535))
                    .putShort((short) 60)
                    .put((byte) 1)
                    .put((byte) 0);
            writeChunk(out, "fcTL", fctl.array());

            byte[] compressed = deflateIndexedFrame(frame, width, height);
            if (i == 0) {
                writeChunk(out, "IDAT", compressed);
            } else {
                ByteBuffer fdat = ByteBuffer.allocate(4 + compressed.length);
                fdat.putInt(sequence++).put(compressed);
                writeChunk(out, "fdAT", fdat.array());
            }
        }
        writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    /** Convenience overload encoding a creation's animation (including PING_PONG expansion). */
    public static byte[] encodeAnimatedPng(CreationDefinition creation, CreationPalette palette,
                                           CreationDefinition.Role role) {
        Objects.requireNonNull(creation, "creation");
        Objects.requireNonNull(palette, "palette");
        CreationDefinition.Animation animation = creation.animation(role == null ? CreationDefinition.Role.IDLE : role);
        List<CreationDefinition.Step> steps = new ArrayList<>(animation.steps());
        if (animation.loop() == CreationDefinition.Loop.PING_PONG && steps.size() > 2) {
            for (int i = steps.size() - 2; i >= 1; i--) {
                steps.add(steps.get(i));
            }
        }
        return encodeAnimatedPng(creation.frames(), creation.width(), creation.height(), palette,
                steps, animation.loop() != CreationDefinition.Loop.ONCE);
    }

    /** Writes an animated APNG preview atomically. */
    public static void exportAnimatedPng(Path output, CreationDefinition creation, CreationPalette palette,
                                         CreationDefinition.Role role) throws IOException {
        writeAtomic(output, encodeAnimatedPng(creation, palette, role));
    }

    private static boolean[] buildOpaqueMask(PixelImage image, Transparency transparency) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.pixels();
        boolean[] opaque = new boolean[pixels.length];

        int keyRgb = -1;
        if (transparency instanceof Transparency.Corner corner) {
            int cx = switch (corner.position()) {
                case TOP_LEFT, BOTTOM_LEFT -> 0;
                case TOP_RIGHT, BOTTOM_RIGHT -> width - 1;
            };
            int cy = switch (corner.position()) {
                case TOP_LEFT, TOP_RIGHT -> 0;
                case BOTTOM_LEFT, BOTTOM_RIGHT -> height - 1;
            };
            int cornerPixel = pixels[cy * width + cx];
            if ((cornerPixel >>> 24) >= 128) {
                keyRgb = cornerPixel & 0x00FFFFFF;
            }
        } else if (transparency instanceof Transparency.ColorKey colorKey) {
            keyRgb = colorKey.rgb();
        }

        for (int i = 0; i < pixels.length; i++) {
            int argb = pixels[i];
            boolean alphaVisible = (argb >>> 24) >= 128;
            if (!alphaVisible) {
                opaque[i] = false;
            } else if (keyRgb >= 0 && (argb & 0x00FFFFFF) == keyRgb) {
                opaque[i] = false;
            } else {
                opaque[i] = true;
            }
        }
        return opaque;
    }

    private static DetectedSheet sliceSheet(int width, int height, boolean[] opaque,
                                            SheetMode mode, int scale) {
        if (mode instanceof SheetMode.Single) {
            return new DetectedSheet(width, height, List.of(new CellRect(0, 0, width, height)));
        }
        if (mode instanceof SheetMode.Grid grid) {
            int cols = Math.max(1, width / grid.cellWidth());
            int rows = Math.max(1, height / grid.cellHeight());
            List<CellRect> cells = new ArrayList<>();
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int x = c * grid.cellWidth();
                    int y = r * grid.cellHeight();
                    int w = Math.min(grid.cellWidth(), width - x);
                    int h = Math.min(grid.cellHeight(), height - y);
                    if (hasOpaque(opaque, width, x, y, w, h)) {
                        cells.add(new CellRect(x, y, w, h));
                    }
                }
            }
            if (cells.isEmpty()) {
                cells.add(new CellRect(0, 0, Math.min(grid.cellWidth(), width), Math.min(grid.cellHeight(), height)));
            }
            return new DetectedSheet(grid.cellWidth(), grid.cellHeight(), cells);
        }

        // AutoSheet: detect contiguous opaque row bands and column spans separated by transparent gaps.
        List<int[]> rowBands = findOpaqueRowSpans(opaque, width, height, 0, width);
        if (rowBands.isEmpty()) {
            return new DetectedSheet(width, height, List.of(new CellRect(0, 0, width, height)));
        }
        List<CellRect> detected = new ArrayList<>();
        int maxW = 0;
        int maxH = 0;
        for (int[] band : rowBands) {
            List<int[]> colSpans = findOpaqueColSpans(opaque, width, band[0], band[1]);
            for (int[] span : colSpans) {
                int[] tightRows = tightRowBounds(opaque, width, span[0], span[1], band[0], band[1]);
                int cw = span[1] - span[0];
                int ch = tightRows[1] - tightRows[0];
                detected.add(new CellRect(span[0], tightRows[0], cw, ch));
                if (cw > maxW) maxW = cw;
                if (ch > maxH) maxH = ch;
            }
        }

        if (detected.size() <= 1) {
            // Single sprite inside a canvas: preserve canvas if it already fits Genesis limits.
            int maxCanvas = CreationDefinition.MAX_SIZE * scale;
            if (width <= maxCanvas && height <= maxCanvas) {
                return new DetectedSheet(width, height, List.of(new CellRect(0, 0, width, height)));
            }
            CellRect only = detected.getFirst();
            return new DetectedSheet(only.width(), only.height(), detected);
        }

        // Check whether the sheet aligns to an exact uniform grid (common for padded sprite sheets).
        DetectedSheet regularGrid = tryRegularGrid(width, height, opaque, detected, rowBands);
        if (regularGrid != null) {
            return regularGrid;
        }
        return new DetectedSheet(maxW, maxH, detected);
    }

    private static DetectedSheet tryRegularGrid(int width, int height, boolean[] opaque,
                                                List<CellRect> detected, List<int[]> rowBands) {
        int rows = rowBands.size();
        if (rows < 1 || height % rows != 0) {
            return null;
        }
        int cellH = height / rows;
        int maxColsInRow = 0;
        Map<Integer, Integer> countsPerRow = new HashMap<>();
        for (CellRect rect : detected) {
            int rowIndex = rect.y() / cellH;
            if ((rect.y() + rect.height() - 1) / cellH != rowIndex) {
                return null;
            }
            int next = countsPerRow.merge(rowIndex, 1, Integer::sum);
            if (next > maxColsInRow) maxColsInRow = next;
        }
        if (maxColsInRow < 1 || width % maxColsInRow != 0) {
            return null;
        }
        int cellW = width / maxColsInRow;
        if (cellW < 8 || cellH < 8) {
            return null;
        }
        // Verify every detected sprite sits strictly inside one grid cell without crossing boundaries.
        boolean[][] occupied = new boolean[rows][maxColsInRow];
        for (CellRect rect : detected) {
            int colIndex = rect.x() / cellW;
            if ((rect.x() + rect.width() - 1) / cellW != colIndex) {
                return null;
            }
            int rowIndex = rect.y() / cellH;
            if (occupied[rowIndex][colIndex]) {
                return null;
            }
            occupied[rowIndex][colIndex] = true;
        }
        List<CellRect> gridCells = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < maxColsInRow; c++) {
                int x = c * cellW;
                int y = r * cellH;
                if (hasOpaque(opaque, width, x, y, cellW, cellH)) {
                    gridCells.add(new CellRect(x, y, cellW, cellH));
                }
            }
        }
        return new DetectedSheet(cellW, cellH, gridCells);
    }

    private static List<int[]> findOpaqueRowSpans(boolean[] opaque, int width, int height, int x0, int x1) {
        List<int[]> spans = new ArrayList<>();
        int start = -1;
        for (int y = 0; y < height; y++) {
            boolean rowHasInk = false;
            int rowBase = y * width;
            for (int x = x0; x < x1; x++) {
                if (opaque[rowBase + x]) {
                    rowHasInk = true;
                    break;
                }
            }
            if (rowHasInk && start < 0) {
                start = y;
            } else if (!rowHasInk && start >= 0) {
                spans.add(new int[]{start, y});
                start = -1;
            }
        }
        if (start >= 0) {
            spans.add(new int[]{start, height});
        }
        return spans;
    }

    private static List<int[]> findOpaqueColSpans(boolean[] opaque, int width, int y0, int y1) {
        List<int[]> spans = new ArrayList<>();
        int start = -1;
        for (int x = 0; x < width; x++) {
            boolean colHasInk = false;
            for (int y = y0; y < y1; y++) {
                if (opaque[y * width + x]) {
                    colHasInk = true;
                    break;
                }
            }
            if (colHasInk && start < 0) {
                start = x;
            } else if (!colHasInk && start >= 0) {
                spans.add(new int[]{start, x});
                start = -1;
            }
        }
        if (start >= 0) {
            spans.add(new int[]{start, width});
        }
        return spans;
    }

    private static int[] tightRowBounds(boolean[] opaque, int width, int x0, int x1, int y0, int y1) {
        int top = y1;
        int bottom = y0;
        for (int y = y0; y < y1; y++) {
            int base = y * width;
            for (int x = x0; x < x1; x++) {
                if (opaque[base + x]) {
                    if (y < top) top = y;
                    if (y + 1 > bottom) bottom = y + 1;
                    break;
                }
            }
        }
        return top < bottom ? new int[]{top, bottom} : new int[]{y0, y1};
    }

    private static boolean hasOpaque(boolean[] opaque, int stride, int x, int y, int w, int h) {
        for (int dy = 0; dy < h; dy++) {
            int base = (y + dy) * stride + x;
            for (int dx = 0; dx < w; dx++) {
                if (opaque[base + dx]) return true;
            }
        }
        return false;
    }

    private static byte[] mapFrameToPalette(int[] rgb, boolean[] opaque, int width, int height,
                                            CreationPalette palette, Oklab[] paletteLab,
                                            boolean orderedDither, boolean[] usedSlots) {
        byte[] result = new byte[width * height];
        // Determine active palette slots (prefer non-black entries if a partial palette was supplied,
        // while keeping slot 1..15 usable if the palette explicitly contains black in an active slot).
        int maxSlot = CreationPalette.SIZE - 1;
        Map<Integer, Integer> exactCache = new HashMap<>();
        for (int y = 0; y < height; y++) {
            int rowBase = y * width;
            for (int x = 0; x < width; x++) {
                int idx = rowBase + x;
                if (!opaque[idx]) {
                    result[idx] = 0;
                    continue;
                }
                int pixelRgb = rgb[idx];
                if (orderedDither) {
                    double bias = ((BAYER_4X4[y & 3][x & 3] + 0.5) / 16.0 - 0.5) * DITHER_SPREAD_SRGB;
                    int r = Math.clamp(Math.round(((pixelRgb >> 16) & 0xFF) + bias), 0, 255);
                    int g = Math.clamp(Math.round(((pixelRgb >> 8) & 0xFF) + bias), 0, 255);
                    int b = Math.clamp(Math.round((pixelRgb & 0xFF) + bias), 0, 255);
                    pixelRgb = (r << 16) | (g << 8) | b;
                }
                int slot = exactCache.computeIfAbsent(pixelRgb, c -> nearestPaletteSlot(c, palette, paletteLab, maxSlot));
                result[idx] = (byte) slot;
                usedSlots[slot] = true;
            }
        }
        return result;
    }

    private static int nearestPaletteSlot(int rgb, CreationPalette palette, Oklab[] paletteLab, int maxSlot) {
        Oklab target = srgbToOklab(rgb);
        int bestSlot = 1;
        double bestDist = Double.POSITIVE_INFINITY;
        for (int slot = 1; slot <= maxSlot; slot++) {
            double dist = target.distSq(paletteLab[slot]);
            if (dist < bestDist) {
                bestDist = dist;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    private static Oklab[] paletteOklab(CreationPalette palette) {
        Oklab[] labs = new Oklab[CreationPalette.SIZE];
        for (int i = 1; i < CreationPalette.SIZE; i++) {
            labs[i] = srgbToOklab(CreationPalette.rgb(palette.color(i)));
        }
        return labs;
    }

    private static CreationDefinition.Hitbox tightHitbox(List<CreationDefinition.Frame> frames, int width, int height) {
        int minX = width, minY = height, maxX = -1, maxY = -1;
        for (CreationDefinition.Frame frame : frames) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (frame.pixel(y * width + x) != 0) {
                        if (x < minX) minX = x;
                        if (y < minY) minY = y;
                        if (x > maxX) maxX = x;
                        if (y > maxY) maxY = y;
                    }
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return new CreationDefinition.Hitbox(0, 0, width, height);
        }
        return new CreationDefinition.Hitbox(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    private static void sortGenesisColors(List<Integer> colors) {
        colors.sort(Comparator.comparingDouble((Integer word) -> srgbToOklab(CreationPalette.rgb(word)).l)
                .thenComparingInt(Integer::intValue));
    }

    private static String sanitisePaletteName(String raw) {
        if (raw == null) return "Imported";
        StringBuilder cleaned = new StringBuilder();
        raw.codePoints()
                .filter(cp -> !Character.isISOControl(cp))
                .limit(CreationDefinition.MAX_NAME)
                .forEach(cleaned::appendCodePoint);
        String result = cleaned.toString().strip();
        return result.isEmpty() ? "Imported" : result;
    }

    private static int roundUp8(int value) {
        int rounded = ((value + 7) / 8) * 8;
        return Math.max(CreationDefinition.MIN_SIZE, rounded);
    }

    public static byte[] readBoundedPng(Path file) throws IOException {
        Path normalized = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        if (Files.notExists(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new java.nio.file.NoSuchFileException(normalized.toString());
        }
        if (Files.isSymbolicLink(normalized) || !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new PictureException(PictureException.Kind.WRONG_FILE,
                    "Picture must be a regular PNG file: " + normalized.getFileName());
        }
        long size = Files.size(normalized);
        if (size > MAX_PNG_BYTES) {
            throw new PictureException(PictureException.Kind.TOO_BIG,
                    "PNG file " + normalized.getFileName() + " is " + formatMiB(size)
                    + ", which is " + formatMiB(size - MAX_PNG_BYTES) + " over the "
                    + (MAX_PNG_BYTES / (1024 * 1024)) + " MiB limit");
        }
        try (InputStream input = Files.newInputStream(normalized, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_PNG_BYTES + 1);
            if (bytes.length > MAX_PNG_BYTES) {
                throw new PictureException(PictureException.Kind.TOO_BIG,
                        "PNG file exceeds the " + (MAX_PNG_BYTES / (1024 * 1024)) + " MiB limit");
            }
            return bytes;
        }
    }

    private static void writeAtomic(Path output, byte[] bytes) throws IOException {
        Path target = Objects.requireNonNull(output, "output").toAbsolutePath().normalize();
        Path parent = Objects.requireNonNull(target.getParent(), "output parent");
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, ".sprite-export-", ".tmp");
        boolean published = false;
        try {
            Files.write(temp, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            published = true;
        } finally {
            if (!published) {
                Files.deleteIfExists(temp);
            }
        }
    }

    private static byte[] deflateIndexedFrame(CreationDefinition.Frame frame, int width, int height) {
        byte[] raw = new byte[height * (1 + width)];
        int at = 0;
        for (int y = 0; y < height; y++) {
            raw[at++] = 0;
            for (int x = 0; x < width; x++) {
                raw[at++] = (byte) frame.pixel(y * width + x);
            }
        }
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream compressed = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) {
                compressed.write(buffer, 0, deflater.deflate(buffer));
            }
            return compressed.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] body) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.write(ByteBuffer.allocate(4).putInt(body.length).array(), 0, 4);
        out.write(typeBytes, 0, 4);
        out.write(body, 0, body.length);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(body);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array(), 0, 4);
    }

    private static void verifyChunkCrc(byte[] data, int typeOffset, int bodyLength, String name) throws IOException {
        CRC32 crc = new CRC32();
        crc.update(data, typeOffset, 4 + bodyLength);
        int expected = readInt(data, typeOffset + 4 + bodyLength);
        if ((int) crc.getValue() != expected) {
            throw new PictureException(PictureException.Kind.DAMAGED, "PNG " + name + " checksum is invalid");
        }
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
                | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }

    private static String ascii(byte[] data, int offset, int length) {
        return new String(data, offset, length, StandardCharsets.US_ASCII);
    }

    private static String formatMiB(long bytes) {
        return String.format(java.util.Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024.0));
    }

    // --- Perceptual Oklab colour math ---

    record Oklab(double l, double a, double b) {
        double distSq(Oklab other) {
            double dl = l - other.l;
            double da = a - other.a;
            double db = b - other.b;
            return dl * dl + da * da + db * db;
        }
    }

    private record ColorBucket(int rgb, long weight, Oklab lab) { }

    private record GenesisCandidate(int word, long weight, Oklab lab) { }

    static Oklab srgbToOklab(int rgb) {
        double r = srgbToLinear(((rgb >> 16) & 0xFF) / 255.0);
        double g = srgbToLinear(((rgb >> 8) & 0xFF) / 255.0);
        double b = srgbToLinear((rgb & 0xFF) / 255.0);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new Oklab(
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s);
    }

    static int oklabToSrgb(Oklab lab) {
        double l_ = lab.l + 0.3963377774 * lab.a + 0.2158037573 * lab.b;
        double m_ = lab.l - 0.1055613458 * lab.a - 0.0638541728 * lab.b;
        double s_ = lab.l - 0.0894841775 * lab.a - 1.2914855480 * lab.b;
        double l = l_ * l_ * l_;
        double m = m_ * m_ * m_;
        double s = s_ * s_ * s_;
        double r = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
        double g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
        double b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
        return (linearToSrgb8(r) << 16) | (linearToSrgb8(g) << 8) | linearToSrgb8(b);
    }

    private static double srgbToLinear(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int linearToSrgb8(double c) {
        double clamped = Math.clamp(c, 0.0, 1.0);
        double encoded = clamped <= 0.0031308 ? 12.92 * clamped : 1.055 * Math.pow(clamped, 1.0 / 2.4) - 0.055;
        return (int) Math.clamp(Math.round(encoded * 255.0), 0, 255);
    }

    private static Oklab weightedMean(List<ColorBucket> box) {
        double sumL = 0, sumA = 0, sumB = 0;
        long total = 0;
        for (ColorBucket b : box) {
            sumL += b.lab.l * b.weight;
            sumA += b.lab.a * b.weight;
            sumB += b.lab.b * b.weight;
            total += b.weight;
        }
        return total == 0 ? new Oklab(0, 0, 0) : new Oklab(sumL / total, sumA / total, sumB / total);
    }

    private static double weightedVariance(List<ColorBucket> box) {
        Oklab mean = weightedMean(box);
        double sum = 0;
        for (ColorBucket b : box) {
            sum += b.weight * b.lab.distSq(mean);
        }
        return sum;
    }

    private static int widestAxis(List<ColorBucket> box) {
        double minL = Double.POSITIVE_INFINITY, maxL = Double.NEGATIVE_INFINITY;
        double minA = Double.POSITIVE_INFINITY, maxA = Double.NEGATIVE_INFINITY;
        double minB = Double.POSITIVE_INFINITY, maxB = Double.NEGATIVE_INFINITY;
        for (ColorBucket b : box) {
            if (b.lab.l < minL) minL = b.lab.l;
            if (b.lab.l > maxL) maxL = b.lab.l;
            if (b.lab.a < minA) minA = b.lab.a;
            if (b.lab.a > maxA) maxA = b.lab.a;
            if (b.lab.b < minB) minB = b.lab.b;
            if (b.lab.b > maxB) maxB = b.lab.b;
        }
        double rangeL = maxL - minL;
        double rangeA = maxA - minA;
        double rangeB = maxB - minB;
        if (rangeL >= rangeA && rangeL >= rangeB) return 0;
        return rangeA >= rangeB ? 1 : 2;
    }

    private static Comparator<ColorBucket> axisComparator(int axis) {
        return switch (axis) {
            case 0 -> Comparator.comparingDouble((ColorBucket b) -> b.lab.l).thenComparingInt(b -> b.rgb);
            case 1 -> Comparator.comparingDouble((ColorBucket b) -> b.lab.a).thenComparingInt(b -> b.rgb);
            default -> Comparator.comparingDouble((ColorBucket b) -> b.lab.b).thenComparingInt(b -> b.rgb);
        };
    }
}
