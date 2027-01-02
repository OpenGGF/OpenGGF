package openggf.bossrush;

import com.openggf.mods.scene.host.ModStorageFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestBossRushRecords {
    @TempDir Path saveRoot;
    private final List<BossRushEncounter> route = BossRushEncounter.sonic2();
    private final BossRushEncounter first = route.getFirst();
    private final BossRushSettings defaults = BossRushSettings.defaults();

    @Test
    void freshStoreKeepsIndependentBestsAndOnlyAcceptsImprovements() {
        assertTrue(records().save(defaults, result(true, 200, 30)));
        var reloaded = records().load(defaults, route);
        assertEquals(200, reloaded.total(), "fresh storage reads the saved total");
        assertEquals(30, reloaded.split(first));

        assertTrue(records().save(defaults, result(true, 210, 25)));
        reloaded = records().load(defaults, route);
        assertEquals(200, reloaded.total(), "a worse total cannot replace the record");
        assertEquals(25, reloaded.split(first), "a faster split can improve independently");

        assertTrue(records().save(defaults, result(true, 190, 27)));
        var different = new BossRushSettings(4, defaults.lives(), defaults.lifeLoss(), defaults.character());
        assertEquals(BossRushRecords.NO_BEST, records().load(different, route).total());
        assertTrue(records().save(different, result(true, 185, 20)));
        assertEquals(185, records().load(different, route).total());
        assertEquals(20, records().load(different, route).split(first));
        assertEquals(190, records().load(defaults, route).total());
        assertEquals(25, records().load(defaults, route).split(first));
    }

    @Test
    void finalCarryKeepsDistinctRecordsAtTheStorageNameLimit() {
        var choices = java.util.Arrays.stream(BossRushSettings.Carry.values())
                .map(carry -> new BossRushSettings(50, 99, BossRushSettings.LifeLoss.RESTART_RUN,
                        defaults.character(), BossRushSettings.RestStopSupplies.RESTOCK, carry)).toList();
        for (int i = 0; i < choices.size(); i++) {
            assertTrue(records().save(choices.get(i), result(true, 300 + i, 60 + i)));
        }
        for (int i = 0; i < choices.size(); i++) {
            var saved = records().load(choices.get(i), route);
            assertEquals(300 + i, saved.total());
            assertEquals(60 + i, saved.split(first));
        }
    }

    @Test
    void pitStopCadencesKeepDistinctRecordsAtTheStorageNameLimit() {
        var knucklesRoute = BossRushSonic3k.route(BossRushSettings.Character.KNUCKLES);
        var bigArm = knucklesRoute.stream().filter(e -> e.id().equals("BIGARM")).findFirst().orElseThrow();
        var choices = java.util.Arrays.stream(BossRushSettings.PitStops.values())
                .map(pitStops -> new BossRushSettings(50, 99, BossRushSettings.LifeLoss.RESTART_RUN,
                        BossRushSettings.Character.KNUCKLES, BossRushSettings.RestStopSupplies.RESTOCK,
                        BossRushSettings.Carry.SHIELD, BossRushGames.SONIC_3K, pitStops))
                .toList();
        assertEquals(choices.size(), choices.stream().map(BossRushSettings::fingerprint).distinct().count());
        assertFalse(choices.getFirst().fingerprint().contains("-p"),
                "Every boss preserves the existing unsuffixed key");
        for (int i = 0; i < choices.size(); i++) {
            var entry = new BossRushRun.Result(true,
                    List.of(new BossRushRun.Split(bigArm, 80 + i, 400 + i, null, null)),
                    400 + i, 0, 0, 0, null, Map.of(bigArm, 80 + i));
            assertTrue(records().save(choices.get(i), entry));
        }
        for (int i = 0; i < choices.size(); i++) {
            var saved = records().load(choices.get(i), knucklesRoute);
            assertEquals(400 + i, saved.total());
            assertEquals(80 + i, saved.split(bigArm));
        }

        // With Pit stops Off, Restock and Shared stock do not split records.
        var offRestock = defaults.withPitStops(BossRushSettings.PitStops.OFF);
        var offShared = new BossRushSettings(defaults.rings(), defaults.lives(), defaults.lifeLoss(),
                defaults.character(), BossRushSettings.RestStopSupplies.SHARED_STOCK)
                .withPitStops(BossRushSettings.PitStops.OFF);
        assertEquals(offRestock.fingerprint(), offShared.fingerprint());
        assertTrue(records().save(offRestock, result(true, 250, 40)));
        assertEquals(250, records().load(offShared, route).total());
    }

    @Test
    void setupOffersEveryPlayableSubsetInCartridgeOrder() {
        var installed = List.of("s3k", "s2", "s1", "other", "s1");
        var choices = BossRushGames.available(installed);
        assertTrue(BossRushGames.available(List.of("other")).isEmpty());
        assertEquals(7, choices.size());
        assertEquals(List.of(49, 18, 38, 42, 7, 11, 31),
                choices.stream().map(defaults::withGames).map(setup -> setup.route().size()).toList());
        for (var scope : choices) {
            var route = defaults.withGames(scope).route();
            var present = route.stream().map(BossRushEncounter::gameId).distinct().toList();
            assertEquals(List.of("s1", "s2", "s3k").stream().filter(present::contains).toList(), present);
            assertEquals(scope, BossRushGames.available(present).getFirst());
            assertEquals((1 << present.size()) - 1, BossRushGames.available(present).size());
            assertEquals(route.size(), route.stream().map(BossRushEncounter::id).distinct().count());
            for (int i = 1; i < route.size(); i++) {
                var first = route.get(i - 1);
                var next = route.get(i);
                if (next.linked()) {
                    assertEquals(first.gameId(), next.gameId());
                    assertEquals(first.zone(), next.zone());
                } else {
                    assertNotNull(first.departure(), first.id() + " needs an exit to " + next.id());
                }
            }
        }
    }

    @Test
    void changingGamesKeepsACompatibleRunnerAndRebuildsTheirRoute() {
        assertThrows(IllegalArgumentException.class, () -> BossRushTestDriver.menu(List.of("s1", "s2"), "tails"));
        var knuckles = new BossRushSettings(3, 3, defaults.lifeLoss(), BossRushSettings.Character.KNUCKLES,
                defaults.restStopSupplies(), defaults.finalCarry(), BossRushGames.SONIC_3K);
        assertEquals("SUPER", knuckles.route().getLast().id());
        assertEquals(BossRushSettings.Character.SONIC, knuckles.withGames(BossRushGames.LAST_TWO).character());
        var tails = new BossRushSettings(3, 3, defaults.lifeLoss(), BossRushSettings.Character.TAILS);
        assertEquals("CHASE", tails.withGames(BossRushGames.LAST_TWO).route().getLast().id());
        assertEquals(BossRushSettings.Character.SONIC, tails.withGames(BossRushGames.ALL).character());
    }

    @Test
    void theSameEncounterHasIndependentBestsForEachSetOfCartridges() {
        var choices = BossRushGames.available(List.of("s1", "s2", "s3k"));
        int stamp = 100;
        for (var scope : choices) {
            for (var runner : scope.characters()) {
                var setup = new BossRushSettings(50, 99, BossRushSettings.LifeLoss.RESTART_RUN, runner,
                        BossRushSettings.RestStopSupplies.RESTOCK, BossRushSettings.Carry.SHIELD, scope);
                assertEquals(BossRushRecords.NO_BEST, records().load(setup, setup.route()).total());
                var times = new java.util.HashMap<BossRushEncounter, Integer>();
                var splits = new java.util.ArrayList<BossRushRun.Split>();
                int total = 0;
                for (var encounter : setup.route()) {
                    times.put(encounter, ++stamp);
                    total += stamp;
                    splits.add(new BossRushRun.Split(encounter, stamp, total, null, null));
                }
                var complete = new BossRushRun.Result(true, splits, total, 0, 0, 0, null, times);
                assertTrue(records().save(setup, complete));
                var loaded = records().load(setup, setup.route());
                assertEquals(total, loaded.total());
                assertEquals(times, loaded.splits());
                var pages = java.util.stream.IntStream.range(0, BossRushPresentation.resultPages(complete))
                        .mapToObj(i -> BossRushPresentation.resultSplits(complete, i)).flatMap(List::stream).toList();
                assertEquals(splits, pages);
            }
        }
    }

    @Test
    void hardTimesAreSeparateForEveryPresetRunnerAndOrderedCustomRoute() {
        var seen = new java.util.HashSet<String>();
        for (var scope : BossRushGames.values()) {
            for (var runner : scope.characters()) {
                var ordinary = new BossRushSettings(0, 3, defaults.lifeLoss(), runner,
                        defaults.restStopSupplies(), BossRushSettings.Carry.NONE, scope, BossRushSettings.PitStops.OFF);
                var hard = ordinary.hardMode();
                assertTrue(seen.add(hard.fingerprint()));
                assertTrue(seen.add(hard.withCustomRoute(hard.route()).fingerprint()));
                assertNotEquals(ordinary.fingerprint(), hard.fingerprint());
                assertTrue(hard.route().getFirst().spec(runner, hard.hard()).policy().hardBosses());
            }
        }
        assertEquals(22, seen.size());
        var store = ModStorageFactory.forOwner(saveRoot, "boss-rush");
        assertTrue(store.write("best-trial-ehz-hard-v1-total.txt", "123"));
        var normal = defaults.withCustomRoute(List.of(first));
        var hard = normal.hardMode();
        assertTrue(records().save(normal, result(true, 75, 75)));
        assertEquals(BossRushRecords.NO_BEST, records().load(hard, hard.route()).total());
        assertTrue(records().save(hard, result(true, 92, 92)));
        assertEquals(92, records().load(hard, hard.route()).split(first));
        assertEquals(75, records().load(normal, normal.route()).total());
        assertEquals("123", store.read("best-trial-ehz-hard-v1-total.txt").orElseThrow());
        var two = hard.withCustomRoute(route.subList(0, 2));
        assertNotEquals(two.fingerprint(), two.withCustomRoute(two.route().reversed()).fingerprint());
        assertEquals(hard.fingerprint(), hard.withPitStops(BossRushSettings.PitStops.EVERY_BOSS).fingerprint());
        assertEquals(BossRushSettings.PitStops.OFF, hard.withPitStops(BossRushSettings.PitStops.EVERY_BOSS).pitStops());
    }

    @Test
    void sharedStockHasItsOwnPersonalBests() {
        var shared = new BossRushSettings(defaults.rings(), defaults.lives(), defaults.lifeLoss(), defaults.character(),
                BossRushSettings.RestStopSupplies.SHARED_STOCK);
        assertNotEquals(defaults.fingerprint(), shared.fingerprint());
        assertTrue(records().save(defaults, result(true, 200, 30)));
        assertEquals(BossRushRecords.NO_BEST, records().load(shared, route).total());
        assertTrue(records().save(shared, result(true, 190, 25)));
        assertEquals(190, records().load(shared, route).total());
        assertEquals(200, records().load(defaults, route).total());
    }

    @Test
    void gameOverStoresClearedSplitsWithoutPublishingATotal() {
        assertTrue(records().save(defaults, result(false, 120, 15)));
        var reloaded = records().load(defaults, route);
        assertEquals(BossRushRecords.NO_BEST, reloaded.total());
        assertEquals(15, reloaded.split(first));
    }

    @Test
    void aLongerRunKeepsTheEightFightRecordAndShowsEverySplit() {
        var store = ModStorageFactory.forOwner(saveRoot, "boss-rush");
        String old = "best-s2-sonic-3-3-retry_boss-restock-total.txt";
        assertTrue(store.write(old, "720"));
        assertEquals(BossRushRecords.NO_BEST, records().load(defaults, route).total());

        var splits = route.stream().map(fight -> new BossRushRun.Split(fight, 120, 0, null, null)).toList();
        var complete = new BossRushRun.Result(true, splits, 1320, 0, 0, 3, null, Map.of());
        assertEquals(2, BossRushPresentation.resultPages(complete));
        assertEquals(splits.subList(0, 6), BossRushPresentation.resultSplits(complete, 0));
        assertEquals(splits.subList(6, 11), BossRushPresentation.resultSplits(complete, 1));
        assertTrue(records().save(defaults, complete));
        assertEquals(1320, records().load(defaults, route).total());
        assertEquals("720", store.read(old).orElseThrow());
        assertEquals(1, BossRushPresentation.resultPages(
                new BossRushRun.Result(false, List.of(), 0, 1, 0, 0, null, Map.of())));
    }

    @Test
    void comparesOnlyMatchingCompletedSplits() {
        var second = route.get(1);
        var bests = new BossRushRecords.Bests(300, Map.of(first, 120, second, 60));
        var completed = new BossRushRun.Split(first, 114, 126, -6L, bests.prefixDelta(List.of(), first, 126));
        assertEquals(-6L, completed.splitDelta());
        assertEquals(6L, completed.totalDelta());
        assertEquals(12L, bests.prefixDelta(List.of(completed), second, 192));
        assertNull(new BossRushRecords.Bests(300, Map.of(second, 60))
                .prefixDelta(List.of(completed), second, 192));
    }

    private BossRushRecords records() {
        return new BossRushRecords(ModStorageFactory.forOwner(saveRoot, "boss-rush"));
    }

    private BossRushRun.Result result(boolean cleared, int total, int split) {
        return new BossRushRun.Result(cleared, List.of(new BossRushRun.Split(first, split, total, null, null)), total,
                cleared ? 0 : 1, 0, 0, null, Map.of(first, split));
    }
}
