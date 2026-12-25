package sitarhero.stage;

import com.openggf.mods.scene.*;
import sitarhero.model.Role;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Cosmetic regression checks, compiled with the external example just like RhythmChecks. */
public final class PerformerChecks {
    public static void main(String[] args) {
        nativePixelsPartitionExactly(); compositeMasksLeaveBackingLayersIntact(); pivotsAndRotationKeepNativePalette();
        hitsHaveFiniteEnvelopes(); drumsAndChordsRemainIndependent(); pauseAndClockResetCancelHits();
        drawRequiresActualHitsAndPlacesHandsAfterProps(); feetRestOnTheLowestNativePixel(); kickPedalRestsOnTheFloorRow();
        synthKeysReadAsAnOctave(); shipSynthIsMountedAndStandingSynthHasLegs(); robotnikSitsInsideTheDome();
        hoveringHarpStaysInsideItsArea(); hoveringPortraitSinksUnderItsCaption();
        System.out.println("14 external performer checks passed");
    }

    private static void compositeMasksLeaveBackingLayersIntact() {
        int[] glass = new int[40 * 32]; Arrays.fill(glass, 0xFF88CCEE);
        // S2 Robotnik's glove is cut from its second bank, which overlaps the first.
        int[] glove = new int[40 * 16];
        for (int y = 11; y < 13; y++) for (int x = 17; x < 19; x++) glove[y * 40 + x] = 0xFFAA2211;
        var sources = List.of(new PerformerCutout.Positioned(new SceneSprite(new SceneImage(40, 32, glass), 20, 16), 0, 0),
                new PerformerCutout.Positioned(new SceneSprite(new SceneImage(40, 16, glove), 20, 8), 0, -8));
        var rig = PerformerRig.of(sources, "robotnik", "s2");
        yes(rig.pixels.limbs().getFirst().nativePart.image().width() == 2, "the glove is cut out");
        for (int pixel : rig.pixels.body().image().pixels()) eq(0xFF88CCEE, pixel);
        for (var limb : rig.pixels.limbs()) for (int pixel : limb.nativePart.image().pixels())
            yes(pixel == 0 || pixel == 0xFFAA2211, "glass cannot be transplanted into an arm");
    }

    private static void nativePixelsPartitionExactly() {
        int[] pixels = new int[40 * 48];
        for (int y = 0; y < 48; y++) for (int x = 0; x < 40; x++)
            pixels[y * 40 + x] = (x + y) % 3 == 0 ? 0 : 0xFF000000 | (y * 40 + x);
        var source = new SceneSprite(new SceneImage(40, 48, pixels), 20, 24);
        for (String who : List.of("sonic", "tails", "knuckles", "silver-sonic", "mecha-sonic", "egg-robo", "robotnik")) {
            var rig = PerformerRig.of(source, who, "s3k");
            var pieces = new ArrayList<PerformerCutout.Positioned>();
            pieces.add(new PerformerCutout.Positioned(rig.pixels.body(), 0, 0));
            for (var limb : rig.pixels.limbs()) pieces.add(new PerformerCutout.Positioned(limb.nativePart, limb.x, limb.y));
            var restored = PerformerCutout.compose(pieces);
            yes(Arrays.equals(pixels, restored.image().pixels()), who + " must preserve every untransformed native pixel");
            eq(source.originX(), restored.originX()); eq(source.originY(), restored.originY());
            // Above all arm masks: eyes, muzzle, ears/spines survive intact.
            for (int x = 0; x < 40; x++) eq(source.image().pixel(x, 0), rig.pixels.body().image().pixel(x, 0));
        }
    }

    private static void pivotsAndRotationKeepNativePalette() {
        var source = new SceneSprite(new SceneImage(5, 5, new int[] {
                0,0,0,0,0, 0,0,0xFF112233,0,0, 0,0,0xFF445566,0xFF778899,0,
                0,0,0xFFAABBCC,0,0, 0,0,0,0,0}), 2, 2);
        var split = PerformerCutout.split(source, new PerformerCutout.Mask(0, 0, -1,-1, 2,-1, 2,2, -1,2));
        var limb = split.limbs().getFirst();
        eq(0, limb.x); eq(0, limb.y);
        yes(limb.turn(0) == limb.nativePart, "zero turn must retain exact pixels");
        for (int step = -9; step <= 9; step++) {
            yes(limb.turn(step) == limb.turn(step), "rotation must be cached");
            for (int pixel : limb.turn(step).image().pixels())
                yes(pixel == 0 || Arrays.stream(source.image().pixels()).anyMatch(value -> value == pixel), "no painted/interpolated limb pixels");
        }
    }

    private static void hitsHaveFiniteEnvelopes() {
        var motion = new PerformerMotion();
        for (long tick = 0; tick < 300; tick++) eq(0, motion.stroke(Role.SITAR, 31, tick));
        motion.notePlayed(Role.SITAR, 4, 300);
        yes(motion.stroke(Role.SITAR, 31, 300) < 0, "prepare on hit");
        yes(motion.stroke(Role.SITAR, 31, 302) > 0, "contact follows hit");
        yes(motion.stroke(Role.SITAR, 31, 305) < 0, "rebound follows contact");
        eq(0, motion.stroke(Role.SITAR, 31, 320));
        eq(18, motion.age(Role.SITAR, 31, 320)); // sustain is not another note-on
    }

    private static void drumsAndChordsRemainIndependent() {
        var motion = new PerformerMotion();
        motion.notePlayed(Role.BONGOS, 1, 100);
        yes(motion.stroke(Role.BONGOS, 5, 102) != 0, "left pad attacks");
        eq(0, motion.stroke(Role.BONGOS, 10, 102)); eq(0, motion.stroke(Role.BONGOS, 16, 102));
        motion.notePlayed(Role.BONGOS, 18, 103);
        eq(1, motion.age(Role.BONGOS, 10, 104)); eq(1, motion.age(Role.BONGOS, 16, 104));
        eq(4, motion.age(Role.BONGOS, 5, 104)); eq(18, motion.age(Role.SYNTH, 31, 104));
        motion.notePlayed(Role.SYNTH, 5, 105);
        eq(0, motion.age(Role.SYNTH, 1, 105)); eq(0, motion.age(Role.SYNTH, 4, 105));
        eq(18, motion.age(Role.SYNTH, 2, 105));
        try { motion.notePlayed(Role.HARP, 32, 105); throw new AssertionError("sixth lane accepted"); }
        catch (IllegalArgumentException expected) { }
    }

    private static void pauseAndClockResetCancelHits() {
        var motion = new PerformerMotion();
        motion.notePlayed(Role.HARP, 2, 100);
        motion.beginDraw(101, false); eq(0, motion.stroke(Role.HARP, 31, 101));
        motion.beginDraw(102, true); eq(0, motion.stroke(Role.HARP, 31, 102));
        motion.notePlayed(Role.HARP, 2, 103); motion.beginDraw(0, true);
        eq(18, motion.age(Role.HARP, 31, 0));
        motion.notePlayed(Role.SITAR, 1, 1); motion.beginDraw(1, true); motion.beginDraw(1, true);
        eq(0, motion.age(Role.SITAR, 1, 1));
    }

    private static void drawRequiresActualHitsAndPlacesHandsAfterProps() {
        int[] pixels = new int[32 * 40]; Arrays.fill(pixels, 0xFF334477);
        var set = new SceneSpriteSet() {
            public int frameCount() { return 1; }
            public SceneSprite frame(int frame) { return new SceneSprite(new SceneImage(32, 40, pixels), 16, 20); }
            public int[] animationFrames(int id) { return new int[] {0}; }
            public int animationDelay(int id) { return 8; }
        };
        var rom = (SceneRomArt) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "gameId" -> "s3k";
                    case "character" -> set;
                    default -> null;
                });
        var actor = new PerformerArt(rom, "sonic");
        List<String> ops = new ArrayList<>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> { ops.add(method.getName()); return null; });
        actor.draw(canvas, 50, 50, 40, Role.SYNTH, true);
        var idle = List.copyOf(ops);
        yes(idle.indexOf("draw") < idle.indexOf("fill"), "body before instrument");
        yes(idle.lastIndexOf("draw") > idle.lastIndexOf("fill"), "native hands before any effect, after prop");
        ops.clear(); actor.notePlayed(Role.SYNTH, 5, 40); actor.draw(canvas, 50, 50, 42, Role.SYNTH, true);
        yes(ops.size() > idle.size(), "actual note creates transient key/ring effects");
        ops.clear(); actor.draw(canvas, 50, 50, 43, Role.SYNTH, false);
        yes(ops.equals(idle), "paused performer retains prop without note effects");
        ops.clear(); actor.draw(canvas, 50, 50, 60, Role.SYNTH, true);
        yes(ops.equals(idle), "resume/sustain does not pretend to play");
    }

    /** A stage stands performers by footOffset, so it must match the drawn native pixels exactly. */
    private static void feetRestOnTheLowestNativePixel() {
        int[] pixels = new int[32 * 40];
        for (int y = 0; y < 31; y++) for (int x = 8; x < 24; x++) pixels[y * 32 + x] = 0xFF334477;
        var set = new SceneSpriteSet() {
            public int frameCount() { return 1; }
            public SceneSprite frame(int frame) { return new SceneSprite(new SceneImage(32, 40, pixels), 16, 20); }
            public int[] animationFrames(int id) { return new int[] {0}; }
            public int animationDelay(int id) { return 8; }
        };
        var rom = (SceneRomArt) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "gameId" -> "s3k";
                    case "character" -> set;
                    default -> null;
                });
        var actor = new PerformerArt(rom, "sonic");
        eq(10, actor.footOffset()); // rows 0..30 opaque, origin row 20
        yes(!actor.hovers(), "Sonic stands");
        List<Integer> bodyBottoms = new ArrayList<>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("draw") && values[0] instanceof SceneSprite sprite && bodyBottoms.isEmpty())
                        bodyBottoms.add(Math.round((Float) values[2]) - sprite.originY() + 30);
                    return null;
                });
        for (Role role : Role.values()) for (long tick : new long[] {0, 30, 119}) {
            bodyBottoms.clear(); actor.draw(canvas, 60, 100 - actor.footOffset(), tick, role, false);
            eq(100, bodyBottoms.getFirst()); // idle breathing never lifts planted feet
        }
    }

    /** The bongos' kick pedal stands on the performer's floor row, never floating below it. */
    private static void kickPedalRestsOnTheFloorRow() {
        var actor = new PerformerArt(blockRom(), "sonic");
        List<int[]> pedals = new ArrayList<>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("fill") && (int) values[4] == 0xFF555575)
                        pedals.add(new int[] {(int) values[1], (int) values[3]});
                    return null;
                });
        actor.draw(canvas, 60, 100 - actor.footOffset(), 0, Role.BONGOS, false);
        eq(1, pedals.size());
        eq(100, pedals.getFirst()[0] + pedals.getFirst()[1] - 1); // its bottom row is the feet's row
    }

    /**
     * Seen from behind the player, the octave runs high to low from our left: black keys straddle
     * the partings of the mirrored B-A-G-F / E-D-C groups, flush with the white keys' bottom and shorter.
     */
    private static void synthKeysReadAsAnOctave() {
        var actor = new PerformerArt(blockRom(), "sonic");
        List<int[]> white = new ArrayList<>(), black = new ArrayList<>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (!method.getName().equals("fill")) return null;
                    int[] r = {(int) values[0], (int) values[1], (int) values[2], (int) values[3]};
                    if ((int) values[4] == 0xFFFFF4DB) white.add(r);
                    if ((int) values[4] == 0xFF141C32) black.add(r);
                    return null;
                });
        actor.draw(canvas, 60, 100 - actor.footOffset(), 0, Role.SYNTH, false);
        eq(8, white.size()); eq(5, black.size());
        int[] expectedGaps = {2, 3, 4, 6, 7};
        for (int k = 0; k < black.size(); k++) {
            int[] b = black.get(k), left = white.get(expectedGaps[k] - 1), right = white.get(expectedGaps[k]);
            yes(b[0] > left[0] && b[0] < left[0] + left[2], "black key starts inside the white key to its left");
            yes(b[0] + b[2] > right[0] && b[0] + b[2] <= right[0] + right[2], "black key ends inside the white key to its right");
            eq(left[1] + left[3], b[1] + b[3]); // flush with the white keys' bottom: no notch below them
            yes(b[3] < left[3] && b[1] > left[1], "white keys show above the black keys");
        }
        for (int i = 1; i < white.size(); i++) yes(white.get(i)[0] > white.get(i - 1)[0] + white.get(i - 1)[2] - 1, "white keys are parted");
    }

    /**
     * Robotnik's S3K synth sits on the rim of his hovering Eggmobile, braced by two short inward
     * struts ending on the hull, which bob with the ship; a performer standing on the floor keeps the two floor legs.
     */
    private static void shipSynthIsMountedAndStandingSynthHasLegs() {
        // A hull narrower than the synth case: 40 wide, rows -20..75 from the native origin.
        int[] hull = new int[40 * 96]; Arrays.fill(hull, 0xFF202020);
        var ship = new SceneSpriteSet() {
            public int frameCount() { return 8; }
            public SceneSprite frame(int frame) { return new SceneSprite(new SceneImage(40, 96, hull), 20, 20); }
            public int[] animationFrames(int id) { return new int[] {0}; }
            public int animationDelay(int id) { return 8; }
        };
        var shipRom = (SceneRomArt) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "gameId" -> "s3k";
                    case "sprites" -> ship;
                    case "palette" -> new int[(int) values[1]];
                    default -> null;
                });
        var robotnik = new PerformerArt(shipRom, "robotnik");
        yes(robotnik.inShip() && !new PerformerArt(blockRom(), "sonic").inShip(), "only the Eggmobile carries its synth");
        List<int[]> struts = new ArrayList<>(), joints = new ArrayList<>(), legs = new ArrayList<>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (!method.getName().equals("fill")) return null;
                    int[] r = {(int) values[0], (int) values[1], (int) values[2], (int) values[3]};
                    int colour = (int) values[4];
                    if (colour == PerformerArt.MOUNT_GREY && r[3] == 15) legs.add(r);
                    else if (colour == PerformerArt.MOUNT_GREY) struts.add(r);
                    if (colour == PerformerArt.JOINT_GREY) joints.add(r);
                    return null;
                });
        robotnik.draw(canvas, 100, 100, 60, Role.SYNTH, false);
        eq(0, legs.size()); eq(4, joints.size()); eq(2 * PerformerArt.STRUT_ROWS, struts.size());
        // Each strut runs inward as it falls: the left one rightwards, the right one leftwards.
        int[] leftTop = struts.get(0), leftFoot = struts.get(PerformerArt.STRUT_ROWS - 1);
        int[] rightTop = struts.get(PerformerArt.STRUT_ROWS), rightFoot = struts.getLast();
        yes(leftFoot[0] > leftTop[0] && leftFoot[1] > leftTop[1], "left strut angles inward");
        yes(rightFoot[0] < rightTop[0] && rightFoot[1] > rightTop[1], "right strut angles inward");
        // The feet's joints sit on the hull's edge, one row under each strut's last row.
        eq(leftFoot[1] + 1, joints.get(1)[1]); eq(rightFoot[1] + 1, joints.get(3)[1]);
        // The mount moves with the ship's bob.
        int rested = struts.getFirst()[1];
        struts.clear(); joints.clear();
        robotnik.draw(canvas, 100, 100, 0, Role.SYNTH, false);
        eq(rested - 1, struts.getFirst()[1]);
        struts.clear(); joints.clear(); legs.clear();
        new PerformerArt(blockRom(), "sonic").draw(canvas, 100, 100, 0, Role.SYNTH, false);
        eq(2, legs.size()); eq(0, joints.size()); eq(0, struts.size());
    }

    /**
     * Child1_MakeRoboHead seats S3K Robotnik at (0,-$1C) from his ship and the ship draws in front:
     * the hull covers him where they overlap. He has no cut-out arms (the flared shapes are his
     * moustache); two native gloves rest on the prop, and his drums have no floor pedal.
     */
    private static void robotnikSitsInsideTheDome() {
        int seat = 0xFF00AA00, hullColour = 0xFF202020;
        // The ship: opaque from 22 rows above its origin down; the dome above is clear glass.
        int[] hull = new int[40 * 60];
        for (int y = 18; y < 60; y++) for (int x = 0; x < 40; x++) hull[y * 40 + x] = hullColour;
        int[] pilot = new int[8 * 16]; Arrays.fill(pilot, seat);
        var frames = new SceneSpriteSet() {
            public int frameCount() { return 8; }
            public SceneSprite frame(int frame) {
                return frame == 5 ? new SceneSprite(new SceneImage(40, 60, hull), 20, 40)
                        : new SceneSprite(new SceneImage(8, 16, pilot), 4, 8);
            }
            public int[] animationFrames(int id) { return new int[] {0}; }
            public int animationDelay(int id) { return 8; }
        };
        var rom = (SceneRomArt) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "gameId" -> "s3k";
                    case "sprites" -> frames;
                    case "palette" -> new int[(int) values[1]];
                    default -> null;
                });
        var robotnik = new PerformerArt(rom, "robotnik");
        List<SceneSprite> draws = new ArrayList<>();
        List<Integer> fillColours = new ArrayList<>(), order = new ArrayList<>(); // order: 0 = draw, else fill colour
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("draw")) { draws.add((SceneSprite) values[0]); order.add(0); }
                    if (method.getName().equals("fill")) { fillColours.add((int) values[4]); order.add((int) values[4]); }
                    return null;
                });
        robotnik.draw(canvas, 100, 100, 60, Role.SYNTH, false);
        var body = draws.getFirst();
        int seatRow = PerformerArt.SHIP_Y + PerformerArt.SEAT_DY; // the pilot frame's origin row
        eq(-0x1C, PerformerArt.SEAT_DY);
        eq(seat, pixel(body, 0, seatRow - 8)); eq(0, pixel(body, 0, seatRow - 9)); // his top row
        eq(seat, pixel(body, 0, seatRow + 3)); // inside the dome, above the rim
        eq(hullColour, pixel(body, 0, PerformerArt.SHIP_Y - 22)); // the rim covers his chest
        eq(hullColour, pixel(body, 0, seatRow + 7)); // and his lowest row
        eq(3, draws.size()); // body and two gloves; no moustache is cut out and swung
        yes(order.indexOf(0xFFFFF4DB) < order.lastIndexOf(0), "gloves rest on the keys, drawn after them");
        draws.clear(); fillColours.clear();
        robotnik.draw(canvas, 100, 100, 60, Role.BONGOS, false);
        yes(!fillColours.contains(0xFF555575), "a hovering ship has no kick pedal");
        fillColours.clear();
        new PerformerArt(blockRom(), "sonic").draw(canvas, 100, 100, 60, Role.BONGOS, false);
        yes(fillColours.contains(0xFF555575), "a standing drummer keeps the kick pedal");
    }

    /**
     * The Eggmobile's harp stands right of the ship, so in a narrow area (a split-screen half, the
     * title band's last place) the ship and harp move left together until everything drawn ends
     * EDGE_SPARE columns inside the area, and no further; standing performers never move.
     */
    private static void hoveringHarpStaysInsideItsArea() {
        int[] hull = new int[54 * 60]; Arrays.fill(hull, 0xFF202020);
        var frames = new SceneSpriteSet() {
            public int frameCount() { return 8; }
            public SceneSprite frame(int frame) { return new SceneSprite(new SceneImage(54, 60, hull), 26, 40); }
            public int[] animationFrames(int id) { return new int[] {0}; }
            public int animationDelay(int id) { return 8; }
        };
        var rom = (SceneRomArt) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "gameId" -> "s3k";
                    case "sprites" -> frames;
                    case "palette" -> new int[(int) values[1]];
                    default -> null;
                });
        var robotnik = new PerformerArt(rom, "robotnik");
        int edge = 240, last = edge - 1 - PerformerArt.EDGE_SPARE;
        int[] right = {Integer.MIN_VALUE};
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("fill")) right[0] = Math.max(right[0], (int) values[0] + (int) values[2] - 1);
                    if (method.getName().equals("draw") && values[0] instanceof SceneSprite sprite)
                        right[0] = Math.max(right[0], Math.round((Float) values[1]) - sprite.originX() + sprite.width() - 1);
                    return null;
                });
        for (Role role : Role.values()) {
            int x = robotnik.fitLeftOf(edge - 30, edge, role);
            for (long tick : new long[] {0, 60}) {
                robotnik.notePlayed(role, 31, tick);
                for (long age = 0; age < 20; age++) {
                    right[0] = Integer.MIN_VALUE;
                    robotnik.draw(canvas, x, 100, tick + age, role, true);
                    yes(right[0] <= last, role + " stays inside the area with its spare columns");
                    eq(x + robotnik.rightExtent(role), Math.max(right[0], x + robotnik.rightExtent(role)));
                }
            }
            if (role == Role.HARP) eq(last, x + robotnik.rightExtent(role)); // moved only as far as needed
        }
        yes(robotnik.rightExtent(Role.HARP) > 26 + PerformerArt.HARP_DX, "the harp stands right of the hull");
        eq(100, robotnik.fitLeftOf(100, edge, Role.HARP));
        var standing = new PerformerArt(blockRom(), "sonic");
        eq(edge - 30, standing.fitLeftOf(edge - 30, edge, Role.HARP));
    }

    /**
     * In a portrait panel the hovering ship sinks until one clear row is left above its stage line,
     * and its caption is drawn after the art, rimmed; a standing performer's caption comes first.
     */
    private static void hoveringPortraitSinksUnderItsCaption() {
        int[] hull = new int[54 * 60]; Arrays.fill(hull, 0xFF202020);
        var frames = new SceneSpriteSet() {
            public int frameCount() { return 8; }
            public SceneSprite frame(int frame) { return new SceneSprite(new SceneImage(54, 60, hull), 26, 40); }
            public int[] animationFrames(int id) { return new int[] {0}; }
            public int animationDelay(int id) { return 8; }
        };
        var rom = (SceneRomArt) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "gameId" -> "s3k";
                    case "sprites" -> frames;
                    case "palette" -> new int[(int) values[1]];
                    default -> null;
                });
        List<String> ops = new ArrayList<>();
        int[] bottom = {Integer.MIN_VALUE};
        var canvas = (SceneCanvas) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("fill")) ops.add("fill");
                    if (method.getName().equals("draw") && values[0] instanceof SceneSprite sprite) {
                        if (!ops.contains("art")) bottom[0] = Math.round((Float) values[2]) - sprite.originY() + sprite.height() - 1;
                        ops.add("art");
                    }
                    return null;
                });
        int lineY = 140;
        var robotnik = new PerformerArt(rom, "robotnik");
        robotnik.portrait(canvas, 100, lineY, 0xFFFFD000, 60, Role.HARP, 0, over -> ops.add(over ? "caption-over" : "caption"));
        eq(lineY - PerformerArt.PORTRAIT_HOVER, bottom[0]); eq(2, PerformerArt.PORTRAIT_HOVER); // lowest row; row lineY - 1 stays clear
        yes(ops.getLast().equals("caption-over") && !ops.contains("caption"), "the hovering ship's caption is drawn after the art");
        yes(ops.indexOf("art") < ops.indexOf("caption-over"), "art before caption");
        ops.clear(); bottom[0] = Integer.MIN_VALUE;
        new PerformerArt(blockRom(), "sonic").portrait(canvas, 100, lineY, 0xFFFFD000, 60, Role.HARP, 0, over -> ops.add(over ? "caption-over" : "caption"));
        eq("caption", ops.getFirst()); yes(!ops.contains("caption-over"), "a standing performer's caption stays first and plain");
    }

    private static void eq(String expected, String actual) { yes(expected.equals(actual), expected + " != " + actual); }

    private static int pixel(SceneSprite sprite, int x, int y) {
        int px = x + sprite.originX(), py = y + sprite.originY();
        SceneImage image = sprite.image();
        return px < 0 || py < 0 || px >= image.width() || py >= image.height() ? 0 : image.pixel(px, py);
    }

    private static SceneRomArt blockRom() {
        int[] pixels = new int[32 * 40];
        for (int y = 0; y < 31; y++) for (int x = 8; x < 24; x++) pixels[y * 32 + x] = 0xFF334477;
        var set = new SceneSpriteSet() {
            public int frameCount() { return 1; }
            public SceneSprite frame(int frame) { return new SceneSprite(new SceneImage(32, 40, pixels), 16, 20); }
            public int[] animationFrames(int id) { return new int[] {0}; }
            public int animationDelay(int id) { return 8; }
        };
        var rom = (SceneRomArt) Proxy.newProxyInstance(PerformerChecks.class.getClassLoader(), new Class<?>[] {SceneRomArt.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "gameId" -> "s3k";
                    case "character" -> set;
                    default -> null;
                });
        return rom;
    }

    private static void eq(long expected, long actual) { yes(expected == actual, expected + " != " + actual); }
    private static void yes(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
