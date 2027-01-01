package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kZoneFeatureProvider;
import com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.DezFinalCamera;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestDezFinalBeam {
    @ParameterizedTest
    @CsvSource({"320,EDGE,false", "800,EDGE,false", "800,NATIVE,false", "800,EDGE,true"})
    void laserCrossesThePlaneWrapAndHurtsToItsLimit(int width, String mode, boolean racing) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null, null,
                false, false, null, null, false, 0, false, false, mode, "NORMAL");
        try (var game = new GameplayCaptureSession(settings)) {
            game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0x17, 0, settings);
            if (racing) SessionManager.getCurrentGameplayMode().beginGameplayRun(GameplayRunPolicy.competition(), 0x17, 0);
            var level = GameServices.level();
            var camera = GameServices.camera();
            var player = game.player();
            var state = (DezFinalBossZoneRuntimeState) GameServices.zoneRuntimeState();
            // The chest is $40 left of the native camera. Draw the ROM's 21 blocks
            // across the $800 name table wrap and let the beam run its charge.
            int left = 0x3C0;
            camera.setX(DezFinalCamera.visibleX(camera, left));
            camera.setMinX((short) left);
            camera.setMaxX((short) left);
            var root = new DezFinalBossController();
            root.writeX(left - 0x40);
            state.bossPosition(root.getX(), root.getY());
            state.publishPlanePosition(left, 0);
            state.plane().writeRow(state.planeX(), 0x170, 21, level::getForegroundTileDescriptorAtWorld);
            var beam = level.getObjectManager().createDynamicObject(() -> new DezFinalBeam(root, null));
            for (int i = 0; i < 300 && state.laserOffset() != 0x1E; i++) beam.update(1, player);
            assertEquals(0x1E, state.laserOffset());

            int right = 320 + (width - 320) / 2;
            int end = racing || width == 320 ? beam.getX() + 0x120 : left + right;
            player.setCentreY((short) beam.getY());
            player.setCentreX((short) end);
            beam.update(1, player);
            assertFalse(player.getDead());
            player.setCentreX((short) (end - 1));
            beam.update(1, player);
            assertTrue(player.getDead(), "The last pixel must hurt a ringless player");

            var zone = new Sonic3kZoneFeatureProvider();
            for (int x = 0x800; x < state.planeX() + right; x += 8) {
                assertEquals(level.getForegroundTileDescriptorAtWorld(x, 0x178),
                        zone.foregroundDescriptorAt(x, 0x178), "Laser tile at " + x);
            }
        }
    }
}
