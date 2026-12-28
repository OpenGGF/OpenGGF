package com.openggf.graphics;

import java.util.Random;

import static com.openggf.graphics.TexturedQuadRenderer.COLORED_QUAD_FLOATS;

/** One opaque sky, right-to-left star trails and a squadron of flying logo letters, all in one draw. */
final class TitleStarfield {
    private static final int SCREEN_HEIGHT = 224;
    private static final int MARGIN = 64, PITCH = 320;
    private static final int SKY_WIDTH = 384;
    private static final float ATLAS_WIDTH = 950;
    private static final int GLINT_INTERVAL = 15;
    private static final double BOB_RATE = 2.4;
    private static final float[] ECHO_ALPHA = {.55f, .32f, .16f};
    private static final int[] TINTS = {0x8acbff, 0x9897ff, 0xd6efff, 0xffd586};

    private record Sprite(float left, float top, float right, float bottom) {
        static Sprite at(int x, int y, int width, int height) {
            return new Sprite(x / ATLAS_WIDTH, 1 - y / 32f, (x + width) / ATLAS_WIDTH, 1 - (y + height) / 32f);
        }

        static Sprite[] strip(int x, int width, int height, int count) {
            Sprite[] poses = new Sprite[count];
            for (int i = 0; i < count; i++) poses[i] = at(x + i * width, 0, width, height);
            return poses;
        }
    }

    private static final Sprite[] ROTOR = Sprite.strip(0, 40, 32, 12);
    private static final Sprite[] COMET = Sprite.strip(480, 28, 22, 4);
    private static final Sprite SKY = Sprite.at(592, 0, 96, 32);
    private static final Sprite STREAK = Sprite.at(688, 0, 24, 1);
    private static final Sprite POINT = Sprite.at(688, 0, 1, 1);
    private static final Sprite GLINT = Sprite.at(688, 2, 7, 7);
    private static final Sprite[] SUPER_O = Sprite.strip(712, 28, 28, 4);
    private static final Sprite[] WING = Sprite.strip(824, 18, 24, 7);
    // Two ticks per pose, with a brief pause at each end of the stroke.
    private static final int[] FLAP = {0, 0, 1, 2, 3, 4, 5, 6, 6, 5, 4, 3, 2, 1};
    // A gust bends one tip at a time, with a few still frames between gusts.
    private static final int[] WIND = {0, 1, 2, 3, 0, 0, 1, 2, 3, 0, 0, 0};

    // A lane crosses the native screen's centre at y. The same spacing continues
    // into widescreen. Small, distant letters move more slowly than near ones.
    private record Flight(int x, int y, int speed, int scale, boolean rotor) {
        int yAt(int atX, double phase) {
            int top = (int) Math.round(y + (atX - 160) * .16 + 4 * Math.sin(phase));
            return Math.floorMod(top + 48, SCREEN_HEIGHT + 96) - 48;
        }
    }

    private static final Flight LEAD = new Flight(88, 77, 49, 2, false);
    // Space the echoes one centre-to-quill length apart so each O stays hollow.
    private static final int ECHO_SPACING = 18 * LEAD.scale;
    private static final int SUPER_MARGIN = (ECHO_ALPHA.length + 1) * ECHO_SPACING;
    private static final Flight[] FLIGHTS = {
            new Flight(148, 40, 16, 1, false),
            new Flight(25, 112, 19, 1, true),
            new Flight(296, 186, 17, 1, false),
            new Flight(248, 6, 31, 2, false),
            LEAD,
            new Flight(218, 151, 40, 2, true),
            new Flight(71, 218, 33, 2, false)
    };

    private record Star(int start, int y, double speed, int length, int tint, double phase, boolean glint) { }
    final int width;
    private final Star[] stars;
    private final float[] vertices;
    private int offset;

    TitleStarfield(int width) {
        this.width = width;
        stars = new Star[width / 2];
        var random = new Random(42);
        for (int i = 0; i < stars.length; i++) {
            double depth = random.nextDouble();
            double speed = 18 + 570 * depth * depth * depth;
            // Six brightness steps in a streak. Give each a whole number of
            // menu pixels even when the framebuffer is several times larger.
            int length = (int) (1 + speed * speed / 10500);
            if (length >= 3) length = 6 * ((length + 3) / 6);
            stars[i] = new Star(random.nextInt(width + 48), random.nextInt(SCREEN_HEIGHT), speed, length,
                    TINTS[random.nextInt(TINTS.length)], random.nextDouble(2 * Math.PI), i % GLINT_INTERVAL == 0);
        }
        int skyTiles = 2 + width / SKY_WIDTH;
        int columns = 1 + (width + MARGIN + SUPER_MARGIN) / PITCH;
        // Blue O has two trails, two wings and a body. Super O has echoes, a body and a glint.
        int maxQuads = skyTiles + stars.length + Math.ceilDiv(stars.length, GLINT_INTERVAL)
                + columns * FLIGHTS.length * Math.max(5, ECHO_ALPHA.length + 2);
        vertices = new float[maxQuads * COLORED_QUAD_FLOATS];
    }

    void draw(TexturedQuadRenderer renderer, int texture, double seconds) {
        offset = 0;
        for (int x = -(int) (seconds * 9 % SKY_WIDTH); x < width; x += SKY_WIDTH) {
            quad(SKY, x, 0, SKY_WIDTH, SCREEN_HEIGHT, 0xffffff, 1);
        }
        for (Star star : stars) {
            int x = width + 8 - (int) ((star.start + seconds * star.speed) % (width + 48));
            float alpha = (float) (.6 + .25 * Math.sin(star.phase + seconds * 2.5));
            quad(star.length < 3 ? POINT : STREAK, x, star.y, star.length, 1, star.tint, alpha);
            if (star.glint) quad(GLINT, x - 3, star.y - 3, 7, 7, star.tint, alpha);
        }
        // A 60 Hz tick in nanoseconds can land just short of a whole frame.
        // Rounding keeps all twelve rotor poses in the cycle.
        long frame = Math.round(seconds * 60);
        for (Flight flight : FLIGHTS) {
            double travel = seconds * flight.speed + flight.x + MARGIN;
            long pass = (long) (travel / PITCH);
            int end = width + (flight == LEAD ? SUPER_MARGIN : MARGIN);
            for (int x = (int) (travel % PITCH) - MARGIN; x < end; x += PITCH, pass--) {
                double phase = seconds * BOB_RATE + flight.x - pass * 2;
                int y = flight.yAt(x, phase);
                int s = flight.scale;
                if (flight.rotor) {
                    int blade = Math.floorMod(frame + flight.x - pass, ROTOR.length);
                    quad(ROTOR[blade], x - 20 * s, y - 20 * s, 40 * s, 32 * s, 0xffffff, 1);
                } else if (flight == LEAD && Math.floorMod(pass, 9) == 4) {
                    // Every ninth foreground O (about 59 s), for the whole crossing.
                    superO(x, y, phase, frame);
                } else if (x < width + MARGIN) {
                    int flap = FLAP[Math.floorMod((frame + flight.x - pass * 7) / 2, FLAP.length)];
                    wingedO(x, y, s, quillPose(phase), flap);
                }
            }
        }
        renderer.drawColoredTextureBatch(texture, vertices, offset / COLORED_QUAD_FLOATS);
    }

    private static int quillPose(double phase) {
        return WIND[Math.floorMod((long) (phase * 4), WIND.length)];
    }

    private void wingedO(int x, int y, int s, int pose, int flap) {
        y += (3 - flap) * s / 2;
        quad(STREAK, x - 13 * s, y - 5 * s, -12 * s, 1, 0x49aaff, .6f);
        quad(STREAK, x - 15 * s, y + 2 * s, -6 * s, 1, 0x497bff, .7f);
        // Mirror the far wing. Both hinges sit behind the rim so the tips stay in front.
        quad(WING[flap], x + 21 * s, y - 10 * s, -18 * s, 24 * s, 0xe0eaff, 1);
        quad(WING[flap], x - 22 * s, y - 8 * s, 18 * s, 24 * s, 0xffffff, 1);
        quad(COMET[pose], x - 17 * s, y - 11 * s, 28 * s, 22 * s, 0xffffff, 1);
    }

    private void superO(int x, int y, double phase, long frame) {
        int s = LEAD.scale;
        // Sample the same pass back along its path, oldest first. No frame history is
        // needed when the saver skips frames or starts drawing at a different width.
        for (int i = ECHO_ALPHA.length; i > 0; i--) {
            int distance = i * ECHO_SPACING;
            int echoX = x - distance;
            if (echoX + 10 * s <= 0 || echoX - 18 * s >= width) continue;
            double past = phase - distance * BOB_RATE / LEAD.speed;
            int echoY = LEAD.yAt(echoX, past);
            quad(SUPER_O[quillPose(past)], echoX - 18 * s, echoY - 16 * s,
                    28 * s, 28 * s, 0xfff8bd, ECHO_ALPHA[i - 1]);
        }
        if (x - 18 * s >= width) return; // Only the trail is still on screen.
        quad(SUPER_O[quillPose(phase)], x - 18 * s, y - 16 * s, 28 * s, 28 * s, 0xffffff, 1);
        float shine = Math.abs(frame % 60 - 30) / 30f;
        quad(GLINT, x + 2 * s, y - 10 * s, 7 * s, 7 * s, 0xfff7ae, shine);
    }

    private void quad(Sprite sprite, int x, int top, int w, int h, int rgb, float alpha) {
        TexturedQuadRenderer.writeColoredQuadVerticesAtOffset(vertices, offset, x, SCREEN_HEIGHT - top - h, w, h,
                sprite.left, sprite.bottom, sprite.right, sprite.top,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
        offset += COLORED_QUAD_FLOATS;
    }
}
