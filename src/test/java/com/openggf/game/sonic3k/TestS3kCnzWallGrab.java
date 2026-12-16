package com.openggf.game.sonic3k;

import com.openggf.game.GameServices;
import com.openggf.game.internal.WallGrabSuppression;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kCnzWallGrab {
    @AfterEach
    void restoreSession() {
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
    }

    @Test
    void tunnelWallRejectsGlideUntilActTwoReload() {
        var module = GameServices.module();
        SessionManager.clear();
        SessionManager.openGameplaySession(module,
                SaveSessionContext.noSave("s3k", new SelectedTeam("knuckles", List.of()), 0, 0));
        TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_CNZ, 0)
                .startPosition((short) 0x320A, (short) 0x029C)
                .startPositionIsCentre()
                .build();
        var player = assertInstanceOf(Knuckles.class, fixture.sprite());
        var events = ((Sonic3kLevelEventManager) module.getLevelEventProvider()).getCnzEvents();
        var suppression = module.getGameService(WallGrabSuppression.class);
        assertFalse(suppression.isSuppressed());
        fixture.stepIdleFrames(1);
        assertTrue(events.isWallGrabSuppressed(), "The tunnel gate precedes the boss lock");
        assertFalse(events.isBossFlag());

        // Begin an active left glide into the solid wall at $3200.
        player.setAir(true);
        player.applyCustomRadii(10, 10);
        player.setDoubleJumpFlag(1);
        player.setDoubleJumpProperty((byte) 0x80);
        player.setGSpeed((short) 0x300);
        player.setYSpeed((short) 0x300);
        fixture.stepFrame(false, false, true, false, true);
        assertEquals(2, player.getDoubleJumpFlag(), "Knuckles should fall instead of climbing");
        assertEquals(0x320A, player.getCentreX());
        assertEquals(0, player.getXSpeed());
        assertEquals(0x2E0, player.getYSpeed());
        assertEquals(0x308, player.getGSpeed());

        // Drive the two foreground signals with the real background event owner.
        fixture.camera().setX((short) 0x31E0);
        events.enterMinibossArenaFromObjectSlot();
        assertTrue(events.isBossFlag());
        events.setEventsFg5(true);
        events.setBossFlag(false);
        for (int tick = 0; tick < 40 && !events.isAwaitingSeamlessReloadSignal(); tick++) {
            events.update(0, tick);
            assertTrue(suppression.isSuppressed(), "End sign and refresh retain the wall lock");
        }
        assertTrue(events.isAwaitingSeamlessReloadSignal());
        events.setEventsFg5(true);
        events.update(0, 40);
        assertTrue(events.isAct2TransitionRequested());
        assertFalse(suppression.isSuppressed());
    }
}
