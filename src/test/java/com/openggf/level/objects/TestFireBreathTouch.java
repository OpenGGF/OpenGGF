package com.openggf.level.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.objects.AizMinibossBodyChild;
import com.openggf.game.sonic3k.objects.AizMinibossInstance;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestFireBreathTouch {
    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void tailsFliesThroughTheWaitBeforeTheFirstDropPublishesTouch(boolean hosted, boolean racing) throws Exception {
        var config = GameServices.configuration();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        var fixture = postFireApproach();
        if (hosted) {
            // Boss Rush and solo Time Attack both use this restart policy.
            var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
            SessionManager.getCurrentGameplayMode().beginSceneRun(policy, 0, 0, racing);
        }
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
                if (racing && boss.getState().hitCount == 5) {
                    assertEquals(4, boss.getState().routine, "published races hit Fire Breath during the wait");
                    return;
                }
                assertEquals(6, boss.getState().hitCount, "hit before the first drop step");
                if (player.getCentreY() <= boss.getY() && Math.abs(dx) < 24) flewThrough = true;
                if (boss.getState().routine == 6) {
                    // StartDrop has created the touch child but hasn't moved the parent yet.
                    assertFalse(objects.getTouchResponseObjects().contains(boss));
                    assertTrue(objects.getTouchResponseObjects().stream().anyMatch(AizMinibossBodyChild.class::isInstance));
                }
            } else {
                assertFalse(racing, "published races hit the waiting boss");
                assertTrue(flewThrough, "flight crossed the waiting boss");
                assertTrue(objects.getTouchResponseObjects().contains(boss));
                return;
            }
        }
        fail("Fire Breath never descended");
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
