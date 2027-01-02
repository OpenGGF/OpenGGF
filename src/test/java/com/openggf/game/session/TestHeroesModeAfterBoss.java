package com.openggf.game.session;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.mutators.RingHungerMutatorPolicy;
import com.openggf.game.mutators.RingHungerRuntime;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2MechaSonicInstance;
import com.openggf.graphics.FadeManager;
import com.openggf.game.LevelGamestate;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import com.openggf.timer.TimerManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** Sonic 2 never clears Current_Boss_ID after a win, so features that wait out a boss need the win itself. */
class TestHeroesModeAfterBoss {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void switchingAndHungerReturnWithTheWinUnlessAnotherFightFollows(boolean mechaSonic) {
        TestEnvironment.configureGameModuleFixture(new Sonic2GameModule());
        var context = new GameplayModeContext(new WorldSession(new Sonic2GameModule()));
        var camera = new Camera();
        var state = new GameStateManager();
        context.attachGameplayManagers(camera, new TimerManager(), state, new FadeManager(),
                new GameRng(GameRng.Flavour.S1_S2), new DefaultSolidExecutionRegistry());
        var services = new TestObjectServices().withCamera(camera).withGameState(state)
                .withAudioManager(mock(AudioManager.class));
        var objects = new ObjectManager(List.of(), null, 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        var leader = new Sonic("sonic", (short) 100, (short) 100);
        var heroes = new HeroesModeRuntime(context, null, null);
        int id = mechaSonic ? 9 : 2;

        assertNull(heroes.leaderRefusal(leader));
        state.setCurrentBossId(id);
        assertEquals("global:boss", heroes.leaderRefusal(leader), "the arena closes before the boss appears");
        var spawn = new ObjectSpawn(0x2940, 0x400, 0, 0x48, 0, false, 0);
        AbstractBossInstance boss = objects.createDynamicObject(() ->
                mechaSonic ? new Sonic2MechaSonicInstance(spawn) : new Sonic2EHZBossInstance(spawn));
        assertEquals("global:boss", heroes.leaderRefusal(leader));
        assertTrue(hungerHeld(state, leader));
        CompositeSnapshot fighting = context.getRewindRegistry().capture();

        boss.collapseToFinalHit();
        boss.onPlayerAttack(leader, null);
        assertTrue(boss.getState().defeated);
        assertEquals(id, state.getCurrentBossId(), "the cartridge keeps its boss ID");
        String afterWin = mechaSonic ? "global:boss" : null;
        assertEquals(afterWin, heroes.leaderRefusal(leader));
        assertEquals(mechaSonic, hungerHeld(state, leader));
        CompositeSnapshot won = context.getRewindRegistry().capture();

        context.getRewindRegistry().restore(fighting);
        assertEquals("global:boss", heroes.leaderRefusal(leader), "rewound into the fight");
        context.getRewindRegistry().restore(won);
        assertEquals(afterWin, heroes.leaderRefusal(leader), "forward past the win");
        state.setCurrentBossId(id);
        assertEquals("global:boss", heroes.leaderRefusal(leader), "the next fight starts undecided");
    }

    private static boolean hungerHeld(GameStateManager state, Sonic leader) {
        var hunger = new RingHungerRuntime();
        var level = new LevelGamestate();
        level.setRings(50);
        var policy = RingHungerMutatorPolicy.ofSeconds(0, 1, 1, 0, 1);
        for (int i = 0; i < 120; i++) hunger.beforeNativeTick(policy, leader, level, state);
        return level.getRings() == 50;
    }
}
