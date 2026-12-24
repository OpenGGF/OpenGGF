package com.openggf.editor.welcome;

import com.openggf.control.ControllerPromptStyle;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.LevelEditorController;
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
import com.openggf.level.objects.creation.CreationDefinition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies Guided Tour progression driven by real editor actions and bounded Playtest Trail recording. */
class TestGuidedTourAndPlaytestTrail {
    @TempDir Path temp;

    @Test
    void tourAdvancesThroughAllEightStepsFromRealEditorActionsAndPersistsPauseResume() throws Exception {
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
            @Override public void focusWorld(int x, int y) { controller.setWorldCursor(new EditorCursorState(x, y)); }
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
            workspace.openProject(doc);
            EditorGuidedTour tour = workspace.tour();
            tour.replay();
            assertTrue(tour.isActive());
            assertEquals(EditorGuidedTour.Step.MOVE_VIEW, tour.currentStep());

            // Device-aware copy adapts between keyboard, Xbox and PlayStation controllers.
            String kbText = tour.instruction(EditorGuidedTour.Step.PAINT_GROUND, false, null);
            String xboxText = tour.instruction(EditorGuidedTour.Step.PAINT_GROUND, true, ControllerPromptStyle.forName("Xbox"));
            String psText = tour.instruction(EditorGuidedTour.Step.PAINT_GROUND, true, ControllerPromptStyle.forName("DualSense PlayStation"));
            assertNotEquals(kbText, xboxText);
            assertTrue(xboxText.contains("A"), xboxText);
            assertTrue(psText.contains("Cross"), psText);

            // Step 1: Move the view (>= 32 px).
            controller.setWorldCursor(new EditorCursorState(64, 128));
            assertEquals(EditorGuidedTour.Step.MOVE_VIEW, tour.currentStep());
            controller.moveWorldCursor(48, 0);
            assertEquals(EditorGuidedTour.Step.PAINT_GROUND, tour.currentStep());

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

            // Step 6: Return to editor.
            tour.recordPlaytestReturned();
            assertEquals(EditorGuidedTour.Step.SAVE_PROJECT, tour.currentStep());

            // Step 7: Save project.
            Path saveFile = projectsDir.resolve("tour-stage.ogfproject");
            workspace.saveAs();
            workspace.menu().setValue("path", saveFile.toString());
            workspace.menu().submit();
            assertNull(workspace.menu().error());
            assertEquals(EditorGuidedTour.Step.SHARE_LEVEL, tour.currentStep());

            // Step 8: Run Level Check / share.
            workspace.openLevelCheck();
            assertTrue(tour.isCompleted());
            assertFalse(tour.isActive());
            assertNotNull(lastStatus.get());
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

        // Walk, jump, get hurt, die, and reach goal.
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

        // Toggle visibility cleanly without losing recorded samples.
        trail.toggleVisible();
        assertFalse(trail.isVisible());
        assertFalse(trail.isEmpty());

        // Restore pre-playtest editor view once.
        var view = trail.consumeSavedEditorView();
        assertNotNull(view);
        assertEquals(320, view.cameraX());
        assertEquals(112, view.cameraY());
        assertNull(trail.consumeSavedEditorView());

        // Strictly bounded memory even on long runs.
        trail.beginRun();
        for (int i = 0; i < PlaytestTrail.MAX_SAMPLES + 1500; i++) {
            trail.record(i * 4, 200, false, 0, false, false, false);
        }
        assertEquals(PlaytestTrail.MAX_SAMPLES, trail.size());
    }
}
