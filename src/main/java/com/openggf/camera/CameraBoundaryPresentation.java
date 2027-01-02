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

    /** A runway's wrap moves the camera and everything in view together, so the picture itself has not moved. */
    public static void rebase(Camera camera, int dx) {
        Destination destination = camera.boundaryDestination;
        if (destination == null || !destination.drawn) return;
        destination.rememberDrawn(destination.drawnLeft + dx, destination.drawnCameraX + dx);
    }

    /**
     * Starts a level step: remembers where the picture was last drawn. A room that locks moves
     * the limits a wider picture is fitted to in one write, and the picture then slides to its
     * new place at the camera's pace instead of jumping there.
     */
    public static void beginStep(Camera camera, boolean eases, boolean opening) {
        Destination destination = camera.boundaryDestination;
        if (destination == null) return;
        destination.framesRoom = eases && camera.hasPresentationMargin();
        // A level, or a fight that starts inside its room, opens with the picture in place.
        if (destination.framesRoom && !opening) {
            destination.rememberDrawn(camera.getX() - camera.getPresentationInset(), camera.getX());
        } else {
            destination.forgetDrawn();
        }
    }

    static final class Destination implements RewindSnapshottable<Destination.State> {
        static final Entrance OPEN = new Entrance(false, Integer.MIN_VALUE, Integer.MIN_VALUE, false);
        private static final State NONE = new State(false, 0, 0, null, OPEN);
        /**
         * Where a hosted entrance stops the picture, and the limit the act itself had there.
         * {@code held} says the entrance wrote the camera's present limit. Any other writer ends that.
         */
        record Entrance(boolean shut, int pictureLeft, int actLeft, boolean held) { }
        /** Left edge of the picture at the end of the previous step, and the camera it belonged to. */
        record Drawn(int left, int cameraX) { }
        record State(boolean pending, int minX, int maxX, NativeViewportFraming.Arena arena, Entrance entrance,
                     boolean framesRoom, Drawn drawn) {
            State(boolean pending, int minX, int maxX, NativeViewportFraming.Arena arena, Entrance entrance) {
                this(pending, minX, maxX, arena, entrance, false, null);
            }
        }
        private State state = NONE;
        /** Fit the picture to the room a closing gate announced, not to the limits it moves on the way. */
        private boolean framesRoom;
        private boolean drawn;
        private int drawnLeft;
        private int drawnCameraX;
        void rememberDrawn(int left, int cameraX) {
            drawn = true;
            drawnLeft = left;
            drawnCameraX = cameraX;
        }
        void forgetDrawn() { drawn = false; }
        boolean fitsAnnouncedRoom() { return framesRoom && state.pending(); }
        void copyDrawn(Destination source) {
            framesRoom = source.framesRoom;
            if (source.fitsAnnouncedRoom()) {
                state = new State(true, source.state.minX(), source.state.maxX(), state.arena(), state.entrance());
            }
            drawn = source.drawn;
            drawnLeft = source.drawnLeft;
            drawnCameraX = source.drawnCameraX;
        }
        /** A step moves the picture with the camera, or by the pace of an easing limit. */
        int easedLeft(int left, int cameraX) {
            if (!drawn) return left;
            int step = Math.max(Camera.BOUNDARY_EASE_STEP, Math.abs(cameraX - drawnCameraX));
            return Math.clamp(left, drawnLeft - step, drawnLeft + step);
        }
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
        @Override public State capture() {
            return !framesRoom ? state : new State(state.pending(), state.minX(), state.maxX(), state.arena(),
                    state.entrance(), true, drawn ? new Drawn(drawnLeft, drawnCameraX) : null);
        }
        @Override public void restore(State saved) {
            forgetDrawn();
            framesRoom = saved.framesRoom();
            if (saved.drawn() != null) rememberDrawn(saved.drawn().left(), saved.drawn().cameraX());
            if (framesRoom) {
                saved = new State(saved.pending(), saved.minX(), saved.maxX(), saved.arena(), saved.entrance());
            }
            state = saved;
        }
        @Override public void resetForMissingSnapshot() {
            state = NONE;
            framesRoom = false;
            forgetDrawn();
        }
    }
}
