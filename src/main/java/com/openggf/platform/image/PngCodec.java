package com.openggf.platform.image;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Pure-Java PNG decode/encode.
 *
 * <p>Neither AWT/ImageIO nor a native decoder: AWT is barred so native images
 * stay buildable, and the mod SDK is a CLI a creator runs on a plain JDK, so it
 * must not require platform natives on the classpath either. PNG is zlib plus a
 * small set of row filters, all of which {@link Inflater} and {@link Deflater}
 * already cover.
 *
 * <p>Reads every colour type, depth and interlacing of the PNG standard. Sixteen-bit
 * samples keep their upper eight bits. Writes 8-bit, non-interlaced images.
 */
public final class PngCodec {

    private static final byte[] SIGNATURE = {
            (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private PngCodec() {
    }

    /** Width and height of an encoded PNG, read from its header only. */
    public record Info(int width, int height) {
    }

    public static Info info(byte[] encoded) throws IOException {
        Header header = readHeader(encoded);
        return new Info(header.width, header.height);
    }

    public static PixelImage decode(Path path) throws IOException {
        return decode(Files.readAllBytes(Objects.requireNonNull(path, "path")));
    }

    public static PixelImage decode(byte[] encoded) throws IOException {
        Header header = readHeader(encoded);
        byte[] palette = null;
        byte[] paletteAlpha = null;
        ByteArrayOutputStream data = new ByteArrayOutputStream();

        int cursor = SIGNATURE.length;
        while (cursor + 8 <= encoded.length) {
            int length = readInt(encoded, cursor);
            if (length < 0 || cursor + 12L + length > encoded.length) {
                throw new IOException("PNG chunk overruns the file");
            }
            String type = new String(encoded, cursor + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int body = cursor + 8;
            switch (type) {
                case "PLTE" -> palette = java.util.Arrays.copyOfRange(encoded, body, body + length);
                case "tRNS" -> paletteAlpha = java.util.Arrays.copyOfRange(encoded, body, body + length);
                case "IDAT" -> data.write(encoded, body, length);
                default -> { }
            }
            cursor = body + length + 4;
            if ("IEND".equals(type)) {
                break;
            }
        }
        if (data.size() == 0) {
            throw new IOException("PNG has no image data");
        }

        byte[] raw = inflate(data.toByteArray(), header);
        return unfilter(raw, header, palette, paletteAlpha);
    }

    /** Palette indices are retained, including distinct slots with identical RGB values. */
    public record IndexedImage(int width, int height, byte[] indices, int[] rgb) { }

    public static IndexedImage decodeIndexed(byte[] encoded, int maxDimension) throws IOException {
        Header header = readHeader(encoded);
        if (header.colorType != 3 || header.interlaced) throw new IOException("Presentation PNG must be indexed, without interlacing");
        if (header.width > maxDimension || header.height > maxDimension)
            throw new IOException("Presentation PNG exceeds dimension budget");
        byte[] palette = null;
        var data = new ByteArrayOutputStream();
        int cursor = SIGNATURE.length;
        while (cursor + 8 <= encoded.length) {
            int length = readInt(encoded, cursor);
            if (length < 0 || cursor + 12L + length > encoded.length)
                throw new IOException("PNG chunk overruns the file");
            String type = new String(encoded, cursor + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int body = cursor + 8;
            if (type.equals("PLTE")) palette = java.util.Arrays.copyOfRange(encoded, body, body + length);
            if (type.equals("IDAT")) data.write(encoded, body, length);
            cursor = body + length + 4;
            if (type.equals("IEND")) break;
        }
        if (palette == null || palette.length == 0 || palette.length % 3 != 0 || palette.length > 768)
            throw new IOException("Invalid PNG palette");
        byte[] raw = inflate(data.toByteArray(), header);
        int stride = (header.width * header.bitDepth + 7) / 8;
        byte[] previous = new byte[stride], current = new byte[stride];
        byte[] pixels = new byte[header.width * header.height];
        int at = 0;
        for (int y = 0; y < header.height; y++) {
            int filter = raw[at++] & 255;
            System.arraycopy(raw, at, current, 0, stride);
            at += stride;
            applyFilter(filter, current, previous, 1);
            for (int x = 0; x < header.width; x++) {
                int bit = x * header.bitDepth;
                int value = (current[bit / 8] >>> (8 - header.bitDepth - bit % 8)) & ((1 << header.bitDepth) - 1);
                if (value > 15 || value * 3 >= palette.length)
                    throw new IOException("Presentation PNG index outside palette budget");
                pixels[y * header.width + x] = (byte) value;
            }
            byte[] swap = previous; previous = current; current = swap;
        }
        int[] rgb = new int[16];
        for (int i = 0; i < Math.min(16, palette.length / 3); i++)
            rgb[i] = (palette[i * 3] & 255) << 16 | (palette[i * 3 + 1] & 255) << 8 | palette[i * 3 + 2] & 255;
        return new IndexedImage(header.width, header.height, pixels, rgb);
    }

    public static void write(Path path, PixelImage image) throws IOException {
        write(path, image, Deflater.BEST_COMPRESSION);
    }

    /** Favour encoding speed for frame sequences and transient test diagnostics. */
    public static void writeFrame(Path path, PixelImage image) throws IOException {
        write(path, image, Deflater.DEFAULT_COMPRESSION);
    }

    private static void write(Path path, PixelImage image, int compression) throws IOException {
        Objects.requireNonNull(path, "path");
        byte[] encoded = encode(image, compression);
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(path, encoded);
    }

    /** Encode only the pixel plane, without retaining any submitted PNG metadata. */
    public static byte[] encode(PixelImage image) {
        return encode(image, Deflater.BEST_COMPRESSION);
    }

    private static byte[] encode(PixelImage image, int compression) {
        Objects.requireNonNull(image, "image");
        int width = image.getWidth();
        int height = image.getHeight();

        // Filter type 0 on every row: these are small generated assets, so the
        // extra compression a filter search would buy is not worth the surface.
        byte[] rows = new byte[height * (1 + width * 4)];
        int at = 0;
        for (int y = 0; y < height; y++) {
            rows[at++] = 0;
            for (int x = 0; x < width; x++) {
                int argb = image.getRGB(x, y);
                rows[at++] = (byte) ((argb >> 16) & 0xFF);
                rows[at++] = (byte) ((argb >> 8) & 0xFF);
                rows[at++] = (byte) (argb & 0xFF);
                rows[at++] = (byte) ((argb >>> 24) & 0xFF);
            }
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(SIGNATURE, 0, SIGNATURE.length);
        ByteBuffer ihdr = ByteBuffer.allocate(13);
        ihdr.putInt(width).putInt(height).put((byte) 8).put((byte) 6).put((byte) 0).put((byte) 0).put((byte) 0);
        writeChunk(out, "IHDR", ihdr.array());
        writeChunk(out, "IDAT", deflate(rows, compression));
        writeChunk(out, "IEND", new byte[0]);

        return out.toByteArray();
    }

    private record Header(int width, int height, int bitDepth, int colorType, int channels, boolean interlaced) {
        int stride(int pixels) { return Math.toIntExact(((long) pixels * channels * bitDepth + 7) / 8); }

        /** The parts that follow each other in the data: one, or the up to seven of an interlaced image. */
        List<Pass> passes() {
            if (!interlaced) return List.of(new Pass(0, 0, 1, 1, width, height));
            var passes = new ArrayList<Pass>();
            for (int[] step : INTERLACE) {
                int across = (width - step[0] + step[2] - 1) / step[2], down = (height - step[1] + step[3] - 1) / step[3];
                if (across > 0 && down > 0) passes.add(new Pass(step[0], step[1], step[2], step[3], across, down));
            }
            return passes;
        }
    }

    /** Where a part begins, how far apart its pixels stand, and how many it has. */
    private record Pass(int left, int top, int across, int down, int width, int height) { }

    /** Left, top, and the steps across and down of the seven Adam7 passes. */
    private static final int[][] INTERLACE = {{0, 0, 8, 8}, {4, 0, 8, 8}, {0, 4, 4, 8}, {2, 0, 4, 4}, {0, 2, 2, 4}, {1, 0, 2, 2}, {0, 1, 1, 2}};

    private static Header readHeader(byte[] encoded) throws IOException {
        Objects.requireNonNull(encoded, "encoded");
        if (encoded.length < SIGNATURE.length + 25) {
            throw new IOException("Input is too short to be a PNG");
        }
        for (int index = 0; index < SIGNATURE.length; index++) {
            if (encoded[index] != SIGNATURE[index]) {
                throw new IOException("Input is not a PNG");
            }
        }
        if (readInt(encoded, 8) != 13
                || !"IHDR".equals(new String(encoded, 12, 4, java.nio.charset.StandardCharsets.US_ASCII))) {
            throw new IOException("PNG does not begin with IHDR");
        }
        int width = readInt(encoded, 16);
        int height = readInt(encoded, 20);
        int bitDepth = encoded[24] & 0xFF;
        int colorType = encoded[25] & 0xFF;
        int interlace = encoded[28] & 0xFF;
        if (width <= 0 || height <= 0) {
            throw new IOException("PNG has non-positive extents");
        }
        boolean depth = switch (bitDepth) {
            case 1, 2, 4 -> colorType == 0 || colorType == 3;
            case 8 -> true;
            case 16 -> colorType != 3;
            default -> false;
        };
        if (!depth || interlace > 1) {
            throw new IOException("Not a PNG bit depth or interlacing: " + bitDepth + ", " + interlace);
        }
        int channels = switch (colorType) {
            case 0 -> 1;
            case 2 -> 3;
            case 3 -> 1;
            case 4 -> 2;
            case 6 -> 4;
            default -> throw new IOException("Unsupported PNG colour type " + colorType);
        };
        // Every decoder uses int bit offsets, one filter byte per row and a flat pixel array.
        long rowBits = (long) width * channels * bitDepth;
        if (rowBits + 7 > Integer.MAX_VALUE || ((rowBits + 7) / 8 + 1) * height > Integer.MAX_VALUE - 8
                || (long) width * height > Integer.MAX_VALUE - 8) {
            throw new IOException("PNG dimensions exceed decoder limits");
        }
        return new Header(width, height, bitDepth, colorType, channels, interlace == 1);
    }

    private static byte[] inflate(byte[] compressed, Header header) throws IOException {
        int expected = 0;
        for (Pass pass : header.passes()) expected = Math.addExact(expected, Math.multiplyExact(pass.height, header.stride(pass.width) + 1));
        byte[] raw = new byte[expected];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            int produced = 0;
            while (produced < expected && !inflater.finished()) {
                int step = inflater.inflate(raw, produced, expected - produced);
                if (step == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        break;
                    }
                }
                produced += step;
            }
            if (produced != expected) {
                throw new IOException("PNG data does not match its declared extents");
            }
            return raw;
        } catch (DataFormatException malformed) {
            throw new IOException("PNG data is not inflatable", malformed);
        } finally {
            inflater.end();
        }
    }

    private static PixelImage unfilter(byte[] raw, Header header, byte[] palette, byte[] paletteAlpha)
            throws IOException {
        int[] argb = new int[Math.multiplyExact(header.width, header.height)];
        int at = 0;
        for (Pass pass : header.passes()) {
            byte[] previous = new byte[header.stride(pass.width)];
            byte[] current = new byte[previous.length];
            for (int y = 0; y < pass.height; y++) {
                int filter = raw[at++] & 0xFF;
                System.arraycopy(raw, at, current, 0, current.length);
                at += current.length;
                applyFilter(filter, current, previous, Math.max(1, header.channels * header.bitDepth / 8));
                int row = (pass.top + y * pass.down) * header.width + pass.left;
                for (int x = 0; x < pass.width; x++) {
                    argb[row + x * pass.across] = toArgb(current, x * header.channels, header, palette, paletteAlpha);
                }
                byte[] swap = previous;
                previous = current;
                current = swap;
            }
        }
        return new PixelImage(header.width, header.height, argb);
    }

    private static void applyFilter(int filter, byte[] row, byte[] previous, int pixel)
            throws IOException {
        switch (filter) {
            case 0 -> { }
            case 1 -> {
                for (int index = pixel; index < row.length; index++) {
                    row[index] += row[index - pixel];
                }
            }
            case 2 -> {
                for (int index = 0; index < row.length; index++) {
                    row[index] += previous[index];
                }
            }
            case 3 -> {
                for (int index = 0; index < row.length; index++) {
                    int left = index >= pixel ? row[index - pixel] & 0xFF : 0;
                    row[index] += (byte) (((left + (previous[index] & 0xFF)) / 2) & 0xFF);
                }
            }
            case 4 -> {
                for (int index = 0; index < row.length; index++) {
                    int left = index >= pixel ? row[index - pixel] & 0xFF : 0;
                    int up = previous[index] & 0xFF;
                    int upLeft = index >= pixel ? previous[index - pixel] & 0xFF : 0;
                    row[index] += (byte) paeth(left, up, upLeft);
                }
            }
            default -> throw new IOException("Unsupported PNG row filter " + filter);
        }
    }

    private static int paeth(int left, int up, int upLeft) {
        int estimate = left + up - upLeft;
        int distLeft = Math.abs(estimate - left);
        int distUp = Math.abs(estimate - up);
        int distUpLeft = Math.abs(estimate - upLeft);
        if (distLeft <= distUp && distLeft <= distUpLeft) {
            return left;
        }
        return distUp <= distUpLeft ? up : upLeft;
    }

    /** The pixel whose first sample is the one with this number in the row. */
    private static int toArgb(byte[] row, int first, Header header, byte[] palette, byte[] paletteAlpha)
            throws IOException {
        int depth = header.bitDepth, sample = sample(row, first, depth), value = eightBits(sample, depth);
        return switch (header.colorType) {
            case 0 -> {
                boolean clear = paletteAlpha != null && paletteAlpha.length == 2 && sample == key(paletteAlpha, 0, depth);
                yield (clear ? 0 : 0xFF000000) | (value << 16) | (value << 8) | value;
            }
            case 2 -> {
                int green = sample(row, first + 1, depth), blue = sample(row, first + 2, depth);
                boolean clear = paletteAlpha != null && paletteAlpha.length == 6 && sample == key(paletteAlpha, 0, depth)
                        && green == key(paletteAlpha, 1, depth) && blue == key(paletteAlpha, 2, depth);
                yield (clear ? 0 : 0xFF000000) | (value << 16) | (eightBits(green, depth) << 8) | eightBits(blue, depth);
            }
            case 3 -> {
                if (palette == null || sample * 3 + 2 >= palette.length) {
                    throw new IOException("PNG palette index is outside PLTE");
                }
                int alpha = paletteAlpha != null && sample < paletteAlpha.length
                        ? paletteAlpha[sample] & 0xFF : 0xFF;
                yield (alpha << 24)
                        | ((palette[sample * 3] & 0xFF) << 16)
                        | ((palette[sample * 3 + 1] & 0xFF) << 8)
                        | (palette[sample * 3 + 2] & 0xFF);
            }
            case 4 -> (eightBits(sample(row, first + 1, depth), depth) << 24) | (value << 16) | (value << 8) | value;
            default -> (eightBits(sample(row, first + 3, depth), depth) << 24)
                    | (value << 16)
                    | (eightBits(sample(row, first + 1, depth), depth) << 8)
                    | eightBits(sample(row, first + 2, depth), depth);
        };
    }

    private static int sample(byte[] row, int number, int depth) {
        if (depth == 8) return row[number] & 0xFF;
        if (depth == 16) return (row[number * 2] & 0xFF) << 8 | row[number * 2 + 1] & 0xFF;
        int bit = number * depth;
        return (row[bit / 8] >>> (8 - depth - bit % 8)) & ((1 << depth) - 1);
    }

    private static int eightBits(int sample, int depth) {
        return depth == 8 ? sample : depth == 16 ? sample >>> 8 : sample * 255 / ((1 << depth) - 1);
    }

    /** One sample of the colour that a tRNS chunk makes clear. Only the bits of the image's own depth count. */
    private static int key(byte[] clear, int number, int depth) {
        return sample(clear, number, 16) & ((1 << depth) - 1);
    }

    private static byte[] deflate(byte[] raw, int compression) {
        Deflater deflater = new Deflater(compression);
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) {
                out.write(buffer, 0, deflater.deflate(buffer));
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] body) {
        byte[] typeBytes = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        out.write(ByteBuffer.allocate(4).putInt(body.length).array(), 0, 4);
        out.write(typeBytes, 0, typeBytes.length);
        out.write(body, 0, body.length);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(body);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array(), 0, 4);
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
                | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }
}
