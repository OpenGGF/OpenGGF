package com.openggf.level;

import com.openggf.game.BonusStageType;
import com.openggf.level.objects.PersistentRespawnState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestLevelTransitionCoordinatorPeeks {
    @Test
    void freshRamResetStartsWithNoNativeStarPostEligibility() {
        var coordinator = new LevelTransitionCoordinator();
        assertFalse(coordinator.isLastStarPostHitSet());
        coordinator.setLastStarPostHit();
        coordinator.resetState();
        assertFalse(coordinator.isLastStarPostHitSet());
    }

    @Test
    void rewindRestoresBothSidesOfAnInitialTitleRequest() {
        var transitions = new LevelTransitionCoordinator();
        var adapter = new LevelTransitionRewindAdapter(transitions,
                new FreshLevelTransitionBoundaryController(), org.mockito.Mockito.mock(LevelManager.class));
        transitions.requestTitleCard(7, 1);
        var pending = adapter.capture();
        assertTrue(transitions.consumeTitleCardRequest());
        transitions.markInitialPresentationOmitted();
        transitions.markInitialPresentationPlcsCompleted();
        var consumed = adapter.capture();

        transitions.requestTitleCard(4, 0);
        adapter.restore(pending);
        assertEquals(7, transitions.getTitleCardZone());
        assertEquals(1, transitions.getTitleCardAct());
        assertFalse(transitions.isInitialPresentationOmitted());
        assertFalse(transitions.initialPresentationPlcsCompleted());
        assertTrue(transitions.consumeTitleCardRequest());
        assertFalse(transitions.consumeTitleCardRequest());

        transitions.requestTitleCard(3, 0);
        adapter.restore(consumed);
        assertFalse(transitions.consumeTitleCardRequest());
        assertEquals(7, transitions.getTitleCardZone());
        assertEquals(1, transitions.getTitleCardAct());
        assertTrue(transitions.isInitialPresentationOmitted());
        assertTrue(transitions.initialPresentationPlcsCompleted());
    }

    @Test
    void bonusPeekDoesNotConsume() {
        LevelTransitionCoordinator c = new LevelTransitionCoordinator();
        assertNull(c.peekBonusStageRequest());
        c.requestBonusStageEntry(BonusStageType.GUMBALL);
        assertEquals(BonusStageType.GUMBALL, c.peekBonusStageRequest());
        assertEquals(BonusStageType.GUMBALL, c.peekBonusStageRequest()); // still pending
        assertEquals(BonusStageType.GUMBALL, c.consumeBonusStageRequest()); // consumer still works
        assertNull(c.peekBonusStageRequest()); // cleared by consume, not by peek
    }

    @Test
    void specialStagePeekDoesNotConsume() {
        LevelTransitionCoordinator c = new LevelTransitionCoordinator();
        assertFalse(c.isSpecialStageRequested());
        c.requestSpecialStageFromCheckpoint();
        assertTrue(c.isSpecialStageRequested());
        assertTrue(c.isSpecialStageRequested()); // still pending
        assertTrue(c.consumeSpecialStageRequest());
        assertFalse(c.isSpecialStageRequested());
    }

    @Test
    void armedTypedSpecialStageEntryIsPeekableAndAdvancesExactlyOnce() {
        LevelTransitionCoordinator c = new LevelTransitionCoordinator();
        c.advanceToSpecialStageEntryRoutine();

        assertTrue(c.isSpecialStageRequested());
        assertNotNull(c.consumeSpecialStageEntryRequest());
        assertTrue(c.consumeSpecialStageEntryLevelAdvance());
        assertFalse(c.consumeSpecialStageEntryLevelAdvance());
        assertFalse(c.isSpecialStageRequested());
    }

    @Test
    void sanctuaryReentryAndExitRetainSavedReturnUntilOriginRestoreCompletes() {
        LevelTransitionCoordinator c = new LevelTransitionCoordinator();
        BigRingReturnState saved = new BigRingReturnState(
                0x1234, 0x456, 0x1100, 0x300, 42,
                (byte) 0x0C, (byte) 0x0D, 0x700, 6, 0x380,
                7, 1, 3, 4, 0x220, 0x330, 0x100, 0x200);
        c.saveBigRingReturn(saved);

        c.markSanctuaryReentry(5);
        assertEquals(5, c.sanctuaryReentryStage().orElseThrow());
        assertTrue(c.sanctuaryReturnContext().isEmpty(),
                "legacy overload retains progression-derived success semantics");
        assertSame(saved, c.getBigRingReturn());

        c.clearLastStarPostHit(); // SSEntryFlash_GoSS's earlier hub-entry clear.
        assertFalse(c.isLastStarPostHitSet());
        assertTrue(c.requestSanctuaryExit());
        assertTrue(c.isLastStarPostHitSet(), "loc90C58 publishes Saved2 eligibility before Level assembly");
        assertFalse(c.requestSanctuaryExit(), "exit request is idempotent");
        assertEquals(7, c.getRequestedZone());
        assertEquals(1, c.getRequestedAct());
        assertTrue(c.isSanctuaryOriginRestorePending(7, 1));
        assertSame(saved, c.getBigRingReturn());

        c.completeSanctuaryOriginRestore();
        assertTrue(c.sanctuaryReentryStage().isEmpty());
        assertFalse(c.hasBigRingReturn());
        assertFalse(c.isSanctuaryOriginRestorePending(7, 1));
    }

    @Test
    void sanctuaryTransitionStateRoundTripsForRewind() {
        LevelTransitionCoordinator c = new LevelTransitionCoordinator();
        BigRingReturnState saved = new BigRingReturnState(
                1, 2, 3, 4, 5, (byte) 6, (byte) 7, 8, 9, 10);
        PersistentRespawnState respawn = new PersistentRespawnState(
                new long[]{1L}, new long[]{2L}, new long[]{3L}, new long[]{4L}, new byte[]{5});
        c.saveBigRingReturn(saved, respawn);
        c.clearLastStarPostHit();
        c.markSanctuaryReentry(2, true);
        LevelTransitionRewindAdapter adapter = new LevelTransitionRewindAdapter(c,
                new FreshLevelTransitionBoundaryController(), org.mockito.Mockito.mock(LevelManager.class));
        var snapshot = adapter.capture();

        c.requestSanctuaryExit();
        c.completeSanctuaryOriginRestore();
        adapter.restore(snapshot);

        assertEquals(2, c.sanctuaryReentryStage().orElseThrow());
        assertEquals(new SanctuaryReturnContext(2, true),
                c.sanctuaryReturnContext().orElseThrow());
        assertSame(saved, c.getBigRingReturn());
        assertSame(respawn, c.getBigRingReturnRespawnState());
        assertFalse(c.isLastStarPostHitSet());
        assertFalse(c.isSanctuaryOriginRestorePending(-1, -1));
        assertFalse(c.consumeZoneActRequest(),
                "rewind before exit request must not retain a generic zone request");
    }

    @Test
    void completingSanctuaryRestoreClearsSaved2AndRespawnRingSnapshot() {
        LevelTransitionCoordinator c = new LevelTransitionCoordinator();
        BigRingReturnState saved = new BigRingReturnState(
                1, 2, 3, 4, 5, (byte) 6, (byte) 7, 8, 9, 10,
                7, 1, 2, 3, 4, 5, 6, 7);
        c.saveBigRingReturn(saved, new PersistentRespawnState(
                new long[]{1L}, new long[]{2L}, new long[]{3L}, new long[]{4L}, new byte[]{5}));
        c.markSanctuaryReentry(4);
        assertTrue(c.requestSanctuaryExit());

        c.completeSanctuaryOriginRestore();

        assertFalse(c.hasBigRingReturn());
        assertNull(c.getBigRingReturnRespawnState());
        assertNull(c.bigRingReturnRingStatusTable());
    }

    @Test
    void sanctuaryExitRequestAndPendingRestoreRoundTripAtomically() {
        LevelTransitionCoordinator c = new LevelTransitionCoordinator();
        BigRingReturnState saved = new BigRingReturnState(
                1, 2, 3, 4, 5, (byte) 6, (byte) 7, 8, 9, 10,
                7, 1, 2, 3, 4, 5, 6, 7);
        c.saveBigRingReturn(saved);
        c.markSanctuaryReentry(4);
        assertTrue(c.requestSanctuaryExit());
        LevelTransitionRewindAdapter adapter = new LevelTransitionRewindAdapter(c,
                new FreshLevelTransitionBoundaryController(), org.mockito.Mockito.mock(LevelManager.class));
        var snapshot = adapter.capture();

        assertTrue(c.consumeZoneActRequest());
        c.completeSanctuaryOriginRestore();
        c.setSuppressNextMusicChange(true);
        adapter.restore(snapshot);

        assertTrue(c.isSanctuaryOriginRestorePending(7, 1));
        assertTrue(c.consumeZoneActRequest(),
                "rewind after exit request must restore its generic request edge");
        assertEquals(7, c.getRequestedZone());
        assertEquals(1, c.getRequestedAct());
        assertEquals(-1, c.getRequestedMusicId());
        assertTrue(c.isLevelInactiveForTransition());
        assertFalse(c.isSuppressNextMusicChange());
        assertSame(saved, c.getBigRingReturn());
    }
}
