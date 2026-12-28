package com.openggf;

import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.catalogue.SignedFeed;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.marketplace.ModShelf.State;
import com.openggf.mods.marketplace.ModShelf.Transfer;
import com.openggf.tools.modsdk.JarPackager;
import com.openggf.tools.modsdk.ProjectScaffolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A signed download from the official marketplace through real boots: loading, trust and ID ownership. */
class TestMarketplaceBoot {
    private static final String ID = "sample-game";
    @TempDir Path temp;
    private Path mods;
    private SignedFeed feed;
    private final List<URLClassLoader> loaders = new ArrayList<>();

    @BeforeEach void setUp() throws Exception {
        mods = Files.createDirectories(temp.resolve("mods"));
        feed = new SignedFeed(temp.resolve("feed"));
        Path jar = temp.resolve("sample.jar");
        Files.write(jar, TestBundledModBoot.modJar(ID, "1.0.0"));
        feed.publish(jar);
    }

    @AfterEach void cleanup() throws Exception {
        feed.close();
        ModSubsystem.clearProcess();
        for (var loader : loaders) loader.close();
    }

    private ModSubsystem boot() { return boot(BundledModSource.Locator.NONE); }

    private ModSubsystem boot(BundledModSource.Locator bundled) {
        return ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(), ModInputLimits.production(),
                (game, id) -> true, new TestBundledModBoot.Boundary(), bundled).get();
    }

    private void install() throws Exception {
        try (var first = boot()) {
            var offer = first.shelf().refresh(new Transfer()).entries().getFirst();
            first.shelf().install(offer, new Transfer());
        }
    }

    @Test void aDownloadStartsOffThenLoadsItsCodeWithoutATrustPrompt() throws Exception {
        install();
        try (var second = boot()) {
            assertTrue(second.processCatalog().effective().orderedEnabled().isEmpty());
            var screen = second.createManager(null).screen();
            screen.select(0);
            TestBundledModBoot.press(screen, TestBundledModBoot.Key.ACCEPT);
            assertFalse(screen.trustArmed());
            TestBundledModBoot.apply(screen);
        }
        assertEquals(List.of(new ModState.Entry(ID, true, 0)), new ModStateStore(mods).load().state().entries(),
                "trust comes from the signature at each start and is never saved");

        feed.turnOff(); // Playing needs the keys in the build, not the feed.
        try (var unsigned = boot()) {
            assertNull(unsigned.shelf());
            assertTrue(unsigned.processCatalog().effective().orderedEnabled().isEmpty(), "no key, no code");
        }
        feed = new SignedFeed(temp.resolve("other-feed"));
        try (var stranger = boot()) {
            assertTrue(stranger.processCatalog().effective().orderedEnabled().isEmpty(), "another key's code");
        }
    }

    @Test void theCheckedPackageIsWhatRunsAndATamperedOneDoesNot() throws Exception {
        install();
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
        Path stored;
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertEquals(List.of(ID), runtime.owners());
            assertTrue(runtime.rejectedOwners().isEmpty());
            Class<?> type = runtime.loadOwned(ID, "bundled.Mod");
            assertNotSame(getClass().getClassLoader(), type.getClassLoader());
            stored = ((ModDescriptor) boot.processCatalog().scanned().getFirst()).jarPath();
        }
        byte[] bytes = Files.readAllBytes(stored);
        bytes[bytes.length / 2] ^= 1;
        Files.write(stored, bytes);
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, false, 0))));
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertTrue(boot.processCatalog().scanned().getFirst() instanceof ModDescriptor off && !off.hasErrors(),
                    "a switched-off package is not read at the start");
            assertTrue(runtime.owners().isEmpty());
        }
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertTrue(runtime.owners().isEmpty());
            assertFalse(boot.trustedCodeOwners().contains(ID));
            assertEquals(State.UPDATE_AVAILABLE, boot.shelf().refresh(new Transfer()).entries().getFirst().state());
        }
    }

    @Test void aModThePlayerAddedKeepsItsIdAndItsOwnTrustPrompt() throws Exception {
        install();
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
        Files.write(mods.resolve("mine.jar"), TestBundledModBoot.modJar(ID, "9.0.0"));
        try (var boot = boot(); var runtime = boot.createRuntime()) {
            assertFalse(boot.trustedCodeOwners().contains(ID), "the player's own copy still asks first");
            assertTrue(runtime.owners().isEmpty());
            assertEquals(State.ID_CONFLICT, boot.shelf().current().entries().getFirst().state());
        }
    }

    @Test void builtInOfficialAndDataModsShareOneModsPageAndLoadAfterSwitchingOn() throws Exception {
        feed.publish(official("ours-on", "Kart", "Rennwagen"), official("ours-off", "Golf", "Minigolf"));
        feed.publishData(theme("song-on"), theme("song-off"));
        var bundled = bundle("built-on", "built-off");
        try (var first = boot(bundled)) {
            for (var offer : first.shelf().refresh(new Transfer()).entries()) first.shelf().install(offer, new Transfer());
        }
        var saved = new ModStateStore(mods);
        saved.save(new ModState(1, List.of(new ModState.Entry("song-on", true, 0), new ModState.Entry("built-off", false, 1),
                new ModState.Entry("ours-on", true, 2), new ModState.Entry("song-off", false, 3),
                new ModState.Entry("built-on", true, 4), new ModState.Entry("ours-off", false, 5))));

        UiMessages.selectLanguage("de");
        try (var second = boot(bundled)) {
            assertEquals(List.of("song-on", "ours-on", "built-on"), enabled(second));
            assertEquals("Rennwagen", name(second, "ours-on"));
            assertEquals("Golf", name(second, "ours-off"), "not opened at the start");
            var opened = new CountDownLatch(1);
            second.setBeforeManagerWorkerHookForTest(opened::countDown);

            var screen = second.createManager(null).screen();
            assertEquals(0, opened.getCount(), "one worker prepares all three sources");
            assertEquals(6, screen.rows().size());
            assertEquals("Minigolf", TestBundledModBoot.rowById(screen, "ours-off").label());
            for (String id : List.of("built-off", "ours-off", "song-off"))
                assertFalse(TestBundledModBoot.rowById(screen, id).enabled(), id);
            UiMessages.selectLanguage("en");
            screen.select(TestBundledModBoot.indexById(screen, "ours-off"));
            TestBundledModBoot.press(screen, TestBundledModBoot.Key.ACCEPT);
            assertFalse(screen.trustArmed(), "our signature is the trust");
            TestBundledModBoot.apply(screen);
        } finally { UiMessages.selectLanguage("en"); }
        assertTrue(saved.load().state().entries().stream().noneMatch(ModState.Entry::trusted), "trust is never saved");

        try (var third = boot(bundled); var runtime = third.createRuntime()) {
            assertEquals(List.of("song-on", "ours-on", "built-on", "ours-off"), enabled(third));
            for (String id : List.of("ours-on", "ours-off")) {
                assertTrue(third.trustedCodeOwners().contains(id), id);
                assertNotSame(getClass().getClassLoader(), runtime.loadOwned(id, "bundled.Mod").getClassLoader());
            }
            assertTrue(runtime.rejectedOwners().isEmpty());
        }
    }

    @Test void leavingTheTitleWhileTheModsPageLoadsLetsTheWorkerFinishFirst() throws Exception {
        install();
        var boot = boot(bundle("built-on", "built-off"));
        var entered = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        boot.setBeforeManagerWorkerHookForTest(() -> {
            entered.countDown();
            try { closed.await(10, TimeUnit.SECONDS); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        });
        var host = boot.createManager(null);
        assertTrue(entered.await(10, TimeUnit.SECONDS));
        boot.close();
        assertFalse(boot.bundledSourcePaths().isEmpty(), "still open for the worker");
        closed.countDown();
        assertNotNull(host.screen());
        assertNull(host.loadingError());
        assertTrue(boot.bundledSourcePaths().isEmpty(), "released once the worker is done");
        boot.close();
    }

    private static List<String> enabled(ModSubsystem boot) {
        return boot.processCatalog().effective().orderedEnabled().stream().map(mod -> mod.manifest().id()).toList();
    }

    private static String name(ModSubsystem boot, String id) {
        return boot.processCatalog().scanned().stream().filter(ModDescriptor.class::isInstance).map(ModDescriptor.class::cast)
                .filter(mod -> mod.manifest().id().equals(id)).findFirst().orElseThrow().displayName();
    }

    /** A code mod with a German name, which only a full read of the package can show. */
    private Path official(String id, String name, String german) throws Exception { return official(id, name, german, "1.0.0"); }

    private Path official(String id, String name, String german, String version) throws Exception {
        var entries = new LinkedHashMap<String, byte[]>();
        for (byte[] jar : List.of(TestBundledModBoot.modJar(id, version),
                TestBundledModBoot.modJarWithCatalog(id, version, name, german)))
            try (var in = new JarInputStream(new ByteArrayInputStream(jar))) {
                for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry())
                    entries.put(entry.getName(), in.readAllBytes());
            }
        entries.computeIfPresent("META-INF/openggf-mod.yaml", (path, yaml) ->
                (new String(yaml, StandardCharsets.UTF_8) + "entrypoint: bundled.Mod\n").getBytes(StandardCharsets.UTF_8));
        Path file = temp.resolve(id + ".jar");
        try (var out = new JarOutputStream(Files.newOutputStream(file))) {
            for (var entry : entries.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                out.write(entry.getValue());
            }
        }
        return file;
    }

    private Path theme(String id) throws Exception {
        Path jar = temp.resolve(id + ".jar");
        JarPackager.packageDirectory(new ProjectScaffolder().scaffold(temp.resolve(id), id, "example.theme", "music")
                .resolve("src/main/resources"), jar);
        return jar;
    }

    private Path jar(String version) throws Exception {
        return Files.write(temp.resolve("sample-" + version + ".jar"), TestBundledModBoot.modJar(ID, version));
    }

    private static ModDescriptor inUse(ModSubsystem boot) {
        var copies = boot.processCatalog().effective().orderedEnabled().stream().filter(mod -> mod.manifest().id().equals(ID)).toList();
        assertEquals(1, copies.size());
        return copies.getFirst();
    }

    private void assertRuns(ModSubsystem boot, String version) throws Exception {
        assertEquals(version, inUse(boot).manifest().version().toString());
        assertTrue(boot.processCatalog().scanned().stream().allMatch(ModDescriptor.class::isInstance), "nothing to warn about");
        try (var runtime = boot.createRuntime()) {
            assertTrue(runtime.rejectedOwners().isEmpty());
            assertEquals(version, runtime.loadOwned(ID, "bundled.Mod").getField("VERSION").get(null));
        }
    }

    /** The next start no longer has the mods inside the game. */
    @Test void aPlayerGetsBackTheModsTheyHadOnWithTheirOrderAndChoices() throws Exception {
        String flappy = "flappy-tails", typing = "typing-of-the-hedgehog", golf = "sonic-survivors";
        var saved = new ModStateStore(mods);
        saved.save(new ModState(1, List.of(new ModState.Entry(typing, true, 0), new ModState.Entry(golf, false, 1),
                new ModState.Entry("mine", true, 2), new ModState.Entry(flappy, true, 3))));
        feed.publish(official(typing, "Typing", "Tippen"), official(golf, "Survivors", "Survivors"), official(flappy, "Flappy", "Flappy"));
        try (var before = boot(bundle(flappy, typing, golf))) {
            assertEquals(List.of(typing, flappy), enabled(before));
            assertFalse(before.modsToGetBack());
            assertTrue(before.shelf().refresh(new Transfer()).missing().isEmpty());
        }
        List<ModShelf.Entry> offer;
        try (var after = boot()) {
            assertEquals(List.of(), enabled(after));
            assertTrue(after.modsToGetBack());
            var offline = after.shelf().current();
            assertTrue(offline.offline());
            assertEquals(List.of("Typing of the Hedgehog", "Flappy Tails"),
                    offline.missing().stream().map(ModShelf.Missing::name).toList(), "named without a connection, and only what was on");
            var online = after.shelf().refresh(new Transfer());
            offer = List.of(typing, flappy).stream().map(id -> online.entries().stream()
                    .filter(entry -> entry.id().equals(id)).findFirst().orElseThrow()).toList();

            // The second download fails. The first one counts, and the rest is still offered.
            Path package2 = temp.resolve("feed/packages").resolve(offer.getLast().offered().sha256() + ".jar");
            byte[] good = Files.readAllBytes(package2);
            Files.delete(package2);
            var part = after.shelf().installAll(offer, new Transfer());
            assertEquals(List.of(offer.getLast().name()), List.copyOf(part.failed().keySet()));
            assertEquals(List.of(flappy), part.snapshot().missing().stream().map(ModShelf.Missing::id).toList());
            var failed = org.junit.jupiter.api.Assertions.assertThrows(ModShelf.ShelfException.class,
                    () -> after.shelf().installAll(offer.subList(1, 2), new Transfer()));
            assertNotNull(failed.failure());
            Files.write(package2, good);
        }
        try (var next = boot()) {
            assertEquals(List.of(typing), enabled(next));
            var transfer = new Transfer();
            assertTrue(next.shelf().installAll(List.of(next.shelf().refresh(new Transfer()).entries().stream()
                    .filter(entry -> entry.id().equals(flappy)).findFirst().orElseThrow()), transfer).snapshot().missing().isEmpty());
            assertEquals(offer.getLast().offered().bytes(), transfer.total());
            assertEquals(transfer.total(), transfer.done());
        }
        try (var last = boot(); var runtime = last.createRuntime()) {
            assertEquals(List.of(typing, flappy), enabled(last), "on again, in the player's order");
            assertTrue(runtime.rejectedOwners().isEmpty());
            assertFalse(last.modsToGetBack());
            // Removing one is a decision, so it is not offered again.
            last.shelf().remove(last.shelf().current().entries().stream().filter(entry -> entry.id().equals(typing)).findFirst().orElseThrow());
            assertTrue(last.shelf().current().missing().isEmpty());
        }
    }

    @Test void sayingNoThanksStopsTheOfferAndChangesNothingElse() throws Exception {
        var saved = new ModStateStore(mods);
        saved.save(new ModState(1, List.of(new ModState.Entry("mine", true, 0), new ModState.Entry("flappy-tails", true, 1),
                new ModState.Entry("sitar-hero", true, 2))));
        try (var boot = boot()) {
            var missing = boot.shelf().current().missing();
            assertEquals(List.of("flappy-tails", "sitar-hero"), missing.stream().map(ModShelf.Missing::id).toList());
            assertEquals(missing.subList(1, 2), boot.shelf().forgetMissing(missing.subList(0, 1)).missing(),
                    "one the player was not shown is still to be offered");
        }
        assertEquals(List.of(new ModState.Entry("mine", true, 0), new ModState.Entry("flappy-tails", false, 1),
                new ModState.Entry("sitar-hero", true, 2)), saved.load().state().entries());
        try (var boot = boot()) {
            assertTrue(boot.modsToGetBack());
            boot.shelf().refresh(new Transfer());
        }
        try (var boot = boot()) { assertFalse(boot.modsToGetBack(), "the list has nothing for this player yet"); }
        feed.publish(official("sitar-hero", "Sitar", "Sitar"));
        try (var boot = boot()) { boot.shelf().refresh(new Transfer()); }
        try (var boot = boot()) {
            assertTrue(boot.modsToGetBack());
            boot.shelf().forgetMissing(boot.shelf().current().missing());
        }
        try (var boot = boot()) { assertFalse(boot.modsToGetBack()); }
    }

    /** Nobody is told to connect or import a file for it, and the notice comes once. A list which has it decides. */
    @Test void aHeldBackModIsExplainedOnceAndOfferedWhenAListHasIt() throws Exception {
        String held = "hello-scene", flappy = "flappy-tails";
        feed.holdBack(held);
        var saved = new ModStateStore(mods);
        var choices = List.of(new ModState.Entry(held, true, 0), new ModState.Entry(flappy, true, 1));
        saved.save(new ModState(1, choices));
        feed.publish(official(flappy, "Flappy", "Flappy"));
        try (var boot = boot()) {
            assertTrue(boot.modsToGetBack());
            assertEquals(List.of(true, false), boot.shelf().current().missing().stream().map(ModShelf.Missing::heldBack).toList(), "offline too");
            var missing = boot.shelf().refresh(new Transfer()).missing();
            assertEquals(List.of(true, false), missing.stream().map(ModShelf.Missing::heldBack).toList());
            boot.shelf().forgetMissing(missing.subList(1, 2));
        }
        try (var boot = boot()) {
            assertTrue(boot.modsToGetBack(), "though the list has nothing for this player");
            assertTrue(boot.shelf().toldHeldBack(boot.shelf().current().missing()).missing().isEmpty());
        }
        assertEquals(choices.getFirst(), saved.load().state().entries().getFirst(), "still on");
        try (var boot = boot()) { assertFalse(boot.modsToGetBack(), "said once"); }
        feed.publish(official(held, "Hello", "Hallo"));
        try (var boot = boot()) {
            assertEquals(List.of(new ModShelf.Missing(held, "Hello Scene")), boot.shelf().refresh(new Transfer()).missing());
        }
        try (var boot = boot()) { assertTrue(boot.modsToGetBack(), "now there is something to get"); }
    }

    @Test void eachListSaysForItselfWhetherItAnswered() throws Exception {
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry("flappy-tails", true, 0))));
        feed.publishData(theme("song"));
        Path list = temp.resolve("feed/catalogue.json");
        byte[] good = Files.readAllBytes(list);
        Files.delete(list);
        try (var boot = boot()) {
            var snapshot = boot.shelf().refresh(new Transfer());
            assertFalse(snapshot.offline(), "the music list answered");
            assertTrue(snapshot.feed(ModShelf.Source.OPENGGF).offline());
            assertTrue(snapshot.feed(ModShelf.Source.REVIEWED_DATA).usable());
            assertEquals(1, snapshot.missing().size());
            Files.write(list, good);
            assertTrue(boot.shelf().refresh(new Transfer()).feed(ModShelf.Source.OPENGGF).usable());
        }
    }

    /** Not the exact state: the sample needs a game, and CI has no ROMs. */
    private static void assertNothingNewer(ModShelf.Entry entry) {
        assertTrue(entry.usesBuiltIn());
        assertNull(entry.offered());
        assertNotEquals(State.UPDATE_AVAILABLE, entry.state());
    }

    private void updateBuiltIn(BundledModSource.Locator game, String version) throws Exception {
        feed.publish(jar(version));
        try (var boot = boot(game)) {
            var offer = boot.shelf().refresh(new Transfer()).entries().getFirst();
            assertEquals(State.UPDATE_AVAILABLE, offer.state());
            assertTrue(offer.usesBuiltIn());
            boot.shelf().install(offer, new Transfer());
        }
    }

    @Test void anUpdateStandsInForTheBuiltInModAndRemovingItGivesTheBuiltInOneBack() throws Exception {
        var game = bundle("1.0.0", false, ID, "other");
        var saved = new ModStateStore(mods);
        var choices = List.of(new ModState.Entry("other", true, 0), new ModState.Entry(ID, true, 1));
        saved.save(new ModState(1, choices));
        try (var boot = boot(game)) {
            var own = boot.shelf().refresh(new Transfer()).entries().getFirst();
            assertNothingNewer(own);
            assertRuns(boot, "1.0.0");
        }
        updateBuiltIn(game, "1.1.0");
        try (var boot = boot(game)) {
            assertRuns(boot, "1.1.0");
            assertEquals(List.of("other", ID), enabled(boot));
            var screen = boot.createManager(null).screen();
            assertEquals(2, screen.rows().size(), "one row for each mod");
            assertFalse(TestBundledModBoot.rowById(screen, ID).badges().contains("BUNDLED"));
            assertEquals(choices, saved.load().state().entries());
            var update = boot.shelf().current().entries().getFirst();
            assertEquals("1.0.0", update.builtIn().number());
            boot.shelf().remove(update);
        }
        assertEquals(choices, saved.load().state().entries(), "removing an update is not switching the mod off");
        try (var boot = boot(game)) {
            assertRuns(boot, "1.0.0");
            assertEquals(State.UPDATE_AVAILABLE, boot.shelf().current().entries().getFirst().state());
        }
    }

    /** Online results depend on it, and a room only compares the engine build. */
    @Test void timeAttackIsNeverReplacedEvenByANewerSignedVersion() throws Exception {
        feed.publish(Files.write(temp.resolve("time-attack.jar"), TestBundledModBoot.modJar("time-attack", "1.1.0")), jar("1.1.0"));
        var game = bundle("1.0.0", true, "time-attack", ID);
        try (var boot = boot(game)) {
            assertEquals(List.of(ID), boot.shelf().refresh(new Transfer()).entries().stream().map(ModShelf.Entry::id).toList());
        }
        try (var boot = boot(game)) {
            assertEquals(List.of("1.0.0", "1.0.0"), boot.processCatalog().effective().orderedEnabled().stream()
                    .map(mod -> mod.manifest().version().toString()).toList());
        }
    }

    /**
     * The all-mods JAR has the mods inside and also reads the live list. The player moves to it with a download,
     * then back, for a copy inside which is older than the listed one, the same and newer.
     */
    @Test void theAllModsJarShowsEachModOnceUsesItsNewestVersionAndLosesNoneOnTheWayBack() throws Exception {
        String golf = "putt-putt-paradise", flappy = "flappy-tails", held = "second-strike";
        feed.holdBack(held);
        feed.publish(official(golf, "Golf", "Golf", "1.1.0"), official(flappy, "Flappy", "Flappy", "1.1.0"));
        var saved = new ModStateStore(mods);
        var choices = List.of(new ModState.Entry(flappy, true, 0), new ModState.Entry(held, true, 1), new ModState.Entry(golf, true, 2));
        saved.save(new ModState(1, choices));
        try (var standard = boot()) {
            var offer = standard.shelf().refresh(new Transfer()).entries().stream().filter(entry -> entry.id().equals(golf)).findFirst();
            standard.shelf().install(offer.orElseThrow(), new Transfer());
        }
        for (String inside : List.of("1.0.0", "1.1.0", "1.2.0")) {
            boolean older = inside.equals("1.0.0"), newer = inside.equals("1.2.0");
            var allMods = bundle(inside, false, golf, flappy, held);
            try (var boot = boot(allMods)) {
                assertEquals(List.of(flappy, held, golf), enabled(boot));
                assertEquals(List.of(inside, inside, newer ? "1.2.0" : "1.1.0"), boot.processCatalog().effective().orderedEnabled().stream()
                        .map(mod -> mod.manifest().version().toString()).toList(), "a download is used only when it is newer");
                assertTrue(boot.processCatalog().scanned().stream().allMatch(ModDescriptor.class::isInstance), "nothing to warn about");
                assertFalse(boot.modsToGetBack());
                var shelf = boot.shelf().refresh(new Transfer());
                assertTrue(shelf.missing().isEmpty());
                assertEquals(List.of(golf, flappy), shelf.entries().stream().map(ModShelf.Entry::id).toList());
                assertEquals(!older, shelf.entries().getFirst().usesBuiltIn(), "and only then can it be removed");
                if (older) assertEquals(State.UPDATE_AVAILABLE, shelf.entries().getLast().state());
                else shelf.entries().forEach(TestMarketplaceBoot::assertNothingNewer);
                assertEquals(3, boot.createManager(null).screen().rows().size(), "one row for each mod");
            }
            try (var standard = boot()) {
                assertEquals(List.of(golf), enabled(standard), "the download is still there");
                assertEquals(List.of(flappy, held), standard.shelf().current().missing().stream().map(ModShelf.Missing::id).toList());
            }
            assertEquals(choices, saved.load().state().entries());
        }
    }

    @Test void aModWhichStartsOnStaysOnWhenItIsUpdatedAndTheChoiceToSwitchItOffIsKept() throws Exception {
        var game = bundle("1.0.0", true, ID);
        updateBuiltIn(game, "1.1.0");
        try (var boot = boot(game)) {
            assertRuns(boot, "1.1.0");
            var screen = boot.createManager(null).screen();
            screen.select(0);
            TestBundledModBoot.press(screen, TestBundledModBoot.Key.ACCEPT);
            TestBundledModBoot.apply(screen);
        }
        assertEquals(List.of(new ModState.Entry(ID, false, 0)), new ModStateStore(mods).load().state().entries());
        updateBuiltIn2(game);
        try (var boot = boot(game)) { assertTrue(enabled(boot).isEmpty()); }
    }

    /** A second update, over the first download. */
    private void updateBuiltIn2(BundledModSource.Locator game) throws Exception {
        feed.publish(jar("1.2.0"));
        try (var boot = boot(game)) {
            var offer = boot.shelf().refresh(new Transfer()).entries().getFirst();
            assertFalse(offer.usesBuiltIn());
            boot.shelf().install(offer, new Transfer());
        }
    }

    @Test void theBuiltInModRunsWheneverTheUpdateCannot() throws Exception {
        var game = bundle("1.0.0", false, ID);
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0))));
        updateBuiltIn(game, "1.1.0");
        try (var boot = boot(bundle("1.1.0", false, ID))) {
            assertRuns(boot, "1.1.0");
            assertTrue(boot.createManager(null).screen().rows().getFirst().badges().contains("BUNDLED"), "a newer game caught up");
        }

        Path stored;
        try (var boot = boot(game)) { stored = inUse(boot).jarPath(); }
        byte[] good = Files.readAllBytes(stored), bad = good.clone();
        bad[bad.length / 2] ^= 1;
        Files.write(stored, bad);
        try (var boot = boot(game)) {
            assertRuns(boot, "1.0.0");
            var repair = boot.shelf().current().entries().getFirst();
            assertEquals(State.UPDATE_AVAILABLE, repair.state());
            boot.shelf().install(repair, new Transfer());
        }
        try (var boot = boot(game)) { assertRuns(boot, "1.1.0"); }

        feed.withdraw(jar("1.1.0"));
        feed.publish(jar("1.0.0"));
        try (var boot = boot(game)) {
            var after = boot.shelf().refresh(new Transfer()).entries().getFirst();
            assertNothingNewer(after);
        }
        try (var boot = boot(game)) { assertRuns(boot, "1.0.0"); }
        feed.turnOff();
        try (var boot = boot(game)) { assertRuns(boot, "1.0.0"); }
    }

    @Test void aDamagedUpdateFoundOnTheModsPageLeavesTheBuiltInModThere() throws Exception {
        var game = bundle("1.0.0", false, ID);
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, false, 0))));
        updateBuiltIn(game, "1.1.0");
        try (var boot = boot(game)) {
            assertEquals(1, boot.createManager(null).screen().rows().size());
            var off = (ModDescriptor) boot.processCatalog().scanned().getFirst();
            assertEquals("1.1.0", off.manifest().version().toString());
            assertFalse(boot.createManager(null).screen().rows().getFirst().badges().contains("BUNDLED"));
        }
        try (var boot = boot(game)) {
            var off = (ModDescriptor) boot.processCatalog().scanned().getFirst();
            byte[] bytes = Files.readAllBytes(off.jarPath());
            bytes[bytes.length / 2] ^= 1;
            Files.write(off.jarPath(), bytes);
            var screen = boot.createManager(null).screen();
            assertEquals(1, screen.rows().size());
            assertTrue(screen.rows().getFirst().badges().contains("BUNDLED"));
            screen.select(0);
            TestBundledModBoot.press(screen, TestBundledModBoot.Key.ACCEPT);
            assertFalse(screen.trustArmed());
            TestBundledModBoot.apply(screen);
        }
        try (var boot = boot(game)) { assertRuns(boot, "1.0.0"); }
    }

    @Test void savingAnotherChoiceKeepsThatOfAModWhichCannotRunNow() throws Exception {
        install();
        var game = bundle("1.0.0", false, "other");
        new ModStateStore(mods).save(new ModState(1, List.of(new ModState.Entry(ID, true, 0), new ModState.Entry("other", false, 1))));
        Path stored;
        try (var boot = boot(game)) { stored = inUse(boot).jarPath(); }
        byte[] good = Files.readAllBytes(stored), bad = good.clone();
        bad[bad.length / 2] ^= 1;
        Files.write(stored, bad);
        try (var boot = boot(game)) {
            var screen = boot.createManager(null).screen();
            screen.select(TestBundledModBoot.indexById(screen, "other"));
            TestBundledModBoot.press(screen, TestBundledModBoot.Key.ACCEPT);
            TestBundledModBoot.apply(screen);
        }
        Files.write(stored, good);
        try (var boot = boot(game)) { assertEquals(Set.of(ID, "other"), Set.copyOf(enabled(boot))); }
    }

    private BundledModSource.Locator bundle(String... ids) throws Exception {
        return bundle("1.0.0", false, ids);
    }

    private BundledModSource.Locator bundle(String version, boolean startsOn, String... ids) throws Exception {
        Path root = Files.createTempDirectory(temp, "engine-");
        var entries = new ArrayList<BundledModManifest.Entry>();
        for (String id : ids) {
            byte[] jar = id.equals(ID) ? TestBundledModBoot.modJar(id, version)
                    : TestBundledModBoot.modJarWithCatalog(id, version, id, id);
            Path file = root.resolve(BundledModManifest.EMBEDDED_PREFIX + id + ".jar");
            Files.createDirectories(file.getParent());
            Files.write(file, jar);
            entries.add(new BundledModManifest.Entry(id, SemanticVersion.parse(version), id + ".jar",
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar)), jar.length, startsOn));
        }
        Path manifest = root.resolve(BundledModManifest.RESOURCE);
        Files.createDirectories(manifest.getParent());
        Files.write(manifest, new BundledModManifest(entries).toJson());
        var resources = new URLClassLoader(new URL[] {root.toUri().toURL()}, null);
        loaders.add(resources);
        return new BundledModSource.Locator() {
            @Override public BundledModSource open(ModInputLimits limits) { return openForBoot(limits, null, null); }
            @Override public BundledModSource openForBoot(ModInputLimits limits, Set<String> on, Set<String> off) {
                return BundledModSource.openDeferred(resources, Optional.empty(), temp.resolve("cache"), limits, on, off);
            }
        };
    }
}
