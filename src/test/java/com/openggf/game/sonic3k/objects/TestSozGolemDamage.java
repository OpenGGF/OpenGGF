package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestSozGolemDamage {
    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void damageUsesThePlayerSelectedByTheHeadContact(int property) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_SOZ, 0, settings);
            for (int i = 0; i < 180; i++) session.step(null);
            var player = session.player();
            var objects = GameServices.level().getObjectManager();
            var services = objects.getObjectServices();
            var tails = assertInstanceOf(AbstractPlayableSprite.class, services.playerQuery().nativeP2OrNull());
            player.setRingCount(property == 1 ? 3 : 0);
            var spawn = new ObjectSpawn(0x439D, 0x9F7, 0x97, 0, 0, false, 0);
            var boss = ObjectConstructionContext.construct(services, () -> new SozMinibossInstance(spawn));
            var head = ObjectConstructionContext.construct(services,
                    () -> new SozMinibossChild(spawn, boss, SozMinibossChild.HITBOX, 0));
            boss.setServices(services);
            boss.x = player.getCentreX() + 12;
            boss.y = player.getCentreY() + 44;
            head.setServices(services);
            var vulnerable = SozMinibossInstance.class.getDeclaredField("vulnerable");
            vulnerable.setAccessible(true);
            vulnerable.setBoolean(boss, true);
            head.update(1, player);
            head.update(2, player);
            assertEquals(0xD7, head.getCollisionFlags());
            for (var actor : java.util.List.of(player, tails)) {
                actor.setAnimationId(0);
                actor.setDoubleJumpFlag(0);
                actor.setCentreX((short) head.getX());
                actor.setCentreY((short) (head.getY() - 16));
            }
            if ((property & 1) != 0) head.onTouchResponse(player, null, 3);
            if ((property & 2) != 0) head.onTouchResponse(tails, null, 3);
            assertEquals(property, head.getCollisionProperty());
            head.update(3, player);
            assertFalse(tails.getDead());
            assertFalse(player.getDead());
            assertEquals(property == 1, player.isHurt());
            assertEquals(property != 1, tails.isHurt());
            // The spill owner has a slot but hasn't had its turn to emit rings.
            if (property == 1) assertEquals(3, player.getRingCount());
            session.step(null);
            assertEquals(0, player.getRingCount());
            assertEquals(property == 1 ? 3 : 0, objects.activeObjectsOfType(LostRingObjectInstance.class).size());
        }
    }
}
