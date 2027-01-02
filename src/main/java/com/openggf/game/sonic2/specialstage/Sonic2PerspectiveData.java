package com.openggf.game.sonic2.specialstage;

import com.openggf.physics.TrigLookupTable;

import java.io.IOException;
import java.util.logging.Logger;

/**
 * Parses and provides access to Special Stage object perspective data.
 *
 * The perspective data maps object depth and angle to screen coordinates.
 * It's stored at ROM offset 0x0E24FE (Kosinski compressed, 4080 bytes).
 *
 * Structure after decompression (6908 bytes total):
 * - 56 word offsets (112 bytes): one per track frame, pointing to per-frame blocks
 * - Per-frame blocks: word max_depth + array of 6-byte entries
 *
 * 6-byte entry format:
 * - Byte 0: x_base - Base X screen position
 * - Byte 1: y_base - Base Y screen position (signed, >= $48 is sign-extended)
 * - Byte 2: x_radius - X projection radius
 * - Byte 3: y_radius - Y projection radius
 * - Byte 4: angle_min - Minimum visible angle (for culling)
 * - Byte 5: angle_max - Maximum visible angle (0 = no culling)
 *
 * Screen position calculation:
 *   x_pos = x_base + (cos(angle) * x_radius) >> 8
 *   y_pos = y_base + (sin(angle) * y_radius) >> 8
 */
public class Sonic2PerspectiveData {
    private static final Logger LOGGER = Logger.getLogger(Sonic2PerspectiveData.class.getName());

    /** Number of track frames */
    private static final int FRAME_COUNT = 56;

    /** Size of each perspective entry */
    private static final int ENTRY_SIZE = 6;

    /** Raw decompressed perspective data */
    private byte[] data;

    /** Pre-parsed frame offsets for quick access */
    private int[] frameOffsets;

    /** Pre-parsed max depth counts per frame */
    private int[] maxDepthCounts;

    /**
     * Loads perspective data from the data loader.
     */
    public void load(Sonic2SpecialStageDataLoader dataLoader) throws IOException {
        data = dataLoader.getPerspectiveData();

        if (data == null || data.length < FRAME_COUNT * 2) {
            throw new IOException("Invalid perspective data");
        }

        // Parse frame offsets
        frameOffsets = new int[FRAME_COUNT];
        maxDepthCounts = new int[FRAME_COUNT];

        for (int i = 0; i < FRAME_COUNT; i++) {
            int offset = ((data[i * 2] & 0xFF) << 8) | (data[i * 2 + 1] & 0xFF);
            frameOffsets[i] = offset;

            // Parse max depth count for this frame
            if (offset + 2 <= data.length) {
                maxDepthCounts[i] = ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
            }
        }

        LOGGER.fine("Loaded perspective data: " + data.length + " bytes, " + FRAME_COUNT + " frames");
    }

    /**
     * Gets a perspective entry for the given track frame and depth.
     *
     * @param trackFrame Track frame index (0-55)
     * @param depth Object depth value (objoff_30)
     * @return PerspectiveEntry or null if out of range
     */
    public PerspectiveEntry getEntry(int trackFrame, int depth) {
        if (data == null || trackFrame < 0 || trackFrame >= FRAME_COUNT) {
            return null;
        }

        if (depth > maxDepthCounts[trackFrame]) {
            return null;
        }
        return readEntry(trackFrame, depth);
    }

    // loc_3603C (s2.asm:72465-72484) skips the ordinary depth limit word.
    // The straight block includes distant entries reserved for Obj59's approach.
    PerspectiveEntry getEmeraldEntry(int trackFrame, int depth) {
        // Keep the ordinary lookup for entries it can supply. Extend only a
        // decoded track whose distant part is hidden by the ordinary cull.
        if (data != null && trackFrame >= 0 && trackFrame < FRAME_COUNT
                && depth > maxDepthCounts[trackFrame]) {
            return readEntry(trackFrame, depth);
        }
        return getEntry(trackFrame, depth);
    }

    private PerspectiveEntry readEntry(int trackFrame, int depth) {
        int firstEntry = frameOffsets[trackFrame] + 2;
        if (depth <= 0 || depth > (data.length - firstEntry) / ENTRY_SIZE) {
            return null;
        }
        int entryOffset = firstEntry + (depth - 1) * ENTRY_SIZE;

        return new PerspectiveEntry(
            data[entryOffset] & 0xFF,         // x_base
            data[entryOffset + 1] & 0xFF,     // y_base
            data[entryOffset + 2] & 0xFF,     // x_radius
            data[entryOffset + 3] & 0xFF,     // y_radius
            data[entryOffset + 4] & 0xFF,     // angle_min
            data[entryOffset + 5] & 0xFF      // angle_max
        );
    }

    /**
     * Where an object one step nearer than {@code depth} is, going by the entries there and one step
     * behind. The table's first entry is as near as the ROM's screen needs; a wider one shows a little
     * more. A radius is one over the distance, so its inverse falls evenly with the depth, and the
     * middle moves in step with the radius.
     *
     * @return the object's x and y, then its shadow's
     */
    int[] nearer(int trackFrame, int depth, int angle, boolean trackFlipped) {
        PerspectiveEntry first = readEntry(trackFrame, depth), second = readEntry(trackFrame, depth + 1);
        double xRadius = 1 / (2.0 / first.xRadius - 1.0 / second.xRadius);
        double yRadius = 1 / (2.0 / first.yRadius - 1.0 / second.yRadius);
        double on = (yRadius - first.yRadius) / (first.yRadius - second.yRadius);
        double x = first.xBase + (first.xBase - second.xBase) * on, y = first.yBase + (first.yBase - second.yBase) * on;
        double right = TrigLookupTable.cosHex(angle) / 256.0 * xRadius, down = TrigLookupTable.sinHex(angle) / 256.0 * yRadius;
        if (trackFlipped) x = 0x100 - x;
        return new int[] {(int) Math.round(x + right), (int) Math.round(y + down),
                (int) Math.round(x + right * 1.25), (int) Math.round(y + down * 1.25)};
    }

    /**
     * Gets the maximum depth count for a track frame.
     */
    public int getMaxDepthCount(int trackFrame) {
        if (trackFrame < 0 || trackFrame >= FRAME_COUNT) {
            return 0;
        }
        return maxDepthCounts[trackFrame];
    }

    /**
     * Represents a single perspective data entry.
     */
    public static class PerspectiveEntry {
        public final int xBase;
        public final int yBase;  // Signed
        public final int xRadius;
        public final int yRadius;
        public final int angleMin;
        public final int angleMax;

        public PerspectiveEntry(int xBase, int yBase, int xRadius, int yRadius,
                               int angleMin, int angleMax) {
            this.xBase = xBase;
            // A byte: bases above the screen are negative (loc_351F8, s2.asm:71113-71118)
            this.yBase = (byte) yBase;
            this.xRadius = xRadius;
            this.yRadius = yRadius;
            this.angleMin = angleMin;
            this.angleMax = angleMax;
        }

        /**
         * Checks if an angle is visible for this depth entry.
         *
         * @param angle Object angle (0-255)
         * @param trackFlipped Whether the track is flipped
         * @return true if the angle is within visible range
         */
        public boolean isAngleVisible(int angle, boolean trackFlipped) {
            if (angleMax == 0) {
                return true; // No culling
            }

            if (trackFlipped) {
                // The range mirrored left to right, in bytes (loc_35260, s2.asm:71162-71176)
                return angle < (0x80 - angleMax & 0xFF) || angle >= (0x80 - angleMin & 0xFF);
            } else {
                return angle < angleMin || angle >= angleMax;
            }
        }

        /**
         * Calculates screen position for an object at this depth and angle.
         *
         * The original game uses VDP coordinates where screen Y = VDP Y - 128.
         * The perspective data y_base values appear to be relative to a track center
         * point, and the original loc_351F8 adds +$80 (128) to convert to VDP Y.
         * Since we use screen coordinates directly, we add 128 to match the original
         * VDP output, then rendering will produce the correct visual position.
         *
         * @param angle Object angle (0-255)
         * @param trackFlipped Whether the track is flipped
         * @return int array [x, y]
         */
        public int[] calculateScreenPosition(int angle, boolean trackFlipped) {
            // Get sine/cosine values
            int cos = TrigLookupTable.cosHex(angle);
            int sin = TrigLookupTable.sinHex(angle);

            // Calculate position offsets
            int xOffset = (cos * xRadius) >> 8;
            int yOffset = (sin * yRadius) >> 8;

            // Calculate base X (flipped if track is flipped)
            int effectiveXBase = xBase;
            if (trackFlipped) {
                // Negate relative to $100 (256 / 2 = 128 center)
                effectiveXBase = 0x100 - xBase;
            }

            // Final screen position
            int x = effectiveXBase + xOffset;
            int y = yBase + yOffset;

            return new int[] { x, y };
        }
    }
}
