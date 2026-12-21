package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.session.EngineServices;
import com.openggf.mods.code.OwnedSceneFactory;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneFrameCodec;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.mods.scene.host.SceneServices;

import java.nio.ByteBuffer;

/** Owns one game loop and one registered scene on the service thread. No independent clock or GL. */
public final class IsolatedSceneLoop implements AutoCloseable {
    private final GameLoop loop;
    private final InputHandler input;
    private final ModSceneHost.WorkerPorts ports;
    private final SceneFrameCodec.Writer pictures = new SceneFrameCodec.Writer();
    private boolean exitGame;
    private boolean exitMaster;

    public IsolatedSceneLoop(OwnedSceneFactory factory, SceneRomLibrary library, ModSceneHost.WorkerPorts ports,
                             int width, int height) {
        var services = EngineServices.current();
        this.ports = ports;
        input = new InputHandler(InputBindingFactory.supplier(services.configuration()));
        loop = new GameLoop(services, input);
        var sceneServices = new SceneServices(null, library == null ? null : library.rom(library.activeGame()),
                null, null, () -> exitGame = true, () -> exitMaster = true, library);
        loop.setGameMode(GameMode.MOD_SCENE);
        loop.modSceneHost.open(factory, sceneServices, width, height, ports);
    }

    public void update(ByteBuffer packet) {
        ports.input().read(packet);
        input.setLogicalOverride(ports.input().logical());
        loop.step();
        if (loop.getCurrentGameMode() != GameMode.MOD_SCENE || !loop.modSceneHost.isOpen()) {
            throw new IllegalStateException("Isolated scene left its session");
        }
    }

    public int draw(ByteBuffer target) {
        loop.modSceneHost.draw(null, null);
        return pictures.write(target, loop.modSceneHost.recordedFrame());
    }

    public void focusLost() {
        loop.modSceneHost.windowFocusChanged(false);
        loop.modSceneHost.windowFocusChanged(true);
        if (!loop.modSceneHost.isOpen()) throw new IllegalStateException("Scene failed on focus change");
    }

    public boolean exitGame() { return exitGame; }
    public boolean exitMaster() { return exitMaster; }

    @Override public void close() {
        loop.modSceneHost.close();
    }
}
