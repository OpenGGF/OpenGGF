package com.openggf;

import com.openggf.configuration.DisplayPacing;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameMode;
import com.openggf.game.session.EngineServices;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.mods.code.OwnedSceneFactory;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.host.SceneDrawOp;
import com.openggf.mods.scene.host.SceneServices;

import java.nio.file.Path;
import java.util.List;
import java.util.function.IntConsumer;

/** Exercise the same host GameLoop and scene renderer for both placements. Test APK only. */
public final class SceneTimingLoop implements AutoCloseable {
    public static final int WIDTH = 400, HEIGHT = 224;
    private final InputHandler input;
    private final GameLoop loop;
    private final float[] projection = OrthoMatrix.ortho2D(0, WIDTH, 0, HEIGHT);
    private final int[] viewport = {0, 0, WIDTH, HEIGHT};
    private int previous;

    /**
     * Replay the December 21 slow-draw test through the installed scheduler. A 2 ms update,
     * 23 ms picture and one extra 42 ms stall exercise both initial draws and catch-up.
     * The scheduler chooses the number of updates between pictures. No real delays here.
     */
    public static String checkCadence(IntConsumer update, Runnable render) {
        class Visit implements LiveFrameRuntime.Owner {
            final LiveFrameRuntime.HostState state = new LiveFrameRuntime.HostState(60, 60, true, false,
                    this, false, false, DisplayPacing.AUTO, new DisplayOutput(1, 60), true, false, false, true);
            long now = 1_000_000_000L;
            int ticks, pictures, burst, peak;

            public LiveFrameRuntime.HostState hostState() { return state; }
            public boolean tick(boolean interpolation) {
                update.accept(ticks++);
                now += 2_000_000;
                peak = Math.max(peak, ++burst);
                return true;
            }
            public boolean draw(LivePictureRequest picture) {
                render.run();
                now += pictures++ == 60 ? 65_000_000 : 23_000_000;
                burst = 0;
                return true;
            }
            public void swap() { }
            public void swapInterval(int interval) { }
            public void serviceDevice() { }
        }
        var visit = new Visit();
        var runtime = new LiveFrameRuntime(visit, () -> visit.now);
        for (long duration : new long[]{750_000_000, 3_000_000_000L}) {
            long end = visit.now + duration;
            for (int i = 0; visit.now < end; i++) {
                if (i >= 1000) throw new AssertionError("Scheduler did not advance");
                var step = runtime.iterate();
                visit.now = Math.max(visit.now, step.wakeAtNanos());
            }
        }
        var stats = runtime.statistics();
        if (visit.ticks < 146 || visit.pictures == 0 || visit.ticks != stats.services()
                || visit.pictures != stats.swaps() || visit.peak > LiveFrameRuntime.MAX_TICKS_PER_BATCH) {
            throw new AssertionError("Unexpected scene cadence " + stats);
        }
        return visit.ticks + " updates, " + visit.pictures + " pictures, peak burst " + visit.peak;
    }

    public SceneTimingLoop(OwnedSceneFactory factory, Path root) {
        var services = EngineServices.current();
        input = new InputHandler(InputBindingFactory.supplier(services.configuration()));
        loop = new GameLoop(services, input);
        loop.setGameMode(GameMode.MOD_SCENE);
        Runnable fail = () -> { throw new AssertionError("Unexpected scene exit"); };
        loop.modSceneHost.open(factory, new SceneServices(null, null, root, null, fail, fail), WIDTH, HEIGHT);
    }

    public void step(int buttons) {
        int pressed = buttons & ~previous;
        previous = buttons;
        int action = (buttons & SceneButtons.A) == 0 ? 0 : InputActionMasks.ACTION_A;
        int edge = (pressed & SceneButtons.A) == 0 ? 0 : InputActionMasks.ACTION_A;
        var state = PlayerInputState.of(buttons & SceneButtons.DIRECTIONS, pressed & SceneButtons.DIRECTIONS,
                action, edge, false, false);
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(state, PlayerInputState.neutral()));
        loop.step();
    }

    public void draw() {
        loop.modSceneHost.draw(projection, viewport);
    }

    public List<SceneDrawOp> picture() {
        var ops = loop.modSceneHost.recordedFrame();
        if (!loop.modSceneHost.isOpen() || loop.getCurrentGameMode() != GameMode.MOD_SCENE || ops.isEmpty()) {
            throw new AssertionError("Missing scene picture");
        }
        return ops;
    }

    @Override public void close() {
        loop.modSceneHost.cleanup();
    }
}
