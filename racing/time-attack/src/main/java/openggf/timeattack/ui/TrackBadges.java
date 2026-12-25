package openggf.timeattack.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.run.TrackKind;
import openggf.timeattack.CompetitionRoomSettings;
import openggf.timeattack.TimeAttackTrackCatalog;

import java.util.List;
import java.util.Map;

/**
 * The kind and mode tags a focused track row carries (the track picker and the pool editor): what
 * the track is ({@code ACT}, or an arena's lap total such as {@code 5 LAPS}) and the modes it races in.
 */
public final class TrackBadges {
    private TrackBadges() { }

    /** Badges with an arena's native lap total. */
    public static List<String> of(TimeAttackTrackCatalog.Track track) {
        return of(track, track.lapCount(), null);
    }

    /** Badges with an arena raced over {@code laps} laps. */
    public static List<String> of(TimeAttackTrackCatalog.Track track, int laps) {
        return of(track, laps, null);
    }

    /** Localized badges with an arena's native lap total. */
    public static List<String> of(TimeAttackTrackCatalog.Track track, ModMessages messages) {
        return of(track, track.lapCount(), messages);
    }

    /** Localized badges with an arena raced over {@code laps} laps. */
    public static List<String> of(TimeAttackTrackCatalog.Track track, int laps, ModMessages messages) {
        String kind = track.kind() == TrackKind.ARENA
                ? (messages == null ? laps + " LAPS" : messages.text("common.laps_caps", Map.of("count", laps)))
                : (messages == null ? "ACT" : messages.text("badge.act"));
        boolean competition = track.modes().contains(CompetitionRoomSettings.Mode.COMPETITION);
        boolean timeAttack = track.modes().contains(CompetitionRoomSettings.Mode.TIME_ATTACK);
        String modeId = competition && timeAttack ? "badge.any_mode"
                : competition ? "badge.comp_only"
                : timeAttack ? "badge.ta_only" : "badge.solo_only";
        String modes = messages == null
                ? (competition && timeAttack ? "ANY MODE" : competition ? "COMP ONLY" : timeAttack ? "TA ONLY" : "SOLO ONLY")
                : messages.text(modeId);
        return List.of(kind, modes);
    }
}
