package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Spikebonker's body, pivot ({@code loc_91AD2}, sonic3k.asm:199086-199092) and collision head
 * ({@code loc_91BA8}, :199161-199190) are three SST objects. The head's pivot link and the
 * pivot's head link are structural: restore recreates both children from their captured
 * construction families, and the recreated head must follow the recreated pivot.
 */
class TestSpikebonkerMaceGraphRewind {
    private static final int OBJECT_X = 0x0200;
    private static final int OBJECT_Y = 0x0100;

    @Test
    void theRecreatedHeadRelinksToTheRecreatedPivotAndReplaysTheSameOrbit() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 1024, 1024, 0);
        ObjectManager manager = manager();
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        SpikebonkerBadnikInstance body = manager.createDynamicObject(() ->
                new SpikebonkerBadnikInstance(new ObjectSpawn(
                        OBJECT_X, OBJECT_Y, Sonic3kObjectIds.SPARKLE, 0x20, 0, false, 0)));
        body.update(0, null);
        body.refreshPostCameraRenderState();
        body.update(1, null);
        body.update(2, null);
        var mace = body.maceForTest();
        assertNotNull(mace, "precondition: the pivot exists");
        mace.update(2, null);
        var head = mace.headForTest();
        assertNotNull(head, "precondition: the pivot created its head");
        int frame = 3;
        for (int i = 0; i < 0x14; i++) {
            step(body, mace, head, frame++);
        }

        RewindRegistry registry = new RewindRegistry();
        registry.register(manager.rewindSnapshottable());
        CompositeSnapshot snapshot = registry.capture();
        int captureFrame = frame;
        List<String> expected = runForward(body, mace, head, captureFrame, 0x40);

        registry.restore(snapshot);

        var restoredBody = onlyLive(manager, SpikebonkerBadnikInstance.class);
        var restoredMace = onlyLive(manager, SpikebonkerBadnikInstance.SpikebonkerMace.class);
        var restoredHead = onlyLive(manager, SpikebonkerBadnikInstance.SpikebonkerMaceHead.class);
        assertNotSame(mace, restoredMace, "restore recreates the pivot");
        assertNotSame(head, restoredHead, "restore recreates the head");
        assertSame(restoredMace, restoredBody.maceForTest(), "the body relinks the recreated pivot");
        assertSame(restoredHead, restoredMace.headForTest(), "the pivot relinks the recreated head");

        List<String> replay = runForward(restoredBody, restoredMace, restoredHead, captureFrame, 0x40);
        assertEquals(expected, replay, "the head must follow the restored pivot's orbit");
    }

    private static List<String> runForward(SpikebonkerBadnikInstance body,
                                           SpikebonkerBadnikInstance.SpikebonkerMace mace,
                                           SpikebonkerBadnikInstance.SpikebonkerMaceHead head,
                                           int startFrame, int frames) {
        List<String> trace = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            step(body, mace, head, startFrame + i);
            trace.add(body.getX() + "," + body.getY() + "|" + mace.angleForTest() + ","
                    + mace.slamOffsetForTest() + "|" + head.getX() + "," + head.getY()
                    + "," + head.getCollisionFlags());
        }
        return trace;
    }

    private static void step(SpikebonkerBadnikInstance body,
                             SpikebonkerBadnikInstance.SpikebonkerMace mace,
                             SpikebonkerBadnikInstance.SpikebonkerMaceHead head, int frame) {
        body.update(frame, null);
        mace.update(frame, null);
        head.update(frame, null);
    }

    private static <T extends ObjectInstance> T onlyLive(ObjectManager manager, Class<T> type) {
        List<T> matches = manager.getActiveObjects().stream()
                .filter(type::isInstance)
                .map(type::cast)
                .filter(object -> !object.isDestroyed())
                .toList();
        assertEquals(1, matches.size(), "restore must leave exactly one live " + type.getSimpleName());
        return matches.getFirst();
    }

    private static ObjectManager manager() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var services = new TestObjectServices();
        services.withCamera(camera).withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        return manager;
    }
}
