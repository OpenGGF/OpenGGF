package com.openggf.game;

import com.openggf.game.coop.CoopLaunch;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.game.workshop.WorkshopSolo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/** Build the same campaign with or without its optional looks for comparison. */
public record WorkshopParty(GameId game, List<CharacterRecipe> seats) {
    public WorkshopParty(List<CharacterRecipe> seats) { this(GameId.S2, seats); }

    private List<CoopSession.Seat> cast(boolean dressed) {
        return seats.stream().map(recipe -> {
            try {
                return dressed ? WorkshopLaunch.seat(recipe)
                        : new CoopSession.Seat(recipe.moves().character().persisted(), null);
            } catch (IOException invalid) {
                throw new UncheckedIOException(invalid);
            }
        }).toList();
    }

    public WorkshopSolo solo(boolean dressed) {
        if (seats.size() != 1) throw new IllegalStateException("Expected a solo draft");
        return new WorkshopSolo(game, cast(dressed).getFirst(), seats.getFirst().name());
    }

    public CoopSession selection(boolean dressed) {
        return CoopSession.campaign(game, cast(dressed), CoopLaunch.CameraRule.PACE, false);
    }

    public GameModule decorate(GameModule base) { return decorate(base, true); }

    public GameModule decorate(GameModule base, boolean dressed) {
        if (seats.size() == 1) return solo(dressed).decorate(base);
        var session = selection(dressed);
        return WorkshopLaunch.present(session, session.decorate(base));
    }
}
