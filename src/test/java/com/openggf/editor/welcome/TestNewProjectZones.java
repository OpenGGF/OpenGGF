package com.openggf.editor.welcome;

import com.openggf.InputBindingFactory;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.data.Rom;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.editor.welcome.EditorStarterTemplates.Template;
import com.openggf.game.internal.StageReader;
import com.openggf.game.GameId;
import com.openggf.game.internal.StockActs;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.platform.image.PixelImage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/**
 * The zone on the New project page. With {@code -Dopenggf.survey.dir=...} it keeps pictures of the page in
 * every zone and at three sizes; they hold ROM art and are never committed.
 */
@Isolated
class TestNewProjectZones {
    private static final int[][] SIZES = {{320, 224}, {640, 448}, {1280, 720}};

    /** The page with a host that notes what it is asked for. */
    private static final class Desk {
        final List<String> made = new ArrayList<>();
        final InputHandler input;
        final boolean[] buttons = new boolean[15];
        List<String> listed;
        int marked;
        IntConsumer choose;
        final NewProjectScreen page;

        Desk(GameId game, StartingPointPictures pictures) {
            GamepadStateSource pad = () -> List.of(GamepadStateSource.DeviceState.connected(0, "Pad", buttons, new float[] {0, 0, 0, 0, -1, -1}));
            input = new InputHandler(InputBindingFactory.standaloneSupplier(), pad);
            page = new NewProjectScreen(game, pictures, (entries, selected, chosen) -> { listed = entries; marked = selected; choose = chosen; },
                    (id, look, template, name) -> made.add(id + " " + look.name() + " " + look.number() + " " + template), null);
        }

        String look() { return page.selectedLook().name() + " " + page.selectedLook().number(); }

        void key(int... keys) {
            for (int key : keys) {
                input.handleKeyEvent(key, GLFW_PRESS);
                frame();
                input.handleKeyEvent(key, GLFW_RELEASE);
                frame();
            }
        }

        void pad(int button) {
            buttons[button] = true;
            frame();
            buttons[button] = false;
            frame();
        }

        void frame() {
            input.refreshLogicalSnapshot();
            page.update(input, 320, 224);
            input.update();
        }
    }

    static final StartingPointPictures WITHOUT_ROM = new StartingPointPictures(new StageReader(game -> { throw new IOException("no ROM"); }));

    @Test
    void theZoneCanBeLeftAloneOrPickedWithKeysOrAPad() {
        var desk = new Desk(GameId.S2, WITHOUT_ROM);
        desk.key(GLFW_KEY_ENTER);
        assertEquals(List.of("S2 Emerald Hill 1 FLAT_GROUND"), desk.made, "without a word about zones a level has the first one's look");

        // Up from the first card: the name, then the zone.
        desk.key(GLFW_KEY_UP, GLFW_KEY_UP, GLFW_KEY_RIGHT);
        assertEquals("Chemical Plant 1", desk.look());
        desk.pad(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
        assertEquals("Aquatic Ruin 1", desk.look());
        desk.pad(GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
        desk.key(GLFW_KEY_LEFT, GLFW_KEY_LEFT);
        assertEquals("Death Egg 0", desk.look(), "the list goes round");

        desk.pad(GLFW_GAMEPAD_BUTTON_A);
        assertEquals(List.of("Emerald Hill", "Chemical Plant", "Aquatic Ruin", "Casino Night", "Hill Top", "Mystic Cave", "Oil Ocean", "Metropolis",
                "Sky Chase", "Wing Fortress", "Death Egg"), desk.listed, "a zone that looks the same in every act is there once");
        assertEquals(10, desk.marked);
        desk.choose.accept(4);
        assertEquals("Hill Top 1", desk.look());
        assertEquals(1, desk.made.size(), "nothing is made yet");

        // Each game remembers its own zone.
        desk.key(GLFW_KEY_E, GLFW_KEY_RIGHT);
        assertEquals("Angel Island 2", desk.look(), "acts that look different are there one by one");
        desk.key(GLFW_KEY_Q);
        assertEquals("Hill Top 1", desk.look());
    }

    @Test
    void aCopyCanBeMadeOfEveryActAndALookOnlyOfThoseThatHaveOne() {
        var desk = new Desk(GameId.S3K, WITHOUT_ROM);
        desk.key(GLFW_KEY_UP, GLFW_KEY_UP, GLFW_KEY_ENTER);
        var looks = desk.listed;
        assertFalse(looks.contains("Slot Machine"), "its picture is drawn by its own events");
        // To the last card, which is the copy, and back up to the zone.
        desk.key(GLFW_KEY_DOWN, GLFW_KEY_DOWN);
        while (desk.page.selectedTemplate() != Template.STOCK_COPY) desk.key(GLFW_KEY_DOWN);
        for (var template = desk.page.selectedTemplate(); template != Template.FLAT_GROUND; template = desk.page.selectedTemplate()) desk.key(GLFW_KEY_UP);
        desk.key(GLFW_KEY_UP, GLFW_KEY_UP, GLFW_KEY_RIGHT);
        assertEquals("Angel Island 2", desk.look());
        desk.key(GLFW_KEY_DOWN, GLFW_KEY_DOWN);
        while (desk.page.selectedTemplate() != Template.STOCK_COPY) desk.key(GLFW_KEY_DOWN);
        desk.key(GLFW_KEY_ENTER);
        assertEquals(List.of("S3K Angel Island 2 STOCK_COPY"), desk.made, "the zone stays when another card is picked");
    }

    @ParameterizedTest @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K"})
    void theCardsShowWhatEachStartingPointIsInTheZone(GameId game) throws Exception {
        File file = switch (game) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            default -> RomTestUtils.ensureSonic3kRomAvailable();
        };
        assumeTrue(file != null, "Needs the " + game + " ROM");
        String survey = System.getProperty("openggf.survey.dir");
        try (var rom = new Rom()) {
            assertTrue(rom.open(file.getAbsolutePath()));
            var pictures = new StartingPointPictures(new StageReader(id -> rom));
            var desk = new Desk(game, pictures);
            desk.key(GLFW_KEY_UP, GLFW_KEY_UP);
            var first = desk.page.selectedLook();
            // Somebody who runs through the zones does not have to wait for the pictures of each.
            long start = System.nanoTime();
            for (int i = 0; i < 6; i++) desk.key(GLFW_KEY_RIGHT);
            for (int i = 0; i < 6; i++) desk.key(GLFW_KEY_LEFT);
            assertTrue(System.nanoTime() - start < 1_000_000_000L, "the page waits for a picture");
            var looks = new ArrayList<StockActs.Act>();
            do {
                looks.add(desk.page.selectedLook());
                wait(desk, pictures, game);
                for (var template : EditorStarterTemplates.availableFor(game)) {
                    var shown = pictures.shown(game, desk.page.selectedLook(), template);
                    if (shown == null) continue; // A copy of a zone that has no look of its own there.
                    assertNotNull(shown.outcome(), desk.look() + " " + template);
                    assertEquals(shown.outcome() == EditorStarterTemplates.Outcome.IMPOSSIBLE, shown.picture() == null, desk.look() + " " + template);
                    assertEquals(template.note(shown.outcome()), desk.page.note(template));
                }
                var flat = pictures.shown(game, desk.page.selectedLook(), Template.FLAT_GROUND);
                var hills = pictures.shown(game, desk.page.selectedLook(), Template.HILLS);
                if (flat != null && hills != null && flat.picture() != null && hills.picture() != null)
                    assertFalse(same(flat.picture(), hills.picture()), desk.look() + " shows no hill");
                if (survey != null) draw(desk.page, Path.of(survey, "page"), "%s-%02d-%d".formatted(game.code(), desk.page.selectedLook().zone(), desk.page.selectedLook().act()),
                        looks.size() == 1 ? SIZES : new int[][] {{640, 448}});
                desk.key(GLFW_KEY_RIGHT);
            } while (survey != null ? !desk.page.selectedLook().equals(first) : looks.size() < 2);
        }
    }

    private static boolean same(PixelImage one, PixelImage other) {
        for (int y = 0; y < one.getHeight(); y++) for (int x = 0; x < one.getWidth(); x++) if (one.getRGB(x, y) != other.getRGB(x, y)) return false;
        return true;
    }

    private static void wait(Desk desk, StartingPointPictures pictures, GameId game) throws InterruptedException {
        long start = System.nanoTime();
        int quiet = 0;
        while (quiet < 3) {
            desk.frame();
            quiet = pictures.busy() ? 0 : quiet + 1;
            Thread.sleep(2);
            assertTrue(System.nanoTime() - start < 30_000_000_000L, "the pictures of " + desk.look() + " do not come");
        }
    }

    private static void draw(NewProjectScreen page, Path folder, String name, int[][] sizes) throws Exception {
        for (int[] size : sizes) try (var context = PresentationOffscreenTestContext.openConfigured(size[0], size[1],
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE); var renderer = new EditorProjectMenuRenderer()) {
            var menu = new EditorProjectMenu();
            menu.showCustom("New", page);
            glViewport(0, 0, size[0], size[1]);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glClear(GL_COLOR_BUFFER_BIT);
            int width = size[0] >= 640 ? 426 : 320;
            renderer.renderResponsive(menu, OrthoMatrix.ortho2D(0, width, 0, 224), width, size[0], size[1]);
            assertEquals(GL_NO_ERROR, glGetError(), name);
            ScreenshotCapture.savePNG(ScreenshotCapture.captureFramebuffer(size[0], size[1]), Files.createDirectories(folder).resolve(name + "-" + size[0] + "x" + size[1] + ".png"));
            page.close();
        }
    }
}
