package com.openggf.game;

import com.openggf.game.coop.CoopLaunch;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/** Build the same campaign with or without its optional looks for comparison. */
public record WorkshopParty(GameId game, List<CharacterRecipe> seats) {
    public WorkshopParty(List<CharacterRecipe> seats) { this(GameId.S2, seats); }

    public CoopSession selection(boolean dressed) {
        var cast = seats.stream().map(recipe -> {
            try {
                return dressed ? WorkshopLaunch.seat(recipe)
                        : new CoopSession.Seat(recipe.moves().character().persisted(), null);
            } catch (IOException invalid) {
                throw new UncheckedIOException(invalid);
            }
        }).toList();
        return cast.size() == 1 ? CoopSession.solo(game, cast.getFirst())
                : CoopSession.campaign(game, cast, CoopLaunch.CameraRule.PACE, false);
    }

    public GameModule decorate(GameModule base) { return decorate(base, true); }

    public GameModule decorate(GameModule base, boolean dressed) {
        var session = selection(dressed);
        return WorkshopLaunch.present(session, session.decorate(base));
    }
}
