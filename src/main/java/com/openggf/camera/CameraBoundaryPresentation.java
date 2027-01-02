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
        destination.state = new Destination.State(true, minX, maxX, destination.state.arena(),
                destination.state.entrance());
    }
    public static RewindSnapshottable<?> rewindAdapter(Camera camera) {
        return camera.boundaryDestination;
    }
    public static void reset(Camera camera) {
        camera.boundaryDestination.resetForMissingSnapshot();
    }

    static final class Destination implements RewindSnapshottable<Destination.State> {
        static final Entrance OPEN = new Entrance(false, Integer.MIN_VALUE, Integer.MIN_VALUE, false);
        private static final State NONE = new State(false, 0, 0, null, OPEN);
        /**
         * Where a hosted entrance stops the picture, and the limit the act itself had there.
         * {@code held} says the entrance wrote the camera's present limit. Any other writer ends that.
         */
        record Entrance(boolean shut, int pictureLeft, int actLeft, boolean held) { }
        record State(boolean pending, int minX, int maxX, NativeViewportFraming.Arena arena, Entrance entrance) { }
        private State state = NONE;
        NativeViewportFraming.Arena arena() { return state.arena(); }
        void setArena(NativeViewportFraming.Arena arena) {
            state = new State(state.pending(), state.minX(), state.maxX(), arena, state.entrance());
        }
        Entrance entrance() { return state.entrance(); }
        void setEntrance(Entrance entrance) {
            if (!state.entrance().equals(entrance)) {
                state = new State(state.pending(), state.minX(), state.maxX(), state.arena(), entrance);
            }
        }
        void releaseEntranceLimit() {
            var entrance = state.entrance();
            if (entrance.held()) {
                setEntrance(new Entrance(entrance.shut(), entrance.pictureLeft(), entrance.actLeft(), false));
            }
        }
        void clearDestination() {
            if (state.pending()) state = new State(false, 0, 0, state.arena(), state.entrance());
        }
        @Override public String key() { return "camera-boundary-presentation"; }
        @Override public State capture() { return state; }
        @Override public void restore(State state) { this.state = state; }
        @Override public void resetForMissingSnapshot() { state = NONE; }
    }
}
