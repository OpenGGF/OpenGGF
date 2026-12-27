package threeislands.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ProgressTest {
    @Test
    void previewAndConfirmCurrentGearKeepRestoredHpAndEp() {
        Progress progress = new Progress(1);
        Hero sonic = progress.hero(HeroId.SONIC);
        sonic.setLevel(19);
        progress.addGear(Gear.CHAOS_RING);
        progress.equip(sonic, Gear.CHAOS_RING);
        progress.restAll();
        Hero preview = sonic.preview(null);
        assertEquals(sonic.maxHp() - 20, preview.maxHp());
        assertEquals(sonic.maxEp() - 6, preview.maxEp());
        assertEquals(sonic.maxHp(), sonic.hp());
        assertEquals(sonic.maxEp(), sonic.ep());
        progress.equip(sonic, Gear.CHAOS_RING);
        assertEquals(sonic.maxHp(), sonic.hp());
        assertEquals(sonic.maxEp(), sonic.ep());
        progress.equip(sonic, null);
        assertEquals(sonic.maxHp(), sonic.hp());
        assertEquals(sonic.maxEp(), sonic.ep());
    }

    @Test
    void zonesOpenInOrderWithinEachIsland() {
        Progress progress = new Progress(1);
        assertTrue(progress.isOpen(Zone.GREEN_HILL));
        assertFalse(progress.isOpen(Zone.STAR_LIGHT));
        progress.clear(Zone.GREEN_HILL);
        assertTrue(progress.isOpen(Zone.STAR_LIGHT));
        assertFalse(progress.isOpen(Zone.SPRING_YARD));
        assertTrue(progress.isOpen(Zone.EMERALD_HILL), "each island starts open");
        progress.clear(Zone.STAR_LIGHT);
        progress.clear(Zone.SPRING_YARD);
        assertTrue(progress.islandComplete(Island.SOUTH));
    }

    @Test
    void joiningHeroesCatchUpWithTheParty() {
        Progress progress = new Progress(1);
        progress.hero(HeroId.SONIC).setLevel(9);
        progress.join(HeroId.TAILS);
        assertEquals(9, progress.hero(HeroId.TAILS).level());
        assertEquals(2, progress.party().size());
        progress.join(HeroId.TAILS);
        assertEquals(2, progress.party().size(), "joining twice changes nothing");
    }

    @Test
    void sevenZoneBossesReturnTheSevenEmeralds() {
        int mask = 0;
        for (Zone zone : Zone.values()) if (zone.emerald >= 0) mask |= 1 << zone.emerald;
        assertEquals(Progress.ALL_EMERALDS, mask);
    }

    @Test
    void levellingRaisesStatsAndKeepsDamageTaken() {
        Hero sonic = new Hero(HeroId.SONIC);
        sonic.setHp(10);
        int maxBefore = sonic.maxHp();
        assertEquals(1, sonic.gainXp(Hero.xpToNext(1)));
        assertEquals(10 + sonic.maxHp() - maxBefore, sonic.hp());
        assertTrue(sonic.atk() > HeroId.SONIC.baseAtk);
    }
    @org.junit.jupiter.api.Test
    void chapterRewardsAreOnceOnlyAndPlainFlagsDoNotRestoreHealth() {
        Progress p = new Progress(1);
        p.hero(HeroId.SONIC).setHp(3);
        p.clear(Zone.GREEN_HILL);
        org.junit.jupiter.api.Assertions.assertEquals(3, p.hero(HeroId.SONIC).hp());
        int supplies = p.count(Item.SUPER_RING);
        p.completeChapter(Zone.STAR_LIGHT);
        org.junit.jupiter.api.Assertions.assertEquals(Zone.STAR_LIGHT.level + 1, p.partyLevel());
        org.junit.jupiter.api.Assertions.assertEquals(supplies + 2, p.count(Item.SUPER_RING));
        p.completeChapter(Zone.STAR_LIGHT);
        org.junit.jupiter.api.Assertions.assertEquals(supplies + 2, p.count(Item.SUPER_RING));
    }

}
