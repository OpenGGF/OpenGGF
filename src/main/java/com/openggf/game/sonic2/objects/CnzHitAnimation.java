package com.openggf.game.sonic2.objects;

/**
 * Ani_obj44 (s2.asm:45168-45174) and Ani_objD8 (s2.asm:60333-60351)
 * hold hit, idle and hit for four passes each. Anim_End_FD (s2.asm:30475-30479)
 * selects the idle script but leaves the last image on screen for that pass.
 */
final class CnzHitAnimation {
    private static final int HOLD = 4;
    static final int PASSES = 3 * HOLD + 1;

    private CnzHitAnimation() {}

    static int frame(int remaining, int idle, int hit) {
        return remaining == 0 || (PASSES - remaining) / HOLD == 1 ? idle : hit;
    }
}
