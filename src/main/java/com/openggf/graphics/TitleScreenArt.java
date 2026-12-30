package com.openggf.graphics;

import java.io.IOException;

import static com.openggf.graphics.TexturedQuadRenderer.QUAD_FLOATS;

/** Full-resolution README artwork and the separate pixel sprites built by tools/media/title_logo_atlas.py. */
public final class TitleScreenArt {
    // SVG entrance angles at 30 Hz. The lower tail springs out three keys after the upper one.
    private static final float[] SPIN = {-300, -262.65f, -180.28f, -90.02f, -15.73f, 8.97f,
            14.87f, 14.97f, 11.60f, 6.94f, 2.58f, -2.15f, -8.42f, -10.21f, -8.94f, -6.14f,
            -3.06f, -.54f, .31f, .51f, .51f, .39f, .24f, .09f, -.07f, -.29f, -.35f, -.30f, -.21f, -.10f, 0};
    private static final float[] SPRING = {-85, -73.23f, -47.18f, -18.96f, 3.35f, 16.30f, 20.14f,
            17.35f, 11.18f, 4.49f, -.79f, -3.86f, -4.77f, -4.12f, -2.70f, -1.18f, 0, .8f, 1, .8f, .4f, 0};

    // Vertical travel of the three tips in the README SVG's moving-quill path,
    // in SVG units. Entrance keys 11..25 at 15 Hz, then idle keys 0..30 at 7.5 Hz.
    private static final float[] TOP = {0, 0, 0, -1, -1, -1, 2, 5, 10, 16, 19, 21, 19, 16, 11,
            6, 1, 0, -1, -7, -16, -22, -20, -9, 3, 10, 10, 9, 11, 16, 18, 12, -1, -13, -18, -16, -10, -8, -10, -9, -2, 10, 21, 23, 16, 6};
    private static final float[] MIDDLE = {0, 0, 0, 1, 3, 6, 9, 12, 14, 13, 11, 6, 2, -1, -3,
            -4, -4, -7, -15, -21, -21, -11, 3, 12, 14, 11, 10, 14, 16, 12, 1, -13, -21, -19, -12, -7, -6, -7, -2, 9, 20, 24, 18, 7, -1, -4};
    private static final float[] BOTTOM = {0, 0, 1, 2, 4, 5, 6, 5, 2, -1, -4, -6, -7, -7, -6,
            -7, -11, -18, -19, -13, 0, 12, 15, 13, 10, 10, 12, 11, 3, -10, -20, -21, -14, -7, -3, -3, -1, 6, 16, 22, 19, 9, -2, -7, -7, -7};

    // Keep the pivots in SVG coordinates. The PNG has 0.3125 texels per source unit,
    // just over eight samples per pixel in the header.
    private static final int QUILL_QUADS = 12;
    private static final float[] ART = new float[(QUILL_QUADS + 3) * QUAD_FLOATS];
    static {
        // Share the edges between the three tips so their outlines can bend
        // independently without cracks or a second set of rasterised frames.
        int[] xs = {0, 28, 52, 110}, ys = {0, 44, 78, 108, 130};
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 3; col++) {
                int x = xs[col], y = ys[row];
                layer(row * 3 + col, 632 + x, 16 + y, xs[col + 1] - x, ys[row + 1] - y, x * 3.2f, 80 + y * 3.2f);
            }
        }
        layer(QUILL_QUADS, 752, 16, 110, 130, 1952, 0);     // upper tail
        layer(QUILL_QUADS + 1, 872, 32, 165, 100, 1872, 176);   // lower tail
        layer(QUILL_QUADS + 2, 8, 4, 610, 155, 128, 112);       // stationary wordmark
    }

    private static void layer(int layer, int x, int y, int w, int h, float left, float top) {
        TexturedQuadRenderer.writeQuadVerticesAtOffset(ART, layer * QUAD_FLOATS,
                left, top + h * 3.2f, w * 3.2f, -h * 3.2f,
                x / 1048f, 1 - (y + h) / 168f, (x + w) / 1048f, 1 - y / 168f);
    }

    private final float[] vertices = ART.clone();
    private int logo, sprites;
    private long logoStarted = Long.MIN_VALUE;
    private TitleStarfield starfield;

    public void initialize() throws IOException {
        logo = PngTextureLoader.loadSmoothTexture("titlescreen/openggf-logo.png");
        sprites = PngTextureLoader.loadTexture("titlescreen/openggf-flight.png");
    }

    public void cleanup() {
        PngTextureLoader.deleteTexture(logo);
        PngTextureLoader.deleteTexture(sprites);
        logo = sprites = 0;
        logoStarted = Long.MIN_VALUE;
        starfield = null;
    }

    /** Begin on the first visible header, even after a long first-run guide. */
    public void drawLogo(TexturedQuadRenderer renderer, int room, long nowNanos) {
        if (logoStarted == Long.MIN_VALUE) logoStarted = nowNanos;
        // The full motion spans 600 SVG units vertically. Leave the two
        // divider rows below the artwork clear, even during the overshoot.
        double scale = Math.min(22.0 / 600, Math.max(1, room) / 2480.0);
        double frame = Math.max(0, nowNanos - logoStarted) * 30e-9;
        double phase = (frame - 52) * (Math.PI / 30);
        double wave = Math.clamp((frame - 23) / 18, 0, 1);
        double spin = sample(SPIN, frame - 4);
        double size = frame <= 4 ? 0 : 1 + spin * (spin < 0 ? .58 / 300 : .1033 / 15);
        poseQuills(scale, frame, size, spin);
        double upper = sample(SPRING, frame - 13);
        double lower = sample(SPRING, frame - 16);
        pose(QUILL_QUADS, scale, 2038.3, 195.1, 1 + upper / 85, upper + wave * 4 * Math.sin(phase - .34));
        pose(QUILL_QUADS + 1, scale, 1960, 327, 1 + lower / 85, lower + wave * 4 * Math.sin(phase + .46));
        pose(QUILL_QUADS + 2, scale, 0, 0, 1, 0);
        renderer.drawTextureBatch(logo, vertices, QUILL_QUADS + 3, 1, 1, 1, 1);
    }

    private void poseQuills(double scale, double frame, double size, double spin) {
        double key = frame < 52 ? frame * .5 - 11 : 15 + (frame - 52) * .25 % 30;
        // Normalise each tip's displacement by its distance from the O's centre.
        double top = sample(TOP, key) / (334.5 - 35.71);
        double middle = sample(MIDDLE, key) / (334.5 - 26.57);
        double bottom = sample(BOTTOM, key) / (334.5 - 45.51);
        double c = Math.cos(Math.toRadians(spin)) * size;
        double s = Math.sin(Math.toRadians(spin)) * size;
        for (int i = 0; i < QUILL_QUADS * QUAD_FLOATS; i += 4) {
            double x = ART[i] - 334.5, y = ART[i + 1] - 319;
            // The crown flexes above the O. The lower two roots stay fixed.
            double bend = y < 0 ? top : y < 80 ? middle : bottom;
            if (x > -10 || (x > -180 && y > -150)) bend = 0;
            double dx = x + y * bend, dy = y - x * bend;
            vertices[i] = (float) (8 + (334.5 + dx * c - dy * s) * scale);
            vertices[i + 1] = (float) (224 - (319 + dx * s + dy * c) * scale);
        }
    }

    private static double sample(float[] keys, double frame) {
        if (frame <= 0) return keys[0];
        int i = (int) frame;
        return i >= keys.length - 1 ? 0 : keys[i] + (keys[i + 1] - keys[i]) * (frame - i);
    }

    private void pose(int layer, double scale, double px, double py, double size, double degrees) {
        double c = Math.cos(Math.toRadians(degrees)) * size;
        double s = Math.sin(Math.toRadians(degrees)) * size;
        for (int i = layer * QUAD_FLOATS; i < (layer + 1) * QUAD_FLOATS; i += 4) {
            double x = ART[i] - px, y = ART[i + 1] - py;
            vertices[i] = (float) (8 + (px + x * c - y * s) * scale);
            vertices[i + 1] = (float) (224 - (py + x * s + y * c) * scale);
        }
    }

    /** The two flight pictures share one lazily allocated sky and sprite batch. */
    private TitleStarfield starfield(int width) {
        if (starfield == null || starfield.width != width) starfield = new TitleStarfield(width);
        return starfield;
    }

    public void drawScreensaver(TexturedQuadRenderer renderer, int width, double seconds) {
        starfield(width).draw(renderer, sprites, seconds);
    }

    /** The current rim centre, previous echo sample and dash vector in 8.8 pixels per tick. */
    public record Pilot(int x, int y, boolean hyper, int echoX, int echoY, int dashX, int dashY, int sparkle) { }

    public void drawCreditsFlight(TexturedQuadRenderer renderer, int width, long tick, Pilot pilot) {
        starfield(width).drawFlight(renderer, sprites, tick, pilot);
    }
}
