package com.openggf.game;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.achievements.Achievement;
import com.openggf.mods.ui.AchievementScenes;
import com.openggf.game.achievements.LocalAchievements;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.game.TestMasterTitleHub.press;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestAchievementPage {
    @Test void losingTheCartridgeKeepsEveryGoalVisibleWithoutRetryingOnEachDraw(@TempDir Path root)
            throws Exception {
        var config = SonicConfigurationService.createStandalone(root);
        var pictures = new AchievementPictures(new AchievementScenes(), config,
                com.openggf.data.RomImageCatalogue.build(config, root), java.util.Set.of(GameId.S2));
        var missing = pictures.request(GameId.S2);
        var result = missing.get(10, java.util.concurrent.TimeUnit.SECONDS);
        for (var goal : Achievement.values()) {
            assertNotNull(result.get(goal));
            assertSame(pictures.picture(GameId.S1, goal), pictures.picture(GameId.S2, goal));
        }
        assertSame(missing, pictures.request(GameId.S2));
    }

    @Test void keyboardTouchAndBackKeepTheOtherExtrasReachable(@TempDir Path root) {
        var config = SonicConfigurationService.createStandalone(root);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        var hub = new MasterTitleScreen(config);
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        hub.setTitleEntries(List.of("Extra"), (games, index) -> fail("Wrong row"));
        hub.setSetupGuideSession(new SetupGuideSession(false), -1);
        var previous = hub.extrasRowsForTest();
        try (var book = new LocalAchievements(root)) {
            hub.setAchievements(book, new AchievementScenes());
            assertEquals(UiMessages.text("achievements.title"), hub.extrasRowsForTest().get(1));
            hub.openExtrasRowForTest(1);
            hub.update(new InputHandler());
            var page = hub.achievementPageForTest();
            assertEquals(GameId.S1, page.game());
            press(hub, GLFW_KEY_LEFT);
            assertEquals(GameId.SCD, page.game());
            assertFalse(page.update(new TitleHubNavigation(), new MasterTitlePointer(95, 48, false, true, false, 0), 320));
            assertEquals(GameId.S2, page.game());
            assertEquals(Achievement.SHIELD, page.goal());
            press(hub, GLFW_KEY_UP);
            assertEquals(Achievement.BANK, page.goal());
            press(hub, GLFW_KEY_DOWN);
            assertEquals(Achievement.SHIELD, page.goal());
            assertFalse(page.update(new TitleHubNavigation(), new MasterTitlePointer(123, 119, false, true, false, 0), 320));
            assertEquals(Achievement.HUNDRED, page.goal());
            assertFalse(page.update(new TitleHubNavigation(), new MasterTitlePointer(195, 141, true, false, false, 0), 320));
            assertEquals(Achievement.FINISH, page.goal());
            assertEquals(GameId.S2, page.game());
            press(hub, GLFW_KEY_ESCAPE);
            assertNull(hub.achievementPageForTest());
            assertEquals(previous.subList(1, previous.size()), hub.extrasRowsForTest().subList(2, previous.size() + 1));
        }
    }
}
