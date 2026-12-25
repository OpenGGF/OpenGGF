package com.openggf.level;

import com.openggf.data.RomByteReader;
import com.openggf.game.InitStep;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission;
import com.openggf.game.internal.NativeLevelLoadPlan;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestNativeScreenInitialization {
    private static final NativeLevelLoadInputs INPUTS = NativeLevelLoadInputs.fromRom(
            RomByteReader.fromBytes(new byte[]{1}), List.of(new NativeLevelLoadInputs.RegionSelection(0,1)), List.of());
    @Test void theControllerRetainsActualPreparedWorkAndConsumesOnlySelectedInterrupts() {
        var manager = mock(LevelManager.class); manager.nativeLoads = new NativeLevelLoadController();
        var decisions = new ArrayDeque<>(List.of(NativeLevelLoadPhaseAdmission.Decision.HOLD,
                NativeLevelLoadPhaseAdmission.Decision.VINT_0, NativeLevelLoadPhaseAdmission.Decision.RESUME));
        var events = new ArrayList<String>();
        NativeLevelLoadAccess.beginRepresentedTimingRun(manager, phase -> {
            assertEquals(1, phase.loadOrdinal()); assertEquals(1, phase.phaseOrdinal()); return decisions.removeFirst();
        });
        var plan = new NativeLevelLoadPlan(List.of(new NativeLevelLoadPlan.Section(
                NativeLevelLoadPhaseAdmission.Phase.LEVEL_SETUP, () -> INPUTS, () -> true,
                List.of(new InitStep("prepare", "ROM-backed font", () -> events.add("prepare"))),
                List.of(new InitStep("commit", "ready font", () -> events.add("commit"))))));
        NativeLevelLoadAccess.beginScreenInitialization(manager, plan, () -> events.add("vint0"),
                () -> events.add("complete"), () -> events.add("cleanup"));
        assertEquals(List.of("prepare"), events);
        assertTrue(NativeLevelLoadAccess.isPending(manager));
        assertThrows(IllegalStateException.class, () -> NativeLevelLoadAccess.beginRepresentedTimingRun(
                manager, NativeLevelLoadPhaseAdmission.IMMEDIATE));
        assertTrue(NativeLevelLoadAccess.resumeScreenInitialization(manager));
        assertEquals(List.of("prepare","vint0","commit","complete","cleanup"), events);
        assertFalse(NativeLevelLoadAccess.isPending(manager));
        assertFalse(NativeLevelLoadAccess.resumeScreenInitialization(manager));
    }
    @Test void failedAdmissionRetiresItsContinuationAndCleansUpExactlyOnce() {
        var manager = mock(LevelManager.class); manager.nativeLoads = new NativeLevelLoadController();
        NativeLevelLoadAccess.setAdmission(manager, phase -> { throw new IllegalStateException("mismatch"); });
        int[] cleanup = {0};
        var plan = new NativeLevelLoadPlan(List.of(new NativeLevelLoadPlan.Section(
                NativeLevelLoadPhaseAdmission.Phase.LEVEL_SETUP, () -> INPUTS, () -> true, List.of(), List.of())));
        assertThrows(IllegalStateException.class, () -> NativeLevelLoadAccess.beginScreenInitialization(
                manager, plan, () -> fail("no interrupt selected"), () -> fail("not complete"), () -> cleanup[0]++));
        assertFalse(NativeLevelLoadAccess.isPending(manager));
        assertEquals(1, cleanup[0]);
    }

    @Test void initialObjectCutKeepsTheServiceBetweenTheTwoSetsOfReads() {
        var manager = mock(LevelManager.class);
        manager.nativeLoads = new NativeLevelLoadController();
        var decisions = new ArrayDeque<>(List.of(NativeLevelLoadPhaseAdmission.Decision.HOLD,
                NativeLevelLoadPhaseAdmission.Decision.VINT_0,
                NativeLevelLoadPhaseAdmission.Decision.RESUME,
                NativeLevelLoadPhaseAdmission.Decision.RESUME));
        var kind = NativeLevelLoadPhaseAdmission.Phase.INITIAL_OBJECTS;
        var clock = new java.util.concurrent.atomic.AtomicInteger();
        var reads = new ArrayList<Integer>();
        NativeLevelLoadAccess.beginRepresentedTimingRun(manager, phase -> decisions.removeFirst());
        var plan = new NativeLevelLoadPlan(List.of(
                new NativeLevelLoadPlan.Section(kind, () -> INPUTS, () -> true,
                        List.of(new InitStep("playable", "RunObjects playable dispatch",
                                () -> reads.add(clock.get()))), List.of()),
                new NativeLevelLoadPlan.Section(kind, () -> INPUTS, () -> true, List.of(),
                        List.of(new InitStep("later callbacks", "RunObjects after playable dispatch", () -> {
                            // The native ARZ2 restart takes ten RNG reads after the interrupt.
                            for (int i = 0; i < 10; i++) reads.add(clock.get());
                        })))));
        NativeLevelLoadAccess.beginScreenInitialization(manager, plan, clock::incrementAndGet,
                () -> { }, () -> { });
        assertEquals(List.of(0), reads);
        assertTrue(NativeLevelLoadAccess.resumeScreenInitialization(manager));
        var expected = new ArrayList<>(List.of(0));
        expected.addAll(java.util.Collections.nCopies(10, 1));
        assertEquals(expected, reads);
        assertTrue(decisions.isEmpty());
        assertFalse(NativeLevelLoadAccess.isPending(manager));
    }

    @Test void heldCallbackIsPreparedOnceAndItsSuccessorIsSelectedAfterCommit() {
        var manager = mock(LevelManager.class);
        manager.nativeLoads = new NativeLevelLoadController();
        var kind = NativeLevelLoadPhaseAdmission.Phase.INITIAL_OBJECTS;
        var choices = new ArrayList<Integer>();
        var remainingWork = new ArrayDeque<>(List.of(1));
        NativeLevelLoadAccess.beginRepresentedTimingRun(manager, phase -> {
            assertEquals(1, phase.phaseOrdinal());
            return NativeLevelLoadPhaseAdmission.Decision.HOLD;
        });
        var plan = new NativeLevelLoadPlan(List.of(), () -> {
            Integer operation = remainingWork.pollFirst();
            if (operation == null) return null;
            choices.add(operation);
            return new NativeLevelLoadPlan.Section(kind, () -> INPUTS, () -> true, List.of(),
                    operation == 1
                            ? List.of(new InitStep("spawn successor", "first RunObjects callback",
                                    () -> remainingWork.add(2)))
                            : List.of());
        }, List.of());
        NativeLevelLoadAccess.beginScreenInitialization(manager, plan,
                () -> fail("no interrupt recorded"), () -> { }, () -> { });
        assertEquals(List.of(1), choices);
        NativeLevelLoadAccess.setAdmission(manager, phase -> NativeLevelLoadPhaseAdmission.Decision.RESUME);
        assertTrue(NativeLevelLoadAccess.resumeScreenInitialization(manager));
        assertEquals(List.of(1, 2), choices);
        assertFalse(NativeLevelLoadAccess.isPending(manager));
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void completionFailureKeepsItsIdentityAndSuppressesCleanupFailure(boolean error) {
        var manager = mock(LevelManager.class); manager.nativeLoads = new NativeLevelLoadController();
        Throwable primary = error ? new AssertionError("completion") : new IllegalStateException("completion");
        var secondary = new IllegalArgumentException("cleanup");
        int[] cleanup = {0};
        var plan = new NativeLevelLoadPlan(List.of(new NativeLevelLoadPlan.Section(
                NativeLevelLoadPhaseAdmission.Phase.LEVEL_SETUP, () -> INPUTS, () -> true, List.of(), List.of())));
        Throwable actual = assertThrows(primary.getClass(), () -> NativeLevelLoadAccess.beginScreenInitialization(
                manager, plan, () -> fail("no interrupt selected"), () -> {
                    if (primary instanceof Error fatal) throw fatal;
                    throw (RuntimeException) primary;
                }, () -> { cleanup[0]++; throw secondary; }));
        assertSame(primary, actual);
        assertArrayEquals(new Throwable[]{secondary}, actual.getSuppressed());
        assertEquals(1, cleanup[0]);
        assertFalse(NativeLevelLoadAccess.isPending(manager));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void failedHeldAdmissionRetiresItsJobAndSuppressesCleanupFailure(boolean error) {
        var manager = mock(LevelManager.class); manager.nativeLoads = new NativeLevelLoadController();
        Throwable primary = error ? new AssertionError("admission") : new IllegalStateException("admission");
        var secondary = new IllegalArgumentException("cleanup");
        int[] admission = {0}, cleanup = {0};
        NativeLevelLoadAccess.setAdmission(manager, phase -> {
            if (admission[0]++ == 0) return NativeLevelLoadPhaseAdmission.Decision.HOLD;
            if (primary instanceof Error fatal) throw fatal;
            throw (RuntimeException) primary;
        });
        var plan = new NativeLevelLoadPlan(List.of(new NativeLevelLoadPlan.Section(
                NativeLevelLoadPhaseAdmission.Phase.LEVEL_SETUP, () -> INPUTS, () -> true, List.of(), List.of())));
        NativeLevelLoadAccess.beginScreenInitialization(manager, plan,
                () -> fail("no interrupt selected"), () -> fail("failed job cannot complete"),
                () -> { cleanup[0]++; throw secondary; });
        assertTrue(NativeLevelLoadAccess.isPending(manager));
        Throwable actual = assertThrows(primary.getClass(), () -> NativeLevelLoadAccess.resumeScreenInitialization(manager));
        assertSame(primary, actual);
        assertArrayEquals(new Throwable[]{secondary}, actual.getSuppressed());
        assertEquals(1, cleanup[0]);
        assertFalse(NativeLevelLoadAccess.isPending(manager));
        assertFalse(NativeLevelLoadAccess.resumeScreenInitialization(manager));
    }
}
