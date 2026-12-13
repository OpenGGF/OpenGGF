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
    void stockCarriesBetweenStopsAndRepeatedTakesIncludeTheLastRing() {
        var fixture = new RunFixture(SHARED_STOCK, BossRushSettings.LifeLoss.RETRY_BOSS);
        fixture.openStop();
        assertEquals(new BossRushRestStop.Stock(10, 3), fixture.run.restStop().stock());
        fixture.take(MonitorContent.BASIC_SHIELD);
        fixture.take(MonitorContent.RINGS);
        assertEquals(6, fixture.handle.playerRings());
        fixture.advance();

        fixture.openStop();
        var later = fixture.run.restStop();
        assertEquals(new BossRushRestStop.Stock(7, 2), later.stock());
        assertEquals(List.of(MonitorContent.RINGS), List.copyOf(fixture.handle.monitors.values()));
        assertFalse(later.shieldAvailable(fixture.handle.playerShield()));
        fixture.take(MonitorContent.RINGS);
        fixture.take(MonitorContent.RINGS);
        assertEquals(1, later.ringGrant());
        fixture.take(MonitorContent.RINGS);
        assertFalse(later.ringsAvailable());
        fixture.take(MonitorContent.RINGS);
        assertEquals(13, fixture.handle.playerRings());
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
        assertEquals(ShieldType.BASIC, handle.playerShield());
        assertEquals(0, stop.stock().shields());
        assertTrue(handle.monitors.isEmpty());
    }

    @Test
    void spentRingContactCannotConsumeAnAvailableShield() {
        var handle = new TestHandle();
        var stop = new BossRushRestStop(SHARED_STOCK, new BossRushRestStop.Stock(1, 1), false,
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
            assertEquals(element, handle.playerShield());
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
        handle.view = new RunHandle.StopView(0, 150, 290, true, null);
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
        assertEquals(new BossRushRestStop.Stock(4, 1), fixture.run.restStop().stock());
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
                ? new BossRushRestStop.Stock(10, 3) : new BossRushRestStop.Stock(7, 2);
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
        assertEquals(6, fixture.handle.playerRings());
        assertFalse(fixture.run.restStop().ringsAvailable());
        fixture.advance();
        fixture.openStop();
        assertEquals(3, fixture.run.restStop().ringGrant());
        assertTrue(fixture.run.restStop().ringsAvailable());
        assertTrue(fixture.run.restStop().shieldAvailable(null));
    }

    private static RunStep step(boolean active, boolean defeated, boolean dead) {
        var player = new PlayerPose(0x3500, 0x400, 0, false, false, 0, false);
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
            this(new BossRushSettings(3, 3, lifeLoss, BossRushSettings.Character.SONIC, supplies), route);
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
            run.onLevelReady(new RunLevelStart(route.get(encounter).spec(settings.character()), "", false, 0, 0,
                    encounter != 0));
        }

        void openStop() {
            run.afterStep(step(true, true, false));
            run.afterStep(step(false, false, false));
            run.admitStep(input);
            assertNotNull(run.restStop());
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
        Map<Integer, MonitorContent> monitors = Map.of();
        void contact(MonitorContent content) { view = new StopView(0, 150, 100, false, content); }
        void land() { view = new StopView(0, 150, 100, true, null); }
        @Override public void startLinkedApproach() { }
        @Override public void openLinkedStop(int x, int row) { land(); }
        @Override public void openRunwayStop() { land(); }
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
        @Override public Viewport viewport() { return new Viewport(0x3300, 0x380, 320, 224); }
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
