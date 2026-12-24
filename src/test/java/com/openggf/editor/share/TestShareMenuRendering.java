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
 * Offscreen visual verification of the Share Level form and Share Result screens at 320x224
 * and 1280x720 in English and German (including ~40% longer German copy).
 * Set {@code OPENGGF_SHARE_PICTURES} to save the rendered PNGs for human/agent inspection.
 */
@Isolated
class TestShareMenuRendering {
    @TempDir Path tempDir;

    @Test
    void rendersShareFormAndResultAt320x224And1280x720InEnglishAndGerman() throws Exception {
        String previousLang = UiMessages.locale().toLanguageTag();
        String outProp = System.getenv("OPENGGF_SHARE_PICTURES");
        if (outProp == null || outProp.isBlank()) {
            outProp = System.getProperty("openggf.share.pictures", "");
        }
        Path outDir = outProp.isBlank() ? null : Files.createDirectories(Path.of(outProp));

        try {
            // Render English (320x224 native and 1280x720 widescreen).
            UiMessages.selectLanguage("en");
            EditorProjectMenu enForm = buildShareFormMenu(false);
            EditorProjectMenu enResult = buildShareResultMenu(false);
            captureAndVerify(enForm, 320, 224, 320, outDir, "share-form-320x224-en.png");
            captureAndVerify(enForm, 1280, 720, 398, outDir, "share-form-1280x720-en.png");
            captureAndVerify(enResult, 320, 224, 320, outDir, "share-result-320x224-en.png");
            captureAndVerify(enResult, 1280, 720, 398, outDir, "share-result-1280x720-en.png");

            // Render German (with authentic ~40% longer German translations for the new share.* keys
            // alongside real German catalog footers/controls).
            UiMessages.selectLanguage("de");
            EditorProjectMenu deForm = buildShareFormMenu(true);
            EditorProjectMenu deResult = buildShareResultMenu(true);
            captureAndVerify(deForm, 320, 224, 320, outDir, "share-form-320x224-de.png");
            captureAndVerify(deForm, 1280, 720, 398, outDir, "share-form-1280x720-de.png");
            captureAndVerify(deResult, 320, 224, 320, outDir, "share-result-320x224-de.png");
            captureAndVerify(deResult, 1280, 720, 398, outDir, "share-result-1280x720-de.png");
        } finally {
            UiMessages.selectLanguage(previousLang);
        }
    }

    private EditorProjectMenu buildShareFormMenu(boolean german) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        if (!german) {
            ShareMenuFlow flow = createFlow(menu);
            flow.openShareLevel();
            assertTrue(menu.isOpen());
            assertNull(menu.error());
            return menu;
        }
        // German copy (~40% longer than English) testing the exact same Share form structure.
        menu.showForm("Level teilen", List.of(
                new EditorProjectMenu.Field("title", "Titel", "Smaragdküste Akt 1", MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("author", "Ersteller", "Farrell", MenuTextEditor.Mode.TEXT, 128),
                new EditorProjectMenu.Field("description", "Kurzbeschreibung", "Schneller Küstenlauf mit Ringen", MenuTextEditor.Mode.TEXT, 240),
                new EditorProjectMenu.Field("remix", "Remix erlauben", "yes", List.of("yes", "no"))),
                "Geteilte Datei erstellen", values -> { });
        menu.setValueLabels("remix", Map.of("yes", "Ja", "no", "Nein"));
        menu.setHelp("Erstellt eine spielbare Datei für Sonic 2",
                "Schreibt eine Mod-Datei ohne Code. Freunde ziehen sie einfach in OpenGGF.");
        menu.setStatusLine("Level-Prüfung bestanden", EditorProjectMenu.Tone.SUCCESS);
        return menu;
    }

    private EditorProjectMenu buildShareResultMenu(boolean german) throws Exception {
        EditorProjectMenu menu = new EditorProjectMenu();
        if (!german) {
            ShareMenuFlow flow = createFlow(menu);
            var info = new LevelShareService.ShareInfo(1, "level-emerald-coast", "Emerald Coast", "Farrell",
                    "Fast seaside sprint", GameId.S2, "0.9-dev", "0.9.0", "cover.png", true,
                    "remix/project.ogfproject", List.of("Emerald Coast"));
            var result = new LevelShareService.ShareResult(tempDir.resolve("emerald-coast.jar"),
                    info, 1, 1, 0, 184_320L, new LevelShareCheck.Report(List.of()));
            flow.showShareResult(result, false);
            return menu;
        }
        menu.showActions("Bereit zum Teilen", List.of(
                new EditorProjectMenu.Action("Zu meinen Mods hinzufügen",
                        "Jetzt installieren und direkt im Menü spielen", () -> { }),
                new EditorProjectMenu.Action("Datei anzeigen",
                        "Ordner mit dieser geteilten Datei öffnen", () -> { }),
                new EditorProjectMenu.Action("Fertig",
                        "Dieses Level weiter bearbeiten", () -> { })));
        menu.setPrimaryAction(0);
        menu.setSubtitle("smaragdkueste.jar (180.0 KiB)");
        menu.setStatusLine("Gespeichert für Sonic 2. Gib diese Datei weiter.", EditorProjectMenu.Tone.SUCCESS);
        return menu;
    }

    private ShareMenuFlow createFlow(EditorProjectMenu menu) {
        var doc = sampleDocument();
        var prefs = new SharePreferences(tempDir.resolve("prefs.json"));
        try {
            prefs.save(SharePreferences.Snapshot.EMPTY.remember("level:emerald-coast",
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

    private static EditorProjectDocument sampleDocument() {
        var source = new AbstractLevel(0x40) {
            {
                patterns = new Pattern[]{new Pattern()};
                patternCount = 1;
                chunks = new Chunk[]{new Chunk()};
                chunkCount = 1;
                chunks[0].restoreState(new int[]{0x4000, 0x4000, 0x4000, 0x4000, 0, 0});
                blocks = new Block[]{new Block(8)};
                blockCount = 1;
                solidTiles = new SolidTile[]{new SolidTile(0, new byte[16], new byte[16], (byte) 0)};
                solidTileCount = 1;
                palettes = new Palette[]{new Palette(), new Palette(), new Palette(), new Palette()};
                map = new com.openggf.level.Map(2, 4, 2);
                objects = List.of();
                rings = List.of(new com.openggf.level.rings.RingSpawn(64, 48, 0));
                minX = 0; minY = 0; maxX = 511; maxY = 255;
            }
            @Override public int getChunksPerBlockSide() { return 8; }
            @Override public int getBlockPixelSize() { return 128; }
        };
        var metadata = new EditorProjectMetadata(GameId.S2, "Emerald Coast", 0, 0, "fixture",
                48, 48, 0, 511, 0, 255, new FullLevelExporter.ExportMusic.Stock(0x81), null);
        return EditorProjectDocument.create(metadata, source);
    }
}
