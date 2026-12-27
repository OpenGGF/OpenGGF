package com.openggf;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.EngineTiming;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.arena.MonitorRule;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.TrackKind;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.timeattack.TimeAttackRuntime;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestHostedRaceSimulation extends BossRushSceneFixture {
    private record Start(int clock, int phase, int level, int sprites, int simulation, int picture,
                         long rng, String oscillation) {}

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void launchBase() throws Exception { checkAct("s3k", 6, GameplayRunPolicy.competition()); }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void emeraldHill() throws Exception { checkAct("s2", 0, TimeAttackRuntime.runPolicy()); }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void greenHill() throws Exception { checkAct("s1", 0, TimeAttackRuntime.runPolicy()); }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void arena() throws Exception {
        check(new RunSpec("s3k", 0, 0, "sonic", TimeAttackRuntime.competitionPolicy(MonitorRule.OFF),
                null, TrackKind.ARENA));
    }

    private void checkAct(String game, int zone, GameplayRunPolicy policy) throws Exception {
        check(new RunSpec(game, zone, 0, "sonic", policy));
    }

    private void check(RunSpec spec) throws Exception {
        screenWidth = spec.gameId().equals("s1") ? 528 : 400;
        boot(false, List.of(spec.gameId()));
        var config = EngineServices.current().configuration();
        var draw = SonicConfiguration.WIDESCREEN_DRAW_MODE;
        boolean override = spec.gameId().equals("s3k");
        config.setConfigValue(draw, override ? "NATIVE" : "EDGE");
        if (override) config.setSessionOverride(draw, "EDGE");
        // Exercise the wide arena on its own as well as alongside the separate
        // fix for detached competition objects in the dormant preview layer.
        if (spec.kind() == TrackKind.ARENA) {
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DORMANT_STYLE, "HIDDEN");
        }
        EngineTiming.vIntRunCounter().seed(47);
        var starts = new ArrayList<Start>();
        var host = new RunHost() {
            @Override public void onLevelReady(RunLevelStart start) {
                var camera = GameServices.camera();
                var objects = GameServices.level().getObjectManager();
                starts.add(new Start(objects.getVblaCounter(), objects.getVIntRunCounterPhaseOffset(),
                        GameServices.level().getFrameCounter(), GameServices.sprites().getFrameCounter(),
                        camera.getWidth(), CameraPresentationAccess.width(camera),
                        GameServices.rng().getSeed(), java.util.HexFormat.of().formatHex(
                                com.openggf.game.OscillationManager.snapshotRomFormatBytes())));
            }
        };
        RunHandle[] run = new RunHandle[1];
        launch(new ModScene() {
            @Override public void enter(SceneContext context) { run[0] = context.gameplay().launch(spec, host); }
            @Override public void update(SceneContext context) {}
            @Override public void draw(SceneContext context, SceneCanvas canvas) {}
        }, () -> !starts.isEmpty());
        if (spec.kind() == TrackKind.ACT) {
            for (int i = 0; i < 65; i++) tick();
            run[0].retry();
            advanceUntil(() -> starts.size() == 2, 180, "retry");
            for (int i = 0; i < 48; i++) tick();
            new GameLoopContinueCoordinator(loop).startRespawn(spec.policy(), () -> fail("unexpected stock restart"));
            assertEquals(3, starts.size());
            assertEquals(starts.getFirst(), starts.get(1));
            assertEquals(starts.getFirst(), starts.getLast());
            GameServices.level().getTransitions().requestZoneAndAct(spec.zone(), 1);
            advanceUntil(() -> starts.size() == 4, 180, "change act");
        }
        run[0].leave();
        advanceUntil(() -> !run[0].isActive(), 180, "return to scene");
        assertEquals("EDGE", config.getString(draw));
        assertEquals(override, config.hasSessionOverride(draw));
        for (var start : starts) {
            assertEquals(320, start.simulation());
            assertEquals(screenWidth, start.picture());
            assertEquals(0, start.clock());
            assertEquals(0, start.phase());
            assertEquals(0, start.sprites());
        }
    }
}
