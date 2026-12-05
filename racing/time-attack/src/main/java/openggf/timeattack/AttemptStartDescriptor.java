package openggf.timeattack;

import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.MonitorRule;
import com.openggf.mods.run.TrackKind;
import com.openggf.game.session.GameplayRunPolicy;

/**
 * Canonical immutable start state; all rules participate in the recording hash. {@code arenaOptions}
 * is the native arena mode and lap total an arena attempt raced under; every act attempt carries
 * {@link ArenaOptions#DEFAULT}, as {@link com.openggf.mods.run.RunSpec} requires.
 */
public record AttemptStartDescriptor(String gameId, int zone, int act, String character,
        String fingerprint, TrackKind trackKind, CompetitionRoomSettings.Mode mode,
        MonitorRule monitors, GameplayRunPolicy.DeathRestart deathRestart, boolean swapEnabled,
        ArenaOptions arenaOptions) {
    public AttemptStartDescriptor(String gameId, int zone, int act, String character, String fingerprint,
            TrackKind trackKind, CompetitionRoomSettings.Mode mode, MonitorRule monitors,
            GameplayRunPolicy.DeathRestart deathRestart, boolean swapEnabled) {
        this(gameId, zone, act, character, fingerprint, trackKind, mode, monitors, deathRestart, swapEnabled,
                ArenaOptions.DEFAULT);
    }
    public AttemptStartDescriptor(String gameId, int zone, int act, String character, String fingerprint) {
        this(gameId, zone, act, character, fingerprint, TrackKind.ACT,
                CompetitionRoomSettings.Mode.TIME_ATTACK, MonitorRule.NORMAL,
                GameplayRunPolicy.DeathRestart.FAST_FROM_START, false);
    }
    public AttemptStartDescriptor {
        java.util.Objects.requireNonNull(arenaOptions, "arenaOptions");
        if (trackKind != TrackKind.ARENA && !arenaOptions.equals(ArenaOptions.DEFAULT))
            throw new IllegalArgumentException("Arena options apply only to arena attempts");
    }
}
