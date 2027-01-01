package com.openggf.game.soniccd.special;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.tools.SpecialStagePilot;

import java.util.Arrays;
import java.util.List;

import static com.openggf.platform.gl.GL.*;

/** Disc-backed check for look.sh. All widths see the same update, including the two sides of a sprite. */
final class CdLookCheck {
    private static final int WIDTH = 800, HEIGHT = 224;
    private final CdSpecialStageProvider provider;
    private final GlReadPixelsGrabber grabber;
    private final CdProgramScreenRenderer scenery = new CdProgramScreenRenderer();
    private final CdSpecialStageFloorSidesRenderer floor = new CdSpecialStageFloorSidesRenderer();
    private int pictures, left, right, crossing;

    private CdLookCheck(CdSpecialStageProvider provider, GlReadPixelsGrabber grabber) {
        this.provider = provider;
        this.grabber = grabber;
    }

    public static void main(String[] args) throws Exception {
        var config = GameServices.configuration();
        try (var disc = new CdHostedMedia().openConfiguredMedia(config);
             var boot = new HeadlessGameBoot(WIDTH, HEIGHT, WIDTH, HEIGHT)) {
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, WidescreenAspect.SUPER_32_9.name());
            config.resolveDisplayAspect();
            boot.boot(disc, new SonicCdGameModule(), 0, 0);
            var provider = new CdSpecialStageProvider(() -> disc);
            try (var grabber = new GlReadPixelsGrabber(WIDTH, HEIGHT)) {
                var check = new CdLookCheck(provider, grabber);
                for (int number = 1; number <= 8; number++) check.stage(number);
                check.counters(new CdSpecialStageEntry(0, CdSpecialStageFlags.TIME_ATTACK, 0));
                System.out.printf("%d pictures. Sprite pixels beyond the piece cutoffs: left %d, right %d. "
                                + "UFO pixels carried inside H32: %d%n", check.pictures, check.left, check.right, check.crossing);
                if (check.left == 0 || check.right == 0) throw new AssertionError("Missing sprites outside H32");
                if (check.crossing == 0) throw new AssertionError("No UFO crossed the old edge under a shadow veto");
                var assets = provider.session().stage().assets();
                CdLookMeasurements.recording(assets, "special-won-full");
                CdLookMeasurements.recording(assets, "special-failed");
                System.out.println("Passed on " + glGetString(GL_VERSION));
            } finally {
                provider.reset();
                GameServices.graphics().cleanup();
            }
        }
    }

    private void stage(int number) throws Exception {
        provider.begin(SpecialStagePilot.entry(number));
        scenery.reset();
        floor.reset();
        var game = provider.session();
        var measurements = new CdLookMeasurements(game);
        for (int row = 0; !game.ended(); row++) {
            if (row > 12000) throw new AssertionError("Stage " + number + " did not finish");
            provider.handleInput(SpecialStagePilot.pad(game.stage()), 0);
            measurements.frame(provider::update);
            // Check both the approach before the first sprite copy and the exit after deletion.
            if ((row == 20 || row == 308) && game.wideSprites(WIDTH).stream().noneMatch(p ->
                    p.x() > 320 && (p.tile() & 0x7FF) >= 0x516 && (p.tile() & 0x7FF) < 0x582)) {
                throw new AssertionError("Title cut short in stage " + number + ", row " + row);
            }
            if (row == 20 || row == 26 || row == 54 || row == 298 || row == 308
                    || row > 320 && row % 151 == 0 || measurements.crossing()) {
                byte[] all = draw(WIDTH, false, false).clone();
                checkWidths(all, measurements, number, row);
                // Suppress only the sprites. Ignore the title and count the changes beyond
                // even the last possible dot of a piece that DrawObject could emit.
                if (row > 320) {
                    byte[] bare = draw(WIDTH, false, true);
                    for (int i = 0; i < bare.length; i += 4) {
                        if (Arrays.equals(bare, i, i + 4, all, i, i + 4)) continue;
                        int x = i / 4 % WIDTH - (WIDTH - 256) / 2;
                        if (x <= -32) left++;
                        if (x >= 352) right++;
                    }
                }
                GameServices.graphics().setProjectionWidth(WIDTH);
            }
        }
        measurements.report("Stage " + number);
        counters(SpecialStagePilot.entry(number));
    }

    // OpenGL reads bottom up. Only the parts of a crossing UFO that the old shadow
    // flag hid can differ between H32 and the same columns of the wide picture.
    private void checkWidths(byte[] all, CdLookMeasurements measurements, int number, int row) {
        for (var aspect : WidescreenAspect.values()) {
            int width = aspect.pixelWidth();
            if (width == WIDTH) continue;
            int crop = width == 320 ? 256 : width;
            byte[] seen = draw(width, false, false);
            for (int y = 0; y < HEIGHT; y++) {
                int a = (y * WIDTH + (WIDTH - crop) / 2) * 4;
                int b = (y * WIDTH + (width - crop) / 2) * 4;
                if (Arrays.equals(all, a, a + crop * 4, seen, b, b + crop * 4)) continue;
                for (int x = 0; x < crop; x++, a += 4, b += 4) {
                    if (Arrays.equals(all, a, a + 4, seen, b, b + 4)) continue;
                    if (width != 320 || !measurements.covers(x, 223 - y)) {
                        throw new AssertionError("Crop at stage " + number + ", row " + row
                                + ", width " + width + ", pixel " + x + "," + (223 - y));
                    }
                    crossing++;
                }
            }
        }
    }

    private void counters(CdSpecialStageEntry entry) throws Exception {
        provider.begin(entry);
        for (int i = 0; i < 335; i++) provider.update();
        for (int width : new int[]{320, 352, 400, 528, 800}) {
            for (String mode : List.of("EDGE", "NATIVE")) {
                GameServices.configuration().setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, mode);
                byte[] middle = draw(width, false, false).clone();
                byte[] edge = draw(width, true, false);
                int l = 0, r = 0;
                for (int i = 0; i < edge.length; i += 4) {
                    if (Arrays.equals(edge, i, i + 4, middle, i, i + 4)) continue;
                    int y = 223 - i / 4 / WIDTH, x = i / 4 % WIDTH, side = (width - 256) / 2;
                    if (width == 320 || y < 8 || y >= 24 || x >= side + 64 && x < side + 176) {
                        throw new AssertionError("Moving the counters changed the rest of the picture at " + x + "," + y);
                    }
                    if (x < 64 && Arrays.equals(edge, i, i + 4, middle, i + side * 4, i + side * 4 + 4)) l++;
                    if (x >= width - 80 && Arrays.equals(edge, i, i + 4, middle, i - side * 4, i - side * 4 + 4)) r++;
                }
                if (width > 320 && (l < 40 || r < 40)) throw new AssertionError("Missing counters at " + width + " in " + mode);
            }
        }
    }

    private byte[] draw(int width, boolean edge, boolean bare) {
        GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, edge ? "LEFT_EDGE" : "DEFAULT");
        var gm = GameServices.graphics();
        gm.setProjectionWidth(width);
        gm.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, width, 0, HEIGHT));
        gm.setViewport(0, 0, width, HEIGHT);
        glViewport(0, 0, width, HEIGHT);
        provider.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(width));
        provider.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        if (bare) {
            var game = provider.session();
            scenery.drawWideSpecialStage(game.screen().frame(List.of()), game.screen().fixedScenery(),
                    () -> floor.draw(gm, (width - 256) / 2, game.displayedFloorSides()));
        } else {
            provider.draw();
        }
        gm.flush();
        pictures++;
        byte[] seen = grabber.grab();
        int error = glGetError();
        if (error != 0) throw new AssertionError("GL error " + error);
        return seen;
    }
}
