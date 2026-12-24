package com.openggf.editor.welcome;

import com.openggf.control.InputHandler;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectLevel;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.game.GameId;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Map;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Behavioral tests for crash recovery, saved versions, 0-and-200-project hub, trash and Level Check. */
class TestProjectSafetyAndHub {
    @TempDir Path temp;

    @Test
    void crashBetweenAutosaveAndSavePreservesOriginalFileAndRestoresUnsavedWork() throws Exception {
        Path projectsDir = temp.resolve("projects");
        Path hubRoot = projectsDir.resolve(".openggf-hub");
        Path userFile = projectsDir.resolve("emerald-run.ogfproject");
        EditorProjectStore store = new EditorProjectStore();

        EditorProjectDocument doc = samplePlayableDocument("Emerald Run", GameId.S2);
        store.save(userFile, doc);
        byte[] originalSavedBytes = Files.readAllBytes(userFile);
        assertFalse(doc.isModified());

        // Author unsaved edits (terrain + metadata rename) and trigger off-thread pre-playtest autosave.
        doc.setMetadata(doc.metadata().withName("Emerald Run Draft"));
        int beforeBlock = Byte.toUnsignedInt(doc.level().getMap().getValue(0, 1, 1));
        doc.level().setBlockInMap(0, 1, 1, beforeBlock == 0 ? 1 : 0);
        var sprites = com.openggf.level.objects.creation.CreationLibrary.EMPTY.with(
                com.openggf.level.objects.creation.CreationDefinition.blank("crab", "Crab", 16, 16, 0,
                        new com.openggf.level.objects.creation.CreationBehaviour.Hazard()));
        doc.setCreations(sprites);
        var media = doc.media().withTrack(new com.openggf.editor.project.EditorProjectMedia.CustomTrack(
                "theme", "audio/theme.ogg", true));
        doc.setMedia(media);
        var shelf = doc.shelf().usedBlock(1);
        doc.setShelf(shelf);
        assertTrue(doc.isModified());

        try (var safety = new ProjectSafetyService(hubRoot, 10_000L)) {
            assertTrue(safety.autosaveBeforePlaytest(doc, 1, 1_700_000_000_000L));
            safety.flush();
            // Simulate abrupt kill: close worker without saving or clearing recovery.
        }

        // User's own file must NEVER have been overwritten by autosave.
        assertArrayEquals(originalSavedBytes, Files.readAllBytes(userFile));

        // Fresh session after restart discovers recovery with timestamp and real PNG thumbnail.
        try (var restarted = new ProjectSafetyService(hubRoot, 10_000L)) {
            var recovery = restarted.findRecovery().orElseThrow();
            assertEquals("Emerald Run Draft", recovery.projectName());
            assertEquals(GameId.S2, recovery.gameId());
            assertEquals(userFile.toAbsolutePath().normalize(), recovery.originalPath());
            assertEquals(1_700_000_000_000L, recovery.savedAtMillis());
            assertNotNull(recovery.thumbnailFile());
            assertTrue(Files.isRegularFile(recovery.thumbnailFile()));
            var thumb = PngCodec.decode(recovery.thumbnailFile());
            assertEquals(ProjectThumbnailRenderer.WIDTH, thumb.getWidth());
            assertEquals(ProjectThumbnailRenderer.HEIGHT, thumb.getHeight());

            EditorProjectDocument restored = restarted.restoreRecovery();
            assertEquals("Emerald Run Draft", restored.metadata().name());
            assertEquals(beforeBlock == 0 ? 1 : 0, Byte.toUnsignedInt(restored.level().getMap().getValue(0, 1, 1)));
            assertEquals(sprites, restored.creations(), "drawn sprites must survive a crash");
            assertEquals(media, restored.media(), "attached music must survive a crash");
            assertEquals(shelf, restored.shelf(), "stamps and favourites must survive a crash");
            assertTrue(restored.isModified(), "restored work stays unsaved until the creator explicitly saves");
            assertArrayEquals(originalSavedBytes, Files.readAllBytes(userFile));

            // Clean save clears recovery and keeps a backup of the previous saved version.
            restarted.backupBeforeOverwrite(userFile);
            store.save(userFile, restored);
            restarted.clearRecovery();
            assertTrue(restarted.findRecovery().isEmpty());
            var versions = restarted.listVersions(userFile);
            assertEquals(1, versions.size());
            EditorProjectDocument earlier = restarted.openVersionAsUnsaved(versions.getFirst().file());
            assertEquals("Emerald Run", earlier.metadata().name());
            assertTrue(earlier.isModified());
        }
    }

    @Test
    void savedVersionsRetainOnlyTheLatestFiveBackups() throws Exception {
        Path hubRoot = temp.resolve("hub");
        Path file = temp.resolve("rolling.ogfproject");
        EditorProjectStore store = new EditorProjectStore();
        EditorProjectDocument doc = samplePlayableDocument("v0", GameId.S2);
        store.save(file, doc);

        try (var safety = new ProjectSafetyService(hubRoot)) {
            for (int i = 1; i <= 7; i++) {
                safety.backupBeforeOverwrite(file);
                doc.setMetadata(doc.metadata().withName("v" + i));
                store.save(file, doc);
            }
            var versions = safety.listVersions(file);
            assertEquals(ProjectSafetyService.MAX_SAVED_VERSIONS, versions.size());
        }
    }

    @Test
    void hubHandlesZeroAndTwoHundredProjectsWithRenameDuplicateTrashAndRestore() throws Exception {
        Path projectsDir = temp.resolve("projects");
        Path hubRoot = projectsDir.resolve(".openggf-hub");
        AtomicReference<Path> revealed = new AtomicReference<>();
        ProjectHubIndex index = new ProjectHubIndex(projectsDir, hubRoot, p -> { revealed.set(p); return true; });
        EditorProjectStore store = new EditorProjectStore();

        // Zero-project hub state.
        assertTrue(index.listProjects().isEmpty());
        AtomicInteger newClicks = new AtomicInteger();
        var emptyScreen = new ProjectHubScreen(List.of(), null, 0, new ProjectHubScreen.Callbacks() {
            public void onNewProject() { newClicks.incrementAndGet(); }
            public void onOpenFile() { }
            public void onOpenProject(ProjectHubIndex.ProjectEntry entry) { }
            public void onCardOptions(ProjectHubIndex.ProjectEntry entry) { }
            public void onOpenTrash() { }
            public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo r) { }
            public void onDiscardRecovery() { }
        });
        assertEquals(1, emptyScreen.pageCount(320));
        InputHandler input = new InputHandler();
        press(emptyScreen, input, GLFW_KEY_ENTER, 320);
        assertEquals(1, newClicks.get(), "Enter on an empty hub immediately starts a new project");

        // Save one real project, exercise thumbnail, rename, duplicate, folder reveal, trash and restore.
        Path firstFile = projectsDir.resolve("first.ogfproject");
        EditorProjectDocument doc = samplePlayableDocument("First Course", GameId.S2);
        store.save(firstFile, doc);
        var entry = index.recordSaved(doc, firstFile);
        assertNotNull(entry.thumbnailPath());
        assertTrue(Files.isRegularFile(entry.thumbnailPath()));

        var renamed = index.rename(entry, "Renamed Course");
        assertEquals("Renamed Course", renamed.name());
        assertEquals("Renamed Course", store.open(firstFile).metadata().name());

        var duplicated = index.duplicate(renamed);
        assertEquals("Renamed Course Copy", duplicated.name());
        assertNotEquals(renamed.path(), duplicated.path());
        assertEquals(2, index.listProjects().size());

        assertTrue(index.showInFolder(renamed.path()));
        assertEquals(renamed.path(), revealed.get());

        var trashed = index.moveToTrash(renamed);
        assertFalse(Files.exists(renamed.path()));
        assertTrue(Files.exists(trashed.trashedFile()));
        assertEquals(1, index.listProjects().size());
        assertEquals(1, index.listTrash().size());

        var restored = index.restoreFromTrash(trashed);
        assertTrue(Files.exists(restored.path()));
        assertEquals("Renamed Course", restored.name());
        assertEquals(2, index.listProjects().size());
        assertTrue(index.listTrash().isEmpty());

        // 200-project hub paging & selection.
        List<ProjectHubIndex.ProjectEntry> many = new ArrayList<>(200);
        long baseTime = 1_700_000_000_000L;
        for (int i = 0; i < 200; i++) {
            many.add(new ProjectHubIndex.ProjectEntry(
                    projectsDir.resolve("stage-" + i + ".ogfproject"),
                    "Stage " + (i + 1),
                    i % 3 == 0 ? GameId.S1 : i % 3 == 1 ? GameId.S2 : GameId.S3K,
                    baseTime - i * 60_000L,
                    entry.thumbnailPath()));
        }
        AtomicReference<ProjectHubIndex.ProjectEntry> opened = new AtomicReference<>();
        var bigScreen = new ProjectHubScreen(many, null, 0, new ProjectHubScreen.Callbacks() {
            public void onNewProject() { }
            public void onOpenFile() { }
            public void onOpenProject(ProjectHubIndex.ProjectEntry e) { opened.set(e); }
            public void onCardOptions(ProjectHubIndex.ProjectEntry e) { }
            public void onOpenTrash() { }
            public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo r) { }
            public void onDiscardRecovery() { }
        }, baseTime);
        assertEquals(50, bigScreen.pageCount(320));
        assertEquals(34, bigScreen.pageCount(426));
        press(bigScreen, input, GLFW_KEY_PAGE_DOWN, 426);
        assertEquals(1, bigScreen.page());
        assertEquals(6, bigScreen.selectedCard());
        press(bigScreen, input, GLFW_KEY_ENTER, 426);
        assertEquals("Stage 7", opened.get().name());
    }

    @Test
    void levelCheckPassesCleanCourseAndReportsActionableJumpFindingsWhenBroken() {
        EditorProjectDocument clean = samplePlayableDocument("Ready Stage", GameId.S2);
        EditorLevelCheck.Report ok = EditorLevelCheck.check(clean);
        assertTrue(ok.allClear(), () -> "Expected no findings, got " + ok.findings());
        assertTrue(ok.readyToShare());

        // Empty floor + no goal + orphaned warp -> reports each with jump coordinates.
        EditorProjectDocument broken = samplePlayableDocument("Broken Stage", GameId.S2);
        var level = broken.level();
        for (int y = 0; y < level.getMap().getHeight(); y++) {
            for (int x = 0; x < level.getMap().getWidth(); x++) {
                level.setBlockInMap(0, x, y, 0);
            }
        }
        for (ObjectSpawn obj : List.copyOf(level.getObjects())) level.removeObjectSpawn(obj);
        level.addObjectSpawn(new ObjectSpawn(200, 180, 0, 0, 0, true, 180, 99, "openggf", "openggf:warp",
                new AuthoredObjectProperties.Warp(32, 32, "solo-warp", false)));

        EditorLevelCheck.Report report = EditorLevelCheck.check(broken);
        assertFalse(report.readyToShare());
        var codes = report.findings().stream().map(EditorLevelCheck.Finding::code).toList();
        assertTrue(codes.contains(EditorLevelCheck.Code.NO_GROUND_UNDER_START), () -> "codes=" + codes);
        assertTrue(codes.contains(EditorLevelCheck.Code.NO_GOAL), () -> "codes=" + codes);
        assertTrue(codes.contains(EditorLevelCheck.Code.INCOMPLETE_WARP_PAIR), () -> "codes=" + codes);
        assertTrue(report.findings().stream().allMatch(EditorLevelCheck.Finding::hasLocation));

        // Full-height solid wall between start and goal triggers GOAL_UNREACHABLE.
        EditorProjectDocument walled = samplePlayableDocument("Walled Stage", GameId.S2);
        for (int by = 0; by < walled.level().getMap().getHeight(); by++) {
            walled.level().setBlockInMap(0, 3, by, 1);
        }
        EditorLevelCheck.Report wallReport = EditorLevelCheck.check(walled);
        assertTrue(wallReport.findings().stream().anyMatch(f -> f.code() == EditorLevelCheck.Code.GOAL_UNREACHABLE),
                () -> "Expected GOAL_UNREACHABLE, got " + wallReport.findings());
    }

    private static void press(ProjectHubScreen screen, InputHandler input, int key, int width) {
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        screen.update(input, width);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
    }

    static EditorProjectDocument samplePlayableDocument(String name, GameId game) {
        int side = game == GameId.S1 ? 16 : 8;
        int blockPx = side * 16;
        int mapW = game == GameId.S1 ? 4 : 8;
        int mapH = game == GameId.S1 ? 2 : 4;
        int floorRow = mapH / 2;
        int floorY = floorRow * blockPx;
        SyntheticLevel source = new SyntheticLevel(side, mapW, mapH);
        EditorProjectLevel blank = EditorProjectLevel.blank(source, mapW, mapH);
        int maxX = mapW * blockPx - 320;
        int maxY = mapH * blockPx - 224;
        EditorProjectMetadata meta = new EditorProjectMetadata(
                game, name, 0, 0, "synthetic-test",
                64, floorY - 32, 0, maxX, 0, maxY,
                new FullLevelExporter.ExportMusic.Stock(0x81),
                game == GameId.S3K ? com.openggf.game.modzone.ModObjectZoneSet.S3KL : null);
        EditorProjectDocument doc = EditorProjectDocument.create(meta, blank);
        var level = doc.level();
        // Block 1 is full-solid ground; place floor from floorRow down across entire map.
        for (int bx = 0; bx < mapW; bx++) {
            for (int by = floorRow; by < mapH; by++) {
                level.setBlockInMap(0, bx, by, 1);
            }
        }
        level.addRingSpawn(new RingSpawn(160, floorY - 24, 1));
        level.addObjectSpawn(game == GameId.S3K
                ? new ObjectSpawn(maxX + 180, floorY - 32, 0, 0, 0, false, floorY - 32, 1, "openggf", "openggf:authored-goal")
                : new ObjectSpawn(maxX + 180, floorY - 32, 0x0D, 0, 0, false, floorY - 32, 1));
        return doc;
    }

    static final class SyntheticLevel extends AbstractLevel {
        private final int side;
        SyntheticLevel() { this(8, 8, 4); }
        SyntheticLevel(int side, int mapW, int mapH) {
            super(0);
            this.side = side;
            patterns = new Pattern[]{new Pattern(), new Pattern()};
            patternCount = 2;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                patterns[1].setPixel(x, y, (byte) ((x + y) % 2 == 0 ? 2 : 3));
            }
            byte[] full16 = new byte[16];
            Arrays.fill(full16, (byte) 16);
            solidTiles = new SolidTile[]{
                    new SolidTile(0, new byte[16], new byte[16], (byte) 0),
                    new SolidTile(1, full16, full16, (byte) 0)
            };
            solidTileCount = 2;
            chunks = new Chunk[]{new Chunk(), new Chunk()};
            chunkCount = 2;
            chunks[0].restoreState(new int[]{0, 0, 0, 0, 0, 0});
            chunks[1].restoreState(new int[]{1, 1, 1, 1, 1, 1});
            blocks = new Block[]{new Block(side), new Block(side)};
            blockCount = 2;
            int[] solidBlock = new int[side * side];
            Arrays.fill(solidBlock, 1 | 0xF000);
            blocks[1].restoreState(solidBlock);
            palettes = new Palette[4];
            for (int p = 0; p < 4; p++) {
                palettes[p] = new Palette();
                palettes[p].setColor(0, new Palette.Color((byte) 36, (byte) 73, (byte) 182));
                palettes[p].setColor(2, new Palette.Color((byte) 73, (byte) 182, (byte) 73));
                palettes[p].setColor(3, new Palette.Color((byte) 146, (byte) 109, (byte) 36));
            }
            map = new Map(2, mapW, mapH);
            objects = List.of();
            rings = List.of();
            minX = 0; maxX = mapW * side * 16 - 1; minY = 0; maxY = mapH * side * 16 - 1;
        }
        @Override public int getChunksPerBlockSide() { return side; }
        @Override public int getBlockPixelSize() { return side * 16; }
        @Override public int getPaletteCount() { return 4; }
    }
}
