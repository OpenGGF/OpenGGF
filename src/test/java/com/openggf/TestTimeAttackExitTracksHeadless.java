package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.game.sonic2.objects.TornadoObjectInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2DeathEggRobotInstance;
import com.openggf.mods.run.RunEndReason;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.timeattack.AttemptInputRecording;
import openggf.timeattack.GhostStore;
import openggf.timeattack.TimeAttackLaunchRequest;
import openggf.timeattack.TimeAttackRuntime;
import openggf.timeattack.TimeAttackTrackCatalog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/**
 * The {@link TimeAttackTrackCatalog.Finish#EXIT} tracks through the production level loop. Each
 * act is seeded shortly before its own ROM exit (documented local setup: a position or the boss
 * state the act reaches just before it), then the act's production object or level event raises
 * the exit. Under a Time Attack run, the act-completion signal rises on the frame the act makes
 * its exit request, the attempt finishes on that step, the next boundary ends the run as
 * completed and the act is never left. Without a run the same request is queued as before.
 *
 * <p>Exits: S1 SBZ3 {@code DLE_SBZ3 (_inc/DynamicLevelEvents.asm:271-283)}; S1 FZ
 * {@code .ending (_incObj/85,84,86 Boss - FZ Main, Cylinders, and Plasma Balls.asm:559-569)};
 * S2 SCZ {@code ObjB2_SCZ_Finished (s2.asm:78988-78991)}; S2 WFZ {@code ObjB2_Start_DEZ
 * (s2.asm:79312-79319)}; S2 DEZ {@code loc_3D9D6 (s2.asm:83196-83225)}.
 */
class TestTimeAttackExitTracksHeadless {
    private final EnumMap<SonicConfiguration, Object> saved = new EnumMap<>(SonicConfiguration.class);
    private SonicConfigurationService config;

    @TempDir
    Path root;

    @BeforeEach
    void setup() {
        config = SonicConfigurationService.getInstance();
        for (var key : SonicConfiguration.values()) {
            if (config.hasSessionOverride(key)) saved.put(key, config.getConfigValue(key));
        }
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
    }

    @AfterEach
    void cleanup() {
        var session = SessionManager.getCurrentGameplayMode();
        if (session != null) {
            session.endGameplayRun();
        }
        config.clearSessionOverrides();
        saved.forEach(config::setSessionOverride);
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
    }

    /** One EXIT act: where to start, what to seed, how its exit shows and the campaign request it makes. */
    private record Exit(String gameId, int zone, int act, int startX, int startY, int settleFrames,
                        Consumer<AbstractPlayableSprite> seed, BooleanSupplier romExitReached,
                        int frameLimit, int campaignZone) {
    }

    @Nested
    @RequiresRom(SonicGame.SONIC_1)
    class Sonic1 {
        /**
         * Seeded where the recorded SBZ3 route falls onto the spring below the top shaft
         * ({@code sbz3_completerun} rows 0x2089-0x20A1); the spring launches Sonic past y $18.
         */
        private final Exit scrapBrain3 = new Exit("s1", Sonic1ZoneConstants.ZONE_SBZ, 2, 0xE66, 0xD3, 0,
                player -> {
                    player.setAir(true);
                    player.setXSpeed((short) 0x108);
                    player.setGSpeed((short) 0x108);
                    player.setYSpeed((short) 0x38);
                },
                () -> (GameServices.camera().getX() & 0xFFFF) >= 0xD00
                        && (player().getCentreY() & 0xFFFF) < 0x18,
                600, Sonic1ZoneConstants.ZONE_FZ);

        /**
         * Sonic stands on the ledge where the recorded FZ route ends ({@code fz_completerun});
         * DLE_FZ_Main and DLE_FZ_Boss spawn the boss over the first frames. The boss is then seeded
         * at Eggman's escape flight ({@code BossFinal_Eggman_Escape}), flying right at its $180
         * escape speed short of {@code boss_fz_end+$200}.
         */
        private final Exit finalZone = new Exit("s1", Sonic1ZoneConstants.ZONE_FZ, 0, 0x27CA, 0x5AC, 4,
                player -> seedFinalZoneEscape(),
                () -> GameServices.level().getObjectManager().getActiveObjects().stream()
                        .noneMatch(Sonic1FZBossInstance.class::isInstance),
                600, Sonic1ZoneConstants.ZONE_ENDING);

        @Test
        void scrapBrain3FinishesWhereDleSbz3RestartsIntoFinalZone() throws Exception {
            finishesAtExit(scrapBrain3);
        }

        @Test
        void scrapBrain3StillRestartsIntoFinalZoneInTheCampaign() throws Exception {
            campaignStillLeaves(scrapBrain3);
        }

        @Test
        void finalZoneFinishesWhereEggmansEscapeRequestsTheEnding() throws Exception {
            finishesAtExit(finalZone);
        }

        @Test
        void finalZoneStillRequestsTheEndingInTheCampaign() throws Exception {
            campaignStillLeaves(finalZone);
        }

        /**
         * Only an exit owner completes the act: a level request on the shared path (the path stage
         * entries such as an S3K Super Emerald restart also use) is queued unchanged in a run.
         */
        @Test
        void aRunsSharedLevelRequestIsQueuedNotTakenAsAnExit() throws Exception {
            load(scrapBrain3);
            TimeAttackRuntime runtime = new TimeAttackRuntime(new GhostStore(root), root.resolve("identity"), () -> false);
            runtime.armForLaunch(new TimeAttackLaunchRequest("s1", scrapBrain3.zone(), scrapBrain3.act(), "sonic", List.of()));
            SessionManager.getCurrentGameplayMode().beginGameplayRun(runtime.runSpec().policy(),
                    scrapBrain3.zone(), scrapBrain3.act());
            var level = GameServices.level();
            assertTrue(level.runPolicy().returnsToHostOnActCompletion(), "a host-returning run");
            level.requestZoneAndAct(Sonic1ZoneConstants.ZONE_FZ, 0);
            assertFalse(GameServices.gameState().isActCompletionSignalActive(), "no act-completion signal");
            assertFalse(level.consumeHostReturnRequest(), "no host return");
            assertTrue(level.consumeZoneActRequest(), "the request is queued");
            assertEquals(Sonic1ZoneConstants.ZONE_FZ, level.getRequestedZone());
        }
    }

    @Nested
    @RequiresRom(SonicGame.SONIC_2)
    class Sonic2 {
        /**
         * The whole ride from the act's own start: LevEvents_SCZ (s2.asm:21793-21847) flies the
         * camera to $1400 and ObjB2_Main_SCZ then drives Sonic right to $1568. The only seed is an
         * invincibility timer long enough for the ride, so the idle rider survives the badniks.
         */
        private final Exit skyChase = new Exit("s2", 8, 0, -1, -1, 0,
                player -> player.setInvincibleFrames(0x7FFF),
                () -> (player().getCentreX() & 0xFFFF) >= 0x1568,
                10000, 9);

        /**
         * Seeded on the floor past the Wing Fortress boss, left of where ObjB2_Wait_Leader_position
         * takes over ({@code wfz} rows 0x34F0-0x3518); the Tornado's own script then runs to
         * ObjB2_Start_DEZ.
         */
        private final Exit wingFortress = new Exit("s2", 9, 0, 0x2D60, 0x5EC, 0,
                player -> { },
                () -> boolField(tornadoEnd(), "dezTransitionRequested"),
                6000, 10);

        /**
         * Seeded at the Death Egg Robot's last head hit; its defeat, the walk right and
         * loc_3D9D6's white fade then run in production.
         */
        private final Exit deathEgg = new Exit("s2", 10, 0, 0x780, 0x16C, 0,
                player -> seedDeathEggRobotDefeat(),
                () -> GameServices.level().getObjectManager().getActiveObjects().stream()
                        .noneMatch(Sonic2DeathEggRobotInstance.class::isInstance),
                3000, -1);

        @Test
        void skyChaseFinishesWhereTheTornadoSelectsWingFortress() throws Exception {
            finishesAtExit(skyChase);
        }

        @Test
        void skyChaseStillSelectsWingFortressInTheCampaign() throws Exception {
            campaignStillLeaves(skyChase);
        }

        @Test
        void wingFortressFinishesWhereTheTornadoSelectsDeathEgg() throws Exception {
            finishesAtExit(wingFortress);
        }

        @Test
        void wingFortressStillSelectsDeathEggInTheCampaign() throws Exception {
            campaignStillLeaves(wingFortress);
        }

        @Test
        void deathEggFinishesWhereTheRobotsWhiteFadeRequestsTheEnding() throws Exception {
            finishesAtExit(deathEgg);
        }

        @Test
        void deathEggStillRequestsTheEndingInTheCampaign() throws Exception {
            campaignStillLeaves(deathEgg);
        }
    }

    private HeadlessTestFixture load(Exit exit) {
        var track = TimeAttackTrackCatalog.eligible(exit.gameId(), exit.zone(), exit.act()).orElseThrow();
        assertEquals(TimeAttackTrackCatalog.Finish.EXIT, track.finish(), track.label());
        var builder = HeadlessTestFixture.builder().withZoneAndAct(exit.zone(), exit.act());
        if (exit.startX() >= 0) {
            builder.startPosition((short) exit.startX(), (short) exit.startY()).startPositionIsCentre();
        }
        return builder.build();
    }

    private void finishesAtExit(Exit exit) throws Exception {
        load(exit);
        var gameState = GameServices.gameState();
        TimeAttackRuntime runtime = new TimeAttackRuntime(new GhostStore(root), root.resolve("identity"), () -> false);
        List<Integer> finishes = new ArrayList<>();
        runtime.armForLaunch(new TimeAttackLaunchRequest(exit.gameId(), exit.zone(), exit.act(), "sonic", List.of()));
        runtime.setAttemptListener(new TimeAttackRuntime.AttemptListener() {
            @Override public void onAttemptBegan(int attempt) { }
            @Override public void onFrameSampled(int attempt, GhostFrame frame) { }
            @Override public void onAttemptFinished(int attempt, int time, int first, int finish,
                                                    byte[] hash, AttemptInputRecording recording) {
                finishes.add(finish);
            }
            @Override public void onAttemptVoided(int attempt) { finishes.add(-1); }
        });
        var spec = runtime.runSpec();
        SessionManager.getCurrentGameplayMode().beginGameplayRun(spec.policy(), exit.zone(), exit.act());
        InputHandler input = new InputHandler();
        GameLoop loop = new GameLoop(input);
        loop.setGameMode(GameMode.LEVEL);
        List<RunEndReason> ended = new ArrayList<>();
        loop.beginHostedRun(spec, runtime, ended::add);
        loop.announceHostedRunLevelReady(false);

        // A first held input starts the attempt clock (TimeAttackAttempt FIRST_INPUT).
        int right = GameServices.configuration().getInt(SonicConfiguration.RIGHT);
        input.handleKeyEvent(right, GLFW_PRESS);
        loop.step();
        input.handleKeyEvent(right, GLFW_RELEASE);
        assertTrue(runtime.isAttemptRunning(), "the attempt runs");
        for (int i = 0; i < exit.settleFrames(); i++) loop.step();
        exit.seed().accept(player());

        int exitStep = -1;
        for (int step = 0; step < exit.frameLimit() && ended.isEmpty(); step++) {
            boolean reachedBefore = exit.romExitReached().getAsBoolean();
            loop.step();
            if (exitStep < 0 && gameState.isActCompletionSignalActive()) {
                exitStep = step;
                assertFalse(reachedBefore, "the signal rises on the first frame of the ROM exit");
                assertTrue(exit.romExitReached().getAsBoolean(), "the signal rises at the ROM exit, step " + step);
                assertTrue(ended.isEmpty(), "the exit frame itself still belongs to the run");
                assertEquals(1, finishes.size(), "the attempt finishes on the exit step");
            }
        }
        assertTrue(exitStep >= 0, exit + ": the act never reached its exit; " + where());
        assertEquals(List.of(RunEndReason.ACT_COMPLETED), ended, "the run ends as completed");
        assertTrue(finishes.getFirst() > 0, "a finished attempt, not a voided one: " + finishes);
        assertEquals(exit.zone(), GameServices.level().getCurrentZone(), "the run never leaves its act");
        assertEquals(exit.act(), GameServices.level().getCurrentAct());
        assertFalse(GameServices.level().consumeZoneActRequest(), "no next act is queued");
        assertFalse(GameServices.level().consumeCreditsRequest(), "no ending is queued");
    }

    private void campaignStillLeaves(Exit exit) {
        HeadlessTestFixture fixture = load(exit);
        var gameState = GameServices.gameState();
        var level = GameServices.level();
        assertFalse(level.runPolicy().returnsToHostOnActCompletion(), "campaign policy");
        fixture.stepIdleFrames(1 + exit.settleFrames());
        exit.seed().accept(player());
        boolean left = false;
        for (int step = 0; step < exit.frameLimit() && !left; step++) {
            fixture.stepIdleFrames(1);
            if (exit.campaignZone() < 0) {
                left = level.consumeCreditsRequest();
            } else if (level.consumeZoneActRequest()) {
                assertEquals(exit.campaignZone(), level.getRequestedZone(), "the act's own next level");
                left = true;
            } else {
                // The fixture's runner loads a queued zone/act request itself.
                left = level.getCurrentZone() == exit.campaignZone();
            }
            assertFalse(gameState.isActCompletionSignalActive(), "no act-completion signal outside a run");
        }
        assertTrue(left, exit + ": the campaign never left the act; " + where());
        assertTrue(exit.romExitReached().getAsBoolean());
        assertFalse(level.consumeHostReturnRequest());
    }

    private static String where() {
        AbstractPlayableSprite p = player();
        var camera = GameServices.camera();
        String boss = GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(Sonic1FZBossInstance.class::isInstance).map(Sonic1FZBossInstance.class::cast)
                .map(b -> String.format(" fzBoss=(%X,%X) routine2=%d", b.getState().x, b.getState().y,
                        b.getState().routineSecondary))
                .findFirst().orElse("");
        return String.format("player=(%X,%X) dead=%s air=%s camera=(%X,%X)" + boss + " objects=%s",
                p.getCentreX() & 0xFFFF, p.getCentreY() & 0xFFFF, p.getDead(), p.getAir(),
                camera.getX() & 0xFFFF, camera.getY() & 0xFFFF,
                GameServices.level().getObjectManager().getActiveObjects().stream()
                        .map(o -> o.getClass().getSimpleName()).distinct().toList());
    }

    private static AbstractPlayableSprite player() {
        return (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
    }

    private static <T> T only(Class<T> type) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(type::isInstance).map(type::cast).findFirst()
                .orElseThrow(() -> new AssertionError("no live " + type.getSimpleName()));
    }

    private static void seedFinalZoneEscape() {
        Sonic1FZBossInstance boss = only(Sonic1FZBossInstance.class);
        var state = boss.getState();
        state.routineSecondary = 14; // BossFinal_Eggman_Escape (STATE_FINAL_FLIGHT)
        state.x = 0x2880;
        state.y = 0x510 + 0x34;
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.xVel = 0x180;
        state.yVel = -0x18;
        setField(boss, "escapingInShip", true);
    }

    private static TornadoObjectInstance tornadoEnd() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(TornadoObjectInstance.class::isInstance).map(TornadoObjectInstance.class::cast)
                .filter(t -> intField(t, "routine") == 6).findFirst().orElse(null);
    }

    private static void seedDeathEggRobotDefeat() {
        Sonic2DeathEggRobotInstance robot = only(Sonic2DeathEggRobotInstance.class);
        robot.getState().hitCount = 1;
        try {
            Method hit = Sonic2DeathEggRobotInstance.class.getDeclaredMethod("onHeadHit");
            hit.setAccessible(true);
            hit.invoke(robot);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        assertTrue(robot.getState().defeated, "the last head hit starts the defeat");
    }

    private static boolean boolField(Object target, String name) {
        if (target == null) return false;
        try {
            return declared(target.getClass(), name).getBoolean(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static int intField(Object target, String name) {
        try {
            return declared(target.getClass(), name).getInt(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void setField(Object target, String name, Object value) {
        try {
            declared(target.getClass(), name).set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Field declared(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // superclass next
            }
        }
        throw new NoSuchFieldException(name);
    }
}
