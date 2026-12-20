package tractor;

import com.openggf.mods.scene.SceneStorage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ItineraryTest {
    private final List<String> media = List.of("s1", "s2", "s3k", "scd");

    @Test void onlyInstalledGamesPopulateOneZoneListInEveryConfiguration() {
        int[] counts = {19, 20, 27, 70};
        assertTrue(new Itinerary(List.of("standalone")).fields.isEmpty());
        for (int mask = 1; mask < 16; mask++) {
            var games = new ArrayList<String>();
            int size = 0;
            for (int i = 0; i < 4; i++) if ((mask & (1 << i)) != 0) {
                games.add(media.get(i));
                size += counts[i];
            }
            var tour = new Itinerary(games);
            assertEquals(size, tour.fields.size());
            assertEquals(size - (games.contains("scd") ? 49 : 0), tour.stops());
            var starts = new HashSet<String>();
            var seen = new HashSet<Route.Field>();
            do {
                var zone = tour.current();
                tour.cursor = 1;
                do {
                    var field = tour.current();
                    var spec = field.spec();
                    assertTrue(games.contains(spec.gameId()));
                    assertEquals("sonic", spec.character());
                    assertTrue(spec.policy().returnsToHostOnActCompletion());
                    assertTrue(spec.policy().fastDeathRestart());
                    assertFalse(spec.policy().liveRewind());
                    assertTrue(zone.sameZone(field));
                    assertTrue(starts.add(spec.gameId() + "/" + spec.zone() + "/" + spec.act()));
                    assertTrue(seen.add(field));
                    tour.change(1);
                } while (!zone.equals(tour.current()));
                tour.cursor = 0;
                tour.change(1);
                var next = tour.current();
                tour.change(-1);
                assertEquals(zone, tour.current());
                tour.change(1);
                assertEquals(next, tour.current());
            } while (tour.position != 0);
            assertEquals(Set.copyOf(tour.fields), seen);
        }
    }

    @Test void anyPeriodCanLeadOffAndToursWrapExactlyOnce() {
        var tour = new Itinerary(media);
        for (var mode : Route.Mode.values()) {
            tour.mode = mode;
            for (int i = 0; i < tour.fields.size(); i++) {
                tour.position = i;
                tour.begin();
                Set<Route.Field> played = new HashSet<>();
                do {
                    if (mode == Route.Mode.TOUR) {
                        assertTrue(played.stream().noneMatch(f -> f.sameAct(tour.current())));
                    }
                    assertTrue(played.add(tour.current()));
                } while (tour.advance());
                assertEquals(switch (mode) {
                    case TOUR -> 87;
                    case SINGLE -> 1;
                    case ALL_DATES -> 136;
                }, played.size());
            }
        }
    }

    @Test void bookmarksStayWithTheirLibraryAndNeverOverrideOneOffs() {
        var shelf = new Shelf();
        var start = new Itinerary(media);
        start.position = 18;
        start.clears = 1;
        start.harvest = 42;
        assertTrue(start.advance());
        start.save(shelf);
        var restored = new Itinerary(media.reversed());
        restored.resume(restored.read(shelf));
        assertEquals(new Itinerary(List.of("s2")).current(), restored.current());
        assertEquals(1, restored.clears);
        assertEquals(42, restored.harvest);
        assertNull(new Itinerary(List.of("s1")).read(shelf));
        restored.mode = Route.Mode.ALL_DATES;
        assertNull(restored.read(shelf));
        restored.mode = Route.Mode.SINGLE;
        assertNull(restored.read(shelf));
        restored.save(shelf);
        assertNotNull(start.read(shelf));
        while (start.advance()) { /* skip to end */ }
        start.save(shelf);
        assertNull(start.read(shelf));
        for (String bad : List.of("-1,2,2,10", "1,2,4,10", "bad", "14,999,0,0", "1,2,2,9999999999")) {
            shelf.files.replaceAll((_, _) -> bad);
            assertNull(start.read(shelf));
        }
    }

    private static final class Shelf implements SceneStorage {
        private final Map<String, String> files = new HashMap<>();
        @Override public Optional<String> read(String name) { return Optional.ofNullable(files.get(name)); }
        @Override public boolean write(String name, String text) { files.put(name, text); return true; }
        @Override public boolean delete(String name) { return files.remove(name) != null; }
        @Override public List<String> list() { return List.copyOf(files.keySet()); }
        @Override public Optional<byte[]> readBytes(String name) { return Optional.empty(); }
        @Override public boolean writeBytes(String name, byte[] data) { return false; }
    }
}
