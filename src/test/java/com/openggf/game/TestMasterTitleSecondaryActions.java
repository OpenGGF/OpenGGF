package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.ModManagerScreenHost;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.graphics.PixelFont;
import com.openggf.game.session.PatternWindowState;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModEligibility;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.ModType;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.mods.ModApiFixtures.CURRENT_API_RANGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class TestMasterTitleSecondaryActions {

    @TempDir
    Path tempDir;

    @Test
    void savedManagerApplyInvokesTitleReloadOnce() {
        MasterTitleScreen title = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        AtomicInteger reloads = new AtomicInteger();
        title.setModManagerApplyHandler(reloads::incrementAndGet);
        title.setModManagerScreenFactory(font -> new MasterTitleScreen.ModManagerView() {
            private boolean pending = true;
            @Override public void update(InputHandler input) { }
            @Override public void render() { }
            @Override public boolean consumeCloseRequested() { return false; }
            @Override public void suppressInputUntilNeutral() { }
            @Override public boolean consumeActivationRequested() {
                boolean result = pending;
                pending = false;
                return result;
            }
        });
        InputHandler input = new InputHandler();
        focusMods(title, input);
        input.setLogicalOverride(logical(0, InputActionMasks.ACTION_A));
        title.update(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        title.update(input);
        assertEquals(0, reloads.get(), "title reload waits until GameLoop finishes the frame");
        title.finishPendingModApply();
        title.finishPendingModApply();
        assertEquals(1, reloads.get());
    }

    @Test
    void levelsChosenInTheManagerStartOnceAfterTheFrame() {
        MasterTitleScreen title = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        var played = new java.util.ArrayList<String>();
        title.setModLevelsPlayHandler(played::add);
        title.setModManagerScreenFactory(font -> new MasterTitleScreen.ModManagerView() {
            private String request = "my-level";
            @Override public void update(InputHandler input) { }
            @Override public void render() { }
            @Override public boolean consumeCloseRequested() { return false; }
            @Override public void suppressInputUntilNeutral() { }
            @Override public String consumePlayRequest() {
                String id = request;
                request = null;
                return id;
            }
        });
        InputHandler input = new InputHandler();
        focusMods(title, input);
        input.setLogicalOverride(logical(0, InputActionMasks.ACTION_A));
        title.update(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        assertEquals(java.util.List.of(), played, "the title is still in use until the frame is finished");
        title.finishPendingModApply();
        title.finishPendingModApply();
        assertEquals(java.util.List.of("my-level"), played);
    }

    @Test
    void masterTitleConsumesFocusTransitionAndOpensThroughHandlerExactlyOnce() {
        MasterTitleScreen screen = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        AtomicInteger opened = new AtomicInteger();
        screen.setModManagerOpenHandler(opened::incrementAndGet);
        InputHandler input = new InputHandler();

        focusMods(screen, input);
        assertTrue(screen.isModsFocusedForTest());
        assertFalse(screen.isGameSelected(), "moving to the tabs must not launch the selected game");
        assertEquals(0, opened.get());

        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        screen.update(input);
        input.setLogicalOverride(logical(0, InputActionMasks.ACTION_A));
        screen.update(input);
        screen.update(input);

        assertEquals(1, opened.get());
        assertFalse(screen.isGameSelected());
    }

    @Test
    void leftRightOnTheTabsMovesBetweenTabsWithoutChangingGame() {
        MasterTitleScreen screen = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        InputHandler input = new InputHandler();

        focusMods(screen, input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        screen.update(input);
        input.setLogicalOverride(logical(AbstractPlayableSprite.INPUT_RIGHT, 0));
        screen.update(input);

        assertEquals("s2", screen.getSelectedGameId());
        assertFalse(screen.isModsFocusedForTest(), "right moved from Mods to Settings");
    }

    @Test
    void cleanRawMOpensModsButModifiedMDoesNot() {
        MasterTitleScreen screen = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        AtomicInteger opened = new AtomicInteger();
        screen.setModManagerOpenHandler(opened::incrementAndGet);
        InputHandler input = new InputHandler();

        input.handleKeyEvent(GLFW_KEY_LEFT_SHIFT, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_M, GLFW_PRESS);
        screen.update(input);
        assertEquals(0, opened.get());

        input.handleKeyEvent(GLFW_KEY_M, GLFW_RELEASE);
        input.handleKeyEvent(GLFW_KEY_LEFT_SHIFT, GLFW_RELEASE);
        input.update();
        screen.update(input);
        input.handleKeyEvent(GLFW_KEY_M, GLFW_PRESS);
        screen.update(input);
        screen.update(input);

        assertEquals(1, opened.get());
    }

    @Test
    void gameShortcutFiltersManagerWhileHeaderTabShowsAllMods() {
        MasterTitleScreen screen = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        screen.setSelectedIndexForTest(0);
        ModManagerScreen manager = managerScreen(new RecordingFont());
        screen.setModManagerScreenFactory(font -> new ModManagerScreenHost(manager));
        InputHandler input = new InputHandler();
        input.handleKeyEvent(GLFW_KEY_M, GLFW_PRESS);
        screen.update(input);
        // The selected card is Sonic 1; this fixture contains only a Sonic 2 mod.
        assertTrue(manager.rows().isEmpty());

        MasterTitleScreen header = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        header.setModManagerScreenFactory(font -> new ModManagerScreenHost(manager));
        InputHandler headerInput = new InputHandler();
        focusMods(header, headerInput);
        headerInput.setLogicalOverride(logical(0, InputActionMasks.ACTION_A));
        header.update(headerInput);
        assertEquals(1, manager.rows().size());
    }

    @Test
    void modsShortcutOnAModsOwnCardListsItsBaseGame() {
        // The fixture contains only a Sonic 2 mod.
        assertEquals(1, modsListedFrom(modCard("s2")), "the card's own mod stays in the list");
        assertEquals(0, modsListedFrom(modCard("s1")));
        assertEquals(1, modsListedFrom(modCard("any")), "a mod for every game lists all mods");
        assertEquals(1, modsListedFrom(new MasterTitleEntry.Standalone("own-game", "Own Game", false)));
    }

    @Test
    void modsShortcutOnTheAllCardsCardListsEveryMod() {
        List<MasterTitleEntry> cards = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            cards.add(new MasterTitleEntry.ModGame("mod-" + i, "Mod " + i, "s1", true, java.util.Set.of()));
        }
        MasterTitleScreen screen = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        screen.replaceEntries(cards);
        int last = screen.entriesForTest().size() - 1;
        assertTrue(screen.entriesForTest().get(last) instanceof MasterTitleEntry.Library);
        screen.setSelectedIndexForTest(last);
        assertEquals(1, modsListedOnShortcut(screen));
    }

    private static MasterTitleEntry modCard(String baseGame) {
        return new MasterTitleEntry.ModGame("card-mod", "Card Mod", baseGame, true, java.util.Set.of());
    }

    private int modsListedFrom(MasterTitleEntry card) {
        MasterTitleScreen screen = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        screen.replaceEntries(List.of(card));
        assertEquals(card.gameId(), screen.getSelectedGameId());
        return modsListedOnShortcut(screen);
    }

    private int modsListedOnShortcut(MasterTitleScreen screen) {
        ModManagerScreen manager = managerScreen(new RecordingFont());
        screen.setModManagerScreenFactory(font -> new ModManagerScreenHost(manager));
        InputHandler input = new InputHandler();
        input.handleKeyEvent(GLFW_KEY_M, GLFW_PRESS);
        screen.update(input);
        assertTrue(screen.isModManagerOpenForTest());
        return manager.rows().size();
    }

    @Test
    void modsShortcutWithNoGameShowsFullCatalog() {
        MasterTitleScreen screen = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        screen.replaceEntries(List.of());
        ModManagerScreen manager = managerScreen(new RecordingFont());
        screen.setModManagerScreenFactory(font -> new ModManagerScreenHost(manager));
        InputHandler input = new InputHandler();
        input.handleKeyEvent(GLFW_KEY_M, GLFW_PRESS);
        screen.update(input);
        assertTrue(screen.isModManagerOpenForTest());
        assertEquals(1, manager.rows().size());
    }

    @Test
    void keyboardAndGamepadUseTheSameLogicalDownAndAcceptPath() {
        SonicConfigurationService keyboardConfig = SonicConfigurationService.createStandalone(tempDir.resolve("keyboard"));
        MasterTitleScreen keyboardScreen = activeScreen(keyboardConfig);
        AtomicInteger keyboardOpened = new AtomicInteger();
        keyboardScreen.setModManagerOpenHandler(keyboardOpened::incrementAndGet);
        InputHandler keyboard = new InputHandler(InputBindingFactory.supplier(keyboardConfig));

        TestMasterTitleHub.press(keyboardScreen, org.lwjgl.glfw.GLFW.GLFW_KEY_UP);
        TestMasterTitleHub.press(keyboardScreen, org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);

        SonicConfigurationService gamepadConfig = SonicConfigurationService.createStandalone(tempDir.resolve("gamepad"));
        gamepadConfig.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        gamepadConfig.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        gamepadConfig.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        MasterTitleScreen gamepadScreen = activeScreen(gamepadConfig);
        AtomicInteger gamepadOpened = new AtomicInteger();
        gamepadScreen.setModManagerOpenHandler(gamepadOpened::incrementAndGet);
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        InputHandler gamepad = new InputHandler(InputBindingFactory.supplier(gamepadConfig), source);

        source.setButtons(GLFW_GAMEPAD_BUTTON_DPAD_UP);
        gamepad.refreshLogicalSnapshot();
        gamepadScreen.update(gamepad);
        source.setButtons(); gamepad.refreshLogicalSnapshot(); gamepadScreen.update(gamepad);
        source.setButtons(GLFW_GAMEPAD_BUTTON_A); gamepad.refreshLogicalSnapshot(); gamepadScreen.update(gamepad);

        assertEquals(1, keyboardOpened.get());
        assertEquals(1, gamepadOpened.get());
        assertTrue(keyboardScreen.isModsFocusedForTest());
        assertTrue(gamepadScreen.isModsFocusedForTest());
    }

    @Test
    void titleOwnsManagerLifecycleAndSuppressesOpeningAcceptUntilNeutral() {
        MasterTitleScreen title = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        RecordingFont managerFont = new RecordingFont();
        ModManagerScreen manager = managerScreen(managerFont);
        AtomicInteger factoryCalls = new AtomicInteger();
        title.setModManagerScreenFactory(font -> {
            factoryCalls.incrementAndGet();
            return new ModManagerScreenHost(manager);
        });
        InputHandler input = new InputHandler();

        focusMods(title, input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        LogicalInputSnapshot accept = logical(0, InputActionMasks.ACTION_A);
        input.setLogicalOverride(accept);
        title.update(input);

        assertTrue(title.isModManagerOpenForTest());
        assertEquals(1, factoryCalls.get());
        title.update(input);
        assertFalse(manager.pendingState().entries().getFirst().enabled(),
                "the accept that opened the manager must not toggle its first row");

        title.draw();
        assertTrue(managerFont.drawn.contains("MOD MANAGER"),
                "open manager rendering must replace the title presentation");

        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        input.setLogicalOverride(logical(AbstractPlayableSprite.INPUT_RIGHT, 0));
        title.update(input);
        assertEquals("s2", title.getSelectedGameId(),
                "manager input must not leak into stock game navigation");

        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        input.setLogicalOverride(logical(0, InputActionMasks.ACTION_C));
        title.update(input);
        assertTrue(title.isModManagerOpenForTest(), "Back returns from visible actions to the mod list");
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        input.setLogicalOverride(logical(0, InputActionMasks.ACTION_C));
        title.update(input);
        assertFalse(title.isModManagerOpenForTest());
        assertFalse(title.isGameSelected());
    }

    @Test
    void discoverOpensTheTitleRomLocatorAndReturnsToTheSameListingAndDraft() {
        var config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        config.setConfigValue(SonicConfiguration.SONIC_2_ROM, tempDir.toString());
        var title = activeScreen(config);
        title.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, false);
        var font = new RecordingFont();
        var manager = managerScreen(font, tempDir.resolve("mods"), Set.of(Path.of("pack-title.jar")));
        title.setModManagerScreenFactory(ignored -> new ModManagerScreenHost(manager));
        title.openModManager();
        var pad = new FakeGamepadStateSource();
        var input = new InputHandler(InputBindingFactory.supplier(config), pad);
        input.refreshLogicalSnapshot();
        title.update(input);
        // Change the draft, then open Actions, wrap past Apply to Discover, read the listing and locate.
        for (int button : new int[]{GLFW_GAMEPAD_BUTTON_A, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT,
                GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_DPAD_LEFT, GLFW_GAMEPAD_BUTTON_A,
                GLFW_GAMEPAD_BUTTON_A, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_A}) {
            pad.setButtons(button);
            input.refreshLogicalSnapshot();
            title.update(input);
            pad.setButtons();
            input.update();
            input.refreshLogicalSnapshot();
            title.update(input);
        }
        assertTrue(title.isRomLocatorOpenForTest());
        assertTrue(manager.pendingState().entries().getFirst().enabled());
        var draft = manager.pendingState();
        TestMasterTitleHub.press(title, GLFW_KEY_ESCAPE);
        assertFalse(title.isRomLocatorOpenForTest());
        assertTrue(title.isModManagerOpenForTest());
        title.draw();
        assertTrue(font.drawn.containsAll(List.of("Title Pack", "S2 ROM missing", "Show in Mods", "Locate ROM")));
        assertEquals(draft, manager.pendingState());
        assertFalse(Files.exists(tempDir.resolve("mods/modstate.json")));
    }

    @Test
    void managerSaveFailureRemainsOpenAndRendersBannerThroughTitleLifecycle() throws Exception {
        MasterTitleScreen title = activeScreen(SonicConfigurationService.createStandalone(tempDir));
        RecordingFont managerFont = new RecordingFont();
        Path invalidRoot = tempDir.resolve("occupied");
        Files.writeString(invalidRoot, "not a directory");
        ModManagerScreen manager = managerScreen(managerFont, invalidRoot);
        title.setModManagerScreenFactory(font -> new ModManagerScreenHost(manager));
        InputHandler input = new InputHandler();

        focusMods(title, input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        input.setLogicalOverride(logical(0, InputActionMasks.ACTION_A));
        title.update(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        input.setLogicalOverride(logical(AbstractPlayableSprite.INPUT_RIGHT, 0)); // Actions.
        title.update(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        input.setLogicalOverride(logical(AbstractPlayableSprite.INPUT_LEFT, 0)); // Apply.
        title.update(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        title.update(input);
        input.setLogicalOverride(logical(0, InputActionMasks.ACTION_A));
        title.update(input);

        assertTrue(title.isModManagerOpenForTest());
        title.draw();
        assertTrue(managerFont.drawn.stream().anyMatch(line -> line.startsWith("Save failed:")));
    }

    /** Mods is the first engine-wide tab, one row above the game card. */
    private static void focusMods(MasterTitleScreen screen, InputHandler input) {
        input.setLogicalOverride(logical(AbstractPlayableSprite.INPUT_UP, 0));
        screen.update(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral()); screen.update(input);
    }

    private static LogicalInputSnapshot logical(int direction, int action) {
        return LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, action, action, false, false),
                PlayerInputState.neutral());
    }

    private static MasterTitleScreen activeScreen(SonicConfigurationService config) {
        MasterTitleScreen screen = new MasterTitleScreen(config);
        screen.setStateForTest(MasterTitleScreen.State.ACTIVE);
        screen.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
        return screen;
    }

    private ModManagerScreen managerScreen(PixelFont font) {
        return managerScreen(font, tempDir.resolve("mods"));
    }

    private ModManagerScreen managerScreen(PixelFont font, Path root) {
        return managerScreen(font, root, Set.of());
    }

    private ModManagerScreen managerScreen(PixelFont font, Path root, Set<Path> bundled) {
        ModManifest manifest = new ModManifest(1, "pack-title", "Title Pack",
                SemanticVersion.parse("1.0.0"), List.of("Alice"), "Title lifecycle fixture",
                VersionRange.parse(CURRENT_API_RANGE), ModType.PATCH, "s2", null,
                List.<ModDependency>of(), Map.of(), Map.of(), null, OptionalInt.empty());
        ModDescriptor descriptor = new ModDescriptor(Path.of("pack-title.jar"), manifest,
                "a".repeat(64), false, List.of());
        ModCatalog catalog = new ModCatalog(List.of(descriptor), EffectiveModCatalog.EMPTY,
                Map.of("pack-title", new ModEligibility("pack-title", ModEligibility.Status.DISABLED,
                        List.of(new ModEligibility.Reason("DISABLED", "Disabled", List.of())))));
        ModState state = new ModState(ModState.CURRENT_FORMAT_VERSION,
                List.of(new ModState.Entry("pack-title", false, 0)));
        PendingModStateEditor editor = new PendingModStateEditor(state, catalog.scanned(),
                new ModStateStore(root.toAbsolutePath().normalize()));
        return new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(),
                ModManagerScreenHost.textSink(font), PatternWindowState.EMPTY, bundled);
    }

    private static final class RecordingFont extends PixelFont {
        private final List<String> drawn = new ArrayList<>();

        @Override
        public void beginMegaBatch() { }

        @Override
        public void endMegaBatch() { }

        @Override
        public void drawText(String text, int x, int y, float scale,
                             float r, float g, float b, float a) {
            drawn.add(text);
        }
    }

    private static final class FakeGamepadStateSource implements GamepadStateSource {
        private final List<DeviceState> devices = new ArrayList<>();

        void setButtons(int... pressedButtons) {
            boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
            for (int button : pressedButtons) {
                buttons[button] = true;
            }
            devices.clear();
            devices.add(DeviceState.connected(0, "pad", buttons, 0f, 0f));
        }

        @Override
        public List<DeviceState> pollDevices() {
            return List.copyOf(devices);
        }
    }
}
