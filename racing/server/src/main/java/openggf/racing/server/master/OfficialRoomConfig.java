package openggf.racing.server.master;

import com.fasterxml.jackson.databind.JsonNode;
import com.openggf.net.hub.TrackRules;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.RoomAccessPolicy;
import com.openggf.net.protocol.TrackKey;
import openggf.timeattack.TimeAttackTrackCatalog;
import openggf.timeattack.mp.OfficialRooms;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One official room from the master's configuration: a public relay Time Attack room the master
 * opens at start-up and runs with no player as host.
 *
 * <pre>
 * officialRooms:
 *   - id: s2-classic              # [a-z0-9][a-z0-9-]{0,31}; listed as "official-s2-classic"
 *     name: Sonic 2 Classics      # up to 64 bytes
 *     game: s2
 *     tracks: [s2:0:0, s2:1:0]    # eligible Time Attack acts of that game, first one opens
 *     maxPlayers: 16              # 1..256, default 16
 *     windowMinutes: 5            # 1..10, default 5
 *     nextTrack: ROTATION         # ROTATION (default) or VOTE (at least three tracks)
 *     determinismFingerprint: "0.8.0:a1b2"
 * </pre>
 *
 * The determinism fingerprint is required: the master has no ROMs, and only players whose build
 * and ROM match it can join, exactly as in a player's room. It must have the shape players report
 * ({@code DeterminismFingerprint.asString()}, printed by {@code racing-server fingerprint}), so a
 * placeholder stops the master at start instead of refusing every player.
 */
public record OfficialRoomConfig(String id, String name, String game, List<String> tracks,
                                 int maxPlayers, int windowMinutes, NextTrack nextTrack,
                                 String determinismFingerprint) {
    /** How the room picks its next track after a round. */
    public enum NextTrack { ROTATION, VOTE }

    public static final int MAX_ROOMS = 16;
    public static final int MAX_TRACKS = 32;
    public static final int DEFAULT_MAX_PLAYERS = 16;
    public static final int DEFAULT_WINDOW_MINUTES = 5;
    public static final int MAX_WINDOW_MINUTES = 10;
    /** A vote offers tracks other than the one just raced, and needs two of them. */
    public static final int MIN_VOTE_TRACKS = 3;
    private static final String MODE = "TIME_ATTACK";
    private static final Set<String> FIELDS = Set.of("id", "name", "game", "tracks", "maxPlayers",
            "windowMinutes", "nextTrack", "determinismFingerprint");
    /**
     * What {@code DeterminismFingerprint.asString()} produces: the engine version (no spaces or
     * colons), a colon and the ROM's 16-bit checksum from {@code Integer.toHexString}, so lowercase
     * hex with no leading zeros. A zero checksum is what a player whose ROM checksum failed reports,
     * so it never identifies a ROM.
     */
    private static final Pattern FINGERPRINT = Pattern.compile("[^\\s:]+:[1-9a-f][0-9a-f]{0,3}");

    public OfficialRoomConfig {
        if (id == null || !id.matches("[a-z0-9][a-z0-9-]{0,31}")) {
            throw new IllegalArgumentException("official room id must match [a-z0-9][a-z0-9-]{0,31}");
        }
        String where = "official room " + id;
        if (!bounded(name, 64)) {
            throw new IllegalArgumentException(where + ": name must be 1-64 bytes without control characters, quotes or backslashes");
        }
        if (game == null || !game.matches("[a-z0-9]{1,8}")) {
            throw new IllegalArgumentException(where + ": game must be a game id such as s1, s2 or s3k");
        }
        if (tracks == null || tracks.isEmpty() || tracks.size() > MAX_TRACKS) {
            throw new IllegalArgumentException(where + ": tracks must list 1-" + MAX_TRACKS + " track keys");
        }
        tracks = List.copyOf(tracks);
        if (new HashSet<>(tracks).size() != tracks.size()) {
            throw new IllegalArgumentException(where + ": tracks must not repeat");
        }
        for (String track : tracks) {
            String problem = trackProblem(game, track);
            if (problem != null) throw new IllegalArgumentException(where + ": " + problem);
        }
        if (maxPlayers < 1 || maxPlayers > com.openggf.net.protocol.Protocol.MAX_PLAYERS_RELAY) {
            throw new IllegalArgumentException(where + ": maxPlayers must be 1-"
                    + com.openggf.net.protocol.Protocol.MAX_PLAYERS_RELAY);
        }
        if (windowMinutes < 1 || windowMinutes > MAX_WINDOW_MINUTES) {
            throw new IllegalArgumentException(where + ": windowMinutes must be 1-" + MAX_WINDOW_MINUTES);
        }
        if (nextTrack == null) throw new IllegalArgumentException(where + ": nextTrack must be ROTATION or VOTE");
        if (nextTrack == NextTrack.VOTE && tracks.size() < MIN_VOTE_TRACKS) {
            throw new IllegalArgumentException(where + ": nextTrack VOTE needs at least "
                    + MIN_VOTE_TRACKS + " tracks");
        }
        if (!bounded(determinismFingerprint, 128) || !FINGERPRINT.matcher(determinismFingerprint).matches()) {
            throw new IllegalArgumentException(where + ": determinismFingerprint must be what "
                    + "'racing-server fingerprint' prints for this game's ROM: the engine version, a colon "
                    + "and the ROM checksum in lowercase hex, such as 0.8.0:afc7");
        }
    }

    /** The ID the master lists this room under. */
    public String roomId() {
        return OfficialRooms.roomId(id);
    }

    /** The room as it opens: the first track, public, with the master's relay chat limit. */
    public ControlMessage.RoomDescriptor descriptor(String chatMode) {
        TrackKey first = TrackKey.parse(tracks.getFirst());
        return new ControlMessage.RoomDescriptor(name, game, first.zone(), first.act(), "OPEN", null,
                maxPlayers, false, new RoomAccessPolicy(RoomAccessPolicy.Mode.PUBLIC, false), chatMode,
                first.kind(), MODE);
    }

    /** The round the policy starts on {@code trackKey}. */
    public ControlMessage.RoundConfig roundConfig(String trackKey) {
        TrackKey track = TrackKey.parse(trackKey);
        return new ControlMessage.RoundConfig(game, track.zone(), track.act(), windowMinutes * 60,
                "OPEN", null);
    }

    /** The room's vote pool: its tracks when it votes, none when it rotates. */
    public List<String> voteTrackKeys() {
        return nextTrack == NextTrack.VOTE ? tracks : List.of();
    }

    /** Why {@code key} cannot be an official {@code game} track, or null. */
    static String trackProblem(String game, String key) {
        TrackKey track;
        try {
            track = TrackKey.parse(key);
        } catch (IllegalArgumentException invalid) {
            return "malformed track key " + key + " (use game:zone:act, zero-based)";
        }
        if (!track.gameId().equals(game)) return key + " is not a " + game + " track";
        if (!TrackRules.legal(track, MODE)) return key + " is not a Time Attack track";
        if (!TimeAttackTrackCatalog.isEligibleKey(track.format())) {
            return key + " is not an eligible Time Attack act";
        }
        return null;
    }

    /**
     * Parses {@code node}, a YAML sequence of official rooms. Unknown fields, wrong types and
     * repeated IDs fail; messages name the entry and field, and quote only a rejected track key.
     */
    static List<OfficialRoomConfig> parseList(JsonNode node, String source) throws IOException {
        if (node == null || node.isNull()) return List.of();
        if (!node.isArray()) throw new IOException(source + " must be a list of official rooms");
        if (node.size() > MAX_ROOMS) {
            throw new IOException(source + " lists more than " + MAX_ROOMS + " official rooms");
        }
        List<OfficialRoomConfig> rooms = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        int index = 0;
        for (JsonNode entry : node) {
            String where = source + " entry " + (index + 1);
            OfficialRoomConfig room;
            try {
                room = parse(entry, where);
            } catch (IllegalArgumentException invalid) {
                throw new IOException(where + ": " + invalid.getMessage());
            }
            if (!ids.add(room.id())) throw new IOException(where + ": duplicate official room id");
            rooms.add(room);
            index++;
        }
        return List.copyOf(rooms);
    }

    private static OfficialRoomConfig parse(JsonNode entry, String where) throws IOException {
        if (entry == null || !entry.isObject()) throw new IOException(where + " must be a mapping");
        for (Iterator<String> names = entry.fieldNames(); names.hasNext(); ) {
            String field = names.next();
            if (!FIELDS.contains(field)) {
                throw new IOException(where + ": unknown field (allowed: id, name, game, tracks, maxPlayers, "
                        + "windowMinutes, nextTrack, determinismFingerprint)");
            }
        }
        JsonNode trackList = entry.get("tracks");
        if (trackList == null || !trackList.isArray()) throw new IOException(where + ": tracks must be a list");
        List<String> tracks = new ArrayList<>();
        for (JsonNode track : trackList) {
            if (!track.isTextual()) throw new IOException(where + ": every track must be a text key");
            tracks.add(track.asText());
        }
        String next = text(entry, "nextTrack", where, NextTrack.ROTATION.name());
        NextTrack nextTrack = switch (next) {
            case "ROTATION" -> NextTrack.ROTATION;
            case "VOTE" -> NextTrack.VOTE;
            default -> throw new IOException(where + ": nextTrack must be ROTATION or VOTE");
        };
        return new OfficialRoomConfig(text(entry, "id", where, null), text(entry, "name", where, null),
                text(entry, "game", where, null), tracks,
                integer(entry, "maxPlayers", where, DEFAULT_MAX_PLAYERS),
                integer(entry, "windowMinutes", where, DEFAULT_WINDOW_MINUTES), nextTrack,
                text(entry, "determinismFingerprint", where, null));
    }

    private static String text(JsonNode entry, String field, String where, String fallback) throws IOException {
        JsonNode value = entry.get(field);
        if (value == null || value.isNull()) {
            if (fallback != null) return fallback;
            throw new IOException(where + ": " + field + " is required");
        }
        if (!value.isTextual()) throw new IOException(where + ": " + field + " must be text");
        return value.asText();
    }

    private static int integer(JsonNode entry, String field, String where, int fallback) throws IOException {
        JsonNode value = entry.get(field);
        if (value == null || value.isNull()) return fallback;
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IOException(where + ": " + field + " must be a whole number");
        }
        return value.asInt();
    }

    private static boolean bounded(String value, int maxBytes) {
        return value != null && !value.isBlank()
                && value.getBytes(StandardCharsets.UTF_8).length <= maxBytes
                && value.codePoints().noneMatch(codePoint -> codePoint < 0x20
                || codePoint == '"' || codePoint == '\\');
    }
}
