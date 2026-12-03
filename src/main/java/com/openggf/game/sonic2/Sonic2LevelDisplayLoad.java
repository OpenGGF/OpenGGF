package com.openggf.game.sonic2;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import java.util.List;

/** The stock Level display prefix's independently selected ROM sources. */
public record Sonic2LevelDisplayLoad(RomByteReader rom, int begin, int clear,
                                    int titleProgram, int titleOffsets, int baseArt, int letterArt) {
    private static final int TITLE_ZONE_COUNT = 17;

    static Sonic2LevelDisplayLoad stock(RomByteReader rom) {
        return new Sonic2LevelDisplayLoad(rom, 0x3EE6, 0x4030, 0x157B0, 0x15820,
                Sonic2Constants.ART_NEM_TITLE_CARD_ADDR, Sonic2Constants.ART_NEM_TITLE_CARD2_ADDR);
    }

    static NativeLevelLoadInputs select(RomByteReader rom, int levelIndex) {
        // LevelOrder selects the live ROM zone. LoadTitleCard (s2.asm:29221-29250)
        // selects that zone's letter program and stops at its first negative offset.
        int zone = rom.readU8(Sonic2Constants.LEVEL_SELECT_ADDR + levelIndex * 2);
        return stock(rom).selectZone(zone);
    }

    NativeLevelLoadInputs selectZone(int zone) {
        if (zone < 0 || zone >= TITLE_ZONE_COUNT) throw new IllegalStateException("Invalid S2 title zone");
        int titleLetters = (titleOffsets + TITLE_ZONE_COUNT + 1) & ~1;
        int selection = titleOffsets + zone;
        int letters = titleLetters + rom.readU8(selection);
        int end = letters;
        while (end < titleLetters + 0x100 && rom.readU8(end) < 0x80) end += 2;
        if (end >= titleLetters + 0x100) throw new IllegalStateException("Unterminated S2 title letters");
        return NativeLevelLoadInputs.fromRom(rom, List.of(
                new RegionSelection(begin, 18), // Level (s2.asm:4766-4771)
                new RegionSelection(clear, 12), // Level (s2.asm:4857-4858)
                new RegionSelection(titleProgram, titleOffsets - titleProgram), // LoadTitleCard0 / LoadTitleCard
                new RegionSelection(selection, 1),
                new RegionSelection(letters, end - letters + 1),
                new RegionSelection(baseArt, 2),
                new RegionSelection(letterArt, 2)), List.of());
    }
}
