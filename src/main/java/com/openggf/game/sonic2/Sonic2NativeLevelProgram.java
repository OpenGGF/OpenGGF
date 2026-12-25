package com.openggf.game.sonic2;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection;
import java.util.List;

/** Verified instructions that anchor the post-upload title-load operations. */
public record Sonic2NativeLevelProgram(NativeLevelLoadInputs setup, NativeLevelLoadInputs placement,
                                      Sonic2InitialObjectInputs callbacks, NativeLevelLoadInputs presentation,
                                      Sonic2NativeTileDecode tileDecode, Sonic2LevelDisplayLoad display,
                                      NativeLevelLoadInputs maps, NativeLevelLoadInputs animation) {
    static Sonic2NativeLevelProgram stock(RomByteReader rom) {
        // Level_TtlCard calls loadZoneBlockMaps, then LoadAnimatedBlocks
        // (s2.asm:4937-4945). Level_FromCheckpoint (s2.asm:5007-5009)
        // calls BuildSprites and AniArt_Load separately.
        return new Sonic2NativeLevelProgram(callInput(rom, 0x4144), callInput(rom, 0x4234),
                new Sonic2InitialObjectInputs(rom, 0x15FD8), callInput(rom, 0x424C),
                new Sonic2NativeTileDecode(rom, 0x4EC2, 0), Sonic2LevelDisplayLoad.stock(rom),
                trampolineInput(rom, 0x4140), trampolineInput(rom, 0x4252));
    }

    public static Sonic2NativeLevelProgram read(RomByteReader rom, int setupCall, int placementCall,
                                                int objectDispatch, int presentationCall, int tileDecodeCall,
                                               int patternWindowBase, Sonic2LevelDisplayLoad display) {
        return new Sonic2NativeLevelProgram(callInput(rom, setupCall), callInput(rom, placementCall),
                new Sonic2InitialObjectInputs(rom, objectDispatch), callInput(rom, presentationCall),
                new Sonic2NativeTileDecode(rom, tileDecodeCall, patternWindowBase), display, null, null);
    }

    private static NativeLevelLoadInputs trampolineInput(RomByteReader rom, int address) {
        int jump = address + 2 + rom.readS16BE(address + 2);
        if (rom.readU16BE(address) != 0x6100 || (jump & 1) != 0 || jump < 0 || jump > rom.size() - 6
                || rom.readU16BE(jump) != 0x4EF9) {
            throw new IllegalArgumentException("Unverified S2 level trampoline at " + address);
        }
        int target = rom.readU32BE(jump + 2);
        if (target <= 0 || target > rom.size() - 2 || (target & 1) != 0) {
            throw new IllegalArgumentException("Unverified S2 level trampoline target at " + jump);
        }
        return NativeLevelLoadInputs.fromRom(rom,
                List.of(new RegionSelection(address, 4), new RegionSelection(jump, 6),
                        new RegionSelection(target, 2)), List.of());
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
