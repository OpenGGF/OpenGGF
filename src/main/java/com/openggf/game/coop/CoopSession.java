package com.openggf.game.coop;

import com.openggf.game.GameId;
import com.openggf.game.session.GameplayRunPolicy;

import java.util.Objects;

/** Immutable stock campaign agreement. Seat order is the launch team's main followed by its partners. */
public record CoopSession(GameId game, CoopLaunch launch) {
    public CoopSession {
        Objects.requireNonNull(game);
        Objects.requireNonNull(launch);
    }

    public static GameplayRunPolicy rules() {
        return new GameplayRunPolicy(false, false, GameplayRunPolicy.ActCompletion.CONTINUE,
                true, false, GameplayRunPolicy.DeathRestart.STOCK, true, false);
    }
}
