package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance;
import com.openggf.game.sonic2.objects.EggPrisonObjectInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.game.sonic2.resources.Sonic2PlcService;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestHostedRunBossEncounters {
    private final SonicConfigurationService configuration = SonicConfigurationService.getInstance();
    private boolean hadSidekickOverride;
    private Object previousSidekick;

    @BeforeEach
    void useTheStockSoloRunTeam() {
        var key = SonicConfiguration.SIDEKICK_CHARACTER_CODE;
        hadSidekickOverride = configuration.hasSessionOverride(key);
        previousSidekick = configuration.getConfigValue(key);
        configuration.setSessionOverride(key, "");
    }

    @AfterEach
    void restoreTheTeamPreference() {
        var key = SonicConfiguration.SIDEKICK_CHARACTER_CODE;
        if (hadSidekickOverride) {
            configuration.setSessionOverride(key, previousSidekick);
        } else {
            configuration.clearSessionOverride(key);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void emeraldHillReportsTheLockAndKillingHitBeforeEscapeAndPrison() {
        try (var run = new Run("s2", 0, 1, 0x2980, 0x41C)) {
            run.ready();
            run.placeAtCamera(0x28EF, 0x388);
            assertFalse(run.step().bossArenaActive());
            run.placeAtCamera(0x28F0, 0x388);
            var lock = run.step();
            assertEquals(0x28F0, run.fixture.camera().getMinX());
            assertEquals(0x2940, run.fixture.camera().getMaxX());
            assertTrue(lock.bossArenaActive());
            assertFalse(lock.bossDefeated());
            assertNull(activeObject(Sonic2EHZBossInstance.class), "the arena flag precedes the delayed spawn");

            run.stepUntil(() -> activeObject(Sonic2EHZBossInstance.class) != null, 100);
            var boss = activeObject(Sonic2EHZBossInstance.class);
            run.stepUntil(() -> boss.getState().routineSecondary == 4, 420);
            var state = GameServices.gameState();
            var beforeHit = state.capture();
            var hit = run.finalHit(boss);
            assertTrue(hit.bossArenaActive());
            assertTrue(hit.bossDefeated());
            assertFalse(hit.actComplete());
            assertFalse(state.isBossDefeatedFlag(), "the native escape flag is still clear");
            assertNull(activeObject(EggPrisonObjectInstance.class), "the prison is still ahead of the player");
            var afterHit = state.capture();
            state.restore(beforeHit);
            assertFalse(state.isBossDefeatConfirmedThisStep(), "rewind drops the step observation");
            state.restore(afterHit);

            var followingStep = run.step();
            assertEquals(hit.ordinal() + 1, followingStep.ordinal());
            assertTrue(followingStep.bossArenaActive());
            assertFalse(followingStep.bossDefeated());
            run.stepUntil(state::isBossDefeatedFlag, 240);
            assertFalse(run.last.bossDefeated());
            assertTrue(run.last.bossArenaActive());
            assertFalse(run.last.actComplete());
            run.stepUntil(() -> activeObject(EggPrisonObjectInstance.class) != null, 360, true);
            assertTrue(run.last.bossArenaActive());
            assertFalse(run.last.bossDefeated());

            GameServices.level().respawnPlayer();
            run.ready();
            assertFalse(run.step().bossArenaActive(), "a level load clears the Sonic 2 boss ID");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void aquaticRuinConfirmsTheFinalTouchInItsOwnObjectUpdate() {
        try (var run = new Run("s2", 2, 1, 0x28B0, 0x46C)) {
            run.ready();
            // The approach event queues the boss PLC before the final camera lock.
            run.placeAtCamera(0x2810, 0x40C);
            assertTrue(run.step().bossArenaActive());
            var plc = GameServices.module().getGameService(Sonic2PlcService.class);
            run.stepUntil(() -> !plc.isBusy(), 600);
            run.fixture.sprite().setCentreY((short) 0x4BC);
            run.placeAtCamera(0x2A40, 0x400);
            run.stepUntil(() -> activeObject(Sonic2ARZBossInstance.class) != null, 10);
            var boss = activeObject(Sonic2ARZBossInstance.class);
            run.stepUntil(() -> GameServices.gameState().isScreenShakeActive(), 30);
            run.stepUntil(() -> boss.getState().routine == 2, 180);
            var hit = run.step(() -> {
                boss.getState().hitCount = 1;
                boss.onPlayerAttack(run.fixture.sprite(), null);
                assertEquals(0, boss.getState().hitCount);
                assertFalse(boss.getState().defeated);
                assertFalse(GameServices.gameState().isBossDefeatConfirmedThisStep());
            }, false);
            assertTrue(boss.getState().defeated);
            assertTrue(hit.bossArenaActive());
            assertTrue(hit.bossDefeated());
            assertFalse(GameServices.gameState().isBossDefeatedFlag());
            assertFalse(run.step().bossDefeated());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void nativeElementalLoadoutCreatesTheMatchingShieldObject() {
        try (var run = new Run("s3k", 1, 0, 0x60, 0x3A0)) {
            run.ready();
            var player = run.fixture.sprite();
            run.handle.setPlayerLoadout(50, ShieldType.BUBBLE);
            assertEquals(50, run.handle.playerRings());
            assertEquals(ShieldType.BUBBLE, run.handle.playerShield());
            var shield = player.getShieldObject();
            assertNotNull(shield);
            assertTrue(shield.isShieldFor(player, ShieldType.BUBBLE));
            run.handle.setPlayerLoadout(10, ShieldType.LIGHTNING);
            assertTrue(shield.isDestroyed());
            assertTrue(player.getShieldObject().isShieldFor(player, ShieldType.LIGHTNING));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillReportsTheBaseBossKillingHit() {
        try (var run = new Run("s1", 0, 2, 0x2A00, 0x380)) {
            run.ready();
            run.placeAtCamera(0x2960, 0x300);
            run.stepUntil(() -> activeObject(Sonic1GHZBossInstance.class) != null, 10);
            var boss = activeObject(Sonic1GHZBossInstance.class);
            assertTrue(run.last.bossArenaActive());
            assertFalse(run.last.bossDefeated());
            assertTrue(run.finalHit(boss).bossDefeated());
            assertTrue(boss.getState().defeated);
            assertFalse(run.step().bossDefeated());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void loadoutRoundTripsThroughTheNativeRingAndShieldOwners() {
        try (var run = new Run("s2", 0, 0, 0x60, 0x3A0)) {
            var handle = run.handle;
            assertThrows(IllegalStateException.class, handle::playerRings);
            run.onReady = ready -> handle.setPlayerLoadout(37, ShieldType.BASIC);
            run.ready();
            var player = run.fixture.sprite();
            assertEquals(37, handle.playerRings());
            assertEquals(37, GameServices.level().getLevelGamestate().getRings());
            assertEquals(ShieldType.BASIC, handle.playerShield());
            var shield = player.getShieldObject();
            assertNotNull(shield);
            assertTrue(shield.isShieldFor(player, ShieldType.BASIC));
            assertThrows(IllegalArgumentException.class, () -> handle.setPlayerLoadout(42, ShieldType.FIRE));
            assertEquals(37, handle.playerRings());
            assertEquals(ShieldType.BASIC, handle.playerShield());
            handle.setPlayerLoadout(12, null);
            assertEquals(12, handle.playerRings());
            assertNull(handle.playerShield());
            assertTrue(shield.isDestroyed());
        }
    }

    private static <T> T activeObject(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(type::isInstance).map(type::cast).findFirst().orElse(null);
    }

    private static final class Run implements AutoCloseable {
        private final HeadlessTestFixture fixture;
        private final HostedRunController controller = new HostedRunController(SonicConfigurationService.getInstance());
        private final InputHandler input = new InputHandler();
        private final RunHandle handle;
        private Consumer<RunLevelStart> onReady = ready -> { };
        private RunStep last;

        private Run(String game, int zone, int act, int x, int y) {
            fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act)
                    .startPosition((short) x, (short) y).startPositionIsCentre().build();
            handle = controller.begin(new RunSpec(game, zone, act, "sonic", GameplayRunPolicy.isolatedAct()),
                    new RunHost() {
                        @Override public void onLevelReady(RunLevelStart start) { onReady.accept(start); }
                        @Override public void afterStep(RunStep step) { last = step; }
                    });
        }

        private void ready() {
            controller.onLevelReady(false);
        }

        private void placeAtCamera(int x, int y) {
            fixture.sprite().setCentreX((short) (x + 160));
            fixture.camera().setX((short) x);
            fixture.camera().setY((short) y);
        }

        private RunStep finalHit(AbstractBossInstance boss) {
            return step(() -> {
                // Stage the final native touch callback inside the admitted frame. The ROM-backed
                // boss and level still own the confirmation, defeat phases and camera events.
                boss.getState().hitCount = 1;
                boss.onPlayerAttack(fixture.sprite(), null);
            }, false);
        }

        private RunStep step() {
            return step(() -> { }, false);
        }

        private RunStep step(Runnable touch, boolean right) {
            assertTrue(controller.admitStep(input));
            controller.beforeStep(input);
            touch.run();
            fixture.stepFrame(false, false, false, right, false);
            controller.afterStep();
            return last;
        }

        private void stepUntil(BooleanSupplier done, int limit) {
            stepUntil(done, limit, false);
        }

        private void stepUntil(BooleanSupplier done, int limit, boolean right) {
            for (int i = 0; i < limit && !done.getAsBoolean(); i++) {
                step(() -> { }, right);
            }
            assertTrue(done.getAsBoolean(), "expected native phase within " + limit + " steps");
        }

        @Override public void close() {
            controller.end(RunEndReason.LEFT);
        }
    }
}
