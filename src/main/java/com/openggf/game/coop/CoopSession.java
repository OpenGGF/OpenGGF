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
import java.util.List;
import java.util.Objects;

/** Immutable campaign agreement. Seat order survives a departure. No paths, devices or loaded assets. */
public record CoopSession(int version, GameId game, Start start, List<Seat> seats,
                          CoopLaunch.CameraRule camera, boolean spareRing, WorldSettings settings) {
    public static final int VERSION = 1;

    public record Start(int zone, int act) {
        public static final Start BEGINNING = new Start(0, 0);

        public Start {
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

    public record WorldSettings(WidescreenAspect aspect, String view, String deadzone, String capacity,
                                String region, boolean skipIntros, String loadTime, boolean skipModCards) {
        public static final WorldSettings STOCK = new WorldSettings(WidescreenAspect.NATIVE_4_3,
                "EDGE", "PROPORTIONAL", "AUTO", "NTSC", true, "FAST", true);

        public WorldSettings {
            Objects.requireNonNull(aspect);
            if (!List.of("EDGE", "NATIVE").contains(view)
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
        if (seats.isEmpty() || seats.size() > 4) throw new IllegalArgumentException("Expected one to four seats");
        if (seats.size() == 1 && (camera != CoopLaunch.CameraRule.P1 || spareRing))
            throw new IllegalArgumentException("A solo game cannot use co-op options");
    }

    public static CoopSession campaign(GameId game, List<Seat> seats, CoopLaunch.CameraRule camera, boolean spareRing) {
        var session = new CoopSession(VERSION, game, Start.BEGINNING, seats, camera, spareRing, WorldSettings.STOCK);
        if (session.solo()) throw new IllegalArgumentException("Co-op needs at least two players");
        return session;
    }

    /** A solo selection carries the same optional appearance but installs no co-op policy. */
    public static CoopSession solo(GameId game, Seat player) {
        return new CoopSession(VERSION, game, Start.BEGINNING, List.of(player),
                CoopLaunch.CameraRule.P1, false, WorldSettings.STOCK);
    }

    public boolean solo() {
        return seats.size() == 1;
    }

    public GameplayLaunchTeam team() {
        return new GameplayLaunchTeam(seats.getFirst().key(), seats.stream().skip(1).map(Seat::key).toList());
    }

    public boolean allowsLocalControl() { return true; }

    public GameplayRunPolicy rules() {
        if (solo()) return GameplayRunPolicy.stock();
        return new GameplayRunPolicy(false, false, GameplayRunPolicy.ActCompletion.CONTINUE,
                allowsLocalControl(), false, GameplayRunPolicy.DeathRestart.STOCK, true, !settings.skipIntros());
    }

    public void apply(SonicConfigurationService config) {
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, settings.aspect().name());
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, settings.view());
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
        if (solo()) return module;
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
