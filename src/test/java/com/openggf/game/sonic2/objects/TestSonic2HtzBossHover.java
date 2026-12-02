package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.bosses.Sonic2HTZBossInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestSonic2HtzBossHover {
    @Test
    void firstHoverPassUsesCosineFromTheRiseHeight() {
        var boss = newBoss();

        // Obj52_Init (s2.asm:64266-64296) returns before the first movement.
        boss.update(1, null);
        assertEquals(0x0580, boss.getY());
        for (int tick = 2; tick <= 151; tick++) {
            boss.update(tick, null);
        }
        assertEquals(0x04FC, boss.getY());

        boss.update(152, null);
        assertEquals(0x04FD, boss.getY(),
                "Obj52_Mobile_Hover adds CalcSine's cosine at phase 4 shifted right by 7");
        for (int tick = 153; tick <= 176; tick++) {
            boss.update(tick, null);
        }
        assertEquals(0x04FA, boss.getY(), "At phase $64 the signed hover offset is -2");
    }

    @Test
    void flamethrowerAttemptLeavesTheHoverPhasePendingForTheNextPass() {
        var boss = newBoss();
        // Obj52_Mobile_Flamethrower (s2.asm:64351-64375) bypasses the hover
        // on the allocation attempt. It reaches the same join if no slot is free.
        // Start from the visible rise-to-hover transition so birth timing
        // does not affect the check for the skipped hover pass.
        int tick = 1;
        while (boss.getY() > 0x04FC && tick <= 151) {
            boss.update(tick++, null);
        }
        assertEquals(0x04FC, boss.getY());
        for (int hoverPass = 1; hoverPass <= 107; hoverPass++) {
            boss.update(tick++, null);
        }
        assertEquals(0x04FA, boss.getY(), "The last -2 cosine sample precedes the next player touch");
        boss.update(tick, null);
        assertEquals(0x04FB, boss.getY(), "The next object pass publishes the -1 cosine sample");
    }

    private static Sonic2HTZBossInstance newBoss() {
        var boss = new Sonic2HTZBossInstance(
                new ObjectSpawn(0x3040, 0x0580, Sonic2ObjectIds.HTZ_BOSS, 0, 0, false, 0));
        boss.setServices(new StubObjectServices());
        return boss;
    }
}
