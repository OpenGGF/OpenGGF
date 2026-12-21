package com.openggf.mods.scene.host;

import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.OwnedSceneFactory;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TestSceneSessionInput {
    private static OwnedSceneFactory owned(ModScene scene) {
        return ModContextTestAccess.ownedScene("test-scene", () -> scene,
                new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                        owners -> new ModStateSaveResult.Saved(), owners -> {}));
    }

    private record Sample(long tick, LogicalInputSnapshot input, boolean held, boolean pressed, boolean repeat,
                          boolean key, boolean keyEdge, int x, int y, boolean click, boolean release) {
        static Sample of(SceneContext ctx) {
            return new Sample(ctx.ticks(), ctx.input(), ctx.buttonDown(SceneButtons.DOWN),
                    ctx.buttonPressed(SceneButtons.DOWN), ctx.buttonRepeated(SceneButtons.DOWN),
                    ctx.keyDown(SceneKeys.A), ctx.keyPressed(SceneKeys.A),
                    ctx.mouse().x(), ctx.mouse().y(), ctx.mouse().leftPressed(), ctx.mouse().leftReleased());
        }
    }

    @Test void forwardedTicksRetainEdgesMenuPolicyAndMouseEvenWhenPicturesAreSkipped(@TempDir Path saves) {
        var services = new SceneServices(null, null, saves,
                (x, y) -> new int[]{(int) x / 2, (int) y / 2, 1}, null, null);
        var local = new ModSceneHost();
        var worker = new ModSceneHost();
        var source = new InputHandler();
        var remote = new InputHandler();
        var tick = new SceneSessionInput();
        var audio = mock(SceneAudio.class);
        var storage = ModStorageFactory.forOwner(saves, "test-scene");
        var sent = new ArrayList<Sample>();
        var received = new ArrayList<Sample>();
        var pictures = new ArrayList<Long>();
        worker.open(owned(new ModScene() {
            public void enter(SceneContext ctx) {
                ctx.audio().playMusic(1);
                assertSame(storage, ctx.storage());
            }
            public void update(SceneContext ctx) { received.add(Sample.of(ctx)); }
            public void draw(SceneContext ctx, SceneCanvas canvas) { pictures.add(ctx.ticks()); }
        }), services, 400, 224, new ModSceneHost.WorkerPorts(tick, audio, storage));
        var buf = ByteBuffer.allocate(1024);
        local.open(owned(new ModScene() {
            public void enter(SceneContext ctx) {}
            public void update(SceneContext ctx) {
                sent.add(Sample.of(ctx));
                SceneSessionInput.capture(ctx, buf);
                tick.read(buf.flip());
                remote.setLogicalOverride(tick.logical());
                worker.update(remote);
                remote.update();
            }
            public void draw(SceneContext ctx, SceneCanvas canvas) { worker.draw(null, null); }
        }), services, 400, 224);
        try {
            local.draw(null, null);
            source.handleMouseMove(24, 38);
            source.handleMouseButton(0, 1);
            source.handleKeyEvent(SceneKeys.A, 1);
            for (int i = 0; i < 30; i++) {
                if (i == 1) {
                    source.handleMouseButton(0, 0);
                    source.handleKeyEvent(SceneKeys.A, 0);
                }
                int edge = i == 0 ? SceneButtons.DOWN : 0;
                int action = i == 0 ? InputActionMasks.ACTION_B : 0;
                var p1 = PlayerInputState.of(SceneButtons.DOWN, edge, action, action, false, false);
                source.setLogicalOverride(LogicalInputSnapshot.ofPlayers(p1,
                        PlayerInputState.of(0, 0, 0, 0, true, false)));
                local.update(source);
                source.update();
                if (i == 3) {
                    local.draw(null, null);
                    local.draw(null, null);
                }
            }
            local.draw(null, null);
            assertEquals(List.of(0L, 4L, 4L, 30L), pictures);
            assertEquals(sent, received);
            assertTrue(received.getFirst().input().menuBack());
            assertTrue(received.getFirst().click());
            assertEquals(12, received.getFirst().x());
            assertTrue(received.getFirst().keyEdge());
            assertTrue(received.get(1).release());
            assertFalse(received.get(1).key());
            assertTrue(received.stream().filter(Sample::repeat).count() > 1);
            verify(audio).playMusic(1);
        } finally {
            local.close();
            worker.close();
        }
    }

    @Test void samplingTheKeyboardDoesNotClaimStartUntilTheSceneReadsIt() {
        var keyboard = new InputHandler();
        int start = InputHandlerInternalAccess.player1StartKey(keyboard);
        assertTrue(start >= 0);
        var buf = ByteBuffer.allocate(1024);
        SceneSessionInput.write(buf, keyboard, LogicalInputSnapshot.neutral(),
                com.openggf.mods.scene.SceneMouse.none(), 0, 0, 0);
        var tick = new SceneSessionInput();
        tick.read(buf.flip());
        assertFalse(tick.takeStartKeyRead());
        tick.keyDown(start);
        assertTrue(tick.takeStartKeyRead());
        assertFalse(tick.takeStartKeyRead(), "A previous tick must not claim Start again after losing focus");
    }
}
