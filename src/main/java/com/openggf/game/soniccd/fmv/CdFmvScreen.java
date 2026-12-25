package com.openggf.game.soniccd.fmv;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscWork;
import com.openggf.game.soniccd.CdNativeFile;
import com.openggf.game.soniccd.audio.CdSubCpuAudio;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.title.CdTitleScreen;
import com.openggf.game.timing.DiscWorkRole;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Hosts the opening video ({@code OPENING}) in the {@code OPTIONS} native-program mode: IPX's attract
 * {@code Demo} runs it from the title ({@code .Demos}, IPX.asm:948-954) and returns to {@code .GameLoop}. Its
 * PCM goes through the sub-CPU audio owner's chip ({@link CdSubCpuAudio#beginProgramPcm}).
 */
public final class CdFmvScreen implements NativeMenuScreen {
    private enum Phase { INACTIVE, TITLE_EXIT_VSYNC, OPENING_ENTRY, PLAYING, OPENING_EXIT_VSYNC, EXITING }

    private final CdSceneCoordinator coordinator;
    private final CdProgramScreenRenderer renderer = new CdProgramScreenRenderer();
    private CdOpeningProgram program;
    private CdSubCpuAudio audio;
    private GameplayModeContext openingRuntime;
    private HardwareWorkHandle openingEntry;
    private HardwareWorkHandle streamStart;
    private Phase phase = Phase.INACTIVE;

    public CdFmvScreen(CdSceneCoordinator coordinator) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
    }

    @Override public GameMode mode() { return GameMode.OPTIONS; }

    @Override
    public void initialize() {
        reset();
        renderer.reset();
        // RunMMD (CD Initial Program/IPX.asm:1372-1387) waits one screen-off VSync
        // after TITLEM returns, before its caller dispatches the opening program.
        phase = Phase.TITLE_EXIT_VSYNC;
    }

    private void startOpening() {
        audio = subCpuAudio();
        CdSubCpuAudio.ProgramPcm pcm = audio != null ? audio.beginProgramPcm() : CdSubCpuAudio.ProgramPcm.detached();
        program = opening(new CdFmvAssets(coordinator.data()), coordinator.disc().assets(), pcm,
                com.openggf.game.soniccd.CdLoadTiming.programTiming(),
                openingRuntime == null ? () -> true : this::admitStreamStart);
        phase = Phase.PLAYING;
    }

    private void prepareOpening() {
        var runtime = SessionManager.getCurrentGameplayMode();
        if (runtime == null || runtime.hardwareTiming().admissionPolicyFor(HardwareWorkKind.DISC_WORK)
                != HardwareReadinessAdmissionPolicy.RECORDED) {
            startOpening();
            return;
        }
        // SPCmd_LoadOpening loads OPEN_M and OPEN_S (CD System Program/SPX.asm:1393-1412).
        // IPX invokes the prepared primary MMD afterward (CD Initial Program/IPX.asm:1372-1387).
        coordinator.data().file(CdNativeFile.OPENMAIN);
        coordinator.data().file(CdNativeFile.OPENSUB);
        openingRuntime = runtime;
        openingEntry = submitPrepared(CdNativeFile.OPENMAIN, DiscWorkRole.RUN_MMD);
        phase = Phase.OPENING_ENTRY;
        serviceOpeningEntry();
    }

    private void serviceOpeningEntry() {
        openingRuntime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_PROGRAM_ENTRY);
        var timing = openingRuntime.hardwareTiming();
        if (!timing.isReady(openingEntry)) return;
        timing.claim(openingEntry);
        openingEntry = null;
        startOpening();
    }

    private boolean admitStreamStart() {
        // CdOpeningProgram calls after its first whole bank is resident, at Start's WaitWordRAMSwap.
        if (streamStart == null) streamStart = submitPrepared(CdNativeFile.OPENSTM, DiscWorkRole.STREAM_START);
        openingRuntime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_DATA_READY);
        var timing = openingRuntime.hardwareTiming();
        if (!timing.isReady(streamStart)) return false;
        timing.claim(streamStart);
        streamStart = null;
        return true;
    }

    private HardwareWorkHandle submitPrepared(CdNativeFile file, DiscWorkRole role) {
        var work = CdDiscWork.resolve(entry(coordinator.disc().assets(), file), role);
        return openingRuntime.hardwareTiming().submit(work.preparedDiscWorkSubmission());
    }

    /** {@code SPCmd_LoadOpening} (SPX.asm:1393-1412): OPEN_M.MMD with OPEN_S.BIN streaming OPN.STM. */
    public static CdOpeningProgram opening(CdFmvAssets assets, com.openggf.game.soniccd.media.CdProgramAssets disc,
                                           CdSubCpuAudio.ProgramPcm pcm) {
        return opening(assets, disc, pcm, null);
    }

    /** As above, the stream's read paced by {@code timing}'s load-time profile ({@link CdFmvStreamer#seekFor}). */
    public static CdOpeningProgram opening(CdFmvAssets assets, com.openggf.game.soniccd.media.CdProgramAssets disc,
                                           CdSubCpuAudio.ProgramPcm pcm,
                                           com.openggf.game.timing.HardwareTimingService timing) {
        return opening(assets, disc, pcm, timing, () -> true);
    }

    static CdOpeningProgram opening(CdFmvAssets assets, com.openggf.game.soniccd.media.CdProgramAssets disc,
                                    CdSubCpuAudio.ProgramPcm pcm,
                                    com.openggf.game.timing.HardwareTimingService timing,
                                    BooleanSupplier admitFirstBank) {
        CdFmvStreamer streamer = new CdFmvStreamer(new CdFmvStream(disc, CdNativeFile.OPENSTM),
                CdFmvStream.Layout.SOUND, pcm, assets.from("pcmRegValues", 14),
                CdFmvStreamer.seekFor(timing, entry(disc, CdNativeFile.OPENSTM)));
        return new CdOpeningProgram(assets, streamer, admitFirstBank);
    }

    /** The stream file's directory entry (its position and size key its read). */
    public static com.openggf.data.cd.Iso9660FileSystem.Entry entry(com.openggf.game.soniccd.media.CdProgramAssets disc,
                                                                    CdNativeFile file) {
        try {
            return disc.entry(file);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException("directory entry for " + file, e);
        }
    }

    static CdSubCpuAudio subCpuAudio() {
        var manager = GameServices.audio();
        return manager != null && manager.getAudioProfile() instanceof SonicCdAudioProfile cd ? cd.subCpuAudio() : null;
    }

    @Override
    public void update(InputHandler input) {
        switch (phase) {
            case TITLE_EXIT_VSYNC -> prepareOpening();
            case OPENING_ENTRY -> serviceOpeningEntry();
            case PLAYING -> {
                program.frame(CdTitleScreen.pad(input.logical().player1()));
                if (program.done()) {
                    releaseAudio();
                    // RunMMD executes the same screen-off VSync after OPEN_M returns.
                    // .GameLoop (CD Initial Program/IPX.asm:50-73) starts the next title afterward.
                    phase = Phase.OPENING_EXIT_VSYNC;
                }
            }
            case OPENING_EXIT_VSYNC -> phase = Phase.EXITING;
            default -> { }
        }
    }

    @Override public void draw() { if (program != null) renderer.draw(program.screen().frame(), program.sideCells()); }

    @Override public void setClearColor() { if (program != null) renderer.setClearColor(program.screen().frame()); }

    @Override
    public void reset() {
        releaseAudio();
        program = null;
        openingRuntime = null;
        openingEntry = null;
        streamStart = null;
        phase = Phase.INACTIVE;
    }

    private void releaseAudio() {
        if (audio == null) return;
        audio.endProgramPcm();
        audio = null;
    }

    @Override
    public Exit consumeExit() {
        if (phase != Phase.EXITING) return Exit.NONE;
        if (openingRuntime != null && !program.streamer().stopRequested()) coordinator.programReturnedNaturally();
        openingRuntime = null;
        phase = Phase.INACTIVE;
        program = null;
        return new Exit(Destination.TITLE_SCREEN, null, false);
    }

    /** The running program, for tests. */
    public CdOpeningProgram program() { return program; }
}
