package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileApplier;
import com.openggf.game.rewind.LiveRewindManager;
import com.openggf.game.rewind.RewindBoundary;
import com.openggf.game.rewind.RewindDeterminismAuditor;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Live route checks for the local release pilot. Only the BK2 supplies recorded
 * pad inputs. Trace metadata and act events delimit the recording window.
 */
class Act1Route {
    private static final Path TRACES = Path.of("src/test/resources/traces/s3k");
    final HeadlessTestFixture fixture;
    private final int[] recording;
    private final AbstractPlayableSprite follower;
    private int row;
    private int frames;
    private int deadStreak;
    boolean waterSeen;
    private int previousMask;
    private boolean inputStarted;

    static void aiz(Consumer<Act1Route> check) throws Exception {
        run(ZONE_AIZ, 320, "aiz1_to_hcz_fullrun", "aiz1_to_hcz_fullrun/s3-aiz1-2-sonictails.bk2",
                Act1Route::new, check);
    }

    static void hcz(int width, Consumer<Hcz1Route> check) throws Exception {
        run(ZONE_HCZ, width, "hcz_completerun", "_movies/s3k-complete-sonic-tails.bk2",
                Hcz1Route::new, check);
    }

    private static <T extends Act1Route> void run(int zone, int width, String directory, String moviePath,
            BiFunction<HeadlessTestFixture, int[], T> factory, Consumer<T> check) throws Exception {
        var trace = TraceData.load(TRACES.resolve(directory));
        var movie = new Bk2MovieLoader().load(TRACES.resolve(moviePath));
        int first = TraceReplayBootstrap.preLevelFrameCountForTraceReplay(trace);
        int end = first;
        while (end < trace.frameCount() && trace.getEventsForFrame(end).stream().noneMatch(event ->
                event instanceof TraceEvent.ZoneActState state && Integer.valueOf(1).equals(state.actualAct())
                        && Integer.valueOf(12).equals(state.gameMode()))) {
            end++;
        }
        assertTrue(first < end && end < trace.frameCount(), "missing recorded act transition");
        int offset = trace.metadata().bk2FrameOffset();
        int[] masks = movie.getFrames().subList(offset + first, offset + end).stream()
                .mapToInt(Bk2FrameInput::p1InputMask).toArray();

        var config = GameServices.configuration();
        var overrides = new EnumMap<SonicConfiguration, Object>(SonicConfiguration.class);
        for (var key : SonicConfiguration.values()) {
            if (config.hasSessionOverride(key)) overrides.put(key, config.getConfigValue(key));
        }
        config.clearSessionOverrides();
        var saved = TraceReplaySessionBootstrap.snapshotGameplayConfig();
        try {
            CrossGameFeatureProvider.getInstance().resetState();
            TraceReplaySessionBootstrap.prepareConfiguration(trace, trace.metadata());
            WidescreenAspect aspect = Arrays.stream(WidescreenAspect.values())
                    .filter(value -> value.pixelWidth() == width).findFirst().orElseThrow();
            new LaunchProfileApplier(config).apply(new LaunchProfile(false, "off", false,
                    aspect.name(), "sonic", "tails"), MasterTitleScreen.GameEntry.SONIC_3K);
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
            config.resolveDisplayAspect();
            var builder = HeadlessTestFixture.builder().withZoneAndAct(zone, 0);
            if (zone == ZONE_HCZ) {
                SessionManager.clear();
                TestEnvironment.activeGameplayMode();
                builder.withFreshLevelStartLifecycle();
            }
            var fixture = builder.build();
            assertEquals(width, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
            assertEquals(width, fixture.camera().getWidth());
            assertFalse(CrossGameFeatureProvider.isActive());
            assertInstanceOf(Sonic.class, fixture.sprite());
            assertTrue(fixture.sprite().getGameRules().playerCapability().spindashEnabled());
            check.accept(factory.apply(fixture, masks));
        } finally {
            CrossGameFeatureProvider.getInstance().resetState();
            config.clearSessionOverrides();
            TraceReplaySessionBootstrap.restoreGameplayConfig(saved);
            overrides.forEach(config::setSessionOverride);
        }
    }

    Act1Route(HeadlessTestFixture fixture, int[] recording) {
        this.fixture = fixture;
        this.recording = recording;
        var team = GameServices.sprites().getSidekicks();
        assertEquals(1, team.size());
        follower = assertInstanceOf(Tails.class, team.getFirst());
    }

    final int recordedMask() {
        return row < recording.length ? recording[row++] : 0;
    }

    // AIZ1 must reach its reload on the recording alone. Preserve all intro
    // neutrals, then wait for Knuckles to release the first player-driven row.
    int nextMask() {
        assertTrue(row < recording.length, "AIZ1 exhausted the recording before the reload");
        if (!inputStarted && recording[row] != 0) {
            if (!fixture.camera().isLevelStarted()) return 0;
            inputStarted = true;
        }
        return recordedMask();
    }

    final int step() {
        assertEquals(0, GameServices.level().getCurrentAct(), "missed act 1 milestone");
        assertTrue(frames < frameLimit(), () -> "route timeout " + diagnostic());
        int mask = nextMask();
        pad(mask);
        frames++;
        waterSeen |= fixture.sprite().isInWater();
        previousMask = mask;
        var team = GameServices.sprites().getSidekicks();
        // The intro can suppress the CPU slot temporarily.
        if (!team.isEmpty()) {
            assertEquals(1, team.size());
            assertSame(follower, team.getFirst());
            assertTrue(follower.isCpuControlled());
            assertSame(fixture.sprite(), follower.getCpuController().getLeader());
            deadStreak = follower.getDead() ? deadStreak + 1 : 0;
            assertTrue(deadStreak <= 0x100, () -> "Tails failed to respawn " + diagnostic());
        }
        return mask;
    }

    int frameLimit() { return recording.length + 4800; }

    String diagnostic() {
        return "frame=" + frames + " pad row=" + row + " position=("
                + fixture.sprite().getCentreX() + "," + fixture.sprite().getCentreY() + ")";
    }

    private void pad(int mask) {
        fixture.stepFrame((mask & INPUT_UP) != 0, (mask & INPUT_DOWN) != 0,
                (mask & INPUT_LEFT) != 0, (mask & INPUT_RIGHT) != 0, (mask & INPUT_JUMP) != 0);
        assertFalse(fixture.sprite().getDead() || fixture.sprite().isDrowningDeath(),
                () -> "P1 died " + diagnostic());
    }

    void complete() {
        while (GameServices.level().getCurrentAct() == 0) step();
        assertEquals(1, GameServices.level().getCurrentAct(), "missing act 2 reload");
    }

    private Bk2FrameInput lastInput() {
        return new Bk2FrameInput(frames, previousMask, (previousMask & INPUT_JUMP) == 0 ? 0 : 1, false, "");
    }

    /** Freeze only the input sequence. Both replays must recreate the entire captured world. */
    final void replayTwice(int count, String context) {
        int act = GameServices.level().getCurrentAct();
        int start = frames;
        var previous = lastInput();
        var registry = fixture.gameplayMode().getRewindRegistry();
        var before = registry.capture();
        int[] masks = new int[count];
        for (int i = 0; i < count; i++) {
            if (act == 0) masks[i] = step();
            else pad(0);
            assertEquals(act, GameServices.level().getCurrentAct(), "unexpected load at " + context);
        }
        var expected = registry.capture();
        var auditor = new RewindDeterminismAuditor(message -> fail(context + "\n" + message));
        for (int cycle = 0; cycle < 2; cycle++) {
            registry.restore(before);
            fixture.runner().primeInputState(previous);
            auditor.report(start, start, before, registry.capture());
            for (int mask : masks) pad(mask);
            auditor.report(start, start + count, expected, registry.capture());
            assertEquals(act, GameServices.level().getCurrentAct());
        }
    }

    final void checkReload() {
        var firstObjects = GameServices.level().getObjectManager();
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        var rewind = new LiveRewindManager(config, com.openggf.audio.AudioManager.getInstance());
        try {
            rewind.bindOwner(fixture.gameplayMode(), false, GameMode.LEVEL);
            fixture.gameplayMode().setRewindBoundaryReporter(rewind::markBoundary);
            var input = new InputHandler();
            rewind.handleRealtimeRewindInput(GameMode.LEVEL, false, input);
            boolean boundary = false;
            while (GameServices.level().getCurrentAct() == 0) {
                var previous = lastInput();
                step();
                input.setLogicalOverride(RecordedInputSnapshots.fromBk2(lastInput(), previous));
                // GameLoop admits only completed frames to history.
                boundary = GameServices.level().consumeActTransitionRewindBoundaryDuringFrame();
                rewind.recordExternalFrame(GameMode.LEVEL, false, input, boundary);
                input.update();
                input.clearLogicalOverride();
            }
            assertEquals(1, GameServices.level().getCurrentAct());
            assertTrue(boundary, "reload did not publish its rewind boundary");
            assertNotSame(firstObjects, GameServices.level().getObjectManager());
            var controller = fixture.gameplayMode().getRewindController();
            assertNotNull(controller);
            int root = controller.currentFrame();
            assertTrue(root > 0, "the new act retains the live clock");
            assertEquals(root, controller.earliestAvailableFrame());
            controller.seekTo(root - 1);
            assertEquals(root, controller.currentFrame(), "seek must clamp to the new act");
            assertEquals(1, GameServices.level().getCurrentAct());
            assertEquals(320, fixture.camera().getWidth());
            assertEquals(1, GameServices.sprites().getSidekicks().size());
            replayTwice(30, "incoming act 2");
        } finally {
            fixture.gameplayMode().setRewindBoundaryReporter(null);
            rewind.markBoundary(RewindBoundary.MODE_EXIT_TO_NON_REWINDABLE);
        }
    }
}
