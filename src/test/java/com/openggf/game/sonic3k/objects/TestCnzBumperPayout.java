package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestCnzBumperPayout {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
    private final GameStateManager score = new GameStateManager();
    private ObjectManager objects;

    @AfterEach
    void resetCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private void scroll(int x) {
        camera.setX((short) x);
        objects.update(x, player, List.of(), 10, false);
    }

    private CnzBumperObjectInstance bumper() {
        return objects.getActiveObjects().stream().filter(CnzBumperObjectInstance.class::isInstance)
                .map(CnzBumperObjectInstance.class::cast).findFirst().orElseThrow();
    }

    private void load(List<ObjectSpawn> entries) {
        var renderer = mock(ObjectRenderManager.class, RETURNS_DEEP_STUBS);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return renderer; }
        }.withGameModule(new Sonic3kGameModule()).withGameState(score).withCamera(camera);
        var registry = new Sonic3kObjectRegistry() {
            @Override protected int currentRomZoneId() { return Sonic3kZoneIds.ZONE_CNZ; }
        };
        objects = new ObjectManager(entries, registry, 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        scroll(0);
    }

    @Test
    void unplacedBumperStillCapsTheScoreLocally() {
        load(List.of());
        var dynamic = objects.createDynamicObject(() -> new CnzBumperObjectInstance(
                new ObjectSpawn(128, 128, Sonic3kObjectIds.BUMPER, 0, 0, false, 128)));
        for (int tick = 1; tick <= 11; tick++) {
            dynamic.onTouchResponse(player, null, tick);
            dynamic.update(tick, player);
        }
        assertEquals(100, score.getScore());
    }

    @Test
    void tenthPayoutSurvivesUnloadingAndRewind() {
        load(List.of(new ObjectSpawn(128, 128, Sonic3kObjectIds.BUMPER, 0x40, 0, false, 128)));
        var first = bumper();
        for (int tick = 1; tick <= 9; tick++) {
            first.onTouchResponse(player, null, tick);
            first.update(tick, player);
        }
        assertEquals(90, score.getScore());
        for (int x = 0x80; x <= 0x400; x += 0x80) scroll(x);
        assertFalse(objects.getActiveObjects().contains(first));
        var away = objects.rewindSnapshottable().capture();
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                camera.setX((short) 0x400);
                objects.rewindSnapshottable().restore(away);
            }
            for (int x = 0x380; x >= 0; x -= 0x80) scroll(x);
            var reloaded = bumper();
            assertNotSame(first, reloaded);
            int before = score.getScore();
            reloaded.onTouchResponse(player, null, 10);
            reloaded.update(10, player);
            assertEquals(before + 10, score.getScore());
            clearInvocations(player);
            reloaded.onTouchResponse(player, null, 11);
            reloaded.update(11, player);
            verify(player).setAir(true);
            assertEquals(before + 10, score.getScore());
        }
    }
}
