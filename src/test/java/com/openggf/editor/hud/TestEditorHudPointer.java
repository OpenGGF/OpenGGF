package com.openggf.editor.hud;

import com.openggf.control.MenuRepeat;
import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.canvas.EditorReach;
import com.openggf.editor.hud.EditorHud.Modal;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static com.openggf.platform.gl.GL.*;
import static org.lwjgl.glfw.GLFW.*;

/** The level view with a mouse and nothing else: every click lands where the painter really drew the thing. */
class TestEditorHudPointer extends EditorCanvasTestBase {
    private static final int WIDTH = 640, HEIGHT = 448;
    private PresentationOffscreenTestContext context;
    private EditorHudCanvas canvas;
    private EditorHudPainter painter;

    @BeforeEach
    void openWindow() throws Exception {
        context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
        canvas = new EditorHudCanvas();
        canvas.init();
        painter = new EditorHudPainter();
        hud.setPointerScale(1);
        draw();
    }

    @AfterEach
    void closeWindow() {
        if (painter != null) painter.close();
        if (canvas != null) canvas.close();
        if (context != null) context.close();
    }

    @Test
    void theBarsRunTheirCommandsAndOpenAndCloseEveryPage() {
        prompt("Menu");
        assertEquals(Modal.MENU, hud.modal);
        click(EditorHud.HIT_SHEET, 0, 2, 2);
        assertEquals(Modal.MENU, hud.modal, "The heading of a page is not outside it");
        outside();
        assertEquals(Modal.NONE, hud.modal);
        bar(EditorHud.Bar.MENU);
        assertEquals(Modal.MENU, hud.modal, "The place name is the menu button the tour points at");
        prompt("Close");
        prompt("Tools");
        assertEquals(Modal.WHEEL, hud.modal);
        prompt("Cancel");
        prompt("Library");
        assertEquals(Modal.LIBRARY, hud.modal);
        click(EditorHud.HIT_SHEET, 0, 2, 2);
        assertEquals(Modal.LIBRARY, hud.modal);
        outside();
        assertEquals(Modal.NONE, hud.modal);

        int layer = controller.activeLayer();
        bar(EditorHud.Bar.LAYER);
        assertNotEquals(layer, controller.activeLayer());
        String zoom = controller.canvasView().zoomLabel();
        bar(EditorHud.Bar.ZOOM);
        assertNotEquals(zoom, controller.canvasView().zoomLabel());
        press(GLFW_MOUSE_BUTTON_RIGHT, EditorHud.HIT_BAR, EditorHud.Bar.ZOOM.ordinal());
        assertEquals(zoom, controller.canvasView().zoomLabel(), "The other button goes the other way");

        controller.setWorldCursor(new com.openggf.game.session.EditorCursorState(140, 20));
        prompt("Edit block");
        assertEquals(EditorHierarchyDepth.BLOCK, controller.depth());
        prompt("Edit chunk");
        assertEquals(EditorHierarchyDepth.CHUNK, controller.depth());
        bar(EditorHud.Bar.WORLD);
        assertEquals(EditorHierarchyDepth.WORLD, controller.depth());
        bar(EditorHud.Bar.MODE);
        assertEquals(EditorSpawnEditMode.OBJECTS, controller.spawnEditMode());
    }

    @Test
    void hiddenBarsComeBackThroughTheTopOfTheWindow() {
        press(GLFW_KEY_F);
        draw();
        assertTrue(hud.chromeHidden());
        point(WIDTH / 2, HEIGHT / 2);
        draw();
        assertTrue(hud.hits.stream().noneMatch(hit -> hit.kind() == EditorHud.HIT_BAR), "Nothing covers the level");
        point(20, 10);
        bar(EditorHud.Bar.SHOW_BARS);
        assertFalse(hud.chromeHidden());
    }

    @Test
    void theSignOfHiddenAndLockedThingsStaysUntilAClickBringsThemBack() {
        place(MONITOR, 200, 100);
        draw();
        assertTrue(hud.hits.stream().noneMatch(hit -> hit.kind() == EditorHud.HIT_BAR && hit.index() == EditorHud.Bar.BRING_BACK.ordinal()));
        chord(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_L);
        press(GLFW_KEY_X);
        assertEquals(Modal.WHEEL, hud.modal);
        click(EditorHud.HIT_WHEEL, 2);
        assertEquals(Modal.WHEEL, hud.modal, "Several kinds can be hidden one after the other");
        click(EditorHud.HIT_WHEEL, 3);
        outside();
        assertEquals(java.util.Set.of(EditorReach.Kind.RINGS, EditorReach.Kind.MARKS), controller.reach().hidden());

        press(GLFW_KEY_F);
        find(EditorHud.HIT_BAR, EditorHud.Bar.BRING_BACK.ordinal());
        press(GLFW_KEY_F);
        hover(EditorHud.HIT_BAR, EditorHud.Bar.BRING_BACK.ordinal());
        draw();
        String words = EditorCanvasInfo.line(hud).text();
        assertTrue(words.contains("Rings, Level marks") && words.contains("1 thing"), words);
        bar(EditorHud.Bar.BRING_BACK);
        assertFalse(controller.reach().limited());
        controller.undo();
        assertEquals(1, controller.reach().lockedCount(), "Unlocking everything is a step like any other");
        assertTrue(controller.reach().hidden().isEmpty());
    }

    @Test
    void theToolsNeverLieOnEachOtherInTheSmallestWindow() {
        place(MONITOR, 200, 100);
        for (var mode : EditorSpawnEditMode.values()) {
            controller.setSpawnEditMode(mode);
            if (mode == EditorSpawnEditMode.OBJECTS) controller.selectAllPlacements();
            hud.openWheel(false);
            draw(320, 224);
            var tools = hud.hits.stream().filter(hit -> hit.kind() == EditorHud.HIT_WHEEL).map(EditorHud.Hit::rect).toList();
            assertEquals(hud.wheelItems.size(), tools.size());
            for (var tool : tools) {
                assertTrue(tool.x() >= 0 && tool.x() + tool.w() <= 320, mode + " " + tool);
                for (var other : tools) assertTrue(tool == other || tool.x() + tool.w() <= other.x() || other.x() + other.w() <= tool.x()
                        || tool.y() + tool.h() <= other.y() || other.y() + other.h() <= tool.y(), mode + " " + tool + " " + other);
            }
            outside();
        }
    }

    @Test
    void levelSettingsAndObjectSettingsChangeAndCloseByMouse() {
        int liquid = 1, rings = 5;
        hud.openSettings();
        String before = projects.settingsRows().get(liquid).value();
        click(EditorHud.HIT_MORE, liquid);
        assertEquals(liquid, hud.settingsIndex);
        assertNotEquals(before, projects.settingsRows().get(liquid).value());
        click(EditorHud.HIT_LESS, liquid);
        assertEquals(before, projects.settingsRows().get(liquid).value());
        assertEquals("Starting rings", projects.settingsRows().get(rings).label());
        hold(EditorHud.HIT_MORE, rings, 1);
        String once = projects.settingsRows().get(rings).value();
        hold(EditorHud.HIT_MORE, rings, MenuRepeat.DELAY + 4 * MenuRepeat.INTERVAL + 1);
        assertNotEquals(once, projects.settingsRows().get(rings).value(), "An arrow held down keeps counting");
        outside();
        assertEquals(Modal.NONE, hud.modal);

        place(SPRING, 200, 100);
        int steps = undoSteps(), subtype = objects().getFirst().subtype();
        hud.openProperties();
        click(EditorHud.HIT_MORE, 0);
        assertNotEquals(subtype, objects().getFirst().subtype());
        assertEquals(steps + 1, undoSteps());
        prompt("Close");
        assertEquals(Modal.NONE, hud.modal);
    }

    @Test
    void theWholeLevelIsOneKeyAwayAndLettingGoOfItGoesThere() {
        place(SPRING, 900, 400);
        var before = controller.worldCursor();
        press(GLFW_KEY_W);
        assertEquals(Modal.OVERVIEW, hud.modal);
        press(GLFW_KEY_ESCAPE);
        assertEquals(Modal.NONE, hud.modal);
        assertEquals(before, controller.worldCursor(), "Only looking changes nothing");

        // The level is 1024 by 512 pixels and all of it is shown.
        press(GLFW_KEY_W);
        var map = find(EditorHud.HIT_MAP, 0).rect().inset(6);
        assertEquals(2, map.w() / map.h(), .05);
        point((int) map.x() + 4, (int) map.y() + 4);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        point((int) (map.x() + map.w() * .75f), (int) (map.y() + map.h() / 2));
        assertEquals(Modal.OVERVIEW, hud.modal, "The frame follows until the button is let go");
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        assertEquals(Modal.NONE, hud.modal);
        // In the terrain the cursor sits in the middle of a block.
        assertEquals(768, controller.worldCursor().x(), 64);
        assertEquals(256, controller.worldCursor().y(), 64);

        press(GLFW_KEY_W);
        press(GLFW_KEY_HOME);
        press(GLFW_KEY_ENTER);
        assertEquals(64, controller.worldCursor().x());
        assertEquals(64, controller.worldCursor().y());
    }

    @Test
    void whatIsHiddenWhileBuildingIsNotOnTheMapEither() {
        ring(700, 200);
        press(GLFW_KEY_W);
        assertTrue(ringsOnTheMap());
        controller.reach().toggle(EditorReach.Kind.RINGS);
        assertFalse(ringsOnTheMap());
        controller.reach().bringBack();
        assertTrue(ringsOnTheMap());

        // Also when it changed while the page was closed.
        press(GLFW_KEY_ESCAPE);
        controller.reach().toggle(EditorReach.Kind.RINGS);
        press(GLFW_KEY_W);
        assertFalse(ringsOnTheMap());
    }

    private boolean ringsOnTheMap() {
        draw();
        var picture = com.openggf.graphics.ScreenshotCapture.captureFramebuffer(WIDTH, HEIGHT);
        return java.util.Arrays.stream(picture.pixels()).anyMatch(pixel -> (pixel & 0xFFFFFF) == 0xFFE27A);
    }

    @Test
    void theSmallMapMovesTheViewAndCanBeSwitchedOff() {
        var view = controller.canvasView();
        var corner = find(EditorHud.HIT_CORNER, 0).rect();
        assertTrue(corner.w() * corner.h() < WIDTH * HEIGHT / 20f, "It leaves the level alone: " + corner);
        editor.handleAction(com.openggf.editor.EditorInputHandler.Action.TOGGLE_CORNER_MAP);
        draw();
        assertTrue(hud.hits.stream().noneMatch(hit -> hit.kind() == EditorHud.HIT_CORNER));
        click(EditorHud.HIT_OVERVIEW, 0);
        assertEquals(Modal.OVERVIEW, hud.modal);
        prompt("Show small map");
        prompt("Close");
        assertTrue(view.cornerMap());
    }

    @Test
    void aColourIsMixedByMouse() {
        hud.openPalette();
        click(EditorHud.HIT_SWATCH, 2 * 16 + 5);
        assertEquals(2 * 16 + 5, hud.paletteCell);
        click(EditorHud.HIT_STRENGTH, 8 + 6);
        assertEquals(1, hud.paletteComponent);
        var color = document.level().getPalette(2).getColor(5);
        assertEquals(255, Byte.toUnsignedInt(color.g), "The last bar is full strength");
        for (int strength = 7; strength > 0; strength--) click(EditorHud.HIT_STRENGTH, 8 + strength - 1);
        assertEquals(0, Byte.toUnsignedInt(document.level().getPalette(2).getColor(5).g), "The lit bar turns off again");
        outside();
        assertEquals(Modal.NONE, hud.modal);
    }

    @Test
    void aPictureOffersWhatCanBeDoneWithItUnderThePointer() {
        prompt("Library");
        click(EditorHud.HIT_KIND, hud.library.kinds().indexOf(EditorHud.LibraryKind.BLOCK));
        draw();
        int index = hud.libraryCursor == 0 ? 1 : 0;
        hover(EditorHud.HIT_LIBRARY, index);
        assertEquals(index, hud.libraryCursor);
        int block = hud.library.selected();
        assertFalse(hud.library.favourite(block));
        click(EditorHud.HIT_FAVOURITE, 0);
        assertEquals(Modal.LIBRARY, hud.modal, "The star is on the picture but does not take it");
        assertEquals(index, hud.libraryCursor);
        assertTrue(hud.library.favourite(block));
    }

    /** A lost graphics context ends the engine; what follows is a new one, which must not find anything left from the old. */
    @Test
    void theLibraryLooksTheSameInANewGraphicsContext() throws Exception {
        prompt("Library");
        point(3, 40);
        var before = picture();
        com.openggf.graphics.LostGraphicsContext.releaseResources(() -> { painter.close(); canvas.close(); });
        painter = null;
        canvas = null;
        closeWindow();
        openWindow();
        assertArrayEquals(before.pixels(), picture().pixels());
    }

    private com.openggf.graphics.RgbaImage picture() {
        // The list has scrolled to its place.
        for (int i = 0; i < 40; i++) draw();
        glViewport(0, 0, WIDTH, HEIGHT);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        draw();
        return com.openggf.graphics.ScreenshotCapture.captureFramebuffer(WIDTH, HEIGHT);
    }

    @Test
    void sharingIsOnTheFrontPageOfTheMenu() {
        hud.openMenu();
        var labels = hud.menuItems.stream().map(EditorHud.MenuItem::label).toList();
        assertTrue(labels.contains("Share level"), labels.toString());
        assertTrue(labels.indexOf("Share level") < labels.indexOf("Level"), "Among the everyday commands at the top");
    }

    @Test
    void aClickOnAMarkExplainsItInsteadOfDoingNothing() {
        controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
        controller.objectPalette().setObjectId(MONITOR);
        hud.setPointerScale(Double.NaN);
        point(64, 64);
        var start = controller.canvas().hover();
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
        tick();
        assertTrue(objects().isEmpty());
        assertEquals(CanvasText.describe(controller, start), hud.toast);
    }

    // ------------------------------------------------------------------ the mouse

    private void draw() { draw(WIDTH, HEIGHT); }

    private void draw(int width, int height) {
        var layout = controller.depth() == EditorHierarchyDepth.WORLD
                ? EditorHudLayout.world(width, height, 320, 224, EditorHudPainter.barWidth(hud, width), hud.chromeHidden())
                : EditorHudLayout.of(width, height, 320, 224, true);
        canvas.begin(width, height, 1);
        try { painter.draw(canvas, layout, hud); } finally { canvas.end(); }
    }

    private EditorHud.Hit find(int kind, int index) {
        draw();
        // As a click does: what was drawn last is on top.
        return hud.hits.reversed().stream().filter(hit -> hit.modal() == hud.modal && hit.kind() == kind && hit.index() == index)
                .findFirst().orElseThrow(() -> new AssertionError("Not on screen: " + hud.modal + " " + kind + "/" + index));
    }

    private void hover(int kind, int index) {
        var area = find(kind, index).rect();
        point((int) (area.x() + area.w() / 2), (int) (area.y() + area.h() / 2));
    }

    private void press(int button, int kind, int index) {
        hover(kind, index);
        mouse(button, true);
        mouse(button, false);
    }

    private void click(int kind, int index) { press(GLFW_MOUSE_BUTTON_LEFT, kind, index); }

    /** Near the corner of an area, where nothing else lies on it. */
    private void click(int kind, int index, int insetX, int insetY) {
        var area = find(kind, index).rect();
        point((int) area.x() + insetX, (int) area.y() + insetY);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
    }

    private void hold(int kind, int index, int frames) {
        hover(kind, index);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        for (int i = 1; i < frames; i++) tick();
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
    }

    private void bar(EditorHud.Bar part) { click(EditorHud.HIT_BAR, part.ordinal()); }

    private void prompt(String label) {
        draw();
        int index = hud.shownPrompts.stream().map(EditorHud.Prompt::label).toList().indexOf(label);
        assertTrue(index >= 0, label + " in " + hud.shownPrompts);
        click(EditorHud.HIT_PROMPT, index);
    }

    /** Beside every page, on the darkened level. */
    private void outside() {
        point(3, 40);
        mouse(GLFW_MOUSE_BUTTON_LEFT, true);
        mouse(GLFW_MOUSE_BUTTON_LEFT, false);
    }
}
