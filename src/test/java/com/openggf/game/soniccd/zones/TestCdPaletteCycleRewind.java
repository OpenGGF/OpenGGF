package com.openggf.game.soniccd.zones;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class TestCdPaletteCycleRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @ParameterizedTest
    @EnumSource(value = CdStagePayload.class, names = {"R11A", "R31A", "R41A", "R51A", "R61A", "R71A", "R81A"})
    void stageRestoresPalettePhase(CdStagePayload stage) throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var cycle = assertInstanceOf(CdPaletteCycle.class, GameServices.level().getAnimatedPaletteManager());
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var checkpoint = rewind.capture();
            var before = cycle.captureState();
            new HeadlessTestRunner(GameServices.camera().getFocusedSprite()).stepIdleFrames(17);
            assertNotEquals(before, cycle.captureState());
            rewind.restore(checkpoint);
            assertEquals(before, cycle.captureState());
        }
    }
}
