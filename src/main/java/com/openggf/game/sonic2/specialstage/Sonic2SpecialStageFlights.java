package com.openggf.game.sonic2.specialstage;

import com.openggf.game.SpecialStageViewport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.Handle;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.Kind;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.RenderState;

/**
 * Sprites that have flown out past the side of the console's 256 columns.
 *
 * <p>The ROM deletes the pieces of the START banner, message letters and knocked-out rings there
 * ({@code loc_710A}, s2.asm:9637-9653; {@code Obj5B_Main}, s2.asm:71463-71475). A wider picture shows them
 * for a little longer, so this carries each one on along its path until it is out of sight.</p>
 *
 * <p>It is only for drawing. The stage never hears of these sprites, so its slots, replays and
 * rewinds stay as they are. After a rewind each one is back where it was.</p>
 */
final class Sonic2SpecialStageFlights {
    /** Wider than half of any screen, so a flight certainly ends out of sight. */
    private static final int REACH = 512;
    /** What a knocked-out ring's speed gains each update, in pixels. */
    private static final double RING_FALL = (0x38 + 0x80) / 256.0;

    private record Flight(RenderState last, int update, int dx, int dy) {
        RenderState at(int now) {
            int n = now - update;
            double y = last.y() + dy * n + (last.identity().kind() == Kind.SPILLED_RING ? RING_FALL * n * (n + 1) / 2 : 0);
            return new RenderState(last.identity(), last.x() + dx * n, (int) Math.floor(y), last.mappingFrame(),
                    last.xFlip(), last.yFlip(), true, last.artRole());
        }

        int updates() {
            return dx == 0 ? 0 : REACH / Math.abs(dx);
        }
    }

    private final List<Flight> flights = new ArrayList<>();
    private Map<Handle, RenderState> newest = new HashMap<>(), before = new HashMap<>();
    private int update = Integer.MIN_VALUE;

    /** Look at the stage after an update. Every update counts, because a speed is the step between two. */
    void follow(List<RenderState> states, int now) {
        Map<Handle, RenderState> flying = new HashMap<>();
        for (RenderState state : states) {
            switch (state.identity().kind()) {
                case BANNER_PIECE, MESSAGE_LETTER, MESSAGE_DIGIT, SPILLED_RING -> {
                    if (state.visible()) flying.put(state.identity().handle(), state);
                }
                default -> { }
            }
        }
        if (now == update + 1) {
            // Whatever a rewind left ahead of here belongs to a stage that is now being played differently.
            flights.removeIf(flight -> flight.update >= update);
            for (RenderState last : newest.values()) {
                RenderState earlier = before.get(last.identity().handle());
                if (earlier == null || flying.containsKey(last.identity().handle())) continue;
                Flight flight = new Flight(last, update, last.x() - earlier.x(), last.y() - earlier.y());
                RenderState next = flight.at(now);
                if (next.x() < 0 || next.x() >= SpecialStageViewport.H32_WIDTH) flights.add(flight);
            }
            before = newest;
        } else if (now != update) {
            before = new HashMap<>();
        }
        newest = flying;
        update = now;
    }

    /** The sprites that are past the console's edges now. */
    List<RenderState> now() {
        List<RenderState> states = new ArrayList<>();
        for (Flight flight : flights) {
            if (update > flight.update && update - flight.update <= flight.updates()) states.add(flight.at(update));
        }
        return states;
    }

    void clear() {
        flights.clear();
        newest = new HashMap<>();
        before = new HashMap<>();
        update = Integer.MIN_VALUE;
    }
}
