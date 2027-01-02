package com.openggf.tools;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.desktop.LwjglGlDriver;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.platform.gl.GlesState;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;

/**
 * Count texture updates after Android state filtering and check every rendered frame.
 * Inputs are the game, verified cartridge path, zone, one-based act, frame count and team.
 * Origin: Android performance investigation, 2 January 2027. See tools/README.md.
 * The context is desktop GL. The proxy and readbacks make this unsuitable for timings.
 */
final class PictureUploadProbe {
    private static final int WARMUP = 150;
    private static final int WIDTH = 800, HEIGHT = GameplayCaptureSession.HEIGHT;
    private boolean measuring;
    private long uploads;

    private GlDriver countIssuedCalls(GlDriver driver) {
        return (GlDriver) Proxy.newProxyInstance(GlDriver.class.getClassLoader(), new Class<?>[]{GlDriver.class},
                (proxy, method, args) -> {
                    // Match AndroidGlDriver's embedded path and client-memory uploads.
                    switch (method.getName()) {
                        case "isEmbedded" -> { return true; }
                        case "supportsPixelUnpackOffsets" -> { return false; }
                        case "glTexSubImage2D" -> { if (measuring) uploads++; }
                    }
                    try {
                        return method.invoke(driver, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 6 && args.length != 7)
            throw new IllegalArgumentException("Usage: GAME ROM ZONE ACT FRAMES PLAYER [PARTNER]");
        int act = Integer.parseInt(args[3]);
        int frames = Integer.parseInt(args[4]);
        if (act < 1 || frames <= WARMUP)
            throw new IllegalArgumentException("Use a one-based act and more than " + WARMUP + " frames");
        var settings = new GameplayCaptureSession.Settings(400, args[5], args.length == 7 ? args[6] : "", "off",
                null, null, null, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        new PictureUploadProbe().run(Path.of(args[1]), GameplayCaptureTool.ZoneIds.resolve(args[0], args[2]),
                act, frames, settings);
    }

    private void run(Path rom, int zone, int act, int frames, GameplayCaptureSession.Settings settings)
            throws Exception {
        var state = new GlesState(countIssuedCalls(new LwjglGlDriver()));
        GL.install(state);
        var digest = MessageDigest.getInstance("SHA-256");
        ByteBuffer pixels = ByteBuffer.allocate(WIDTH * HEIGHT * Integer.BYTES);
        try (var session = new GameplayCaptureSession(settings, WIDTH)) {
            session.boot(rom, zone, act - 1, settings);
            for (int frame = 1; frame <= frames; frame++) {
                measuring = frame > WARMUP;
                boolean jump = frame > 60 && frame % 81 < 21;
                int buttons = (frame > 60 ? INPUT_RIGHT : 0) | (jump ? INPUT_JUMP : 0);
                session.step(new Bk2FrameInput(frame, buttons, jump ? 1 : 0, false, ""));
                var image = session.render();
                if (GL.driver() != state) throw new IllegalStateException("Changed GL driver at frame " + frame);
                if (image.width() != WIDTH || image.height() != HEIGHT)
                    throw new IllegalStateException("Unexpected " + image.width() + "x" + image.height()
                            + " capture at frame " + frame);
                int[] rgba = image.pixels();
                System.out.println("frame " + frame + " " + Integer.toHexString(Arrays.hashCode(rgba)));
                pixels.clear().asIntBuffer().put(rgba);
                digest.update(pixels);
            }
        }
        int measured = frames - WARMUP;
        System.out.printf(Locale.ROOT, "output=%dx%d measured=%d uploads=%d uploads/frame=%.3f full_sha256=%s%n",
                WIDTH, HEIGHT, measured, uploads, (double) uploads / measured, HexFormat.of().formatHex(digest.digest()));
    }
}
