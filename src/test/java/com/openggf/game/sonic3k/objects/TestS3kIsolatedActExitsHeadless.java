package com.openggf.game.sonic3k.objects;

import com.openggf.GameLoop;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.bosses.SszMechaSonicObjectInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * A hosted run under the Time Attack policy ({@code isolatedAct().withFastRestarts()
 * .withoutZoneIntros()}, as {@code TimeAttackRuntime.runPolicy()}) completes each tally-less
 * S3K act at its own ROM exit: the step on which the act raises the exit reports the act
 * complete, the run ends as {@link RunEndReason#ACT_COMPLETED} at the next boundary and the act
 * is never left (no destination load, request, continuation or ending object). The routes reach
 * each exit through the production loop; a boss whose fight belongs to its own route tests is
 * declared at its last pre-exit routine instead. The stock exits stay covered by
 * {@code TestS3kLrzExitHeadless}, {@code TestS3kLrzBoulderCutsceneHeadless},
 * {@code TestS3kHpzLifecycleProduction}, {@code TestS3kHpzKnucklesFightHeadless},
 * {@code TestDezEndBossEncounter}, {@code TestDezFinalEscapeShip} and
 * {@code TestS3kDdzLifecycleProduction}.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kIsolatedActExitsHeadless {
    /** {@code TimeAttackRuntime.runPolicy()}; the racing module is not on the engine's test path. */
    private static final GameplayRunPolicy TIME_ATTACK = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
    private static final int RIGHT = 1, LEFT = 2, JUMP = 4;

    private final List<RunStep> steps = new ArrayList<>();
    private final List<RunEndReason> ended = new ArrayList<>();
    private HeadlessTestFixture fixture;
    private GameLoop loop;
    private InputHandler input;
    private int held;
    private int zone;
    private int act;
    private boolean fresh;

    @AfterEach
    void reset() {
        if (loop != null) loop.closePresence();
        var session = SessionManager.getCurrentGameplayMode();
        if (session != null) session.endGameplayRun();
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
    }

    @ParameterizedTest(name = "LRZ2 {0}: loc_63C14 boulder exit")
    @ValueSource(strings = {"sonic", "tails"})
    void lavaReef2CompletesAtTheBoulderRideExit(String character) {
        boot(Sonic3kZoneIds.ZONE_LRZ, 1, character, 0x3880, 0x1C0);
        assertCompletesAtExit(1000, frame -> RIGHT | (frame % 60 < 20 ? JUMP : 0));
    }

    @Test
    void lavaReef2CompletesAtKnucklesStartNewLevelExit() {
        boot(Sonic3kZoneIds.ZONE_LRZ, 1, "knuckles", 0x3FC8, 0xD0);
        assertCompletesAtExit(90, frame -> RIGHT);
    }

    @ParameterizedTest(name = "HPZ {0}: loc_45D8A altar teleporter exit")
    @ValueSource(strings = {"sonic", "tails"})
    void hiddenPalaceCompletesAtTheAltarTeleporter(String character) {
        boot(Sonic3kZoneIds.ZONE_HPZ, 1, character, 0x16A0, 0x62C);
        assertCompletesAtExit(1400, frame -> {
            var helper = GameServices.level().getObjectManager()
                    .activeObjectsOfType(HpzTeleporterRouteHelperObjectInstance.class);
            return !helper.isEmpty() && helper.getFirst().stageForTest(0) == 0 ? LEFT : 0;
        });
    }

    @Test
    void hiddenPalaceCompletesAtKnucklesUpperTeleporter() {
        boot(Sonic3kZoneIds.ZONE_HPZ, 1, "knuckles", 0xAF0, 0x400);
        assertCompletesAtExit(900, frame -> frame < 60 ? 0 : frame < 78 ? RIGHT | JUMP : frame < 84 ? RIGHT : 0);
    }

    @Test
    void skySanctuary2CompletesWhereKnucklesEndingWouldStart() throws Exception {
        boot(Sonic3kZoneIds.ZONE_SSZ, 1, "knuckles", -1, -1);
        idle(8);
        // TestS3kSszAct2FinalFight reaches this stop through both production fights:
        // loc_7BCFC's counter at zero, one pass before its ending allocations.
        var player = fixture.sprite();
        var boss = new SszMechaSonicObjectInstance(new ObjectSpawn(
                player.getCentreX() & 0xFFFF, player.getCentreY() & 0xFFFF, 0xA3, 0, 0, false, 0));
        GameServices.level().getObjectManager().addDynamicObject(boss);
        set(boss, "initExecuted", true);
        set(boss, "defeated", true);
        set(boss, "finalDefeatStage", 4);
        set(boss, "timer", 0);
        assertCompletesAtExit(4, frame -> 0);
        var objects = GameServices.level().getObjectManager().getActiveObjects();
        assertTrue(objects.stream().noneMatch(o -> o.getClass().getPackageName()
                .equals("com.openggf.game.sonic3k.ending")), "the ending never starts in an isolated act");
        assertTrue(boss.isDestroyed(), "loc_7BD2A still deletes the boss");
    }

    @ParameterizedTest(name = "DEZ2 {0}: loc_7F310 exit")
    @ValueSource(strings = {"sonic", "tails"})
    void deathEgg2CompletesAtTheBossActExit(String character) {
        boot(Sonic3kZoneIds.ZONE_DEZ, 1, character, 0x34B0, 0x320);
        fixture.sprite().setDebugMode(true);
        DezEndBossTestSupport.retirePlacedEncounter(fixture);
        // The defeated end boss's corridor release (TestDezEndBossEncounter reaches it through
        // the fight): camera max X $3620 at its last pre-exit routine.
        NativePositionOps.writeXPosPreserveSubpixel(fixture.sprite(), 0x36C0);
        var camera = GameServices.camera();
        camera.setMaxX((short) 0x3620);
        camera.setX((short) 0x3620);
        var root = new DezEndBossInstance(new ObjectSpawn(0x3510, 0x200, 0xA7, 0, 0, false, 0));
        GameServices.level().getObjectManager().addDynamicObject(root);
        root.codePointer = 0x7F2DC;
        assertCompletesAtExit(120, frame -> {
            if (root.codePointer == 0x7F2FE) {
                NativePositionOps.writeXPosPreserveSubpixel(fixture.sprite(), 0x3780);
            }
            return 0;
        });
        assertTrue(root.isDestroyed());
    }

    @ParameterizedTest(name = "Death Egg boss act {0}: loc_803D6 exit")
    @ValueSource(strings = {"sonic", "tails"})
    void deathEggBossActCompletesAtTheEscapeShipExit(String character) {
        boot(Sonic3kZoneIds.ZONE_DEZ_BOSS_SS_ARENA, 0, character, -1, -1);
        fixture.sprite().setDebugMode(true);
        fixture.camera().setX((short) 0x600);
        fixture.camera().setY((short) 0x20);
        // The defeated escape ship's last flight (TestDezFinalEscapeShip runs the chase).
        var ship = new DezFinalEscapeShip();
        GameServices.level().getObjectManager().addDynamicObject(ship);
        ship.codePointer = 0x80382;
        ship.writeX(0x680);
        assertCompletesAtExit(240, frame -> 0);
    }

    @Test
    void doomsdayCompletesAtTheEndingRequest() throws Exception {
        fresh = true;
        boot(Sonic3kZoneIds.ZONE_DDZ, 0, "sonic", -1, -1);
        // A run's own load: no declared emerald progress. The flight must run on its own.
        idle(60);
        // loc_81CA4 after the white fade (TestS3kDdzLifecycleProduction declares the same stop).
        var boss = new DdzEndBossObjectInstance(new ObjectSpawn(0x500, 0x80, 0, 0, 0, false, 0));
        GameServices.level().getObjectManager().addDynamicObject(boss);
        set(boss, "exitMode", true);
        set(boss, "routine", 6);
        assertCompletesAtExit(8, frame -> 0);
    }

    @Test
    void stockPolicyStillLeavesTheActAtTheSameExit() {
        boot(Sonic3kZoneIds.ZONE_LRZ, 1, "knuckles", 0x3FC8, 0xD0, GameplayRunPolicy.stock());
        for (int frame = 0; frame < 90 && !GameServices.level().isLevelInactiveForTransition(); frame++) {
            press(RIGHT);
            loop.step();
        }
        assertFalse(GameServices.gameState().isActCompletionSignalActive(), "a campaign exit is not a completion");
        assertTrue(GameServices.level().consumeZoneActRequest(), "Obj_StartNewLevel requests HPZ");
        assertEquals(Sonic3kZoneIds.ZONE_HPZ, GameServices.level().getRequestedZone());
        assertEquals(1, GameServices.level().getRequestedAct());
        assertTrue(ended.isEmpty());
    }

    private void boot(int zone, int act, String character, int x, int y) {
        boot(zone, act, character, x, y, TIME_ATTACK);
    }

    private void boot(int zone, int act, String character, int x, int y, GameplayRunPolicy policy) {
        this.zone = zone;
        this.act = act;
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        var builder = HeadlessTestFixture.builder().withZoneAndAct(zone, act);
        if (fresh) builder.withFreshLevelStartLifecycle();
        if (x >= 0) builder.startPosition((short) x, (short) y).startPositionIsCentre();
        fixture = builder.build();
        assertEquals(character, fixture.sprite().getCode());
        input = new InputHandler();
        loop = new GameLoop(input);
        loop.setGameplayMode(fixture.gameplayMode());
        loop.setGameMode(GameMode.LEVEL);
        if (policy.returnsToHostOnActCompletion()) {
            fixture.gameplayMode().beginGameplayRun(policy, zone, act);
            com.openggf.HostedRunTestAccess.begin(loop, new RunSpec("s3k", zone, act, character, policy), new RunHost() {
                @Override public void afterStep(RunStep step) { steps.add(step); }
                @Override public void onRunEnded(RunEndReason reason) { ended.add(reason); }
            }, reason -> { });
        }
    }

    /**
     * Steps the production loop with {@code inputs} until the run ends, then checks the exit
     * completed the act on its own step and nothing of the next act or the ending was requested.
     */
    private void assertCompletesAtExit(int frameLimit, IntFunction<Integer> inputs) {
        var objects = GameServices.level().getObjectManager();
        for (int frame = 0; frame < frameLimit && ended.isEmpty(); frame++) {
            press(inputs.apply(frame));
            loop.step();
            assertFalse(fixture.sprite().getDead(), "died at " + frame);
        }
        press(0);
        assertEquals(List.of(RunEndReason.ACT_COMPLETED), ended, "the act's exit must complete the run within "
                + frameLimit + " frames; player " + Integer.toHexString(fixture.sprite().getCentreX() & 0xFFFF)
                + "," + Integer.toHexString(fixture.sprite().getCentreY() & 0xFFFF));
        assertFalse(steps.isEmpty());
        long completing = steps.stream().filter(RunStep::actComplete).count();
        assertEquals(1, completing, "exactly the exit step reports completion");
        assertTrue(steps.getLast().actComplete(), "the run ends at the boundary after the exit step");
        assertTrue(GameServices.gameState().isActCompletionSignalActive());
        assertEquals(zone, GameServices.level().getCurrentZone(), "the act is never left");
        assertEquals(act, GameServices.level().getCurrentAct(), "the act is never left");
        assertTrue(objects == GameServices.level().getObjectManager(), "no destination load");
        assertFalse(GameServices.level().consumeZoneActRequest(), "no level request is left pending");
        assertFalse(GameServices.level().consumeCreditsRequest(), "no ending request is left pending");
        assertEquals(null, GameServices.level().getGameOverExitRequested());
    }

    /** Runs {@code frames} production steps with no input; the act must still be running. */
    private void idle(int frames) {
        for (int frame = 0; frame < frames; frame++) {
            loop.step();
            assertFalse(fixture.sprite().getDead(), "died idling at " + frame);
        }
        assertTrue(ended.isEmpty(), "nothing completes the act before its exit");
        assertTrue(steps.stream().noneMatch(RunStep::actComplete));
    }

    private void press(int mask) {
        var config = GameServices.configuration();
        if ((mask & RIGHT) != (held & RIGHT)) key(config.getInt(SonicConfiguration.RIGHT), (mask & RIGHT) != 0);
        if ((mask & LEFT) != (held & LEFT)) key(config.getInt(SonicConfiguration.LEFT), (mask & LEFT) != 0);
        if ((mask & JUMP) != (held & JUMP)) key(config.getInt(SonicConfiguration.JUMP), (mask & JUMP) != 0);
        held = mask;
    }

    private void key(int code, boolean down) {
        input.handleKeyEvent(code, down ? GLFW_PRESS : GLFW_RELEASE);
    }

    private static void set(AbstractObjectInstance object, String name, Object value) {
        Class<?> type = object.getClass();
        while (type != null) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(object, value);
                return;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("No field " + name);
    }
}
