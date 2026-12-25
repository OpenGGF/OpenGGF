package com.openggf.game.sonic3k.objects;

/**
 * A boss that retains the attacking player marker. Obj_SuperTailsBirds_GetDestination
 * (sonic3k.asm:35218-35236) writes Player_2's low byte even in a solo game.
 * The marker does not require a live second player.
 */
public interface FlickyAttackTarget {
    void onFlickyAttack();
}
