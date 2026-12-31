package com.openggf.game.sonic3k.objects;

import com.openggf.data.Rom;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.objects.TestObjectServices;

/** The explosion child's animation and slot lifetime are part of the defeat sequence. */
final class BossExplosionTestRom extends Rom {
    /** {@code AniRaw_BossExplosion} (sonic3k.asm:176967). */
    private static final byte[] ANI_RAW_BOSS_EXPLOSION = {
            0, 0, 0, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5, 4, (byte) 0xF4
    };

    /** Keep real cartridge reads in the integration cases that share these rooms. */
    static void supplyIfMissing(TestObjectServices services) {
        if (services.rom() == null) services.withRom(new BossExplosionTestRom());
    }

    @Override
    public byte readByte(long address) {
        // Reject every other read so a new cartridge dependency cannot silently read zeroes.
        return ANI_RAW_BOSS_EXPLOSION[Math.toIntExact(address - Sonic3kConstants.ANI_RAW_BOSS_EXPLOSION_ADDR)];
    }
}
