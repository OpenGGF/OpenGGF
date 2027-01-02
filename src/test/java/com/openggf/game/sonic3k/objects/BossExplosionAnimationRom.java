package com.openggf.game.sonic3k.objects;

import com.openggf.data.Rom;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;

/** Only the animation used by live S3K boss explosion children in cartridge-free tests. */
public final class BossExplosionAnimationRom extends Rom {
    // AniRaw_BossExplosion (sonic3k.asm:176967-176968). The final callback retires the child.
    private static final byte[] ANIMATION = {
            0, 0, 0, 1, 1, 1, 2, 2, 3, 3, 4, 4, 5, 4, (byte) 0xF4
    };

    /** Keep real cartridge reads in the integration cases that share these rooms. */
    static void supplyIfMissing(TestObjectServices services) {
        if (services.rom() == null) services.withRom(new BossExplosionAnimationRom());
    }

    @Override
    public byte readByte(long offset) {
        return ANIMATION[Math.toIntExact(offset - Sonic3kConstants.ANI_RAW_BOSS_EXPLOSION_ADDR)];
    }
}
