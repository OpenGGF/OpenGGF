package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.GamepadStateSource;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1SpikeObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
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
        boot(false, List.of("scd"));
        driveFirstAct("scd", 4);
    }

    private void enter() throws Exception {
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
        tick();
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
        tick();
    }

    private void start(ExampleModHarness example, String game) throws Exception {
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
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void aBoundXStillJumpsAndTheSpareKeyBoostsInMidair() throws Exception {
        boot(false, List.of("s1"));
        GameServices.configuration().setConfigValue(SonicConfiguration.P1_C, "X");
        try (var example = ExampleModHarness.build(Path.of("examples/tractor-factor"), temp.resolve("mod"))) {
            start(example, "s1");
            input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
            tick();
            assertTrue(player().getAir() && player().getRolling());
            // The sloped start gives even a standing jump a small horizontal impulse.
            assertTrue(Math.abs(player().getXSpeed()) < player().getMax(), "X jumps without firing the jet");
            input.handleKeyEvent(right, GLFW_PRESS);
            input.handleKeyEvent(GLFW_KEY_Z, GLFW_PRESS);
            tick();
            assertTrue(player().getYSpeed() < 0, "the jump keeps rising");
            assertTrue(player().getXSpeed() > 0xA00, "the first free key now fires the jet");
            input.handleKeyEvent(GLFW_KEY_Z, GLFW_RELEASE);
            tick();
            assertEquals(player().getMax(), player().getXSpeed(), "steering caps speed again on release");
            assertTrue(example.findings().isEmpty(), () -> example.findings().toString());
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void keyboardAndRightTriggerDriveTheSamePlough() throws Exception {
        boot(false, List.of("s1"));
        try (var example = ExampleModHarness.build(Path.of("examples/tractor-factor"), temp.resolve("mod"))) {
            start(example, "s1");
            int x = player().getCentreX(), y = player().getCentreY() + 5;
            var row = new Sonic1SpikeObjectInstance(new ObjectSpawn(
                    x + 100, y, Sonic1ObjectIds.SPIKES, 0, 0, false, y));
            GameServices.level().getObjectManager().addDynamicObject(row);

            input.handleKeyEvent(GLFW_KEY_P, GLFW_PRESS);
            tick();
            input.handleKeyEvent(GLFW_KEY_P, GLFW_RELEASE);
            input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
            tick();
            enter(); // resume with boost still down
            for (int i = 0; i < 5; i++) tick();
            assertEquals(x, player().getCentreX());
            input.handleKeyEvent(GLFW_KEY_X, GLFW_RELEASE);
            tick();
            input.handleKeyEvent(GLFW_KEY_X, GLFW_PRESS);
            tick();
            assertTrue(player().getRolling() && player().getGSpeed() > 0xA00);
            input.handleKeyEvent(GLFW_KEY_X, GLFW_RELEASE);
            for (int i = 0; i < 10; i++) tick();
            assertFalse(row.isDestroyed());
            pads = List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Wireless Controller",
                    new boolean[15], new float[]{0, 0, 0, 0, -1, 1}));
            advanceUntil(row::isDestroyed, 8, "right trigger shatters spikes");
            for (int i = 0; i < 5; i++) tick();
            assertTrue(player().getCentreX() > row.getX());
            assertTrue(example.findings().isEmpty(), () -> example.findings().toString());
        }
    }

    private int driveFirstAct(String game, int nextAct) throws Exception {
        try (var example = ExampleModHarness.build(Path.of("examples/tractor-factor"), temp.resolve("mod"))) {
            start(example, game);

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
