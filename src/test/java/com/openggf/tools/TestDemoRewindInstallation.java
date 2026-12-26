package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An attract demo owns the pad, so live rewind has nothing to record while one plays. */
@RequiresRom(SonicGame.SONIC_2)
class TestDemoRewindInstallation {
    @Test
    void aTitleDemoDoesNotKeepReinstallingLiveRewind() throws Exception {
        EngineContext services = EngineContext.fromLegacySingletonsForBootstrap();
        services.configuration().setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        try (var boot = new HeadlessGameBoot(320, 224, services, new NoWindow(services))) {
            boot.setBootToTitle(true);
            GameLoop loop = boot.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, 0L);
            services.configuration().setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
            // Emerald Hill's two-player demo comes first; the next one is a one-player level.
            for (int i = 0; i < 9000 && loop.getCurrentGameMode() != GameMode.LEVEL; i++) loop.step();
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode(), "the title reached a level demo");

            GameplayModeContext demo = SessionManager.getCurrentGameplayMode();
            var captures = new CaptureCounter();
            demo.getRewindRegistry().register(captures);
            int startX = GameServices.sprites().getMainPlayable().getCentreX();
            for (int i = 0; i < 600; i++) loop.step();
            assertEquals(GameMode.LEVEL, loop.getCurrentGameMode(), "the demo still plays");
            assertTrue(GameServices.sprites().getMainPlayable().getCentreX() > startX + 100, "the demo's pad moves Sonic");
            assertTrue(captures.count <= 1, "rewind captures in 600 demo updates: " + captures.count);
        }
    }

    private static final class CaptureCounter implements RewindSnapshottable<Integer> {
        private int count;
        @Override public String key() { return "test-capture-counter"; }
        @Override public Integer capture() { return ++count; }
        @Override public void restore(Integer snapshot) { }
    }

    private record NoWindow(EngineContext services) implements HeadlessGameBoot.NativeGlLifecycle {
        @Override public void initialize(HeadlessGameBoot boot) {
            EngineServices.configure(services);
            services.graphics().initHeadless();
        }
        @Override public void close(HeadlessGameBoot boot) { services.graphics().cleanup(); }
    }
}
