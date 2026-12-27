package com.openggf;

import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.OilSurfaceManager;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tools.PresentationOffscreenTestContext;
import openggf.timeattack.TimeAttackRuntime;
import openggf.timeattack.mp.LobbyAreas;
import openggf.timeattack.ui.ViewInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestHostedActEntry extends BossRushSceneFixture {
    private RunHandle handle;
    private boolean ready;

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
    @ValueSource(strings = {"s1", "s2", "s3k"})
    void lobbyMenuReadsKeysDuringTheTitleCard(String game) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                checkLobby(game);
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    private void checkLobby(String game) throws Exception {
        boot(true, List.of(game));
        var spec = LobbyAreas.runSpec(LobbyAreas.forGame(game), "sonic");
        class Lobby implements ModScene {
            int presses, updates, steps;
            @Override public void enter(SceneContext ctx) {
                handle = ctx.gameplay().launchBehind(spec, new RunHost() {
                    @Override public void onLevelReady(RunLevelStart start) { ready = true; }
                    @Override public boolean admitStep(RunInput input) { steps++; return true; }
                });
                handle.holdControls(true);
                handle.setLevelCovered(true);
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
            @Override public void update(SceneContext ctx) {
                updates++;
                if (ViewInput.of(ctx).down()) presses++;
            }
        }
        var lobby = new Lobby();
        launch(lobby, () -> ready);
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        int updates = lobby.updates;
        int steps = lobby.steps;
        input.handleKeyEvent(SceneKeys.DOWN, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        tick();
        input.handleKeyEvent(SceneKeys.DOWN, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        tick();
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        assertEquals(steps, lobby.steps, "reading menu input cannot admit an act step");
        assertEquals(1, lobby.presses);
        assertEquals(updates + 2, lobby.updates);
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
