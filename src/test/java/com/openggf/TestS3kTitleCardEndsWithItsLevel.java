package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Angel Island's opening has no card on arrival, so one left over from the last visit kept running. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kTitleCardEndsWithItsLevel {
    @Test
    void leavingDuringTheCardThenStartingAngelIslandAgainDoesNotCrash() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        var card = GameServices.module().getTitleCardProvider();
        card.initializeInLevel(0, 0);
        for (int i = 0; i < 20; i++) loop.step();
        assertTrue(card.isOverlayActive(), "the card is still showing when the player leaves");

        GameServices.level().loadZoneAndAct(0, 0);

        assertFalse(card.isOverlayActive(), "the new visit starts without the old card");
        assertDoesNotThrow(() -> { for (int i = 0; i < 400; i++) loop.step(); });
    }
}
