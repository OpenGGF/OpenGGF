package com.openggf.game.sonic3k.bonusstage.slots;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.BonusStageType;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelGamestate;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kBonusStageCoordinator;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS3kSlotContinue {
    @AfterEach
    void reset() {
        SessionManager.clear();
        GameServices.configuration().clearSessionOverrides();
    }

    @ParameterizedTest
    @CsvSource({
            // rings, initial flags, cage payout, final flags, lives gained, Continues gained
            "48,  0, 0, 0, 0, 0",
            "49,  0, 0, 1, 0, 1",
            "49,  0, 1, 1, 0, 1",
            "156, 2, 2, 3, 0, 1",
            "156, 3, 0, 3, 0, 0",
            "99,  1, 0, 3, 1, 0",
            "199, 2, 0, 7, 1, 1"
    })
    void layoutRingChecksTheUpdatedBank(int rings, int entryFlags, int payout,
                                         int flags, int lives, int continues) {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var mode = TestEnvironment.activeGameplayMode();
        GameServices.configuration().setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "tails");
        var player = new Tails("tails", (short) 0x460, (short) 0x360);
        GameServices.sprites().addSprite(player);
        GameServices.camera().setFocusedSprite(player);
        var state = new LevelGamestate();
        GameServices.level().resetLevelGamestate(state);
        state.setRings(rings);
        state.setRingExtraLifeFlags(entryFlags);
        var game = GameServices.gameState();
        int beforeLives = game.getLives();
        int beforeContinues = game.getContinues();
        var provider = new Sonic3kBonusStageCoordinator();
        mode.setActiveBonusStageProvider(provider);
        provider.onEnter(BonusStageType.SLOT_MACHINE, null);
        var runtime = new S3kSlotBonusStageRuntime(S3kSlotRomTestData.resources());
        runtime.bootstrap();

        // Cage children use GiveRing alone, including on the 50th ring.
        for (int i = 0; i < payout; i++) runtime.queueRingReward();
        for (int frame = 0; frame < 60 && state.getRings() < rings + payout; frame++) {
            runtime.update(frame);
        }
        assertBank(rings + payout, entryFlags, beforeLives, beforeContinues);
        placeRing(runtime);
        runtime.runPreMovePlayerInteractionsForTest();
        assertBank(rings + payout + 1, flags, beforeLives + lives, beforeContinues + continues);
        assertEquals(0, provider.getRewards().lives(), "return must not pay a second reward");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void bonusRoundTripAndRewindCarryTheContinueBit() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "knuckles", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 8, 0, settings);
            for (int i = 0; i < 60; i++) session.step(null);
            var game = GameServices.gameState();
            int lives = game.getLives();
            NativeGameStateOps.restoreContinues(game, 0xff);
            var origin = GameServices.level().getLevelGamestate();
            origin.setRings(49);
            origin.setRingExtraLifeFlags(2);
            var provider = enterSlots(session, 2);
            var runtime = provider.activeSlotRuntime();
            assertBank(49, 2, lives, 0xff);
            placeRing(runtime);
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var before = registry.capture();
            runtime.runPreMovePlayerInteractionsForTest();
            assertBank(50, 3, lives, 0);
            registry.restore(before);
            assertBank(49, 2, lives, 0xff);
            runtime.runPreMovePlayerInteractionsForTest();
            assertBank(50, 3, lives, 0);
            provider.requestExit();
            awaitMode(session, GameMode.LEVEL);
            assertEquals(8, GameServices.level().getCurrentZone());
            assertBank(50, 3, lives, 0);
            var checkpoint = assertInstanceOf(CheckpointState.class, GameServices.level().getCheckpointState());
            assertEquals(50, checkpoint.getSavedRings());
            assertEquals(3, checkpoint.getSavedRingExtraLifeFlags());

            // A new Slot runtime must honour the bit returned from the first visit.
            var next = enterSlots(session, 3).activeSlotRuntime();
            placeRing(next);
            next.runPreMovePlayerInteractionsForTest();
            assertBank(51, 3, lives, 0);
        }
    }

    private static Sonic3kBonusStageCoordinator enterSlots(GameplayCaptureSession session, int flags) {
        GameServices.level().requestBonusStageEntry(BonusStageType.SLOT_MACHINE);
        awaitMode(session, GameMode.BONUS_STAGE);
        var provider = assertInstanceOf(Sonic3kBonusStageCoordinator.class, GameServices.bonusStage());
        assertNotNull(provider.activeSlotRuntime());
        assertEquals(flags, provider.getSavedState().savedExtraLifeFlags(), "entry snapshot");
        return provider;
    }

    private static void awaitMode(GameplayCaptureSession session, GameMode mode) {
        for (int i = 0; i < 800; i++) {
            session.step(null);
            var fade = SessionManager.getCurrentGameplayMode().getFadeManager();
            if (session.loop().getCurrentGameMode() == mode && !fade.isActive() && !fade.hasPendingCompletion()) return;
        }
        throw new AssertionError("did not reach " + mode);
    }

    private static void assertBank(int rings, int flags, int lives, int continues) {
        var level = GameServices.level().getLevelGamestate();
        assertEquals(rings, level.getRings());
        assertEquals(flags, level.getRingExtraLifeFlags());
        assertEquals(lives, GameServices.gameState().getLives());
        assertEquals(continues, GameServices.gameState().getContinues());
    }

    private static void placeRing(S3kSlotBonusStageRuntime runtime) {
        var player = runtime.slotPlayerRuntimeForTest();
        var buffers = runtime.renderBuffersForTest();
        int column = (player.groundProjectedOriginX() + S3kSlotCollisionSystem.RING_X_OFFSET)
                / S3kSlotCollisionSystem.CELL_SIZE;
        int row = (player.groundProjectedOriginY() + S3kSlotCollisionSystem.RING_Y_OFFSET)
                / S3kSlotCollisionSystem.CELL_SIZE;
        int compact = buffers.expandedToCompactIndex(row, column);
        assertTrue(compact >= 0);
        buffers.layout()[compact] = 8;
        buffers.expandedLayout()[buffers.compactToExpandedIndex(compact)] = 8;
        runtime.stageStateForTest().clearCollision();
    }
}
