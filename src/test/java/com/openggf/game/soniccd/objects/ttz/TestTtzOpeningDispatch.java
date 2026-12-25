package com.openggf.game.soniccd.objects.ttz;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestTtzOpeningDispatch {
    @Test
    void firstDrawPublishesVisibilityAndFirstCrushTurnMovesBothHalvesTwice() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var stage = CdStagePayload.R41B;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                    SonicCdZoneRegistry.actIndex(stage));
            var sonic = GameServices.camera().getFocusedSprite();
            var runner = new HeadlessTestRunner(sonic);
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var objects = GameServices.level().getObjectManager();
            // The vent below the camera runs on the load pass. The next pass must
            // observe the off-screen result of the very first DrawObjects.
            var bubble = objects.getActiveObjects().stream().filter(ObjBubble.class::isInstance)
                    .filter(o -> o.getX() == 274 && o.getY() == 1471).findFirst().orElseThrow();
            runner.stepIdleFrames(1);
            assertFalse(objects.getActiveObjects().contains(bubble), "the first bubble should retire");

            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);
            // Load the first subtype-1 press from the left so the player is clear of its jaws.
            sonic.setCentreX((short) 4296);
            sonic.setCentreY((short) 368);
            GameServices.camera().updatePosition(true);
            objects.reset(GameServices.camera().getX());
            runner.stepIdleFrames(1);
            // sub_20EB3E and its caller each run loc_20EC36 on entry. The two
            // half-pixel steps put the bottom pair one whole pixel apart per side.
            assertEquals(List.of(4399, 4481), bottomPair());
            runner.stepIdleFrames(1);
            assertEquals(List.of(4398, 4481), bottomPair());
        }
    }

    private static List<Integer> bottomPair() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(ObjCrushBlocks.Part.class::isInstance).filter(o -> o.getY() == 464)
                .map(o -> (int) o.getX()).sorted().toList();
    }
}
