package com.openggf.level.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.objects.AizMinibossBodyChild;
import com.openggf.game.sonic3k.objects.AizMinibossCutsceneInstance;
import com.openggf.game.sonic3k.objects.AizMinibossFlameChild;
import com.openggf.game.sonic3k.objects.AizMinibossInstance;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestFireBreathTouch {
    @Test
    void tailsFliesThroughTheWaitBeforeTheFirstDropPublishesTouch() throws Exception {
        var config = GameServices.configuration();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        var fixture = postFireApproach();
        var player = fixture.sprite();
        var objects = GameServices.level().getObjectManager();
        // Run into the arena, jump and keep tapping flight under Fire Breath.
        int jump = -1;
        boolean flewThrough = false;
        for (int i = 0; i < 400; i++) {
            int dx = 0x11F0 - player.getCentreX();
            if (jump < 0 && dx < 85) jump = i;
            int age = i - jump;
            fixture.stepFrame(false, false, dx < -6, dx > 6,
                    jump >= 0 && (age < 22 || (age > 23 && age % 4 == 0)));
            var boss = active(AizMinibossInstance.class);
            if (boss == null) continue;
            if (boss.getY() == 0x289) {
                assertEquals(6, boss.getState().hitCount, "hit before the first drop step");
                if (player.getCentreY() <= boss.getY() && Math.abs(dx) < 24) flewThrough = true;
                if (boss.getState().routine == 6) {
                    // StartDrop has created the touch child but hasn't moved the parent yet.
                    assertFalse(objects.getTouchResponseObjects().contains(boss));
                    assertTrue(objects.getTouchResponseObjects().stream().anyMatch(AizMinibossBodyChild.class::isInstance));
                }
            } else {
                assertTrue(flewThrough, "flight crossed the waiting boss");
                assertTrue(objects.getTouchResponseObjects().contains(boss));
                return;
            }
        }
        fail("Fire Breath never descended");
    }

    @Test
    void escapeCallbackStillPublishesButTheNextMoveOnlyDraws() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).withSkippedZoneIntro()
                .startPosition((short) 0x2FB8, (short) 0x36B).startPositionIsCentre().build();
        var objects = GameServices.level().getObjectManager();
        for (int i = 0; i < 650; i++) {
            fixture.stepIdleFrames(1);
            var boss = active(AizMinibossCutsceneInstance.class);
            if (boss == null || boss.getState().routine != 10) continue;
            assertTrue(objects.getTouchResponseObjects().contains(boss));
            fixture.stepIdleFrames(1);
            assertFalse(objects.getTouchResponseObjects().contains(boss));
            assertTrue(objects.getTouchResponseObjects().stream().anyMatch(AizMinibossBodyChild.class::isInstance));
            return;
        }
        fail("Fire Breath never left");
    }

    @Test
    void deathRetiresTheBodyButAnExistingFlameFinishesItsOwnAttack() throws Exception {
        var fixture = postFireApproach();
        var objects = GameServices.level().getObjectManager();
        for (int i = 0; i < 700; i++) {
            fixture.sprite().setInvulnerableFrames(30);
            fixture.stepFrame(false, false, false, true, false);
            var flame = active(AizMinibossFlameChild.class);
            if (flame == null) continue;
            var boss = active(AizMinibossInstance.class);
            boss.getState().hitCount = 1;
            boss.onPlayerAttack(fixture.sprite(), null);
            fixture.stepIdleFrames(2);
            assertFalse(objects.getTouchResponseObjects().contains(boss));
            assertFalse(objects.getTouchResponseObjects().stream().anyMatch(AizMinibossBodyChild.class::isInstance));
            assertFalse(objects.getTouchResponseObjects().contains(flame));
            fixture.stepIdleFrames(12);
            assertTrue(objects.getTouchResponseObjects().contains(flame));
            return;
        }
        fail("Fire Breath never breathed fire");
    }

    private static HeadlessTestFixture postFireApproach() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 1)
                .startPosition((short) 0xF60, (short) 0x2FB).startPositionIsCentre().build();
        GameServices.level().setApparentAct(0);
        return fixture;
    }

    private static <T> T active(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(type::isInstance).map(type::cast).findFirst().orElse(null);
    }
}
