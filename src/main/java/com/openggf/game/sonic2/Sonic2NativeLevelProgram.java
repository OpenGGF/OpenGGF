package com.openggf.game.sonic2;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection;
import java.util.List;

/** Verified instructions that anchor the post-upload title-load operations. */
public record Sonic2NativeLevelProgram(NativeLevelLoadInputs setup, NativeLevelLoadInputs placement,
                                      Sonic2InitialObjectInputs callbacks, NativeLevelLoadInputs presentation,
                                      Sonic2NativeTileDecode tileDecode, Sonic2LevelDisplayLoad display) {
    public static Sonic2NativeLevelProgram read(RomByteReader rom, int setupCall, int placementCall,
                                                int objectDispatch, int presentationCall, int tileDecodeCall,
                                               int patternWindowBase, Sonic2LevelDisplayLoad display) {
        return new Sonic2NativeLevelProgram(callInput(rom, setupCall), callInput(rom, placementCall),
                new Sonic2InitialObjectInputs(rom, objectDispatch), callInput(rom, presentationCall),
                new Sonic2NativeTileDecode(rom, tileDecodeCall, patternWindowBase), display);
    }

    private static NativeLevelLoadInputs callInput(RomByteReader rom, int address) {
        if (rom.readU16BE(address) != 0x4EB9) {
            throw new IllegalArgumentException("Unverified S2 native level setup call");
        }
        int target = rom.readU32BE(address + 2);
        if (target <= 0 || target >= rom.size() || (target & 1) != 0) {
            throw new IllegalArgumentException("Unverified S2 native level setup target");
        }
        return NativeLevelLoadInputs.fromRom(rom,
                List.of(new RegionSelection(address, 6), new RegionSelection(target, 2)), List.of());
    }
}
