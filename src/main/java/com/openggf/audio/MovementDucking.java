package com.openggf.audio;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Per-performer attenuation in 60 Hz lobby steps, independent of the PCM voice budget. */
final class MovementDucking {
    private enum Group {
        // dB per repeat, maximum cut, idle hold (or rolling window), recovery, free window events
        SPINDASH(6, 18, 180, 180, 3),
        JUMP    (3, 12,   6, 1200, 0),
        SKID    (2, 12,   6, 120, 0),
        ROLL    (2, 12,   6, 120, 0);

        final int stepDb, maxCutDb, hold, recovery, free;

        Group(int stepDb, int maxCutDb, int hold, int recovery, int free) {
            this.stepDb = stepDb;
            this.maxCutDb = maxCutDb;
            this.hold = hold;
            this.recovery = recovery;
            this.free = free;
        }

        static Group of(GameSound sound) {
            return switch (sound) {
                case SPINDASH_CHARGE, SPINDASH_RELEASE -> SPINDASH;
                case JUMP -> JUMP;
                case SKID -> SKID;
                case ROLLING -> ROLL;
                default -> throw new IllegalArgumentException("Not a movement cue: " + sound);
            };
        }
    }

    // One full relay room. Bound churn even if the roster turns over during a long act.
    private static final int MAX_PLAYERS = 256;
    private final LinkedHashMap<String, Map<Group, Envelope>> players = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Map<Group, Envelope>> eldest) {
            return size() > MAX_PLAYERS;
        }
    };

    float trigger(String player, GameSound sound, long step) {
        var group = Group.of(sound);
        var groups = players.computeIfAbsent(player, ignored -> new EnumMap<>(Group.class));
        return groups.computeIfAbsent(group, Envelope::new).trigger(step);
    }

    private static final class Envelope {
        private final Group group;
        private final long[] window;
        private int next;
        private long last = -1;
        private double cut;

        Envelope(Group group) {
            this.group = group;
            window = new long[group.free];
            java.util.Arrays.fill(window, -group.hold);
        }

        float trigger(long step) {
            long idle = Math.max(0, step - last - group.hold);
            double remaining = Math.max(0, 1 - (double) idle / group.recovery);
            if (window.length != 0) {
                // The oldest of the last three must still be inside this sliding window.
                boolean extra = step - window[next] < group.hold;
                window[next] = step;
                next = (next + 1) % window.length;
                // Only excess attacks restart the tail. Spaced-out cues let it finish.
                if (!extra) return gain(cut * remaining);
                cut = Math.min(group.maxCutDb, cut * remaining + group.stepDb);
            } else if (last >= 0) {
                cut = Math.min(group.maxCutDb, cut + group.stepDb) * remaining;
            }
            last = step;
            return gain(cut);
        }

        private static float gain(double cutDb) {
            return (float) Math.pow(10, -cutDb / 20);
        }
    }
}
