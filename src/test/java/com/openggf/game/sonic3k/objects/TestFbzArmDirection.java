package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestFbzArmDirection {
    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void firstTimedWaveMovesLeftAtEqualityAndRightOnePixelBeyondIt(int offset) {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_FBZ, 1).build();
        var player = fixture.sprite();
        var objects = GameServices.level().getObjectManager();
        var camera = objects.getObjectServices().camera();
        camera.setXCopy((short) 0x32C0);
        camera.setYCopy((short) 0x600);
        var boss = objects.createDynamicObject(() -> new FbzEndBossInstance(
                new ObjectSpawn(0x3360, 0x6D8, FbzEndBossInstance.OBJECT_ID, 0, 0, false, 0)));
        player.setAir(true); // Keep clear of the grounded weapon trigger.
        int waves = 0;
        int left = 0;
        int right = 0;
        int elapsed = 0;
        for (int tick = 0; tick < 600; tick++) {
            if (boss.arms().size() == 2) {
                int midpoint = (boss.arm(0).getX() + boss.arm(1).getX()) >> 1;
                player.setCentreX((short) (midpoint + offset));
            }
            boolean wasActive = boss.isArmTriggerActive();
            boss.update(tick, player);
            if (!wasActive && boss.isArmTriggerActive() && ++waves == 2) {
                left = boss.arm(0).getX();
                right = boss.arm(1).getX();
            }
            for (var arm : boss.arms()) arm.update(tick, player);
            if (waves == 2 && ++elapsed == 17) {
                int movement = offset == 0 ? -8 : 8;
                assertEquals(left + movement, boss.arm(0).getX());
                assertEquals(right + movement, boss.arm(1).getX());
                return;
            }
        }
        fail("The descent and opening rotation did not reach the first timed wave");
    }
}
