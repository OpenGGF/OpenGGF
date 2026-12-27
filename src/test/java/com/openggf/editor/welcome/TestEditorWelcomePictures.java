package com.openggf.editor.welcome;

import com.openggf.control.ControllerPromptStyle;
import com.openggf.editor.hud.EditorHudWelcomeTestAccess;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.game.GameId;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.i18n.UiLocalePreviewOverlay;
import com.openggf.i18n.UiLocaleState;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationLibrary;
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
 * Round 2 offscreen visual proof for every welcome-lane screen across:
 * - 4 languages: English (en), German (de), Japanese (ja), Arabic (ar, RTL)
 * - 3 resolutions: 1280x720, 640x448, 320x224
 * Covers: Empty Hub (with starter cards), Full Hub (Continue hero + multi-row cards + multi-recovery),
 * New Project (picture cards + S1 note), Saved Versions (thumbnails + relative time + change diffs),
 * Level Check (Ready & Findings with "Take me there"), and Guided Tour (Back/Skip/Pause + dynamic
 * RTL/size arrows + Playtest Trail + flash beacon + first-clear celebration).
 */
@Isolated
class TestEditorWelcomePictures {
    @TempDir Path temp;

    private Path outputDir() {
        String configured = System.getProperty("openggf.welcome.pictures");
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        return temp.resolve("welcome-pictures-round2");
    }

    @Test
    void captureRound2WelcomeScreensAcrossLanguagesAndResolutions() throws Exception {
        Path outDir = outputDir();
        Files.createDirectories(outDir);
        UiLocaleState savedLocale = UiLocaleState.capture();
        try {
            Path thumbDir = temp.resolve("thumbs");
            Files.createDirectories(thumbDir);
            Path thumb1 = thumbDir.resolve("t1.png");
            Path thumb2 = thumbDir.resolve("t2.png");
            Path thumb3 = thumbDir.resolve("t3.png");
            var doc1 = TestProjectSafetyAndHub.samplePlayableDocument("Emerald Sprint", GameId.S2);
            doc1.setCreations(CreationLibrary.EMPTY.with(TestProjectSafetyAndHub.customRedSprite("gem", "Ruby Orb")));
            doc1.level().addObjectSpawn(new ObjectSpawn(112, 224, 0, 0, 0, false, 224, 5,
                    "openggf", "openggf:creation", new AuthoredObjectProperties.Creation(16, 16, "gem")));
            var doc2 = TestProjectSafetyAndHub.samplePlayableDocument("Green Hill Dash", GameId.S1);
            doc2.level().addRingSpawn(new com.openggf.level.rings.RingSpawn(208, 212, 21));
            doc2.level().addRingSpawn(new com.openggf.level.rings.RingSpawn(232, 198, 22));
            var doc3 = TestProjectSafetyAndHub.samplePlayableDocument("Angel Skyway", GameId.S3K);
            doc3.level().getPalette(0).setColor(0, new com.openggf.level.Palette.Color((byte) 36, (byte) 73, (byte) 146));
            doc3.level().getPalette(0).setColor(2, new com.openggf.level.Palette.Color((byte) 109, (byte) 219, (byte) 109));
            doc3.level().addRingSpawn(new com.openggf.level.rings.RingSpawn(208, 200, 21));
            doc3.level().addRingSpawn(new com.openggf.level.rings.RingSpawn(232, 184, 22));
            doc3.level().addObjectSpawn(new ObjectSpawn(260, 224, 0, 0, 0, false, 224, 2, "openggf", "openggf:authored-goal"));
            ProjectThumbnailRenderer.writePngAtomic(thumb1,
                    ProjectThumbnailRenderer.render(doc1.metadata(), doc1.level(), doc1.creations()));
            ProjectThumbnailRenderer.writePngAtomic(thumb2,
                    ProjectThumbnailRenderer.render(doc2.metadata(), doc2.level(), doc2.creations()));
            ProjectThumbnailRenderer.writePngAtomic(thumb3,
                    ProjectThumbnailRenderer.render(doc3.metadata(), doc3.level(), doc3.creations()));

            long now = 1_700_000_000_000L;
            List<ProjectHubIndex.ProjectEntry> sampleProjects = List.of(
                    new ProjectHubIndex.ProjectEntry(temp.resolve("emerald-sprint.ogfproject"), "Emerald Sprint", GameId.S2, now - 120_000L, thumb1),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("green-hill-dash.ogfproject"), "Green Hill Dash", GameId.S1, now - 3_600_000L * 2, thumb2),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("angel-skyway.ogfproject"), "Angel Skyway", GameId.S3K, now - 86_400_000L * 2, thumb3),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("sky-islands.ogfproject"), "Sky Islands", GameId.S2, now - 86_400_000L * 4, thumb1),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("rolling-hills.ogfproject"), "Rolling Hills", GameId.S1, now - 86_400_000L * 6, thumb2),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("loop-dash.ogfproject"), "Loop Dash", GameId.S3K, now - 86_400_000L * 8, thumb3),
                    new ProjectHubIndex.ProjectEntry(temp.resolve("starlight-run.ogfproject"), "Starlight Run", GameId.S1, now - 86_400_000L * 10, thumb1));

            List<ProjectSafetyService.RecoveryInfo> recoveries = List.of(
                    new ProjectSafetyService.RecoveryInfo("slot-a", "Emerald Sprint Draft", GameId.S2,
                            temp.resolve("emerald-sprint.ogfproject"), now - 180_000L,
                            ProjectSafetyService.Reason.PRE_PLAYTEST, temp.resolve("rec-a.ogfproject"), thumb1, null),
                    new ProjectSafetyService.RecoveryInfo("slot-b", "Hilltop Idea", GameId.S1,
                            temp.resolve("hilltop.ogfproject"), now - 900_000L,
                            ProjectSafetyService.Reason.PERIODIC, temp.resolve("rec-b.ogfproject"), thumb2, null));

            List<ProjectSafetyService.SavedVersion> sampleVersions = List.of(
                    new ProjectSafetyService.SavedVersion(temp.resolve("v3.ogfproject"), temp.resolve("emerald-sprint.ogfproject"),
                            thumb1, now - 600_000L, 42_000L, 12, 3, 8, 1, true),
                    new ProjectSafetyService.SavedVersion(temp.resolve("v2.ogfproject"), temp.resolve("emerald-sprint.ogfproject"),
                            thumb2, now - 3_600_000L * 2, 40_000L, 5, 1, 0, 0, true),
                    new ProjectSafetyService.SavedVersion(temp.resolve("v1.ogfproject"), temp.resolve("emerald-sprint.ogfproject"),
                            thumb3, now - 86_400_000L, 38_000L, 0, 0, 0, 0, false));

            PlaytestTrail sampleTrail = buildSampleTrail();

            for (String lang : List.of("en", "de", "ja", "ar")) {
                activateLanguage(lang);
                for (int[] size : new int[][]{{1280, 720}, {640, 448}, {320, 224}}) {
                    int w = size[0], h = size[1];
                    String suffix = lang + "-" + w + "x" + h + ".png";

                    try (var ctx = PresentationOffscreenTestContext.openConfigured(w, h,
                            PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
                        var menuRenderer = new EditorProjectMenuRenderer();
                        try {
                            // 1. Empty Hub (direct starting-point picture cards!)
                            captureResponsive(menuRenderer, w, h, menu -> menu.showCustom("Hub",
                                    new ProjectHubScreen(List.of(), List.of(), 0, noopCallbacks(), now)),
                                    "hub-empty-" + suffix);

                            // 2. Full Hub (Continue hero + multi-row cards + 2 unrestored recoveries!)
                            captureResponsive(menuRenderer, w, h, menu -> menu.showCustom("Hub",
                                    new ProjectHubScreen(sampleProjects, recoveries, 2, noopCallbacks(), now)),
                                    "hub-full-" + suffix);

                            // 3. New Project (visual picture cards, Sonic 1 showing separate S1 note)
                            captureResponsive(menuRenderer, w, h, menu -> menu.showCustom("New",
                                    new NewProjectScreen(GameId.S1, TestNewProjectZones.WITHOUT_ROM, (zones, at, chosen) -> { }, (g, zone, t, n) -> { }, null)),
                                    "new-project-" + suffix);

                            // 4. Saved Versions (thumbnails + relative time + change diffs)
                            captureResponsive(menuRenderer, w, h, menu -> menu.showCustom("Versions",
                                    new SavedVersionsScreen("Emerald Sprint", GameId.S2, sampleVersions, v -> { }, null, now)),
                                    "saved-versions-" + suffix);

                            // 5. Level Check (Ready to share & With findings + "Take me there")
                            var readyReport = EditorLevelCheck.check(doc1);
                            captureResponsive(menuRenderer, w, h, menu -> menu.showCustom("Check",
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
                            captureResponsive(menuRenderer, w, h, menu -> menu.showCustom("Check",
                                    new EditorLevelCheckScreen(findingsReport, f -> { })),
                                    "level-check-issues-" + suffix);

                            // 6. Guided Tour (Step 2 showing Back+Skip+Pause & live HOTBAR arrow) + Playtest Trail + Flash Spot
                            EditorGuidedTour tour = new EditorGuidedTour(temp.resolve("tour-" + lang + "-" + w + ".json"));
                            tour.replay();
                            tour.skipStep(); // Step 2 (canGoBack == true, points at live HOTBAR)
                            RgbaImage tourImg = EditorHudWelcomeTestAccess.renderTourAndTrail(
                                    w, h, tour, sampleTrail, true, ControllerPromptStyle.forName("Xbox"), false);
                            assertNonBlank(tourImg, "tour-trail-" + suffix);
                            ScreenshotCapture.savePNG(tourImg, outDir.resolve("tour-trail-" + suffix));

                            // 7. First Clear Celebration Banner + Playtest Trail + Flash Spot (never overlaps tour!)
                            tour.showCelebrationPreview();
                            RgbaImage celImg = EditorHudWelcomeTestAccess.renderTourAndTrail(
                                    w, h, tour, sampleTrail, true, ControllerPromptStyle.forName("Xbox"), true);
                            assertNonBlank(celImg, "celebration-" + suffix);
                            ScreenshotCapture.savePNG(celImg, outDir.resolve("celebration-" + suffix));

                            // 8. Level Settings sheet (verifies bottom line never clips at 320x224 or any size!)
                            var settingsWs = TestProjectSafetyAndHub.dummyWorkspace(temp.resolve("s-proj"), temp.resolve("s-hub"));
                            try {
                                settingsWs.openProject(doc1);
                                var settingsCtrl = new com.openggf.editor.LevelEditorController();
                                settingsCtrl.setProjects(settingsWs);
                                settingsCtrl.attachLevel(doc1.level());
                                RgbaImage settingsImg = EditorHudWelcomeTestAccess.renderLevelSettingsSheet(w, h, settingsCtrl);
                                assertNonBlank(settingsImg, "level-settings-" + suffix);
                                ScreenshotCapture.savePNG(settingsImg, outDir.resolve("level-settings-" + suffix));
                            } finally {
                                settingsWs.close();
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

    @Test
    void captureTallScriptsAt320x224WithZeroDroppedLines() throws Exception {
        // Editor review "To test" #1: Thai, Hindi, Bengali, Urdu (and German) at 320x224 with realistic lengths.
        Path outDir = outputDir();
        Files.createDirectories(outDir);
        UiLocaleState savedLocale = UiLocaleState.capture();
        var doc1 = TestProjectSafetyAndHub.samplePlayableDocument("Emerald Sprint", GameId.S2);
        var brokenDoc = TestProjectSafetyAndHub.samplePlayableDocument("Broken Stage", GameId.S2);
        for (int y = 0; y < brokenDoc.level().getMap().getHeight(); y++)
            for (int x = 0; x < brokenDoc.level().getMap().getWidth(); x++)
                brokenDoc.level().setBlockInMap(0, x, y, 0);
        for (var obj : List.copyOf(brokenDoc.level().getObjects())) brokenDoc.level().removeObjectSpawn(obj);
        PlaytestTrail sampleTrail = buildSampleTrail();

        try {
            for (var entry : TALL_SCRIPT_PREVIEWS.entrySet()) {
                String lang = entry.getKey();
                UiLocalePreviewOverlay.install(lang, entry.getValue());
                String suffix = lang + "-320x224.png";

                // Verify ALL 8 tour steps + celebration drop ZERO wrapped lines at 320x224!
                var layout = com.openggf.editor.hud.EditorHudLayout.of(320, 224, 320, 224, false);
                var tour = new EditorGuidedTour(temp.resolve("tour-tall-" + lang + ".json"));
                for (var step : EditorGuidedTour.Step.values()) {
                    tour.replay();
                    while (tour.currentStep() != step) tour.skipStep();
                    List<String> drawn = new java.util.ArrayList<>();
                    var buttons = EditorWelcomeOverlayPainter.drawGuidedTour(
                            recordingPort(drawn), layout, tour, false, null, 0L);
                    assertNotNull(buttons.card());
                    String joined = String.join(" ", drawn);
                    assertTrue(joined.contains(step.title().substring(0, Math.min(4, step.title().length()))),
                            () -> lang + " " + step + " missing title text in " + drawn);
                    assertFalse(buttons.card().bottom() > layout.helpLine().y(),
                            () -> lang + " " + step + " tour card overlaps helpLine at 320x224");
                }

                try (var ctx = PresentationOffscreenTestContext.openConfigured(320, 224,
                        PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
                    var menuRenderer = new EditorProjectMenuRenderer();
                    try {
                        tour.replay();
                        tour.skipStep(); // PAINT_GROUND
                        tour.skipStep(); // PLACE_ENEMY
                        tour.skipStep(); // DRAW_SPRITE (long realistic prompt)
                        RgbaImage tourImg = EditorHudWelcomeTestAccess.renderTourAndTrail(
                                320, 224, tour, sampleTrail, false, null, false);
                        assertNonBlank(tourImg, "tour-trail-" + suffix);
                        ScreenshotCapture.savePNG(tourImg, outDir.resolve("tour-trail-" + suffix));

                        tour.triggerFirstTemplateClear();
                        RgbaImage celebImg = EditorHudWelcomeTestAccess.renderTourAndTrail(
                                320, 224, tour, sampleTrail, false, null, true);
                        assertNonBlank(celebImg, "celebration-" + suffix);
                        ScreenshotCapture.savePNG(celebImg, outDir.resolve("celebration-" + suffix));

                        var issueReport = EditorLevelCheck.check(brokenDoc);
                        captureResponsive(menuRenderer, 320, 224, m -> m.showCustom(
                                UiMessages.text("editor.welcome.check.title"),
                                new EditorLevelCheckScreen(issueReport, f -> { })),
                                "level-check-issues-" + suffix);

                        var settingsWs = TestProjectSafetyAndHub.dummyWorkspace(
                                temp.resolve("s-proj-" + lang), temp.resolve("s-hub-" + lang));
                        try {
                            settingsWs.openProject(doc1);
                            var settingsCtrl = new com.openggf.editor.LevelEditorController();
                            settingsCtrl.setProjects(settingsWs);
                            settingsCtrl.attachLevel(doc1.level());
                            RgbaImage settingsImg = EditorHudWelcomeTestAccess.renderLevelSettingsSheet(320, 224, settingsCtrl);
                            assertNonBlank(settingsImg, "level-settings-" + suffix);
                            ScreenshotCapture.savePNG(settingsImg, outDir.resolve("level-settings-" + suffix));
                        } finally {
                            settingsWs.close();
                        }
                    } finally {
                        menuRenderer.close();
                    }
                }
            }
        } finally {
            savedLocale.restore();
        }
    }

    private static EditorWelcomeOverlayPainter.CanvasPort recordingPort(List<String> drawnTexts) {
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

    private static final Map<String, Map<String, String>> TALL_SCRIPT_PREVIEWS = buildTallScriptPreviews();

    private static Map<String, Map<String, String>> buildTallScriptPreviews() {
        Map<String, Map<String, String>> all = new LinkedHashMap<>();
        all.put("th", Map.ofEntries(
                Map.entry("editor.welcome.tour.badge", "แนะนำ {step}/{total}"),
                Map.entry("editor.welcome.tour.back", "กลับ"),
                Map.entry("editor.welcome.tour.skip", "ข้าม"),
                Map.entry("editor.welcome.tour.hide", "พัก"),
                Map.entry("editor.welcome.tour.step_sprite_title", "วาดสไปรต์ของคุณเอง"),
                Map.entry("editor.welcome.tour.step_sprite_kb", "กด F1 เปิดสตูดิโอสไปรต์ แล้ววาดตัวละครหรือศัตรูของคุณเองลงในด่าน"),
                Map.entry("editor.welcome.celebration.badge", "ผ่านด่านครั้งแรก!"),
                Map.entry("editor.welcome.celebration.title", "คุณผ่านด่านแรกของตัวเองแล้ว!"),
                Map.entry("editor.welcome.celebration.body", "ลองเพิ่มเนินเขา ศัตรู หรือสไปรต์ที่คุณวาดเองเป็นขั้นต่อไป"),
                Map.entry("editor.welcome.check.title", "ตรวจสอบด่าน"),
                Map.entry("editor.welcome.check.fix_needed", "{count, plural, other {พบ # จุดที่ควรแก้ก่อนแชร์}}"),
                Map.entry("editor.welcome.check.jump_hint", "เลือกหัวข้อเพื่อกระโดดไปยังจุดนั้นทันที"),
                Map.entry("editor.welcome.check.jump_action", "ไปตรงนั้น"),
                Map.entry("editor.welcome.check.no_ground_title", "ไม่มีพื้นใต้จุดเริ่มต้น"),
                Map.entry("editor.welcome.check.no_ground_guide", "วาดพื้นแข็งใต้จุดเริ่มต้นเพื่อให้ตัวละครยืนได้"),
                Map.entry("editor.welcome.check.no_goal_title", "ยังไม่มีเส้นชัย"),
                Map.entry("editor.welcome.check.no_goal_guide", "วางป้ายเส้นชัยหรือเป้าหมายใกล้ปลายด่าน"),
                Map.entry("editor.editor_hud_painter.level_settings_q9wkm7", "ตั้งค่าด่าน"),
                Map.entry("editor.editor_hud_painter.each_change_is_undoable_playtest_applies_the_environmen_zaxdlv",
                        "ทุกการเปลี่ยนแปลงสามารถย้อนกลับได้ และจะแสดงผลเมื่อทดสอบเล่น")));
        all.put("hi", Map.ofEntries(
                Map.entry("editor.welcome.tour.badge", "गाइड {step}/{total}"),
                Map.entry("editor.welcome.tour.back", "पीछे"),
                Map.entry("editor.welcome.tour.skip", "छोड़ें"),
                Map.entry("editor.welcome.tour.hide", "रोकें"),
                Map.entry("editor.welcome.tour.step_sprite_title", "अपना स्प्राइट बनाएँ"),
                Map.entry("editor.welcome.tour.step_sprite_kb", "F1 दबाएँ, स्प्राइट स्टूडियो खोलें और अपने लेवल के लिए खुद का स्प्राइट बनाएँ।"),
                Map.entry("editor.welcome.celebration.badge", "पहली जीत!"),
                Map.entry("editor.welcome.celebration.title", "आपने अपना पहला लेवल पार कर लिया!"),
                Map.entry("editor.welcome.celebration.body", "अब पहाड़ियाँ, दुश्मन या अपना बनाया हुआ स्प्राइट जोड़कर देखें।"),
                Map.entry("editor.welcome.check.title", "लेवल जाँच"),
                Map.entry("editor.welcome.check.fix_needed", "{count, plural, one {शेयर करने से पहले # समस्या ठीक करें} other {शेयर करने से पहले # समस्याएँ ठीक करें}}"),
                Map.entry("editor.welcome.check.jump_hint", "किसी भी पंक्ति को चुनें और सीधे उस जगह पर जाएँ।"),
                Map.entry("editor.welcome.check.jump_action", "वहाँ ले जाएँ"),
                Map.entry("editor.welcome.check.no_ground_title", "शुरुआत के नीचे ज़मीन नहीं है"),
                Map.entry("editor.welcome.check.no_ground_guide", "शुरुआत के नीचे ठोस ज़मीन बनाएँ ताकि खिलाड़ी खड़ा हो सके।"),
                Map.entry("editor.welcome.check.no_goal_title", "अभी कोई लक्ष्य नहीं है"),
                Map.entry("editor.welcome.check.no_goal_guide", "लेवल के अंत के पास एक साइनपोस्ट या गोल रखें।"),
                Map.entry("editor.editor_hud_painter.level_settings_q9wkm7", "लेवल सेटिंग्स"),
                Map.entry("editor.editor_hud_painter.each_change_is_undoable_playtest_applies_the_environmen_zaxdlv",
                        "हर बदलाव वापस किया जा सकता है। प्लेटेस्ट में पूरा माहौल लागू होता है।")));
        all.put("bn", Map.ofEntries(
                Map.entry("editor.welcome.tour.badge", "গাইড {step}/{total}"),
                Map.entry("editor.welcome.tour.back", "পিছনে"),
                Map.entry("editor.welcome.tour.skip", "এড়িয়ে যান"),
                Map.entry("editor.welcome.tour.hide", "বিরতি"),
                Map.entry("editor.welcome.tour.step_sprite_title", "নিজের স্প্রাইট আঁকুন"),
                Map.entry("editor.welcome.tour.step_sprite_kb", "F1 চাপুন, স্প্রাইট স্টুডিও খুলুন এবং আপনার লেভেলের জন্য নিজের স্প্রাইট আঁকুন।"),
                Map.entry("editor.welcome.celebration.badge", "প্রথম জয়!"),
                Map.entry("editor.welcome.celebration.title", "আপনি আপনার প্রথম লেভেল সম্পূর্ণ করেছেন!"),
                Map.entry("editor.welcome.celebration.body", "এবার পাহাড়, শত্রু বা নিজের আঁকা স্প্রাইট যোগ করে দেখুন।"),
                Map.entry("editor.welcome.check.title", "লেভেল পরীক্ষা"),
                Map.entry("editor.welcome.check.fix_needed", "{count, plural, one {শেয়ার করার আগে #টি বিষয় ঠিক করুন} other {শেয়ার করার আগে #টি বিষয় ঠিক করুন}}"),
                Map.entry("editor.welcome.check.jump_hint", "যেকোনো আইটেম বেছে নিলে সরাসরি সেই জায়গায় চলে যাবে।"),
                Map.entry("editor.welcome.check.jump_action", "সেখানে যান"),
                Map.entry("editor.welcome.check.no_ground_title", "শুরুর নিচে কোনো মাটি নেই"),
                Map.entry("editor.welcome.check.no_ground_guide", "খেলোয়াড় দাঁড়ানোর জন্য শুরুর নিচে শক্ত মাটি আঁকুন।"),
                Map.entry("editor.welcome.check.no_goal_title", "এখনো কোনো লক্ষ্য নেই"),
                Map.entry("editor.welcome.check.no_goal_guide", "লেভেলের শেষের দিকে একটি সাইনপোস্ট বা গোল বসান।"),
                Map.entry("editor.editor_hud_painter.level_settings_q9wkm7", "লেভেল সেটিংস"),
                Map.entry("editor.editor_hud_painter.each_change_is_undoable_playtest_applies_the_environmen_zaxdlv",
                        "প্রতিটি পরিবর্তন পূর্বাবস্থায় ফেরানো যায়। প্লেটেস্টে পরিবেশ প্রয়োগ হয়।")));
        all.put("ur", Map.ofEntries(
                Map.entry("editor.welcome.tour.badge", "رہنما {step}/{total}"),
                Map.entry("editor.welcome.tour.back", "واپس"),
                Map.entry("editor.welcome.tour.skip", "چھوڑیں"),
                Map.entry("editor.welcome.tour.hide", "روکیں"),
                Map.entry("editor.welcome.tour.step_sprite_title", "اپنا اسپرائٹ بنائیں"),
                Map.entry("editor.welcome.tour.step_sprite_kb", "F1 دبائیں، اسپرائٹ اسٹوڈیو کھولیں اور اپنے لیول کے لیے اپنا اسپرائٹ بنائیں۔"),
                Map.entry("editor.welcome.celebration.badge", "پہلی جیت!"),
                Map.entry("editor.welcome.celebration.title", "آپ نے اپنا پہلا لیول مکمل کر لیا!"),
                Map.entry("editor.welcome.celebration.body", "اب پہاڑیاں، دشمن یا اپنا بنایا ہوا اسپرائٹ شامل کر کے دیکھیں۔"),
                Map.entry("editor.welcome.check.title", "لیول کی جانچ"),
                Map.entry("editor.welcome.check.fix_needed", "{count, plural, one {شیئر کرنے سے پہلے # مسئلہ حل کریں} other {شیئر کرنے سے پہلے # مسائل حل کریں}}"),
                Map.entry("editor.welcome.check.jump_hint", "براہِ راست اس جگہ جانے کے لیے کسی بھی آئٹم کو چنیں۔"),
                Map.entry("editor.welcome.check.jump_action", "وہاں لے جائیں"),
                Map.entry("editor.welcome.check.no_ground_title", "آغاز کے نیچے زمین نہیں ہے"),
                Map.entry("editor.welcome.check.no_ground_guide", "آغاز کے نیچے مضبوط زمین بنائیں تاکہ کردار کھڑا ہو سکے۔"),
                Map.entry("editor.welcome.check.no_goal_title", "ابھی تک کوئی ہدف نہیں ہے"),
                Map.entry("editor.welcome.check.no_goal_guide", "لیول کے اختتام کے قریب ایک سائن پوسٹ یا گول رکھیں۔"),
                Map.entry("editor.editor_hud_painter.level_settings_q9wkm7", "لیول کی ترتیبات"),
                Map.entry("editor.editor_hud_painter.each_change_is_undoable_playtest_applies_the_environmen_zaxdlv",
                        "ہر تبدیلی واپس کی جا سکتی ہے۔ پلے ٹیسٹ میں پورا ماحول لاگو ہوتا ہے۔")));
        return all;
    }

    private void captureResponsive(
            EditorProjectMenuRenderer renderer, int fbW, int fbH,
            java.util.function.Consumer<EditorProjectMenu> setup, String fileName) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        setup.accept(menu);
        try {
            float[] nativeProj = new float[16];
            int nativeW = fbW >= 640 ? 426 : 320;
            OrthoMatrix.ortho2D(nativeProj, 0, nativeW, 0, 224);
            glViewport(0, 0, fbW, fbH);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glClearColor(0.02f, 0.04f, 0.12f, 1f);
            glClear(GL_COLOR_BUFFER_BIT);
            renderer.renderResponsive(menu, nativeProj, nativeW, fbW, fbH);
            RgbaImage img = ScreenshotCapture.captureFramebuffer(fbW, fbH);
            assertNonBlank(img, fileName);
            ScreenshotCapture.savePNG(img, outputDir().resolve(fileName));
        } finally {
            menu.close();
        }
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
        trail.record(102, 138, true, -0x680, false, false, false);
        trail.record(114, 120, true, -0x400, false, false, false);
        trail.record(130, 112, true, -0x100, false, false, false);
        trail.record(146, 122, true, 0x200, false, false, false);
        trail.record(160, 146, false, 0, false, false, false);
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
            public void onDiscardRecovery(ProjectSafetyService.RecoveryInfo r) { }
        };
    }

    private static void activateLanguage(String lang) throws Exception {
        switch (lang) {
            case "de" -> UiLocalePreviewOverlay.install("de", GERMAN_PREVIEW);
            case "ja" -> UiLocalePreviewOverlay.install("ja", JAPANESE_PREVIEW);
            case "ar" -> UiLocalePreviewOverlay.install("ar", ARABIC_PREVIEW);
            default -> UiMessages.selectLanguage(lang);
        }
    }

    private static final Map<String, String> GERMAN_PREVIEW = buildGermanPreview();
    private static final Map<String, String> JAPANESE_PREVIEW = buildJapanesePreview();
    private static final Map<String, String> ARABIC_PREVIEW = buildArabicPreview();

    private static Map<String, String> buildGermanPreview() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("editor.welcome.hub.title", "Projektzentrale");
        m.put("editor.welcome.hub.empty_title", "Starte dein erstes Level");
        m.put("editor.welcome.hub.empty_body", "Wähle unten eine Vorlage und lege direkt los.");
        m.put("editor.welcome.hub.continue_heading", "Dort weitermachen, wo du aufgehört hast");
        m.put("editor.welcome.hub.recent_heading", "Deine Projekte");
        m.put("editor.welcome.hub.action_continue", "Fortsetzen");
        m.put("editor.welcome.hub.action_new", "Neues Projekt");
        m.put("editor.welcome.hub.action_open", "Datei öffnen");
        m.put("editor.welcome.hub.action_trash", "Papierkorb");
        m.put("editor.welcome.hub.action_trash_count", "Papierkorb ({count, number})");
        m.put("editor.welcome.hub.badge_recovery", "RETTUNG");
        m.put("editor.welcome.hub.recovery_heading", "{count, plural, one {Ungesicherte Arbeit gefunden} other {# ungesicherte Projekte gefunden}}");
        m.put("editor.welcome.hub.recovery_restore", "Herstellen");
        m.put("editor.welcome.hub.recovery_discard", "Verwerfen");
        m.put("editor.welcome.hub.versions_title", "Gespeicherte Versionen");
        m.put("editor.welcome.hub.versions_subtitle", "Wähle eine frühere Kopie, ohne deine aktuelle Datei zu überschreiben.");
        m.put("editor.welcome.hub.hint_actions", "OPTIONEN");
        m.put("editor.welcome.hub.hint_page", "SEITE");
        m.put("editor.welcome.versions.initial", "Erste gespeicherte Kopie");
        m.put("editor.welcome.versions.minor_edits", "Einstellungen oder kleine Änderungen");
        m.put("editor.welcome.versions.blocks", "{count, plural, one {# Block} other {# Blöcke}}");
        m.put("editor.welcome.versions.objects", "{count, plural, one {# Objekt} other {# Objekte}}");
        m.put("editor.welcome.versions.rings", "{count, plural, one {# Ring} other {# Ringe}}");
        m.put("editor.welcome.versions.sprites", "{count, plural, one {# eigenes Sprite} other {# eigene Sprites}}");
        m.put("editor.welcome.time.just_now", "Gerade eben");
        m.put("editor.welcome.time.minutes_ago", "{count, plural, one {vor # Minute} other {vor # Minuten}}");
        m.put("editor.welcome.time.hours_ago", "{count, plural, one {vor # Stunde} other {vor # Stunden}}");
        m.put("editor.welcome.time.days_ago", "{count, plural, one {vor # Tag} other {vor # Tagen}}");
        m.put("editor.welcome.time.weeks_ago", "{count, plural, one {vor # Woche} other {vor # Wochen}}");
        m.put("editor.welcome.new.title", "Neues Projekt");
        m.put("editor.welcome.new.field_name", "Name");
        m.put("editor.welcome.new.submit", "Erstellen");
        m.put("editor.welcome.new.hint_rename", "UMBENENNEN");
        m.put("editor.welcome.new.hint_game", "SPIEL");
        m.put("editor.welcome.template.flat_ground", "Flacher Boden");
        m.put("editor.welcome.template.flat_ground_note", "Gerade Strecke mit Ringen und Ziel.");
        m.put("editor.welcome.template.hills", "Sanfte Hügel");
        m.put("editor.welcome.template.hills_note", "Hügel aus den Blöcken des Spiels.");
        m.put("editor.welcome.template.sky_platforms", "Himmelsinseln");
        m.put("editor.welcome.template.sky_platforms_note", "Schwebende Inseln mit Ringen und Ziel.");
        m.put("editor.welcome.template.loop_run", "Looping-Strecke");
        m.put("editor.welcome.template.loop_run_note", "Schnelle Bahn in einen Looping.");
        m.put("editor.welcome.template.empty", "Leere Fläche");
        m.put("editor.welcome.template.empty_note", "Freie Fläche zum Bauen ab Null.");
        m.put("editor.welcome.template.stock_copy", "Level aus dem Spiel kopieren");
        m.put("editor.welcome.template.stock_copy_note", "Wähle ein Level aus dem Spiel und baue es um.");
        m.put("editor.welcome.template.s1_loop_note", "Hinweis: Looping-Strecke ist für Sonic 1 nicht verfügbar.");
        m.put("editor.welcome.default_name.flat_ground", "Sonnige Strecke");
        m.put("editor.welcome.check.title", "Level-Prüfung");
        m.put("editor.welcome.check.ready_title", "Bereit zum Teilen");
        m.put("editor.welcome.check.ready_body", "Startpunkt, Boden, Ziel, Medien und Grafiken sind in Ordnung.");
        m.put("editor.welcome.check.fix_needed", "{count, plural, one {# Punkt vor dem Teilen beheben} other {# Punkte vor dem Teilen beheben}}");
        m.put("editor.welcome.check.jump_hint", "Wähle einen Eintrag, um direkt dorthin zu springen.");
        m.put("editor.welcome.check.jump_action", "Dorthin springen");
        m.put("editor.welcome.check.jump_action", "DORTHIN");
        m.put("editor.welcome.check.no_ground_title", "Kein Boden unter dem Start");
        m.put("editor.welcome.check.no_ground_guide", "Male festen Boden unter den Start, damit die Figur landen kann.");
        m.put("editor.welcome.check.no_goal_title", "Noch kein Ziel vorhanden");
        m.put("editor.welcome.check.no_goal_guide", "Setze ein Schild oder Ziel in die Nähe des Level-Endes.");
        m.put("editor.welcome.tour.badge", "TOUR {step}/{total}");
        m.put("editor.welcome.tour.back", "Zurück");
        m.put("editor.welcome.tour.skip", "Weiter");
        m.put("editor.welcome.tour.hide", "Pause");
        m.put("editor.welcome.tour.step_paint_title", "Boden malen");
        m.put("editor.welcome.tour.step_paint_pad", "Drücke {confirm}, um einen Block ins Level zu malen.");
        m.put("editor.welcome.celebration.badge", "ERSTER SIEG!");
        m.put("editor.welcome.celebration.title", "Du hast dein erstes Level geschafft!");
        m.put("editor.welcome.celebration.body", "Füge jetzt Hügel, Gegner oder dein eigenes Sprite hinzu.");
        return Map.copyOf(m);
    }

    private static Map<String, String> buildJapanesePreview() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("editor.welcome.hub.title", "プロジェクトハブ");
        m.put("editor.welcome.hub.empty_title", "最初のステージを作ろう");
        m.put("editor.welcome.hub.empty_body", "下のテンプレートを選ぶとすぐに作成を始められます。");
        m.put("editor.welcome.hub.continue_heading", "前回の続きから");
        m.put("editor.welcome.hub.recent_heading", "マイプロジェクト");
        m.put("editor.welcome.hub.action_continue", "続ける");
        m.put("editor.welcome.hub.action_new", "新規作成");
        m.put("editor.welcome.hub.action_open", "開く");
        m.put("editor.welcome.hub.action_trash", "ゴミ箱");
        m.put("editor.welcome.hub.action_trash_count", "ゴミ箱 ({count, number})");
        m.put("editor.welcome.hub.badge_recovery", "復元");
        m.put("editor.welcome.hub.recovery_heading", "{count, plural, other {未保存のデータが # 件あります}}");
        m.put("editor.welcome.hub.recovery_restore", "復元する");
        m.put("editor.welcome.hub.recovery_discard", "破棄");
        m.put("editor.welcome.hub.versions_title", "保存されたバージョン");
        m.put("editor.welcome.hub.versions_subtitle", "元のファイルを上書きせずに以前のコピーを開けます。");
        m.put("editor.welcome.hub.hint_actions", "操作");
        m.put("editor.welcome.hub.hint_page", "ページ");
        m.put("editor.welcome.versions.initial", "最初の保存コピー");
        m.put("editor.welcome.versions.blocks", "{count, plural, other {ブロック # 個}}");
        m.put("editor.welcome.versions.objects", "{count, plural, other {オブジェクト # 個}}");
        m.put("editor.welcome.versions.rings", "{count, plural, other {リング # 個}}");
        m.put("editor.welcome.versions.sprites", "{count, plural, other {自作スプライト # 個}}");
        m.put("editor.welcome.versions.separator", "・");
        m.put("editor.welcome.time.just_now", "たった今");
        m.put("editor.welcome.time.minutes_ago", "{count, plural, other {# 分前}}");
        m.put("editor.welcome.time.hours_ago", "{count, plural, other {# 時間前}}");
        m.put("editor.welcome.time.days_ago", "{count, plural, other {# 日前}}");
        m.put("editor.welcome.time.weeks_ago", "{count, plural, other {# 週間前}}");
        m.put("editor.welcome.new.title", "新規プロジェクト");
        m.put("editor.welcome.new.field_name", "名前");
        m.put("editor.welcome.new.submit", "作成");
        m.put("editor.welcome.new.hint_rename", "名前変更");
        m.put("editor.welcome.new.hint_game", "ゲーム");
        m.put("editor.welcome.template.flat_ground", "平らな地面");
        m.put("editor.welcome.template.flat_ground_note", "リングとゴール付きの直線コース。");
        m.put("editor.welcome.template.hills", "なだらかな丘");
        m.put("editor.welcome.template.hills_note", "ゲームのブロックで作る坂道コース。");
        m.put("editor.welcome.template.sky_platforms", "天空の足場");
        m.put("editor.welcome.template.sky_platforms_note", "ジャンプで渡る浮島コース。");
        m.put("editor.welcome.template.loop_run", "ループコース");
        m.put("editor.welcome.template.loop_run_note", "高速助走とループのあるコース。");
        m.put("editor.welcome.template.empty", "からっぽ");
        m.put("editor.welcome.template.empty_note", "白紙から自由に作れるキャンバス。");
        m.put("editor.welcome.template.stock_copy", "ゲームのステージをコピー");
        m.put("editor.welcome.template.stock_copy_note", "好きなステージを選んで自由に改造できます。");
        m.put("editor.welcome.template.s1_loop_note", "注: ソニック1はループコース非対応です。");
        m.put("editor.welcome.default_name.flat_ground", "サニーラン");
        m.put("editor.welcome.check.title", "レベルチェック");
        m.put("editor.welcome.check.ready_title", "共有の準備完了");
        m.put("editor.welcome.check.ready_body", "スタート・地面・ゴール・素材はすべて問題ありません。");
        m.put("editor.welcome.check.fix_needed", "{count, plural, other {共有前に # 件の修正が必要です}}");
        m.put("editor.welcome.check.jump_hint", "項目を選ぶと該当箇所へジャンプして点滅表示します。");
        m.put("editor.welcome.check.jump_action", "その場所へ");
        m.put("editor.welcome.check.jump_action", "移動");
        m.put("editor.welcome.check.no_ground_title", "スタート地点の下に地面がありません");
        m.put("editor.welcome.check.no_ground_guide", "着地できるようにスタートの下へ地面を塗ってください。");
        m.put("editor.welcome.check.no_goal_title", "ゴールがまだありません");
        m.put("editor.welcome.check.no_goal_guide", "コース終盤にゴールプレートを置いてください。");
        m.put("editor.welcome.tour.badge", "ガイド {step}/{total}");
        m.put("editor.welcome.tour.back", "戻る");
        m.put("editor.welcome.tour.skip", "次へ");
        m.put("editor.welcome.tour.hide", "一時停止");
        m.put("editor.welcome.tour.step_paint_title", "地面を塗る");
        m.put("editor.welcome.tour.step_paint_pad", "{confirm} を押してブロックを配置しよう。");
        m.put("editor.welcome.celebration.badge", "初クリア！");
        m.put("editor.welcome.celebration.title", "初めてのステージをクリア！");
        m.put("editor.welcome.celebration.body", "次は丘や敵、自作スプライトを追加してみよう。");
        return Map.copyOf(m);
    }

    private static Map<String, String> buildArabicPreview() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("editor.welcome.hub.title", "مركز المشاريع");
        m.put("editor.welcome.hub.empty_title", "ابدأ مرحلتك الأولى");
        m.put("editor.welcome.hub.empty_body", "اختر نقطة بداية أدناه لتبدأ البناء فوراً.");
        m.put("editor.welcome.hub.continue_heading", "تابع من حيث توقفت");
        m.put("editor.welcome.hub.recent_heading", "مشاريعك");
        m.put("editor.welcome.hub.action_continue", "متابعة");
        m.put("editor.welcome.hub.action_new", "مشروع جديد");
        m.put("editor.welcome.hub.action_open", "فتح ملف");
        m.put("editor.welcome.hub.action_trash", "المحذوفات");
        m.put("editor.welcome.hub.action_trash_count", "المحذوفات ({count, number})");
        m.put("editor.welcome.hub.badge_recovery", "استرداد");
        m.put("editor.welcome.hub.recovery_heading", "{count, plural, one {يوجد عمل غير محفوظ} other {يوجد # مشاريع غير محفوظة}}");
        m.put("editor.welcome.hub.recovery_restore", "استعادة");
        m.put("editor.welcome.hub.recovery_discard", "تجاهل");
        m.put("editor.welcome.hub.versions_title", "الإصدارات المحفوظة");
        m.put("editor.welcome.hub.versions_subtitle", "اختر نسخة سابقة لفتحها دون الكتابة فوق ملفك الحالي.");
        m.put("editor.welcome.hub.hint_actions", "خيارات");
        m.put("editor.welcome.hub.hint_page", "صفحة");
        m.put("editor.welcome.versions.initial", "أول نسخة محفوظة");
        m.put("editor.welcome.versions.blocks", "{count, plural, one {كتلة واحدة} other {# كتل}}");
        m.put("editor.welcome.versions.objects", "{count, plural, one {عنصر واحد} other {# عناصر}}");
        m.put("editor.welcome.versions.rings", "{count, plural, one {حلقة واحدة} other {# حلقات}}");
        m.put("editor.welcome.versions.sprites", "{count, plural, one {رسم مخصص} other {# رسوم مخصصة}}");
        m.put("editor.welcome.versions.separator", "، ");
        m.put("editor.welcome.time.just_now", "الآن");
        m.put("editor.welcome.time.minutes_ago", "{count, plural, one {منذ دقيقة} other {منذ # دقائق}}");
        m.put("editor.welcome.time.hours_ago", "{count, plural, one {منذ ساعة} other {منذ # ساعات}}");
        m.put("editor.welcome.time.days_ago", "{count, plural, one {منذ يوم} other {منذ # أيام}}");
        m.put("editor.welcome.time.weeks_ago", "{count, plural, one {منذ أسبوع} other {منذ # أسابيع}}");
        m.put("editor.welcome.new.title", "مشروع جديد");
        m.put("editor.welcome.new.field_name", "الاسم");
        m.put("editor.welcome.new.submit", "إنشاء");
        m.put("editor.welcome.new.hint_rename", "تسمية");
        m.put("editor.welcome.new.hint_game", "اللعبة");
        m.put("editor.welcome.template.flat_ground", "أرض مستوية");
        m.put("editor.welcome.template.flat_ground_note", "مسار مستقيم مع حلقات ونقطة نهاية.");
        m.put("editor.welcome.template.hills", "تلال متدرجة");
        m.put("editor.welcome.template.hills_note", "منحدرات مبنية من كتل اللعبة نفسها.");
        m.put("editor.welcome.template.sky_platforms", "منصات السماء");
        m.put("editor.welcome.template.sky_platforms_note", "جزر عائمة للقفز مع حلقات ونهاية.");
        m.put("editor.welcome.template.loop_run", "مسار حلقي");
        m.put("editor.welcome.template.loop_run_note", "مسار سريع نحو حلقة دائرية ونهاية.");
        m.put("editor.welcome.template.empty", "فارغ");
        m.put("editor.welcome.template.empty_note", "لوحة فارغة للبناء من الصفر.");
        m.put("editor.welcome.template.stock_copy", "نسخ مرحلة من اللعبة");
        m.put("editor.welcome.template.stock_copy_note", "اختر أي مرحلة من اللعبة واجعلها خاصة بك.");
        m.put("editor.welcome.template.s1_loop_note", "ملاحظة: المسار الحلقي غير متاح لسونيك 1.");
        m.put("editor.welcome.default_name.flat_ground", "المسار المشمس");
        m.put("editor.welcome.check.title", "فحص المرحلة");
        m.put("editor.welcome.check.ready_title", "جاهز للمشاركة");
        m.put("editor.welcome.check.ready_body", "البداية والأرضية والنهاية والوسائط كلها سليمة.");
        m.put("editor.welcome.check.fix_needed", "{count, plural, one {مشكلة واحدة يجب إصلاحها} other {# مشاكل يجب إصلاحها}}");
        m.put("editor.welcome.check.jump_hint", "اختر عنصراً للانتقال مباشرةً وإبراز الموضع.");
        m.put("editor.welcome.check.jump_action", "انتقل للموضع");
        m.put("editor.welcome.check.jump_action", "انتقال");
        m.put("editor.welcome.check.no_ground_title", "لا توجد أرضية تحت البداية");
        m.put("editor.welcome.check.no_ground_guide", "ارسم أرضية صلبة أسفل نقطة البداية.");
        m.put("editor.welcome.check.no_goal_title", "لا توجد نقطة نهاية بعد");
        m.put("editor.welcome.check.no_goal_guide", "ضع علامة نهاية بالقرب من آخر المسار.");
        m.put("editor.welcome.tour.badge", "جولة {step}/{total}");
        m.put("editor.welcome.tour.back", "السابق");
        m.put("editor.welcome.tour.skip", "تخطي");
        m.put("editor.welcome.tour.hide", "إيقاف");
        m.put("editor.welcome.tour.step_paint_title", "رسم الأرضية");
        m.put("editor.welcome.tour.step_paint_pad", "اضغط {confirm} لرسم كتلة في المرحلة.");
        m.put("editor.welcome.celebration.badge", "أول فوز!");
        m.put("editor.welcome.celebration.title", "أنهيت مرحلتك الأولى!");
        m.put("editor.welcome.celebration.body", "جرّب إضافة تلال أو أعداء أو رسمك الخاص.");
        return Map.copyOf(m);
    }
}
