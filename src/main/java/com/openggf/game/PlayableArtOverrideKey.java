package com.openggf.game;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Engine-internal identifier for a sparse stock playable pose override declared in
 * {@code artOverrides} using the canonical syntax {@code playable:<character>:<frameIndex>}.
 */
public record PlayableArtOverrideKey(String character, int frameIndex)
        implements Comparable<PlayableArtOverrideKey> {
    public static final String PREFIX = "playable:";
    public static final int MAX_FRAME_COUNT = 256;
    public static final int MAX_FRAME_INDEX = MAX_FRAME_COUNT - 1;

    private static final Pattern CHARACTER_PATTERN = Pattern.compile("[a-z][a-z0-9_-]{0,31}");
    private static final Pattern CANONICAL_NONNEGATIVE_INT = Pattern.compile("0|[1-9][0-9]*");

    public PlayableArtOverrideKey {
        Objects.requireNonNull(character, "character");
        if (!CHARACTER_PATTERN.matcher(character).matches()) {
            throw new IllegalArgumentException(
                    "Invalid playable skin character '" + character + "' (expected lowercase identifier)");
        }
        if (frameIndex < 0 || frameIndex > MAX_FRAME_INDEX) {
            throw new IllegalArgumentException(
                    "Playable pose frame index out of range 0.." + MAX_FRAME_INDEX + ": " + frameIndex);
        }
    }

    /** Returns {@code true} when an {@code artOverrides} key targets the playable-skin namespace. */
    public static boolean isPlayableKey(String key) {
        return key != null && key.startsWith(PREFIX);
    }

    /** Parses a canonical {@code playable:<character>:<frameIndex>} key, rejecting malformed syntax. */
    public static PlayableArtOverrideKey parse(String rawKey) {
        Objects.requireNonNull(rawKey, "rawKey");
        if (!rawKey.startsWith(PREFIX)) {
            throw new IllegalArgumentException("Playable skin key must start with '" + PREFIX + "': " + rawKey);
        }
        String[] parts = rawKey.split(":", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException(
                    "Playable skin key must use 'playable:<character>:<frameIndex>': " + rawKey);
        }
        String character = parts[1];
        if (!CHARACTER_PATTERN.matcher(character).matches()) {
            throw new IllegalArgumentException(
                    "Invalid playable skin character '" + character + "' in '" + rawKey
                            + "' (expected lowercase identifier)");
        }
        String frameText = parts[2];
        if (!CANONICAL_NONNEGATIVE_INT.matcher(frameText).matches()) {
            throw new IllegalArgumentException(
                    "Playable skin frame index must be a canonical nonnegative integer in '" + rawKey + "'");
        }
        int frameIndex;
        try {
            frameIndex = Integer.parseInt(frameText);
        } catch (NumberFormatException overflow) {
            throw new IllegalArgumentException(
                    "Playable skin frame index exceeds integer range in '" + rawKey + "'", overflow);
        }
        if (frameIndex > MAX_FRAME_INDEX) {
            throw new IllegalArgumentException(
                    "Playable skin frame index out of range 0.." + MAX_FRAME_INDEX + " in '" + rawKey + "'");
        }
        return new PlayableArtOverrideKey(character, frameIndex);
    }

    public String canonicalKey() {
        return PREFIX + character + ":" + frameIndex;
    }

    @Override
    public int compareTo(PlayableArtOverrideKey other) {
        int characterOrder = character.compareTo(other.character);
        return characterOrder != 0 ? characterOrder : Integer.compare(frameIndex, other.frameIndex);
    }
}
