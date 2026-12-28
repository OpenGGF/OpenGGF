package com.openggf.control;

@com.openggf.game.ModApi
public record InputBindings(
        int p1Up,
        int p1Down,
        int p1Left,
        int p1Right,
        int p1A,
        int p1B,
        int p1C,
        int p1X,
        int p1Y,
        int p1Z,
        int p1Start,
        int p2Up,
        int p2Down,
        int p2Left,
        int p2Right,
        int p2A,
        int p2B,
        int p2C,
        int p2X,
        int p2Y,
        int p2Z,
        int p2Start,
        boolean controllerEnabled,
        double controllerDeadzone,
        String controllerPlayer1,
        String controllerPlayer2,
        int debugModeKey,
        int rewindKey,
        int frameStepKey) {

    /** Three-button bindings from older mods leave the extra keyboard actions unbound. */
    public InputBindings(int p1Up, int p1Down, int p1Left, int p1Right, int p1A, int p1B, int p1C, int p1Start,
                         int p2Up, int p2Down, int p2Left, int p2Right, int p2A, int p2B, int p2C, int p2Start,
                         boolean controllerEnabled, double controllerDeadzone, String controllerPlayer1,
                         String controllerPlayer2, int debugModeKey, int rewindKey, int frameStepKey) {
        this(p1Up, p1Down, p1Left, p1Right, p1A, p1B, p1C, -1, -1, -1, p1Start,
                p2Up, p2Down, p2Left, p2Right, p2A, p2B, p2C, -1, -1, -1, p2Start,
                controllerEnabled, controllerDeadzone, controllerPlayer1, controllerPlayer2,
                debugModeKey, rewindKey, frameStepKey);
    }

    public InputBindings {
        controllerDeadzone = clampDeadzone(controllerDeadzone);
    }

    public static double clampDeadzone(double value) {
        if (Double.isNaN(value)) {
            return 0.35;
        }
        return Math.max(0.0, Math.min(0.95, value));
    }
}
