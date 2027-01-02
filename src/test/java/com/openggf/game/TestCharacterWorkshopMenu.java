package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.launch.MasterTitleLaunchCoordinator;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.StorageLocations;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

@Isolated
class TestCharacterWorkshopMenu {
    @Test void extrasRequiresExplicitOptInAndMediaAndStaysOutOfTestMode(@TempDir Path home) {
        var config = SonicConfigurationService.createStandalone(home);
        var hub = new MasterTitleScreen(config);
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        hub.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        String property = "openggf.characterWorkshop";
        String saved = System.clearProperty(property);
        try {
            String workshop = UiMessages.text("workshop.title");
            assertFalse(hub.extrasRowsForTest().contains(workshop));
            System.setProperty(property, "true");
            assertEquals(workshop, hub.extrasRowsForTest().getLast());
            var updates = new TestAppUpdatePage.Updates();
            updates.notice = false;
            hub.setAppUpdates(updates);
            var rows = hub.extrasRowsForTest();
            assertEquals(workshop, rows.getLast());
            int update = rows.indexOf(UiMessages.text("updates.title"));
            assertTrue(update >= 0 && update < rows.size() - 1);
            hub.openExtrasRowForTest(update);
            assertNotNull(hub.updatePageForTest());
            hub.update(new com.openggf.control.InputHandler());
            TestMasterTitleHub.press(hub, GLFW_KEY_ESCAPE);
            assertNull(hub.updatePageForTest());
            hub.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, false);
            assertFalse(hub.extrasRowsForTest().contains(workshop));
            hub.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
            config.setSessionOverride(TEST_MODE_ENABLED, true);
            assertFalse(hub.extrasRowsForTest().contains(workshop));
            assertNull(hub.selectedCoop());
        } finally {
            if (saved == null) System.clearProperty(property);
            else System.setProperty(property, saved);
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void incompatibleDesignCannotReplaceADraftOrChangeItsFile(@TempDir Path home) throws Exception {
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        var design = CharacterRecipe.create("Ridge", CharacterRecipe.Moves.KNUCKLES)
                .wearing(CharacterRecipe.Slot.HEAD, "rook").painted(3, 62);
        var entry = library.save(design);
        var driver = new WorkshopVisits(home);
        var screen = driver.visit();
        var draft = screen.design();
        driver.tap(246, 45);
        driver.tap(160, 93);
        driver.tap(160, 45);
        assertEquals(draft, screen.design());
        assertEquals(List.of(entry), library.list().entries());
        var base = GameModuleRegistry.createStockModule(GameId.S2);
        var unsupported = new WorkshopParty(List.of(design)).solo(true);
        assertSame(base, WorkshopLaunch.present(unsupported, base), "An unavailable look must leave the module intact");
    }

    @Test void refusedOrMismatchedLooksNeverReplaceTheAgreedBody() throws Exception {
        var sky = CharacterRecipe.create("Sky", CharacterRecipe.Moves.SONIC).painted(3, 62);
        var good = WorkshopLaunch.seat(sky);
        assertFalse(good.look().contains("Sky"));
        assertFalse(good.look().contains("name"));
        assertEquals(good, WorkshopLaunch.seat(sky.renamed("Other")));
        for (var field : List.of("name", "unknown")) {
            var injected = "{\"" + field + "\":\"Sky\"," + good.look().substring(1);
            var seat = new com.openggf.game.coop.CoopSession.Seat("sonic", injected);
            var base = GameModuleRegistry.createStockModule(GameId.S2);
            assertSame(base, WorkshopLaunch.present(new com.openggf.game.workshop.WorkshopSolo(
                    GameId.S2, seat, "Sky"), base));
        }
        var session = com.openggf.game.coop.CoopSession.campaign(GameId.S2, List.of(
                new com.openggf.game.coop.CoopSession.Seat("tails", good.look()),
                new com.openggf.game.coop.CoopSession.Seat("sonic", "{"),
                new com.openggf.game.coop.CoopSession.Seat("tails", null), good),
                com.openggf.game.coop.CoopSession.CameraRule.PACE);
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var copy = json.readValue(json.writeValueAsBytes(session), com.openggf.game.coop.CoopSession.class);
        var nativeTeam = copy.decorate(GameModuleRegistry.createStockModule(GameId.S2));
        var presented = WorkshopLaunch.present(copy, nativeTeam, List.of("", "", "", sky.name()));
        assertEquals(CharacterKey.TAILS, copy.team().main());
        assertEquals(List.of(java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.of(sky)),
                presented.getGameService(WorkshopLaunch.class).looks());
    }

    @Test void oneOrFourLocalHumansUseTransientTeamSettingsOnly(@TempDir Path home) {
        var config = SonicConfigurationService.createStandalone(home);
        var hub = new MasterTitleLaunchCoordinator(config);
        config.setConfigValue(MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SIDEKICK_CHARACTER_CODE, "tails");
        var coat = CharacterRecipe.create("Coat", CharacterRecipe.Moves.TAILS);
        var cape = CharacterRecipe.create("Cape", CharacterRecipe.Moves.SONIC);
        var coop = new WorkshopParty(List.of(coat, coat, cape, cape)).selection(true);
        coop.apply(config);
        assertEquals(CharacterKey.TAILS, coop.team().main());
        assertEquals("tails,sonic,sonic", config.getString(SIDEKICK_CHARACTER_CODE));
        var single = new WorkshopParty(List.of(coat)).solo(true);
        single.apply(config);
        assertEquals("tails", config.getString(MAIN_CHARACTER_CODE));
        assertEquals("", config.getString(SIDEKICK_CHARACTER_CODE));
        hub.prepareExit("s2", true);
        assertEquals("sonic", config.getString(MAIN_CHARACTER_CODE));
        assertEquals("tails", config.getString(SIDEKICK_CHARACTER_CODE));
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void keyboardPadAndPointerUseTheSameDraftAndProtectUnsavedEdits(@TempDir Path home) throws Exception {
        var driver = new WorkshopVisits(home);
        var screen = driver.visit();
        var before = screen.design();
        driver.key(GLFW_KEY_UP);
        driver.press(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        assertEquals(CharacterRecipe.Moves.TAILS, screen.design().moves());
        driver.key(GLFW_KEY_DOWN);
        driver.key(GLFW_KEY_DOWN);
        driver.press(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        assertEquals(4, screen.design().colors().stream().filter(c -> c != CharacterRecipe.BASE).count());
        assertEquals(CharacterRecipe.BASE, screen.design().colors().get(12), "Keep the shoe shadow");
        driver.tap(292, 64);
        assertEquals(before.colors(), screen.design().colors());
        driver.tap(56, 68);
        driver.type("River");
        assertEquals("River", screen.design().name());
        driver.key(GLFW_KEY_ESCAPE);
        driver.key(GLFW_KEY_ENTER);
        assertFalse(screen.closed(), "Default must cancel discarding a draft");
        driver.tap(51, 187);
        var listing = new CharacterLibrary(StorageLocations.rootedAt(home)).list();
        assertEquals(screen.design(), listing.entries().getFirst().design());
        driver.key(GLFW_KEY_ESCAPE);
        assertTrue(screen.closed());
        assertNull(screen.launch());
    }
}
