package com.openggf.control;

import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;

@com.openggf.game.ModApi
public record PlayerInputState(
        int heldMask,
        int pressedMask,
        int actionHeldMask,
        int actionPressedMask,
        boolean startHeld,
        boolean startPressed) {

    /** Only A, B and C contribute to the combined jump bit. */
    @com.openggf.game.ModApi
    public enum Action {
        A(InputActionMasks.ACTION_A),
        B(InputActionMasks.ACTION_B),
        C(InputActionMasks.ACTION_C),
        X(InputActionMasks.ACTION_X),
        Y(InputActionMasks.ACTION_Y),
        Z(InputActionMasks.ACTION_Z);

        private final int bit;

        Action(int bit) {
            this.bit = bit;
        }

        int bit() {
            return bit;
        }
    }

    private static final int DIRECTION_MASK = AbstractPlayableSprite.INPUT_UP
            | AbstractPlayableSprite.INPUT_DOWN
            | AbstractPlayableSprite.INPUT_LEFT
            | AbstractPlayableSprite.INPUT_RIGHT;

    public PlayerInputState {
        actionHeldMask = InputActionMasks.sanitizeActionMask(actionHeldMask);
        actionPressedMask = InputActionMasks.sanitizeActionMask(actionPressedMask);
        heldMask = sanitizeDirectionMask(heldMask)
                | (InputActionMasks.hasNativeAction(actionHeldMask) ? AbstractPlayableSprite.INPUT_JUMP : 0);
        pressedMask = sanitizeDirectionMask(pressedMask)
                | (InputActionMasks.hasNativeAction(actionPressedMask) ? AbstractPlayableSprite.INPUT_JUMP : 0);
    }

    private static final PlayerInputState NEUTRAL = new PlayerInputState(0, 0, 0, 0, false, false);

    public static PlayerInputState neutral() {
        return NEUTRAL;
    }

    public static PlayerInputState of(
            int heldMask,
            int pressedMask,
            int actionHeldMask,
            int actionPressedMask,
            boolean startHeld,
            boolean startPressed) {
        if ((heldMask & DIRECTION_MASK) == 0
                && (pressedMask & DIRECTION_MASK) == 0
                && (actionHeldMask & InputActionMasks.ACTION_ALL) == 0
                && (actionPressedMask & InputActionMasks.ACTION_ALL) == 0
                && !startHeld
                && !startPressed) {
            return NEUTRAL;
        }
        return new PlayerInputState(
                heldMask,
                pressedMask,
                actionHeldMask,
                actionPressedMask,
                startHeld,
                startPressed);
    }

    public boolean actionHeld(Action action) {
        Objects.requireNonNull(action, "action");
        return (actionHeldMask & action.bit()) != 0;
    }

    public boolean actionPressed(Action action) {
        Objects.requireNonNull(action, "action");
        return (actionPressedMask & action.bit()) != 0;
    }

    /** Returns an immutable copy with the specified action buttons cleared from held and pressed masks. */
    public PlayerInputState withoutActions(Action... actions) {
        Objects.requireNonNull(actions, "actions");
        int clearBits = 0;
        for (Action action : actions) {
            clearBits |= Objects.requireNonNull(action, "action").bit();
        }
        if (clearBits == 0) {
            return this;
        }
        return of(
                heldMask,
                pressedMask,
                actionHeldMask & ~clearBits,
                actionPressedMask & ~clearBits,
                startHeld,
                startPressed);
    }

    /** Returns an immutable copy with the specified action button's held/pressed state updated. */
    public PlayerInputState withAction(Action action, boolean held, boolean pressed) {
        Objects.requireNonNull(action, "action");
        int bit = action.bit();
        int nextHeld = held ? (actionHeldMask | bit) : (actionHeldMask & ~bit);
        int nextPressed = pressed ? (actionPressedMask | bit) : (actionPressedMask & ~bit);
        return of(heldMask, pressedMask, nextHeld, nextPressed, startHeld, startPressed);
    }

    public PlayerInputState merge(PlayerInputState other) {
        if (other == null || other == NEUTRAL) {
            return this;
        }
        if (this == NEUTRAL) {
            return other;
        }
        return of(
                heldMask | other.heldMask,
                pressedMask | other.pressedMask,
                actionHeldMask | other.actionHeldMask,
                actionPressedMask | other.actionPressedMask,
                startHeld || other.startHeld,
                startPressed || other.startPressed);
    }

    private static int sanitizeDirectionMask(int mask) {
        return mask & DIRECTION_MASK;
    }
}
