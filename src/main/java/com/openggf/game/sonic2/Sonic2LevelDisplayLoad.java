package com.openggf.game.sonic2;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import java.util.List;

/** The stock Level display prefix's independently selected ROM sources. */
final class Sonic2LevelDisplayLoad {
    private static final int TITLE_OFFSETS = 0x15820;
    private static final int TITLE_LETTERS = 0x15832;
    private static final int TITLE_ZONE_COUNT = 17;

    private Sonic2LevelDisplayLoad() { }

    static NativeLevelLoadInputs select(RomByteReader rom, int levelIndex) {
        // LevelOrder selects the live ROM zone. LoadTitleCard (s2.asm:29221-29250)
        // selects that zone's letter program and stops at its first negative offset.
        int zone = rom.readU8(Sonic2Constants.LEVEL_SELECT_ADDR + levelIndex * 2);
        if (zone >= TITLE_ZONE_COUNT) throw new IllegalStateException("Invalid S2 title zone");
        int selection = TITLE_OFFSETS + zone;
        int letters = TITLE_LETTERS + rom.readU8(selection);
        int end = letters;
        while (end < TITLE_LETTERS + 0x100 && rom.readU8(end) < 0x80) end += 2;
        if (end >= TITLE_LETTERS + 0x100) throw new IllegalStateException("Unterminated S2 title letters");
        return NativeLevelLoadInputs.fromRom(rom, List.of(
                new RegionSelection(0x3EE6, 18), // Level (s2.asm:4766-4771)
                new RegionSelection(0x4030, 12), // Level (s2.asm:4857-4858)
                new RegionSelection(0x157B0, 0x70), // LoadTitleCard0 / LoadTitleCard
                new RegionSelection(selection, 1),
                new RegionSelection(letters, end - letters + 1),
                new RegionSelection(Sonic2Constants.ART_NEM_TITLE_CARD_ADDR, 2),
                new RegionSelection(Sonic2Constants.ART_NEM_TITLE_CARD2_ADDR, 2)), List.of());
    }
}
