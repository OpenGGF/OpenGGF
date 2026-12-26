package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.StockMusicDomains;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ExampleModHarness;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.ModRuntime;
import com.openggf.mods.code.OwnedModSettings;
import com.openggf.mods.code.OwnedSceneFactory;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.mods.settings.GroupedSettingsSchema.Binding;
import com.openggf.mods.settings.GroupedSettingsSchema;
import com.openggf.mods.settings.ModSettingsCatalog;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Package the real example once. Drive both settings screens through the normal input path. */
class TestSitarHeroSettings {
    private static final int A = GLFW_GAMEPAD_BUTTON_A, B = GLFW_GAMEPAD_BUTTON_B;
    private static final int UP = GLFW_GAMEPAD_BUTTON_DPAD_UP, DOWN = GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
    private static final int LEFT = GLFW_GAMEPAD_BUTTON_DPAD_LEFT, RIGHT = GLFW_GAMEPAD_BUTTON_DPAD_RIGHT;
    private static final int LB = GLFW_GAMEPAD_BUTTON_LEFT_BUMPER;
    private static final String OWNER = "sitar-hero";
    private static final String FIRST = "settings.txt", SECOND = "settings-p2.txt";

    @TempDir static Path repository;
    @TempDir Path directory;
    private static ModDescriptor descriptor;
    private final ModSceneHost scene = new ModSceneHost();
    private final Display font = new Display();
    private ModRuntime runtime;
    private OwnedModSettings owner;
    private InputHandler input;
    private EngineSettingsScreen screen;
    private List<GamepadStateSource.DeviceState> devices = List.of();
    private long clock;

    @BeforeAll static void pack() throws Exception {
        ExampleModHarness.compile(Path.of("examples/sitar-hero"), repository);
        var entries = new DefaultModRepositoryScanner().scan(repository);
        var validated = new ModCatalogValidator(repository, ModInputLimits.production(),
                StockMusicDomains::containsSupported).validate(entries).entries();
        descriptor = assertInstanceOf(ModDescriptor.class, validated.getFirst());
        assertFalse(descriptor.hasErrors(), () -> descriptor.findings().toString());
        assertEquals(2, assertInstanceOf(GroupedSettingsSchema.class, descriptor.settings()).files().size(), () -> descriptor.findings().toString());
    }

    @BeforeEach void open() throws Exception {
        runtime = new ModClassLoaderFactory(getClass().getClassLoader()).create(
                new EffectiveModCatalog(List.of(descriptor)), Set.of(OWNER));
        runtime.installStorageRoot(directory);
        runtime.installFaultBoundary(new ModFaultBoundary(runtime.ownerDependencies(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), runtime::disableOwnersForProcess));
        assertTrue(runtime.settingsPages().isEmpty());
        runtime.newRegistrationPlan();
        assertTrue(runtime.registrationFailures().isEmpty(), () -> runtime.registrationFailures().toString());
        owner = runtime.settingsPages().getFirst();
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(CONTROLLER_ENABLED, true);
        config.setConfigValue(CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(CONTROLLER_PLAYER2, "none");
        input = new InputHandler(InputBindingFactory.supplier(config), () -> devices, () -> clock);
        screen = new EngineSettingsScreen(config, font, EngineSettingsScreen.Scope.MAIN,
                ModSettingsCatalog.fromRegistered(runtime.settingsPages()));
        pad();
    }

    @AfterEach void close() throws Exception {
        scene.close();
        if (runtime != null) runtime.close();
    }

    @Test void declarationsMatchTheInstalledSceneAndFollowRegistration() throws Exception {
        Class<?> settings = runtime.loadOwned(OWNER, "sitarhero.controls.ControlSettings");
        for (int player = 0; player <= 1; player++) {
            var model = settings.getConstructor(int.class).newInstance(player);
            var encoded = ((String) settings.getMethod("encode").invoke(model)).lines().toList();
            var file = assertInstanceOf(GroupedSettingsSchema.class, owner.schema()).files().get(player);
            assertEquals(encoded.getFirst(), file.header());
            for (var group : file.groups()) {
                assertFalse(owner.text(group.label()).startsWith("settings."));
                for (var row : group.rows()) {
                    assertFalse(owner.text(row.label()).startsWith("settings."), row.label());
                    assertTrue(encoded.contains(row.key() + "=" + row.initial()), row.key());
                    if (row.control() instanceof Binding binding) {
                        assertTrue(encoded.contains(binding.padKey() + "=" + binding.padInitial()), binding.padKey());
                    }
                }
            }
        }
        runtime.disableOwnersForProcess(Set.of(OWNER));
        assertTrue(ModSettingsCatalog.fromRegistered(runtime.settingsPages()).owners().isEmpty());
        assertTrue(owner.storage().list().isEmpty());
    }

    @Test void bothPlayersCanRemapEveryActionUsingOnlyOneController() throws Exception {
        enterMod();
        for (int player = 0; player < 2; player++) {
            String file = player == 0 ? FIRST : SECOND;
            for (int profile = 0; profile < 2; profile++) {
                press(A);
                int[] actions = profile == 0 ? new int[]{0,1,2,3,4,5,6,7,8,9} : new int[]{0,1,2,3,4,8,9};
                // Include every modal/navigation control, even the buttons for Back, details and clear.
                int[] buttons = {B, A, LB, GLFW_GAMEPAD_BUTTON_Y, GLFW_GAMEPAD_BUTTON_START,
                        DOWN, UP, GLFW_GAMEPAD_BUTTON_RIGHT_THUMB, LEFT, GLFW_GAMEPAD_BUTTON_BACK};
                for (int action : actions) {
                    press(A);
                    if (buttons[action] == DOWN) {
                        for (int i = 0; i < 32; i++) pad(DOWN);
                        pad();
                    } else press(buttons[action]);
                    press(DOWN);
                }
                press(B);
                press(A);
                String saved = owner.storage().read(file).orElseThrow();
                for (int action : actions) {
                    String entry = "p" + profile + "." + action + "=B,0," + buttons[action] + ",1";
                    assertTrue(saved.lines().anyMatch(entry::equals), () -> entry + "\n" + saved);
                }
                press(DOWN);
            }
            press(A); // Options
            press(RIGHT);
            press(DOWN);
            press(LEFT);
            press(DOWN);
            press(A);
            press(B);
            press(A);
            String saved = owner.storage().read(file).orElseThrow();
            assertTrue(saved.contains("input=5\ndisplay=-5\nlefty=true"), saved);
            Class<?> settings = runtime.loadOwned(OWNER, "sitarhero.controls.ControlSettings");
            var model = settings.getConstructor(int.class).newInstance(player);
            assertEquals(true, settings.getMethod("read", String.class).invoke(model, saved));
            var roundTrip = ((String) settings.getMethod("encode").invoke(model)).lines().toList();
            for (String line : saved.lines().toList()) assertTrue(roundTrip.contains(line), line);
            press(DOWN);
        }
        assertTrue(owner.storage().read(FIRST).orElseThrow().contains("k0.0=K,-1,65,1"));
        assertTrue(owner.storage().read(SECOND).orElseThrow().contains("k0.0=K,-1,74,1"));
    }

    @Test void captureFollowsTheNextInputAndKeepsPlayerAndDeviceSlotsSeparate() {
        enterMod();
        press(A);
        key(GLFW_KEY_ENTER);
        render(320);
        assertTrue(font.text.contains("Listening…"), font.text::toString);
        axis(1, GLFW_GAMEPAD_AXIS_RIGHT_Y, 0); // hot-plug establishes the baseline
        axis(1, GLFW_GAMEPAD_AXIS_RIGHT_Y, -.92f);
        pad();
        press(A);
        key(GLFW_KEY_Z);
        press(DOWN);
        press(LB);
        press(DOWN);
        press(A);
        pad(B);
        clock += 700_000_000L;
        pad(B);
        pad();
        press(DOWN);
        axis(0, GLFW_GAMEPAD_AXIS_RIGHT_X, .85f);
        axis(0, GLFW_GAMEPAD_AXIS_RIGHT_X, .85f, A);
        axis(0, GLFW_GAMEPAD_AXIS_RIGHT_X, .9f);
        pad();
        axis(0, GLFW_GAMEPAD_AXIS_LEFT_TRIGGER, .8f);
        pad();
        press(B);
        assertTrue(owner.storage().read(FIRST).isEmpty(), "nothing saved before confirmation");
        press(A);
        String saved = owner.storage().read(FIRST).orElseThrow();
        assertTrue(saved.contains("k0.0=K,-1,90,1\np0.0=A,1,3,-1"), saved);
        assertTrue(saved.contains("k0.1=K,-1,83,1\np0.1=B,0,-1,1"), saved);
        assertTrue(saved.contains("p0.2=B,0,5,1"), "holding B cancelled");
        assertTrue(saved.contains("p0.3=A,0,4,1"), "the held stick was ignored");
        assertTrue(owner.storage().read(SECOND).isEmpty());
    }

    @Test void inSceneMenuUsesTheSameBindingsWithNoDeviceSwitchOrKeyboardRequired() throws Exception {
        enterMod();
        press(A);
        press(A);
        press(GLFW_GAMEPAD_BUTTON_Y);
        press(B);
        press(A);
        var base = new Sonic2GameModule();
        var patch = runtime.newRegistrationPlan().registrations().stream().map(item -> item.patch())
                .filter(item -> item.baseGameId().equals(base.getGameCode())).findFirst().orElseThrow();
        var module = patch.apply(base, new PatchContext(rom -> fail("No ROM required to edit settings"),
                SonicConfigurationService.createStandalone(directory)));
        scene.open(module.getGameService(OwnedSceneFactory.class),
                new SceneServices(null, null, directory, null, () -> fail("game"), () -> fail("hub")), 400, 224);
        // No ROM library in this fixture. Skip the missing-media notice, then use the real title menu.
        assertTrue(scene.debugJump("title"));
        pad();
        press(UP);
        press(UP);
        press(A); // Settings on the title menu
        press(DOWN);
        press(A);
        press(B); // Tap to bind
        press(DOWN);
        press(A);
        pad(B);
        clock += 700_000_000L;
        pad();
        press(DOWN);
        press(LB);
        press(DOWN);
        press(A);
        axis(0, GLFW_GAMEPAD_AXIS_RIGHT_X, -.8f);
        pad();
        // Profile and player are themselves reachable from the controller in the scene.
        for (int row = 4; row < 14; row++) press(DOWN);
        press(A); // Switch to bongos
        press(DOWN);
        press(A); // Edit player 2
        for (int i = 0; i < 8; i++) press(UP); // Skip the hidden strum and whammy rows
        press(A);
        press(GLFW_GAMEPAD_BUTTON_START); // Kick
        press(B);
        String saved = owner.storage().read(FIRST).orElseThrow();
        assertTrue(saved.contains("p0.0=B,0,3,1"), saved);
        assertTrue(saved.contains("p0.1=B,0,1,1"), saved);
        assertTrue(saved.contains("p0.2=B,0,5,1"), saved);
        assertTrue(saved.contains("p0.3=B,0,-1,1"), saved);
        assertTrue(saved.contains("p0.4=A,0,2,-1"), saved);
        assertTrue(saved.contains("p1.4=B,0,0,1"), saved);
        String second = owner.storage().read(SECOND).orElseThrow();
        assertTrue(second.contains("p1.4=B,0,7,1"), second);
        assertTrue(second.contains("p0.4=B,1,0,1"), second);
        assertTrue(runtime.runtimeDisabledOwners().isEmpty());
    }

    @Test void discardAndResetCanBeReachedByControllerAndOnlyApplyToTheOpenGroup() {
        String start = "sitar-settings=1\ninput=13\nlefty=true\np0.0=B,0,1,1\nfuture=preserved\n";
        assertTrue(owner.storage().write(FIRST, start));
        enterMod();
        press(A);
        press(LB);
        press(B);
        press(DOWN);
        press(A); // discard
        assertEquals(start, owner.storage().read(FIRST).orElseThrow());
        press(A);
        press(UP);
        press(A);
        press(A); // restore frets
        press(B);
        press(A);
        String saved = owner.storage().read(FIRST).orElseThrow();
        assertTrue(saved.contains("p0.0=A,0,4,1"), saved);
        assertTrue(saved.contains("input=13\nlefty=true"), saved);
        assertTrue(saved.contains("future=preserved"), saved);
    }

    @Test void savingAModDoesNotCommitOrDiscardTheEngineDraft() {
        press(UP);
        press(RIGHT);
        press(DOWN);
        press(RIGHT); // change Sound in the engine draft
        press(UP);
        press(LEFT);
        press(LEFT);
        press(DOWN);
        press(A);
        press(A);
        press(LB);
        press(B);
        press(A); // save frets
        press(B);
        press(B); // leave engine settings
        render(320);
        assertTrue(font.text.contains("SAVE SETTINGS?"), font.text::toString);
        press(RIGHT);
        press(A); // discard Sound
        assertTrue(screen.consumeCloseRequested());
        assertFalse(screen.consumeApplied());
        assertTrue(owner.storage().read(FIRST).orElseThrow().contains("p0.0=B,0,-1,1"));
    }

    private void enterMod() {
        press(UP);
        press(LEFT);
        press(DOWN);
        render(320);
        assertTrue(font.text.contains("Mods"), font.text::toString);
        assertTrue(font.text.contains("Sitar Hero"), font.text::toString);
        press(A);
        render(400);
        assertTrue(font.text.stream().anyMatch(line -> line.contains("Frets")), font.text::toString);
    }

    private void render(int width) {
        font.text.clear();
        font.width = width;
        screen.render(width);
    }

    private void key(int code) {
        input.handleKeyEvent(code, GLFW_PRESS);
        frame();
        input.handleKeyEvent(code, GLFW_RELEASE);
        frame();
    }

    private void press(int button) { pad(button); pad(); }
    private void pad(int... buttons) { axis(0, 0, 0, buttons); }

    private void axis(int device, int axis, float value, int... buttons) {
        float[] axes = {0, 0, 0, 0, -1, -1};
        axes[axis] = value;
        boolean[] state = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        for (int button : buttons) state[button] = true;
        var active = GamepadStateSource.DeviceState.connected(device, "Xbox", state, axes);
        devices = device == 0 ? List.of(active) : List.of(
                GamepadStateSource.DeviceState.connected(0, "Xbox", new boolean[state.length], 0, 0), active);
        frame();
    }

    private void frame() {
        clock += 16_666_667L;
        input.refreshLogicalSnapshot();
        if (scene.isOpen()) scene.update(input);
        else screen.update(input);
        input.update();
    }

    private static final class Display extends PixelFont {
        final List<String> text = new ArrayList<>();
        int width;
        @Override public int measureWidth(String value, float scale) {
            return MenuPixelFont.textWidth(value, scale);
        }
        @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
            text.add(value);
            assertTrue(x >= 0 && x + measureWidth(value, scale) <= width && y >= 0 && y <= 216,
                    () -> value + " out of bounds at " + x + ", " + y + " on " + width);
        }
    }
}
