package com.openggf.integration.presence;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestPresenceFormatter {
    @org.junit.jupiter.api.BeforeEach @org.junit.jupiter.api.AfterEach
    void english() { com.openggf.i18n.UiMessages.selectLanguage("en"); }


    @Test
    void format_menuPresenceShowsOpenGgfInMenus() {
        PresenceFormatter formatter = new PresenceFormatter();

        PresencePayload payload = formatter.format(PresenceSnapshot.menu(), true, true);

        assertEquals("OpenGGF - In Menus", payload.details());
        assertNull(payload.state());
    }

    @Test
    void format_namedMenuPresenceShowsMenuNameAndGameWhenAvailable() {
        PresenceFormatter formatter = new PresenceFormatter();

        PresencePayload masterTitle = formatter.format(
                PresenceSnapshot.menu(PresenceMenu.MASTER_TITLE, null), true, true);
        PresencePayload levelSelect = formatter.format(
                PresenceSnapshot.menu(PresenceMenu.LEVEL_SELECT, "Sonic 2"), true, true);

        assertEquals("OpenGGF - Master Title", masterTitle.details());
        assertNull(masterTitle.state());
        assertEquals("OpenGGF - Sonic 2", levelSelect.details());
        assertEquals("Level Select", levelSelect.state());
    }

    @Test
    void format_gameplayPresenceIncludesGameZoneTeamAndTimer() {
        PresenceFormatter formatter = new PresenceFormatter();
        PresenceSnapshot snapshot = PresenceSnapshot.gameplay(
                "Sonic 3 & Knuckles",
                "Angel Island Zone",
                1,
                "Sonic & Tails",
                "1:23",
                4980);

        PresencePayload payload = formatter.format(snapshot, true, true);

        assertEquals("OpenGGF - Sonic 3 & Knuckles", payload.details());
        assertEquals("Angel Island Zone Act 1 as Sonic & Tails - 1:23", payload.state());
    }

    @Test
    void format_canHideTimerAndZoneIndependently() {
        PresenceFormatter formatter = new PresenceFormatter();
        PresenceSnapshot snapshot = PresenceSnapshot.gameplay(
                "Sonic 2",
                "Emerald Hill Zone",
                2,
                "Sonic",
                "0:42",
                2520);

        assertEquals("Emerald Hill Zone Act 2 as Sonic",
                formatter.format(snapshot, false, true).state());
        assertEquals("Sonic - 0:42",
                formatter.format(snapshot, true, false).state());
    }

    @Test
    void everyMenuHasItsOwnCatalogName() {
        PresenceFormatter formatter = new PresenceFormatter();
        var names = new java.util.HashSet<String>();
        for (PresenceMenu menu : PresenceMenu.values()) {
            String state = formatter.format(PresenceSnapshot.menu(menu, "Sonic 2"), true, true).state();
            assertNotEquals("In Menus", state, menu.name());
            assertTrue(names.add(state), "duplicate presence name for " + menu);
        }
    }

    @Test
    void stagesFormatFromTheirFactsAndShareTheZoneSetting() {
        PresenceFormatter formatter = new PresenceFormatter();
        var special = com.openggf.game.StageVisit.special(3, true, true);
        assertEquals("Special Stage 3 (Super Emerald) Results as Sonic",
                formatter.format(PresenceSnapshot.stage("Sonic 3 & Knuckles", special, "Sonic"), true, true).state());
        assertEquals("Sonic", formatter.format(PresenceSnapshot.stage("Sonic 3 & Knuckles", special, "Sonic"), true, false).state());
        assertEquals("Blue Spheres Stage 000016643", PresenceFormatter.stageName(com.openggf.game.StageVisit.of(
                com.openggf.game.StageVisit.Kind.BLUE_SPHERES_CODE, "000016643", false)));
        assertEquals("2P Special Stage 2 Results", PresenceFormatter.stageName(com.openggf.game.StageVisit.of(
                com.openggf.game.StageVisit.Kind.COMPETITION_SPECIAL_STAGE, "2", true)));
        assertEquals("Bonus Stage (Slot Machine)", PresenceFormatter.stageName(
                com.openggf.game.StageVisit.bonus(com.openggf.game.BonusStageType.SLOT_MACHINE)));
        assertEquals("Special Stage", PresenceFormatter.stageName(com.openggf.game.StageVisit.special(null, false, false)));
    }
}
