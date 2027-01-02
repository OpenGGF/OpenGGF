package com.openggf.game;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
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
    @Test void keyboardTouchAndBackKeepTheOtherExtrasReachable(@TempDir Path root) {
        var config = SonicConfigurationService.createStandalone(root);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        var hub = new MasterTitleScreen(config);
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        hub.setTitleEntries(List.of("Extra"), (games, index) -> fail("Wrong row"));
        hub.setSetupGuideSession(new SetupGuideSession(false), -1);
        var previous = hub.extrasRowsForTest();
        try (var book = new LocalAchievements(root)) {
            hub.setAchievements(book);
            assertEquals(UiMessages.text("achievements.title"), hub.extrasRowsForTest().get(1));
            hub.openExtrasRowForTest(1);
            hub.update(new InputHandler());
            var page = hub.achievementPageForTest();
            assertEquals(GameId.S1, page.game());
            press(hub, GLFW_KEY_LEFT);
            assertEquals(GameId.SCD, page.game());
            assertFalse(page.update(new TitleHubNavigation(), new MasterTitlePointer(95, 48, false, true, false, 0), 320));
            assertEquals(GameId.S2, page.game());
            press(hub, GLFW_KEY_ESCAPE);
            assertNull(hub.achievementPageForTest());
            assertEquals(previous.subList(1, previous.size()), hub.extrasRowsForTest().subList(2, previous.size() + 1));
        }
    }
}
