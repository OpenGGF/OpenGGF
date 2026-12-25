package openggf.timeattack;

import com.openggf.game.arena.ArenaOptions;
import com.openggf.game.arena.MonitorRule;
import com.openggf.mods.run.TrackKind;
import java.util.List;
import java.util.Objects;

/**
 * Host-editable values; pool legality is checked before presenting or applying a choice.
 * {@code laps} is the room's arena lap total ({@link ArenaOptions#MIN_LAPS} to
 * {@link ArenaOptions#MAX_LAPS}, native {@link ArenaOptions#DEFAULT_LAPS}); it races only on arenas.
 */
public record CompetitionRoomSettings(Mode mode, MonitorRule monitors, int cutoffSeconds,
                                      int startInSeconds, int laps) {
    public enum Mode { TIME_ATTACK, COMPETITION }

    public CompetitionRoomSettings(Mode mode, MonitorRule monitors, int cutoffSeconds, int startInSeconds) {
        this(mode, monitors, cutoffSeconds, startInSeconds, ArenaOptions.DEFAULT_LAPS);
    }

    public CompetitionRoomSettings {
        Objects.requireNonNull(mode);
        Objects.requireNonNull(monitors);
        if (!cutoffChoices().contains(cutoffSeconds) || !startInChoices().contains(startInSeconds)) {
            throw new IllegalArgumentException("unsupported cutoff or start-in");
        }
        if (laps < ArenaOptions.MIN_LAPS || laps > ArenaOptions.MAX_LAPS) {
            throw new IllegalArgumentException("unsupported arena lap total");
        }
        if (mode == Mode.TIME_ATTACK && monitors != MonitorRule.NORMAL) {
            throw new IllegalArgumentException("Time Attack requires normal monitors");
        }
    }

    public static CompetitionRoomSettings defaults() {
        return new CompetitionRoomSettings(Mode.TIME_ATTACK, MonitorRule.NORMAL, 60, 10);
    }

    /**
     * The original two-player draw on S2 act pools, Competition items on arena-only pools,
     * otherwise the first common choice (normal monitors on acts).
     */
    public static CompetitionRoomSettings defaultsFor(Mode mode, List<TimeAttackTrackCatalog.Track> pool) {
        List<MonitorRule> choices = legalMonitors(mode, pool);
        if (choices.isEmpty()) throw new IllegalArgumentException("no legal settings for pool");
        MonitorRule monitors = choices.contains(MonitorRule.RANDOMISED) ? MonitorRule.RANDOMISED : choices.getFirst();
        return new CompetitionRoomSettings(mode, monitors, 60, 10);
    }

    public static List<Integer> cutoffChoices() { return List.of(30, 60, 90, 120); }
    public static List<Integer> startInChoices() { return List.of(5, 10, 15); }

    /** Empty for an empty/illegal pool. Mixed pools expose only their common choices. */
    public static List<MonitorRule> legalMonitors(Mode mode, List<TimeAttackTrackCatalog.Track> pool) {
        Objects.requireNonNull(mode);
        if (pool.isEmpty() || pool.stream().anyMatch(t -> !t.modes().contains(mode))) return List.of();
        return List.of(MonitorRule.values()).stream()
                .filter(rule -> pool.stream().allMatch(t -> permits(mode, t, rule))).toList();
    }

    public boolean legalFor(List<TimeAttackTrackCatalog.Track> pool) {
        return legalMonitors(mode, pool).contains(monitors);
    }

    private static boolean permits(Mode mode, TimeAttackTrackCatalog.Track track, MonitorRule rule) {
        if (mode == Mode.TIME_ATTACK) return rule == MonitorRule.NORMAL;
        if (track.kind() == TrackKind.ARENA) {
            return rule == MonitorRule.COMPETITION_ITEMS || rule == MonitorRule.OFF;
        }
        // S2 acts add the shipped two-player draw (Obj2E_Init, s2.asm:25755-25776) and nothing invented.
        return rule == MonitorRule.NORMAL || rule == MonitorRule.OFF
                || rule == MonitorRule.RANDOMISED && track.gameId().equals("s2")
                && track.finish() == TimeAttackTrackCatalog.Finish.SIGNPOST;
    }
}
