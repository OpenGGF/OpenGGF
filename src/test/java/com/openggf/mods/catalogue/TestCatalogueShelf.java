package com.openggf.mods.catalogue;

import com.openggf.graphics.PixelFont;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.InvalidModEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Listing;
import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.marketplace.ModShelf.Entry;
import com.openggf.mods.marketplace.ModShelf.Failure;
import com.openggf.mods.marketplace.ModShelf.ShelfException;
import com.openggf.mods.marketplace.ModShelf.Snapshot;
import com.openggf.mods.marketplace.ModShelf.Source;
import com.openggf.mods.marketplace.ModShelf.State;
import com.openggf.mods.marketplace.ModShelf.Transfer;
import com.openggf.mods.marketplace.ModShelf.Version;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestCatalogueShelf {
    private static final String ID = "sample-game", ENGINE = "0.8.20270110";
    private static final SemanticVersion BUILD = SemanticVersion.parse(ENGINE);
    private static KeyPair list, code, spare;
    private static byte[] coverPng;
    private static Screenshot cover;

    @TempDir Path temp;
    private final Map<String, byte[]> feed = new HashMap<>();
    private final Instant now = Instant.parse("2026-12-26T00:00:00Z");
    private Path mods;
    private Path state;
    private CatalogueShelf shelf;
    private Package first;

    private record Package(Release release, byte[] jar) { }

    @BeforeEach void setUp() throws Exception {
        if (list == null) {
            var keys = KeyPairGenerator.getInstance("Ed25519");
            list = keys.generateKeyPair();
            code = keys.generateKeyPair();
            spare = keys.generateKeyPair();
            coverPng = PngCodec.encode(PixelImage.blank(104, 60));
            cover = new Screenshot(CatalogueFiles.sha256(coverPng), coverPng.length, 104, 60);
        }
        mods = temp.resolve("mods");
        state = mods.resolve(".official");
        first = pack(1);
        publish(1, first, List.of());
        shelf = shelf(now, BUILD, "java", Set.of());
    }

    private CatalogueShelf shelf(Instant clock, SemanticVersion engine, String platform, Set<String> reserved) {
        return new CatalogueShelf(client(clock, engine, platform, reserved, this::open), null, mods,
                game -> !game.equals("s2"));
    }

    private CatalogueClient client(Instant clock, SemanticVersion engine, String platform, Set<String> reserved,
                                   CatalogueSource source) {
        var codeKeys = CatalogueVerifier.anyOf(List.of(
                CatalogueVerifier.ed25519(code.getPublic()), CatalogueVerifier.ed25519(spare.getPublic())));
        return new CatalogueClient(state, source,
                new CatalogueVerifier(CatalogueVerifier.ed25519(list.getPublic()), codeKeys, state),
                Clock.fixed(clock, ZoneOffset.UTC), reserved, true, new CatalogueDevice(engine, platform));
    }

    private InputStream open(String name, long limit) throws IOException {
        if (!feed.containsKey(name)) throw new IOException("Offline");
        return new ByteArrayInputStream(feed.get(name));
    }

    private static Package pack(int version) throws IOException {
        return pack(ID, version, "s3k", Kind.GAME, "");
    }

    private static Package pack(String id, int version, String game, Kind kind, String extra) throws IOException {
        return pack(id, version, game, kind, extra, "[]");
    }

    private static Package pack(String id, int version, String game, Kind kind, String extra, String needs) throws IOException {
        String manifest = """
                formatVersion: 1
                id: %s
                name: Sample
                version: %d.0.0
                authors:
                  - OpenGGF
                description: A sample.
                engineApiRange: ">=0.8.0 <0.9.0"
                type: patch
                baseGame: %s
                entrypoint: sample.Sample
                dependencies: %s
                audioOverrides: {}
                artOverrides: {}
                %s""".formatted(id, version, game, needs, extra);
        byte[] type;
        try (var in = Package.class.getResourceAsStream("TestCatalogueShelf$Package.class")) { type = in.readAllBytes(); }
        byte[] jar = zip(Map.of("META-INF/openggf-mod.yaml", manifest.getBytes(StandardCharsets.UTF_8),
                "sample/Sample.class", type));
        return new Package(new Release(id, version + ".0.0", "Sample", List.of("OpenGGF"), "A sample.", game,
                com.openggf.mods.VersionRange.parse(">=0.8.0 <0.9.0").toString(), kind, jar.length,
                CatalogueFiles.sha256(jar)), jar);
    }

    private static byte[] zip(Map<String, byte[]> files) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (var file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] sign(KeyPair key, byte[] bytes) throws Exception {
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(key.getPrivate());
        signer.update(bytes);
        return signer.sign();
    }

    private static Official official(Release release, KeyPair key, String minimum, Map<String, String> unavailable)
            throws Exception {
        return official(release, key, minimum, unavailable, Map.of(), "");
    }

    private static Official official(Release release, KeyPair key, String minimum, Map<String, String> unavailable,
                                     Map<String, String> requires, String whatsNew) throws Exception {
        return new Official(release.id(), minimum, unavailable, requires, whatsNew, cover, Base64.getEncoder().encodeToString(
                sign(key, Official.statement(release, minimum, unavailable, requires, whatsNew))));
    }

    /** The first package, which needs these mods according to both its manifest and its listing. */
    private void publishNeeding(int revision, String version, Package... others) throws Exception {
        Package item = pack(ID, 1, "s3k", Kind.GAME, "", "[{id: helper, versionRange: \">=" + version + "\"}]");
        publishAll(revision, official(item.release(), code, ENGINE, Map.of(), Map.of("helper", version), "Now with a helper."),
                item, others);
    }

    private void publishAll(int revision, Official details, Package item, Package... others) throws Exception {
        var packages = new ArrayList<>(List.of(others));
        packages.addFirst(item);
        var official = new ArrayList<>(List.of(details));
        for (Package other : others) official.add(official(other.release(), code, ENGINE, Map.of()));
        publishAll(revision, official, packages);
    }

    private void publishAll(int revision, List<Official> official, List<Package> packages) throws Exception {
        byte[] json = new ModCatalogue(ModCatalogue.OFFICIAL_FORMAT, revision, now.plusSeconds(3600).toString(),
                packages.stream().map(Package::release).toList(), List.of(), List.of(), official).encode();
        feed.put("catalogue.json", json);
        feed.put("catalogue.sig", sign(list, json));
        feed.put("previews/" + cover.fileName(), coverPng);
        for (Package each : packages) feed.put("packages/" + each.release().fileName(), each.jar());
    }

    /** Mods which only need each other, given as "mod: needed needed". */
    private Entry firstOf(int revision, String... lines) throws Exception {
        var packages = new ArrayList<Package>();
        var official = new ArrayList<Official>();
        for (String line : lines) {
            String id = line.substring(0, line.indexOf(':'));
            var needs = new java.util.TreeMap<String, String>();
            for (String need : line.substring(line.indexOf(':') + 1).strip().split(" ")) if (!need.isEmpty()) needs.put(need, "1.0.0");
            Package item = pack(id, 1, "s3k", Kind.GAME, "", "[" + String.join(", ", needs.keySet().stream()
                    .map(need -> "{id: " + need + ", versionRange: \">=1.0.0\"}").toList()) + "]");
            packages.add(item);
            official.add(official(item.release(), code, ENGINE, Map.of(), needs, ""));
        }
        publishAll(revision, official, packages);
        return named(shelf.refresh(new Transfer()), packages.getFirst().release().id());
    }

    private static Entry named(Snapshot snapshot, String id) {
        return snapshot.entries().stream().filter(entry -> entry.id().equals(id)).findFirst().orElseThrow();
    }

    private void publish(int revision, Package item, List<String> withdrawn) throws Exception {
        publish(revision, item, withdrawn, item == null ? null : official(item.release(), code, ENGINE, Map.of()));
    }

    private void publish(int revision, Package item, List<String> withdrawn, Official details) throws Exception {
        byte[] json = new ModCatalogue(ModCatalogue.OFFICIAL_FORMAT, revision, now.plusSeconds(3600).toString(),
                item == null ? List.of() : List.of(item.release()), withdrawn, List.of(),
                details == null ? List.of() : List.of(details)).encode();
        feed.put("catalogue.json", json);
        feed.put("catalogue.sig", sign(list, json));
        feed.put("previews/" + cover.fileName(), coverPng);
        if (item != null) feed.put("packages/" + item.release().fileName(), item.jar());
    }

    private Path download(Package item) throws IOException {
        var files = new LinkedHashMap<String, byte[]>();
        for (String name : List.of("catalogue.json", "catalogue.sig", "previews/" + cover.fileName(),
                "packages/" + item.release().fileName())) files.put(name, feed.get(name));
        return Files.write(temp.resolve("download-" + item.release().version() + ".zip"), zip(files));
    }

    /** Every mod of the list in one file, as attached to each release. */
    private Path downloadAll(Package... items) throws IOException {
        var files = new LinkedHashMap<String, byte[]>();
        for (String name : List.of("catalogue.json", "catalogue.sig", "previews/" + cover.fileName())) files.put(name, feed.get(name));
        for (Package item : items) files.put("packages/" + item.release().fileName(), item.jar());
        return Files.write(temp.resolve("all.zip"), zip(files));
    }

    private static Entry only(Snapshot snapshot) {
        assertEquals(1, snapshot.entries().size());
        return snapshot.entries().getFirst();
    }

    private static void fails(Failure expected, Executable action) {
        assertEquals(expected, assertThrows(ShelfException.class, action).failure());
    }

    private Entry installFirst() throws IOException {
        return only(shelf.install(only(shelf.refresh(new Transfer())), new Transfer()));
    }

    private void enable() throws IOException {
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
    }

    @Test void getCanInstallWhileTheOpeningRefreshIsStillDownloading() throws Exception {
        var downloading = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var source = new CatalogueSource() {
            private int signatures;

            @Override public InputStream open(String name, long limit) throws IOException {
                var response = TestCatalogueShelf.this.open(name, limit);
                if (CatalogueVerifier.SIGNATURE.equals(name) && ++signatures == 2) {
                    downloading.countDown();
                    try {
                        if (!release.await(15, TimeUnit.SECONDS)) throw new IOException("Test feed timed out");
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException(interrupted);
                    }
                }
                return response;
            }
        };
        var market = new CatalogueShelf(client(now, BUILD, "java", Set.of(), source), null, mods,
                game -> true);
        assertEquals(State.AVAILABLE, only(market.refresh(new Transfer())).state());
        var catalog = new ModCatalog(List.of(), EffectiveModCatalog.EMPTY, Map.of());
        var editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(mods));
        var screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), null);
        screen.connectShelf(market, null, new PixelFont(), () -> { throw new AssertionError("Unexpected import"); });
        MenuInput accept = new MenuInput() {
            @Override public boolean menuAccept() { return true; }
        };
        try {
            screen.update(accept); // Discover
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            do {
                screen.update(MenuInput.NEUTRAL);
            } while (!downloading.await(5, TimeUnit.MILLISECONDS) && System.nanoTime() < deadline);
            assertEquals(0, downloading.getCount(), "Opening refresh did not reach the signed list");
            screen.update(accept); // Details from the cache
            screen.update(MenuInput.NEUTRAL);
            screen.update(accept); // Get
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (screen.reloadSelection() == null && System.nanoTime() < deadline) {
                screen.update(MenuInput.NEUTRAL);
                Thread.sleep(5);
            }
            assertEquals(ID, screen.reloadSelection());
            assertTrue(screen.consumeActivationRequested());
            assertEquals(State.INSTALLED, only(market.current()).state());
        } finally {
            release.countDown();
            screen.close();
        }
    }

    @Test void aRefusedListAndATimeoutKeepTheSameOffersButExplainDifferentProblems() throws Exception {
        var accepted = shelf.refresh(new Transfer());
        var slow = new CatalogueShelf(client(now, BUILD, "java", Set.of(), (name, limit) -> {
            throw new java.net.SocketTimeoutException();
        }), null, mods, game -> true);
        var timeout = slow.refresh(new Transfer());
        feed.get("catalogue.sig")[0] ^= 1;
        var refused = shelf.refresh(new Transfer());
        assertEquals(accepted.entries(), refused.entries());
        assertEquals(accepted.entries(), timeout.entries());
        assertEquals(ModShelf.Check.TIMEOUT, timeout.feed(Source.OPENGGF).check());
        assertEquals(ModShelf.Check.REFUSED, refused.feed(Source.OPENGGF).check());
        assertEquals(refused, shelf.current());
    }

    @Test void installsSwitchedOffThenUpdatesKeepingTheChoiceAndRollsBackOffline() throws Exception {
        assertTrue(shelf.current().entries().isEmpty());
        Entry offer = only(shelf.refresh(new Transfer()));
        assertEquals(State.AVAILABLE, offer.state());
        assertEquals(Source.OPENGGF, offer.source());
        enable(); // Left behind by a mod which has since gone.
        var transfer = new Transfer();
        Entry installed = only(shelf.install(offer, transfer));
        assertEquals(State.INSTALLED, installed.state());
        assertEquals(first.jar().length, transfer.done());
        assertFalse(transfer.cancel());
        assertFalse(new ModStateStore(mods).load().state().entries().getFirst().enabled());
        assertTrue(assertInstanceOf(ModDescriptor.class, shelf.launchable().getFirst()).containsCode());
        assertTrue(new DefaultModRepositoryScanner().scan(mods).isEmpty());

        enable();
        Package second = pack(2);
        publish(2, second, List.of());
        fails(Failure.CHANGED, () -> shelf.install(offer, new Transfer()));
        Entry update = only(shelf.refresh(new Transfer()));
        assertEquals(State.UPDATE_AVAILABLE, update.state());
        assertTrue(update.playable());
        installed = only(shelf.install(update, new Transfer()));
        assertEquals("2.0.0", installed.installed().number());
        assertEquals("1.0.0", installed.previous().number());
        assertTrue(new ModStateStore(mods).load().state().entries().getFirst().enabled());

        feed.clear();
        shelf = shelf(now.plusSeconds(7200), BUILD, "java", Set.of());
        var offline = shelf.refresh(new Transfer());
        assertTrue(offline.offline() && offline.expired());
        assertEquals(State.INSTALLED, only(offline).state());
        assertNotNull(shelf.launchable().getFirst());
        Entry restored = only(shelf.rollback(only(offline)));
        assertEquals("1.0.0", restored.installed().number());
        assertNull(restored.previous());
        assertTrue(shelf.remove(restored).entries().getFirst().installed() == null);
        assertTrue(shelf.launchable().isEmpty());
    }

    @Test void onlyACodeKeyCanIntroduceCodeAndTheSpareIsAlreadyTrusted() throws Exception {
        publish(1, first, List.of(), official(first.release(), list, ENGINE, Map.of()));
        assertTrue(shelf.refresh(new Transfer()).entries().isEmpty());
        for (var claim : List.of(official(pack(2).release(), code, ENGINE, Map.of()),
                new Official(ID, "0.8.1", Map.of(), Map.of(), "", cover, official(first.release(), code, ENGINE, Map.of()).signature()),
                new Official(ID, ENGINE, Map.of("android", "No"), Map.of(), "", cover,
                        official(first.release(), code, ENGINE, Map.of()).signature()),
                new Official(ID, ENGINE, Map.of(), Map.of("helper", "1.0.0"), "", cover,
                        official(first.release(), code, ENGINE, Map.of()).signature()),
                new Official(ID, ENGINE, Map.of(), Map.of(), "Visit my site", cover,
                        official(first.release(), code, ENGINE, Map.of()).signature()))) {
            publish(1, first, List.of(), claim);
            assertTrue(shelf.refresh(new Transfer()).entries().isEmpty(), claim::toString);
        }
        publish(1, first, List.of(), official(first.release(), spare, ENGINE, Map.of()));
        assertEquals(State.AVAILABLE, only(shelf.refresh(new Transfer())).state());

        // The two feeds never accept each other's lists, even with one list key.
        var data = new CatalogueVerifier(list.getPublic(), temp.resolve("data"));
        assertThrows(IOException.class, () -> data.imported(feed.get("catalogue.json"), feed.get("catalogue.sig")));
        byte[] gallery = new ModCatalogue(1, 9, now.plusSeconds(60).toString(), List.of(), List.of()).encode();
        feed.put("catalogue.json", gallery);
        feed.put("catalogue.sig", sign(list, gallery));
        assertTrue(shelf.refresh(new Transfer()).offline());
    }

    @Test void saysWhyAModCannotRunHere() throws Exception {
        shelf = shelf(now, SemanticVersion.parse("0.8.20270109"), "java", Set.of());
        Entry entry = only(shelf.refresh(new Transfer()));
        assertEquals(State.NEEDS_NEWER_ENGINE, entry.state());
        assertEquals(ENGINE, entry.needs());
        assertNull(entry.offered());
        assertEquals(State.AVAILABLE, only(shelf(now, CatalogueDevice.engine("0.8.prerelease"), "java", Set.of()).current()).state());

        publish(2, first, List.of(), official(first.release(), code, ENGINE, Map.of("android", "Needs a mouse")));
        shelf = shelf(now, BUILD, "android", Set.of());
        entry = only(shelf.refresh(new Transfer()));
        assertEquals(State.NOT_ON_THIS_DEVICE, entry.state());
        assertEquals("Needs a mouse", entry.needs());
        assertNull(entry.offered());
        Entry unsupported = entry;
        fails(Failure.CHANGED, () -> shelf.install(unsupported, new Transfer())); // There is no offer to take.
        fails(Failure.NOT_SUPPORTED, () -> shelf.importFile(download(first), new Transfer()));

        publish(3, pack(ID, 1, "s2", Kind.GAME, ""), List.of());
        entry = only(shelf.refresh(new Transfer()));
        assertEquals(State.NEEDS_GAME, entry.state());
        assertEquals("s2", entry.needs());
        publish(4, first, List.of());
        shelf = shelf(now, BUILD, "java", Set.of(ID));
        Entry taken = only(shelf.refresh(new Transfer()));
        assertEquals(State.ID_CONFLICT, taken.state());
        fails(Failure.NOT_SUPPORTED, () -> shelf.install(taken, new Transfer()));
    }

    @Test void aModIsRefusedUntilTheModsItNeedsAreInstalledOrOnOffer() throws Exception {
        publishNeeding(1, "2.0.0");
        Path file = download(pack(ID, 1, "s3k", Kind.GAME, "", "[{id: helper, versionRange: \">=2.0.0\"}]"));
        Entry entry = only(shelf.refresh(new Transfer()));
        assertEquals(State.NEEDS_MOD, entry.state());
        assertEquals("helper 2.0.0", entry.needs());
        assertNull(entry.offered());
        assertEquals(List.of(new com.openggf.mods.marketplace.ModShelf.Requirement("helper", "2.0.0")), entry.requires());
        assertEquals("Now with a helper.", entry.whatsNew());
        assertEquals("helper 2.0.0", assertThrows(ShelfException.class, () -> shelf.importFile(file, new Transfer())).needs());

        publishNeeding(2, "2.0.0", pack("helper", 1, "s3k", Kind.GAME, ""));
        entry = named(shelf.refresh(new Transfer()), ID);
        assertEquals(State.NEEDS_MOD, entry.state());
        assertEquals("Sample 2.0.0", entry.needs(), "the listed name, and the version which is not there yet");

        Package helper = pack("helper", 2, "s3k", Kind.GAME, "");
        publishNeeding(3, "2.0.0", helper);
        var offers = shelf.refresh(new Transfer());
        assertEquals(State.AVAILABLE, named(offers, ID).state());
        var after = shelf.install(named(offers, ID), new Transfer());
        assertEquals(State.INSTALLED, named(after, ID).state());
        assertEquals(State.AVAILABLE, named(after, "helper").state(), "nothing extra is installed");
        var off = client(now, BUILD, "java", Set.of(), this::open).scanInstalled(Set.of()).getFirst();
        var read = client(now, BUILD, "java", Set.of(), this::open).scanInstalled(Set.of(ID)).getFirst();
        assertEquals(assertInstanceOf(ModDescriptor.class, read).manifest().dependencies(),
                assertInstanceOf(ModDescriptor.class, off).manifest().dependencies());
        assertEquals(1, ((ModDescriptor) off).manifest().dependencies().size());

        // An installed helper is enough, even when the list no longer offers it.
        shelf.remove(named(after, ID));
        shelf.install(named(shelf.current(), "helper"), new Transfer());
        publishNeeding(4, "2.0.0");
        assertEquals(State.AVAILABLE, named(shelf.refresh(new Transfer()), ID).state());
        shelf.remove(named(shelf.current(), "helper"));
        assertEquals(State.NEEDS_MOD, only(shelf.current()).state());
        shelf = shelf(now, BUILD, "java", Set.of("helper"));
        assertEquals(State.AVAILABLE, only(shelf.current()).state(), "a built-in mod counts");
    }

    @Test void aBuiltInModMeetsANeedOnlyWhenItIsNewEnough() throws Exception {
        publishNeeding(1, "2.0.0");
        for (String version : List.of("1.9.0", "2.0.0")) {
            var client = client(now, BUILD, "java", Set.of(), this::open)
                    .withBuiltIn(Map.of("helper", new Version(version, 1, "a".repeat(64))));
            var entry = new CatalogueShelf(client, null, mods, game -> true).refresh(new Transfer()).entries().getFirst();
            assertEquals(version.equals("2.0.0") ? State.AVAILABLE : State.NEEDS_MOD, entry.state());
        }
    }

    @Test void whatARequiredModNeedsIsCheckedToo() throws Exception {
        assertEquals(State.AVAILABLE, firstOf(1, "a: b c", "b: d", "c: d", "d:").state(), "two mods may need the same one");
        assertEquals("Sample 1.0.0", firstOf(2, "a: b c", "b:", "c: d").needs(), "c itself could not be used");
        assertEquals(State.NEEDS_MOD, firstOf(3, "a: b", "b: a").state(), "neither could ever start first");
    }

    @Test void theListingAndThePackageMustNeedTheSameMods() throws Exception {
        Package helper = pack("helper", 2, "s3k", Kind.GAME, "");
        for (String needs : List.of("[]", "[{id: helper, versionRange: \">=1.0.0\"}]", "[{id: helper, versionRange: \"*\"}]",
                "[{id: helper, versionRange: \">=2.0.0 <3.0.0\"}]")) {
            Package item = pack(ID, 1, "s3k", Kind.GAME, "", needs);
            Files.deleteIfExists(state.resolve("last-accepted"));
            publishAll(1, official(item.release(), code, ENGINE, Map.of(), Map.of("helper", "2.0.0"), ""), item, helper);
            Entry offer = named(shelf.refresh(new Transfer()), ID);
            fails(Failure.BAD_DOWNLOAD, () -> shelf.install(offer, new Transfer()));
        }
    }

    @Test void whatIsNewIsOnePlainLineOfUpTo280Characters() throws Exception {
        String signature = official(first.release(), code, ENGINE, Map.of()).signature();
        for (String fine : List.of("", "x".repeat(280), "\uD83D\uDE00".repeat(280), "<b>shown as written</b>"))
            assertEquals(fine, new Official(ID, ENGINE, Map.of(), Map.of(), fine, cover, signature).whatsNew());
        for (String bad : List.of(" ", "x".repeat(281), "two\nlines", "tab\there", "bell\u0007", "line\u2028separator", "half \uD83D"))
            assertThrows(IllegalArgumentException.class,
                    () -> new Official(ID, ENGINE, Map.of(), Map.of(), bad, cover, signature), bad);
        assertThrows(IllegalArgumentException.class,
                () -> new Official(ID, ENGINE, Map.of(), Map.of(ID, "1.0.0"), "", cover, signature));
    }

    @Test void anInstalledModWaitsWhenThisEngineCannotRunItAndReturnsWithItsMatch() throws Exception {
        installFirst();
        shelf = shelf(now, SemanticVersion.parse("0.8.20270101"), "java", Set.of());
        Entry entry = only(shelf.current());
        assertEquals(State.WAITING_FOR_UPDATE, entry.state());
        assertInstanceOf(InvalidModEntry.class, shelf.launchable().getFirst());
        Package second = pack(2);
        publish(2, second, List.of(), official(second.release(), code, "0.8.20270101", Map.of()));
        entry = only(shelf.refresh(new Transfer()));
        assertEquals(State.UPDATE_AVAILABLE, entry.state());
        assertFalse(entry.playable());
        assertEquals(State.INSTALLED, only(shelf.install(entry, new Transfer())).state());
    }

    @Test void withdrawnCodeNeverRunsAndCanOnlyBeReplacedOrRemoved() throws Exception {
        installFirst();
        publish(2, null, List.of(first.release().sha256()));
        Path unlisted = download(first);
        Entry entry = only(shelf.refresh(new Transfer()));
        assertEquals(State.WITHDRAWN, entry.state());
        assertInstanceOf(InvalidModEntry.class, shelf.launchable().getFirst());
        shelf.remove(entry);
        fails(Failure.BAD_DOWNLOAD, () -> shelf.importFile(unlisted, new Transfer()));
        publish(1, first, List.of()); // A file saved before the withdrawal.
        fails(Failure.WITHDRAWN, () -> shelf.importFile(download(first), new Transfer()));
    }

    @Test void timeAttackNeverComesFromTheMarketplaceOrAFile() throws Exception {
        Package racing = pack("time-attack", 9, "s3k", Kind.GAME, "");
        publish(1, racing, List.of());
        assertTrue(shelf.refresh(new Transfer()).entries().isEmpty());
        fails(Failure.NOT_SUPPORTED, () -> shelf.importFile(download(racing), new Transfer()));
        assertThrows(ShelfException.class, () -> client(now, BUILD, "java", Set.of(), this::open).install(racing.release(), null));
        assertTrue(shelf.launchable().isEmpty());
    }

    @Test void importsAnExpiredDownloadWithoutAConnectionAndRefusesAnyChangeToIt() throws Exception {
        Path file = download(first);
        byte[] good = Files.readAllBytes(file);
        feed.clear();
        shelf = shelf(now.plusSeconds(1_000_000), BUILD, "android", Set.of());
        Entry entry = only(shelf.importFile(file, new Transfer()).snapshot());
        assertEquals(State.INSTALLED, entry.state());
        assertArrayEquals(first.jar(), Files.readAllBytes(state.resolve(first.release().fileName())));
        assertEquals(104, shelf.screenshot(entry.cover(), new Transfer()).getWidth());
        shelf.remove(entry);

        for (byte[] bad : List.of(first.jar(), new byte[100], zip(Map.of("catalogue.json", new byte[3]))))
            fails(Failure.NOT_OFFICIAL, () -> shelf.importFile(Files.write(file, bad), new Transfer()));
        // One of ours, but cut short or with a list nobody signed.
        for (byte[] bad : List.of(java.util.Arrays.copyOf(good, good.length / 2),
                zip(Map.of("catalogue.json", new byte[3], "catalogue.sig", new byte[64]))))
            fails(Failure.BAD_DOWNLOAD, () -> shelf.importFile(Files.write(file, bad), new Transfer()));
        // Change one byte of the stored package while its name still claims the signed hash.
        Files.write(file, good);
        try (var zip = java.nio.file.FileSystems.newFileSystem(file)) {
            byte[] changed = first.jar().clone();
            changed[changed.length / 2] ^= 1;
            Files.write(zip.getPath("packages/" + first.release().fileName()), changed);
        }
        fails(Failure.BAD_DOWNLOAD, () -> shelf.importFile(file, new Transfer()));
        fails(Failure.STORAGE, () -> shelf.importFile(temp.resolve("missing.zip"), new Transfer()));
        assertTrue(shelf.launchable().isEmpty());
        try (var files = Files.list(state)) { assertTrue(files.noneMatch(path -> path.toString().endsWith(".tmp"))); }
    }

    /** The review's case: covers can't be saved. The mod is there and starts, so nothing may say otherwise. */
    @Test void aCoverWhichCannotBeSavedDoesNotTurnAnInstalledModIntoAFailure() throws Exception {
        Path file = download(first);
        Files.createDirectories(state);
        Files.write(state.resolve("previews"), new byte[1]); // Not a folder, on every system and for every user.
        Entry entry = only(shelf.importFile(file, new Transfer()).snapshot());
        assertEquals(State.INSTALLED, entry.state());
        assertInstanceOf(ModDescriptor.class, shelf.launchable().getFirst());
        shelf.remove(entry);
        assertEquals(State.INSTALLED, only(shelf.install(only(shelf.refresh(new Transfer())), new Transfer())).state());
    }

    @Test void aCancelledImportKeepsTheWithdrawalsOfItsList() throws Exception {
        installFirst();
        Package other = pack("other", 1, "s3k", Kind.GAME, "");
        publish(2, other, List.of(first.release().sha256()));
        Path file = download(other);
        feed.clear();
        var cancelled = new Transfer();
        assertTrue(cancelled.cancel());
        fails(Failure.CANCELLED, () -> shelf.importFile(file, cancelled));
        assertEquals(State.WITHDRAWN, named(shelf.current(), ID).state());
        assertNull(named(shelf.current(), "other").installed());
        assertInstanceOf(InvalidModEntry.class, shelf.launchable().getFirst());
    }

    /**
     * Another program holds the shelf's lock just as a cancelled import ends, so the page cannot read that the import
     * withdrew a mod. The title must still reload: by itself once the lock is free, or else when the player leaves.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void aWithdrawalWhichAnotherProgramHidesStillReloadsTheTitle(boolean released) throws Exception {
        installFirst();
        Package other = pack("other", 1, "s3k", Kind.GAME, "");
        publish(2, other, List.of(first.release().sha256()));
        Path file = download(other);
        feed.clear();
        var importing = new CountDownLatch(1);
        var cancelled = new CountDownLatch(1);
        var holder = new java.util.concurrent.CompletableFuture<Process>();
        var picked = new com.openggf.platform.PickedModPackage() {
            @Override public Path file() {
                importing.countDown();
                try {
                    assertTrue(cancelled.await(15, TimeUnit.SECONDS));
                } catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
                return file;
            }
            @Override public void close() { // After the import, before the page reads the shelf again.
                try {
                    var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx32m", "-cp",
                            System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                            LockHolder.class.getName(), state.resolve("catalogue.lock").toString())
                            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                    assertEquals('L', process.getInputStream().read());
                    holder.complete(process);
                } catch (Throwable failed) { holder.completeExceptionally(failed); }
            }
        };
        var catalog = new ModCatalog(List.of(), EffectiveModCatalog.EMPTY, Map.of());
        var editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(mods));
        var screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), null);
        screen.connectShelf(shelf, shelf.current(), new PixelFont(),
                () -> java.util.concurrent.CompletableFuture.completedFuture(picked));
        MenuInput right = new MenuInput() { @Override public boolean menuRight() { return true; } };
        MenuInput back = new MenuInput() { @Override public boolean menuBack() { return true; } };
        try {
            for (MenuInput press : List.of(right, // Discover
                    new MenuInput() { @Override public boolean menuDetails() { return true; } }, right, // More, Import
                    new MenuInput() { @Override public boolean menuAccept() { return true; } })) {
                screen.update(press);
                screen.update(MenuInput.NEUTRAL);
            }
            assertTrue(importing.await(15, TimeUnit.SECONDS));
            screen.update(back);
            screen.update(MenuInput.NEUTRAL);
            cancelled.countDown();
            Process process = holder.get(15, TimeUnit.SECONDS);
            fails(Failure.BUSY, shelf::current);

            if (released) {
                for (int i = 0; i < 50; i++, Thread.sleep(5)) screen.update(MenuInput.NEUTRAL);
                assertFalse(screen.consumeActivationRequested(), "the player has not left");
                process.destroyForcibly().waitFor();
            }
            boolean reload = false;
            for (int i = 0; i < 2000 && !reload; i++, Thread.sleep(5)) {
                screen.update(!released && i % 2 == 0 ? back : MenuInput.NEUTRAL);
                reload = screen.consumeActivationRequested();
                assertFalse(screen.consumeCloseRequested(), "left without a reload");
            }
            assertTrue(reload);
            if (!released) {
                assertTrue(process.isAlive());
                assertTrue(shelf.launchable().stream().noneMatch(ModDescriptor.class::isInstance), "nothing starts unchecked");
                process.destroyForcibly().waitFor();
            }
            assertInstanceOf(InvalidModEntry.class, shelf.launchable().getFirst());
        } finally {
            cancelled.countDown();
            holder.thenAccept(Process::destroyForcibly);
            screen.close();
        }
    }

    /** Another program: holds the lock file it is given until it is stopped. */
    static final class LockHolder {
        public static void main(String[] args) throws Exception {
            try (var file = java.nio.channels.FileChannel.open(Path.of(args[0]), java.nio.file.StandardOpenOption.WRITE)) {
                if (file.tryLock() == null) return;
                System.out.write('L');
                System.out.flush();
                System.in.read(); // Ends with the test, too.
            }
        }
    }

    /** One file which release_artifacts.py accepts too. Its test names this one. It is text, with public keys only. */
    @Test void theFileWhichTheReleaseCheckAcceptsCanBeImported() throws Exception {
        var pins = new java.util.Properties();
        try (var in = Files.newInputStream(Path.of("src/test/resources/mods/offline-mods.properties"))) { pins.load(in); }
        var files = new LinkedHashMap<String, byte[]>();
        for (String name : pins.stringPropertyNames())
            if (!name.endsWith("Keys")) files.put(name, java.util.HexFormat.of().parseHex(pins.getProperty(name)));
        Path file = Files.write(temp.resolve("OpenGGF-mods.zip"), zip(files));
        var source = new CatalogueClient(state, this::open, new CatalogueVerifier(key(pins, "listKeys"), key(pins, "codeKeys"), state),
                Clock.fixed(now.plusSeconds(1_000_000), ZoneOffset.UTC), Set.of(), true, new CatalogueDevice(BUILD, "java"));
        var imported = new CatalogueShelf(source, null, mods, game -> true);
        Entry entry = only(imported.importFile(file, new Transfer()).snapshot());
        assertEquals(State.INSTALLED, entry.state());
        assertEquals(104, imported.screenshot(entry.cover(), new Transfer()).getWidth());
    }

    private static CatalogueVerifier.Key key(java.util.Properties pins, String name) throws Exception {
        return CatalogueVerifier.ed25519(java.security.KeyFactory.getInstance("Ed25519").generatePublic(
                new java.security.spec.X509EncodedKeySpec(Base64.getDecoder().decode(pins.getProperty(name)))));
    }

    @Test void aFileLargerThanAnyDownloadIsRefusedUnopened() throws Exception {
        Path file = temp.resolve("huge.zip");
        try (var out = new java.io.RandomAccessFile(file.toFile(), "rw")) { // Sparse. As a ZIP it would be "damaged" too.
            out.setLength(ModCatalogue.MAX_DOWNLOAD_BYTES + 1);
        }
        var refused = assertThrows(ShelfException.class, () -> shelf.importFile(file, new Transfer()));
        assertEquals(Failure.NOT_OFFICIAL, refused.failure());
        assertNull(refused.getCause(), "decided by its size alone");
    }

    @Test void oneFileWithEveryModAddsOnlyWhatIsMissingOrNewerWithoutAConnection() throws Exception {
        String empty = "[]";
        Package kart = pack("kart", 1, "s3k", Kind.GAME, "", empty), golf = pack("golf", 2, "s3k", Kind.GAME, "", empty),
                chess = pack("chess", 1, "s3k", Kind.GAME, "", empty), away = pack("away", 1, "s3k", Kind.GAME, "", empty),
                racing = pack("time-attack", 9, "s3k", Kind.GAME, "", empty), addon = pack("addon", 1, "s3k", Kind.GAME, "",
                "[{id: kart, versionRange: \">=1.0.0\"}]");
        Package oldGolf = pack("golf", 1, "s3k", Kind.GAME, "", empty), newChess = pack("chess", 3, "s3k", Kind.GAME, "", empty);
        var plain = Map.<String, String>of();
        publishAll(1, official(oldGolf.release(), code, ENGINE, plain), oldGolf);
        shelf.importFile(download(oldGolf), new Transfer());
        publishAll(2, official(newChess.release(), code, ENGINE, plain), newChess);
        shelf.importFile(download(newChess), new Transfer());

        Package[] all = {addon, kart, golf, chess, away, racing};
        publishAll(3, List.of(official(addon.release(), code, ENGINE, plain, Map.of("kart", "1.0.0"), ""),
                official(kart.release(), code, ENGINE, plain), official(golf.release(), code, ENGINE, plain),
                official(chess.release(), code, ENGINE, plain),
                official(away.release(), code, ENGINE, Map.of("java", "Needs a mouse")),
                official(racing.release(), code, ENGINE, plain)), List.of(all));
        Path file = downloadAll(all);
        feed.clear();
        var got = shelf.importFile(file, new Transfer());
        assertEquals(Map.of(), got.failed());
        var versions = new java.util.TreeMap<String, String>();
        for (Entry entry : got.snapshot().entries()) if (entry.installed() != null) versions.put(entry.id(), entry.installed().number());
        assertEquals(Map.of("addon", "1.0.0", "kart", "1.0.0", "golf", "2.0.0", "chess", "3.0.0"), versions);
        assertEquals(Map.of(), shelf.importFile(file, new Transfer()).failed(), "again changes nothing");

        // One file too many, or one damaged package: the first is refused whole, the second names what it lacks.
        var extra = new LinkedHashMap<String, byte[]>();
        try (var zip = new java.util.zip.ZipFile(file.toFile())) {
            for (var entry : java.util.Collections.list(zip.entries())) extra.put(entry.getName(), zip.getInputStream(entry).readAllBytes());
        }
        extra.put("other.txt", new byte[1]);
        Path bad = Files.write(temp.resolve("bad.zip"), zip(extra));
        fails(Failure.BAD_DOWNLOAD, () -> shelf.importFile(bad, new Transfer()));
        extra.remove("other.txt");
        extra.put("packages/" + golf.release().fileName(), new byte[golf.jar().length]);
        for (String id : List.of("golf", "kart")) shelf.remove(named(shelf.current(), id));
        var some = shelf.importFile(Files.write(bad, zip(extra)), new Transfer());
        assertEquals(java.util.Set.of(golf.release().name()), some.failed().keySet());
        assertEquals(State.INSTALLED, named(some.snapshot(), "kart").state());
    }

    @Test void aNewerInstalledVersionIsNotReplacedByAnOlderFile() throws Exception {
        Path old = download(first);
        publish(2, pack(2), List.of());
        shelf.install(only(shelf.refresh(new Transfer())), new Transfer());
        fails(Failure.CHANGED, () -> shelf.importFile(old, new Transfer()));
        assertEquals("2.0.0", only(shelf.current()).installed().number());
    }

    @Test void aDamagedCopyStaysOffUntilTheSameVersionIsInstalledAgain() throws Exception {
        installFirst();
        enable();
        Path jar = state.resolve(first.release().fileName());
        Files.write(jar, new byte[first.jar().length]);
        Entry damaged = only(shelf.current());
        assertEquals(State.UPDATE_AVAILABLE, damaged.state());
        assertFalse(damaged.playable());
        assertInstanceOf(InvalidModEntry.class, shelf.launchable().getFirst());
        assertEquals(State.INSTALLED, only(shelf.install(damaged, new Transfer())).state());
        assertArrayEquals(first.jar(), Files.readAllBytes(jar));
    }

    @Test void browsingReusesThisStartsChecksAndTheNextStartReadsAgain() throws Exception {
        first = pack(ID, 1, "any", Kind.CHALLENGE, "");
        publish(1, first, List.of());
        installFirst();
        Path jar = state.resolve(first.release().fileName());
        var written = Files.getLastModifiedTime(jar);
        Files.write(jar, new byte[first.jar().length]);
        Files.setLastModifiedTime(jar, written);
        assertEquals(State.INSTALLED, only(shelf.current()).state(), "an unchanged file is not read again");

        var nextStart = client(now, BUILD, "java", Set.of(), this::open);
        var off = assertInstanceOf(ModDescriptor.class, nextStart.scanInstalled(Set.of()).getFirst());
        assertEquals(ID, off.manifest().id());
        assertEquals("any", off.manifest().baseGame());
        assertInstanceOf(ModDescriptor.class, nextStart.check().getFirst().entry(), "still off, so still unread");
        assertInstanceOf(InvalidModEntry.class, nextStart.scanInstalled(Set.of(ID)).getFirst());
        assertInstanceOf(InvalidModEntry.class, nextStart.check().getFirst().entry());

        Files.delete(jar);
        assertInstanceOf(InvalidModEntry.class, nextStart.scanInstalled(Set.of()).getFirst());
    }

    @Test void showingTheShelfAgainVerifiesNoSignatureHoweverManyListsAreInUse() throws Exception {
        for (int i = 1; i <= 6; i++) {
            publish(i, pack("mod-" + i, 1, "s3k", Kind.GAME, ""), List.of());
            var offers = shelf.refresh(new Transfer()).entries();
            shelf.install(offers.stream().filter(item -> item.state() == State.AVAILABLE).findFirst().orElseThrow(), new Transfer());
        }
        try (var files = Files.list(state)) {
            assertEquals(6, files.filter(path -> path.toString().endsWith(".receipt")).count());
        }
        var verified = new AtomicInteger();
        var counted = new CatalogueVerifier(counting(list, verified), counting(code, verified), state);
        shelf = new CatalogueShelf(new CatalogueClient(state, this::open, counted, Clock.fixed(now, ZoneOffset.UTC),
                Set.of(), true, new CatalogueDevice(BUILD, "java")), null, mods, game -> true);
        assertEquals(6, shelf.current().entries().size());
        assertEquals(12, verified.get(), "each list and its one mod, once");
        assertEquals(6, shelf.current().entries().size());
        shelf.screenshot(cover, new Transfer());
        assertEquals(12, verified.get());
    }

    private static CatalogueVerifier.Key counting(KeyPair key, AtomicInteger count) {
        var real = CatalogueVerifier.ed25519(key.getPublic());
        return (bytes, signature) -> {
            count.incrementAndGet();
            return real.verify(bytes, signature);
        };
    }

    @Test void onlyWindowsRefusingAnOpenFileAsksToCloseOtherPrograms() throws Exception {
        Path folder = Files.createDirectories(temp.resolve("folder"));
        Path target = Files.write(folder.resolve("target"), new byte[1]);
        Path pending = Files.write(folder.resolve("pending"), new byte[2]);
        assumeTrue(folder.toFile().setWritable(false) && !Files.isWritable(folder), "needs a folder it cannot change");
        try {
            // This Linux refusal is the same exception Windows gives for an open file.
            fails(Failure.BUSY, () -> CatalogueStore.replace(pending, target, true));
            assertThrows(AccessDeniedException.class, () -> CatalogueStore.replace(pending, target, false));
            assertTrue(target.toFile().setWritable(false));
            assertThrows(AccessDeniedException.class, () -> CatalogueStore.replace(pending, target, true), "read-only file");
        } finally {
            folder.toFile().setWritable(true);
        }
        Files.delete(pending);
        assertThrows(NoSuchFileException.class, () -> CatalogueStore.replace(pending, target, true));
        assertEquals(1, Files.size(target));
    }

    @Test void aCancelledBrokenOrForgedDownloadChangesNothing() throws Exception {
        Entry offer = only(shelf.refresh(new Transfer()));
        String name = "packages/" + first.release().fileName();
        var transfer = new Transfer();
        var cancelling = new CatalogueShelf(client(now, BUILD, "java", Set.of(), (object, limit) ->
                new FilterInputStream(open(object, limit)) {
                    @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                        transfer.cancel();
                        return super.read(bytes, offset, length);
                    }
                }), null, mods, game -> true);
        fails(Failure.CANCELLED, () -> cancelling.install(offer, transfer));
        feed.put(name, new byte[first.jar().length]);
        fails(Failure.BAD_DOWNLOAD, () -> shelf.install(offer, new Transfer()));
        feed.remove(name);
        fails(Failure.OFFLINE, () -> shelf.install(offer, new Transfer()));
        assertEquals(State.AVAILABLE, only(shelf.current()).state());
        try (var files = Files.list(state)) { assertTrue(files.noneMatch(path -> path.toString().endsWith(".tmp"))); }
        shelf = shelf(now.plusSeconds(3600), BUILD, "java", Set.of());
        fails(Failure.LIST_EXPIRED, () -> shelf.install(offer, new Transfer()));
    }

    /** Losing one from this list would lose it for its players without a word. */
    @Test void theCatalogueKeepsEveryModWhichLeftTheGame() throws Exception {
        // In v0.8.20261229.1 these were the all-builtin-mods entries outside the
        // default bundle. New games can join the catalogue without joining that history.
        var former = Set.of(
                "act-practice", "eggmans-sky", "emerald-remix", "example-mutators", "flappy-tails",
                "hardened-s3k", "hello-scene", "infinite-sonic", "putt-putt-paradise", "robotnik-tower-defense",
                "second-strike", "sitar-hero", "slay-the-robotnik", "sonic-survivors", "sonic3k-chaos-mode",
                "stageplay-demo", "starfall-frontier", "starpost-valley", "super-sonic-bros", "three-islands",
                "tractor-factor", "typing-of-the-hedgehog", "will-it-run");
        assertEquals(former, FormerlyBundled.NAMES.keySet());
        var owners = ModCatalogue.mapper().readTree(Path.of("tools/modding/marketplace/owners.json").toFile());
        for (String id : former) assertEquals("OpenGGF", owners.required(id).asText(), id);
        var listed = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(Path.of("tools/modding/marketplace/mods.json").toFile()).required("mods");
        for (String id : former) assertTrue(listed.has(id), id + " has disappeared from the catalogue");
    }

    @Test void cancellingAStepKeepsWhatCameBefore() throws Exception {
        var whole = new Transfer();
        var step = whole.step(100, 300);
        step.advance(50, 80);
        assertEquals(150, whole.done());
        assertEquals(300, whole.total());
        step.commit();
        assertTrue(whole.cancel(), "a finished step does not stop the rest from being cancelled");
        assertThrows(ShelfException.class, () -> whole.advance(200, 300));
        assertThrows(ShelfException.class, () -> whole.step(200, 300).commit());
    }

    @Test void theOfficialModWinsWhenAReviewedPackHasItsId() throws Exception {
        var dataState = mods.resolve(".catalogue");
        var pack = new Release(ID, "1.0.0", "Tune", List.of("Someone"), "Music.", "s3k",
                first.release().engineApiRange(), Kind.MUSIC, 10, "d".repeat(64));
        var other = new Release("tune", "1.0.0", "Tune", List.of("Someone"), "Music.", "s3k",
                first.release().engineApiRange(), Kind.MUSIC, 10, "e".repeat(64));
        byte[] json = new ModCatalogue(2, 1, now.plusSeconds(60).toString(), List.of(pack, other), List.of(),
                List.of(pack, other).stream().map(item ->
                        new Listing(item.id(), false, "2026-12-01", "New", "CC0", List.of())).toList()).encode();
        var objects = Map.of("catalogue.json", json, "catalogue.sig", sign(list, json));
        var data = new CatalogueClient(dataState, (name, limit) -> new ByteArrayInputStream(objects.get(name)),
                new CatalogueVerifier(list.getPublic(), dataState), Clock.fixed(now, ZoneOffset.UTC), Set.of(), true);
        var both = new CatalogueShelf(client(now, BUILD, "java", Set.of(), this::open), data, mods, game -> true);
        assertEquals(List.of(Source.OPENGGF, Source.REVIEWED_DATA),
                both.refresh(new Transfer()).entries().stream().map(Entry::source).toList());
    }

    @Test void identifiesEveryBuildAndPlatform() {
        assertEquals("android", CatalogueDevice.platform("Dalvik", false, "Linux"));
        assertEquals("java", CatalogueDevice.platform("OpenJDK 64-Bit Server VM", false, "Mac OS X"));
        assertEquals("macos", CatalogueDevice.platform("Substrate VM", true, "Mac OS X"));
        assertEquals("windows", CatalogueDevice.platform("Substrate VM", true, "Windows 11"));
        assertEquals("linux", CatalogueDevice.platform("Substrate VM", true, "Linux"));
        assertEquals(new SemanticVersion(0, 0, 0), CatalogueDevice.engine("dev"));
        assertEquals(BUILD, CatalogueDevice.engine(ENGINE + "-market-test"));
        assertEquals(new SemanticVersion(0, 8, 20261227), CatalogueDevice.engine("0.8.20261227.1"));
        assertTrue(CatalogueDevice.current().engine().compareTo(new SemanticVersion(0, 8, 0)) > 0);
    }

    @Test void switchedOffOfficialCodePackNeverClaimsNoCodeAndRefusesTamperedJarOnReload() throws Exception {
        installFirst();
        CatalogueClient bootClient = client(now, BUILD, "java", Set.of(), this::open);

        // Light boot scan for a switched-off official pack never claims "no code".
        var lightEntries = bootClient.scanInstalled(Set.of());
        assertEquals(1, lightEntries.size());
        ModDescriptor light = assertInstanceOf(ModDescriptor.class, lightEntries.getFirst());
        assertEquals(ID, light.manifest().id());
        assertTrue(light.containsCode(), "Light scan of an official code pack must not claim containsCode=false");

        // Light boot scan still enforces device.runs(signed, release) before opening the package.
        CatalogueClient olderEngine = client(now, SemanticVersion.parse("0.8.0"), "java", Set.of(), this::open);
        var refusedLight = olderEngine.scanInstalled(Set.of());
        assertEquals(1, refusedLight.size());
        assertInstanceOf(InvalidModEntry.class, refusedLight.getFirst());

        // Switch the mod on, tamper one byte in place (same file size), and reload.
        Path jar = state.resolve(first.release().fileName());
        byte[] tampered = Files.readAllBytes(jar);
        tampered[tampered.length / 2] ^= 0x5A;
        Files.write(jar, tampered);
        assertEquals(first.release().size(), Files.size(jar));

        ModState enabled = new ModState(ModState.CURRENT_FORMAT_VERSION,
                List.of(new ModState.Entry(ID, true, 0, true, first.release().sha256())));
        new ModStateStore(mods).save(enabled);

        var reloaded = bootClient.scanInstalled(Set.of(ID));
        assertEquals(1, reloaded.size());
        assertInstanceOf(InvalidModEntry.class, reloaded.getFirst());
        assertTrue(new EffectiveCatalogBuilder().build(reloaded, enabled).effective().orderedEnabled().isEmpty(),
                "Tampered official code pack must never enter the effective catalog or load classes");
        assertInstanceOf(InvalidModEntry.class, shelf.launchable().getFirst());
    }

    /** "a" needs "b", which is installed and needs "c". */
    private Entry chain(int revision, boolean withC) throws Exception {
        return withC ? firstOf(revision, "a: b", "b: c", "c:") : firstOf(revision, "a: b", "b: c");
    }

    @Test void anInstalledModCountsOnlyWhileWhatItNeedsDoesToo() throws Exception {
        chain(1, true);
        shelf.install(named(shelf.current(), "b"), new Transfer());
        assertEquals(State.AVAILABLE, named(shelf.current(), "a").state(), "c is on offer");
        Entry a = chain(2, false);
        assertEquals(State.NEEDS_MOD, a.state());
        assertEquals("c 1.0.0", a.needs(), "the mod which is really missing");

        chain(3, true);
        Snapshot installed = shelf.install(named(shelf.current(), "c"), new Transfer());
        // Repacking c can give it a different ZIP timestamp and therefore a different filename.
        String cHash = named(installed, "c").installed().sha256();
        assertEquals(State.AVAILABLE, chain(4, false).state(), "installed is enough");
        Path jar = state.resolve(cHash + ".jar");
        byte[] original = Files.readAllBytes(jar);
        Files.write(jar, new byte[1]);
        assertEquals(State.NEEDS_MOD, named(shelf.current(), "a").state(), "damaged, with nothing to repair it");
        assertEquals(State.AVAILABLE, chain(5, true).state(), "damaged, but on offer again");
        Files.write(jar, original);
        assertEquals(State.AVAILABLE, chain(6, false).state());

        var needs = Map.of("b", "1.0.0");
        Package first = pack("a", 1, "s3k", Kind.GAME, "", "[{id: b, versionRange: \">=1.0.0\"}]");
        byte[] json = new ModCatalogue(ModCatalogue.OFFICIAL_FORMAT, 7, now.plusSeconds(3600).toString(),
                List.of(first.release()), List.of(cHash), List.of(),
                List.of(official(first.release(), code, ENGINE, Map.of(), needs, ""))).encode();
        feed.put("catalogue.json", json);
        feed.put("catalogue.sig", sign(list, json));
        Entry blocked = named(shelf.refresh(new Transfer()), "a");
        assertEquals(State.NEEDS_MOD, blocked.state(), "c was withdrawn");
        var refused = assertThrows(ShelfException.class,
                () -> client(now, BUILD, "java", Set.of(), this::open).install(first.release(), null));
        assertEquals("Sample 1.0.0", refused.needs());
    }

    /** Signs what the feed holds with another list key, as after a planned change of key. */
    private void resign(KeyPair key) throws Exception { feed.put("catalogue.sig", sign(key, feed.get("catalogue.json"))); }

    private CatalogueShelf pinned(KeyPair... listKeys) {
        var lists = java.util.Arrays.stream(listKeys).map(key -> CatalogueVerifier.ed25519(key.getPublic())).toList();
        var codes = CatalogueVerifier.anyOf(List.of(
                CatalogueVerifier.ed25519(code.getPublic()), CatalogueVerifier.ed25519(spare.getPublic())));
        return new CatalogueShelf(new CatalogueClient(state, this::open, new CatalogueVerifier(CatalogueVerifier.anyOf(lists),
                codes, state), Clock.fixed(now, ZoneOffset.UTC), Set.of(), true, new CatalogueDevice(BUILD, "java")),
                null, mods, game -> true);
    }

    @Test void aPlannedChangeOfBothKeysKeepsModsAndWithdrawals() throws Exception {
        KeyPair next = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String gone = "a".repeat(64);
        publish(1, first, List.of(gone));
        var player = pinned(list, next);
        player.install(only(player.refresh(new Transfer())), new Transfer());

        // The new keys sign from here on. This player's build already knew them.
        Package second = pack(2);
        publishAll(2, List.of(official(second.release(), spare, ENGINE, Map.of())), List.of(second));
        resign(next);
        assertTrue(player.refresh(new Transfer()).offline(), "a withdrawal went missing");
        byte[] json = new ModCatalogue(ModCatalogue.OFFICIAL_FORMAT, 3, now.plusSeconds(3600).toString(),
                List.of(second.release()), List.of(gone), List.of(), List.of(official(second.release(), spare, ENGINE, Map.of()))).encode();
        feed.put("catalogue.json", json);
        resign(next);
        Entry update = only(player.refresh(new Transfer()));
        assertEquals(State.UPDATE_AVAILABLE, update.state());
        assertInstanceOf(ModDescriptor.class, player.launchable().getFirst(), "installed under the old keys");

        // A later build puts the new key first, and still reads what the old one signed.
        var later = pinned(next, list);
        assertInstanceOf(ModDescriptor.class, later.launchable().getFirst());
        later.install(only(later.refresh(new Transfer())), new Transfer());
        assertEquals("2.0.0", ((ModDescriptor) later.launchable().getFirst()).manifest().version().toString());

        // A build which never had the new key keeps what it has, and takes nothing more.
        var old = pinned(list);
        assertThrows(ShelfException.class, () -> old.refresh(new Transfer()));
    }

    @Test void aListInAFormThisBuildCannotReadStillKeepsItsWithdrawals() throws Exception {
        installFirst();
        String gone = "a".repeat(64);
        // Signed with the same key by a build which knew other fields.
        byte[] other = ("{\"formatVersion\":3,\"revision\":5,\"expires\":\"2026-12-27T00:00:00Z\",\"releases\":[{\"old\":1}],"
                + "\"revokedSha256\":[\"" + gone + "\"],\"listings\":[],\"official\":[{\"old\":1}]}").getBytes(StandardCharsets.UTF_8);
        Path saved = state.resolve("last-accepted");
        byte[] unreadable = new byte[64 + other.length];
        System.arraycopy(sign(list, other), 0, unreadable, 0, 64);
        System.arraycopy(other, 0, unreadable, 64, other.length);
        Files.write(saved, unreadable);
        shelf = shelf(now, BUILD, "java", Set.of());
        assertTrue(shelf.current().entries().isEmpty(), "offline, the marketplace still opens");
        assertInstanceOf(InvalidModEntry.class, shelf.launchable().getFirst(), "and nothing runs unchecked");

        publish(4, first, List.of(gone));
        assertTrue(shelf.refresh(new Transfer()).offline(), "an older list");
        publish(6, first, List.of());
        assertTrue(shelf.refresh(new Transfer()).offline(), "a withdrawal went missing");
        publish(5, first, List.of(gone));
        assertTrue(shelf.refresh(new Transfer()).offline(), "another list under the same number");
        assertArrayEquals(unreadable, Files.readAllBytes(saved));
        publish(6, first, List.of(gone));
        assertEquals(State.INSTALLED, only(shelf.refresh(new Transfer())).state());

        unreadable[70] ^= 1; // Not what our key signed, so what it withdrew is unknown.
        Files.write(saved, unreadable);
        fails(Failure.STORAGE, () -> shelf.refresh(new Transfer()));
    }

    @Test void whatHappensToTheListDuringADownloadIsNotADamagedDownload() throws Exception {
        for (var change : Map.of(Failure.WITHDRAWN, 1, Failure.CHANGED, 2, Failure.LIST_EXPIRED, 3).entrySet()) {
            // Each change starts from a player that has seen no list: withdrawals outlive the list that made them.
            for (var name : List.of("last-accepted", "withdrawn.sha256")) Files.deleteIfExists(state.resolve(name));
            publish(1, first, List.of());
            Entry offer = only(shelf.refresh(new Transfer()));
            var clock = new java.util.concurrent.atomic.AtomicReference<>(now);
            var moving = new Clock() {
                @Override public Instant instant() { return clock.get(); }
                @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
                @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            };
            var codeKeys = CatalogueVerifier.ed25519(code.getPublic());
            var changing = new CatalogueShelf(new CatalogueClient(state, (name, limit) -> {
                if (name.startsWith("packages/")) try {
                    byte[] jar = feed.get(name);
                    if (change.getValue() == 3) clock.set(now.plusSeconds(7200));
                    else {
                        publish(2, null, change.getValue() == 1 ? List.of(first.release().sha256()) : List.of());
                        shelf.refresh(new Transfer());
                    }
                    return new ByteArrayInputStream(jar);
                } catch (Exception failure) { throw new IOException(failure); }
                return open(name, limit);
            }, new CatalogueVerifier(CatalogueVerifier.ed25519(list.getPublic()), codeKeys, state), moving, Set.of(), true,
                    new CatalogueDevice(BUILD, "java")), null, mods, game -> true);
            fails(change.getKey(), () -> changing.install(offer, new Transfer()));
        }
    }
}
