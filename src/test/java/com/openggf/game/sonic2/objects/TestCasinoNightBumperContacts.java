package com.openggf.game.sonic2.objects;

import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseListener;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCasinoNightBumperContacts {
    @ParameterizedTest
    @ValueSource(ints = {0x44, 0xD7, 0xD8})
    void onlyTheContactingPlayersBounceOnTheObjectPass(int id) {
        var main = new TestablePlayableSprite("sonic", (short) 40, (short) 80);
        var second = new TestablePlayableSprite("tails", (short) 60, (short) 80);
        var third = new TestablePlayableSprite("knuckles", (short) 88, (short) 80);
        third.setCpuControlled(true);
        var camera = new Camera();
        camera.setFocusedSprite(main);
        var renderer = org.mockito.Mockito.mock(ObjectRenderManager.class);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return renderer; }
        }.withCamera(camera).withGameState(new GameStateManager())
                .withSidekicks(List.of(second, third));
        var objects = new ObjectManager(List.of(), null, 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        var spawn = new ObjectSpawn(100, 100, id, 0, 0, false, 0);
        AbstractObjectInstance bumper = objects.createDynamicObject(() -> switch (id) {
            case 0x44 -> new BumperObjectInstance(spawn, "round");
            case 0xD7 -> new HexBumperObjectInstance(spawn, "hex");
            default -> new BonusBlockObjectInstance(spawn, "bonus");
        });
        var touch = (TouchResponseListener) bumper;
        touch.onTouchResponse(third, null, 1);
        assertFalse(third.getAir());
        bumper.update(1, main);
        assertFalse(main.getAir());
        assertFalse(second.getAir());
        assertTrue(third.getAir());

        // A human P2 still owns the second slot, even during P3's block cooldown.
        touch.onTouchResponse(second, null, 2);
        bumper.update(2, main);
        assertFalse(main.getAir());
        assertTrue(second.getAir());
    }
}
