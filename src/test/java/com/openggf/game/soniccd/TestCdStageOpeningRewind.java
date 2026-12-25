package com.openggf.game.soniccd;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.trace.TraceCharacterState;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Ordinary disc entries. Each replay is compared only with its own original run at the same width. */
@Tag("exhaustive-audit")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TestCdStageOpeningRewind {
    private CdDiscDataSource disc;

    @BeforeAll
    void openDisc() throws IOException {
        disc = CdDiscDataSource.open(CdTestMedia.usaCue());
    }

    @AfterAll
    void closeDisc() throws IOException {
        if (disc != null) disc.close();
    }

    static Stream<Arguments> stages() {
        return Arrays.stream(CdStagePayload.values())
                .flatMap(stage -> Arrays.stream(WidescreenAspect.values())
                        .map(aspect -> Arguments.of(stage, aspect)));
    }

    @ParameterizedTest(name = "{0} at {1}")
    @MethodSource("stages")
    void repeatsTheOpeningFromAnAirborneSnapshot(CdStagePayload stage, WidescreenAspect aspect) throws Exception {
        // The framebuffer alone does not select the simulation width. In
        // particular, test mode and NATIVE draw mode both constrain it to 320.
        var config = GameServices.configuration();
        var overrides = new EnumMap<SonicConfiguration, Object>(SonicConfiguration.class);
        for (var key : List.of(SonicConfiguration.DISPLAY_ASPECT, SonicConfiguration.WIDESCREEN_DRAW_MODE,
                SonicConfiguration.TEST_MODE_ENABLED)) {
            if (config.hasSessionOverride(key)) overrides.put(key, config.getConfigValue(key));
        }
        try {
            config.setSessionOverride(SonicConfiguration.TEST_MODE_ENABLED, false);
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
            config.resolveDisplayAspect();
            checkOpening(stage, aspect.pixelWidth());
        } finally {
            config.clearSessionOverride(SonicConfiguration.DISPLAY_ASPECT);
            config.clearSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE);
            config.clearSessionOverride(SonicConfiguration.TEST_MODE_ENABLED);
            overrides.forEach(config::setSessionOverride);
            config.resolveDisplayAspect();
        }
    }

    private void checkOpening(CdStagePayload stage, int width) throws Exception {
        try (var boot = new HeadlessGameBoot(width, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var level = assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel());
            assertEquals(stage, level.payload());
            assertEquals(width, GameServices.camera().getWidth());
            var sonic = GameServices.camera().getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && (level.flags().ctrlLocked || sonic.getAir()); i++) {
                runner.stepIdleFrames(1);
            }
            assertFalse(level.flags().ctrlLocked, "Stage did not give the player control");

            assertFalse(sonic.getAir(), "Sonic never reached the ground");
            int start = sonic.getCentreX();
            for (int i = 0; i < 24; i++) runner.stepFrame(false, false, false, true, false);
            for (int i = 0; i < 8; i++) runner.stepFrame(false, false, false, true, true);
            assertTrue(sonic.getCentreX() > start, "Right input did not move Sonic");
            assertTrue(sonic.getAir(), "Expected the jump to be in progress");

            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = registry.capture();
            var atJump = sample();
            var expected = play();
            assertTrue(expected.getLast().frame() > atJump.frame(), "The level stopped advancing");
            assertFalse(sonic.getDead());
            registry.restore(snapshot);
            assertEquals(atJump, sample(), "On restore");
            var replay = play();
            for (int i = 0; i < expected.size(); i++) {
                assertEquals(expected.get(i), replay.get(i), "After input " + (i + 1));
            }
        }
    }

    private static List<Sample> play() {
        var runner = new HeadlessTestRunner(GameServices.camera().getFocusedSprite());
        var samples = new ArrayList<Sample>();
        for (int i = 0; i < 96; i++) {
            runner.stepFrame(false, false, false, i < 80, false);
            samples.add(sample());
        }
        return samples;
    }

    private static Sample sample() {
        var camera = GameServices.camera();
        var player = camera.getFocusedSprite();
        return new Sample(GameServices.level().getFrameCounter(), TraceCharacterState.fromSprite(player),
                player.getRingCount(), player.getInteractSlotIndex(), camera.getX(), camera.getY());
    }

    private record Sample(int frame, TraceCharacterState player, int rings, int interact, int cameraX, int cameraY) {}
}
