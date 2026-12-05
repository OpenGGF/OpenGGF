package sonicbros.content;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * The pose a fighter strikes on the character select screen when a player confirms them: frames
 * and timings from the fighter's own Sonic 3 &amp; Knuckles animation data, stepped the way the
 * ROM's animation routines step them. A pose plays once from the confirm, then holds its last
 * frame, loops (a script the ROM only ever loops), or hands back to the select idle.
 *
 * <p>Tails has no confirm pose: his act-clear animation, {@code AniTails13}
 * (General/Sprites/Tails/Anim - Tails.asm:67), is {@code $A5} then a held {@code $A6}, a fist-up
 * hop, not the finger wag asked for. It is his results-screen victory instead ({@link #victory}).
 */
public final class SelectPose {
    /** What a pose does after its steps. */
    public enum End {
        /** Keep showing the last frame. */
        HOLD,
        /** Repeat every step. */
        LOOP,
        /** Hand back to the fighter's select idle. */
        IDLE
    }

    // Egg Robo's laser (no script; loc_91756 (sonic3k.asm:198741-198771) and loc_917B4).
    /** Ticks the new laser blinks before it fires: its timer starts at $1F and is counted down on
     *  its first tick too, so it fires on the 32nd. */
    public static final int LASER_BLINK = 0x1F;
    /** The fired laser's speed, pixels per tick: its x_vel is $800, 8.8 fixed point. */
    public static final int LASER_SPEED = 8;

    private final String source;
    private final int[] frames;
    private final int[] ticks;
    private final End end;

    private SelectPose(String source, int[] frames, int[] ticks, End end) {
        this.source = Objects.requireNonNull(source, "source");
        this.frames = frames;
        this.ticks = ticks;
        this.end = Objects.requireNonNull(end, "end");
        if (frames.length == 0 || frames.length != ticks.length) throw new IllegalArgumentException(source);
        for (int t : ticks) if (t < 1) throw new IllegalArgumentException(source + " tick " + t);
    }

    /**
     * A player animation script ({@code AniSonic}, {@code AniKnuckles}): every frame shows for the
     * script's delay + 1 ticks, the first at once, because a new animation starts with its frame
     * timer at 0 and the timer is reloaded with the delay on underflow ({@code loc_12634},
     * sonic3k.asm:24789-24833; Knuckles' routine repeats it).
     */
    public static SelectPose player(String source, int delay, int[] frames, End end) {
        int[] ticks = new int[frames.length];
        Arrays.fill(ticks, delay + 1);
        return new SelectPose(source, frames.clone(), ticks, end);
    }

    /**
     * An {@code Animate_Raw} script (sonic3k.asm:177424-177474): {@code entries} are the bytes after
     * the delay, up to the terminator. {@code Set_Raw_Animation} (sonic3k.asm:177632) and a new
     * object's cleared fields start at entry 0 with the timer at 0, so the first tick already
     * steps to entry 1; entry 0 shows only when {@code $FC} ({@code AnimateRaw_Restart}) restarts the
     * script, which is how a {@link End#LOOP} pose repeats.
     */
    public static SelectPose raw(String source, int delay, int[] entries, End end) {
        List<Integer> shown = new ArrayList<>();
        for (int i = 1; i < entries.length; i++) shown.add(entries[i]);
        if (end == End.LOOP) shown.add(entries[0]);
        int[] frames = shown.stream().mapToInt(Integer::intValue).toArray();
        int[] ticks = new int[frames.length];
        Arrays.fill(ticks, delay + 1);
        return new SelectPose(source, frames, ticks, end);
    }

    /**
     * An {@code Animate_RawMultiDelay} script (sonic3k.asm:177654-177676) of (frame, delay) pairs:
     * as with {@link #raw}, the first tick steps straight to pair 1, and each frame shows for its
     * delay + 1 ticks.
     */
    public static SelectPose multiDelay(String source, int[] pairs, End end) {
        int n = pairs.length / 2 - 1;
        int[] frames = new int[n];
        int[] ticks = new int[n];
        for (int i = 0; i < n; i++) {
            frames[i] = pairs[2 * (i + 1)];
            ticks[i] = pairs[2 * (i + 1) + 1] + 1;
        }
        return new SelectPose(source, frames, ticks, end);
    }

    /** A pose with no script, timed by the routine that drives it. */
    public static SelectPose timed(String source, int lengthTicks) {
        return new SelectPose(source, new int[] {0}, new int[] {lengthTicks}, End.IDLE);
    }

    /**
     * Sonic: his act-clear pose, {@code AniSonic13} (General/Sprites/Sonic/Anim - Sonic.asm:64),
     * which {@code Set_PlayerEndingPose} (sonic3k.asm:182073-182086) starts: $B0, $B2 held, then the
     * finger wag $B1 $B2 $B3 $B2. The ROM repeats the wag ({@code $FE 4}); here it wags once and
     * holds the raised finger.
     */
    public static SelectPose sonic() {
        return player("AniSonic13", 7,
            new int[] {0xB0, 0xB2, 0xB2, 0xB2, 0xB2, 0xB2, 0xB2, 0xB1, 0xB2, 0xB3, 0xB2}, End.HOLD);
    }

    /**
     * Knuckles: the shadow-boxing end of his wait animation, {@code AniKnuckles05}
     * (General/Sprites/Knuckles/Anim - Knuckles.asm:44-51), from its first $D7 (script frame 109
     * of 150) to its end. The script's {@code $FF} then restarts on the $56 stand, as here.
     */
    public static SelectPose knuckles() {
        return player("AniKnuckles05", 5, new int[] {
            0xD7, 0xD8, 0xD9, 0xDA, 0xDB, 0xD8, 0xD9, 0xDA, 0xDB, 0xD8, 0xD9, 0xDA, 0xDB, 0xD8, 0xD9, 0xDA,
            0xDB, 0xD8, 0xD9, 0xDA, 0xDB, 0xD8, 0xD9, 0xDA, 0xDB, 0xD8, 0xD9, 0xDA, 0xDB, 0xD8, 0xD9, 0xDA,
            0xDB, 0xDC, 0xDD, 0xDC, 0xDD, 0xDE, 0xDE, 0xD8, 0xD7}, End.IDLE);
    }

    /**
     * Robotnik: his laugh, {@code AniRaw_RobotnikHead} (sonic3k.asm:136785), the head frames 0 and 1
     * that {@code Obj_RobotnikHeadMain} (sonic3k.asm:136137-136154) runs for as long as he is
     * neither hit nor beaten. The ROM only ever loops it, so it loops while he stays chosen.
     */
    public static SelectPose robotnik() {
        return raw("AniRaw_RobotnikHead", 5, new int[] {0, 1}, End.LOOP);
    }

    /**
     * Mecha Sonic: the landing power-up before his Super form, {@code byte_7D5B6}
     * (sonic3k.asm:167462-167468), started by {@code loc_7C578} (sonic3k.asm:165821-165829): $01,
     * $02 crouched, $13 rising, then the $15 stance, held.
     */
    public static SelectPose mecha() {
        return multiDelay("byte_7D5B6",
            new int[] {0x01, 5, 0x01, 5, 0x02, 9, 0x13, 5, 0x15, 0x7F}, End.HOLD);
    }

    /**
     * Egg Robo: a laser shot. The badnik's arm spawns the laser ({@code loc_91712},
     * sonic3k.asm:198717-198735), which blinks for {@link #LASER_BLINK} ticks and then fires at
     * {@link #LASER_SPEED} pixels per tick; the view draws it until it leaves the fighter's panel.
     */
    public static SelectPose eggRobo() {
        return timed("loc_91756", LASER_BLINK + 1);
    }

    /**
     * Rhinobot: the charge before a dash, {@code Rhinobot_StartChargePrep}
     * (sonic3k.asm:182581-182595): the body stands on frame 0 while its dust,
     * {@code AniRaw_RhinobotChargeEffect} (sonic3k.asm:182783), kicks up frames 4-7 twice and is
     * deleted at the {@code $F4}. The frames here are the dust's.
     */
    public static SelectPose rhinobot() {
        return raw("AniRaw_RhinobotChargeEffect", 2,
            new int[] {4, 4, 5, 6, 7, 4, 5, 6, 7}, End.IDLE);
    }

    /**
     * Tails: his act-clear pose, {@code AniTails13} (General/Sprites/Tails/Anim - Tails.asm:67),
     * which {@code Set_PlayerEndingPose} (sonic3k.asm:182073-182086) starts: $A5, then $A6 held
     * ({@code $FE 1} steps back onto it).
     */
    public static SelectPose tailsActClear() {
        return player("AniTails13", 0xF, new int[] {0xA5, 0xA6}, End.HOLD);
    }

    /**
     * The victory pose for a fighter id when it is a script rather than the fighter's
     * {@code Poses.victory} cycle, or null. Each call builds it, so callers cache it.
     */
    public static SelectPose victory(String fighterId) {
        return fighterId.equals("tails") ? tailsActClear() : null;
    }

    /**
     * The confirm pose for a fighter id, or null when the fighter has none. Each call builds the
     * pose: a code mod keeps no static object state (the mod validator's rule), so callers cache it.
     */
    public static SelectPose of(String fighterId) {
        return switch (fighterId) {
            case "sonic" -> sonic();
            case "knuckles" -> knuckles();
            case "robotnik" -> robotnik();
            case "mecha" -> mecha();
            case "eggrobo" -> eggRobo();
            case "rhinobot" -> rhinobot();
            default -> null;
        };
    }

    public String source() {
        return source;
    }

    public End end() {
        return end;
    }

    /** The ticks the steps take, once through. */
    public int length() {
        int n = 0;
        for (int t : ticks) n += t;
        return n;
    }

    /** True once an {@link End#IDLE} pose has played through. */
    public boolean finished(long elapsed) {
        return end == End.IDLE && elapsed >= length();
    }

    /**
     * The frame showing {@code elapsed} ticks after the confirm (0 is the confirm's own tick), or -1
     * once an {@link End#IDLE} pose is over.
     */
    public int frameAt(long elapsed) {
        if (elapsed < 0) throw new IllegalArgumentException("elapsed " + elapsed);
        int length = length();
        if (elapsed >= length) {
            switch (end) {
                case HOLD: return frames[frames.length - 1];
                case IDLE: return -1;
                default: elapsed %= length;
            }
        }
        for (int i = 0; i < frames.length; i++) {
            if (elapsed < ticks[i]) return frames[i];
            elapsed -= ticks[i];
        }
        throw new IllegalStateException(source);
    }

    @Override public String toString() {
        return source + Arrays.toString(frames) + " " + end;
    }
}
