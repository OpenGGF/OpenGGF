package com.openggf.level;

import com.openggf.level.rings.RingSpriteSheet;

import static org.junit.jupiter.api.Assertions.*;

/** Compare a prepared install with the same cartridge's ordinary level load. */
final class PreparedLevelAssertions {
    private PreparedLevelAssertions() { }

    static void assertLevelDataEquals(Level expected, Level actual) {
        assertEquals(expected.getZoneIndex(), actual.getZoneIndex());
        assertEquals(expected.getMap().getWidth(), actual.getMap().getWidth());
        assertEquals(expected.getMap().getHeight(), actual.getMap().getHeight());
        assertEquals(expected.getMap().getLayerCount(), actual.getMap().getLayerCount());
        assertArrayEquals(expected.getMap().getData(), actual.getMap().getData(), "layout");
        assertEquals(expected.getChunkCount(), actual.getChunkCount());
        for (int i = 0; i < expected.getChunkCount(); i++) {
            assertArrayEquals(expected.getChunk(i).saveState(), actual.getChunk(i).saveState(), "chunk " + i);
        }
        assertEquals(expected.getBlockCount(), actual.getBlockCount());
        for (int i = 0; i < expected.getBlockCount(); i++) {
            assertArrayEquals(expected.getBlock(i).saveState(), actual.getBlock(i).saveState(), "block " + i);
        }
        assertEquals(expected.getPatternCount(), actual.getPatternCount());
        for (int i = 0; i < expected.getPatternCount(); i++) {
            assertPatternEquals(expected.getPattern(i), actual.getPattern(i), "level pattern " + i);
        }
        assertEquals(expected.getPaletteCount(), actual.getPaletteCount());
        for (int i = 0; i < expected.getPaletteCount(); i++) {
            assertTrue(expected.getPalette(i).dataEquals(actual.getPalette(i)), "palette " + i);
        }
        assertEquals(expected.getSolidTileCount(), actual.getSolidTileCount());
        for (int i = 0; i < expected.getSolidTileCount(); i++) {
            SolidTile reference = expected.getSolidTile(i);
            SolidTile installed = actual.getSolidTile(i);
            assertEquals(reference.getIndex(), installed.getIndex());
            assertEquals(reference.getAngle(), installed.getAngle(), "collision angle " + i);
            assertArrayEquals(reference.heights, installed.heights, "collision heights " + i);
            assertArrayEquals(reference.widths, installed.widths, "collision widths " + i);
        }
        assertEquals(expected.getMinX(), actual.getMinX());
        assertEquals(expected.getMaxX(), actual.getMaxX());
        assertEquals(expected.getMinY(), actual.getMinY());
        assertEquals(expected.getMaxY(), actual.getMaxY());
        assertEquals(expected.getObjects(), actual.getObjects());
        assertEquals(expected.getRings(), actual.getRings());
        assertRingArtEquals(expected.getRingSpriteSheet(), actual.getRingSpriteSheet());
    }

    private static void assertRingArtEquals(RingSpriteSheet expected, RingSpriteSheet actual) {
        assertEquals(expected.getPaletteIndex(), actual.getPaletteIndex());
        assertEquals(expected.getFrameDelay(), actual.getFrameDelay());
        assertEquals(expected.getSparkleFrameDelay(), actual.getSparkleFrameDelay());
        assertEquals(expected.getSpinFrameCount(), actual.getSpinFrameCount());
        assertEquals(expected.getSparkleFrameCount(), actual.getSparkleFrameCount());
        assertEquals(expected.getFrameCount(), actual.getFrameCount());
        for (int i = 0; i < expected.getFrameCount(); i++) {
            assertEquals(expected.getFrame(i), actual.getFrame(i), "ring frame " + i);
        }
        Pattern[] referencePatterns = expected.getPatterns();
        Pattern[] installedPatterns = actual.getPatterns();
        assertEquals(referencePatterns.length, installedPatterns.length);
        for (int i = 0; i < referencePatterns.length; i++) {
            assertPatternEquals(referencePatterns[i], installedPatterns[i], "ring pattern " + i);
        }
    }

    private static void assertPatternEquals(Pattern expected, Pattern actual, String message) {
        assertNotNull(expected, message);
        assertNotNull(actual, message);
        byte[] reference = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        byte[] installed = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        expected.copyInto(reference, 0);
        actual.copyInto(installed, 0);
        assertArrayEquals(reference, installed, message);
    }
}
