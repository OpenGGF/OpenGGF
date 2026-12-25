package com.openggf.isolation;

import com.openggf.control.InputHandler;
import com.openggf.data.RomManager;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.io.ModAssetRoot;
import com.openggf.isolation.catalog.TestSessionCatalogLifecycle;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.CataloguePack;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.StorageLocations;
import com.openggf.tools.modpack.JarPackager;
import com.openggf.tools.modsdk.ProjectScaffolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.isolation.SessionLibrary.Source.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.mockito.Mockito.*;

/** Two independent signed origins, one title menu. No public endpoint or released key is needed. */
@Timeout(30)
class TestOnlineMods {
    @TempDir Path root;
    private final Map<String, String> properties = new HashMap<>();
    private final InputHandler input = new InputHandler();
    private final List<Ink> ink = new ArrayList<>();
    private final AtomicInteger workerStarts = new AtomicInteger();
    private final RomManager roms = mock(RomManager.class);
    private final PlayerPlatform player = mock(PlayerPlatform.class);
    private SessionScreen screen;
    private SessionLibrary library;
    private KeyPair signingKey;
    private Path feed;
    private ModCatalogue.Release release;
    private record Ink(String value, int x, int y) { }

    private final PixelFont font = new PixelFont() {
        @Override public void beginMegaBatch() { }
        @Override public void endMegaBatch() { }
        @Override public int measureWidth(String value, float scale) { return MenuPixelFont.textWidth(value, scale); }
        @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
            assertTrue(x >= 0 && x + measureWidth(value, scale) <= 320, value);
            assertTrue(y >= 0 && y + MenuPixelFont.glyphLineHeight(scale) <= 224, value);
            ink.add(new Ink(value, x, y));
        }
    };

    private void property(String key, String value) {
        properties.put(key, System.getProperty(key));
        System.setProperty(key, value);
    }

    @AfterEach void close() {
        if (screen != null) screen.close();
        properties.forEach((key, value) -> {
            if (value == null) System.clearProperty(key);
            else System.setProperty(key, value);
        });
    }

    private void webZone() throws Exception {
        var resources = new ProjectScaffolder().scaffold(root.resolve("project"), "theme", "example.theme", "music")
                .resolve("src/main/resources");
        Path jar = root.resolve("theme.jar");
        JarPackager.packageDirectory(resources, jar);
        try (var archive = ModAssetRoot.jar(root, jar)) {
            release = CataloguePack.inspect(archive);
        }
        feed = Files.createDirectory(root.resolve("gallery"));
        Files.copy(jar, Files.createDirectory(feed.resolve("packages")).resolve(release.fileName()));
        signingKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        publish(false);
        property(CatalogueClient.URL_PROPERTY, "");
        property(CatalogueClient.DIRECTORY_PROPERTY, feed.toString());
        property(CatalogueClient.KEY_PROPERTY, Base64.getEncoder().encodeToString(signingKey.getPublic().getEncoded()));
    }

    private void publish(boolean withdrawn) throws Exception {
        var index = new ModCatalogue(2, withdrawn ? 2 : 1, Instant.now().plusSeconds(3600).toString(),
                withdrawn ? List.of() : List.of(release), withdrawn ? List.of(release.sha256()) : List.of(),
                withdrawn ? List.of() : List.of(new ModCatalogue.Listing(release.id(), true, "2026-12-01",
                        "New tune", "CC0", List.of())));
        byte[] bytes = index.encode();
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(signingKey.getPrivate());
        signer.update(bytes);
        Files.write(feed.resolve("catalogue.json"), bytes);
        Files.write(feed.resolve("catalogue.sig"), signer.sign());
    }

    private SessionTransport launch() throws IOException {
        workerStarts.incrementAndGet();
        var peer = new TestSessionClient.Pipes();
        SessionClient.start("test-pack-worker", () -> {
            try (var out = peer.out) {
                SessionWire.checkVersion(peer.in);
                out.writeInt(SessionWire.HELLO);
                out.flush();
                SessionWire.expect(peer.in.readUnsignedByte(), SessionWire.CHECK_PACK);
                WorkerPayload.checkPack(peer.in, root.resolve("worker"), false);
                out.writeInt(SessionWire.PACK_CHECKED);
            } catch (IOException rejected) {
                // A failed worker exits without acknowledging the check.
            }
        });
        return peer;
    }

    private void open(TestSessionCatalogLifecycle.Feed market) throws Exception {
        open(market, true);
    }

    private void open(TestSessionCatalogLifecycle.Feed market, boolean hasWorker) throws Exception {
        when(player.storage()).thenReturn(StorageLocations.rootedAt(root));
        when(player.capabilities()).thenReturn(HostCapabilities.DESKTOP);
        if (hasWorker) when(player.sessionLauncher()).thenReturn(this::launch);
        when(player.acceptsExternalPackages()).thenReturn(true);
        when(player.acceptsCreatorCode()).thenReturn(true);
        when(player.allowsCatalogueProperties()).thenReturn(feed != null);
        when(player.catalogSignatures()).thenCallRealMethod();
        library = new SessionLibrary(player, roms, market == null
                ? TestSessionCatalogLifecycle.withoutFeed(root, root.resolve("mods")) : market.catalog());
        screen = new SessionScreen(font, null, player, library);
        screen.setCartridgeAvailability(Map.of("s2", true));
        await("Discover");
    }

    private List<String> render() {
        ink.clear();
        screen.render();
        return ink.stream().map(Ink::value).toList();
    }

    private void await(String label) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        do {
            screen.update(input);
            if (render().contains(label)) {
                screen.update(input); // Release the input gate on new pages.
                return;
            }
            Thread.sleep(3);
        } while (System.nanoTime() < deadline);
        fail("Waiting for " + label + " in " + render());
    }

    private void click(String label) {
        if (label.equals("Discover")) {
            // Installed items can be below the fold in builds with bundled examples.
            for (int page = 0; page < 8 && !render().contains(label); page++) press(GLFW_KEY_LEFT);
        }
        render();
        var point = ink.stream().filter(i -> i.value().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + label + " in " + ink));
        screen.pointer(point.x() + 1, point.y() + 1, false, true, false, 0);
        screen.update(input);
        screen.update(input);
    }

    private void press(int... keys) {
        for (int key : keys) {
            input.handleKeyEvent(key, GLFW_PRESS);
            screen.update(input);
            input.update();
            input.handleKeyEvent(key, GLFW_RELEASE);
            input.update();
            screen.update(input);
        }
    }

    @Test void onlineModsKeepsBothSourcesVisibleWithoutDistributionKeys() throws Exception {
        open(null);
        press(GLFW_KEY_ENTER, GLFW_KEY_ENTER);
        assertTrue(render().containsAll(List.of("WebZone packs", "Marketplace", "No online sources are set up.")));
        click("WebZone packs");
        assertTrue(render().contains("This build has no WebZone feed."));
        click("Marketplace");
        assertTrue(render().contains("This build has no marketplace feed."));
        press(GLFW_KEY_ESCAPE, GLFW_KEY_ESCAPE);
        assertTrue(render().contains("Manage session saves"));
        assertFalse(Files.exists(root.resolve("webzone-packs")));
        assertEquals(0, workerStarts.get());
    }

    @Test void verifiedEmptySourcesStayDistinctFromUnconfiguredAndUnreachableSources() throws Exception {
        webZone();
        publish(true); // The last pack was withdrawn. The index and its history are still valid.
        var market = TestSessionCatalogLifecycle.emptyMenuFeed(root);
        open(market);
        click("Discover");
        click("Online mods");
        assertFalse(render().contains("Not set up"));
        click("WebZone packs");
        await("No packs have been published yet.");
        assertEquals(0, market.requests().get());
        press(GLFW_KEY_ESCAPE);
        click("Marketplace");
        await("No compatible releases are listed.");
        market.disconnect().run();
        click("Refresh catalogue");
        await("Catalogue unavailable or signature invalid.");
        assertFalse(render().contains("Browse saved listings"));
        assertEquals(0, workerStarts.get());
    }

    @Test void packsRemainReadableWithoutAWorkerButCannotStartADownload() throws Exception {
        webZone();
        open(null, false);
        click("Discover");
        click("Online mods");
        click("WebZone packs");
        await("All packs");
        press(GLFW_KEY_ENTER);
        assertTrue(render().contains("Isolated runtime unavailable on this build."));
        assertFalse(render().contains("Install"));
    }

    @Test void backInTheSamePollAsTheDocumentResultStillCancelsTheImport() throws Exception {
        open(null);
        var callbacks = new ArrayList<java.util.function.Consumer<List<Path>>>();
        when(player.pickModFiles(any())).thenAnswer(call -> callbacks.add(call.getArgument(0)));
        click("Import a file");
        callbacks.getFirst().accept(List.of(root.resolve("never-open.jar")));
        press(GLFW_KEY_ESCAPE);
        verify(player).releasePickedFiles();
        assertTrue(render().contains("Import a file"));
        assertFalse(render().contains("never-open.jar"));
    }

    @Test void discPacksAreUnavailableEvenIfThePlayerHasTheDisc() throws Exception {
        webZone();
        release = new ModCatalogue.Release(release.id(), release.version(), release.name(), release.authors(),
                release.description(), "scd", release.engineApiRange(), release.kind(), release.size(), release.sha256());
        publish(false);
        open(null);
        screen.setCartridgeAvailability(Map.of("scd", true));
        click("Discover");
        click("Online mods");
        click("WebZone packs");
        await("All packs");
        press(GLFW_KEY_ENTER);
        assertFalse(render().contains("Install"));
        assertThrows(IOException.class, () -> library.list().webZone().install(release, null));
        assertEquals(0, workerStarts.get());
    }

    @Test void marketplaceOpensOnlyOnRequestAndOffersTrialsWithoutGrantingAccess() throws Exception {
        var market = TestSessionCatalogLifecycle.menuFeed(root, "theme");
        Files.writeString(Files.createDirectory(root.resolve("mods")).resolve("local.jar"), "opaque");
        open(market);
        press(GLFW_KEY_UP); // The local file follows any bundled items.
        click("local.jar");
        click("Add to group");
        click("Discover");
        click("Online mods");
        assertEquals(0, market.requests().get());
        click("Marketplace");
        await("Race to the summit.");
        assertTrue(render().containsAll(List.of("Hill Climb", "Includes code", "Available")));
        press(GLFW_KEY_ENTER, GLFW_KEY_ENTER);
        assertTrue(render().containsAll(List.of("Install", "Try once")));
        press(GLFW_KEY_ESCAPE);
        assertTrue(render().contains("Options"), "Back returns to the signed details");
        click("Options");
        click("Try once");
        assertTrue(render().containsAll(List.of("Choose games", "S2", "No game")));
        click("No game");
        assertTrue(render().containsAll(List.of("Trial. Saves will be discarded.", "Open game menu")));
        assertEquals(2, market.requests().get(), "metadata and its redirect only");
        assertEquals(0, workerStarts.get());
        verify(roms, never()).openLogicalRom(any());
        press(GLFW_KEY_ESCAPE, GLFW_KEY_ESCAPE);
        assertTrue(render().contains("Play selected group"), "browsing must preserve the current group");
        market.disconnect().run();
        click("Discover");
        click("Online mods");
        click("Marketplace");
        await("Browse saved listings");
        click("Browse saved listings");
        assertTrue(render().contains("Race to the summit."));
    }

    private static DataInputStream gameRequest(ByteArrayOutputStream bytes) throws IOException {
        var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(SessionWire.START_GAME, input.readUnsignedByte());
        return input;
    }

    @Test void workerRequiresTheExactDataOnlyListingEvenForAlreadyPinnedBytes() throws Exception {
        webZone();
        var changed = new ModCatalogue.Release(release.id(), release.version(), "Another pack", release.authors(),
                release.description(), release.baseGame(), release.engineApiRange(), release.kind(),
                release.size(), release.sha256());
        Path file = root.resolve("theme.jar");
        assertThrows(IOException.class, () -> DataPackCheck.verify(this::launch, file, changed));
        var invalid = SessionPlan.Artifact.dataPack(changed, () -> Files.newInputStream(file));
        var wire = new ByteArrayOutputStream();
        SessionWire.start(new DataOutputStream(wire), new SessionPlan(List.of(invalid), List.of(), true),
                new byte[0], SessionSettings.DEFAULT);
        for (boolean files : new boolean[]{true, false}) {
            assertThrows(IOException.class, () -> WorkerPayload.read(
                    gameRequest(wire), root.resolve("worker"), files));
        }
        var loose = new ByteArrayOutputStream();
        SessionPlan.Artifact.local(file).send(new DataOutputStream(loose));
        assertThrows(IOException.class, () -> WorkerPayload.checkPack(
                new DataInputStream(new ByteArrayInputStream(loose.toByteArray())), root.resolve("worker"), false));
    }

    @Test void sameIdInstallsRemainIndependentAndWithdrawalsInvalidateSelectedPacks() throws Exception {
        webZone();
        var market = TestSessionCatalogLifecycle.menuFeed(root, release.id());
        open(market);
        click("Discover");
        click("Online mods");
        assertFalse(Files.exists(root.resolve("webzone-packs")));
        click("WebZone packs");
        await("All packs");
        press(GLFW_KEY_ENTER);
        click("Install");
        assertTrue(render().contains("Cancel"));
        assertEquals(0, workerStarts.get());
        press(GLFW_KEY_RIGHT, GLFW_KEY_ENTER);
        await("Installed");
        assertEquals(1, workerStarts.get());
        assertEquals(0, market.requests().get());
        press(GLFW_KEY_ENTER);
        assertTrue(render().containsAll(List.of("Try once", "Play", "Uninstall")));
        press(GLFW_KEY_ESCAPE);
        click("Discover");
        click("Online mods");
        click("Marketplace");
        await("Hill Climb");
        press(GLFW_KEY_ENTER, GLFW_KEY_ENTER);
        click("Install");
        await("Installed");
        assertEquals(4, market.requests().get());
        assertEquals(1, workerStarts.get(), "the player treats marketplace packages as opaque bytes");
        var items = library.list().items();
        var pack = items.stream().filter(item -> item.origin() == WEBZONE).findFirst().orElseThrow();
        var installed = items.stream().filter(item -> item.origin() == INSTALLED).findFirst().orElseThrow();
        assertEquals(pack.id(), installed.id());
        assertNotEquals(pack.label(), installed.label());
        var plan = library.prepare(List.of(pack), List.of(), true, false);
        assertEquals(release, plan.artifacts().getFirst().dataPack());
        var wire = new ByteArrayOutputStream();
        SessionWire.start(new DataOutputStream(wire), plan, new byte[0], SessionSettings.DEFAULT);
        for (boolean files : new boolean[]{true, false}) {
            try (var payload = WorkerPayload.read(gameRequest(wire),
                    root.resolve("worker"), files)) {
                assertEquals(release.id(), payload.mods().getFirst().manifest().id());
                assertFalse(payload.mods().getFirst().containsCode());
            }
        }
        var picked = SessionLibrary.local(root.resolve("theme.jar"), PICKED);
        var beforePairing = library.prepare(List.of(picked), List.of(), true, true);
        var pendingLaunch = library.launcher(beforePairing);
        publish(true);
        click("Discover");
        click("Online mods");
        click("WebZone packs");
        await("Manage session saves");
        assertFalse(render().contains(release.name()));
        assertThrows(IOException.class, () -> library.prepare(List.of(pack), List.of(), true, false));
        assertThrows(IOException.class, () -> plan.artifacts().getFirst().source().open());
        assertThrows(IOException.class, pendingLaunch::launch, "withdrawn during pairing");
        assertThrows(IOException.class, () -> library.prepare(List.of(picked), List.of(), true, true));
        assertThrows(IOException.class, () -> library.install(picked));
        when(player.allowsCatalogueProperties()).thenReturn(false);
        assertNull(library.list().webZone());
        assertThrows(IOException.class, () -> library.prepare(List.of(picked), List.of(), true, true));
        assertThrows(IOException.class, () -> library.install(picked));
        assertNull(library.prepare(List.of(installed), List.of(), true, false).artifacts().getFirst().dataPack());
        assertFalse(Files.exists(root.resolve("mods/modstate.json")));
        assertEquals(1, workerStarts.get());
    }
}
