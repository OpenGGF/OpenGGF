package com.openggf.game;

import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.platform.StorageLocations;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.PresentationOffscreenTestContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.*;
import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Scripted player actions on the actual menu, sharing a private library across launches. */
public final class WorkshopVisits {
    private final WorkshopPreview preview;
    private final CharacterLibrary library;
    private List<GamepadStateSource.DeviceState> pads = List.of();
    private final InputHandler input;
    private MenuCharacterWorkshop screen;

    public WorkshopVisits(Path home) throws IOException {
        library = new CharacterLibrary(StorageLocations.rootedAt(home));
        var config = SonicConfigurationService.createStandalone(home);
        config.setConfigValue(CONTROLLER_ENABLED, true);
        config.setConfigValue(CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(CONTROLLER_PLAYER2, "none");
        input = new InputHandler(InputBindingFactory.supplier(config), () -> pads);
        try (var rom = new Rom()) {
            assertTrue(rom.open(RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath()));
            preview = new WorkshopPreview(RomByteReader.fromRom(rom));
        }
        visit();
    }

    MenuCharacterWorkshop visit() {
        screen = new MenuCharacterWorkshop(preview, library);
        pad();
        tick(null);
        return screen;
    }

    public static void openExtras(com.openggf.LiveEngineScript live) {
        openExtras(live, GameId.S2);
    }

    public static void openExtras(com.openggf.LiveEngineScript live, GameId game) {
        var screen = live.engine().getMasterTitleScreen();
        live.inEngine(() -> {
            int index = screen.extrasRowsForTest().indexOf(com.openggf.i18n.UiMessages.text("workshop.title"));
            assertTrue(index >= 0, () -> "Workshop missing for " + game + " among " + screen.availableStockGames());
            screen.openExtrasRowForTest(index);
        });
        live.until("the workshop to claim input", 300, screen::acceptsContentDropLater);
        live.frames(5);
        int row = screen.availableStockGames().indexOf(game.code());
        assertTrue(row >= 0);
        for (int i = 0; i < row; i++) live.tap(GLFW_KEY_DOWN);
        live.tap(GLFW_KEY_ENTER);
        live.until("game preview", 3000, screen::acceptsContentDropLater);
        live.frames(5);
    }

    public static void join(com.openggf.LiveEngineScript live, GameId game) {
        var screen = live.engine().getMasterTitleScreen();
        live.inEngine(() -> {
            for (int i = 0; i < 4 && !game.code().equals(screen.getSelectedGameId()); i++) {
                screen.setSelectedIndexForTest(i);
            }
            assertEquals(game.code(), screen.getSelectedGameId());
        });
        live.tap(GLFW_KEY_DOWN);
        for (int i = 0; i < 4 && screen.focusedActionForTest() != TitleHubNavigation.Action.COOP; i++)
            live.tap(GLFW_KEY_RIGHT);
        assertEquals(TitleHubNavigation.Action.COOP, screen.focusedActionForTest());
        live.tap(GLFW_KEY_ENTER);
        if (screen.supportNoticeForTest() != null) live.tap(GLFW_KEY_ENTER);
        live.frames(5);
    }

    public static void captureJoin(com.openggf.LiveEngineScript live, Path file) {
        var screen = live.engine().getMasterTitleScreen();
        live.until("all join portraits", 3000, screen::joinPicturesReadyForTest);
        live.frames(2);
        live.picture(file);
    }

    public WorkshopParty duo() {
        visit();
        pick(3); // Sky
        var first = play().seats().getFirst();
        visit();
        pick(2); // Rose
        return new WorkshopParty(List.of(first, play().seats().getFirst()));
    }

    public WorkshopParty solo() {
        visit();
        pick(3);
        return play();
    }

    /** Optional local pictures and the ordinary regression test use exactly the same edits. */
    public WorkshopParty editAndSave(Path pictures, int... inks) throws Exception {
        visit();
        pick(3);
        recordChanges(pictures, inks);
        return play();
    }

    public WorkshopParty dressDuo(Path pictures) throws Exception {
        visit();
        pick(3);
        recordChanges(pictures, null);
        var first = play().seats().getFirst();
        visit();
        pick(2);
        recordChanges(null, null);
        return new WorkshopParty(List.of(first, play().seats().getFirst()));
    }

    private void recordChanges(Path pictures, int[] inks) throws Exception {
        if (pictures == null) change(null, null, inks);
        else {
            Files.createDirectories(pictures);
            try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                    PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
                var renderer = new TexturedQuadRenderer();
                var font = new MenuPixelFont();
                try {
                    renderer.init();
                    renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                    font.init(null, renderer);
                    glViewport(0, 0, 320, 224);
                    glEnable(GL_BLEND);
                    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                    change(font, pictures, inks);
                } finally { font.cleanup(); renderer.cleanup(); }
            }
        }
    }

    private void change(MenuPixelFont font, Path pictures, int[] inks) throws IOException {
        int frame = record(font, pictures, 0, 24);
        if (inks == null) {
            tap(190, 43);
            for (int row = 0; row < 4; row++) {
                tap(285, 87 + row * 24);
                if (row == 1 && screen.design().name().equals("Rose")) tap(285, 111);
                frame = record(font, pictures, frame, 20);
            }
        } else for (int i = 0; i < inks.length; i++) {
            tap(154 + i * 11, 86);
            for (int channel = 0; channel < 3; channel++) {
                int value = (inks[i] >> (6 - channel * 3)) & 7;
                tap(177 + 15 * value, 109 + channel * 24);
                frame = record(font, pictures, frame, 8);
            }
        }
        tap(48, 188);
        record(font, pictures, frame, 30);
    }

    private int record(MenuPixelFont font, Path output, int frame, int count) throws IOException {
        for (int i = 0; i < count; i++) {
            tick(null);
            if (font != null) {
                glClear(GL_COLOR_BUFFER_BIT);
                screen.render(font, 320);
                ScreenshotCapture.captureAndSavePNG(320, 224, output.resolve("%04d.png".formatted(frame++)));
            }
        }
        return frame;
    }

    private void pick(int row) {
        tap(246, 45);
        tap(160, 45 + 24 * row);
        tap(160, 45);
    }

    private WorkshopParty play() {
        tap(158, 187);
        assertTrue(screen.closed());
        assertNotNull(screen.launch());
        assertTrue(screen.launch().solo());
        return new WorkshopParty(List.of(WorkshopLaunch.read(screen.launch().seats().getFirst()).orElseThrow()));
    }

    void tap(int x, int y) {
        tick(new MasterTitlePointer(x, y, true, true, false, 0));
        tick(null);
    }

    void key(int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        tick(null);
        input.handleKeyEvent(key, GLFW_RELEASE);
        tick(null);
    }

    void type(String value) {
        input.handleKeyEvent(GLFW_KEY_LEFT_CONTROL, GLFW_PRESS);
        key(GLFW_KEY_A);
        input.handleKeyEvent(GLFW_KEY_LEFT_CONTROL, GLFW_RELEASE);
        tick(null);
        value.codePoints().forEach(code -> MenuInput.handleCharEvent(input, code));
        tick(null);
        key(GLFW_KEY_ENTER);
    }

    void press(int button) {
        pad(button);
        tick(null);
        pad();
        tick(null);
    }

    private void pad(int... buttons) {
        boolean[] values = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        for (int button : buttons) values[button] = true;
        pads = List.of(GamepadStateSource.DeviceState.connected(0, "Menu test pad", values, 0, 0));
    }

    private void tick(MasterTitlePointer pointer) {
        input.refreshLogicalSnapshot();
        if (!screen.closed()) screen.update(input, pointer, 320);
        input.update();
    }
}
