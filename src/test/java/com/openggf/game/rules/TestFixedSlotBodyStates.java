package com.openggf.game.rules;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Heroes mode: fixed air-countdown slot states follow their bodies across a team switch. */
class TestFixedSlotBodyStates {
    /** A slot controller whose whole state is one counter; reset is the water-entry install. */
    private static final class Counter implements FixedSlotBodyStates.SlotState {
        int value;
        Counter(int value) { this.value = value; }
        @Override public void writeRewindState(ByteBuffer buf) { buf.putInt(value); }
        @Override public void readRewindState(ByteBuffer buf) { value = buf.getInt(); }
        @Override public void reset() { value = -1; }
    }

    // Bodies are compared by identity only.
    private final Object sonic = new Object();
    private final Object tails = new Object();
    private final Object knuckles = new Object();

    @Test
    void ordinaryPlayNeverMovesState() {
        var bodies = new FixedSlotBodyStates(2);
        Counter p1 = new Counter(10), p2 = new Counter(20);
        bodies.follow(Arrays.asList(sonic, tails), List.of(tails, knuckles), p1, p2);
        bodies.follow(Arrays.asList(sonic, tails), List.of(tails, knuckles), p1, p2);
        // A sidekick change without a switch (the first follower is replaced) keeps the slot's state.
        bodies.follow(Arrays.asList(sonic, knuckles), List.of(knuckles), p1, p2);
        assertEquals(10, p1.value);
        assertEquals(20, p2.value);
    }

    @Test
    void aSwitchMovesEachSlotStateWithItsBody() {
        var bodies = new FixedSlotBodyStates(2);
        Counter p1 = new Counter(10), p2 = new Counter(20);
        bodies.follow(Arrays.asList(sonic, tails), List.of(tails, knuckles), p1, p2);
        // Tails leads; Knuckles is now the first follower, Sonic the last.
        bodies.follow(Arrays.asList(tails, knuckles), List.of(knuckles, sonic), p1, p2);
        assertEquals(20, p1.value, "Tails's countdown follows Tails into the leader's slot");
        assertEquals(-1, p2.value, "Knuckles held no slot: a fresh controller");
        // Back to Sonic leading with Tails first: Tails's state moves back, Sonic starts fresh.
        bodies.follow(Arrays.asList(sonic, tails), List.of(tails, knuckles), p1, p2);
        assertEquals(-1, p1.value);
        assertEquals(20, p2.value);
    }

    @Test
    void oneSlotFollowsTheLeaderAndRewindAdoptsTheRestoredOwners() {
        var bodies = new FixedSlotBodyStates(1);
        Counter p1 = new Counter(10);
        java.util.function.Supplier<List<?>> noRoster = () -> {
            throw new AssertionError("a stable slot has no need for a follower roster");
        };
        bodies.follow(List.of(sonic), noRoster, p1);
        bodies.follow(List.of(sonic), noRoster, p1);
        bodies.follow(List.of(tails), () -> List.of(sonic), p1);
        assertEquals(-1, p1.value, "the new leader starts its own countdown");
        p1.value = 33;
        bodies.forget();
        bodies.follow(List.of(sonic), noRoster, p1);
        assertEquals(33, p1.value, "after a restore the slot's state is authoritative");
    }
}
