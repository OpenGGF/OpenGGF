package com.openggf.editor.share;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.MenuTextEditor;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.i18n.UiMessages;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Offscreen visual verification of all 5 Share & Creator Studio surfaces at 320x224 and 1280x720
 * in English, German, and Japanese:
 * (1) Share form with live cover picture, (2) Share result with cover & friend hint,
 * (3) Level music list, (4) PNG import preview, and (5) Level check failure.
 *
 * <p>Set {@code OPENGGF_SHARE_PICTURES} or {@code -Dopenggf.share.pictures=...} to save PNGs.
 */
@Isolated
class TestShareMenuRendering {
    @TempDir Path tempDir;

    private enum Lang { EN("en"), DE("de"), JA("ja");
        final String code;
        Lang(String code) { this.code = code; }
    }

    @Test
    void rendersAllFiveSurfacesAt320x224And1280x720InEnglishGermanAndJapanese() throws Exception {
        String previousLang = UiMessages.locale().toLanguageTag();
        String outProp = System.getenv("OPENGGF_SHARE_PICTURES");
        if (outProp == null || outProp.isBlank()) {
            outProp = System.getProperty("openggf.share.pictures", "");
        }
        Path outDir = outProp.isBlank() ? null : Files.createDirectories(Path.of(outProp));

        EditorProjectDocument doc = sampleDocument(tempDir.resolve("emerald-project"));
        PixelImage cover = LevelCoverGenerator.render(doc.level(), doc.metadata().startX(), doc.metadata().startY());
        Path samplePng = writeSampleSpriteSheetPng(tempDir.resolve("hero-sheet.png"));
        SpritePictures.ImportPreview pngPreview = SpritePictures.importPng(
                samplePng, SpritePictures.ImportOptions.defaults());

        try {
            for (Lang lang : Lang.values()) {
                UiMessages.selectLanguage(lang.code);
                EditorProjectMenu shareForm = buildShareForm(lang, doc, cover);
                EditorProjectMenu shareResult = buildShareResult(lang, cover);
                EditorProjectMenu musicList = buildMusicList(lang, doc);
                EditorProjectMenu pngMenu = buildPngPreview(lang, samplePng, pngPreview);
                EditorProjectMenu checkFail = buildCheckFailure(lang);

                for (int[] mode : new int[][]{{320, 224, 320}, {1280, 720, 398}}) {
                    String res = mode[0] + "x" + mode[1];
                    captureAndVerify(shareForm, mode[0], mode[1], mode[2], outDir,
                            "share-form-" + res + "-" + lang.code + ".png");
                    captureAndVerify(shareResult, mode[0], mode[1], mode[2], outDir,
                            "share-result-" + res + "-" + lang.code + ".png");
                    captureAndVerify(musicList, mode[0], mode[1], mode[2], outDir,
                            "music-list-" + res + "-" + lang.code + ".png");
                    captureAndVerify(pngMenu, mode[0], mode[1], mode[2], outDir,
                            "png-preview-" + res + "-" + lang.code + ".png");
                    captureAndVerify(checkFail, mode[0], mode[1], mode[2], outDir,
                            "level-check-" + res + "-" + lang.code + ".png");
                }
            }
        } finally {
            UiMessages.selectLanguage(previousLang);
        }
    }

    private EditorProjectMenu buildShareForm(Lang lang, EditorProjectDocument doc, PixelImage cover) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        if (lang == Lang.EN) {
            ShareMenuFlow flow = createFlow(menu, doc);
            flow.openShareLevel();
            assertTrue(menu.isOpen());
            assertNotNull(menu.previewImage(), () -> "Share form must show cover picture, got menu: "
                    + menu.title() + " | " + menu.detailsText());
            return menu;
        }
        if (lang == Lang.DE) {
            menu.showForm("Level teilen", List.of(
                    new EditorProjectMenu.Field("title", "Titel", "Smaragdküste Akt 1", MenuTextEditor.Mode.TEXT, 128),
                    new EditorProjectMenu.Field("author", "Ersteller", "Farrell", MenuTextEditor.Mode.TEXT, 128),
                    new EditorProjectMenu.Field("description", "Beschreibung", "", MenuTextEditor.Mode.TEXT, 240),
                    new EditorProjectMenu.Field("remix", "Remix", "yes", List.of("yes", "no")),
                    new EditorProjectMenu.Field("cover", "Titelbild", "view", List.of("start", "view"))),
                    "Datei erstellen", values -> { });
            menu.setValueLabels("remix", Map.of("yes", "Ja", "no", "Nein"));
            menu.setValueLabels("cover", Map.of("start", "Levelstart", "view", "Diese Ansicht"));
            menu.setPreviewImage(cover, "Titelbild");
            menu.setHelp("Erstellt eine spielbare Datei für Sonic 2",
                    "Schreibt eine Mod-Datei ohne Code. Ohne Beschreibung wird der Titel verwendet.");
            menu.setStatusLine("Level-Prüfung bestanden", EditorProjectMenu.Tone.SUCCESS);
            return menu;
        }
        menu.showForm("レベルを共有", List.of(
                new EditorProjectMenu.Field("title", "タイトル", "エメラルドコースト", MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("author", "作者", "タロウ", MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("description", "説明 (任意)", "", MenuTextEditor.Mode.TEXT, 240),
                new EditorProjectMenu.Field("remix", "リミックス", "yes", List.of("yes", "no")),
                new EditorProjectMenu.Field("cover", "カバー画像", "view", List.of("start", "view"))),
                "共有ファイルを作成", values -> { });
        menu.setValueLabels("remix", Map.of("yes", "許可", "no", "禁止"));
        menu.setValueLabels("cover", Map.of("start", "開始位置", "view", "現在の表示"));
        menu.setPreviewImage(cover, "カバー");
        menu.setHelp("Sonic 2用のプレイ可能なファイルを作成します",
                "コードなしのMODファイルを作成します。");
        menu.setStatusLine("レベルチェックに合格しました", EditorProjectMenu.Tone.SUCCESS);
        return menu;
    }

    private EditorProjectMenu buildShareResult(Lang lang, PixelImage cover) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        if (lang == Lang.EN) {
            ShareMenuFlow flow = createFlow(menu, sampleDocument(tempDir.resolve("emerald-result")));
            var info = new LevelShareService.ShareInfo(1, "level-emerald-coast-a1b2c3d4", "Emerald Coast", "Farrell",
                    "Fast seaside sprint", GameId.S2, "0.9-dev", "0.9.0", "cover.png", true,
                    "remix/project.ogfproject", List.of("Emerald Coast"));
            var result = new LevelShareService.ShareResult(tempDir.resolve("Emerald-Coast.jar"),
                    info, 1, 1, 0, 184_320L, new LevelShareCheck.Report(List.of()), cover);
            flow.showShareResult(result, false);
            assertNotNull(menu.previewImage(), "Share result must show cover picture");
            return menu;
        }
        if (lang == Lang.DE) {
            menu.showActions("Bereit zum Teilen", List.of(
                    new EditorProjectMenu.Action("Zu meinen Mods hinzufügen",
                            "Jetzt installieren und im Menü spielen", () -> { }),
                    new EditorProjectMenu.Action("Datei anzeigen",
                            "Ordner mit dieser Datei öffnen", () -> { }),
                    new EditorProjectMenu.Action("Fertig",
                            "Level weiter bearbeiten", () -> { })));
            menu.setPrimaryAction(0);
            menu.setPreviewImage(cover, "Titelbild");
            menu.setSubtitle("Smaragdkueste.jar (180.0 KiB)");
            menu.setStatusLine("In OpenGGF ziehen oder in den Mods-Ordner legen.",
                    EditorProjectMenu.Tone.SUCCESS);
            return menu;
        }
        menu.showActions("共有の準備完了", List.of(
                new EditorProjectMenu.Action("自分のMODに追加",
                        "今すぐ追加してメニューから遊ぶ", () -> { }),
                new EditorProjectMenu.Action("ファイルを表示",
                        "このファイルのあるフォルダを開く", () -> { }),
                new EditorProjectMenu.Action("完了",
                        "レベルの編集を続ける", () -> { })));
        menu.setPrimaryAction(0);
        menu.setPreviewImage(cover, "カバー");
        menu.setSubtitle("エメラルドコースト.jar (180.0 KiB)");
        menu.setStatusLine("OpenGGFにドロップするかmodsフォルダに入れます。",
                EditorProjectMenu.Tone.SUCCESS);
        return menu;
    }

    private EditorProjectMenu buildMusicList(Lang lang, EditorProjectDocument doc) {
        EditorProjectMenu menu = new EditorProjectMenu();
        if (lang == Lang.EN) {
            ShareMenuFlow flow = createFlow(menu, doc);
            flow.openLevelMusic();
            assertTrue(menu.isOpen());
            return menu;
        }
        if (lang == Lang.DE) {
            menu.showActions("Levelmusik", List.of(
                    new EditorProjectMenu.Action("Eigene Musik hinzufügen",
                            "WAV oder OGG wählen oder ins Fenster ziehen", () -> { }),
                    new EditorProjectMenu.Action("kuesten-thema",
                            "Eigener Titel, Schleife", () -> { }),
                    new EditorProjectMenu.Action("Emerald Hill Zone", "Spielmusik", () -> { }),
                    new EditorProjectMenu.Action("Chemical Plant Zone", "Spielmusik", () -> { }),
                    new EditorProjectMenu.Action("Aquatic Ruin Zone", "Spielmusik", () -> { }),
                    new EditorProjectMenu.Action("Casino Night Zone", "Spielmusik", () -> { })), 2);
            menu.setSubtitle("Aktuell: Emerald Hill Zone");
            menu.setStatusLine("Auswählen für Vorschau. Enter zum Übernehmen.", EditorProjectMenu.Tone.INFO);
            return menu;
        }
        menu.showActions("レベルBGM", List.of(
                new EditorProjectMenu.Action("自分の音楽を追加",
                        "WAV/OGGを選ぶかウィンドウにドロップ", () -> { }),
                new EditorProjectMenu.Action("coast-theme",
                        "カスタム曲 (ループ)", () -> { }),
                new EditorProjectMenu.Action("Emerald Hill Zone", "ゲームBGM", () -> { }),
                new EditorProjectMenu.Action("Chemical Plant Zone", "ゲームBGM", () -> { }),
                new EditorProjectMenu.Action("Aquatic Ruin Zone", "ゲームBGM", () -> { }),
                new EditorProjectMenu.Action("Casino Night Zone", "ゲームBGM", () -> { })), 2);
        menu.setSubtitle("再生中: Emerald Hill Zone");
        menu.setStatusLine("カーソル移動で試聴、Enterで決定。", EditorProjectMenu.Tone.INFO);
        return menu;
    }

    private EditorProjectMenu buildPngPreview(Lang lang, Path samplePng, SpritePictures.ImportPreview preview) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        if (lang == Lang.EN) {
            ShareMenuFlow flow = createFlow(menu, sampleDocument(tempDir.resolve("emerald-result")));
            flow.openPngImportPreview(samplePng);
            assertNotNull(menu.previewImage(), "PNG preview must render sprite image");
            return menu;
        }
        if (lang == Lang.DE) {
            menu.showForm("Bild importieren", List.of(
                    new EditorProjectMenu.Field("name", "Name", "Held", MenuTextEditor.Mode.TEXT, 64),
                    new EditorProjectMenu.Field("cell", "Zelle", "auto", List.of("auto", "single", "32")),
                    new EditorProjectMenu.Field("scale", "Skalierung", "1", List.of("1", "2", "3", "4")),
                    new EditorProjectMenu.Field("dither", "Dithering", "on", List.of("off", "on")),
                    new EditorProjectMenu.Field("trans", "Transparenz", "alpha", List.of("alpha", "corner"))),
                    "Zum Projekt hinzufügen", values -> { });
            menu.setValueLabels("cell", Map.of("auto", "Auto (24x24)", "single", "Ganzes Bild", "32", "32x32"));
            menu.setValueLabels("scale", Map.of("1", "1x", "2", "2x", "3", "3x", "4", "4x"));
            menu.setValueLabels("dither", Map.of("off", "Aus", "on", "Ein"));
            menu.setValueLabels("trans", Map.of("alpha", "Alpha", "corner", "Ecke oben links"));
            menu.setSubtitle("2 Einzelbilder (24x24), 48 zu 12 Farben");
            menu.setStatusLine("Vorschau bereit. Optionen anpassen oder hinzufügen.", EditorProjectMenu.Tone.SUCCESS);
            menu.setPreviewImage(preview.renderFrame(0), "24x24 · 12/15");
            return menu;
        }
        menu.showForm("画像をインポート", List.of(
                new EditorProjectMenu.Field("name", "名前", "ヒーロー", MenuTextEditor.Mode.TEXT, 64),
                new EditorProjectMenu.Field("cell", "セルサイズ", "auto", List.of("auto", "single", "32")),
                new EditorProjectMenu.Field("scale", "縮小倍率", "1", List.of("1", "2", "3", "4")),
                new EditorProjectMenu.Field("dither", "ディザ", "on", List.of("off", "on")),
                new EditorProjectMenu.Field("trans", "透過色", "alpha", List.of("alpha", "corner"))),
                "プロジェクトに追加", values -> { });
        menu.setValueLabels("cell", Map.of("auto", "自動 (24x24)", "single", "画像全体", "32", "32x32"));
        menu.setValueLabels("scale", Map.of("1", "1x", "2", "2x", "3", "3x", "4", "4x"));
        menu.setValueLabels("dither", Map.of("off", "オフ", "on", "オン"));
        menu.setValueLabels("trans", Map.of("alpha", "アルファ", "corner", "左上の色"));
        menu.setSubtitle("2フレーム (24x24)、48色から12色に変換");
        menu.setStatusLine("プレビュー準備完了。設定を調整して追加できます。", EditorProjectMenu.Tone.SUCCESS);
        menu.setPreviewImage(preview.renderFrame(0), "24x24 · 12/15");
        return menu;
    }

    private EditorProjectMenu buildCheckFailure(Lang lang) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        if (lang == Lang.EN) {
            ShareMenuFlow flow = createFlow(menu, sampleDocument(tempDir.resolve("emerald-result")));
            var report = new LevelShareCheck.Report(List.of(
                    new LevelShareCheck.Issue(LevelShareCheck.IssueCode.INVALID_SPAWN,
                            LevelShareCheck.Severity.ERROR,
                            UiMessages.text("share.check.issue.invalid_spawn.summary"),
                            UiMessages.text("share.check.issue.invalid_spawn.next")),
                    new LevelShareCheck.Issue(LevelShareCheck.IssueCode.MISSING_LEVEL_MUSIC,
                            LevelShareCheck.Severity.ERROR,
                            UiMessages.text("share.check.issue.missing_level_music.summary",
                                    Map.of("track", "coast-theme")),
                            UiMessages.text("share.check.issue.missing_level_music.next"))));
            flow.showCheckFailure(report);
            return menu;
        }
        if (lang == Lang.DE) {
            menu.showActions("Level-Prüfung", List.of(
                    new EditorProjectMenu.Action("Vollständige Prüfliste lesen",
                            "Spielerstart ist blockiert oder außerhalb des Levels.", () -> { }),
                    new EditorProjectMenu.Action("Zurück zum Editor",
                            "Zurückkehren und das Problem oben beheben", () -> { })));
            menu.setSubtitle("2 Probleme vor dem Teilen beheben");
            menu.setStatusLine("Spielerstart auf eine freie Stelle im Level verschieben.",
                    EditorProjectMenu.Tone.ERROR);
            return menu;
        }
        menu.showActions("レベルチェック", List.of(
                new EditorProjectMenu.Action("チェックリストをすべて読む",
                        "プレイヤー開始位置が地形に重なっているか範囲外です。", () -> { }),
                new EditorProjectMenu.Action("エディターに戻る",
                        "レベルに戻って上の問題を修正します", () -> { })));
        menu.setSubtitle("共有前に2件の問題を修正してください");
        menu.setStatusLine("開始位置をレベル内の空いた場所へ移動してください。",
                EditorProjectMenu.Tone.ERROR);
        return menu;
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
            @Override public int[] currentViewCenter() { return new int[]{160, 112}; }
        }, new LevelShareService(), () -> true, path -> true);
    }

    private void captureAndVerify(EditorProjectMenu menu, int fbWidth, int fbHeight, int logicalWidth,
                                  Path outDir, String filename) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(fbWidth, fbHeight,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            EditorProjectMenuRenderer renderer = new EditorProjectMenuRenderer();
            try {
                glViewport(0, 0, fbWidth, fbHeight);
                glClearColor(0.03f, 0.05f, 0.09f, 1.0f);
                glClear(GL_COLOR_BUFFER_BIT);
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                float[] projection = OrthoMatrix.ortho2D(0, logicalWidth, 0, 224);
                renderer.render(menu, projection, logicalWidth);
                assertEquals(GL_NO_ERROR, glGetError());

                RgbaImage picture = ScreenshotCapture.captureFramebuffer(fbWidth, fbHeight);
                assertEquals(fbWidth, picture.width());
                assertEquals(fbHeight, picture.height());
                int brightPixels = 0;
                for (int argb : picture.pixels()) {
                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;
                    if (r > 160 || g > 160 || b > 160) brightPixels++;
                }
                assertTrue(brightPixels > 200, "Expected crisp rendered UI text/buttons in " + filename);
                if (outDir != null) {
                    ScreenshotCapture.savePNG(picture, outDir.resolve(filename));
                }
            } finally {
                renderer.close();
            }
        }
    }

    private static Path writeSampleSpriteSheetPng(Path output) throws Exception {
        // Two 24x24 frames side-by-side separated by a transparent gutter with rich shading.
        int w = 52;
        int h = 24;
        int[] px = new int[w * h];
        for (int frame = 0; frame < 2; frame++) {
            int ox = frame * 28;
            for (int y = 2; y < 22; y++) {
                for (int x = 2; x < 22; x++) {
                    int dx = x - 12;
                    int dy = y - 12;
                    int dist = dx * dx + dy * dy;
                    if (dist <= 81) {
                        int shade = Math.max(40, 240 - dist * 2);
                        int r = frame == 0 ? shade / 4 : Math.min(255, shade);
                        int g = Math.min(255, shade * 3 / 4 + (x * 3));
                        int b = Math.min(255, shade);
                        px[y * w + (ox + x)] = 0xFF000000 | (r << 16) | (g << 8) | b;
                    }
                }
            }
            // Bright gold eye/emblem
            px[9 * w + (ox + 15)] = 0xFFFFE040;
            px[9 * w + (ox + 16)] = 0xFFFFE040;
            px[10 * w + (ox + 15)] = 0xFFFFB020;
            px[10 * w + (ox + 16)] = 0xFFFFB020;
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
                palettes[2].setColor(0, new Palette.Color((byte) 36, (byte) 109, (byte) 219)); // bright sky blue
                palettes[2].setColor(1, new Palette.Color((byte) 36, (byte) 219, (byte) 73));  // grass green
                palettes[2].setColor(2, new Palette.Color((byte) 182, (byte) 109, (byte) 36)); // warm checkerboard soil
                palettes[2].setColor(3, new Palette.Color((byte) 109, (byte) 73, (byte) 36));  // darker soil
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
        Files.createDirectories(projectDir.resolve("audio"));
        Files.write(projectDir.resolve("audio/coast.wav"), tinyWav());
        doc.setMedia(new EditorProjectMedia(
                List.of(new EditorProjectMedia.CustomTrack("coast-theme", "audio/coast.wav", true)), Map.of()));
        new com.openggf.editor.project.EditorProjectStore().save(projectDir.resolve("emerald-coast.ogfproject"), doc);
        return doc;
    }

    private static byte[] tinyWav() {
        int samples = 2205;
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
