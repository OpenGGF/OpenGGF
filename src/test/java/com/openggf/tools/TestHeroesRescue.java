package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Arrays;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_DDZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_INTRO_ENDING;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestHeroesRescue {
    private record Rescue(int[] approaching, int[] flying, int[] seated) {}

    @Test
    void superTailsCatchesTheEmptyPlaneThenReturnsToTheOriginalSeat() throws Exception {
        var nativeRide = capture("tails", false);
        var landing = capture("tails", true);
        assertFalse(Arrays.equals(nativeRide.approaching(), landing.approaching()), "seat must arrive empty");
        assertFalse(Arrays.equals(nativeRide.flying(), landing.flying()), "Tails should be approaching from above");
        assertArrayEquals(nativeRide.seated(), landing.seated(), "normal Tails takes the seat");
        assertArrayEquals(nativeRide.approaching(), capture("knuckles", true).approaching(),
                "without Tails on the team, Tails is already at the controls");
        assertFalse(Arrays.equals(nativeRide.seated(), capture("tails,fixture:hero", true).seated()),
                "the teammate who could not transform flies the plane instead");
    }

    private static Rescue capture(String partners, boolean heroes) throws Exception {
        var settings = new GameplayCaptureSession.Settings(352, "sonic", partners, "off", null, null, null,
                "3333333", false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            if (partners.contains("fixture")) session.decorateModule(TestS3kAizIntroModCharacterTerrain::withHero);
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, heroes);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_DDZ, 0, settings);
            for (int i = 0; i < 200; i++) session.step(null);
            // Skip the boss fights. Return the grounded members as the exit does before the rescue load.
            if (heroes) SpriteManagerInternalAccess.restoreRetiredSidekicksForReturn(GameServices.sprites());
            GameServices.level().loadZoneAndAct(ZONE_INTRO_ENDING, 1);
            GameServices.level().skipPendingInitialTitleCardPresentation();
            for (int i = 0; i < 556; i++) session.step(null);
            int[] approaching = region(session, 24, 108);
            for (int i = 0; i < 20; i++) session.step(null);
            int[] flying = region(session, 32, 56);
            if (heroes && partners.equals("tails")) {
                var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
                var approach = registry.capture();
                for (int i = 0; i < 50; i++) session.step(null);
                registry.restore(approach);
                assertArrayEquals(flying, region(session, 32, 56), "rewind restores the approach");
            }
            for (int i = 0; i < 50; i++) session.step(null);
            return new Rescue(approaching, flying, region(session, 152, 108));
        }
    }

    private static int[] region(GameplayCaptureSession session, int x, int y) {
        var image = session.render();
        int[] pixels = new int[32 * 32];
        for (int i = 0; i < pixels.length; i++) pixels[i] = image.argb(x + i % 32, y + i / 32);
        return pixels;
    }
}
