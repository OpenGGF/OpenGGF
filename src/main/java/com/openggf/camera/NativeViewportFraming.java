package com.openggf.camera;

/**
 * Projects a 320-pixel ROM camera window into a wider viewport without changing
 * the native boundary words consumed by player movement and event logic.
 * Origin: LRZ1 / DEZ2 arena centering, September 2026.
 */
public final class NativeViewportFraming {
    private enum Motion { FOLLOW, SNAP, SCRIPT }

    private NativeViewportFraming() { }

    /**
     * The ROM camera range covers world [minLeft, maxLeft + 320]. Its centre
     * minus the native half-width is the midpoint of the two camera origins.
     * Preserve those origins separately as player/event boundaries.
     */
    public static int centeredNativeLeft(int minLeft, int maxLeft) {
        return minLeft + (maxLeft - minLeft) / 2;
    }

    public static int inset(int viewportWidth) {
        return Math.max(0, viewportWidth - 320) / 2;
    }

    public static int visibleLeft(int nativeLeft, int viewportWidth) {
        return nativeLeft - inset(viewportWidth);
    }

    public static int nativeLeft(int visibleLeft, int viewportWidth) {
        return visibleLeft + inset(viewportWidth);
    }

    /**
     * Native camera word for the arena owners' triggers and attacks.
     * Outside a fitted room the 320px picture sits in the middle of the view.
     * Inside, the picture may travel even while the whole room stays on screen.
     */
    public static short nativeX(Camera camera) {
        Arena arena = arena(camera);
        return (short) (nativeLeft(camera.getX(), camera.getWidth()) + (arena == null ? 0 : arena.offset()));
    }

    /**
     * Copy the current origin into a moving left wall. Only an active arena
     * converts the native wall back to visible coordinates at clamp time.
     * An escape or viewport change can release it while the level event
     * continues to ratchet the wall.
     */
    public static short ratchetX(Camera camera) {
        return arena(camera) == null ? camera.getX() : nativeX(camera);
    }

    /**
     * Opt in at a boss gate, before its actual walls finish closing. The gate
     * keeps writing the original bounds. Until then only project the normal
     * directional camera clamps, so approaching a room never pulls X forward.
     */
    public static void approachArena(Camera camera, int minX, int maxX) {
        if (camera.getWidth() <= 320 || camera.boundaryDestination == null) return;
        Arena previous = arena(camera);
        if (previous != null && previous.minX() == minX && previous.maxX() == maxX) return;
        camera.boundaryDestination.setArena(new Arena(minX, maxX, previous == null ? 0 : previous.offset(), false));
    }

    /** A boss has installed both native walls in one step. */
    public static void frameArena(Camera camera) {
        approachArena(camera, camera.getMinX(), camera.getMaxX());
    }

    /** A scripted pan advances a native camera word while normal follow is frozen.
     * Stop the displayed view at a room edge and retain the remaining travel
     * for the script, exactly as in the ordinary horizontal camera step.
     */
    public static void panArena(Camera camera, int nativeX) {
        frameArena(camera);
        Arena arena = arena(camera);
        int left = visibleLeft(nativeX, camera.getWidth());
        camera.setX(arena == null ? (short) left : arena.project(camera, left, true, Motion.SCRIPT));
    }

    /**
     * Stops the player at an entrance, {@code left} being the native camera limit that puts the
     * wall there. A wide picture stops at {@code pictureLeft}, so its extra ground stays in view
     * as it does around an arena. {@link #openEntrance} gives the act's own limit back.
     *
     * @return whether the entrance had to move the camera's limit
     */
    public static boolean shutEntrance(Camera camera, int left, int pictureLeft) {
        var entrance = camera.boundaryDestination.entrance();
        int actLeft = entrance.held() ? entrance.actLeft() : camera.getMinX();
        boolean moves = camera.getMinX() < left;
        if (moves) camera.setMinX((short) left);
        camera.boundaryDestination.setEntrance(new CameraBoundaryPresentation.Destination.Entrance(
                true, pictureLeft, actLeft, moves || entrance.held()));
        return moves;
    }

    /** Gives the act its own limit back, unless the act or its arena has written one since. */
    public static void openEntrance(Camera camera) {
        var entrance = camera.boundaryDestination.entrance();
        if (!entrance.shut()) return;
        if (entrance.held()) camera.setMinX((short) entrance.actLeft());
        camera.boundaryDestination.setEntrance(CameraBoundaryPresentation.Destination.OPEN);
    }

    /**
     * The left bound a wide picture is drawn against. An entrance limit stops the camera and the
     * player, but the act behind it is still there to see, so it never adds a border of its own.
     */
    public static int pictureMinX(Camera camera) {
        int left = camera.getMinX();
        var entrance = camera.boundaryDestination.entrance();
        return entrance.held() ? Math.min(left, entrance.actLeft()) : left;
    }

    /** A fight can open inside a room whose zone holds the view. Place it before the first picture. */
    public static void openInHeldRoom(Camera camera) { camera.openInHeldRoom(); }

    public static void leaveArena(Camera camera) {
        if (camera.boundaryDestination != null && camera.boundaryDestination.arena() != null) {
            camera.boundaryDestination.setArena(null);
        }
    }

    static Arena arena(Camera camera) {
        return camera.getWidth() > 320 && camera.boundaryDestination != null
                ? camera.boundaryDestination.arena() : null;
    }

    /**
     * Offset is the distance between the scrolling native picture and the
     * centre of the displayed picture. Keep it with the rewindable camera
     * transition, including frames where the bounds change under a still player.
     */
    record Arena(int minX, int maxX, int offset, boolean entered) {
        short project(Camera camera, int nextX, boolean advance, boolean force) {
            return project(camera, nextX, advance, force ? Motion.SNAP : Motion.FOLLOW);
        }

        private short project(Camera camera, int nextX, boolean advance, Motion motion) {
            int width = camera.getWidth();
            int left = camera.getMinX();
            int right = camera.getMaxX();
            boolean inside = left >= minX && right <= maxX && left <= right;
            int nativeTravel = Math.abs(nextX - (camera.getX() + offset));
            int target = nextX;
            if ((inside || entered) && left <= right) {
                // A frozen script can install its destination walls before
                // moving the camera there. Fit the displayed view, but keep
                // the script's exact word in the offset until it arrives.
                if (motion != Motion.SCRIPT) {
                    nextX = Math.clamp(nextX, visibleLeft(left, width), visibleLeft(right, width));
                }
                int lastVisible = right + 320 - width;
                target = lastVisible <= left
                        ? visibleLeft(centeredNativeLeft(left, right), width)
                        : Math.clamp(nextX, left, lastVisible);
            } else if (motion == Motion.FOLLOW && minX == maxX) {
                // Land on an approaching fixed gate instead of passing it
                // at speed and snapping back on the next object dispatch.
                int edge = visibleLeft(minX, width);
                int previous = camera.getX() + offset;
                if (previous < edge && nextX > edge || previous > edge && nextX < edge) {
                    target = nextX = edge;
                }
            }
            // Fitting a room must not accelerate a normal run to the fast
            // scroll cap. Follow the native scroll or, for a still player,
            // ease at the same rate as a moving boundary.
            // A scripted one-pixel pan must not inherit the two-pixel
            // minimum used while easing a stationary camera.
            int speed = motion == Motion.SCRIPT && nativeTravel > 0
                    ? nativeTravel : Math.max(Camera.BOUNDARY_EASE_STEP, nativeTravel);
            int step = Math.min(camera.getFastScrollCap(), speed);
            int visible = motion == Motion.SNAP ? target
                    : Math.clamp(target, camera.getX() - step, camera.getX() + step);
            if (advance) {
                int shift = nextX - visible;
                // The two edges can move together after defeat. A moment
                // with zero offset in a narrow corridor is still a native
                // window. Dropping the inset there would move the ratchet
                // a second time, past the right wall.
                if (entered && !inside && right - left + 320 > width && shift == 0 && visible == target) {
                    leaveArena(camera);
                } else if (shift != offset || (inside && !entered)) {
                    camera.boundaryDestination.setArena(new Arena(minX, maxX, shift, entered || inside));
                }
            }
            return (short) visible;
        }
    }
}
