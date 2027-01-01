package com.openggf.game.soniccd.title;

import com.openggf.control.InputHandler;
import com.openggf.control.TouchControlContext;
import com.openggf.control.NativeTouchMenu;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameServices;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscWork;
import com.openggf.game.soniccd.CdNativeFile;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.timing.DiscWorkRole;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkHandle;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;

/**
 * Hosts the title program ({@link CdTitleProgram}) in {@code TITLE_SCREEN}. The program returns an
 * IPX exit code; the {@link CdSceneCoordinator} turns it into the host's title action.
 */
public final class CdTitleScreen implements TitleScreenProvider, NativeTouchMenu {
    private final CdSceneCoordinator coordinator;
    private final CdProgramScreenRenderer renderer = new CdProgramScreenRenderer();
    private final CdTitleWideScenery wideScenery = new CdTitleWideScenery();
    private CdTitleAssets assets;
    private CdTitleProgram program;
    private GameplayModeContext returnRuntime;
    private HardwareWorkHandle returnEntry;
    private State state = State.INACTIVE;
    private TitleScreenAction action = TitleScreenAction.OTHER;
    private boolean dataSelectRequested;
    /** The option line on the 256-wide title: text between arrows at x 72 and 168, y 181 (Menu/Main.asm:534-538). */
    private static final int OPTION_LEFT = 88, OPTION_RIGHT = 164, ARROW_REACH = 32, OPTION_TOP = 172, OPTION_BOTTOM = 204;
    /** An arrow tap, held like a finger on the pad: the menu samples held input once per program half. */
    private int tappedDirection, tappedFrames;

    public CdTitleScreen(CdSceneCoordinator coordinator) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
    }

    @Override
    public void initialize() {
        dataSelectRequested = false;
        tappedFrames = 0;
        returnRuntime = null;
        returnEntry = null;
        if (assets == null) assets = new CdTitleAssets(coordinator.data());
        // Demo_R11A returns to IPX's GameLoop, which runs a fresh TITLEM
        // (CD Initial Program/IPX.asm:961-970 and :50-78).
        boolean returningFromDemo = coordinator.titleDemo() != null;
        coordinator.titleStarting();
        boolean returningFromOpening = coordinator.consumeOpeningReturn();
        // Lane TA: a program loop IPX runs without .GameLoop (TimeAttack, IPX.asm:1214-1238) passes
        // through this host without running the title.
        TitleScreenAction resume = coordinator.consumeResume();
        if (resume != null) {
            if (returningFromOpening) throw new IllegalStateException("The natural opening must return to a fresh title");
            program = null;
            action = resume;
            state = State.EXITING;
            return;
        }
        program = new CdTitleProgram(assets, coordinator.flow().titleFlags());
        if (returningFromOpening || returningFromDemo) {
            returnRuntime = Objects.requireNonNull(SessionManager.getCurrentGameplayMode(),
                    "Title return requires its production gameplay runtime");
        }
        // SPCmd_LoadTitle plays CDDA_TITLE once with MSCPLAY1 (CD System Program/SPX.asm:1114-1117).
        com.openggf.game.GameServices.audio().playMusic(com.openggf.game.soniccd.audio.CdSubCpuAudio.commandId("SCMD_TITLEMUS"));
        renderer.reset();
        wideScenery.reset();
        action = TitleScreenAction.OTHER;
        state = State.ACTIVE;
    }

    @Override
    public void update(InputHandler input) {
        if (state != State.ACTIVE || program == null) return;
        if (returnEntry != null && !admitReturnEntry()) return;
        var logical = input.logical();
        int tapped = tappedFrames > 0 ? tappedDirection : 0;
        if (tappedFrames > 0) tappedFrames--;
        program.frame(pad(logical.player1()) | tapped, pad(logical.player2()));
        if (returnRuntime != null) prepareReturnEntry();
        // ObjMenu_PlayRingSound queues FM_RING for the cheats (Title Screen/Objects/Menu/Main.asm:476-478).
        for (var sound : program.drainSounds()) com.openggf.game.GameServices.audio().playSfx(com.openggf.audio.GameSound.RING);
        if (program.done()) {
            int code = program.exitCode();
            dataSelectRequested = com.openggf.game.CrossGameFeatureProvider.isS3kDonorActive()
                    && (code == com.openggf.game.soniccd.program.CdProgramFlow.EXIT_NEW_GAME
                    || code == com.openggf.game.soniccd.program.CdProgramFlow.EXIT_LOAD_GAME);
            action = dataSelectRequested ? TitleScreenAction.ONE_PLAYER : coordinator.titleExited(code);
            state = State.EXITING;
        }
    }

    private void prepareReturnEntry() {
        // Start has completed its boot setup and armed its first wait (Title Screen/Main.asm:132-202).
        // SPCmd_LoadTitle loads both title files, with TITLEM as the primary MMD (SPX.asm:1102-1122).
        if (program.phase() != CdTitleProgram.Phase.ENABLE || program.servicedVInts() != 0) {
            throw new IllegalStateException("Title return requires the first prepared TITLEM wait");
        }
        try {
            var file = coordinator.disc().assets().entry(CdNativeFile.TITLEMAIN);
            var work = CdDiscWork.resolve(file, DiscWorkRole.RUN_MMD);
            returnEntry = returnRuntime.hardwareTiming().submit(work.preparedDiscWorkSubmission());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private boolean admitReturnEntry() {
        returnRuntime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_PROGRAM_ENTRY);
        var timing = returnRuntime.hardwareTiming();
        if (!timing.isReady(returnEntry)) return false;
        timing.claim(returnEntry);
        returnEntry = null;
        returnRuntime = null;
        return true;
    }

    /**
     * The native pad byte ReadController builds (Main.asm:582-606): bit 0 Up, 1 Down, 2 Left,
     * 3 Right, 4 B, 5 C, 6 A, 7 Start. Engine action bits are A=1, B=2, C=4.
     */
    public static int pad(PlayerInputState player) {
        int actions = player.actionHeldMask();
        return (player.heldMask() & 0x0F)
                | ((actions & 2) != 0 ? 0x10 : 0)
                | ((actions & 4) != 0 ? 0x20 : 0)
                | ((actions & 1) != 0 ? 0x40 : 0)
                | (player.startHeld() ? 0x80 : 0);
    }

    /** PRESS START takes a tap anywhere; the option carousel needs Left and Right as well. */
    @Override public boolean showsChoices() { return state == State.ACTIVE && program != null && program.menuOpen(); }

    @Override public TouchControlContext touchContext() {
        if (showsChoices()) return TouchControlContext.TITLE_SELECT;
        return state == State.ACTIVE && program != null && program.acceptsMenuInput()
                ? TouchControlContext.TITLE_PAD : TouchControlContext.TITLE;
    }

    /** The option line holds one option between two arrows: the text confirms it, an arrow holds that direction. */
    @Override
    public Tap tapChoice(int x, int y) {
        if (!showsChoices() || y < OPTION_TOP || y >= OPTION_BOTTOM) return Tap.IGNORED;
        int nativeX = x - (Math.max(320, GameServices.graphics().getProjectionWidth()) - 256) / 2;
        if (nativeX >= OPTION_LEFT && nativeX < OPTION_RIGHT) return Tap.CONFIRM_WITH_START;
        if (nativeX < OPTION_LEFT - ARROW_REACH || nativeX >= OPTION_RIGHT + ARROW_REACH) return Tap.IGNORED;
        tappedDirection = nativeX < OPTION_LEFT ? 0x04 : 0x08;
        tappedFrames = 4;
        return Tap.SELECTED;
    }

    @Override
    public void draw() {
        if (program == null) return;
        wideScenery.render(renderer, program);
    }

    @Override public void setClearColor() { if (program != null) renderer.setClearColor(program.screen()); }

    @Override
    public void reset() {
        program = null;
        returnRuntime = null;
        returnEntry = null;
        state = State.INACTIVE;
    }

    @Override public State getState() { return state; }
    @Override public boolean isExiting() { return state == State.EXITING; }
    @Override public boolean isActive() { return state != State.INACTIVE; }

    /** The host may read the action again while its exit fade runs, so reading does not clear it. */
    @Override
    public TitleScreenAction consumeExitAction() {
        return state == State.EXITING ? action : TitleScreenAction.OTHER;
    }

    @Override public int startZoneIndex() { return coordinator.titleStartZone(); }
    @Override public int startActIndex() { return coordinator.titleStartAct(); }

    public boolean dataSelectRequested() { return dataSelectRequested; }

    /** The running program, for tests. */
    public CdTitleProgram program() { return program; }
}
