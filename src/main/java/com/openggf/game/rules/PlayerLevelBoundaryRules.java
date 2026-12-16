package com.openggf.game.rules;

/**
 * How each game's player boundary code treats the edges of the level: the side
 * clamps run by {@code Sonic_LevelBound} / {@code Player_LevelBound}, and the
 * two rows below them — the bottom kill plane and, once the corpse is falling,
 * the row that hands off to the restart countdown.
 *
 * @param rightStrict
 *        S3K's {@code blo} right-edge test with no normal-play {@code +$40}
 *        extension (docs/skdisasm/sonic3k.asm:23218-23221), against S1/S2's
 *        {@code bls} plus the extension.
 * @param usesCentreY
 *        the bottom test compares the ROM {@code y_pos} word, i.e. centre-Y
 *        (docs/s1disasm/_incObj/01 Sonic.asm:1094; docs/s2disasm/s2.asm:36950;
 *        docs/skdisasm/sonic3k.asm:23230).
 * @param lockUsesScreenLockFlag
 *        the right-edge extension is removed by S1's persistent
 *        {@code f_lockscreen} (docs/s1disasm/_incObj/01 Sonic.asm:1071-1073)
 *        rather than S2's boss-alive {@code Current_Boss_ID}
 *        (docs/s2disasm/s2.asm:37247-37250).
 * @param deathFallBottomReferenceIsCameraBottomBoundary
 *        the death-restart row is measured from the camera's bottom boundary —
 *        S1 {@code v_limitbtm2} (docs/s1disasm/_incObj/01 Sonic.asm:2004) and S2
 *        {@code Camera_Max_Y_pos} (docs/s2disasm/s2.asm:38277) — rather than
 *        S3K's {@code Camera_Y_pos} (docs/skdisasm/sonic3k.asm:24581,24621).
 * @param deathFallRestartHandoffCancelsGravity
 *        the crossing frame writes {@code y_vel = -gravity} so the fall that
 *        follows it nets to no movement. S1 alone does this
 *        (docs/s1disasm/_incObj/01 Sonic.asm:2010); S2 and S3K leave the
 *        velocity alone and the corpse keeps falling that frame.
 * @param hurtStopBottomKillUnsigned
 *        {@code Sonic_HurtStop}'s own bottom-boundary kill test compares the two
 *        words with an UNSIGNED {@code blo} rather than a signed {@code blt}.
 *        This is S1's shipped ({@code FixBugs = 0}) branch
 *        (docs/s1disasm/_incObj/01 Sonic.asm:1935-1941): a player who has left
 *        the TOP of the level has a {@code y_pos} that wrapped to {@code $Fxxx},
 *        which the unsigned compare reads as a huge value, so a hurt Sonic flung
 *        off the top of the screen dies. Assembling with {@code FixBugs = 1}
 *        swaps in {@code blt}, which treats {@code $Fxxx} as negative and kills
 *        only at the bottom. S2 and S3K ship the signed form already
 *        (docs/s2disasm/s2.asm:38213-38214; docs/skdisasm/sonic3k.asm:24517-24521),
 *        so this is a genuine per-game divergence, not an S1 carve-out.
 * @param rightEdgeInset
 *        the right clamp sits this far inside {@code Camera_Max_X_pos + 320}
 *        while the screen is locked: 24 ({@code +$128}) for S1, S2 and S3K
 *        (docs/s1disasm/_incObj/01 Sonic.asm:1070-1071), 16 ({@code addi.w
 *        #320-16}) for Sonic CD's {@code ObjSonic_LevelBound} (scddisasm
 *        src/Level/_Objects/Sonic/Main.asm:1686-1687).
 * @param rightEdgeExtension
 *        what the unlocked clamp adds to that: S1/S2 {@code +$40}
 *        (docs/s1disasm/_incObj/01 Sonic.asm:1072-1074; S3K never adds it),
 *        Sonic CD {@code addi.w #56} (Main.asm:1688-1690), so both reach
 *        {@code +$168} with the screen unlocked.
 * @param sharedLiveDeathPlanes
 *        both player slots check the current camera limits. S3K reads the
 *        same words in Tails_Check_Screen_Boundaries (sonic3k.asm:28447-28483)
 *        and sub_15716 (sonic3k.asm:29257-29273). S2 has a separate
 *        Tails_Max_Y_pos in Tails_Boundary_CheckBottom (s2.asm:40280-40296).
 */
public record PlayerLevelBoundaryRules(
        boolean rightStrict,
        boolean usesCentreY,
        boolean lockUsesScreenLockFlag,
        boolean usesPreEasedMaxXDuringBossLock,
        boolean deathFallBottomReferenceIsCameraBottomBoundary,
        boolean deathFallRestartHandoffCancelsGravity,
        boolean hurtStopBottomKillUnsigned,
        int rightEdgeInset,
        int rightEdgeExtension,
        boolean sharedLiveDeathPlanes) {

    public PlayerLevelBoundaryRules(boolean rightStrict, boolean usesCentreY, boolean lockUsesScreenLockFlag,
            boolean usesPreEasedMaxXDuringBossLock, boolean deathFallBottomReferenceIsCameraBottomBoundary,
            boolean deathFallRestartHandoffCancelsGravity, boolean hurtStopBottomKillUnsigned,
            int rightEdgeInset, int rightEdgeExtension) {
        this(rightStrict, usesCentreY, lockUsesScreenLockFlag, usesPreEasedMaxXDuringBossLock,
                deathFallBottomReferenceIsCameraBottomBoundary, deathFallRestartHandoffCancelsGravity,
                hurtStopBottomKillUnsigned, rightEdgeInset, rightEdgeExtension, false);
    }

    /** S1/S2/S3K right-edge geometry: {@code +$128}, plus {@code $40} when unlocked. */
    public PlayerLevelBoundaryRules(boolean rightStrict, boolean usesCentreY, boolean lockUsesScreenLockFlag,
            boolean usesPreEasedMaxXDuringBossLock, boolean deathFallBottomReferenceIsCameraBottomBoundary,
            boolean deathFallRestartHandoffCancelsGravity, boolean hurtStopBottomKillUnsigned) {
        this(rightStrict, usesCentreY, lockUsesScreenLockFlag, usesPreEasedMaxXDuringBossLock,
                deathFallBottomReferenceIsCameraBottomBoundary, deathFallRestartHandoffCancelsGravity,
                hurtStopBottomKillUnsigned, 24, 0x40);
    }
}
