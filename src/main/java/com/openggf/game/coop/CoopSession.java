package com.openggf.game.coop;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.WorldSessionPolicyProvider;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/** Immutable campaign agreement. Seat order survives a departure. No paths, devices or loaded assets. */
public record CoopSession(int version, GameId game, Start start, List<Seat> seats,
                          CameraRule camera, WorldSettings settings) {
    public static final int VERSION = 1;
    public enum CameraRule { PACE, P1 }

    public static boolean enabled(SonicConfigurationService config) {
        return Boolean.getBoolean("openggf.sharedScreen") && !config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED);
    }

    public static CoopSession requested(GameId game, SonicConfigurationService config) {
        String request = System.getProperty("openggf.coop", "").strip();
        if (request.isEmpty() || !enabled(config)) return null;
        var seats = Arrays.stream(request.split(",", -1)).map(s -> new Seat(s.strip(), null)).toList();
        return CoopSession.campaign(game, seats,
                CameraRule.valueOf(System.getProperty("openggf.coop.camera", "pace").toUpperCase(Locale.ROOT)));
    }

    public static CoopSession campaign(GameId game, GameplayLaunchTeam team, CameraRule camera) {
        var seats = Stream.concat(Stream.of(team.main()), team.sidekicks().stream())
                .map(key -> new Seat(key.persisted(), null)).toList();
        return campaign(game, seats, camera);
    }

    public record Start(int zone, int act, String contentDigest) {
        public static final Start BEGINNING = new Start(0, 0);

        public Start(int zone, int act) { this(zone, act, null); }

        public Start {
            if (contentDigest != null && !contentDigest.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Expected a lowercase SHA-256 level digest");
            if (zone < 0 || act < 0) throw new IllegalArgumentException("Invalid co-op start");
        }
    }

    /**
     * Bare built-ins belong to the session game unless a donor is specified. Creator keys
     * include their owner. Only the presentation owner may interpret a recipe.
     */
    public record Seat(String character, String look, GameId donor) {
        public Seat(String character, String look) { this(character, look, null); }

        public Seat {
            var key = CharacterKey.parsePersisted(character);
            if (donor != null && (!key.isBuiltin() || donor == GameId.STANDALONE))
                throw new IllegalArgumentException("Invalid co-op character source");
            if (look != null && (look.length() > 3072 || look.getBytes(StandardCharsets.UTF_8).length > 3072))
                throw new IllegalArgumentException("Look exceeds 3072 UTF-8 bytes");
        }

        public CharacterKey key() { return CharacterKey.parsePersisted(character); }
    }

    /** Only the simulated width is shared. Extra scenery on a native-width run is local. */
    public record WorldSettings(int width, String deadzone, String capacity,
                                String region, boolean skipIntros, String loadTime, boolean skipModCards) {
        public static final WorldSettings STOCK = new WorldSettings(320, "PROPORTIONAL", "AUTO", "NTSC", true, "FAST", true);

        public WorldSettings {
            if ((width != 320 && width != 400)
                    || !List.of("PROPORTIONAL", "CENTER_SCALED").contains(deadzone)
                    || !List.of("AUTO", "ROM", "EXTENDED").contains(capacity)
                    || !List.of("NTSC", "PAL").contains(region)
                    || !List.of("NONE", "FAST", "PROFILED", "REALISTIC").contains(loadTime))
                throw new IllegalArgumentException("Invalid co-op world settings");
        }
    }

    public CoopSession {
        if (version != VERSION) throw new IllegalArgumentException("Unsupported co-op session version");
        Objects.requireNonNull(game);
        Objects.requireNonNull(start);
        Objects.requireNonNull(camera);
        Objects.requireNonNull(settings);
        seats = List.copyOf(seats);
        if (seats.size() < 2 || seats.size() > 4) throw new IllegalArgumentException("Expected two to four seats");
    }

    public static CoopSession campaign(GameId game, List<Seat> seats, CameraRule camera) {
        return campaign(game, Start.BEGINNING, seats, camera);
    }

    public static CoopSession campaign(GameId game, Start start, List<Seat> seats,
                                       CameraRule camera) {
        return new CoopSession(VERSION, game, start, seats, camera, WorldSettings.STOCK);
    }

    public GameplayLaunchTeam team() {
        return new GameplayLaunchTeam(seats.getFirst().key(), seats.stream().skip(1).map(Seat::key).toList());
    }

    public boolean allowsLocalControl() { return true; }

    public GameplayRunPolicy rules() {
        return new GameplayRunPolicy(false, false, start.contentDigest() == null
                ? GameplayRunPolicy.ActCompletion.CONTINUE : GameplayRunPolicy.ActCompletion.RETURN_TO_HOST,
                allowsLocalControl(), false, GameplayRunPolicy.DeathRestart.STOCK, true, !settings.skipIntros());
    }

    public void apply(SonicConfigurationService config) {
        // NATIVE keeps the extra columns as presentation-only margins.
        // EDGE makes every visible column part of the shared world.
        if (settings.width() == 400) {
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, WidescreenAspect.WIDE_16_9.name());
        }
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, settings.width() == 400 ? "EDGE" : "NATIVE");
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DEADZONE_MODE, settings.deadzone());
        config.setSessionOverride(SonicConfiguration.OBJECT_SLOT_CAPACITY, settings.capacity());
        config.setSessionOverride(SonicConfiguration.REGION, settings.region());
        config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, settings.skipIntros());
        config.setSessionOverride(SonicConfiguration.LOAD_TIME_SIMULATION, settings.loadTime());
        config.setSessionOverride(SonicConfiguration.SKIP_MOD_ZONE_TITLE_CARDS, settings.skipModCards());
        config.setSessionOverride(SonicConfiguration.HEROES_MODE, false);
        config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
        // LEVEL_DEBUG_MODE selects a placement implementation. Unbind its entry key to disable both.
        config.setSessionOverride(SonicConfiguration.DEBUG_MODE_KEY, -1);
        if (!allowsLocalControl()) {
            config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.FRAME_STEP_KEY, -1);
        }
        config.resolveDisplayAspect();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, seats.getFirst().character());
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                String.join(",", seats.stream().skip(1).map(Seat::character).toList()));
        boolean borrowed = seats.stream().anyMatch(seat -> seat.donor() != null);
        var plan = borrowed ? new DonationPlan(game, seats.stream().map(seat ->
                new DonationPlan.Member(seat.key(), seat.donor() == null ? game : seat.donor())).toList(),
                game, game, game) : null;
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, borrowed);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, borrowed ? DonationPlan.CUSTOM : "s2");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, borrowed ? plan.encode() : "");
    }

    public GameModule decorate(GameModule module) {
        if (module.getGameId() != game) throw new IllegalArgumentException("Wrong host game");
        GameplayTeamBootstrap.requireExactTeam(module.getPlayableCharacterRegistry(), team());
        var base = module.getGameService(WorldSessionPolicyProvider.class);
        var policies = WorldSessionPolicyProvider.compose(base, world -> new CoopWorld(this));
        return new DelegatingGameModule(module, "engine:shared-screen") {
            @Override public <T> T getGameService(Class<T> type) {
                // Keep the observer graph, but give the mutator owner no capabilities or user presets.
                if (type == com.openggf.mods.mutators.MutatorSupportProfile.class) return null;
                if (type == CoopSession.class) return type.cast(CoopSession.this);
                return type == WorldSessionPolicyProvider.class ? type.cast(policies) : super.getGameService(type);
            }
        };
    }
}
