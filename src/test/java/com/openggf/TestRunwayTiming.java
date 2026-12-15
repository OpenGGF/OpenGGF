package com.openggf;

import com.openggf.game.mutators.MonitorContent;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.rewind.snapshot.GameRngSnapshot;
import com.openggf.game.rewind.snapshot.TimerManagerSnapshot;
import com.openggf.game.session.EngineTiming;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1MZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2MechaSonicInstance;
import com.openggf.game.sonic3k.objects.AizMinibossInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.LevelSceneActAccess;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.scene.SceneGameplay;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import openggf.bossrush.BossRushTestDriver;
import openggf.timeattack.TimeAttackAttempt;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;

import static com.openggf.TestHostedCartridgeHandoff.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Compare two full fights, a playable stop and the result across different
 * waits on the production worker. The ordinary suite uses a worker barrier.
 * Set openggf.test.fairness for real 0, 4 and 15 second waits from the stop exit at gameplay cadence.
 * Origin: Boss Rush continuous approach investigation, 13 December 2026.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestRunwayTiming {
    private static final boolean PACED = Boolean.getBoolean("openggf.test.fairness");
    // This framing can reach full speed on a final walking pose. A late
    // worker must still deliver a departure, including with a stop shield.
    private static final int OUTPUT = Integer.getInteger("openggf.test.trackWidth", 426);

    @Test
    void emeraldHillToAngelIsland() throws Exception {
        compare(new Passage(GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ,
                Sonic2EHZBossInstance.class, new RunHandle.Destination("s3k", AIZ, 0),
                RomTestUtils.ensureSonic3kRomAvailable(), AizMinibossInstance.class));
    }

    @Test
    void greenHillToEmeraldHill() throws Exception {
        compare(fromGreenHill(EHZ_APPROACH, Sonic2EHZBossInstance.class));
    }

    @Test
    void greenHillToSilverSonic() throws Exception {
        compare(fromGreenHill(new RunHandle.Encounter(10, 0, 0x170, 0x12C, 0x87), Sonic2MechaSonicInstance.class));
    }

    @Test
    void directJoinWithoutPitStopMatchesAcrossWorkerWaits() throws Exception {
        compare(new Passage(GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ,
                Sonic2EHZBossInstance.class, new RunHandle.Destination("s3k", AIZ, 0),
                RomTestUtils.ensureSonic3kRomAvailable(), AizMinibossInstance.class), false);
    }

    @Test
    void greenHillToEmeraldHillToAngelIsland() throws Exception {
        File s1 = RomTestUtils.ensureSonic1RomAvailable();
        File s2 = RomTestUtils.ensureSonic2RomAvailable();
        File s3k = RomTestUtils.ensureSonic3kRomAvailable();
        boolean available = PresentationOffscreenTestContext.requested() && s1 != null && s2 != null && s3k != null;
        if (PACED) assertTrue(available, "The 3-boss custom fairness comparison requires EGL and all three cartridges");
        assumeTrue(available);
        var spec = new ChainSpec(
                List.of("GHZ", "EHZ", "AIZ1"),
                List.of(GameId.S1, GameId.S2, GameId.S3K),
                List.of(Sonic1GHZBossInstance.class, Sonic2EHZBossInstance.class, AizMinibossInstance.class),
                List.of(GHZ.centreX(), EHZ_APPROACH.centreX(), AIZ.centreX()),
                List.of("s1", "s2", "s3k"),
                s1, s2, s3k);
        compareThreeBossChain(spec);
    }

    @Test
    void greenHillToEmeraldHillToMarbleRevisit() throws Exception {
        File s1 = RomTestUtils.ensureSonic1RomAvailable();
        File s2 = RomTestUtils.ensureSonic2RomAvailable();
        boolean available = PresentationOffscreenTestContext.requested() && s1 != null && s2 != null;
        if (PACED) assertTrue(available, "The s1->s2->s1 revisit fairness comparison requires EGL and both cartridges");
        assumeTrue(available);
        var spec = new ChainSpec(
                List.of("GHZ", "EHZ", "MZ"),
                List.of(GameId.S1, GameId.S2, GameId.S1),
                List.of(Sonic1GHZBossInstance.class, Sonic2EHZBossInstance.class, Sonic1MZBossInstance.class),
                List.of(GHZ.centreX(), EHZ_APPROACH.centreX(), 0x16A0),
                List.of("s1", "s2"),
                s1, s2, null);
        compareThreeBossChain(spec);
    }

    private record ChainSpec(List<String> ids, List<GameId> games,
                             List<Class<? extends AbstractBossInstance>> bosses,
                             List<Integer> entryX, List<String> availableGames,
                             File s1, File s2, File s3k) { }

    private record ChainRecord(int waited, List<String> splitIds, List<Integer> triggers,
                               List<World> joins, List<World> atTriggers,
                               List<Clock> steps, BossRushTestDriver.Result result) { }

    private static void compareThreeBossChain(ChainSpec spec) throws Exception {
        var baseline = exerciseThreeBossChain(spec, 0, 0, false);
        int previousWait = PACED ? -1 : baseline.waited();
        for (int delay : PACED ? new int[]{0, 4000, 15000} : new int[]{0}) {
            var delayed = exerciseThreeBossChain(spec, delay, PACED ? 0 : baseline.waited() + 120, true);
            assertTrue(delayed.waited() > previousWait, "a genuinely longer multi-handoff runway");
            previousWait = delayed.waited();
            assertEquals(spec.ids(), delayed.splitIds());
            assertEquals(baseline.splitIds(), delayed.splitIds());
            assertEquals(baseline.triggers(), delayed.triggers(), "native trigger steps from publish");
            assertEquals(baseline.joins(), delayed.joins(), "state on crossing each fixed floor join");
            assertEquals(baseline.atTriggers(), delayed.atTriggers(), "state on the last free step before each arena");
            assertEquals(baseline.steps().size(), delayed.steps().size());
            for (int i = 0; i < baseline.steps().size(); i++) {
                assertEquals(baseline.steps().get(i), delayed.steps().get(i), "clock trace at step " + i);
            }
            assertEquals(baseline.result(), delayed.result());
        }
    }

    private static ChainRecord exerciseThreeBossChain(ChainSpec spec,
                                                      int delay, int heldTicks, boolean prepared) throws Exception {
        var settings = new GameplayCaptureSession.Settings(OUTPUT == 426 ? 400 : OUTPUT, "sonic", "", "off",
                null, null, null);
        var driver = BossRushTestDriver.cartridges("sonic", spec.ids().toArray(String[]::new));
        if (!prepared) driver.omitRouteHint();
        try (var session = new GameplayCaptureSession(settings, OUTPUT)) {
            GameServices.configuration().setSessionOverride(GameId.S1.romGame().configurationKey(), spec.s1().getAbsolutePath());
            GameServices.configuration().setSessionOverride(GameId.S2.romGame().configurationKey(), spec.s2().getAbsolutePath());
            if (spec.s3k() != null) {
                GameServices.configuration().setSessionOverride(GameId.S3K.romGame().configurationKey(), spec.s3k().getAbsolutePath());
            }
            session.enableAudio();
            session.boot(spec.s1().toPath(), GHZ.zone(), GHZ.act(), settings);
            var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
            SessionManager.getCurrentGameplayMode().beginGameplayRun(policy, GHZ.zone(), GHZ.act());
            driver.launchPassage(new SceneGameplay() {
                @Override public List<String> availableGames() { return spec.availableGames(); }
                @Override public RunHandle launch(RunSpec runSpec, RunHost host) {
                    return session.loop().beginHostedRun(runSpec, host, reason -> assertEquals(RunEndReason.LEFT, reason));
                }
            });
            var level = GameServices.level();
            LevelSceneActAccess.prepareSpawn(level, OptionalInt.of(GHZ.centreX()), OptionalInt.of(GHZ.centreY()));
            level.loadZoneAndAct(GHZ.zone(), GHZ.act());
            session.loop().announceHostedRunLevelReady(false);
            return playThreeBossChain(spec, session, driver, delay, heldTicks);
        }
    }

    private static ChainRecord playThreeBossChain(ChainSpec spec, GameplayCaptureSession session,
                                                  BossRushTestDriver driver, int delay, int heldTicks) throws Exception {
        var races = Arrays.stream(TimeAttackAttempt.TimingRule.values()).map(TimeAttackAttempt::new).toList();
        var trace = new ArrayList<Clock>();
        var joins = new ArrayList<World>();
        var atTriggers = new ArrayList<World>();
        var triggers = new ArrayList<Integer>();
        int stage = 0;
        var stageLevel = GameServices.level();
        boolean[] hit = new boolean[3];
        int totalWaited = 0, stageWaited = 0, incoming = 0, rest = 0;
        int trigger = -1;
        boolean joined = false;
        boolean mzJump1 = false, mzJump2 = false;
        long lastStart = 0;
        Clock frozen = null;
        Clock atHit = null;
        CompletableFuture<Long> elapsed = null;
        PreparedLevelWorkerTestSync.WorkerHold barrier = null;
        session.player().setInvulnerableFrames(2000);
        try {
            for (int tick = 0; tick < 8000 && driver.result() == null; tick++) {
                if (driver.startsRunway()) {
                    session.player().setInvulnerableFrames(0);
                    frozen = trace.getLast();
                    rest = 0;
                    stageWaited = 0;
                    if (PACED || heldTicks > 0) barrier = PreparedLevelWorkerTestSync.holdWorker();
                    elapsed = PreparedLevelWorkerTestSync.delayNextBuild(delay);
                }
                boolean expectsStop = driver.pitStopDueAfter(stage);
                if (barrier != null && (PACED ? (!expectsStop || rest > 0) && !driver.restStopVisible()
                        : stageWaited >= heldTicks / 2)) {
                    barrier.close();
                    barrier = null;
                }
                boolean onOutgoingWait = frozen != null && GameServices.level() == stageLevel && hit[stage];
                if (PACED && onOutgoingWait) {
                    LockSupport.parkNanos(lastStart + 1_000_000_000L / 60 - System.nanoTime());
                    lastStart = System.nanoTime();
                }
                var camera = GameServices.camera();
                String stageId = spec.ids().get(stage);
                boolean locked = GameServices.gameState().getCurrentBossId() != 0 && (stage == 0
                        || !stageId.equals("AIZ1") || camera.getMinX() == camera.getMaxX());
                int held = hit[stage] || !locked ? INPUT_RIGHT
                        : stage > 0 && session.player().getGSpeed() > 0 ? INPUT_LEFT : 0;
                if (stageId.equals("MZ") && joined && trigger < 0) {
                    int px = session.player().getCentreX();
                    boolean air = session.player().getAir();
                    if (!mzJump1 && px >= 0x1758 && !air) {
                        held = INPUT_RIGHT | INPUT_JUMP;
                        mzJump1 = true;
                    } else if (mzJump1 && !mzJump2 && px >= 0x1830 && !air) {
                        held = INPUT_RIGHT | INPUT_JUMP;
                        mzJump2 = true;
                    } else if (mzJump2) {
                        held = INPUT_RIGHT | INPUT_JUMP;
                    }
                }
                if (driver.restStopVisible()) {
                    assertTrue(expectsStop, "pit stop opens only when cadence says it is due");
                    assertFalse(driver.handle.encounterReady(), "the runner is inside the stop");
                    rest++;
                }
                var boss = attackable(spec.bosses().get(stage));
                if (boss instanceof Sonic1MZBossInstance mz && mz.getState().routineSecondary == 0) {
                    boss = null; // still flying in
                }
                if (boss != null && !hit[stage] && (stage == 0 || locked)) {
                    BossRushSceneFixture.hitDuringObjectPass(boss, true);
                    hit[stage] = true;
                }
                var prior = driver.step;
                step(session, held);
                var sample = driver.step;
                assertNotSame(prior, sample, "a live step even while the worker is held");
                assertFalse(GameServices.graphics().getUiRenderPipeline().isFadeActive());
                races.forEach(r -> r.onFrame(sample.heldMask(), sample.actComplete(), sample.checkpointIndex(), sample.race()));
                var clock = new Clock(driver.result() == null ? session.loop().hostedRuns.hudTimeFrames()
                        : driver.result().totalFrames(), driver.splitFrames(),
                        races.stream().map(Race::read).toList(),
                        GameServices.level().getLevelGamestate().getTimerFrames(), sample.race().suspended());
                var postLevel = GameServices.level();
                if (frozen != null && postLevel != stageLevel) {
                    assertEquals(expectsStop, rest > 0, "pit stop cadence on handoff from stage " + stage);
                    stage++;
                    stageLevel = postLevel;
                    assertEquals(spec.games().get(stage), GameServices.module().getGameId(),
                            "expected destination cartridge at stage " + stage);
                    incoming = 0;
                    trigger = -1;
                    joined = false;
                    session.player().setInvulnerableFrames(2000);
                    if (elapsed != null) {
                        assertTrue(elapsed.get() / 1_000_000 >= delay);
                        elapsed = null;
                    }
                }
                if (sample.bossDefeated()) {
                    atHit = clock;
                    assertEquals(stage + 1, clock.splits().size(), "record the split on the defeat step");
                }
                if (atHit != null) {
                    assertEquals(atHit.total(), clock.total(), "the defeat sequence is untimed");
                    assertEquals(atHit.splits(), clock.splits(), "split must stay on the hit");
                }
                boolean waiting = frozen != null && postLevel == stageLevel && hit[stage];
                boolean approaching = frozen != null && !waiting && trigger < 0;
                assertEquals(waiting || approaching, sample.race().suspended(), "suspension on step " + tick);
                if (waiting || approaching) {
                    assertEquals(frozen.total(), clock.total(), "run time before the native trigger");
                    assertEquals(frozen.splits(), clock.splits(), "cleared splits before the native trigger");
                    assertEquals(frozen.races(), clock.races(), "all timing modes before the native trigger");
                }
                if (waiting) {
                    assertFalse(sample.bossArenaActive(), "retired arena must not reopen a split");
                    stageWaited++;
                    totalWaited++;
                } else {
                    trace.add(clock);
                }
                if (stage > 0 && !waiting) {
                    incoming++;
                    if (trigger < 0 && sample.bossArenaActive()) {
                        assertTrue(joined, "reach the approach before the native trigger for stage " + stage);
                        trigger = incoming;
                        triggers.add(trigger);
                        atHit = null;
                    }
                    if (trigger > 0 && incoming == trigger + 1) {
                        assertEquals(frozen.total() + 1, clock.total(), "first counted fight step");
                        frozen = null;
                    }
                    if (!joined && session.player().getCentreX() >= (spec.entryX().get(stage) & -16)) {
                        joins.add(World.read(session, session.render()));
                        joined = true;
                        continue;
                    }
                }
                session.renderFrame();
                if (stage > 0 && !waiting && incoming == trigger && trigger > 0) {
                    atTriggers.add(World.read(session, ScreenshotCapture.captureFramebuffer(OUTPUT, 224)));
                }
            }
        } finally {
            if (barrier != null) barrier.close();
        }
        assertNotNull(driver.result(), "3-boss custom chain completed: " + spec.ids());
        assertTrue(driver.result().cleared());
        assertEquals(2, joins.size());
        assertEquals(2, atTriggers.size());
        assertEquals(2, triggers.size());
        assertEquals(spec.ids(), driver.splitIds());
        assertEquals(driver.result().totalFrames(), driver.splitFrames().stream().mapToInt(Integer::intValue).sum());
        return new ChainRecord(totalWaited, driver.splitIds(), triggers, joins, atTriggers, trace, driver.result());
    }

    private static Passage fromGreenHill(RunHandle.Encounter entry, Class<? extends AbstractBossInstance> boss)
            throws Exception {
        return new Passage(GameId.S1, RomTestUtils.ensureSonic1RomAvailable(), GHZ,
                Sonic1GHZBossInstance.class, new RunHandle.Destination("s2", entry),
                RomTestUtils.ensureSonic2RomAvailable(), boss);
    }

    private record Passage(GameId source, File rom, RunHandle.Encounter start,
                           Class<? extends AbstractBossInstance> first,
                           RunHandle.Destination target, File nextRom, Class<? extends AbstractBossInstance> second) { }

    private record Race(int frame, int start, int elapsed, int lap, TimeAttackAttempt.Phase phase,
                        List<Integer> checkpoints, List<Integer> laps) {
        static Race read(TimeAttackAttempt attempt) {
            return new Race(attempt.frameCount(), attempt.clockStartFrame(), attempt.elapsedDisplayFrames(),
                    attempt.currentLapFrames(), attempt.phase(), Arrays.stream(attempt.splitFrames()).boxed().toList(),
                    Arrays.stream(attempt.lapFrames()).boxed().toList());
        }
    }
    private record Clock(int total, List<Integer> splits, List<Race> races, long level, boolean suspended) { }
    private record Bank(int rings, int lives, int score, ShieldType shield, int ringAwards) {
        static Bank read(GameplayCaptureSession session) {
            var state = GameServices.gameState();
            return new Bank(session.player().getRingCount(), state.getLives(), state.getScore(),
                    session.player().getShieldType(), GameServices.level().getLevelGamestate().getRingExtraLifeFlags());
        }
    }
    private record World(PlayableSpriteInternalAccess.GhostPresentationState player, Bank bank,
                         GameRngSnapshot random, TimerManagerSnapshot timers, boolean paused,
                         int frame, long interrupts, int objects, int objectClock, int phase, int ringPhase,
                         int slots, String placement, List<String> spawns, List<Integer> camera,
                         int retainedPose, int shieldTick, int pixels) {
        static World read(GameplayCaptureSession session, RgbaImage picture) {
            var level = GameServices.level();
            var objects = level.getObjectManager();
            var camera = GameServices.camera();
            int pixels = 1;
            // Only the destination half. The left sky still belongs to the live outgoing runway.
            for (int y = 48; y < picture.height(); y++) {
                for (int x = picture.width() / 2 + 32; x < picture.width(); x++) {
                    pixels = 31 * pixels + picture.argb(x, y);
                }
            }
            return new World(PlayableSpriteInternalAccess.captureGhostPresentation(session.player()), Bank.read(session),
                    GameServices.rng().capture(), GameServices.timers().capture(), level.getLevelGamestate().isTimerPaused(),
                    level.getFrameCounter(), EngineTiming.vIntRunCounter().value(), objects.getFrameCounter(),
                    objects.getVblaCounter(), objects.getVIntRunCounterPhaseOffset(), objects.getRingFloorCheckCounterPhase(),
                    objects.getActiveObjectSlotCount(), Arrays.toString(objects.getPlacementCursorState()),
                    objects.getActiveObjects().stream().map(o -> o.getClass().getName()
                            + (o.getSpawn() == null ? "(dynamic)" : "@" + o.getX() + "," + o.getY()))
                            .sorted().toList(),
                    List.of((int) camera.getX(), (int) camera.getY(), (int) camera.getMinX(), (int) camera.getMaxX()),
                    RunwayBackgroundProbe.retainedPoseHash(),
                    ObjectManagerInternalAccess.plainShieldTick(session.player().getShieldObject()),
                    pixels);
        }
    }
    private static void assertTimePoint(RgbaImage frame) {
        // The hosted decimal is the lower colon dot shifted to the baseline.
        // Neither the ordinary draw nor the retained HUD may lose its second row.
        int width = GameServices.camera().getWidth();
        int origin = com.openggf.level.objects.HudProfileAccess.nativeOriginX(GameServices.graphics(), width);
        for (int dx = 0; dx < 3; dx++) {
            int colon = (2 * (origin + 66 + dx) + 1) * frame.width() / (2 * width);
            int point = (2 * (origin + 88 + dx) + 1) * frame.width() / (2 * width);
            for (int dy = 0; dy < 3; dy++) {
                assertEquals(frame.argb(colon, 31 + dy), frame.argb(point, 33 + dy),
                        "TIME point at " + point + ", " + (33 + dy));
            }
        }
    }

    private record Opening(PlayableSpriteInternalAccess.GhostPresentationState player, Bank bank,
                           GameRngSnapshot random, TimerManagerSnapshot timers, int frame, long interrupts,
                           String rgba) { }

    private record Record(int waited, int trigger, int departureShield, List<Clock> steps, World join, World atTrigger,
                          BossRushTestDriver.Result result, List<Opening> opening) { }

    private static void compare(Passage p) throws Exception {
        compare(p, true);
    }

    private static void compare(Passage p, boolean pitStop) throws Exception {
        boolean available = PresentationOffscreenTestContext.requested() && p.rom() != null && p.nextRom() != null;
        if (PACED) assertTrue(available, "The wall-time comparison requires EGL and both verified cartridges");
        assumeTrue(available);
        // Run the unplanned control first. A warm-up which primed a live cache
        // must not be allowed to affect the reference pictures.
        var first = exercise(p, 0, 0, false, pitStop);
        assertFalse(first.opening().isEmpty());
        int previousWait = PACED ? -1 : first.waited();
        for (int delay : PACED ? new int[]{0, 4000, 15000} : new int[]{0}) {
            var later = exercise(p, delay, PACED ? 0 : first.waited() + 120, true, pitStop);
            assertTrue(later.waited() > previousWait, "a genuinely longer runway");
            previousWait = later.waited();
            assertEquals(first.opening().size(), later.opening().size());
            for (int tick = 0; tick < first.opening().size(); tick++) {
                assertEquals(first.opening().get(tick), later.opening().get(tick), "first fight step " + tick);
            }
            assertEquals(first.departureShield(), later.departureShield(), "shield at the last outgoing input");
            assertEquals(first.join(), later.join(), "state on the first crossing of the fixed floor join");
            assertEquals(first.trigger(), later.trigger(), "native trigger step from publish");
            assertEquals(first.atTrigger(), later.atTrigger(), "state on the last free step");
            assertEquals(first.steps().size(), later.steps().size());
            for (int i = 0; i < first.steps().size(); i++) {
                assertEquals(first.steps().get(i), later.steps().get(i), "clock trace at step " + i);
            }
            assertEquals(first.result(), later.result());
        }
    }

    private static Record exercise(Passage p, int delay, int heldTicks, boolean prepared, boolean pitStop) throws Exception {
        var settings = new GameplayCaptureSession.Settings(OUTPUT == 426 ? 400 : OUTPUT, "sonic", "", "off",
                null, null, null);
        var from = p.start();
        var next = GameId.fromCode(p.target().gameId());
        var source = new RunHandle.Destination(p.source().code(), from);
        var opening = p.first() == Sonic1GHZBossInstance.class
                ? new BossRushTestDriver.Fight("GHZ", "Green Hill", source)
                : new BossRushTestDriver.Fight("EHZ", "Emerald Hill", source);
        var destination = p.second() == AizMinibossInstance.class
                ? new BossRushTestDriver.Fight("AIZ", "Angel Island", p.target())
                : p.second() == Sonic2EHZBossInstance.class
                ? new BossRushTestDriver.Fight("EHZ", "Emerald Hill", p.target())
                : new BossRushTestDriver.Fight("DEZ", "Silver Sonic", p.target());
        var driver = new BossRushTestDriver(opening, destination);
        if (!pitStop) driver.withPitStops("OFF");
        if (!prepared) driver.omitRouteHint();
        Path output = null;
        if (Boolean.getBoolean("openggf.test.trackFrames") && delay == 0 && (!PACED || prepared)) {
            output = TestSessionOutputPaths.diagnostics("boss-rush-clock-" + destination.id() + (pitStop ? "" : "-direct") + "-" + OUTPUT);
            Files.createDirectories(output);
        }
        try (var session = new GameplayCaptureSession(settings, OUTPUT)) {
            GameServices.configuration().setSessionOverride(p.source().romGame().configurationKey(), p.rom().getAbsolutePath());
            GameServices.configuration().setSessionOverride(next.romGame().configurationKey(), p.nextRom().getAbsolutePath());
            session.enableAudio();
            session.boot(p.rom().toPath(), from.zone(), from.act(), settings);
            var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
            SessionManager.getCurrentGameplayMode().beginGameplayRun(policy, from.zone(), from.act());
            driver.launchPassage(new SceneGameplay() {
                @Override public List<String> availableGames() { return List.of(p.source().code(), next.code()); }
                @Override public RunHandle launch(RunSpec spec, RunHost host) {
                    return session.loop().beginHostedRun(spec, host, reason -> assertEquals(RunEndReason.LEFT, reason));
                }
            });
            var level = GameServices.level();
            LevelSceneActAccess.prepareSpawn(level, OptionalInt.of(from.centreX()), OptionalInt.of(from.centreY()));
            level.loadZoneAndAct(from.zone(), from.act());
            session.loop().announceHostedRunLevelReady(false);
            return play(p, session, driver, delay, heldTicks, output, pitStop);
        }
    }

    private static Record play(Passage p, GameplayCaptureSession session, BossRushTestDriver driver,
                               int delay, int heldTicks, Path output, boolean pitStop) throws Exception {
        var races = Arrays.stream(TimeAttackAttempt.TimingRule.values()).map(TimeAttackAttempt::new).toList();
        var trace = new ArrayList<Clock>();
        var opening = new ArrayList<Opening>();
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        var rgba = java.nio.ByteBuffer.allocate(OUTPUT * 224 * Integer.BYTES);
        boolean seekShield = pitStop && p.second() != Sonic2EHZBossInstance.class;
        var movement = new BossRushStopInput();
        boolean tookShield = false;
        int shieldBreak = -1;
        var outgoingView = new RunwayBackgroundProbe();
        int waited = 0, incoming = 0, trigger = -1, rest = 0, departureShield = -1;
        long lastStart = 0;
        Bank bank = null;
        World join = null, atTrigger = null;
        Clock frozen = null;
        Clock atHit = null;
        boolean firstHit = false, secondHit = false;
        CompletableFuture<Long> elapsed = null;
        PreparedLevelWorkerTestSync.WorkerHold barrier = null;
        session.player().setInvulnerableFrames(1500);
        try {
            for (int tick = 0; tick < 5000 && driver.result() == null; tick++) {
                if (driver.startsRunway()) {
                    session.player().setInvulnerableFrames(0);
                    frozen = trace.getLast();
                    bank = Bank.read(session);
                    // A deliberate climb and shield pickup can take more than four
                    // seconds. Queue the same build as usual, but measure added worker
                    // latency from one world event for all three paced runs, including
                    // zero. Otherwise the entire delay can overlap the pickup.
                    if (PACED || heldTicks > 0) barrier = PreparedLevelWorkerTestSync.holdWorker();
                    elapsed = PreparedLevelWorkerTestSync.delayNextBuild(delay);
                }
                if (barrier != null && (PACED ? (!pitStop || rest > 0 && !driver.restStopVisible()) : waited >= heldTicks)) {
                    barrier.close();
                    barrier = null;
                }
                boolean outgoing = GameServices.module().getGameId() == p.source();
                if (PACED && frozen != null && outgoing) {
                    LockSupport.parkNanos(lastStart + 1_000_000_000L / 60 - System.nanoTime());
                    lastStart = System.nanoTime();
                }
                var camera = GameServices.camera();
                boolean locked = GameServices.gameState().getCurrentBossId() != 0 && (outgoing
                        || p.second() != AizMinibossInstance.class || camera.getMinX() == camera.getMaxX());
                // Once the destination locks, brake so the runner does not
                // coast into the boss or obscure its introduction at the wall.
                int held = (outgoing && firstHit) || !locked ? INPUT_RIGHT
                        : !outgoing && session.player().getGSpeed() > 0 ? INPUT_LEFT : 0;
                if (driver.restStopVisible()) {
                    assertFalse(driver.handle.encounterReady(), "the runner is inside the stop");
                    rest++;
                    if (seekShield && !tookShield) {
                        held = movement.seek(driver.stopView(), driver.monitorX(MonitorContent.BASIC_SHIELD));
                    }
                }
                var boss = attackable(outgoing ? p.first() : p.second());
                if (boss != null && (outgoing ? !firstHit : locked && !secondHit)) {
                    if (output != null) {
                        ScreenshotCapture.savePNG(ScreenshotCapture.captureFramebuffer(OUTPUT, 224),
                                output.resolve(outgoing ? "source.png" : "arena.png"));
                    }
                    BossRushSceneFixture.hitDuringObjectPass(boss, true);
                    if (outgoing) firstHit = true;
                    else secondHit = true;
                }
                if (outgoing && frozen != null) {
                    departureShield = ObjectManagerInternalAccess.plainShieldTick(session.player().getShieldObject());
                }
                var prior = driver.step;
                step(session, held);
                if (driver.restStopVisible() && driver.stopView().hit() != null) {
                    assertTrue(seekShield && !tookShield);
                    assertEquals(MonitorContent.BASIC_SHIELD, driver.stopView().hit());
                    tookShield = true;
                    assertNotNull(bank);
                    assertNull(bank.shield());
                    assertTrue(driver.handle.runwayRewardPending());
                    shieldBreak = tick;
                }
                if (shieldBreak >= 0 && tick - shieldBreak == 32) {
                    // Pow_Move and Obj2E_Raise pay at zero velocity after
                    // 32 rise steps, including the initial child's slot.
                    assertFalse(driver.handle.runwayRewardPending());
                    bank = new Bank(bank.rings(), bank.lives(), bank.score(), ShieldType.BASIC, bank.ringAwards());
                }
                var sample = driver.step;
                assertNotSame(prior, sample, "a live step even while the worker is held");
                assertFalse(GameServices.graphics().getUiRenderPipeline().isFadeActive());
                races.forEach(r -> r.onFrame(sample.heldMask(), sample.actComplete(), sample.checkpointIndex(), sample.race()));
                var clock = new Clock(driver.result() == null ? session.loop().hostedRuns.hudTimeFrames()
                        : driver.result().totalFrames(), driver.splitFrames(),
                        races.stream().map(Race::read).toList(),
                        GameServices.level().getLevelGamestate().getTimerFrames(), sample.race().suspended());
                boolean source = GameServices.module().getGameId() == p.source();
                if (sample.bossDefeated()) {
                    atHit = clock;
                    assertEquals(source ? 1 : 2, clock.splits().size(), "record the split on the defeat step");
                }
                if (atHit != null) {
                    assertEquals(atHit.total(), clock.total(), "the defeat sequence is untimed");
                    assertEquals(atHit.splits(), clock.splits(), "split must stay on the hit");
                }
                assertEquals(frozen != null && trigger < 0, sample.race().suspended(), "suspension on step " + tick);
                if (frozen != null && trigger < 0) {
                    assertEquals(frozen.total(), clock.total(), "run time before the native trigger");
                    assertEquals(frozen.splits(), clock.splits(), "cleared splits before the native trigger");
                    assertEquals(frozen.races(), clock.races(), "all timing modes before the native trigger");
                }
                if (frozen != null && source) {
                    // The only variable-length portion. Assert every sample before omitting it from the comparison.
                    assertFalse(sample.bossArenaActive(), "retired arena must not reopen a split");
                    assertEquals(frozen.level(), clock.level(), "native act timer during the wait");
                    assertEquals(bank, Bank.read(session), "no passive loadout, life or score changes");
                    assertFalse(outgoingView.maskVisible(), "the arena must release the entire runway");
                    waited++;
                } else {
                    trace.add(clock);
                }
                if (!source) {
                    incoming++;
                    if (trigger < 0 && sample.bossArenaActive()) {
                        assertNotNull(join, "reach the approach before the native trigger");
                        trigger = incoming;
                        atHit = null;
                    }
                    if (trigger > 0 && incoming == trigger + 1) {
                        assertEquals(frozen.total() + 1, clock.total(), "first counted fight step");
                        for (int i = 0; i < races.size(); i++) {
                            var priorRace = frozen.races().get(i);
                            var resumed = clock.races().get(i);
                            assertEquals(priorRace.frame() + 1, resumed.frame(), "race recording resumed");
                            assertEquals(priorRace.elapsed() + 1, resumed.elapsed(), "race time resumed");
                        }
                    }
                    if (join == null && session.player().getCentreX() >= (p.target().encounter().centreX() & -16)) {
                        var image = session.render();
                        join = World.read(session, image);
                        assertEquals(bank.shield(), join.bank().shield(), "stop shield at join");
                        assertNotEquals(0, join.retainedPose(), "visible outgoing animation at the join");
                        if (output != null) ScreenshotCapture.savePNG(image, output.resolve("join.png"));
                        continue;
                    }
                }
                session.renderFrame();
                if (source && frozen != null && waited == 1) {
                    assertTimePoint(ScreenshotCapture.captureFramebuffer(OUTPUT, 224));
                }
                if (frozen == null) {
                    var pixels = ScreenshotCapture.captureFramebuffer(OUTPUT, 224).pixels();
                    rgba.asIntBuffer().put(pixels);
                    opening.add(new Opening(PlayableSpriteInternalAccess.captureGhostPresentation(session.player()),
                            Bank.read(session), GameServices.rng().capture(), GameServices.timers().capture(),
                            GameServices.level().getFrameCounter(), EngineTiming.vIntRunCounter().value(),
                            java.util.HexFormat.of().formatHex(digest.digest(rgba.array()))));
                }
                // Native monitor sprites also cover the bank while the stop is open.
                // Compare uncovered terrain on exit and during each extended wait.
                if (source && frozen != null && !driver.restStopVisible()
                        && (waited == rest + 1 || waited % 180 == 0)) {
                    var picture = ScreenshotCapture.captureFramebuffer(OUTPUT, 224);
                    com.openggf.level.RunwayGroundCheck.verifyNativeCover(picture);
                    assertTimePoint(picture);
                }
                if (!source && incoming == trigger) {
                    atTrigger = World.read(session, ScreenshotCapture.captureFramebuffer(OUTPUT, 224));
                }
                if (output != null) {
                    String scene = driver.restStopVisible() && driver.stopView().runnerX() >= 50
                            && driver.stopView().runnerX() < 56 ? "rest"
                            : source && waited == 60 ? "runway"
                            : !source && incoming == 1 ? "publish"
                            : !source && incoming == 20 ? "approach"
                            : !source && incoming == trigger && trigger > 0 ? "trigger"
                            : !source && trigger > 0 && incoming == trigger + 1 ? "resume" : null;
                    if (scene != null) ScreenshotCapture.savePNG(ScreenshotCapture.captureFramebuffer(OUTPUT, 224),
                            output.resolve(scene + ".png"));
                }
            }
        } finally {
            if (barrier != null) barrier.close();
        }
        assertNotNull(driver.result(), "fights completed, first=" + firstHit + " second=" + secondHit
                + " rest=" + rest + " wait=" + waited + " trigger=" + trigger + " x=" + session.player().getCentreX());
        assertTrue(driver.result().cleared());
        assertTrue(firstHit && secondHit && trigger > 0 && (pitStop ? rest > 0 : rest == 0) && tookShield == seekShield && join != null);
        assertEquals(seekShield, departureShield > 0, "departure shield was ticking");
        assertNotNull(atTrigger);
        assertNotNull(elapsed);
        long worker = elapsed.get() / 1_000_000;
        assertTrue(worker >= delay);
        assertEquals(2, driver.splitFrames().size());
        assertEquals(List.of(p.first() == Sonic1GHZBossInstance.class ? "GHZ" : "EHZ",
                p.second() == AizMinibossInstance.class ? "AIZ"
                        : p.second() == Sonic2EHZBossInstance.class ? "EHZ" : "DEZ"),
                driver.splitIds());
        assertEquals(driver.result().totalFrames(), driver.splitFrames().stream().mapToInt(Integer::intValue).sum());
        System.out.printf("Fairness %s->%s %dpx worker=%dms waited=%d ticks trigger=+%d total=%d splits=%s "
                        + "races=%s elapsed=%s join=%d,%d speed=%d pose=%d/%d art=%08x shield=%d/%d rng=%08x frame=%d vInt=%d object=%d pixels=%08x%n",
                p.source(), p.second().getSimpleName(), OUTPUT, worker, waited, trigger, driver.result().totalFrames(),
                driver.splitFrames(), trace.getLast().races().stream().map(Race::frame).toList(),
                trace.getLast().races().stream().map(Race::elapsed).toList(), join.player().xPixel(), join.player().yPixel(),
                join.player().gSpeed(), join.player().mappingFrame(), join.player().animationTick(),
                join.retainedPose(), departureShield, join.shieldTick(), join.random().seed(), join.frame(), join.interrupts(), join.objects(), join.pixels());
        System.out.printf("Opening %s %dpx %d full RGBA frames%n", p.source(), OUTPUT, opening.size());
        return new Record(waited, trigger, departureShield, trace, join, atTrigger, driver.result(), opening);
    }
}
