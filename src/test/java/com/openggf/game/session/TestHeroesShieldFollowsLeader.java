package com.openggf.game.session;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.sonic1.objects.Sonic1MonitorPowerUpObjectInstance;
import com.openggf.game.sonic2.objects.MonitorContentsObjectInstance;
import com.openggf.level.objects.AbstractMonitorObjectInstance;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Real monitor contents, sprite roster and Heroes switch owner; no ROM needed. */
class TestHeroesShieldFollowsLeader {
    /** The icon rises for 32 frames and gives its item on the 33rd. */
    private static final int GIFT_FRAME = 33;

    private HeroesModeRuntime heroes;
    private List<AbstractPlayableSprite> team;

    @AfterEach
    void close() {
        SessionManager.clear();
        GameServices.configuration().resetToDefaults();
    }

    private void start(SonicGame game, boolean heroesMode) {
        TestEnvironment.configureGameModuleFixture(game);
        GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, heroesMode);
        var mode = TestEnvironment.activeGameplayMode();
        heroes = mode.getHeroesMode();
        var sonic = new TestablePlayableSprite("sonic", (short) 100, (short) 100);
        var tails = new TestablePlayableSprite("tails_p2", (short) 80, (short) 100);
        var knuckles = new TestablePlayableSprite("knuckles_p3", (short) 60, (short) 100);
        team = List.of(sonic, tails, knuckles);
        GameServices.sprites().addSprite(sonic);
        for (var follower : List.of(tails, knuckles)) {
            follower.setCpuControlled(true);
            var cpu = new SidekickCpuController(follower, sonic);
            cpu.setInitialState(SidekickCpuController.State.NORMAL);
            follower.setCpuController(cpu);
            GameServices.sprites().addSprite(follower, follower == tails ? "tails" : "knuckles");
        }
    }

    private void switchForward() {
        heroes.requestSwitch(1);
        heroes.onFrameBoundary(null);
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, heroes.lastOutcome().kind(), heroes.lastOutcome().toString());
    }

    private AbstractMonitorObjectInstance breakShieldMonitor(SonicGame game, AbstractPlayableSprite breaker) {
        var contents = game == SonicGame.SONIC_1 ? new Sonic1MonitorPowerUpObjectInstance(100, 100, 4, breaker)
                : new MonitorContentsObjectInstance(100, 100, 6, breaker);
        contents.setServices(new TestObjectServices().withSpriteManager(GameServices.sprites())
                .withAudioManager(GameServices.audio()));
        return contents;
    }

    private void assertOnlyHolder(AbstractPlayableSprite holder, String when) {
        for (var member : team) assertEquals(member == holder, member.hasShield(), when + ": " + member.getCode());
    }

    @ParameterizedTest
    @CsvSource({"SONIC_1", "SONIC_2"})
    void aShieldGoesToWhoeverLeadsWhenItArrivesAndOnEverySwitchAfter(SonicGame game) {
        for (int delay = 0; delay <= GIFT_FRAME; delay++) {
            start(game, true);
            var contents = breakShieldMonitor(game, team.getFirst());
            for (int frame = 0; frame <= GIFT_FRAME; frame++) {
                if (frame == delay) switchForward();
                contents.update(frame, GameServices.sprites().getMainPlayable());
            }
            for (int i = 0; i < 4; i++) {
                assertSame(team.get((1 + i) % 3), GameServices.sprites().getMainPlayable());
                assertOnlyHolder(team.get((1 + i) % 3), "switched on frame " + delay + ", then " + i + " more");
                switchForward();
            }
        }
    }

    @Test
    void aTeammatesShieldReachesTheNextLeader() {
        for (int holder = 1; holder < 3; holder++) {
            start(SonicGame.SONIC_2, true);
            team.get(holder).giveShield(ShieldType.BASIC);
            switchForward();
            assertOnlyHolder(team.get(1), "started on " + team.get(holder).getCode());
        }
    }

    @Test
    void fireGoesOutWhenTheNextLeaderIsSwimming() {
        for (boolean swimming : new boolean[] {false, true}) {
            start(SonicGame.SONIC_3K, true);
            team.get(1).setInWater(swimming);
            team.getFirst().giveShield(ShieldType.FIRE);
            switchForward();
            assertOnlyHolder(swimming ? null : team.get(1), "swimming " + swimming);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, true", "true, false"})
    void theBreakerKeepsTheItemWithoutHeroesModeOrAsAHumanPlayerTwo(boolean heroesMode, boolean cpu) {
        start(SonicGame.SONIC_2, heroesMode);
        var breaker = team.get(1);
        breaker.setCpuControlled(cpu);
        var contents = breakShieldMonitor(SonicGame.SONIC_2, breaker);
        for (int frame = 0; frame <= GIFT_FRAME; frame++) contents.update(frame, team.getFirst());
        assertOnlyHolder(breaker, "the breaker");
    }
}
