package com.openggf;

import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameMode;
import com.openggf.game.session.EngineServices;
import com.openggf.mods.code.BenchOwner;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneDrawOp;
import com.openggf.mods.scene.host.SceneServices;
import java.nio.file.Paths;
import java.util.List;

/** The real MOD_SCENE loop, or just the scene host on the far side of the callback gateway. */
public final class BenchLoop implements AutoCloseable {
    public static final int WIDTH = 400, HEIGHT = 224;

    public enum Example {
        HELLO, FLAPPY, SKY;

        ModScene create() {
            return switch (this) {
                case HELLO -> new hello.HelloScene();
                case FLAPPY -> new flappytails.FlappyScene();
                case SKY -> new eggsky.SkyScene();
            };
        }

        // Keep movement between two rings to avoid save attempts. The other scenes drive themselves.
        public int buttons(int frame) {
            if (this != HELLO) return 0;
            return ((frame / 10 % 2 == 0) ? SceneButtons.RIGHT : SceneButtons.LEFT)
                    | (frame % 47 == 0 ? SceneButtons.A : 0);
        }
    }

    private final InputHandler input;
    private final GameLoop loop;
    private final ModSceneHost host;

    public BenchLoop(Example example, boolean gameLoop, ModScene proxy) {
        var services = EngineServices.current();
        // As in Engine, use the existing configuration. The standalone test handler writes a temp file.
        input = new InputHandler(InputBindingFactory.supplier(services.configuration()));
        loop = gameLoop ? new GameLoop(services, input) : null;
        if (loop != null) loop.setGameMode(GameMode.MOD_SCENE);
        host = loop == null ? new ModSceneHost() : loop.modSceneHost;
        // A deliberately unavailable save root on Android. No ROM, audio device or user data.
        var sceneServices = new SceneServices(null, null, Paths.get("/dev/null"), null,
                BenchLoop::unexpectedExit, BenchLoop::unexpectedExit);
        host.open(BenchOwner.wrap("bench", proxy == null ? example::create : () -> proxy),
                sceneServices, WIDTH, HEIGHT);
        if (proxy == null && example == Example.FLAPPY) {
            for (String command : new String[]{"seed:42", "autopilot:on", "play:classic"}) {
                if (!host.debugJump(command)) throw new IllegalStateException(command);
            }
        }
    }

    private static void unexpectedExit() {
        throw new IllegalStateException("Unexpected scene exit");
    }

    private static int action(int buttons) {
        return (buttons & SceneButtons.A) == 0 ? 0 : InputActionMasks.ACTION_A;
    }

    public void update(int held, int pressed) {
        var p1 = PlayerInputState.of(held & SceneButtons.DIRECTIONS, pressed & SceneButtons.DIRECTIONS,
                action(held), action(pressed), false, false);
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(p1, PlayerInputState.neutral()));
        if (loop == null) {
            host.update(input);
            input.update();
        } else {
            loop.step();
            if (loop.getCurrentGameMode() != GameMode.MOD_SCENE) unexpectedExit();
        }
    }

    public List<SceneDrawOp> draw() {
        host.draw(null, null);
        var frame = host.recordedFrame();
        if (frame.isEmpty() || !host.isOpen()) unexpectedExit();
        return frame;
    }

    @Override public void close() {
        host.close();
    }
}
