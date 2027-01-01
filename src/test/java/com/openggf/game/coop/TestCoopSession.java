package com.openggf.game.coop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.control.CoopLocalInput;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.SimulationViewport;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import static com.openggf.configuration.SonicConfiguration.*;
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
        var solo = new com.openggf.game.workshop.WorkshopSolo(GameId.S2, seat);
        var module = new com.openggf.game.sonic2.Sonic2GameModule();
        assertSame(module, solo.decorate(module));
        assertThrows(IllegalArgumentException.class, () -> new CoopSession(1, GameId.S2,
                CoopSession.Start.BEGINNING, List.of(seat), CoopLaunch.CameraRule.P1, false,
                CoopSession.WorldSettings.STOCK));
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
        assertEquals(expected, play(copy, null, 1237));
        assertEquals(expected, play(session("{\"appearance\":\"not parsed by the campaign\"}")));
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void theSessionPinsGameplayButKeepsThePlayersPersonalSettings(@TempDir Path root) throws Exception {
        var stock = session(null);
        var config = SonicConfigurationService.createStandalone(root);
        config.setConfigValue(DISPLAY_ASPECT, "SUPER_32_9");
        config.setConfigValue(WIDESCREEN_DRAW_MODE, "EDGE");
        config.setConfigValue(WIDESCREEN_DEADZONE_MODE, "CENTER_SCALED");
        config.setConfigValue(OBJECT_SLOT_CAPACITY, "EXTENDED");
        config.setConfigValue(REGION, "PAL");
        config.setConfigValue(LOAD_TIME_SIMULATION, "REALISTIC");
        config.setConfigValue(DEBUG_VIEW_ENABLED, true);
        config.setConfigValue(HEROES_MODE, true);
        config.setConfigValue(AUDIO_MUSIC_VOLUME, 17);
        config.saveConfig();
        var wide = SonicConfigurationService.createStandalone(root);
        assertEquals(800, wide.getInt(SCREEN_WIDTH_PIXELS));
        assertEquals(play(stock, SonicConfigurationService.createStandalone(root.resolve("defaults"))), play(stock, wide));
        stock.apply(wide);
        assertEquals(800, wide.getInt(SCREEN_WIDTH_PIXELS));
        assertEquals("SUPER_32_9", wide.getString(DISPLAY_ASPECT));
        assertEquals("NATIVE", wide.getString(WIDESCREEN_DRAW_MODE));
        assertEquals(320, SimulationViewport.width(wide));
        assertFalse(wide.getBoolean(DEBUG_VIEW_ENABLED));
        assertFalse(wide.getBoolean(HEROES_MODE));
        assertEquals(17, wide.getInt(AUDIO_MUSIC_VOLUME));
        wide.clearSessionOverrides();
        var edge = new CoopSession(stock.version(), stock.game(), stock.start(), stock.seats(), stock.camera(),
                stock.spareRing(), new CoopSession.WorldSettings(400, "PROPORTIONAL", "AUTO", "NTSC", true, "FAST", true));
        assertEquals(play(edge, SonicConfigurationService.createStandalone(root.resolve("native"))), play(edge, wide));
        edge.apply(wide);
        assertEquals("EDGE", wide.getString(WIDESCREEN_DRAW_MODE));
        assertEquals(400, wide.getInt(SCREEN_WIDTH_PIXELS));
        assertEquals(400, SimulationViewport.width(wide));
        wide.clearSessionOverrides();
        wide.resolveDisplayAspect();
        assertEquals(800, wide.getInt(SCREEN_WIDTH_PIXELS));
        assertEquals("PAL", wide.getString(REGION));
        assertEquals("EDGE", wide.getString(WIDESCREEN_DRAW_MODE));
        assertThrows(IllegalArgumentException.class, () ->
                new CoopSession.WorldSettings(800, "PROPORTIONAL", "AUTO", "NTSC", true, "FAST", true));
    }

    private static CoopSession session(String look) {
        return new CoopSession(CoopSession.VERSION, GameId.S2, new CoopSession.Start(0, 1),
                List.of(new CoopSession.Seat("sonic", null), new CoopSession.Seat("tails", look)),
                CoopLaunch.CameraRule.P1, false, CoopSession.WorldSettings.STOCK);
    }

    private record Pass(CoopRoster.Controls controls, int x, int y, int partnerX, int partnerY, int camera, int rings, long clock, long rng, boolean fading) {}

    private List<Pass> play(CoopSession description) throws Exception {
        return play(description, null);
    }

    private List<Pass> play(CoopSession description, SonicConfigurationService preferences) throws Exception {
        return play(description, preferences, 0);
    }

    private List<Pass> play(CoopSession description, SonicConfigurationService preferences, int menuPasses) throws Exception {
        var team = description.team();
        var settings = new GameplayCaptureSession.Settings(description.settings().width(), team.main().persisted(),
                team.sidekicks().getFirst().persisted(), "off", null, null, null);
        var passes = new ArrayList<Pass>();
        try (var game = new GameplayCaptureSession(settings)) {
            var clock = com.openggf.game.session.EngineTiming.vIntRunCounter();
            for (int i = 0; i < menuPasses; i++) clock.serviceRepresentedVBlank();
            long previous = clock.value();
            var active = GameServices.configuration();
            if (preferences != null) {
                for (var key : List.of(DISPLAY_ASPECT, WIDESCREEN_DRAW_MODE, WIDESCREEN_DEADZONE_MODE,
                        OBJECT_SLOT_CAPACITY, REGION, LOAD_TIME_SIMULATION))
                    active.setSessionOverride(key, preferences.getString(key));
                for (var key : List.of(DEBUG_VIEW_ENABLED, HEROES_MODE))
                    active.setSessionOverride(key, preferences.getBoolean(key));
                active.resolveDisplayAspect();
            }
            description.apply(active);
            game.decorateModule(description::decorate);
            game.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(),
                    description.start().zone(), description.start().act(), settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            assertEquals(1, GameServices.level().getCurrentAct());
            assertEquals(description.settings().width(), GameServices.camera().getWidth());
            for (int i = 0; i < 150; i++) {
                CoopLocalInput.withFrame(game.loop().getInputHandler(),
                        new CoopInputFrame(8, i > 60 ? 24 : 8, 0, 0), game.loop()::step);
                var p = roster.members().get(1);
                passes.add(new Pass(roster.controls(), game.player().getCentreX(), game.player().getCentreY(),
                        p.getCentreX(), p.getCentreY(), GameServices.camera().getX(), p.getRingCount(),
                        clock.value(), GameServices.rng().getSeed(), GameServices.fade().isActive()));
            }
            assertNotEquals(passes.getFirst().x(), passes.getLast().x());
            com.openggf.game.session.SessionManager.clear();
            assertEquals(previous, clock.value());
        }
        return passes;
    }
}
