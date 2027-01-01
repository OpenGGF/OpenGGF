package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Title cards and pending art belong to the level that submitted them. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kTitleCardEndsWithItsLevel {
    @Test
    void deathReloadDuringAngelIslandFireCanShowTheWholeTitle() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).withSkippedZoneIntro()
                .startPosition((short) 0x2FB8, (short) 0x36B).startPositionIsCentre().build();
        var loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        var level = GameServices.level();
        // The fire queues both Act 2 terrain archives before the seamless reload.
        var events = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getAizEvents();
        for (int i = 0; i < 1200 && !events.isFireTransitionMutationRequested(); i++) loop.step();
        assertTrue(events.isFireTransitionMutationRequested());

        level.restartCurrentLevelAfterDeath();
        loop.step();
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        for (int i = 0; i < 400 && loop.getCurrentGameMode() == GameMode.TITLE_CARD; i++) loop.step();
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
    }

    @Test
    void deathAfterTheLastFlyingBatteryPostShowsTheTitleBeforeTheBossArtLoads() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(4, 1).build();
        var loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        var level = GameServices.level();
        // Post 6 restarts the camera past $2C40, where the act's setup loads two more archives.
        ((CheckpointState) level.getCheckpointState()).restoreFromSaved(0x2D20, 0x66C, 0x2C80, 0x60C, 6);

        level.restartCurrentLevelAfterDeath();
        loop.step();
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        for (int i = 0; i < 400 && loop.getCurrentGameMode() == GameMode.TITLE_CARD; i++) loop.step();
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
        var boss = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getFbzEvents();
        assertEquals(10, boss.getCloudRewindIds().stream().filter(java.util.Objects::nonNull).count());
        var art = S3kRuntimeArtCoordinator.current().moduleQueue();
        for (int i = 0; i < 60 && art.modulesLeft(); i++) loop.step();
        assertFalse(art.modulesLeft(), "the boss clouds and pillar finish loading");
    }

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
