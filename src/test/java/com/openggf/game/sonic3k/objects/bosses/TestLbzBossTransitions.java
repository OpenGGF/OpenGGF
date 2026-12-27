package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestLbzBossTransitions {
    private final LbzEndBossInstance boss = new LbzEndBossInstance(new ObjectSpawn(128, 128, 0, 0, 0, false, 0));

    @Test
    void expiredHitFlashPreservesTheNewCollisionShape() throws Exception {
        set("collisionBackup", 0x18);
        set("collisionFlags", 0x0F);
        set("hitFlashActive", true);
        boss.getState().invulnerabilityTimer = 1;
        step("updateHitFlash");
        assertEquals(0x0F, boss.getCollisionFlags());
    }

    private void set(String name, Object value) throws Exception {
        var field = LbzEndBossInstance.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(boss, value);
    }

    private void step(String name) throws Exception {
        var method = LbzEndBossInstance.class.getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(boss);
    }
}
