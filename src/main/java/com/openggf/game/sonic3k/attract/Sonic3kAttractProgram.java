package com.openggf.game.sonic3k.attract;

import com.openggf.configuration.FrameRateResolver;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.data.RomByteReader;
import com.openggf.game.CharacterKey;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.internal.AttractDemoPlayback;
import com.openggf.game.internal.AttractDemoPlayback.ReturnTarget;
import com.openggf.game.internal.AttractDemoPlayback.Transition;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.graphics.PaletteFadePresentation;

import java.util.List;

/** The locked-on title's demo rotation and the cartridge's two controller formats. */
public final class Sonic3kAttractProgram implements TitleAttractDemo {
    // DemoLevels (sonic3k.asm:5764-5771).
    // DemoPtrs (sonic3k.asm:9503-9510).
    private static final int LEVEL_TABLE = 0x4344;
    private static final int INPUT_TABLE = 0x75FA;
    // LevelLoad_ActiveCharacter (sonic3k.asm:8117-8136) forces Player_mode=0
    // on these locked-on entries. The unused Mushroom Hill row forces Knuckles.
    private static final GameplayLaunchTeam TEAM = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));

    private final RomByteReader rom;
    private final Sonic3kSpecialStageProvider specialStage;
    private int titleWaits;
    private int nextDemo;

    public Sonic3kAttractProgram(RomByteReader rom, Sonic3kSpecialStageProvider specialStage) {
        this.rom = rom;
        this.specialStage = specialStage;
    }

    @Override
    public void enterTitle() {
        // loc_4040 (sonic3k.asm:5550-5568) arms the title timer.
        // VInt_4 (sonic3k.asm:701-711) debits it.
        titleWaits = 15 * FrameRateResolver.simulation(GameServices.configuration());
    }

    @Override
    public Launch onTitleTick() {
        if (--titleWaits != 0) return null;
        // loc_4278 / loc_42B6 (sonic3k.asm:5694-5731). SK_alone_flag is clear.
        int demo = nextDemo;
        nextDemo = switch (demo) {
            case 2 -> 4;
            case 6 -> 0;
            default -> demo + 1;
        };
        int zoneAndAct = rom.readU16BE(LEVEL_TABLE + demo * 2);
        boolean special = zoneAndAct == 0xFFFF;
        Destination destination;
        if (special) {
            // loc_42C8 (sonic3k.asm:5730-5743) selects the S&K bank, stage
            // index 1. loc_842C (sonic3k.asm:10741-10753) retains Player_mode
            // from the preceding Sandopolis demo, so CPU Tails is present.
            specialStage.armTitleDemo();
            destination = new Destination.SpecialStage(1, EmeraldRewardKind.SUPER_EMERALD);
        } else {
            destination = new Destination.Level(zoneAndAct >>> 8, zoneAndAct & 0xFF, TEAM);
        }
        // loc_4306 resets level stats. Only the Special Stage clears emeralds.
        return new Launch(destination, new AttractDemoPlayback(new Playback(demo, special)), !special);
    }

    private final class Playback implements AttractDemoPlayback.Program {
        private final int stream;
        private final boolean packed;
        private final boolean special;
        private int cursor;
        private int remaining;
        private int previous;
        private int timer;
        private boolean startPressed;
        private ReturnTarget closingTarget;

        Playback(int demo, boolean special) {
            stream = rom.readU32BE(INPUT_TABLE + demo * 4);
            packed = demo >= 4;
            this.special = special;
        }

        @Override
        public void begin() {
            // GetDemoPtr seeds the hold counter from the first byte. On the
            // uncompressed rows that byte is the prior controller sample.
            cursor = stream + 1;
            remaining = rom.readU8(stream);
            previous = packed ? 0x80 : 0x80 | remaining;
            timer = 1800;
        }

        @Override
        public LogicalInputSnapshot controllers(LogicalInputSnapshot physical) {
            var p1 = physical.player1();
            var p2 = physical.player2();
            startPressed = p1.startPressed();
            int held = rom.readU8(cursor);
            // Demo_PlayRecord (sonic3k.asm:9521-9568): AIZ/HCZ/MGZ have a
            // byte per wait. FBZ/SOZ/SS use [duration, buttons], with the
            // counter advancing on borrow. Only physical Start survives.
            if (!packed) {
                cursor++;
            } else if (--remaining < 0) {
                cursor += 2;
                remaining = rom.readU8(cursor - 1);
            }
            if (p1.startHeld()) held |= 0x80;
            int pressed = held & ~previous;
            previous = held;
            return LogicalInputSnapshot.ofPlayers(
                    PlayerInputState.of(held & 0x0F, pressed & 0x0F, actions(held), actions(pressed),
                            (held & 0x80) != 0, (pressed & 0x80) != 0),
                    PlayerInputState.of(0, 0, 0, 0, p2.startHeld(), p2.startPressed()));
        }

        @Override
        public boolean specialStageMainLoopReady(SpecialStageProvider provider) {
            return ((Sonic3kSpecialStageProvider) provider).titleDemoMainLoopReady();
        }

        @Override
        public void serviceWait() {
            // Do_Updates (sonic3k.asm:805-815) debits the level timer.
            // VInt_1C (sonic3k.asm:926-935) debits the Special Stage timer.
            timer--;
        }

        @Override
        public Transition finishIteration(boolean destinationFinished) {
            if (closingTarget != null) {
                if (startPressed) closingTarget = ReturnTarget.TITLE;
                return timer == 0 ? new Transition(0, closingTarget) : Transition.NONE;
            }
            if (special && (startPressed || timer == 0 || destinationFinished)) {
                // loc_8522 / loc_853E (sonic3k.asm:10790-10829): even an abort
                // selects Sega, then executes 60 whiteout waits. Sega_Screen
                // immediately enters Title_Screen (sonic3k.asm:5419-5425).
                closingTarget = ReturnTarget.BOOT;
                timer = 60;
                return new Transition(3, null, PaletteFadePresentation.Mode.TO_WHITE);
            }
            if (startPressed) return new Transition(0, ReturnTarget.TITLE);
            // DemoMode / loc_65D0 (sonic3k.asm:7957-7972).
            return timer == 0 || destinationFinished ? new Transition(0, ReturnTarget.BOOT) : Transition.NONE;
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
