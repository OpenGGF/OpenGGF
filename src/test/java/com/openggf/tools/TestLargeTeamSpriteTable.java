package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileApplier;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** With original sprite limits on, a large team must not push the level's own objects off the table. */
@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestLargeTeamSpriteTable {
    /** Green Hill 1: a purple rock on the left and spikes against an edge wall on the right. */
    private static final int LEADER_X = 7622, LEADER_Y = 1130, CAMERA_BOTTOM = 1024;
    private static final int[][] OBJECTS = {{52, 100, 60, 34}, {200, 150, 80, 50}};

    @Test
    void everyTeamSizeSeesTheSameRockAndSpikes() throws Exception {
        var unlimited = play(1, false);
        // The rock and spikes have to be there, or the comparisons below would prove nothing.
        assertTrue(colours(unlimited, OBJECTS[0]) > 4 && colours(unlimited, OBJECTS[1]) > 4);
        for (int team : new int[]{1, 4, 12}) {
            var limited = play(team, true);
            for (int[] area : OBJECTS) {
                assertEquals(0, differences(unlimited, limited, area),
                        "team of " + team + ", objects at " + area[0] + "," + area[1]);
            }
        }
    }

    private static RgbaImage play(int size, boolean limits) throws Exception {
        var team = Collections.nCopies(size, "sonic");
        var settings = new GameplayCaptureSession.Settings(320, "sonic",
                size == 1 ? "none" : String.join(",", team.subList(1, size)), "off", null, LEADER_X, LEADER_Y);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            if (size > 1) {
                var plan = DonationPlan.parse(GameId.S1, team, String.join(",", Collections.nCopies(size, "s1")));
                new LaunchProfileApplier(config).apply(LaunchProfile.stockFor(MasterTitleScreen.GameEntry.SONIC_1)
                        .withDonations(plan), MasterTitleScreen.GameEntry.SONIC_1);
            }
            config.setSessionOverride(SonicConfiguration.DISPLAY_SPRITE_SCANLINE_LIMIT, limits);
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            for (int frame = 0; frame < 300; frame++) {
                if (frame < 260) {
                    // Hold the team here until the camera has settled on the lower path.
                    GameServices.camera().setMaxY((short) CAMERA_BOTTOM);
                    GameServices.camera().setMaxYTarget((short) CAMERA_BOTTOM);
                    hold(session.player());
                    GameServices.sprites().getRegisteredSidekicks().forEach(TestLargeTeamSpriteTable::hold);
                }
                session.step(null);
            }
            assertEquals(size - 1, GameServices.sprites().getRegisteredSidekicks().size());
            assertEquals(CAMERA_BOTTOM, GameServices.camera().getY());
            return session.render();
        }
    }

    private static void hold(com.openggf.sprites.playable.AbstractPlayableSprite sprite) {
        sprite.setCentreX((short) LEADER_X);
        sprite.setCentreY((short) LEADER_Y);
        sprite.setYSpeed((short) 0);
    }

    private static int differences(RgbaImage expected, RgbaImage actual, int[] area) {
        int count = 0;
        for (int y = area[1]; y < area[1] + area[3]; y++) {
            for (int x = area[0]; x < area[0] + area[2]; x++) {
                if (expected.argb(x, y) != actual.argb(x, y)) count++;
            }
        }
        return count;
    }

    private static long colours(RgbaImage image, int[] area) {
        var seen = new java.util.HashSet<Integer>();
        for (int y = area[1]; y < area[1] + area[3]; y++) {
            for (int x = area[0]; x < area[0] + area[2]; x++) seen.add(image.argb(x, y));
        }
        return seen.size();
    }
}
