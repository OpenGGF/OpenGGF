package com.openggf.mods.run;

import com.openggf.game.ModApi;
import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.session.GameplayRunPolicy;

import java.util.Objects;

/**
 * A gameplay run to launch: one stock game, starting act and character, played under
 * {@code policy}. The engine resolves the ROM, game module and display; the run never saves and
 * contains no mod gameplay content. An isolated act can opt into the engine's
 * harder boss variants through {@link GameplayRunPolicy#withHardBosses()}.
 *
 * @param gameId    {@code s1}, {@code s2}, {@code s3k} or {@code scd}
 * @param zone      engine zone index of the starting act
 * @param act       act index within the zone
 * @param character stock main character ({@code sonic}, {@code tails}, {@code knuckles})
 * @param policy    what the run permits beyond its starting act
 * @param area      a positioned entry with an optional camera fence, or null for the whole act from
 *                  its usual start
 * @param kind      an act, or a game's competition arena ({@code zone} is then its native menu index)
 * @param swapEnabled whether the run admits race swaps
 * @param arenaOptions native arena mode and lap total; {@link ArenaOptions#DEFAULT} for every act
 *                  run, which the shorter constructors supply
 */
@ModApi
public record RunSpec(String gameId, int zone, int act, String character, GameplayRunPolicy policy,
                      RunArea area, TrackKind kind, boolean swapEnabled, ArenaOptions arenaOptions) {
    public RunSpec(String gameId, int zone, int act, String character, GameplayRunPolicy policy, RunArea area,
                   TrackKind kind, boolean swapEnabled) {
        this(gameId, zone, act, character, policy, area, kind, swapEnabled, ArenaOptions.DEFAULT);
    }
    public RunSpec(String gameId, int zone, int act, String character, GameplayRunPolicy policy, RunArea area, TrackKind kind) {
        this(gameId, zone, act, character, policy, area, kind, policy.swapEnabled());
    }
    public RunSpec(String gameId, int zone, int act, String character, GameplayRunPolicy policy, RunArea area) {
        this(gameId, zone, act, character, policy, area, TrackKind.ACT);
    }
    /** The whole act from its usual start. */
    public RunSpec(String gameId, int zone, int act, String character, GameplayRunPolicy policy) {
        this(gameId, zone, act, character, policy, null);
    }

    public RunSpec {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(gameId, "gameId");
        Objects.requireNonNull(character, "character");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(arenaOptions, "arenaOptions");
        if (kind != TrackKind.ARENA && !arenaOptions.equals(ArenaOptions.DEFAULT))
            throw new IllegalArgumentException("Arena options apply only to arena runs");
        if (policy.hardBosses() && kind != TrackKind.ACT)
            throw new IllegalArgumentException("Hard bosses require an act");
        // The launch descriptor owns frozen round eligibility; native services read the policy.
        policy = new GameplayRunPolicy(policy.specialStageEntry(), policy.bonusStageEntry(),
                policy.actCompletion(), policy.liveRewind(), policy.editorEntry(), policy.deathRestart(),
                policy.livesCounter(), policy.zoneIntros(), policy.monitors(), swapEnabled, policy.teamSwitch(),
                policy.hardBosses());
        if (area != null && area.apparentAct() >= 0 && (kind != TrackKind.ACT || area.apparentAct() > act)) {
            throw new IllegalArgumentException("Positioned entry requires the current act or an earlier act");
        }
        if (zone < 0 || act < 0) {
            throw new IllegalArgumentException("zone and act must be non-negative");
        }
    }
}
