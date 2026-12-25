package com.openggf.game.arena;

import java.util.Objects;

/** Arena index is the game's native menu index, never its internal zone ID. */
public record HostedArenaRequest(int arenaIndex, String character, boolean itemsEnabled, ArenaOptions options) {
    /** Solo Match Race over the native five laps. */
    public HostedArenaRequest(int arenaIndex, String character, boolean itemsEnabled) {
        this(arenaIndex, character, itemsEnabled, ArenaOptions.DEFAULT);
    }
    public HostedArenaRequest {
        if (arenaIndex < 0) throw new IllegalArgumentException("Negative arena index");
        Objects.requireNonNull(character);
        Objects.requireNonNull(options);
        if (options.mode() == ArenaMode.TIME_ATTACK && itemsEnabled)
            throw new IllegalArgumentException("Native Time Attack has no items");
    }
}
