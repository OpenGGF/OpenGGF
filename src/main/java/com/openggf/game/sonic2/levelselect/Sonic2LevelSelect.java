package com.openggf.game.sonic2.levelselect;

import com.openggf.audio.GameSound;
import com.openggf.control.TouchControlContext;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.options.Sonic2SoundTestSequence;

/** Sonic 2 level-select sound-test cheats. */
public class Sonic2LevelSelect extends LevelSelectManager {
    private final Sonic2SoundTestSequence debugCode;
    private final Sonic2SoundTestSequence emeraldCode;

    public Sonic2LevelSelect() {
        // debug_cheat and super_sonic_cheat (s2.asm:12933-12944).
        this(new int[] {1, 9, 9, 2, 1, 1, 2, 4}, new int[] {4, 1, 2, 6});
    }

    protected Sonic2LevelSelect(int[] debugCode, int[] emeraldCode) {
        this.debugCode = new Sonic2SoundTestSequence(debugCode);
        this.emeraldCode = new Sonic2SoundTestSequence(emeraldCode);
    }

    @Override
    public void initialize() {
        debugCode.reset();
        emeraldCode.reset();
        super.initialize();
    }

    @Override public TouchControlContext touchContext() {
        return isSoundTestSelected() ? TouchControlContext.SOUND_TEST : TouchControlContext.MENU;
    }

    @Override protected boolean usesControllerSoundTestButtons() { return true; }

    @Override
    protected void onSoundTestPlayed(int value) {
        // CheckCheats (s2.asm:12876-12921): the two counters advance independently.
        if (debugCode.accept(value)) {
            LevelDebugPlacement.of(GameServices.gameState()).unlockCheat();
            GameServices.audio().playSfx(GameSound.RING);
        }
        if (emeraldCode.accept(value)) {
            // The word write clears Got_Emerald and sets Emerald_count. The
            // per-stage collected array is untouched (s2.constants.asm:1851-1853).
            NativeGameStateOps.restoreEmeraldCount(GameServices.gameState(), 7);
            GameServices.audio().playMusic(Sonic2Music.GOT_EMERALD.id);
        }
    }
}
