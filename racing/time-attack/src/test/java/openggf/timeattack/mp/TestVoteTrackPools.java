package openggf.timeattack.mp;

import openggf.timeattack.TimeAttackTrackCatalog;
import openggf.timeattack.VotePool;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Hosted vote pools: the unchanged defaults and the validation every pool passes before a room exists. */
class TestVoteTrackPools {
    @Test
    void defaultPoolsAreTheUnchangedCuratedLists() {
        assertEquals(List.of("s1:0:0", "s1:0:1", "s1:1:0", "s1:1:1", "s1:2:0", "s1:2:1", "s1:3:0",
                "s1:3:1", "s1:4:0", "s1:4:1", "s1:5:0"), VoteTrackPools.forGame("s1"));
        assertEquals(List.of("s2:0:0", "s2:1:0", "s2:2:0", "s2:3:0", "s2:4:0", "s2:5:0", "s2:6:0",
                "s2:7:0", "s2:7:1"), VoteTrackPools.forGame("s2"));
        assertEquals(List.of("s3k:0:0", "s3k:1:0", "s3k:2:0", "s3k:3:0", "s3k:5:0", "s3k:7:0"),
                VoteTrackPools.forGame("s3k"));
        for (String game : new String[] {"s1", "s2", "s3k"}) {
            assertTrue(VoteTrackPools.rejection(game, VoteTrackPools.forGame(game), null).isEmpty(), game);
        }
    }

    @Test
    void defaultRoomPoolsFitTheProtocolInEveryMode() {
        for (String game : new String[] {"s1", "s2", "s3k"}) {
            for (var mode : openggf.timeattack.CompetitionRoomSettings.Mode.values()) {
                List<String> keys = VoteTrackPools.defaultFor(game, mode);
                if (keys.isEmpty()) continue; // Sonic 1 has no Competition tracks
                assertEquals(Optional.empty(), VoteTrackPools.rejection(game, keys, null, mode), game + " " + mode);
            }
        }
        List<String> competition = VoteTrackPools.defaultFor("s3k", openggf.timeattack.CompetitionRoomSettings.Mode.COMPETITION);
        assertTrue(competition.containsAll(List.of("s3k:arena:0", "s3k:arena:4")), competition.toString());
        assertTrue(VoteTrackPools.defaultFor("s3k", openggf.timeattack.CompetitionRoomSettings.Mode.TIME_ATTACK)
                .stream().noneMatch(key -> key.contains("arena")));
        // Defaults keep every tally-ending act (as before v2); exit-finish acts race solo only.
        List<String> s1 = VoteTrackPools.defaultFor("s1", openggf.timeattack.CompetitionRoomSettings.Mode.TIME_ATTACK);
        assertTrue(s1.contains("s1:0:2") && !s1.contains("s1:5:2"), s1.toString());
        assertTrue(competition.contains("s3k:22:0") && !competition.contains("s3k:22:1"), competition.toString());
    }

    @Test
    void everyRoomRaceableActOfAGameMakesAValidPool() {
        for (String game : new String[] {"s1", "s2", "s3k"}) {
            List<String> all = TimeAttackTrackCatalog.eligibleFor(game).stream()
                    .filter(track -> !track.modes().isEmpty())
                    .map(TimeAttackTrackCatalog.Track::key).toList();
            assertTrue(all.size() <= VoteTrackPools.MAX_KEYS, game + " must fit one room");
            assertEquals(Optional.empty(), VoteTrackPools.rejection(game, all, null), game);
        }
    }

    @Test
    void exitFinishActsRaceSoloOnly() {
        // Their scripted exits (DDZ's $2000 flight wrap, HPZ's teleporter lift) defeat a room's
        // ghost-stream bounds and speed checks, so no room pool, master or relay admits them.
        for (String game : new String[] {"s1", "s2", "s3k"}) {
            for (TimeAttackTrackCatalog.Track track : TimeAttackTrackCatalog.eligibleFor(game)) {
                if (track.finish() != TimeAttackTrackCatalog.Finish.EXIT) continue;
                assertTrue(track.modes().isEmpty(), track.key());
                assertTrue(!TimeAttackTrackCatalog.isEligibleKey(track.key()), track.key());
                assertTrue(TimeAttackTrackCatalog.forKey(track.key()).isPresent(), "solo still finds " + track.key());
                for (var mode : openggf.timeattack.CompetitionRoomSettings.Mode.values()) {
                    // The shared room rules (master, relay, hosts, vote elections) agree with the catalog.
                    assertTrue(!com.openggf.net.hub.TrackRules.legal(
                            com.openggf.net.protocol.TrackKey.parse(track.key()), mode.name()), track.key() + " " + mode);
                    assertEquals(Optional.of(track.label() + " races solo only"), VoteTrackPools.openerRejection(
                            game, track.kind(), track.zone(), track.act(), mode));
                }
            }
            for (TimeAttackTrackCatalog.Track track : TimeAttackTrackCatalog.eligibleFor(game)) {
                for (var mode : track.modes()) {
                    assertTrue(com.openggf.net.hub.TrackRules.legal(
                            com.openggf.net.protocol.TrackKey.parse(track.key()), mode.name()), track.key() + " " + mode);
                    assertEquals(Optional.empty(), VoteTrackPools.openerRejection(
                            game, track.kind(), track.zone(), track.act(), mode), track.key());
                }
            }
        }
        assertEquals(Optional.of("DOOMSDAY races solo only"),
                VoteTrackPools.rejection("s3k", List.of("s3k:0:0", "s3k:0:1", "s3k:12:0"), null));
        assertEquals(Optional.of("SKY CHASE races solo only"), VoteTrackPools.rejection("s2",
                List.of("s2:0:0", "s2:1:0", "s2:8:0"), null,
                openggf.timeattack.CompetitionRoomSettings.Mode.COMPETITION));
    }

    @Test
    void malformedForeignIneligibleAndOversizedPoolsAreRejectedWithAReason() {
        List<String> base = List.of("s1:0:0", "s1:0:1", "s1:0:2");
        assertEquals(Optional.of("The vote pool is empty"), VoteTrackPools.rejection("s1", List.of(), null));
        assertEquals(Optional.of("The vote pool needs at least 3 acts"),
                VoteTrackPools.rejection("s1", List.of("s1:0:0", "s1:0:1"), null));
        assertEquals(Optional.of("Malformed vote track \"s1:zero:0\" (expected game:zone:act)"),
                VoteTrackPools.rejection("s1", List.of("s1:0:0", "s1:0:1", "s1:zero:0"), null));
        assertEquals(Optional.of("Vote track s2:0:0 is not a S1 act"),
                VoteTrackPools.rejection("s1", List.of("s1:0:0", "s1:0:1", "s2:0:0"), null));
        assertEquals(Optional.of("Vote track s1:7:0 is not an act Time Attack can finish"),
                VoteTrackPools.rejection("s1", List.of("s1:0:0", "s1:0:1", "s1:7:0"), null),
                "S1 has no zone 7");
        assertEquals(Optional.of("GREEN HILL 1 is in the vote pool twice"),
                VoteTrackPools.rejection("s1", List.of("s1:0:0", "s1:0:1", "s1:0:0"), null));
        List<String> big = new ArrayList<>();
        for (int i = 0; i < 33; i++) big.add("s1:0:" + (i % 3));
        assertEquals(Optional.of("The vote pool has 33 acts; rooms carry at most 32"),
                VoteTrackPools.rejection("s1", big, null));
        assertTrue(VoteTrackPools.rejection("s1", base, "sonic").isEmpty());
        assertEquals(Optional.of("GREEN HILL 1 cannot be raced as TAILS"),
                VoteTrackPools.rejection("s1", base, "tails"));
    }

    @Test
    void savedPoolsBecomeTheirGamesProtocolKeys() {
        assertEquals(List.of("s2:0:1", "s2:7:2"),
                VoteTrackPools.keysOf("s2", new VotePool("Bosses", List.of("0:1", "7:2"))));
    }
}
