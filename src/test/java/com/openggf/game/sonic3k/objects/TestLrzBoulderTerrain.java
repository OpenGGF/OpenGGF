package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.SharedLevel;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** LRZ1's swinging boulder uses the same raw wall probe on the ground and in mid-air. */
@RequiresRom(SonicGame.SONIC_3K)
class TestLrzBoulderTerrain {
    @Test
    void rawWallEntryStopsTheAirborneBoulderBeforeItRunsDownTheLowerSlope() throws Exception {
        var level = SharedLevel.load(SonicGame.SONIC_3K, Sonic3kZoneIds.ZONE_LRZ, 0);
        try {
            var anchor = level.level().getObjects().stream()
                    .filter(p -> p.objectId() == 0x22 && p.subtype() == 0xC0).findFirst().orElseThrow();
            var fixture = HeadlessTestFixture.builder().withSharedLevel(level).build();
            var player = fixture.sprite();
            player.setCentreX((short) (anchor.x() - 0x40));
            player.setCentreY((short) anchor.y());
            var boulder = GameServices.level().getObjectManager()
                    .createDynamicObject(() -> new LrzSpikeBallObjectInstance(anchor));
            for (int i = 0; i < 128 && !boulder.rolling(); i++) {
                boulder.update(i, player);
            }
            assertTrue(boulder.rolling());
            // Obj_LRZSpikeBall / loc_4390E (sonic3k.asm:88994-89010) probes before movement.
            // Team LRZ, release at row 13565. The first wall stop is 270 updates later.
            for (int i = 1; i <= 270; i++) boulder.update(i, player);
            assertTrue(boulder.airborne());
            assertEquals(4769, boulder.getCentreX());
            assertEquals(2091, boulder.getCentreY());
            assertEquals(0, boulder.xVel());

            // loc_4389E (sonic3k.asm:88956-88986) reaches the grounded chip branch on the
            // last pass before the ledge. A flipped wall read leaves the boulder in mid-air.
            for (int i = 271; i <= 483; i++) boulder.update(i, player);
            assertFalse(boulder.airborne());
            assertEquals(4512, boulder.getCentreX());
            assertEquals(2271, boulder.getCentreY());
            boulder.update(484, player);
            assertTrue(boulder.airborne());
        } finally {
            level.dispose();
        }
    }
}
