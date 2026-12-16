package com.openggf.game.sonic2.specialstage;

import com.openggf.GameLoop;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.Sonic2SpecialStageProvider;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_2)
class TestSonic2SpecialStageEjection {
    private GameLoop loop;
    private Sonic2SpecialStageManager manager;

    // Stage 1, SpecialStage_RingReq_Team (s2.asm:10187-10188) and
    // SpecialStage_RingReq_Alone (s2.asm:10204-10205).
    // Empty cells are gates the player must never reach.
    @ParameterizedTest
    @CsvSource({
            "tails, 39,   ,    , false",
            "tails, 40, 79,    , false",
            "tails, 40, 80, 139, false",
            "tails, 40, 80, 140, true",
            "'',    29,   ,    , false",
            "'',    30, 69,    , false",
            "'',    30, 70, 129, false",
            "'',    30, 70, 130, true"
    })
    void exitsThroughResultsAndAdvancesOnlyForAnEmerald(
            String sidekick, int first, Integer second, Integer emeraldRings, boolean won) {
        GameServices.configuration().setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        GameServices.configuration().setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, sidekick);
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        loop = new GameLoop(new InputHandler());
        loop.setGameplayMode(fixture.gameplayMode());
        loop.enterSpecialStage();
        assertEquals(GameMode.SPECIAL_STAGE, loop.getCurrentGameMode());
        var provider = (Sonic2SpecialStageProvider) loop.getActiveSpecialStageProvider();
        manager = provider.getManager();
        assertEquals(sidekick.isEmpty() ? 1 : 2, manager.getPlayers().size());

        checkGate(1, first, second != null);
        if (second != null) {
            checkGate(2, second, emeraldRings != null);
        }
        if (emeraldRings != null) {
            var objects = manager.getObjectManager();
            stepUntil(3_000, () -> objects.getActiveEmerald() != null, "emerald");
            var emerald = objects.getActiveEmerald();
            creditRingsTo(emeraldRings);
            var expected = won ? Sonic2SpecialStageEmerald.EmeraldPhase.COLLECTED
                    : Sonic2SpecialStageEmerald.EmeraldPhase.FAILED;
            stepUntil(1_000, () -> emerald.getPhase() == expected, "emerald ring check");
            assertEquals(emeraldRings.intValue(), manager.getRingsCollected());
            assertEquals(won, emerald.isEmeraldAwarded());
            assertFalse(manager.getCheckpoint().isHandVisible());
        }

        stepUntil(512, provider::isFinished, "end of the special stage");
        assertEquals(won ? Sonic2SpecialStageManager.ResultState.COMPLETED
                : Sonic2SpecialStageManager.ResultState.FAILED, manager.getResultState());
        assertEquals(won, provider.isEmeraldCollected());
        assertTrue(manager.getNativeSlotTopology().isEmpty());

        stepUntil(64, () -> loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE_RESULTS, "results");
        assertEquals(won, GameServices.gameState().hasEmerald(0));
        stepUntil(1_000, () -> loop.getCurrentGameMode() == GameMode.LEVEL, "return to Emerald Hill");
        assertEquals(0, GameServices.level().getCurrentZone());
        assertEquals(0, GameServices.level().getCurrentAct());
        assertEquals(won ? 1 : 0, GameServices.gameState().getEmeraldCount());
        assertEquals(won ? 1 : 0, GameServices.gameState().getCurrentSpecialStageIndex());
    }

    private void checkGate(int number, int rings, boolean pass) {
        var checkpoint = manager.getCheckpoint();
        stepUntil(3_000, () -> checkpoint.isRainbowActive() && checkpoint.getCurrentCheckpoint() == number,
                "rainbow " + number);
        // Both stage 1 markers wait for the first draw after Straight4.
        assertEquals(0x11, manager.getTrackAnimator().getNativeMappingFrame());
        assertEquals(0, manager.getDrawingIndex());
        // Pickups still count during the rainbow. Wait for its last image
        // (Obj5A_Rainbow_Frames, s2.asm:71806-71816) before setting the boundary total.
        stepUntil(512, () -> checkpoint.getRainbowRings().getFirst().getMappingFrame() == 9,
                "last rainbow image " + number);
        creditRingsTo(rings);
        stepUntil(512, checkpoint::isHandVisible, "hand " + number);
        assertEquals(rings, checkpoint.getRingsCollected());
        assertEquals(pass, checkpoint.isHandThumbsUp());
    }

    private void creditRingsTo(int total) {
        // In team play credit Tails, so both the live check and the tally
        // must account for rings held by the second player.
        var player = manager.getPlayers().getLast();
        for (int count = manager.getRingsCollected(); count < total; count++) {
            manager.getObjectManager().collectRing(player);
        }
        assertEquals(total, manager.getRingsCollected());
    }

    private void stepUntil(int limit, BooleanSupplier reached, String event) {
        for (int i = 0; i < limit && !reached.getAsBoolean(); i++) {
            loop.step();
        }
        assertTrue(reached.getAsBoolean(), () -> "Timed out waiting for " + event + " in " + loop.getCurrentGameMode());
    }
}
