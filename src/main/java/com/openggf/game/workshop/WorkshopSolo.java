package com.openggf.game.workshop;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.session.GameplayTeamBootstrap;

import java.util.List;
import java.util.Objects;

/** Play the Workshop draft with the ordinary single-player world and save host. */
public record WorkshopSolo(GameId game, CoopSession.Seat player, String name) {
    public WorkshopSolo(GameId game, CoopSession.Seat player) { this(game, player, ""); }

    public WorkshopSolo {
        Objects.requireNonNull(game);
        if (!player.key().isBuiltin() || player.donor() != null)
            throw new IllegalArgumentException("A Workshop draft needs a native character");
    }

    public void apply(SonicConfigurationService config) {
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, player.character());
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.HEROES_MODE, false);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
    }

    public GameModule decorate(GameModule module) {
        if (module.getGameId() != game) throw new IllegalArgumentException("Wrong Workshop game");
        GameplayTeamBootstrap.requireExactTeam(module.getPlayableCharacterRegistry(),
                new GameplayLaunchTeam(player.key(), List.of()));
        return WorkshopLaunch.present(this, module);
    }
}
