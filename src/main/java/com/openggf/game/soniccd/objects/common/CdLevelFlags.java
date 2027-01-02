package com.openggf.game.soniccd.objects.common;

/**
 * Level flags the common objects read and write (Main CPU Variables.inc / Level/_Definitions.inc):
 * {@code ctrlLocked}, {@code scrollLock}, {@code goodFuture}, {@code specialStage} and
 * {@code timeOver}. One instance per loaded stage, on {@code CdLevel}.
 *
 * <p>{@code ctrlLocked} stops ObjSonic copying the pad into {@code playerCtrl}
 * (Sonic/Main.asm:297-299) and {@code scrollLock} stops the zone scroll (Palmtree Panic/Scroll
 * (Act 1 Present).asm:178) and selects the large PLC batch (Functions (General).asm:721-726).
 * {@code CdPlayerStage} applies {@code ctrlLocked} and {@link #playerCtrlHold} to the player. The stage signals
 * capture {@link StageState}. {@link #bossFlags} and {@link #timeStopWord} have dedicated rewind adapters.
 */
public final class CdLevelFlags {
    public boolean ctrlLocked;
    public boolean scrollLock;
    public boolean goodFuture;
    public boolean specialStage;
    public boolean timeOver;
    /** The player's forced pad word while {@code ctrlLocked} ({@code playerCtrlHold}). */
    public int playerCtrlHold;
    /**
     * {@code bossFlags} ({@code boss_flags}, Level/_Definitions.inc:314-316): level RAM, cleared with the level. Tidal
     * Tempest keeps it here (its writer deletes itself, so no boss object can carry it); the other zones' boss objects
     * still hold their own. Rewind-captured by {@code CdBossFlagsRewind}.
     */
    public int bossFlags;

    /** SubCPUCmd latches bossMusic only for SCMD_BOSSMUS ($67) until the level reloads. */
    public boolean bossMusic;
    /** Borrowed forms protect both boss tracks, including Metallic Madness's $68. */
    public boolean bossTrackPlaying;
    /** The donated form's one-tick invincibility tail is not a monitor expiring. */
    public boolean borrowedRevert;
    /** A borrowed form restored the stage while a shoes timer was still counting down. */
    public boolean stageRestoredDuringShoes;

    /**
     * LevelStart clears this word with the flower buffer (Level/Main.asm:178-184).
     * The item writes 300 and the shipped readers test for nonzero.
     */
    public int timeStopWord;

    /**
     * {@code sectionID}: the camera section whose art list was loaded last. A level start clears it (Level/Main.asm:275)
     * and the main loop's UpdateSectionArt writes it (Level/Section Art Load.asm:26-46).
     */
    public int artSection;

    /**
     * The title card releases the pad and scroll together (ObjTitleCard_WaitPLC,
     * Title Card/Main.asm:181-186). StartResults installs a forced pad (Level End/Main.asm:830-834).
     * ObjBigRing_Main also records the request that CdStageExit will read at the end of the act
     * (Level End/Main.asm:488-517). Restore those decisions with this stage, including the local
     * flags read by the generator and the game-over panel.
     */
    public record StageState(boolean ctrlLocked, boolean scrollLock, int playerCtrlHold,
                             boolean specialStage, boolean goodFuture, boolean timeOver, int artSection) { }

    public StageState captureStageState() {
        return new StageState(ctrlLocked, scrollLock, playerCtrlHold, specialStage, goodFuture, timeOver,
                artSection);
    }

    public void restoreStageState(StageState state) {
        ctrlLocked = state.ctrlLocked();
        scrollLock = state.scrollLock();
        playerCtrlHold = state.playerCtrlHold();
        specialStage = state.specialStage();
        goodFuture = state.goodFuture();
        timeOver = state.timeOver();
        artSection = state.artSection();
    }

    public boolean timeStopped() {
        return timeStopWord != 0;
    }

    public CdLevelFlags(boolean goodFuture) {
        this.goodFuture = goodFuture;
    }
}
