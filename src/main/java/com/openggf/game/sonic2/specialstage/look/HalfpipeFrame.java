package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite;

import java.util.List;

/**
 * Everything a look may draw for one displayed picture. Positions are already smoothed between
 * the stage's updates; nothing here can be written back to the stage.
 *
 * <p>The stage itself updates about 39 times a second, because the original dropped a third of
 * its frames, and the ROM's track picture changes under 8 times a second. The fields below move
 * on every displayed frame instead.</p>
 *
 * <p>Draw from this frame alone. If the same moment is shown twice (a replay, a rewind, a pause)
 * it must look the same, so derive effects from {@link #time} and from ages, never from a
 * counter or a random number kept inside the look.</p>
 */
public final class HalfpipeFrame extends LookFrame {
    /** 0 to 6. */
    public int stage;
    public HalfpipeTrack track;
    /** The camera's place along the track, in pictures. */
    public double s;
    /** Pictures per second, smoothed: about 7.8 at full speed, 0 when the stage has stopped. */
    public double speed;
    /** How many pictures ahead of the camera the runners are here: about 1.8, but 1.5 on straights. */
    public double playerAhead;
    public final HalfpipeCamera camera = new HalfpipeCamera();

    /** Drawing order: the first is furthest back. */
    public List<Player> players = List.of();
    public List<Item> items = List.of();
    /** Rings knocked out of a player. They live on the screen, not on the track. */
    public List<LookSprite> spilledRings = List.of();
    /** HUD, banner, messages, checkpoint rainbow and hand, furthest back first. */
    public List<LookSprite> overlay = List.of();
    /** The ROM's picture of the rings round an arch's balls, for a checkpoint in {@link #events}. */
    public LookImage archRing;
    /** What happened in the last three seconds, newest last. */
    public List<Event> events = List.of();

    public int sonicRings, tailsRings, rings;
    /** What the plates over the counters say, in capitals. */
    public String sonicName = "", tailsName = "";
    /** Rings still needed. Only shown to the player when {@link #ringsToGoShown}. */
    public int ringsToGo;
    public boolean ringsToGoShown;

    // Entries of the palette below. Each stage has its own pipe and stripe colours.
    /** The pipe's three painted shades, nearest first. */
    public static final int[] PIPE = {49, 51, 54};
    /** The three shades of the stripes, hoops, rim and arch balls, nearest or lightest first. */
    public static final int[] STRIPE = {50, 52, 53};
    /** Arrows and rails. */
    public static final int YELLOW = 55;
    /** The rings' lightest shade: gold, but for a checkpoint, where the ROM flashes it (PalCycle_SS, s2.asm:6862-6886). */
    public static final int RINGS = 59;

    /** The ROM's starfield scroll in H32 pixels. */
    public float skyScrollX, skyScrollY;

    HalfpipeFrame() { }

    /** Sonic and Tails, or whoever plays them. */
    public static final class Player {
        /** SONIC is the first slot and TAILS the second, whichever characters fill them. */
        public LookSprite.Role role;
        /** Hidden on alternate updates while recovering from a hit. */
        public boolean visible;
        /** The body, flips applied. Null before the character appears. */
        public LookImage body;
        /** Tails' separate tails, or null. The ROM draws them in front of the body, at the same place. */
        public LookImage tails;
        public int bodyPicture;
        /** Where the ROM puts the sprite on its 256×224 screen this update. */
        public float nativeX, nativeY;
        /** Around the pipe, 0 at the bottom, +90 at the right rim. */
        public double degrees;
        /** 1 while running on the pipe, towards 0 as a jump nears the pipe's centre line. */
        public double reach;
        public boolean jumping, hurt, invulnerable;
        /** Pictures ahead of the camera. */
        public double ahead;
        /** The middle of the body, in the world. */
        public final double[] world = new double[3];
        /** The spot on the pipe straight below the feet, in the world, and where that is on the track. */
        public final double[] ground = new double[3];
        public double groundS, groundDegrees;
        /** The body's middle in 224-high screen pixels: x from the middle of the screen, y from the top. */
        public float screenX, screenY;
        /** The ROM's own shadow and where it goes on the screen, for looks that do not cast theirs. May be null. */
        public LookImage shadow;
        public float shadowX, shadowY;
    }

    public enum ItemKind { RING, BOMB, EMERALD }

    public static final class Item {
        /** Same value while the item lives. */
        public long id;
        public ItemKind kind;
        /** Fixed place on the track, in pictures. The emerald moves with the camera once it is won. */
        public double s;
        /** Pictures ahead of the camera; a runner is {@link #playerAhead} ahead. */
        public double ahead;
        public double degrees;
        /** 0 while waiting on the track, then seconds since it was taken, exploded or won. */
        public double age;
        /** True once a player has touched it: a ring sparkles, a bomb explodes, the emerald is won. */
        public boolean touched;
        /** The ROM's sprite this update, or null when the ROM hides it. */
        public LookSprite sprite;
        /** The ROM's own shadow, which it centres {@link HalfpipeTrack#SHADOW_RADIUS} out, or null. */
        public LookImage shadow;
        /**
         * Its middle, in the world. It floats at {@link HalfpipeTrack#ITEM_RADIUS}, and its shadow falls
         * on the pipe at the same {@link #degrees}. Real objects match the ROM's sprites when a ring's
         * radius is about 0.085 and a bomb's about 0.1.
         */
        public final double[] world = new double[3];
    }

    public enum EventKind { RING, BOMB, JUMP, LAND, HURT, CHECKPOINT, EMERALD }

    /** Something that happened, for bursts, flashes and trails. */
    public static final class Event {
        public EventKind kind;
        /** Same value for the same event on every frame, so it can seed its own pattern. */
        public long id;
        /** Seconds since it happened. */
        public double age;
        /** Where it happened. A CHECKPOINT has the hoop whose arch gets its rings, and zeros for the rest. */
        public double s, degrees;
        public final double[] world = new double[3];
        /** Which player, or null. */
        public LookSprite.Role player;
    }
}
