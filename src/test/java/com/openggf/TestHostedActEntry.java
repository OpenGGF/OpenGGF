package com.openggf;

import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic2.OilSurfaceManager;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.timeattack.TimeAttackRuntime;
import openggf.timeattack.mp.LobbyAreas;
import openggf.timeattack.ui.ViewInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_START;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class TestHostedActEntry extends BossRushSceneFixture {
    private RunHandle handle;
    private boolean ready;

    @Test @RequiresRom(SonicGame.SONIC_2)
    void isolatedActRetryStartsOnTheFreshWalkFrame() throws Exception {
        boot(false, List.of("s2"));
        input.handleKeyEvent(right, GLFW_PRESS);
        var starts = new java.util.ArrayList<Integer>();
        var host = new RunHost() {
            @Override public void afterStep(RunStep step) {
                if (step.ordinal() == 0) starts.add(step.player().mappingFrame());
            }
        };
        launch(new ModScene() {
            @Override public void enter(SceneContext ctx) {
                handle = ctx.gameplay().launch(new RunSpec("s2", 0, 0, "sonic",
                        GameplayRunPolicy.isolatedAct()), host);
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) {}
            @Override public void update(SceneContext ctx) {}
        }, () -> !starts.isEmpty());
        for (int i = 0; i < 35; i++) tick();
        input.handleKeyEvent(jump, GLFW_PRESS);
        tick();
        assertTrue(player().getAir());
        input.handleKeyEvent(jump, GLFW_RELEASE);
        handle.retry();
        advanceUntil(() -> starts.size() == 2, 200, "ordinary act retry");
        assertEquals(List.of(15, 15), starts);
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void launchBaseDeathReloadDropsTheOldFacingBeforeTheFirstStep() throws Exception {
        var policy = TimeAttackRuntime.runPolicy();
        start(new RunSpec("s3k", 6, 0, "sonic", policy));
        steerStop(com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT);
        advanceUntil(() -> player().getRenderHFlip(), 120, "face left");
        new GameLoopContinueCoordinator(loop).startRespawn(policy, () -> fail("unexpected stock restart"));
        assertFalse(player().getRenderHFlip());
    }

    private void start(RunSpec spec) throws Exception {
        boot(false, List.of(spec.gameId()));
        launch(new ModScene() {
            @Override public void enter(SceneContext ctx) {
                handle = ctx.gameplay().launchBehind(spec, new RunHost() {
                    @Override public void onLevelReady(RunLevelStart start) { ready = true; }
                });
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
            @Override public void update(SceneContext ctx) { }
        }, () -> ready);
    }

    @ParameterizedTest
    @CsvSource({"s1,false", "s2,false", "s3k,false", "s2,true"})
    void lobbyMenuReadsKeysDuringTheTitleCard(String game, boolean leave) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                checkLobby(game, leave);
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    private void checkLobby(String game, boolean leave) throws Exception {
        boot(true, List.of(game));
        var spec = LobbyAreas.runSpec(LobbyAreas.forGame(game), "sonic");
        class Lobby implements ModScene {
            int presses, confirms, updates, steps;
            @Override public void enter(SceneContext ctx) {
                handle = ctx.gameplay().launchBehind(spec, new RunHost() {
                    @Override public void onLevelReady(RunLevelStart start) {
                        ready = true;
                        // Enter arrives during the launch tick, before the title card takes over.
                        input.handleKeyEvent(SceneKeys.ENTER, GLFW_PRESS);
                    }
                    @Override public boolean admitStep(RunInput input) { steps++; return true; }
                });
                handle.holdControls(true);
                handle.setLevelCovered(true);
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
            @Override public void update(SceneContext ctx) {
                updates++;
                var menu = ViewInput.of(ctx);
                if (menu.down()) presses++;
                if (menu.accept()) confirms++;
                if (menu.back()) handle.leave();
            }
        }
        var lobby = new Lobby();
        launch(lobby, () -> ready);
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        int steps = lobby.steps;
        tick();
        assertFalse(loop.isPaused(), "Enter during loading");
        input.handleKeyEvent(SceneKeys.ENTER, GLFW_RELEASE);
        tick();
        assertEquals(1, lobby.confirms, "one confirmation across the load boundary");

        input.handleKeyEvent(SceneKeys.ENTER, GLFW_PRESS);
        tick();
        assertFalse(loop.isPaused(), "Enter during title card");
        input.handleKeyEvent(SceneKeys.ENTER, GLFW_RELEASE);
        tick();
        assertEquals(2, lobby.confirms, "one keyboard confirmation");

        pressPad(GLFW_GAMEPAD_BUTTON_START);
        assertFalse(loop.isPaused(), "Start during title card");
        assertEquals(3, lobby.confirms, "one gamepad confirmation");

        int updates = lobby.updates;
        input.handleKeyEvent(SceneKeys.DOWN, GLFW_PRESS);
        tick();
        input.handleKeyEvent(SceneKeys.DOWN, GLFW_RELEASE);
        tick();
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        assertEquals(steps, lobby.steps, "reading menu input cannot admit an act step");
        assertEquals(1, lobby.presses);
        assertEquals(updates + 2, lobby.updates);
        if (leave) {
            input.handleKeyEvent(SceneKeys.ESCAPE, GLFW_PRESS);
            tick();
            input.handleKeyEvent(SceneKeys.ESCAPE, GLFW_RELEASE);
            assertFalse(handle.isActive(), "the lobby can leave before the act starts");
            advanceUntil(() -> loop.getCurrentGameMode() == GameMode.MOD_SCENE, 60, "return fade");
            assertEquals(steps, lobby.steps);
            return;
        }
        for (int i = 0; i < 300 && lobby.steps == steps; i++) {
            int previous = lobby.updates;
            tick();
            assertEquals(previous + 1, lobby.updates, "one menu update through control release");
        }
        assertEquals(steps + 1, lobby.steps);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5})
    void timeAttackStartsAtTheNativeActEntrance(int zone) throws Exception {
        start(new RunSpec("s3k", zone, 0, "sonic", TimeAttackRuntime.runPolicy()));
        if (zone == 5) {
            // loc_690A (sonic3k.asm:8237-8248) gives the snowboard control.
            assertTrue(player().isControlLocked(), "IceCap snowboard owns Sonic");
            assertTrue(player().getRolling());
        } else {
            // loc_68A6 (sonic3k.asm:8204-8210) sets falling animation and status.
            assertEquals(Sonic3kAnimationIds.HURT_FALL.id(), player().getForcedAnimationId());
        }
        assertTrue(player().getAir());
    }

    @Test void theFlatRunwayCoversOilSlides() throws Exception {
        var area = RunArea.entryAt(0x28C0, 0x24C);
        start(new RunSpec("s2", 6, 1, "sonic", TimeAttackRuntime.runPolicy(), area));
        var level = GameServices.level();
        var oil = new OilSurfaceManager();
        // Pick a directional OilSlides_Chunks cell from the live act (s2.asm:5651-5654).
        for (int x = 128; x < 0x2A00; x += 128) {
            for (int y = 0; y < 0x800; y += 128) {
                int id = level.getBlockIdAt(x, y);
                if (id != 0x2F && id != 0x30 && id != 0x31 && id != 0x33 && id != 0x35) continue;
                NativePositionOps.writeXPosResetSubpixel(player(), x);
                NativePositionOps.writeYPosResetSubpixel(player(), y);
                player().setAir(false);
                oil.updateSlides(player());
                assertTrue(player().isSliding(), "native slide before stitching");
                handle.startRunway(new RunHandle.Runway(0x2980, 16, 0, 0x2C00, 0x2A00));
                oil.updateSlides(player());
                assertFalse(player().isSliding(), "covered oil cannot drive the runner");
                assertNotEquals(id, level.getBlockIdAt(x, y));
                return;
            }
        }
        fail("no directional oil slide in this act");
    }
}
