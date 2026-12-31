package com.openggf.mods.ui;

import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.game.TouchMenuFooter;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.marketplace.ModShelf.*;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.platform.image.PixelImage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.openggf.mods.ui.ModShelfScreen.Result.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestModShelfScreen {
    private static final Version VERSION = new Version("1.0", 1000, "a".repeat(64));
    private static final Screenshot FIRST = new Screenshot("b".repeat(64), 200, 104, 60);
    private static final Screenshot SECOND = new Screenshot("c".repeat(64), 300, 104, 60);

    private static Entry entry(String id, State state, Screenshot cover) {
        boolean installed = state == State.INSTALLED || state == State.UPDATE_AVAILABLE;
        return new Entry(id, cover == null ? Source.REVIEWED_DATA : Source.OPENGGF,
                cover == null ? Kind.MUSIC : Kind.GAME, id, "Summary", List.of("Artist"), "s3k",
                cover, List.of(), VERSION, installed ? VERSION : null, null, state, installed,
                state == State.NEEDS_GAME ? "s3k" : "");
    }

    private static ModShelfScreen screen(Entry... entries) {
        return new ModShelfScreen(List.of(), new Snapshot(List.of(entries), false, false), Set.of(), 0, null);
    }

    private static MenuInput tap(int x, int y) {
        return new MenuInput() {
            @Override public boolean pointerClick() { return true; }
            @Override public int pointerX() { return x; }
            @Override public int pointerY() { return y; }
        };
    }

    @Test void backOnATouchShelfClosesItEvenWhenThereAreModsToOpen() {
        var input = new InputHandler();
        InputHandlerInternalAccess.noteTouch(input);
        var footer = new TouchMenuFooter();
        try (var page = screen(entry("A", State.AVAILABLE, FIRST), entry("B", State.INSTALLED, SECOND))) {
            footer.draw(input, () -> page.render(mock(PixelFont.class), true, MenuInput.NEUTRAL, Map.of(), 0));
            assertTrue(footer.tap(input, 400, 40 + 300, 214));
            assertEquals(CLOSE, page.update(MenuInput.NEUTRAL, true, 0, 0, false,
                    com.openggf.control.MenuInput.back(input)));
        }
    }

    @Test void compatibleFirstAndTouchRowsUseTheRenderedHeight() {
        var installed = entry("A", State.INSTALLED, FIRST);
        var pack = entry("B", State.AVAILABLE, null);
        var official = entry("C", State.AVAILABLE, SECOND);
        var screen = screen(official, installed, pack);
        assertSame(pack, screen.selected().entry());
        assertEquals(SEARCH, screen.update(tap(40, 115), false, 0, 0, false, false));
        assertEquals(DETAILS, screen.update(tap(40, 178), true, 0, 0, false, false));
        assertSame(pack, screen.selected().entry());
        assertEquals(DETAILS, screen.update(tap(40, 178), false, 0, 0, false, false));
        assertSame(official, screen.selected().entry());
        assertEquals(DETAILS, screen.update(tap(20, 60), false, 0, 0, false, false));
        assertEquals(INSTALLED, screen.update(tap(148, 15), false, 0, 0, false, false));
        assertEquals(INSTALLED, screen.update(MenuInput.NEUTRAL, false, -1, 0, false, false));
        assertEquals(CLOSE, screen.update(MenuInput.NEUTRAL, false, 0, 0, false, true));
    }

    @Test void aBuiltInModShowsItselfUntilTheMarketplaceHasANewerVersion() {
        var row = new ModManagerScreen.RowView("kart", "Kart", "", true, true, false, List.of("BUNDLED"));
        var local = new ModDiscoverScreen.Listing(0, TestDiscoverExampleLessons.manifest("kart", "Kart", "any"), row);
        var newer = new Version("2.0", 1000, "d".repeat(64));
        for (var offered : new Version[] {null, newer}) {
            var entry = new Entry("kart", Source.OPENGGF, Kind.GAME, "Kart", "Race", List.of("OpenGGF"), "any", FIRST, List.of(),
                    offered, VERSION, null, offered == null ? State.INSTALLED : State.UPDATE_AVAILABLE, true, "", List.of(), "", VERSION);
            var snapshot = new Snapshot(List.of(entry), false, false);
            try (var screen = new ModShelfScreen(List.of(local), snapshot, Set.of(), 1, null)) {
                assertEquals(offered == null ? "Built in" : "Update", screen.selected().row(true, snapshot, Map.of()).state());
                screen.update(MenuInput.NEUTRAL, false, 0, 1, false, false);
                assertEquals("kart", screen.selected().id(), "one card");
            }
        }
    }

    @Test void emptyStillAllowsInstalledAndBack() {
        var screen = screen();
        assertNull(screen.selected());
        assertEquals(NONE, screen.update(MenuInput.NEUTRAL, false, 0, 1, true, false));
        assertEquals(INSTALLED, screen.update(MenuInput.NEUTRAL, false, 1, 0, false, false));
        assertEquals(CLOSE, screen.update(MenuInput.NEUTRAL, false, 0, 0, false, true));
    }

    @Test void anUpdateThatCannotBeFetchedNowLeavesTheInstalledModLookingPlayable() {
        var game = entry("other", State.UPDATE_AVAILABLE, FIRST);
        for (var snapshot : List.of(new Snapshot(List.of(game), true, false), new Snapshot(List.of(game), false, true))) {
            var item = new ModShelfScreen.Item(null, game);
            assertEquals("Installed", item.row(false, snapshot, Map.of()).state());
            assertEquals("On", item.row(true, snapshot, Map.of()).state());
            assertEquals("Off", InstalledShelf.row(item, false, snapshot, Map.of()).state());
            assertEquals("S3K ROM found", ModShelfScreen.header(snapshot, Map.of("s3k", true), 1, true).found());
        }
        var online = new Snapshot(List.of(game), false, false);
        assertEquals("Update", new ModShelfScreen.Item(null, game).row(true, online, Map.of()).state());
    }

    @Test void offlineDoesNotHideInstalledOrClaimNewDownloadsArePossible() {
        var pack = entry("flappy-tails", State.AVAILABLE, null);
        var game = entry("other", State.INSTALLED, FIRST);
        var snapshot = new Snapshot(List.of(pack, game), true, false);
        var screen = new ModShelfScreen(List.of(), snapshot, Set.of("other"), 1, "other");
        assertSame(game, screen.selected().entry());
        assertEquals("On", screen.selected().row(true, snapshot, Map.of()).state());
        screen.update(MenuInput.NEUTRAL, false, 0, -1, false, false);
        assertNull(screen.selected().local());
        var row = screen.selected().row(false, snapshot, Map.of());
        assertEquals("Music", row.genre());
        assertEquals("Offline", row.state());
        assertEquals("Requires S3K", screen(entry("test", State.NEEDS_GAME, FIRST))
                .selected().row(false, snapshot, Map.of()).state());
    }

    private static PixelImage settled(ModShelfScreen screen, ModShelf market, boolean installed) throws Exception {
        PixelImage image = null;
        // A cover appears within a few frames. One which never does leaves the icon.
        for (int i = 0; i < 200 && image == null; i++, Thread.sleep(2)) image = screen.cover(market, installed);
        return image;
    }

    private static Entry official(String id, Screenshot cover, State state) {
        return new Entry(id, Source.OPENGGF, Kind.GAME, id, "", List.of("OpenGGF"), "any", cover, List.of(),
                VERSION, state == State.AVAILABLE ? null : VERSION, null, state, state != State.AVAILABLE, "");
    }

    @Test void ourOwnModsShowTheirCoverWhenTheListedOneCannotBeHad() throws Exception {
        var market = mock(ModShelf.class);
        when(market.screenshot(any(), any())).thenThrow(new ModShelf.ShelfException(ModShelf.Failure.OFFLINE, "offline"));
        var ours = TestShippedCovers.approved("sitar-hero");
        for (boolean installed : List.of(false, true)) { // cachedCover() has nothing to give either.
            var entry = official("sitar-hero", FIRST, installed ? State.INSTALLED : State.AVAILABLE);
            try (var screen = screen(entry)) {
                assertArrayEquals(ours.pixels(), settled(screen, market, installed).pixels());
            }
        }
        // Someone else's mod can't borrow a picture by using one of our IDs.
        var other = new Entry("sitar-hero", Source.REVIEWED_DATA, Kind.MUSIC, "Other", "", List.of(), "any", null, List.of(),
                VERSION, null, null, State.AVAILABLE, false, "");
        try (var screen = screen(other)) { assertNull(settled(screen, market, false)); }
        try (var screen = screen(official("brand-new", FIRST, State.AVAILABLE))) { assertNull(settled(screen, market, false)); }
    }

    @Test void theSignedCoverReplacesOursOnceItDiffers() throws Exception {
        var market = mock(ModShelf.class);
        var newer = new PixelImage(104, 60, new int[6240]);
        when(market.screenshot(eq(FIRST), any())).thenReturn(newer);
        try (var screen = screen(official("sitar-hero", FIRST, State.AVAILABLE))) {
            assertSame(newer, settled(screen, market, false));
        }
        byte[] same = java.nio.file.Files.readAllBytes(TestShippedCovers.FOLDER.resolve("sitar-hero.png"));
        var listed = new Screenshot(com.openggf.mods.catalogue.CatalogueFiles.sha256(same), same.length, 104, 60);
        try (var screen = screen(official("sitar-hero", listed, State.AVAILABLE))) {
            assertNotNull(settled(screen, market, false));
            verify(market, never()).screenshot(eq(listed), any()); // It is here already.
        }
    }

    @Test void staleCoverCannotAppearOnNewSelection() throws Exception {
        var market = mock(ModShelf.class);
        var start = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var current = new PixelImage(104, 60, new int[6240]);
        var caller = Thread.currentThread();
        when(market.screenshot(eq(FIRST), any())).thenAnswer(call -> {
            assertNotSame(caller, Thread.currentThread());
            start.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return new PixelImage(104, 60, new int[6240]);
        });
        when(market.screenshot(eq(SECOND), any())).thenReturn(current);
        try (var screen = screen(entry("A", State.AVAILABLE, FIRST), entry("B", State.AVAILABLE, SECOND))) {
            assertNull(screen.cover(market));
            assertTrue(start.await(5, TimeUnit.SECONDS));
            screen.update(MenuInput.NEUTRAL, false, 0, 1, false, false);
            assertNull(screen.cover(market));
            release.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (screen.cover(market) == null && System.nanoTime() < deadline) Thread.sleep(5);
            assertSame(current, screen.cover(market));
            verify(market).screenshot(eq(SECOND), any());
        } finally {
            release.countDown();
        }
    }

    @Test void theGamesFoundAreOneLabelInEveryLanguage() {
        var snapshot = new Snapshot(List.of(), false, false);
        try {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                for (int installed : List.of(3, 24)) {
                    for (var games : List.of(Map.of("s3k", true), Map.of("scd", true), Map.of("s1", true, "s2", true, "s3k", false),
                            Map.of("s1", true, "s2", true, "s3k", true, "scd", true))) {
                        String label = ModShelfScreen.header(snapshot, games, installed, false).found();
                        for (var game : games.entrySet())
                            assertEquals(game.getValue(), label.contains(com.openggf.game.MenuChrome.gameBadgeText(game.getKey())), label);
                        assertEquals(label, DiscoverShelfView.fitting(installed, List.of(label, "")), language.tag() + " splits " + label);
                    }
                }
            }
        } finally {
            UiMessages.selectLanguage("en");
        }
    }

    private static Entry customEntry(String id, Kind kind, String name, String summary, List<String> authors, String game) {
        return new Entry(id, kind == Kind.MUSIC || kind == Kind.RESKIN || kind == Kind.CAMPAIGN
                ? Source.REVIEWED_DATA : Source.OPENGGF, kind, name, summary, authors, game,
                kind == Kind.MUSIC || kind == Kind.RESKIN || kind == Kind.CAMPAIGN ? null : FIRST,
                List.of(), VERSION, null, null, State.AVAILABLE, false, "");
    }

    @Test void searchFiltersAndRanksByNameIdAuthorGenreGameAndSummary() {
        var prefix = customEntry("sonic-survivors", Kind.GAME, "Sonic Survivors", "Endless waves", List.of("OpenGGF"), "s2");
        var substring = customEntry("infinite-sonic", Kind.GAME, "Infinite Sonic", "Endless runner", List.of("OpenGGF"), "s3k");
        var authorMatch = customEntry("sitar-hero", Kind.GAME, "Sitar Hero", "Rhythm action", List.of("Sonic Band"), "any");
        var summaryMatch = customEntry("emerald-remix", Kind.CAMPAIGN, "Emerald Remix", "Play Sonic stages in new order", List.of("Alice"), "s2");
        var musicPack = customEntry("ghz-jazz", Kind.MUSIC, "Green Hill Jazz", "Smooth brass", List.of("Miles"), "s1");
        var reskin = customEntry("neon-look", Kind.RESKIN, "Neon Palette", "Bright tiles", List.of("Tails"), "scd");
        try (var screen = screen(summaryMatch, substring, prefix, authorMatch, musicPack, reskin)) {
            screen.search("sonic");
            assertEquals(List.of("sonic-survivors", "infinite-sonic", "sitar-hero", "emerald-remix", "ghz-jazz", "neon-look"),
                    screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList(),
                    "prefix -> name contains -> metadata/game -> summary");

            screen.search("sonic 3");
            assertEquals(List.of("infinite-sonic"), screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList());

            screen.search("music miles");
            assertEquals(List.of("ghz-jazz"), screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList());

            screen.search("new look");
            assertEquals(List.of("neon-look"), screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList());

            screen.search("scd");
            assertEquals(List.of("neon-look"), screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList());

            screen.search("ghz-jazz");
            assertEquals(List.of("ghz-jazz"), screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList());

            screen.search("smooth brass");
            assertEquals(List.of("ghz-jazz"), screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList());
        }
    }

    @Test void searchBarFocusShortcutClearAndEmptyState() {
        var alpha = customEntry("alpha", Kind.GAME, "Alpha", "First game", List.of("OpenGGF"), "s1");
        var beta = customEntry("beta", Kind.MUSIC, "Beta", "Second pack", List.of("Alice"), "s2");
        var shortcut = new MenuInput() {
            @Override public boolean menuSearch() { return true; }
        };
        try (var screen = screen(alpha, beta)) {
            assertEquals("alpha", screen.selected().id());
            assertEquals(SEARCH, screen.update(shortcut, false, 0, 0, false, false));

            // Up from row 0 focuses the search bar; Enter opens search; Down returns to row 0.
            assertEquals(NONE, screen.update(MenuInput.NEUTRAL, false, 0, -1, false, false));
            assertTrue(screen.searchFocused());
            assertEquals(SEARCH, screen.update(MenuInput.NEUTRAL, false, 0, 0, true, false));
            assertEquals(NONE, screen.update(MenuInput.NEUTRAL, false, 0, 1, false, false));
            assertFalse(screen.searchFocused());
            assertEquals("alpha", screen.selected().id());

            // Search for beta, then clear via CLEAR tag keeps beta selected.
            screen.search("beta");
            assertEquals(List.of("beta"), screen.visibleItems().stream().map(ModShelfScreen.Item::id).toList());
            assertEquals(NONE, screen.update(tap(295, 115), false, 0, 0, false, false));
            assertFalse(screen.searching());
            assertEquals("beta", screen.selected().id());

            // No-match search stays browsable, focuses search bar, allows Enter/tap to re-search and Back to clear.
            screen.search("no-such-mod");
            assertNull(screen.selected());
            assertTrue(screen.searching());
            assertTrue(screen.searchFocused());
            assertEquals(SEARCH, screen.update(MenuInput.NEUTRAL, false, 0, 0, true, false));
            assertEquals(SEARCH, screen.update(tap(50, 42), false, 0, 0, false, false));
            assertEquals(NONE, screen.update(MenuInput.NEUTRAL, false, 0, 0, false, true));
            assertFalse(screen.searching());
            assertEquals(2, screen.visibleItems().size());
            assertEquals(CLOSE, screen.update(MenuInput.NEUTRAL, false, 0, 0, false, true));
        }
    }

    @Test void searchBarFitsWithin320PixelsAcrossAllLanguages() {
        var mod = customEntry("sitar-hero", Kind.GAME, "Sitar Hero", "Rhythm action", List.of("OpenGGF"), "s2");
        var drawn = new java.util.ArrayList<String>();
        PixelFont font = new PixelFont() {
            @Override public int measureWidth(String text, float scale) {
                return com.openggf.graphics.MenuPixelFont.textWidth(text, scale);
            }
            @Override public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
                assertTrue(x >= 0 && x + measureWidth(text, scale) <= 320, text + " x=" + x);
                assertTrue(y >= 0 && y <= 224, text + " y=" + y);
                drawn.add(text);
            }
        };
        try (var screen = screen(mod)) {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                for (boolean touch : List.of(false, true)) {
                    screen.search("");
                    drawn.clear();
                    screen.render(font, touch, MenuInput.NEUTRAL, Map.of("s2", true), 0);
                    assertTrue(drawn.contains(UiMessages.text("menu.mods.discover.search_placeholder")), language.tag());

                    screen.search("sitar");
                    drawn.clear();
                    screen.render(font, touch, MenuInput.NEUTRAL, Map.of("s2", true), 0);
                    assertTrue(drawn.contains("sitar"), language.tag());
                    assertTrue(drawn.contains(UiMessages.text("menu.mods.discover.clear_caps")), language.tag());

                    screen.search("zzz");
                    drawn.clear();
                    screen.render(font, touch, MenuInput.NEUTRAL, Map.of("s2", true), 0);
                    assertTrue(drawn.stream().anyMatch(s -> s.contains("zzz")), language.tag());
                }
            }
        } finally {
            UiMessages.selectLanguage("en");
        }
    }
}
