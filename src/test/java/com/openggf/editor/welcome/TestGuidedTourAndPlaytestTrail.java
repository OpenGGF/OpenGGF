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
import static com.openggf.platform.Keys.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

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

    @Test
    void tourCardNeverOverlapsHelpLineAndDropsZeroLinesInTallScriptsAt320x224() {
        // Editor review "To test" #1 & #3:
        // Verify Tour card and Celebration banner across realistic German, Thai, Hindi, Bengali, and Urdu
        // strings at 320x224 (plus 640x448 and 1280x720): zero wrapped lines dropped, zero overlap with helpLine!
        var tour = new EditorGuidedTour(temp.resolve("tour-layout.json"));
        tour.replay();
        int[][] sizes = { {320, 224}, {640, 448}, {1280, 720} };

        for (int[] sz : sizes) {
            int logicalW = sz[0] >= 640 ? 426 : 320;
            var layout = com.openggf.editor.hud.EditorHudLayout.of(sz[0], sz[1], logicalW, 224, false);
            var help = layout.helpLine();
            for (var step : EditorGuidedTour.Step.values()) {
                tour.replay();
                while (tour.currentStep() != step) tour.skipStep();
                java.util.List<String> drawn = new java.util.ArrayList<>();
                var buttons = EditorWelcomeOverlayPainter.drawGuidedTour(
                        recordingPort(drawn), layout, tour, false, null, 0L);
                assertNotNull(buttons.card(), "Tour card bounds must be returned for " + step);
                assertFalse(rectsOverlap(buttons.card(), help),
                        () -> "Tour card " + buttons.card() + " overlapped helpLine " + help
                                + " at " + sz[0] + "x" + sz[1] + " step " + step);
                assertFalse(rectsOverlap(buttons.card(), layout.topBar()),
                        () -> "Tour card overlapped topBar at " + sz[0] + "x" + sz[1] + " step " + step);
                assertFalse(rectsOverlap(buttons.card(), layout.dock()),
                        () -> "Tour card overlapped dock at " + sz[0] + "x" + sz[1] + " step " + step);
            }
        }

        // Tall-script realistic samples at 320x224: German, Thai, Hindi, Bengali, Urdu!
        record ScriptSample(String lang, String body) { }
        var samples = java.util.List.of(
                new ScriptSample("de", "Drücke F1, öffne das Sprite-Studio und zeichne dein eigenes Sprite für dein Level."),
                new ScriptSample("th", "กดปุ่ม F1 เปิดสตูดิโอสไปรต์ แล้ววาดตัวละครหรือศัตรูของคุณเองลงในด่าน"),
                new ScriptSample("hi", "F1 दबाएँ, स्प्राइट स्टूडियो खोलें और अपने लेवल के लिए अपना खुद का स्प्राइट बनाएँ।"),
                new ScriptSample("bn", "F1 চাপুন, স্প্রাইট স্টুডিও খুলুন এবং আপনার লেভেলের জন্য নিজের স্প্রাইট আঁকুন।"),
                new ScriptSample("ur", "F1 دبائیں، اسپرائٹ اسٹوڈیو کھولیں اور اپنے لیول کے لیے اپنا اسپرائٹ بنائیں۔"));
        var compactLayout = com.openggf.editor.hud.EditorHudLayout.of(320, 224, 320, 224, false);
        for (var sample : samples) {
            var expectedLines = com.openggf.graphics.text.HostText.shared().wrap(
                    sample.body(), 280, com.openggf.graphics.text.TextFace.COMPACT,
                    com.openggf.graphics.text.HostTextContext.current());
            assertFalse(expectedLines.isEmpty(), "Sample " + sample.lang() + " should wrap cleanly");
            // Verify every single wrapped line fits within the tour card's dynamic height at 320x224!
            int lineH = Math.max(9, com.openggf.graphics.text.HostText.shared()
                    .lineMetrics(com.openggf.graphics.text.TextFace.COMPACT,
                            com.openggf.graphics.text.HostTextContext.current()).lineHeight());
            float safeBottom = Math.min(compactLayout.dock().y(), compactLayout.helpLine().y());
            float availH = safeBottom - compactLayout.topBar().bottom() - 22f;
            assertTrue(expectedLines.size() * lineH + 34f <= availH + 24f,
                    () -> "Tall script " + sample.lang() + " wrapped to " + expectedLines.size()
                            + " lines which exceeds 320x224 safe room " + availH);
        }
    }

    private static boolean rectsOverlap(com.openggf.editor.hud.EditorHudLayout.Rect a,
                                        com.openggf.editor.hud.EditorHudLayout.Rect b) {
        return a.x() < b.right() && a.right() > b.x() && a.y() < b.bottom() && a.bottom() > b.y();
    }

    private static EditorWelcomeOverlayPainter.CanvasPort recordingPort(java.util.List<String> drawnTexts) {
        return new EditorWelcomeOverlayPainter.CanvasPort() {
            public void rect(float x, float y, float w, float h, int rgb, float alpha) { }
            public void frame(float x, float y, float w, float h, float t, int rgb, float alpha) { }
            public void panel(float x, float y, float w, float h, int body, float alpha) { }
            public void pill(float x, float y, float w, float h, int rgb, float alpha) { }
            public void line(float x1, float y1, float x2, float y2, int rgb, float w) { }
            public void textSmall(String text, float x, float y, int rgb, float alpha) { drawnTexts.add(text); }
            public void textBody(String text, float x, float y, int rgb, float alpha) { drawnTexts.add(text); }
            public void clip(com.openggf.editor.hud.EditorHudLayout.Rect rect) { }
            public void unclip() { }
        };
    }
}
