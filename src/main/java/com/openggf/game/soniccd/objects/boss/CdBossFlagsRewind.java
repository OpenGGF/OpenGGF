package com.openggf.game.soniccd.objects.boss;

import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.level.LevelManager;

import java.util.function.Supplier;

/**
 * Rewind capture of the loaded stage's {@code bossFlags} ({@link com.openggf.game.soniccd.objects.common.CdLevelFlags#bossFlags}):
 * level RAM the act 3 events read every frame (Tidal Tempest's {@code R43Events}, common/events.asm:348-366), so a
 * rewind to before its write must clear it again. The flags belong to the stage load ({@code CdLevel}); outside a Sonic
 * CD stage the capture is 0 and a restore does nothing.
 */
public final class CdBossFlagsRewind implements RewindSnapshottable<Integer> {
    // The native flag byte occupies the low eight bits of the existing snapshot.
    private static final int BOSS_MUSIC = 1 << 8;
    private static final int BOSS_TRACK_PLAYING = 1 << 9;
    private static final int BORROWED_REVERT = 1 << 10;
    private static final int STAGE_RESTORED_DURING_SHOES = 1 << 11;
    private final Supplier<LevelManager> levels;

    public CdBossFlagsRewind(Supplier<LevelManager> levels) {
        this.levels = levels;
    }

    private CdLevel level() {
        LevelManager manager = levels.get();
        return manager != null && manager.getCurrentLevel() instanceof CdLevel cd ? cd : null;
    }

    @Override public String key() { return "soniccd.bossflags"; }

    @Override
    public Integer capture() {
        CdLevel level = level();
        if (level == null) return 0;
        var flags = level.flags();
        return (flags.bossFlags & 0xFF) | (flags.bossMusic ? BOSS_MUSIC : 0)
                | (flags.bossTrackPlaying ? BOSS_TRACK_PLAYING : 0)
                | (flags.borrowedRevert ? BORROWED_REVERT : 0)
                | (flags.stageRestoredDuringShoes ? STAGE_RESTORED_DURING_SHOES : 0);
    }

    @Override
    public void restore(Integer snapshot) {
        CdLevel level = level();
        if (level != null) {
            int state = snapshot == null ? 0 : snapshot;
            level.flags().bossFlags = state & 0xFF;
            level.flags().bossMusic = (state & BOSS_MUSIC) != 0;
            level.flags().bossTrackPlaying = (state & BOSS_TRACK_PLAYING) != 0;
            level.flags().borrowedRevert = (state & BORROWED_REVERT) != 0;
            level.flags().stageRestoredDuringShoes = (state & STAGE_RESTORED_DURING_SHOES) != 0;
        }
    }

    /** A snapshot taken before this adapter was registered: the level-start value. */
    @Override public void resetForMissingSnapshot() { restore(0); }
}
