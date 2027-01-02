package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.mods.run.RunInput;
import com.openggf.game.ShieldType;
import com.openggf.game.arena.RaceClock;
import com.openggf.game.arena.RaceEventResult;
import com.openggf.game.arena.RaceSignal;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneGameplay;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static openggf.bossrush.BossRushSettings.PitStops.EVERY_2ND;
import static openggf.bossrush.BossRushSettings.PitStops.EVERY_3RD;
import static openggf.bossrush.BossRushSettings.PitStops.EVERY_BOSS;
import static openggf.bossrush.BossRushSettings.PitStops.OFF;
import static openggf.bossrush.BossRushSettings.RestStopSupplies.RESTOCK;
import static openggf.bossrush.BossRushSettings.RestStopSupplies.SHARED_STOCK;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TestBossRushSharedStock {
    @Test
    void oneNativeRingBoxExhaustsTheSharedTenRings() {
        var fixture = new RunFixture(SHARED_STOCK, BossRushSettings.LifeLoss.RETRY_BOSS);
        fixture.openStop();
        assertEquals(new BossRushRestStop.Stock(10, 3), fixture.run.restStop().stock());
        fixture.take(MonitorContent.BASIC_SHIELD);
        fixture.take(MonitorContent.RINGS);
        assertEquals(3, fixture.handle.playerRings(), "the host cannot grant monitor contents");
        fixture.advance();

        fixture.openStop();
        var later = fixture.run.restStop();
        assertEquals(new BossRushRestStop.Stock(0, 2), later.stock());
        assertFalse(fixture.handle.monitors.containsValue(MonitorContent.RINGS));
        assertFalse(later.ringsAvailable());
        fixture.take(MonitorContent.RINGS);
        assertEquals(3, fixture.handle.playerRings());
        assertEquals(new BossRushRestStop.Stock(0, 2), later.stock());
    }

    @Test
    void launchDeclaresOnlyTheCartridgesInTheActualRoute() {
        var route = List.of(BossRushEncounter.sonic1().getFirst(), BossRushEncounter.sonic1().getLast(),
                BossRushEncounter.sonic2().getFirst());
        var run = new BossRushRun(BossRushSettings.defaults(), route,
                new BossRushRecords.Bests(BossRushRecords.NO_BEST, Map.of()));
        assertEquals(List.of(route.getFirst().target(), route.getLast().target()), run.routeEntries());
    }

    @Test
    void shieldTakeRechecksTheCarriedShieldAndConsumesTheLastOne() {
        var handle = new TestHandle();
        var stop = new BossRushRestStop(SHARED_STOCK, new BossRushRestStop.Stock(0, 1), false,
                BossRushSettings.Carry.ALL);
        stop.stockRoom(handle);
        handle.setPlayerLoadout(0, ShieldType.BASIC);
        handle.contact(MonitorContent.BASIC_SHIELD);
        stop.update(handle, false);
        assertEquals(1, stop.stock().shields());
        assertEquals(ShieldType.BASIC, handle.playerShield());

        handle.setPlayerLoadout(0, null);
        handle.land();
        stop.update(handle, false);
        handle.contact(MonitorContent.BASIC_SHIELD);
        stop.update(handle, false);
        assertNull(handle.playerShield());
        assertEquals(0, stop.stock().shields());
        assertTrue(handle.monitors.isEmpty());
    }

    @Test
    void spentRingContactCannotConsumeAnAvailableShield() {
        var handle = new TestHandle();
        var stop = new BossRushRestStop(SHARED_STOCK, new BossRushRestStop.Stock(10, 1), false,
                BossRushSettings.Carry.ALL);
        stop.stockRoom(handle);
        handle.contact(MonitorContent.RINGS);
        stop.update(handle, false);
        assertEquals(List.of(MonitorContent.BASIC_SHIELD), List.copyOf(handle.monitors.values()));
        assertTrue(stop.update(handle, false), "a repeated contact keeps the stop open");
        assertEquals(new BossRushRestStop.Stock(0, 1), stop.stock());
        assertNull(handle.playerShield());
    }

    @Test
    void elementalContactsSpendOneShieldAndRemoveAllOtherShields() {
        for (var element : List.of(ShieldType.FIRE, ShieldType.LIGHTNING, ShieldType.BUBBLE)) {
            var handle = new TestHandle();
            var stop = new BossRushRestStop(SHARED_STOCK, BossRushRestStop.Stock.full(), true,
                    BossRushSettings.Carry.ALL);
            stop.stockRoom(handle);
            assertEquals(4, handle.monitors.size());
            var monitor = MonitorContent.valueOf(element.name() + "_SHIELD");
            assertTrue(handle.monitors.containsValue(monitor));
            handle.contact(monitor);
            stop.update(handle, false);
            assertNull(handle.playerShield(), "the native contents have not paid out");
            assertEquals(2, stop.stock().shields());
            assertEquals(List.of(MonitorContent.RINGS), List.copyOf(handle.monitors.values()));
        }
    }

    @Test
    void depletedStopLeavesTheRightExitOpen() {
        var handle = new TestHandle();
        var stop = new BossRushRestStop(SHARED_STOCK, new BossRushRestStop.Stock(0, 0), false,
                BossRushSettings.Carry.ALL);
        stop.stockRoom(handle);
        assertTrue(handle.monitors.isEmpty());
        handle.view = new RunHandle.StopView(-320, 150, 480, true, null);
        stop.update(handle, false);
        assertTrue(stop.continued());
        assertNull(handle.runwayStop());
    }

    @ParameterizedTest
    @EnumSource(BossRushSettings.LifeLoss.class)
    void deathRestoresArrivalStockOrTheFullPool(BossRushSettings.LifeLoss lifeLoss) {
        var fixture = new RunFixture(SHARED_STOCK, lifeLoss);
        fixture.openStop();
        fixture.take(MonitorContent.BASIC_SHIELD);
        fixture.take(MonitorContent.RINGS);
        fixture.advance();

        fixture.openStop();
        fixture.handle.setPlayerLoadout(6, null);
        fixture.run.admitStep(fixture.input);
        fixture.take(MonitorContent.BASIC_SHIELD);
        fixture.take(MonitorContent.RINGS);
        assertEquals(new BossRushRestStop.Stock(0, 1), fixture.run.restStop().stock());
        fixture.run.afterStep(step(false, false, true));
        assertNull(fixture.run.restStop());
        if (lifeLoss == BossRushSettings.LifeLoss.RESTART_RUN) {
            assertTrue(fixture.handle.left);
            fixture.run.onRunEnded(RunEndReason.LEFT);
            assertTrue(fixture.run.chainFrom(fixture.launcher, RunEndReason.LEFT));
        } else {
            assertTrue(fixture.handle.retried);
        }
        fixture.levelReady(lifeLoss == BossRushSettings.LifeLoss.RESTART_RUN ? 0 : 1);
        fixture.openStop();
        var expected = lifeLoss == BossRushSettings.LifeLoss.RESTART_RUN
                ? new BossRushRestStop.Stock(10, 3) : new BossRushRestStop.Stock(0, 2);
        assertEquals(expected, fixture.run.restStop().stock());
    }

    @Test
    void restockStillOffersEachGrantOnceAtEveryStop() {
        assertEquals(RESTOCK, BossRushSettings.defaults().restStopSupplies());
        var fixture = new RunFixture(RESTOCK, BossRushSettings.LifeLoss.RETRY_BOSS);
        fixture.openStop();
        fixture.take(MonitorContent.BASIC_SHIELD);
        fixture.handle.setPlayerLoadout(3, null);
        fixture.take(MonitorContent.BASIC_SHIELD);
        assertNull(fixture.handle.playerShield(), "each stop offers only one shield");
        fixture.take(MonitorContent.RINGS);
        fixture.take(MonitorContent.RINGS);
        assertEquals(3, fixture.handle.playerRings(), "the host cannot grant monitor contents");
        assertFalse(fixture.run.restStop().ringsAvailable());
        fixture.advance();
        fixture.openStop();
        assertTrue(fixture.run.restStop().ringsAvailable());
        assertTrue(fixture.run.restStop().shieldAvailable(null));
    }

    private static RunStep step(boolean active, boolean defeated, boolean dead) {
        // The simulated runner and camera have crossed even Sandopolis 2's 0x5280 exit.
        var player = new PlayerPose(0x60a0, 0x400, 0, false, false, 0, false);
        return new RunStep(0, 0, false, player, false, -1, false,
                RaceClock.ACT, RaceSignal.NONE, RaceEventResult.NONE, 0, 0, active, defeated, dead);
    }

    @Test
    void simultaneousDeathCannotOpenOrStrandALinkedStop() {
        var pair = BossRushSonic3k.route(BossRushSettings.Character.SONIC).stream()
                .filter(e -> e.id().equals("LBZ2") || e.id().equals("BEAM")).toList();
        var fixture = new RunFixture(SHARED_STOCK, BossRushSettings.LifeLoss.RETRY_BOSS, pair);
        fixture.run.afterStep(step(true, true, true));
        assertTrue(fixture.run.admitStep(fixture.input), "the death sequence must advance");
        assertNull(fixture.run.restStop());
        assertTrue(fixture.run.splits().isEmpty());
        fixture.levelReady(0);
        fixture.run.afterStep(step(true, true, false));
        assertFalse(fixture.run.admitStep(fixture.input), "hold the linked act at its script boundary");
        assertNotNull(fixture.handle.view);
        fixture.handle.closeRunwayStop();
        assertTrue(fixture.run.admitStep(fixture.input), "a retired stop cannot keep the act held");
        fixture.run.afterStep(step(false, false, true));
        assertNull(fixture.run.restStop());
        assertTrue(fixture.run.splits().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void gameOverArtChangesCartridgeOnlyWhenTheRunwayAdvances(boolean advanced) {
        var settings = new BossRushSettings(3, 1, BossRushSettings.LifeLoss.RETRY_BOSS, BossRushSettings.Character.SONIC)
                .withGames(BossRushGames.FIRST_TWO);
        var boundary = List.of(BossRushEncounter.sonic1().getLast(), BossRushEncounter.sonic2().getFirst());
        var fixture = new RunFixture(settings, boundary);
        fixture.openStop();
        fixture.exitStop();
        if (advanced) fixture.run.afterStep(step(false, false, false));
        fixture.run.afterStep(step(false, false, true));
        fixture.run.onRunEnded(RunEndReason.LEFT);

        assertFalse(fixture.run.result().cleared());
        assertEquals(1, fixture.run.result().splits().size());
        var art = mock(SceneArt.class);
        BossRushTally.load(art, fixture.run);
        verify(art).rom(advanced ? "s2" : "s1");
    }

    @Test
    void pitStopsDefaultToEveryThirdBossAndFollowCadenceAndBeforeFinalRules() {
        assertEquals(EVERY_3RD, BossRushSettings.defaults().pitStops());
        var sonic1 = BossRushEncounter.sonic1();
        var sonic2 = BossRushEncounter.sonic2();

        // 1 boss: never put a pit stop after the final boss.
        for (var mode : BossRushSettings.PitStops.values()) {
            assertEquals(List.of(), playRouteAndRecordStopIndices(sonic2.subList(0, 1), mode), "1 boss " + mode);
        }

        // 2 bosses: "before final" and Every boss coincide at index 0 -> at most one stop, never doubled up.
        assertEquals(List.of(0), playRouteAndRecordStopIndices(sonic2.subList(0, 2), EVERY_BOSS));
        assertEquals(List.of(0), playRouteAndRecordStopIndices(sonic2.subList(0, 2), EVERY_2ND));
        assertEquals(List.of(0), playRouteAndRecordStopIndices(sonic2.subList(0, 2), EVERY_3RD));
        assertEquals(List.of(), playRouteAndRecordStopIndices(sonic2.subList(0, 2), OFF));

        // 3 bosses: "before final" and Every 2nd coincide at index 1; Every 3rd places one before final and never after boss 3.
        assertEquals(List.of(0, 1), playRouteAndRecordStopIndices(sonic2.subList(0, 3), EVERY_BOSS));
        assertEquals(List.of(1), playRouteAndRecordStopIndices(sonic2.subList(0, 3), EVERY_2ND));
        assertEquals(List.of(1), playRouteAndRecordStopIndices(sonic2.subList(0, 3), EVERY_3RD));
        assertEquals(List.of(), playRouteAndRecordStopIndices(sonic2.subList(0, 3), OFF));

        // 4 bosses: "before final" and Every 3rd coincide at index 2.
        assertEquals(List.of(0, 1, 2), playRouteAndRecordStopIndices(sonic2.subList(0, 4), EVERY_BOSS));
        assertEquals(List.of(1, 2), playRouteAndRecordStopIndices(sonic2.subList(0, 4), EVERY_2ND));
        assertEquals(List.of(2), playRouteAndRecordStopIndices(sonic2.subList(0, 4), EVERY_3RD));
        assertEquals(List.of(), playRouteAndRecordStopIndices(sonic2.subList(0, 4), OFF));

        // 7 bosses (Sonic 1): index 5 is before Final Zone and coincides with both Every 2nd and Every 3rd.
        assertEquals(List.of(0, 1, 2, 3, 4, 5), playRouteAndRecordStopIndices(sonic1, EVERY_BOSS));
        assertEquals(List.of(1, 3, 5), playRouteAndRecordStopIndices(sonic1, EVERY_2ND));
        assertEquals(List.of(2, 5), playRouteAndRecordStopIndices(sonic1, EVERY_3RD));
        assertEquals(List.of(), playRouteAndRecordStopIndices(sonic1, OFF));

        // 11 bosses (Sonic 2, linked finale DEZ1 -> DEZ2): index 9 is right before Death Egg Robot.
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), playRouteAndRecordStopIndices(sonic2, EVERY_BOSS));
        assertEquals(List.of(1, 3, 5, 7, 9), playRouteAndRecordStopIndices(sonic2, EVERY_2ND));
        assertEquals(List.of(2, 5, 8, 9), playRouteAndRecordStopIndices(sonic2, EVERY_3RD));
        assertEquals(List.of(), playRouteAndRecordStopIndices(sonic2, OFF));
    }

    @Test
    void sharedStockCountsOnlyPitStopsThatActuallyAppear() {
        var route = BossRushEncounter.sonic1(); // 7 bosses: under EVERY_3RD stops appear only after index 2 and index 5.
        var settings = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS,
                BossRushSettings.Character.SONIC, SHARED_STOCK, BossRushSettings.Carry.ALL,
                BossRushGames.SONIC_1, EVERY_3RD);
        var fixture = new RunFixture(settings, route);

        // Bosses 0 and 1 advance directly without opening a stop or changing stock.
        for (int i = 0; i < 2; i++) {
            fixture.advanceDirectly();
            assertEquals(0, fixture.handle.stopsOpened);
        }

        // Boss 2 opens the first pit stop with full shared stock.
        fixture.openStop();
        assertEquals(1, fixture.handle.stopsOpened);
        assertEquals(new BossRushRestStop.Stock(10, 3), fixture.run.restStop().stock());
        fixture.take(MonitorContent.BASIC_SHIELD);
        fixture.advance();

        // Bosses 3 and 4 advance directly without opening a stop; remaining stock carries through.
        for (int i = 3; i < 5; i++) {
            fixture.advanceDirectly();
            assertEquals(1, fixture.handle.stopsOpened);
        }

        // Boss 5 opens the second pit stop (before Final Zone) with the exact remaining shared stock.
        fixture.openStop();
        assertEquals(2, fixture.handle.stopsOpened);
        assertEquals(new BossRushRestStop.Stock(10, 2), fixture.run.restStop().stock());
        fixture.take(MonitorContent.RINGS);
        fixture.advance();

        // Final boss finishes without opening a pit stop.
        fixture.run.afterStep(step(true, false, false));
        fixture.run.afterStep(step(true, false, false));
        fixture.run.afterStep(step(true, true, false));
        assertNotNull(fixture.run.result());
        assertTrue(fixture.run.result().cleared());
        assertEquals(2, fixture.handle.stopsOpened);
        assertEquals(route.stream().map(BossRushEncounter::id).toList(),
                fixture.run.splits().stream().map(s -> s.encounter().id()).toList());
    }

    @Test
    void linkedTransitionWithoutPitStopAdvancesCorridorDirectlyAndPreservesRetryAndSplits() {
        var route = BossRushSonic3k.route(BossRushSettings.Character.SONIC).stream()
                .filter(e -> e.id().equals("LBZ1") || e.id().equals("LBZ2") || e.id().equals("BEAM")).toList();
        var settings = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS,
                BossRushSettings.Character.SONIC, RESTOCK, BossRushSettings.Carry.ALL,
                BossRushGames.SONIC_3K, OFF);
        var fixture = new RunFixture(settings, route);

        // Clear LBZ1 and advance directly to LBZ2 without a pit stop.
        fixture.advanceDirectly();
        assertEquals("LBZ2", fixture.run.currentEncounter().id());
        assertEquals(List.of("LBZ1"), fixture.run.splits().stream().map(s -> s.encounter().id()).toList());

        // Defeat LBZ2 after 2 fight frames.
        fixture.run.afterStep(step(true, false, false));
        fixture.run.afterStep(step(true, false, false));
        fixture.run.afterStep(step(true, true, false));
        assertTrue(fixture.run.startsRunway());
        assertTrue(fixture.run.admitStep(fixture.input), "linked direct join must not hold the act");
        assertEquals(0, fixture.handle.stopsOpened);
        assertNull(fixture.run.restStop());
        assertEquals("BEAM", fixture.run.currentEncounter().id());
        assertEquals(List.of("LBZ1", "LBZ2"), fixture.run.splits().stream().map(s -> s.encounter().id()).toList());

        // Dying during the linked fight retries from the parent encounter (LBZ2) and retains LBZ1's split.
        fixture.run.afterStep(step(true, false, false));
        fixture.run.afterStep(step(true, false, true));
        assertTrue(fixture.handle.retried);
        assertEquals("LBZ2", fixture.run.currentEncounter().id());
        assertEquals(List.of("LBZ1"), fixture.run.splits().stream().map(s -> s.encounter().id()).toList());
        fixture.levelReady(1);

        // Clear both bosses without any pit stop and verify split identities and exact frames.
        fixture.run.afterStep(step(true, false, false));
        fixture.run.afterStep(step(true, false, false));
        fixture.run.afterStep(step(true, true, false));
        assertTrue(fixture.run.admitStep(fixture.input));
        fixture.run.afterStep(step(true, false, false)); // BEAM trigger
        fixture.run.afterStep(step(true, false, false)); // BEAM fight frame 1
        fixture.run.afterStep(step(true, false, false)); // BEAM fight frame 2
        fixture.run.afterStep(step(true, true, false));  // BEAM defeat (frame 3)
        assertNotNull(fixture.run.result());
        assertTrue(fixture.run.result().cleared());
        assertEquals(0, fixture.handle.stopsOpened);
        assertEquals(List.of("LBZ1", "LBZ2", "BEAM"),
                fixture.run.splits().stream().map(s -> s.encounter().id()).toList());
        assertEquals(List.of(1, 2, 3), fixture.run.splits().stream().map(BossRushRun.Split::frames).toList());
    }

    @Test
    void hardHasNoSupplyStopsAndRestoresOnlyFuelAtTheFlightBoundary() {
        var games = BossRushGames.SONIC_3K;
        var all = games.route(BossRushSettings.Character.SONIC);
        var flight = all.getLast();
        var rules = BossRushSettings.defaults().withGames(games).hardMode();
        var fixture = new RunFixture(rules, all);
        for (int i = 1; i < all.size(); i++) {
            fixture.handle.setPlayerLoadout(87, ShieldType.BASIC);
            fixture.advanceDirectly();
            assertEquals(all.get(i), fixture.run.currentEncounter());
            assertEquals(i == all.size() - 1 ? 50 : 0, fixture.handle.rings, all.get(i).id());
            assertNull(fixture.handle.shield);
        }
        assertEquals(0, fixture.handle.stopsOpened);
        assertEquals("DDZ", flight.id());
        var solo = rules.withCustomRoute(List.of(flight));
        var finale = new RunFixture(solo, solo.route());
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertEquals(50, finale.handle.rings);
            finale.handle.setPlayerLoadout(0, null);
            finale.run.afterStep(step(true, false, false));
            finale.run.afterStep(step(true, false, true));
            if (attempt < 3) {
                assertNull(finale.run.result());
                finale.levelReady(0);
            }
        }
        var result = finale.run.result();
        assertTrue(result.hard());
        assertFalse(result.cleared());
        assertEquals(3, result.deaths());
        assertEquals(2, result.retries());
        assertEquals(3, result.totalFrames());
    }

    private static List<Integer> playRouteAndRecordStopIndices(List<BossRushEncounter> route,
                                                               BossRushSettings.PitStops pitStops) {
        var settings = BossRushSettings.defaults().withPitStops(pitStops);
        var fixture = new RunFixture(settings, route);
        var opened = new java.util.ArrayList<Integer>();
        for (int i = 0; i < route.size(); i++) {
            assertEquals(route.get(i).id(), fixture.run.currentEncounter().id());
            // Trigger arena, fight 1 frame, then defeat.
            fixture.run.afterStep(step(true, false, false));
            fixture.run.afterStep(step(true, true, false));
            if (i == route.size() - 1) {
                assertNotNull(fixture.run.result());
                assertTrue(fixture.run.result().cleared());
                assertNull(fixture.run.restStop());
                break;
            }
            if (!fixture.run.startsRunway()) {
                fixture.run.afterStep(step(false, false, false));
            }
            assertTrue(fixture.run.startsRunway());
            int before = fixture.handle.stopsOpened;
            boolean linked = route.get(i + 1).linked();
            boolean admitted = fixture.run.admitStep(fixture.input);
            if (fixture.run.restStop() != null) {
                assertEquals(before + 1, fixture.handle.stopsOpened);
                opened.add(i);
                if (linked) {
                    assertFalse(admitted);
                    fixture.exitStop();
                } else {
                    fixture.advance();
                }
            } else {
                assertEquals(before, fixture.handle.stopsOpened);
                assertNull(fixture.handle.view);
                if (linked) {
                    assertTrue(admitted);
                } else {
                    fixture.run.afterStep(step(false, false, false));
                }
            }
        }
        assertEquals(opened.size(), fixture.handle.stopsOpened, "the before-final stop never doubles up with a cadence stop");
        assertEquals(route.stream().map(BossRushEncounter::id).toList(),
                fixture.run.splits().stream().map(s -> s.encounter().id()).toList());
        assertEquals(route.size(), fixture.run.result().totalFrames());
        return opened;
    }

    private static final class RunFixture {
        final List<BossRushEncounter> route;
        final SceneGameplay launcher = mock(SceneGameplay.class);
        final TestHandle handle = new TestHandle();
        final RunInput input = mock(RunInput.class);
        final BossRushSettings settings;
        final BossRushRun run;

        RunFixture(BossRushSettings.RestStopSupplies supplies, BossRushSettings.LifeLoss lifeLoss) {
            this(supplies, lifeLoss, BossRushEncounter.sonic2().subList(0, 3));
        }

        RunFixture(BossRushSettings.RestStopSupplies supplies, BossRushSettings.LifeLoss lifeLoss,
                   List<BossRushEncounter> route) {
            this(new BossRushSettings(3, 3, lifeLoss, BossRushSettings.Character.SONIC, supplies)
                    .withPitStops(EVERY_BOSS), route);
        }

        RunFixture(BossRushSettings settings, List<BossRushEncounter> route) {
            this.route = route;
            this.settings = settings;
            run = new BossRushRun(settings, route, new BossRushRecords.Bests(BossRushRecords.NO_BEST, Map.of()));
            when(launcher.launch(any(), same(run))).thenReturn(handle);
            when(input.input()).thenReturn(LogicalInputSnapshot.neutral());
            run.launch(launcher);
            levelReady(0);
        }

        void levelReady(int encounter) {
            run.onLevelReady(new RunLevelStart(route.get(encounter).spec(settings.character(), settings.hard()), "", false, 0, 0,
                    encounter != 0));
        }

        void openStop() {
            run.afterStep(step(true, false, false));
            run.afterStep(step(true, true, false));
            if (!run.startsRunway()) run.afterStep(step(false, false, false));
            run.admitStep(input);
            assertNotNull(run.restStop());
        }

        void advanceDirectly() {
            run.afterStep(step(true, false, false));
            run.afterStep(step(true, true, false));
            if (!run.startsRunway()) run.afterStep(step(false, false, false));
            run.admitStep(input);
            assertNull(run.restStop());
            run.afterStep(step(false, false, false));
        }

        void take(MonitorContent hit) {
            handle.contact(hit);
            run.admitStep(input);
            handle.land();
            run.admitStep(input);
        }

        void exitStop() {
            handle.view = new RunHandle.StopView(-320, 150, 480, true, null);
            run.admitStep(input);
            assertNull(handle.runwayStop());
        }

        void advance() {
            exitStop();
            run.afterStep(step(false, false, false));
            assertNull(run.restStop());
        }
    }

    private static final class TestHandle implements RunHandle {
        private int rings;
        private ShieldType shield;
        StopView view;
        int stopsOpened;
        Map<Integer, MonitorContent> monitors = Map.of();
        void contact(MonitorContent content) { view = new StopView(0, 150, 100, false, content); }
        void land() { view = new StopView(0, 150, 100, true, null); }
        @Override public void startLinkedApproach() { }
        @Override public void openLinkedStop(int x, int row) { stopsOpened++; land(); }
        @Override public void openRunwayStop() { stopsOpened++; land(); }
        @Override public void closeRunwayStop() { view = null; }
        @Override public StopView runwayStop() { return view; }
        @Override public void setRunwayMonitors(Map<Integer, MonitorContent> monitors) { this.monitors = monitors; }

        boolean retried;
        boolean left;

        @Override public void setPlayerLoadout(int rings, ShieldType shield) {
            this.rings = rings;
            this.shield = shield;
        }

        @Override public int playerRings() { return rings; }
        @Override public ShieldType playerShield() { return shield; }
        @Override public Viewport viewport() { return new Viewport(0x6000, 0x380, 320, 224); }
        @Override public void extendRunway(Runway runway, int firstColumnX) { }
        @Override public void startRunway(Runway runway) { }
        @Override public boolean encounterReady() { return true; }
        @Override public boolean prepareEncounter(Destination target) { return true; }
        @Override public boolean advanceEncounter(Destination target) { return true; }
        @Override public void retry() { retried = true; }
        @Override public void leave() { left = true; }
        @Override public boolean isActive() { return !left; }
        @Override public void spectate(boolean active, int dx, int dy) { }
    }
}
