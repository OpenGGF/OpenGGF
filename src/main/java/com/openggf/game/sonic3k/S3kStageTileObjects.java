package com.openggf.game.sonic3k;

import com.openggf.game.sonic3k.constants.S3kZoneSet;

import java.util.Set;

import static com.openggf.game.sonic3k.constants.Sonic3kObjectIds.*;

/**
 * Objects whose every picture is made of the level tiles of the stage they belong to, so that a level of the
 * creator's own has nothing to draw them with. Which art an object uses is only known to its class, hence the list;
 * numbers that mean one thing in the first half of the game and another in the second are listed by half.
 */
final class S3kStageTileObjects {
    private static final Set<Integer> EITHER = Set.of(
            STILL_SPRITE, ANIMATED_STILL_SPRITE, COLLAPSING_PLATFORM, COLLAPSING_BRIDGE, FLOATING_PLATFORM, TENSION_BRIDGE,
            BREAKABLE_WALL, CORK_FLOOR, DOOR,
            AIZLRZ_ROCK, AIZ_DISAPPEARING_FLOOR, AIZ_FLIPPING_BRIDGE, AIZ_COLLAPSING_LOG_BRIDGE, AIZ_FALLING_LOG,
            AIZ_SPIKED_LOG, AIZ_DRAW_BRIDGE, AIZ_FOREGROUND_PLANT,
            HCZ_BREAKABLE_BAR, HCZ_CONVEYOR_SPIKE, HCZ_BLOCK, HCZ_SNAKE_BLOCKS, HCZ_SPINNING_COLUMN,
            MGZLBZ_SMASHING_PILLAR, MGZLBZ_SMASHING_PILLAR_ALT, MGZ_SWINGING_PLATFORM, MGZ_HEAD_TRIGGER,
            MGZ_MOVING_SPIKE_PLATFORM, MGZ_TRIGGER_PLATFORM, MGZ_SWINGING_SPIKE_BALL,
            FBZ_DEZ_PLAYER_LAUNCHER, FBZ_EXIT_HALL, FBZ_EXIT_DOOR, FBZ_EGG_PRISON, FBZ_SPRING_PLUNGER,
            ICZ_CRUSHING_COLUMN, ICZ_BREAKABLE_WALL, ICZ_FREEZER, ICZ_SNOW_PILE, ICZ_TENSION_PLATFORM, ICZ_ICE_BLOCK,
            LBZ_PLAYER_LAUNCHER, LBZ_FLAME_THROWER, LBZ_RIDE_GRAPPLE, LBZ_CUP_ELEVATOR, LBZ_CUP_ELEVATOR_POLE,
            DEZ_RETRACTING_SPRING, DEZ_HOVER_MACHINE, DEZ_BUMPER_WALL, DEZ_GRAVITY_PUZZLE);

    private static final Set<Integer> ANGEL_ISLAND_TO_LAUNCH_BASE = Set.of(
            HCZ_CGZ_FAN, HCZ_HAND_LAUNCHER, HCZ_WATER_DROP,
            MGZ_DASH_TRIGGER, MGZ_PULLEY, MGZ_TOP_PLATFORM, MGZ_TOP_LAUNCHER,
            FBZ_FLOATING_PLATFORM, FBZ_CHAIN_LINK, FBZ_SNAKE_PLATFORM, FBZ_BENT_PIPE, FBZ_ROTATING_PLATFORM,
            FBZ_DISAPPEARING_PLATFORM, FBZ_SCREW_DOOR, FBZ_PROPELLER, FBZ_PISTON, FBZ_PLATFORM_BLOCKS,
            FBZ_MISSILE_LAUNCHER, FBZ_WALL_MISSILE, FBZ_MINE, FBZ_ELEVATOR, FBZ_TRAP_SPRING, FBZ_FLAMETHROWER, FBZ_SPIDER_CRANE,
            ICZ_PATH_FOLLOW_PLATFORM, ICZ_SEGMENT_COLUMN, ICZ_SWINGING_PLATFORM, ICZ_STALAGTITE, ICZ_ICE_CUBE,
            ICZ_ICE_SPIKES, ICZ_HARMFUL_ICE);

    /** Named after the first half's objects; from Mushroom Hill on these are parts of Sandopolis, Lava Reef and Death Egg. */
    private static final Set<Integer> MUSHROOM_HILL_TO_DEATH_EGG = Set.of(
            LBZ_ROLLING_DRUM, HCZ_LARGE_FAN, HCZ_CONVEYOR_BELT, SINKING_MUD,
            CNZ_BALLOON, CNZ_CANNON, CNZ_RISING_PLATFORM, CNZ_TRAP_DOOR, CNZ_LIGHT_BULB, CNZ_HOVER_FAN, CNZ_CYLINDER,
            CNZ_VACUUM_TUBE, CNZ_GIANT_WHEEL, CNZ_SPIRAL_TUBE, CNZ_BARBER_POLE, CNZ_WIRE_CAGE);

    private S3kStageTileObjects() { }

    static boolean contains(S3kZoneSet half, int objectId) {
        return EITHER.contains(objectId)
                || (half == S3kZoneSet.SKL ? MUSHROOM_HILL_TO_DEATH_EGG : ANGEL_ISLAND_TO_LAUNCH_BASE).contains(objectId);
    }
}
