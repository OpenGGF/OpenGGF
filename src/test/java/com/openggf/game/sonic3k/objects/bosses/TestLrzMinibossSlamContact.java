package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.GameStateManager;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestLrzMinibossSlamContact {
    @Test
    void impactResolvesSolidContactOnTheFollowingDispatch() {
        TestEnvironment.resetAll();
        SessionManager.clear();
        var camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x2C00);
        camera.setY((short) 0x0710);
        var boss = new LrzMinibossInstance(new ObjectSpawn(0x2CA8, 0x0810, 0x9D, 0, 0, false, 0));
        var sidekick = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        sidekick.setGameRulesForTest(GameRules.SONIC_3K);
        var services = new TestObjectServices().withCamera(camera)
                .withGameModule(new Sonic3kGameModule())
                .withGameState(new GameStateManager())
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withSidekicks(List.of(sidekick))
                .withIsolatedObjectManager();
        boss.setServices(services);
        var manager = services.objectManager();
        manager.addDynamicObject(boss);

        int frame = 0;
        while (!boss.isArenaGateComplete() && frame < 600) {
            boss.update(frame++, null);
        }
        assertTrue(boss.isArenaGateComplete());
        while (boss.getState().routine != 0x10 && frame < 1200) {
            boss.update(frame++, null);
        }
        assertEquals(0x10, boss.getState().routine);
        boss.update(frame++, null);
        boss.update(frame++, null);
        assertEquals(0x10, boss.getState().routine);

        var sonic = new Sonic("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) (boss.getX() + 0x60));
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.applyCustomRadii(9, 15);
        sidekick.setCentreX((short) (boss.getX() - 0x1B));
        short airborneY = (short) (boss.getY() - 6);
        sidekick.setCentreY(airborneY);
        sidekick.setAir(true);
        sidekick.setHurt(true);
        sidekick.setXSpeed((short) -0x200);
        sidekick.setYSpeed((short) -0x3D0);

        manager.update(0x2C00, sonic, List.of(sidekick), frame++, false, true, false);
        assertEquals(0x12, boss.getState().routine);
        assertEquals(airborneY, sidekick.getCentreY(), "loc_786EA installs the slam on impact");

        manager.update(0x2C00, sonic, List.of(sidekick), frame, false, true, false);
        assertEquals(boss.getY() - 20, sidekick.getCentreY(),
                "the next dispatch executes loc_7871A and resolves SolidObjectFull");
    }
}
