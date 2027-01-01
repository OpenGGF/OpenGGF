package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Lettering;

import java.io.IOException;

import static com.openggf.game.specialstage.look.LookSprite.Role.NUMBER;
import static com.openggf.game.specialstage.look.LookSprite.Role.SONIC;
import static com.openggf.game.specialstage.look.LookSprite.Role.TAILS;

/**
 * The counters and everything the stage writes on the screen, in sharp lettering instead of the ROM's pixels.
 * The ROM still says where each of them is, what colour it has and for how long it stays, down to every letter
 * that flies off. They go straight onto the finished picture, so they are as sharp as the screen is.
 */
final class Signs extends Lettering {
    /** The counters lie above this line, everything else that is written lies below it. */
    private static final int COUNTERS = 48;
    /** A figure or letter fills 7×14 of its 8×16 pixels. */
    private static final double LETTER = 14 / TALL, INK = 3.5, PIXEL = LookTarget.H32_PIXEL_ASPECT;
    private static final String RINGS = "RINGS";
    private static final double GAP = 2.1;
    private static final double[] RED = {1, 0.14, 0.14};

    private HalfpipeFrame frame;
    private LookTarget target;
    private double widen;
    /** The middles of a counter's first and last figure, in the ROM's pixels. */
    private double first, last;

    Signs(Scene scene) throws IOException {
        super(scene);
    }

    /** True if this draws a sprite of the ROM's. The rest are painted from their pixels, also a name with a letter that has no drawing. */
    static boolean draws(HalfpipeFrame frame, LookSprite sprite) {
        return switch (sprite.role) {
            case HUD -> has(name(frame, sprite));
            case BANNER, WINGS, HAND -> true;
            case NUMBER, LETTER -> sprite.letter != 0;
            default -> false;
        };
    }

    /** The name over a counter. The total has none, nor has Knuckles' counter if a mod's character there has a letter with no drawing. */
    private static String name(HalfpipeFrame frame, LookSprite plate) {
        if (plate.image.height > 24) return "";
        if (bare(plate)) return has(frame.sonicName) ? frame.sonicName : "";
        boolean tails = side(plate) > 0 || frame.players.size() == 1 && frame.players.getFirst().role == TAILS;
        return tails ? frame.tailsName : frame.sonicName;
    }

    /** Knuckles' counter, which has nothing above RINGS in the ROM. Modern gives him his name as well. */
    private static boolean bare(LookSprite plate) {
        return plate.image.height <= 16;
    }

    /** @param newWiden as in {@link Scene#widen} */
    void draw(HalfpipeFrame newFrame, LookTarget newTarget, double newWiden) {
        frame = newFrame;
        target = newTarget;
        widen = newWiden;
        list.clear();
        LookSprite wings = null, hand = null;
        for (LookSprite sprite : frame.overlay) {
            if (sprite.role == LookSprite.Role.WINGS) wings = sprite;
            else if (sprite.role == LookSprite.Role.HAND) hand = sprite;
        }
        // The ROM can take the hand away an update before its wings. Here they come and go together.
        if (wings != null && hand != null) {
            wings(wings);
            hand(hand);
        }
        for (LookSprite sprite : frame.overlay) {
            if (!draws(frame, sprite)) continue;
            switch (sprite.role) {
                case HUD -> plate(sprite);
                case NUMBER -> digit(sprite);
                case LETTER -> letter(sprite.letter == 'I' ? '|' : sprite.letter, x(sprite.x - sprite.image.originX + INK), middle(sprite), LETTER, WHITE, 1.35);
                case BANNER -> banner(sprite);
                default -> { }
            }
        }
        print(frame, target);
    }

    private double x(double pixel) {
        return target.screenX((float) pixel);
    }

    private static double middle(LookSprite sprite) {
        return sprite.y - sprite.image.originY + 8;
    }

    // The counters

    /** -1 for a part of the left counter, 1 for the right one, 0 for the total and for the only counter of a single runner. */
    private static int side(LookSprite sprite) {
        double middle = sprite.x - sprite.image.originX + sprite.image.width / 2.0;
        return middle < 100 ? -1 : middle > 174 ? 1 : 0;
    }

    private static LookSprite.Role player(int side) {
        return side < 0 ? SONIC : side > 0 ? TAILS : null;
    }

    private static boolean counts(LookSprite sprite) {
        return sprite.role == NUMBER && sprite.picture < 0 && sprite.y < COUNTERS;
    }

    /** Find a counter's {@link #first} and {@link #last} figure. A wide screen has them beyond 0 and 256. */
    private void figures(int side) {
        first = Double.MAX_VALUE;
        last = -Double.MAX_VALUE;
        for (LookSprite sprite : frame.overlay) {
            if (!counts(sprite) || side(sprite) != side) continue;
            double at = sprite.x - sprite.image.originX + INK;
            first = Math.min(first, at);
            last = Math.max(last, at);
        }
    }

    /** The name over RINGS, or TOTAL in its frame: that one is a third higher. */
    private void plate(LookSprite sprite) {
        LookImage image = sprite.image;
        double left = x(sprite.x - image.originX), top = sprite.y - image.originY;
        if (image.height > 24) {
            double middle = left + image.width / 2.0 * PIXEL;
            double[] colour = colour(image, 0, image.height);
            border(middle - 26, top + 3, 1, 1, colour, 1.35);
            word("TOTAL", middle, top + 4.1, true, 0.80, 0.93, 1.15, colour, 1.35);
            return;
        }
        String name = name(frame, sprite);
        double rings = left + 19.5 * PIXEL;
        if (!name.isEmpty()) {
            double middle = over(side(sprite), rings);
            if (bare(sprite)) word(name, middle, top - 4, true, 0.92, 1, 1.2, RED, 1.35);
            else word(name, middle, top + 4, true, 1, 1, 1.4, colour(image, 0, 8), 1.35);
        }
        word(RINGS, rings, top + image.height - 8, false, LETTER, LETTER, GAP, colour(image, image.height - 16, image.height), 1.35);
    }

    /** The middle of RINGS and its figures, where a name belongs. A ring that brings one figure more moves it along. */
    private double over(int side, double rings) {
        double half = width(RINGS, false, LETTER, GAP) / 2, end = rings + half;
        figures(side);
        if (first <= last) end = x(last) + WIDE / 2 * LETTER;
        int count = side < 0 ? frame.sonicRings : side > 0 ? frame.tailsRings : frame.rings;
        for (int i = frame.events.size() - 1; i >= 0; i--) {
            HalfpipeFrame.Event e = frame.events.get(i);
            double since = e.age / 0.2;
            if (since >= 1) break;
            if (e.kind != HalfpipeFrame.EventKind.RING || side != 0 && e.player != player(side)) continue;
            if (count == 10 || count == 100) end -= 8 * PIXEL * (1 - since * since * (3 - 2 * since));
            count--;
        }
        return (rings - half + end) / 2;
    }

    /** The colour that most of these lines have, leaving out what is nearly black. */
    private double[] colour(LookImage image, int from, int to) {
        int[] often = new int[64];
        int most = 0;
        for (int i = from * image.width; i < to * image.width; i++) {
            int entry = image.pixels[i] & 63;
            if ((entry & 15) == 0 || bright(entry) < 0.2) continue;
            if (++often[entry] > often[most]) most = entry;
        }
        return new double[] {frame.plainPalette[most * 3], frame.plainPalette[most * 3 + 1], frame.plainPalette[most * 3 + 2]};
    }

    private double bright(int entry) {
        return frame.plainPalette[entry * 3] * 0.3 + frame.plainPalette[entry * 3 + 1] * 0.59 + frame.plainPalette[entry * 3 + 2] * 0.11;
    }

    private void digit(LookSprite sprite) {
        double x = sprite.x - sprite.image.originX + INK, size = 1;
        if (counts(sprite)) {
            // The figures of a counter swell together when a ring goes to it.
            int side = side(sprite);
            size = 1 + 0.20 * justTaken(player(side));
            figures(side);
            x = (first + last) / 2 + (x - (first + last) / 2) * size;
            // The ROM has them half a pixel to the left of where they belong in TOTAL's frame.
            if (side == 0 && frame.players.size() > 1) x += 0.5;
        }
        letter(sprite.letter, x(x), middle(sprite), LETTER * size, WHITE, 1.35);
    }

    /** 1 when a ring has just gone to this player, or to either for null, falling to 0 at once. */
    private double justTaken(LookSprite.Role player) {
        double most = 0;
        for (HalfpipeFrame.Event e : frame.events) {
            if (e.kind == HalfpipeFrame.EventKind.RING && (player == null || e.player == player)) most = Math.max(most, 1 - e.age / 0.16);
        }
        return most * most;
    }

    // START

    /** It comes down whole and flies off in seven pieces, all of them placed by the middle of the word. */
    private void banner(LookSprite sprite) {
        String word = "START";
        double x = x(sprite.x), y = sprite.y - sprite.image.originY + 16, size = 1.72, pitch = 20.2;
        for (int i = 0; i < 5; i++) {
            if (sprite.picture == 0 || sprite.picture == i + 3) letter(word.charAt(i), x + (i - 2) * pitch, y - 2, size, WHITE, 1.0);
        }
        if (sprite.picture == 0 || sprite.picture == 2) flag(x, y, -1);
        if (sprite.picture == 0 || sprite.picture == 8) flag(x, y, 1);
    }

    private void flag(double x, double y, int side) {
        list.add(x + 71 * side, y - 2.5, FLAG, 1, 26 * side, 0, 0, 22, 0, 0, 0, 0, -26, -22, 52, 44)
                .add(1, 1, 1, 1.1, 0.05, 0.055, 0.075, side);
    }

    // The checkpoint's winged ring and its hand

    private static final double EMBLEM = 0.95;
    /** The darkest colour of a picture, and the one that most of it has, leaving out what is grey or pale. */
    private final double[] dark = new double[3], main = new double[3];

    private void tones(LookImage image) {
        int[] often = new int[64];
        for (byte pixel : image.pixels) if ((pixel & 15) != 0) often[pixel & 63]++;
        int darkest = 0, most = 0;
        for (int entry = 0; entry < 64; entry++) {
            float r = frame.plainPalette[entry * 3], g = frame.plainPalette[entry * 3 + 1], b = frame.plainPalette[entry * 3 + 2];
            if (often[entry] == 0 || Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 0.5) continue;
            if (darkest == 0 || bright(entry) < bright(darkest)) darkest = entry;
            if (often[entry] > often[most]) most = entry;
        }
        for (int i = 0; i < 3; i++) {
            dark[i] = frame.plainPalette[darkest * 3 + i];
            main[i] = frame.plainPalette[most * 3 + i];
        }
    }

    private void wings(LookSprite sprite) {
        tones(sprite.image);
        double x = x(sprite.x), y = sprite.y;
        for (int side = -1; side <= 1; side += 2) {
            wing(x, y, EMBLEM * widen * 1.04 * side, EMBLEM, main, 1.2, dark);
        }
        // The ring lies on both wings; it is a circle, so it needs no drawing.
        list.add(x, y + 2.5 * EMBLEM, WINGS, 1, 28 * EMBLEM * widen, 0, 0, 28 * EMBLEM, 0, 0, 0, 0, -28, -28, 56, 56)
                .add(main[0], main[1], main[2], 1.2, dark[0], dark[1], dark[2], 1);
    }

    private void hand(LookSprite sprite) {
        tones(sprite.image);
        double size = EMBLEM * 1.05, wide = size * widen * (sprite.flippedX ? -1 : 1), high = size * (sprite.flippedY ? -1 : 1);
        hand(x(sprite.x), sprite.y, wide, high, main, 1.2, dark);
    }
}
