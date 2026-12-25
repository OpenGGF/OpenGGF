package com.openggf.game.soniccd.objects.shared;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The four BlockPieceObject trajectories must remain distinct across a full rebuild. */
class TestQqzFallingBlockRestore {
    @Test
    void piecesKeepTheirSlotsAndContinueThroughTheApex() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R51A),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R51A));
            var camera = GameServices.camera();
            var sonic = (AbstractPlayableSprite) camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);
            ObjectManager world = GameServices.level().getObjectManager();
            var placed = level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x24 && o.subtype() != 0).findFirst().orElseThrow();
            sonic.setCentreX((short) placed.x());
            sonic.setCentreY((short) (placed.y() + 0x38));
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            sonic.setYSpeed((short) 0);
            camera.updatePosition(true);
            world.reset(camera.getX());
            for (int i = 0; i < 90 && pieces(world).isEmpty(); i++) runner.stepIdleFrames(1);
            assertEquals(4, pieces(world).size());
            runner.stepIdleFrames(3);
            world.setRewindInPlaceRestoreEnabledForTest(false);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var capture = rewind.capture();
            var original = pieces(world);
            var reference = trajectory(world, runner);
            for (int pass = 1; pass <= 2; pass++) {
                rewind.restore(capture);
                var rebuilt = pieces(world);
                assertEquals(4, rebuilt.size(), "live fragments on pass " + pass);
                for (int i = 0; i < 4; i++) assertNotSame(original.get(i), rebuilt.get(i));
                assertEquals(reference, trajectory(world, runner));
                original = rebuilt;
            }
        }
    }

    private static List<ObjFallingBlock.Piece> pieces(ObjectManager world) {
        return world.getActiveObjects().stream().filter(ObjFallingBlock.Piece.class::isInstance)
                .map(ObjFallingBlock.Piece.class::cast).filter(o -> !o.isDestroyed())
                .sorted(java.util.Comparator.comparingInt(ObjFallingBlock.Piece::getSlotIndex)).toList();
    }

    private record Sample(int slot, int x, int y) {}

    private static List<List<Sample>> trajectory(ObjectManager world, HeadlessTestRunner runner) {
        var frames = new ArrayList<List<Sample>>();
        for (int i = 0; i < 24; i++) {
            frames.add(pieces(world).stream().map(p -> new Sample(p.getSlotIndex(), p.getX(), p.getY())).toList());
            runner.stepIdleFrames(1);
        }
        assertEquals(4, frames.getLast().size());
        assertTrue(frames.getLast().getFirst().x() < frames.getFirst().getFirst().x());
        return frames;
    }
}
