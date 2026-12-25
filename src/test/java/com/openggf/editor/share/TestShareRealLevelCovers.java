package com.openggf.editor.share;

import com.openggf.ContentImportScreen;
import com.openggf.ContentImportScreenRenderer;
import com.openggf.ContentImportService;
import com.openggf.ModManagerScreenHost;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMenuRenderer;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.MenuChrome;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.preview.TitlePreviewProvider;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.level.AbstractLevel;
import com.openggf.level.LevelObjectArt;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.platform.Keys;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.platform.memory.MemoryUtil;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Renders real-ROM level covers and full 1280x720 friend/creator surfaces (raw cover, drop screen,
 * Mod Manager details, and Ready to share) for projects built from real Sonic 1, Sonic 2, and
 * Sonic 3 &amp; Knuckles levels.
 *
 * <p>Set {@code -Dopenggf.share.real.pictures=<scratch-dir>} to save PNGs outside the repo.
 * Never commit ROM-derived pictures.
 */
@Isolated
class TestShareRealLevelCovers {
    private static final GameplayCaptureSession.Settings CAPTURE_SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");

    @TempDir Path tempDir;

    @Test
    void rendersRealLevelCoversDropModDetailsAndShareResultForAllThreeCartridgeGames() throws Exception {
        String outProp = System.getProperty("openggf.share.real.pictures", "");
        Path outDir = outProp.isBlank() ? null : Files.createDirectories(Path.of(outProp));

        record Case(GameId game, File rom, int zone, int act, String title, String summary) { }
        List<Case> cases = List.of(
                new Case(GameId.S1, RomTestUtils.ensureSonic1RomAvailable(), 0, 0,
                        "Green Hill Remix", "Classic palm hills and loops"),
                new Case(GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), 0, 0,
                        "Emerald Hill Sprint", "Fast loops and corkscrews"),
                new Case(GameId.S3K, RomTestUtils.ensureSonic3kRomAvailable(), 7, 0,
                        "Mushroom Hill Dash", "Bouncy caps and autumn woods"));

        int ran = 0;
        for (Case c : cases) {
            if (c.rom() == null) continue;
            ran++;
            renderCase(c.game(), c.rom().toPath(), c.zone(), c.act(), c.title(), c.summary(), outDir);
        }
        assumeTrue(ran > 0, "At least one cartridge ROM is required for real-level cover verification");
    }

    private void renderCase(GameId game, Path romPath, int zone, int act,
                            String title, String summary, Path outDir) throws Exception {
        EditorProjectDocument doc;
        GameModule module;
        PixelImage cover;

        try (var session = new GameplayCaptureSession(CAPTURE_SETTINGS)) {
            session.boot(romPath, zone, act, CAPTURE_SETTINGS);
            for (int f = 0; f < 12; f++) session.step(IDLE);
            session.renderFrame();

            var manager = GameServices.level();
            module = manager.getGameModule();
            var level = (AbstractLevel) manager.getCurrentLevel();
            int startX = session.player().getCentreX();
            int startY = session.player().getCentreY();

            // Render real cover directly from the live ROM level (with LevelObjectArt + rings + terrain).
            cover = LevelCoverGenerator.render(level, startX, startY, module);
            assertCoverIsInviting(cover, game.code());
            if (outDir != null) {
                PngCodec.write(outDir.resolve("real-cover-" + game.code() + ".png"), cover);
            }

            // Verify cloning preserves the same inviting cover framing when the live ROM level fits flat bounds.
            int mapW = level.getMap().getWidth() * level.getBlockPixelSize();
            int mapH = level.getMap().getHeight() * level.getBlockPixelSize();
            if (game != GameId.S1 && level.getMaxX() < mapW && level.getMaxY() < mapH) {
                int minX = Math.clamp(level.getMinX(), 0, Math.max(0, mapW - 1));
                int maxX = Math.clamp(level.getMaxX(), minX, Math.max(minX, mapW - 1));
                int minY = Math.clamp(level.getMinY(), 0, Math.max(0, mapH - 1));
                int maxY = Math.clamp(level.getMaxY(), minY, Math.max(minY, mapH - 1));
                int clampedStartX = Math.clamp(startX, minX, maxX);
                int clampedStartY = Math.clamp(startY, minY, maxY);
                var flatMeta = new EditorProjectMetadata(game, title, zone, act, "rom-real",
                        clampedStartX, clampedStartY, minX, maxX, minY, maxY,
                        new FullLevelExporter.ExportMusic.Stock(game == GameId.S3K ? 1 : 0x81),
                        game == GameId.S3K ? ModObjectZoneSet.S3KL : null);
                var clonedDoc = EditorProjectDocument.cloneLevel(flatMeta, level);
                LevelObjectArt.inherit(clonedDoc.level(), level);
                PixelImage clonedCover = LevelCoverGenerator.render(clonedDoc.level(), clampedStartX, clampedStartY, module);
                assertCoverIsInviting(clonedCover, game.code() + "-cloned");
            }
        }

        // Package a real shareable mod JAR with this real cover for Drop Screen, Mod Details, and Share Result.
        Path caseDir = Files.createDirectories(tempDir.resolve("case-" + game.code()));
        EditorProjectDocument shareableDoc = makeShareableWrapper(game, title);
        var host = com.openggf.game.GameModuleRegistry.createStockModule(game);
        Path sharedJar = caseDir.resolve(LevelShareService.sanitiseFileName(title) + ".jar");
        var shareService = new LevelShareService();
        var shareResult = shareService.shareLevel(shareableDoc,
                new LevelShareService.ShareRequest(title, "Sam", summary, true, sharedJar, cover), host);
        Path modsDir = Files.createDirectories(caseDir.resolve("mods"));
        shareService.installToMods(sharedJar, modsDir);

        int fbW = 1280, fbH = 720, logicalW = 398;
        try (var context = PresentationOffscreenTestContext.openConfigured(fbW, fbH,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
             var menuRenderer = new EditorProjectMenuRenderer();
             var importRenderer = new ContentImportScreenRenderer()) {

            var quadRenderer = new TexturedQuadRenderer();
            var font = new MenuPixelFont();
            quadRenderer.init();
            font.init("pixel-font.png", quadRenderer);
            try {
                // 1. Share Result page at 1280x720 (with "Play it as a friend would" + real cover)
                EditorProjectMenu resultMenu = new EditorProjectMenu();
                var flow = new ShareMenuFlow(new ShareMenuFlow.Host() {
                    @Override public EditorProjectMenu menu() { return resultMenu; }
                    @Override public EditorProjectDocument requireDocument() { return shareableDoc; }
                    @Override public GameModule currentModule() { return host; }
                    @Override public Path exportsDirectory() { return caseDir; }
                    @Override public Path modsDirectory() { return modsDir; }
                    @Override public SharePreferences preferences() { return new SharePreferences(caseDir.resolve("p.json")); }
                    @Override public void finishPendingEdits() { }
                    @Override public void saveDocument(EditorProjectDocument d) { }
                    @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic m, EditorProjectMedia media) { }
                    @Override public void status(String message) { }
                    @Override public boolean canPlayAsFriend() { return true; }
                    @Override public Optional<ShareMenuFlow.AudioTiming> probeAudioTiming(Path f) { return Optional.empty(); }
                }, shareService, () -> true, p -> true);
                flow.showShareResult(shareResult, false);
                glViewport(0, 0, fbW, fbH);
                glClearColor(0.03f, 0.05f, 0.09f, 1.0f);
                glClear(GL_COLOR_BUFFER_BIT);
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                menuRenderer.render(resultMenu, OrthoMatrix.ortho2D(0, logicalW, 0, 224), logicalW);
                saveFrame(fbW, fbH, outDir, "real-share-result-" + game.code() + "-1280x720.png");

                // 2. Friend drop screen at 1280x720 (showing LEVEL badge + Play now + real cover)
                var importSvc = new ContentImportService(caseDir.resolve("drop-mods"));
                var importScreen = new ContentImportScreen(importSvc, new ContentImportScreen.Host() {
                    @Override public void openProject(EditorProjectDocument d) { }
                    @Override public void importLevel(ModLevelDefinition l, GameId g) { }
                    @Override public void modInstalled(Path p) { }
                    @Override public void closed() { }
                });
                try {
                    importScreen.drop(List.of(sharedJar));
                    var input = new InputHandler();
                    long deadline = System.currentTimeMillis() + 5_000L;
                    while (importScreen.busy() && System.currentTimeMillis() < deadline) {
                        importScreen.update(input);
                        if (importScreen.busy()) Thread.sleep(10);
                    }
                    importScreen.update(input);
                    assertNull(importScreen.error());

                    glViewport(0, 0, fbW, fbH);
                    glClearColor(0.03f, 0.05f, 0.09f, 1.0f);
                    glClear(GL_COLOR_BUFFER_BIT);
                    glEnable(GL_BLEND);
                    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                    importRenderer.render(importScreen, OrthoMatrix.ortho2D(0, logicalW, 0, 224), logicalW);
                    saveFrame(fbW, fbH, outDir, "real-friend-drop-" + game.code() + "-1280x720.png");
                } finally {
                    importScreen.close();
                }

                // 3. Mod Manager Details page at 1280x720 (real local cover.png)
                var scanned = new DefaultModRepositoryScanner().scan(modsDir);
                var stateStore = new ModStateStore(modsDir);
                ModState state = stateStore.load().state();
                ModCatalog catalog = new EffectiveCatalogBuilder().build(scanned, state);
                var editor = new PendingModStateEditor(state, catalog.scanned(), stateStore);
                var modScreen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(),
                        ModManagerScreenHost.textSink(font));
                var modHost = new ModManagerScreenHost(modScreen);
                try {
                    var input = new InputHandler();
                    for (int press = 0; press < 2; press++) { // Past Play, to Details.
                        input.handleKeyEvent(Keys.GLFW_KEY_RIGHT, 1);
                        modHost.update(input);
                        input.handleKeyEvent(Keys.GLFW_KEY_RIGHT, 0);
                        input.update();
                        modHost.update(input);
                    }
                    input.handleKeyEvent(Keys.GLFW_KEY_ENTER, 1);
                    modHost.update(input);
                    input.handleKeyEvent(Keys.GLFW_KEY_ENTER, 0);
                    input.update();

                    long deadline = System.currentTimeMillis() + 5_000L;
                    while (modHost.detailCover() == null && System.currentTimeMillis() < deadline) {
                        Thread.sleep(10);
                    }
                    TitlePreviewProvider.Image loadedCover = modHost.detailCover();
                    assertNotNull(loadedCover, "Mod Manager details must load real cover for " + game);

                    glViewport(0, 0, fbW, fbH);
                    glClearColor(0.03f, 0.05f, 0.09f, 1.0f);
                    glClear(GL_COLOR_BUFFER_BIT);
                    glEnable(GL_BLEND);
                    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

                    int margin = Math.max(0, (logicalW - 320) / 2);
                    quadRenderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, logicalW, 0, 224));
                    font.beginMegaBatch();
                    MenuChrome.widePageFrame(font, logicalW, margin);
                    font.endMegaBatch();

                    quadRenderer.setProjectionMatrix(OrthoMatrix.ortho2D(-margin, logicalW - margin, 0, 224));
                    modHost.render();

                    int texId = uploadCover(loadedCover);
                    try {
                        float scale = Math.min(96f / loadedCover.width(), 66f / loadedCover.height());
                        int dw = Math.max(1, Math.round(loadedCover.width() * scale));
                        int dh = Math.max(1, Math.round(loadedCover.height() * scale));
                        int dx = 206 + (96 - dw) / 2;
                        int dy = 54 + (66 - dh) / 2;
                        quadRenderer.drawTexture(texId, dx, 224 - dy - dh, dw, dh);
                    } finally {
                        PngTextureLoader.deleteTexture(texId);
                    }
                    saveFrame(fbW, fbH, outDir, "real-mod-details-" + game.code() + "-1280x720.png");
                } finally {
                    modHost.close();
                }
            } finally {
                font.cleanup();
                quadRenderer.cleanup();
            }
        }
    }

    private static void assertCoverIsInviting(PixelImage cover, String label) {
        assertEquals(LevelCoverGenerator.COVER_WIDTH, cover.getWidth());
        assertEquals(LevelCoverGenerator.COVER_HEIGHT, cover.getHeight());
        int[] px = cover.pixels();
        Set<Integer> distinctColors = new HashSet<>();
        int dominantCount = 0;
        var counts = new java.util.HashMap<Integer, Integer>();
        for (int argb : px) {
            distinctColors.add(argb);
            int c = counts.merge(argb, 1, Integer::sum);
            if (c > dominantCount) dominantCount = c;
        }
        double dominantRatio = (double) dominantCount / px.length;
        assertTrue(distinctColors.size() >= 8,
                label + ": cover should show rich ROM terrain/rings/objects, got " + distinctColors.size() + " colours");
        assertTrue(dominantRatio < 0.78,
                label + ": cover looks like plain sky or solid ground (dominant color " + Math.round(dominantRatio * 100) + "%)");
    }

    private static void saveFrame(int fbW, int fbH, Path outDir, String filename) throws Exception {
        assertEquals(GL_NO_ERROR, glGetError());
        RgbaImage picture = ScreenshotCapture.captureFramebuffer(fbW, fbH);
        assertEquals(fbW, picture.width());
        assertEquals(fbH, picture.height());
        if (outDir != null) {
            ScreenshotCapture.savePNG(picture, outDir.resolve(filename));
        }
    }

    private static int uploadCover(TitlePreviewProvider.Image image) {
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

    private static EditorProjectDocument makeShareableWrapper(GameId game, String title) {
        int side = game == GameId.S1 ? 16 : 8;
        var source = new AbstractLevel(0x40) {
            {
                patterns = new com.openggf.level.Pattern[]{new com.openggf.level.Pattern(), new com.openggf.level.Pattern()};
                patternCount = 2;
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) patterns[1].setPixel(x, y, (byte) 1);
                chunks = new com.openggf.level.Chunk[]{new com.openggf.level.Chunk(), new com.openggf.level.Chunk()};
                chunkCount = 2;
                int palBits = game == GameId.S3K ? (1 << 13) : 0;
                chunks[0].restoreState(new int[]{0x4000 | palBits, 0x4000 | palBits, 0x4000 | palBits, 0x4000 | palBits, 0, 0});
                chunks[1].restoreState(new int[]{0x4001 | palBits, 0x4001 | palBits, 0x4001 | palBits, 0x4001 | palBits, 0, 0});
                blocks = new com.openggf.level.Block[]{new com.openggf.level.Block(side)};
                blockCount = 1;
                int[] st = new int[side * side];
                for (int y = side / 2; y < side; y++) for (int x = 0; x < side; x++) st[y * side + x] = 1;
                blocks[0].restoreState(st);
                solidTiles = new com.openggf.level.SolidTile[]{new com.openggf.level.SolidTile(0, new byte[16], new byte[16], (byte) 0)};
                solidTileCount = 1;
                palettes = new com.openggf.level.Palette[]{new com.openggf.level.Palette(), new com.openggf.level.Palette(),
                        new com.openggf.level.Palette(), new com.openggf.level.Palette()};
                map = new com.openggf.level.Map(2, 4, 2);
                objects = List.of();
                rings = List.of(new com.openggf.level.rings.RingSpawn(96, 48, 0));
                minX = 0; minY = 0; maxX = side * 16 * 4 - 1; maxY = side * 16 * 2 - 1;
            }
            @Override public int getChunksPerBlockSide() { return side; }
            @Override public int getBlockPixelSize() { return side * 16; }
        };
        var meta = new EditorProjectMetadata(game, title, 0, 0, "fixture", 48, 48,
                source.getMinX(), source.getMaxX(), source.getMinY(), source.getMaxY(),
                new FullLevelExporter.ExportMusic.Stock(game == GameId.S3K ? 1 : 0x81),
                game == GameId.S3K ? ModObjectZoneSet.S3KL : null);
        return EditorProjectDocument.create(meta, source);
    }
}
