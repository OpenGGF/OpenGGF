package com.openggf.tools;

import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.ItemKind;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeMotion;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTick;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.sonic2.specialstage.look.PlainLook;
import com.openggf.game.sonic2.specialstage.look.modern.ModernLook;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookSprite.Role;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static com.openggf.platform.gl.GL.GL_VERSION;
import static com.openggf.platform.gl.GL.glGetString;

/**
 * Plays both looks through a made-up stage that has a bit of everything in it, with no ROM.
 *
 * <p>A look must survive every moment of a stage at every screen shape and track resolution without a GL error,
 * draw the same picture for the same frame however it got there, and delete all it created. Run
 * {@link #main} with {@code -Dopenggf.headless.egl.api=es} to do so on OpenGL ES 3.0.</p>
 */
final class HalfpipeLookCheck {
    private static final byte[] LAYOUT = {3, 0, 4, (byte) 0x81, 2, 3, (byte) 0x84, (byte) 0x80, 1, 2};
    private static final int UPDATES = 700, STEP = 7;
    /** How much more than usual a picture may differ from the last. */
    private static final double POP = 2;
    /** Rough stage colours for entries that looks ask for by number. */
    private static final int[][] COLOURS = {{49, 0x00B6DB}, {51, 0x0092B6}, {54, 0x006D92}, {50, 0xFFB624}, {52, 0xDB9224},
            {53, 0xB66D24}, {55, 0xFFFF00}, {59, 0xFF2400}, {60, 0x24DB00}, {61, 0x2424FF}, {62, 0xFFFFFF}, {63, 0x000000}};

    private final HalfpipeTrack track = new HalfpipeTrack(LAYOUT);
    private final LookImage sky = disc(0, 256, 256, 3, 5), body = disc(1, 32, 40, 1, 2), tails = disc(2, 24, 16, 3, 4),
            ring = disc(3, 24, 24, 55, 0), bomb = disc(4, 24, 24, 59, 63), text = disc(5, 40, 16, 2, 6), small = disc(6, 8, 16, 7, 9),
            plate = disc(7, 48, 24, 2, 6);

    /** For a quick check by hand; an argument names a folder for a picture of each look. */
    public static void main(String[] args) throws Exception {
        try (var ignored = PresentationOffscreenTestContext.open(800, 224)) {
            new HalfpipeLookCheck().run(args.length == 0 ? null : Path.of(args[0]));
            System.out.println("Passed on " + glGetString(GL_VERSION));
        }
    }

    void run(Path pictures) throws Exception {
        run("Plain", PlainLook::new, pictures, 224, 112, 224, 0);
        run("Modern", ModernLook::new, pictures, 224, 0);
        run("Plain on a slow device", PlainLook::new, pictures, 150, 0);
        run("Modern on a slow device", ModernLook::new, pictures, 150, 0);
        nothingPopsUp("Plain", PlainLook::new);
        nothingPopsUp("Modern", ModernLook::new);
    }

    /**
     * A straight shows the pipe to its far end. What comes into sight there must grow, so every picture has to differ
     * from the one before about as much as any other does.
     */
    private void nothingPopsUp(String name, Supplier<StageLook<HalfpipeFrame>> maker) throws Exception {
        HalfpipeTrack straight = new HalfpipeTrack(new byte[] {3, 3, 3, 3});
        HalfpipeMotion motion = new HalfpipeMotion();
        // Four times as large as the screen, which has the far end in its middle.
        LookTarget target = new LookTarget(0, -1200, -300, 3200, 896, 800, 0, LookTarget.H32_PIXEL_ASPECT);
        List<Double> changes = new ArrayList<>();
        try (var check = new StageLookCheck<>(name + ", far end", maker, sky, true)) {
            byte[] last = null;
            for (int picture = 0, update = 0; picture < 150; picture++) {
                for (; update / 39.0 <= picture / 60.0; update++) {
                    motion.add(new HalfpipeTick(update, update / 39.0, 0, straight, update / 5.0, List.of(), List.of(), List.of(), List.of(), List.of(),
                            -1, 0, 0, 0, 0, false, 0, 0), picture / 60.0);
                }
                HalfpipeFrame frame = motion.show(picture / 60.0);
                colours(frame, UPDATES / 2);
                byte[] seen = check.draw(name + ", picture " + picture, frame, target, new LookTarget(0, 300, 60, 200, 100, 800, 0, 1));
                if (picture > 60) changes.add(difference(last, seen));
                last = seen;
            }
        }
        double usual = changes.stream().sorted().toList().get(changes.size() / 2), most = changes.stream().max(Double::compare).orElseThrow();
        if (most > usual * POP) throw new AssertionError(name + ": one picture of a straight changes " + most / usual + " times as much as usual");
    }

    private static double difference(byte[] a, byte[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs((a[i] & 255) - (b[i] & 255));
        return sum;
    }

    private void run(String name, Supplier<StageLook<HalfpipeFrame>> maker, Path pictures, int lines, int... resolutions) throws Exception {
        try (var check = new StageLookCheck<>(name, maker, sky, true)) {
            for (int trackLines : resolutions) {
                for (int width : new int[] {320, 400, 528, 800}) {
                    play(name + ", " + width + " wide, " + trackLines + " track lines", check, width, lines, trackLines,
                            pictures == null || width != 400 ? null : pictures.resolve(name + ".png"));
                }
            }
        }
    }

    private void play(String name, StageLookCheck<HalfpipeFrame> check, int width, int lines, int trackLines, Path picture) throws Exception {
        HalfpipeMotion motion = new HalfpipeMotion();
        LookTarget target = new LookTarget(0, 0, 0, width, 224, width, trackLines, LookTarget.H32_PIXEL_ASPECT, lines);
        for (int update = 0; update < UPDATES; update++) {
            double now = update / 39.0;
            motion.add(tick(update), now);
            if (update % STEP != 0) continue;
            HalfpipeFrame frame = motion.show(now + 0.004);
            colours(frame, update);
            String what = name + ", update " + update;
            byte[] seen = check.draw(what, frame, target, update % (STEP * 25) == 0);
            if (picture != null && update == STEP * 50) save(seen, width, picture);
        }
    }

    private static void save(byte[] seen, int width, Path file) throws Exception {
        int[] pixels = new int[width * 224];
        for (int i = 0; i < pixels.length; i++) {
            int at = ((223 - i / width) * width + i % width) * 4;
            pixels[i] = 0xFF000000 | (seen[at] & 255) << 16 | (seen[at + 1] & 255) << 8 | seen[at + 2] & 255;
        }
        ScreenshotCapture.savePNG(new RgbaImage(width, 224, pixels), file);
    }

    // The made-up stage

    HalfpipeTick tick(int update) {
        double s = update / 5.0;
        double swing = Math.sin(update * 0.03) * 1.3, next = Math.sin((update + 1) * 0.03) * 1.3;
        boolean jumping = update % 150 > 100 && update % 150 < 140, hurt = update % 230 > 200;
        double z = 110, lift = jumping ? 0.5 : 1;
        List<HalfpipeTick.Player> players = new ArrayList<>();
        players.add(new HalfpipeTick.Player(Role.TAILS, update % 230 < 200 || update % 2 == 0, body, tails, 3, 120, 170,
                Math.sin(swing * 0.8) * z, Math.cos(swing * 0.8) * z, z, Math.sin(next * 0.8) * z, Math.cos(next * 0.8) * z,
                false, false, false, 1, null));
        players.add(new HalfpipeTick.Player(Role.SONIC, true, body, null, update / 4 % 4, 128, 176,
                Math.sin(swing) * z * lift, Math.cos(swing) * z * lift, z, Math.sin(next) * z * lift, Math.cos(next) * z * lift,
                jumping, hurt, hurt, 2,
                sprite(80, Role.SHADOW, text, 128, 200, '\0')));
        List<HalfpipeTick.Item> items = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            double at = 6 + i * 2.3, ahead = at - s;
            if (ahead < -1 || ahead > 16) continue;
            boolean touched = s + ahead < track.along(s, HalfpipeTrack.PLAYER_DISTANCE);
            ItemKind kind = i % 5 == 4 ? ItemKind.BOMB : ItemKind.RING;
            LookSprite sprite = new LookSprite(1000 + i, kind == ItemKind.BOMB ? touched ? Role.EXPLOSION : Role.BOMB
                    : touched ? Role.SPARKLE : Role.RING, kind == ItemKind.BOMB ? bomb : ring, 128, 100, 0, '\0', i);
            items.add(new HalfpipeTick.Item(1000 + i, kind, at, 20 + i * 37 % 90, touched, i % 11 == 3 ? null : sprite,
                    touched ? null : sprite(2000 + i, Role.SHADOW, small, 128, 120, '\0')));
        }
        if (update > 560) {
            boolean won = update > 640;
            items.add(new HalfpipeTick.Item(9, ItemKind.EMERALD, s + (won ? 2.5 : 2.5 + (640 - update) / 8.0), 0x40, won,
                    new LookSprite(9, Role.EMERALD, small, 128, 90, 0, '\0', 5), null));
        }
        List<LookSprite> overlay = new ArrayList<>(), spilled = new ArrayList<>();
        List<LookSprite> counters = List.of(sprite(20, Role.HUD, plate, 24, 24, '\0'), sprite(21, Role.HUD, plate, 200, 24, '\0'),
                sprite(24, Role.HUD, text, 128, 24, '\0'), sprite(22, Role.NUMBER, small, 70, 24, '4'));
        if (update < 60) overlay.add(sprite(23, Role.BANNER, text, 128, 4 - Math.max(0, update - 40) * 4, '\0'));
        if (update > 60 && update < 130) {
            for (int i = 0; i < 5; i++) {
                overlay.add(sprite(30 + i, Role.LETTER, small, 100 + i * 14 + Math.max(0, update - 100) * (i - 2) * 3, 80, "RINGS".charAt(i)));
            }
        }
        if (update > 300 && update < 360) {
            for (int i = 0; i < 7; i++) overlay.add(sprite(40 + i, Role.RAINBOW, ring, 40 + i * 28, 90 + update % 60, '\0'));
            overlay.add(sprite(50, Role.HAND, body, 128, 60, '\0'));
            overlay.add(sprite(51, Role.WINGS, text, 128, 70, '\0'));
        }
        if (update % 230 > 200) {
            for (int i = 0; i < 8; i++) spilled.add(sprite(60 + i, Role.RING, ring, 128 + (i - 4) * (update % 230 - 200) * 2, 150, '\0'));
        }
        return new HalfpipeTick(update, update / 39.0, 0, track, s, players, items, spilled, overlay, counters,
                update > 300 && update < 360 ? (update - 301) / 5 : -1, update / 20, update / 50, update / 14, Math.max(0, 40 - update / 14), update > 200, update / 9 % 256, update / 13 % 256);
    }

    private static LookSprite sprite(long id, Role role, LookImage image, float x, float y, char letter) {
        return new LookSprite(id, role, image, x, y, 0, letter, (int) id);
    }

    private static void colours(HalfpipeFrame frame, int update) {
        frame.sonicName = "SONIC";
        // A look need not have a drawing of every letter there is.
        frame.tailsName = "ÆON";
        for (int i = 0; i < 64; i++) set(frame.plainPalette, i, i * 0x3A1B07 & 0xFFFFFF);
        for (int[] colour : COLOURS) set(frame.plainPalette, colour[0], colour[1]);
        System.arraycopy(frame.plainPalette, 0, frame.palette, 0, frame.plainPalette.length);
        frame.fade = update < 40 ? HalfpipeFrame.Fade.FROM_WHITE : update > UPDATES - 40 ? HalfpipeFrame.Fade.TO_WHITE : HalfpipeFrame.Fade.NONE;
        frame.fadeProgress = update < 40 ? update / 40f : update > UPDATES - 40 ? (update - UPDATES + 40) / 40f : 0;
    }

    private static void set(float[] palette, int entry, int rgb) {
        for (int c = 0; c < 3; c++) palette[entry * 3 + c] = (rgb >> 16 - c * 8 & 255) / 255f;
    }

    private static LookImage disc(int id, int width, int height, int inside, int outside) {
        byte[] pixels = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double r = Math.hypot((x + 0.5) * 2 / width - 1, (y + 0.5) * 2 / height - 1);
                pixels[y * width + x] = (byte) (r < 0.6 ? inside : r < 1 ? outside : 0);
            }
        }
        return new LookImage(id, width, height, width / 2, height / 2, pixels);
    }
}
