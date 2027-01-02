package com.openggf.editor.welcome;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorLevelCheck;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectLevel;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.EditorProjectWorkspace;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.i18n.UiMessages;
import com.openggf.level.AbstractLevel;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.Map;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.level.rings.RingSpawn;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static com.openggf.platform.Keys.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * Verifies Round 1 & Round 2 welcome-lane invariants:
 * - Full-snapshot autosave change detection (including sprite-only edits with unchanged editGeneration)
 * - Per-project crash recovery isolation (saving/closing B never removes crashed A)
 * - Original folder & custom music preservation across recovery/version restore + overwrite/save-new choices
 * - Saved version thumbnails and change summaries
 * - Real-level thumbnail rendering including placed custom sprites
 * - Project Hub with 0 and 200+ projects at 640x360 and 320x224
 * - Unified Level Check combining playability + share checks
 */
public class TestProjectSafetyAndHub {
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
            store.save(userFile, restored, EditorProjectStore.revision(userFile));
            restarted.clearRecoveryFor(restored);
            assertTrue(restarted.findRecovery().isEmpty());
            var versions = restarted.listVersions(userFile);
            assertEquals(1, versions.size());
            EditorProjectDocument earlier = restarted.openVersionAsUnsaved(versions.getFirst().file());
            assertEquals("Emerald Run", earlier.metadata().name());
            assertTrue(earlier.isModified());
        }
    }

    /** What the program does before a fault takes it down: the copy is on disk when the call returns. */
    @Test
    void rescueKeepsUnsavedWorkRightNow() throws Exception {
        Path hubRoot = temp.resolve(".openggf-hub");
        EditorProjectDocument doc = samplePlayableDocument("Emerald Run", GameId.S2);
        try (var safety = new ProjectSafetyService(hubRoot, 10_000L)) {
            new EditorProjectStore().save(temp.resolve("emerald-run.ogfproject"), doc);
            assertFalse(safety.rescue(doc, 1_700_000_000_000L), "Nothing unsaved");
            assertFalse(safety.rescue(null, 1_700_000_000_000L));
            doc.setMetadata(doc.metadata().withName("First draft"));
            assertTrue(safety.autosaveBeforePlaytest(doc, 1, 1_700_000_000_000L));
            doc.setMetadata(doc.metadata().withName("Last draft"));
            assertTrue(safety.rescue(doc, 1_700_000_000_000L));
        }
        try (var restarted = new ProjectSafetyService(hubRoot, 10_000L)) {
            assertEquals("Last draft", restarted.restoreRecovery().metadata().name());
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
    void spriteOnlyEditTriggersAutosaveEvenWhenEditGenerationIsUnchanged() throws Exception {
        Path projectsDir = temp.resolve("projects-sprite");
        Path hubRoot = projectsDir.resolve(".openggf-hub");
        Path userFile = projectsDir.resolve("sprite-level.ogfproject");
        EditorProjectStore store = new EditorProjectStore();

        EditorProjectDocument doc = samplePlayableDocument("Sprite Stage", GameId.S2);
        store.save(userFile, doc);
        assertFalse(doc.isModified());

        try (var safety = new ProjectSafetyService(hubRoot, 1_000L)) {
            // Baseline tick: clean document does not autosave.
            assertFalse(safety.maybeAutosave(doc, 0, 1_000_000L));

            // Make ONLY a Sprite Studio edit (editGeneration stays 0!).
            CreationDefinition sprite = customRedSprite("spark", "Spark Bug");
            doc.setCreations(CreationLibrary.EMPTY.with(sprite));
            assertTrue(doc.isModified());

            assertTrue(safety.maybeAutosave(doc, 0, 1_002_000L),
                    "Sprite-only edit must trigger autosave even when terrain editGeneration is unchanged");
            safety.flush();

            // Second tick with no further change skips redundant write.
            assertFalse(safety.maybeAutosave(doc, 0, 1_005_000L));

            // Edit the sprite pixels again (still editGeneration == 0) -> triggers fresh autosave!
            CreationDefinition updated = customRedSprite("spark", "Spark Bug v2");
            doc.setCreations(CreationLibrary.EMPTY.with(updated));
            assertTrue(safety.maybeAutosave(doc, 0, 1_007_000L));
            safety.flush();
        }

        try (var restarted = new ProjectSafetyService(hubRoot, 1_000L)) {
            var info = restarted.findRecovery().orElseThrow();
            EditorProjectDocument restored = restarted.restoreRecovery(info);
            assertNotNull(restored.creations().find("spark"));
            assertEquals("Spark Bug v2", restored.creations().find("spark").name());
        }
    }

    @Test
    void perProjectRecoverySurvivesCreatingSavingAndClosingAnotherProject() throws Exception {
        Path projectsDir = temp.resolve("projects-multi");
        Path hubRoot = projectsDir.resolve(".openggf-hub");
        Path fileA = projectsDir.resolve("project-a.ogfproject");
        Path fileB = projectsDir.resolve("project-b.ogfproject");
        EditorProjectStore store = new EditorProjectStore();

        EditorProjectDocument docA = samplePlayableDocument("Project A", GameId.S2);
        store.save(fileA, docA);
        docA.setMetadata(docA.metadata().withName("Project A Crashed Draft"));

        try (var safety = new ProjectSafetyService(hubRoot, 1_000L)) {
            // Project A autosaves and "crashes" (never saved or cleared).
            assertTrue(safety.autosaveBeforePlaytest(docA, 1, 1_700_000_000_000L));
            safety.flush();

            // Project B is created, autosaved, explicitly saved, and closed!
            EditorProjectDocument docB = samplePlayableDocument("Project B", GameId.S2);
            assertTrue(safety.autosaveBeforePlaytest(docB, 1, 1_700_000_060_000L));
            safety.flush();
            assertEquals(2, safety.listRecoveries().size(), "Both A and B should have distinct recovery slots");

            store.save(fileB, docB);
            safety.clearRecoveryFor(docB);
        }

        // After restart, Project A MUST STILL be restorable while Project B is cleanly cleared.
        try (var restarted = new ProjectSafetyService(hubRoot, 1_000L)) {
            List<ProjectSafetyService.RecoveryInfo> recoveries = restarted.listRecoveries();
            assertEquals(1, recoveries.size(), "Closing/saving B must never wipe crashed A");
            assertEquals("Project A Crashed Draft", recoveries.getFirst().projectName());
            assertEquals(fileA.toAbsolutePath().normalize(), recoveries.getFirst().originalPath());

            EditorProjectDocument restoredA = restarted.restoreRecovery(recoveries.getFirst());
            assertEquals("Project A Crashed Draft", restoredA.metadata().name());
            assertEquals(fileA.toAbsolutePath().normalize(), restoredA.originPath());
            assertTrue(restoredA.isModified());
        }
    }

    @Test
    void recoveryAndVersionsKeepCustomMusicAssetFolderAndOfferOverwriteOrSaveNew() throws Exception {
        Path projectFolder = temp.resolve("music-stage-dir");
        Files.createDirectories(projectFolder);
        Path wavFile = projectFolder.resolve("theme.wav");
        writeMinimalPcmWav(wavFile);
        Path projectFile = projectFolder.resolve("music-stage.ogfproject");
        Path hubRoot = temp.resolve("music-hub");
        EditorProjectStore store = new EditorProjectStore();

        EditorProjectDocument doc = samplePlayableDocument("Music Stage", GameId.S2);
        EditorProjectMedia.CustomTrack track = new EditorProjectMedia.CustomTrack("stage_theme", "theme.wav", true);
        doc.setMedia(EditorProjectMedia.EMPTY.withTrack(track));
        doc.setMetadata(doc.metadata().withMusic(
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "stage_theme")));
        store.save(projectFile, doc);
        byte[] originalBytes = Files.readAllBytes(projectFile);

        // Unsaved edit + crash autosave (below-floor edit keeps start-to-goal path open).
        doc.setMetadata(doc.metadata().withName("Music Stage Remix"));
        doc.level().setBlockInMap(0, 1, 3, 0);
        doc.level().addRingSpawn(new RingSpawn(200, 232, 2));

        EditorProjectWorkspace ws = dummyWorkspace(projectFolder, hubRoot);
        try {
            assertTrue(ws.safety().autosaveBeforePlaytest(doc, 2, 1_700_000_000_000L));
            ws.safety().flush();

            // Restore recovery: original path & asset directory MUST survive so theme.wav still resolves!
            var recovery = ws.safety().findRecovery().orElseThrow();
            EditorProjectDocument restored = ws.safety().restoreRecovery(recovery);
            assertNull(restored.path(), "Restored copy must remain unsaved until explicit save");
            assertEquals(projectFile.toAbsolutePath().normalize(), restored.originPath());
            assertEquals(projectFolder.toAbsolutePath().normalize(), restored.assetDirectory());
            assertNotNull(restored.media().findTrack("stage_theme"));
            assertTrue(Files.isRegularFile(restored.assetDirectory().resolve("theme.wav")));

            // Unified Level Check resolves the custom WAV through assetDirectory() cleanly!
            var check = ShareLevelCheckBridge.unifiedCheck(restored, new Sonic2GameModule());
            assertTrue(check.readyToShare(), () -> "Recovered project with custom music failed check: " + check.findings());

            // Open in workspace and call save(): must offer "Save over the original" and "Save as a new level".
            ws.openProject(restored);
            ws.save();
            assertTrue(ws.menu().isOpen());
            assertEquals(2, ws.menu().actionEntries().size());

            // Choose "Save as a new level" (index 1) -> prefilled in original folder, original file untouched!
            ws.menu().runAction(1);
            Path newCopy = projectFolder.resolve("music-stage-copy.ogfproject");
            ws.menu().setValue("path", newCopy.toString());
            ws.menu().submit();
            assertNull(ws.menu().error());
            assertTrue(Files.isRegularFile(newCopy));
            assertArrayEquals(originalBytes, Files.readAllBytes(projectFile));

            // Now test "Save over the original" from a fresh restored copy -> backs up previous version with diffs!
            EditorProjectDocument restored2 = ws.safety().openVersionAsUnsaved(
                    new ProjectSafetyService.SavedVersion(newCopy, projectFile, null, 1_700_000_100_000L, 100, 1, 0, 1, 0, true));
            restored2.setMetadata(restored2.metadata().withName("Music Stage Final"));
            ws.openProject(restored2);
            ws.save();
            ws.menu().runAction(0); // Save over the original!
            assertEquals(projectFile.toAbsolutePath().normalize(), restored2.path());
            assertFalse(restored2.isModified());

            var versions = ws.safety().listVersions(projectFile);
            assertEquals(1, versions.size());
            assertNotNull(versions.getFirst().thumbnailFile());
            assertTrue(Files.isRegularFile(versions.getFirst().thumbnailFile()));
        } finally {
            ws.close();
        }
    }

    @Test
    void versionDiffAndRealLevelThumbnailRenderCustomSpritesAndTerrain() throws Exception {
        Path projectsDir = temp.resolve("projects-ver");
        Path hubRoot = projectsDir.resolve(".openggf-hub");
        Path file = projectsDir.resolve("hero-stage.ogfproject");
        EditorProjectStore store = new EditorProjectStore();

        EditorProjectDocument doc = samplePlayableDocument("Hero Stage", GameId.S2);
        store.save(file, doc);

        try (var safety = new ProjectSafetyService(hubRoot, 10_000L)) {
            // Backup initial version (v1).
            safety.backupBeforeOverwrite(file);

            // Edit 2 blocks, add 1 custom sprite placement + 1 ring, save v2, then back up v2!
            CreationDefinition sprite = customRedSprite("ruby", "Ruby Orb");
            doc.setCreations(CreationLibrary.EMPTY.with(sprite));
            doc.level().setBlockInMap(0, 1, 1, 1);
            doc.level().setBlockInMap(0, 2, 1, 1);
            doc.level().addRingSpawn(new RingSpawn(128, 224, 9));
            doc.level().addObjectSpawn(new ObjectSpawn(96, 224, 0, 0, 0, false, 224, 5,
                    "openggf", "openggf:creation", new AuthoredObjectProperties.Creation(16, 16, "ruby")));
            store.save(file, doc);
            safety.backupBeforeOverwrite(file);

            var versions = safety.listVersions(file);
            assertEquals(2, versions.size());
            var latest = versions.getFirst();
            assertTrue(latest.hasBaseline());
            assertEquals(2, latest.blocksChanged());
            assertEquals(1, latest.objectsChanged());
            assertEquals(1, latest.ringsChanged());
            assertEquals(1, latest.spritesChanged());
            String summary = ProjectHubIndex.formatVersionChanges(latest);
            assertFalse(summary.contains(".ogfproject"), "Version summary must never show raw filenames: " + summary);
            assertTrue(summary.contains("2"), summary);

            // Real-level thumbnail MUST draw the bright crimson custom sprite pixels near start!
            PixelImage thumb = ProjectThumbnailRenderer.render(doc.metadata(), doc.level(), doc.creations());
            boolean sawRedSpritePixel = false;
            for (int y = 0; y < thumb.getHeight() && !sawRedSpritePixel; y++) {
                for (int x = 0; x < thumb.getWidth(); x++) {
                    int rgb = thumb.getRGB(x, y) & 0xFFFFFF;
                    int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                    if (r > 210 && g < 40 && b < 40) { sawRedSpritePixel = true; break; }
                }
            }
            assertTrue(sawRedSpritePixel, "Thumbnail must render placed custom sprite pixels");
        }
    }

    @Test
    void aThumbnailShowsSpritesInTheirOwnColours() {
        var doc = samplePlayableDocument("Moss", GameId.S2);
        var red = customRedSprite("moss", "Moss");
        var sprite = new CreationDefinition(red.id(), red.name(), red.width(), red.height(), CreationDefinition.CUSTOM_PALETTE,
                red.frames(), red.animations(), red.hitbox(), red.behaviour());
        int green = 0x00A4;
        int[] colours = new int[CreationPalette.SIZE];
        colours[1] = green;
        doc.setCreations(CreationLibrary.EMPTY.withPalettes(List.of(new CreationPalette("Moss", colours))).with(sprite));
        doc.level().addObjectSpawn(new ObjectSpawn(96, 224, 0, 0, 0, false, 224, 5,
                "openggf", "openggf:creation", new AuthoredObjectProperties.Creation(16, 16, "moss")));
        PixelImage thumb = ProjectThumbnailRenderer.render(doc.metadata(), doc.level(), doc.creations());
        boolean seen = false;
        for (int y = 0; y < thumb.getHeight(); y++)
            for (int x = 0; x < thumb.getWidth(); x++) seen |= (thumb.getRGB(x, y) & 0xFFFFFF) == CreationPalette.rgb(green);
        assertTrue(seen);
    }

    @Test
    void invalidRecentPathDoesNotHideOtherProjects() throws Exception {
        var hub = Files.createDirectories(temp.resolve("hub"));
        Files.writeString(hub.resolve("index.json"), """
                {"entries":[
                  {"path":"bad\\u0000path","name":"Bad","gameCode":"s2"},
                  {"path":"good.ogfproject","name":"Good","gameCode":"s2"}
                ]}
                """);
        try (var index = new ProjectHubIndex(temp.resolve("projects"), hub, p -> true)) {
            assertEquals(List.of("Good"), index.listProjects().stream().map(ProjectHubIndex.ProjectEntry::name).toList());
        }
    }

    @Test
    void hubHandlesZeroAndTwoHundredProjectsWithQuickTemplateRenameDuplicateTrashAndRestore() throws Exception {
        Path projectsDir = temp.resolve("hub-projects");
        Path hubRoot = projectsDir.resolve(".openggf-hub");
        try (ProjectHubIndex index = new ProjectHubIndex(projectsDir, hubRoot, p -> true)) {
            EditorProjectStore store = new EditorProjectStore();

            // 0 projects: empty hub offers starter templates directly in one click!
            assertTrue(index.listProjects().isEmpty());
            AtomicReference<EditorStarterTemplates.Template> quickPicked = new AtomicReference<>();
            ProjectHubScreen emptyScreen = new ProjectHubScreen(List.of(), List.of(), 0, new ProjectHubScreen.Callbacks() {
                public void onNewProject() { }
                public void onOpenFile() { }
                public void onOpenProject(ProjectHubIndex.ProjectEntry e) { }
                public void onCardOptions(ProjectHubIndex.ProjectEntry e) { }
                public void onOpenTrash() { }
                public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo r) { }
                public void onDiscardRecovery(ProjectSafetyService.RecoveryInfo r) { }
                public void onQuickCreateTemplate(GameId game, EditorStarterTemplates.Template t) { quickPicked.set(t); }
            });
            InputHandler input = new InputHandler();
            press(emptyScreen, input, GLFW_KEY_ENTER, 640, 360);
            assertEquals(EditorStarterTemplates.Template.FLAT_GROUND, quickPicked.get(),
                    "Empty hub should launch the first starter template card directly on confirm");

            // Save, rename, duplicate, move to trash, and restore.
            Path p1 = projectsDir.resolve("first-stage.ogfproject");
            EditorProjectDocument doc1 = samplePlayableDocument("First Stage", GameId.S2);
            store.save(p1, doc1);
            var entry1 = index.recordSaved(doc1, p1);
            index.flushThumbnails();
            assertTrue(Files.isRegularFile(entry1.thumbnailPath()));

            var renamed = index.rename(entry1, "Renamed Stage");
            index.flushThumbnails();
            assertEquals("Renamed Stage", renamed.name());
            var copy = index.duplicate(renamed);
            index.flushThumbnails();
            assertNotEquals(renamed.path(), copy.path());
            assertEquals(2, index.listProjects().size());

            var trashed = index.moveToTrash(copy);
            assertFalse(Files.exists(copy.path()));
            assertEquals(1, index.listTrash().size());
            var restored = index.restoreFromTrash(trashed);
            assertTrue(Files.exists(restored.path()));
            assertEquals(0, index.listTrash().size());

            // 205 projects scale smoothly with pagination at 640x360 and 320x224.
            List<ProjectHubIndex.ProjectEntry> many = new ArrayList<>(205);
            long now = 1_700_000_000_000L;
            for (int i = 0; i < 205; i++) {
                many.add(new ProjectHubIndex.ProjectEntry(
                        projectsDir.resolve("stage-" + i + ".ogfproject"),
                        "Stage " + (i + 1), GameId.S2, now - i * 60_000L, null));
            }
            AtomicReference<ProjectHubIndex.ProjectEntry> opened = new AtomicReference<>();
            ProjectHubScreen bigScreen = new ProjectHubScreen(many, List.of(), 0, new ProjectHubScreen.Callbacks() {
                public void onNewProject() { }
                public void onOpenFile() { }
                public void onOpenProject(ProjectHubIndex.ProjectEntry e) { opened.set(e); }
                public void onCardOptions(ProjectHubIndex.ProjectEntry e) { }
                public void onOpenTrash() { }
                public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo r) { }
                public void onDiscardRecovery(ProjectSafetyService.RecoveryInfo r) { }
            }, now);
            assertTrue(bigScreen.pageCount(640, 360) > 20);
            assertTrue(bigScreen.pageCount(320, 224) > 30);
            press(bigScreen, input, GLFW_KEY_PAGE_DOWN, 640, 360);
            assertEquals(1, bigScreen.page());
            press(bigScreen, input, GLFW_KEY_ENTER, 640, 360);
            assertNotNull(opened.get());
            assertNotEquals("Stage 1", opened.get().name());
        }
    }

    @Test
    void thumbnailCacheRunsOffThreadAndTemplateAnimationRespectsReducedMotion() throws Exception {
        Path projectsDir = temp.resolve("thumb-cache");
        Path hubRoot = projectsDir.resolve(".openggf-hub");
        Path p = projectsDir.resolve("cached.ogfproject");
        EditorProjectStore store = new EditorProjectStore();
        EditorProjectDocument doc = samplePlayableDocument("Cached Stage", GameId.S2);
        store.save(p, doc);

        try (ProjectHubIndex index = new ProjectHubIndex(projectsDir, hubRoot, f -> true)) {
            var e1 = index.recordSaved(doc, p);
            index.flushThumbnails();
            assertTrue(Files.isRegularFile(e1.thumbnailPath()));
            byte[] firstPng = Files.readAllBytes(e1.thumbnailPath());
            long firstMtime = Files.getLastModifiedTime(e1.thumbnailPath()).toMillis();

            // Re-saving unchanged level hits the thumbnail cache (no redundant rewrite).
            index.recordSaved(doc, p);
            index.flushThumbnails();
            assertEquals(firstMtime, Files.getLastModifiedTime(e1.thumbnailPath()).toMillis());

            // Modifying the level invalidates the cache and writes a fresh thumbnail.
            doc.level().addRingSpawn(new RingSpawn(100, 180, 77));
            index.recordSaved(doc, p);
            index.flushThumbnails();
            assertFalse(Arrays.equals(firstPng, Files.readAllBytes(e1.thumbnailPath())));
        }

        // Focused template cards animate turning rings and drifting clouds; reduced motion holds still.
        for (EditorStarterTemplates.Template tpl : EditorStarterTemplates.Template.values()) {
            PixelImage rest = ProjectThumbnailRenderer.renderTemplatePreview(tpl, 0f);
            PixelImage moved = ProjectThumbnailRenderer.renderTemplatePreview(tpl, 0.25f);
            assertEquals(ProjectThumbnailRenderer.WIDTH, rest.getWidth());
            assertEquals(ProjectThumbnailRenderer.HEIGHT, rest.getHeight());
            int diffs = 0;
            for (int y = 0; y < rest.getHeight(); y++) {
                for (int x = 0; x < rest.getWidth(); x++) {
                    if (rest.getRGB(x, y) != moved.getRGB(x, y)) diffs++;
                }
            }
            assertTrue(diffs > 10, () -> "Template " + tpl + " should animate gently across phases");
        }
        try {
            WelcomeChrome.setReducedMotionOverride(Boolean.TRUE);
            assertTrue(WelcomeChrome.isReducedMotion());
            WelcomeChrome.setReducedMotionOverride(Boolean.FALSE);
            assertFalse(WelcomeChrome.isReducedMotion());
        } finally {
            WelcomeChrome.setReducedMotionOverride(null);
        }
    }

    @Test
    void unifiedLevelCheckCombinesPlayabilityAndShareChecksWithJumpCoordinates() {
        EditorProjectDocument clean = samplePlayableDocument("Ready Stage", GameId.S2);
        var module = new Sonic2GameModule();
        EditorLevelCheck.Report ok = ShareLevelCheckBridge.unifiedCheck(clean, module);
        assertTrue(ok.allClear(), () -> "Expected no findings, got " + ok.findings());
        assertTrue(ok.readyToShare());

        // Empty floor + no goal + orphaned warp -> unified check reports all with jump targets.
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

        EditorLevelCheck.Report report = ShareLevelCheckBridge.unifiedCheck(broken, module);
        assertFalse(report.readyToShare());
        assertFalse(report.forSharing().readyToShare());
        var codes = report.findings().stream().map(EditorLevelCheck.Finding::code).toList();
        assertTrue(codes.contains(EditorLevelCheck.Code.NO_GROUND_UNDER_START), () -> "codes=" + codes);
        assertTrue(codes.contains(EditorLevelCheck.Code.NO_GOAL), () -> "codes=" + codes);
        assertTrue(codes.contains(EditorLevelCheck.Code.INCOMPLETE_WARP_PAIR), () -> "codes=" + codes);
        assertTrue(report.findings().stream().filter(f -> f.code() != EditorLevelCheck.Code.SHARE_BLOCKER
                && f.code() != EditorLevelCheck.Code.SHARE_WARNING).allMatch(EditorLevelCheck.Finding::hasLocation));

        // A sprite of the creator's own that ends the level counts as the goal.
        var trophy = CreationDefinition.blank("trophy", "Trophy", 16, 16, 0, new CreationBehaviour.Pickup(
                CreationBehaviour.Reward.RINGS, 1, CreationBehaviour.Actions.NONE.set(CreationBehaviour.Option.EFFECT, 8)));
        broken.setCreations(CreationLibrary.EMPTY.with(trophy));
        level.addObjectSpawn(new ObjectSpawn(300, 160, 0, 0, 0, true, 160, 100, "openggf", "openggf:creation",
                new AuthoredObjectProperties.Creation(16, 16, "trophy")));
        // A music zone whose track is gone is reported where the zone is.
        level.addObjectSpawn(new ObjectSpawn(400, 120, 0, 0, 0, true, 120, 101, "openggf", "openggf:music-zone",
                new AuthoredObjectProperties.MusicZone(32, 32, new com.openggf.game.MusicReference.Namespaced(
                        EditorProjectMedia.PROJECT_MUSIC_OWNER, "gone"), false)));
        var fixed = ShareLevelCheckBridge.unifiedCheck(broken, module).findings();
        assertTrue(fixed.stream().noneMatch(f -> f.code() == EditorLevelCheck.Code.NO_GOAL), () -> "findings=" + fixed);
        assertTrue(fixed.stream().anyMatch(f -> f.code() == EditorLevelCheck.Code.SHARE_BLOCKER
                && Integer.valueOf(400).equals(f.jumpX())), () -> "findings=" + fixed);

        // Full-height solid wall between start and goal triggers GOAL_UNREACHABLE.
        EditorProjectDocument walled = samplePlayableDocument("Walled Stage", GameId.S2);
        for (int by = 0; by < walled.level().getMap().getHeight(); by++) {
            walled.level().setBlockInMap(0, 3, by, 1);
        }
        EditorLevelCheck.Report wallReport = EditorLevelCheck.check(walled);
        assertTrue(wallReport.findings().stream().anyMatch(f -> f.code() == EditorLevelCheck.Code.GOAL_UNREACHABLE),
                () -> "Expected GOAL_UNREACHABLE, got " + wallReport.findings());
    }

    @Test
    void starterTemplateFallsBackToFriendlySkyWhenZoneHasNoUsableBackground() throws Exception {
        SyntheticLevel emptyBgZone = new SyntheticLevel();
        // Force black backdrop (palette line 2 color 0 = 0,0,0) and all-empty layer 1.
        emptyBgZone.getPalette(2).setColor(0, new Palette.Color((byte) 0, (byte) 0, (byte) 0));
        for (int y = 0; y < emptyBgZone.getMap().getHeight(); y++) {
            for (int x = 0; x < emptyBgZone.getMap().getWidth(); x++) {
                emptyBgZone.getMap().setValue(1, x, y, (byte) 0);
            }
        }
        var module = new Sonic2GameModule();
        EditorProjectDocument doc = EditorStarterTemplates.build(
                module, emptyBgZone, 1, 0, "synthetic-no-bg",
                EditorStarterTemplates.Template.FLAT_GROUND, "No BG Zone");
        Palette.Color backdrop = doc.level().getBackdropColor();
        assertEquals(ZoneBackground.SKY_R, Byte.toUnsignedInt(backdrop.r));
        assertEquals(ZoneBackground.SKY_G, Byte.toUnsignedInt(backdrop.g));
        assertEquals(ZoneBackground.SKY_B, Byte.toUnsignedInt(backdrop.b));
    }

    @Test
    void openingNormalCardOffersRecoveryAndNeverDestroysOrOverwritesUnownedRecovery() throws Exception {
        // Finding 6: crash recovery must be offered when opening a project from its normal card,
        // and a session must never clear or overwrite a recovery it did not write or restore.
        Path projectsRoot = temp.resolve("f6-projects");
        Path hubRoot = temp.resolve("f6-hub");
        Path fileA = projectsRoot.resolve("alpha.ogfproject");
        Files.createDirectories(projectsRoot);
        EditorProjectStore store = new EditorProjectStore();
        EditorProjectDocument docA = samplePlayableDocument("Alpha", GameId.S2);
        store.save(fileA, docA);

        // Session 1 edits Alpha, autosaves, and crashes without closing cleanly.
        try (ProjectSafetyService crashedSession = new ProjectSafetyService(hubRoot, 1_000L)) {
            docA.level().setBlockInMap(0, 2, 1, 1);
            docA.setCreations(CreationLibrary.EMPTY.with(customRedSprite("crash-gem", "Crash Gem")));
            assertTrue(crashedSession.maybeAutosave(docA, 1, 5_000L));
            crashedSession.flush();
            assertEquals(1, crashedSession.listRecoveries().size());
        }
        String crashedSlotId = docA.recoverySlotId();

        // Session 2 opens the project through the normal workspace (simulated card click via openProjectForm).
        EditorProjectWorkspace ws = dummyWorkspace(projectsRoot, hubRoot);
        try {
            ws.hubIndex().recordSaved(docA, fileA);
            ws.hubIndex().flushThumbnails();

            // Opening Alpha from the file picker offers the friendly recovery prompt!
            ws.openMenu();
            ws.menu().runAction(1); // Open project
            ws.menu().setValue("path", fileA.toString());
            ws.menu().submit();
            assertEquals(UiMessages.text("editor.welcome.recovery.prompt_title"), ws.menu().title());

            // Choice 2 ("Open saved file instead") opens the saved file WITHOUT deleting the recovery.
            ws.menu().runAction(1);
            assertNotNull(ws.document());
            assertTrue(ws.document().creations().creations().isEmpty());
            assertEquals(1, ws.safety().listRecoveries().size());
            assertEquals(crashedSlotId, ws.safety().listRecoveries().getFirst().slotId());

            // Closing without changes MUST NOT delete the unowned recovery!
            ws.requestClose();
            assertEquals(1, ws.safety().listRecoveries().size());
            assertEquals(crashedSlotId, ws.safety().listRecoveries().getFirst().slotId());

            // Opening saved file again, making a NEW edit, and autosaving MUST use a separate slot
            // and never overwrite the crashed session's recovery!
            ws.openMenu();
            ws.menu().runAction(1);
            ws.menu().setValue("path", fileA.toString());
            ws.menu().submit();
            ws.menu().runAction(1); // Open saved file instead
            ws.document().setCreations(CreationLibrary.EMPTY.with(customRedSprite("session2-gem", "New Gem")));
            assertTrue(ws.safety().maybeAutosave(ws.document(), 1, 10_000L));
            ws.safety().flush();
            assertEquals(2, ws.safety().listRecoveries().size());
            var originalRecovery = ws.safety().listRecoveries().stream()
                    .filter(r -> crashedSlotId.equals(r.slotId())).findFirst().orElseThrow();
            var restoredOriginal = ws.safety().restoreRecovery(originalRecovery);
            assertNotNull(restoredOriginal.creations().find("crash-gem"),
                    "Original crashed recovery must still contain crash-gem intact");
        } finally {
            ws.close();
        }
    }

    @Test
    void autosaveKeepsRecoveryWhenThumbnailFailsAndRetriesAndAlertsOnWriteFailure() throws Exception {
        // Finding 12: thumbnail failure never hides a good recovery; write failure retries without
        // needing a new edit and raises a user-facing failure notice.
        Path hub1 = temp.resolve("f12-thumb-fail");
        try (ProjectSafetyService thumbFailSafety = new ProjectSafetyService(hub1, 1_000L,
                (snap, pal, target) -> { throw new IOException("simulated thumbnail failure"); })) {
            EditorProjectDocument doc = samplePlayableDocument("Thumb Fail Stage", GameId.S2);
            doc.level().setBlockInMap(0, 1, 1, 1);
            assertTrue(thumbFailSafety.maybeAutosave(doc, 1, 2_000L));
            thumbFailSafety.flush();
            assertEquals(1, thumbFailSafety.listRecoveries().size(),
                    "Good recovery must remain listed even when thumbnail writing fails");
            assertNull(thumbFailSafety.listRecoveries().getFirst().thumbnailFile());
            assertFalse(thumbFailSafety.consumeAutosaveFailureNotice());
        }

        // Now force the recovery write itself to fail by placing a regular file where the recovery dir goes.
        Path hub2 = temp.resolve("f12-write-fail");
        Files.createDirectories(hub2);
        Path blocker = hub2.resolve("recovery");
        Files.writeString(blocker, "cannot create directory here");
        try (ProjectSafetyService writeFailSafety = new ProjectSafetyService(hub2, 1_000L)) {
            EditorProjectDocument doc = samplePlayableDocument("Retry Stage", GameId.S2);
            doc.level().setBlockInMap(0, 1, 1, 1);
            String slot = writeFailSafety.slotIdFor(doc);
            assertTrue(writeFailSafety.maybeAutosave(doc, 1, 2_000L));
            writeFailSafety.flush();
            assertEquals(1, writeFailSafety.consecutiveFailureCount(slot));
            assertTrue(writeFailSafety.consumeAutosaveFailureNotice(),
                    "Creator must be alerted when autosave fails");
            assertTrue(writeFailSafety.listRecoveries().isEmpty());

            // Remove the disk blocker and tick again after the interval with ZERO new edits -> retries & succeeds!
            Files.delete(blocker);
            assertTrue(writeFailSafety.maybeAutosave(doc, 1, 4_000L),
                    "Failed autosave must retry automatically on next interval without requiring another edit");
            writeFailSafety.flush();
            assertEquals(0, writeFailSafety.consecutiveFailureCount(slot));
            assertEquals(1, writeFailSafety.listRecoveries().size());
        }
    }

    @Test
    void saveAsGetsOwnRecoverySlotAndTimerShortCircuitsIdleChecks() throws Exception {
        // Findings 16 & 19: Save As detaches from the old path's recovery slot; timer short-circuits before scanning.
        Path projectsRoot = temp.resolve("f16-projects");
        Path hubRoot = temp.resolve("f16-hub");
        Path fileA = projectsRoot.resolve("stage-a.ogfproject");
        Path fileB = projectsRoot.resolve("stage-b.ogfproject");
        Files.createDirectories(projectsRoot);

        EditorProjectWorkspace ws = dummyWorkspace(projectsRoot, hubRoot);
        try {
            EditorProjectDocument doc = samplePlayableDocument("Stage A", GameId.S2);
            ws.openProject(doc);
            ws.save();
            ws.menu().setValue("path", fileA.toString());
            ws.menu().submit();
            assertNull(ws.menu().error());
            String slotA = ws.safety().slotIdFor(ws.document());

            // Save As to Stage B -> must detach from slotA so Stage B gets its own slot!
            ws.saveAs();
            ws.menu().setValue("path", fileB.toString());
            ws.menu().submit();
            assertNull(ws.menu().error());
            String slotB = ws.safety().slotIdFor(ws.document());
            assertNotEquals(slotA, slotB, "Save As must give the new file its own recovery slot");

            // Edit Stage B and autosave; within interval returns false; after interval with no new edit also returns false.
            ws.document().level().setBlockInMap(0, 2, 1, 1);
            assertTrue(ws.safety().maybeAutosave(ws.document(), 1, 10_000L));
            ws.safety().flush();
            assertFalse(ws.safety().maybeAutosave(ws.document(), 1, 10_500L), "Within timer must skip immediately");
            assertFalse(ws.safety().maybeAutosave(ws.document(), 1, 200_000L), "Idle unchanged project must skip");
        } finally {
            ws.close();
        }
    }

    @Test
    void undoAndRedoRaiseEditGenerationAndTriggerAutosave() throws Exception {
        // Finding 18 & Editor Minor 2: undo and redo must increment editGeneration and trigger autosave.
        Path hubRoot = temp.resolve("f18-hub");
        var controller = new com.openggf.editor.LevelEditorController();
        EditorProjectDocument doc = samplePlayableDocument("Undo Move Stage", GameId.S2);
        controller.attachLevel(doc.level());

        try (ProjectSafetyService safety = new ProjectSafetyService(hubRoot, 1_000L)) {
            ObjectSpawn original = doc.level().getObjects().getFirst();
            ObjectSpawn moved = new ObjectSpawn(original.x() + 32, original.y(),
                    original.objectId(), original.subtype(), original.renderFlags(),
                    original.respawnTracked(), original.rawYWord(), original.layoutIndex());
            int genBefore = controller.editGeneration();
            controller.executeCommand(new EditorCommand() {
                @Override public void apply() { doc.level().moveObjectSpawn(original, moved); }
                @Override public void undo() { doc.level().moveObjectSpawn(moved, original); }
            });
            int genAfterExec = controller.editGeneration();
            assertTrue(genAfterExec > genBefore);
            assertTrue(safety.maybeAutosave(doc, genAfterExec, 2_000L));
            safety.flush();

            controller.undo();
            int genAfterUndo = controller.editGeneration();
            assertTrue(genAfterUndo > genAfterExec, "Undo must raise editGeneration");
            assertTrue(safety.maybeAutosave(doc, genAfterUndo, 4_000L), "Undoing a pure object move must trigger autosave");
            safety.flush();

            controller.redo();
            int genAfterRedo = controller.editGeneration();
            assertTrue(genAfterRedo > genAfterUndo, "Redo must raise editGeneration");
            assertTrue(safety.maybeAutosave(doc, genAfterRedo, 6_000L), "Redoing a pure object move must trigger autosave");
            safety.flush();
        }
    }

    @Test
    void trashRecoversOrphanedFilesAndUnreachableDriveProjectStaysInHub() throws Exception {
        // Findings 20 & 21: orphaned files in Trash stay recoverable; unplugged-drive projects stay
        // in the hub marked reachable=false and automatically come back when the drive reconnects.
        Path projectsRoot = temp.resolve("f20-projects");
        Path hubRoot = temp.resolve("f20-hub");
        Path usbDrive = temp.resolve("usb-drive");
        Files.createDirectories(projectsRoot);
        Files.createDirectories(usbDrive);
        Path usbFile = usbDrive.resolve("roadtrip.ogfproject");
        Path usbBackup = temp.resolve("usb-unplugged-backup.ogfproject");

        EditorProjectStore store = new EditorProjectStore();
        EditorProjectDocument doc = samplePlayableDocument("Road Trip", GameId.S2);
        store.save(usbFile, doc);

        try (ProjectHubIndex index = new ProjectHubIndex(projectsRoot, hubRoot)) {
            index.recordSaved(doc, usbFile);
            index.flushThumbnails();
            assertEquals(1, index.listProjects().size());
            assertTrue(index.listProjects().getFirst().reachable());

            // Simulate unplugging the drive.
            Files.move(usbFile, usbBackup);
            var whileUnplugged = index.listProjects();
            assertEquals(1, whileUnplugged.size(), "Unreachable project must remain in the hub list");
            assertFalse(whileUnplugged.getFirst().reachable(), "Unreachable project must be marked not reachable");

            // Plug the drive back in -> reachable returns automatically!
            Files.move(usbBackup, usbFile);
            var afterReconnect = index.listProjects();
            assertEquals(1, afterReconnect.size());
            assertTrue(afterReconnect.getFirst().reachable(), "Reconnected project must be reachable again");

            // Finding 20 defense-in-depth: an orphaned .ogfproject in trash with no .meta.json still lists & restores!
            Path trashDir = hubRoot.resolve("trash");
            Files.createDirectories(trashDir);
            Path orphan = trashDir.resolve("123456-orphan.ogfproject");
            store.save(orphan, samplePlayableDocument("Orphan Rescue", GameId.S2));
            var trashList = index.listTrash();
            assertTrue(trashList.stream().anyMatch(t -> "Orphan Rescue".equals(t.name())),
                    "Orphaned project in Trash without metadata must still be recoverable");
        }
    }

    @Test
    void restoredRecoveryResolvesCustomMusicInOriginalAssetFolder() throws Exception {
        // Finding 22: EditorProjectMusicPlayer uses assetDirectory(), so restored recovery plays custom music.
        Path projectDir = temp.resolve("f22-music");
        Files.createDirectories(projectDir);
        Path wavFile = projectDir.resolve("theme.wav");
        writeMinimalPcmWav(wavFile);
        Path projectFile = projectDir.resolve("musical.ogfproject");

        EditorProjectDocument doc = samplePlayableDocument("Musical Recovery", GameId.S2);
        doc.setMedia(EditorProjectMedia.EMPTY.withTrack(
                new EditorProjectMedia.CustomTrack("boss-theme", "theme.wav", true)));
        doc.setMetadata(doc.metadata().withMusic(
                new FullLevelExporter.ExportMusic.Track(EditorProjectMedia.PROJECT_MUSIC_OWNER, "boss-theme")));
        new EditorProjectStore().save(projectFile, doc);

        Path hubRoot = temp.resolve("f22-hub");
        try (ProjectSafetyService safety = new ProjectSafetyService(hubRoot, 1_000L)) {
            doc.level().setBlockInMap(0, 1, 1, 1);
            assertTrue(safety.maybeAutosave(doc, 1, 2_000L));
            safety.flush();
            EditorProjectDocument restored = safety.restoreRecovery();
            assertNull(restored.path(), "Restored recovery starts unsaved");
            assertEquals(projectDir.toAbsolutePath().normalize(), restored.assetDirectory());

            try (var prepared = com.openggf.EditorProjectMusicPlayer.prepareForProject(restored, "s2", 44100)) {
                assertNotNull(prepared);
                assertTrue(prepared.streamedMusicPort().hasTrack(
                        new com.openggf.audio.StreamedMusicPort.TrackRef(
                                EditorProjectMedia.PROJECT_MUSIC_OWNER, "boss-theme")),
                        "Restored recovery must resolve its custom WAV track");
            }
        }
    }

    @Test
    void renamingOrTrashingOpenProjectFromHubUpdatesOpenDocument() throws Exception {
        // Editor review S2: renaming/trashing the currently open project in the hub syncs the open document.
        Path projectsRoot = temp.resolve("s2-projects");
        Path hubRoot = temp.resolve("s2-hub");
        Files.createDirectories(projectsRoot);
        Path file = projectsRoot.resolve("open-me.ogfproject");

        EditorProjectWorkspace ws = dummyWorkspace(projectsRoot, hubRoot);
        try {
            EditorProjectDocument doc = samplePlayableDocument("Original Name", GameId.S2);
            ws.openProject(doc);
            ws.save();
            ws.menu().setValue("path", file.toString());
            ws.menu().submit();
            assertFalse(ws.document().isModified());

            // Open Hub -> card options -> Rename to "Renamed Stage" -> open document updates too!
            ws.openHub();
            var entry = ws.hubIndex().listProjects().getFirst();
            // Simulate card options via openHubCardOptions through pressing F2 on the hub screen.
            InputHandler input = new InputHandler();
            var screen = (ProjectHubScreen) ws.menu().customPage();
            press(screen, input, GLFW_KEY_F2, 640, 360);
            ws.menu().runAction(1); // Rename
            ws.menu().setValue("name", "Renamed Stage");
            ws.menu().submit();
            assertEquals("Renamed Stage", ws.document().metadata().name());
            assertFalse(ws.document().isModified());

            // Move the open project to Trash -> open document is detached and clearly marked unsaved!
            ws.openHub();
            var screen2 = (ProjectHubScreen) ws.menu().customPage();
            press(screen2, input, GLFW_KEY_F2, 640, 360);
            // Last action on card options is "Move to Trash".
            int lastAction = ws.menu().actionEntries().size() - 1;
            ws.menu().runAction(lastAction); // Move to Trash
            ws.menu().runAction(1);          // Confirm Move to Trash
            assertNull(ws.document().path(), "Trashed open project must be detached from deleted file");
            assertTrue(ws.document().isModified(), "Trashed open project must show as unsaved");
        } finally {
            ws.close();
        }
    }

    @Test
    void exportCampaignCreatesSavedVersionBackupAndClearsRecovery() throws Exception {
        // Finding 17: exportCampaign must save through the shared routine (version backup + recovery clear).
        Path projectsRoot = temp.resolve("f17-projects");
        Path hubRoot = temp.resolve("f17-hub");
        Files.createDirectories(projectsRoot);
        Path projFile = projectsRoot.resolve("camp.ogfproject");
        Path jarOut = temp.resolve("f17-out/campaign.jar");

        EditorProjectWorkspace ws = dummyWorkspace(projectsRoot, hubRoot);
        try {
            EditorProjectDocument doc = samplePlayableDocument("Campaign Stage", GameId.S2);
            ws.openProject(doc);
            ws.save();
            ws.menu().setValue("path", projFile.toString());
            ws.menu().submit();
            assertNull(ws.menu().error());

            // Edit and autosave so there is a live recovery.
            ws.document().level().setBlockInMap(0, 2, 1, 1);
            assertTrue(ws.safety().maybeAutosave(ws.document(), 1, 5_000L));
            ws.safety().flush();
            assertEquals(1, ws.safety().listRecoveries().size());
            assertEquals(0, ws.safety().listVersions(projFile).size());

            // Export campaign -> saves project through shared path -> creates version backup + clears recovery!
            ws.exportCampaign();
            ws.menu().setValue("path", jarOut.toString());
            ws.menu().submit();
            assertNull(ws.menu().error(), () -> "exportCampaign failed: " + ws.menu().error());
            assertTrue(Files.isRegularFile(jarOut));
            assertEquals(1, ws.safety().listVersions(projFile).size(),
                    "exportCampaign must record a previous saved version backup");
            assertTrue(ws.safety().listRecoveries().isEmpty(),
                    "exportCampaign must clear the saved session's recovery slot");
        } finally {
            ws.close();
        }
    }

    @Test
    void newProjectCardClickSelectsWithoutSubmittingAndHubWheelKeepsSelectionVisible() {
        // Editor review Minor 12 & Minor 13:
        // Clicking a template card on NewProjectScreen selects it; Create button submits it.
        AtomicInteger createdCount = new AtomicInteger();
        NewProjectScreen newScreen = new NewProjectScreen(GameId.S2, TestNewProjectZones.WITHOUT_ROM, (zones, at, chosen) -> { },
                (g, zone, t, n) -> createdCount.incrementAndGet(), null);
        InputHandler input = new InputHandler();
        newScreen.update(input, 640, 448); // initial layout
        // Click second template card (Hills) in middle column of row 1 (x ~ 320, y ~ 130).
        newScreen.handlePointer(new MenuInput.Pointer(320, 130, true, true, false, 0));
        assertEquals(0, createdCount.get(), "Clicking a template card must select it, not immediately create");
        assertEquals(EditorStarterTemplates.Template.HILLS, newScreen.selectedTemplate());
        // Clicking the Create button (right of the name, x ~ 580, y ~ 87) creates the project!
        newScreen.handlePointer(new MenuInput.Pointer(580, 87, true, true, false, 0));
        assertEquals(1, createdCount.get(), "Clicking the Create project button must submit");

        // Scrolling mouse wheel on ProjectHubScreen at 320x224 keeps selectedCard visible on screen.
        List<ProjectHubIndex.ProjectEntry> six = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (int i = 0; i < 6; i++) {
            six.add(new ProjectHubIndex.ProjectEntry(
                    temp.resolve("p" + i + ".ogfproject"), "Stage " + i, GameId.S2, now - i * 60_000L, null));
        }
        AtomicReference<ProjectHubIndex.ProjectEntry> opened = new AtomicReference<>();
        ProjectHubScreen hub = new ProjectHubScreen(six, List.of(), 0, new ProjectHubScreen.Callbacks() {
            public void onNewProject() { }
            public void onOpenFile() { }
            public void onOpenProject(ProjectHubIndex.ProjectEntry e) { opened.set(e); }
            public void onCardOptions(ProjectHubIndex.ProjectEntry e) { }
            public void onOpenTrash() { }
            public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo info) { }
            public void onDiscardRecovery(ProjectSafetyService.RecoveryInfo info) { }
        });
        hub.update(input, 320, 224);
        hub.handlePointer(new MenuInput.Pointer(160, 140, true, false, false, -3));
        // Press Enter -> must open a currently visible card (index >= 3), NOT off-screen index 0!
        press(hub, input, GLFW_KEY_ENTER, 320, 224);
        assertNotNull(opened.get());
        assertNotEquals("Stage 0", opened.get().name(),
                "Wheel scrolling at 320x224 must move selection into the visible range");
    }

    private static void press(ProjectHubScreen screen, InputHandler input, int key, int width, int height) {
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        screen.update(input, width, height);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
    }

    public static CreationDefinition customRedSprite(String id, String name) {
        byte[] pixels = new byte[16 * 16];
        Arrays.fill(pixels, (byte) 1);
        CreationDefinition base = CreationDefinition.blank(id, name, 16, 16, 0,
                new CreationBehaviour.Enemy(CreationBehaviour.Movement.WALK, 0x100, 64, true, 1));
        return new CreationDefinition(base.id(), base.name(), base.width(), base.height(), 0,
                List.of(new CreationDefinition.Frame(pixels)), base.animations(), base.hitbox(), base.behaviour());
    }

    static void writeMinimalPcmWav(Path path) throws Exception {
        int sampleRate = 22050;
        int samples = 220;
        int dataBytes = samples * 2;
        ByteBuffer buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes());
        buf.putInt(36 + dataBytes);
        buf.put("WAVE".getBytes());
        buf.put("fmt ".getBytes());
        buf.putInt(16);
        buf.putShort((short) 1); // PCM
        buf.putShort((short) 1); // mono
        buf.putInt(sampleRate);
        buf.putInt(sampleRate * 2);
        buf.putShort((short) 2);
        buf.putShort((short) 16);
        buf.put("data".getBytes());
        buf.putInt(dataBytes);
        for (int i = 0; i < samples; i++) buf.putShort((short) (Math.sin(i * 0.2) * 8000));
        Files.write(path, buf.array());
    }

    static EditorProjectWorkspace dummyWorkspace(Path projectsRoot, Path hubRoot) {
        GameModule mod = new Sonic2GameModule();
        return new EditorProjectWorkspace(new EditorProjectWorkspace.Host() {
            public GameModule selectGame(GameId game) { return mod; }
            public GameModule currentModule() { return mod; }
            public Level loadLibrary(int zone, int act) { return new SyntheticLevel(); }
            public String sourceFingerprint() { return "synthetic-test"; }
            public EditorCursorState cursor() { return new EditorCursorState(64, 64); }
            public void finishPendingEdits() { }
            public void showDocument(EditorProjectDocument document) { }
            public void playtest(EditorProjectDocument document, boolean fromCursor) { }
            public void closeDocument() { }
            public void menuClosed(EditorProjectDocument document) { }
            public void execute(EditorCommand command) { }
            public void status(String message) { }
        }, projectsRoot, hubRoot);
    }

    public static EditorProjectDocument samplePlayableDocument(String name, GameId game) {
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
        for (int bx = 0; bx < mapW; bx++) {
            for (int by = floorRow; by < mapH; by++) {
                level.setBlockInMap(0, bx, by, by == floorRow ? 1 : 2);
            }
        }
        level.addRingSpawn(new RingSpawn(136, floorY - 24, 1));
        level.addRingSpawn(new RingSpawn(160, floorY - 24, 11));
        level.addRingSpawn(new RingSpawn(184, floorY - 24, 12));
        level.addObjectSpawn(game == GameId.S3K
                ? new ObjectSpawn(maxX + 180, floorY - 32, 0, 0, 0, false, floorY - 32, 1, "openggf", "openggf:authored-goal")
                : new ObjectSpawn(maxX + 180, floorY - 32, 0x0D, 0, 0, false, floorY - 32, 1));
        return doc;
    }

    public static final class SyntheticLevel extends AbstractLevel {
        private final int side;
        public SyntheticLevel() { this(8, 8, 4); }
        SyntheticLevel(int side, int mapW, int mapH) {
            super(0);
            this.side = side;
            patterns = new Pattern[]{new Pattern(), new Pattern(), new Pattern()};
            patternCount = 3;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                // Pattern 1: lush green grass top + dark green trim
                patterns[1].setPixel(x, y, (byte) (y < 5 ? 2 : 4));
                // Pattern 2: warm checkered dirt
                patterns[2].setPixel(x, y, (byte) (((x / 4 + y / 4) % 2 == 0) ? 3 : 5));
            }
            byte[] full16 = new byte[16];
            Arrays.fill(full16, (byte) 16);
            solidTiles = new SolidTile[]{
                    new SolidTile(0, new byte[16], new byte[16], (byte) 0),
                    new SolidTile(1, full16, full16, (byte) 0)
            };
            solidTileCount = 2;
            chunks = new Chunk[]{new Chunk(), new Chunk(), new Chunk()};
            chunkCount = 3;
            chunks[0].restoreState(new int[]{0, 0, 0, 0, 0, 0});
            chunks[1].restoreState(new int[]{1, 1, 2, 2, 1, 1});
            chunks[2].restoreState(new int[]{2, 2, 2, 2, 1, 1});
            blocks = new Block[]{new Block(side), new Block(side), new Block(side)};
            blockCount = 3;
            int[] grassBlock = new int[side * side];
            int[] dirtBlock = new int[side * side];
            for (int cy = 0; cy < side; cy++) {
                for (int cx = 0; cx < side; cx++) {
                    grassBlock[cy * side + cx] = (cy == 0 ? 1 : 2) | 0xF000;
                    dirtBlock[cy * side + cx] = 2 | 0xF000;
                }
            }
            blocks[1].restoreState(grassBlock);
            blocks[2].restoreState(dirtBlock);
            palettes = new Palette[4];
            for (int p = 0; p < 4; p++) {
                palettes[p] = new Palette();
                palettes[p].setColor(0, new Palette.Color((byte) 36, (byte) 109, (byte) 182));
                palettes[p].setColor(1, new Palette.Color((byte) 219, (byte) 36, (byte) 36));
                palettes[p].setColor(2, new Palette.Color((byte) 73, (byte) 182, (byte) 73));
                palettes[p].setColor(3, new Palette.Color((byte) 146, (byte) 109, (byte) 36));
                palettes[p].setColor(4, new Palette.Color((byte) 36, (byte) 146, (byte) 36));
                palettes[p].setColor(5, new Palette.Color((byte) 109, (byte) 73, (byte) 36));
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
