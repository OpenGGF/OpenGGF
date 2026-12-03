package com.openggf.game.sonic3k.objects;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.resources.KosinskiModuleQueue;

/** An isolated MHZ object fixture with a physical queue and two valid test archives. */
class MhzMinibossTestServices extends StubObjectServices {
    // KosM size word, followed by two literal bytes and the Kosinski terminator.
    private static final byte[] ARCHIVE = {0, 2, 0x0B, 0, 0, 0, 0, 0, 0};
    private static final Rom ART_ROM = romWithPalette(new byte[32]);

    private final KosinskiModuleQueue artQueue = new KosinskiModuleQueue();

    static Rom romWithPalette(byte[] palette) {
        byte[] bytes = new byte[Sonic3kConstants.ART_KOSM_MHZ_MINIBOSS_LOG_ADDR + ARCHIVE.length];
        System.arraycopy(ARCHIVE, 0, bytes, Sonic3kConstants.ART_KOSM_MHZ_MINIBOSS_ADDR, ARCHIVE.length);
        System.arraycopy(ARCHIVE, 0, bytes, Sonic3kConstants.ART_KOSM_MHZ_MINIBOSS_LOG_ADDR, ARCHIVE.length);
        System.arraycopy(palette, 0, bytes, Sonic3kConstants.PAL_MHZ_MINIBOSS_ADDR, palette.length);
        return Rom.fromReader(new RomByteReader(bytes), "MHZ miniboss test archives");
    }

    @Override public KosinskiModuleQueue kosinskiModuleQueue() { return artQueue; }
    @Override public Rom rom() { return ART_ROM; }
}
