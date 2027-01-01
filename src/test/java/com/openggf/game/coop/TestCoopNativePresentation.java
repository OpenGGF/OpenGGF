package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.control.CoopLocalInput;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 3}) @RequiresRom(SonicGame.SONIC_1)
    void greenHillUsesTheCentreWindowWhicheverSeatLeads(int runner) throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "sonic,sonic,sonic", "off", null, null, null);
        var party = new CoopSession(CoopSession.VERSION, com.openggf.game.GameId.S1, CoopSession.Start.BEGINNING,
                java.util.Collections.nCopies(4, new CoopSession.Seat("sonic", null)), CoopSession.CameraRule.PACE,
                new CoopSession.WorldSettings(400, "PROPORTIONAL", "AUTO", "NTSC", true, "FAST", true));
        try (var game = new GameplayCaptureSession(settings)) {
            party.apply(GameServices.configuration());
            game.decorateModule(party::decorate);
            game.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            var right = new CoopInputFrame(runner == 0 ? 8 : 0, runner == 1 ? 8 : 0,
                    runner == 2 ? 8 : 0, runner == 3 ? 8 : 0);
            for (int i = 0; i < 100; i++)
                CoopLocalInput.withFrame(game.loop().getInputHandler(), right, game.loop()::step);
            assertTrue(roster.camera().ready());
            assertEquals(runner, roster.camera().runner());
            var camera = GameServices.camera();
            assertEquals(400, camera.getWidth());
            var events = GameServices.module().getLevelEventProvider();
            // As in TestSonic1LevelLimits, the native window starts 40 pixels inside the visible edge.
            camera.setX((short) 0x1757);
            events.update();
            assertEquals(0x300, camera.getMaxYTarget());
            camera.setX((short) 0x1758);
            events.update();
            assertEquals(0x400, camera.getMaxYTarget());
            com.openggf.game.session.GameplayRunRouting.beginUserRecording(GameServices.level().getWorldSession());
            events.update();
            assertEquals(0x300, camera.getMaxYTarget());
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
