package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.level.LevelManager;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/** Reapplies player placement after the special-stage results callback restores saved state. */
public final class SpecialStageReturnSpawn {

    private SpecialStageReturnSpawn() {
    }

    /** Applies the Player_mode == 2 arm: Tails as Player_1 spawns 4px lower. */
    public static void applyMainCharacterSpawnOffset(
            AbstractPlayableSprite playable, SonicConfigurationService configService) {
        if (ActiveGameplayTeamResolver.resolvePlayerCharacter(configService)
                == PlayerCharacter.TAILS_ALONE) {
            playable.setCentreY((short) (playable.getCentreY() + 4));
        }
    }

    /** Applies the Player_mode == 0 arm: the sidekick spawns at -$20, +4. */
    public static void respawnSidekicks(
            AbstractPlayableSprite playable,
            List<AbstractPlayableSprite> sidekicks,
            LevelManager levelManager) {
        for (AbstractPlayableSprite sidekick : sidekicks) {
            // InitPlayers (s2.asm:5191-5195) and SpawnLevelMainSprites_SpawnPlayers
            // (sonic3k.asm:8396-8399) position a freshly cleared slot by its center.
            NativePositionOps.writeXPosResetSubpixel(sidekick, playable.getCentreX() - 0x20);
            NativePositionOps.writeYPosResetSubpixel(sidekick, playable.getCentreY() + 4);
            sidekick.setXSpeed((short) 0);
            sidekick.setYSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            sidekick.setAir(false);
            sidekick.setDead(false);
            sidekick.setDeathCountdown(0);
            sidekick.setHurt(false);
            sidekick.setHidden(false);
            sidekick.setObjectControlled(false);
            sidekick.setRolling(false);
            sidekick.setDirection(playable.getDirection());
            // The sidekick's init copies the leader's solid-bit word after the
            // return has restored it. S3K: loc_1BE46 calls Load_Starpost_Settings
            // (sonic3k.asm:38187-38190), whose special-stage arm loc_2D2C2 writes
            // Saved2_solid_bits into Player_1 (61847) before the object pass; then
            // Tails_Init's loc_1375E runs move.w (Player_1+top_solid_bit).w,
            // top_solid_bit(a0) (26175-26176). S2 Obj02_Init does the same from
            // MainCharacter (docs/s2disasm/s2.asm:38910-38929). Callers restore the
            // leader after the level assembly's copy, so repeat it here.
            sidekick.setTopSolidBit(playable.getTopSolidBit());
            sidekick.setLrbSolidBit(playable.getLrbSolidBit());
            if (sidekick.getCpuController() != null) {
                sidekick.getCpuController().reset();
                // ROM LevelSizeLoad re-writes Tails_Min/Max_X_pos and
                // Tails_Min/Max_Y_pos from the LevelSize table on every entry to
                // the Level: routine, and the special-stage return re-runs that
                // routine in full (docs/s2disasm/s2.asm:14695-14706). reset()
                // clears the controller's copies of those words, so restore them
                // exactly as the level-load path does; without this
                // Tails_Max_Y_pos stays unset and Obj02_CheckGameOver's kill
                // plane (s2.asm:41146-41155) can never fire after a
                // special-stage return.
                levelManager.applySidekickLevelBounds(sidekick);
            }
        }
    }
}
