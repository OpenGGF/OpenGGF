package openggf.timeattack;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TestTimeAttackTrackCatalog {
    @Test
    void everyGameHasTracksAndAllAreLabelled() {
        for (String game : new String[] {"s1", "s2", "s3k"}) {
            var tracks = TimeAttackTrackCatalog.tracksFor(game);
            assertFalse(tracks.isEmpty(), game);
            for (var t : tracks) {
                assertEquals(game, t.gameId());
                assertFalse(t.label().isBlank());
                assertFalse(t.characters().isEmpty());
            }
        }
    }

    @Test
    void unknownGameYieldsEmptyList() {
        assertTrue(TimeAttackTrackCatalog.tracksFor("nope").isEmpty());
        assertTrue(TimeAttackTrackCatalog.eligibleFor("nope").isEmpty());
        assertTrue(TimeAttackTrackCatalog.eligibleFor(null).isEmpty());
    }

    @Test
    void s3kOffersAllThreeCharacters() {
        assertTrue(TimeAttackTrackCatalog.tracksFor("s3k").get(0).characters()
                .containsAll(java.util.List.of("sonic", "tails", "knuckles")));
    }

    @Test
    void eligibleCatalogContainsTheCuratedListAndIsWellFormed() {
        for (String game : new String[] {"s1", "s2", "s3k"}) {
            List<TimeAttackTrackCatalog.Track> eligible = TimeAttackTrackCatalog.eligibleFor(game);
            assertTrue(eligible.containsAll(TimeAttackTrackCatalog.tracksFor(game)), game);
            assertTrue(eligible.size() <= VotePool.MAX_ACTS, game + " fits one room's pool");
            Set<String> keys = new HashSet<>();
            Set<String> labels = new HashSet<>();
            for (TimeAttackTrackCatalog.Track track : eligible) {
                assertTrue(keys.add(track.key()), "duplicate " + track.key());
                assertTrue(labels.add(track.label()), "duplicate label " + track.label());
                assertFalse(track.characters().isEmpty(), track.key());
                assertEquals(track, TimeAttackTrackCatalog.forKey(track.key()).orElseThrow());
            }
        }
        assertEquals(19, TimeAttackTrackCatalog.eligibleFor("s1").size());
        assertEquals(20, TimeAttackTrackCatalog.eligibleFor("s2").size());
        assertEquals(28, TimeAttackTrackCatalog.eligibleFor("s3k").size());
    }

    @Test
    void poolLookupKeepsFirstOccurrenceOrderAndProtocolIdentity() {
        var catalog = new TimeAttackTrackCatalog("s3k");
        var tracks = catalog.resolvePool(java.util.Arrays.asList("s3k:arena:002", "s3k:2:0", "s3k:arena:2",
                "s3k:002:000", "s3k:999:999", "s2:arena:2", "bad", null, "s2:0:1", "s3k:9:1"));
        assertEquals(List.of("s3k:arena:2", "s3k:2:0", "s2:0:1", "s3k:9:1"),
                tracks.stream().map(TimeAttackTrackCatalog.Track::key).toList(),
                "the room still sees foreign and solo-only acts for its legality checks");
    }

    @Test
    void bossAndCapsuleActsAreEligibleAndMalformedKeysAreNot() {
        for (String key : List.of("s1:0:2", "s1:3:2", "s1:5:1", "s2:0:1", "s2:7:2", "s3k:0:1",
                "s3k:6:1", "s3k:22:0", "s3k:10:0", "s3k:11:0")) {
            assertTrue(TimeAttackTrackCatalog.isEligibleKey(key), key);
        }
        // Malformed S3K keys.
        for (String key : List.of("s3k:1:2", "s3k:x:0", "s3k:0")) {
            assertFalse(TimeAttackTrackCatalog.isEligibleKey(key), key);
        }
    }

    @Test
    void actsThatEndAtTheirOwnExitAreExitTracksOutsideTheCuratedList() {
        // S1 SBZ3 (DLE_SBZ3's restart into FZ) and FZ (the ending); S2 SCZ, WFZ and DEZ.
        for (String key : List.of("s1:5:2", "s1:6:0", "s2:8:0", "s2:9:0", "s2:10:0")) {
            TimeAttackTrackCatalog.Track track = TimeAttackTrackCatalog.forKey(key).orElseThrow(() -> new AssertionError(key));
            assertEquals(TimeAttackTrackCatalog.Finish.EXIT, track.finish(), key);
            assertFalse(TimeAttackTrackCatalog.tracksFor(track.gameId()).contains(track), key + " is not curated");
        }
        assertEquals(List.of("sonic"), TimeAttackTrackCatalog.forKey("s1:6:0").orElseThrow().characters());
        for (String key : List.of("s2:8:0", "s2:9:0", "s2:10:0")) {
            assertEquals(List.of("sonic", "tails"), TimeAttackTrackCatalog.forKey(key).orElseThrow().characters(), key);
        }
    }

    @Test
    void knucklesRacesOnlyTheActsHisRouteReaches() {
        for (String key : List.of("s3k:22:0", "s3k:10:0", "s3k:11:0")) {
            List<String> characters = TimeAttackTrackCatalog.forKey(key).orElseThrow().characters();
            assertEquals(List.of("sonic", "tails"), characters, key);
        }
        assertTrue(TimeAttackTrackCatalog.forKey("s3k:9:0").orElseThrow().characters().contains("knuckles"));
    }

    @Test
    void s3kActsWithoutATallyFinishAtTheirOwnExitForTheCharactersThatReachIt() {
        var exits = new java.util.LinkedHashMap<String, List<String>>();
        exits.put("s3k:9:1", List.of("sonic", "tails", "knuckles"));
        exits.put("s3k:22:1", List.of("sonic", "tails", "knuckles"));
        exits.put("s3k:10:1", List.of("knuckles"));
        exits.put("s3k:11:1", List.of("sonic", "tails"));
        exits.put("s3k:23:0", List.of("sonic", "tails"));
        exits.put("s3k:12:0", List.of("sonic"));
        exits.forEach((key, characters) -> {
            var track = TimeAttackTrackCatalog.forKey(key).orElseThrow(() -> new AssertionError(key));
            assertEquals(TimeAttackTrackCatalog.Finish.EXIT, track.finish(), key);
            assertEquals(characters, track.characters(), key);
            assertFalse(TimeAttackTrackCatalog.tracksFor("s3k").contains(track), key + " is not curated");
        });
        assertEquals(exits.keySet(), TimeAttackTrackCatalog.eligibleFor("s3k").stream()
                .filter(t -> t.finish() == TimeAttackTrackCatalog.Finish.EXIT).map(TimeAttackTrackCatalog.Track::key)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new)));
    }
}
