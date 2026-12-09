package com.openggf.graphics;

import com.openggf.GameLoopRewindTestAccess;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.Pattern;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledOnOs(OS.LINUX)
@RequiresRom(SonicGame.SONIC_3K)
class TestPatternAtlasLevelLifecycle {
    @Test
    void freshZoneLoadsReclaimVirtualArtAndStartNewRewindHistory() throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        String previousBackend = System.setProperty("openggf.headless.gl", "surfaceless-egl");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableLiveRewind();
            session.boot(rom, Sonic3kZoneIds.ZONE_SSZ, 0, settings);
            var graphics = GameServices.graphics();
            var atlas = graphics.getPatternAtlas();
            var levels = GameServices.level();
            var rewind = GameLoopRewindTestAccess.owner(session.loop());
            for (int i = 0; i < 8; i++) {
                session.step(null);
            }
            assertTrue(rewind.getRewindController().currentFrame() > 0, "SSZ has history before leaving");

            int hudId = PatternAtlasRange.HUD.endExclusive() - 1;
            int sidekickId = PatternAtlasRange.SIDEKICK_BANKS.endExclusive() - 1;
            int shieldId = PatternAtlasRange.TRANSIENT_EFFECTS.base() + 0x1000;
            for (int id : List.of(hudId, sidekickId, shieldId)) {
                graphics.cachePatternTexture(new Pattern(), id);
            }
            var hud = atlas.getEntry(hudId);
            var sidekick = atlas.getEntry(sidekickId);
            var shield = atlas.getEntry(shieldId);

            int freeAfterAiz = 0;
            for (int i = 0; i < 3; i++) {
                // Use a different retired ID each time. Simply overwriting same-ID
                // slots would let stale entries build up across these loads.
                var stale = List.of(PatternAtlasRange.LEVEL_TILES.endExclusive() - 1 - i,
                        PatternAtlasRange.OBJECTS.endExclusive() - 1 - i,
                        PatternAtlasRange.TRANSIENT_EFFECTS.endExclusive() - 1 - i,
                        PatternAtlasRange.MGZ_ZOOM_CUES.endExclusive() - 1 - i);
                for (int id : stale) {
                    graphics.cachePatternTexture(new Pattern(), id);
                }

                levels.loadZoneAndAct(Sonic3kZoneIds.ZONE_AIZ, 0);
                levels.skipPendingInitialTitleCardPresentation();
                session.renderFrame();
                assertSame(atlas, graphics.getPatternAtlas());
                for (int id : stale) {
                    assertNull(atlas.getEntry(id), "retired art at " + Integer.toHexString(id));
                    assertNull(atlas.scenePatternSample(id), "retired CPU sample");
                }
                assertSame(hud, atlas.getEntry(hudId));
                assertSame(sidekick, atlas.getEntry(sidekickId));
                assertSame(shield, atlas.getEntry(shieldId));
                assertEquals(1, atlas.getAtlasCount(), atlas::describeOccupancy);
                if (i == 0) {
                    freeAfterAiz = atlas.availableSlots();
                    System.out.println("SSZ1 to AIZ1 atlas: " + atlas.describeOccupancy());
                    for (int frame = 0; frame < 8; frame++) {
                        session.step(null);
                    }
                    var controller = rewind.getRewindController();
                    assertEquals(0, controller.earliestAvailableFrame());
                    assertTrue(controller.currentFrame() > 0, "AIZ records its own history");
                    controller.seekTo(0);
                    assertEquals(Sonic3kZoneIds.ZONE_AIZ, levels.getCurrentZone());
                    assertEquals(0, controller.currentFrame());
                    session.renderFrame();
                } else {
                    assertEquals(freeAfterAiz, atlas.availableSlots(), atlas::describeOccupancy);
                }
            }
        } finally {
            if (previousBackend == null) {
                System.clearProperty("openggf.headless.gl");
            } else {
                System.setProperty("openggf.headless.gl", previousBackend);
            }
        }
    }
}
