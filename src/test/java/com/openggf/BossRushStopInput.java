package com.openggf;

import com.openggf.game.GameServices;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.mods.run.RunHandle;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;

/** Drive only by controller input. Launch from a clear side of the
 * chosen platform. A pair covers the deck, so jump onto the nearer box.
 * Beside a single box, stand on the deck and push into the casing first. */
final class BossRushStopInput {
    private int previous;
    private boolean first = true;
    private int standstill;
    private int jumping;
    private int attack;
    private int pressing;
    private int priorX;
    private final int side;
    boolean climbed;
    int launchX;
    int maximumDip;

    BossRushStopInput() { this(0); }
    BossRushStopInput(int side) { this.side = side; }

    int seek(RunHandle.StopView view, int target) {
        int x = view.runnerX();
        int dx = first ? 0 : x - previous;
        first = false;
        previous = x;
        var room = LevelFrameRuntimeAccess.runwayStop(GameServices.level());
        if (room.onPlatform() && view.grounded()) {
            climbed = true;
            maximumDip = Math.max(maximumDip, room.monitorY(target) - view.floorY() + 72 + 16);
            jumping = 0;
            int distance = Math.abs(target - x);
            // Wait against a solid side, not just an overlap with a sprite.
            if (dx != 0 || distance < 24 || distance > 26) pressing = 0;
            else if (++pressing >= 3) {
                attack = 1;
                priorX = x;
                return INPUT_JUMP;
            }
            return target > x ? INPUT_RIGHT : INPUT_LEFT;
        }
        if (attack > 0 && !view.grounded()) {
            // Keep aiming for the same monitor on descent. Mon_SolidSides
            // also pushes a rising Roll, so clear the side before turning.
            if (++attack <= 5) return INPUT_JUMP;
            return steer(target - x, x, dx);
        }
        attack = 0;
        int centre = target < 144 ? RunHandle.StopView.LEFT_PLATFORM : RunHandle.StopView.RIGHT_PLATFORM;
        int approach = side != 0 ? side : target == centre ? (centre < 144 ? 1 : -1)
                : Integer.signum(target - centre);
        int launch = centre + approach * 52;
        int remaining = launch - x;
        if (jumping > 0) {
            if (!view.grounded()) {
                // A launch from a sloping bank carries horizontal speed
                // even from rest. Aim at the gap throughout the ascent.
                int landing = target == centre ? centre + approach * 29 : target;
                int steer = steer((jumping < 10 ? launch : landing) - x, x, dx);
                return ++jumping < 40 ? steer | INPUT_JUMP : steer;
            }
            jumping = 0;
            standstill = 0;
        }
        if (Math.abs(remaining) <= 4 && Math.abs(dx) <= 1 && view.grounded()) {
            if (++standstill >= 20) {
                priorX = launchX = x;
                jumping = 1;
                return INPUT_JUMP;
            }
            return 0;
        }
        standstill = 0;
        int speed = Math.abs(dx);
        if (speed > 1 && Math.signum(remaining) == Math.signum(dx)
                && Math.abs(remaining) <= (speed + 1) * (speed + 2)) {
            return dx > 0 ? INPUT_LEFT : INPUT_RIGHT;
        }
        return remaining > 0 ? INPUT_RIGHT : INPUT_LEFT;
    }

    private int steer(int remaining, int x, int dx) {
        int correction = remaining - 4 * (x - priorX);
        priorX = x - dx;
        return Math.abs(correction) < 2 ? 0 : correction > 0 ? INPUT_RIGHT : INPUT_LEFT;
    }
}
