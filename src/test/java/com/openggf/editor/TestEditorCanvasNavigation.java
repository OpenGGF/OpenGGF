package com.openggf.editor;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.MouseWheel;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.editor.render.EditorCanvasRenderPass;
import com.openggf.editor.welcome.EditorGuidedTour;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Level;
import com.openggf.level.Map;
import com.openggf.level.MutableLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.mockito.Mockito.*;

class TestEditorCanvasNavigation {
    @Test
    void zoomKeepsPointerWorldPointAndPanUsesVisiblePixels() {
        var view = new EditorCanvasNavigation();
        view.zoomAt(1, 120, 80);
        var pan = view.consumePan();
        assertEquals(2, view.zoom());
        assertEquals(120, pan.dx() + view.worldOffset(120));
        assertEquals(80, pan.dy() + view.worldOffset(80));
        view.panBy(32, -24);
        assertEquals(new EditorCanvasNavigation.Pan(16, -12), view.consumePan());
        assertFalse(view.consumePan().moved());
    }

    @Test
    void quarterZoomIsLowerBoundAndResetPreservesVisibleCenter() {
        var view = new EditorCanvasNavigation();
        view.setViewportSize(640, 224);
        view.zoomOut();
        assertEquals(.5, view.zoom());
        assertEquals("0.5", view.zoomLabel());
        assertEquals(new EditorCanvasNavigation.Pan(-320, -112), view.consumePan());
        view.zoomOut();
        assertEquals(.25, view.zoom());
        assertEquals("0.25", view.zoomLabel());
        assertEquals(new EditorCanvasNavigation.Pan(-640, -224), view.consumePan());
        view.zoomOut();
        assertFalse(view.consumePan().moved());
        view.resetZoom();
        assertEquals(1, view.zoom());
        assertEquals("1", view.zoomLabel());
        assertEquals(new EditorCanvasNavigation.Pan(960, 336), view.consumePan());
        view.zoomIn();
        assertEquals(new EditorCanvasNavigation.Pan(160, 56), view.consumePan());
        view.zoomAt(Integer.MAX_VALUE, 0, 0);
        assertEquals(8, view.zoom());
        view.resetZoom();
        assertEquals(1, view.zoom());
        assertEquals(new EditorCanvasNavigation.Pan(-280, -98), view.consumePan());
        view.zoomAt(Integer.MIN_VALUE, 0, 0);
        assertEquals(.25, view.zoom());
        view.panBy(20, 10);
        view.reset();
        assertEquals(1, view.zoom());
        assertFalse(view.consumePan().moved());
    }

    @Test
    void zoomingOutKeepsPointerWorldPointAndScalesPan() {
        var view = new EditorCanvasNavigation();
        view.zoomAt(-2, 120, 80);
        var pan = view.consumePan();
        assertEquals(.25, view.zoom());
        assertEquals(120, pan.dx() + view.worldOffset(120));
        assertEquals(80, pan.dy() + view.worldOffset(80));
        view.panBy(32, -24);
        assertEquals(new EditorCanvasNavigation.Pan(128, -96), view.consumePan());
    }

    @Test
    void fractionalPanningAccumulatesAndRejectsNonfiniteInput() {
        var view = new EditorCanvasNavigation();
        view.zoomAt(7, 0, 0);
        for (int i = 0; i < 7; i++) {
            view.panBy(1, -1);
            assertFalse(view.consumePan().moved());
        }
        view.panBy(1, -1);
        assertEquals(new EditorCanvasNavigation.Pan(1, -1), view.consumePan());
        assertThrows(IllegalArgumentException.class, () -> view.panBy(Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> view.zoomAt(1, 0, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> view.setViewportSize(0, 224));
    }

    @Test
    void keyboardPanDoesNotMoveAuthoringCursorOrCreateHistory() {
        var controller = new LevelEditorController();
        var input = new InputHandler();
        var handler = new EditorInputHandler(controller);
        handler.handleAction(EditorInputHandler.Action.PAN_RIGHT);
        handler.handleAction(EditorInputHandler.Action.PAN_UP);
        assertEquals(new EditorCanvasNavigation.Pan(32, -32), controller.canvasView().consumePan());
        input.handleKeyEvent(GLFW_KEY_LEFT_CONTROL, GLFW_PRESS);
        input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
        handler.update(input);
        assertEquals(new EditorCanvasNavigation.Pan(3, 0), controller.canvasView().consumePan());
        assertEquals(0, controller.worldCursor().x());
        assertEquals(0, controller.worldCursor().y());
        assertFalse(controller.hasUndoHistory());
    }

    @Test
    void wheelAndMiddleDragUseCanvasWithoutPainting() {
        Level source = mock(Level.class);
        when(source.getMap()).thenReturn(new Map(1, 8, 8));
        when(source.getObjects()).thenReturn(List.of());
        when(source.getRings()).thenReturn(List.of());
        when(source.getBlockPixelSize()).thenReturn(32);
        var controller = new LevelEditorController();
        controller.attachLevel(MutableLevel.snapshot(source));
        GraphicsManager graphics = mock(GraphicsManager.class);
        when(graphics.getProjectionWidth()).thenReturn(320);
        when(graphics.getScreenHeight()).thenReturn(224f);
        when(graphics.getViewportWidth()).thenReturn(320);
        when(graphics.getViewportHeight()).thenReturn(224);
        var camera = new Camera(SonicConfigurationService.getInstance());
        var handler = new EditorInputHandler(controller, () -> camera, () -> graphics);
        var input = new InputHandler();
        input.handleMouseMove(100, 80);
        MouseWheel.of(input).scroll(1);
        assertTrue(handler.handleCanvasNavigation(input));
        assertEquals(2, controller.canvasView().zoom());
        assertEquals(new EditorCanvasNavigation.Pan(50, 40), controller.canvasView().consumePan());
        input.update();
        input.handleMouseButton(GLFW_MOUSE_BUTTON_MIDDLE, GLFW_PRESS);
        assertTrue(handler.handleCanvasNavigation(input));
        input.update();
        input.handleMouseMove(80, 60);
        assertTrue(handler.handleCanvasNavigation(input));
        assertEquals(2, controller.canvasView().zoom(), "the notch zoomed once, in its own frame");
        assertEquals(new EditorCanvasNavigation.Pan(10, 10), controller.canvasView().consumePan());
        input.update();
        assertFalse(controller.hasUndoHistory());
        assertEquals(0, controller.worldCursor().x());
        input.handleMouseButton(GLFW_MOUSE_BUTTON_MIDDLE, GLFW_RELEASE);
        input.handleMouseMove(400, 60);
        MouseWheel.of(input).scroll(1);
        assertFalse(handler.handleCanvasNavigation(input));
        assertEquals(2, controller.canvasView().zoom(), "wheel outside canvas is discarded");

        // A drag goes on over the hotbar and past the edge of the window, but none starts there.
        input.update();
        var view = controller.canvasView();
        view.reset();
        view.setFrame(new EditorCanvasNavigation.Frame(224, 0, 22, 320, 184, 1, 24, 272, 50));
        input.handleMouseMove(160, 120);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_MIDDLE, GLFW_PRESS);
        handler.handleCanvasNavigation(input);
        for (int[] to : new int[][] {{160, 180}, {-40, 180}, {140, 130}}) {
            double x = input.getMouseX(), y = input.getMouseY();
            input.handleMouseMove(to[0], to[1]);
            assertTrue(handler.handleCanvasNavigation(input));
            assertEquals(new EditorCanvasNavigation.Pan(x - to[0], y - to[1]), view.consumePan());
        }
        input.handleMouseButton(GLFW_MOUSE_BUTTON_MIDDLE, GLFW_RELEASE);
        handler.handleCanvasNavigation(input);
        input.handleMouseMove(160, 180);
        input.handleMouseButton(GLFW_MOUSE_BUTTON_MIDDLE, GLFW_PRESS);
        assertFalse(handler.handleCanvasNavigation(input));
        input.update();
        input.handleMouseMove(160, 120);
        handler.handleCanvasNavigation(input);
        assertFalse(view.consumePan().moved());
    }

    @Test
    void smallerZoomStepsKeepWholeScreenPixels() {
        var view = new EditorCanvasNavigation();
        for (int scale = 1; scale <= 8; scale++) {
            view.reset();
            view.setFrame(new EditorCanvasNavigation.Frame(300 * scale, 0, 0, 400 * scale, 260 * scale, scale, 0, 0, 0));
            double last = view.zoom();
            for (int step = 0; step < 2; step++) {
                view.zoomOut();
                assertTrue(view.zoom() < last, "each step shows more at scale " + scale);
                last = view.zoom();
                if (scale >= 3) assertEquals(Math.rint(last * scale), last * scale, 1e-5, "scale " + scale);
            }
        }
    }

    @Test
    void anyWindowCanZoomAllTheWayOut() {
        var view = new EditorCanvasNavigation();
        for (int[] window : new int[][] {{640, 360}, {1599, 671}, {2560, 720}, {5120, 1440}, {7680, 700}, {3840, 2160}, {1080, 1920}}) {
            for (int nativeWidth : new int[] {320, 400}) {
                int scale = Math.max(1, Math.min(window[0] / nativeWidth, window[1] / 280));
                view.reset();
                view.setFrame(new EditorCanvasNavigation.Frame(window[1], 0, 0, window[0], window[1], scale, 0, 0, 0));
                view.zoomOut();
                view.zoomOut();
                com.openggf.stageplay.runtime.StageplayWorldPresentation.validate(view.viewWidth(), view.viewHeight(), view.zoom());
            }
        }
    }

    @Test
    void hidingTheBarsLeavesTheLevelWhereItWas() {
        var controller = new LevelEditorController();
        controller.attachLevel(MutableLevel.snapshot(level(64, 16)));
        var camera = new Camera(SonicConfigurationService.getInstance());
        var follow = new EditorCanvasCamera();
        var bars = new EditorCanvasNavigation.Frame(720, 0, 44, 1280, 640, 2, 240, 800, 90);
        var bare = new EditorCanvasNavigation.Frame(720, 0, 0, 1280, 720, 2, 0, 0, 0);
        follow.setFrame(controller, camera, bars);
        controller.setWorldCursor(new com.openggf.game.session.EditorCursorState(3000, 900));
        follow.follow(controller, camera, true, true);
        assertEquals(3000 - 320, camera.getX());
        int y = camera.getY();
        follow.setFrame(controller, camera, bare);
        assertEquals(y - 22, camera.getY(), "22 more level pixels appear above");
        assertEquals(3000 - 320, camera.getX());
        follow.setFrame(controller, camera, bars);
        assertEquals(y, camera.getY());
        // The block workbench borrows the screen; coming back shows the same place.
        controller.canvasView().panBy(400, 0);
        follow.follow(controller, camera, true, true);
        int x = camera.getX();
        follow.setFrame(controller, camera, null);
        follow.setFrame(controller, camera, bars);
        assertEquals(x, camera.getX());
        assertEquals(y, camera.getY());
        // Every corner of the map can be brought clear of the hotbar.
        controller.setWorldCursor(new com.openggf.game.session.EditorCursorState(64 * 128 - 1, 16 * 128 - 1));
        follow.follow(controller, camera, true, true);
        assertEquals(64 * 128 - 640, camera.getX());
        assertEquals(16 * 128 - (640 - 90) / 2, camera.getY());
    }

    @Test
    void slidingTheViewIsWhatTheTourAsksForAndZoomingIsNot(@TempDir Path folder) {
        var controller = new LevelEditorController();
        controller.attachLevel(MutableLevel.snapshot(level(64, 16)));
        var host = mock(EditorProjectWorkspace.Host.class);
        when(host.stages()).thenCallRealMethod();
        var projects = new EditorProjectWorkspace(host, folder);
        controller.setProjects(projects);
        try {
            var camera = new Camera(SonicConfigurationService.getInstance());
            var follow = new EditorCanvasCamera();
            projects.tour().replay();
            for (int i = 0; i < 4; i++) controller.canvasView().zoomAt(1, 300, 200);
            follow.follow(controller, camera, true, true);
            assertEquals(EditorGuidedTour.Step.MOVE_VIEW, projects.tour().currentStep());
            for (int i = 0; i < 20; i++) controller.canvasView().panBy(-1.4, .4);
            follow.follow(controller, camera, true, true);
            assertEquals(EditorGuidedTour.Step.PAINT_GROUND, projects.tour().currentStep());
        } finally {
            projects.close();
        }
    }

    @Test
    void aLevelThatCameWhileTheViewWasCoveredOpensAtItsOwnCursor() {
        var controller = new LevelEditorController();
        controller.attachLevel(MutableLevel.snapshot(level(64, 16)));
        var camera = new Camera(SonicConfigurationService.getInstance());
        var follow = new EditorCanvasCamera();
        var bars = new EditorCanvasNavigation.Frame(720, 0, 44, 1280, 640, 2, 240, 800, 90);
        follow.setFrame(controller, camera, bars);
        controller.setWorldCursor(new com.openggf.game.session.EditorCursorState(3000, 1700));
        follow.follow(controller, camera, true, true);
        // The Sprite Studio covers the level and makes a project, whose fresh level is far smaller.
        follow.setFrame(controller, camera, null);
        controller.attachLevel(MutableLevel.snapshot(level(32, 6)));
        controller.setWorldCursor(new com.openggf.game.session.EditorCursorState(900, 300));
        follow.follow(controller, camera, true, true);
        follow.setFrame(controller, camera, bars);
        assertEquals(900 - 320, camera.getX());
        assertEquals(300 - (640 - 90) / 4, camera.getY(), 1);
    }

    private static Level level(int width, int height) {
        Level source = mock(Level.class);
        when(source.getMap()).thenReturn(new Map(1, width, height));
        when(source.getObjects()).thenReturn(List.of());
        when(source.getRings()).thenReturn(List.of());
        when(source.getBlockPixelSize()).thenReturn(128);
        when(source.getMaxX()).thenReturn(width * 128);
        when(source.getMaxY()).thenReturn(height * 128);
        return source;
    }

    @Test
    void nativeRenderPathRunsProducerWithoutTouchingGraphics() {
        var graphics = mock(GraphicsManager.class);
        Runnable draw = mock(Runnable.class);
        new EditorCanvasRenderPass().render(graphics, 1, 320, 224, draw);
        verify(draw).run();
        verifyNoInteractions(graphics);
    }
}
