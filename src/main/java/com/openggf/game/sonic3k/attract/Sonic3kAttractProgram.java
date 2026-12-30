package com.openggf.game.sonic3k.attract;

import com.openggf.configuration.FrameRateResolver;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.game.CharacterKey;
import com.openggf.game.CheckpointState;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.internal.AttractDemoPlayback;
import com.openggf.game.internal.AttractDemoPlayback.ReturnTarget;
import com.openggf.game.internal.AttractDemoPlayback.Transition;
import com.openggf.game.internal.TitleAttractDemo;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.graphics.PaletteFadePresentation;

import java.util.List;

/** The two S&K title rotations share the same cartridge tables. */
public final class Sonic3kAttractProgram implements TitleAttractDemo {
    // DemoLevels (sonic3k.asm:5764-5771).
    // DemoPtrs (sonic3k.asm:9503-9510).
    private static final int LEVEL_TABLE = 0x4344;
    private static final int INPUT_TABLE = 0x75FA;
    // LevelLoad_ActiveCharacter (sonic3k.asm:8117-8136) selects the team from zone and cartridge.
    private static final GameplayLaunchTeam TEAM = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
    private static final GameplayLaunchTeam SONIC = new GameplayLaunchTeam(CharacterKey.SONIC, List.of());
    private static final GameplayLaunchTeam KNUCKLES = new GameplayLaunchTeam(CharacterKey.KNUCKLES, List.of());

    private final RomByteReader rom;
    private final boolean standalone;
    private final Sonic3kSpecialStageProvider specialStage;
    private int titleWaits;
    private int nextDemo;

    /** Never follow a title pointer table in an unverified or patched image. */
    public static Sonic3kAttractProgram forCartridge(RomByteReader rom, Sonic3kSpecialStageProvider specialStage) {
        if (rom.size() != 0x200000 && rom.size() != 0x400000) return null;
        RomIdentity id = rom.size() == 0x200000 ? RomIdentity.SK : RomIdentity.S3K;
        if (RomIdentityTable.verify(id, RomFingerprint.of(rom.slice(0, rom.size()))).isEmpty()) return null;
        return new Sonic3kAttractProgram(rom, id == RomIdentity.SK, specialStage);
    }

    private Sonic3kAttractProgram(RomByteReader rom, boolean standalone, Sonic3kSpecialStageProvider specialStage) {
        this.rom = rom;
        this.standalone = standalone;
        this.specialStage = specialStage;
        nextDemo = firstDemo();
    }

    private int firstDemo() { return standalone ? 3 : 0; }

    @Override
    public void enterTitle() {
        // loc_4040 (sonic3k.asm:5550-5568) and loc_52A6 (sonic3k.asm:6525-6535).
        titleWaits = (standalone ? 18 : 15) * FrameRateResolver.simulation(GameServices.configuration());
    }

    @Override
    public Launch onTitleTick() {
        if (--titleWaits != 0) return null;
        // loc_4278 (sonic3k.asm:5694-5731) skips MHZ on lock-on.
        // loc_546C (sonic3k.asm:6655-6680) starts and wraps at MHZ on S&K.
        int demo = nextDemo;
        nextDemo = switch (demo) {
            case 2 -> 4;
            case 6 -> firstDemo();
            default -> demo + 1;
        };
        int zoneAndAct = rom.readU16BE(LEVEL_TABLE + demo * 2);
        boolean special = zoneAndAct == 0xFFFF;
        Destination destination;
        if (special) {
            // loc_42C8 (sonic3k.asm:5730-5743) and loc_54AE (sonic3k.asm:6679-6691)
            // select S&K stage 1. loc_842C (sonic3k.asm:10741-10753) retains the
            // preceding Sandopolis team. Only lock-on brings CPU Tails.
            specialStage.armTitleDemo(standalone
                    ? PlayerCharacter.SONIC_ALONE : PlayerCharacter.SONIC_AND_TAILS);
            destination = new Destination.SpecialStage(1, EmeraldRewardKind.SUPER_EMERALD);
        } else if (zoneAndAct == 0x0700) {
            // loc_54E0 (sonic3k.asm:6694-6697) enters the act at a prepared post.
            destination = new Destination.Level(zoneAndAct >>> 8, 0, KNUCKLES, mushroomHillPost());
        } else {
            destination = new Destination.Level(zoneAndAct >>> 8, zoneAndAct & 0xFF,
                    standalone ? SONIC : TEAM);
        }
        // loc_4306 and loc_54F0 reset level stats. Only the Special Stage clears emeralds.
        return new Launch(destination, new AttractDemoPlayback(new Playback(demo, special)), !special);
    }

    private static CheckpointState mushroomHillPost() {
        // Prep_MHZDemo (sonic3k.asm:6720-6738), before the normal Level load.
        var post = new CheckpointState();
        post.restoreFromSaved(0x6F4, 0x9EC, 0x680, 0x98C, 1);
        post.restoreStarPostActivationMark(1);
        post.saveSolidBits((byte) 0x0C, (byte) 0x0D);
        post.saveRingState(0, 0);
        post.saveActTimer(0);
        post.saveS3kRuntimeState(0xAA0, 0);
        post.saveWaterState(0x1000, 0);
        return post;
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
            // GetDemoPtr (sonic3k.asm:9489-9499).
            stream = rom.readU32BE(INPUT_TABLE + demo * 4);
            packed = demo >= 3;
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
            // byte per wait. MHZ/FBZ/SOZ/SS use [duration, buttons], with the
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
