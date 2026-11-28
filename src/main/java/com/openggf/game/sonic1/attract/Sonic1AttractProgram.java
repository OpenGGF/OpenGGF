package com.openggf.game.sonic1.attract;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.data.RetailRomRevision;
import com.openggf.data.RomByteReader;
import com.openggf.game.CharacterKey;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.internal.AttractDemoPlayback;
import com.openggf.game.internal.AttractDemoPlayback.ReturnTarget;
import com.openggf.game.internal.AttractDemoPlayback.Transition;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.sonic1.specialstage.Sonic1SpecialStageProvider;

import java.util.List;

import static com.openggf.control.InputActionMasks.toMegaDriveButtonBits;

/** ROM-backed title demos. Rotation survives world changes on the same cartridge. */
public final class Sonic1AttractProgram implements TitleAttractDemo {
    // GM_Title (sonic.asm:1894-2022) arms the first timer.
    // GotoDemo (sonic.asm:2361-2388) adds the pre-delay.
    // VBlank_Title (sonic.asm:778-787) debits both timers.
    public static final int TITLE_WAITS = 376;
    private static final int PRE_DELAY_WAITS = 30;
    private static final GameplayLaunchTeam TEAM = new GameplayLaunchTeam(CharacterKey.SONIC, List.of());

    private final RomByteReader rom;
    private final boolean revision00;
    private final int levelTable;
    private final int inputTable;
    private int titleWaits;
    private int nextDemo;

    public Sonic1AttractProgram(RomByteReader rom, RetailRomRevision revision) {
        this.rom = rom;
        revision00 = revision == RetailRomRevision.S1_REV00;
        // Demo_Levels (sonic.asm:2435-2440) and DemoDataPtr (MoveSonicInDemo.asm:96-103).
        levelTable = revision00 ? 0x3458 : 0x3454;
        inputTable = revision00 ? 0x4080 : 0x4082;
    }

    @Override
    public void enterTitle() {
        titleWaits = 0;
    }

    @Override
    public Launch onTitleTick() {
        if (++titleWaits != TITLE_WAITS + PRE_DELAY_WAITS) return null;
        int zoneAndAct = rom.readU16BE(levelTable + nextDemo * 2);
        nextDemo = (nextDemo + 1) % 4;

        // GotoDemo_NoReset (sonic.asm:2407-2425) clears the stage index for the
        // $0600 entry. GM_Special uses DemoDataPtr[6] (sonic.asm:3275-3287).
        int nativeZone = zoneAndAct >>> 8;
        boolean special = zoneAndAct == 0x0600;
        Destination destination = special
                ? new Destination.SpecialStage(0, EmeraldRewardKind.CHAOS_EMERALD)
                : new Destination.Level(nativeZone / 2, zoneAndAct & 0xFF, TEAM);
        // GotoDemo_NotSS resets lives, rings, time and score, leaving emeralds.
        return new Launch(destination, new AttractDemoPlayback(new Playback(nativeZone, special)), true);
    }

    private final class Playback implements AttractDemoPlayback.Program {
        private final int stream;
        private final boolean special;
        private int cursor;
        private int remaining;
        private int timer;
        private boolean startHeld;
        private ReturnTarget closingTarget;

        Playback(int nativeZone, boolean special) {
            stream = rom.readU32BE(inputTable + nativeZone * 4);
            this.special = special;
        }

        @Override
        public void begin() {
            cursor = 0;
            // Level_Demo / Level_DelayLoop (sonic.asm:2935-2966). Four level
            // VBlanks have already debited the timer before the first input.
            // SS_MainLoop instead starts with all 1800 (sonic.asm:3287-3317).
            timer = special ? 1800 : 1800 - 4;
            remaining = rom.readU8(stream + 1);
            if (remaining == 0) remaining = 256;
        }

        @Override
        public LogicalInputSnapshot controllers(LogicalInputSnapshot physical) {
            PlayerInputState p1 = physical.player1();
            startHeld = p1.startHeld();
            // MDemo_On changes Game_Mode before checking for the SS stream.
            int data = special && startHeld ? rom.readU32BE(inputTable) : stream;
            int held = rom.readU8(data + cursor);
            // MoveSonicInDemo.asm:60-87, FixBugs=0. REV00 compares with the
            // physical pad. REV01 compares with zero, so held bits repeat as
            // pressed. The fixed branch instead compares with the prior script byte.
            int previous = revision00
                    ? (p1.heldMask() & 0x0F) | toMegaDriveButtonBits(p1.actionHeldMask())
                    : 0;
            int pressed = held & ~previous;
            if (--remaining == 0) {
                cursor += 2;
                remaining = rom.readU8(data + cursor + 1) + 1;
            }
            return LogicalInputSnapshot.ofPlayers(
                    PlayerInputState.of(held & 0x0F, pressed & 0x0F, actions(held), actions(pressed), false, false),
                    PlayerInputState.neutral());
        }

        @Override
        public boolean specialStageMainLoopReady(SpecialStageProvider provider) {
            return ((Sonic1SpecialStageProvider) provider).pacingState().interactive();
        }

        @Override
        public void serviceWait() {
            timer--;
        }

        @Override
        public Transition finishIteration(boolean destinationFinished) {
            if (special) {
                // SS_MainLoop (sonic.asm:3302-3333) checks timeout before Start.
                // SS_ToNextScreen (sonic.asm:3430-3433) permits a direct title
                // return in REV01. REV00 returns through Sega on abort.
                if (timer == 0) return new Transition(0, ReturnTarget.BOOT);
                if (startHeld) return new Transition(0, revision00 ? ReturnTarget.BOOT : ReturnTarget.TITLE);
                return destinationFinished ? new Transition(0, ReturnTarget.BOOT) : Transition.NONE;
            }

            // Level_ChkDemo / Level_FDLoop (sonic.asm:3037-3090). Start in
            // the main loop skips the fade, but Start in the fade retargets it.
            if (closingTarget != null) {
                if (startHeld) closingTarget = ReturnTarget.TITLE;
                return timer == 0 ? new Transition(0, closingTarget) : Transition.NONE;
            }
            if (startHeld) return new Transition(0, ReturnTarget.TITLE);
            if (timer == 0 || destinationFinished) {
                closingTarget = ReturnTarget.BOOT;
                timer = 60;
                return new Transition(3, null);
            }
            return Transition.NONE;
        }

        @Override
        public void reload() {
            begin();
        }
    }

    private static int actions(int nativeButtons) {
        return ((nativeButtons & 0x40) >>> 6) | ((nativeButtons & 0x30) >>> 3);
    }
}
