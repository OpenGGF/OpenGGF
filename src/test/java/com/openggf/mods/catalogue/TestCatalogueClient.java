package com.openggf.mods.catalogue;

import com.openggf.ExternalContentMode;
import com.openggf.ExternalContentPolicy;
import com.openggf.ModManagerScreenHost;
import com.openggf.game.session.PatternWindowState;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.ModSubsystem;
import com.openggf.StockMusicDomains;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.mods.InvalidModEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.catalogue.ModCatalogue.Listing;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tools.modsdk.JarPackager;
import com.openggf.tools.modsdk.ProjectScaffolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestCatalogueClient {
    @TempDir Path temp;
    private final Map<String, byte[]> objects = new HashMap<>();
    private final List<String> requests = new ArrayList<>();
    private final Instant now = Instant.parse("2026-12-01T00:00:00Z");
    private KeyPair key;
    private Path mods;
    private Path state;
    private Path resources;
    private CatalogueClient client;
    private Release first;
    private final CatalogueSource source = (name, limit) -> {
        requests.add(name);
        if (!objects.containsKey(name)) throw new IOException("Offline");
        return new ByteArrayInputStream(objects.get(name));
    };

    @BeforeEach void setUp() throws Exception {
        key = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        mods = temp.resolve("mods");
        state = mods.resolve(".catalogue");
        resources = new ProjectScaffolder().scaffold(temp.resolve("project"), "theme", "example.theme", "music")
                .resolve("src/main/resources");
        first = pack(1);
        publish(1, first, List.of(), List.of());
        client = client(now, source, Set.of(), true);
    }

    private CatalogueClient client(Instant clock, CatalogueSource transport, Set<String> reserved, boolean manual) {
        return new CatalogueClient(state, transport, new CatalogueVerifier(key.getPublic(), state),
                Clock.fixed(clock, ZoneOffset.UTC), reserved, manual);
    }

    private Release pack(int version) throws IOException {
        Path manifest = resources.resolve(DefaultModRepositoryScanner.MANIFEST_PATH);
        Files.writeString(manifest, Files.readString(manifest).replaceFirst("version: [0-9]+\\.0\\.0", "version: " + version + ".0.0"));
        Path jar = temp.resolve("theme-" + version + ".jar");
        JarPackager.packageDirectory(resources, jar);
        try (var assets = ModAssetRoot.jar(temp, jar)) {
            Release release = CataloguePack.inspect(assets);
            objects.put("packages/" + release.fileName(), Files.readAllBytes(jar));
            return release;
        }
    }

    private void publish(int revision, Release release, List<String> withdrawn, List<Screenshot> previews) throws Exception {
        var index = new ModCatalogue(2, revision, now.plusSeconds(3600).toString(),
                release == null ? List.of() : List.of(release), withdrawn,
                release == null ? List.of() : List.of(new Listing(release.id(), true, "2026-12-01", "New tune", "CC0", previews)));
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(key.getPrivate());
        byte[] bytes = index.encode();
        signer.update(bytes);
        objects.put("catalogue.json", bytes);
        objects.put("catalogue.sig", signer.sign());
    }

    @Test void evenASignedGalleryCannotInstallJavaOrNativeCode() throws Exception {
        int revision = 1;
        for (String extra : List.of("Hidden.class", "library.dll", "library.so", "library.dylib", "nested.jar")) {
            // The authoring tool already refuses these entries. Test the player independently.
            Path jar = Files.copy(temp.resolve("theme-1.jar"), temp.resolve("extra-" + extra + ".jar"));
            try (var archive = java.nio.file.FileSystems.newFileSystem(jar)) {
                Files.write(archive.getPath(extra), new byte[] {1});
            }
            byte[] bytes = Files.readAllBytes(jar);
            var listing = new Release(first.id(), first.version(), first.name(), first.authors(),
                    first.description(), first.baseGame(), first.engineApiRange(), first.kind(),
                    bytes.length, CatalogueFiles.sha256(bytes));
            objects.put("packages/" + listing.fileName(), bytes);
            publish(++revision, listing, List.of(), List.of());
            assertEquals(listing, client.refresh().index().releases().getFirst());
            var error = assertThrows(IOException.class, () -> client.install(listing, null));
            assertTrue(error.getMessage().contains(extra), error::getMessage);
            assertTrue(client.scanInstalled().isEmpty());
        }
        publish(++revision, first, List.of(), List.of());
        client.refresh();
        client.install(first, null);
        assertInstanceOf(ModDescriptor.class, client.scanInstalled().getFirst());
    }

    @Test void onlyDiscoveryContactsTheSourceAndTheCacheIsBoundedAndUntrusted() throws Exception {
        var pixels = PixelImage.blank(20, 16);
        pixels.setRGB(2, 3, 0xff123456);
        byte[] png = PngCodec.encode(pixels);
        var shot = new Screenshot(CatalogueFiles.sha256(png), png.length, 20, 16);
        String path = "previews/" + shot.fileName();
        publish(2, first, List.of(), List.of(shot));
        objects.put(path, png);
        assertTrue(client.scanInstalled().isEmpty());
        assertTrue(requests.isEmpty());
        assertFalse(Files.exists(mods));
        var remote = client.refresh();
        assertFalse(remote.offline());
        assertEquals(128, remote.limitMiB());
        assertEquals(List.of("catalogue.json", "catalogue.sig"), requests);
        assertEquals(0xff123456, client.preview(shot, false).getRGB(2, 3));
        assertEquals(png.length, client.shelf(true).previewBytes());
        assertEquals(0xff123456, client.preview(shot, true).getRGB(2, 3));
        assertEquals(3, requests.size());
        Path file = state.resolve(path);
        Files.write(file, new byte[png.length]);
        assertThrows(IOException.class, () -> client.preview(shot, true));
        assertEquals(0xff123456, client.preview(shot, false).getRGB(2, 3));
        assertEquals(4, requests.size());
        Path other = Files.write(file.resolveSibling("private.txt"), new byte[] {1});
        client.resizePreviews(0);
        assertTrue(Files.exists(other));
        assertFalse(Files.exists(file));
        client.preview(shot, false);
        assertFalse(Files.exists(file));
        client.clearPreviews();
        objects.clear();
        var late = client(now.plusSeconds(3600), source, Set.of(), true);
        var offline = late.refresh();
        assertTrue(offline.expired());
        assertTrue(offline.offline());
        assertEquals(remote.index(), offline.index());
        assertThrows(IOException.class, () -> late.install(first, null));
        assertFalse(requests.contains("packages/" + first.fileName()));
        Files.write(state.resolve("last-accepted"), new byte[100]);
        assertThrows(IOException.class, late::refresh);
    }

    @Test void previewBudgetEvictsTheLeastRecentlyViewedImageAndNeverTheInstalledPack() throws Exception {
        // Two previews fit under 1 MiB. A third requires eviction regardless of filesystem timestamp resolution.
        var random = new java.util.Random(42);
        var shots = new ArrayList<Screenshot>();
        for (int i = 0; i < 3; i++) {
            var image = new PixelImage(368, 324, random.ints(368 * 324).toArray());
            byte[] png = PngCodec.encode(image);
            var shot = new Screenshot(CatalogueFiles.sha256(png), png.length, image.getWidth(), image.getHeight());
            shots.add(shot);
            objects.put("previews/" + shot.fileName(), png);
        }
        assertTrue(shots.stream().mapToInt(Screenshot::size).sum() > 1 << 20);
        publish(2, first, List.of(), shots);
        client.refresh();
        client.install(first, null);
        client.resizePreviews(1);
        for (int i = 0; i < 2; i++) {
            client.preview(shots.get(i), false);
            Files.setLastModifiedTime(state.resolve("previews").resolve(shots.get(i).fileName()),
                    FileTime.fromMillis((i + 1) * 10_000L));
        }
        client.preview(shots.getFirst(), true);
        client.preview(shots.getLast(), false);
        assertThrows(IOException.class, () -> client.preview(shots.get(1), true));
        client.preview(shots.getFirst(), true);
        client.preview(shots.getLast(), true);
        assertEquals(shots.getFirst().size() + shots.getLast().size(), client.shelf(true).previewBytes());
        assertInstanceOf(ModDescriptor.class, client.scanInstalled().getFirst());
    }

    @Test void installsDisabledAndRetainsOnlyOneValidatedRollbackAcrossUpdates() throws Exception {
        client.refresh();
        var settings = new ModStateStore(mods);
        settings.save(new ModState(1, List.of(new ModState.Entry("theme", true, 0, true, first.sha256()),
                new ModState.Entry("unrelated", true, 1))));
        client.install(first, null);
        assertEquals(List.of(new ModState.Entry("theme", false, 0), new ModState.Entry("unrelated", true, 1)),
                settings.load().state().entries());
        assertTrue(new DefaultModRepositoryScanner().scan(mods).isEmpty());
        assertEquals(first.sha256(), assertInstanceOf(ModDescriptor.class, client.scanInstalled().getFirst()).sha256());
        assertThrows(IOException.class, () -> client.install(first, null));
        Release second = pack(2);
        publish(2, second, List.of(), List.of());
        assertTrue(client.refresh().installed().get("theme").updateAvailable(second));
        var correct = objects.put("packages/" + second.fileName(), new byte[(int) second.size()]);
        assertThrows(IOException.class, () -> client.install(second, first));
        assertEquals(first, client.shelf(false).installed().get("theme").current());
        objects.put("packages/" + second.fileName(), correct);
        client.install(second, first);
        Release third = pack(3);
        publish(3, third, List.of(), List.of());
        client.refresh();
        assertThrows(IOException.class, () -> client.install(third, first));
        client.install(third, second);
        assertFalse(Files.exists(state.resolve(first.fileName())));
        assertEquals(second.size() + third.size(), client.shelf(false).packageBytes());
        assertThrows(IOException.class, () -> client.remove(first));
        objects.clear();
        client.rollback(third, second);
        assertEquals(second, client.shelf(true).installed().get("theme").current());
        assertFalse(Files.exists(state.resolve(third.fileName())));
        Path save = Files.writeString(mods.resolve("save.dat"), "private");
        client.remove(second);
        assertTrue(client.scanInstalled().isEmpty());
        assertEquals("private", Files.readString(save));
        assertEquals(3, client.shelf(true).index().revision());
        assertEquals(0, client.shelf(true).packageBytes());
        try (var files = Files.list(state)) {
            assertTrue(files.noneMatch(p -> p.toString().matches(".*\\.(jar|receipt|tmp)")));
        }
    }

    @Test void withdrawalDuringTransferWinsAndReceiptOrPayloadTamperingBlocksBoot() throws Exception {
        client.refresh();
        var changing = client(now, (name, limit) -> {
            client.refresh();
            return source.open(name, limit);
        }, Set.of(), true);
        publish(2, null, List.of(first.sha256()), List.of());
        assertThrows(IOException.class, () -> changing.install(first, null));
        assertTrue(client.scanInstalled().isEmpty());
        Release second = pack(2);
        publish(3, second, List.of(first.sha256()), List.of());
        client.refresh();
        client.install(second, null);
        Path payload = state.resolve(second.fileName());
        Files.write(payload, new byte[(int) second.size()]);
        assertInstanceOf(InvalidModEntry.class, client.scanInstalled().getFirst());
        Files.write(payload, objects.get("packages/" + second.fileName()));
        try (var files = Files.list(state)) {
            Path proof = files.filter(file -> file.toString().endsWith(".receipt")).findFirst().orElseThrow();
            Files.write(proof, new byte[70]);
        }
        assertInstanceOf(InvalidModEntry.class, client.scanInstalled().getFirst());
    }

    @Test void updatePastAWithdrawnVersionKeepsTheLastEligibleRollback() throws Exception {
        client.refresh();
        client.install(first, null);
        Release second = pack(2);
        publish(2, second, List.of(), List.of());
        client.refresh();
        client.install(second, first);
        Release third = pack(3);
        publish(3, third, List.of(second.sha256()), List.of());
        client.refresh();
        client.install(third, second);

        assertEquals(first, client.shelf(true).installed().get("theme").previous());
        assertFalse(Files.exists(state.resolve(second.fileName())));
        client.rollback(third, first);
        assertEquals(first.sha256(), assertInstanceOf(ModDescriptor.class, client.scanInstalled().getFirst()).sha256());
    }

    @Test void withdrawalBlocksActivationAndRestoringAnOlderPackageButAllowsRemoval() throws Exception {
        client.refresh();
        client.install(first, null);
        Release second = pack(2);
        publish(2, second, List.of(), List.of());
        client.refresh();
        client.install(second, first);
        publish(3, null, List.of(first.sha256(), second.sha256()), List.of());
        var result = client.refresh();
        assertTrue(result.withdrawn(result.installed().get("theme").current()));
        assertInstanceOf(InvalidModEntry.class, client.scanInstalled().getFirst());
        assertThrows(IOException.class, () -> client.rollback(second, first));
        client.remove(second);
        assertTrue(client.scanInstalled().isEmpty());
    }

    @Test void aManualCopyBlocksRollbackButCanNeverBeRemovedOrDisabledByDiscover() throws Exception {
        client.refresh();
        client.install(first, null);
        Release second = pack(2);
        publish(2, second, List.of(), List.of());
        client.refresh();
        client.install(second, first);
        assertTrue(client.owns(assertInstanceOf(ModDescriptor.class, client.scanInstalled().getFirst())));
        Path manual = Files.copy(temp.resolve("theme-2.jar"), mods.resolve("mine.jar"));
        assertFalse(client.owns(assertInstanceOf(ModDescriptor.class,
                new DefaultModRepositoryScanner().scan(mods).getFirst())));
        var settings = new ModStateStore(mods);
        var saved = new ModState(1, List.of(new ModState.Entry("theme", true, 0)));
        settings.save(saved);
        assertThrows(IOException.class, () -> client.rollback(second, first));
        client = client(now, source, Set.of("theme"), true);
        assertInstanceOf(InvalidModEntry.class, client.scanInstalled().getFirst());
        var menu = new Menu();
        menu.open(true);
        menu.await("ID in use");
        menu.press(Key.ACCEPT);
        assertFalse(menu.render().contains("Roll back"));
        menu.click("Remove");
        menu.press(Key.RIGHT, Key.ACCEPT);
        menu.awaitReload();
        assertEquals(saved, settings.load().state());
        assertArrayEquals(objects.get("packages/" + second.fileName()), Files.readAllBytes(manual));
        assertEquals(0, client.shelf(true).packageBytes());
        assertFalse(Files.exists(state.resolve(second.fileName())));
        assertFalse(Files.exists(state.resolve(first.fileName())));
    }

    @Test void noSourceCanOverwriteAManualModOrFollowALocalSymlink() throws Exception {
        client.refresh();
        var bundled = client(now, source, Set.of("theme"), true);
        assertThrows(IOException.class, () -> bundled.install(first, null));
        Path jar = Files.copy(temp.resolve("theme-1.jar"), mods.resolve("mine.jar"));
        assertThrows(IOException.class, () -> client.install(first, null));
        assertEquals(first.size(), Files.size(jar));
        Files.delete(jar);
        if (System.getProperty("os.name").startsWith("Windows")) return;
        Path outside = Files.writeString(temp.resolve("private"), "user");
        Files.createSymbolicLink(state.resolve(first.fileName()), outside);
        assertThrows(IOException.class, () -> client.install(first, null));
        assertEquals("user", Files.readString(outside));
        assertTrue(client.scanInstalled().isEmpty());
    }

    @Test void prelinkedHostCanBootOnlyTheAuthenticatedDataPackWithoutOpeningArbitraryJars() throws Exception {
        var dataOnly = client(now, source, Set.of(), false);
        dataOnly.refresh();
        Files.writeString(mods.resolve("manual.jar"), "not an archive");
        dataOnly.install(first, null);
        var host = mock(PlatformHost.class);
        when(host.capabilities()).thenReturn(new HostCapabilities(false, false, false, false, false, false, true, true));
        when(host.catalogueFeed()).thenReturn(new PlatformHost.CatalogueFeed("https://catalogue.invalid/", (bytes, signature) -> {
            try {
                var signer = Signature.getInstance("Ed25519");
                signer.initVerify(key.getPublic());
                signer.update(bytes);
                return signer.verify(signature);
            } catch (GeneralSecurityException error) { throw new AssertionError(error); }
        }));
        PlatformRuntime.install(host);
        try {
            var policy = new ExternalContentPolicy(ExternalContentMode.NORMAL);
            assertFalse(policy.mayImportMods());
            assertTrue(policy.mayImportCatalogueData());
            assertFalse(new ExternalContentPolicy(ExternalContentMode.SESSION_DETERMINISTIC).mayImportCatalogueData());
            assertFalse(new ExternalContentPolicy(ExternalContentMode.STARTUP_DETERMINISTIC).mayImportCatalogueData());
            var loader = ModSubsystem.normalBootLoader(() -> mods, ModInputLimits.production(),
                    StockMusicDomains::containsSupported, mock(ModSubsystem.SessionAudioBoundary.class));
            try (var process = loader.get()) {
                assertEquals(1, process.processCatalog().scanned().size());
                var descriptor = assertInstanceOf(ModDescriptor.class, process.processCatalog().scanned().getFirst());
                assertFalse(descriptor.containsCode());
                assertEquals(first.sha256(), descriptor.sha256());
                assertTrue(process.processCatalog().effective().orderedEnabled().isEmpty());
                assertTrue(process.trustedCodeOwners().isEmpty());
            }
            new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry("theme", true, 0))));
            try (var process = loader.get()) {
                assertEquals(first.sha256(), process.processCatalog().effective().orderedEnabled().getFirst().sha256());
                assertTrue(process.trustedCodeOwners().isEmpty());
            }
        } finally {
            PlatformRuntime.clear();
        }
    }

    @Test void openingAnEmptyManagerFetchesOnlyMetadataAndTheConfirmationDefaultsToCancel() throws Exception {
        var pixels = PixelImage.blank(2, 1);
        pixels.setRGB(0, 0, 0xff123456);
        var png = PngCodec.encode(pixels);
        var shot = new Screenshot(CatalogueFiles.sha256(png), png.length, 2, 1);
        objects.put("previews/" + shot.fileName(), png);
        publish(2, first, List.of(), List.of(shot));
        var menu = new Menu();
        assertTrue(requests.isEmpty());
        menu.screen.setCartridgeAvailability(Map.of(first.baseGame(), false));
        menu.press(Key.ACCEPT); // Discover
        assertTrue(requests.isEmpty());
        menu.press(Key.ACCEPT); // Online mods (no bundle)
        menu.await("Game needed");
        menu.press(Key.RIGHT, Key.RIGHT, Key.RIGHT);
        assertTrue(menu.render().contains("No packs match this filter."));
        menu.press(Key.LEFT, Key.LEFT, Key.LEFT, Key.ACCEPT);
        assertFalse(menu.render().contains("Install"));
        menu.press(Key.BACK, Key.BACK);
        menu.open(true);
        menu.await("All packs");
        menu.press(Key.ACCEPT);
        assertTrue(menu.render().containsAll(List.of("Install", "Screenshots")));
        assertEquals(List.of("catalogue.json", "catalogue.sig", "catalogue.json", "catalogue.sig"), requests);
        menu.click("Screenshots");
        menu.await("Screenshot 1 of 1");
        assertArrayEquals(new byte[]{0x12, 0x34, 0x56, -1, 0, 0, 0, 0}, menu.screen.screenshot().rgba());
        menu.press(Key.BACK);
        assertNull(menu.screen.screenshot());
        menu.click("Install");
        assertTrue(menu.render().contains("Cancel"));
        menu.press(Key.ACCEPT);
        assertFalse(requests.contains("packages/" + first.fileName()));
        menu.press(Key.ACCEPT, Key.RIGHT, Key.ACCEPT);
        menu.awaitReload();
        assertEquals(first.id(), menu.screen.reloadSelection());
        assertEquals(1, requests.stream().filter(s -> s.startsWith("packages/")).count());
        assertEquals(first, client.shelf(false).installed().get(first.id()).current());
        var fresh = new Menu();
        fresh.open(true);
        fresh.await("Installed");
        fresh.press(Key.LEFT);
        assertTrue(fresh.render().contains("Storage"));
        fresh.click("Preview limit");
        fresh.await("Storage");
        assertEquals(0, client.shelf(false).previewBytes());
        assertEquals(0, client.shelf(false).limitMiB());
        fresh.press(Key.BACK);
        assertEquals(1, client.scanInstalled().size());
    }

    @Test void updatesFilterOffersAConfirmedUpdateAndThePreviousVersionCanBeRestoredOffline() throws Exception {
        client.refresh();
        client.install(first, null);
        Release second = pack(2);
        publish(2, second, List.of(), List.of());
        var menu = new Menu();
        menu.open(true);
        menu.await("Update available");
        menu.press(Key.LEFT, Key.LEFT);
        assertTrue(menu.render().contains("Updates"));
        menu.press(Key.ACCEPT);
        menu.click("Update");
        menu.press(Key.ACCEPT);
        assertFalse(requests.contains("packages/" + second.fileName()));
        menu.press(Key.ACCEPT, Key.RIGHT, Key.ACCEPT);
        menu.awaitReload();
        assertEquals(second, client.shelf(false).installed().get(first.id()).current());

        objects.clear();
        var offline = new Menu();
        offline.open(true);
        offline.await("Offline");
        offline.press(Key.ACCEPT);
        offline.click("Roll back");
        offline.press(Key.RIGHT, Key.ACCEPT);
        offline.awaitReload();
        assertEquals(first, client.shelf(true).installed().get(first.id()).current());
        assertEquals(2, requests.stream().filter(name -> name.startsWith("packages/")).count());
    }

    @Test void newlyWithdrawnActivePackReloadsAndRemainsRemovableWhenUnlisted() throws Exception {
        client.refresh();
        client.install(first, null);
        var menu = new Menu();
        publish(2, null, List.of(first.sha256()), List.of());
        menu.open(true);
        menu.awaitReload();
        var after = new Menu();
        after.open(true);
        after.await("All packs");
        after.press(Key.LEFT, Key.LEFT, Key.LEFT);
        assertTrue(after.render().contains("Withdrawn"));
        after.press(Key.ACCEPT);
        assertFalse(after.render().contains("Install"));
        after.click("Remove");
        after.press(Key.RIGHT, Key.ACCEPT);
        after.awaitReload();
        assertTrue(client.scanInstalled().isEmpty());
    }

    @Test void leavingDuringDownloadCannotSilentlyAdvanceTheWithdrawalFloor() throws Exception {
        client.refresh();
        client.install(first, null);
        publish(2, null, List.of(first.sha256()), List.of());
        var request = new java.util.concurrent.atomic.AtomicReference<CatalogueClient.Refresh>();
        var slow = client(now, (name, limit) -> {
            if (name.equals("catalogue.sig")) assertTrue(request.get().cancel());
            return source.open(name, limit);
        }, Set.of(), true);
        request.set(slow.newRefresh());
        assertEquals(1, request.get().load().index().revision());
        assertInstanceOf(ModDescriptor.class, client.scanInstalled().getFirst());

        // Fail after accepting the signed index. The manager must still retire the loaded pack.
        Files.write(state.resolve("preview-mib"), new byte[]{-1});
        var menu = new Menu();
        menu.open(true);
        menu.awaitReload();
        assertInstanceOf(InvalidModEntry.class, client.scanInstalled().getFirst());
    }

    @Test void previewTransfersCannotBlockOrOutliveAWithdrawal() throws Exception {
        var png = PngCodec.encode(PixelImage.blank(1, 1));
        var shot = new Screenshot(CatalogueFiles.sha256(png), png.length, 1, 1);
        objects.put("previews/" + shot.fileName(), png);
        publish(2, first, List.of(), List.of(shot));
        client.refresh();
        publish(3, null, List.of(first.sha256()), List.of());
        var changing = client(now, (name, limit) -> {
            assertFalse(client.refresh().offline());
            return source.open(name, limit);
        }, Set.of(), true);
        assertThrows(IOException.class, () -> changing.preview(shot, false));
        assertEquals(0, client.shelf(false).previewBytes());
        assertTrue(client.shelf(false).withdrawn(first));
    }

    @Test void failedPublicationPreservesAnExistingObjectAndReceipt() throws Exception {
        client.refresh();
        var payload = state.resolve(first.fileName());
        Files.write(payload, objects.get("packages/" + first.fileName()));
        String digest = CatalogueFiles.sha256(Files.readAllBytes(state.resolve("last-accepted")));
        Path proof = Files.writeString(state.resolve(digest + ".receipt"), "unknown");
        assertThrows(IOException.class, () -> client.install(first, null));
        assertEquals("unknown", Files.readString(proof));
        assertArrayEquals(objects.get("packages/" + first.fileName()), Files.readAllBytes(payload));
        assertTrue(client.scanInstalled().isEmpty());
    }

    @Test void aLateIndexFailureRestoresTheEnabledPackAndItsPreferences() throws Exception {
        client.refresh();
        client.install(first, null);
        var settings = new ModStateStore(mods);
        var before = new ModState(1, List.of(new ModState.Entry("theme", true, 0),
                new ModState.Entry("unrelated", true, 1)));
        settings.save(before);
        var index = state.resolve("installed.json");
        // Force the final destination check to fail after disabling, with real on-disk state.
        try (var files = org.mockito.Mockito.mockStatic(CatalogueFiles.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            files.when(() -> CatalogueFiles.requireSafePath(index)).thenAnswer(call -> {
                if (!settings.load().state().equals(before)) throw new IOException("Index unavailable");
                return call.callRealMethod();
            });
            assertEquals("Index unavailable", assertThrows(IOException.class, () -> client.remove(first)).getMessage());
        }
        assertEquals(before, settings.load().state());
        assertEquals(first, client.shelf(true).installed().get("theme").current());
        assertInstanceOf(ModDescriptor.class, client.scanInstalled().getFirst());
    }

    @Test void openingDiscoverAndBrowsingTheBundleStayOfflineUntilOnlineModsIsChosen() throws Exception {
        Files.createDirectories(mods);
        Files.copy(temp.resolve("theme-1.jar"), mods.resolve("bundled.jar"));
        var menu = new Menu(true);
        menu.click("Discover");
        assertTrue(menu.render().containsAll(List.of("Bundled with OpenGGF", "Online mods")));
        menu.press(Key.ACCEPT);
        assertTrue(menu.render().contains(first.name()));
        menu.press(Key.BACK);
        menu.click("Discover");
        menu.press(Key.RIGHT, Key.BACK);
        assertTrue(menu.render().contains("Discover"));
        assertTrue(requests.isEmpty());

        menu.click("Discover");
        menu.press(Key.PAD_DOWN, Key.ACCEPT);
        menu.await("All packs");
        assertEquals(List.of("catalogue.json", "catalogue.sig"), requests);
    }

    @Test void brokenCatalogueStorageDoesNotBlockTheBundledShelf() throws Exception {
        Files.createDirectories(mods);
        Files.copy(temp.resolve("theme-1.jar"), mods.resolve("bundled.jar"));
        Files.writeString(state, "unavailable");
        var menu = new Menu(true);
        menu.open(true);
        menu.await("Request failed");
        menu.press(Key.RIGHT, Key.ACCEPT);
        assertTrue(menu.render().containsAll(List.of("Bundled with OpenGGF", first.name())), menu.render()::toString);
        assertEquals("unavailable", Files.readString(state));
        assertTrue(requests.isEmpty());
    }

    private enum Key implements ModManagerScreen.MenuInput {
        LEFT, RIGHT, ACCEPT, BACK, PAD_DOWN;
        @Override public boolean controller() { return this == PAD_DOWN; }
        @Override public boolean menuDown() { return this == PAD_DOWN; }
        @Override public boolean menuLeft() { return this == LEFT; }
        @Override public boolean menuRight() { return this == RIGHT; }
        @Override public boolean menuAccept() { return this == ACCEPT; }
        @Override public boolean menuBack() { return this == BACK; }
    }

    /** Drive the production editor, worker and rendered hit targets from a real signed fixture. */
    private final class Menu {
        record Ink(String value, int x, int y) { }
        private final List<Ink> drawn = new ArrayList<>();
        private final ModManagerScreen screen;

        Menu() {
            this(false);
        }

        Menu(boolean bundled) {
            var entries = bundled ? new DefaultModRepositoryScanner().scan(mods) : client.scanInstalled();
            var catalog = new EffectiveCatalogBuilder().build(entries, ModState.EMPTY);
            var editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(mods));
            var font = new PixelFont() {
                @Override public void beginMegaBatch() { }
                @Override public void endMegaBatch() { }
                @Override public int measureWidth(String text, float scale) { return MenuPixelFont.textWidth(text, scale); }
                @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
                    assertTrue(x >= 0 && x + measureWidth(value, scale) <= 320, value);
                    assertTrue(y >= 0 && y + MenuPixelFont.glyphLineHeight(scale) <= 224, value);
                    drawn.add(new Ink(value, x, y));
                }
            };
            screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), ModManagerScreenHost.textSink(font),
                    PatternWindowState.EMPTY, ignored -> bundled, client);
        }

        void open(boolean game) {
            screen.setCartridgeAvailability(Map.of(first.baseGame(), game));
            click("Discover");
            click("Online mods");
        }

        List<String> render() {
            drawn.clear();
            screen.render();
            return drawn.stream().map(Ink::value).toList();
        }

        void awaitReload() throws InterruptedException { await("reload", screen::consumeActivationRequested); }

        void await(String label) throws InterruptedException { await(label, () -> render().contains(label)); }

        private void await(String label, java.util.function.BooleanSupplier ready) throws InterruptedException {
            long start = System.nanoTime();
            do {
                screen.update(ModManagerScreen.MenuInput.NEUTRAL);
                if (ready.getAsBoolean()) return;
                Thread.sleep(2);
            } while (System.nanoTime() - start < 5_000_000_000L);
            fail("Waiting for " + label + " in " + render());
        }

        void click(String label) {
            render();
            var target = drawn.stream().filter(ink -> ink.value().equals(label)).findFirst()
                    .orElseThrow(() -> new AssertionError("Missing " + label + " in " + drawn));
            press(new ModManagerScreen.MenuInput() {
                @Override public int pointerX() { return target.x() + 1; }
                @Override public int pointerY() { return target.y() + 1; }
                @Override public boolean pointerClick() { return true; }
            });
        }

        void press(ModManagerScreen.MenuInput... keys) {
            for (var key : keys) {
                screen.update(key);
                screen.update(ModManagerScreen.MenuInput.NEUTRAL);
            }
        }
    }

    @Test void packsMayCarryTranslationsButNotBrokenOrStrayText() throws Exception {
        Path locales = Files.createDirectories(resources.resolve("i18n/locales"));
        Path german = locales.resolve("de.arb");
        Files.writeString(german, "{\"@@locale\":\"de\",\"mod.name\":\"Neue Melodie\"}");
        assertEquals("theme", pack(2).id());
        Files.writeString(german, "{not json");
        assertThrows(IOException.class, () -> pack(3));
        Files.delete(german);
        Path stray = Files.writeString(resources.resolve("i18n/notes.txt"), "Extra file");
        assertThrows(IOException.class, () -> pack(4));
        Files.delete(stray);
        assertEquals("theme", pack(5).id());
    }

    @Test void onlyFixedHashedPathsAreEligibleForHttps() {
        for (String url : List.of("http://example.com", "https://user:pass@example.com", "file:///tmp",
                "https://example.com?redirect=bad", "https://example.com/#other"))
            assertThrows(IllegalArgumentException.class, () -> CatalogueSource.https(url));
        var https = CatalogueSource.https("https://example.invalid/listings");
        for (String name : List.of("https://other.test/asset", "../secret", "packages/a.jar", "previews/1.png"))
            assertThrows(IOException.class, () -> https.open(name, 20));
    }
}
