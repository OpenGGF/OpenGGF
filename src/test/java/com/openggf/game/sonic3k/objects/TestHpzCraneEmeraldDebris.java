package com.openggf.game.sonic3k.objects;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameRng;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

@RequiresRom(SonicGame.SONIC_3K)
class TestHpzCraneEmeraldDebris {
    @Test
    void firstSparkleScattersOnCreationAndSecondFourTurnsLater() throws IOException {
        var rng = new GameRng(GameRng.Flavour.S3K, 0);
        var services = new TestObjectServices().withRng(rng)
                .withRomReader(RomByteReader.fromRom(TestEnvironment.currentRom()));
        var first = sparkle(services, 0);
        var second = sparkle(services, 2);

        // loc_6518A falls through loc_651AC to loc_651B4 (sonic3k.asm:133041-133072).
        // hpz22_completerun, rows 13586 and 13590, starting with a clear seed.
        for (int turn = 0; turn < 4; turn++) {
            first.update(turn, null);
            second.update(turn, null);
            assertEquals(0x8010B493L, rng.getSeed());
            assertEquals(5680, first.getX());
            assertEquals(869, first.getY());
            assertEquals(5696, second.getX());
            assertEquals(856, second.getY());
        }

        first.update(4, null);
        second.update(4, null);
        assertEquals(0x6E37EB8BL, rng.getSeed());
        assertEquals(5719, second.getX());
        assertEquals(840, second.getY());
    }

    private static HpzCraneEmeraldDebrisObjectInstance sparkle(TestObjectServices services, int subtype) {
        var sparkle = new HpzCraneEmeraldDebrisObjectInstance(
                new ObjectSpawn(5696, 808, 0, subtype, 0, false, 0), null,
                HpzCraneEmeraldDebrisObjectInstance.KIND_SPARKLE);
        sparkle.setServices(services);
        return sparkle;
    }
}
