package com.openggf.editor.share;

import com.openggf.ContentImportScreen;
import com.openggf.ContentImportScreenRenderer;
import com.openggf.ContentImportService;
import com.openggf.ModManagerScreenHost;
import com.openggf.control.InputHandler;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.MenuChrome;
import com.openggf.game.preview.TitlePreviewProvider;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.i18n.UiLocalePreviewOverlay;
import com.openggf.i18n.UiLocaleState;
import com.openggf.i18n.UiMessages;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.level.objects.creation.LookSet;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.platform.memory.MemoryUtil;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.lwjgl.glfw.GLFW;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Offscreen visual verification of all Share &amp; Friend surfaces through real production classes
 * ({@link ShareMenuFlow}, {@link ContentImportScreen}, {@link ModManagerScreen}) across 3 window
 * sizes (320x224, 1280x720, 1920x1080) and 4 languages (English, German, Japanese, Arabic RTL).
 *
 * <p>Set {@code OPENGGF_SHARE_PICTURES} or {@code -Dopenggf.share.pictures=...} to save PNGs.
 */
@Isolated
class TestShareMenuRendering {
    @TempDir Path tempDir;

    private enum Lang { EN("en"), DE("de"), JA("ja"), AR("ar");
        final String code;
        Lang(String code) { this.code = code; }
    }

    private static final int[][] MODES = {
            {320, 224, 320},
            {1280, 720, 398},
            {1920, 1080, 398}
    };

    @Test
    void rendersAllShareAndFriendSurfacesAcrossThreeSizesAndFourLanguages() throws Exception {
        UiLocaleState savedLocale = UiLocaleState.capture();
        String outProp = System.getenv("OPENGGF_SHARE_PICTURES");
        if (outProp == null || outProp.isBlank()) {
            outProp = System.getProperty("openggf.share.pictures", "");
        }
        Path outDir = outProp.isBlank() ? null : Files.createDirectories(Path.of(outProp));

        EditorProjectDocument doc = sampleDocument(tempDir.resolve("emerald-project"));
        Path trackFile = doc.path().getParent().resolve("audio/coast.wav");
        PixelImage cover = LevelCoverGenerator.render(doc.level(), doc.metadata().startX(), doc.metadata().startY());
        Path samplePng = writePaddedSpriteSheetPng(tempDir.resolve("hero-sheet.png"));

        // Build a real shared level JAR with cover, title, author, summary, remix, sprites, and looks.
        Path sharedJar = tempDir.resolve("Emerald-Coast.jar");
        var shareService = new LevelShareService();
        GameModule s2 = GameModuleRegistry.createStockModule(GameId.S2);
        var shareResult = shareService.shareLevel(doc,
                new LevelShareService.ShareRequest("Emerald Coast", "Farrell", "Fast seaside sprint",
                        true, sharedJar, cover), s2);
        Path modsDir = Files.createDirectories(tempDir.resolve("friend-mods"));
        shareService.installToMods(sharedJar, modsDir);

        try {
            for (int[] mode : MODES) {
                int fbW = mode[0];
                int fbH = mode[1];
                int logicalW = mode[2];
                String res = fbW + "x" + fbH;

                try (var context = PresentationOffscreenTestContext.openConfigured(fbW, fbH,
                        PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
                     var menuRenderer = new EditorProjectMenuRenderer();
                     var importRenderer = new ContentImportScreenRenderer()) {

                    var modQuadRenderer = new TexturedQuadRenderer();
                    var modFont = new MenuPixelFont();
                    modQuadRenderer.init();
                    modFont.init("pixel-font.png", modQuadRenderer);
                    try {
                        for (Lang lang : Lang.values()) {
                            installLanguage(lang);

                            // 1. Share form (real ShareMenuFlow + cover + sprites & looks count)
                            EditorProjectMenu shareForm = new EditorProjectMenu();
                            createFlow(shareForm, doc).openShareLevel();
                            assertNotNull(shareForm.previewImage());
                            captureMenu(menuRenderer, shareForm, fbW, fbH, logicalW, outDir,
                                    "share-form-" + res + "-" + lang.code + ".png");

                            // 2. Share result (real ShareMenuFlow + cover + friend hint)
                            EditorProjectMenu shareResMenu = new EditorProjectMenu();
                            createFlow(shareResMenu, doc).showShareResult(shareResult, false);
                            assertNotNull(shareResMenu.previewImage());
                            captureMenu(menuRenderer, shareResMenu, fbW, fbH, logicalW, outDir,
                                    "share-result-" + res + "-" + lang.code + ".png");

                            // 3. Grouped Level music list (Your music + Same as original + Zones/Bosses/Jingles + CURRENT)
                            EditorProjectMenu musicList = new EditorProjectMenu();
                            createFlow(musicList, doc).openLevelMusic();
                            captureMenu(menuRenderer, musicList, fbW, fbH, logicalW, outDir,
                                    "music-list-" + res + "-" + lang.code + ".png");

                            // 4. Custom track options (Loop from, Loop to, Hear the join)
                            EditorProjectMenu trackOpts = new EditorProjectMenu();
                            createFlow(trackOpts, doc).openCustomTrackOptions(
                                    doc, trackFile, doc.media().findTrack("coast-theme"));
                            captureMenu(menuRenderer, trackOpts, fbW, fbH, logicalW, outDir,
                                    "track-options-" + res + "-" + lang.code + ".png");

                            // 5. PNG import preview (26x24 padded -> clear single size copy + Auto)
                            EditorProjectMenu pngPreview = new EditorProjectMenu();
                            createFlow(pngPreview, doc).openPngImportPreview(samplePng);
                            assertNotNull(pngPreview.previewImage());
                            captureMenu(menuRenderer, pngPreview, fbW, fbH, logicalW, outDir,
                                    "png-preview-" + res + "-" + lang.code + ".png");

                            // 6. Level check failure
                            EditorProjectMenu checkFail = new EditorProjectMenu();
                            var failReport = new LevelShareCheck.Report(List.of(
                                    new LevelShareCheck.Issue(LevelShareCheck.IssueCode.INVALID_SPAWN,
                                            LevelShareCheck.Severity.ERROR,
                                            UiMessages.text("share.check.issue.invalid_spawn.summary"),
                                            UiMessages.text("share.check.issue.invalid_spawn.next")),
                                    new LevelShareCheck.Issue(LevelShareCheck.IssueCode.MISSING_LEVEL_MUSIC,
                                            LevelShareCheck.Severity.ERROR,
                                            UiMessages.text("share.check.issue.missing_level_music.summary",
                                                    Map.of("track", "coast-theme")),
                                            UiMessages.text("share.check.issue.missing_level_music.next"))), 2, 1);
                            createFlow(checkFail, doc).showCheckFailure(failReport);
                            captureMenu(menuRenderer, checkFail, fbW, fbH, logicalW, outDir,
                                    "level-check-" + res + "-" + lang.code + ".png");

                            // 7. Friend drop screen (real ContentImportScreen + ContentImportScreenRenderer + cover)
                            captureFriendDrop(importRenderer, sharedJar, fbW, fbH, logicalW, outDir,
                                    "friend-drop-" + res + "-" + lang.code + ".png");

                            // 8. Mod Manager details page (real ModManagerScreen + local cover.png)
                            captureModDetails(modQuadRenderer, modFont, modsDir, fbW, fbH, logicalW, outDir,
                                    "mod-details-" + res + "-" + lang.code + ".png");
                        }
                    } finally {
                        modFont.cleanup();
                        modQuadRenderer.cleanup();
                    }
                }
            }
        } finally {
            savedLocale.restore();
        }
    }

    private void captureMenu(EditorProjectMenuRenderer renderer, EditorProjectMenu menu,
                             int fbW, int fbH, int logicalW, Path outDir, String filename) throws Exception {
        glViewport(0, 0, fbW, fbH);
        glClearColor(0.03f, 0.05f, 0.09f, 1.0f);
        glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        float[] projection = OrthoMatrix.ortho2D(0, logicalW, 0, 224);
        renderer.render(menu, projection, logicalW);
        assertEquals(GL_NO_ERROR, glGetError());
        verifyAndSave(fbW, fbH, outDir, filename);
    }

    private void captureFriendDrop(ContentImportScreenRenderer renderer, Path sharedJar,
                                   int fbW, int fbH, int logicalW, Path outDir, String filename) throws Exception {
        var service = new ContentImportService(tempDir.resolve("drop-target-" + fbW));
        var screen = new ContentImportScreen(service, new ContentImportScreen.Host() {
            @Override public void openProject(EditorProjectDocument document) { }
            @Override public void importLevel(ModLevelDefinition level, GameId game) { }
            @Override public void modInstalled(Path installedJar) { }
            @Override public void closed() { }
        });
        try {
            screen.drop(List.of(sharedJar));
            var input = new InputHandler();
            long deadline = System.currentTimeMillis() + 5_000L;
            while (screen.busy() && System.currentTimeMillis() < deadline) {
                screen.update(input);
                if (screen.busy()) Thread.sleep(10);
            }
            screen.update(input);
            assertFalse(screen.busy(), "Dropped shared level inspection should complete");
            assertNull(screen.error(), () -> "Unexpected drop error: " + screen.error());

            glViewport(0, 0, fbW, fbH);
            glClearColor(0.03f, 0.05f, 0.09f, 1.0f);
            glClear(GL_COLOR_BUFFER_BIT);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            float[] projection = OrthoMatrix.ortho2D(0, logicalW, 0, 224);
            renderer.render(screen, projection, logicalW);
            assertEquals(GL_NO_ERROR, glGetError());
            verifyAndSave(fbW, fbH, outDir, filename);
        } finally {
            screen.close();
        }
    }

    private void captureModDetails(TexturedQuadRenderer quadRenderer, MenuPixelFont font, Path modsDir,
                                   int fbW, int fbH, int logicalW, Path outDir, String filename) throws Exception {
        var scanned = new DefaultModRepositoryScanner().scan(modsDir);
        var stateStore = new ModStateStore(modsDir);
        ModState state = stateStore.load().state();
        ModCatalog catalog = new EffectiveCatalogBuilder().build(scanned, state);
        var editor = new PendingModStateEditor(state, catalog.scanned(), stateStore);
        var screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(),
                ModManagerScreenHost.textSink(font));
        var host = new ModManagerScreenHost(screen);
        try {
            var input = new InputHandler();
            // Focus Details button (RIGHT) and open it (ENTER)
            input.handleKeyEvent(GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_PRESS);
            host.update(input);
            input.handleKeyEvent(GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_RELEASE);
            input.update();
            host.update(input);
            input.handleKeyEvent(GLFW.GLFW_KEY_ENTER, GLFW.GLFW_PRESS);
            host.update(input);
            input.handleKeyEvent(GLFW.GLFW_KEY_ENTER, GLFW.GLFW_RELEASE);
            input.update();

            long deadline = System.currentTimeMillis() + 5_000L;
            while (host.detailCover() == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(10);
            }
            TitlePreviewProvider.Image cover = host.detailCover();
            assertNotNull(cover, "Mod Manager details page must load cover.png off-thread");

            glViewport(0, 0, fbW, fbH);
            glClearColor(0.03f, 0.05f, 0.09f, 1.0f);
            glClear(GL_COLOR_BUFFER_BIT);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

            int margin = Math.max(0, (logicalW - 320) / 2);
            if (margin > 0) {
                quadRenderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, logicalW, 0, 224));
                font.beginMegaBatch();
                MenuChrome.widePageFrame(font, logicalW, margin);
                font.endMegaBatch();
            }
            quadRenderer.setProjectionMatrix(OrthoMatrix.ortho2D(-margin, logicalW - margin, 0, 224));
            host.render();

            // Draw cover inside the exact MasterTitleScreen.drawModManager() slot (206, 54, 96, 66)
            int texId = uploadCoverTexture(cover);
            try {
                int[] fit = fitAspect(cover.width(), cover.height(), 206, 54, 96, 66);
                quadRenderer.drawTexture(texId, fit[0], 224 - fit[1] - fit[3], fit[2], fit[3]);
            } finally {
                PngTextureLoader.deleteTexture(texId);
            }
            assertEquals(GL_NO_ERROR, glGetError());
            verifyAndSave(fbW, fbH, outDir, filename);
        } finally {
            host.close();
        }
    }

    private static int uploadCoverTexture(TitlePreviewProvider.Image image) {
        int w = image.width(), h = image.height();
        byte[] src = image.rgba();
        ByteBuffer buf = MemoryUtil.memAlloc(w * h * 4);
        try {
            int rowBytes = w * 4;
            for (int y = h - 1; y >= 0; y--) {
                buf.put(src, y * rowBytes, rowBytes);
            }
            buf.flip();
            int texId = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texId);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, buf);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glBindTexture(GL_TEXTURE_2D, 0);
            return texId;
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    private static int[] fitAspect(int imgW, int imgH, int boxX, int boxY, int boxW, int boxH) {
        float scale = Math.min((float) boxW / imgW, (float) boxH / imgH);
        int drawW = Math.max(1, Math.round(imgW * scale));
        int drawH = Math.max(1, Math.round(imgH * scale));
        int drawX = boxX + (boxW - drawW) / 2;
        int drawY = boxY + (boxH - drawH) / 2;
        return new int[]{drawX, drawY, drawW, drawH};
    }

    private static void verifyAndSave(int fbW, int fbH, Path outDir, String filename) throws Exception {
        RgbaImage picture = ScreenshotCapture.captureFramebuffer(fbW, fbH);
        assertEquals(fbW, picture.width());
        assertEquals(fbH, picture.height());
        int brightPixels = 0;
        for (int argb : picture.pixels()) {
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            if (r > 160 || g > 160 || b > 160) brightPixels++;
        }
        assertTrue(brightPixels > 200, "Expected crisp rendered UI pixels in " + filename);
        if (outDir != null) {
            ScreenshotCapture.savePNG(picture, outDir.resolve(filename));
        }
    }

    private ShareMenuFlow createFlow(EditorProjectMenu menu, EditorProjectDocument doc) {
        var prefs = new SharePreferences(tempDir.resolve("prefs.json"));
        try {
            prefs.save(SharePreferences.Snapshot.EMPTY.remember("level:emerald-coast.ogfproject",
                    new SharePreferences.Entry("Emerald Coast", "Farrell", "Fast seaside sprint", true)));
        } catch (Exception ignored) {
            throw new IllegalStateException(ignored);
        }
        return new ShareMenuFlow(new ShareMenuFlow.Host() {
            @Override public EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return doc; }
            @Override public GameModule currentModule() { return GameModuleRegistry.createStockModule(GameId.S2); }
            @Override public Path exportsDirectory() { return tempDir.resolve("exports"); }
            @Override public Path modsDirectory() { return tempDir.resolve("mods"); }
            @Override public SharePreferences preferences() { return prefs; }
            @Override public void finishPendingEdits() { }
            @Override public void saveDocument(EditorProjectDocument d) { }
            @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic m, EditorProjectMedia media) { }
            @Override public void importSpriteFile(SpriteFile s) { }
            @Override public void status(String message) { }
            @Override public boolean canPlayAsFriend() { return true; }
            @Override public int[] currentViewCenter() { return new int[]{160, 112}; }
            @Override public Optional<ShareMenuFlow.AudioTiming> probeAudioTiming(Path audioFile) {
                return Optional.of(new ShareMenuFlow.AudioTiming(22050, 22050 * 5));
            }
        }, new LevelShareService(), () -> true, path -> true);
    }

    private static void installLanguage(Lang lang) throws Exception {
        if (lang == Lang.EN) {
            UiMessages.selectLanguage("en");
            return;
        }
        UiLocalePreviewOverlay.install(lang.code, shareOverlays(lang));
    }

    /** Draft locale overlays for visual inspection without editing committed locale ARBs. */
    private static Map<String, String> shareOverlays(Lang lang) {
        Map<String, String> m = new LinkedHashMap<>();
        if (lang == Lang.DE) {
            m.put("share.form.title", "Level teilen");
            m.put("share.form.subtitle", "Erstellt eine spielbare Datei für {game}");
            m.put("share.form.help", "Schreibt eine Mod-Datei ohne Code. Ohne Beschreibung wird der Titel genutzt.");
            m.put("share.form.field_title", "Titel");
            m.put("share.form.field_author", "Ersteller");
            m.put("share.form.field_description", "Beschreibung");
            m.put("share.form.field_remix", "Remix");
            m.put("share.form.field_cover", "Titelbild");
            m.put("share.form.cover_start", "Levelstart");
            m.put("share.form.cover_view", "Diese Ansicht");
            m.put("share.form.cover_caption", "Titelbild");
            m.put("share.form.yes", "Ja");
            m.put("share.form.no", "Nein");
            m.put("share.form.submit", "Datei erstellen");
            m.put("share.form.check_passed", "Level-Prüfung bestanden");
            m.put("share.form.check_passed_with_art", "Geprüft: {art} enthalten");
            m.put("share.check.travels_both", "{sprites, plural, one {# Sprite} other {# Sprites}}, {looks, plural, one {# Look} other {# Looks}}");
            m.put("share.check.travels_sprites", "{sprites, plural, one {# Sprite} other {# Sprites}}");
            m.put("share.check.travels_looks", "{looks, plural, one {# Look} other {# Looks}}");
            m.put("share.result.title", "Bereit zum Teilen");
            m.put("share.result.subtitle", "{file} ({size})");
            m.put("share.result.friend_hint", "In OpenGGF ziehen oder in den Mods-Ordner legen.");
            m.put("share.result.play_as_friend", "Wie ein Freund spielen");
            m.put("share.result.play_as_friend_note", "Datei installieren, spielen und zum Editor zurück");
            m.put("share.result.add_to_mods", "Zu meinen Mods hinzufügen");
            m.put("share.result.add_to_mods_note", "Jetzt installieren und im Menü spielen");
            m.put("share.result.show_file", "Datei anzeigen");
            m.put("share.result.show_file_note", "Ordner mit dieser Datei öffnen");
            m.put("share.result.done", "Fertig");
            m.put("share.result.done_note", "Level weiter bearbeiten");
            m.put("share.result.details_travels", "Enthaltene Grafik");
            m.put("share.music.title", "Levelmusik");
            m.put("share.music.subtitle", "Aktuell: {music}");
            m.put("share.music.preview_status", "Auswählen für Vorschau. Enter zum Übernehmen.");
            m.put("share.music.group.custom", "Deine Musik");
            m.put("share.music.group.zones", "Zonen und Akte");
            m.put("share.music.group.bosses", "Bosse");
            m.put("share.music.group.jingles", "Jingles und Menüs");
            m.put("share.music.add_own", "Eigene Musik hinzufügen");
            m.put("share.music.add_own_note", "WAV/OGG wählen oder ins Fenster ziehen");
            m.put("share.music.same_as_original", "Wie im Original-Level");
            m.put("share.music.same_as_original_note", "{track} verwenden");
            m.put("share.music.current_tag", "AKTUELL");
            m.put("share.music.custom_note", "{loop, select, true {Eigener Titel, Schleife} other {Eigener Titel, einmalig}}");
            m.put("share.music.custom_loop_range", "Schleife {start} bis {end}");
            m.put("share.music.stock_note", "Spielmusik");
            m.put("share.music.confirm_title", "Eigene Musik");
            m.put("share.music.confirm_subtitle", "Im Projekt als {file}");
            m.put("share.music.field_name", "Titelname");
            m.put("share.music.field_loop", "Schleife");
            m.put("share.music.field_loop_from", "Schleife ab");
            m.put("share.music.field_loop_to", "Schleife bis");
            m.put("share.music.loop_end_full", "Ende ({time})");
            m.put("share.music.hear_join", "Übergang hören");
            m.put("share.music.hear_join_hint", "Letzte 3s zum Start");
            m.put("share.music.confirm_submit", "Für dieses Level nutzen");
            m.put("share.png.title", "Bild importieren");
            m.put("share.png.subtitle", "{frames, plural, one {# Bild} other {# Bilder}}, {foundWidth, number, integer}x{foundHeight, number, integer}, {before, number, integer} zu {after, number, integer} Farben");
            m.put("share.png.subtitle_padded", "{frames, plural, one {# Bild} other {# Bilder}}, {foundWidth, number, integer}x{foundHeight, number, integer} (Sprite {spriteWidth, number, integer}x{spriteHeight, number, integer}), {before, number, integer} zu {after, number, integer} Farben");
            m.put("share.png.field_name", "Spritename");
            m.put("share.png.field_cell", "Zelle");
            m.put("share.png.field_scale", "Skalierung");
            m.put("share.png.field_dither", "Dithering");
            m.put("share.png.field_transparency", "Transparenz");
            m.put("share.png.cell_auto", "Auto");
            m.put("share.png.cell_single", "Ganzes Bild");
            m.put("share.png.dither_off", "Aus");
            m.put("share.png.dither_on", "Ein");
            m.put("share.png.trans_auto", "Alpha");
            m.put("share.png.trans_corner", "Ecke oben links");
            m.put("share.png.submit", "Zum Projekt hinzufügen");
            m.put("share.png.status_ready", "Vorschau bereit. Optionen anpassen oder hinzufügen.");
            m.put("share.check.title", "Level-Prüfung");
            m.put("share.check.subtitle", "{count, plural, one {# Problem vor dem Teilen beheben} other {# Probleme vor dem Teilen beheben}}");
            m.put("share.check.details", "Vollständige Prüfliste lesen");
            m.put("share.check.back", "Zurück zum Editor");
            m.put("share.check.back_note", "Zurückkehren und das Problem oben beheben");
            m.put("share.check.severity.error", "Fehler");
            m.put("share.check.severity.warning", "Hinweis");
            m.put("share.check.issue.invalid_spawn.summary", "Spielerstart ist blockiert oder außerhalb des Levels.");
            m.put("share.check.issue.invalid_spawn.next", "Spielerstart auf eine freie Stelle verschieben.");
            m.put("share.check.issue.missing_level_music.summary", "Ausgewählte Musik {track} fehlt im Projekt.");
            m.put("share.check.issue.missing_level_music.next", "Musik erneut hinzufügen oder Spielmusik wählen.");
            m.put("share.import.level_caps", "LEVEL");
            m.put("share.import.levels_caps", "{count, plural, one {# LEVEL} other {# LEVEL}}");
            m.put("share.import.play_now", "Jetzt spielen");
            m.put("share.import.missing_game_file", "Benötigt {game}-Spieldatei zum Spielen.");
            m.put("share.import.shared_by", "Von {author}");
            m.put("share.import.action_remix", "Kopie zum Remixen öffnen");
        } else if (lang == Lang.JA) {
            m.put("share.form.title", "レベルを共有");
            m.put("share.form.subtitle", "{game}用のプレイ可能なファイルを作成します");
            m.put("share.form.help", "コードなしのMODファイルを作成します。説明が空ならタイトルを使います。");
            m.put("share.form.field_title", "タイトル");
            m.put("share.form.field_author", "作者");
            m.put("share.form.field_description", "説明");
            m.put("share.form.field_remix", "リミックス");
            m.put("share.form.field_cover", "カバー");
            m.put("share.form.cover_start", "開始位置");
            m.put("share.form.cover_view", "現在の表示");
            m.put("share.form.cover_caption", "カバー");
            m.put("share.form.yes", "許可");
            m.put("share.form.no", "禁止");
            m.put("share.form.submit", "共有ファイルを作成");
            m.put("share.form.check_passed", "レベルチェックに合格しました");
            m.put("share.form.check_passed_with_art", "チェック合格: {art}を含む");
            m.put("share.check.travels_both", "スプライト{sprites, number, integer}件・ルック{looks, number, integer}件");
            m.put("share.check.travels_sprites", "スプライト{sprites, number, integer}件");
            m.put("share.check.travels_looks", "ルック{looks, number, integer}件");
            m.put("share.result.title", "共有の準備完了");
            m.put("share.result.subtitle", "{file} ({size})");
            m.put("share.result.friend_hint", "OpenGGFにドロップするかmodsフォルダに入れます。");
            m.put("share.result.play_as_friend", "友達と同じように遊ぶ");
            m.put("share.result.play_as_friend_note", "追加して遊び、終わったらエディターに戻る");
            m.put("share.result.add_to_mods", "自分のMODに追加");
            m.put("share.result.add_to_mods_note", "今すぐ追加してメニューから遊ぶ");
            m.put("share.result.show_file", "ファイルを表示");
            m.put("share.result.show_file_note", "このファイルのあるフォルダを開く");
            m.put("share.result.done", "完了");
            m.put("share.result.done_note", "レベルの編集を続ける");
            m.put("share.result.details_travels", "同梱アート");
            m.put("share.music.title", "レベルBGM");
            m.put("share.music.subtitle", "再生中: {music}");
            m.put("share.music.preview_status", "カーソル移動で試聴、Enterで決定。");
            m.put("share.music.group.custom", "自分の音楽");
            m.put("share.music.group.zones", "ゾーン・アクト");
            m.put("share.music.group.bosses", "ボス");
            m.put("share.music.group.jingles", "ジングル・メニュー");
            m.put("share.music.add_own", "自分の音楽を追加");
            m.put("share.music.add_own_note", "WAV/OGGを選ぶかウィンドウにドロップ");
            m.put("share.music.same_as_original", "元のレベルと同じ曲");
            m.put("share.music.same_as_original_note", "{track}を使う");
            m.put("share.music.current_tag", "現在");
            m.put("share.music.custom_note", "{loop, select, true {カスタム曲 (ループ)} other {カスタム曲 (1回)}}");
            m.put("share.music.custom_loop_range", "ループ {start}〜{end}");
            m.put("share.music.stock_note", "ゲームBGM");
            m.put("share.music.confirm_title", "カスタム曲設定");
            m.put("share.music.confirm_subtitle", "保存先: {file}");
            m.put("share.music.field_name", "曲名");
            m.put("share.music.field_loop", "ループ");
            m.put("share.music.field_loop_from", "ループ開始");
            m.put("share.music.field_loop_to", "ループ終了");
            m.put("share.music.loop_end_full", "終端 ({time})");
            m.put("share.music.hear_join", "つなぎ目を試聴");
            m.put("share.music.hear_join_hint", "末尾3秒から開始点へ");
            m.put("share.music.confirm_submit", "このレベルで使う");
            m.put("share.png.title", "画像をインポート");
            m.put("share.png.subtitle", "{frames, number, integer}フレーム、{foundWidth, number, integer}x{foundHeight, number, integer}、{before, number, integer}色→{after, number, integer}色");
            m.put("share.png.subtitle_padded", "{frames, number, integer}フレーム、{foundWidth, number, integer}x{foundHeight, number, integer} (スプライト{spriteWidth, number, integer}x{spriteHeight, number, integer})、{before, number, integer}→{after, number, integer}色");
            m.put("share.png.field_name", "名前");
            m.put("share.png.field_cell", "セルサイズ");
            m.put("share.png.field_scale", "縮小倍率");
            m.put("share.png.field_dither", "ディザ");
            m.put("share.png.field_transparency", "透過色");
            m.put("share.png.cell_auto", "自動");
            m.put("share.png.cell_single", "画像全体");
            m.put("share.png.dither_off", "オフ");
            m.put("share.png.dither_on", "オン");
            m.put("share.png.trans_auto", "アルファ");
            m.put("share.png.trans_corner", "左上の色");
            m.put("share.png.submit", "プロジェクトに追加");
            m.put("share.png.status_ready", "プレビュー準備完了。調整して追加できます。");
            m.put("share.check.title", "レベルチェック");
            m.put("share.check.subtitle", "共有前に{count, number, integer}件の問題を修正してください");
            m.put("share.check.details", "チェックリストを読む");
            m.put("share.check.back", "エディターに戻る");
            m.put("share.check.back_note", "レベルに戻って上の問題を修正します");
            m.put("share.check.severity.error", "エラー");
            m.put("share.check.severity.warning", "注意");
            m.put("share.check.issue.invalid_spawn.summary", "開始位置が地形に重なっているか範囲外です。");
            m.put("share.check.issue.invalid_spawn.next", "開始位置を空いた場所へ移動してください。");
            m.put("share.check.issue.missing_level_music.summary", "選択中の曲 {track} が見つかりません。");
            m.put("share.check.issue.missing_level_music.next", "曲を追加し直すかゲームBGMを選んでください。");
            m.put("share.import.level_caps", "レベル");
            m.put("share.import.levels_caps", "{count, number, integer}レベル");
            m.put("share.import.play_now", "今すぐ遊ぶ");
            m.put("share.import.missing_game_file", "遊ぶには{game}のゲームファイルが必要です。");
            m.put("share.import.shared_by", "作者: {author}");
            m.put("share.import.action_remix", "コピーを開いてリミックス");
        } else if (lang == Lang.AR) {
            m.put("share.form.title", "مشاركة المرحلة");
            m.put("share.form.subtitle", "ينشئ ملفاً قابلاً للعب لـ {game}");
            m.put("share.form.help", "ينشئ ملف تعديل بلا شيفرة. اترك الوصف فارغاً لاستخدام العنوان.");
            m.put("share.form.field_title", "العنوان");
            m.put("share.form.field_author", "المؤلف");
            m.put("share.form.field_description", "الوصف");
            m.put("share.form.field_remix", "الريمكس");
            m.put("share.form.field_cover", "الغلاف");
            m.put("share.form.cover_start", "بداية المرحلة");
            m.put("share.form.cover_view", "هذا المنظر");
            m.put("share.form.cover_caption", "الغلاف");
            m.put("share.form.yes", "نعم");
            m.put("share.form.no", "لا");
            m.put("share.form.submit", "إنشاء ملف المشاركة");
            m.put("share.form.check_passed", "نجح فحص المرحلة");
            m.put("share.form.check_passed_with_art", "نجح الفحص: {art}");
            m.put("share.check.travels_both", "{sprites, number, integer} رسوم و{looks, number, integer} مظهر");
            m.put("share.check.travels_sprites", "{sprites, number, integer} رسوم");
            m.put("share.check.travels_looks", "{looks, number, integer} مظهر");
            m.put("share.result.title", "جاهز للمشاركة");
            m.put("share.result.subtitle", "{file} ({size})");
            m.put("share.result.friend_hint", "أسقط الملف على OpenGGF أو ضعه في مجلد mods.");
            m.put("share.result.play_as_friend", "اللعب كصديق");
            m.put("share.result.play_as_friend_note", "تثبيت الملف ولعبه ثم العودة للمحرر");
            m.put("share.result.add_to_mods", "إضافة إلى تعديلاتي");
            m.put("share.result.add_to_mods_note", "تثبيت الآن واللعب من القائمة العادية");
            m.put("share.result.show_file", "إظهار الملف");
            m.put("share.result.show_file_note", "فتح المجلد الذي يحتوي على هذا الملف");
            m.put("share.result.done", "تم");
            m.put("share.result.done_note", "متابعة تعديل هذه المرحلة");
            m.put("share.result.details_travels", "الفن المرفق");
            m.put("share.music.title", "موسيقى المرحلة");
            m.put("share.music.subtitle", "الحالية: {music}");
            m.put("share.music.preview_status", "تحرك للمعاينة واضغط Enter للاختيار.");
            m.put("share.music.group.custom", "موسيقاك");
            m.put("share.music.group.zones", "المناطق والفصول");
            m.put("share.music.group.bosses", "الزعماء");
            m.put("share.music.group.jingles", "النغمات والقوائم");
            m.put("share.music.add_own", "إضافة موسيقاك الخاصة");
            m.put("share.music.add_own_note", "اختر WAV أو OGG أو أسقطه على النافذة");
            m.put("share.music.same_as_original", "نفس المرحلة الأصلية");
            m.put("share.music.same_as_original_note", "استخدام {track}");
            m.put("share.music.current_tag", "الحالي");
            m.put("share.music.custom_note", "{loop, select, true {موسيقى مخصصة، تكرار} other {موسيقى مخصصة}}");
            m.put("share.music.custom_loop_range", "تكرار {start} إلى {end}");
            m.put("share.music.stock_note", "موسيقى اللعبة");
            m.put("share.music.confirm_title", "موسيقى مخصصة");
            m.put("share.music.confirm_subtitle", "يُنسخ إلى المشروع باسم {file}");
            m.put("share.music.field_name", "اسم المقطع");
            m.put("share.music.field_loop", "تكرار");
            m.put("share.music.field_loop_from", "التكرار من");
            m.put("share.music.field_loop_to", "التكرار إلى");
            m.put("share.music.loop_end_full", "النهاية ({time})");
            m.put("share.music.hear_join", "سماع الوصلة");
            m.put("share.music.hear_join_hint", "آخر 3 ثوانٍ نحو البداية");
            m.put("share.music.confirm_submit", "استخدام لهذه المرحلة");
            m.put("share.png.title", "استيراد صورة");
            m.put("share.png.subtitle", "{frames, number, integer} إطار، {foundWidth, number, integer}x{foundHeight, number, integer}، {before, number, integer} إلى {after, number, integer} لون");
            m.put("share.png.subtitle_padded", "{frames, number, integer} إطار، {foundWidth, number, integer}x{foundHeight, number, integer} (سبرايت {spriteWidth, number, integer}x{spriteHeight, number, integer})، {before, number, integer} إلى {after, number, integer} لون");
            m.put("share.png.field_name", "الاسم");
            m.put("share.png.field_cell", "حجم الخلية");
            m.put("share.png.field_scale", "التصغير");
            m.put("share.png.field_dither", "التدرج");
            m.put("share.png.field_transparency", "الشفافية");
            m.put("share.png.cell_auto", "تلقائي");
            m.put("share.png.cell_single", "الصورة كاملة");
            m.put("share.png.dither_off", "إيقاف");
            m.put("share.png.dither_on", "تشغيل");
            m.put("share.png.trans_auto", "ألفا");
            m.put("share.png.trans_corner", "لون الزاوية");
            m.put("share.png.submit", "إضافة إلى المشروع");
            m.put("share.png.status_ready", "المعاينة جاهزة. عدّل الخيارات أو أضف للمشروع.");
            m.put("share.check.title", "فحص المرحلة");
            m.put("share.check.subtitle", "أصلح {count, number, integer} مشكلة قبل المشاركة");
            m.put("share.check.details", "قراءة القائمة الكاملة");
            m.put("share.check.back", "العودة للمحرر");
            m.put("share.check.back_note", "العودة للمرحلة وإصلاح المشكلة أعلاه");
            m.put("share.check.severity.error", "خطأ");
            m.put("share.check.severity.warning", "ملاحظة");
            m.put("share.check.issue.invalid_spawn.summary", "نقطة البداية محجوبة أو خارج حدود المرحلة.");
            m.put("share.check.issue.invalid_spawn.next", "انقل نقطة البداية إلى مكان مفتوح.");
            m.put("share.check.issue.missing_level_music.summary", "الموسيقى المحددة {track} غير مرفقة.");
            m.put("share.check.issue.missing_level_music.next", "أضف الملف مجدداً أو اختر موسيقى اللعبة.");
            m.put("share.import.level_caps", "مرحلة");
            m.put("share.import.levels_caps", "{count, number, integer} مراحل");
            m.put("share.import.play_now", "العب الآن");
            m.put("share.import.missing_game_file", "يتطلب ملف لعبة {game} للعب.");
            m.put("share.import.shared_by", "بواسطة {author}");
            m.put("share.import.action_remix", "فتح نسخة للريمكس");
        }
        return m;
    }

    private static Path writePaddedSpriteSheetPng(Path output) throws Exception {
        // Two contiguous 26x24 hero sprites separated by a 3px transparent gutter (width 55 ->
        // non-divisible, so AutoSheet detects exact 26x24 and pads cleanly to 32x24 tiles!).
        int w = 55;
        int h = 24;
        int[] px = new int[w * h];
        for (int frame = 0; frame < 2; frame++) {
            int ox = frame * 29;
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 26; x++) {
                    double nx = (x - 12.5) / 13.0;
                    double ny = (y - 11.5) / 12.0;
                    double d2 = nx * nx + ny * ny;
                    if (d2 <= 1.0) {
                        int shade = Math.max(50, (int) Math.round(240 - d2 * 150));
                        int r = frame == 0 ? shade / 4 : Math.min(255, shade);
                        int g = Math.min(255, shade * 3 / 4 + x * 2);
                        int b = Math.min(255, shade);
                        px[y * w + (ox + x)] = 0xFF000000 | (r << 16) | (g << 8) | b;
                    }
                }
            }
            for (int ey = 8; ey <= 11; ey++) {
                for (int ex = 15; ex <= 18; ex++) {
                    px[ey * w + (ox + ex)] = ey < 10 ? 0xFFFFE040 : 0xFFFF9820;
                }
            }
        }
        PngCodec.write(output, new PixelImage(w, h, px));
        return output;
    }

    private static EditorProjectDocument sampleDocument(Path projectDir) throws Exception {
        var source = new AbstractLevel(0x40) {
            {
                patterns = new Pattern[]{new Pattern(), new Pattern()};
                patternCount = 2;
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        patterns[1].setPixel(x, y, (byte) (y < 2 ? 1 : ((x + y) % 2 == 0 ? 2 : 3)));
                    }
                }
                chunks = new Chunk[]{new Chunk(), new Chunk()};
                chunkCount = 2;
                chunks[0].restoreState(new int[]{0x4000, 0x4000, 0x4000, 0x4000, 0, 0});
                chunks[1].restoreState(new int[]{0x4001, 0x4001, 0x4001, 0x4001, 0, 0});
                blocks = new Block[]{new Block(8)};
                blockCount = 1;
                int[] state = new int[64];
                for (int cy = 4; cy < 8; cy++) {
                    for (int cx = 0; cx < 8; cx++) {
                        state[cy * 8 + cx] = 1;
                    }
                }
                blocks[0].restoreState(state);
                solidTiles = new SolidTile[]{new SolidTile(0, new byte[16], new byte[16], (byte) 0)};
                solidTileCount = 1;
                palettes = new Palette[]{new Palette(), new Palette(), new Palette(), new Palette()};
                palettes[2].setColor(0, new Palette.Color((byte) 36, (byte) 109, (byte) 219));
                palettes[2].setColor(1, new Palette.Color((byte) 36, (byte) 219, (byte) 73));
                palettes[2].setColor(2, new Palette.Color((byte) 182, (byte) 109, (byte) 36));
                palettes[2].setColor(3, new Palette.Color((byte) 109, (byte) 73, (byte) 36));
                map = new com.openggf.level.Map(2, 4, 2);
                objects = List.of();
                rings = List.of(
                        new com.openggf.level.rings.RingSpawn(96, 48, 0),
                        new com.openggf.level.rings.RingSpawn(120, 48, 1),
                        new com.openggf.level.rings.RingSpawn(144, 48, 2));
                minX = 0; minY = 0; maxX = 511; maxY = 255;
            }
            @Override public int getChunksPerBlockSide() { return 8; }
            @Override public int getBlockPixelSize() { return 128; }
        };
        var metadata = new EditorProjectMetadata(GameId.S2, "Emerald Coast", 0, 0, "fixture",
                48, 48, 0, 511, 0, 255, new FullLevelExporter.ExportMusic.Stock(0x81), null);
        var doc = EditorProjectDocument.create(metadata, source);
        doc.setCreations(CreationLibrary.EMPTY
                .with(CreationDefinition.blank("star", "Star", 16, 16, 0, new CreationBehaviour.Hazard()))
                .with(CreationDefinition.blank("orb", "Orb", 16, 16, 0, new CreationBehaviour.Hazard())));
        var pose = new LookSet.Pose(-8, -8, 16, 16, "a".repeat(64), List.of((0 << 4) | 2, (5 << 4) | 6));
        var pal = new CreationPalette("Rose",
                new int[]{0, 0x228, 0x44A, 0x66C, 0x88E, 0xAAE, 0xCCE, 0xEEE, 0, 0, 0, 0, 0, 0, 0, 0});
        doc.setLooks(LookSet.EMPTY.with("playable:sonic", new LookSet.Look(Map.of(0, pose), pal)));
        Files.createDirectories(projectDir.resolve("audio"));
        Files.write(projectDir.resolve("audio/coast.wav"), tinyWav());
        doc.setMedia(new EditorProjectMedia(
                List.of(new EditorProjectMedia.CustomTrack("coast-theme", "audio/coast.wav", true,
                        22050L, java.util.OptionalLong.empty(), 1.0f, false, null)),
                Map.of()));
        new com.openggf.editor.project.EditorProjectStore().save(projectDir.resolve("emerald-coast.ogfproject"), doc);
        return doc;
    }

    private static byte[] tinyWav() {
        int samples = 22050 * 5;
        int dataBytes = samples * 2;
        var buf = java.nio.ByteBuffer.allocate(44 + dataBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        buf.putInt(36 + dataBytes);
        buf.put("WAVE".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        buf.put("fmt ".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        buf.putInt(16).putShort((short) 1).putShort((short) 1).putInt(22050).putInt(44100)
                .putShort((short) 2).putShort((short) 16);
        buf.put("data".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        buf.putInt(dataBytes);
        return buf.array();
    }
}
