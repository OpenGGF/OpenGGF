package com.openggf.game.rules;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Keeps a native fixed per-player-slot sidecar's state (the air countdown controllers:
 * S1 {@code Drown}, S2 {@code Sonic_BreathingBubbles}/{@code Tails_BreathingBubbles}, S3K
 * {@code Breathing_bubbles}/{@code Breathing_bubbles_P2}) with the body it counts for when a Heroes
 * mode team switch moves bodies between player slots.
 *
 * <p>The ROM ties each controller to a fixed player slot, and a body never changes slot. When the
 * leader role moves, each slot's controller state (its one-second tick, number-bubble cadence and
 * flags) moves with its body. A body entering a slot from outside both (S1's followers, or a
 * three-member team's third body) gets a fresh controller, the ROM's water-entry install, whose
 * install refills that body's air; a body leaving every slot keeps no countdown, as such a body
 * never had one. Nothing is kept outside the slots, so the result depends only on the slot states
 * and the roles, both of which rewind captures. Without a switch (no previous owner is now in
 * another slot or following) nothing moves, so ordinary play is unchanged.
 */
public final class FixedSlotBodyStates {
    /** One fixed controller's complete state. */
    public interface SlotState {
        void writeRewindState(ByteBuffer buf);
        void readRewindState(ByteBuffer buf);
        void reset();
    }

    private static final int MAX_STATE_BYTES = 64;
    private final Object[] owners;

    public FixedSlotBodyStates(int slots) {
        owners = new Object[slots];
    }

    /**
     * Moves slot states to follow their bodies before the slots run this frame.
     *
     * @param newOwners each slot's owner body this frame (null for an empty slot)
     * @param followers the current follower bodies
     * @param slots     the slot controllers, in the same order as {@code newOwners}
     */
    public void follow(List<?> newOwners, List<?> followers,
                       SlotState... slots) {
        follow(newOwners, () -> followers, slots);
    }

    /**
     * As {@link #follow(List, List, SlotState...)}, reading the follower roster only when a previous
     * slot owner left its slot this frame. Ordinary play keeps each slot's owner, so it never asks for
     * the roster, as the native controllers never do.
     */
    public void follow(List<?> newOwners, Supplier<? extends List<?>> followers,
                       SlotState... slots) {
        boolean moved = false;
        List<?> followerBodies = null;
        for (int i = 0; i < owners.length && !moved; i++) {
            Object previous = owners[i];
            if (previous == null || previous == newOwners.get(i)) continue;
            if (newOwners.contains(previous)) {
                moved = true;
                continue;
            }
            if (followerBodies == null) followerBodies = followers.get();
            if (followerBodies.contains(previous)) moved = true;
        }
        if (moved) {
            Map<Object, byte[]> byBody = new IdentityHashMap<>();
            for (int i = 0; i < owners.length; i++) {
                if (owners[i] != null) byBody.put(owners[i], capture(slots[i]));
            }
            for (int i = 0; i < owners.length; i++) {
                Object next = newOwners.get(i);
                byte[] state = next == null ? null : byBody.get(next);
                if (state != null) slots[i].readRewindState(ByteBuffer.wrap(state));
                else slots[i].reset();
            }
        }
        for (int i = 0; i < owners.length; i++) owners[i] = newOwners.get(i);
    }

    /** Level reset or rewind restore: the slots' states are authoritative again. */
    public void forget() {
        Arrays.fill(owners, null);
    }

    private static byte[] capture(SlotState slot) {
        ByteBuffer buf = ByteBuffer.allocate(MAX_STATE_BYTES);
        slot.writeRewindState(buf);
        return Arrays.copyOf(buf.array(), buf.position());
    }
}
