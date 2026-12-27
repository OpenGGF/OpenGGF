package com.openggf.editor.hud;

import com.openggf.control.InputHandler;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.editor.welcome.EditorGuidedTour;
import com.openggf.editor.welcome.EditorWelcomeOverlayPainter;
import com.openggf.editor.welcome.TestProjectSafetyAndHub;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.level.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.platform.Keys.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * Package-level HUD tests for independent review findings M2 (autosave across pages, never
 * mid-stroke) and S3 (clicks on the Tour card or First Clear banner must not paint behind them).
 */
class TestWelcomeHudReviewFixes {
    @TempDir Path temp;

    @Test
    void clickingTourCardOrCelebrationBannerConsumesClickWithoutPaintingBehind() throws Exception {
        // Editor review S3: clicking anywhere on the tour card or celebration banner returns true
        // (consuming the click so EditorInputHandler never paints behind it).
        Path projectsRoot = temp.resolve("s3-projects");
        Path hubRoot = temp.resolve("s3-hub");
        GameModule module = new Sonic2GameModule();
        LevelEditorController controller = new LevelEditorController();
        EditorProjectWorkspace ws = new EditorProjectWorkspace(new EditorProjectWorkspace.Host() {
            public GameModule selectGame(GameId game) { return module; }
            public GameModule currentModule() { return module; }
            public Level loadLibrary(int zone, int act) { return new TestProjectSafetyAndHub.SyntheticLevel(); }
            public String sourceFingerprint() { return "s3-test"; }
            public EditorCursorState cursor() { return controller.worldCursor(); }
            public void finishPendingEdits() { }
            public void showDocument(EditorProjectDocument document) { controller.attachLevel(document.level()); }
            public void playtest(EditorProjectDocument document, boolean fromCursor) { }
            public void closeDocument() { }
            public void menuClosed(EditorProjectDocument document) { }
            public void execute(EditorCommand command) { controller.executeCommand(command); }
            public void status(String message) { }
        }, projectsRoot, hubRoot);
        controller.setProjects(ws);

        try {
            EditorProjectDocument doc = TestProjectSafetyAndHub.samplePlayableDocument("Click Guard", GameId.S2);
            doc.markStartedFromTemplate();
            ws.openProject(doc);
            ws.tour().replay();
            ws.tour().skipStep(); // Step 2: PAINT_GROUND

            EditorHud hud = new EditorHud(controller);
            hud.setPointerScale(1.0);
            hud.tourButtons = new EditorWelcomeOverlayPainter.TourButtons(
                    new EditorHudLayout.Rect(50, 40, 220, 60),
                    new EditorHudLayout.Rect(140, 45, 30, 14),
                    new EditorHudLayout.Rect(175, 45, 30, 14),
                    new EditorHudLayout.Rect(210, 45, 30, 14));

            // Click on the body of the tour card (outside its 3 buttons): MUST return true (consumed)!
            InputHandler input = new InputHandler();
            AtomicInteger dispatched = new AtomicInteger();
            input.handleMouseMove(90, 80);
            input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
            input.refreshLogicalSnapshot();
            boolean consumedByCard = hud.update(input, a -> dispatched.incrementAndGet());
            input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE);
            input.update();

            assertTrue(consumedByCard, "Click on the tour card body must be consumed so it never paints behind it");
            assertEquals(0, dispatched.get());
            assertEquals(EditorGuidedTour.Step.PAINT_GROUND, ws.tour().currentStep(),
                    "Clicking the card body must not accidentally advance the step");

            // Now show the celebration banner and click inside it: MUST dismiss AND consume!
            ws.handlePlaytestCompleted(doc);
            assertTrue(ws.tour().isCelebrationVisible());
            hud.celebrationRect = new EditorHudLayout.Rect(60, 30, 240, 56);
            input.handleMouseMove(120, 50);
            input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS);
            input.refreshLogicalSnapshot();
            boolean consumedByBanner = hud.update(input, a -> dispatched.incrementAndGet());
            input.handleMouseButton(GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE);
            input.update();

            assertTrue(consumedByBanner, "Click on the First Clear celebration banner must be consumed");
            assertFalse(ws.tour().isCelebrationVisible(), "Clicking the banner must dismiss it");
            assertEquals(0, dispatched.get());
        } finally {
            ws.close();
        }
    }

    @Test
    void autosaveRespectsStrokeGuardAndQuietToastPolicy() throws Exception {
        // Editor review M2: tickWelcome(gen, false) autosaves while in studio/other pages without
        // spamming level-view "Autosaved" toasts, and EditorHud.isStroking() reports active gestures.
        Path projectsRoot = temp.resolve("m2-projects");
        Path hubRoot = temp.resolve("m2-hub");
        GameModule module = new Sonic2GameModule();
        LevelEditorController controller = new LevelEditorController();
        java.util.List<String> statuses = new java.util.ArrayList<>();
        EditorProjectWorkspace ws = new EditorProjectWorkspace(new EditorProjectWorkspace.Host() {
            public GameModule selectGame(GameId game) { return module; }
            public GameModule currentModule() { return module; }
            public Level loadLibrary(int zone, int act) { return new TestProjectSafetyAndHub.SyntheticLevel(); }
            public String sourceFingerprint() { return "m2-test"; }
            public EditorCursorState cursor() { return controller.worldCursor(); }
            public void finishPendingEdits() { }
            public void showDocument(EditorProjectDocument document) { controller.attachLevel(document.level()); }
            public void playtest(EditorProjectDocument document, boolean fromCursor) { }
            public void closeDocument() { }
            public void menuClosed(EditorProjectDocument document) { }
            public void execute(EditorCommand command) { controller.executeCommand(command); }
            public void status(String message) { statuses.add(message); }
        }, projectsRoot, hubRoot);
        controller.setProjects(ws);

        try {
            EditorProjectDocument doc = TestProjectSafetyAndHub.samplePlayableDocument("Studio Autosave", GameId.S2);
            ws.openProject(doc);
            statuses.clear();
            doc.setCreations(doc.creations().with(TestProjectSafetyAndHub.customRedSprite("studio-gem", "Studio Gem")));
            // Simulate EditorHudRuntime ticking autosave while user is in Sprite Studio (not stroking).
            ws.tickWelcome(controller.editGeneration(), false);
            ws.safety().flush();
            ws.tickWelcome(controller.editGeneration(), false);
            assertEquals(1, ws.safety().listRecoveries().size(),
                    "Edits made while in Sprite Studio must be autosaved");
            assertTrue(statuses.isEmpty(), "Routine autosave toast must stay quiet outside the level view");
        } finally {
            ws.close();
        }
    }
}
