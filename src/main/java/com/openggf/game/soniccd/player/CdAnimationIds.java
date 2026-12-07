package com.openggf.game.soniccd.player;

import com.openggf.game.CanonicalAnimation;

/**
 * Sonic CD's Ani_Sonic IDs. Entries $00-$1C are Sonic 1's list in Sonic 1's order
 * (scddisasm src/Level/_Objects/Sonic/Data/Animations.asm:2-30), so canonical
 * animations resolve through {@link CdSonicAnimation}, CD's copy of that list; CD
 * appends its own entries after them.
 */
public final class CdAnimationIds {
    /** SonAni_GiveUp (Animations.asm:45); ObjSonic_ChkBoredom writes it. */
    public static final int GIVE_UP = 0x2B;
    /** PlayerHang2Anim (anims/player.asm:340); WWZ horizontal rotating pole ($FC). */
    public static final int HANG_POLE = 0x2C;
    /** PlayerStandRotateAnim (anims/player.asm:346); spinning disc/platform ($FC). */
    public static final int STAND_ROTATE = 0x2D;
    /** SonAni_Peelout (Animations.asm:51); the walk/run special handler selects it at $A00. */
    public static final int PEELOUT = 0x31;
    /** SonAni_Balance2 (Animations.asm:52), ObjSonic_MoveGround's .BalanceAniBackwards. */
    public static final int BALANCE_BACKWARDS = 0x32;
    /** SonAni_Run3D (Animations.asm:55), the 3D-ramp walk/run script. */
    public static final int RUN_3D = 0x35;
    /** SonAni_Roll3D (Animations.asm:56), the 3D-ramp climbing roll script. */
    public static final int ROLL_3D = 0x36;
    /** PlayerFallAwayAnim (anims/player.asm:405), falling away from a 3D ramp. */
    public static final int FALL_AWAY = 0x37;
    /** PlayerGrowAnim (anims/player.asm:411), growing back from mini form. */
    public static final int GROW = 0x38;
    /** PlayerShrinkAnim (anims/player.asm:419), shrinking to mini form. */
    public static final int SHRINK_MINI = 0x39;
    /** PlayerBoosterAnim (anims/r6/player.asm:428), WWZ launcher boost. */
    public static final int BOOSTER = 0x3A;

    private CdAnimationIds() { }

    public static int resolve(com.openggf.game.PlayableEntity player, CanonicalAnimation canonical) {
        return player instanceof com.openggf.sprites.playable.AbstractPlayableSprite sprite
                ? sprite.resolveAnimationId(canonical) : resolve(canonical);
    }

    /** Native CD animation IDs (including shared S1-order $00-$1E and CD's extended slots), or -1 if absent. */
    public static int resolveNative(CanonicalAnimation canonical) {
        if (canonical == null) return -1;
        int id = CdSonicAnimation.fromCanonical(canonical);
        if (id >= 0) return id;
        return switch (canonical) {
            case SKID -> CdSonicAnimation.SKID.id();
            case BUBBLE -> CdSonicAnimation.BUBBLE.id();
            case BLANK -> CdSonicAnimation.BLANK.id();
            case SLIDE, HURT_FALL, HURT_INTRO -> CdSonicAnimation.SLIDE.id();
            case HURT2 -> CdSonicAnimation.HURT.id();
            case BALANCE3, BALANCE4 -> BALANCE_BACKWARDS;
            case GIVE_UP -> GIVE_UP;
            case HANG_POLE -> HANG_POLE;
            case STAND_ROTATE -> STAND_ROTATE;
            case PEELOUT -> PEELOUT;
            case RUN_3D -> RUN_3D;
            case ROLL_3D -> ROLL_3D;
            case FALL_AWAY -> FALL_AWAY;
            case GROW -> GROW;
            case SHRINK_MINI -> SHRINK_MINI;
            case BOOSTER -> BOOSTER;
            default -> -1;
        };
    }

    public static int resolve(CanonicalAnimation canonical) {
        if (canonical == null) return -1;
        int id = resolveNative(canonical);
        if (id >= 0) return id;
        return switch (canonical) {
            // .CheckSpindash writes Duck then ObjSonic_StartRoll writes Roll (Main.asm:1104-1123).
            case SPINDASH -> CdSonicAnimation.ROLL.id();
            case BALANCE2 -> CdSonicAnimation.BALANCE.id();
            case HANG2, TAILS_CARRIED -> CdSonicAnimation.HANG.id();
            case BLINK, GET_UP, VICTORY, SUPER_TRANSFORM, GLIDE_LAND -> CdSonicAnimation.IDLE.id();
            case GLIDE, TAILS_SWIM, TAILS_SWIM_ASCEND, TAILS_SWIM_CARRY, TAILS_SWIM_TIRED -> CdSonicAnimation.FLOAT.id();
            case GLIDE_DROP, FLY, TAILS_FLY, TAILS_FLY_ASCEND, TAILS_FLY_CARRY,
                 TAILS_FLY_CARRY_ASCEND, TAILS_FLY_TIRED -> CdSonicAnimation.SPRING.id();
            case GLIDE_SLIDE -> CdSonicAnimation.PUSH.id();
            case HOMING_DIVE, HOMING_DIVE_FORWARD, HOMING_DIVE_FORWARD_UP,
                 HOMING_DIVE_UP, HOMING_DIVE_FORWARD_DOWN, HOMING_DIVE_DOWN -> CdSonicAnimation.ROLL.id();
            default -> CdSonicAnimation.IDLE.id();
        };
    }
}
