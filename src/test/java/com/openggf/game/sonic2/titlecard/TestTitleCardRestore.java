package com.openggf.game.sonic2.titlecard;

import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestTitleCardRestore {
    @BeforeAll
    static void withoutLevelOrPendingPlcs() {
        TestEnvironment.resetEngineOnly();
    }

    @Test
    void completedCardsReuseTheDestinationButRestoreBothPlanesAndSpriteTables() {
        var one = arrival(false);
        finish(one);
        var a = one.capture();
        var two = arrival(true);
        finish(two);
        two.publishTitleCardPresentation();
        var b = two.capture();
        var retained = b.obj34().foreground2();
        assertNotEquals(a.obj34().foreground2(), retained);
        assertNotEquals(a.obj34().publishedParts(), b.obj34().publishedParts());

        var card = new TitleCardManager();
        card.restore(a);
        var destination = card.obj34;
        for (var saved : List.of(b, a)) {
            card.restore(saved);
            assertSame(destination, card.obj34);
            assertEquals(saved, card.capture());
            assertSame(saved.obj34().planes(), card.capture().obj34().planes());
            // A recapture alone would only read the cached image.
            for (int player = 0; player < 2; player++) {
                var words = saved.obj34().planes().words(player);
                for (int i = 0; i < words.size(); i++) {
                    assertEquals(words.get(i), TitleCardNativeDisplayAccess.foregroundWord(card, player, i % 64, i / 64));
                }
            }
        }
        assertEquals(retained, b.obj34().foreground2());
    }

    @Test
    void rewindThroughArrivalLeaveAndTailReplaysPendingWork() {
        var live = arrival(true);
        var replay = arrival(false);
        finish(replay);
        var done = replay.capture();
        boolean fills = false, reveals = false, tail = false;
        for (int i = 0; i < 160 && !live.isComplete(); i++) {
            fills |= !TitleCardNativeDisplayAccess.pendingFills(live).isEmpty();
            reveals |= !TitleCardNativeDisplayAccess.pendingRowReveals(live).isEmpty();
            tail |= live.isOverlayActive();
            var previous = replay.obj34;
            replay.restore(live.capture());
            assertNotSame(previous, replay.obj34);
            tick(live);
            tick(replay);
            assertEquals(live.capture(), replay.capture());
            if (!replay.isComplete()) {
                var active = replay.obj34;
                replay.restore(done);
                assertNotSame(active, replay.obj34);
            }
        }
        assertTrue(fills && reveals && tail && live.isComplete());
    }

    @Test
    void aRetainedInitialCallbackCannotWriteToTheRestoredCardEvenAfterCompletion() {
        var card = arrival(false);
        card.deferInitialSetup();
        for (int i = 0; i < 80 && !card.zoneTileDecodeRequested(); i++) card.update();
        card.beginDecodedZoneTileUploads();
        var pass = card.prepareDeferredInitialTitleObjects();
        var name = pass.prepareNextCallback();
        name.run();
        for (Runnable next; (next = pass.prepareNextCallback()) != null; ) next.run();
        card.completeLockedIteration();
        finish(card);

        var original = card.obj34;
        var done = card.capture();
        card.restore(done);
        name.run();
        assertTrue(original.parts[Obj34.NAME].alive, "the old callback still targets its original slots");
        assertEquals(done, card.capture());
    }

    @Test
    void omittedCardsAndMissingSnapshotsKeepTheirOwnLifetime() {
        var card = new TitleCardManager();
        var empty = card.capture();
        card.beginOmittedPresentationExitTail(1, 0);
        var tail = card.capture();
        finish(card);
        var done = card.capture();
        var original = card.obj34;
        card.restore(done);
        assertNotSame(original, card.obj34);
        card.restore(tail);
        finish(card);
        assertEquals(done, card.capture());
        card.restore(empty);
        assertNull(card.obj34);
        card.restore(done);
        card.resetForMissingSnapshot();
        assertNull(card.obj34);
        assertThrows(NullPointerException.class, () -> card.restore(null));
        card.restore(done);
        assertEquals(done, card.capture());
    }

    private static TitleCardManager arrival(boolean twoPlayer) {
        var card = new TitleCardManager();
        card.beginCompetitionArrival(twoPlayer ? 3 : 0, twoPlayer ? 1 : 0);
        // Supply the mode normally selected from the competition session at init.
        if (twoPlayer) card.obj34.init(card.obj34.zoneFrame, card.obj34.actFrame, true);
        return card;
    }

    private static void tick(TitleCardManager card) {
        card.update();
        card.completeLockedIteration();
    }

    private static void finish(TitleCardManager card) {
        for (int i = 0; i < 160 && !card.isComplete(); i++) tick(card);
        assertTrue(card.isComplete());
    }
}
