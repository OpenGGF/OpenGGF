package com.openggf.level.objects.creation;

import java.util.Objects;

/**
 * What a creation does in play. Every value is bounded data interpreted by one engine-owned object,
 * so a level that uses creations stays data-only and needs no creator code.
 */
public sealed interface CreationBehaviour {
    Actions actions();
    CreationBehaviour withActions(Actions value);

    enum Option {
        DEVICE(2), TRIGGER(2), MODE(2), COLOR(3), GATE(8), KEYS(99), KEY(1),
        PATH(2), WAIT(1), ATTACK(SwoopVolley.ATTACK_ID), LEFT_VOLLEY(3, 1), RIGHT_VOLLEY(3, 2),
        LEFT_DROP(8), RIGHT_DROP(8), REVERSED_POSE(1),
        BOUNCE(1), BOSS(1), FASTER(1),
        SECONDS(60, 2), LIMIT(12, 3), AIM(5), EFFECT(8), VANISH(1), LIGHT(1),
        /** Each holds the position of a {@link CreationSound}. */
        SOUND(CreationSound.values().length - 1), BEATEN_SOUND(CreationSound.values().length - 1);
        final int max, initial;
        Option(int max) { this(max, 0); }
        Option(int max, int initial) { this.max = max; this.initial = initial; }
    }

    /** An empty target selects a ball or, for a swoop, a miniature of the thrower. Shots borrow art only. */
    record Actions(java.util.Map<Option,Integer> values, String target, String result) {
        public static final Actions NONE = new Actions(java.util.Map.of(), "", "");
        public Actions {
            values = java.util.Map.copyOf(values);
            values.forEach((k,v) -> requireRange(v, k.initial == 0 ? 0 : 1, k.max, k.name()));
            if (!target.isEmpty()) CreationDefinition.requireId(target);
            if (!result.isEmpty()) CreationDefinition.requireId(result);
        }
        public int get(Option key) { return values.getOrDefault(key, key.initial); }
        public boolean has(Option key) { return get(key) != 0; }
        public Actions set(Option key, int value) {
            var next = new java.util.EnumMap<Option,Integer>(Option.class);
            next.putAll(values);
            if (value == key.initial) next.remove(key); else next.put(key,value);
            return new Actions(next,target,result);
        }
    }

    enum Movement { STILL, WALK, HOP, FLY, CHASE }
    enum Direction { UP, UP_LEFT, UP_RIGHT, LEFT, RIGHT, DOWN }
    enum Reward { RINGS, SHIELD, INVINCIBILITY, SPEED_SHOES, EXTRA_LIFE }

    /** Longest message a talker can say, in Unicode code points. */
    int MAX_MESSAGE = 280;

    /** A picture with no collision. */
    record Scenery(boolean inFront, Actions actions) implements CreationBehaviour {
        public Scenery(boolean inFront) { this(inFront, Actions.NONE); }
        public Scenery withActions(Actions value) { return new Scenery(inFront, value); }
        public Scenery { Objects.requireNonNull(actions); }
    }

    /** A block that stays where it is placed. */
    record Solid(boolean topOnly, Actions actions) implements CreationBehaviour {
        public Solid(boolean topOnly) { this(topOnly, Actions.NONE); }
        public Solid withActions(Actions value) { return new Solid(topOnly, value); }
        public Solid { Objects.requireNonNull(actions); }
    }

    /** A platform that moves to an offset and back once per period, or falls once stood on. */
    record Platform(int travelX, int travelY, int periodFrames, boolean topOnly, boolean falls, Actions actions)
            implements CreationBehaviour {
        public Platform(int travelX, int travelY, int periodFrames, boolean topOnly, boolean falls) { this(travelX, travelY, periodFrames, topOnly, falls, Actions.NONE); }
        public Platform withActions(Actions value) { return new Platform(travelX, travelY, periodFrames, topOnly, falls, value); }

        public Platform {
            Objects.requireNonNull(actions);
            requireRange(travelX, -1024, 1024, "Platform travel X");
            requireRange(travelY, -1024, 1024, "Platform travel Y");
            requireRange(periodFrames, 16, 3600, "Platform period");
        }
    }

    /** Hurts on touch and cannot be destroyed. */
    record Hazard(Actions actions) implements CreationBehaviour {
        public Hazard() { this(Actions.NONE); }
        public Hazard withActions(Actions value) { return new Hazard(value); }
        public Hazard { Objects.requireNonNull(actions); }
    }

    /** An enemy. Speed is in 1/256 pixels per frame; range is the patrol or sight distance in pixels. */
    record Enemy(Movement movement, int speed, int range, boolean turnsAtEdges, int hits, Actions actions)
            implements CreationBehaviour {
        public Enemy(Movement movement, int speed, int range, boolean turnsAtEdges, int hits) { this(movement, speed, range, turnsAtEdges, hits, Actions.NONE); }
        public Enemy withActions(Actions value) { return new Enemy(movement, speed, range, turnsAtEdges, hits, value); }

        public Enemy {
            Objects.requireNonNull(actions);
            Objects.requireNonNull(movement, "movement");
            if (actions.get(Option.ATTACK) == SwoopVolley.ATTACK_ID
                    && (movement != Movement.FLY || !actions.has(Option.BOSS)))
                throw new IllegalArgumentException("A swoop requires a flying boss");
            requireRange(speed, 0, 0x800, "Enemy speed");
            requireRange(range, 0, 2048, "Enemy range");
            requireRange(hits, 1, 99, "Enemy hits");
        }
    }

    /** Launches the player. Power is in 1/256 pixels per frame, as native springs use. */
    record Spring(Direction direction, int power, Actions actions) implements CreationBehaviour {
        public Spring(Direction direction, int power) { this(direction, power, Actions.NONE); }
        public Spring withActions(Actions value) { return new Spring(direction, power, value); }

        public Spring {
            Objects.requireNonNull(actions);
            Objects.requireNonNull(direction, "direction");
            requireRange(power, 0x100, 0x1800, "Spring power");
        }
    }

    /** Gives a reward once. Amount applies to rings. */
    record Pickup(Reward reward, int amount, Actions actions) implements CreationBehaviour {
        public Pickup(Reward reward, int amount) { this(reward, amount, Actions.NONE); }
        public Pickup withActions(Actions value) { return new Pickup(reward, amount, value); }

        public Pickup {
            Objects.requireNonNull(actions);
            Objects.requireNonNull(reward, "reward");
            requireRange(amount, 1, 100, "Pickup amount");
        }
    }

    /** Shows a message when the player is close, or when they press Up beside it. */
    record Talker(String message, boolean pressUp, Actions actions) implements CreationBehaviour {
        public Talker(String message, boolean pressUp) { this(message, pressUp, Actions.NONE); }
        public Talker withActions(Actions value) { return new Talker(message, pressUp, value); }

        public Talker {
            Objects.requireNonNull(actions);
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
