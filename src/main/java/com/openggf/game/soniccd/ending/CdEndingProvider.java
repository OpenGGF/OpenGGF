package com.openggf.game.soniccd.ending;

import com.openggf.control.InputHandler;
import com.openggf.game.EndingPhase;
import com.openggf.game.EndingProvider;
import com.openggf.game.GameServices;
import com.openggf.game.internal.EndingEntryPresentation;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscWork;
import com.openggf.game.soniccd.CdNativeFile;
import com.openggf.game.soniccd.audio.CdSubCpuAudio;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import com.openggf.game.soniccd.fmv.CdFmvAssets;
import com.openggf.game.soniccd.program.CdProgramRequest;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.title.CdTitleScreen;
import com.openggf.game.timing.DiscWorkRole;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;

import java.util.Objects;

/**
 * The campaign's ending in {@code ENDING_CUTSCENE}: after the final act IPX's {@code GameDone} picks the good or
 * bad ending (IPX.asm:301-326) and the coordinator asks for the credits transition; this provider runs
 * {@link CdEndingProgram} for {@code flow.endingId()}, again while its return code is negative, and is complete
 * when IPX returns to {@code .GameLoop}. The video and credits run as {@link EndingPhase#CUTSCENE}; the final image,
 * which reads Start, as {@link EndingPhase#POST_CREDITS}. The program owns its own fades, so the engine's entry
 * fade is skipped.
 */
public final class CdEndingProvider implements EndingProvider, EndingEntryPresentation {
    private final CdSceneCoordinator coordinator;
    private final CdProgramScreenRenderer renderer = new CdProgramScreenRenderer();
    private CdEndingProgram program;
    private CdSubCpuAudio audio;
    private boolean complete;
    private int pad;
    private boolean good;
    private GameplayModeContext recordedRuntime;
    private HardwareWorkHandle entry;
    private HardwareWorkHandle streamStart;

    public CdEndingProvider(CdSceneCoordinator coordinator) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
    }

    @Override public boolean ownsEntryPresentation() { return true; }

    @Override
    public void initialize() {
        CdProgramRequest.Ending step = coordinator.pendingEnding();
        good = step != null ? step.good() : coordinator.flow().endingId() == 0x7F;
        var manager = GameServices.audio();
        audio = manager != null && manager.getAudioProfile() instanceof SonicCdAudioProfile cd ? cd.subCpuAudio() : null;
        program = null;
        entry = null;
        streamStart = null;
        complete = false;
        var runtime = SessionManager.getCurrentGameplayMode();
        recordedRuntime = runtime != null && runtime.hardwareTiming().admissionPolicyFor(HardwareWorkKind.DISC_WORK)
                == HardwareReadinessAdmissionPolicy.RECORDED ? runtime : null;
        if (recordedRuntime == null) {
            start();
            return;
        }
        // SPCmd_LoadBadEnd / SPCmd_LoadGoodEnd load ENDING.MMD and the stream's sub file (CD System
        // Program/SPX.asm:1418-1462). GameDone (IPX.asm:301-326) then invokes the prepared program through
        // RunMMD (IPX.asm:1307-1390).
        entry = submitPrepared(CdNativeFile.ENDMAIN, DiscWorkRole.RUN_MMD);
        serviceEntry();
    }

    private void serviceEntry() {
        recordedRuntime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_PROGRAM_ENTRY);
        var timing = recordedRuntime.hardwareTiming();
        if (!timing.isReady(entry)) return;
        timing.claim(entry);
        entry = null;
        start();
    }

    private boolean admitStreamStart() {
        // Start's first Ending_WaitWordRamSwap return has a whole bank of the selected stream resident.
        if (streamStart == null) streamStart = submitPrepared(CdEndings.stream(good), DiscWorkRole.STREAM_START);
        recordedRuntime.serviceHardwareTimingBoundary(HardwareServiceBoundary.DISC_DATA_READY);
        var timing = recordedRuntime.hardwareTiming();
        if (!timing.isReady(streamStart)) return false;
        timing.claim(streamStart);
        streamStart = null;
        return true;
    }

    private HardwareWorkHandle submitPrepared(CdNativeFile file, DiscWorkRole role) {
        var work = CdDiscWork.resolve(com.openggf.game.soniccd.fmv.CdFmvScreen.entry(coordinator.disc().assets(), file), role);
        return recordedRuntime.hardwareTiming().submit(work.preparedDiscWorkSubmission());
    }

    private void start() {
        if (program != null && recordedRuntime != null) {
            // A replayed ending (mmdReturnCode negative) is outside the recorded proof.
            throw new IllegalStateException("A replayed Sonic CD ending has no recorded disc work");
        }
        CdSubCpuAudio.ProgramPcm pcm = audio != null ? audio.beginProgramPcm() : CdSubCpuAudio.ProgramPcm.detached();
        program = CdEndings.program(new CdFmvAssets(coordinator.data()), coordinator.disc().assets(), good, pcm,
                com.openggf.game.soniccd.CdLoadTiming.programTiming(),
                recordedRuntime == null ? () -> true : this::admitStreamStart);
        renderer.reset();
        complete = false;
    }

    @Override
    public void update() {
        if (entry != null) {
            serviceEntry();
            return;
        }
        if (program == null || complete) return;
        program.frame(pad);
        if (!program.done()) return;
        if (audio != null) audio.endProgramPcm();
        if (coordinator.pendingEnding() == null) { complete = true; return; }
        CdProgramRequest next = coordinator.endingReturned(program.returnCode());
        if (next instanceof CdProgramRequest.Ending again) {
            good = again.good();
            start();
        } else {
            complete = true;
            // Natural retirement returns through RunMMD's outgoing wait (IPX.asm:1307-1390), then .GameLoop
            // (IPX.asm:50-66) runs a fresh TITLEM.
            if (recordedRuntime != null) coordinator.programReturnedNaturally();
            recordedRuntime = null;
        }
    }

    @Override
    public void updatePostCredits(InputHandler input) {
        pad = CdTitleScreen.pad(input.logical().player1());
        update();
    }

    @Override public void draw() { if (program != null) renderer.draw(program.screen().frame()); }

    @Override public void setClearColor() { if (program != null) renderer.setClearColor(program.screen().frame()); }

    @Override
    public EndingPhase getCurrentPhase() {
        if (complete) return EndingPhase.FINISHED;
        return program != null && program.inImage() ? EndingPhase.POST_CREDITS : EndingPhase.CUTSCENE;
    }

    @Override public boolean isComplete() { return complete; }

    /** The running program, for tests. */
    public CdEndingProgram program() { return program; }
}
