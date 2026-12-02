package com.openggf.game.soniccd;

import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.player.CdPlayerStage;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.trace.HostedTraceTestBoot;
import com.openggf.trace.replay.CdStageReplaySession;
import com.openggf.trace.replay.CdStageTraceComparison;
import com.openggf.trace.FieldComparison;
import com.openggf.trace.FrameComparison;
import com.openggf.trace.TraceBinder;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFrame;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Replays one Sonic CD v5 fixture (any stage payload) through the hosted engine and
 * reports the first diverging row. Trace data is comparison-only: the BK2 supplies the
 * inputs and nothing read from {@code physics.csv} or {@code aux_state.jsonl} reaches
 * the engine.
 *
 * <p>Sampling (K2 report item 13): row N is taken after BK2 row
 * {@code bk2_frame_offset + N} completes. Native iteration 1 (levelFrames=1, row 0)
 * runs only ObjSonic_Init (Sonic/Main.asm:135-157), so row 0 is the loaded state and
 * its BK2 row is consumed without a gameplay step. After that the shared counter model
 * ({@code scd}) chooses a full step or a V-INT-only row, exactly as for Sonic 1.
 */
final class CdFixtureReplay {
    /** One engine row beside its native row. */
    record Row(int row, TraceExecutionPhase phase, int bk2Input, TraceFrame expected, int x, int y, int xSpeed,
               int ySpeed, int gSpeed, int angle, int status, int anim, int mapFrame, int cameraX, int cameraY,
               boolean ramp3d) {
        String format() {
            return String.format("%d %s in=%04X | ENG x=%04X y=%04X xs=%04X ys=%04X g=%04X ang=%02X st=%02X "
                            + "anim=%02X map=%02X cam=%04X,%04X 3d=%d | ROM x=%04X y=%04X xs=%04X ys=%04X g=%04X "
                            + "ang=%02X st=%02X anim=%02X map=%02X cam=%04X,%04X rt=%02X obj=%d",
                    row, phase, bk2Input, x, y, xSpeed, ySpeed, gSpeed, angle, status, anim, mapFrame, cameraX,
                    cameraY, ramp3d ? 1 : 0, expected.x() & 0xFFFF, expected.y() & 0xFFFF,
                    expected.xSpeed() & 0xFFFF, expected.ySpeed() & 0xFFFF, expected.gSpeed() & 0xFFFF,
                    expected.angle() & 0xFF, expected.statusByte() & 0xFF, expected.animationId() & 0xFF,
                    expected.mappingFrame() & 0xFF, expected.cameraX() & 0xFFFF, expected.cameraY() & 0xFFFF,
                    expected.routine() & 0xFF, expected.standOnObj());
        }
    }

    /**
     * The replay's result: {@code rowsCompared} rows replayed from row 0;
     * {@code firstErrorRow} is -1 when every compared row matched, and {@code fields}
     * are the fields in error on that row. A replay that does not stop at the first error
     * also reports the second-divergence view: {@code errorRows} compared rows in error,
     * {@code reconvergeRow} the first matching row after the first error (-1 if none) and
     * {@code secondErrorRow} the first error after that (-1 if none).
     */
    record Outcome(CdStagePayload payload, TraceData trace, int rowsCompared, int firstErrorRow,
                   List<FieldComparison> fields, List<Row> rows, CdLevel level, int errorRows,
                   int reconvergeRow, int secondErrorRow, List<FieldComparison> secondFields) {
        Row row(int index) {
            for (Row r : rows) if (r.row() == index) return r;
            return null;
        }
    }

    /** A fixture: the v5 trace directory and its BK2 movie. */
    record Fixture(CdStagePayload payload, Path traceDir, Path movie) {
        /** {@code <root>/<payload>/trace} and {@code <root>/<payload>/movie.bk2} (rehost-fixtures README). */
        static Fixture under(Path root, CdStagePayload payload) {
            return new Fixture(payload, root.resolve(payload.name()).resolve("trace"),
                    root.resolve(payload.name()).resolve("movie.bk2"));
        }

        boolean present() {
            return Files.isRegularFile(traceDir.resolve("metadata.json")) && Files.isRegularFile(movie);
        }
    }

    private CdFixtureReplay() { }

    /** Optional observers: each replayed row, and the live session after the last row. */
    interface Hooks {
        Hooks NONE = new Hooks() { };

        default void row(int row, AbstractPlayableSprite sonic) { }

        default void after(HeadlessTestRunner runner, AbstractPlayableSprite sonic) throws Exception { }

        /** The section 4 base the load is seeded with; a negative control may move it. */
        default int stageEntryBase(int recorded) { return recorded; }

        /**
         * {@code gameplay.loadTimeSimulation} for the replay's session, and whether the load is seeded. A trace
         * replay ignores the setting (the seed wins), so the default runs {@code NONE} with the seed; a check of
         * normal play's own load (no seed, {@code CdLevelVIntCounter} paced by the profile) names a mode instead.
         */
        default String productionLoadTime() { return null; }
    }

    /**
     * Boots {@code fixture.payload()} from {@code disc}, replays up to {@code lastRow}
     * (inclusive, capped by the trace) and returns the comparison. With
     * {@code stopAtFirstError} the replay ends on the first row in error. Rows in
     * {@code [keepFrom, keepTo]} and the four rows before the first error are kept.
     */
    static Outcome replay(CdDiscDataSource disc, Path configDir, Fixture fixture, int lastRow,
                          boolean stopAtFirstError, int keepFrom, int keepTo) throws Exception {
        return replay(disc, configDir, fixture, lastRow, stopAtFirstError, keepFrom, keepTo, Hooks.NONE);
    }

    /**
     * Replays the {@code rehost-fixtures/<payload>} movie (skipped when the optional native fixture or
     * the disc is absent) through every row up to {@code lastRow}; {@code afterRow} runs after each
     * row is stepped, while the level is still loaded (object-lane observations).
     */
    static Outcome replay(Path configDir, CdStagePayload payload, int lastRow, java.util.function.IntConsumer afterRow)
            throws Exception {
        Path traceDir = CdTestMedia.nativeFile("rehost-fixtures/" + payload + "/trace/metadata.json").getParent();
        Path movie = CdTestMedia.nativeFile("rehost-fixtures/" + payload + "/movie.bk2");
        try (CdDiscDataSource disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            return replay(disc, configDir, new Fixture(payload, traceDir, movie), lastRow, false, -1, -1, afterRow);
        }
    }

    static Outcome replay(CdDiscDataSource disc, Path configDir, Fixture fixture, int lastRow,
                          boolean stopAtFirstError, int keepFrom, int keepTo,
                          java.util.function.IntConsumer afterRow) throws Exception {
        return replay(disc, configDir, fixture, lastRow, stopAtFirstError, keepFrom, keepTo, new Hooks() {
            @Override public void row(int row, AbstractPlayableSprite sonic) { afterRow.accept(row); }
        });
    }

    /** As above, with {@code hooks} seeing every row and the session after the last one. */
    static Outcome replay(CdDiscDataSource disc, Path configDir, Fixture fixture, int lastRow,
                          boolean stopAtFirstError, int keepFrom, int keepTo, Hooks hooks) throws Exception {
        return replaySequence(disc, configDir, List.of(new Leg(fixture, lastRow)), stopAtFirstError, keepFrom, keepTo,
                hooks).getLast();
    }

    /** One stage of a {@link #replaySequence}: its fixture and the last row to replay. */
    record Leg(Fixture fixture, int lastRow) { }

    /**
     * Replays {@code legs} one after another in one gameplay session, as a player goes from stage to stage in one
     * process: the first stage is booted, each later one is loaded over the stage before it through the level owner's
     * stage load ({@code loadZoneAndAct}), with no reset in between. Each leg's movie starts at its own row 0 and is
     * compared with its own trace. A stage whose outcome here differs from {@link #replay} alone carries state across
     * the stage change.
     */
    static List<Outcome> replaySequence(CdDiscDataSource disc, Path configDir, List<Leg> legs,
                                        boolean stopAtFirstError, int keepFrom, int keepTo, Hooks hooks)
            throws Exception {
        EngineContext previous = EngineServices.current();
        TestEnvironment.resetAll();
        try {
            List<Outcome> outcomes = new ArrayList<>();
            for (int n = 0; n < legs.size(); n++) {
                Leg leg = legs.get(n);
                Fixture fixture = leg.fixture();
                var root = n == 0 ? new SonicCdGameModule() : SessionManager.requireCurrentGameModule();
                var session = prepare(fixture, root);
                CdHostedMedia.requireUsa(disc);
                String production = hooks.productionLoadTime();
                HostedTraceTestBoot.StagePreparation prepareLoad = host -> {
                    if (production == null) {
                        int base = stageEntryBase(session.trace());
                        int adjusted = hooks.stageEntryBase(base);
                        if (base == adjusted) {
                            session.prepareStageLoad(host, disc);
                        } else {
                            SonicCdGameModule.seedTraceStageLoad(host, adjusted);
                        }
                    }
                };
                if (n == 0) {
                    HostedTraceTestBoot.boot(configDir, root, disc, session.level(),
                            production == null ? "NONE" : production, prepareLoad);
                } else {
                    prepareLoad.beforeLoad(root);
                    loadStage(fixture.payload());
                }
                outcomes.add(playLoaded(session, leg.lastRow(), stopAtFirstError, keepFrom, keepTo, hooks));
            }
            return outcomes;
        } finally {
            GroundSensor.setLevelManager(null);
            SessionManager.clear();
            GameModuleRegistry.reset();
            if (previous != null) EngineServices.configure(previous);
            TestEnvironment.resetAll();
        }
    }

    /** Loads {@code payload} over the loaded stage through the level owner's stage load. */
    static AbstractPlayableSprite loadStage(CdStagePayload payload) throws Exception {
        GameServices.level().loadZoneAndAct(SonicCdZoneRegistry.zoneIndex(payload),
                SonicCdZoneRegistry.actIndex(payload));
        if (!(GameServices.level().getCurrentLevel() instanceof CdLevel level) || level.payload() != payload) {
            throw new IllegalStateException("Loaded level is not " + payload);
        }
        return (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
    }

    /** Replays {@code fixture}'s movie over the stage just loaded (its row 0 is the loaded state). */
    static Outcome playLoaded(Fixture fixture, int lastRow, boolean stopAtFirstError, int keepFrom,
                              int keepTo, Hooks hooks) throws Exception {
        var world = SessionManager.getCurrentWorldSession();
        CdHostedMedia.requireUsa(world.getDataSource());
        return playLoaded(prepare(fixture, world.resolvedGameModule()), lastRow, stopAtFirstError,
                keepFrom, keepTo, hooks);
    }

    private static CdStageReplaySession prepare(Fixture fixture, com.openggf.game.GameModule host) throws Exception {
        var session = CdStageReplaySession.prepare(TraceData.load(fixture.traceDir()), fixture.movie(), host);
        if (session.payload() != fixture.payload()) {
            throw new IllegalStateException("Fixture names " + fixture.payload() + ", trace names " + session.payload());
        }
        return session;
    }

    private static Outcome playLoaded(CdStageReplaySession session, int lastRow, boolean stopAtFirstError,
                                      int keepFrom, int keepTo, Hooks hooks) throws Exception {
        session.validateLoadedStage();
        TraceData trace = session.trace();
        AbstractPlayableSprite sonic = (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
        CdLevel level = (CdLevel) GameServices.level().getCurrentLevel();
        HeadlessTestRunner runner = new HeadlessTestRunner(sonic);
        runner.setBk2Movie(session.movie(), session.movieOffset());
        TraceBinder binder = binder();
        int last = Math.min(trace.frameCount() - 1, lastRow);
        int firstError = -1;
        List<FieldComparison> fields = List.of();
        List<Row> kept = new ArrayList<>();
        java.util.ArrayDeque<Row> recent = new java.util.ArrayDeque<>();
        int compared = 0;
        int errorRows = 0;
        int reconverge = -1;
        int secondError = -1;
        List<FieldComparison> secondFields = List.of();
        for (int i = 0; i <= last; i++) {
            var driven = session.step(runner::stepFrameFromRecording, runner::skipFrameFromRecording,
                    runner::consumeRecordingFrameInputOnly);
            Row row = capture(i, driven.phase(), driven.raw().input(), driven.raw(), sonic);
            hooks.row(i, sonic);
            recent.addLast(row);
            if (recent.size() > 5) recent.removeFirst();
            if (i >= keepFrom && i <= keepTo) kept.add(row);
            FrameComparison comparison = CdStageTraceComparison.compareRow(binder, trace, driven, sonic);
            if (comparison != null) {
                if (comparison.hasError()) errorRows++;
                if (firstError >= 0 && reconverge < 0 && !comparison.hasError()) {
                    reconverge = i;
                } else if (reconverge >= 0 && secondError < 0 && comparison.hasError()) {
                    secondError = i;
                    secondFields = comparison.divergentFields().stream()
                            .filter(f -> f.severity() == com.openggf.trace.Severity.ERROR).toList();
                }
                if (firstError < 0 && comparison.hasError()) {
                    firstError = i;
                    fields = comparison.divergentFields().stream()
                            .filter(f -> f.severity() == com.openggf.trace.Severity.ERROR).toList();
                    for (Row r : recent) if (!kept.contains(r)) kept.add(r);
                    if (stopAtFirstError) {
                        compared = i + 1;
                        break;
                    }
                }
            }
            compared = i + 1;
        }
        kept.sort(java.util.Comparator.comparingInt(Row::row));
        hooks.after(runner, sonic);
        return new Outcome(session.payload(), trace, compared, firstError, fields, kept, level, errorRows,
                reconverge, secondError, secondFields);
    }

    static TraceFrame completedLevelFrame(TraceData trace, int i, TraceFrame prior, TraceFrame expected,
                                          TraceExecutionPhase phase) {
        return phase == TraceExecutionPhase.FULL_LEVEL_FRAME ? trace.getFrame(completedRow(trace, i)) : expected;
    }

    static int completedRow(TraceData trace, int row) {
        return CdStageTraceComparison.completedRow(trace, row);
    }

    static int levelFrameStart(TraceData trace, int row) {
        return CdStageTraceComparison.levelFrameStart(trace, row);
    }

    static TraceBinder binder() {
        return CdStageTraceComparison.binder();
    }

    static FrameComparison compareNative(TraceBinder binder, TraceFrame expected, TraceFrame actual) {
        return CdStageTraceComparison.compareNative(binder, expected, actual);
    }

    private static Row capture(int i, TraceExecutionPhase phase, int bk2Input, TraceFrame expected,
                               AbstractPlayableSprite sonic) {
        return new Row(i, phase, bk2Input, expected, sonic.getCentreX() & 0xFFFF, sonic.getCentreY() & 0xFFFF,
                sonic.getXSpeed() & 0xFFFF, sonic.getYSpeed() & 0xFFFF, sonic.getGSpeed() & 0xFFFF,
                sonic.getAngle() & 0xFF, statusByte(sonic) & 0xFF,
                sonic.getAnimationId() & 0xFF, sonic.getMappingFrame() & 0xFF,
                GameServices.camera().getX() & 0xFFFF, GameServices.camera().getY() & 0xFFFF,
                CdPlayerStage.onPseudo3dRamp(sonic));
    }

    static int statusByte(AbstractPlayableSprite sonic) {
        return CdStageTraceComparison.statusByte(sonic);
    }

    static FrameComparison compare(TraceBinder binder, TraceFrame expected, AbstractPlayableSprite sonic) {
        return CdStageTraceComparison.compare(binder, expected, sonic);
    }

    /** Boots {@code payload} from {@code disc} for a focused object test; the caller resets the engine. */
    /** No title card stays out longer than this many frames (the stock fixtures release at about 180). */
    private static final int TITLE_CARD_FRAME_CAP = 600;

    /**
     * Steps idle frames until the stage's title card lets go of the controls, as the game does after a load:
     * the stage load sets {@code ctrlLocked} with the title card (Level/Main.asm:272-274) and
     * {@code ObjTitleCard_WaitPLC} clears it (Level/_Objects/Title Card/Main.asm:181-186); until then
     * {@code ObjSonic_Main} keeps {@code playerCtrlHold} instead of the pad (Level/_Objects/Sonic/Main.asm:296-298).
     * Returns the frames stepped; fails when the load did not lock the controls or the card never released them.
     */
    static int releaseTitleCard(HeadlessTestRunner runner) {
        CdLevel level = (CdLevel) GameServices.level().getCurrentLevel();
        if (!level.flags().ctrlLocked) throw new IllegalStateException("the stage load did not lock the controls");
        int frames = 0;
        while (level.flags().ctrlLocked) {
            if (++frames > TITLE_CARD_FRAME_CAP) throw new IllegalStateException("the title card never released the controls");
            runner.stepIdleFrames(1);
        }
        return frames;
    }

    static AbstractPlayableSprite boot(Path configDir, CdDiscDataSource disc, CdStagePayload payload) throws Exception {
        HostedGameMedia.Level stage = new HostedGameMedia.Level(
                SonicCdZoneRegistry.zoneIndex(payload), SonicCdZoneRegistry.actIndex(payload));
        var sprite = HostedTraceTestBoot.boot(configDir, new SonicCdGameModule(), disc, stage, "NONE", host -> { });
        if (!(GameServices.level().getCurrentLevel() instanceof CdLevel level) || level.payload() != payload) {
            throw new IllegalStateException("Loaded level is not " + payload);
        }
        return sprite;
    }

    static int stageEntryBase(TraceData trace) {
        return CdStageReplaySession.stageEntryBase(trace);
    }
}
