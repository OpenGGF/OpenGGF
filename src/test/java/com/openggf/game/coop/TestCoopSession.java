package com.openggf.game.coop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.control.CoopLocalInput;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopSession {
    @Test void soloUsesTheOrdinaryModuleAndCannotStartACoopCampaign() throws Exception {
        var seat = new CoopSession.Seat("sonic", null);
        var solo = CoopSession.solo(GameId.S2, seat);
        var json = new ObjectMapper();
        assertEquals(solo, json.readValue(json.writeValueAsBytes(solo), CoopSession.class));
        var module = new com.openggf.game.sonic2.Sonic2GameModule();
        assertSame(module, solo.decorate(module));
        assertEquals(com.openggf.game.session.GameplayRunPolicy.stock(), solo.rules());
        assertTrue(solo.team().sidekicks().isEmpty());
        assertThrows(IllegalArgumentException.class, () ->
                CoopSession.campaign(GameId.S2, List.of(seat), CoopLaunch.CameraRule.P1, false));
        assertThrows(IllegalArgumentException.class, () ->
                CoopSession.campaign(GameId.S2, List.of(), CoopLaunch.CameraRule.P1, false));
    }

    @Test void seatOrderAndAppearanceBytesAreBounded() {
        var seats = new ArrayList<>(List.of(new CoopSession.Seat("sonic", null),
                new CoopSession.Seat("tails", "é".repeat(1536))));
        var session = CoopSession.campaign(GameId.S2, seats, CoopLaunch.CameraRule.PACE, true);
        seats.clear();
        assertEquals(2, session.seats().size());
        assertThrows(UnsupportedOperationException.class, () -> session.seats().clear());
        assertThrows(IllegalArgumentException.class, () -> new CoopSession.Seat("tails", "é".repeat(1537)));
        assertThrows(IllegalArgumentException.class, () -> new CoopSession.Seat("author:mica", null, GameId.S2));
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void serializedLaunchAndOpaqueLookLeaveEveryPassIdentical() throws Exception {
        var stock = session(null);
        var json = new ObjectMapper();
        var copy = json.readValue(json.writeValueAsBytes(stock), CoopSession.class);
        assertEquals(stock, copy);
        var expected = play(stock);
        assertEquals(expected, play(copy));
        assertEquals(expected, play(session("{\"appearance\":\"not parsed by the campaign\"}")));
    }

    private static CoopSession session(String look) {
        return new CoopSession(CoopSession.VERSION, GameId.S2, new CoopSession.Start(0, 1),
                List.of(new CoopSession.Seat("sonic", null), new CoopSession.Seat("tails", look)),
                CoopLaunch.CameraRule.P1, false, CoopSession.WorldSettings.STOCK);
    }

    private record Pass(CoopRoster.Controls controls, int x, int y, int partnerX, int partnerY, int camera, int rings) {}

    private List<Pass> play(CoopSession description) throws Exception {
        var team = description.team();
        var settings = new GameplayCaptureSession.Settings(320, team.main().persisted(),
                team.sidekicks().getFirst().persisted(), "off", null, null, null);
        var passes = new ArrayList<Pass>();
        try (var game = new GameplayCaptureSession(settings)) {
            game.decorateModule(description::decorate);
            game.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(),
                    description.start().zone(), description.start().act(), settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            assertEquals(1, GameServices.level().getCurrentAct());
            for (int i = 0; i < 150; i++) {
                CoopLocalInput.withFrame(game.loop().getInputHandler(),
                        new CoopInputFrame(8, i > 60 ? 24 : 8, 0, 0), game.loop()::step);
                var p = roster.members().get(1);
                passes.add(new Pass(roster.controls(), game.player().getCentreX(), game.player().getCentreY(),
                        p.getCentreX(), p.getCentreY(), GameServices.camera().getX(), p.getRingCount()));
            }
            assertNotEquals(passes.getFirst().x(), passes.getLast().x());
        }
        return passes;
    }
}
