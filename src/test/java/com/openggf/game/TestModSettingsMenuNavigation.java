package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.settings.ModSettingsCatalog;
import com.openggf.mods.settings.ModSettingsSchema;
import com.openggf.mods.settings.ModSettingsSchemaParser;
import com.openggf.mods.settings.ModSettingsStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Controller-driven end-to-end behaviour tests for ordinary mod settings wired through
 * {@link MasterTitleScreen} and {@link EngineSettingsScreen}.
 */
class TestModSettingsMenuNavigation {
    @TempDir Path directory;

    private static final String SCHEMA_YAML = """
            formatVersion: 1
            settings:
              - id: high-jump
                type: switch
                label: High jump
                help: Gives Sonic a higher jump impulse.
                applies: live
                default: false
              - id: sky-theme
                type: choice
                label: Scene palette
                help: Changes the scene sky and ground palette.
                applies: load
                default: azure
                choices:
                  - id: azure
                    label: Azure meadow
                  - id: sunset
                    label: Sunset gold
                  - id: twilight
                    label: Twilight indigo
              - id: ring-count
                type: slider
                label: Rings per wave
                help: How many rings spawn in each wave.
                applies: launch
                default: 6
                min: 3
                max: 12
                step: 1
            """;

    @Test
    void unconfiguredModsLeaveEngineSettingsWithoutAModsTab() {
        var config = SonicConfigurationService.createStandalone(directory.resolve("config"));
        RecordingFont font = new RecordingFont();
        EngineSettingsScreen screen = new EngineSettingsScreen(config, font,
                EngineSettingsScreen.Scope.MAIN, ModSettingsHost.EMPTY);
        screen.render(320);
        List<String> texts = font.texts();
        assertFalse(texts.contains("Mods"), "no Mods tab when no enabled mod declares settings: " + texts);
    }

    @Test
    void controllerNavigatesMasterTitleToModSettingsEditsSavesPersistsAndResets() throws Exception {
        Path saveRoot = directory.resolve("saves");
        ModSettingsSchema schema = parseSchema();
        ModSettingsCatalog catalog = ModSettingsCatalog.of(List.of(
                new ModSettingsCatalog.OwnerEntry("alpha-mod", "Alpha Mod",
                        "First configurable mod.", schema, ModMessageCatalog.none("alpha-mod"),
                        ModSettingsStore.forOwner(saveRoot, "alpha-mod")),
                new ModSettingsCatalog.OwnerEntry("beta-mod", "Beta Mod",
                        "Second configurable mod with identical keys.", schema, ModMessageCatalog.none("beta-mod"),
                        ModSettingsStore.forOwner(saveRoot, "beta-mod"))));

        // Reachable from MasterTitleScreen via controller D-Pad + A on SETTINGS tab.
        var config = SonicConfigurationService.createStandalone(directory.resolve("config"));
        config.setConfigValue(TEST_MODE_ENABLED, false);
        config.setConfigValue(CONTROLLER_ENABLED, true);
        config.setConfigValue(CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(CONTROLLER_PLAYER2, "none");

        MasterTitleScreen hub = new MasterTitleScreen(config);
        hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
        for (MasterTitleScreen.GameEntry game : MasterTitleScreen.GameEntry.values()) {
            hub.setRomAvailableForTest(game, true);
        }
        hub.setModSettingsHostSupplier(() -> catalog);

        PadDriver pad = new PadDriver(config);
        // Card -> Up to tabs -> Right to SETTINGS -> A opens EngineSettingsScreen.
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_UP);
        assertEquals(TitleHubNavigation.Zone.TABS, hub.hubZoneForTest());
        if (hub.focusedTabForTest() != TitleHubNavigation.Tab.SETTINGS) {
            pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        }
        assertEquals(TitleHubNavigation.Tab.SETTINGS, hub.focusedTabForTest());
        pad.press(hub, GLFW_GAMEPAD_BUTTON_A);
        // Up to Settings tabs -> Left wraps to Mods tab -> Down selects Alpha Mod -> A opens ModSettingsScreen.
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_UP);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_A);
        // Toggle high-jump -> Down to sky-theme -> Right to sunset -> Down to ring-count -> Right twice (6 -> 8).
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        // Back -> Save prompt (Save is default choice 0) -> A saves and returns to Mods tab.
        pad.press(hub, GLFW_GAMEPAD_BUTTON_B);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_A);

        // Verify Alpha Mod persisted to owner-scoped storage while Beta Mod stayed at defaults.
        ModSettingsStore.LoadResult alphaSaved = ModSettingsStore.forOwner(saveRoot, "alpha-mod").load(schema);
        ModSettingsStore.LoadResult betaSaved = ModSettingsStore.forOwner(saveRoot, "beta-mod").load(schema);
        assertEquals(ModSettingsStore.LoadStatus.LOADED, alphaSaved.status());
        assertTrue(alphaSaved.values().checkbox("high-jump"));
        assertEquals("sunset", alphaSaved.values().choice("sky-theme"));
        assertEquals(8, alphaSaved.values().integer("ring-count"));

        assertEquals(ModSettingsStore.LoadStatus.DEFAULT, betaSaved.status());
        assertFalse(betaSaved.values().checkbox("high-jump"));
        assertEquals("azure", betaSaved.values().choice("sky-theme"));
        assertEquals(6, betaSaved.values().integer("ring-count"));

        // Still on Mods tab: Down to Beta Mod -> A opens Beta Mod -> set sky-theme to twilight -> Save.
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_A);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // azure -> twilight
        pad.press(hub, GLFW_GAMEPAD_BUTTON_B);
        pad.press(hub, GLFW_GAMEPAD_BUTTON_A);

        ModSettingsStore.LoadResult betaAfter = ModSettingsStore.forOwner(saveRoot, "beta-mod").load(schema);
        assertEquals("twilight", betaAfter.values().choice("sky-theme"));
        assertEquals("sunset", ModSettingsStore.forOwner(saveRoot, "alpha-mod").load(schema).values().choice("sky-theme"));
    }

    @Test
    void modSettingsScreenShowsTimingSupportsCancelKeepEditingResetDetailsAndBounds() throws Exception {
        Path saveRoot = directory.resolve("saves-ui");
        ModSettingsSchema schema = parseSchema();
        ModSettingsCatalog catalog = ModSettingsCatalog.of(List.of(
                new ModSettingsCatalog.OwnerEntry("alpha-mod", "Alpha Mod",
                        "Configurable example.", schema, ModMessageCatalog.none("alpha-mod"),
                        ModSettingsStore.forOwner(saveRoot, "alpha-mod"))));

        SettingsFixture f = new SettingsFixture(directory.resolve("cfg-ui"), catalog);
        f.openModsTab();
        List<String> modsTexts = f.texts(320);
        assertTrue(modsTexts.contains("Mods"), modsTexts::toString);
        assertTrue(modsTexts.contains("Alpha Mod"), modsTexts::toString);
        assertTrue(modsTexts.contains("3 settings"), modsTexts::toString);
        f.assertTextBounds(320);
        f.assertTextBounds(400);

        // Open Alpha Mod settings editor.
        f.press(GLFW_KEY_ENTER);
        List<String> editorTexts = f.texts(320);
        assertTrue(editorTexts.contains("High jump"), editorTexts::toString);
        assertTrue(editorTexts.contains("Applies immediately after saving."), editorTexts::toString);
        f.assertTextBounds(320);
        f.assertTextBounds(400);

        // Move to choice row and verify LOAD timing + Details screen + choice picker.
        f.press(GLFW_KEY_DOWN);
        assertTrue(f.texts(320).contains("Applies when the scene or act next loads."));
        f.press(GLFW_KEY_F1);
        List<String> detailTexts = f.texts(320);
        assertTrue(detailTexts.contains("Azure meadow"), detailTexts::toString);
        assertTrue(detailTexts.contains("sky-theme"), detailTexts::toString);
        f.press(GLFW_KEY_ESCAPE); // close Details

        f.press(GLFW_KEY_ENTER); // open choice picker
        f.press(GLFW_KEY_DOWN);  // Sunset gold
        f.press(GLFW_KEY_ENTER); // select Sunset gold
        assertTrue(f.texts(320).contains("Sunset gold"));

        // Move to slider row and verify LAUNCH timing + upper clamping.
        f.press(GLFW_KEY_DOWN);
        assertTrue(f.texts(320).contains("Applies when you next start a game."));
        f.press(GLFW_KEY_RIGHT, 20); // clamped to 12
        assertTrue(f.texts(320).contains("12"));
        f.assertTextBounds(320);
        f.assertTextBounds(400);

        // Back -> Keep editing retains draft.
        f.press(GLFW_KEY_ESCAPE);
        assertTrue(f.texts(320).contains("SAVE SETTINGS?"));
        f.press(GLFW_KEY_RIGHT, 2); // Keep editing
        f.press(GLFW_KEY_ENTER);
        assertTrue(f.texts(320).contains("12"));

        // Back -> Discard leaves storage untouched.
        f.press(GLFW_KEY_ESCAPE);
        f.press(GLFW_KEY_RIGHT); // Discard
        f.press(GLFW_KEY_ENTER);
        assertEquals(ModSettingsStore.LoadStatus.DEFAULT,
                ModSettingsStore.forOwner(saveRoot, "alpha-mod").load(schema).status());

        // Reopen, edit and Save, then reopen and Reset defaults -> Save.
        f.press(GLFW_KEY_ENTER);
        f.press(GLFW_KEY_RIGHT); // high-jump -> On
        f.press(GLFW_KEY_ESCAPE);
        f.press(GLFW_KEY_ENTER); // Save
        assertTrue(ModSettingsStore.forOwner(saveRoot, "alpha-mod").load(schema).values().checkbox("high-jump"));

        f.press(GLFW_KEY_ENTER); // reopen Alpha Mod
        f.press(GLFW_KEY_DOWN, 3); // focus RESET DEFAULTS
        f.press(GLFW_KEY_ENTER); // open reset confirmation (Cancel focused by default)
        assertTrue(f.texts(320).contains("RESET MOD SETTINGS?"));
        f.press(GLFW_KEY_LEFT);  // focus Reset defaults
        f.press(GLFW_KEY_ENTER); // confirm reset in draft
        f.press(GLFW_KEY_ESCAPE); // Back -> Save prompt
        f.press(GLFW_KEY_ENTER);  // Save reset defaults
        assertFalse(ModSettingsStore.forOwner(saveRoot, "alpha-mod").load(schema).values().checkbox("high-jump"));
    }

    @Test
    void malformedSavedFileShowsRecoveryNoticeAndCanBeRepairedOrCancelled() throws Exception {
        Path saveRoot = directory.resolve("saves-corrupt");
        Path settingsFile = saveRoot.resolve("mods/alpha-mod/settings.txt");
        Files.createDirectories(settingsFile.getParent());
        String corrupt = "formatVersion=999\nbroken=yes\n";
        Files.writeString(settingsFile, corrupt, StandardCharsets.UTF_8);

        ModSettingsSchema schema = parseSchema();
        ModSettingsCatalog catalog = ModSettingsCatalog.of(List.of(
                new ModSettingsCatalog.OwnerEntry("alpha-mod", "Alpha Mod",
                        "Configurable example.", schema, ModMessageCatalog.none("alpha-mod"),
                        ModSettingsStore.forOwner(saveRoot, "alpha-mod"))));

        SettingsFixture f = new SettingsFixture(directory.resolve("cfg-corrupt"), catalog);
        f.openModsTab();
        assertTrue(f.texts(320).contains("RESET"), "Mods tab flags recovered file");

        // Opening and backing out without saving leaves the malformed file untouched.
        f.press(GLFW_KEY_ENTER);
        List<String> editorTexts = f.texts(320);
        assertTrue(editorTexts.contains("SAVE TO REPAIR"), editorTexts::toString);
        f.press(GLFW_KEY_ESCAPE);
        assertEquals(corrupt, Files.readString(settingsFile, StandardCharsets.UTF_8));

        // Reopening, moving Up to SAVE TO REPAIR and pressing Enter repairs the file cleanly.
        f.press(GLFW_KEY_ENTER);
        f.press(GLFW_KEY_UP);    // focus SAVE TO REPAIR
        f.press(GLFW_KEY_ENTER); // save repaired file
        ModSettingsStore.LoadResult repaired = ModSettingsStore.forOwner(saveRoot, "alpha-mod").load(schema);
        assertEquals(ModSettingsStore.LoadStatus.LOADED, repaired.status());
        assertEquals(schema.defaults(), repaired.values());
    }

    @Test
    void liveModOptionsDescribeWhenThePausedGameSeesTheChange() throws Exception {
        var catalog = ModSettingsCatalog.of(List.of(new ModSettingsCatalog.OwnerEntry(
                "hello-scene", "Hello Scene", "Configurable example.", parseSchema(), ModMessageCatalog.none("hello-scene"),
                ModSettingsStore.forOwner(directory, "hello-scene"))));
        var f = new SettingsFixture(directory.resolve("cfg"), catalog);
        f.openModsTab();
        f.press(GLFW_KEY_ENTER);
        assertTrue(f.texts(320).contains(UiMessages.text("settings.mods.applies_live")));
        f.press(GLFW_KEY_ESCAPE);
        f.screen.setPausedGame(key -> false);
        f.press(GLFW_KEY_ENTER);
        var paused = f.texts(320);
        assertTrue(paused.contains(UiMessages.text("settings.mods.applies_live_paused")), paused::toString);
        assertFalse(paused.contains(UiMessages.text("settings.mods.applies_live")));
    }

    @Test
    void translatedModSettingsAndSavePromptFitTheSmallestDesktopWindow() throws Exception {
        var schema = parseSchema();
        Path saveRoot = directory.resolve("translated");
        Path settings = saveRoot.resolve("mods/hello-scene/settings.txt");
        Files.createDirectories(settings.getParent());
        Files.writeString(settings, "formatVersion=999\n");
        var catalog = ModSettingsCatalog.of(List.of(new ModSettingsCatalog.OwnerEntry(
                "hello-scene", "Hello Scene", "Configurable example.", schema, ModMessageCatalog.none("hello-scene"),
                ModSettingsStore.forOwner(saveRoot, "hello-scene"))));
        String previous = UiMessages.locale().toLanguageTag();
        try {
            assertAll(UiMessages.languages().stream().map(language -> () -> {
                UiMessages.selectLanguage(language.tag());
                var f = new SettingsFixture(directory.resolve("cfg-" + language.tag()), catalog);
                f.openModsTab();
                f.assertTextBounds(320);
                assertTrue(f.font.texts().contains(UiMessages.text("settings.mods.recovered_caps")), language.tag());
                f.press(GLFW_KEY_ENTER);
                f.assertTextBounds(320);
                for (String id : List.of("settings.mods.reset_defaults_caps", "settings.mods.repair_caps")) {
                    assertTrue(f.font.texts().contains(UiMessages.text(id)), language.tag() + " " + id);
                }
                f.press(GLFW_KEY_ENTER);
                f.assertTextBounds(320);
                Line reset = f.font.lines.stream()
                        .filter(line -> line.text().equals(UiMessages.text("settings.mods.reset_defaults_caps")))
                        .findFirst().orElseThrow();
                Line changed = f.font.lines.stream()
                        .filter(line -> line.x() == 18 && line.y() == reset.y())
                        .findFirst().orElseThrow();
                int right = changed.x() + f.font.measureWidth(changed.text(), changed.scale());
                assertTrue(right <= reset.x() - 7, language.tag() + " changed text ends at " + right
                        + " but the reset button starts at " + (reset.x() - 7));
                f.press(GLFW_KEY_ESCAPE);
                f.assertTextBounds(320);
                for (String id : List.of("settings.screen.save", "settings.screen.discard", "settings.screen.keep_editing")) {
                    assertTrue(f.font.texts().contains(UiMessages.text(id)), language.tag() + " " + id);
                }
            }));
        } finally {
            UiMessages.selectLanguage(previous);
        }
    }

    private static ModSettingsSchema parseSchema() throws Exception {
        return new ModSettingsSchemaParser().parse(SCHEMA_YAML.getBytes(StandardCharsets.UTF_8));
    }

    private static final class PadDriver {
        private final InputHandler input;
        private List<GamepadStateSource.DeviceState> pads = List.of();

        PadDriver(SonicConfigurationService config) {
            this.input = new InputHandler(InputBindingFactory.supplier(config), () -> pads);
            release();
        }

        void press(MasterTitleScreen screen, int button) {
            hold(button);
            tick(screen);
            release();
            tick(screen);
        }

        private void hold(int button) {
            boolean[] state = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
            state[button] = true;
            pads = List.of(GamepadStateSource.DeviceState.connected(0, "Test pad", state, 0, 0));
        }

        private void release() {
            pads = List.of(GamepadStateSource.DeviceState.connected(
                    0, "Test pad", new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1], 0, 0));
        }

        private void tick(MasterTitleScreen screen) {
            input.refreshLogicalSnapshot();
            screen.update(input);
            input.update();
        }
    }

    private static final class SettingsFixture {
        final SonicConfigurationService config;
        final RecordingFont font = new RecordingFont();
        final EngineSettingsScreen screen;
        final InputHandler input;

        SettingsFixture(Path configDir, ModSettingsHost host) {
            config = SonicConfigurationService.createStandalone(configDir);
            screen = new EngineSettingsScreen(config, font, EngineSettingsScreen.Scope.MAIN, host);
            input = new InputHandler(InputBindingFactory.supplier(config), List::of);
            frame();
        }

        void openModsTab() {
            press(GLFW_KEY_UP);   // focus tabs
            press(GLFW_KEY_LEFT); // wrap from Display to Mods
            press(GLFW_KEY_DOWN); // focus first mod row
        }

        void press(int key) { press(key, 1); }

        void press(int key, int times) {
            for (int i = 0; i < times; i++) {
                input.handleKeyEvent(key, GLFW_PRESS);
                frame();
                input.handleKeyEvent(key, GLFW_RELEASE);
                frame();
            }
        }

        void frame() {
            input.refreshLogicalSnapshot();
            screen.update(input);
            input.update();
        }

        List<String> texts(int width) {
            font.lines.clear();
            screen.render(width);
            return font.texts();
        }

        void assertTextBounds(int width) {
            font.lines.clear();
            screen.render(width);
            for (Line line : font.lines) {
                assertTrue(line.x >= 0 && line.y >= 0, () -> UiMessages.locale() + " at " + line);
                assertTrue(line.x + font.measureWidth(line.text, line.scale) <= width,
                        () -> UiMessages.locale() + " text overflows " + width + ": " + line);
                assertTrue(line.y + (line.scale < 1 ? 8 : 10) <= 224, line.text);
                assertTrue(line.scale == MenuStyle.COMPACT || line.scale == 1, "Only native font sizes: " + line);
            }
        }
    }

    private record Line(String text, int x, int y, float scale) { }

    private static final class RecordingFont extends PixelFont {
        final List<Line> lines = new ArrayList<>();

        @Override public int measureWidth(String text, float scale) {
            return MenuPixelFont.textWidth(text, scale);
        }

        @Override public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
            lines.add(new Line(text, x, y, scale));
        }

        List<String> texts() {
            return lines.stream().map(Line::text).toList();
        }
    }
}
