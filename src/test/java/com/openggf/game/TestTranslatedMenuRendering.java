package com.openggf.game;

import com.openggf.graphics.OrthoMatrix;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.graphics.*;
import com.openggf.graphics.text.*;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.AppUpdates;
import com.openggf.game.achievements.Achievement;
import com.openggf.mods.ui.AchievementScenes;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.openggf.platform.gl.GL.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Production screen draws at the minimum viewport, with real glyph ink and GL rendering. */
@Isolated
class TestTranslatedMenuRendering {
    @TempDir Path directory;
    private record Draw(String text, int x, int y, float scale, TextLanguage language) { }

    @Test
    void translatedMenusAndLanguageRecoveryKeepTheirTextInsideTheNativeViewport() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            TexturedQuadRenderer renderer = new TexturedQuadRenderer();
            MenuPixelFont font = spy(new MenuPixelFont());
            List<Draw> draws = new ArrayList<>();
            doAnswer(invocation -> {
                draws.add(new Draw(invocation.getArgument(0), Math.round((Float) invocation.getArgument(1)),
                        Math.round((Float) invocation.getArgument(2)), invocation.getArgument(3), invocation.getArgument(8)));
                return invocation.callRealMethod();
            }).when(font).drawText(anyString(), anyFloat(), anyFloat(), anyFloat(), anyFloat(), anyFloat(), anyFloat(), anyFloat(), any(TextLanguage.class));
            try {
                renderer.init();
                renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                font.init(null, renderer);
                var config = SonicConfigurationService.createStandalone(directory);
                // Reuse the screen so this also exercises live wording and layout invalidation.
                var settings = new EngineSettingsScreen(config, font);
                var store = new com.openggf.game.launch.LaunchProfileStore(config);
                // A single selected card excludes the deliberately clipped carousel neighbours.
                var hub = new MasterTitleScreen(config, store,
                        List.of(new MasterTitleEntry.Stock(MasterTitleScreen.GameEntry.SONIC_2)));
                hub.setStateForTest(MasterTitleScreen.State.ACTIVE);
                hub.setSelectedIndexForTest(0);
                hub.setRomAvailableForTest(MasterTitleScreen.GameEntry.SONIC_2, true);
                hub.setTitleEntries(List.of("Extra mode"), (games, index) -> { });
                hub.setEnabledModsByGame(java.util.Map.of(MasterTitleScreen.GameEntry.SONIC_2, List.of("One", "Two")));
                setField(hub, "renderer", mock(TexturedQuadRenderer.class));
                setField(hub, "font", font);
                List<String> failures = new ArrayList<>();
                var catalogue = com.openggf.data.RomImageCatalogue.forCurrentWorkingDirectory(config);
                var portraits = new TeamPortraits(config, catalogue);
                var s2 = GameId.S2.romGame().identity();
                var preview = catalogue.isAvailable(s2) ? new WorkshopPreview(catalogue.open(s2)) : null;
                if (System.getenv("OPENGGF_I18N_UI_SPECIMENS") != null) {
                    for (var game : List.of(GameId.S1, GameId.S2, GameId.S3K, GameId.SCD)) {
                        portraits.request(game, CharacterKey.SONIC).get(30, java.util.concurrent.TimeUnit.SECONDS);
                    }
                }
                for (var language : UiMessages.languages()) {
                    UiMessages.selectLanguage(language.tag());
                    try (var progress = new com.openggf.game.achievements.LocalAchievements(directory)) {
                        clear(); draws.clear();
                        font.beginMegaBatch();
                        var symbols = new AchievementPictures(new AchievementScenes(), null, null, java.util.Set.of());
                        new AchievementPage(progress, symbols).draw(font, 320, 12, null);
                        font.endMegaBatch();
                        recordBounds(draws, language.tag() + " achievements", failures);
                        var count = draws.stream().filter(d -> d.text().contains("/")).findFirst().orElseThrow();
                        var digits = HostText.shared().shape(count.text(), MenuPixelFont.face(count.scale()), count.language())
                                .glyphs().stream().filter(g -> Character.isDigit(count.text().charAt(g.cluster())))
                                .sorted(java.util.Comparator.comparingInt(PlacedGlyph::x))
                                .map(g -> count.text().charAt(g.cluster())).toList();
                        assertEquals(List.of('0', '5'), digits, language.tag() + " earned before total");
                        export(language.tag() + "-achievements");
                        clear(); draws.clear();
                        AchievementPage.drawNotice(font, 320, com.openggf.game.achievements.Achievement.BANK);
                        recordBounds(draws, language.tag() + " achievement notice", failures);
                    }
                    var controls = new com.openggf.control.InputHandler(
                            com.openggf.InputBindingFactory.supplier(config), List::of);
                    var pointer = new MasterTitlePointer(-1, -1, false, false, false, 0);
                    var picker = MenuCharacterWorkshop.choose(List.of("s1", "s2", "s3k", "scd"), game -> { });
                    picker.update(controls, pointer, 320);
                    clear(); draws.clear(); picker.render(font, 320);
                    recordBounds(draws, language.tag() + " Workshop games", failures);
                    export(language.tag() + "-workshop-games");
                    if (preview != null) {
                        var workshop = new MenuCharacterWorkshop(preview, new com.openggf.game.workshop.CharacterLibrary(
                                com.openggf.platform.StorageLocations.rootedAt(directory)));
                        workshop.update(controls, pointer, 320);
                        clear(); draws.clear(); workshop.render(font, 320);
                        recordBounds(draws, language.tag() + " character design", failures);
                        export(language.tag() + "-workshop");
                    }
                    var lobby = new com.openggf.game.coop.CoopLobby("s2",
                            MasterTitleScreen.GameEntry.SONIC_2.localizedDisplayName());
                    controls.refreshLogicalSnapshot();
                    lobby.update(controls);
                    controls.update();
                    for (String state : List.of("join", "choose", "ready")) {
                        if (!state.equals("join")) {
                            for (int edge : List.of(org.lwjgl.glfw.GLFW.GLFW_PRESS, org.lwjgl.glfw.GLFW.GLFW_RELEASE)) {
                                controls.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE, edge);
                                controls.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT, edge);
                                controls.refreshLogicalSnapshot();
                                lobby.update(controls);
                                controls.update();
                            }
                        }
                        clear(); draws.clear(); font.beginMegaBatch();
                        try { lobby.draw(font, 320, 0); }
                        finally { font.endMegaBatch(); }
                        recordBounds(draws, language.tag() + " co-op " + state, failures);
                        export(language.tag() + "-coop-" + state);
                    }

                    var updates = new TestAppUpdatePage.Updates();
                    var details = new AppUpdates.Highlights(
                            "Fixes from player reports for partners, water, crashes, rewind and borrowed characters."
                            + "\n\n- In Marble Garden, Sonic or Tails from Sonic 2 no longer gets stuck on a pulley."
                            + "\n\n- Mods that add zones no longer break the original levels.", 12, 3, 17);
                    for (String state : List.of("AVAILABLE", "DOWNLOADING", "READY", "FAILED", "policy", "notes",
                            "oneKind", "unclassified")) {
                        boolean policy = state.equals("policy");
                        boolean notes = state.equals("notes");
                        boolean oneKind = state.equals("oneKind"), unclassified = state.equals("unclassified");
                        updates.highlights = oneKind || unclassified
                                ? new AppUpdates.Highlights(details.text(), oneKind ? 1 : 0, 0, 0) : details;
                        updates.newLine = true;
                        updates.step = policy || notes || oneKind || unclassified ? AppUpdates.Step.AVAILABLE
                                : AppUpdates.Step.valueOf(state);
                        var page = new AppUpdatePage(updates, true, true);
                        if (policy || notes) page.update(new TitleHubNavigation(),
                                new MasterTitlePointer(160, notes ? 130 : 170, true, true, false, 0), 320, null);
                        clear(); draws.clear();
                        font.beginMegaBatch();
                        page.draw(font, 320, 12, null);
                        font.endMegaBatch();
                        recordBounds(draws, language.tag() + " updates " + state, failures);
                        if (notes) assertTrue(draws.stream().anyMatch(d -> d.text().contains("Marble Garden")),
                                language.tag() + " should show the full release highlights");
                        if (!notes) assertFalse(draws.stream().anyMatch(d -> d.text().contains("Fixes from player")),
                                    "The English description belongs in What’s new");
                        if (updates.step == AppUpdates.Step.AVAILABLE && !policy && !notes) {
                            // A translation of a statistic may also be a perfectly good caption for the notes button.
                            int notesY = draws.stream().filter(d -> d.text().equals(UiMessages.text("updates.whatsNew")))
                                    .mapToInt(Draw::y).max().orElseThrow();
                            var summary = draws.stream().filter(d -> d.y() < notesY).map(Draw::text).toList();
                            if (oneKind || unclassified) {
                                assertEquals(oneKind, summary.contains(UiMessages.text("updates.bugsFixed")));
                                assertEquals(oneKind, summary.contains("1"));
                                assertFalse(summary.contains(UiMessages.text("updates.newFeatures")));
                                assertFalse(summary.contains(UiMessages.text("updates.performanceFixes")));
                                assertFalse(summary.contains("0"));
                            } else {
                                for (String shown : List.of("12", "3", "17", UiMessages.text("updates.bugsFixed"),
                                        UiMessages.text("updates.performanceFixes"), UiMessages.text("updates.newFeatures"))) {
                                    if (!summary.contains(shown))
                                        failures.add(language.tag() + " missing or clipped update statistic " + shown);
                                }
                            }
                            var offer = updates.status();
                            var heading = draws.stream().filter(d -> d.text().contains(offer.version()))
                                    .findFirst().orElseThrow();
                            var line = HostText.shared().shape(heading.text(), MenuPixelFont.face(heading.scale()),
                                    heading.language());
                            int arrow = line.caretX(heading.text().indexOf('→'));
                            assertTrue(line.caretX(heading.text().indexOf(offer.current())) < arrow
                                    && arrow < line.caretX(heading.text().indexOf(offer.version())),
                                    language.tag() + " should show the installed version pointing at the update");
                        }
                        export(language.tag() + "-updates-" + state);
                    }
                    clear(); draws.clear(); settings.render(320);
                    recordBounds(draws, language.tag() + " settings", failures);
                    export(language.tag() + "-settings");
                    var draftField = EngineSettingsScreen.class.getDeclaredField("draft");
                    draftField.setAccessible(true);
                    var draft = (com.openggf.configuration.EngineSettingsDraft) draftField.get(settings);
                    draft.set(com.openggf.configuration.SonicConfiguration.UI_LANGUAGE, "fr");
                    for (String state : List.of("dirty", "resetPrompt", "prompt")) {
                        java.lang.reflect.Field field = null;
                        if (!state.equals("dirty")) {
                            field = EngineSettingsScreen.class.getDeclaredField(state);
                            field.setAccessible(true); field.setBoolean(settings, true);
                        }
                        clear(); draws.clear(); settings.render(320);
                        recordBounds(draws, language.tag() + " " + state, failures);
                        export(language.tag() + "-" + state);
                        if (field != null) field.setBoolean(settings, false);
                    }
                    draft.set(com.openggf.configuration.SonicConfiguration.UI_LANGUAGE, "auto");
                    for (var key : List.of(com.openggf.configuration.SonicConfiguration.CAPTURE_FFMPEG_PASS1_ARGS,
                            com.openggf.configuration.SonicConfiguration.CAPTURE_FFMPEG_PASS2_ARGS)) {
                        var helpScreen = new EngineSettingsScreen(config, font);
                        int recordingTab = List.of(EngineSettingsScreen.Scope.MAIN.tabs)
                                .indexOf(com.openggf.configuration.EngineSettingsDraft.Category.RECORDING);
                        int selected = draft.keys(com.openggf.configuration.EngineSettingsDraft.Category.RECORDING).indexOf(key);
                        assertTrue(recordingTab >= 0 && selected >= 0);
                        setField(helpScreen, "category", recordingTab);
                        setField(helpScreen, "row", selected);
                        clear(); draws.clear(); helpScreen.render(320);
                        recordBounds(draws, language.tag() + " " + key, failures);
                        export(language.tag() + (key == com.openggf.configuration.SonicConfiguration.CAPTURE_FFMPEG_PASS1_ARGS
                                ? "-ffmpeg-encode-help" : "-ffmpeg-mux-help"));
                    }
                    clear(); draws.clear();
                    new LanguagePickerScreen(language.tag(), ignored -> { }).render(font, 320);
                    recordBounds(draws, language.tag() + " language picker", failures);
                    export(language.tag() + "-languages");
                    var guide = new MenuSetupGuide(config, new SetupGuideSession(false), new MenuSetupGuide.Host() {
                        @Override public boolean onlineAvailable() { return true; }
                        @Override public void libraryChanged() { }
                    }, false, ignored -> new SetupGuideLibrary.Current() {
                        @Override public boolean available(SetupGuideLibrary.Game game) { return false; }
                        @Override public java.util.Optional<Path> file(SetupGuideLibrary.Game game) { return java.util.Optional.empty(); }
                    });
                    clear(); draws.clear(); guide.render(font, 320);
                    recordBounds(draws, language.tag() + " setup guide language step", failures);
                    export(language.tag() + "-setup-language");
                    clear(); draws.clear(); hub.setViewportWidth(320); hub.drawForRecording();
                    recordBounds(draws, language.tag() + " hub 4:3", 320, failures);
                    export(language.tag() + "-hub");
                    clear(); draws.clear(); hub.setViewportWidth(400); hub.drawForRecording();
                    recordBounds(draws, language.tag() + " hub 16:9", 400, failures);
                    hub.setViewportWidth(320);
                    var s3k = MasterTitleScreen.GameEntry.SONIC_3K;
                    var options = new LaunchConfigPanel(s3k,
                            com.openggf.game.launch.LaunchProfile.stockFor(s3k).withKnucklesIntro(true),
                            store, config, font, renderer);
                    options.focus(com.openggf.game.launch.LaunchProfile.Row.KNUCKLES_INTRO);
                    clear(); draws.clear(); options.render(320);
                    recordBounds(draws, language.tag() + " Knuckles intro", failures);
                    export(language.tag() + "-knuckles-intro");
                    var launch = new LaunchConfigPanel(MasterTitleScreen.GameEntry.SONIC_2,
                            com.openggf.game.launch.LaunchProfile.stockFor(MasterTitleScreen.GameEntry.SONIC_2),
                            store, config, font, renderer);
                    for (boolean prompt : List.of(false, true)) {
                        setField(launch, "prompt", prompt);
                        clear(); draws.clear(); launch.render(320);
                        recordBounds(draws, language.tag() + " launch prompt=" + prompt, failures);
                        export(language.tag() + "-launch-" + prompt);
                    }
                    var report = new com.openggf.platform.PerformanceReport.ShareOffer();
                    report.saved("report");
                    var pause = new TouchPauseMenu(report, () -> UiMessages.text("menu.display_toast.special_stage",
                            java.util.Map.of("display", UiMessages.text("settings.value.ORIGINAL"))));
                    clear(); draws.clear(); pause.render(font, 320);
                    recordBounds(draws, language.tag() + " special stage pause", failures);
                    export(language.tag() + "-pause");
                    var mixed = com.openggf.game.launch.DonationPlan.parse(GameId.S1,
                            List.of("sonic", "sonic", "sonic", "sonic"), "s1+special=drop_dash,s2,s3k+sound=s2,scd");
                    var game = MasterTitleScreen.GameEntry.SONIC_1;
                    var team = new LaunchConfigPanel(game,
                            com.openggf.game.launch.LaunchProfile.stockFor(game).withDonations(mixed),
                            store, config, font, renderer);
                    if (System.getenv("OPENGGF_I18N_UI_SPECIMENS") != null) setField(team, "portraits", portraits);
                    var input = new com.openggf.control.InputHandler(com.openggf.InputBindingFactory.supplier(config), List::of);
                    for (String page : List.of("summary", "team", "advanced", "gameplay")) {
                        switch (page) {
                            case "team" -> click(team, input, 80, team.rowY(LaunchConfigPanel.Item.TEAM) + 3);
                            case "advanced" -> {
                                click(team, input, 118, 65);
                                click(team, input, 60, 190);
                            }
                            case "gameplay" -> {
                                team.update(input, new com.openggf.control.MenuInput.Pointer(0, 0, true, false, true, 0));
                                click(team, input, 150, 190);
                            }
                        }
                        // Leave the native width last for the next pointer event and optional screenshot.
                        for (int width : new int[] { 800, 528, 480, 426, 400, 352, 320 }) {
                            clear(); draws.clear(); team.render(width);
                            recordBounds(draws, language.tag() + " donation " + page + " " + width, width, failures);
                        }
                        if (!page.equals("summary")) {
                            String title = switch (page) {
                                case "team" -> UiMessages.text("launch.item.team");
                                case "advanced" -> UiMessages.text("settings.category.advanced");
                                default -> UiMessages.text("settings.category.gameplay");
                            };
                            assertTrue(draws.stream().anyMatch(d -> d.y() < MenuChrome.HEADER_H && d.text().equals(title)),
                                    language.tag() + " missing " + title + " on " + page);
                        }
                        export(language.tag() + "-donation-" + page);
                        if (page.equals("team")) {
                            for (String move : List.of("homing", "default", "shield")) {
                                click(team, input, 280, 151);
                                clear(); draws.clear(); team.render(320);
                                recordBounds(draws, language.tag() + " special move " + move, failures);
                            }
                        }
                    }
                    var editor = new MenuTextEditor(UiMessages.text("menu.text.type_normally_down_selects_the_keypad"),
                            UiMessages.text("menu.text.type_normally_down_selects_the_keypad").repeat(12),
                            4096);
                    for (boolean keypad : List.of(false, true)) {
                        setField(editor, "keypadFocused", keypad);
                        clear(); draws.clear(); editor.render(font, 320);
                        recordTextFieldBounds(draws, 60, language.tag() + " text field keypad=" + keypad, failures);
                        export(language.tag() + "-text-field-" + keypad);
                    }
                    var numeric = new MenuTextEditor("123", "123", 64, null, MenuTextEditor.Mode.INTEGER);
                    clear(); draws.clear(); numeric.render(font, 320);
                    recordTextFieldBounds(draws, 20, language.tag() + " numeric field", failures);
                }
                assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally { font.cleanup(); renderer.cleanup(); }
        }
    }

    @Test
    void eachGoalShowsItsOwnSceneWithOrWithoutTheSelectedGameMedia() throws Exception {
        var config = SonicConfigurationService.createStandalone(directory);
        var available = java.util.EnumSet.noneOf(GameId.class);
        var cartridges = new java.io.File[] { RomTestUtils.ensureSonic1RomAvailable(),
                RomTestUtils.ensureSonic2RomAvailable(), RomTestUtils.ensureSonic3kRomAvailable() };
        var games = List.of(GameId.S1, GameId.S2, GameId.S3K, GameId.SCD);
        for (int i = 0; i < cartridges.length; i++) {
            if (cartridges[i] == null) continue;
            var game = games.get(i);
            config.setSessionOverride(game.romGame().configurationKey(), cartridges[i].getAbsolutePath());
            available.add(game);
        }
        if (com.openggf.game.soniccd.CdTestMedia.optionalUsaDisc().isPresent()) available.add(GameId.SCD);
        var pictures = new AchievementPictures(new AchievementScenes(), config,
                com.openggf.data.RomImageCatalogue.forCurrentWorkingDirectory(config), available);
        var symbols = new AchievementPictures(new AchievementScenes(), config, null, java.util.Set.of());
        Files.writeString(directory.resolve("achievements.txt"),
                "OpenGGF achievements 1\ns1.shield\ns2.shoes\ns3k.hundred\nscd.bank\n");
        String before = UiMessages.locale().toLanguageTag();
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                     PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var progress = new com.openggf.game.achievements.LocalAchievements(directory)) {
            var renderer = new TexturedQuadRenderer();
            var font = new MenuPixelFont();
            try {
                renderer.init();
                renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                font.init(null, renderer);
                UiMessages.selectLanguage("en");
                var page = new AchievementPage(progress, pictures);
                var absent = new AchievementPage(progress, symbols);
                var keys = new TitleHubNavigation();
                for (int i = 0; i < games.size(); i++) {
                    GameId game = games.get(i);
                    var tab = new MasterTitlePointer(36 + i * 76, 46, false, true, false, 0);
                    page.update(keys, tab, 320);
                    absent.update(keys, tab, 320);
                    assertEquals(game, page.game());
                    assertEquals(1, progress.count(game));
                    var cards = pictures.request(game);
                    assertSame(cards, pictures.request(game));
                    var ready = cards.get(45, java.util.concurrent.TimeUnit.SECONDS);
                    var displayed = new java.util.HashSet<Integer>();
                    var missing = new java.util.HashSet<Integer>();
                    for (var goal : Achievement.values()) {
                        var row = new MasterTitlePointer(149, 76 + goal.ordinal() * 23, false, true, false, 0);
                        page.update(keys, row, 320);
                        absent.update(keys, row, 320);
                        assertEquals(goal, page.goal());
                        assertSame(ready.get(goal), pictures.picture(game, goal));
                        int fallback = renderPicture(font, absent);
                        assertTrue(missing.add(fallback), "Repeated missing-game symbol for " + goal);
                        if (i == 0) export("symbol-" + goal.name().toLowerCase(java.util.Locale.ROOT));
                        int actual = renderPicture(font, page);
                        assertEquals(available.contains(game), fallback != actual, game + " " + goal);
                        assertTrue(displayed.add(actual), game + " repeated an illustration for " + goal);
                        export("art-" + game.code() + "-" + goal.name().toLowerCase(java.util.Locale.ROOT));
                    }
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally { font.cleanup(); renderer.cleanup(); }
        } finally {
            UiMessages.selectLanguage(before);
        }
    }

    private static int renderPicture(PixelFont font, AchievementPage page) {
        clear();
        font.beginMegaBatch();
        page.draw(font, 320, 12, null);
        font.endMegaBatch();
        var image = ScreenshotCapture.captureFramebuffer(320, 224);
        int hash = 1;
        for (int y = 72; y < 172; y++) {
            for (int x = 12; x < 104; x++) hash = 31 * hash + image.argb(x, y);
        }
        return hash;
    }


    private static void setField(Object owner, String name, Object value) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true); field.set(owner, value);
    }

    private static void recordBounds(List<Draw> draws, String surface, List<String> failures) {
        recordBounds(draws, surface, 320, failures);
    }

    private static void recordBounds(List<Draw> draws, String surface, int maxWidth, List<String> failures) {
        try { assertInkBounds(draws, surface, maxWidth); }
        catch (AssertionError failure) { failures.add(failure.getMessage()); }
    }

    private static void recordTextFieldBounds(List<Draw> draws, int cells, String surface, List<String> failures) {
        try {
            assertInkBounds(draws, surface);
            if (HostText.shared().lineMetrics(TextFace.COMPACT, draws.getFirst().language()).lineHeight() <= 10) {
                // Native Chrome draws arrow/space glyphs as geometry and each shortcut as a
                // separate key cap. Check the same bands rather than the older text-only order.
                var grid = draws.stream().filter(d -> d.y() >= 87 && d.y() < 180).toList();
                assertFalse(grid.isEmpty(), surface + " native keypad ink");
                Draw hint = draws.stream().filter(d -> d.y() == 73).findFirst().orElseThrow();
                assertTrue(bottom(hint) <= grid.stream().mapToInt(TestTranslatedMenuRendering::top).min().orElseThrow(),
                        surface + " hint overlaps native keys");
                assertTrue(grid.stream().mapToInt(TestTranslatedMenuRendering::bottom).max().orElseThrow() <= 181,
                        surface + " native keys overlap detail band");
                Draw count = draws.stream().filter(d -> d.y() == 58).findFirst().orElseThrow();
                assertTrue(bottom(count) <= 68, surface + " count leaves the native field");
                for (Draw d : draws) {
                    if (d.y() >= 181 && d.y() < MenuChrome.FOOTER_Y)
                        assertTrue(bottom(d) <= MenuChrome.FOOTER_Y, surface + " native detail overlaps footer: " + d.text());
                    if (d.y() >= MenuChrome.FOOTER_Y)
                        assertTrue(bottom(d) <= 224, surface + " native footer extends below screen: " + d.text());
                }
                return;
            }
            assertEquals(cells + 5, draws.size(), surface + " tall-script draw order");
            int hintBottom = bottom(draws.get(1));
            int gridTop = Integer.MAX_VALUE, gridBottom = 0;
            for (int i = 2; i < cells + 2; i++) {
                if (draws.get(i).text().isEmpty()) continue;
                gridTop = Math.min(gridTop, top(draws.get(i)));
                gridBottom = Math.max(gridBottom, bottom(draws.get(i)));
            }
            Draw detail = draws.get(cells + 2), count = draws.get(cells + 3), controls = draws.get(cells + 4);
            assertTrue(hintBottom <= gridTop, surface + " hint overlaps keys");
            assertTrue(gridBottom <= top(detail), surface + " keys overlap detail");
            assertTrue(bottom(detail) <= top(count), surface + " detail overlaps footer");
            assertTrue(bottom(count) <= top(controls), surface + " footer rows overlap");
            assertTrue(bottom(controls) <= 224, surface + " footer extends below screen");
        } catch (AssertionError failure) { failures.add(failure.getMessage()); }
    }

    private static LineMetrics metrics(Draw draw) {
        return HostText.shared().shape(draw.text(), MenuPixelFont.face(draw.scale()), draw.language()).metrics()
                .scaled(MenuPixelFont.pixelScale(draw.scale()));
    }

    private static int top(Draw draw) { return draw.y() - metrics(draw).above(); }
    private static int bottom(Draw draw) {
        LineMetrics metrics = metrics(draw);
        return draw.y() + metrics.cellHeight() + metrics.below();
    }

    private static void assertInkBounds(List<Draw> draws, String surface) {
        assertInkBounds(draws, surface, 320);
    }

    private static void assertInkBounds(List<Draw> draws, String surface, int maxWidth) {
        assertFalse(draws.isEmpty(), surface);
        for (Draw draw : draws) {
            int multiplier = MenuPixelFont.pixelScale(draw.scale());
            int cellTop = draw.y();
            for (String value : HostText.lines(draw.text())) {
                var line = HostText.shared().shape(value, MenuPixelFont.face(draw.scale()), draw.language());
                assertTrue(line.complete(), () -> surface + ": " + draw.text() + ": " + line.missing());
                for (PlacedGlyph glyph : line.glyphs()) {
                    int left = draw.x() + glyph.x() * multiplier;
                    int top, width, height;
                    if (glyph.kind() == PlacedGlyph.Kind.BITMAP) {
                        GlyphBitmap bitmap = glyph.bitmap();
                        if (bitmap.empty()) continue;
                        left += bitmap.left() * multiplier;
                        top = cellTop + (line.baseline() + glyph.y() + bitmap.top()) * multiplier;
                        width = bitmap.width() * multiplier; height = bitmap.height() * multiplier;
                    } else {
                        top = cellTop + glyph.y() * multiplier;
                        width = (glyph.kind() == PlacedGlyph.Kind.NATIVE
                                ? MenuGlyphs.inkWidthIndex(draw.scale() < 1 ? MenuGlyphs.Face.LIGHT : MenuGlyphs.Face.BOLD, glyph.glyph())
                                : (draw.scale() < 1 ? 6 : 9)) * multiplier;
                        height = (draw.scale() < 1 ? 8 : 10) * multiplier;
                    }
                    assertTrue(left >= 0 && left + width <= maxWidth && top >= 0 && top + height <= 224,
                            surface + ": clipped glyph at " + left + "," + top + ": " + draw.text());
                }
                cellTop += line.metrics().lineHeight() * multiplier;
            }
        }
    }

    private static void clear() {
        glViewport(0, 0, 320, 224); glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glClearColor(0, 0, 0, 1); glClear(GL_COLOR_BUFFER_BIT);
    }

    private static void click(LaunchConfigPanel panel, com.openggf.control.InputHandler input, int x, int y) {
        panel.update(input, new com.openggf.control.MenuInput.Pointer(x, y, true, true, false, 0));
    }

    private static void export(String name) throws Exception {
        String destination = System.getenv("OPENGGF_I18N_UI_SPECIMENS");
        if (destination == null || destination.isBlank()) return;
        Path root = Path.of(destination); Files.createDirectories(root);
        ScreenshotCapture.savePNG(ScreenshotCapture.captureFramebuffer(320, 224), root.resolve(name + ".png"));
    }
}
