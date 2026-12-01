package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.bosses.Sonic2HTZBossInstance;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestSonic2HtzBossHover {
    @Test
    void firstHoverPassUsesCosineFromTheRiseHeight() {
        var boss = new Sonic2HTZBossInstance(
                new ObjectSpawn(0x3040, 0x0580, Sonic2ObjectIds.HTZ_BOSS, 0, 0, false, 0));
        // The right-side ascent reduces Y by $E0 per pass until its high word is $4FC.
        for (int tick = 1; tick <= 150; tick++) {
            boss.update(tick, null);
        }
        assertEquals(0x04FC, boss.getY());

        boss.update(151, null);
        assertEquals(0x04FD, boss.getY(),
                "Obj52_Mobile_Hover adds CalcSine's cosine at phase 4 shifted right by 7");
        for (int tick = 152; tick <= 175; tick++) {
            boss.update(tick, null);
        }
        assertEquals(0x04FA, boss.getY(), "At phase $64 the signed hover offset is -2");
    }
}
