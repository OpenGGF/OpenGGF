package com.openggf.level.objects.creation;

import java.util.Objects;

/**
 * What a creation does in play. Every value is bounded data interpreted by one engine-owned object,
 * so a level that uses creations stays data-only and needs no creator code.
 */
public sealed interface CreationBehaviour {
    enum Movement { STILL, WALK, HOP, FLY, CHASE }
    enum Direction { UP, UP_LEFT, UP_RIGHT, LEFT, RIGHT, DOWN }
    enum Reward { RINGS, SHIELD, INVINCIBILITY, SPEED_SHOES, EXTRA_LIFE }

    /** Longest message a talker can say, in Unicode code points. */
    int MAX_MESSAGE = 280;

    /** A picture with no collision. */
    record Scenery(boolean inFront) implements CreationBehaviour { }

    /** A block that stays where it is placed. */
    record Solid(boolean topOnly) implements CreationBehaviour { }

    /** A platform that moves to an offset and back once per period, or falls once stood on. */
    record Platform(int travelX, int travelY, int periodFrames, boolean topOnly, boolean falls)
            implements CreationBehaviour {
        public Platform {
            requireRange(travelX, -1024, 1024, "Platform travel X");
            requireRange(travelY, -1024, 1024, "Platform travel Y");
            requireRange(periodFrames, 16, 3600, "Platform period");
        }
    }

    /** Hurts on touch and cannot be destroyed. */
    record Hazard() implements CreationBehaviour { }

    /** An enemy. Speed is in 1/256 pixels per frame; range is the patrol or sight distance in pixels. */
    record Enemy(Movement movement, int speed, int range, boolean turnsAtEdges, int hits)
            implements CreationBehaviour {
        public Enemy {
            Objects.requireNonNull(movement, "movement");
            requireRange(speed, 0, 0x800, "Enemy speed");
            requireRange(range, 0, 2048, "Enemy range");
            requireRange(hits, 1, 99, "Enemy hits");
        }
    }

    /** Launches the player. Power is in 1/256 pixels per frame, as native springs use. */
    record Spring(Direction direction, int power) implements CreationBehaviour {
        public Spring {
            Objects.requireNonNull(direction, "direction");
            requireRange(power, 0x100, 0x1800, "Spring power");
        }
    }

    /** Gives a reward once. Amount applies to rings. */
    record Pickup(Reward reward, int amount) implements CreationBehaviour {
        public Pickup {
            Objects.requireNonNull(reward, "reward");
            requireRange(amount, 1, 100, "Pickup amount");
        }
    }

    /** Shows a message when the player is close, or when they press Up beside it. */
    record Talker(String message, boolean pressUp) implements CreationBehaviour {
        public Talker {
            Objects.requireNonNull(message, "message");
            if (message.codePointCount(0, message.length()) > MAX_MESSAGE)
                throw new IllegalArgumentException("A message can have at most " + MAX_MESSAGE + " characters");
            if (message.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n'))
                throw new IllegalArgumentException("A message cannot contain control characters");
        }
    }

    private static void requireRange(int value, int min, int max, String label) {
        if (value < min || value > max) throw new IllegalArgumentException(label + " must be " + min + ".." + max);
    }
}
