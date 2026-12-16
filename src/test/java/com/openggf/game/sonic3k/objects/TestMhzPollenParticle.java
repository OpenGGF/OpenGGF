package com.openggf.game.sonic3k.objects;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestMhzPollenParticle {
    @Test
    void aLevelBurstStillAcceleratesBeforeSwitchingToDrift() {
        // The first and fourth entries of word_3DB50 can cancel the
        // entire upward impulse. The rising routine still runs once.
        var particle = new MhzPollenParticleInstance(128, 64, 0x81, 0, 3, 0x40,
                MhzPollenParticleInstance.ArtMode.POLLEN, true);
        particle.update(1, null);
        assertEquals(64, particle.getY());
        assertEquals(12, particle.getVelocityY());
        particle.update(2, null);
        assertEquals(0x100, particle.getVelocityX(), "keep the burst angle on entry to drift");
        assertEquals(15, particle.getVelocityY());

        // Position uses the old speed, then the floating routine adds 3.
        // After ten floating passes 10 * 12 + 45 * 3 = 255 subpixels.
        for (int i = 3; i <= 11; i++) particle.update(i, null);
        assertEquals(64, particle.getY());
        particle.update(12, null);
        assertEquals(65, particle.getY());
    }
}
