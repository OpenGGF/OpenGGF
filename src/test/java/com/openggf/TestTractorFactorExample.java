package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.mods.code.ExampleModHarness;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Play the packaged title entry through the stock stages with controller input only. */
class TestTractorFactorExample extends BossRushSceneFixture {
    @Test @RequiresRom(SonicGame.SONIC_2)
    void emeraldHillDrivesBothLoopsAndComesBackForActTwo() throws Exception {
        boot(false, List.of("s2"));
        assertTrue(driveFirstAct("s2", 1) >= 2, "a complete turn on the ground in both loops");
    }

    @Test void discAloneReturnsFromTheNativeTallyToTheNextPresent() throws Exception {
        var disc = CdTestMedia.usaCue();
        boot(false, List.of());
        GameServices.configuration().setConfigValue(SonicConfiguration.SONIC_CD_DISC, disc.toString());
        driveFirstAct("scd", 4);
    }

    private void enter() throws Exception {
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
        tick();
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
        tick();
    }

    private int driveFirstAct(String game, int nextAct) throws Exception {
        try (var example = ExampleModHarness.build(Path.of("examples/tractor-factor"), temp.resolve("mod"))) {
            var title = example.titleEntry();
            assertEquals("Tractor Factor", title.label());
            engine.openTitleEntryScene(title, List.of(game));
            for (int i = 0; i < 98; i++) tick();
            enter(); // title to the combined list of zones
            enter(); // the first zone
            advanceUntil(loop.hostedRuns::isActive, 150, "the tractor starts");
            for (int i = 0; i < 240; i++) tick();
            assertEquals(game, loop.hostedRuns.spec().gameId());
            assertEquals(0, loop.hostedRuns.spec().act());

            // Hold right and jump when obstructed. No position, velocity, switch or clear writes.
            int stationary = 0, jumping = 0, turns = 0, quarter = 0;
            input.handleKeyEvent(right, GLFW_PRESS);
            for (int i = 0; i < 5400 && loop.hostedRuns.isActive(); i++) {
                var sonic = player();
                if (stationary > 6 && jumping == 0 && !sonic.getAir()) {
                    input.handleKeyEvent(jump, GLFW_PRESS);
                    jumping = 22;
                }
                int x = sonic.getCentreX(), y = sonic.getCentreY();
                tick();
                if (jumping > 0 && --jumping == 0) input.handleKeyEvent(jump, GLFW_RELEASE);
                stationary = sonic.getCentreX() == x && sonic.getCentreY() == y ? stationary + 1 : 0;
                int facing = (sonic.getAngle() + 32 & 255) >> 6;
                if (sonic.getAir()) quarter = 0;
                else if (facing == 3 - quarter) {
                    if (++quarter == 4) {
                        turns++;
                        quarter = 0;
                    }
                } else if (facing != 4 - quarter) quarter = 0;
            }
            input.handleKeyEvent(right, GLFW_RELEASE);
            input.handleKeyEvent(jump, GLFW_RELEASE);
            assertFalse(loop.hostedRuns.isActive(), "tally must hand back to the inspection");
            advanceUntil(loop.hostedRuns::isActive, 560, "inspection advances to the next act");
            assertEquals(game, loop.hostedRuns.spec().gameId());
            assertEquals(nextAct, loop.hostedRuns.spec().act());
            assertTrue(example.findings().isEmpty(), () -> example.findings().toString());
            return turns;
        }
    }
}
