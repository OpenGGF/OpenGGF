package openggf.timeattack;

import com.openggf.game.arena.ArenaMode;
import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.MonitorRule;
import com.openggf.mods.run.TrackKind;

/**
 * Frozen local launch settings, including the room's competition rules. {@code arenaOptions} is the
 * native arena mode and lap total ({@link ArenaOptions#DEFAULT} for acts).
 */
public record TimeAttackLaunchRequest(String gameId, int zone, int act, String character,
        java.util.List<java.nio.file.Path> extraGhosts, TrackKind kind,
        CompetitionRoomSettings.Mode mode, MonitorRule monitors, boolean swapEnabled,
        ArenaOptions arenaOptions) {
    public TimeAttackLaunchRequest(String gameId, int zone, int act, String character,
            java.util.List<java.nio.file.Path> extraGhosts, TrackKind kind,
            CompetitionRoomSettings.Mode mode, MonitorRule monitors, boolean swapEnabled) {
        this(gameId, zone, act, character, extraGhosts, kind, mode, monitors, swapEnabled, ArenaOptions.DEFAULT);
    }
    public TimeAttackLaunchRequest(String gameId, int zone, int act, String character,
            java.util.List<java.nio.file.Path> extraGhosts) {
        this(gameId, zone, act, character, extraGhosts, TrackKind.ACT,
                CompetitionRoomSettings.Mode.TIME_ATTACK, MonitorRule.NORMAL, false);
    }
    public TimeAttackLaunchRequest {
        extraGhosts = java.util.List.copyOf(extraGhosts);
        java.util.Objects.requireNonNull(kind);
        java.util.Objects.requireNonNull(mode);
        java.util.Objects.requireNonNull(monitors);
        java.util.Objects.requireNonNull(arenaOptions);
        if (kind != TrackKind.ARENA && !arenaOptions.equals(ArenaOptions.DEFAULT))
            throw new IllegalArgumentException("Arena options apply only to arenas");
    }

    /**
     * A solo arena race (design D19, Time Attack v2): {@code laps} laps, items on (native Match
     * Race with Competition items) or off (native Time Attack, monitors off).
     */
    public static TimeAttackLaunchRequest soloArena(int arenaIndex, String character,
            java.util.List<java.nio.file.Path> extraGhosts, int laps, boolean items) {
        return new TimeAttackLaunchRequest("s3k", arenaIndex, 0, character, extraGhosts, TrackKind.ARENA,
                CompetitionRoomSettings.Mode.TIME_ATTACK, items ? MonitorRule.COMPETITION_ITEMS : MonitorRule.OFF,
                false, new ArenaOptions(items ? ArenaMode.MATCH_RACE : ArenaMode.TIME_ATTACK, laps));
    }

    public boolean competition() { return mode == CompetitionRoomSettings.Mode.COMPETITION; }

    public boolean arena() { return kind == TrackKind.ARENA; }

    /** The ghost record this launch races for and may save. */
    public GhostStore.RecordKey recordKey() {
        return arena() ? GhostStore.RecordKey.arena(gameId, zone, character, arenaOptions.laps(), monitors)
                : GhostStore.RecordKey.act(gameId, zone, act, character);
    }
}
