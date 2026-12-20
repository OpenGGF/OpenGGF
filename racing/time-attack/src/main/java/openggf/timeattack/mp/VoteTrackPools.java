package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import openggf.timeattack.TimeAttackMenuState;
import openggf.timeattack.TimeAttackTrackCatalog;
import openggf.timeattack.CompetitionRoomSettings.Mode;
import openggf.timeattack.ui.LocalizedText;
import com.openggf.net.protocol.TrackKey;
import openggf.timeattack.VotePool;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Round-end vote pools as engine-free protocol track keys ({@code game:zone:act}): the curated
 * default pool of each game, a saved custom pool, and the validation every hosted pool passes
 * before a room is created. Pools draw from the room's own game only; every key must name an act
 * of {@link TimeAttackTrackCatalog#eligibleFor} (an act ending in the results tally).
 */
public final class VoteTrackPools {
    /** Most keys a room may carry ({@code RoomCreate} admits 32). */
    public static final int MAX_KEYS = 32;
    /** Fewest acts a custom pool holds, so a vote still offers a choice after any of them. */
    public static final int MIN_KEYS = 3;

    private VoteTrackPools() {
    }

    /** The curated default pool of {@code gameId}. */
    public static List<String> forGame(String gameId) {
        return TimeAttackTrackCatalog.tracksFor(gameId).stream()
                .map(TimeAttackTrackCatalog.Track::key)
                .toList();
    }

    /**
     * The default pool a room racing {@code mode} carries: every tally-ending act that races in that
     * mode and, for a Sonic 3 &amp; Knuckles Competition room, the five arenas. Exit-finish acts
     * ({@link TimeAttackTrackCatalog.Finish#EXIT}) race solo only and are in no room mode.
     */
    public static List<String> defaultFor(String gameId, Mode mode) {
        List<String> keys = new ArrayList<>();
        for (TimeAttackTrackCatalog.Track track : TimeAttackTrackCatalog.eligibleFor(gameId, mode)) {
            keys.add(track.key());
        }
        return List.copyOf(keys);
    }

    /** The protocol keys of a saved pool of {@code gameId} (its acts are {@code zone:act}). */
    public static List<String> keysOf(String gameId, VotePool pool) {
        List<String> keys = new ArrayList<>();
        for (String act : pool.acts()) {
            keys.add(gameId + ":" + act);
        }
        return List.copyOf(keys);
    }

    /**
     * Why {@code keys} cannot be a room's vote pool for {@code gameId}, or empty when it can.
     * Checked: the 32-key limit, the minimum size, the key grammar, the room's game, the eligible
     * catalog, duplicates and, for a locked room, that the locked character may race every act.
     */
    public static Optional<String> rejection(String gameId, List<String> keys, String lockedCharacter) {
        return rejection(gameId, keys, lockedCharacter, Mode.TIME_ATTACK);
    }

    /**
     * Why a room cannot open on {@code gameId}'s {@code kind} track {@code zone}/{@code act} in
     * {@code mode}: a solo-only {@link TimeAttackTrackCatalog.Finish#EXIT} act, or a track the
     * mode does not race. Empty when the opener is legal.
     */
    public static Optional<String> openerRejection(String gameId, com.openggf.mods.run.TrackKind kind,
                                                   int zone, int act, Mode mode) {
        return openerRejection(gameId, kind, zone, act, mode, null);
    }

    public static Optional<String> openerRejection(String gameId, com.openggf.mods.run.TrackKind kind,
                                                   int zone, int act, Mode mode, ModMessages messages) {
        return openerRejectionMessage(gameId, kind, zone, act, mode).map(msg -> msg.resolve(messages));
    }

    public static Optional<LocalizedText.Message> openerRejectionMessage(String gameId,
                                                                         com.openggf.mods.run.TrackKind kind,
                                                                         int zone, int act, Mode mode) {
        TrackKey key;
        try {
            key = new TrackKey(gameId, kind.name(), zone, act);
        } catch (IllegalArgumentException invalid) {
            return Optional.of(LocalizedText.Message.of("pool_check.opener_malformed",
                    "The opening track is malformed"));
        }
        Optional<TimeAttackTrackCatalog.Track> track = TimeAttackTrackCatalog.forKey(key.format());
        if (track.isPresent() && track.get().modes().isEmpty()) {
            return Optional.of(LocalizedText.Message.of("pool_check.solo_only",
                    Map.of("track", track.get().label()), track.get().label() + " races solo only"));
        }
        boolean raced = TimeAttackTrackCatalog.eligibleFor(gameId, mode).stream()
                .anyMatch(t -> t.kind() == kind && t.zone() == zone && t.act() == act);
        if (raced) return Optional.empty();
        LocalizedText.Message modeLabel = modeMessage(mode);
        return Optional.of(LocalizedText.Message.of("pool_check.not_eligible_mode",
                Map.of("track", key.format(), "mode", modeLabel), key.format() + " is not eligible for " + mode));
    }

    /** Mode-aware validation for Competition pools, including arena identities. */
    public static Optional<String> rejection(String gameId, List<String> keys, String lockedCharacter, Mode mode) {
        return rejection(gameId, keys, lockedCharacter, mode, null);
    }

    public static Optional<String> rejection(String gameId, List<String> keys, String lockedCharacter, Mode mode,
                                             ModMessages messages) {
        return rejectionMessage(gameId, keys, lockedCharacter, mode).map(msg -> msg.resolve(messages));
    }

    public static Optional<LocalizedText.Message> rejectionMessage(String gameId, List<String> keys,
                                                                   String lockedCharacter, Mode mode) {
        if (keys == null || keys.isEmpty()) {
            return Optional.of(LocalizedText.Message.of("pool_check.empty", "The vote pool is empty"));
        }
        if (keys.size() > MAX_KEYS) {
            return Optional.of(LocalizedText.Message.of("pool_check.too_many",
                    Map.of("count", keys.size(), "max", MAX_KEYS),
                    "The vote pool has " + keys.size() + " acts; rooms carry at most " + MAX_KEYS));
        }
        if (keys.size() < MIN_KEYS) {
            return Optional.of(LocalizedText.Message.of("pool_check.too_few",
                    Map.of("min", MIN_KEYS),
                    "The vote pool needs at least " + MIN_KEYS + " acts"));
        }
        Set<String> seen = new HashSet<>();
        for (String key : keys) {
            TrackKey parsed;
            try {
                parsed = TrackKey.parse(key);
            } catch (IllegalArgumentException ex) {
                return Optional.of(LocalizedText.Message.of("pool_check.malformed_key",
                        Map.of("key", key),
                        "Malformed vote track \"" + key + "\" (expected game:zone:act)"));
            }
            if (!parsed.gameId().equals(gameId)) {
                return Optional.of(LocalizedText.Message.of("pool_check.wrong_game",
                        Map.of("key", key, "game", gameId.toUpperCase(java.util.Locale.ROOT)),
                        "Vote track " + key + " is not a " + gameId.toUpperCase() + " act"));
            }
            Optional<TimeAttackTrackCatalog.Track> track = TimeAttackTrackCatalog.forKey(key);
            if (track.isEmpty()) {
                return Optional.of(LocalizedText.Message.of("pool_check.not_finishable",
                        Map.of("key", key),
                        "Vote track " + key + " is not an act Time Attack can finish"));
            }
            if (track.get().modes().isEmpty()) {
                return Optional.of(LocalizedText.Message.of("pool_check.solo_only",
                        Map.of("track", track.get().label()),
                        track.get().label() + " races solo only"));
            }
            if (!track.get().modes().contains(mode)) {
                LocalizedText.Message modeLabel = modeMessage(mode);
                return Optional.of(LocalizedText.Message.of("pool_check.not_eligible_mode",
                        Map.of("track", track.get().label(), "mode", modeLabel),
                        track.get().label() + " is not eligible for " + mode));
            }
            if (!seen.add(track.get().key())) {
                return Optional.of(LocalizedText.Message.of("pool_check.duplicate",
                        Map.of("track", track.get().label()),
                        track.get().label() + " is in the vote pool twice"));
            }
            if (lockedCharacter != null && !track.get().characters().contains(lockedCharacter)) {
                String ch = lockedCharacter.toUpperCase(java.util.Locale.ROOT);
                return Optional.of(LocalizedText.Message.of("pool_check.character_ineligible",
                        Map.of("track", track.get().label(), "character", ch),
                        track.get().label() + " cannot be raced as " + ch));
            }
        }
        return Optional.empty();
    }

    private static LocalizedText.Message modeMessage(Mode mode) {
        return mode == Mode.COMPETITION
                ? LocalizedText.Message.of("mode.competition", "Competition")
                : LocalizedText.Message.of("mode.time_attack", "Time Attack");
    }
}
