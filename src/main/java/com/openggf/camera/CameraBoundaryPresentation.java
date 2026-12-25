package com.openggf.camera;

import com.openggf.game.rewind.RewindSnapshottable;

/** Internal presentation view of a camera transition's destination. Gameplay still
 * consumes the current ROM bounds. Kept outside Camera's published snapshot contract. */
public final class CameraBoundaryPresentation {
    private CameraBoundaryPresentation() { }

    public static int minX(Camera camera) {
        return camera.boundaryDestination.state.pending()
                ? camera.boundaryDestination.state.minX() : camera.getMinXTarget();
    }
    public static int maxX(Camera camera) {
        return camera.boundaryDestination.state.pending()
                ? camera.boundaryDestination.state.maxX() : camera.getMaxXTarget();
    }
    /** A camera transition declares geometry, never a mask activation or visual style. */
    public static void approach(Camera camera, int minX, int maxX) {
        Destination destination = camera.boundaryDestination;
        destination.state = new Destination.State(true, minX, maxX, destination.state.arena());
    }
    public static RewindSnapshottable<?> rewindAdapter(Camera camera) {
        return camera.boundaryDestination;
    }
    public static void reset(Camera camera) {
        camera.boundaryDestination.resetForMissingSnapshot();
    }

    static final class Destination implements RewindSnapshottable<Destination.State> {
        record State(boolean pending, int minX, int maxX, NativeViewportFraming.Arena arena) { }
        private State state = new State(false, 0, 0, null);
        NativeViewportFraming.Arena arena() { return state.arena(); }
        void setArena(NativeViewportFraming.Arena arena) {
            state = new State(state.pending(), state.minX(), state.maxX(), arena);
        }
        void clearDestination() {
            if (state.pending()) state = new State(false, 0, 0, state.arena());
        }
        @Override public String key() { return "camera-boundary-presentation"; }
        @Override public State capture() { return state; }
        @Override public void restore(State state) { this.state = state; }
        @Override public void resetForMissingSnapshot() { state = new State(false, 0, 0, null); }
    }
}
