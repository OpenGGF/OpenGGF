package com.openggf.mods.ui;

import com.openggf.ModManagerScreenHost;
import com.openggf.control.InputHandler;
import com.openggf.control.TouchMenuPointer;
import com.openggf.game.MenuChrome;
import com.openggf.game.session.PatternWindowState;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.HostWindow.TouchAction;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModManifest;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.ModType;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestModDiscoverScreen {
    @TempDir Path root;
    private final List<Ink> drawn = new ArrayList<>();
    private ModManagerScreen screen;
    private PixelFont shelfFont;

    @Test void browsingDoesNotChangeTheDraftAndShowInModsSelectsTheExactInstalledRow() {
        var local = mod("local", "Sky", "s2", "Local version");
        var sky = mod("eggmans-sky", "Sky", "s3k", "Visit other planets");
        var game = mod("flappy-tails", "Flight", "s3k", "Fly through the sky");
        open(List.of(local, sky, game), Set.of(sky, game), true);
        press(Key.ACCEPT); // Dirty draft on the unbundled row.
        var draft = screen.pendingState();
        assertTrue(draft.entries().getFirst().enabled());
        press(Key.RIGHT, Key.LEFT, Key.LEFT, Key.ACCEPT);
        assertTrue(render().containsAll(List.of("Bundled with OpenGGF", "1 / 2", "Flight", "Sky")));
        assertFalse(render().contains("Local version"));
        press(Key.LEFT); // Last populated category.
        assertTrue(render().containsAll(List.of("Adventures", "Visit other planets", "1 / 1")));
        assertTrue(render().stream().anyMatch(line -> line.startsWith("After Apply, find its card")), render().toString());
        press(Key.DETAILS);
        assertTrue(render().containsAll(List.of("Show in Mods", "Visit other planets", "By Alice, Bob  v1.2.3")));
        press(Key.BACK, Key.BACK);
        assertTrue(render().contains("MOD MANAGER"));
        assertEquals(0, screen.selectedIndex());
        assertEquals(draft, screen.pendingState());
        assertFalse(screen.closeRequested());

        press(Key.ACCEPT);
        assertTrue(render().containsAll(List.of("2 / 2", "Visit other planets")));
        press(Key.ACCEPT);
        screen.update(Key.ACCEPT); // Show in Mods.
        screen.update(Key.ACCEPT); // Holding confirm must not toggle the highlighted mod.
        assertTrue(render().contains("MOD MANAGER"));
        assertEquals(1, screen.selectedIndex());
        assertEquals(draft, screen.pendingState());
        assertFalse(screen.consumeActivationRequested());
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test void theCurrentGameAndTheBundleSourceBothLimitWhatAppears() {
        var shared = mod("time-attack", "Race", "any", "Against a ghost");
        var game = mod("emerald-remix", "Remix", "s2", "A new zone");
        var local = mod("boss-rush", "Local", "s2", "Locally installed");
        var damaged = new ModDescriptor(Path.of("broken.jar"), mod("broken", "Broken", "s2", "Broken").manifest(),
                "b".repeat(64), false, List.of(new ModFinding(ModFindingSeverity.ERROR, "BROKEN", "Invalid", null)));
        open(List.of(shared, game, local, damaged), Set.of(shared, game, damaged), false);
        screen.setGameFilter("s1");
        click("Discover");
        assertTrue(render().containsAll(List.of("1 / 1", "Race", "Against a ghost")));
        assertFalse(render().contains("Remix"));
        assertFalse(render().contains("All categories"));
        press(Key.ACCEPT, Key.ACCEPT, Key.ACCEPT);
        assertTrue(render().contains("MOD DETAILS"), "A fixed launch remains read-only after the handoff");
        press(Key.BACK);
        screen.setGameFilter("s2");
        click("Discover");
        assertTrue(render().containsAll(List.of("1 / 2", "Race", "Remix")));
        assertFalse(render().contains("Local"));
        assertFalse(render().contains("Broken"));
        screen.setGameFilter("s3k");
        assertTrue(render().contains("MOD MANAGER"), "Changing scope invalidates old row indices");

        open(List.of(local, damaged), Set.of(damaged), true);
        assertFalse(render().contains("Discover"));
        assertTrue(render().containsAll(List.of("Details", "Order", "Notices", "Apply")));
    }

    @Test void aHorizontalSwipeChangesCategoryWithoutChangingTheLoadOrder() {
        var flight = mod("flappy-tails", "Flight", "s3k", "Fly through the sky");
        var sky = mod("eggmans-sky", "Sky", "s3k", "Visit other planets");
        open(List.of(sky, flight), Set.of(sky, flight), true);
        var draft = screen.pendingState();
        click("Discover");
        assertTrue(render().containsAll(List.of("1 / 2", "Fly through the sky")), "Browse starts in name order");
        var host = new ModManagerScreenHost(screen);
        var input = new InputHandler();
        var pointer = new TouchMenuPointer();
        pointer.touch(input, 1, TouchAction.DOWN, 270, 80, 1);
        pointer.touch(input, 1, TouchAction.UP, 70, 80, 1);
        host.update(input);
        input.update();
        host.update(input);
        assertTrue(render().containsAll(List.of("Arcade", "Flight", "1 / 1")));
        assertFalse(render().contains("Sky"));
        press(Key.BACK);
        assertEquals(draft, screen.pendingState());
        assertEquals(0, screen.selectedIndex());
    }

    @Test void pointerAndWheelCanReachTheEndOfLongTextAndReturnToTheSameListing() {
        List<ModDescriptor> mods = new ArrayList<>();
        for (int i = 0; i < 8; i++) mods.add(mod("pack-" + i, "Game " + i, "s2",
                "A long description with a grapheme e\u0301. ".repeat(40) + "Last line"));
        open(mods, Set.copyOf(mods), true);
        screen.setCartridgeAvailability(Map.of("s2", false));
        click("Discover");
        wheel(-7);
        assertTrue(render().containsAll(List.of("8 / 8", "Game 7", "NO ROM")));
        click("Game 7");
        assertTrue(render().containsAll(List.of("S2 ROM missing", "Locate ROM", "Show in Mods")));
        assertFalse(render().contains("Last line"));
        wheel(-100);
        assertTrue(String.join(" ", render()).contains("Last line"));
        click("Locate ROM");
        assertEquals("s2", screen.consumeLocateRomRequest());
        assertNull(screen.consumeLocateRomRequest());
        screen.setCartridgeAvailability(Map.of("s2", true));
        assertFalse(render().contains("Locate ROM"));
        assertTrue(render().contains("S2 ROM found"));
        click("Back");
        assertTrue(render().containsAll(List.of("8 / 8", "Game 7")));
        click("Game 7");
        click("Show in Mods");
        assertEquals(7, screen.selectedIndex());
        assertTrue(screen.visibleRows().stream().anyMatch(row -> row.identity().equals("pack-7")));
        assertFalse(screen.restartRequired());
    }

    @Test void curatedBundledListingShowsCreatorKitGuidanceWhilePreservingLaunchAndDraft() {
        var mica = mod("mica-and-talon", "MICA and TALON", "any", "Original character example.");
        var timeAttack = mod("time-attack", "Time Attack", "any", "Race against ghosts.");
        open(List.of(mica, timeAttack), Set.of(mica, timeAttack), true);
        var initialDraft = screen.pendingState();
        click("Discover");

        // MICA and TALON sorts first and carries the SOURCE tag; launch subtitle remains intact.
        var shelf = render();
        assertTrue(shelf.containsAll(List.of("MICA and TALON", "SOURCE",
                "Once enabled, choose a player in Game Setup.")));

        // Moving to an unlisted bundled mod (Time Attack) drops the SOURCE tag.
        press(Key.DOWN);
        var unlistedShelf = render();
        assertTrue(unlistedShelf.contains("Time Attack"));
        assertFalse(unlistedShelf.contains("SOURCE"));
        press(Key.ACCEPT);
        assertFalse(String.join(" ", render()).contains("EDIT IN CREATOR KIT"));
        press(Key.BACK, Key.UP);

        // Open Details on MICA and TALON, jump via Details key, and scroll through every Creator Kit field.
        press(Key.ACCEPT);
        var topDetails = String.join(" ", render());
        assertTrue(topDetails.contains("EDIT IN CREATOR KIT"));
        assertTrue(topDetails.contains("Show in Mods"));

        StringBuilder allPages = new StringBuilder(topDetails);
        press(Key.DETAILS); // Jump directly to the Creator Kit section heading.
        allPages.append('\n').append(String.join(" ", render()));
        for (int step = 0; step < 30; step++) {
            wheel(-2);
            allPages.append('\n').append(String.join(" ", render()));
        }
        String complete = allPages.toString().replace("/ ", "/");
        assertTrue(complete.contains("Raiscan"), "Extra music credit must be shown");
        assertTrue(complete.contains("MIT License"), "Licence notice must be preserved");
        assertTrue(complete.contains("examples/mica-and-talon/LICENSE"));
        assertTrue(complete.contains("creator-kit.json"), "Matching Creator Kit identity guidance must be shown");
        assertTrue(complete.contains("audio-manifest.yaml"), "Easy audio edit file must be named");
        assertTrue(complete.contains("s2-hud.png"), "Easy art edit file must be named");
        assertTrue(complete.contains("build_project.py"), "Offline build command must be shown");
        assertTrue(complete.contains("--testkit"), "Offline test command must be shown");
        assertTrue(complete.contains("discover-examples.md"), "Offline guide path must be shown");

        // Show in Mods hands off cleanly without mutating the draft or writing modstate.json.
        click("Show in Mods");
        assertTrue(render().contains("MOD MANAGER"));
        assertEquals(0, screen.selectedIndex());
        assertEquals(initialDraft, screen.pendingState());
        assertFalse(screen.consumeActivationRequested());
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test void substantialCuratedExampleRetainsLocateRomAndRejectsOnlineOrLocalImpostors() {
        var flappy = mod("flappy-tails", "Flappy Tails", "s3k", "Tails flaps through five zones.");
        var localCuratedId = new ModDescriptor(Path.of("mods/local-hello-scene.jar"),
                mod("hello-scene", "Local Hello", "s3k", "User-installed impostor.").manifest(),
                "c".repeat(64), true, List.of());
        open(List.of(localCuratedId, flappy), Set.of(flappy), true);
        screen.setCartridgeAvailability(Map.of("s3k", false));
        click("Discover");
        assertTrue(render().containsAll(List.of("1 / 1", "Flappy Tails", "SOURCE")));
        assertFalse(render().contains("Local Hello"));
        press(Key.ACCEPT);
        assertTrue(render().containsAll(List.of("S3K ROM missing", "Locate ROM", "Show in Mods")));
        StringBuilder flappyDetails = new StringBuilder(String.join(" ", render()));
        for (int step = 0; step < 25; step++) {
            press(Key.DOWN);
            flappyDetails.append('\n').append(String.join(" ", render()));
        }
        String text = flappyDetails.toString().replace("/ ", "/");
        assertTrue(text.contains("Zone.java"));
        assertTrue(text.contains("flappy-tails/README.md"));
        assertTrue(text.contains("--s3k"));
        click("Locate ROM");
        assertEquals("s3k", screen.consumeLocateRomRequest());

        // A non-manager row cannot claim the matching Creator Kit sources by ID alone.
        var unownedListing = new ModDiscoverScreen.Listing(-1, flappy.manifest(),
                new ModManagerScreen.RowView("flappy-tails", "Flappy Tails", "S3K", false, true, false,
                        List.of("BUNDLED")));
        // Direct ModDiscoverScreen provenance test: online & local listings with curated IDs get no lesson.
        var onlineListing = new ModDiscoverScreen.Listing(-1, new PlayerModBrowser.Card(
                "flappy-tails", "Flappy Tails", "1.0", "Author", "Online", "s3k",
                new PlayerModBrowser.Offer(125, true, false, false)), null);
        var localListing = new ModDiscoverScreen.Listing(0, flappy.manifest(),
                new ModManagerScreen.RowView("flappy-tails", "Flappy Tails", "S3K", false, true, false, List.of()));
        var sink = ModManagerScreenHost.textSink(new PixelFont() {
            @Override public void beginMegaBatch() { }
            @Override public void endMegaBatch() { }
            @Override public int measureWidth(String value, float scale) { return MenuPixelFont.textWidth(value, scale); }
            @Override public void drawText(String value, int x, int y, float scale, float r, float g, float b, float a) {
                assertTrue(x >= 0 && x + measureWidth(value, scale) <= 320, value);
                assertTrue(y >= 0 && y + MenuPixelFont.glyphLineHeight(scale) <= 224, value);
                drawn.add(new Ink(value, x, y));
            }
        });
        for (var impostor : List.of(unownedListing, onlineListing, localListing)) {
            var direct = new ModDiscoverScreen(List.of(impostor), null);
            drawn.clear();
            direct.render(sink, Map.of("s3k", true), ModManagerScreen.MenuInput.NEUTRAL, 0);
            assertFalse(drawn.stream().map(Ink::value).toList().contains("SOURCE"));
            direct.update(ModManagerScreen.MenuInput.NEUTRAL, 0, 0, true, false, false, Map.of("s3k", true));
            drawn.clear();
            direct.render(sink, Map.of("s3k", true), ModManagerScreen.MenuInput.NEUTRAL, 0);
            String rendered = drawn.stream().map(Ink::value).collect(Collectors.joining(" "));
            assertFalse(rendered.contains("EDIT IN CREATOR KIT"));
            assertFalse(rendered.contains("build_project.py"));
        }
    }

    @Test void translatedTabsKeepTheirCountAndRowsShareOneTextCentre() {
        open(List.of(), Set.of(), true);
        String before = UiMessages.locale().toLanguageTag();
        try {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                String discover = UiMessages.text("menu.mods.discover.title");
                String installed = UiMessages.text("menu.mods.catalogue.installed") + " 26";
                var header = new DiscoverShelfView.Header("Mods", 26, "S3K", true);
                var row = new DiscoverShelfView.Row("s2", "Name", "Kind", "State", MenuChrome.GREEN,
                        "Author", "Description", MenuChrome.Icon.PLAY);
                for (boolean touch : List.of(false, true)) {
                    drawn.clear();
                    new DiscoverShelfView(touch).render(shelfFont, header, true, List.of(row), 0, 0,
                            false, "", "", List.of(), false, 180);
                    var tabs = drawn.stream().filter(ink -> ink.y() == 10).toList();
                    var first = tabs.stream().filter(ink -> ink.value().equals(discover)).findFirst().orElseThrow();
                    var second = tabs.stream().filter(ink -> ink.value().equals(installed)).findFirst().orElseThrow();
                    assertTrue(first.x() + MenuChrome.compactWidth(discover) < second.x(), language.tag());
                    assertTrue(second.x() + MenuChrome.compactWidth(installed) < 297 - MenuChrome.compactWidth("S3K"),
                            language.tag());
                    var columns = drawn.stream().filter(ink -> ink.y() > 110 &&
                            List.of("S2", "Name", "Kind", "State").contains(ink.value())).toList();
                    assertEquals(4, columns.size(), language.tag());
                    assertEquals(1, columns.stream().map(Ink::y).distinct().count(), language.tag());
                }
            }
        } finally {
            UiMessages.selectLanguage(before);
        }
    }

    /** The picture the title draws in the card once it had time to load, or null for the icon. */
    private byte[] card() throws Exception {
        for (int i = 0; i < 200; i++, Thread.sleep(2)) {
            press(ModManagerScreen.MenuInput.NEUTRAL);
            render();
            var image = screen.screenshot();
            if (image != null) {
                assertTrue(screen.showingCover());
                return image.rgba();
            }
        }
        return null;
    }

    @Test void theModsInEveryDownloadShowTheirCoversOnEveryPageWithoutTheMarketplace() throws Exception {
        var market = mock(ModShelf.class);
        for (String id : List.of("time-attack", "boss-rush", "mica-and-talon")) {
            byte[] approved = ModCatalogueScreen.image(TestShippedCovers.approved(id)).rgba();
            var mod = mod(id, id, "any", "Ours");
            open(List.of(mod), Set.of(mod), true);
            screen.connectShelf(market, new ModShelf.Snapshot(List.of(), true, false), shelfFont,
                    () -> CompletableFuture.completedFuture(null));
            assertArrayEquals(approved, card(), id + " in Installed");
            press(Key.RIGHT);
            assertTrue(render().contains("Built in"));
            assertArrayEquals(approved, card(), id + " in Discover");
            press(Key.ACCEPT);
            assertTrue(render().contains("v1.2.3"));
            assertArrayEquals(approved, card(), id + " in its details");
            screen.close();

            open(List.of(mod), Set.of(), true); // The player's own file with the same ID.
            screen.connectShelf(market, new ModShelf.Snapshot(List.of(), true, false), shelfFont,
                    () -> CompletableFuture.completedFuture(null));
            assertNull(card());
            screen.close();
        }
        verifyNoInteractions(market);
    }

    @Test void sitarHeroKeepsItsMusicCategoryAcrossInstalledAndDiscover() {
        var mod = mod("sitar-hero", "Sitar Hero", "any", "Play music");
        open(List.of(mod), Set.of(mod), true);
        screen.connectShelf(mock(ModShelf.class), new ModShelf.Snapshot(List.of(), false, false), shelfFont,
                () -> CompletableFuture.completedFuture(null));
        assertTrue(render().contains("Music"));
        press(Key.RIGHT);
        assertTrue(render().contains("Music"));
        press(Key.ACCEPT);
        assertTrue(render().contains("v1.2.3"));
    }

    @Test void builtInKeepsItsManagerRowAndLessonWhenAnOnlineIdCollides() {
        var builtIn = new ModDiscoverScreen.Listing(4, mod("flappy-tails", "Flight", "s3k", "Fly").manifest(),
                new ModManagerScreen.RowView("flappy-tails", "Flight", "S3K", false, true, false, List.of("BUNDLED")));
        var conflict = new ModShelf.Entry("flappy-tails", ModShelf.Source.REVIEWED_DATA, ModShelf.Kind.MUSIC,
                "Other", "Not the example", List.of(), "s3k", null, List.of(), null, null, null,
                ModShelf.State.ID_CONFLICT, false, "");
        var snapshot = new ModShelf.Snapshot(List.of(conflict), false, false);
        var page = new ModShelfScreen(List.of(builtIn), snapshot, Set.of(), 1, "flappy-tails");
        assertSame(builtIn, page.selected().local());
        assertEquals("Built in", page.selected().row(false, snapshot, Map.of("s3k", true)).state());
        page.update(ModManagerScreen.MenuInput.NEUTRAL, false, 0, 1, false, false);
        assertSame(builtIn, page.selected().local());
        assertTrue(page.selected().local().lesson().isPresent());
    }

    @Test void connectedDiscoverKeepsLessonsAndDoesNotReplaceADirtyDraft() {
        var game = mod("flappy-tails", "Flight", "s3k", "Fly");
        open(List.of(game), Set.of(game), true);
        var market = mock(ModShelf.class);
        screen.connectShelf(market, new ModShelf.Snapshot(List.of(), false, false), shelfFont,
                () -> CompletableFuture.completedFuture(null));
        click("Discover");
        assertTrue(render().containsAll(List.of("Built in", "Flight")));
        press(Key.ACCEPT);
        assertTrue(render().contains("Turn on"));
        press(Key.DETAILS, Key.ACCEPT);
        assertTrue(render().contains("Show in Mods"));
        press(Key.BACK, Key.BACK);
        assertTrue(render().contains("Built in"));
        press(Key.RIGHT);
        press(Key.ACCEPT);
        var draft = screen.pendingState();
        assertTrue(draft.entries().getFirst().enabled());
        click("Discover");
        assertFalse(render().contains("Built in"));
        assertEquals(draft, screen.pendingState());
        verifyNoInteractions(market);
    }

    @Test void installedDetailsAndMoreShareTheDraftAndKeepTheManagerReport() {
        var mod = mod("my-pack", "Island Music", "s3k", "Music for the islands");
        open(List.of(mod), Set.of(), true);
        var market = mock(ModShelf.class);
        screen.connectShelf(market, new ModShelf.Snapshot(List.of(), false, false), shelfFont,
                () -> CompletableFuture.completedFuture(null));
        assertTrue(render().containsAll(List.of("Discover", "Installed 1", "Island Music", "Off")));
        press(Key.DETAILS, Key.ACCEPT);
        assertTrue(render().containsAll(List.of("Turn on", "Requires Sonic 3 & Knuckles")));
        press(Key.DETAILS, Key.ACCEPT);
        assertTrue(render().contains("MOD DETAILS"));
        press(Key.BACK);
        click("Island Music");
        click("Turn on");
        assertTrue(screen.pendingState().entries().getFirst().enabled());
        press(Key.LEFT);
        assertTrue(render().contains("On"));
        press(Key.DETAILS);
        assertTrue(render().containsAll(List.of("Details", "Order", "Notices", "Apply")));
        press(Key.BACK, Key.BACK);
        assertFalse(screen.closeRequested());
        verifyNoInteractions(market);
    }

    @Test void withdrawnDownloadsRemainReachableWithoutAnEditableDescriptor() {
        open(List.of(), Set.of(), true);
        var removed = new ModShelf.Entry("old-pack", ModShelf.Source.REVIEWED_DATA, ModShelf.Kind.MUSIC,
                "Retired music", "Album", List.of(), "s2", null, List.of(), null,
                new ModShelf.Version("1.0", 10, "a".repeat(64)), null, ModShelf.State.WITHDRAWN, false, "");
        var market = mock(ModShelf.class);
        screen.connectShelf(market, new ModShelf.Snapshot(List.of(removed), false, false), shelfFont,
                () -> CompletableFuture.completedFuture(null));
        assertTrue(render().containsAll(List.of("Retired music", "Withdrawn")));
        press(Key.ACCEPT);
        assertTrue(render().contains("Remove"));
        press(Key.ACCEPT, Key.BACK, Key.BACK);
        assertTrue(render().contains("Withdrawn"));
        verifyNoInteractions(market);
    }

    @Test void anEmptyManagerCanImportAndRequestATitleReloadWithoutNetwork() throws Exception {
        open(List.of(), Set.of(), true);
        var market = mock(ModShelf.class);
        var empty = new ModShelf.Snapshot(List.of(), true, false);
        var picker = new CompletableFuture<com.openggf.platform.PickedModPackage>();
        var file = root.resolve("official.jar");
        var imported = new ModShelf.Entry("theme", ModShelf.Source.REVIEWED_DATA, ModShelf.Kind.MUSIC,
                "Theme", "Music", List.of(), "any", null, List.of(), null,
                new ModShelf.Version("1.0", 10, "a".repeat(64)), null, ModShelf.State.INSTALLED, true, "");
        when(market.importFile(eq(file), any()))
                .thenReturn(new ModShelf.Batch(new ModShelf.Snapshot(List.of(imported), true, false), java.util.Map.of()));
        screen.connectShelf(market, empty, shelfFont, () -> picker);
        press(Key.ACCEPT);
        assertTrue(render().contains("Refresh"));
        press(Key.RIGHT, Key.ACCEPT);
        verifyNoInteractions(market);
        picker.complete(() -> file);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (screen.reloadSelection() == null && System.nanoTime() < deadline) {
            screen.update(ModManagerScreen.MenuInput.NEUTRAL);
            Thread.sleep(5);
        }
        assertEquals("theme", screen.reloadSelection());
        assertTrue(screen.consumeActivationRequested());
        verify(market, never()).refresh(any());
    }

    private static ModDescriptor mod(String id, String name, String game, String description) {
        boolean code = "any".equals(game);
        var manifest = new ModManifest(1, id, name, SemanticVersion.parse("1.2.3"), List.of("Alice", "Bob"),
                description, VersionRange.parse("*"), ModType.PATCH, game, code ? "sample.Mod" : null,
                List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(Path.of(id + ".jar"), manifest, "a".repeat(64), code, List.of());
    }

    private void open(List<ModDescriptor> mods, Set<ModDescriptor> bundled, boolean editable) {
        var catalog = new EffectiveCatalogBuilder().build(mods, ModState.EMPTY);
        var editor = editable ? new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(root))
                : PendingModStateEditor.readOnly(ModState.EMPTY, catalog.scanned());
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
        shelfFont = font;
        screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), ModManagerScreenHost.textSink(font),
                PatternWindowState.EMPTY, bundled.stream().map(ModDescriptor::sourcePath).collect(Collectors.toSet()));
    }

    private record Ink(String value, int x, int y) { }

    private List<String> render() {
        drawn.clear();
        screen.render();
        return drawn.stream().map(Ink::value).toList();
    }

    private void click(String label) {
        render();
        var target = drawn.stream().filter(ink -> ink.value().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + label + " in " + drawn));
        press(new ModManagerScreen.MenuInput() {
            @Override public int pointerX() { return target.x() + 1; }
            @Override public int pointerY() { return target.y() + 1; }
            @Override public boolean pointerClick() { return true; }
        });
    }

    private void wheel(int delta) {
        press(new ModManagerScreen.MenuInput() { @Override public int wheel() { return delta; } });
    }

    private enum Key implements ModManagerScreen.MenuInput {
        UP, DOWN, RIGHT, LEFT, DETAILS, ACCEPT, BACK;
        @Override public boolean menuUp() { return this == UP; }
        @Override public boolean menuDown() { return this == DOWN; }
        @Override public boolean menuRight() { return this == RIGHT; }
        @Override public boolean menuLeft() { return this == LEFT; }
        @Override public boolean menuDetails() { return this == DETAILS; }
        @Override public boolean menuAccept() { return this == ACCEPT; }
        @Override public boolean menuBack() { return this == BACK; }
    }

    private void press(ModManagerScreen.MenuInput... keys) {
        for (var key : keys) {
            screen.update(key);
            screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        }
    }
}
