package com.openggf.mods.ui;

import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.marketplace.ModShelf.*;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.mods.ui.ModShelfBrowser.Action;
import com.openggf.mods.ui.ModShelfBrowser.Result;
import com.openggf.platform.image.PixelImage;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestModShelfBrowser {
    private static final Version OLD = new Version("1.0", 1024, "a".repeat(64));
    private static final Version NEW = new Version("2.0", 4096, "b".repeat(64));
    private static final Screenshot PHOTO = new Screenshot("c".repeat(64), 300, 40, 20);
    private static final Snapshot EMPTY = new Snapshot(List.of(), true, false);
    private final ModShelf market = mock(ModShelf.class);
    private ModShelfBrowser page;

    private static Entry entry(State state) {
        boolean local = state != State.AVAILABLE;
        return new Entry("theme", Source.REVIEWED_DATA, Kind.MUSIC, "Theme", "A short theme", List.of("Alice"),
                "s2", null, List.of(PHOTO), NEW, local ? OLD : null, local ? OLD : null, state,
                local && state != State.WITHDRAWN, "");
    }

    @Test void aBuiltInModOffersItsUpdateAndOnlyADownloadCanBeRemoved() {
        for (Version inUse : List.of(OLD, NEW)) {
            var shown = new Entry("kart", Source.OPENGGF, Kind.GAME, "Kart", "Race", List.of("OpenGGF"), "any",
                    new Screenshot("d".repeat(64), 100, 104, 60), List.of(), inUse == OLD ? NEW : null, inUse, null,
                    inUse == OLD ? State.UPDATE_AVAILABLE : State.INSTALLED, true, "", List.of(), "", OLD);
            assertEquals(inUse == OLD, shown.usesBuiltIn());
            open(new Snapshot(List.of(shown), false, false));
            assertEquals(inUse == OLD, page.actions().contains(Action.UPDATE));
            assertEquals(inUse == NEW, page.actions().contains(Action.REMOVE));
        }
        enter(page.actions().indexOf(Action.REMOVE));
        assertTrue(page.lines().contains("Built in · v1.0"), page.lines().toString());
    }

    @Test void detailsSayWhereAModIsAndOpenItsCard() {
        String later = "After Apply, find its card on the games shelf or in All cards.";
        String now = "Its card is on the games shelf or in All cards.";
        for (String id : List.of("tractor-factor", "eggmans-sky", "sonic-survivors")) {
            details(id, Source.OPENGGF, Set.of(), Set.of());
            assertTrue(said().contains(later), said());
            assertFalse(page.actions().contains(Action.CARD));
            details(id, Source.OPENGGF, Set.of(id), Set.of(id));
            assertTrue(said().contains(now), said());
            assertEquals(Action.CARD, page.actions().getFirst());
            assertEquals(Result.CARD, enter(0));
            details(id, Source.OPENGGF, Set.of(id), Set.of()); // It failed to load, so there is no card.
            assertFalse(said().contains("card"), said());
            assertFalse(page.actions().contains(Action.CARD));
        }
        details("mica-and-talon", Source.OPENGGF, Set.of(), Set.of());
        assertTrue(said().contains("Once enabled, choose a player in Game Setup."), said());
        details("emerald-remix", Source.OPENGGF, Set.of(), Set.of());
        assertTrue(said().contains("Once enabled, start S2 from the shelf."), said());
        details("example-mutators", Source.OPENGGF, Set.of(), Set.of());
        assertFalse(said().contains("Once") || said().contains("card"), said());
        details("tractor-factor", Source.REVIEWED_DATA, Set.of(), Set.of());
        assertFalse(said().contains("card"), "someone else's mod with our ID: " + said());
    }

    @Test void rollBackMovesToMoreBesideShowCard() {
        var shown = new Entry("flappy-tails", Source.OPENGGF, Kind.GAME, "Shown", "About it", List.of("Alice"), "s3k",
                new Screenshot("d".repeat(64), 100, 104, 60), List.of(), null, NEW, OLD, State.INSTALLED, true, "");
        page = new ModShelfBrowser(market, new Snapshot(List.of(shown), false, false), List.of(), Set.of("flappy-tails"), 0, null);
        enter(0);
        assertEquals(List.of(Action.TURN_OFF, Action.ROLLBACK, Action.REMOVE, Action.INFO, Action.BACK), page.actions());
        page.cards(Set.of("flappy-tails"));
        assertEquals(List.of(Action.CARD, Action.TURN_OFF, Action.REMOVE, Action.INFO, Action.BACK), page.actions());
        enter(page.actions().indexOf(Action.INFO));
        assertEquals(List.of(Action.ROLLBACK, Action.BACK), page.actions());
        enter(0);
        assertEquals(List.of(Action.CANCEL, Action.ROLLBACK), page.actions(), "it still asks first");
    }

    private String said() { return String.join(" ", page.lines()); }

    private void details(String id, Source source, Set<String> on, Set<String> cards) {
        var shown = new Entry(id, source, Kind.GAME, "Shown", "About it", List.of("Alice"), id.equals("example-mutators") ? "any" : "s2",
                new Screenshot("d".repeat(64), 100, 104, 60), List.of(), null, OLD, null, State.INSTALLED, true, "");
        page = new ModShelfBrowser(market, new Snapshot(List.of(shown), false, false), List.of(), on, 0, null);
        page.cards(cards);
        enter(0);
    }

    private void open(Snapshot snapshot) {
        try { doReturn(snapshot).when(market).current(); } catch (ShelfException impossible) { throw new AssertionError(impossible); }
        page = new ModShelfBrowser(market, snapshot, List.of(), Set.of(), 0, null);
        if (!snapshot.entries().isEmpty()) enter(0);
    }

    private Result enter(int dx) {
        return page.update(MenuInput.NEUTRAL, false, dx, 0, true, false, false);
    }

    private Result back() {
        return page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, true);
    }

    private Result finish() throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (page.busy() && System.nanoTime() < end) {
            Result result = page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, false);
            if (!page.busy()) return result;
            Thread.sleep(5);
        }
        throw new AssertionError("Marketplace operation did not complete");
    }

    @Test void missingModsAreOfferedTogetherAndLaterLastsUntilTheGameCloses() throws Exception {
        ModShelfBrowser.later = false;
        try {
            var kart = new Entry("kart", Source.OPENGGF, Kind.GAME, "Kart", "Race", List.of("OpenGGF"), "any",
                    new Screenshot("d".repeat(64), 100, 104, 60), List.of(), new Version("1.0", 1_500_000, "a".repeat(64)),
                    null, null, State.AVAILABLE, false, "");
            var missing = List.of(new Missing("kart", "Old Kart"), new Missing("gone", "Gone"));
            page = new ModShelfBrowser(market, new Snapshot(List.of(kart), true, false, missing), List.of(), Set.of(), 0, null);
            assertEquals(List.of(Action.REFRESH, Action.IMPORT_ALL, Action.LATER, Action.FORGET), page.actions());
            assertTrue(String.join(" ", page.lines()).endsWith("from the OpenGGF download page. Old Kart, Gone"), page.lines().toString());

            var online = new Snapshot(List.of(kart), false, false, missing);
            page = new ModShelfBrowser(market, online, List.of(), Set.of(), 0, null);
            assertEquals(List.of(Action.GET_ALL, Action.LATER, Action.FORGET), page.actions());
            assertTrue(page.lines().containsAll(List.of("Total: 1.5 MB", "Kart", "Not available right now: Gone")), page.lines().toString());
            when(market.installAll(eq(List.of(kart)), any())).thenReturn(new ModShelf.Batch(EMPTY, Map.of()));
            enter(0);
            assertEquals(Result.RELOAD, finish());

            page = new ModShelfBrowser(market, online, List.of(), Set.of(), 0, null);
            when(market.forgetMissing(List.of(missing.getFirst()))).thenReturn(EMPTY); // The other was never offered.
            enter(2);
            assertEquals(List.of(Action.CANCEL, Action.FORGET), page.actions(), "asks once more");
            enter(1);
            assertEquals(Result.RELOAD, finish());

            page = new ModShelfBrowser(market, online, List.of(), Set.of(), 0, null);
            enter(1);
            assertFalse(page.actions().contains(Action.GET_ALL));
            assertFalse(ModShelfBrowser.offers(online));
            assertEquals(Result.CLOSE, back());
        } finally { ModShelfBrowser.later = false; }
    }

    @Test void aHeldBackModIsNeverPartOfTheOfferAndGetsAPlainAnswer() throws Exception {
        ModShelfBrowser.later = false;
        var held = new Missing("strike", "Strike", true);
        var both = List.of(new Missing("kart", "Kart"), held);
        for (boolean offline : new boolean[]{true, false}) {
            page = new ModShelfBrowser(market, new Snapshot(List.of(offer("kart", "Kart")), offline, false, both), List.of(), Set.of(), 0, null);
            assertEquals("Kart", page.lines().get(page.lines().indexOf("Not in the Marketplace yet: Strike") - 1), page.lines().toString());

            var alone = new Snapshot(List.of(), offline, false, List.of(held));
            assertTrue(ModShelfBrowser.offers(alone));
            page = new ModShelfBrowser(market, alone, List.of(), Set.of(), 0, null);
            assertEquals(List.of(Action.TOLD), page.actions());
            String text = String.join(" ", page.lines()).replace("- ", "-");
            assertTrue(text.startsWith("Not in the Marketplace yet: Strike"), text);
            assertTrue(text.endsWith("use your older OpenGGF-universal-all-mods.jar."), text);
            assertFalse(text.contains("Connect") || text.contains("Get your mods back"), text);
            ModShelfBrowser.android = true;
            try {
                assertFalse(String.join(" ", page.lines()).contains(".jar"));
            } finally { ModShelfBrowser.android = false; }
        }
        // The same words fit several mods.
        var second = new Missing("ambush", "Ambush", true);
        page = new ModShelfBrowser(market, new Snapshot(List.of(), false, false, List.of(held, second)), List.of(), Set.of(), 0, null);
        assertTrue(String.join(" ", page.lines()).startsWith("Not in the Marketplace yet: Strike, Ambush Still being finished. We'll offer mods here"));

        page = new ModShelfBrowser(market, new Snapshot(List.of(), false, false, List.of(held)), List.of(), Set.of(), 0, null);
        when(market.toldHeldBack(List.of(held))).thenReturn(EMPTY);
        enter(0);
        assertEquals(Result.RELOAD, finish());
        assertFalse(ModShelfBrowser.offers(EMPTY));
    }

    @Test void aModFromElsewhereIsToldApartFromADamagedDownload() throws Exception {
        for (boolean android : new boolean[]{true, false}) for (Failure why : List.of(Failure.NOT_OFFICIAL, Failure.BAD_DOWNLOAD)) {
            open(EMPTY);
            doThrow(new ShelfException(why, "refused")).when(market).importFile(any(), any());
            when(market.current()).thenReturn(EMPTY);
            page.importFile(() -> Path.of("mod.jar"));
            assertEquals(Result.NONE, finish());
            ModShelfBrowser.android = android;
            try {
                assertEquals(why == Failure.BAD_DOWNLOAD ? "This file could not be verified."
                        : "This file isn't from the Marketplace. " + (android
                        ? "On Android, you can only add mods from the Marketplace. Pick one in Discover."
                        : "To add your own mod, drop it on the title screen, or find \"Import content\" in the menus there."),
                        String.join(" ", page.lines()));
            } finally { ModShelfBrowser.android = false; }
        }
    }

    @Test void whatABatchCouldNotGetIsNamedBeforeTheTitleReloadsWithTheRest() throws Exception {
        ModShelfBrowser.later = false;
        var kart = offer("kart", "Kart");
        var golf = offer("golf", "Golf");
        var missing = List.of(new Missing("kart", "Kart"), new Missing("golf", "Golf"));
        page = new ModShelfBrowser(market, new Snapshot(List.of(kart, golf), false, false, missing), List.of(), Set.of(), 0, null);
        when(market.installAll(eq(List.of(kart, golf)), any())).thenReturn(new ModShelf.Batch(
                new Snapshot(List.of(golf), false, false, missing.subList(1, 2)),
                Map.of("Golf", new ShelfException(Failure.BAD_DOWNLOAD, "damaged"))));
        enter(0);
        assertEquals(Result.NONE, finish(), "the player reads why first");
        assertEquals("Golf", page.lines().getLast());
        assertEquals(List.of(Action.BACK), page.actions());
        assertEquals(Result.RELOAD, back());
    }

    @Test void aFailureStillShowsAndLoadsWhatIsOnTheDevice() throws Exception {
        var had = entry(State.UPDATE_AVAILABLE);
        var now = new Entry("theme", Source.REVIEWED_DATA, Kind.MUSIC, "Theme", "A short theme", List.of("Alice"),
                "s2", null, List.of(PHOTO), null, NEW, OLD, State.INSTALLED, true, "");
        for (var after : List.of(now, had)) {
            open(new Snapshot(List.of(had), false, false));
            when(market.install(eq(had), any())).thenThrow(new ShelfException(Failure.STORAGE, "internal"));
            when(market.current()).thenReturn(new Snapshot(List.of(after), false, false));
            enter(page.actions().indexOf(Action.UPDATE));
            enter(1);
            assertEquals(Result.NONE, finish(), "the player reads why first");
            assertEquals(List.of(Action.BACK), page.actions());
            assertEquals(after.installed(), page.snapshot().entries().getFirst().installed());
            assertEquals(after == now ? Result.RELOAD : Result.NONE, back());
        }
    }

    /** The offer depends on our own list alone. */
    @Test void aMusicListWhichAnsweredDoesNotHideTheOfferWhileOursIsOffline() {
        ModShelfBrowser.later = false;
        var missing = List.of(new Missing("kart", "Kart"));
        for (var ours : List.of(new ModShelf.Feed(true, false), new ModShelf.Feed(false, true))) {
            var snapshot = new Snapshot(List.of(), false, false, missing,
                    Map.of(Source.OPENGGF, ours, Source.REVIEWED_DATA, new ModShelf.Feed(false, false)));
            assertTrue(ModShelfBrowser.offers(snapshot));
            page = new ModShelfBrowser(market, snapshot, List.of(), Set.of(), 0, null);
            assertEquals(List.of(Action.REFRESH, Action.IMPORT_ALL, Action.LATER, Action.FORGET), page.actions());
        }
        // Once our list answers and has none of them, there is nothing to offer.
        assertFalse(ModShelfBrowser.offers(new Snapshot(List.of(), false, false, missing)));
    }

    private static Entry offer(String id, String name) {
        return new Entry(id, Source.OPENGGF, Kind.GAME, name, "Race", List.of("OpenGGF"), "any",
                new Screenshot("d".repeat(64), 100, 104, 60), List.of(), new Version("1.0", 1_500_000, "a".repeat(64)),
                null, null, State.AVAILABLE, false, "");
    }

    @Test void getShowsSizeThenUsesTheExactOfferAndHonoursImmediateBack() throws Exception {
        var shown = entry(State.AVAILABLE);
        var started = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        var caller = Thread.currentThread();
        when(market.install(same(shown), any())).thenAnswer(call -> {
            assertNotSame(caller, Thread.currentThread());
            Transfer transfer = call.getArgument(1);
            transfer.advance(10, 4096);
            started.countDown();
            assertTrue(proceed.await(5, TimeUnit.SECONDS));
            transfer.commit();
            return EMPTY;
        });
        open(new Snapshot(List.of(shown), false, false));
        String read = String.join(" ", page.lines());
        for (String part : List.of("v2.0", "<0.1 MB", "Requires Sonic 2", "A short theme")) assertTrue(read.contains(part), read);
        assertEquals(Action.GET, page.actions().getFirst());
        enter(0);
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertEquals("Downloading...", page.lines().getFirst());
            assertTrue(page.lines().contains("1 KiB / 4 KiB"));
            assertEquals(List.of(Action.CANCEL), page.actions());
            back();
        } finally {
            proceed.countDown();
        }
        assertEquals(Result.NONE, finish());
        assertSame(shown, page.selected().entry());
        assertEquals(Action.GET, page.actions().getFirst());
    }

    @Test void doubleTapAndRepeatedConfirmDoNotCancelGetDuringFirstTwentyTicks() throws Exception {
        var shown = entry(State.AVAILABLE);
        var proceed = new CountDownLatch(1);
        when(market.install(same(shown), any())).thenAnswer(call -> {
            assertTrue(proceed.await(5, TimeUnit.SECONDS));
            call.<Transfer>getArgument(1).commit();
            return EMPTY;
        });
        open(new Snapshot(List.of(shown), false, false));
        MenuInput tap = new MenuInput() {
            @Override public boolean pointerClick() { return true; }
            @Override public int pointerX() { return 40; }
            @Override public int pointerY() { return 187; }
        };
        try {
            page.update(tap, true, 0, 0, false, false, false);
            assertTrue(page.busy());
            page.update(tap, true, 0, 0, false, false, false);
            for (int tick = 1; tick < 20; tick++) enter(0);
            assertEquals(List.of(Action.CANCEL), page.actions());
            enter(0);
            assertTrue(page.actions().isEmpty());
        } finally {
            proceed.countDown();
        }
        assertEquals(Result.NONE, finish());
        assertSame(shown, page.selected().entry());
    }

    @Test void coverSurvivesDetailsConfirmationAndFailureWithoutAnotherRead() throws Exception {
        var shown = new Entry("sky", Source.OPENGGF, Kind.GAME, "Sky", "Explore", List.of("Alice"),
                "s3k", new Screenshot("d".repeat(64), 100, 104, 60), List.of(), NEW, OLD, null,
                State.UPDATE_AVAILABLE, true, "");
        var cover = new PixelImage(104, 60, new int[6240]);
        when(market.screenshot(eq(shown.cover()), any())).thenReturn(cover);
        when(market.install(same(shown), any())).thenThrow(new ShelfException(Failure.BAD_DOWNLOAD, "invalid"));
        var snapshot = new Snapshot(List.of(shown), false, false);
        when(market.current()).thenReturn(snapshot);
        page = new ModShelfBrowser(market, snapshot, List.of(), Set.of(), 1, null);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (page.cover() == null && System.nanoTime() < deadline) Thread.sleep(5);
        assertSame(cover, page.cover());
        enter(0);
        assertSame(cover, page.cover());
        enter(0);
        assertSame(cover, page.cover());
        enter(1);
        assertSame(cover, page.cover());
        assertEquals(Result.NONE, finish());
        assertSame(cover, page.cover());
        verify(market).screenshot(eq(shown.cover()), any());
    }

    @Test void committedUpdateCannotBeLostToLateCancel() throws Exception {
        var shown = entry(State.UPDATE_AVAILABLE);
        var committed = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        when(market.install(same(shown), any())).thenAnswer(call -> {
            Transfer transfer = call.getArgument(1);
            transfer.advance(NEW.bytes(), NEW.bytes());
            transfer.commit();
            committed.countDown();
            assertTrue(proceed.await(5, TimeUnit.SECONDS));
            return new Snapshot(List.of(entry(State.INSTALLED)), false, false);
        });
        open(new Snapshot(List.of(shown), false, false));
        enter(0);
        assertEquals(List.of(Action.CANCEL, Action.UPDATE), page.actions());
        verifyNoInteractions(market);
        enter(1);
        try {
            assertTrue(committed.await(5, TimeUnit.SECONDS));
            assertEquals("Checking package...", page.lines().getFirst());
            back();
        } finally {
            proceed.countDown();
        }
        assertEquals(Result.RELOAD, finish());
        assertEquals(State.INSTALLED, page.selected().entry().state());
    }

    @Test void detailUsesDecimalMegabytesAndMarksShortenedNames() {
        var update = new Entry("theme", Source.REVIEWED_DATA, Kind.MUSIC, "Theme", "Play music", List.of(),
                "s2", null, List.of(), new Version("2.0", 3_100_000, "b".repeat(64)), OLD, null,
                State.UPDATE_AVAILABLE, true, "");
        open(new Snapshot(List.of(update), false, false));
        String line = page.lines().getFirst();
        assertTrue(line.contains("v1.0 → v2.0") && line.contains("3.1 MB"), line);
        assertEquals("More", Action.INFO.caption());
        assertEquals("Act Practice", DiscoverShelfView.shortened("Act Practice", 100));
        assertEquals("Zeitrennen auf…", DiscoverShelfView.shortened("Zeitrennen auf der Insel", 91));
        assertEquals("title…", DiscoverShelfView.shortened("title; more text", 48));
    }

    @Test void rollbackAndRemovalNeedExplicitConfirmationEvenOffline() throws Exception {
        var shown = entry(State.UPDATE_AVAILABLE);
        var cached = new Snapshot(List.of(shown), true, false);
        when(market.rollback(shown)).thenReturn(cached);
        when(market.remove(shown)).thenReturn(EMPTY);
        open(cached);
        assertFalse(page.actions().contains(Action.UPDATE));
        enter(page.actions().indexOf(Action.ROLLBACK));
        enter(0);
        verifyNoInteractions(market);
        enter(page.actions().indexOf(Action.ROLLBACK));
        enter(1);
        assertEquals(Result.RELOAD, finish());
        verify(market).rollback(same(shown));
        enter(0);
        enter(page.actions().indexOf(Action.REMOVE));
        assertTrue(String.join(" ", page.lines()).contains("saves"));
        enter(1);
        assertEquals(Result.RELOAD, finish());
        assertNull(page.selected());
    }

    /** The list inside a file counts from the moment it was checked, so a cancelled import can still withdraw a mod. */
    @Test void aCancelledImportWhichWithdrewAModReloadsWithoutAMessage() throws Exception {
        var had = entry(State.INSTALLED);
        var withdrawn = entry(State.WITHDRAWN);
        for (var after : List.of(withdrawn, had)) {
            open(new Snapshot(List.of(had), false, false));
            back();
            var selected = mock(com.openggf.platform.PickedModPackage.class);
            when(selected.file()).thenReturn(Path.of("mods.zip"));
            doThrow(new ShelfException(Failure.CANCELLED, "Cancelled")).when(market).importFile(any(), any());
            when(market.current()).thenReturn(new Snapshot(List.of(after), false, false));
            page.importFile(selected);
            assertEquals(after == had ? Result.NONE : Result.RELOAD, finish());
            assertEquals(after.state(), page.snapshot().entries().getFirst().state());
            assertFalse(page.actions().equals(List.of(Action.BACK)), "nothing to read");
        }
    }

    /** Starts a change which fails, after which the shelf cannot be read either. */
    private void failUnread(Action action, Exception failure) throws Exception {
        clearInvocations(market);
        open(new Snapshot(List.of(entry(State.INSTALLED)), false, false));
        if (action == Action.REFRESH) doThrow(failure).when(market).refresh(any());
        if (action == Action.REMOVE) doThrow(failure).when(market).remove(any());
        if (action == Action.SCREENSHOTS) doThrow(failure).when(market).screenshot(any(), any());
        doThrow(new ShelfException(Failure.BUSY, "in use")).when(market).current();
        if (action == Action.REMOVE) enter(page.actions().indexOf(action));
        else {
            if (action == Action.SCREENSHOTS) enter(page.actions().indexOf(Action.INFO));
            else {
                back();
                page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false);
            }
        }
        enter(page.actions().indexOf(action));
        assertEquals(Result.NONE, finish());
    }

    /** Leaves the page for good, as repeated Back does. */
    private Result leave() throws InterruptedException {
        for (int i = 0; i < 1000; i++, Thread.sleep(1)) {
            Result result = back();
            if (result != Result.NONE) return result;
        }
        throw new AssertionError("Back does not leave");
    }

    @Test void aShelfWhichStaysUnreadableIsReadAFewTimesAndLeavingReloads() throws Exception {
        for (var failure : List.of(new ShelfException(Failure.BUSY, "in use"), new IllegalStateException("broken"))) {
            for (var action : List.of(Action.REFRESH, Action.REMOVE)) {
                failUnread(action, failure);
                assertTrue(String.join(" ", page.lines()).startsWith(failure instanceof ShelfException
                        ? "Another program is using this mod." : "Could not complete the request."), page.lines().toString());
                for (int i = 0; i < 3000; i++) {
                    assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, false));
                    if (i % 5 == 0) Thread.sleep(1);
                }
                int first = action == Action.REMOVE && failure instanceof ShelfException ? 1 : 0;
                verify(market, times(first + 6)).current();
                assertEquals(Result.RELOAD, leave());
            }
        }
    }

    @Test void whatCannotHaveChangedAnythingNeedsNoReload() throws Exception {
        failUnread(Action.REFRESH, new ShelfException(Failure.CANCELLED, "Cancelled"));
        assertEquals(Result.CLOSE, leave());
        failUnread(Action.SCREENSHOTS, new ShelfException(Failure.OFFLINE, "no picture"));
        assertEquals(Result.CLOSE, leave());
        verify(market, never()).current();
    }

    /** The reload reads the shelf too, so it waits for a read which is already running. */
    @Test void leavingDuringAReadWaitsForItsAnswer() throws Exception {
        var had = entry(State.INSTALLED);
        for (var after : List.of(entry(State.WITHDRAWN), had)) {
            failUnread(Action.REFRESH, new ShelfException(Failure.BUSY, "in use"));
            var reading = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            doAnswer(call -> {
                reading.countDown();
                assertTrue(release.await(5, TimeUnit.SECONDS));
                return new Snapshot(List.of(after), false, false);
            }).when(market).current();
            back(); // The message.
            for (int i = 0; i < 30; i++) page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, false);
            assertTrue(reading.await(5, TimeUnit.SECONDS));
            try {
                for (int i = 0; i < 10; i++) assertEquals(Result.NONE, back());
            } finally { release.countDown(); }
            Result result = Result.NONE;
            for (int i = 0; i < 1000 && result == Result.NONE; i++, Thread.sleep(1))
                result = page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, false);
            assertEquals(after == had ? Result.CLOSE : Result.RELOAD, result);
        }
    }

    /** A built-in mod's lesson opens over this page, which the player comes back to. */
    @Test void aLessonOpenedDuringAReadIsNotOpenedAgainAfterALaterChange() throws Exception {
        var row = new ModManagerScreen.RowView("kart", "Kart", "", true, true, false, List.of("BUNDLED"));
        var lesson = new ModDiscoverScreen.Listing(0, TestDiscoverExampleLessons.manifest("kart", "Kart", "any"), row);
        page = new ModShelfBrowser(market, EMPTY, List.of(lesson), Set.of(), 1, null);
        for (int visit = 0; visit < 2; visit++) {
            doThrow(new ShelfException(Failure.BUSY, "in use")).when(market).refresh(any());
            page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false);
            enter(page.actions().indexOf(Action.REFRESH));
            assertEquals(Result.NONE, finish());
            var reading = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            doAnswer(call -> {
                reading.countDown();
                assertTrue(release.await(5, TimeUnit.SECONDS));
                return EMPTY;
            }).when(market).current();
            back(); // The message.
            assertEquals(List.of(Action.REFRESH, Action.IMPORT, Action.SEARCH, Action.BACK), page.actions());
            back(); // More.
            enter(0);
            enter(page.actions().indexOf(Action.INFO));
            for (int i = 0; i < 30; i++) page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, false);
            try {
                assertTrue(reading.await(5, TimeUnit.SECONDS));
                if (visit == 0) assertEquals(Result.NONE, enter(page.actions().indexOf(Action.LESSON)));
            } finally { release.countDown(); }
            Result result = Result.NONE;
            for (int i = 0; i < 300 && result == Result.NONE; i++, Thread.sleep(1))
                result = page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, false);
            assertEquals(visit == 0 ? Result.BUILT_IN : Result.NONE, result);
            back(); // Details.
        }
    }

    @Test void aMessageIsReadBeforeALaterReadReloads() throws Exception {
        failUnread(Action.REMOVE, new ShelfException(Failure.STORAGE, "internal"));
        doReturn(EMPTY).when(market).current();
        for (int i = 0; i < 1000 && !page.actions().equals(List.of(Action.BACK)) | page.selected() != null; i++, Thread.sleep(1))
            assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, 0, false, false, false));
        assertNull(page.selected());
        assertEquals(List.of(Action.BACK), page.actions());
        assertTrue(page.lines().getFirst().startsWith("Cannot access mod storage"), page.lines().toString());
        assertEquals(Result.RELOAD, back());
    }

    @Test void emptyCanRefreshOrImportAndSpaceFailureStaysTranslated() throws Exception {
        Path file = Path.of("local.jar");
        when(market.importFile(eq(file), any())).thenThrow(new ShelfException(Failure.NOT_ENOUGH_SPACE, "internal", 2048, null));
        when(market.refresh(any())).thenReturn(new Snapshot(List.of(entry(State.AVAILABLE)), false, false));
        open(EMPTY);
        assertEquals(Result.IMPORT, enter(1));
        var selected = mock(com.openggf.platform.PickedModPackage.class);
        when(selected.file()).thenReturn(file);
        page.importFile(selected);
        assertEquals(Result.NONE, finish());
        verify(selected).close();
        String message = String.join(" ", page.lines());
        assertTrue(message.contains("2 KiB"), message);
        assertFalse(message.contains("internal"));
        enter(0);
        assertEquals(Result.NONE, finish());
        assertEquals("theme", page.selected().id());
    }

    @Test void reopeningDiscoverRetriesAfterAFailedCheckWithoutReopeningMods() throws Exception {
        var cached = new Snapshot(List.of(offer("kart", "Kart")), true, false);
        var online = new Snapshot(cached.entries(), false, false);
        when(market.current()).thenReturn(EMPTY);
        when(market.refresh(any())).thenReturn(cached, online);
        var session = new ModShelfSession(market, null, mock(com.openggf.graphics.PixelFont.class),
                () -> java.util.concurrent.CompletableFuture.completedFuture(null));
        for (boolean offline : List.of(true, false)) {
            try (session) {
                session.open(List.of(), Set.of(), 0, null);
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (session.selected() == null && System.nanoTime() < deadline) {
                    session.update(MenuInput.NEUTRAL, 0, 0, false, false, false);
                    Thread.sleep(1);
                }
                assertNotNull(session.selected(), "Discover must check again on each live visit");
            }
            assertEquals(offline, session.local().offline());
        }
        verify(market, times(2)).refresh(any());
    }

    @Test void leavingDuringTheOpeningRefreshCancelsBeforeCommit() throws Exception {
        var cached = new Snapshot(List.of(entry(State.INSTALLED)), true, false);
        var request = new java.util.concurrent.CompletableFuture<Transfer>();
        var release = new CountDownLatch(1);
        when(market.refresh(any())).thenAnswer(call -> {
            request.complete(call.getArgument(0));
            release.await(5, TimeUnit.SECONDS);
            return cached;
        });
        page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 1, null);
        page.checkOnOpen();
        try {
            var transfer = request.get(5, TimeUnit.SECONDS);
            assertEquals("theme", page.selected().id());
            assertEquals(Result.CLOSE, back());
            assertEquals(Failure.CANCELLED, assertThrows(ShelfException.class, transfer::commit).failure());
        } finally {
            release.countDown();
            page.close();
        }
    }

    @Test void anOfflineOfferCanStillComeFromAFileOrRefreshInPlace() throws Exception {
        var offers = List.of(offer("kart", "Kart"));
        open(new Snapshot(offers, true, false, List.of(), Map.of(Source.OPENGGF, new Feed(Check.TIMEOUT, false))));
        assertTrue(said().contains("The connection timed out."));
        assertEquals(Action.REFRESH, page.actions().getFirst());
        assertTrue(page.actions().contains(Action.IMPORT));
        when(market.refresh(any())).thenReturn(new Snapshot(offers, false, false));
        enter(0);
        assertEquals(Result.NONE, finish());
        enter(0);
        assertEquals(Action.GET, page.actions().getFirst());
        assertFalse(page.actions().contains(Action.IMPORT));
        assertFalse(said().contains("The connection timed out."));
    }

    @Test void clickingWhileACancelIsOnItsWayDoesNothing() throws Exception {
        var held = new CountDownLatch(1);
        when(market.refresh(any())).thenAnswer(call -> { held.await(5, TimeUnit.SECONDS); return EMPTY; });
        open(EMPTY);
        enter(0);
        assertEquals(List.of(Action.CANCEL), page.actions());
        back();
        assertEquals(List.of(), page.actions());
        var click = new ModManagerScreen.MenuInput() {
            @Override public boolean pointerClick() { return true; }
            @Override public int pointerX() { return 100; }
            @Override public int pointerY() { return 190; }
        };
        try {
            for (int i = 0; i < 30; i++) assertEquals(Result.NONE, page.update(click, false, 0, 0, false, false, false));
        } finally { held.countDown(); }
        finish();
    }

    @Test void aNewOfferAloneKeepsDiscoverOpen() throws Exception {
        var cached = new Snapshot(List.of(entry(State.INSTALLED)), true, false);
        when(market.refresh(any())).thenReturn(new Snapshot(List.of(entry(State.UPDATE_AVAILABLE)), false, false));
        page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 1, null);
        page.checkOnOpen();
        assertEquals(Result.NONE, finish());
        assertEquals(State.UPDATE_AVAILABLE, page.selected().entry().state());
    }

    @Test void theFirstListKeepsDiscoverOpenWhenItNamesABuiltInMod() throws Exception {
        var kart = new Entry("kart", Source.OPENGGF, Kind.GAME, "Kart", "Race", List.of("OpenGGF"), "any",
                new Screenshot("d".repeat(64), 100, 104, 60), List.of(), NEW, OLD, null,
                State.UPDATE_AVAILABLE, true, "", List.of(), "", OLD);
        when(market.refresh(any())).thenReturn(new Snapshot(List.of(kart), false, false));
        page = new ModShelfBrowser(market, EMPTY, List.of(), Set.of(), 1, null);
        page.checkOnOpen();
        assertEquals(Result.NONE, finish());
    }

    @Test void openingRefreshRetiresWithdrawnModsEvenAfterLateBack() throws Exception {
        var cached = new Snapshot(List.of(entry(State.INSTALLED)), true, false);
        var committed = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(market.refresh(any())).thenAnswer(call -> {
            call.<Transfer>getArgument(0).commit();
            committed.countDown();
            release.await(5, TimeUnit.SECONDS);
            return new Snapshot(List.of(entry(State.WITHDRAWN)), false, false);
        });
        page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 1, null);
        page.checkOnOpen();
        try {
            assertTrue(committed.await(5, TimeUnit.SECONDS));
            assertEquals(Result.NONE, back());
        } finally {
            release.countDown();
        }
        assertEquals(Result.RELOAD, finish());
    }

    @Test void previewRestoresDetailsAndRefreshRetiresWithdrawnMods() throws Exception {
        var shown = entry(State.INSTALLED);
        var image = new PixelImage(40, 20, new int[800]);
        when(market.screenshot(eq(PHOTO), any())).thenReturn(image);
        when(market.refresh(any())).thenReturn(new Snapshot(List.of(entry(State.WITHDRAWN)), false, false));
        open(new Snapshot(List.of(shown), false, false));
        enter(page.actions().indexOf(Action.INFO));
        assertTrue(String.join(" ", page.lines()).contains("theme"));
        enter(page.actions().indexOf(Action.SCREENSHOTS));
        assertEquals(Result.NONE, finish());
        assertSame(image, page.screenshot());
        back();
        assertNull(page.screenshot());
        assertFalse(page.actions().contains(Action.REFRESH));
        assertFalse(page.actions().contains(Action.IMPORT));
        back();
        page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false);
        enter(page.actions().indexOf(Action.REFRESH));
        assertEquals(Result.RELOAD, finish());
        enter(0);
        assertEquals(List.of(Action.REMOVE, Action.INFO, Action.BACK), page.actions());
    }

    @Test void searchFromMoreSurvivesDetailsAndRefreshAndCanBeCleared() throws Exception {
        var first = offer("sitar-hero", "Sitar Hero");
        var second = offer("putt-putt-paradise", "Putt Putt Paradise");
        var snapshot = new Snapshot(List.of(first, second), false, false);
        when(market.refresh(any())).thenReturn(snapshot);
        page = new ModShelfBrowser(market, snapshot, List.of(), Set.of(), 0, null);

        // Open More -> Refresh and Import stay first; Search follows them and returns Result.SEARCH.
        page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false);
        assertEquals(List.of(Action.REFRESH, Action.IMPORT, Action.SEARCH, Action.BACK), page.actions());
        assertEquals(Result.SEARCH, enter(page.actions().indexOf(Action.SEARCH)));

        // Applying a search filters the list and survives Details -> Back.
        page.applySearch("sitar");
        assertEquals("sitar-hero", page.selected().id());
        enter(0); // Open Details
        assertTrue(page.actions().contains(Action.GET));
        back(); // Return to Discover
        assertEquals("sitar", page.query());
        assertEquals("sitar-hero", page.selected().id());

        // Background refresh preserves the active search query.
        page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false);
        assertEquals(List.of(Action.REFRESH, Action.IMPORT, Action.SEARCH, Action.CLEAR_SEARCH, Action.BACK), page.actions());
        enter(page.actions().indexOf(Action.REFRESH));
        assertEquals(Result.NONE, finish());
        assertEquals("sitar", page.query());
        assertEquals("sitar-hero", page.selected().id());

        // No-match search stays in browsing mode with null cover; Back clears search before closing Discover.
        page.applySearch("missing-mod");
        assertNull(page.selected());
        assertNull(page.cover());
        assertEquals(Result.NONE, back());
        assertEquals("", page.query());
        assertNotNull(page.selected());

        // Clear in More also clears an active search.
        page.applySearch("sitar");
        page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false);
        enter(page.actions().indexOf(Action.CLEAR_SEARCH));
        assertEquals("", page.query());
        assertNotNull(page.selected());
        assertEquals(Result.CLOSE, back());
    }

    @Test void searchingDuringOpeningRefreshKeepsRefreshAliveAndFindsIncomingMods() throws Exception {
        var cached = new Snapshot(List.of(offer("kart", "Kart")), true, false);
        var incoming = new Snapshot(List.of(offer("kart", "Kart"), offer("incoming", "Incoming Mod")), false, false);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(market.refresh(any())).thenAnswer(call -> {
            started.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return incoming;
        });
        page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 0, null);
        page.checkOnOpen();
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            // Shortcut, click on the search bar and Up+Enter must all open Search without cancelling refresh.
            var shortcut = new MenuInput() { @Override public boolean menuSearch() { return true; } };
            assertEquals(Result.SEARCH, page.update(shortcut, false, 0, 0, false, false, false));
            assertTrue(page.busy());
            var barClick = new MenuInput() {
                @Override public boolean pointerClick() { return true; }
                @Override public int pointerX() { return 40; }
                @Override public int pointerY() { return 115; }
            };
            assertEquals(Result.SEARCH, page.update(barClick, false, 0, 0, false, false, false));
            assertTrue(page.busy());
            assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, 1, false, false, false)); // back to row 0
            assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, -1, false, false, false)); // focus search bar
            assertEquals(Result.SEARCH, page.update(MenuInput.NEUTRAL, false, 0, 0, true, false, false));
            assertTrue(page.busy());
            // More -> Search (keyboard and pointer) must also keep the opening refresh alive.
            assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false));
            assertTrue(page.busy());
            assertEquals(Result.SEARCH, enter(page.actions().indexOf(Action.SEARCH)));
            assertTrue(page.busy());
            var moreTap = new MenuInput() {
                @Override public boolean pointerClick() { return true; }
                @Override public int pointerX() { return 290; }
                @Override public int pointerY() { return 12; }
            };
            assertEquals(Result.NONE, page.update(moreTap, false, 0, 0, false, false, false));
            assertTrue(page.busy());
            assertEquals(Result.SEARCH, enter(page.actions().indexOf(Action.SEARCH)));
            assertTrue(page.busy());

            // Search for a mod that only exists in the incoming snapshot.
            page.applySearch("incoming");
            assertNull(page.selected());
        } finally {
            release.countDown();
        }
        assertEquals(Result.NONE, finish());
        assertEquals("incoming", page.query());
        assertNotNull(page.selected());
        assertEquals("incoming", page.selected().id());
    }

    @Test void refreshCompletionPreservesSearchBarFocusOnConfirmFrame() throws Exception {
        var cached = new Snapshot(List.of(offer("kart", "Kart")), true, false);
        var incoming = new Snapshot(List.of(offer("kart", "Kart"), offer("golf", "Golf")), false, false);
        var release = new CountDownLatch(1);
        var done = new CountDownLatch(1);
        when(market.refresh(any())).thenAnswer(call -> {
            assertTrue(release.await(5, TimeUnit.SECONDS));
            done.countDown();
            return incoming;
        });
        page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 0, null);
        page.checkOnOpen();
        // Focus the search bar while the opening refresh is running.
        assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, -1, false, false, false));
        release.countDown();
        assertTrue(done.await(5, TimeUnit.SECONDS));
        // Wait briefly so the FutureTask transitions to isDone() before the confirm frame.
        Thread.sleep(20);
        // Confirming on the completion frame must open Search, not Details.
        assertEquals(Result.SEARCH, page.update(MenuInput.NEUTRAL, false, 0, 0, true, false, false));
        assertFalse(page.busy());
    }

    @Test void searchDoesNotReloadTitleWhileStorageAwaitsReread() throws Exception {
        failUnread(Action.REFRESH, new ShelfException(Failure.BUSY, "in use"));
        back(); // Dismiss the error message; returns to More while unread == true.
        assertEquals(Result.SEARCH, enter(page.actions().indexOf(Action.SEARCH)));
        // More closed to Discover browsing; shortcut while unread == true must also return SEARCH, not RELOAD.
        var shortcut = new MenuInput() { @Override public boolean menuSearch() { return true; } };
        assertEquals(Result.SEARCH, page.update(shortcut, false, 0, 0, false, false, false));
    }

    @Test void refreshCompletionDoesNotRedirectEmptySearchClicksToDetails() throws Exception {
        var cached = new Snapshot(List.of(offer("kart", "Kart")), true, false);
        var incoming = new Snapshot(List.of(offer("kart", "Kart"), offer("incoming", "Incoming Mod")), false, false);
        for (boolean touch : List.of(false, true)) {
            for (int clickX : List.of(40, 295)) {
                var release = new CountDownLatch(1);
                var done = new CountDownLatch(1);
                when(market.refresh(any())).thenAnswer(call -> {
                    assertTrue(release.await(5, TimeUnit.SECONDS));
                    done.countDown();
                    return incoming;
                });
                page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 0, null);
                page.checkOnOpen();
                page.applySearch("incoming");
                assertNull(page.selected());
                release.countDown();
                assertTrue(done.await(5, TimeUnit.SECONDS));
                Thread.sleep(20);
                var click = new MenuInput() {
                    @Override public boolean pointerClick() { return true; }
                    @Override public int pointerX() { return clickX; }
                    @Override public int pointerY() { return 42; }
                };
                Result result = page.update(click, touch, 0, 0, false, false, false);
                assertFalse(page.busy());
                if (clickX == 40) {
                    assertEquals(Result.SEARCH, result, "search bar click must open Search, not Details");
                    assertEquals("incoming", page.query());
                    assertEquals("incoming", page.selected().id());
                } else {
                    assertEquals(Result.NONE, result, "CLEAR click must clear search, not open Details");
                    assertEquals("", page.query());
                    assertFalse(page.actions().contains(Action.GET), "must not have opened Details");
                }
            }
        }
    }

    @Test void importClearsActiveSearchSoReloadFocusesImportedMod() throws Exception {
        var kart = offer("kart", "Kart");
        var imported = entry(State.INSTALLED);
        var before = new Snapshot(List.of(kart), false, false);
        var after = new Snapshot(List.of(kart, imported), false, false);
        Path file = Path.of("theme.jar");
        when(market.importFile(eq(file), any())).thenReturn(new ModShelf.Batch(after, Map.of()));
        page = new ModShelfBrowser(market, before, List.of(), Set.of(), 0, null);
        page.applySearch("kart");
        assertEquals("kart", page.selected().id());
        var selected = mock(com.openggf.platform.PickedModPackage.class);
        when(selected.file()).thenReturn(file);
        page.importFile(selected);
        assertEquals(Result.RELOAD, finish());
        assertEquals("", page.query());
        assertEquals("theme", page.selected().id());
    }

    @Test void refreshCompletionPreservesClickedRowIdentityAndIgnoresCancelClickOnEmptyShelf() throws Exception {
        // 1. Clicking Beta at (40, 140) when Alpha arrives during refresh must still open Beta, not Alpha.
        var before = new Snapshot(List.of(offer("beta", "Beta"), offer("gamma", "Gamma")), true, false);
        var after = new Snapshot(List.of(offer("alpha", "Alpha"), offer("beta", "Beta"), offer("gamma", "Gamma")), false, false);
        for (boolean touch : List.of(false, true)) {
            var release = new CountDownLatch(1);
            var done = new CountDownLatch(1);
            when(market.refresh(any())).thenAnswer(call -> {
                assertTrue(release.await(5, TimeUnit.SECONDS));
                done.countDown();
                return after;
            });
            page = new ModShelfBrowser(market, before, List.of(), Set.of(), 0, null);
            page.checkOnOpen();
            release.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
            Thread.sleep(20);
            var rowClick = new MenuInput() {
                @Override public boolean pointerClick() { return true; }
                @Override public int pointerX() { return 40; }
                @Override public int pointerY() { return 140; }
            };
            assertEquals(Result.NONE, page.update(rowClick, touch, 0, 0, false, false, false));
            assertEquals("beta", page.selected().id(), "must open clicked Beta, not newly inserted Alpha");
            assertTrue(page.actions().contains(Action.GET));
        }

        // 2. Clicking Cancel at (40, 185) on an empty opening shelf when mods arrive must NOT open Details.
        for (boolean touch : List.of(false, true)) {
            var release = new CountDownLatch(1);
            var done = new CountDownLatch(1);
            when(market.refresh(any())).thenAnswer(call -> {
                assertTrue(release.await(5, TimeUnit.SECONDS));
                done.countDown();
                return after;
            });
            page = new ModShelfBrowser(market, EMPTY, List.of(), Set.of(), 0, null);
            page.checkOnOpen();
            release.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
            Thread.sleep(20);
            var cancelClick = new MenuInput() {
                @Override public boolean pointerClick() { return true; }
                @Override public int pointerX() { return 40; }
                @Override public int pointerY() { return 185; }
            };
            assertEquals(Result.NONE, page.update(cancelClick, touch, 0, 0, false, false, false));
            assertFalse(page.actions().contains(Action.GET), "Cancel click on empty opening shelf must not open newly arrived mod");
        }
    }

    @Test void failedOpeningRefreshWhileInMoreShowsErrorInsteadOfRedirectingAction() throws Exception {
        var cached = new Snapshot(List.of(offer("kart", "Kart")), true, false);
        for (Action chosen : List.of(Action.BACK, Action.CLEAR_SEARCH)) {
            var release = new CountDownLatch(1);
            var done = new CountDownLatch(1);
            doAnswer(call -> {
                assertTrue(release.await(5, TimeUnit.SECONDS));
                done.countDown();
                throw new ShelfException(Failure.BUSY, "in use");
            }).when(market).refresh(any());
            page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 0, null);
            page.checkOnOpen();
            page.applySearch("kart");
            // Open More and move focus to Back or Clear while checking runs.
            assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false));
            int steps = page.actions().indexOf(chosen);
            for (int i = 0; i < steps; i++) page.update(MenuInput.NEUTRAL, false, 1, 0, false, false, false);
            release.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
            Thread.sleep(20);
            // Confirming on the error frame must show the error, not trigger IMPORT or another REFRESH.
            Result result = page.update(MenuInput.NEUTRAL, false, 0, 0, true, false, false);
            assertEquals(Result.NONE, result);
            assertFalse(page.busy(), "must not start another refresh");
            assertTrue(String.join(" ", page.lines()).contains("Another program is using this mod."), page.lines().toString());
        }
    }

    @Test void tappingBlankSpaceDuringOpeningRefreshDoesNotCancelIncomingSearchResults() throws Exception {
        var cached = new Snapshot(List.of(offer("kart", "Kart")), true, false);
        var incoming = new Snapshot(List.of(offer("kart", "Kart"), offer("incoming", "Incoming Mod")), false, false);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(market.refresh(any())).thenAnswer(call -> {
            started.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return incoming;
        });
        page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 0, null);
        page.checkOnOpen();
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            page.applySearch("incoming");
            assertNull(page.selected());
            var blankTap = new MenuInput() {
                @Override public boolean pointerClick() { return true; }
                @Override public int pointerX() { return 40; }
                @Override public int pointerY() { return 90; }
            };
            assertEquals(Result.NONE, page.update(blankTap, true, 0, 0, false, false, false));
            assertTrue(page.busy(), "blank-space tap must not cancel opening refresh");
        } finally {
            release.countDown();
        }
        assertEquals(Result.NONE, finish());
        assertNotNull(page.selected());
        assertEquals("incoming", page.selected().id());
    }

    @Test void confirmingDisappearedMoreActionOnRefreshCompletionDoesNotTriggerRefresh() throws Exception {
        var cached = new Snapshot(List.of(offer("kart", "Kart")), true, false);
        var emptyOnline = new Snapshot(List.of(), false, false);
        for (Action chosen : List.of(Action.SEARCH, Action.CLEAR_SEARCH)) {
            clearInvocations(market);
            var release = new CountDownLatch(1);
            var done = new CountDownLatch(1);
            doAnswer(call -> {
                assertTrue(release.await(5, TimeUnit.SECONDS));
                done.countDown();
                return emptyOnline;
            }).when(market).refresh(any());
            page = new ModShelfBrowser(market, cached, List.of(), Set.of(), 0, null);
            page.checkOnOpen();
            page.applySearch("kart");
            assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, 0, false, true, false));
            int steps = page.actions().indexOf(chosen);
            for (int i = 0; i < steps; i++) page.update(MenuInput.NEUTRAL, false, 1, 0, false, false, false);
            release.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
            Thread.sleep(20);
            assertEquals(Result.NONE, page.update(MenuInput.NEUTRAL, false, 0, 0, true, false, false));
            assertFalse(page.busy(), chosen + " disappearing must not start a second refresh");
            verify(market, times(1)).refresh(any());
        }
    }
}
