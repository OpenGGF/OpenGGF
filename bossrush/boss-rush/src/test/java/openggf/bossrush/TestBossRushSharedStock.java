package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.ShieldType;
import com.openggf.game.arena.RaceClock;
import com.openggf.game.arena.RaceEventResult;
import com.openggf.game.arena.RaceSignal;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.SceneGameplay;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.PixelCanvas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Map;

import static com.openggf.control.InputActionMasks.ACTION_A;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_UP;
import static openggf.bossrush.BossRushSettings.RestStopSupplies.RESTOCK;
import static openggf.bossrush.BossRushSettings.RestStopSupplies.SHARED_STOCK;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestBossRushSharedStock {
    @Test
    void stockCarriesBetweenStopsAndRepeatedTakesIncludeTheLastRing() {
        var fixture = new RunFixture(SHARED_STOCK, BossRushSettings.LifeLoss.RETRY_BOSS);
        fixture.openStop();
        assertEquals(new BossRushRestStop.Stock(10, 3), fixture.run.restStop().stock());
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
        assertEquals(6, fixture.handle.playerRings());
        fixture.advance();

        fixture.openStop();
        var later = fixture.run.restStop();
        assertEquals(new BossRushRestStop.Stock(7, 2), later.stock());
        assertEquals(BossRushRestStop.Choice.CONTINUE, later.selected());
        assertFalse(later.shieldAvailable(fixture.handle.playerShield()));
        fixture.press(INPUT_UP, 0);
        fixture.press(0, ACTION_A);
        fixture.press(0, ACTION_A);
        assertEquals(1, later.ringGrant());
        fixture.press(0, ACTION_A);
        assertFalse(later.ringsAvailable());
        fixture.press(0, ACTION_A);
        assertEquals(13, fixture.handle.playerRings());
        assertEquals(new BossRushRestStop.Stock(0, 2), later.stock());
    }

    @Test
    void shieldTakeRechecksTheCarriedShieldAndConsumesTheLastOne() {
        var handle = new TestHandle();
        var stop = new BossRushRestStop(SHARED_STOCK, 1, new BossRushRestStop.Stock(0, 1));
        stop.update(LogicalInputSnapshot.neutral(), handle);
        stop.update(input(INPUT_DOWN, 0), handle);
        handle.setPlayerLoadout(0, ShieldType.BASIC);
        stop.update(input(0, ACTION_A), handle);
        assertEquals(1, stop.stock().shields());
        assertEquals(ShieldType.BASIC, handle.playerShield());

        handle.setPlayerLoadout(0, null);
        stop.update(LogicalInputSnapshot.neutral(), handle);
        stop.update(input(0, ACTION_A), handle);
        assertEquals(ShieldType.BASIC, handle.playerShield());
        assertEquals(0, stop.stock().shields());
        assertFalse(stop.shieldAvailable(null));
    }

    @Test
    void elementalChoiceConsumesOneSharedShieldAndHandsNavigationBackToSplits() {
        var route = BossRushEncounter.sonic2();
        var next = route.getLast();
        var splits = List.of(new BossRushRun.Split(route.getFirst(), 60, 60, null, null),
                new BossRushRun.Split(next, 9200, 9260, 630L, -945L));
        var handle = new TestHandle();
        var stop = new BossRushRestStop(SHARED_STOCK, splits.size(), BossRushRestStop.Stock.full(), true);
        stop.update(LogicalInputSnapshot.neutral(), handle);
        stop.update(input(INPUT_DOWN, 0), handle);
        assertEquals(ShieldType.FIRE, stop.offeredShield());
        stop.update(input(INPUT_LEFT, 0), handle);
        assertEquals(ShieldType.BUBBLE, stop.offeredShield());
        stop.update(input(INPUT_RIGHT, 0), handle);
        stop.update(LogicalInputSnapshot.neutral(), handle);
        stop.update(input(INPUT_RIGHT, 0), handle);
        assertEquals(ShieldType.LIGHTNING, stop.offeredShield());
        assertEquals(1, stop.splitIndex());
        BossRushPresentation.drawRestStop(new RestCardCanvas(), stop, next, splits, 0, null, 96);
        assertTrue(stop.update(input(0, ACTION_A), handle));
        assertEquals(ShieldType.LIGHTNING, handle.playerShield());
        assertEquals(2, stop.stock().shields());
        BossRushPresentation.drawRestStop(new RestCardCanvas(), stop, next, splits, 0, handle.playerShield(), 172);
        stop.update(input(INPUT_LEFT, 0), handle);
        assertEquals(0, stop.splitIndex());
        stop.update(input(0, ACTION_A), handle);
        assertEquals(2, stop.stock().shields(), "an equipped shield cannot be replaced at the card");
    }

    @Test
    void emptyStockDrawsBothSupplyChoicesGreyAndSkipsThemInNavigation() {
        var route = BossRushEncounter.sonic2();
        var handle = new TestHandle();
        var stop = new BossRushRestStop(SHARED_STOCK, 1, new BossRushRestStop.Stock(0, 0));
        stop.update(LogicalInputSnapshot.neutral(), handle);
        stop.update(input(INPUT_DOWN, 0), handle);
        assertEquals(BossRushRestStop.Choice.CONTINUE, stop.selected());

        var canvas = new RestCardCanvas();
        BossRushPresentation.drawRestStop(canvas, stop, route.get(1),
                List.of(new BossRushRun.Split(route.getFirst(), 60, 60, null, null)), 0, null, 96);
        assertEquals(inkArea("Shield") + inkArea("Rings"), canvas.dimmedPixels,
                "both unavailable labels are still drawn in the disabled colour");
    }

    @ParameterizedTest
    @EnumSource(BossRushSettings.LifeLoss.class)
    void deathRestoresArrivalStockOrTheFullPool(BossRushSettings.LifeLoss lifeLoss) {
        var fixture = new RunFixture(SHARED_STOCK, lifeLoss);
        fixture.openStop();
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
        fixture.advance();

        fixture.openStop();
        fixture.handle.setPlayerLoadout(6, null);
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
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
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
        fixture.handle.setPlayerLoadout(3, null);
        fixture.press(0, ACTION_A);
        assertNull(fixture.handle.playerShield(), "each stop offers only one shield");
        fixture.press(INPUT_DOWN, 0);
        fixture.press(0, ACTION_A);
        fixture.press(0, ACTION_A);
        assertEquals(6, fixture.handle.playerRings());
        assertFalse(fixture.run.restStop().ringsAvailable());
        fixture.advance();
        fixture.openStop();
        assertEquals(3, fixture.run.restStop().ringGrant());
        assertTrue(fixture.run.restStop().ringsAvailable());
        assertTrue(fixture.run.restStop().shieldAvailable(null));
    }

    private static LogicalInputSnapshot input(int direction, int action) {
        return LogicalInputSnapshot.ofPlayers(PlayerInputState.of(direction, direction, action, action, false, false),
                PlayerInputState.neutral());
    }

    private static RunStep step(boolean active, boolean defeated, boolean dead) {
        var player = new PlayerPose(0x3500, 0x400, 0, false, false, 0, false);
        return new RunStep(0, 0, false, player, false, -1, false,
                RaceClock.ACT, RaceSignal.NONE, RaceEventResult.NONE, 0, 0, active, defeated, dead);
    }

    private static int inkArea(String text) {
        int[] count = {0};
        NameFont.glyphs(text, 0, 0, (x, y, width, height) -> count[0] += width * height);
        return count[0];
    }

    private static final class RestCardCanvas implements PixelCanvas {
        int dimmedPixels;

        @Override public int width() { return 320; }
        @Override public int height() { return 224; }

        @Override
        public void fill(int x, int y, int width, int height, int colour) {
            assertTrue(x >= 0 && x + width <= width());
            assertTrue(y >= 0 && y + height <= height());
            if (colour == MenuTheme.DIM) dimmedPixels += width * height;
        }
    }

    private static final class RunFixture {
        final List<BossRushEncounter> route = BossRushEncounter.sonic2().subList(0, 3);
        final SceneGameplay launcher = mock(SceneGameplay.class);
        final TestHandle handle = new TestHandle();
        final BossRushSettings settings;
        final BossRushRun run;

        RunFixture(BossRushSettings.RestStopSupplies supplies, BossRushSettings.LifeLoss lifeLoss) {
            settings = new BossRushSettings(3, 3, lifeLoss, BossRushSettings.Character.SONIC, supplies);
            run = new BossRushRun(settings, route, new BossRushRecords.Bests(BossRushRecords.NO_BEST, Map.of()));
            when(launcher.launchBehind(any(), same(run))).thenReturn(handle);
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
            run.admitStep(null);
            assertNotNull(run.restStop());
            run.updateRestStop(LogicalInputSnapshot.neutral());
        }

        void press(int direction, int action) {
            run.updateRestStop(input(direction, action));
            run.updateRestStop(LogicalInputSnapshot.neutral());
        }

        void advance() {
            press(INPUT_DOWN, 0);
            assertEquals(BossRushRestStop.Choice.CONTINUE, run.restStop().selected());
            press(0, ACTION_A);
            run.afterStep(step(false, false, false));
            assertNull(run.restStop());
        }
    }

    private static final class TestHandle implements RunHandle {
        private int rings;
        private ShieldType shield;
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
