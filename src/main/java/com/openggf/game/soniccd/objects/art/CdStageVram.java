package com.openggf.game.soniccd.objects.art;

import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.level.Pattern;
import com.openggf.level.resources.PlcParser;

import java.io.IOException;
import java.util.BitSet;

/**
 * The stage's object tiles, indexed by VRAM tile number, as the level's pattern load cues
 * leave them. {@code LevelStart} decodes the level PLC and PLC 1 (the standard object art)
 * with {@code LoadPLCImm} before the first frame (Level/Main.asm:156-166;
 * Functions (General).asm:794); later cues go through {@code LoadPLC}/{@code ProcessPLCs}
 * (Functions (General).asm:588-695) and their owners load them here by ID. The PLC format
 * is the shared one ({@link PlcParser}); entry addresses are main-CPU pointers into the
 * stage file. The queued decode budget is not modelled: a cue's tiles are present once
 * it is requested.
 */
public final class CdStageVram {
    /** 64 KB of VRAM in 32-byte tiles. */
    public static final int TILE_COUNT = 0x800;

    // Section art starts from the same loaded tiles and replaces a few of
    // them. A private tile can be shared until a write replaces that slot.
    // Once tile() hands a mutable pattern to a caller, it stays local to this
    // image. The caller can still edit it or observe a later PLC write.
    private final Pattern[] tiles;
    private final BitSet exposed = new BitSet();

    public CdStageVram() {
        tiles = new Pattern[TILE_COUNT];
    }

    private CdStageVram(CdStageVram source) {
        tiles = source.tiles.clone();
        for (int i = source.exposed.nextSetBit(0); i >= 0; i = source.exposed.nextSetBit(i + 1)) {
            tiles[i] = source.copyTile(i);
        }
    }

    /** Decodes every Nemesis entry of PLC {@code plcId} into its VRAM tiles. */
    public void loadPlc(CdStageImage image, int plcLists, int plcId) throws IOException {
        ObjectConstructionContext.requireLiveSubmission();
        var definition = PlcParser.parse(image.reader(), plcLists, plcId);
        for (var entry : definition.entries()) {
            byte[] data = image.nemesis(image.offsetOf(entry.romAddr()));
            write(entry.tileIndex(), data);
        }
    }

    /** Writes uncompressed tile bytes at a VRAM tile index (DMA or VDP data-port writes). */
    public void write(int tileIndex, byte[] data) {
        ObjectConstructionContext.requireLiveSubmission();
        int count = data.length / Pattern.PATTERN_SIZE_IN_ROM;
        byte[] packed = new byte[Pattern.PATTERN_SIZE_IN_ROM];
        for (int t = 0; t < count && tileIndex + t < TILE_COUNT; t++) {
            int index = tileIndex + t;
            System.arraycopy(data, t * packed.length, packed, 0, packed.length);
            if (!exposed.get(index)) tiles[index] = new Pattern();
            tiles[index].fromSegaFormat(packed);
        }
    }

    /**
     * Whether the stage's PLCLists index has an entry {@code plcId}: the index is a run of word
     * offsets ending where the first list begins (LoadPLC: add.w d0,d0; move.w (a1,d0.w),d0,
     * Functions (General).asm:588-593), so it holds {@code firstOffset / 2} lists.
     */
    public static boolean hasPlc(CdStageImage image, int plcLists, int plcId) {
        return plcId >= 0 && plcId * 2 < image.u16(plcLists);
    }

    /** An independent copy, for sheets drawn from a later VRAM state. */
    public CdStageVram copy() {
        return new CdStageVram(this);
    }

    /** A live, mutable tile. Detach even when the image was copied before the first access. */
    public Pattern tile(int index) {
        int slot = index & (TILE_COUNT - 1);
        if (!exposed.get(slot)) {
            tiles[slot] = copyTile(slot);
            exposed.set(slot);
        }
        return tiles[slot];
    }

    private Pattern copyTile(int slot) {
        Pattern copy = new Pattern();
        // An unwritten slot is transparent.
        if (tiles[slot] != null) copy.copyFrom(tiles[slot]);
        return copy;
    }

    /** Copies {@code count} tiles from {@code base}; a sheet owns its copy. */
    public Pattern[] window(int base, int count) {
        Pattern[] out = new Pattern[count];
        for (int i = 0; i < count; i++) {
            out[i] = copyTile((base + i) & (TILE_COUNT - 1));
        }
        return out;
    }
}
