package com.openggf.game.session;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Opt-in Heroes-mode fuzz: seeded random play on S3K Angel Island 1 with a Sonic, Tails and
 * Knuckles team, a switch press every few frames in a random direction, and a rewind round trip
 * at random points. After every frame the team must have one human leader that the camera
 * follows, and every follower must trail the body ahead of it in the chain.
 *
 * <p>Tagged {@code exhaustive-audit}, so plain Maven, smoke and the release suite exclude it. Run:
 * {@code python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit
 * -Dtest=TestHeroesModeSwitchFuzz test}. {@code -Dopenggf.heroes.fuzz.seeds=N} widens the sweep to seeds 1 to N.
 */
@Tag("exhaustive-audit")
@RequiresRom(SonicGame.SONIC_3K)
class TestHeroesModeSwitchFuzz {
    private static final int FRAMES = 1800;

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
    }

    static LongStream seeds() {
        return LongStream.rangeClosed(1, Long.getLong("openggf.heroes.fuzz.seeds", 3));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void randomPlayKeepsOneLeaderAndAnOrderedChain(long seed) {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, true);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails,knuckles");
        config.setConfigValue(SonicConfiguration.HEROES_MODE, true);
        HeadlessTestFixture fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        HeroesModeRuntime heroes = TestEnvironment.activeGameplayMode().getHeroesMode();
        RewindRegistry registry = TestEnvironment.activeGameplayMode().getRewindRegistry();
        SpriteManager sprites = GameServices.sprites();
        fixture.stepIdleFrames(90);
        Random random = new Random(seed);
        int commits = 0;
        int drops = 0;
        int rewinds = 0;
        HeroesModeRuntime.Outcome lastCounted = null;
        boolean right = true;
        for (int frame = 0; frame < FRAMES; frame++) {
            if (random.nextInt(40) == 0) right = !right;
            if (random.nextInt(12) == 0) heroes.requestSwitch(random.nextBoolean() ? 1 : -1);
            boolean jump = random.nextInt(6) == 0;
            boolean down = random.nextInt(30) == 0;
            fixture.stepFrame(false, down, !right, right, jump);
            HeroesModeRuntime.Outcome outcome = heroes.lastOutcome();
            if (outcome != lastCounted && outcome != null) {
                if (outcome.kind() == HeroesModeRuntime.OutcomeKind.COMMITTED) commits++;
                if (outcome.kind() == HeroesModeRuntime.OutcomeKind.DROPPED) drops++;
                lastCounted = outcome;
            }
            assertTeam(sprites, "seed " + seed + " frame " + frame);
            if (random.nextInt(150) == 0) {
                rewinds++;
                CompositeSnapshot before = registry.capture();
                AbstractPlayableSprite leader = sprites.getMainPlayable();
                List<AbstractPlayableSprite> chain = List.copyOf(sprites.getRegisteredSidekicks());
                heroes.requestSwitch(1);
                for (int step = 0; step < 20; step++) fixture.stepFrame(false, false, !right, right, false);
                registry.restore(before);
                assertSame(leader, sprites.getMainPlayable(), "seed " + seed + " rewind leader");
                assertEquals(chain, sprites.getRegisteredSidekicks(), "seed " + seed + " rewind chain");
                assertTeam(sprites, "seed " + seed + " after rewind at frame " + frame);
            }
        }
        assertTrue(commits > 0, "seed " + seed + " committed no switch (drops " + drops + ")");
        System.out.printf("Heroes fuzz seed %d: %d commits, %d drops, %d rewinds%n", seed, commits, drops, rewinds);
    }

    private static void assertTeam(SpriteManager sprites, String where) {
        AbstractPlayableSprite leader = sprites.getMainPlayable();
        assertNotNull(leader, where + ": leader");
        assertFalse(leader.isCpuControlled(), where + ": leader is human");
        assertSame(leader, GameServices.camera().getFocusedSprite(), where + ": camera follows the leader");
        Set<AbstractPlayableSprite> seen = new HashSet<>();
        seen.add(leader);
        AbstractPlayableSprite previous = leader;
        List<AbstractPlayableSprite> chain = new ArrayList<>(sprites.getRegisteredSidekicks());
        for (AbstractPlayableSprite follower : chain) {
            assertTrue(seen.add(follower), where + ": " + follower.getCode() + " appears once");
            assertTrue(follower.isCpuControlled(), where + ": " + follower.getCode() + " follows");
            SidekickCpuController controller = follower.getCpuController();
            assertNotNull(controller, where + ": " + follower.getCode() + " controller");
            assertSame(previous, controller.getLeader(), where + ": " + follower.getCode() + " trails the body ahead");
            previous = follower;
        }
        assertEquals(3, seen.size(), where + ": team size");
    }
}
