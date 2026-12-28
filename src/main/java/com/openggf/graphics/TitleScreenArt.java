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

    // Keep the pivots in SVG coordinates. The PNG has 0.3125 texels per source unit,
    // just over eight samples per pixel in the header.
    private static final float[] ART = new float[4 * QUAD_FLOATS];
    static {
        layer(0, 632, 16, 110, 130, 0, 80);       // quills
        layer(1, 752, 16, 110, 130, 1952, 0);     // upper tail
        layer(2, 872, 32, 165, 100, 1872, 176);   // lower tail
        layer(3, 8, 4, 610, 155, 128, 112);       // stationary wordmark
    }

    private static void layer(int layer, int x, int y, int w, int h, int left, int top) {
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
        // A slight pivot about the O follows the central quill tip through the
        // SVG's four-second idle cycle without tessellating a new path per frame.
        double flick = wave * (3.2 * Math.sin(phase + .1) + 1.3 * Math.sin(2.5 * phase + 2.82));
        double size = frame <= 4 ? 0 : 1 + spin * (spin < 0 ? .58 / 300 : .1033 / 15);
        pose(0, scale, 334.5, 319, size, spin + flick);
        double upper = sample(SPRING, frame - 13);
        double lower = sample(SPRING, frame - 16);
        pose(1, scale, 2038.3, 195.1, 1 + upper / 85, upper + wave * 4 * Math.sin(phase - .34));
        pose(2, scale, 1960, 327, 1 + lower / 85, lower + wave * 4 * Math.sin(phase + .46));
        pose(3, scale, 0, 0, 1, 0);
        renderer.drawTextureBatch(logo, vertices, 4, 1, 1, 1, 1);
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

    /** Allocate the star and vertex arrays only when the saver actually runs. */
    public void drawScreensaver(TexturedQuadRenderer renderer, int width, double seconds) {
        if (starfield == null || starfield.width != width) starfield = new TitleStarfield(width);
        starfield.draw(renderer, sprites, seconds);
    }
}
