package com.openggf.isolation;

import com.openggf.ContentImportScreen;
import com.openggf.ContentImportService;
import com.openggf.ContentImportService.ImportException;
import com.openggf.ContentImportService.SharedInstallStatus;
import com.openggf.audio.AudioManager;
import com.openggf.control.InputHandler;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomManager;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMetadata;
import com.openggf.editor.project.EditorProjectStore;
import com.openggf.editor.project.TestEditorProjects;
import com.openggf.editor.share.LevelShareService;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.code.ModExecutionHost.Role;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.StorageLocations;
import com.openggf.tests.RomTestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;
import static org.mockito.Mockito.*;

/** Levels from other people in the player's own build, which may not open such a file itself. */
@Timeout(60)
class TestSharedLevels {
    @TempDir Path root;
    private final PlayerPlatform player = mock(PlayerPlatform.class);
    private final RomManager roms = mock(RomManager.class);
    private boolean files = true, sandbox = true, installed = true;

    /** The player's build, with the worker's own reading of a level on a thread. */
    private SharedLevels levels() {
        when(player.modRole()).thenReturn(Role.PLAYER);
        when(player.acceptsExternalPackages()).thenReturn(true);
        when(player.storage()).thenReturn(StorageLocations.rootedAt(root));
        when(player.capabilities()).thenReturn(HostCapabilities.DESKTOP);
        when(player.catalogSignatures()).thenCallRealMethod();
        when(player.sessionLauncher()).thenAnswer(call -> installed ? (SessionLauncher) this::launch : null);
        when(roms.isLogicalRomAvailable(RomIdentity.S2)).thenReturn(true);
        var levels = SharedLevels.forPlayer(player, roms);
        assertNotNull(levels);
        return levels;
    }

    private SessionTransport launch() throws IOException {
        var peer = new TestSessionClient.Pipes();
        SessionClient.start("test-level-worker", () -> {
            try (var out = peer.out) {
                if (!sandbox) return;
                SessionWire.checkVersion(peer.in);
                out.writeInt(SessionWire.HELLO);
                out.flush();
                int request = peer.in.readUnsignedByte();
                if (request == SessionWire.READ_LEVEL) {
                    WorkerPayload.readLevel(peer.in, out, root.resolve("worker"), files);
                    return;
                }
                // One frame of the game, and then the level is over.
                SessionWire.expect(request, SessionWire.START_GAME);
                WorkerPayload.read(peer.in, root.resolve("worker"), files).close();
                out.writeInt(SessionWire.READY);
                out.flush();
                peer.frame(0);
                assertEquals(SessionWire.STEP, peer.in.readUnsignedByte());
                int step = peer.in.readInt();
                SessionInput.read(peer.in);
                var over = new SessionWire.Picture();
                over.controls = SessionWire.Controls.OVER;
                over.write(out, step);
                peer.in.read();
            } catch (IOException refused) {
                // The player hears nothing more from a worker that failed.
            }
        });
        return peer;
    }

    private static EditorProjectDocument project(String name, int startX) {
        var source = new TestEditorProjects.Fixture(GameId.S2);
        source.getPalette(1).getColor(8).fromSegaFormat(0xc00); // Exports take native colours only.
        return EditorProjectDocument.blank(new EditorProjectMetadata(GameId.S2, name, 0, 0, "fixture", startX, 48,
                0, 511, 0, 511, new FullLevelExporter.ExportMusic.Stock(0x81), null), source, 4, 4);
    }

    private Path share(String file, int startX) throws IOException {
        Path jar = root.resolve(file);
        new LevelShareService().shareLevel(project("Friend Coast", startX), new LevelShareService.ShareRequest(
                "Friend Coast", "Tails", "Speedy beach run", true, jar), GameModuleRegistry.createStockModule(GameId.S2));
        return jar;
    }

    private Path otherMod() throws IOException {
        Path jar = root.resolve("other.jar");
        try (var out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new JarEntry("META-INF/openggf-mod.yaml"));
            out.write("""
                    formatVersion: 1
                    id: other
                    name: Other
                    version: 1.0.0
                    authors: [Test]
                    description: Not a level.
                    engineApiRange: "*"
                    type: patch
                    baseGame: s2
                    dependencies: []
                    audioOverrides: {}
                    artOverrides: {}
                    """.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return jar;
    }

    private List<String> kept() throws IOException {
        Path imports = root.resolve("isolated-imports");
        if (!Files.exists(imports)) return List.of();
        try (var names = Files.list(imports)) { return names.map(file -> file.getFileName().toString()).sorted().toList(); }
    }

    @ParameterizedTest @ValueSource(booleans = {true, false})
    void aLevelIsReadByAWorkerAndKeptOnceInTheLibrary(boolean privateFiles) throws Exception {
        files = privateFiles;
        var levels = levels();
        Path first = share("one.jar", 48), second = share("two.jar", 64);
        var found = levels.inspect(first);
        assertEquals(SharedInstallStatus.NEW, found.status());
        var card = found.card();
        assertEquals(List.of("Friend Coast", "Tails", "Speedy beach run", GameId.S2, 1, true),
                List.of(card.title(), card.author(), card.description(), card.game(), card.levels(), card.remix()));
        assertNotNull(card.cover());

        Path added = levels.add(first, card);
        assertEquals(SharedInstallStatus.SAME_BYTES, levels.inspect(first).status());
        var newer = levels.inspect(second);
        assertEquals(SharedInstallStatus.UPDATE_AVAILABLE, newer.status());
        added = levels.add(second, newer.card());
        assertEquals(List.of(added.getFileName().toString(), added.getFileName() + ".level"), kept(), "the older version is gone");
        assertThrows(IOException.class, () -> levels.add(first, newer.card()), "a file that changed since it was read");

        try (var library = new SessionLibrary(player, roms)) {
            var entry = library.list().items().stream().filter(item -> item.level() != null).findFirst().orElseThrow();
            assertEquals("Friend Coast", entry.label());
            library.uninstall(entry);
        }
        assertEquals(List.of(), kept());
    }

    @Test void otherFilesAreToldApartFromLevelsAndFromASystemWithoutAWorker() throws Exception {
        var levels = levels();
        Path mod = otherMod(), broken = Files.writeString(root.resolve("broken.jar"), "not an archive"), level = share("one.jar", 48);
        assertNull(levels.inspect(mod).card());
        assertEquals(ImportException.Kind.DAMAGED_ARCHIVE,
                assertThrows(ImportException.class, () -> levels.inspect(broken)).kind());
        sandbox = false;
        assertThrows(SharedLevels.Unavailable.class, () -> levels.inspect(level), "the system refused the worker");
        installed = false;
        assertFalse(levels.available());
        assertThrows(SharedLevels.Unavailable.class, () -> levels.inspect(level), "the build has none");
    }

    @Test void onlyThePlayersOwnBuildReadsLevelsThisWay() {
        levels();
        when(player.modRole()).thenReturn(Role.AUTHORING);
        assertNull(SharedLevels.forPlayer(player, roms));
    }

    // ------------------------------------------------------------------ the page

    private final class Host implements ContentImportScreen.Host {
        final List<String> done = new ArrayList<>();
        EditorProjectDocument opened;
        boolean rom = true;
        @Override public void openProject(EditorProjectDocument candidate) { opened = candidate; }
        @Override public void importLevel(ModLevelDefinition level, GameId game) { fail("Not a level export"); }
        @Override public void modInstalled(Path file) { fail("This process must not install mods"); }
        @Override public void playSharedLevel(Path file, String id, String key, GameId game) { fail("This process must not run mods"); }
        @Override public boolean isGameMediaAvailable(GameId game) { return rom; }
        @Override public void sharedLevelAdded(Path file) { done.add("added " + file.getParent().getFileName()); }
        @Override public void openMod(Path file) { done.add("mod " + file.getFileName()); }
        @Override public void playIsolated(Path file, SharedLevelCard card) {
            done.add("play " + card.title() + " from " + file.getParent().getFileName());
        }
    }

    private final Host host = new Host();
    private final InputHandler input = new InputHandler();
    private ContentImportScreen page;

    private void open(SharedLevels levels) {
        page = new ContentImportScreen(new ContentImportService(root.resolve("mods"), Set::of, ModInputLimits.production(), levels), host);
    }

    private void settle() throws InterruptedException { until(() -> !page.busy()); }

    private void until(BooleanSupplier ready) throws InterruptedException {
        for (long end = System.nanoTime() + 20_000_000_000L; !ready.getAsBoolean(); Thread.sleep(2)) {
            assertTrue(System.nanoTime() < end);
            page.update(input);
        }
    }

    private void press(int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        page.update(input);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
        input.refreshLogicalSnapshot();
    }

    private String shown() {
        var text = new StringBuilder();
        page.render(new PixelFont() {
            @Override public int measureWidth(String value, float scale) { return MenuPixelFont.textWidth(value, scale); }
            @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
                assertTrue(x >= 0 && x + measureWidth(value, scale) <= 426 && y >= 0, value);
                text.append(value).append('\n');
            }
        }, 426);
        return text.toString();
    }

    @Test void aDroppedLevelIsPlayedOrAddedWithoutBeingOpenedHere() throws Exception {
        open(levels());
        Path level = share("one.jar", 48);
        page.drop(List.of(level));
        settle();
        assertTrue(shown().contains("A level for you to play") && shown().contains("Play now"), shown());
        press(GLFW_KEY_ENTER);
        settle();
        assertEquals(List.of("play Friend Coast from isolated-imports"), host.done);

        page.drop(List.of(share("two.jar", 64)));
        settle();
        press(GLFW_KEY_DOWN);
        press(GLFW_KEY_ENTER);
        settle();
        assertEquals("added isolated-imports", host.done.getLast());
        assertEquals(2, kept().size());
        assertFalse(Files.exists(root.resolve("mods")), "nothing reaches the mods that this process would load");

        host.rom = false;
        page.drop(List.of(level));
        settle();
        assertTrue(!shown().contains("and play") && page.isOpen(), shown());
        host.rom = true;
        until(() -> shown().contains("Update and play")); // The page looks again for the ROM.
        page.close();
        page.drop(List.of(otherMod()));
        settle();
        assertEquals("mod other.jar", host.done.getLast());
        assertFalse(page.isOpen());
    }

    @Test void theEditorPlaysAFinishedFileWithoutKeepingItAndAddsItOnRequest() throws Exception {
        open(levels());
        Path level = share("one.jar", 48);
        page.openShared(level, true);
        settle();
        assertEquals(List.of("play Friend Coast from " + root.getFileName()), host.done);
        assertEquals(List.of(), kept());
        page.openShared(level, false);
        until(() -> host.done.size() == 2);
        assertEquals("added isolated-imports", host.done.getLast());
        host.rom = false;
        page.openShared(level, true);
        settle();
        assertEquals(2, host.done.size());
        assertTrue(page.isOpen() && shown().contains("A level for you to play"), "the page says what is missing");
        page.close();
    }

    @Test void aSystemWithoutAWorkerSaysSoAndStillOpensACopyInTheEditor() throws Exception {
        installed = false;
        open(levels());
        page.drop(List.of(share("one.jar", 48)));
        settle();
        String text = shown();
        assertTrue(text.contains("Edit a copy") && !text.contains("Play now") && !text.contains("Add to my mods"), text);
        assertTrue(text.contains(UiMessages.text("share.import.no_isolation")), text);
        press(GLFW_KEY_ENTER);
        assertNotNull(host.opened);
        assertEquals(List.of(), host.done);
    }

    @Test void aModInAZipIsRefusedInWordsThatHelp() throws Exception {
        open(levels());
        Path zip = root.resolve("mod.zip");
        Files.copy(otherMod(), zip);
        page.drop(List.of(zip));
        settle();
        assertEquals(UiMessages.text("share.error.import_zipped_mod"), page.error());
    }

    // ------------------------------------------------------------------ the game

    @Test void theGameClosesItsPageWhenTheLevelIsOverAndSaysWhenItNeverStarted() throws Exception {
        var levels = levels();
        Path level = share("one.jar", 48);
        var card = levels.inspect(level).card();
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(rom != null, "A session takes genuine cartridges only");
        when(roms.openLogicalRom(RomIdentity.S2)).thenAnswer(call -> new RomByteReader(Files.readAllBytes(rom.toPath())));
        when(player.openPcmDevice(true)).thenThrow(new IllegalStateException("No sound here"));
        var window = PlatformRuntime.window();
        PlatformRuntime.attachWindow(mock(HostWindow.class));
        var audio = mock(AudioManager.class);
        try {
            for (boolean works : new boolean[]{true, false}) {
                sandbox = works;
                var font = new Text();
                try (var library = new SessionLibrary(player, roms)) {
                    var screen = new SessionScreen(font, audio, player, library, level, card);
                    for (long end = System.nanoTime() + 20_000_000_000L; !screen.consumeCloseRequested(); Thread.sleep(2)) {
                        screen.update(input);
                        font.lines.clear();
                        if (!screen.playing()) screen.render();
                        if (!works && font.lines.stream().anyMatch(line -> UiMessages.text("share.import.no_isolation").startsWith(line.substring(0, Math.min(20, line.length())))))
                            break;
                        assertTrue(System.nanoTime() < end, works + ": " + font.lines);
                    }
                    screen.close();
                }
            }
        } finally { PlatformRuntime.attachWindow(window); }
        verify(audio, times(2)).pause();
        verify(audio, times(2)).resume();
    }

    private static final class Text extends PixelFont {
        final List<String> lines = new ArrayList<>();
        @Override public void beginMegaBatch() { }
        @Override public void endMegaBatch() { }
        @Override public int measureWidth(String value, float scale) { return MenuPixelFont.textWidth(value, scale); }
        @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
            if (!value.isBlank()) lines.add(value);
        }
    }

    @Test void aBundleSaysHowManyLevelsItHas() throws Exception {
        var store = new EditorProjectStore();
        Path one = root.resolve("a.ogfproject"), two = root.resolve("b.ogfproject"), jar = root.resolve("bundle.jar");
        store.save(one, project("One", 48));
        store.save(two, project("Two", 48));
        new LevelShareService().shareBundle(List.of(one, two), new LevelShareService.ShareRequest(
                "Two Acts", "Tails", "", false, jar), GameModuleRegistry.createStockModule(GameId.S2));
        var card = levels().inspect(jar).card();
        assertEquals(Map.entry(2, false), Map.entry(card.levels(), card.remix()));
    }
}
