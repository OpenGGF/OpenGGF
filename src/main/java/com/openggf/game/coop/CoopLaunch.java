package com.openggf.game.coop;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameModule;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.WorldSessionPolicyProvider;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/** Explicit, ordinary-campaign opt-in. No changes to the saved team or competitive launches. */
public record CoopLaunch(GameplayLaunchTeam team, CameraRule camera, boolean spareRing) {
    public enum CameraRule { PACE, P1, GROUP }

    public CoopLaunch(GameplayLaunchTeam team, CameraRule camera) {
        this(team, camera, false);
    }

    public CoopLaunch {
        Objects.requireNonNull(team);
        Objects.requireNonNull(camera);
        if (team.sidekicks().isEmpty() || team.sidekicks().size() > 3) {
            throw new IllegalArgumentException("Co-op needs two to four players");
        }
    }

    /** Prototype entry point, called only by the stock campaign host. */
    public static CoopLaunch requested(SonicConfigurationService config) {
        String request = System.getProperty("openggf.coop", "").strip();
        if (request.isEmpty() || config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)) return null;
        var players = Arrays.stream(request.split(",", -1))
                .map(s -> CharacterKey.parsePersisted(s.strip())).toList();
        var launch = new CoopLaunch(new GameplayLaunchTeam(players.getFirst(), players.subList(1, players.size())),
                CameraRule.valueOf(System.getProperty("openggf.coop.camera", "pace").toUpperCase(Locale.ROOT)),
                Boolean.getBoolean("openggf.coop.spareRing"));
        launch.apply(config);
        return launch;
    }

    public void apply(SonicConfigurationService config) {
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, team.main().persisted());
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                String.join(",", team.sidekicks().stream().map(CharacterKey::persisted).toList()));
    }

    public GameModule decorate(GameModule module) {
        GameplayTeamBootstrap.requireExactTeam(module.getPlayableCharacterRegistry(), team);
        var base = module.getGameService(WorldSessionPolicyProvider.class);
        var policies = WorldSessionPolicyProvider.compose(base, world -> new CoopWorld(this));
        return new DelegatingGameModule(module, "engine:shared-screen") {
            @Override public <T> T getGameService(Class<T> type) {
                return type == WorldSessionPolicyProvider.class ? type.cast(policies) : super.getGameService(type);
            }
        };
    }
}
