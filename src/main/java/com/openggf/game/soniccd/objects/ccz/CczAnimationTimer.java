package com.openggf.game.soniccd.objects.ccz;

/**
 * The read side of {@code aniArtTimers}, the byte {@code UpdateAnimTiles} counts down from 10 in the Collision Chaos
 * stages with animated terrain tiles (Animated Tiles Update (Act 2).asm:48-85). The drum platform only moves on frames
 * where it is zero (Drum Platform/Main.asm:122-123, 149-150, 177-178). The stage's animated-pattern manager implements this
 * interface. The byte is 0 in stages whose
 * {@code UpdateAnimTiles} is the one-instruction stub ((Act 1 Present).asm:17-18).
 */
public interface CczAnimationTimer {
    /** {@code aniArtTimers}. */
    int aniArtTimer();
}
