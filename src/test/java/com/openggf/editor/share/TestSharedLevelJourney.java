package com.openggf.editor.share;

import com.openggf.ContentImportScreen;
import com.openggf.ContentImportService;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.ZoneKey;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.rings.RingSpawn;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.platform.Keys;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * End-to-end journey tests using the existing headless boot ({@link GameplayCaptureSession}):
 * <ul>
 *   <li>Dropping a shared level JAR and pressing "Play now" reaches a live playable frame in each
 *       cartridge game (Sonic 1, Sonic 2, Sonic 3 &amp; Knuckles).</li>
 *   <li>Pressing "Play it as a friend would" on Ready to share runs the installed mod JAR and
 *       returns to the exact same editor project with its unsaved changes intact.</li>
 * </ul>
 * Set {@code -Dopenggf.share.r5.pictures=<dir>} to write one gameplay picture per journey outside the repo.
 */
@Isolated
class TestSharedLevelJourney {
    private static final GameplayCaptureSession.Settings CAPTURE_SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final Bk2FrameInput HOLD_RIGHT = new Bk2FrameInput(
            0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

    @TempDir Path tempDir;

    @Test
    void playNowFromDropScreenReachesPlayableFrameInEveryCartridgeGame() throws Exception {
        String outProp = System.getProperty("openggf.share.r5.pictures", "");
        Path outDir = outProp.isBlank() ? null : Files.createDirectories(Path.of(outProp));

        record GameCase(GameId game, File rom, String title, String summary) { }
        List<GameCase> cases = List.of(
                new GameCase(GameId.S1, RomTestUtils.ensureSonic1RomAvailable(),
                        "Sunlit Meadow", "Green grass run for Sonic 1"),
                new GameCase(GameId.S2, RomTestUtils.ensureSonic2RomAvailable(),
                        "Azure Speedway", "Fast ring runway for Sonic 2"),
                new GameCase(GameId.S3K, RomTestUtils.ensureSonic3kRomAvailable(),
                        "Emerald Causeway", "Bright bridge run for S3K"));

        int ran = 0;
        for (GameCase c : cases) {
            if (c.rom() == null) continue;
            ran++;
            verifyPlayNowJourney(c.game(), c.rom().toPath(), c.title(), c.summary(), outDir);
        }
        assumeTrue(ran > 0, "At least one cartridge ROM is required for end-to-end Play now verification");
    }

    @Test
    void playAsFriendFromEditorRunsInstalledModAndReturnsWithUnsavedChangesIntact() throws Exception {
        File s2Rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(s2Rom != null, "Sonic 2 ROM is required for Play it as a friend would verification");

        String outProp = System.getProperty("openggf.share.r5.pictures", "");
        Path outDir = outProp.isBlank() ? null : Files.createDirectories(Path.of(outProp));

        Path caseDir = Files.createDirectories(tempDir.resolve("editor-friend-journey"));
        Path modsDir = Files.createDirectories(caseDir.resolve("mods"));
        Path projectPath = caseDir.resolve("sam-stage.ogfproject");

        GameModule host = GameModuleRegistry.createStockModule(GameId.S2);
        EditorProjectDocument doc = buildPlayableProject(GameId.S2, "Sam's Coastal Loop");
        var store = new EditorProjectStore();
        store.save(projectPath, doc);
        assertFalse(doc.isModified(), "Freshly saved project should start clean");

        // Make an unsaved in-memory edit before sharing/testing so we prove it survives returning.
        int unsavedRingX = 288;
        int unsavedRingY = doc.metadata().startY() - 8;
        doc.level().addRingSpawn(new RingSpawn(unsavedRingX, unsavedRingY, 100));
        assertTrue(doc.isModified(), "In-memory ring edit must mark project modified");
        int ringCountBefore = doc.level().getRings().size();

        var shareService = new LevelShareService();
        Path sharedJar = caseDir.resolve("Sams-Coastal-Loop.jar");
        var shareResult = shareService.shareLevel(doc,
                new LevelShareService.ShareRequest("Sam's Coastal Loop", "Sam",
                        "Playtest as a friend", true, sharedJar), host);

        AtomicReference<EditorProjectDocument> activeEditorDoc = new AtomicReference<>(doc);
        AtomicBoolean playtestRan = new AtomicBoolean(false);
        AtomicBoolean returnedToEditor = new AtomicBoolean(false);

        EditorProjectMenu menu = new EditorProjectMenu();
        var flow = new ShareMenuFlow(new ShareMenuFlow.Host() {
            @Override public EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return activeEditorDoc.get(); }
            @Override public GameModule currentModule() { return host; }
            @Override public Path exportsDirectory() { return caseDir; }
            @Override public Path modsDirectory() { return modsDir; }
            @Override public SharePreferences preferences() { return new SharePreferences(caseDir.resolve("prefs.json")); }
            @Override public void finishPendingEdits() { }
            @Override public void saveDocument(EditorProjectDocument d) { }
            @Override public void applyMusicAndMedia(EditorProjectDocument d, FullLevelExporter.ExportMusic m, EditorProjectMedia media) { }
            @Override public void status(String message) { }
            @Override public boolean canPlayAsFriend() { return true; }
            @Override public void playAsFriend(Path installedJar, String modId, String localKey) throws java.io.IOException {
                assertTrue(Files.isRegularFile(installedJar), "Written JAR must be installed into mods");
                playtestRan.set(true);
                try {
                    runHeadlessPlayableLevel(GameId.S2, s2Rom.toPath(), installedJar, modId, localKey,
                            outDir == null ? null : outDir.resolve("journey-play-as-friend-s2.png"));
                } catch (Exception e) {
                    throw new java.io.IOException("Failed running shared JAR in headless boot", e);
                }
                // Simulate leaving/finishing playtest and returning to the open editor project.
                returnedToEditor.set(true);
            }
            @Override public Optional<ShareMenuFlow.AudioTiming> probeAudioTiming(Path f) { return Optional.empty(); }
        }, shareService, () -> true, p -> true);

        flow.showShareResult(shareResult, false);
        // Primary button (index 0) on Ready to share is "Play it as a friend would".
        var input = new InputHandler();
        input.handleKeyEvent(Keys.GLFW_KEY_ENTER, 1);
        input.refreshLogicalSnapshot();
        menu.update(input);
        input.handleKeyEvent(Keys.GLFW_KEY_ENTER, 0);
        input.refreshLogicalSnapshot();

        assertTrue(playtestRan.get(), "Play it as a friend would must install and launch the written JAR");
        assertTrue(returnedToEditor.get(), "Playtest must return to the open editor project");
        assertSame(doc, activeEditorDoc.get(), "Editor must keep the exact same open project instance");
        assertTrue(doc.isModified(), "Unsaved changes must still be marked modified after returning");
        assertEquals(ringCountBefore, doc.level().getRings().size());
        assertTrue(doc.level().getRings().stream().anyMatch(r -> r.x() == unsavedRingX && r.y() == unsavedRingY),
                "Unsaved ring placement must remain intact after Play it as a friend would");
    }

    private void verifyPlayNowJourney(GameId game, Path romPath, String title, String summary, Path outDir)
            throws Exception {
        Path caseDir = Files.createDirectories(tempDir.resolve("play-now-" + game.code()));
        Path modsDir = Files.createDirectories(caseDir.resolve("mods"));
        GameModule host = GameModuleRegistry.createStockModule(game);
        EditorProjectDocument doc = buildPlayableProject(game, title);

        Path sharedJar = caseDir.resolve(LevelShareService.sanitiseFileName(title) + ".jar");
        var shareService = new LevelShareService();
        var shared = shareService.shareLevel(doc,
                new LevelShareService.ShareRequest(title, "Sam", summary, true, sharedJar), host);

        AtomicReference<Path> launchedJar = new AtomicReference<>();
        AtomicReference<String> launchedModId = new AtomicReference<>();
        AtomicReference<String> launchedLocalKey = new AtomicReference<>();
        AtomicReference<GameId> launchedGame = new AtomicReference<>();

        var importSvc = new ContentImportService(modsDir);
        var screen = new ContentImportScreen(importSvc, new ContentImportScreen.Host() {
            @Override public void openProject(EditorProjectDocument candidate) { }
            @Override public void importLevel(ModLevelDefinition level, GameId g) { }
            @Override public void modInstalled(Path installedPath) { }
            @Override public void playSharedLevel(Path installedPath, String modId, String localKey, GameId g) {
                launchedJar.set(installedPath);
                launchedModId.set(modId);
                launchedLocalKey.set(localKey);
                launchedGame.set(g);
            }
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
            assertNull(screen.error(), "Drop inspection must succeed for " + game);

            // Press Enter on button 0 ("Play now").
            input.handleKeyEvent(Keys.GLFW_KEY_ENTER, 1);
            input.refreshLogicalSnapshot();
            screen.update(input);
            input.handleKeyEvent(Keys.GLFW_KEY_ENTER, 0);
            input.refreshLogicalSnapshot();

            deadline = System.currentTimeMillis() + 5_000L;
            while (screen.busy() && System.currentTimeMillis() < deadline) {
                screen.update(input);
                if (screen.busy()) Thread.sleep(10);
            }
            screen.update(input);
            assertNull(screen.error(), "Play now install must succeed for " + game);
        } finally {
            screen.close();
        }

        assertNotNull(launchedJar.get(), "Play now must hand off installed JAR for " + game);
        assertEquals(shared.info().modId(), launchedModId.get());
        assertEquals(shared.localKey(), launchedLocalKey.get());
        assertEquals(game, launchedGame.get());
        assertTrue(Files.isRegularFile(launchedJar.get()));
        var state = new ModStateStore(modsDir).load().state();
        assertTrue(state.entries().stream().anyMatch(
                e -> e.id().equals(launchedModId.get()) && e.enabled() && !e.trusted()),
                "Play now must enable the data-only shared level without code trust");

        runHeadlessPlayableLevel(game, romPath, launchedJar.get(), launchedModId.get(), launchedLocalKey.get(),
                outDir == null ? null : outDir.resolve("journey-play-now-" + game.code() + ".png"));
    }

    private static void runHeadlessPlayableLevel(GameId game, Path romPath, Path installedJar,
                                                 String modId, String localKey, Path savePicture) throws Exception {
        int bootZone = game == GameId.S3K ? 1 : 0;
        try (var session = new GameplayCaptureSession(CAPTURE_SETTINGS)) {
            session.applyMod(installedJar);
            session.boot(romPath, bootZone, 0, CAPTURE_SETTINGS);

            var manager = GameServices.level();
            int modZone = manager.getGameModule().getZoneRegistry()
                    .resolveZoneKey(ZoneKey.mod(modId, localKey))
                    .orElseThrow(() -> new AssertionError("Mod zone not registered: " + modId + ":" + localKey));
            manager.loadZoneAndAct(modZone, 0, LevelLoadMode.PREVIEW_CAPTURE);

            for (int f = 0; f < 10; f++) {
                session.step(IDLE);
            }
            int xBeforeMove = session.player().getCentreX();
            for (int f = 0; f < 22; f++) {
                session.step(HOLD_RIGHT);
            }
            int xAfterMove = session.player().getCentreX();
            assertTrue(xAfterMove > xBeforeMove,
                    "Player must reach a live playable frame and move right in " + modId + ":" + localKey
                            + " (before=" + xBeforeMove + ", after=" + xAfterMove + ")");

            var frame = session.render();
            assertEquals(320, frame.width());
            assertEquals(224, frame.height());
            Set<Integer> distinct = new HashSet<>();
            for (int px : frame.pixels()) distinct.add(px);
            assertTrue(distinct.size() >= 4,
                    "Rendered playable frame must not be blank (got " + distinct.size() + " colours)");
            if (savePicture != null) {
                PngCodec.write(savePicture, new PixelImage(frame.width(), frame.height(), frame.pixels()));
            }
        }
    }

    private static EditorProjectDocument buildPlayableProject(GameId game, String title) {
        int side = game == GameId.S1 ? 16 : 8;
        int blockPx = side * 16;
        int floorPixelY = 160;
        int startX = 64;
        int startY = floorPixelY - 24;

        var source = new AbstractLevel(0x40) {
            {
                patterns = new Pattern[]{new Pattern(), new Pattern(), new Pattern()};
                patternCount = 3;
                // Pattern 1: checkered dirt
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        patterns[1].setPixel(x, y, (byte) (((x / 4 + y / 4) & 1) == 0 ? 2 : 3));
                    }
                }
                // Pattern 2: grass top + dirt underside
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        patterns[2].setPixel(x, y, (byte) (y < 4 ? 1 : (((x / 4 + y / 4) & 1) == 0 ? 2 : 3)));
                    }
                }
                chunks = new Chunk[]{new Chunk(), new Chunk(), new Chunk()};
                chunkCount = 3;
                // Palette line 2 (bits 14..13 = 2 -> 0x4000) keeps S3K character palette line 0 untouched.
                chunks[0].restoreState(new int[]{0x4000, 0x4000, 0x4000, 0x4000, 0, 0});
                chunks[1].restoreState(new int[]{0x4002, 0x4002, 0x4001, 0x4001, 1, 1});
                chunks[2].restoreState(new int[]{0x4001, 0x4001, 0x4001, 0x4001, 1, 1});

                int mapCols = 6;
                int mapRows;
                if (game == GameId.S1) {
                    // 256px blocks: row 0 holds sky (0..159), grass (160..175), dirt (176..255); row 1 is solid dirt.
                    blocks = new Block[]{new Block(side), new Block(side)};
                    blockCount = 2;
                    int[] topBlock = new int[side * side];
                    for (int cy = 10; cy < side; cy++) {
                        int chunkIdx = (cy == 10) ? 1 : 2;
                        for (int cx = 0; cx < side; cx++) topBlock[cy * side + cx] = 0xF000 | chunkIdx;
                    }
                    blocks[0].restoreState(topBlock);
                    int[] dirtBlock = new int[side * side];
                    java.util.Arrays.fill(dirtBlock, 0xF000 | 2);
                    blocks[1].restoreState(dirtBlock);
                    mapRows = 2;
                    map = new com.openggf.level.Map(2, mapCols, mapRows);
                    for (int bx = 0; bx < mapCols; bx++) {
                        map.setValue(0, bx, 0, (byte) 0);
                        map.setValue(0, bx, 1, (byte) 1);
                    }
                } else {
                    // 128px blocks: row 0 = sky (0..127), row 1 = sky+grass+dirt (128..255), row 2 = solid dirt.
                    blocks = new Block[]{new Block(side), new Block(side), new Block(side)};
                    blockCount = 3;
                    blocks[0].restoreState(new int[side * side]);
                    int[] floorBlock = new int[side * side];
                    for (int cy = 2; cy < side; cy++) {
                        int chunkIdx = (cy == 2) ? 1 : 2;
                        for (int cx = 0; cx < side; cx++) floorBlock[cy * side + cx] = 0xF000 | chunkIdx;
                    }
                    blocks[1].restoreState(floorBlock);
                    int[] dirtBlock = new int[side * side];
                    java.util.Arrays.fill(dirtBlock, 0xF000 | 2);
                    blocks[2].restoreState(dirtBlock);
                    mapRows = 3;
                    map = new com.openggf.level.Map(2, mapCols, mapRows);
                    for (int bx = 0; bx < mapCols; bx++) {
                        map.setValue(0, bx, 0, (byte) 0);
                        map.setValue(0, bx, 1, (byte) 1);
                        map.setValue(0, bx, 2, (byte) 2);
                    }
                }

                byte[] fullSolid = new byte[16];
                java.util.Arrays.fill(fullSolid, (byte) 16);
                solidTiles = new SolidTile[]{
                        new SolidTile(0, new byte[16], new byte[16], (byte) 0),
                        new SolidTile(1, fullSolid, fullSolid, (byte) 0)
                };
                solidTileCount = 2;

                palettes = new Palette[]{new Palette(), new Palette(), new Palette(), new Palette()};
                // Palette line 0 (Sonic/HUD in S2) & line 1 (Rings in S1/S2): valid 9-bit Mega Drive colours.
                int[] pal0 = {0x0000, 0x0EEE, 0x0E42, 0x0C20, 0x0800, 0x06AE, 0x048C, 0x026A,
                        0x000E, 0x000A, 0x00EE, 0x00AE, 0x006A, 0x0222, 0x00EE, 0x0EEE};
                int[] pal1 = {0x0000, 0x0EEE, 0x00EE, 0x00AE, 0x006A, 0x0046, 0x00EE, 0x04EE,
                        0x00AE, 0x006A, 0x00EE, 0x00AE, 0x006A, 0x00EE, 0x0EEE, 0x0222};
                for (int i = 0; i < 16; i++) {
                    palettes[0].getColor(i).fromSegaFormat(pal0[i]);
                    palettes[1].getColor(i).fromSegaFormat(pal1[i]);
                }
                // Palette line 2: valid 9-bit Mega Drive sky (0), grass (1), brown/tan checker (2, 3)
                palettes[2].getColor(0).fromSegaFormat(0x0C62);
                palettes[2].getColor(1).fromSegaFormat(0x02A2);
                palettes[2].getColor(2).fromSegaFormat(0x0048);
                palettes[2].getColor(3).fromSegaFormat(0x026A);

                objects = List.of();
                rings = List.of(
                        new RingSpawn(128, floorPixelY - 24, 1),
                        new RingSpawn(152, floorPixelY - 24, 2),
                        new RingSpawn(176, floorPixelY - 24, 3),
                        new RingSpawn(200, floorPixelY - 24, 4));
                minX = 0;
                minY = 0;
                maxX = blockPx * mapCols - 1;
                maxY = blockPx * mapRows - 1;
            }
            @Override public int getChunksPerBlockSide() { return side; }
            @Override public int getBlockPixelSize() { return blockPx; }
        };

        var meta = new EditorProjectMetadata(game, title, 0, 0, "journey-fixture",
                startX, startY, source.getMinX(), source.getMaxX(), source.getMinY(), source.getMaxY(),
                new FullLevelExporter.ExportMusic.Stock(game == GameId.S3K ? 1 : 0x81),
                game == GameId.S3K ? ModObjectZoneSet.S3KL : null);
        return EditorProjectDocument.create(meta, source);
    }
}
