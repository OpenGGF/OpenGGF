package com.openggf.tools.modsdk;

import com.fasterxml.jackson.databind.JsonNode;
import com.openggf.io.ModInputLimits;
import com.openggf.platform.HexBytes;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The pictures in an A.I.R. mod's {@code sprites} folder. Each JSON entry cuts a rectangle out of a sheet and
 * marks the point the game draws it at. A BMP sheet holds palette indices, and a PNG sheet holds colours that
 * A.I.R. draws outside its palettes.
 */
final class AirSprites {
    /** Set on pixels that carry their own 0xRRGGBB colour instead of a palette index. */
    static final int COLOUR = 1 << 24;

    /**
     * A sprite cropped to its visible pixels. Pixel {@code (i, j)} sits at {@code (x + i, y + j)} from the
     * point the game draws at. Zero is clear.
     */
    record Picture(int x, int y, int width, int height, int[] pixels) {
        static final Picture BLANK = new Picture(0, 0, 0, 0, new int[0]);

        /** Crops {@code source}, whose pixel (0, 0) sits at {@code (left, top)}. */
        static Picture crop(int[] source, int width, int height, int left, int top) {
            int x0 = width, y0 = height, x1 = 0, y1 = 0;
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) if (source[y * width + x] != 0) {
                x0 = Math.min(x0, x); x1 = Math.max(x1, x + 1);
                y0 = Math.min(y0, y); y1 = Math.max(y1, y + 1);
            }
            if (x1 == 0) return BLANK;
            int[] pixels = new int[(x1 - x0) * (y1 - y0)];
            for (int y = y0; y < y1; y++) System.arraycopy(source, y * width + x0, pixels, (y - y0) * (x1 - x0), x1 - x0);
            return new Picture(left + x0, top + y0, x1 - x0, y1 - y0, pixels);
        }

        int at(int px, int py) {
            int i = px - x, j = py - y;
            return i < 0 || j < 0 || i >= width || j >= height ? 0 : pixels[j * width + i];
        }

        boolean blank() { return width == 0; }

        boolean coloured() { return Arrays.stream(pixels).anyMatch(value -> value >= COLOUR); }

        boolean same(Picture other) {
            return x == other.x && y == other.y && width == other.width && Arrays.equals(pixels, other.pixels);
        }

        /**
         * Identifies the pixels and their position without keeping the picture. Colours count as the Mega
         * Drive's eight levels a channel, because tools scale those differently.
         */
        String fingerprint() {
            var bytes = ByteBuffer.allocate(16 + pixels.length * 4).putInt(x).putInt(y).putInt(width).putInt(height);
            for (int pixel : pixels) bytes.putInt(pixel < COLOUR ? pixel : COLOUR | level(pixel, 16) << 6 | level(pixel, 8) << 3 | level(pixel, 0));
            try {
                return HexBytes.format(MessageDigest.getInstance("SHA-256").digest(bytes.array()), 0, 8);
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
    }

    private static int level(int colour, int shift) { return Math.round((colour >> shift & 255) * 7 / 255f); }

    private static final String TOO_MUCH = "the mod's sprites need too much memory";

    private record Sheet(int width, int height, int[] pixels) { }

    private final AirMod mod;
    private final ModInputLimits limits;
    private final Map<String, Object> sheets = new HashMap<>();
    /** Sprite key to its picture. */
    final Map<String, Picture> pictures = new TreeMap<>();
    /** Sprite key, or a JSON path, to the reason it can't be read. */
    final Map<String, String> broken = new TreeMap<>();
    /** Sprite keys whose sheet is not in the mod. A.I.R. skips these. */
    final Set<String> absent = new TreeSet<>();

    private final boolean inColour;
    /** Pixels the sheets and sprites may still hold. A small PNG or a few lines of JSON can ask for gigabytes. */
    private long pixelsLeft;

    private AirSprites(AirMod mod, boolean inColour, ModInputLimits limits) {
        this.mod = mod;
        this.inColour = inColour;
        this.limits = limits;
        pixelsLeft = limits.maxModValidationBytes() / Integer.BYTES;
    }

    static AirSprites read(AirMod mod) { return read(mod, false); }

    /** {@code inColour} reads BMP sheets as the colours in their own palettes, as if they were PNGs. */
    static AirSprites read(AirMod mod, boolean inColour) { return read(mod, inColour, ModInputLimits.production()); }

    static AirSprites read(AirMod mod, boolean inColour, ModInputLimits limits) {
        var sprites = new AirSprites(mod, inColour, limits);
        for (String path : mod.list("sprites", ".json")) {
            try {
                String directory = path.substring(0, path.lastIndexOf('/'));
                mod.json(path).properties().forEach(entry -> sprites.add(directory, entry.getKey(), entry.getValue()));
            } catch (IOException unreadable) {
                sprites.broken.put(path, unreadable.getMessage());
            }
        }
        return sprites;
    }

    /** A later file replaces a sprite that an earlier one supplied, as in A.I.R. */
    private void add(String directory, String key, JsonNode value) {
        String file = value.path("File").asText("");
        if (file.isEmpty()) return;
        pictures.remove(key);
        broken.remove(key);
        absent.remove(key);
        String path = mod.resolve(directory, file);
        if (path == null) {
            absent.add(key);
            return;
        }
        // Many sprites share a sheet, so a bad one is remembered as its error message.
        Object sheet = sheets.computeIfAbsent(path, this::open);
        if (!(sheet instanceof Sheet image)) {
            broken.put(key, "`" + file + "`: " + sheet);
            return;
        }
        int[] box = numbers(value.path("Rect"), 4), centre = numbers(value.path("Center"), 2);
        if (box == null || box[2] <= 0) box = new int[] {0, 0, image.width, image.height};
        if (centre == null) centre = new int[2];
        if (box[3] <= 0 || box[2] > limits.maxImageWidth() || box[3] > limits.maxImageHeight()) {
            broken.put(key, "its rectangle is not valid");
            return;
        }
        if (!reserve(box[2], box[3])) {
            broken.put(key, TOO_MUCH);
            return;
        }
        int[] pixels = new int[box[2] * box[3]];
        for (int y = 0; y < box[3]; y++) for (int x = 0; x < box[2]; x++) {
            int sx = box[0] + x, sy = box[1] + y;
            if (sx >= 0 && sy >= 0 && sx < image.width && sy < image.height)
                pixels[y * box[2] + x] = image.pixels[sy * image.width + sx];
        }
        pictures.put(key, Picture.crop(pixels, box[2], box[3], -centre[0], -centre[1]));
    }

    /** Rectangles are written as {@code "0,0,32,32"}. */
    private static int[] numbers(JsonNode node, int count) {
        String[] parts = node.asText("").split(",");
        if (parts.length != count) return null;
        try { return Arrays.stream(parts).mapToInt(part -> Integer.parseInt(part.strip())).toArray(); }
        catch (NumberFormatException malformed) { return null; }
    }

    private Object open(String path) {
        try {
            byte[] bytes = mod.read(path);
            return path.endsWith(".png") ? png(bytes) : bmp(bytes);
        } catch (IOException | ArithmeticException unreadable) {
            return String.valueOf(unreadable.getMessage());
        }
    }

    /** Decodes a PNG after checking the size in its header. */
    static PixelImage decodePng(byte[] bytes, ModInputLimits limits) throws IOException {
        PngCodec.Info size = PngCodec.info(bytes);
        requireSize(size.width(), size.height(), limits);
        return PngCodec.decode(bytes);
    }

    private boolean reserve(int width, int height) {
        long pixels = (long) width * height;
        if (pixels > pixelsLeft) return false;
        pixelsLeft -= pixels;
        return true;
    }

    private void reserveSheet(int width, int height) throws IOException {
        requireSize(width, height, limits);
        if (!reserve(width, height)) throw new IOException(TOO_MUCH);
    }

    private Sheet png(byte[] bytes) throws IOException {
        PngCodec.Info size = PngCodec.info(bytes);
        reserveSheet(size.width(), size.height());
        PixelImage image = PngCodec.decode(bytes);
        int[] pixels = image.pixels().clone();
        for (int i = 0; i < pixels.length; i++) pixels[i] = pixels[i] >>> 24 < 128 ? 0 : COLOUR | pixels[i] & 0xFFFFFF;
        return new Sheet(image.getWidth(), image.getHeight(), pixels);
    }

    private Sheet bmp(byte[] bytes) throws IOException {
        if (bytes.length < 54 || bytes[0] != 'B' || bytes[1] != 'M') throw new IOException("not a BMP or PNG image");
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int data = in.getInt(10), width = in.getInt(18), height = in.getInt(22), bits = in.getShort(28);
        if (bits != 1 && bits != 4 && bits != 8 || in.getInt(30) != 0)
            throw new IOException("BMP sheets need an uncompressed palette of up to 256 colours");
        reserveSheet(width, height);
        int stride = (width * bits + 31) / 32 * 4;
        if (data < 0 || data + (long) stride * height > bytes.length) throw new IOException("the BMP is cut short");
        int palette = 14 + in.getInt(14);
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int packed = bytes[data + (height - 1 - y) * stride + x * bits / 8];
            int index = packed >> (8 - bits - x * bits % 8) & (1 << bits) - 1;
            // 0 and 16 are clear in the game. 255 is the background of A.I.R.'s own template sheets.
            pixels[y * width + x] = index == 0 || index == 16 || index == 255 ? 0 : inColour ? COLOUR | bmpColour(in, palette + 4 * index) : index;
        }
        return new Sheet(width, height, pixels);
    }

    /** Black when the file ends before the colour. */
    private static int bmpColour(ByteBuffer file, int at) {
        return at < 0 || at > file.capacity() - 4 ? 0 : file.getInt(at) & 0xFFFFFF;
    }

    private static void requireSize(int width, int height, ModInputLimits limits) throws IOException {
        if (width <= 0 || height <= 0 || width > limits.maxImageWidth() || height > limits.maxImageHeight()
                || (long) width * height > limits.maxImagePixels()) {
            throw new IOException("the image is " + width + "x" + height + ", which is too large");
        }
    }

    /**
     * Fingerprints of the sprites in A.I.R.'s own template, which are Sega's or A.I.R.'s art. Many mods ship
     * the whole template with a few edits, so these are left behind. Each has two, one for its palette
     * numbers and one for its colours, because authors often save the sheets as PNGs.
     */
    static Set<String> templateFingerprints() {
        try (var input = AirSprites.class.getResourceAsStream("air-template-sprites.txt")) {
            if (input == null) throw new IllegalStateException("air-template-sprites.txt is missing from the SDK");
            return Set.copyOf(new String(input.readAllBytes(), StandardCharsets.US_ASCII).lines()
                    .filter(line -> !line.startsWith("#")).toList());
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }
}
