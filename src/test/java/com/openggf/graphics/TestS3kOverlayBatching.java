package com.openggf.graphics;

import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.events.FireCurtainStage;
import com.openggf.game.sonic3k.features.AizTransitionRenderFeature;
import com.openggf.game.sonic3k.render.IczBigSnowPileBackgroundEffect;
import com.openggf.game.sonic3k.render.IczBigSnowPilePriorityMaskEffect;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kOverlayBatching {
    @Test
    void snowColourAndPriorityEachSubmitOneBatch() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null,
                null, null, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_ICZ, 0, settings);
            var events = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getIczEvents();
            for (int frame = 0; frame < 1800; frame++) {
                session.step(null);
                if (events.getIcz1BigSnowOffset() > -200) continue;
                assertBatched(new IczBigSnowPileBackgroundEffect(), frame, 1);
                assertBatched(new IczBigSnowPilePriorityMaskEffect(), frame, 1);
                return;
            }
            fail("Did not reach the snow pile");
        }
    }

    @Test
    void curtainSubmitsOneBatchAfterItsShaderSwitch() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "knuckles", "", "off", null,
                0x2FB8, 0x36B, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_AIZ, 0, settings);
            var events = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getAizEvents();
            for (int frame = 0; frame < 900; frame++) {
                session.step(null);
                var state = events.getFireCurtainRenderState(224);
                if (state.stage() != FireCurtainStage.AIZ1_RISING || state.coverHeightPx() < 32) continue;
                assertBatched(new AizTransitionRenderFeature(), frame, 2);
                return;
            }
            fail("Did not reach the fire curtain");
        }
    }

    private static void assertBatched(SpecialRenderEffect effect, int frame, int expected) {
        var graphics = GameServices.graphics();
        var context = new SpecialRenderEffectContext(GameServices.camera(), frame, GameServices.level(), graphics);
        int before = graphics.commands.size();
        try {
            effect.render(context);
            assertEquals(expected, graphics.commands.size() - before, effect.stage().name());
        } finally {
            graphics.discardQueuedCommands();
        }
    }
}
