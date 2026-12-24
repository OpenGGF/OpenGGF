package com.openggf.editor.welcome;

import com.openggf.control.ControllerPromptStyle;
import com.openggf.control.InputHandler;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.hud.EditorHud;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.editor.sprite.SpriteStudioWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.common.CommonObjectPlacementEncoding;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.level.Level;
import com.openggf.level.objects.creation.CreationBehaviour;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Verifies Guided Tour progression driven by real editor actions (with step 8 finishing only on
 * actual share/export, not opening Level Check), Back/Skip/Pause/Restart controls across keyboard
 * and menu, first-template celebration, and bounded Playtest Trail recording.
 */
class TestGuidedTourAndPlaytestTrail {
    @TempDir Path temp;

    @Test
    void tourAdvancesThroughAllEightStepsBackSkipRestartAndCelebratesFirstTemplateClear() throws Exception {
        Path projectsDir = temp.resolve("projects");
        LevelEditorController controller = new LevelEditorController();
        GameModule module = new Sonic2GameModule();
        AtomicReference<EditorProjectDocument> shown = new AtomicReference<>();
        AtomicReference<String> lastStatus = new AtomicReference<>();

        EditorProjectWorkspace workspace = new EditorProjectWorkspace(new EditorProjectWorkspace.Host() {
            @Override public GameModule selectGame(GameId game) { return module; }
            @Override public GameModule currentModule() { return module; }
            @Override public Level loadLibrary(int zone, int act) { return new TestProjectSafetyAndHub.SyntheticLevel(); }
            @Override public String sourceFingerprint() { return "synthetic"; }
            @Override public EditorCursorState cursor() { return controller.worldCursor(); }
            @Override public void finishPendingEdits() { }
            @Override public void showDocument(EditorProjectDocument document) {
                shown.set(document);
                controller.attachLevel(document.level());
                controller.configureSpawnEditing(module.createObjectRegistry(), new CommonObjectPlacementEncoding());
            }
            @Override public void playtest(EditorProjectDocument document, boolean fromCursor) { }
            @Override public void closeDocument() { shown.set(null); }
            @Override public void menuClosed(EditorProjectDocument document) { }
            @Override public void execute(EditorCommand command) { controller.executeCommand(command); }
            @Override public void status(String message) { lastStatus.set(message); }
            @Override public void focusWorld(int x, int y) {
                controller.setWorldCursor(new EditorCursorState(x, y));
                controller.flashWorldSpot(x, y);
            }
        }, projectsDir);
        controller.setProjects(workspace);

        SpriteStudioWorkspace studio = new SpriteStudioWorkspace(new SpriteStudioWorkspace.Host() {
            @Override public EditorProjectDocument document() { return workspace.document(); }
            @Override public void finishPendingEdits() { }
            @Override public void selectBrush(String creationId) { controller.selectCreationBrush(creationId); }
            @Override public void status(String message) { lastStatus.set(message); }
            @Override public void execute(EditorCommand command) { controller.executeCommand(command); }
            @Override public void spriteEdited() { workspace.tour().recordSpriteStudioEdited(); }
        });

        try {
            EditorProjectDocument doc = TestProjectSafetyAndHub.samplePlayableDocument("Tour Stage", GameId.S2);
            doc.markStartedFromTemplate();
            workspace.openProject(doc);
            EditorGuidedTour tour = workspace.tour();
            tour.replay();
            assertTrue(tour.isActive());
            assertEquals(EditorGuidedTour.Step.MOVE_VIEW, tour.currentStep());
            assertFalse(tour.canGoBack());

            // Device-aware copy adapts between keyboard, Xbox and PlayStation controllers.
            String kbText = tour.instruction(EditorGuidedTour.Step.PAINT_GROUND, false, null);
            String xboxText = tour.instruction(EditorGuidedTour.Step.PAINT_GROUND, true, ControllerPromptStyle.forName("Xbox"));
            String psText = tour.instruction(EditorGuidedTour.Step.PAINT_GROUND, true, ControllerPromptStyle.forName("DualSense PlayStation"));
            assertNotEquals(kbText, xboxText);
            assertTrue(xboxText.contains("A"), xboxText);
            assertTrue(psText.contains("Cross"), psText);

            // Step 1: Move the view (>= 32 px).
            controller.setWorldCursor(new EditorCursorState(64, 128));
            controller.moveWorldCursor(48, 0);
            assertEquals(EditorGuidedTour.Step.PAINT_GROUND, tour.currentStep());
            assertTrue(tour.canGoBack());

            // Keyboard Alt+Left goes back a step; Alt+Right skips forward through EditorHud!
            EditorHud hud = new EditorHud(controller);
            InputHandler input = new InputHandler();
            input.handleKeyEvent(GLFW_KEY_LEFT_ALT, GLFW_PRESS);
            input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_PRESS);
            assertTrue(hud.update(input, a -> { }));
            assertEquals(EditorGuidedTour.Step.MOVE_VIEW, tour.currentStep());
            input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_RELEASE);
            input.update();
            input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
            assertTrue(hud.update(input, a -> { }));
            assertEquals(EditorGuidedTour.Step.PAINT_GROUND, tour.currentStep());
            input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_RELEASE);
            input.handleKeyEvent(GLFW_KEY_LEFT_ALT, GLFW_RELEASE);
            input.update();

            // Pause and reload from disk to prove resumability.
            tour.pause();
            assertFalse(tour.isActive());
            assertTrue(tour.isPaused());
            EditorGuidedTour reloaded = new EditorGuidedTour(workspace.hubIndex().hubRoot().resolve("tour.json"));
            assertTrue(reloaded.isPaused());
            reloaded.resume();
            assertEquals(EditorGuidedTour.Step.PAINT_GROUND, reloaded.currentStep());
            tour.resume();

            // Step 2: Paint ground.
            controller.placeBlock(0, 2, 1, 1);
            assertEquals(EditorGuidedTour.Step.PLACE_ENEMY, tour.currentStep());

            // Step 3: Place an enemy/object.
            controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
            controller.objectPalette().setObjectId(0x26);
            controller.placeObjectSpawnAtCursor();
            assertEquals(EditorGuidedTour.Step.DRAW_SPRITE, tour.currentStep());

            // Step 4: Draw in Sprite Studio.
            studio.activate();
            studio.session().create("My Bug", 16, 16, 0,
                    new CreationBehaviour.Enemy(CreationBehaviour.Movement.WALK, 0x100, 64, true, 1));
            studio.session().press(4, 4, false);
            studio.session().release();
            studio.deactivate();
            assertEquals(EditorGuidedTour.Step.PLAYTEST, tour.currentStep());

            // Step 5: Playtest.
            workspace.playtest(true);
            assertEquals(EditorGuidedTour.Step.RETURN_TO_EDITOR, tour.currentStep());

            // Step 6: Return to editor + first template clear celebration (fires once!).
            tour.recordPlaytestReturned();
            assertEquals(EditorGuidedTour.Step.SAVE_PROJECT, tour.currentStep());
            workspace.handlePlaytestCompleted(doc);
            assertTrue(tour.isCelebrationVisible());
            tour.dismissCelebration();
            workspace.handlePlaytestCompleted(doc);
            assertFalse(tour.isCelebrationVisible(), "First-clear celebration should fire only once");

            // Step 7: Save project.
            Path saveFile = projectsDir.resolve("tour-stage.ogfproject");
            workspace.saveAs();
            workspace.menu().setValue("path", saveFile.toString());
            workspace.menu().submit();
            assertNull(workspace.menu().error());
            assertEquals(EditorGuidedTour.Step.SHARE_LEVEL, tour.currentStep());

            // Opening Level Check MUST NOT complete step 8 (only real share/export finishes it!).
            workspace.openLevelCheck();
            assertEquals(EditorGuidedTour.Step.SHARE_LEVEL, tour.currentStep());
            assertFalse(tour.isCompleted());
            workspace.menu().close();

            // Real share/export completes step 8!
            workspace.recordLevelShared();
            assertTrue(tour.isCompleted());
            assertFalse(tour.isActive());
            assertNotNull(lastStatus.get());

            // Restart works cleanly even after completion.
            tour.replay();
            assertTrue(tour.isActive());
            assertEquals(EditorGuidedTour.Step.MOVE_VIEW, tour.currentStep());
        } finally {
            workspace.close();
        }
    }

    @Test
    void playtestTrailRecordsEventsBoundsMemoryAndPreservesEditorView() {
        PlaytestTrail trail = new PlaytestTrail();
        assertTrue(trail.isVisible());
        trail.rememberEditorView(320, 112, 400, 200);
        trail.beginRun();

        trail.record(100, 200, false, 0, false, false, false);
        trail.record(108, 200, false, 0, false, false, false);
        trail.record(112, 194, true, -0x680, false, false, false); // JUMP
        trail.record(130, 180, true, -0x200, true, false, false);  // HURT
        trail.record(150, 210, true, 0x300, false, true, false);   // DEATH
        trail.record(200, 200, false, 0, false, false, true);      // GOAL

        var events = trail.samples().stream().map(PlaytestTrail.Sample::event)
                .filter(e -> e != PlaytestTrail.Event.NONE).toList();
        assertEquals(java.util.List.of(
                PlaytestTrail.Event.JUMP, PlaytestTrail.Event.HURT,
                PlaytestTrail.Event.DEATH, PlaytestTrail.Event.GOAL), events);

        trail.toggleVisible();
        assertFalse(trail.isVisible());
        assertFalse(trail.isEmpty());

        var view = trail.consumeSavedEditorView();
        assertNotNull(view);
        assertEquals(320, view.cameraX());
        assertEquals(112, view.cameraY());
        assertNull(trail.consumeSavedEditorView());

        trail.beginRun();
        for (int i = 0; i < PlaytestTrail.MAX_SAMPLES + 1500; i++) {
            trail.record(i * 4, 200, false, 0, false, false, false);
        }
        assertEquals(PlaytestTrail.MAX_SAMPLES, trail.size());
    }
}
