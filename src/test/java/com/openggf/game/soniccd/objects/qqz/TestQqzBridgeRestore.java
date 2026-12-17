package com.openggf.game.soniccd.objects.qqz;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.identity.ObjectRefKind;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bridge's logs ({@code BridgeInit} spawns eight, objects/r5/bridge.asm:37-90) survive a destructive world
 * restore while the player stands on the sinking bridge: the same logs return in the same slots, the hub bends
 * them again ({@code BridgeBend}, :206-286) and keeps the player on them ({@code BridgeMovePlayer}, :184-204), so
 * repeated restores replay the same log and player motion.
 */
class TestQqzBridgeRestore {
    @Test
    void bridgeLogsAndRiderReplayAcrossDestructiveRestores() throws Exception {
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
            var placed = level.getObjects().stream().filter(o -> o.objectId() == 0x2F).findFirst().orElseThrow();
            sonic.setCentreX((short) (placed.x() - 0x18));
            sonic.setCentreY((short) (placed.y() - 0x40));
            sonic.setAir(true);
            sonic.setXSpeed((short) 0);
            sonic.setGSpeed((short) 0);
            sonic.setYSpeed((short) 0x100);
            camera.updatePosition(true);
            world.reset(camera.getX());
            for (int i = 0; i < 60 && sonic.getAir(); i++) runner.stepIdleFrames(1);
            assertFalse(sonic.getAir(), "never landed on the bridge");
            runner.stepIdleFrames(3);                        // part way down: the sink is still running
            assertTrue(sonic.isOnObject());
            var bridge = assertInstanceOf(ObjBridge.class, world.getRidingObject(sonic));
            int hub = bridge.getSlotIndex();
            assertEquals(placed.x(), bridge.getX());
            assertEquals(hub, sonic.getInteractSlotIndex());
            List<String> logsAtCapture = logs(world);
            assertTrue(!logsAtCapture.isEmpty() && logsAtCapture.size() % 8 == 0, logsAtCapture.toString());

            world.setRewindInPlaceRestoreEnabledForTest(false);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var grab = rewind.capture();
            List<String> first = null;
            for (int pass = 0; pass < 3; pass++) {
                if (pass > 0) {
                    rewind.restore(grab);
                    var restored = assertInstanceOf(ObjBridge.class, world.getRidingObject(sonic));
                    assertNotSame(bridge, restored);
                    assertEquals(hub, restored.getSlotIndex());
                    assertEquals(hub, sonic.getInteractSlotIndex());
                    bridge = restored;
                    assertEquals(logsAtCapture, logs(world), "pass " + pass + " logs");
                }
                var trail = new ArrayList<String>();
                for (int frame = 0; frame < 24; frame++) {
                    runner.stepFrame(false, false, false, frame >= 12, false);   // walk along it after the sink
                    if (sonic.isOnObject()) assertSame(bridge, world.getRidingObject(sonic));
                    trail.add(sonic.getCentreX() + "," + sonic.getCentreY() + ":" + sonic.getYSubpixelRaw()
                            + " air=" + sonic.getAir() + " on=" + sonic.isOnObject() + " " + logs(world));
                }
                assertSame(bridge, world.getRidingObject(sonic));
                // BridgeCheckPlayer.NotStoodOn leaves obj.var_3d intact after jumping.
                runner.stepFrame(false, false, false, false, true);
                assertTrue(sonic.getAir());
                assertFalse(sonic.isOnObject());
                assertFalse(world.isRidingObject(sonic, bridge));
                assertEquals(hub, sonic.getInteractSlotIndex());
                if (first == null) first = trail;
                else assertEquals(first, trail, "pass " + pass);
            }
            assertTrue(first.stream().anyMatch(row -> row.contains("on=true")), first.toString());
        }
    }

    /** Identity kind and position of every live log, by slot. */
    private static List<String> logs(ObjectManager world) {
        var table = world.captureIdentityContext().requireIdentityTable();
        return world.getActiveObjects().stream().filter(ObjBridgePiece.class::isInstance)
                .map(o -> (AbstractObjectInstance) o).filter(o -> !o.isDestroyed())
                .sorted(java.util.Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .map(o -> {
                    var id = table.encodeObject(o);
                    assertNotNull(id);
                    assertEquals(ObjectRefKind.DYNAMIC, id.kind());
                    return o.getSlotIndex() + "@" + o.getX() + "," + o.getY();
                })
                .toList();
    }
}
