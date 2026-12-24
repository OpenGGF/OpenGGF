package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.game.GameId;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.code.ModLevelDefinition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestContentImportScreen {
    @TempDir Path directory;

    @Test
    void droppingInspectsOffTheInputThreadAndRequiresAFreshConfirmationBeforeInstalling() throws Exception {
        var service = service();
        var work = new QueuedWork();
        var host = new RecordingHost();
        var screen = screen(service, host, work);
        var input = new InputHandler();
        screen.drop(List.of(mod("example")));
        assertTrue(screen.isOpen());
        assertTrue(screen.busy());
        assertFalse(Files.exists(modRoot()));
        work.runNext();
        assertFalse(Files.exists(modRoot()), "inspection must never install the package");
        press(screen, input, GLFW_KEY_ENTER);
        assertTrue(screen.isOpen(), "publishing a ready candidate must consume the existing confirm edge");
        assertEquals(0, host.installed.size());
        press(screen, input, GLFW_KEY_ENTER);
        assertTrue(screen.busy());
        assertTrue(screen.isOpen());
        work.runNext();
        assertTrue(host.installed.isEmpty(), "the host callback belongs to the update thread");
        screen.update(input);
        assertFalse(screen.isOpen());
        assertEquals(List.of(modRoot().resolve("example.jar")), host.installed);
        assertTrue(Files.exists(host.installed.getFirst()));
        assertFalse(Files.exists(modRoot().resolve("modstate.json")), "import does not enable or trust a mod");
    }

    @Test
    void multipleFileDropReportsOneFileLimitAndSchedulesNoInspection() throws Exception {
        var work = new QueuedWork();
        var screen = screen(service(), new RecordingHost(), work);
        screen.drop(List.of(mod("first"), mod("second")));
        assertTrue(screen.isOpen());
        assertFalse(screen.busy());
        assertTrue(screen.error().contains("one"));
        assertTrue(work.jobs.isEmpty());
        assertFalse(Files.exists(modRoot()));
    }

    @Test
    void replacingAReadyDropClosesItsLeaseAndOnlyTheNewCandidateCanInstall() throws Exception {
        var service = service();
        var inspected = new ArrayList<ContentImportService.PreparedImport>();
        var work = new QueuedWork();
        var host = new RecordingHost();
        var screen = new ContentImportScreen(path -> {
            var candidate = service.inspect(path); inspected.add(candidate); return candidate;
        }, service::installMod, host, work);
        screen.drop(List.of(mod("first")));
        work.runNext();
        screen.update(new InputHandler());
        screen.drop(List.of(mod("second")));
        assertThrows(IllegalStateException.class, inspected.getFirst()::modDescriptor);
        work.runNext();
        screen.update(new InputHandler());
        press(screen, new InputHandler(), GLFW_KEY_ENTER);
        work.runNext(); screen.update(new InputHandler());
        assertEquals(List.of(modRoot().resolve("second.jar")), host.installed);
        assertFalse(Files.exists(modRoot().resolve("first.jar")));
        assertThrows(IllegalStateException.class, inspected.getLast()::modDescriptor);
    }

    @Test
    void cancelingWhileInspectionIsRunningClosesTheLateCandidate() throws Exception {
        var service = service();
        var inspected = new AtomicReference<ContentImportService.PreparedImport>();
        var worker = new AtomicReference<Thread>();
        var acquired = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var host = new RecordingHost();
        var screen = new ContentImportScreen(path -> {
            var candidate = service.inspect(path);
            inspected.set(candidate); acquired.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) {
                candidate.close(); throw new IllegalStateException("Test did not release the inspector");
            }
            return candidate;
        }, service::installMod, host, runnable -> worker.set(Thread.ofVirtual().start(runnable)));
        try {
            screen.drop(List.of(mod("late")));
            assertTrue(acquired.await(5, TimeUnit.SECONDS));
            screen.close();
            release.countDown();
            worker.get().join(5_000);
            assertFalse(worker.get().isAlive());
            assertFalse(screen.isOpen());
            assertThrows(IllegalStateException.class, inspected.get()::modDescriptor);
            assertTrue(host.installed.isEmpty());
            assertFalse(Files.exists(modRoot()));
        } finally {
            release.countDown(); screen.close();
        }
    }

    @Test
    void replacingAnUnpublishedInspectionClosesItsLeaseWithoutPublishingIt() throws Exception {
        var service = service();
        var inspected = new ArrayList<ContentImportService.PreparedImport>();
        var work = new QueuedWork();
        var screen = new ContentImportScreen(path -> {
            var candidate = service.inspect(path); inspected.add(candidate); return candidate;
        }, service::installMod, new RecordingHost(), work);
        screen.drop(List.of(mod("old")));
        work.runNext();
        screen.drop(List.of(mod("new")));
        assertThrows(IllegalStateException.class, inspected.getFirst()::modDescriptor);
        screen.close();
        work.runNext();
        assertEquals(1, inspected.size(), "a canceled queued request need not read its source");
    }

    @Test
    void disabledModInstallKeepsTheCandidateAndShowsHowToContinue() throws Exception {
        var service = service();
        var work = new QueuedWork();
        var host = new RecordingHost(); host.allowMods = false;
        var screen = screen(service, host, work);
        screen.drop(List.of(mod("title-only")));
        work.runNext(); screen.update(new InputHandler());
        press(screen, new InputHandler(), GLFW_KEY_ENTER);
        assertTrue(screen.isOpen());
        assertTrue(screen.error().contains("title screen"));
        assertTrue(host.installed.isEmpty());
        assertFalse(Files.exists(modRoot()));
        screen.close();
    }

    @Test
    void confirmedInstallKeepsItsLeaseThroughBackAndShutdownCleanup() throws Exception {
        var service = service();
        var inspected = new AtomicReference<ContentImportService.PreparedImport>();
        var work = new QueuedWork();
        var host = new RecordingHost();
        var screen = new ContentImportScreen(path -> {
            var candidate = service.inspect(path); inspected.set(candidate); return candidate;
        }, service::installMod, host, work);
        screen.drop(List.of(mod("finishing")));
        work.runNext(); screen.update(new InputHandler());
        var input = new InputHandler();
        press(screen, input, GLFW_KEY_ENTER);
        press(screen, input, GLFW_KEY_ESCAPE);
        assertTrue(screen.isOpen(), "a confirmed publication finishes before navigation resumes");
        screen.drop(List.of(mod("replacement")));
        assertTrue(screen.error().contains("in progress"));
        assertEquals(1, work.jobs.size());
        screen.close();
        assertDoesNotThrow(inspected.get()::modDescriptor, "shutdown must not close a snapshot still used by its worker");
        work.runNext();
        assertTrue(Files.exists(modRoot().resolve("finishing.jar")));
        assertFalse(Files.exists(modRoot().resolve("replacement.jar")));
        assertThrows(IllegalStateException.class, inspected.get()::modDescriptor);
        assertTrue(host.installed.isEmpty(), "cleanup never invokes a detached host callback");
    }

    @Test
    void hostFailureClosesThePreparedLeaseAndReportsTheInstalledFileWithoutReinstalling() throws Exception {
        var service = service();
        var inspected = new AtomicReference<ContentImportService.PreparedImport>();
        var work = new QueuedWork();
        var host = new RecordingHost(); host.failCallback = true;
        var screen = new ContentImportScreen(path -> {
            var candidate = service.inspect(path); inspected.set(candidate); return candidate;
        }, service::installMod, host, work);
        screen.drop(List.of(mod("callback-failure")));
        work.runNext(); screen.update(new InputHandler());
        press(screen, new InputHandler(), GLFW_KEY_ENTER);
        work.runNext(); screen.update(new InputHandler());
        assertTrue(screen.isOpen());
        assertTrue(screen.error().contains("refresh failed"));
        assertTrue(Files.exists(modRoot().resolve("callback-failure.jar")));
        assertThrows(IllegalStateException.class, inspected.get()::modDescriptor);
        assertEquals(1, host.installed.size());
        assertEquals(0, host.closed);
        screen.close();
        assertEquals(1, host.closed, "closing a failed handoff lets the host restore its previous editor view");
        screen.close();
        assertEquals(1, host.closed, "cleanup must not announce the same closing twice");
    }

    @Test
    void failedInspectionReportsAnErrorAndLeavesTheScreenReadyForAnotherDrop() throws Exception {
        var work = new QueuedWork();
        var screen = screen(service(), new RecordingHost(), work);
        screen.drop(List.of(directory.resolve("missing.zip")));
        work.runNext(); screen.update(new InputHandler());
        assertTrue(screen.isOpen());
        assertFalse(screen.busy());
        assertNotNull(screen.error());
        screen.drop(List.of(mod("corrected")));
        assertNull(screen.error());
        work.runNext(); screen.update(new InputHandler());
        assertFalse(screen.busy());
        screen.close();
    }

    @Test
    void browseReusesPathTextCaptureAndBackCancelsEachModalWithoutLeakingTheClosingFrame() {
        var screen = screen(service(), new RecordingHost(), new QueuedWork());
        var input = new InputHandler();
        screen.open();
        press(screen, input, GLFW_KEY_ENTER);
        assertFalse(screen.capturesText());
        press(screen, input, GLFW_KEY_ENTER);
        assertTrue(screen.capturesText());
        press(screen, input, GLFW_KEY_ESCAPE);
        assertFalse(screen.capturesText());
        assertTrue(screen.isOpen());
        press(screen, input, GLFW_KEY_ESCAPE);
        assertTrue(screen.isOpen());
        press(screen, input, GLFW_KEY_ESCAPE);
        assertFalse(screen.isOpen());
        assertFalse(screen.update(input));
    }

    @Test
    void typedPathUsesTheSameInspectionAndConfirmationFlowAsADrop() throws Exception {
        var work = new QueuedWork();
        var screen = screen(service(), new RecordingHost(), work);
        var input = new InputHandler();
        screen.open();
        press(screen, input, GLFW_KEY_ENTER);
        press(screen, input, GLFW_KEY_ENTER);
        mod("typed").toString().codePoints().forEach(codepoint -> MenuInput.handleCharEvent(input, codepoint));
        input.refreshLogicalSnapshot(); screen.update(input); input.update();
        press(screen, input, GLFW_KEY_ENTER);
        press(screen, input, GLFW_KEY_DOWN);
        press(screen, input, GLFW_KEY_ENTER);
        assertTrue(screen.busy());
        assertEquals(1, work.jobs.size());
        work.runNext(); screen.update(input);
        assertFalse(Files.exists(modRoot()));
        screen.close();
    }

    @Test
    void landingAndReviewTextStayWithinNativeAndWideViewports() throws Exception {
        var work = new QueuedWork();
        var screen = screen(service(), new RecordingHost(), work);
        screen.open();
        for (int width : List.of(320, 426, 640)) assertFits(screen, width);
        screen.drop(List.of(mod("a-long-example-mutator-identifier")));
        work.runNext(); screen.update(new InputHandler());
        for (int width : List.of(320, 426, 640)) assertFits(screen, width);
        screen.close();
    }

    @Test
    void inspectionDetailsKeepFullPendingPathAndReviewAdvertisesDetailsWithoutApplying() throws Exception {
        var work = new QueuedWork();
        var host = new RecordingHost();
        var screen = screen(service(), host, work);
        Path path = mod("pending-source-end-marker");
        screen.drop(List.of(path));
        assertTrue(screen.fullDetails().contains(path.toString()));
        var pendingFont = new BoundsFont();
        screen.render(pendingFont, 640);
        assertTrue(pendingFont.cells.stream().anyMatch(cell -> cell.text.toUpperCase(java.util.Locale.ROOT).contains("DETAILS")),
                "The pending inspection advertises the reader containing its complete source path");
        var input = new InputHandler();
        press(screen, input, GLFW_KEY_F1);
        assertTrue(screen.busy());
        assertTrue(host.installed.isEmpty());
        press(screen, input, GLFW_KEY_ESCAPE);
        work.runNext(); screen.update(input);
        var font = new BoundsFont();
        screen.render(font, 640);
        assertTrue(font.cells.stream().anyMatch(cell -> cell.text.toUpperCase(java.util.Locale.ROOT).contains("DETAILS")),
                "The candidate screen advertises its existing full reader: " + font.cells);
        assertTrue(screen.fullDetails().contains(path.toString()));
        assertTrue(host.installed.isEmpty());
        screen.close();
    }

    @Test
    void sharedEditorLevelOffersPlayNowAddToModsAndRemixWhileCodeModStaysDisabled() throws Exception {
        // 1. Build a real data-only shared editor level JAR (1 level) and a 2-level bundle JAR.
        var s2 = com.openggf.game.GameModuleRegistry.createStockModule(GameId.S2);
        var doc1 = minimalProject("Friend Coast", GameId.S2);
        var doc2 = minimalProject("Friend Canyon", GameId.S2);
        Path dir = Files.createDirectories(directory.resolve("editor-src"));
        var store = new com.openggf.editor.project.EditorProjectStore();
        Path p1 = dir.resolve("a1.ogfproject");
        Path p2 = dir.resolve("a2.ogfproject");
        store.save(p1, doc1);
        store.save(p2, doc2);
        var shareService = new com.openggf.editor.share.LevelShareService();
        Path singleJar = directory.resolve("Friend-Coast.jar");
        var singleShared = shareService.shareLevel(doc1,
                new com.openggf.editor.share.LevelShareService.ShareRequest(
                        "Friend Coast", "Tails", "Speedy beach run", true, singleJar), s2);
        Path bundleJar = directory.resolve("Friend-Bundle.jar");
        shareService.shareBundle(List.of(p1, p2),
                new com.openggf.editor.share.LevelShareService.ShareRequest(
                        "Friend Bundle", "Tails", "Two fast acts", true, bundleJar), s2);

        // Single level: badge "LEVEL", first button "Play now", second "Add to my mods", third "Open copy to remix".
        var svc = service();
        var host = new RecordingHost();
        var work = new QueuedWork();
        var screen = new ContentImportScreen(svc::inspect, svc::installMod, svc::installSharedLevel, host, work);
        screen.drop(List.of(singleJar));
        work.runNext();
        screen.update(new InputHandler());

        var font = new BoundsFont();
        screen.render(font, 398);
        List<String> rendered = font.cells.stream().map(c -> c.text).toList();
        assertTrue(rendered.contains("LEVEL"), "Single shared level must show LEVEL badge: " + rendered);
        assertFalse(rendered.contains("MOD / MUTATOR"), "Shared level must not show MOD / MUTATOR: " + rendered);
        assertTrue(rendered.contains("Play now"), "Shared level must offer Play now: " + rendered);
        assertTrue(rendered.contains("Add to my mods"), "Shared level must offer Add to my mods: " + rendered);
        assertTrue(rendered.contains("Open copy to remix"), "Remixable shared level must offer remix: " + rendered);
        assertFalse(rendered.contains("Install disabled"), "Shared level must not say Install disabled: " + rendered);

        // Pressing Enter on "Play now" installs + enables in modstate.json and calls host.playSharedLevel(...).
        press(screen, new InputHandler(), GLFW_KEY_ENTER);
        work.runNext();
        screen.update(new InputHandler());
        assertEquals(1, host.played.size(), "Play now must invoke playSharedLevel");
        assertEquals(singleShared.info().modId(), host.played.getFirst());
        var stateAfterPlay = new com.openggf.mods.ModStateStore(modRoot()).load().state();
        assertTrue(stateAfterPlay.entries().stream().anyMatch(
                e -> e.id().equals(singleShared.info().modId()) && e.enabled() && !e.trusted()),
                "Play now must enable the data-only shared level without code trust");

        // Bundle: badge "2 LEVELS"; missing game media hides "Play now", warns, and offers "Add to my mods" only.
        host.mediaAvailable = false;
        screen.drop(List.of(bundleJar));
        work.runNext();
        screen.update(new InputHandler());
        var missingFont = new BoundsFont();
        screen.render(missingFont, 398);
        List<String> missingRendered = missingFont.cells.stream().map(c -> c.text).toList();
        assertTrue(missingRendered.contains("2 LEVELS"), "Bundle must show 2 LEVELS badge: " + missingRendered);
        assertFalse(missingRendered.contains("Play now"), "Missing ROM must not offer Play now: " + missingRendered);
        assertTrue(missingRendered.contains("Add to my mods"), "Missing ROM must offer Add to my mods: " + missingRendered);
        assertTrue(missingRendered.stream().anyMatch(t -> t.contains("game file")),
                "Missing ROM must explain why Play now is unavailable: " + missingRendered);

        // Confirming "Add to my mods" installs + enables and stays on menu via sharedLevelAdded.
        press(screen, new InputHandler(), GLFW_KEY_ENTER);
        work.runNext();
        screen.update(new InputHandler());
        assertEquals(1, host.addedOnly.size(), "Add to my mods must invoke sharedLevelAdded");
        assertEquals(1, host.played.size(), "Add to my mods must not launch gameplay");

        // Real compiled code-bearing JAR (outside reserved com.openggf package) that ALSO embeds share-info.json
        // (both with a valid code entrypoint AND a data-only campaign JAR with a rogue .class entry slipped inside):
        // MUST be treated as a regular disabled mod (decided from validated archive contents, never share-info).
        String className = "example.SpoofedCodeMod";
        String classEntry = "example/SpoofedCodeMod.class";
        byte[] classBytes = buildValidGgfModClassBytes("example/SpoofedCodeMod");
        Path spoofedCodeJar = directory.resolve("spoofed-code-entrypoint.jar");
        try (var zis = new java.util.zip.ZipInputStream(Files.newInputStream(singleJar));
             var jos = new JarOutputStream(Files.newOutputStream(spoofedCodeJar))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().equals("META-INF/openggf-mod.yaml")) {
                    jos.putNextEntry(new JarEntry(entry.getName()));
                    String yaml = """
                            formatVersion: 1
                            id: spoofed-code-mod
                            name: Spoofed Code Level
                            version: 1.0.0
                            authors: [Tails]
                            description: Spoofed code mod carrying share-info.
                            engineApiRange: "*"
                            type: patch
                            baseGame: s2
                            entrypoint: %s
                            dependencies: []
                            audioOverrides: {}
                            artOverrides: {}
                            """.formatted(className);
                    jos.write(yaml.getBytes(StandardCharsets.UTF_8));
                    jos.closeEntry();
                } else {
                    jos.putNextEntry(new JarEntry(entry.getName()));
                    jos.write(zis.readAllBytes());
                    jos.closeEntry();
                }
            }
            jos.putNextEntry(new JarEntry(classEntry));
            jos.write(classBytes);
            jos.closeEntry();
        }
        Path rogueClassCampaignJar = directory.resolve("spoofed-rogue-class.jar");
        try (var zis = new java.util.zip.ZipInputStream(Files.newInputStream(singleJar));
             var jos = new JarOutputStream(Files.newOutputStream(rogueClassCampaignJar))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                jos.putNextEntry(new JarEntry(entry.getName()));
                jos.write(zis.readAllBytes());
                jos.closeEntry();
            }
            jos.putNextEntry(new JarEntry(classEntry));
            jos.write(classBytes);
            jos.closeEntry();
        }
        host.mediaAvailable = true;
        try (var spoofedPrepared = svc.inspect(spoofedCodeJar)) {
            assertTrue(spoofedPrepared.modDescriptor().containsCode(),
                    "Code must be detected from archive entries: " + spoofedCodeJar.getFileName());
            assertFalse(spoofedPrepared.isSharedEditorLevel(),
                    "Code-bearing JAR with share-info.json must NEVER be classified as a no-code shared level");
            assertThrows(ContentImportService.ImportException.class,
                    () -> svc.installSharedLevel(spoofedPrepared));
        }
        // A data-only campaign JAR with a rogue .class entry slipped inside must be rejected outright at inspection.
        assertThrows(ContentImportService.ImportException.class, () -> svc.inspect(rogueClassCampaignJar));
        screen.drop(List.of(spoofedCodeJar));
        work.runNext();
        screen.update(new InputHandler());
        var spoofedFont = new BoundsFont();
        screen.render(spoofedFont, 398);
        List<String> spoofedRendered = spoofedFont.cells.stream().map(c -> c.text).toList();
        assertTrue(spoofedRendered.contains("MOD / MUTATOR"), spoofedRendered.toString());
        assertTrue(spoofedRendered.contains("Install disabled"), spoofedRendered.toString());
        assertFalse(spoofedRendered.contains("Play now"), spoofedRendered.toString());

        // Validate that a plain non-editor mod keeps "MOD / MUTATOR" and "Install disabled".
        screen.drop(List.of(mod("plain-non-editor")));
        work.runNext();
        screen.update(new InputHandler());
        var plainFont = new BoundsFont();
        screen.render(plainFont, 398);
        List<String> plainRendered = plainFont.cells.stream().map(c -> c.text).toList();
        assertTrue(plainRendered.contains("MOD / MUTATOR"), plainRendered.toString());
        assertTrue(plainRendered.contains("Install disabled"), plainRendered.toString());
        assertFalse(plainRendered.contains("Play now"), plainRendered.toString());
        screen.close();
    }

    @Test
    void oversizedArchiveAndAudioAreClassifiedByTypedModLimitException() throws Exception {
        var tinyLimits = com.openggf.io.ModInputLimits.loweringBuilder()
                .maxJarBytes(64)
                .build();
        var limitedSvc = new ContentImportService(directory.resolve("limited-mods"), java.util.Set.of(), tinyLimits);
        Path oversizedJar = mod("too-big-jar");
        var jarEx = assertThrows(ContentImportService.ImportException.class, () -> limitedSvc.inspect(oversizedJar));
        assertEquals(ContentImportService.ImportException.Kind.TOO_BIG, jarEx.kind());
        assertInstanceOf(com.openggf.io.ModLimitExceededException.class, jarEx.getCause());

        // Valid WAV whose decoded PCM exceeds tinyLimits.maxAudioTrackPcmBytes() -> AUDIO_TOO_BIG via typed exception!
        var audioLimits = com.openggf.io.ModInputLimits.loweringBuilder()
                .maxAudioTrackPcmBytes(64)
                .build();
        var audioSvc = new ContentImportService(directory.resolve("audio-mods"), java.util.Set.of(), audioLimits);
        Path wavPath = directory.resolve("long.wav");
        int samples = 200;
        var buf = java.nio.ByteBuffer.allocate(44 + samples * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + samples * 2)
                .put("WAVE".getBytes(StandardCharsets.US_ASCII)).put("fmt ".getBytes(StandardCharsets.US_ASCII))
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(22050).putInt(44100)
                .putShort((short) 2).putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(samples * 2);
        Files.write(wavPath, buf.array());
        var audioEx = assertThrows(ContentImportService.ImportException.class, () -> audioSvc.inspect(wavPath));
        assertEquals(ContentImportService.ImportException.Kind.AUDIO_TOO_BIG, audioEx.kind());
        assertInstanceOf(com.openggf.io.ModLimitExceededException.class, audioEx.getCause());
    }

    private static EditorProjectDocument minimalProject(String name, GameId game) {
        var source = new com.openggf.level.AbstractLevel(0x40) {
            {
                patterns = new com.openggf.level.Pattern[]{new com.openggf.level.Pattern(), new com.openggf.level.Pattern()};
                patternCount = 2;
                chunks = new com.openggf.level.Chunk[]{new com.openggf.level.Chunk(), new com.openggf.level.Chunk()};
                chunkCount = 2;
                chunks[0].restoreState(new int[]{0x4000, 0x4000, 0x4000, 0x4000, 0, 0});
                chunks[1].restoreState(new int[]{0x4001, 0x4001, 0x4001, 0x4001, 0, 0});
                blocks = new com.openggf.level.Block[]{new com.openggf.level.Block(8)};
                blockCount = 1;
                int[] st = new int[64];
                for (int y = 4; y < 8; y++) for (int x = 0; x < 8; x++) st[y * 8 + x] = 1;
                blocks[0].restoreState(st);
                solidTiles = new com.openggf.level.SolidTile[]{new com.openggf.level.SolidTile(0, new byte[16], new byte[16], (byte) 0)};
                solidTileCount = 1;
                palettes = new com.openggf.level.Palette[]{new com.openggf.level.Palette(), new com.openggf.level.Palette(),
                        new com.openggf.level.Palette(), new com.openggf.level.Palette()};
                map = new com.openggf.level.Map(2, 4, 2);
                objects = List.of();
                rings = List.of(new com.openggf.level.rings.RingSpawn(96, 48, 0));
                minX = 0; minY = 0; maxX = 511; maxY = 255;
            }
            @Override public int getChunksPerBlockSide() { return 8; }
            @Override public int getBlockPixelSize() { return 128; }
        };
        var meta = new com.openggf.editor.project.EditorProjectMetadata(game, name, 0, 0, "fixture",
                48, 48, 0, 511, 0, 255, new com.openggf.editor.persistence.FullLevelExporter.ExportMusic.Stock(0x81), null);
        return EditorProjectDocument.create(meta, source);
    }

    private ContentImportService service() { return new ContentImportService(modRoot()); }
    private Path modRoot() { return directory.resolve("installed"); }
    private static ContentImportScreen screen(ContentImportService service, RecordingHost host, Executor work) {
        return new ContentImportScreen(service::inspect, service::installMod, host, work);
    }

    private Path mod(String id) throws Exception {
        Path path = directory.resolve(id + ".jar");
        try (var output = new JarOutputStream(Files.newOutputStream(path))) {
            output.putNextEntry(new JarEntry("META-INF/openggf-mod.yaml"));
            output.write(("""
                    formatVersion: 1
                    id: %s
                    name: Example Mutator Package
                    version: 1.0.0
                    authors: [Test Author]
                    description: Import screen test.
                    engineApiRange: "*"
                    type: patch
                    baseGame: s2
                    dependencies: []
                    audioOverrides: {}
                    artOverrides: {}
                    """).formatted(id).getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return path;
    }

    private static void press(ContentImportScreen screen, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS); input.refreshLogicalSnapshot();
        assertTrue(screen.update(input), "an open import screen owns its closing frame");
        input.update(); input.handleKeyEvent(key, GLFW_RELEASE); input.update();
    }

    private static void assertFits(ContentImportScreen screen, int width) {
        var font = new BoundsFont();
        screen.render(font, width);
        assertFalse(font.cells.isEmpty());
        for (var cell : font.cells) {
            assertTrue(cell.x >= 0 && cell.y >= 0, cell.text);
            assertTrue(cell.x + com.openggf.graphics.MenuPixelFont.textWidth(cell.text, cell.scale) <= width, cell.text);
            assertTrue(cell.y + Math.round(10 * cell.scale) <= 224, cell.text);
        }
    }

    private static final class QueuedWork implements Executor {
        final ArrayDeque<Runnable> jobs = new ArrayDeque<>();
        @Override public void execute(Runnable command) { jobs.add(command); }
        void runNext() { jobs.removeFirst().run(); }
    }

    private static final class RecordingHost implements ContentImportScreen.Host {
        final List<Path> installed = new ArrayList<>();
        final List<String> played = new ArrayList<>();
        final List<Path> addedOnly = new ArrayList<>();
        int closed;
        boolean allowMods = true, failCallback, mediaAvailable = true;
        @Override public void openProject(EditorProjectDocument candidate) { fail("Unexpected project import"); }
        @Override public void importLevel(ModLevelDefinition level, GameId game) { fail("Unexpected level import"); }
        @Override public void modInstalled(Path installedPath) {
            installed.add(installedPath);
            if (failCallback) throw new IllegalStateException("Mod manager refresh failed");
        }
        @Override public boolean isGameMediaAvailable(GameId game) { return mediaAvailable; }
        @Override public void playSharedLevel(Path installedPath, String modId, String localKey, GameId game) {
            played.add(modId);
        }
        @Override public void sharedLevelAdded(Path installedPath) {
            addedOnly.add(installedPath);
        }
        @Override public boolean allowedToInstallMods() { return allowMods; }
        @Override public void closed() { closed++; }
    }

    private static byte[] buildValidGgfModClassBytes(String internalName) {
        var objectDesc = java.lang.constant.ClassDesc.of("java.lang.Object");
        var modDesc = java.lang.constant.ClassDesc.of("com.openggf.mods.code.GgfMod");
        var ctxDesc = java.lang.constant.ClassDesc.of("com.openggf.mods.code.ModContext");
        return java.lang.classfile.ClassFile.of().build(java.lang.constant.ClassDesc.ofInternalName(internalName), cb -> {
            cb.withFlags(java.lang.reflect.AccessFlag.PUBLIC, java.lang.reflect.AccessFlag.FINAL);
            cb.withInterfaceSymbols(modDesc);
            cb.withMethodBody("<init>", java.lang.constant.MethodTypeDesc.of(java.lang.constant.ConstantDescs.CD_void),
                    java.lang.reflect.AccessFlag.PUBLIC.mask(), code -> {
                        code.aload(0);
                        code.invokespecial(objectDesc, "<init>",
                                java.lang.constant.MethodTypeDesc.of(java.lang.constant.ConstantDescs.CD_void));
                        code.return_();
                    });
            cb.withMethodBody("register", java.lang.constant.MethodTypeDesc.of(
                            java.lang.constant.ConstantDescs.CD_void, ctxDesc),
                    java.lang.reflect.AccessFlag.PUBLIC.mask(), code -> code.return_());
        });
    }

    private static final class BoundsFont extends PixelFont {
        record Cell(String text, int x, int y, float scale) { }
        final List<Cell> cells = new ArrayList<>();
        @Override public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
            cells.add(new Cell(text, x, y, scale));
        }
    }
}
