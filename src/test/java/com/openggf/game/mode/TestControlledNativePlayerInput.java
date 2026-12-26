package com.openggf.game.mode;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.SharedLevel;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises real ROM terrain and movement through the production controlled-frame path. */
@RequiresRom(SonicGame.SONIC_2)
class TestControlledNativePlayerInput {
    private SharedLevel bootstrap;
    private final InputHandler input = new InputHandler();
    private boolean nativeInput;
    private boolean advance = true;
    private java.util.function.Consumer<CourseControl> inspectCourse = course -> {};
    private java.util.function.Consumer<CourseControl> directCourse = course -> {};

    @AfterEach void cleanup() {
        if (bootstrap != null) bootstrap.dispose();
        SonicConfigurationService.getInstance().clearSessionOverrides();
    }

    private HeadlessTestFixture launch() throws Exception {
        bootstrap = SharedLevel.load(SonicGame.SONIC_2, 0, 0);
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        var controller = new GameplayFrameController() {
            @Override public boolean beforeTick(CourseControl course, LogicalInputSnapshot snapshot) {
                directCourse.accept(course);
                return advance;
            }
            @Override public void afterTick(CourseControl course, boolean advanced) { inspectCourse.accept(course); }
            @Override public GameplayFrameDisposition beforeFrame(CourseControl course, LogicalInputSnapshot input) {
                if (!beforeTick(course, input)) return GameplayFrameDisposition.HOLD;
                return nativeInput ? GameplayFrameDisposition.ADVANCE_NATIVE_INPUT
                        : GameplayFrameDisposition.ADVANCE_CONTROLLED;
            }
        };
        var module = new DelegatingGameModule(GameServices.module(), "test-native-input") {
            @Override public GameplayFrameController gameplayFrameController() { return controller; }
        };
        SessionManager.clear();
        GameModuleRegistry.setCurrent(module);
        TestEnvironment.activeGameplayMode();
        var engineOwner = EngineServices.current();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        // The fixture resets legacy services while retaining this existing gameplay mode.
        // Keep its registered timing owner authoritative for native stepping and rewind.
        EngineServices.configure(engineOwner);
        assertTrue(com.openggf.game.session.EngineTiming.vIntRunCounter().isObjectClockBound());
        fixture.stepIdleFrames(120);
        return fixture;
    }

    private LogicalInputSnapshot right(boolean pressed) {
        return LogicalInputSnapshot.ofPlayers(PlayerInputState.of(AbstractPlayableSprite.INPUT_RIGHT,
                pressed ? AbstractPlayableSprite.INPUT_RIGHT : 0, 0, 0, false, false), PlayerInputState.neutral());
    }

    @Test void checkpointRetryRejectsStockPlayAndCourseAccessEndsWithTheFrame() throws Exception {
        var fixture = launch();
        var original = GameServices.level().getCurrentLevel();
        var observed = new java.util.concurrent.atomic.AtomicReference<CourseControl>();
        inspectCourse = course -> {
            assertTrue(course.levelEntryArtReady());
            assertThrows(IllegalStateException.class, course::restartFromCheckpoint);
            observed.set(course);
        };
        ControlledFrameRuntime.step(fixture.gameplayMode(), input, right(true));
        assertSame(original, GameServices.level().getCurrentLevel());
        var closed = observed.get();
        assertNotNull(closed);
        assertThrows(IllegalStateException.class, closed::levelEntryArtReady);
        assertThrows(IllegalStateException.class, closed::restartFromCheckpoint);
    }

    @Test void defaultNeutralInputRetainsTurnBasedMovementOwnership() throws Exception {
        var fixture = launch();
        int x = fixture.sprite().getCentreX();
        for (int frame = 0; frame < 30; frame++) ControlledFrameRuntime.step(fixture.gameplayMode(), input, right(frame == 0));
        assertEquals(x, fixture.sprite().getCentreX());
        assertEquals(0, fixture.sprite().getGSpeed());
        assertFalse(input.hasLogicalOverride());
    }

    @Test void optInUsesSuppliedDirectionalAndActionEdgesAndRestoresTheOuterOverride() throws Exception {
        nativeInput = true;
        var fixture = launch();
        int x = fixture.sprite().getCentreX();
        var outer = LogicalInputSnapshot.ofPlayers(PlayerInputState.of(AbstractPlayableSprite.INPUT_LEFT,
                0, 0, 0, false, false), PlayerInputState.neutral());
        input.setLogicalOverride(outer);
        for (int frame = 0; frame < 20; frame++) {
            ControlledFrameRuntime.step(fixture.gameplayMode(), input, right(frame == 0));
            assertTrue(input.hasLogicalOverride());
            assertSame(outer, input.logical(), "caller-owned movie/input override remains intact");
        }
        assertTrue(fixture.sprite().getCentreX() > x, "supplied right input reaches native movement");
        assertTrue(fixture.sprite().getGSpeed() > 0);
        var jump = LogicalInputSnapshot.ofPlayers(PlayerInputState.of(AbstractPlayableSprite.INPUT_RIGHT,
                0, InputActionMasks.ACTION_A, InputActionMasks.ACTION_A, false, false), PlayerInputState.neutral());
        ControlledFrameRuntime.step(fixture.gameplayMode(), input, jump);
        assertTrue(fixture.sprite().getAir());
        assertTrue(fixture.sprite().getYSpeed() < 0, "supplied fresh action edge starts the native jump");
        assertSame(outer, input.logical());
    }

    @Test void heldRowsAdmitNoMovementEvenWithNativeInputEnabled() throws Exception {
        nativeInput = true;
        var fixture = launch();
        advance = false;
        var registry = fixture.gameplayMode().getRewindRegistry();
        var before = registry.capture();
        for (int frame = 0; frame < 20; frame++) {
            assertEquals(com.openggf.LevelFrameResult.HELD,
                    ControlledFrameRuntime.step(fixture.gameplayMode(), input, right(frame == 0)));
        }
        var after = registry.capture();
        for (var entry : before.entries().entrySet()) {
            var changes = com.openggf.game.rewind.RewindSnapshotDiff.diffKey(
                    entry.getKey(), entry.getValue(), after.get(entry.getKey()));
            // A held level draws live, so the picture of the last running row is withdrawn.
            if (entry.getKey().equals("level-sprite-presentation")) {
                changes = changes.stream().filter(change ->
                        !change.startsWith("level-sprite-presentation.publishedScroll:")).toList();
            }
            assertEquals(java.util.List.of(), changes, entry.getKey());
        }
        assertFalse(input.hasLogicalOverride());
    }

    @Test void nativeInputRetainsOneVBlankPerAdvancedRowAndReplaysTwoRestores() throws Exception {
        nativeInput = true;
        var fixture = launch();
        var registry = fixture.gameplayMode().getRewindRegistry();
        var start = registry.capture();
        assertNotNull(start.get("object-manager"), "actual native object clock owner is registered");
        var counter = com.openggf.game.session.EngineTiming.vIntRunCounter();
        long firstClock = counter.value();
        for (int frame = 0; frame < 20; frame++) ControlledFrameRuntime.step(fixture.gameplayMode(), input, right(frame == 0));
        assertEquals((firstClock + 20) & 0xFFFFFFFFL, counter.value(), "native polling keeps the ordinary one-VBlank cadence");
        var expected = registry.capture();
        for (int cycle = 0; cycle < 2; cycle++) {
            registry.restore(start);
            assertEquals(firstClock, counter.value(), "rewind restores the native object/polling clock");
            for (int frame = 0; frame < 20; frame++) ControlledFrameRuntime.step(fixture.gameplayMode(), input, right(frame == 0));
            var actual = registry.capture();
            for (var entry : expected.entries().entrySet()) {
                assertEquals(java.util.List.of(), com.openggf.game.rewind.RewindSnapshotDiff.diffKey(
                        entry.getKey(), entry.getValue(), actual.get(entry.getKey())), "cycle " + cycle + " " + entry.getKey());
            }
        }
    }

    /**
     * A held player overlapping a live badnik is touch-suppressed; one directed-attack row lets the
     * native touch pass resolve his attack (the badnik's own kill), without harmful contact hurting him.
     */
    @Test void directedAttackRowLetsAHeldPlayerAttackThroughTheNativeTouchPass() throws Exception {
        nativeInput = true;
        var fixture = launch();
        var sonic = fixture.sprite();
        var seen = new java.util.concurrent.atomic.AtomicReference<java.util.List<CourseControl.TouchBox>>(java.util.List.of());
        inspectCourse = course -> seen.set(course.touchBoxes());
        CourseControl.TouchBox target = null;
        for (int frame = 0; frame < 1800 && target == null; frame++) {
            ControlledFrameRuntime.step(fixture.gameplayMode(), input, right(true));
            for (var box : seen.get()) {
                if (box.role() == CourseControl.TouchRole.BADNIK && box.x() > sonic.getCentreX()
                        && box.x() - sonic.getCentreX() < 160) target = box;
            }
        }
        assertNotNull(target, "a live Emerald Hill badnik comes within reach");
        final int slot = target.slot();
        nativeInput = false;
        sonic.setObjectControlled(true);
        sonic.setGSpeed((short) 0);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        var armed = new java.util.concurrent.atomic.AtomicBoolean();
        directCourse = course -> {
            for (var box : seen.get()) {
                if (box.slot() != slot) continue;
                sonic.setRolling(true);
                sonic.setAir(true);
                com.openggf.sprites.NativePositionOps.writeXPosPreserveSubpixel(sonic, box.x());
                com.openggf.sprites.NativePositionOps.writeYPosPreserveSubpixel(sonic, box.y());
            }
            if (armed.get()) course.directAttack();
        };
        java.util.function.BooleanSupplier targetLive = () -> seen.get().stream().anyMatch(b -> b.slot() == slot);
        for (int frame = 0; frame < 8; frame++) {
            ControlledFrameRuntime.step(fixture.gameplayMode(), input, LogicalInputSnapshot.neutral());
            assertTrue(targetLive.getAsBoolean(), "held player's overlap is touch-suppressed, row " + frame);
            assertFalse(sonic.isHurt());
        }
        armed.set(true);
        ControlledFrameRuntime.step(fixture.gameplayMode(), input, LogicalInputSnapshot.neutral());
        armed.set(false);
        assertFalse(targetLive.getAsBoolean(), "directed row resolves the native attack on the badnik");
        assertFalse(sonic.isHurt(), "directed row is not hurt by harmful contact");
        assertFalse(sonic.getDead());
        assertFalse(com.openggf.sprites.playable.PlayableSpriteInternalAccess.isDirectedAttack(sonic),
                "the arm clears when the controlled frame closes");
    }
}
