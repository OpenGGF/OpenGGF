package com.openggf.mods.marketplace;

import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf.Entry;
import com.openggf.mods.marketplace.ModShelf.Failure;
import com.openggf.mods.marketplace.ModShelf.Kind;
import com.openggf.mods.marketplace.ModShelf.ShelfException;
import com.openggf.mods.marketplace.ModShelf.Snapshot;
import com.openggf.mods.marketplace.ModShelf.Source;
import com.openggf.mods.marketplace.ModShelf.State;
import com.openggf.mods.marketplace.ModShelf.Transfer;
import com.openggf.mods.marketplace.ModShelf.Version;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestModShelf {
    private static final Version OLD = new Version("1.0.0", 100, "a".repeat(64));
    private static final Version NEW = new Version("1.1.0", 120, "b".repeat(64));

    private static final Screenshot COVER = new Screenshot("c".repeat(64), 24 * 1024, 104, 60);

    private static Entry entry(Source source, Version offered, Version installed, Version previous,
                               State state, boolean playable, String needs) {
        return new Entry("boss-rush", source, Kind.CHALLENGE, "Boss Rush", "Every boss.", List.of("OpenGGF"),
                "s2", COVER, List.of(), offered, installed, previous, state, playable, needs);
    }

    private static void invalid(Version offered, Version installed, Version previous, State state,
                                boolean playable, String needs) {
        assertThrows(IllegalArgumentException.class,
                () -> entry(Source.OPENGGF, offered, installed, previous, state, playable, needs));
    }

    @Test
    void cancellingStopsATransferUntilItIsCommitted() throws ShelfException {
        var stopped = new Transfer();
        stopped.advance(40, 100);
        assertEquals(40, stopped.done());
        assertEquals(100, stopped.total());
        assertTrue(stopped.cancel());
        assertEquals(Failure.CANCELLED,
                assertThrows(ShelfException.class, () -> stopped.advance(50, 100)).failure());
        assertEquals(Failure.CANCELLED, assertThrows(ShelfException.class, stopped::commit).failure());
        assertEquals(40, stopped.done());

        var finished = new Transfer();
        finished.commit();
        assertFalse(finished.cancel());
        assertDoesNotThrow(() -> finished.advance(100, 100));
    }

    @Test
    void anUpdateCanBeOfferedWhetherOrNotTheInstalledVersionStillRuns() {
        entry(Source.OPENGGF, NEW, OLD, null, State.UPDATE_AVAILABLE, true, "");
        entry(Source.OPENGGF, NEW, OLD, null, State.UPDATE_AVAILABLE, false, "");
        entry(Source.OPENGGF, null, OLD, null, State.WAITING_FOR_UPDATE, false, "");
        invalid(null, OLD, null, State.UPDATE_AVAILABLE, true, "");
        invalid(null, OLD, null, State.WAITING_FOR_UPDATE, true, "");
    }

    @Test
    void entriesCannotContradictTheirState() {
        invalid(NEW, OLD, null, State.AVAILABLE, true, "");
        invalid(NEW, null, null, State.AVAILABLE, true, "");
        invalid(NEW, null, OLD, State.AVAILABLE, false, "");
        invalid(null, null, null, State.INSTALLED, false, "");
        invalid(null, OLD, null, State.WITHDRAWN, true, "");
        invalid(null, null, null, State.NEEDS_NEWER_ENGINE, false, "");
        entry(Source.OPENGGF, null, null, null, State.NEEDS_NEWER_ENGINE, false, "0.8.20270110");
        invalid(null, null, null, State.NEEDS_MOD, false, "");
        entry(Source.OPENGGF, null, null, null, State.NEEDS_MOD, false, "Helper 1.0.0");
    }

    @Test
    void coversHaveOneSizeAndOnlyReviewedDataMayOmitThem() {
        covered(Source.REVIEWED_DATA, null);
        for (var cover : new Screenshot[] {null, new Screenshot("c".repeat(64), 24 * 1024 + 1, 104, 60),
                new Screenshot("c".repeat(64), 1024, 105, 60), new Screenshot("c".repeat(64), 1024, 104, 61)})
            assertThrows(IllegalArgumentException.class, () -> covered(Source.OPENGGF, cover));
    }

    private static Entry covered(Source source, Screenshot cover) {
        return new Entry("boss-rush", source, Kind.CHALLENGE, "Boss Rush", "Every boss.", List.of("OpenGGF"),
                "s2", cover, List.of(), NEW, null, null, State.AVAILABLE, false, "");
    }

    @Test
    void oneIdHasOneEntryAcrossBothSources() {
        var official = entry(Source.OPENGGF, NEW, null, null, State.AVAILABLE, false, "");
        var data = entry(Source.REVIEWED_DATA, NEW, null, null, State.AVAILABLE, false, "");
        assertEquals(1, new Snapshot(List.of(official), false, false).entries().size());
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(List.of(official, data), false, false));
    }
}
