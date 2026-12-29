package com.openggf.level;

import com.openggf.level.PatternPackedInternalAccess.Watch;
import com.openggf.util.PackedPatternWords;

import java.util.Arrays;

/**
 * SEGA Pattern implementation
 *
 * Provides a means by which to read/write SEGA palette data. This should be portable across various SEGA Mega Drive
 * and Genesis titles, since it is tied closely to the palette implementation in hardware.
 *
 * Patterns are 8x8 pixels in size. In a ROM, two pixels are stored per byte (each pixel is one nibble). The
 * pixel value is a palette column index. Fifteen colors may be referenced, with zero used to mark transparent
 * pixels.
 *
 * Once loaded into memory, pixels are stored 1-per-byte (i.e. as a byte index into a palette).
 */
@com.openggf.game.ModApi
public class Pattern {
    public static final int PATTERN_WIDTH = 8;
    public static final int PATTERN_HEIGHT = 8;
    public static final int PIXELS_PER_BYTE = 2;
    public static final int PATTERN_SIZE_IN_MEM = PATTERN_WIDTH * PATTERN_HEIGHT;
    public static final int PATTERN_SIZE_IN_ROM = PATTERN_SIZE_IN_MEM / PIXELS_PER_BYTE;

    private final byte[] pixels;
    private long w0, w1, w2, w3;
    private boolean packedValid;
    private Object pixelVersion;
    private Watch pixelWatch;
    private Watch[] overlappingWatches;

    // Most tiles belong to one image. Only overlaps between a journal and
    // other owners (such as AniPLC) need extra storage, reused after writes.
    void watch(Watch watch) {
        if (pixelWatch == watch) return;
        if (pixelWatch == null || !pixelWatch.isCurrent()) {
            pixelWatch = watch;
            return;
        }
        if (overlappingWatches == null) {
            overlappingWatches = new Watch[] { watch };
            return;
        }
        for (int i = 0; i < overlappingWatches.length; i++) {
            if (overlappingWatches[i] == watch) return;
            if (!overlappingWatches[i].isCurrent()) {
                overlappingWatches[i] = watch;
                return;
            }
        }
        overlappingWatches = Arrays.copyOf(overlappingWatches, overlappingWatches.length + 1);
        overlappingWatches[overlappingWatches.length - 1] = watch;
    }

    // A sprite sheet can submit this image to more than one atlas slot.
    // One token per observed image, shared by every slot, with no link back
    // to the tile, atlas or level. Changing pixels retires it like packedValid.
    Object pixelVersion() {
        if (pixelVersion == null) pixelVersion = new Object();
        return pixelVersion;
    }

    private void invalidatePixels() {
        pixelVersion = null;
        packedValid = false;
        if (pixelWatch == null) return;
        pixelWatch.invalidate();
        pixelWatch = null;
        if (overlappingWatches != null) {
            for (var watch : overlappingWatches) watch.invalidate();
        }
    }

    // Default constructor
    public Pattern() {
        this.pixels = new byte[PATTERN_SIZE_IN_MEM];
        Arrays.fill(this.pixels, (byte) 0);  // Fill with zeros (transparent pixels)
    }

    // Load pattern from Sega format (2 pixels per byte, 4 bits per pixel)
    public void fromSegaFormat(byte[] buffer) {
        if (buffer.length != PATTERN_SIZE_IN_ROM) {
            throw new IllegalArgumentException("Buffer size does not match pattern size in ROM");
        }

        invalidatePixels();
        int bufferPos = 0;
        for (int row = 0; row < PATTERN_HEIGHT; row++) {
            for (int col = 0; col < PATTERN_WIDTH; col += 2) {
                pixels[row * PATTERN_WIDTH + col] = (byte) ((buffer[bufferPos] >> 4) & 0x0F);
                pixels[row * PATTERN_WIDTH + col + 1] = (byte) (buffer[bufferPos] & 0x0F);
                bufferPos++;
            }
        }
    }

    // Get pixel value at x, y position
    public byte getPixel(int x, int y) {
        if (x < 0 || x >= PATTERN_WIDTH || y < 0 || y >= PATTERN_HEIGHT) {
            throw new IllegalArgumentException("Invalid pixel coordinates");
        }
        return pixels[y * PATTERN_WIDTH + x];
    }

    // Set pixel value at x, y position
    public void setPixel(int x, int y, byte value) {
        if (x < 0 || x >= PATTERN_WIDTH || y < 0 || y >= PATTERN_HEIGHT) {
            throw new IllegalArgumentException("Invalid pixel coordinates");
        }
        pixels[y * PATTERN_WIDTH + x] = value;
        invalidatePixels();
    }

    /** Reset all pixels to zero (transparent). Matches ROM VRAM zero state. */
    public void clear() {
        Arrays.fill(pixels, (byte) 0);
        invalidatePixels();
    }

    public void copyInto(byte[] dst, int offset) {
        System.arraycopy(pixels, 0, dst, offset, PATTERN_SIZE_IN_MEM);
    }

    public void copyRowInto(int row, byte[] dst, int offset) {
        System.arraycopy(pixels, row * PATTERN_WIDTH, dst, offset, PATTERN_WIDTH);
    }

    public void copyFrom(Pattern other) {
        if (other == null) {
            return;
        }
        System.arraycopy(other.pixels, 0, pixels, 0, PATTERN_SIZE_IN_MEM);
        invalidatePixels();
    }

    long packedWord(int word) {
        // Mod subclasses may supply their own pixels through getPixel().
        if (getClass() != Pattern.class && word >= 0 && word < 4) {
            long value = 0;
            for (int i = 0; i < 16; i++) {
                value |= (long) (getPixel(i % PATTERN_WIDTH, word * 2 + i / PATTERN_WIDTH) & 15) << (4 * i);
            }
            return value;
        }
        if (!packedValid) {
            w0 = PackedPatternWords.pack(pixels, 0);
            w1 = PackedPatternWords.pack(pixels, 16);
            w2 = PackedPatternWords.pack(pixels, 32);
            w3 = PackedPatternWords.pack(pixels, 48);
            packedValid = true;
        }
        return switch (word) {
            case 0 -> w0;
            case 1 -> w1;
            case 2 -> w2;
            case 3 -> w3;
            default -> throw new IllegalArgumentException("Invalid packed word: " + word);
        };
    }
}
