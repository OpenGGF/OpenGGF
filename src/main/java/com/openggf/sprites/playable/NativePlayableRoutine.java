package com.openggf.sprites.playable;

/** Native S3K player primary-routine contract used by object/event gates. */
public enum NativePlayableRoutine {
    INIT(0x00), CONTROL(0x02), HURT(0x04), DEAD(0x06), RESTART(0x08),
    /** loc_12590: waits for H/V_scroll_amount to settle, then routine 2 (sonic3k.asm:24720-24729). */
    WAIT_FOR_SCROLL(0x0A),
    /** AirCountdown_ReduceAir writes $C; loc_125AC/loc_15810 run the drowned fall (sonic3k.asm:33539-33567). */
    DROWN(0x0C),
    /** DebugMode bypasses the native primary-routine dispatcher entirely. */
    BYPASSED_BY_DEBUG_MODE(-1);

    private final int byteValue;
    NativePlayableRoutine(int byteValue) { this.byteValue = byteValue; }
    public int byteValue() { return byteValue; }

    /** Resolves the semantic equivalent of S3K's primary {@code routine(a0)} byte. */
    public static NativePlayableRoutine resolve(AbstractPlayableSprite player) {
        if (player.isDebugMode()) return BYPASSED_BY_DEBUG_MODE;
        // loc_1857C replaces the drown routine with 6, so death wins once set.
        if (player.getDead()) return DEAD;
        if (player.isDrowningPreDeath()) return DROWN;
        if (player.isHurt()) return HURT;
        return CONTROL;
    }

    /**
     * Reads the unsigned {@code Player_1+routine >= 6} gate used by
     * {@code HCZ2_WallMove} and {@code ShakeScreen_Setup}
     * (sonic3k.asm:106180-106182,104234-104238) and S2's
     * {@code RunObjects} (s2.asm:29805-29822). Unlike {@link #resolve}, this
     * reads stored primary state: a debug dispatcher bypass supplies no byte,
     * and creator-overridable getters cannot replace the engine-owned state.
     * The caller supplies the already resolved primary player.
     */
    public static boolean isAtOrBeyondDeathForNativeRead(AbstractPlayableSprite player) {
        return deathGateByte(player) >= DEAD.byteValue;
    }

    /** Process_Sprites (sonic3k.asm:36005-36014) exempts the dedicated drown routine. */
    public static boolean usesDeathDisplayForNativeRead(AbstractPlayableSprite player) {
        int routine = deathGateByte(player);
        return routine != DROWN.byteValue && routine >= DEAD.byteValue;
    }

    private static int deathGateByte(AbstractPlayableSprite player) {
        // Only the threshold and the dedicated drowning routine matter. Read
        // the engine-owned fields even if a creator overrides their getters.
        Integer override = player.objectRoutineOverride;
        if (override != null) {
            return override & 0xFF;
        }
        if (player.dead) {
            return DEAD.byteValue;
        }
        var rules = player.gameRules;
        return player.drowningDeath && player.drownPreDeathTimer > 0
                && rules != null && rules.drowningBubble() != null
                && rules.drowningBubble().drownInstallsDedicatedPlayerRoutine()
                ? DROWN.byteValue : CONTROL.byteValue;
    }
}
