package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.resources.KosinskiModuleQueue;

/** Isolated MHZ end-boss fixture with a physical art queue and valid archives. */
public class MhzEndBossTestServices extends StubObjectServices {
    // KosM size word, followed by two literal bytes and the Kosinski terminator.
    private static final byte[] TEST_ARCHIVE = {0, 2, 0x0B, 0, 0, 0, 0, 0, 0};
    private static final Rom ART_ROM = romWithPalettes(new byte[32], new byte[64]);

    private final KosinskiModuleQueue artQueue = new KosinskiModuleQueue();

    public static Rom romWithPalettes(byte[] bossPalette, byte[] springPalette) {
        int art = Sonic3kConstants.ART_KOSM_MHZ_END_BOSS_ADDR;
        byte[] bytes = new byte[art + TEST_ARCHIVE.length];
        System.arraycopy(TEST_ARCHIVE, 0, bytes, art, TEST_ARCHIVE.length);
        System.arraycopy(TEST_ARCHIVE, 0, bytes, Sonic3kConstants.ART_KOSM_MHZ_END_BOSS_SPIKES_ADDR,
                TEST_ARCHIVE.length);
        System.arraycopy(bossPalette, 0, bytes, Sonic3kConstants.PAL_MHZ_END_BOSS_ADDR, bossPalette.length);
        System.arraycopy(springPalette, 0, bytes, Sonic3kConstants.PAL_MHZ1_LINE3_ADDR, springPalette.length);
        return Rom.fromReader(new RomByteReader(bytes), "MHZ end-boss test archive");
    }

    @Override public KosinskiModuleQueue kosinskiModuleQueue() { return artQueue; }
    @Override public Rom rom() { return ART_ROM; }
}
