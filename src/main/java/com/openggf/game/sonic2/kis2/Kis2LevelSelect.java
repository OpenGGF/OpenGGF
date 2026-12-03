package com.openggf.game.sonic2.kis2;

import com.openggf.game.sonic2.levelselect.Sonic2LevelSelect;

/** Chip-program level select with the KiS2 sound-test codes. */
public final class Kis2LevelSelect extends Sonic2LevelSelect {
    public Kis2LevelSelect() {
        // debug_cheat and super_sonic_cheat in the KiS2 c336fede listing,
        // s2.asm at lines 13393-13405. The $FF terminator allows sound zero.
        super(new int[] {1, 9, 9, 4, 1, 0, 1, 8}, new int[] {1, 6, 7, 7, 7, 2, 1, 6});
    }
}
