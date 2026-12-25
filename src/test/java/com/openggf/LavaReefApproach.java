package com.openggf;

import com.openggf.camera.Camera;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import static com.openggf.sprites.playable.AbstractPlayableSprite.*;

/** Steer across the rising rocks. These are test inputs, never writes to movement or the camera. */
final class LavaReefApproach {
    private static final int FIRST = 0xA80;
    private static final int LAST = 0xC60;
    private int landing = FIRST;
    private boolean returning;

    int next(AbstractPlayableSprite player, Camera camera) {
        int x = player.getCentreX();
        // Ride the last platform down, then follow the autoscroll back
        // to the left. Turning around earlier drops into the lava.
        if (x >= 0xC50 && camera.getMaxX() >= 0xBBF && player.getCentreY() >= 0x3F0) returning = true;
        if (returning) return x > FIRST ? INPUT_LEFT : INPUT_RIGHT;

        int cameraX = camera.getX();
        boolean waitAtLedge = landing == FIRST && !player.getAir() && x < 0xA00 && cameraX < 0x90A;
        boolean hold = landing == 0xBC0 && cameraX < 0xAED;
        if (!player.getAir() && !hold && x >= landing - 42 && landing < LAST) landing += 0xA0;
        int dx = (waitAtLedge ? 0x990 : landing) - x;
        boolean accelerating = landing == LAST && x < 0xBCC && player.getXSpeed() < 0xC0;
        boolean leap = (!accelerating && !hold && !waitAtLedge && x > 0x9BD
                && !player.getAir() && x < 0xC40) || player.getYSpeed() < 0;
        int targetSpeed = Math.clamp(dx * 18, -900, landing == LAST ? 1040 : 810);
        return (player.getXSpeed() > targetSpeed ? INPUT_LEFT : INPUT_RIGHT) | (leap ? INPUT_JUMP : 0);
    }
}
