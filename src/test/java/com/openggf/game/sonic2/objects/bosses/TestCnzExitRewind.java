package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestCnzExitRewind {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void restoringTheExplodingBossStillOpensTheExit(boolean wrapped) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 0x2980, 0x600);
        try (var game = new GameplayCaptureSession(settings)) {
            if (wrapped) game.decorateModule(ModContextTestAccess::wrapZoneEvents);
            game.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2LevelEventManager.ZONE_CNZ, 1, settings);
            var objects = GameServices.level().getObjectManager();
            var map = GameServices.level().getCurrentLevel().getMap();
            var type = Sonic2CNZBossInstance.class;
            for (int i = 0; i < 150 && objects.activeObjectsOfType(type).isEmpty(); i++) {
                game.player().setInvulnerableFrames(60);
                game.step(null);
            }
            var boss = objects.activeObjectsOfType(type).getFirst();
            boss.onDefeatStarted();
            assertTrue(boss.isInDefeatSequence());
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.restore(rewind.capture());
            assertNotSame(boss, objects.activeObjectsOfType(type).getFirst());
            assertEquals(0xF9, map.getValue(0, 84, 12) & 0xFF);
            for (int i = 0; i < 200; i++) game.step(null);
            assertEquals(0xDD, map.getValue(0, 84, 12) & 0xFF);
        }
    }
}
