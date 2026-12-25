package starpost.realfest;

/**
 * Ice Cap's snowboarding pose for Map_SonicSnowboard, from Obj_LevelIntroICZ1's ride:
 * loc_394A0 (sonic3k.asm:76829-76845) picks the animation from the player's ground angle through
 * byte_394F2 (sonic3k.asm:76853-76854), or animation 0 in the air, and Ani_SonicSnowboard
 * (sonic3k.asm:76825-76826) steps it. Every script has duration 7 (eight frames a mapping frame);
 * byte_39482 ends $FE,1, so the airborne pose plays 6, 7, then holds 8 until he lands.
 */
final class SnowboardPose {
    private static final int FRAME_TICKS = 8;

    private SnowboardPose() {}

    static int frame(boolean air, byte angle, int airTicks) {
        if (air) return 6 + Math.min(2, airTicks / FRAME_TICKS);
        // byte_394F2: 4,5,2,1,1,1,1,1,0,1,2,0,1,2,0,4 by angle bucket ((angle + 5) & $FF) >> 4.
        int animation = switch (((angle & 0xFF) + 5 & 0xFF) >> 4) {
            case 0, 15 -> 4;
            case 1 -> 5;
            case 2, 10, 13 -> 2;
            case 8, 11, 14 -> 0;
            default -> 1;
        };
        // Anim - Sonic Snowboard.asm: byte_39482 (6, 7, hold 8), byte_39488 (9), byte_3948B ($A),
        // byte_3949A ($B), byte_3949D ($C). byte_3948E is never chosen by the angle table.
        return switch (animation) {
            case 0 -> 8;
            case 2 -> 10;
            case 4 -> 11;
            case 5 -> 12;
            default -> 9;
        };
    }
}
