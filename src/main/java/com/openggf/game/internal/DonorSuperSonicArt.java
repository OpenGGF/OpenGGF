package com.openggf.game.internal;

import com.openggf.data.RomByteReader;
import com.openggf.sprites.animation.SpriteAnimationSet;

import java.util.Arrays;

/** Powered poses and four-shade palette for a borrowed Sonic sheet, independent of moves. */
public interface DonorSuperSonicArt {
    Presentation loadSuperSonicArt(RomByteReader reader);

    /** Frame indices include the fade. The end is exclusive and the timer counts through zero. */
    record Presentation(SpriteAnimationSet scripts, byte[] cycle, int endFrame, int timer) {
        private static final int FRAME_BYTES = 4 * Short.BYTES;

        public byte[] paletteFrame(int frame) {
            return frame >= 0 && frame < endFrame
                    ? Arrays.copyOfRange(cycle, frame * FRAME_BYTES, (frame + 1) * FRAME_BYTES) : null;
        }
    }
}
