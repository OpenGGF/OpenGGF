package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TestShooterHold {
    @ParameterizedTest
    @ValueSource(ints = {0x40, 0x41, 0x44})
    void shooterPosesAndPairedShotsRepeatAfterCooldown(int subtype) throws Exception {
        var item = new HtzFireShooterObjectInstance(new ObjectSpawn(160, 112, 0x20, subtype, 0, false, 0));
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        item.setServices(services);
        var frame = HtzFireShooterObjectInstance.class.getDeclaredField("animFrame");
        frame.setAccessible(true);
        int period = 33 + ((subtype & 15) << 4);
        for (int cycle = 0; cycle < 2; cycle++) {
            for (int tick = 1; tick <= period; tick++) {
                item.update(cycle * period + tick, null);
                // Ani_obj20 (s2.asm:49090-49097) leaves the pose alone on both $FC and $FD.
                int pose = tick <= 12 ? 2 : tick <= 25 ? 3 : tick <= 38 ? 4 : 5;
                assertEquals(pose, frame.getInt(item), "cycle " + cycle + ", tick " + tick);
                verify(services, times(cycle + (tick >= 33 ? 1 : 0))).playSfx(Sonic2Sfx.ARROW_FIRING.id);
            }
        }
    }
}
