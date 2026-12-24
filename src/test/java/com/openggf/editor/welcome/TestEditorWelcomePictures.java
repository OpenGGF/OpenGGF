package com.openggf.editor.welcome;

import com.openggf.control.ControllerPromptStyle;
import com.openggf.editor.hud.EditorHudWelcomeTestAccess;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.i18n.UiLocalePreviewOverlay;
import com.openggf.i18n.UiLocaleState;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Level;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Offscreen visual proof for every welcome-lane surface at 1280x720 and 320x224-class,
 * in English and German (with realistic ~40% longer German translations for the new ARB keys).
 */
@Isolated
class TestEditorWelcomePictures {
    @TempDir Path temp;

    private Path outputDir() {
        String configured = System.getProperty("openggf.welcome.pictures");
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        return temp.resolve("welcome-pictures");
    }

    @Test
    void captureAllWelcomeScreensInEnglishAndGerman() throws Exception {
        Path outDir = outputDir();
        Files.createDirectories(outDir);
        UiLocaleState savedLocale = UiLocaleState.capture();
        try {
            // Prepare real rendered thumbnails for the full-hub showcase.
            Path thumbDir = temp.resolve("thumbs");
            Files.createDirectories(thumbDir);
            Path thumb1 = thumbDir.resolve("t1.png");
            Path thumb2 = thumbDir.resolve("t2.png");
            Path thumb3 = thumbDir.resolve("t3.png");
            var doc1 = TestProjectSafetyAndHub.samplePlayableDocument("Emerald Sprint", GameId.S2);
            var doc2 = TestProjectSafetyAndHub.samplePlayableDocument("Green Hill Dash", GameId.S1);
            var doc3 = TestProjectSafetyAndHub.samplePlayableDocument("Angel Skyway", GameId.S3K);
            ProjectThumbnailRenderer.writePngAtomic(thumb1, ProjectThumbnailRenderer.render(doc1.metadata(), doc1.level()));
            ProjectThumbnailRenderer.writePngAtomic(thumb2, ProjectThumbnailRenderer.render(doc2.metadata(), doc2.level()));
            ProjectThumbnailRenderer.writePngAtomic(thumb3, ProjectThumbnailRenderer.render(doc3.metadata(), doc3.level()));

            long now = 1_700_000_000_000L;
            List<ProjectHubIndex.ProjectEntry> sampleProjects = List.of(
                    new ProjectHubIndex.ProjectEntry(temp.resolve("emerald-sprint.ogfproject"), "Emerald Sprint", GameId.S2, now - 120_000L, thumb1),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("green-hill-dash.ogfproject"), "Green Hill Dash", GameId.S1, now - 3_600_000L * 2, thumb2),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("angel-skyway.ogfproject"), "Angel Skyway", GameId.S3K, now - 86_400_000L * 2, thumb3),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("sky-islands.ogfproject"), "Sky Islands", GameId.S2, now - 86_400_000L * 4, thumb1),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("rolling-hills.ogfproject"), "Rolling Hills", GameId.S1, now - 86_400_000L * 6, thumb2),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("loop-dash.ogfproject"), "Loop Dash", GameId.S3K, now - 86_400_000L * 8, thumb3),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("extra-stage.ogfproject"), "Starlight Run", GameId.S1, now - 86_400_000L * 10, thumb1));
            var recovery = new ProjectSafetyService.RecoveryInfo(
                    "Emerald Sprint Draft", GameId.S2, temp.resolve("emerald-sprint.ogfproject"),
                    now - 180_000L, ProjectSafetyService.Reason.PRE_PLAYTEST,
                    temp.resolve("recovery.ogfproject"), thumb1);

            PlaytestTrail sampleTrail = buildSampleTrail();

            for (String lang : List.of("en", "de")) {
                activateLanguage(lang);
                for (int[] size : new int[][]{{1280, 720}, {320, 224}}) {
                    int w = size[0], h = size[1];
                    int menuW = w >= 1280 ? 426 : 320;
                    String suffix = lang + "-" + w + "x" + h + ".png";

                    try (var ctx = PresentationOffscreenTestContext.openConfigured(w, h,
                            PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
                        var menuRenderer = new EditorProjectMenuRenderer();
                        try {
                            // 1. Hub (empty)
                            captureMenu(menuRenderer, w, h, menuW, menu -> menu.showCustom("Hub",
                                    new ProjectHubScreen(List.of(), null, 0, noopCallbacks(), now)),
                                    "hub-empty-" + suffix);

                            // 2. Hub (full, with cards + recovery banner + deleted count)
                            captureMenu(menuRenderer, w, h, menuW, menu -> menu.showCustom("Hub",
                                    new ProjectHubScreen(sampleProjects, recovery, 2, noopCallbacks(), now)),
                                    "hub-full-" + suffix);

                            // 3. New project (3 choices)
                            EditorProjectWorkspace ws = dummyWorkspace(temp.resolve("ws-" + lang + "-" + w));
                            try {
                                ws.openNewProjectWizard();
                                copyAndRender(menuRenderer, ws.menu(), w, h, menuW, "new-project-" + suffix);
                            } finally {
                                ws.close();
                            }

                            // 4. Level check (Ready to share & With findings)
                            var readyReport = EditorLevelCheck.check(doc1);
                            captureMenu(menuRenderer, w, h, menuW, menu -> menu.showCustom("Check",
                                    new EditorLevelCheckScreen(readyReport, f -> { })),
                                    "level-check-ready-" + suffix);

                            var brokenDoc = TestProjectSafetyAndHub.samplePlayableDocument("Broken Stage", GameId.S2);
                            for (int y = 0; y < brokenDoc.level().getMap().getHeight(); y++) {
                                for (int x = 0; x < brokenDoc.level().getMap().getWidth(); x++) {
                                    brokenDoc.level().setBlockInMap(0, x, y, 0);
                                }
                            }
                            for (ObjectSpawn obj : List.copyOf(brokenDoc.level().getObjects())) {
                                brokenDoc.level().removeObjectSpawn(obj);
                            }
                            var findingsReport = EditorLevelCheck.check(brokenDoc);
                            captureMenu(menuRenderer, w, h, menuW, menu -> menu.showCustom("Check",
                                    new EditorLevelCheckScreen(findingsReport, f -> { })),
                                    "level-check-issues-" + suffix);

                            // 5. Guided tour: every step (1..8) + Playtest Trail!
                            // Render steps 1..4 with keyboard prompts, steps 5..8 alternating pad prompts to prove device adaptation.
                            EditorGuidedTour tour = new EditorGuidedTour(temp.resolve("tour-" + lang + "-" + w + ".json"));
                            tour.replay();
                            for (int s = 1; s <= tour.totalSteps(); s++) {
                                boolean pad = (s % 2 == 0);
                                ControllerPromptStyle style = s == 4 ? ControllerPromptStyle.forName("DualSense PlayStation")
                                        : ControllerPromptStyle.forName("Xbox");
                                RgbaImage img = EditorHudWelcomeTestAccess.renderTourAndTrail(
                                        w, h, tour, sampleTrail, pad, style);
                                assertNonBlank(img, "tour-step-" + s + "-" + suffix);
                                ScreenshotCapture.savePNG(img, outDir.resolve("tour-step-" + s + "-" + suffix));
                                tour.skipStep();
                            }
                        } finally {
                            menuRenderer.close();
                        }
                    }
                }
            }
        } finally {
            savedLocale.restore();
        }
    }

    private void captureMenu(EditorProjectMenuRenderer renderer, int fbW, int fbH, int menuW,
                             java.util.function.Consumer<EditorProjectMenu> setup, String fileName) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        setup.accept(menu);
        if (fileName == null) return;
        copyAndRender(renderer, menu, fbW, fbH, menuW, fileName);
        menu.close();
    }

    private void copyAndRender(EditorProjectMenuRenderer renderer, EditorProjectMenu menu,
                               int fbW, int fbH, int menuW, String fileName) throws Exception {
        float[] proj = new float[16];
        OrthoMatrix.ortho2D(proj, 0, menuW, 0, 224);
        glViewport(0, 0, fbW, fbH);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glClearColor(0.02f, 0.04f, 0.12f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        renderer.render(menu, proj, menuW);
        RgbaImage img = ScreenshotCapture.captureFramebuffer(fbW, fbH);
        assertNonBlank(img, fileName);
        ScreenshotCapture.savePNG(img, outputDir().resolve(fileName));
    }

    private static void assertNonBlank(RgbaImage img, String label) {
        int first = img.argb(0, 0);
        boolean varied = false;
        for (int y = 0; y < img.height() && !varied; y += 4) {
            for (int x = 0; x < img.width(); x += 4) {
                if (img.argb(x, y) != first) { varied = true; break; }
            }
        }
        assertTrue(varied, "Rendered image must not be blank: " + label);
    }

    private static PlaytestTrail buildSampleTrail() {
        PlaytestTrail trail = new PlaytestTrail();
        trail.beginRun();
        for (int x = 24; x <= 96; x += 6) trail.record(x, 146, false, 0, false, false, false);
        // Jump arc over gap.
        trail.record(102, 138, true, -0x680, false, false, false);
        trail.record(114, 120, true, -0x400, false, false, false);
        trail.record(130, 112, true, -0x100, false, false, false);
        trail.record(146, 122, true, 0x200, false, false, false);
        trail.record(160, 146, false, 0, false, false, false);
        // Hurt + recover + goal.
        trail.record(184, 146, false, 0, true, false, false);
        trail.record(208, 136, true, -0x200, false, false, false);
        trail.record(232, 146, false, 0, false, false, false);
        trail.record(264, 146, false, 0, false, false, true);
        return trail;
    }

    private static ProjectHubScreen.Callbacks noopCallbacks() {
        return new ProjectHubScreen.Callbacks() {
            public void onNewProject() { }
            public void onOpenFile() { }
            public void onOpenProject(ProjectHubIndex.ProjectEntry entry) { }
            public void onCardOptions(ProjectHubIndex.ProjectEntry entry) { }
            public void onOpenTrash() { }
            public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo r) { }
            public void onDiscardRecovery() { }
        };
    }

    private static EditorProjectWorkspace dummyWorkspace(Path root) {
        GameModule mod = new Sonic2GameModule();
        return new EditorProjectWorkspace(new EditorProjectWorkspace.Host() {
            public GameModule selectGame(GameId game) { return mod; }
            public GameModule currentModule() { return mod; }
            public Level loadLibrary(int zone, int act) { return new TestProjectSafetyAndHub.SyntheticLevel(); }
            public String sourceFingerprint() { return "test"; }
            public EditorCursorState cursor() { return new EditorCursorState(64, 64); }
            public void finishPendingEdits() { }
            public void showDocument(EditorProjectDocument document) { }
            public void playtest(EditorProjectDocument document, boolean fromCursor) { }
            public void closeDocument() { }
            public void menuClosed(EditorProjectDocument document) { }
            public void execute(com.openggf.editor.EditorCommand command) { }
            public void status(String message) { }
        }, root);
    }

    /**
     * Switches to English or realistic German (for visual verification without editing
     * {@code src/main/resources/i18n/locales/}, which belongs to the L9 languages lane).
     */
    private static void activateLanguage(String lang) throws Exception {
        if ("de".equals(lang)) {
            UiLocalePreviewOverlay.install("de", GERMAN_PREVIEW);
        } else {
            UiMessages.selectLanguage(lang);
        }
    }

    private static final Map<String, String> GERMAN_PREVIEW = buildGermanPreview();

    private static Map<String, String> buildGermanPreview() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("editor.welcome.hub.title", "Projektzentrale");
        m.put("editor.welcome.hub.empty_title", "Noch keine Projekte");
        m.put("editor.welcome.hub.empty_body", "Wähle eine Vorlage und erstelle in wenigen Minuten dein erstes Level.");
        m.put("editor.welcome.hub.action_continue", "Fortsetzen");
        m.put("editor.welcome.hub.action_new", "Neues Projekt");
        m.put("editor.welcome.hub.action_open", "Datei öffnen");
        m.put("editor.welcome.hub.action_trash", "Papierkorb");
        m.put("editor.welcome.hub.badge_recovery", "RETTUNG");
        m.put("editor.welcome.hub.recovery_title", "Ungesicherte Arbeit retten");
        m.put("editor.welcome.hub.recovery_meta", "{name} - {when}");
        m.put("editor.welcome.hub.recovery_restore", "Herstellen");
        m.put("editor.welcome.hub.recovery_discard", "Verwerfen");
        m.put("editor.welcome.hub.hint_actions", "OPTIONEN");
        m.put("editor.welcome.hub.hint_page", "SEITE");
        m.put("editor.welcome.time.just_now", "Gerade eben");
        m.put("editor.welcome.time.minutes_ago", "vor {count} Min.");
        m.put("editor.welcome.time.hours_ago", "vor {count} Std.");
        m.put("editor.welcome.time.days_ago", "vor {count} Tagen");
        m.put("editor.welcome.new.title", "Neues Projekt");
        m.put("editor.welcome.new.field_game", "Spiel");
        m.put("editor.welcome.new.field_template", "Startvorlage");
        m.put("editor.welcome.new.field_name", "Projektname");
        m.put("editor.welcome.new.submit", "Projekt erstellen");
        m.put("editor.welcome.template.flat_ground", "Flacher Boden");
        m.put("editor.welcome.template.flat_ground_note", "Gerade Strecke mit Ringen und einem Ziel am Ende.");
        m.put("editor.welcome.template.hills", "Sanfte Hügel");
        m.put("editor.welcome.template.sky_platforms", "Himmelsinseln");
        m.put("editor.welcome.template.loop_run", "Looping-Strecke");
        m.put("editor.welcome.template.empty", "Leere Fläche");
        m.put("editor.welcome.template.stock_copy", "Kopie eines Original-Akts");
        m.put("editor.welcome.default_name.flat_ground", "Sonnige Strecke");
        m.put("editor.welcome.check.title", "Level-Prüfung");
        m.put("editor.welcome.check.ready_title", "Bereit zum Teilen");
        m.put("editor.welcome.check.ready_body", "Startpunkt, Boden, Ziel und Objektgrafiken sind alle in Ordnung.");
        m.put("editor.welcome.check.fix_needed", "{count, plural, one {# Punkt vor dem Teilen beheben} other {# Punkte vor dem Teilen beheben}}");
        m.put("editor.welcome.check.jump_hint", "Wähle einen Eintrag, um direkt dorthin zu springen.");
        m.put("editor.welcome.check.jump_action", "SPRINGEN");
        m.put("editor.welcome.check.no_ground_title", "Kein Boden unter dem Start");
        m.put("editor.welcome.check.no_ground_guide", "Male festen Boden unter den Start, damit die Figur landen kann.");
        m.put("editor.welcome.check.no_goal_title", "Noch kein Ziel vorhanden");
        m.put("editor.welcome.check.no_goal_guide", "Setze ein Schild oder Ziel in die Nähe des Level-Endes.");
        m.put("editor.welcome.tour.badge", "TOUR {step}/{total}");
        m.put("editor.welcome.tour.skip", "Weiter");
        m.put("editor.welcome.tour.hide", "Pausieren");
        m.put("editor.welcome.tour.step_move_title", "Ansicht bewegen");
        m.put("editor.welcome.tour.step_move_kb", "Nutze die Pfeiltasten oder mittlere Maustaste zum Bewegen.");
        m.put("editor.welcome.tour.step_paint_title", "Boden malen");
        m.put("editor.welcome.tour.step_paint_pad", "Drücke {confirm}, um einen Block ins Level zu malen.");
        m.put("editor.welcome.tour.step_enemy_title", "Gegner platzieren");
        m.put("editor.welcome.tour.step_enemy_kb", "Drücke O für Objekte und dann Leertaste oder Klick.");
        m.put("editor.welcome.tour.step_sprite_title", "Im Sprite Studio zeichnen");
        m.put("editor.welcome.tour.step_sprite_pad", "Drücke {menu}, öffne Sprite Studio und zeichne ein Sprite.");
        m.put("editor.welcome.tour.step_play_title", "Level ausprobieren");
        m.put("editor.welcome.tour.step_play_kb", "Drücke Umschalt+Tab ab Cursor oder F5 ab Startpunkt.");
        m.put("editor.welcome.tour.step_return_title", "Zurück zum Bearbeiten");
        m.put("editor.welcome.tour.step_return_pad", "Erreiche das Ziel oder pausiere für die Rückkehr.");
        m.put("editor.welcome.tour.step_save_title", "Projekt speichern");
        m.put("editor.welcome.tour.step_save_kb", "Drücke Strg+S, um deine Projektdatei sicher zu speichern.");
        m.put("editor.welcome.tour.step_share_title", "Prüfen und teilen");
        m.put("editor.welcome.tour.step_share_pad", "Drücke {menu} und starte die Level-Prüfung zum Teilen.");
        return Map.copyOf(m);
    }
}
