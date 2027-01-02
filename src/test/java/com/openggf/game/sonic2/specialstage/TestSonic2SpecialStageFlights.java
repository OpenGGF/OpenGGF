package com.openggf.game.sonic2.specialstage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the ROM deletes at its own edges flies on across a wider screen, and a rewind changes none of it. */
class TestSonic2SpecialStageFlights {
    private static final int LAST = 40;

    @Test
    void aLetterFliesOnAtItsOwnPaceUntilItIsOutOfSight() {
        var flights = new Sonic2SpecialStageFlights();
        for (int update = 0; update <= 120; update++) {
            flights.follow(letter(update), update);
            boolean beyond = update > LAST && update <= LAST + 64;
            assertEquals(beyond ? List.of(at(update)) : List.of(), flights.at(update).stream().map(RenderState::x).toList(), "update " + update);
        }
    }

    @Test
    void aLetterThatEndsOnTheScreenIsGone() {
        var flights = new Sonic2SpecialStageFlights();
        for (int update = 0; update <= 60; update++) {
            flights.follow(update <= 20 ? letter(update) : List.of(), update);
            assertEquals(List.of(), flights.at(update), "update " + update);
        }
    }

    /** Obj5B's knocked-out rings fall as they fly (Obj5B_Main, s2.asm:71463-71475). */
    @Test
    void aKnockedOutRingKeepsFalling() {
        var flights = new Sonic2SpecialStageFlights();
        double x = 128, y = 100, down = -8;
        int out = 0;
        for (int update = 0; update < 90; update++) {
            boolean here = x >= 0 && x < 256;
            flights.follow(here ? List.of(state(Kind.SPILLED_RING, (int) x, (int) Math.floor(y))) : List.of(), update);
            if (!here) {
                var flying = flights.at(update);
                assertEquals(1, flying.size());
                assertEquals((int) x, flying.getFirst().x());
                assertTrue(Math.abs(flying.getFirst().y() - y) <= ++out, "update " + update + ": " + flying.getFirst().y() + " for " + y);
            }
            x += 4;
            y += down;
            down += (0x38 + 0x80) / 256.0;
            if (out == 12) return;
        }
        throw new AssertionError("the ring never left");
    }

    /** A display may look at the stage again where a rewind stops, or draw it as it was without doing so. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aRewindPutsEveryFlightBackWhereItWas(boolean looksAgain) {
        for (int from : new int[] {60, 45, LAST + 2, LAST + 1, LAST, LAST - 1, 30}) {
            var flights = new Sonic2SpecialStageFlights();
            Map<Integer, List<RenderState>> first = new HashMap<>();
            for (int update = 0; update <= 70; update++) {
                flights.follow(letter(update), update);
                first.put(update, flights.at(update));
            }
            for (int back = 69; back >= from; back--) {
                if (looksAgain) flights.follow(letter(back), back);
                assertEquals(first.get(back), flights.at(back), "back at update " + back);
            }
            for (int update = from + 1; update <= 70; update++) {
                flights.follow(letter(update), update);
                assertEquals(first.get(update), flights.at(update), "update " + update + " again, from " + from);
            }
        }
    }

    @Test
    void aStagePlayedDifferentlyAfterARewindForgetsTheOldFlight() {
        var flights = new Sonic2SpecialStageFlights();
        for (int update = 0; update <= 70; update++) flights.follow(letter(update), update);
        for (int update = 30; update <= 70; update++) {
            flights.follow(update <= 35 ? letter(update) : List.of(), update);
            assertEquals(List.of(), flights.at(update), "update " + update);
        }
    }

    /** Leaves to the right after update {@link #LAST}. */
    private static List<RenderState> letter(int update) {
        return update <= LAST ? List.of(state(Kind.MESSAGE_LETTER, at(update), 90)) : List.of();
    }

    private static int at(int update) {
        return 248 + (update - LAST) * 8;
    }

    private static RenderState state(Kind kind, int x, int y) {
        return new RenderState(new Entry(new Handle(30, 7), kind, 0x5A, 1, 0, null, 0, false), x, y, 3, false, false, true, ArtRole.MESSAGES);
    }
}
