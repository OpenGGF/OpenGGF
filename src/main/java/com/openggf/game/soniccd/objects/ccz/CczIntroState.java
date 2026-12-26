package com.openggf.game.soniccd.objects.ccz;

import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageCatalogue;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.level.objects.ObjectServices;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Act 1 Present chase shares {@code amy_captured} between Amy, Metal Sonic
 * and the spikes (objects/r3/intro.asm:204-209). The program clears it before
 * R31 starts. CczPlayerProfile records the flag for the loaded stage.
 */
public final class CczIntroState {
    private static final Map<CdLevel, CczIntroState> STATES = new WeakHashMap<>();

    private boolean amyCaptured;

    /**
     * {@code AmyRoseLoadPalette} (objects/r3/intro.asm:478-496): sixteen words of {@code AmyRosePalette} (stage file) into palette
     * line 1, every frame Amy's init runs.
     */
    static void loadAmyPalette(ObjectServices services, CdLevel level, CdObjectArtProvider art) {
        int table = CczObjectCatalogue.offset(level.payload(), "amyRosePalette");
        if (table < 0 || art == null) return;
        byte[] bytes = new byte[32];
        for (int i = 0; i < 32; i++) bytes[i] = (byte) art.image().u8(table + i);
        services.updatePalette(1, bytes);
    }

    private CczIntroState() { }

    /** The flag holder of {@code level}, created on first use. */
    public static synchronized CczIntroState of(CdLevel level) {
        return STATES.computeIfAbsent(level, l -> new CczIntroState());
    }

    /** {@code amy_captured}. */
    public boolean amyCaptured() { return amyCaptured; }

    /** Restores the flag alone. The palette owner restores the colors. */
    public void restoreAmyCaptured(boolean captured) { amyCaptured = captured; }

    /** MetalSonicCaptureAmy (objects/r3/intro.asm:204-208). */
    void captureAmy(ObjectServices services, CdLevel level, CdObjectArtProvider art) {
        amyCaptured = true;
        var progress = com.openggf.game.soniccd.timetravel.CdTimeTravel.of(services.gameModule());
        if (progress != null) progress.markAmyCaptured();
        // PaletteTable (Level/Collision Chaos/Palette Data (Act 1 Present).asm:24-26) points to StagePalette.
        int table = CdStageCatalogue.entry(level.payload()).paletteTable();
        services.updatePalette(1, art.image().paletteEntryFirstLine(table, 4));
    }
}
