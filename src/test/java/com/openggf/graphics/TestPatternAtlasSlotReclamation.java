package com.openggf.graphics;

import com.openggf.graphics.PatternAtlas.Entry;
import com.openggf.level.Pattern;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class TestPatternAtlasSlotReclamation {

    @Test
    void levelReclaimKeepsSessionAliasesAndReusesEachPagesSlotsInReverseOrder() {
        var atlas = new PatternAtlas(16, 8); // two slots per page
        var tile = new Pattern();
        tile.setPixel(1, 2, (byte) 5);
        int objects = PatternAtlasRange.OBJECTS.base();
        int hud = PatternAtlasRange.HUD.base();
        for (int offset : new int[]{2, 1, 3, 0}) atlas.cachePatternHeadless(tile, objects + offset);
        assertEquals(0, atlas.availableSlots());
        assertTrue(atlas.aliasEntry(hud, objects));
        assertTrue(atlas.aliasEntry(objects + 4, hud));
        var kept = atlas.cachePatternHeadless(tile, hud);
        var sample = atlas.scenePatternSample(hud);
        assertNotNull(sample);

        atlas.reclaimLevelPatterns();
        atlas.reclaimLevelPatterns();
        assertEquals(3, atlas.availableSlots());
        assertTrue(atlas.usesMultiplePages());
        assertSame(kept, atlas.getEntry(hud));
        assertSame(sample, atlas.scenePatternSample(hud));
        for (int i = 0; i < 5; i++) {
            assertNull(atlas.getEntry(objects + i));
            assertNull(atlas.scenePatternSample(objects + i));
        }

        // The first page released slot 1 then slot 0. The second page
        // released only slot 0, despite both level aliases going away.
        for (int i = 0; i < 3; i++) {
            var next = atlas.cachePatternHeadless(tile, objects + i);
            assertEquals(i / 2, next.atlasIndex());
            assertEquals(i % 2, next.slot());
        }
        assertEquals(0, atlas.availableSlots());
        assertTrue(atlas.removeEntry(hud));
        assertEquals(1, atlas.availableSlots());
        var last = atlas.cachePatternHeadless(tile, objects + 3);
        assertEquals(kept.atlasIndex(), last.atlasIndex());
        assertEquals(kept.slot(), last.slot());
        atlas.reclaimLevelPatterns();
        assertFalse(atlas.usesMultiplePages());
        assertEquals(4, atlas.availableSlots());
    }

    @Test
    void preparedLevelInheritsAliasesAndUnwrittenSamplesAcrossPages() {
        var source = new PatternAtlas(16, 16);
        var old = new Pattern();
        old.setPixel(2, 1, (byte) 7);
        int released = PatternAtlasRange.OBJECTS.base();
        var hole = source.cachePatternHeadless(old, released);
        for (int id = 0; id < 4; id++) source.cachePatternHeadless(old, id);
        int alias = PatternAtlasRange.SIDEKICK_BANKS.base();
        assertTrue(source.aliasEntry(alias, 3));
        var slots = source.sessionSlots();
        var destination = new PatternAtlas(16, 16);
        destination.beginLevelBuild(slots);
        var fresh = new Pattern();
        fresh.setPixel(2, 1, (byte) 5);
        destination.cachePatternHeadless(fresh, 1);
        assertEquals(hole.slot(), destination.cachePatternHeadless(fresh, released + 1).slot());
        assertNull(destination.getEntry(released));
        assertFalse(destination.stageSessionPatterns(slots, source, 1));
        assertTrue(destination.stageSessionPatterns(slots, source, slots.length));
        destination.finishLevelBuild();
        assertEquals(source.scenePatternSample(3), destination.scenePatternSample(3));
        assertNotNull(destination.scenePatternSample(3));
        assertNotEquals(source.scenePatternSample(1), destination.scenePatternSample(1));
        assertEquals(source.getEntry(3), destination.getEntry(3));
        assertEquals(source.getEntry(alias), destination.getEntry(alias));
        assertTrue(destination.removeEntry(alias));
        assertNotEquals(destination.getEntry(3).slot(), destination.cachePatternHeadless(old, 4).slot());
    }

    @Test
    public void reclaimedSlotsAreReused() {
        PatternAtlas atlas = new PatternAtlas(256, 256);

        Pattern p1 = new Pattern();
        atlas.cachePatternHeadless(p1, 0x20000);
        Entry e1 = atlas.getEntry(0x20000);
        assertNotNull(e1);

        atlas.removeEntry(0x20000);
        assertNull(atlas.getEntry(0x20000));

        atlas.cachePatternHeadless(p1, 0x20001);
        Entry e2 = atlas.getEntry(0x20001);
        assertNotNull(e2);

        // New entry reuses the freed slot
        assertEquals(e1.tileX(), e2.tileX());
        assertEquals(e1.tileY(), e2.tileY());
    }

    @Test
    void firstFitReusesPageZeroWhenBothPagesHaveCapacity() {
        PatternAtlas atlas = new PatternAtlas(16, 16);
        for (int id = 0; id < 5; id++) {
            atlas.cachePatternHeadless(null, id);
        }
        assertEquals(1, atlas.getEntry(4).atlasIndex());

        Entry freed = atlas.getEntry(1);
        assertTrue(atlas.removeEntry(1));
        Entry replacement = atlas.cachePatternHeadless(null, 5);
        assertEquals(0, replacement.atlasIndex());
        assertEquals(freed.slot(), replacement.slot());
        assertEquals(1, atlas.cachePatternHeadless(null, 6).atlasIndex());
    }

    @Test
    public void aliasRemovalDoesNotFreeSharedSlot() {
        PatternAtlas atlas = new PatternAtlas(256, 256);

        Pattern p1 = new Pattern();
        atlas.cachePatternHeadless(p1, 0x20000);
        Entry original = atlas.getEntry(0x20000);

        atlas.aliasEntry(0x20001, 0x20000);
        Entry alias = atlas.getEntry(0x20001);
        assertEquals(original.slot(), alias.slot());

        // Remove the alias — should NOT free the slot
        atlas.removeEntry(0x20001);

        // Original still works, slot not corrupted
        Entry stillThere = atlas.getEntry(0x20000);
        assertNotNull(stillThere);
        assertEquals(original.slot(), stillThere.slot());

        // Now remove the original — slot should be freed
        atlas.removeEntry(0x20000);

        // New entry should reuse the freed slot
        atlas.cachePatternHeadless(p1, 0x20002);
        Entry reused = atlas.getEntry(0x20002);
        assertEquals(original.tileX(), reused.tileX());
        assertEquals(original.tileY(), reused.tileY());
    }

    @Test
    public void hasCapacityReflectsFreeSlots() {
        // Use a tiny atlas so we can exhaust it
        PatternAtlas atlas = new PatternAtlas(16, 16);
        // 16x16 atlas = 2x2 tiles = 4 slots per page

        Pattern p = new Pattern();
        // Fill all 4 slots
        for (int i = 0; i < 4; i++) {
            assertNotNull(atlas.cachePatternHeadless(p, 0x20000 + i),
                "Should have capacity for slot " + i);
        }

        // Remove one entry to free a slot
        atlas.removeEntry(0x20000);

        // Should reuse the freed slot, not allocate from a new page
        Entry reused = atlas.cachePatternHeadless(p, 0x20010);
        assertNotNull(reused);
        // Verify it's on the same atlas page (index 0), not a new page
        assertEquals(0, reused.atlasIndex());
    }
}


