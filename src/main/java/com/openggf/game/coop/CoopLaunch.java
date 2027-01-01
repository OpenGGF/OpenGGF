package com.openggf.game.coop;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModule;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.GameId;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/** Legacy team adapter for capture tools. All launch paths produce a CoopSession. */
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

    public static CoopSession requested(GameId game, SonicConfigurationService config) {
        String request = System.getProperty("openggf.coop", "").strip();
        if (request.isEmpty() || config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)) return null;
        var seats = Arrays.stream(request.split(",", -1)).map(s -> new CoopSession.Seat(s.strip(), null)).toList();
        return CoopSession.campaign(game, seats,
                CameraRule.valueOf(System.getProperty("openggf.coop.camera", "pace").toUpperCase(Locale.ROOT)),
                Boolean.getBoolean("openggf.coop.spareRing"));
    }

    public GameModule decorate(GameModule module) {
        var seats = Stream.concat(Stream.of(team.main()), team.sidekicks().stream())
                .map(key -> new CoopSession.Seat(key.persisted(), null)).toList();
        return CoopSession.campaign(module.getGameId(), seats, camera, spareRing).decorate(module);
    }
}
