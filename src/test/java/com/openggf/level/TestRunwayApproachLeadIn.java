package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies every Boss Rush lead-in encounter constructs a full native-bank
 * {@link RunwayApproach} strip with visible floor art, and that an invisible
 * collision-only landing over real floor art falls back cleanly instead of
 * throwing or blanking out the corridor.
 */
class TestRunwayApproachLeadIn {

    @Nested
    @RequiresRom(SonicGame.SONIC_1)
    class Sonic1 {
        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "SYZ, 2, 2, 0x2BC0, 0x54D, 256",
                "SLZ, 4, 2, 0x1FF0, 0x2CC, 256"
        })
        void leadInUsesFullNativeBankAndVisibleFloor(String id, int zone, int act, int x, int y, int leadIn) {
            verifyFullBankLeadIn(id, zone, act, x, y, leadIn, false);
        }
    }

    @Nested
    @RequiresRom(SonicGame.SONIC_2)
    class Sonic2 {
        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "CPZ, 1, 1, 0x2AA8, 0x4EC, 256",
                "CNZ, 3, 1, 0x2918, 0x6EC, 256",
                "MCZ, 5, 1, 0x2178, 0x66C, 256",
                "OOZ, 6, 1, 0x28C0, 0x24C, 128",
                "MTZ, 7, 2, 0x2B08, 0x4AC, 256",
                "WFZ, 9, 0, 0x2B10, 0x4EC, 128"
        })
        void leadInUsesFullNativeBankAndVisibleFloor(String id, int zone, int act, int x, int y, int leadIn) {
            verifyFullBankLeadIn(id, zone, act, x, y, leadIn, false);
        }
    }

    @Nested
    @RequiresRom(SonicGame.SONIC_3K)
    class Sonic3k {
        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "CNZ2,   3, 1, 0x4780, 0x2EC, 128",
                "ICZ2,   5, 1, 0x43B0, 0x6B0, 128",
                "LBZ1K,  6, 0, 0x3C80, 0x96C, 256",
                "LBZ2K,  6, 1, 0x4330, 0x3CC, 192",
                "LRZ3,  22, 0, 0x0980, 0x36C, 128",
                "SSZG,  10, 0, 0x0170, 0x86C, 112",
                "SSZM,  10, 0, 0x1670, 0x42C, 192",
                "SSZE,  10, 0, 0x19C0, 0x66C, 192",
                "SKDEZ2,11, 1, 0x3480, 0x32C, 224"
        })
        void leadInUsesFullNativeBankAndVisibleFloor(String id, int zone, int act, int x, int y, int leadIn) {
            verifyFullBankLeadIn(id, zone, act, x, y, leadIn, true);
        }

        @Test
        void invisibleLandingOverVisibleFloorFallsBackWithoutThrowing() {
            HeadlessTestFixture.builder().withZoneAndAct(3, 0).withSkippedZoneIntro().build();
            var level = GameServices.level();
            int floorRow = (0x22C + GameServices.camera().getFocusedSprite().getStandYRadius() + 1) & ~15;
            var encounter = new LevelRunway.Encounter(3, 0, 0x31B0, 0x22C, 7, 128);
            int joinX = encounter.joinX();
            int entranceX = encounter.entranceX();
            int cols = (entranceX - joinX) / Chunk.CHUNK_WIDTH;
            ChunkDesc[] nativeFloor = new ChunkDesc[cols];
            ChunkDesc[] nativeAbove = new ChunkDesc[cols];
            int[] nativeBlockIds = new int[cols];
            for (int i = 0; i < cols; i++) {
                int x = joinX + i * Chunk.CHUNK_WIDTH;
                nativeFloor[i] = level.getChunkDescAt((byte) 0, x, floorRow);
                nativeAbove[i] = level.getChunkDescAt((byte) 0, x, floorRow - Chunk.CHUNK_HEIGHT);
                nativeBlockIds[i] = level.getBlockIdAt(x, floorRow);
            }
            RunwayApproach approach = assertDoesNotThrow(() -> new RunwayApproach(level, encounter),
                    "invisible landing must fall back cleanly instead of aborting handoff");
            try {
                assertTrue(approach.nativeFloorContinuous(),
                        "CNZ1 native floor across [joinX, entranceX) must be continuous with floorY");
                assertNull(approach.leadIn,
                        "invisible landing must not install a strip that wipes real floor art");
                while (!approach.complete()) {
                    approach.stage(null);
                }
                approach.transferAfterTargetInit();
                assertTrue(approach.extendsGround(joinX - Chunk.CHUNK_WIDTH),
                        "flat landing extension must stay active strictly before joinX");
                assertTrue(level.runway.replacesForeground(joinX - Chunk.CHUNK_WIDTH),
                        "foreground replacement must stay active strictly before joinX");
                assertEquals(-1, level.getBlockIdAt(joinX - Chunk.CHUNK_WIDTH, floorRow),
                        "columns before joinX use the synthetic landing extension");
                for (int i = 0; i < cols; i++) {
                    int x = joinX + i * Chunk.CHUNK_WIDTH;
                    assertFalse(approach.extendsGround(x),
                            "skipped lead-in must not extend synthetic ground at 0x" + Integer.toHexString(x));
                    assertFalse(level.runway.replacesForeground(x),
                            "skipped lead-in must not replace foreground at 0x" + Integer.toHexString(x));
                    assertFalse(level.runway.excludesPlacement(x),
                            "skipped lead-in must not retire native objects at 0x" + Integer.toHexString(x));
                    assertNull(approach.ground(x, floorRow),
                            "ground() must return null inside skipped lead-in at 0x" + Integer.toHexString(x));
                    assertEquals(nativeBlockIds[i], level.getBlockIdAt(x, floorRow),
                            "native block ID must be preserved inside [joinX, entranceX) at 0x" + Integer.toHexString(x));
                    assertEquals(nativeFloor[i], level.getChunkDescAt((byte) 0, x, floorRow),
                            "native floor collision must be preserved inside [joinX, entranceX) at 0x" + Integer.toHexString(x));
                    assertEquals(nativeAbove[i], level.getChunkDescAt((byte) 0, x, floorRow - Chunk.CHUNK_HEIGHT),
                            "native above-floor collision must be preserved inside [joinX, entranceX) at 0x" + Integer.toHexString(x));
                }
                for (int x = joinX; x < 0x3180; x += Pattern.PATTERN_WIDTH) {
                    int drawn = level.getForegroundTileDescriptorFromTilemapAtWorld(x, floorRow);
                    assertNotEquals(0, drawn & 0x7FF,
                            "existing CNZ1 visible corridor must stay intact at 0x" + Integer.toHexString(x));
                }
            } finally {
                level.runway.approach = null;
                level.tilemapManager.setForegroundStrip(null);
            }
        }

        @Test
        void outOfRangePatternIndexTreatedAsInvisibleWithoutThrowing() {
            HeadlessTestFixture.builder().withZoneAndAct(3, 0).withSkippedZoneIntro().build();
            var level = GameServices.level();
            var lv = level.getCurrentLevel();
            int floorRow = (0x22C + GameServices.camera().getFocusedSprite().getStandYRadius() + 1) & ~15;
            // Pick the invisible landing chunk at 0x31B0 and give it an out-of-range pattern index
            // (>= patternCount, as a PLC/AniPLC slot can hold before art is loaded).
            ChunkDesc desc = level.getChunkDescAt((byte) 0, 0x31B0, floorRow);
            assertNotNull(desc);
            Chunk chunk = lv.getChunk(desc.getChunkIndex());
            assertNotNull(chunk);
            int outOfRange = Math.min(0x7FF, lv.getPatternCount());
            assertTrue(outOfRange >= lv.getPatternCount(),
                    "CNZ1 pattern count (" + lv.getPatternCount() + ") must leave an in-word out-of-range index");
            PatternDesc[] saved = new PatternDesc[Chunk.PATTERNS_PER_CHUNK];
            for (int p = 0; p < Chunk.PATTERNS_PER_CHUNK; p++) {
                saved[p] = chunk.getPatternDesc(p & 1, p >> 1);
            }
            try {
                for (int p = 0; p < Chunk.PATTERNS_PER_CHUNK; p++) {
                    chunk.setPatternDesc(p & 1, p >> 1, new PatternDesc(outOfRange));
                }
                assertFalse(assertDoesNotThrow(() -> RunwayApproach.hasVisiblePattern(lv, desc),
                                "out-of-range pattern index must not throw"),
                        "out-of-range pattern index must be treated as not visible");
                var encounter = new LevelRunway.Encounter(3, 0, 0x31B0, 0x22C, 7, 128);
                RunwayApproach approach = assertDoesNotThrow(() -> new RunwayApproach(level, encounter),
                        "RunwayApproach constructor must not abort on an out-of-range pattern index");
                assertNull(approach.leadIn,
                        "chunk with only out-of-range pattern indices must still count as invisible");
            } finally {
                for (int p = 0; p < Chunk.PATTERNS_PER_CHUNK; p++) {
                    chunk.setPatternDesc(p & 1, p >> 1, saved[p]);
                }
                level.runway.approach = null;
                level.tilemapManager.setForegroundStrip(null);
            }
        }
    }

    private static void verifyFullBankLeadIn(String id, int zone, int act, int x, int y, int leadIn, boolean skipIntro) {
        var builder = HeadlessTestFixture.builder().withZoneAndAct(zone, act);
        if (skipIntro) {
            builder.withSkippedZoneIntro();
        }
        builder.build();
        var level = GameServices.level();
        int blockSize = level.getCurrentLevel().getBlockPixelSize();
        var encounter = new LevelRunway.Encounter(zone, act, x, y, 0, leadIn);
        RunwayApproach approach = assertDoesNotThrow(() -> new RunwayApproach(level, encounter),
                id + " lead-in construction failed");
        try {
            assertNotNull(approach.leadIn, id + " must stitch a lead-in strip");
            assertEquals(blockSize, approach.leadIn.recipe().sourceWidth(),
                    id + " switched from full native-bank stitching to single-chunk fallback");
            int floorRow = (y + GameServices.camera().getFocusedSprite().getStandYRadius() + 1) & ~15;
            boolean anyVisible = false;
            for (int wx = encounter.joinX(); wx < encounter.entranceX(); wx += Pattern.PATTERN_WIDTH) {
                int drawn = level.getForegroundTileDescriptorFromTilemapAtWorld(wx, floorRow);
                if ((drawn & 0x7FF) != 0) {
                    anyVisible = true;
                    break;
                }
            }
            assertTrue(anyVisible, id + " drawn lead-in floor is completely blank");
        } finally {
            level.tilemapManager.setForegroundStrip(null);
        }
    }
}
