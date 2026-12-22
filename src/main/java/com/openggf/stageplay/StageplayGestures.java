package com.openggf.stageplay;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Named Live-player gestures for Stageplay's {@code GESTURE} action. Every entry selects entries of
 * one of the character's own ROM animation scripts (no frame is authored here): the expected
 * mapping frames are recorded so the runtime and the catalog test reject a sheet whose script does
 * not hold them. The cast's actor identity (game and stock character) keys the table, as the
 * {@link StageplayDocument.Actor} cast validation does.
 *
 * <p>Script sources: S3K {@code AniSonic05/0A/13} (Anim - Sonic.asm:43-64), {@code AniTails05/13}
 * (Anim - Tails.asm:49-67), {@code AniKnuckles05/13} (Anim - Knuckles.asm:44-69); S2
 * {@code SonAni_Wait} (s2.asm:38702) and {@code TailsAni_Wait} (s2.asm:41566); S1
 * {@code SonAni_Wait} (_anim/Sonic.asm:181). Knuckles' cutscene laugh and arms-crossed frames
 * belong to the separate {@code ObjSlot_CutsceneKnux} object (sonic3k.asm:134852) with its own art,
 * not the playable sheet, so they are not Live gestures. Origin: Door 21 Three Islands, 2026-12-21.
 */
public final class StageplayGestures {
    /** How the selected script entries play. */
    public enum Mode {
        /** One entry, held. */
        POSE,
        /** The entries repeat at the script's own delay. */
        LOOP,
        /** The entries play once at the script's delay, then the last one holds. */
        ONCE,
        /** The whole script runs natively, including its own end action. */
        PLAY
    }

    /**
     * A gesture: entries {@code first..last} (inclusive) of animation script {@code animation},
     * expected to hold {@code mappingFrames} in the ROM.
     */
    public record Gesture(String name, int animation, int first, int last, Mode mode,
                          List<Integer> mappingFrames, String description) {
        public Gesture {
            mappingFrames = List.copyOf(mappingFrames);
            if (last - first + 1 != mappingFrames.size()) throw new IllegalArgumentException(name);
        }
    }

    private static Gesture g(String name, int animation, int first, Mode mode, String description,
                             Integer... frames) {
        return new Gesture(name, animation, first, first + frames.length - 1, mode, List.of(frames), description);
    }

    private static final Map<String, List<Gesture>> CATALOG = Map.of(
            "s3k:sonic", List.of(
                    g("point", 5, 98, Mode.POSE, "Arm out, finger pointing ahead (Wait $D9)", 0xD9),
                    g("thumbs-up", 5, 91, Mode.POSE, "Hand raised, thumb up (Wait $AE)", 0xAE),
                    g("look-back", 5, 50, Mode.POSE, "Glance over the shoulder (Wait $BB)", 0xBB),
                    g("foot-tap", 5, 53, Mode.LOOP, "Impatient foot tap (Wait $BD/$BE)", 0xBD, 0xBD, 0xBE, 0xBE),
                    g("face-camera", 0x0A, 1, Mode.POSE, "Turned to face the viewer (Blink $C5)", 0xC5),
                    g("victory", 0x13, 0, Mode.PLAY, "Act-clear finger wag (AniSonic13)",
                            0xB0, 0xB2, 0xB2, 0xB2, 0xB2, 0xB2, 0xB2, 0xB1, 0xB2, 0xB3, 0xB2)),
            "s3k:tails", List.of(
                    g("face-camera", 5, 31, Mode.POSE, "Turned to face the viewer (Wait $B1)", 0xB1),
                    g("yawn", 5, 47, Mode.ONCE, "A yawn (Wait $B2-$B4)",
                            0xB2, 0xB3, 0xB4, 0xB3, 0xB4, 0xB3, 0xB4, 0xB3, 0xB4, 0xB3, 0xB4, 0xB2),
                    g("victory", 0x13, 0, Mode.PLAY, "Wind-up, then the held victory pose (AniTails13)", 0xA5, 0xA6)),
            "s3k:knuckles", List.of(
                    g("face-camera", 5, 104, Mode.POSE, "Turned to face the viewer (Wait $D4)", 0xD4),
                    g("foot-tap", 5, 50, Mode.LOOP, "Impatient foot tap (Wait $D2/$D3)",
                            0xD2, 0xD2, 0xD2, 0xD3, 0xD3, 0xD3),
                    g("shadowbox", 5, 110, Mode.LOOP, "Shadow-boxing jabs (Wait $D8-$DB)", 0xD8, 0xD9, 0xDA, 0xDB),
                    g("punch", 5, 142, Mode.ONCE, "Wind-up ending on the big punch (Wait $DC-$DE)",
                            0xDC, 0xDD, 0xDC, 0xDD, 0xDE, 0xDE),
                    g("victory", 0x13, 0, Mode.PLAY, "Victory pose (AniKnuckles13)", 0xB1, 0xB2, 0xB2, 0xB2, 0xB3, 0xB4)),
            "s2:sonic", List.of(
                    g("look-back", 5, 30, Mode.POSE, "Glance over the shoulder (Wait $02)", 0x02),
                    g("face-camera", 5, 31, Mode.POSE, "Turned to face the viewer (Wait $03)", 0x03),
                    g("foot-tap", 5, 36, Mode.LOOP, "Impatient foot tap (Wait $04/$05)",
                            0x04, 0x04, 0x04, 0x05, 0x05, 0x05),
                    g("lie-down", 5, 172, Mode.ONCE, "Lies down and stays there (Wait $07-$09)",
                            0x07, 0x08, 0x08, 0x08, 0x09, 0x09, 0x09)),
            "s2:tails", List.of(
                    g("face-camera", 5, 31, Mode.POSE, "Turned to face the viewer (Wait $05)", 0x05),
                    g("yawn", 5, 47, Mode.ONCE, "A yawn (Wait $06-$08)",
                            0x06, 0x07, 0x08, 0x07, 0x08, 0x07, 0x08, 0x07, 0x08, 0x07, 0x08, 0x06)),
            "s1:sonic", List.of(
                    g("face-camera", 5, 13, Mode.POSE, "Turned to face the viewer (Wait $02)", 0x02),
                    g("foot-tap", 5, 16, Mode.LOOP, "Impatient foot tap (Wait $03/$04)", 0x03, 0x04)));

    private StageplayGestures() { }

    /** The gestures a stock character supports, in catalog order (empty when it has none). */
    public static List<Gesture> forCharacter(String gameId, String character) {
        return CATALOG.getOrDefault(gameId + ":" + character, List.of());
    }

    public static Optional<Gesture> find(String gameId, String character, String name) {
        return forCharacter(gameId, character).stream().filter(g -> g.name().equals(name)).findFirst();
    }

    /**
     * Live player keys carry their presentation in the key's {@code animation}/{@code pose} pair,
     * which Posed keys use for a ROM animation and mapping frame: {@code (0, -1)} is the native
     * animation, {@link #IDLE_HOLD_ANIMATION}/{@link #IDLE_HOLD_POSE} holds the idle script on its
     * first entry (the standing frame), and a gesture's {@code (animation, first)} selects it.
     * The Wait script is animation 5 for every stock player, and no gesture starts at its entry 0.
     */
    public static final int IDLE_HOLD_ANIMATION = 5, IDLE_HOLD_POSE = 0;

    /** Whether {@code (animation, pose)} is the idle hold marker of a Live key. */
    public static boolean idleHold(int animation, int pose) {
        return animation == IDLE_HOLD_ANIMATION && pose == IDLE_HOLD_POSE;
    }

    /** The gesture a Live key's {@code (animation, pose)} marker selects, if any. */
    public static Optional<Gesture> marked(String gameId, String character, int animation, int pose) {
        return forCharacter(gameId, character).stream()
                .filter(g -> g.animation() == animation && g.first() == pose).findFirst();
    }

    /** Whether a Live key may carry {@code (animation, pose)}: native, idle hold or a gesture. */
    public static boolean liveMarker(String gameId, String character, int animation, int pose) {
        return (animation == 0 && pose == -1) || idleHold(animation, pose)
                || marked(gameId, character, animation, pose).isPresent();
    }

    /**
     * The script entry a gesture shows {@code elapsed} 60 Hz ticks after it starts, for a script
     * whose entries last {@code duration} ticks ({@code delay + 1}). PLAY gestures leave entry
     * selection to the native animator and return -1.
     */
    public static int entryAt(Gesture gesture, int elapsed, int duration) {
        int count = gesture.last() - gesture.first() + 1;
        int step = Math.max(0, elapsed) / Math.max(1, duration);
        return switch (gesture.mode()) {
            case POSE -> gesture.first();
            case LOOP -> gesture.first() + step % count;
            case ONCE -> gesture.first() + Math.min(step, count - 1);
            case PLAY -> -1;
        };
    }
}
