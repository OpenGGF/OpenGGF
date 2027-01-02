package com.openggf.game.soniccd.special;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;
import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.ModernScene;
import com.openggf.game.specialstage.look.modern.ModernStage;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.tools.SpecialStagePilot;
import com.openggf.tools.StageLookCheck;

import java.io.IOException;
import java.util.ArrayList;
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
    private int pictures, left, right, crossing, copies, targets;
    private long now;

    private CdLookCheck(CdSpecialStageProvider provider, GlReadPixelsGrabber grabber) {
        this.provider = provider;
        this.grabber = grabber;
        provider.displayClock(() -> now);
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
                check.fadeIn();
                check.pausedSteps();
                check.pausedImpact();
                int paused = 0;
                for (int row = 1783; row <= 1785; row++) for (int early = 0; early <= 3; early++) paused += check.pausedTurn(row, early);
                System.out.println("First switch in a pause and up to an update before it held " + paused + " sprite pixels.");
                for (int number = 1; number <= 8; number++) check.stage(number);
                check.counters(new CdSpecialStageEntry(0, CdSpecialStageFlags.TIME_ATTACK, 0));
                System.out.printf("%d pictures. Sprite pixels beyond the piece cutoffs: left %d, right %d. "
                                + "UFO pixels carried inside H32: %d%n", check.pictures, check.left, check.right, check.crossing);
                System.out.printf("Smooth cameras on %d sprite copies, %d UFO anchors matched.%n", check.copies, check.targets);
                if (check.targets == 0) throw new AssertionError("No UFOs checked");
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

    /**
     * The disc fades in from white itself: red first, then green, then blue. Every display is there from the first picture
     * that isn't white, and the title comes in at one speed.
     */
    private void fadeIn() throws Exception {
        var config = GameServices.configuration();
        for (String display : List.of("ORIGINAL", "3D_LOW", "3D_HIGH", "MODERN")) {
            config.setSessionOverride(provider.displaySetting(), display);
            provider.begin(CdSpecialStageEntry.normal(0, 0));
            double was = 0;
            // The title's last step, after this, is a shorter one.
            for (int frame = 0; frame <= 36; frame++) {
                now = frame * 1_000_000_000L / 60;
                if (frame > 0) provider.update();
                byte[] seen = draw(WIDTH, false, false);
                String when = display + ", frame " + frame;
                int red = darkest(seen, 0), green = darkest(seen, 1), blue = darkest(seen, 2);
                if ((red > 250) != (frame <= 2) || (green > 250) != (frame <= 10) || (blue > 250) != (frame <= 18)) {
                    throw new AssertionError("Faded to " + red + ", " + green + ", " + blue + " in " + when);
                }
                if (frame <= 2) continue;
                if (!provider.shown().display().equals(display)) throw new AssertionError("Not there yet in " + when);
                if (display.equals("ORIGINAL")) continue;
                double title = provider.looks.frame(GameServices.graphics()).actors.stream()
                        .filter(a -> a.kind() == CdLookFrame.Kind.TEXT).findFirst().orElseThrow().x();
                if (frame > 3 && Math.abs(was - title - CdSpecialStageTitleCard.TEXT_STEP / 3.0) > 0.01) {
                    throw new AssertionError("The title moved by " + (was - title) + " in " + when);
                }
                was = title;
            }
        }
        // The second update takes over from the first on frame 27. The view stands still, and the targets fly on evenly.
        config.setSessionOverride(provider.displaySetting(), "3D_HIGH");
        int followed = 0;
        for (int stage = 1; stage <= 8; stage++) {
            provider.begin(SpecialStagePilot.entry(stage));
            now = 0;
            draw(WIDTH, false, false);
            CdLookFrame before = null, last = null;
            for (int frame = 1; frame <= 36; frame++) {
                now = frame * 1_000_000_000L / 60;
                provider.update();
                var f = provider.looks.frame(GameServices.graphics());
                String when = "stage " + stage + ", frame " + frame;
                if (last != null && !f.eye.equals(last.eye)) throw new AssertionError("The view moved in " + when + " from " + last.eye + " to " + f.eye);
                if (before != null) for (var a : f.actors) {
                    if (a.kind() != CdLookFrame.Kind.UFO) continue;
                    Double x = across(last, a.id()), earlier = across(before, a.id());
                    if (Math.abs(a.x() - 128) > WIDTH / 2) continue;
                    // Its first step from a standing start is measured by the next one.
                    if (x != null && x.equals(earlier)) continue;
                    if (x == null || earlier == null || Math.abs(a.x() - 2 * x + earlier) > 2.5) {
                        throw new AssertionError("Target " + a.id() + " jumped in " + when + ": " + earlier + ", " + x + ", " + a.x());
                    }
                    followed++;
                }
                before = last;
                last = f;
            }
        }
        if (followed < 60) throw new AssertionError("Hardly a target in sight: " + followed);
        config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
        System.out.println("Every display fades in once, in the disc's own order. The title and " + followed + " places of targets move evenly through it.");
    }

    private static Double across(CdLookFrame frame, int target) {
        for (var a : frame.actors) if (a.kind() == CdLookFrame.Kind.UFO && a.id() == target) return a.x();
        return null;
    }

    private static int darkest(byte[] picture, int channel) {
        int least = 255;
        for (int i = channel; i < picture.length; i += 4) least = Math.min(least, picture[i] & 255);
        return least;
    }

    /** One wait after another in a pause. What was saved there has to bring back the same picture. */
    private void pausedSteps() throws Exception {
        var config = GameServices.configuration();
        for (String display : List.of("3D_HIGH", "MODERN")) {
            config.setSessionOverride(provider.displaySetting(), display);
            provider.begin(SpecialStagePilot.entry(1));
            for (int frame = 0; frame < 460; frame++) {
                now = frame * 1_000_000_000L / 60;
                provider.handleInput(SpecialStagePilot.pad(provider.session().stage()), 0);
                provider.update();
                // Once every update has been on the screen, the clock of the display is in step with the stage.
                if (frame % 60 == 0 || frame > 400) draw(WIDTH, false, false);
            }
            provider.displayPaused(true);
            for (int step = 0; step < 4; step++) {
                if (step > 0) provider.update();
                byte[] seen = draw(WIDTH, false, false).clone();
                provider.restore(provider.capture());
                if (!samePicture(seen, draw(WIDTH, false, false))) {
                    throw new AssertionError("Restoring what was saved after " + step + " steps in a pause changed " + display);
                }
            }
            provider.displayPaused(false);
        }
        // A corner in a rail and the centre on a spring, in one update.
        var stage = provider.session().stage();
        stage.sonic().flags |= CdSpecialStageSonic.FLAG_BUMP;
        stage.sonic().routine = CdSpecialStageSonic.JUMP;
        stage.sonic().spriteYVel = -0x100000;
        var hits = CdMachineHit.observe(stage, null);
        if (hits.part() != CdCourse.Part.RAIL || hits.next() == null || hits.next().part() != CdCourse.Part.SPRING
                || hits.x() != hits.next().x() || hits.y() != hits.next().y()) {
            throw new AssertionError("One of two machines touched at once is missing: " + hits);
        }
        config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
    }

    /** A straight run into a rail. Compare a cold switch with an uninterrupted
     * Modern run on each of the three waits, then rewind from beyond the recoil. */
    private void pausedImpact() throws Exception {
        var config = GameServices.configuration();
        byte[][] warm = new byte[3][];
        for (int attempt = -1; attempt < 3; attempt++) {
            boolean cold = attempt >= 0;
            config.setSessionOverride(provider.displaySetting(), cold ? "ORIGINAL" : "MODERN");
            provider.begin(CdSpecialStageEntry.normal(0, 0));
            var game = provider.session();
            var player = game.stage().sonic();
            now = 0;
            draw(WIDTH, false, false);
            while (game.phase() != 0 || game.stage().stageInactive()
                    || player.routine != CdSpecialStageSonic.GROUND || game.titleX() <= 400) {
                if (game.frameCount() > 500) throw new AssertionError("No running start");
                now = (game.frameCount() + 1L) * 1_000_000_000L / 60;
                provider.update();
                if (!cold) draw(WIDTH, false, false);
            }
            player.x = 1650 << 16;
            player.y = 1616 << 16;
            player.yaw = 384 << 16;
            player.speed = 0xA00;
            int hit = -1;
            while (true) {
                now = (game.frameCount() + 1L) * 1_000_000_000L / 60;
                provider.update();
                if (game.frameCount() > 450) throw new AssertionError("No bumper contact");
                if (hit < 0 && (player.flags & CdSpecialStageSonic.FLAG_BUMP) != 0) hit = game.frameCount();
                // The contact first reaches the screen at the next update's sprite copy.
                int wait = hit < 0 ? -1 : game.frameCount() - hit - 4;
                if (!cold) {
                    byte[] seen = draw(WIDTH, false, false);
                    if (wait >= 0) warm[wait] = seen.clone();
                    if (wait == 2) break;
                } else if (wait == attempt) {
                    int row = game.frameCount();
                    provider.displayPaused(true);
                    config.setSessionOverride(provider.displaySetting(), "MODERN");
                    var coldPicture = draw(WIDTH, false, false);
                    if (!provider.shown().display().equals("MODERN") || !samePicture(warm[wait], coldPicture)) {
                        throw new AssertionError("Paused switch moved the impact on wait " + wait);
                    }
                    var frame = provider.looks.frame(GameServices.graphics());
                    var course = new CdCourse(game.stage().floor().pictures(), 0);
                    var contact = frame.tick.hits();
                    if (contact == null || contact.update() != frame.tick.update()) throw new AssertionError("Late hit");
                    var beam = contact.which(course);
                    if (beam == null || beam.part() != CdCourse.Part.RAIL) throw new AssertionError("Wrong beam");
                    var state = provider.capture();
                    provider.displayPaused(false);
                    for (int i = 0; i < 60; i++) {
                        now += 1_000_000_000L / 60;
                        provider.update();
                    }
                    for (var h = provider.looks.frame(GameServices.graphics()).tick.hits(); h != null; h = h.next()) {
                        if (h.update() == contact.update()) throw new AssertionError("Recoil never ended");
                    }
                    provider.displayPaused(true);
                    provider.restore(state);
                    byte[] restored = draw(WIDTH, false, false);
                    if (game.frameCount() != row || !samePicture(warm[wait], restored)
                            || !contact.equals(provider.looks.frame(GameServices.graphics()).tick.hits())) {
                        throw new AssertionError("Rewind lost the impact on wait " + wait);
                    }
                    if (wait == 2) {
                        // Rehearse on a second context. Check for objects left there, as well as visible changes.
                        var gm = GameServices.graphics();
                        provider.looks.colours(gm, frame);
                        try (var check = new StageLookCheck<>("CD Modern", () -> new CdModernLook(game),
                                provider.looks.sky(gm), true)) {
                            check.draw("Bumper hit", frame, new LookTarget(0, 0, 0, WIDTH, HEIGHT, WIDTH, 0, 1), true);
                        }
                    }
                    provider.displayPaused(false);
                    break;
                }
            }
        }
        config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
        System.out.println("A first paused switch and rewind held the same bumper hit on all three waits.");
    }

    // The final pass can round a colour one level either way on a freshly linked program.
    private static boolean samePicture(byte[] a, byte[] b) {
        for (int i = 0; i < a.length; i++) if (Math.abs((a[i] & 255) - (b[i] & 255)) > 1) return false;
        return true;
    }

    // During the fast turn the running stage is a whole UFO width ahead of
    // the screen. A first switch on pause, or so soon before it that the display has yet to appear, must keep the
    // picture being aimed at.
    private int pausedTurn(int until, int early) throws Exception {
        var config = GameServices.configuration();
        config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
        provider.begin(SpecialStagePilot.entry(2));
        scenery.reset();
        floor.reset();
        for (int row = 0; row <= until; row++) {
            provider.handleInput(SpecialStagePilot.pad(provider.session().stage()), 0);
            provider.update();
            if (row >= until - early && row < until) {
                config.setSessionOverride(provider.displaySetting(), "3D_HIGH");
                draw(WIDTH, false, false);
            }
        }
        config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
        provider.displayPaused(true);
        byte[] original = draw(WIDTH, false, false).clone();
        byte[] bare = draw(WIDTH, false, true).clone();
        config.setSessionOverride(provider.displaySetting(), "3D_HIGH");
        byte[] still = draw(WIDTH, false, false);
        int tested = 0, moved = 0;
        for (int i = 0; i < bare.length; i += 4) {
            if (Arrays.equals(bare, i, i + 4, original, i, i + 4)) continue;
            tested++;
            if (!Arrays.equals(still, i, i + 4, original, i, i + 4)) moved++;
        }
        if (tested == 0 || moved != 0) {
            throw new AssertionError("Switch " + early + " waits before the pause at " + until + " moved " + moved + "/" + tested + " sprite pixels");
        }
        provider.displayPaused(false);
        config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
        return tested;
    }

    private void stage(int number) throws Exception {
        provider.begin(SpecialStagePilot.entry(number));
        scenery.reset();
        floor.reset();
        var game = provider.session();
        var measurements = new CdLookMeasurements(game);
        var floorMap = game.stage().floor().pictures();
        var seen = new java.util.HashSet<CdLookMap.Cells>();
        var first = game.stage().floor();
        checkMap(first, floorMap.at(first.hazardAnimFrame() >> 1, first.fanAnimFrame() >> 1));
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY, "3D_HIGH");
        now = 0;
        draw(WIDTH, false, false);
        config.setSessionOverride(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY, "ORIGINAL");
        var frames = new ArrayList<CdLookFrame>();
        for (int row = 0; !game.ended(); row++) {
            if (row > 12000) throw new AssertionError("Stage " + number + " did not finish");
            now = (row + 1L) * 1_000_000_000L / 60;
            provider.handleInput(SpecialStagePilot.pad(game.stage()), 0);
            measurements.frame(provider::update);
            if (game.phase() == 2 && !game.ended()) {
                var live = game.stage().floor();
                var cells = floorMap.at(live.hazardAnimFrame() >> 1, live.fanAnimFrame() >> 1);
                if (seen.add(cells)) checkMap(live, cells);
            }
            if (!game.ended()) {
                var smooth = provider.looks.frame(GameServices.graphics());
                if (game.stage().updates() >= 3 && game.phase() == 2) {
                    copies++;
                    targets += measurements.smooth(smooth);
                }
            }
            // Check both the approach before the first sprite copy and the exit after deletion.
            if ((row == 20 || row == 308) && game.wideSprites(WIDTH).stream().noneMatch(p ->
                    p.x() > 320 && (p.tile() & 0x7FF) >= 0x516 && (p.tile() & 0x7FF) < 0x582)) {
                throw new AssertionError("Title cut short in stage " + number + ", row " + row);
            }
            if (row == 20 || row == 26 || row == 54 || row == 298 || row == 308
                    || row > 320 && row % 151 == 0 || measurements.crossing()) {
                byte[] all = draw(WIDTH, false, false).clone();
                checkWidths(all, measurements, number, row);
                if (row > 320) {
                    config.setSessionOverride(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY, "3D_HIGH");
                    byte[] high = draw(WIDTH, false, false).clone();
                    if (!provider.shown().display().equals("3D_HIGH")) throw new AssertionError("Display never opened");
                    checkCounters(WIDTH, all, high);
                    config.setSessionOverride(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY, "ORIGINAL");
                    // Suppress only the sprites. Count changes beyond the last
                    // possible dot of a piece that DrawObject could emit.
                    byte[] bare = draw(WIDTH, false, true);
                    checkSky(bare, high);
                    frames.add(provider.looks.frame(GameServices.graphics()));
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
        checkModernSky(number, frames);
        counters(SpecialStagePilot.entry(number));
    }

    /** It must look the same whether or not the display has been on all along. */
    private void checkModernSky(int number, List<CdLookFrame> frames) throws Exception {
        var screen = new LookTarget(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), 0, 0, WIDTH, HEIGHT, WIDTH, 0, 1);
        try (var check = new StageLookCheck<>("Sky of stage " + number, () -> new Sky(number),
                provider.looks.sky(GameServices.graphics()), true)) {
            for (int i = 0; i < frames.size(); i++) check.draw("Sky of stage " + number + ", picture " + i, frames.get(i), screen, i % 4 == 3);
            // Stage 1's light leans by such a number, stage 5's farther houses go a quarter faster, and stage 8 stands still.
            if (number == 1 || number == 5 || number == 8) return;
            // The planes have gone round after 512 dots. Nothing in the sky may look different then.
            var frame = frames.getFirst();
            byte[] once = check.draw("Sky of stage " + number, frame, screen, true);
            for (int i = 0; i < frame.scroll.length; i++) frame.scroll[i] += 512;
            byte[] again = check.draw("Sky of stage " + number + ", once round", frame, screen, true);
            int others = 0;
            for (int i = 0; i < once.length; i++) if (Math.abs((once[i] & 255) - (again[i] & 255)) > 8) others++;
            if (others > 200) throw new AssertionError(others + " other values once the sky of stage " + number + " has gone round");
        }
    }

    /** Modern's sky without the course that hides most of it. */
    private static final class Sky extends ModernStage<CdLookFrame, Sky.Scene> {
        private static final class Scene extends ModernScene<CdLookFrame> { }
        private final int stage;
        private CdModernSky sky;

        private Sky(int stage) { this.stage = stage; }

        @Override protected Scene newScene(LookArt art) { return new Scene(); }
        @Override protected void furnish(LookArt art) throws IOException { sky = new CdModernSky(scene, art, stage); }
        @Override protected int ground() { return 0; }
        @Override protected void gather() { }
        @Override protected void prepare() { sky.prepare(frame, target); }
        @Override protected void paint() {
            sky.draw(frame, target);
            sky.sea(frame, target, target.height);
        }
        @Override protected void write(LookTarget screen) { }
    }

    // Compare where the planes have reached the same columns. In particular,
    // rocks in the high-priority bands of B must come in front of the clouds.
    private void checkSky(byte[] bare, byte[] high) {
        var screen = provider.session().screen();
        var frame = provider.looks.frame(GameServices.graphics());
        for (int y = 24; y < 128; y++) {
            int front = screen.bInFront(y / 8) ? 1 : 0;
            if ((screen.scrollA[y] - frame.scroll[2 * y + front]) % 512 != 0
                    || (screen.scrollB[y] - frame.scroll[2 * y + 1 - front]) % 512 != 0) continue;
            pixels: for (int x = 0; x < WIDTH; x++) {
                int at = 4 * ((HEIGHT - 1 - y) * WIDTH + x);
                if (Arrays.equals(bare, at, at + 3, high, at, at + 3)) continue;
                for (var a : frame.actors) {
                    double u = (x + .5 - (WIDTH - 256) / 2 - a.x()) / a.scaleX() + a.image().originX;
                    double v = (y + .5 - a.y()) / a.scaleY() + a.image().originY;
                    // common/sprite.vert leaves one texel all round for the soft edge.
                    if (u >= -1 && u <= a.image().width + 1 && v >= -1 && v <= a.image().height + 1) continue pixels;
                }
                throw new AssertionError("Scenery at " + x + "," + y + " on stage " + (provider.getCurrentStage() + 1)
                        + ", update " + frame.tick.update());
            }
        }
    }

    private static void checkMap(CdStampFloor live, CdLookMap.Cells cells) {
        for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) {
            int stamp = live.stampAt(x * 32, y * 32);
            if (cells.entry(x, y) != stamp >>> 16 || cells.type(x, y) != (stamp & 255)
                    || cells.direction(x, y) != stamp >>> 29) {
                throw new AssertionError("Wrong map at " + x + "," + y + " step " + cells.hazard + "/" + cells.fan);
            }
        }
    }

    private void checkCounters(int width, byte[] original, byte[] smooth) {
        var frame = provider.looks.frame(GameServices.graphics());
        boolean redrawn = provider.shown().display().equals("MODERN");
        int checked = 0, missed = 0;
        for (var counter : frame.counters) {
            for (int i = 0; i < 64; i++) {
                if (counter.image().pixels[i] == 0) continue;
                int x = (width - 256) / 2 + (int) counter.x() + i % 8, y = (int) counter.y() + i / 8;
                int offset = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
                if (redrawn) {
                    // The fonts differ. Look for the yellow and white strokes within a dot of the originals.
                    if (!bright(original, offset)) continue;
                    if (!stroke(smooth, offset)) missed++;
                } else if (!Arrays.equals(original, offset, offset + 3, smooth, offset, offset + 3)) {
                    throw new AssertionError("Counter at " + x + "," + y + " on update " + frame.tick.update());
                }
                checked++;
            }
        }
        if (checked < 80 || missed * 20 > checked) throw new AssertionError("Missing HUD at " + width
                + ", checked " + checked + ", missed " + missed);
    }

    private static boolean bright(byte[] image, int i) {
        return (image[i] & 255) > 140 && (image[i + 1] & 255) > 140;
    }

    private static boolean stroke(byte[] image, int i) {
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            if (bright(image, i + 4 * (dy * WIDTH + dx))) return true;
        }
        return false;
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
        // A first switch while paused must work without
        // stepping the character, animations or timer to get the new picture.
        provider.displayPaused(true);
        var config = GameServices.configuration();
        for (int width : new int[]{320, 352, 400, 528, 800}) {
            for (String mode : List.of("EDGE", "NATIVE")) {
                config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, mode);
                byte[] middle = draw(width, false, false).clone();
                byte[] edge = draw(width, true, false).clone();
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
                for (String display : List.of("3D_LOW", "3D_MEDIUM", "3D_HIGH", "MODERN")) {
                    config.setSessionOverride(provider.displaySetting(), display);
                    checkCounters(width, middle, draw(width, false, false));
                    checkCounters(width, edge, draw(width, true, false));
                    if (!provider.shown().display().equals(display)) throw new AssertionError("Switch to " + display);
                }
                config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
            }
        }
        if (provider.session().frameCount() != 335) throw new AssertionError("Switch advanced the stage");
        config.setSessionOverride(provider.displaySetting(), "3D_HIGH");
        var state = provider.capture();
        byte[] paused = draw(WIDTH, true, false).clone();
        provider.displayPaused(false);
        for (int i = 0; i < 12; i++) provider.update();
        provider.restore(state);
        if (!Arrays.equals(paused, draw(WIDTH, true, false)) || !provider.shown().display().equals("3D_HIGH")) {
            throw new AssertionError("Restoring a paused stage changed its picture");
        }
        config.setSessionOverride(provider.displaySetting(), "ORIGINAL");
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
