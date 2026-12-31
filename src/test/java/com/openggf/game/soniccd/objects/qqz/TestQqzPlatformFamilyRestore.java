package com.openggf.game.soniccd.objects.qqz;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The routine-made members of the swing ({@code SwingInit}, objects/r5/swing.asm:30-80), circle platform
 * ({@code CirclePlatformInit}, objects/r5/circle_platform.asm:23-69) and sine platform ({@code SinePlatformInit},
 * objects/r5/sine_platform.asm:25-86) survive a destructive world restore while the player rides one: the same
 * members return under their owner, the rider stays on the same member, and repeated restores replay the same
 * motion and carry.
 */
class TestQqzPlatformFamilyRestore {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void ridersKeepTheirRoutineMadePlatformAcrossDestructiveRestores() throws Exception {
        var disc = DISC.borrow();
        check(disc, CdStagePayload.R52A, 0x2A, ObjSwing.class);
        check(disc, CdStagePayload.R52C, 0x27, ObjCirclePlatform.class);
        check(disc, CdStagePayload.R52C, 0x29, ObjSinePlatform.class);
    }

    @Test
    void platformHeadsNeedOneDrawBeforeTheyCanSupportSonic() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R52C;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var player = GameServices.camera().getFocusedSprite();
            var world = GameServices.level().getObjectManager();
            int x = camera.getX() + 128;
            int y = camera.getY() + 112;
            var circle = new ObjCirclePlatform(new com.openggf.level.objects.ObjectSpawn(x, y, 0x27, 0, 0, false, 0));
            var sine = new ObjSinePlatform(new com.openggf.level.objects.ObjectSpawn(x, y, 0x29, 0, 0, false, 0));
            for (QqzObject head : List.<QqzObject>of(circle, sine)) {
                world.addDynamicObject(head);
                head.snapshotPreUpdatePosition();
                head.update(0, player);
                head.refreshPostCameraRenderState();
                assertFalse(head.solidRenderedOnScreen(), "init returns before DrawObject");
                head.snapshotPreUpdatePosition();
                head.update(1, player);
                head.refreshPostCameraRenderState();
                assertTrue(head.solidRenderedOnScreen(), "first motion ends in DrawObject");
            }
        }
    }

    private static void check(CdDiscDataSource disc, CdStagePayload payload, int id,
            Class<? extends QqzObject> type) throws Exception {
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = (AbstractPlayableSprite) camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);
            ObjectManager world = GameServices.level().getObjectManager();
            var placed = level.getObjects().stream().filter(o -> o.objectId() == id).findFirst().orElseThrow();
            sonic.setCentreX((short) placed.x());
            sonic.setCentreY((short) (placed.y() - 0x60));
            camera.updatePosition(true);
            world.reset(camera.getX());
            runner.stepIdleFrames(1);
            if (type == ObjSwing.class) {
                var links = world.getActiveObjects().stream().filter(ObjSwing.class::isInstance)
                        .map(ObjSwing.class::cast).filter(s -> s.mapFrame() == 1).toList();
                assertFalse(links.isEmpty());
                assertTrue(links.stream().noneMatch(s -> s.drawThisFrame), "SwingLinkInit returns before draw");
                assertTrue(links.stream().noneMatch(ObjSwing::solidRenderedOnScreen));
                runner.stepIdleFrames(1);
                assertTrue(links.stream().allMatch(s -> s.drawThisFrame), "SwingLinkUpdate draws next pass");
            } else {
                runner.stepIdleFrames(1);
            }

            QqzObject platform = null;
            for (int attempt = 0; attempt < 40 && platform == null; attempt++) {
                var target = topDynamicPlatform(world, type);
                assertNotNull(target, payload + " " + type.getSimpleName() + " made no routine members");
                sonic.setCentreX((short) target.getX());
                sonic.setCentreY((short) (target.getY() - target.solidYRadius() - sonic.getYRadius() - 1));
                sonic.setAir(true);
                sonic.setXSpeed((short) 0);
                sonic.setGSpeed((short) 0);
                sonic.setYSpeed((short) 0x100);
                runner.stepIdleFrames(2);
                if (world.getRidingObject(sonic) == target && !sonic.getAir()) platform = target;
            }
            assertNotNull(platform, payload + " rider never landed on a " + type.getSimpleName());
            int riddenSlot = platform.getSlotIndex();

            world.setRewindInPlaceRestoreEnabledForTest(false);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var grab = rewind.capture();
            var population = (ObjectManagerSnapshot) grab.get("object-manager");
            assertTrue(population.dynamicObjects().stream().anyMatch(child -> child.slotIndex() == riddenSlot));
            List<String> first = null;
            for (int pass = 0; pass < 3; pass++) {
                if (pass > 0) rewind.restore(grab);
                // Placed and runtime objects can both have DYNAMIC identities.
                // Only the placed head ranges out on camera distance. A companion
                // waits until its own turn finds the head missing from its slot.
                for (var actor : world.getActiveObjects()) {
                    if (!type.isInstance(actor)) continue;
                    var member = type.cast(actor);
                    var isChild = population.dynamicObjects().stream()
                            .anyMatch(child -> child.slotIndex() == member.getSlotIndex());
                    assertEquals(!isChild, member.despawnsByCheckObjDespawn(),
                            () -> type.getSimpleName() + " range deletion in slot " + member.getSlotIndex());
                }
                var members = world.getActiveObjects().stream().filter(type::isInstance).count();
                var log = new ArrayList<String>();
                log.add("members " + members);
                for (int frame = 0; frame < 24; frame++) {
                    runner.stepIdleFrames(1);
                    var ridden = world.getRidingObject(sonic);
                    log.add(sonic.getCentreX() + "," + sonic.getCentreY() + " " + sonic.getXSubpixelRaw() + " air="
                            + sonic.getAir() + " on=" + (ridden == null ? "-" : ridden.getClass().getSimpleName()
                            + ":" + ((AbstractObjectInstance) ridden).getSlotIndex()) + " " + family(world, type));
                }
                assertTrue(log.get(1).contains("on=" + type.getSimpleName() + ":" + riddenSlot + " "), payload + " pass " + pass
                        + " " + log.get(1));
                if (first == null) first = log;
                else assertEquals(first, log, payload + " " + type.getSimpleName() + " pass " + pass);
            }
            assertSame(sonic, camera.getFocusedSprite());
        }
    }

    private static QqzObject topDynamicPlatform(ObjectManager world, Class<? extends QqzObject> type) {
        QqzObject best = null;
        var members = world.rewindSnapshottable().capture().dynamicObjects();
        for (var object : world.getActiveObjects()) {
            if (!type.isInstance(object) || object.isDestroyed()) continue;
            var candidate = type.cast(object);
            if (members.stream().noneMatch(child -> child.slotIndex() == candidate.getSlotIndex())) continue;
            if (candidate instanceof ObjSwing swing && swing.mapFrame() != 2) continue;   // the swing's platform
            if (best == null || candidate.getY() < best.getY()) best = candidate;
        }
        return best;
    }

    private static String family(ObjectManager world, Class<? extends QqzObject> type) {
        return world.getActiveObjects().stream().filter(type::isInstance).map(o -> (QqzObject) o)
                .map(o -> ((AbstractObjectInstance) o).getSlotIndex() + "@" + o.getX() + ":" + o.xSubpixel()
                        + "," + o.getY() + ":" + o.ySubpixel())
                .sorted().toList().toString();
    }
}
