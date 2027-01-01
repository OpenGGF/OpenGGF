package com.openggf.game.coop;

import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopNativePresentation {
    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "sonic", "off", null, null, null);

    private static GameplayCaptureSession party() {
        var session = new GameplayCaptureSession(SETTINGS);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.SONIC));
        session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
        return session;
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void greenHillKeepsTheNativeEntryDelay() throws Exception {
        try (var session = party()) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, SETTINGS);
            assertEquals(4, GameServices.level().getLevelGamestate().getTimerFrames());
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void superSonicKeepsTheReservedStarsSlot() throws Exception {
        try (var session = party()) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 1, SETTINGS);
            var player = session.player();
            player.addRings(100);
            var state = player.currentGameState();
            for (int i = 0; i < state.getChaosEmeraldCount(); i++) state.markEmeraldCollected(i);
            var objects = GameServices.level().getObjectManager();
            int slot = player.getGameRules().powerUp().superStarsFixedSlotIndex();
            assertTrue(objects.objectIdInSlot(slot) < 0);
            assertTrue(player.getSuperStateController().activateFromAirAbility());
            assertTrue(objects.objectIdInSlot(slot) >= 0);
        }
    }
}
