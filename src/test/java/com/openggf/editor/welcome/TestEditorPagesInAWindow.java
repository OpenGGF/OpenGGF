package com.openggf.editor.welcome;

import com.openggf.DisplayViewport;
import com.openggf.control.InputHandler;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.session.EngineServices;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformRuntime;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * The pages behind the File menu at the sizes a desktop window has, placed in the window as the engine places them and
 * worked with the mouse. {@code -Dopenggf.editor.pagePictures=<folder>} keeps a picture of every page at every size.
 */
@Isolated
class TestEditorPagesInAWindow {
    private static final int[][] SIZES = {{1280, 720}, {1600, 1000}, {1920, 1080}, {1024, 700}, {1366, 768}, {2560, 1440}};
    private static final int NATIVE_WIDTH = 400;

    @TempDir Path temp;
    private String language;
    private boolean headless;
    private int windowWidth, windowHeight;

    /** Notes where words were drawn, so a click can aim at what a page shows. */
    private static final class Words extends PixelFont {
        record Word(String text, int x, int y) { }
        final List<Word> words = new ArrayList<>();
        @Override public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
            words.add(new Word(text, x, y));
        }
        Word last(String text) {
            return words.stream().filter(word -> word.text().equalsIgnoreCase(text)).reduce((first, next) -> next)
                    .orElseThrow(() -> new AssertionError("\"" + text + "\" is not on the page: " + words));
        }
    }

    private static class Hub implements ProjectHubScreen.Callbacks {
        public void onNewProject() { }
        public void onOpenFile() { }
        public void onOpenProject(ProjectHubIndex.ProjectEntry entry) { }
        public void onCardOptions(ProjectHubIndex.ProjectEntry entry) { }
        public void onOpenTrash() { }
        public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo recovery) { }
        public void onDiscardRecovery(ProjectSafetyService.RecoveryInfo recovery) { }
    }

    @BeforeEach
    void window() {
        language = UiMessages.locale().toLanguageTag();
        UiMessages.selectLanguage("en");
        var graphics = EngineServices.current().graphics();
        headless = graphics.isHeadlessMode();
        graphics.setHeadlessMode(false);
        PlatformRuntime.attachWindow(new HostWindow() {
            public Size size() { return new Size(windowWidth, windowHeight); }
            public Size framebufferSize() { return size(); }
            public void pollEvents() { }
            public void swapBuffers() { }
            public boolean shouldClose() { return false; }
            public void requestExit() { }
            public void close() { }
        });
    }

    @AfterEach
    void restore() {
        PlatformRuntime.attachWindow(null);
        EngineServices.current().graphics().setHeadlessMode(headless);
        UiMessages.selectLanguage(language);
    }

    @Test
    void aStudioPageFillsTheWindowWithSquarePixelsAndEverythingElseKeepsTheGamesPicture() {
        var menu = new EditorProjectMenu();
        assertNull(EditorProjectMenuRenderer.pageArea(menu, 1280, 720), "nothing is open");
        menu.showCustom("Hub", new ProjectHubScreen(List.of(), List.of(), 0, new Hub(), 0));
        for (int[] size : SIZES) {
            var area = EditorProjectMenuRenderer.pageArea(menu, size[0], size[1]);
            int scale = scale(size);
            assertEquals(0, area.width() % scale);
            assertEquals(0, area.height() % scale);
            assertTrue(size[0] - area.width() < scale && size[1] - area.height() < scale, "the page leaves no border");
            assertTrue(scale > 1, "no tiny print");
            if (size[0] >= 1280 && size[1] >= 720) assertTrue(area.width() / scale >= 640 && area.height() / scale >= 360, "the page has its wide layout");
        }
        assertNull(EditorProjectMenuRenderer.pageArea(menu, 300, 200), "a tiny window keeps the small grid");
        menu.showForm("Form", List.of(new EditorProjectMenu.Field("name", "Name", "", com.openggf.game.MenuTextEditor.Mode.TEXT)), "Save", values -> { });
        assertNull(EditorProjectMenuRenderer.pageArea(menu, 1280, 720));
        menu.close();
    }

    @Test
    void theSecondPressOfADoubleClickDoesNotStartALevel() {
        var made = new ArrayList<EditorStarterTemplates.Template>();
        var menu = new EditorProjectMenu();
        menu.showCustom("Hub", new ProjectHubScreen(List.of(), List.of(), 0, new Hub() {
            @Override public void onQuickCreateTemplate(GameId game, EditorStarterTemplates.Template template) { made.add(template); }
        }, 0));
        var input = new InputHandler();
        int[] size = {1280, 720}, grid = grid(menu, size);
        clickAt(menu, input, size, grid[0] / 3, grid[1] / 2);
        assertEquals(List.of(), made);
        for (int i = 0; i < ProjectHubScreen.DOUBLE_CLICK; i++) menu.update(input);
        clickAt(menu, input, size, grid[0] / 3, grid[1] / 2);
        assertEquals(1, made.size());
    }

    @Test
    void oneClickAnswersAQuestionAndADoubleClickNeverAnswersTheNextOne() {
        var gone = new ArrayList<String>();
        var menu = new EditorProjectMenu();
        menu.showActions("Level", List.of(new EditorProjectMenu.Action("Open", () -> gone.add("open")),
                new EditorProjectMenu.Action("Delete", () -> menu.showActions("Delete it?", List.of(
                        new EditorProjectMenu.Action("Keep it", () -> gone.add("kept")),
                        new EditorProjectMenu.Action("Delete it", () -> gone.add("deleted")))))));
        var input = new InputHandler();
        int[] size = SIZES[0];
        var delete = draw(menu, size).last("Delete");
        click(menu, input, size, delete);
        assertEquals("Delete it?", menu.title(), "the first click opens the question");
        assertEquals(delete.y(), draw(menu, size).last("Delete it").y(), "the dangerous answer lies under the pointer");
        click(menu, input, size, delete);
        assertEquals(List.of(), gone, "the second press of a double click is no answer");
        for (int i = 0; i < 20; i++) menu.update(input);
        click(menu, input, size, delete);
        assertEquals(List.of("deleted"), gone);

        // A different spot is a choice of its own, however soon it is pressed.
        menu.showActions("First", List.of(new EditorProjectMenu.Action("Open", () -> gone.add("open")),
                new EditorProjectMenu.Action("More", () -> menu.showActions("Second", List.of(new EditorProjectMenu.Action("Go", () -> gone.add("gone")))))));
        click(menu, input, size, draw(menu, size).last("More"));
        click(menu, input, size, draw(menu, size).last("Go"));
        assertEquals(List.of("deleted", "gone"), gone);
    }

    @Test
    void oneClickTakesAValueOrOpensAFieldHoweverShortThePressWas() {
        var menu = new EditorProjectMenu();
        menu.showForm("Level", List.of(new EditorProjectMenu.Field("name", "Name", "Hill", com.openggf.game.MenuTextEditor.Mode.TEXT),
                new EditorProjectMenu.Field("speed", "Speed", "Slow", List.of("Slow", "Middling", "Fast"))), "Save", values -> { });
        var input = new InputHandler();
        int[] size = SIZES[0];
        click(menu, input, size, draw(menu, size).last("Fast"));
        assertEquals("Fast", menu.values().get("speed"));
        click(menu, input, size, draw(menu, size).last("Fast"));
        assertEquals("Fast", menu.values().get("speed"), "a second click on the same value changes nothing");
        click(menu, input, size, draw(menu, size).last("Speed"));
        assertEquals("Slow", menu.values().get("speed"), "the row itself still steps through the values");

        // A tap on a touchpad is down and up again between two frames.
        var name = draw(menu, size).last("Name");
        aim(menu, input, size, name.x() + 2, name.y() + 1);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE);
        menu.update(input);
        input.update();
        assertTrue(menu.capturesText());
        menu.update(input);
        assertTrue(menu.capturesText());
        press(menu, input, GLFW_KEY_ESCAPE);
        assertFalse(menu.capturesText(), "one tap is one press");
    }

    @Test
    void theMouseMeetsWhatALevelCheckPageShowsAtEverySize() {
        for (int[] size : SIZES) {
            var went = new ArrayList<EditorLevelCheck.Finding>();
            var report = new EditorLevelCheck.Report(List.of(finding("No floor", 40), finding("No goal", 900)));
            var menu = new EditorProjectMenu();
            menu.showCustom("Check", new EditorLevelCheckScreen(report, went::add));
            var input = new InputHandler();
            var words = draw(menu, size);
            click(menu, input, size, words.last("No goal"));
            assertEquals(List.of("No goal"), went.stream().map(EditorLevelCheck.Finding::title).toList(), size[0] + "x" + size[1]);
            assertFalse(menu.isOpen());

            menu.showCustom("Check", new EditorLevelCheckScreen(report, went::add));
            click(menu, input, size, draw(menu, size).last("Close"));
            assertFalse(menu.isOpen(), "the last key cap closes the page at " + size[0] + "x" + size[1]);
            assertEquals(1, went.size());
        }
    }

    @Test
    void aNewProjectsNameIsTypedOnThePageTheTextEditorWasMadeFor() {
        var menu = new EditorProjectMenu();
        menu.showCustom("New", newProject());
        var input = new InputHandler();
        int[] size = SIZES[0];
        draw(menu, size);
        press(menu, input, GLFW_KEY_F2);
        assertNull(EditorProjectMenuRenderer.pageArea(menu, size[0], size[1]), "text entry is laid out for the game's own grid");
        draw(menu, size);
        press(menu, input, GLFW_KEY_ESCAPE);
        assertNotNull(EditorProjectMenuRenderer.pageArea(menu, size[0], size[1]));
        assertTrue(menu.isOpen());
    }

    @Test
    void theZoneOfANewProjectIsPickedWithTheMouse() {
        for (int[] size : SIZES) {
            var menu = new EditorProjectMenu();
            var listed = new ArrayList<String>();
            var page = new NewProjectScreen(GameId.S2, TestNewProjectZones.WITHOUT_ROM, (zones, at, chosen) -> { listed.addAll(zones); chosen.accept(at + 2); },
                    (game, zone, template, name) -> { }, null);
            menu.showCustom("New", page);
            var input = new InputHandler();
            var zone = draw(menu, size).last("Emerald Hill");
            int[] grid = grid(menu, size);
            clickAt(menu, input, size, grid[0] - 16, zone.y());
            assertEquals("Chemical Plant", page.selectedLook().name(), "the arrow on the right at " + size[0] + "x" + size[1]);
            clickAt(menu, input, size, 16, zone.y());
            assertEquals("Emerald Hill", page.selectedLook().name());
            click(menu, input, size, draw(menu, size).last("Emerald Hill"));
            assertEquals(11, listed.size(), "the name opens the whole list");
            assertEquals("Aquatic Ruin", page.selectedLook().name());
            draw(menu, size).last("Aquatic Ruin");
        }
    }

    @Test
    void everyFilePageCanBeReadAndLeftWithTheMouse() throws Exception {
        String folder = System.getProperty("openggf.editor.pagePictures", "");
        int sizes = folder.isBlank() ? 1 : SIZES.length;
        for (int i = 0; i < sizes; i++) {
            int[] size = SIZES[i];
            try (var context = PresentationOffscreenTestContext.openConfigured(size[0], size[1], PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
                 var renderer = new EditorProjectMenuRenderer()) {
                var workspace = workspace();
                var commands = workspace.fileCommands();
                // The last command closes the project instead of opening a page.
                for (int command = 0; command < commands.size() - 1; command++) {
                    String name = String.format("%02d-%s", command, commands.get(command).label().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]+", "-"));
                    commands.get(command).action().run();
                    var menu = workspace.menu();
                    assertTrue(menu.isOpen(), name);
                    String title = menu.title();
                    render(renderer, menu, size, folder, name);
                    var input = new InputHandler();
                    var grid = grid(menu, size);
                    clickAt(menu, input, size, grid[0] - 14, grid[1] - 8);
                    assertTrue(!menu.isOpen() || !menu.title().equals(title), name + " has no way out for the mouse");
                    menu.close();
                }
                if (folder.isBlank()) continue;
                pages(workspace, renderer, size, folder);
            }
        }
    }

    /** What the File menu's pages lead to, for the eye. */
    private void pages(EditorProjectWorkspace workspace, EditorProjectMenuRenderer renderer, int[] size, String folder) throws Exception {
        var menu = workspace.menu();
        var input = new InputHandler();
        workspace.shareLevel();
        press(menu, input, GLFW_KEY_F1);
        render(renderer, menu, size, folder, "20-share-help");
        press(menu, input, GLFW_KEY_ESCAPE);
        press(menu, input, GLFW_KEY_F2);
        render(renderer, menu, size, folder, "21-share-typing");
        menu.close();
        menu.showCustom("New", newProject());
        render(renderer, menu, size, folder, "22-new-project");
        press(menu, input, GLFW_KEY_F2);
        render(renderer, menu, size, folder, "23-new-project-name");
        menu.close();
        long now = 1_700_000_000_000L;
        var project = temp.resolve("projects/emerald-sprint.ogfproject");
        menu.showCustom("Hub", new ProjectHubScreen(List.of(new ProjectHubIndex.ProjectEntry(project, "Emerald Sprint", GameId.S2, now - 120_000L, null)),
                List.of(new ProjectSafetyService.RecoveryInfo("slot", "Emerald Sprint Draft", GameId.S2, project, now - 180_000L,
                        ProjectSafetyService.Reason.PRE_PLAYTEST, project, null, null)), 1, new Hub(), now));
        render(renderer, menu, size, folder, "24-hub-recovery");
        menu.close();
        menu.showForm("Level", List.of(new EditorProjectMenu.Field("name", "Name", "Emerald Sprint", com.openggf.game.MenuTextEditor.Mode.TEXT),
                new EditorProjectMenu.Field("speed", "Speed", "Slow", List.of("Slow", "Middling", "Fast")),
                new EditorProjectMenu.Field("time", "Time of day", "Noon", List.of("Noon", "Night"))), "Save", values -> { });
        draw(menu, size);
        menu.update(input);
        aim(menu, input, size, draw(menu, size).last("Speed").x() + 2, draw(menu, size).last("Speed").y() + 1);
        menu.update(input);
        render(renderer, menu, size, folder, "25-form-pointed-at");
        menu.close();
    }

    private static NewProjectScreen newProject() {
        return new NewProjectScreen(GameId.S2, TestNewProjectZones.WITHOUT_ROM, (zones, at, chosen) -> { }, (game, zone, template, name) -> { }, null);
    }

    private EditorProjectWorkspace workspace() throws Exception {
        var workspace = TestProjectSafetyAndHub.dummyWorkspace(temp.resolve("projects"), temp.resolve("hub"));
        EditorProjectDocument document = TestProjectSafetyAndHub.samplePlayableDocument("Emerald Sprint", GameId.S2);
        Path file = temp.resolve("projects/emerald-sprint.ogfproject");
        Files.createDirectories(file.getParent());
        if (!Files.exists(file)) new EditorProjectStore().save(file, document);
        workspace.openProject(new EditorProjectStore().open(file));
        workspace.menu().close();
        return workspace;
    }

    private static EditorLevelCheck.Finding finding(String title, int x) {
        return new EditorLevelCheck.Finding(EditorLevelCheck.Code.values()[0], EditorLevelCheck.Severity.BLOCKER, title, "Fix it", x, 100);
    }

    private static int scale(int[] size) { return Math.max(2, Math.min(size[0] / 640, size[1] / 360)); }

    /** The grid the page is laid out on: the window over a whole number, or the game's own. */
    private static int[] grid(EditorProjectMenu menu, int[] size) {
        var area = EditorProjectMenuRenderer.pageArea(menu, size[0], size[1]);
        return area == null ? new int[] {NATIVE_WIDTH, 224} : new int[] {area.width() / scale(size), area.height() / scale(size)};
    }

    /** Where the engine puts the page in the window. */
    private DisplayViewport.Bounds place(EditorProjectMenu menu, int[] size) {
        windowWidth = size[0];
        windowHeight = size[1];
        var area = EditorProjectMenuRenderer.pageArea(menu, size[0], size[1]);
        if (area == null) area = DisplayViewport.fitEdgeToEdge(size[0], size[1], NATIVE_WIDTH, 224, true);
        EngineServices.current().graphics().setViewport(area.x(), area.y(), area.width(), area.height());
        return area;
    }

    private Words draw(EditorProjectMenu menu, int[] size) {
        place(menu, size);
        var words = new Words();
        int[] grid = grid(menu, size);
        menu.render(words, null, grid[0], grid[1]);
        return words;
    }

    private void render(EditorProjectMenuRenderer renderer, EditorProjectMenu menu, int[] size, String folder, String name) throws Exception {
        var area = place(menu, size);
        glViewport(0, 0, size[0], size[1]);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glViewport(area.x(), area.y(), area.width(), area.height());
        renderer.renderResponsive(menu, OrthoMatrix.ortho2D(0, NATIVE_WIDTH, 0, 224), NATIVE_WIDTH, area.width(), area.height());
        assertEquals(GL_NO_ERROR, glGetError(), name);
        if (folder.isBlank()) return;
        Path out = Files.createDirectories(Path.of(folder)).resolve(name + "-" + size[0] + "x" + size[1] + ".png");
        ScreenshotCapture.savePNG(ScreenshotCapture.captureFramebuffer(size[0], size[1]), out);
    }

    private void click(EditorProjectMenu menu, InputHandler input, int[] size, Words.Word word) {
        clickAt(menu, input, size, word.x() + 2, word.y() + 1);
    }

    private void clickAt(EditorProjectMenu menu, InputHandler input, int[] size, int x, int y) {
        aim(menu, input, size, x, y);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
        menu.update(input);
        input.update();
        input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE);
        input.update();
    }

    private void aim(EditorProjectMenu menu, InputHandler input, int[] size, int x, int y) {
        var area = place(menu, size);
        int[] grid = grid(menu, size);
        // Window rows run down, the viewport's up.
        double top = size[1] - area.y() - area.height();
        input.handleMouseMove(area.x() + (x + .5) * area.width() / grid[0], top + (y + .5) * area.height() / grid[1]);
    }

    private static void press(EditorProjectMenu menu, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        menu.update(input);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
    }
}
