package com.openggf.tools;

import com.openggf.game.sonic2.specialstage.look.HalfpipeArt;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.ItemKind;
import com.openggf.game.sonic2.specialstage.look.HalfpipeImage;
import com.openggf.game.sonic2.specialstage.look.HalfpipeLook;
import com.openggf.game.sonic2.specialstage.look.HalfpipeMotion;
import com.openggf.game.sonic2.specialstage.look.HalfpipeSprite;
import com.openggf.game.sonic2.specialstage.look.HalfpipeSprite.Role;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTarget;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTick;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.sonic2.specialstage.look.LookPace;
import com.openggf.game.sonic2.specialstage.look.PlainLook;
import com.openggf.game.sonic2.specialstage.look.modern.ModernLook;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import static com.openggf.platform.gl.GL.*;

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
    /** Rough stage colours for entries that looks ask for by number. */
    private static final int[][] COLOURS = {{49, 0x00B6DB}, {51, 0x0092B6}, {54, 0x006D92}, {50, 0xFFB624}, {52, 0xDB9224},
            {53, 0xB66D24}, {55, 0xFFFF00}, {59, 0xFF2400}, {60, 0x24DB00}, {61, 0x2424FF}, {62, 0xFFFFFF}, {63, 0x000000}};

    private final HalfpipeTrack track = new HalfpipeTrack(LAYOUT);
    private final HalfpipeImage sky = disc(0, 256, 256, 3, 5), body = disc(1, 32, 40, 1, 2), tails = disc(2, 24, 16, 3, 4),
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
        run("Plain", PlainLook::new, pictures, 112, 224, 0);
        run("Modern", () -> new ModernLook(new LookPace()), pictures, 0);
        LookPace slow = new LookPace();
        for (int i = 0; i < 20; i++) {
            slow.picture(i);
            double pixels = 400.0 * slow.lines(400, 896);
            if (slow.timing()) slow.took(pixels, pixels);
        }
        run("Modern on a slow device", () -> new ModernLook(slow), pictures, 0);
    }

    private void run(String name, Supplier<HalfpipeLook> maker, Path pictures, int... resolutions) throws Exception {
        int[] before = leftovers();
        HalfpipeLook look = open(maker);
        for (int trackLines : resolutions) {
            for (int width : new int[] {320, 400, 528, 800}) {
                play(name + ", " + width + " wide, " + trackLines + " track lines", maker, look, width, trackLines,
                        pictures == null || width != 400 ? null : pictures.resolve(name + ".png"));
            }
        }
        look.close();
        error(name + ", closing");
        int[] after = leftovers();
        for (int i = 0; i < after.length; i++) after[i] -= before[i];
        if (Arrays.stream(after).anyMatch(count -> count != 0)) {
            throw new AssertionError(name + " left GL objects behind (textures, buffers, framebuffers, renderbuffers, "
                    + "vertex arrays, shaders and programs): " + Arrays.toString(after));
        }
    }

    private void play(String name, Supplier<HalfpipeLook> maker, HalfpipeLook look, int width, int trackLines, Path picture) throws Exception {
        HalfpipeMotion motion = new HalfpipeMotion();
        HalfpipeTarget target = new HalfpipeTarget(0, 0, 0, width, 224, width, trackLines);
        for (int update = 0; update < UPDATES; update++) {
            double now = update / 39.0;
            motion.add(tick(update), now);
            if (update % STEP != 0) continue;
            HalfpipeFrame frame = motion.show(now + 0.004);
            colours(frame, update);
            String what = name + ", update " + update;
            draw(what, look, frame, target);
            if (update % (STEP * 25) != 0) continue;
            byte[] seen = read(width);
            if (picture != null && update == STEP * 50) save(seen, width, picture);
            boolean blank = true;
            for (int i = 4; i < seen.length && blank; i++) blank = seen[i] == seen[i % 4];
            if (blank && frame.fade == HalfpipeFrame.Fade.NONE) throw new AssertionError(what + ": nothing drawn");
            draw(what, look, frame, target);
            same(what + ": different the second time", seen, read(width));
            HalfpipeLook fresh = open(maker);
            draw(what, fresh, frame, target);
            same(what + ": different when it has just been switched on", seen, read(width));
            fresh.close();
        }
    }

    private HalfpipeLook open(Supplier<HalfpipeLook> maker) throws Exception {
        HalfpipeLook look = maker.get();
        var steps = new ArrayDeque<HalfpipeLook.Step>();
        look.open(new HalfpipeArt(sky), steps);
        while (!steps.isEmpty()) steps.remove().run();
        error("Opening");
        return look;
    }

    private static void draw(String what, HalfpipeLook look, HalfpipeFrame frame, HalfpipeTarget target) {
        for (int capability : new int[] {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_STENCIL_TEST}) glDisable(capability);
        glColorMask(true, true, true, true);
        glDepthMask(true);
        glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
        glViewport(target.x, target.y, target.width, target.height);
        look.draw(frame, target);
        error(what);
        if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != target.framebuffer) {
            glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
        }
    }

    private static void error(String what) {
        int error = glGetError();
        if (error != 0) throw new AssertionError(what + ": GL error 0x" + Integer.toHexString(error));
    }

    private static byte[] read(int width) {
        ByteBuffer pixels = ByteBuffer.allocateDirect(width * 224 * 4);
        glReadPixels(0, 0, width, 224, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        byte[] bytes = new byte[pixels.capacity()];
        pixels.get(bytes);
        return bytes;
    }

    /**
     * A driver may skip hidden parts by a rough guess at their depth, and now and then a few dots at the far
     * end come out differently. On AMD, {@code AMD_DEBUG=nohyperz} takes every such difference away.
     */
    private static void same(String complaint, byte[] a, byte[] b) {
        int different = 0;
        for (int i = 0; i < a.length; i++) if (Math.abs((a[i] & 255) - (b[i] & 255)) > 1) different++;
        if (different > a.length / 4000) throw new AssertionError(complaint + ": " + different + " of " + a.length + " channels");
    }

    private static void save(byte[] seen, int width, Path file) throws Exception {
        int[] pixels = new int[width * 224];
        for (int i = 0; i < pixels.length; i++) {
            int at = ((223 - i / width) * width + i % width) * 4;
            pixels[i] = 0xFF000000 | (seen[at] & 255) << 16 | (seen[at + 1] & 255) << 8 | seen[at + 2] & 255;
        }
        ScreenshotCapture.savePNG(new RgbaImage(width, 224, pixels), file);
    }

    /** How many of the low names of each kind are taken. A driver gives out the lowest free name. */
    private static int[] leftovers() {
        glUseProgram(0); // a deleted program lives on while it is the current one
        int[] taken = new int[6];
        int[][] names = new int[6][300];
        for (int i = 0; i < 300; i++) {
            names[0][i] = glGenTextures();
            names[1][i] = glGenBuffers();
            names[2][i] = glGenFramebuffers();
            names[3][i] = glGenRenderbuffers();
            names[4][i] = glGenVertexArrays();
            names[5][i] = glCreateProgram();
        }
        for (int i = 0; i < 300; i++) {
            glDeleteTextures(names[0][i]);
            glDeleteBuffers(names[1][i]);
            glDeleteFramebuffers(names[2][i]);
            glDeleteRenderbuffers(names[3][i]);
            glDeleteVertexArrays(names[4][i]);
            glDeleteProgram(names[5][i]);
        }
        for (int kind = 0; kind < 6; kind++) taken[kind] = names[kind][299] - 300;
        return taken;
    }

    // The made-up stage

    HalfpipeTick tick(int update) {
        double s = update / 5.0;
        double swing = Math.sin(update * 0.03) * 1.3;
        boolean jumping = update % 150 > 100 && update % 150 < 140, hurt = update % 230 > 200;
        double z = 110, lift = jumping ? 0.5 : 1;
        List<HalfpipeTick.Player> players = new ArrayList<>();
        players.add(new HalfpipeTick.Player(Role.TAILS, update % 230 < 200 || update % 2 == 0, body, tails, 3, 120, 170,
                Math.sin(swing * 0.8) * z, Math.cos(swing * 0.8) * z, z, false, false, false, 1, null));
        players.add(new HalfpipeTick.Player(Role.SONIC, true, body, null, update / 4 % 4, 128, 176,
                Math.sin(swing) * z * lift, Math.cos(swing) * z * lift, z, jumping, hurt, hurt, 2,
                sprite(80, Role.SHADOW, text, 128, 200, '\0')));
        List<HalfpipeTick.Item> items = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            double at = 6 + i * 2.3, ahead = at - s;
            if (ahead < -1 || ahead > 16) continue;
            boolean touched = s + ahead < track.along(s, HalfpipeTrack.PLAYER_DISTANCE);
            ItemKind kind = i % 5 == 4 ? ItemKind.BOMB : ItemKind.RING;
            HalfpipeSprite sprite = new HalfpipeSprite(1000 + i, kind == ItemKind.BOMB ? touched ? Role.EXPLOSION : Role.BOMB
                    : touched ? Role.SPARKLE : Role.RING, kind == ItemKind.BOMB ? bomb : ring, 128, 100, 0, '\0', i);
            items.add(new HalfpipeTick.Item(1000 + i, kind, at, 20 + i * 37 % 90, touched, i % 11 == 3 ? null : sprite,
                    touched ? null : sprite(2000 + i, Role.SHADOW, small, 128, 120, '\0')));
        }
        if (update > 560) {
            boolean won = update > 640;
            items.add(new HalfpipeTick.Item(9, ItemKind.EMERALD, s + (won ? 2.5 : 2.5 + (640 - update) / 8.0), 0x40, won,
                    new HalfpipeSprite(9, Role.EMERALD, small, 128, 90, 0, '\0', 5), null));
        }
        List<HalfpipeSprite> overlay = new ArrayList<>(), spilled = new ArrayList<>(), shadows = new ArrayList<>();
        overlay.add(sprite(20, Role.HUD, plate, 24, 24, '\0'));
        overlay.add(sprite(21, Role.HUD, plate, 200, 24, '\0'));
        overlay.add(sprite(24, Role.HUD, text, 128, 24, '\0'));
        overlay.add(sprite(22, Role.NUMBER, small, 70, 24, '4'));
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
        for (int i = 0; i < 4; i++) shadows.add(sprite(70 + i, Role.SHADOW, text, 60 + i * 40, 190, '\0'));
        return new HalfpipeTick(update, update / 39.0, 0, track, s, players, items, spilled, overlay, shadows,
                update / 20, update / 50, update / 14, Math.max(0, 40 - update / 14), update > 200, update / 9 % 256, update / 13 % 256);
    }

    private static HalfpipeSprite sprite(long id, Role role, HalfpipeImage image, float x, float y, char letter) {
        return new HalfpipeSprite(id, role, image, x, y, 0, letter, (int) id);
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

    private static HalfpipeImage disc(int id, int width, int height, int inside, int outside) {
        byte[] pixels = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double r = Math.hypot((x + 0.5) * 2 / width - 1, (y + 0.5) * 2 / height - 1);
                pixels[y * width + x] = (byte) (r < 0.6 ? inside : r < 1 ? outside : 0);
            }
        }
        return new HalfpipeImage(id, width, height, width / 2, height / 2, pixels);
    }
}
