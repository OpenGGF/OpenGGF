package com.openggf.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;

class TestCreditsFlight {
    @Test void steeringAddsToTheNewImpulseAndOnlyTheImpulseDecays() {
        var neutral = new CreditsPilot(80, 80);
        var right = new CreditsPilot(80, 80);
        for (int tick = 0; tick < 24; tick++) {
            neutral.step(0, tick == 0, 320);
            right.step(INPUT_RIGHT, tick == 0, 320);
            assertEquals(0x600 - tick * 0x40, right.impulseX());
            assertEquals(neutral.x() + (tick + 1) * 3, right.x());
        }
        assertEquals(80 + 75, neutral.x());
        assertEquals(80 + 147, right.x());
        neutral.step(0, false, 320);
        assertEquals(155, neutral.x());
        right.step(INPUT_LEFT, true, 320);
        assertEquals(-0x600, right.impulseX());
        assertEquals(218, right.x());
        right.step(INPUT_UP | INPUT_DOWN | INPUT_RIGHT, true, 320);
        assertEquals(0, right.impulseX(), "contradictory direction entries are zero, not neutral dash");
        assertEquals(218, right.x());
    }

    @Test void diagonalMotionKeepsFractionsAndDecaysSymmetricallyWithoutOvershoot() {
        var pilot = new CreditsPilot(160, 80);
        int dir = INPUT_LEFT | INPUT_DOWN;
        for (int tick = 0; tick < 10; tick++) pilot.step(dir, false, 320);
        assertEquals(160 - Math.ceilDiv(10 * 0x21f, 256), pilot.x());
        assertEquals(80 + (10 * 0x21f >> 8), pilot.y());
        pilot.step(dir, true, 320);
        for (int tick = 0; tick < 20; tick++) {
            int expected = Math.max(0, 0x43e - tick * 0x40);
            assertEquals(-expected, pilot.impulseX());
            assertEquals(expected, pilot.impulseY());
            pilot.step(0, false, 320);
        }
        pilot.step(INPUT_UP, true, 320);
        assertEquals(0, pilot.impulseX());
        assertEquals(-0x600, pilot.impulseY());
    }

    @Test void aBlockedAxisRejectsTheWholeStepIndependentlyAndResizeClamps() {
        var pilot = new CreditsPilot(309, 90);
        pilot.step(INPUT_RIGHT | INPUT_DOWN, true, 320);
        assertEquals(309, pilot.x());
        assertEquals(96, pilot.y());
        pilot = new CreditsPilot(CreditsPilot.LEFT + 1, CreditsPilot.TOP + 1);
        pilot.step(INPUT_UP | INPUT_LEFT, true, 320);
        assertEquals(CreditsPilot.LEFT + 1, pilot.x());
        assertEquals(CreditsPilot.TOP + 1, pilot.y());
        pilot = new CreditsPilot(450, CreditsPilot.BOTTOM);
        pilot.step(INPUT_DOWN | INPUT_LEFT, false, 528);
        assertEquals(447, pilot.x());
        assertEquals(CreditsPilot.BOTTOM, pilot.y());
        pilot.resize(320);
        assertEquals(310, pilot.x());
    }

    @Test void parkedAndSteeringOnlyPassesCannotCollectAndMissesReturnAfterTheRoster() {
        var flight = new CreditsFlight(320, new int[]{40, 45, 50});
        var arrivals = new ArrayList<Integer>();
        CreditsFlight.Name previous = null;
        for (int tick = 0; tick < 660; tick++) {
            var newest = flight.names().getLast();
            if (newest != previous) {
                arrivals.add(newest.index);
                assertEquals(arrivals.size() % 2 == 1 ? CreditsFlight.UPPER : CreditsFlight.LOWER, newest.y);
                previous = newest;
            }
            flight.step(tick >= 120 && tick < 160 ? INPUT_RIGHT : 0, false);
            assertTrue(flight.names().stream().allMatch(name -> name.litWidth() == 0));
            assertEquals(-1, flight.showing());
        }
        assertEquals(List.of(0, 1, 2, 0, 1), arrivals);
        assertEquals(0, flight.stashed());
    }

    @ParameterizedTest @ValueSource(ints = {320, 528})
    void aLongMovingSpanLightsContinuouslyAndSteeringFinishesAfterDashDecay(int width) {
        var flight = new CreditsFlight(width, new int[]{220});
        approach(flight);
        var name = flight.names().getFirst();
        int last = 0;
        for (int i = 0; i < 24; i++) {
            flight.step(INPUT_RIGHT, i == 0);
            assertEquals(0, name.litStart());
            assertTrue(name.litWidth() > last);
            last = name.litWidth();
        }
        assertEquals(-1, flight.showing());
        flight.step(INPUT_RIGHT, false);
        assertEquals(0, flight.pilot().impulseX());
        assertTrue(name.litWidth() < name.width);
        for (int i = 0; i < 40 && flight.showing() < 0; i++) flight.step(INPUT_RIGHT, false);
        assertEquals(0, flight.showing());
        assertTrue(flight.names().isEmpty());
        assertEquals(name.width, name.litWidth());
    }

    @Test void verticalExitDropsThePassAndADashInTheMiddleCannotResumeIt() {
        var flight = new CreditsFlight(320, new int[]{180});
        approach(flight);
        var name = flight.names().getFirst();
        flight.step(INPUT_RIGHT, true);
        assertTrue(name.litWidth() > 0);
        for (int i = 0; i < 6; i++) flight.step(INPUT_UP, false);
        assertEquals(0, name.litWidth());
        for (int i = 0; i < 6; i++) flight.step(INPUT_DOWN, false);
        assertEquals(name.y, flight.pilot().y());
        assertTrue(flight.pilot().x() > name.x() + CreditsPilot.RADIUS);
        for (int i = 0; i < 60; i++) flight.step(INPUT_RIGHT, i == 0);
        assertEquals(0, name.litWidth());
        assertEquals(-1, flight.showing());
    }

    @Test void theRoundedRimDoesNotCollectAtAQuillOrAtTheCornerOfItsBoundingBox() {
        var flight = new CreditsFlight(320, new int[]{100});
        approach(flight);
        var name = flight.names().getFirst();
        for (int i = 0; i < 4; i++) flight.step(INPUT_UP, false);
        assertEquals(12, name.y - flight.pilot().y());
        flight.step(0, true);
        // Seven pixels above the edge of the text, the 8-pixel rim reaches only three pixels sideways.
        assertEquals(3, name.litWidth() + name.x() - flight.pilot().x());
        flight.step(INPUT_UP, false);
        assertEquals(0, name.litWidth());
    }

    @Test void aLeftwardDashSweepsFromTheRightEdge() {
        var flight = new CreditsFlight(320, new int[]{38});
        var name = flight.names().getFirst();
        for (int i = 0; i < 210 && name.x() + name.width > flight.pilot().x() - 9; i++) flight.step(0, false);
        flight.step(INPUT_LEFT, true);
        assertTrue(name.litWidth() > 0);
        assertEquals(name.width - name.litWidth(), name.litStart());
        for (int i = 0; i < 10; i++) flight.step(INPUT_LEFT, false);
        assertEquals(0, flight.showing());
    }

    @Test void nativeAndWideNamesReachThePlayerAtTheSameTime() {
        var nativeFlight = new CreditsFlight(320, new int[]{50, 50});
        var wide = new CreditsFlight(528, new int[]{50, 50});
        for (int tick = 0; tick < 200; tick++) {
            assertEquals(nativeFlight.names().size(), wide.names().size());
            assertEquals(nativeFlight.names().getFirst().x() / 320., wide.names().getFirst().x() / 528., .006);
            nativeFlight.step(0, false);
            wide.step(0, false);
        }
        assertEquals(2, wide.names().size());
    }

    @ParameterizedTest @ValueSource(ints = {528, 800})
    void leftwardSteeringCanStillOvertakeANameAfterTheDashFades(int width) {
        var flight = new CreditsFlight(width, new int[]{100});
        var name = flight.names().getFirst();
        for (int t = 0; t < 180 && name.x() + name.width > flight.pilot().x() - 10; t++)
            flight.step(INPUT_RIGHT, false);
        for (int t = 0; t < 25; t++) flight.step(INPUT_LEFT, t == 0);
        assertEquals(0, flight.pilot().impulseX());
        assertTrue(name.litWidth() > 0 && name.litWidth() < name.width);
        for (int t = 0; t < 150 && flight.showing() < 0; t++) flight.step(INPUT_LEFT, false);
        assertEquals(0, flight.showing());
    }

    @Test void showcaseQueuesInOrderAndOnlyTheFinalLeftStashGrantsHyper() {
        var flight = new CreditsFlight(320, new int[]{30, 30});
        approach(flight);
        collect(flight);
        long first = flight.tick();
        assertEquals(0, flight.showing());
        for (int i = 0; i < 19; i++) flight.step(INPUT_DOWN, false);
        approach(flight);
        collect(flight);
        assertTrue(flight.names().isEmpty());
        assertEquals(0, flight.showing(), "second completion waits behind the first");
        for (int i = 0; i < 2; i++) {
            while (flight.tick() - first < CreditsFlight.SHOW_TICKS) {
                assertEquals(0, flight.slide());
                flight.step(0, false);
            }
            int previous = -1;
            for (int t = 0; t < CreditsFlight.SLIDE_TICKS; t++) {
                assertEquals(i, flight.showing());
                assertEquals(i, flight.stashed());
                assertFalse(flight.hyper());
                assertTrue(flight.slide() > previous);
                previous = flight.slide();
                flight.step(0, false);
            }
            assertEquals(flight.width(), previous, "even a full-width role clears the edge before the count changes");
            assertEquals(i + 1, flight.stashed());
            first = flight.tick();
        }
        assertEquals(-1, flight.showing());
        assertTrue(flight.hyper());
        for (int i = 0; i < 8; i++) flight.step(INPUT_LEFT, false);
        assertEquals(flight.pilot().x() + ((flight.tick() & 1) == 0 ? 6 : 12), flight.echoX());
        flight.step(INPUT_LEFT, false);
        assertEquals(flight.pilot().x() + ((flight.tick() & 1) == 0 ? 6 : 12), flight.echoX());
    }

    private static void approach(CreditsFlight flight) {
        for (int i = 0; i < 210 && (flight.names().isEmpty()
                || flight.names().getFirst().x() > flight.pilot().x() + 14); i++) flight.step(0, false);
        assertFalse(flight.names().isEmpty());
    }

    private static void collect(CreditsFlight flight) {
        var name = flight.names().getFirst();
        for (int i = 0; i < 12 && flight.names().contains(name); i++) flight.step(INPUT_RIGHT, i == 0);
        assertEquals(name.width, name.litWidth());
    }
}
