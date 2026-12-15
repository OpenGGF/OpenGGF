package com.openggf.level;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestLevelTransitionCoordinator {

    @Test
    void bonusEntryEndsTheSourceLevelBodyUntilTheRequestIsConsumed() {
        LevelTransitionCoordinator transitions = new LevelTransitionCoordinator();
        assertFalse(transitions.isLevelInactiveForTransition());
        transitions.requestBonusStageEntry(com.openggf.game.BonusStageType.SLOT_MACHINE);
        assertTrue(transitions.isLevelInactiveForTransition(),
                "accepted bonus entry sets the native restart edge before camera work");
        assertEquals(com.openggf.game.BonusStageType.SLOT_MACHINE, transitions.consumeBonusStageRequest());
        assertFalse(transitions.isLevelInactiveForTransition());
        transitions.setLevelInactiveForTransition(true);
        transitions.requestBonusStageEntry(com.openggf.game.BonusStageType.GUMBALL);
        transitions.consumeBonusStageRequest();
        assertTrue(transitions.isLevelInactiveForTransition(),
                "consuming bonus entry must preserve an independently pending level exit");
    }


    @Test
    void pendingBonusRequestDoesNotFreezeTheHostIterationThatConsumesIt() {
        LevelTransitionCoordinator transitions = new LevelTransitionCoordinator();
        transitions.requestBonusStageEntry(com.openggf.game.BonusStageType.GLOWING_SPHERE);
        assertTrue(transitions.isLevelInactiveForTransition());
        assertFalse(transitions.isLevelInactiveBeforeObjectPass(),
                "the object pass that consumes the request must still run");
        transitions.setLevelInactiveForTransition(true);
        assertTrue(transitions.isLevelInactiveBeforeObjectPass(),
                "an independent level exit still freezes the host iteration");
    }

    @Test
    void inLevelTitleCardCarriesDisplayResetIntentAndDispatchOffset() {
        LevelTransitionCoordinator transitions = new LevelTransitionCoordinator();

        transitions.requestInLevelTitleCard(1, 1, true, 7, 3, true, 5, 2);

        assertTrue(transitions.consumeInLevelTitleCardRequest());
        assertTrue(transitions.consumeInLevelTitleCardLevelGamestateResetRequest());
        assertEquals(7, transitions.consumeInLevelTitleCardResetAdditionalDispatches());
        assertEquals(3, transitions.consumeInLevelTitleCardResetPhaseOneDispatchOverlap());
        assertTrue(transitions.consumeInLevelTitleCardPlayerControlLockRequest());
        assertEquals(5, transitions.consumeInLevelTitleCardExitAdditionalDispatches());
        assertEquals(2, transitions.consumeInLevelTitleCardExitPhaseOneDispatchOverlap());
        assertFalse(transitions.consumeInLevelTitleCardRequest());
        assertFalse(transitions.consumeInLevelTitleCardLevelGamestateResetRequest());
        assertEquals(0, transitions.consumeInLevelTitleCardResetAdditionalDispatches());
        assertEquals(0, transitions.consumeInLevelTitleCardResetPhaseOneDispatchOverlap());
        assertFalse(transitions.consumeInLevelTitleCardPlayerControlLockRequest());
        assertEquals(0, transitions.consumeInLevelTitleCardExitAdditionalDispatches());
        assertEquals(0, transitions.consumeInLevelTitleCardExitPhaseOneDispatchOverlap());
    }

    @Test
    void zoneActRequestRetainsItsPostLoadMusicIntent() {
        LevelTransitionCoordinator transitions = new LevelTransitionCoordinator();

        transitions.requestZoneAndAct(2, 0, true, 0x05);

        assertTrue(transitions.consumeZoneActRequest());
        assertEquals(2, transitions.getRequestedZone());
        assertEquals(0, transitions.getRequestedAct());
        assertEquals(0x05, transitions.getRequestedMusicId());
    }

    @Test
    void namedAdvanceRetainsItsCauseThroughRewindAndOrdinaryRequestsReplaceIt() {
        LevelTransitionCoordinator transitions = new LevelTransitionCoordinator();
        transitions.requestNamedLevelAdvance(9, 0);
        var beforeFade = transitions.captureSanctuaryRewindState();

        transitions.requestZoneAndAct(4, 1, true);
        assertFalse(transitions.isRequestedLevelAdvance());

        transitions.restoreSanctuaryRewindState(beforeFade);
        assertTrue(transitions.consumeZoneActRequest());
        assertTrue(transitions.isRequestedLevelAdvance());
        assertTrue(transitions.isLevelInactiveForTransition());
        assertEquals(9, transitions.getRequestedZone());
        assertEquals(0, transitions.getRequestedAct());
        assertFalse(transitions.consumeZoneActRequest());
    }
}
