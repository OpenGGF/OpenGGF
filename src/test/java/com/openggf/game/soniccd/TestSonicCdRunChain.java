package com.openggf.game.soniccd;

import com.openggf.LevelFrameResult;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.RecordedInputOwnership;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.tools.RecordingFrameDriver;
import com.openggf.trace.replay.CdStageReplaySession.Admission;
import com.openggf.trace.replay.CdStageTraceComparison;
import com.openggf.trace.replay.runs.CdRunReplaySession;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cold launch at the first campaign stage, then one movie and production
 * lifecycle through every edge. Assert the source, destination entry and
 * movie consumption. Every suffix row is compared and its first discrepancy
 * is reported. The strict option also asserts the suffix.
 */
class TestSonicCdRunChain {
    @ParameterizedTest
    @ValueSource(strings = {"act-clear", "present-to-past", "present-to-future"})
    void campaignMovieCrossesItsNativeBoundary(String name) throws Exception {
        String configured = System.getProperty("soniccd.run.root");
        Assumptions.assumeTrue(configured != null && !configured.isBlank(), "Set soniccd.run.root to local candidates");
        Path root = Path.of(configured);
        Path movie = name.equals("act-clear") ? root.resolve("act-clear.bk2")
                : CdTestMedia.nativeFile("rehost-timetravel/" + name + "/movie.bk2");
        Path directory = root.resolve(name);
        assertTrue(Files.isRegularFile(directory.resolve("run_manifest.json")), "Missing run " + name);

        var module = new SonicCdGameModule();
        var replay = CdRunReplaySession.prepare(directory, movie, module,
                CdRunReplaySession.GapComparison.ALIGN_NEUTRAL_TAIL);
        var first = replay.firstStage();
        assertEquals(CdStagePayload.R11A, first.payload(), "New Game's first stage");
        GameServices.configuration().setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        GameServices.configuration().setSessionOverride(SonicConfiguration.LOAD_TIME_SIMULATION, "NONE");
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            boot.setModuleDecorator(host -> {
                try {
                    first.prepareStageLoad(host, disc);
                    return host;
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            var loop = boot.boot(disc, module, first.level().zone(), first.level().act());
            first.validateLoadedStage();
            // Stand in for New Game's already-completed title selection. No gameplay carry or
            // trace value is involved in opening the production campaign route.
            var activeModule = GameServices.module();
            HostedGameMedia.of(activeModule).declareRunPastTrace(activeModule);
            activeModule.onNewGameFromTitle(GameServices.gameState());
            try (var ignored = RecordedInputOwnership.acquire(loop.getInputHandler())) {
                var binder = CdStageTraceComparison.binder();
                var movieInputs = first.movie();
                Bk2FrameInput previous = first.movieOffset() == 0 ? null
                        : movieInputs.getFrame(first.movieOffset() - 1);
                CdLevel current = level();
                RecordingFrameDriver stageDriver = stageDriver(first.movie(), first.movieOffset());
                boolean strictSuffix = Boolean.getBoolean("soniccd.run.strict.suffix");
                String boundaryMismatch = null;
                String suffixMismatch = null;
                int gapRows = 0;
                while (!replay.isComplete()) {
                    int cursor = replay.movieRow();
                    Bk2FrameInput input = movieInputs.getFrame(cursor);
                    var stage = replay.stage();
                    if (stage.isComplete()) {
                        CdStagePayload destination = null;
                        if (!replay.destinationLoadObserved()) {
                            loop.getInputHandler().setLogicalOverride(RecordedInputSnapshots.fromBk2(input, previous));
                            loop.step();
                            previous = input;
                            CdLevel loaded = level();
                            if (loop.getCurrentGameMode() == GameMode.LEVEL && loaded != null && loaded != current) {
                                destination = loaded.payload();
                                current = loaded;
                                System.out.printf("%s production entry %s at BK2 row %d (native row %d)%n",
                                        name, destination, cursor, replay.destinationStage().movieOffset());
                            }
                        }
                        replay.consumeTransitionRow(destination);
                        if (stage == replay.stage()) {
                            gapRows++;
                            continue;
                        }
                        stage = replay.stage();
                        stageDriver = stageDriver(first.movie(), cursor);
                        System.out.printf("%s consumes %d transition gap rows and admits %s at BK2 row %d%n",
                                name, gapRows, stage.payload(), cursor);
                    }
                    var row = stage.prepareNextRow();
                    int mask = switch (row.admission()) {
                        case MAIN_LOOP -> stepMainLoop(stageDriver);
                        case VBLANK_ONLY -> stageDriver.skipFrameFromRecording();
                        case LOADED_ROW_ZERO, UNSERVICED_VBLANK -> stageDriver.consumeRecordingFrameInputOnly();
                    };
                    if (row.admission() == Admission.MAIN_LOOP
                            || row.admission() == Admission.LOADED_ROW_ZERO) {
                        previous = input;
                    }
                    assertSame(current, level(), "Unexpected stage load during comparable movie row " + cursor);
                    assertEquals(movieInputs.getFrameCount() - cursor - 1, stageDriver.getRecordingFramesRemaining(),
                            "Stage driver must consume exactly one physical BK2 row " + cursor);
                    replay.commitStageRow(row, mask);
                    var sonic = GameServices.sprites().getMainPlayable();
                    if (row.index() == 0) {
                        assertEquals(CdStageTraceComparison.expected(stage.trace(), row).rings(),
                                sonic.getRingCount(), stage.payload() + " entry rings");
                    }
                    var comparison = CdStageTraceComparison.compareRow(binder, stage.trace(), row, sonic);
                    if (comparison != null && comparison.hasError()) {
                        String error = stage.payload() + " at BK2 row " + cursor + " " + comparison.divergentFields();
                        if (stage == first || row.index() == 0 || strictSuffix) {
                            if (boundaryMismatch == null) boundaryMismatch = error;
                        } else if (suffixMismatch == null) {
                            suffixMismatch = error;
                            System.out.println(name + " first destination suffix difference: " + error);
                        }
                    }
                }
                assertEquals(movieInputs.getFrameCount(), replay.movieRow());
                assertNull(boundaryMismatch, "Sonic CD source or destination comparison mismatch");
                System.out.printf("%s verified destination entry and consumed %d BK2 rows after cold launch%n",
                        name, replay.movieRow() - first.movieOffset());
            }
        }
    }

    private static CdLevel level() {
        var levels = GameServices.levelOrNull();
        return levels != null && levels.getCurrentLevel() instanceof CdLevel cd ? cd : null;
    }

    private static int stepMainLoop(RecordingFrameDriver driver) {
        for (int attempt = 0; attempt < 4096; attempt++) {
            int input = driver.stepFrameFromRecording();
            if (driver.getLastFrameResult() != LevelFrameResult.SETUP_ONLY) return input;
        }
        throw new IllegalStateException("Sonic CD stage setup did not admit a BK2 row");
    }

    private static RecordingFrameDriver stageDriver(com.openggf.debug.playback.Bk2Movie movie, int offset) {
        var driver = new RecordingFrameDriver(GameServices.sprites().getMainPlayable());
        driver.setBk2Movie(movie, offset);
        return driver;
    }
}
