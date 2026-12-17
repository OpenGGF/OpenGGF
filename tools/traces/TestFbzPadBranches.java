package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileApplier;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.route.InputProgram;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Compare P1 input changes on the two fresh Flying Battery team routes.
 * Origin: repairing the 528 and 800 pixel movies after the TechnoSqueek
 * range correction in December 2026. Run as a single test in a fresh JVM.
 * Inputs: the verified S3K ROM, fbz.act (1 or 2), fbz.width in pixels,
 * fbz.movie (BK2), fbz.begin and fbz.end (zero-based, end excluded),
 * fbz.trials (one row per alternative), fbz.output (a new CSV file).
 * Each whitespace-separated edit is start=frames:hexMask[,frames:hexMask...].
 * Trial zero plays the original. Each subsequent line starts from the same
 * snapshot. Use "-" to repeat the original as a restore control.
 * Only buttons are changed. Check any chosen result again from a cold boot.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestFbzPadBranches {
    @Test
    void compareInputs() throws Exception {
        int act = Integer.parseInt(System.getProperty("fbz.act"));
        int width = Integer.parseInt(System.getProperty("fbz.width"));
        int begin = Integer.parseInt(System.getProperty("fbz.begin"));
        int end = Integer.parseInt(System.getProperty("fbz.end"));
        var aspect = Arrays.stream(WidescreenAspect.values()).filter(a -> a.pixelWidth() == width)
                .findFirst().orElseThrow();
        var rows = new Bk2MovieLoader().load(Path.of(System.getProperty("fbz.movie"))).getFrames();
        assertTrue(act == 1 || act == 2);
        assertTrue(begin >= 0 && begin < end && end <= rows.size());
        int[] pad = rows.stream().mapToInt(row -> {
            if (row.p1StartPressed() || row.p2StartPressed() || row.p2InputMask() != 0)
                throw new IllegalArgumentException("Expected solo P1 movement and jump with no Start");
            return row.p1InputMask();
        }).toArray();
        var trials = Files.readAllLines(Path.of(System.getProperty("fbz.trials")));
        var config = GameServices.configuration();
        var saved = new EnumMap<SonicConfiguration, Object>(SonicConfiguration.class);
        for (var key : SonicConfiguration.values()) {
            if (config.hasSessionOverride(key)) saved.put(key, config.getConfigValue(key));
        }
        var graphics = GameServices.graphics();
        int x = graphics.getViewportX(), y = graphics.getViewportY();
        int w = graphics.getViewportWidth(), h = graphics.getViewportHeight();
        try (var out = Files.newBufferedWriter(Path.of(System.getProperty("fbz.output")),
                StandardOpenOption.CREATE_NEW)) {
            config.clearSessionOverrides();
            new LaunchProfileApplier(config).apply(new LaunchProfile(false, "off", false,
                    aspect.name(), "sonic", "tails"), MasterTitleScreen.GameEntry.SONIC_3K);
            config.resolveDisplayAspect();
            GameServices.crossGameFeatures().resetState();
            SessionManager.clear();
            TestEnvironment.activeGameplayMode();
            var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_FBZ, act - 1)
                    .withFreshLevelStartLifecycle().build();
            graphics.setViewport(0, 0, width, 224);
            var level = GameServices.level();
            assertEquals(width, fixture.camera().getWidth());
            assertTrue(level.consumePendingInitialProcessSpritesPass());
            for (int i = 0; i < begin; i++) {
                InputProgram.step(fixture, pad[i]);
                if (fixture.sprite().getDead() || level.getCurrentZone() != Sonic3kZoneIds.ZONE_FBZ
                        || level.getCurrentAct() != act - 1) fail("Trial starts after the route ended at " + i);
            }
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var snapshot = rewind.capture();
            out.write("trial,input,buttons,x,y,xSub,ySub,vx,vy,groundSpeed,air,rolling,hurt,dead,rings,"
                    + "tailsX,tailsY,cameraX,cameraY,rideId,act,requestedZone\n");
            for (int trial = 0; trial <= trials.size(); trial++) {
                int[] inputs = pad;
                if (trial != 0) {
                    rewind.restore(snapshot);
                    inputs = edited(pad, begin, end, trials.get(trial - 1).strip());
                }
                var player = fixture.sprite();
                var tails = GameServices.sprites().getSidekicks().getFirst();
                for (int i = begin; i < end; i++) {
                    InputProgram.step(fixture, inputs[i]);
                    var ride = level.getObjectManager().getRidingObject(player);
                    int id = ride == null || ride.getSpawn() == null ? -1 : ride.getSpawn().objectId();
                    out.write(trial + "," + i + "," + Integer.toHexString(inputs[i]) + ","
                            + (player.getCentreX() & 0xffff) + "," + (player.getCentreY() & 0xffff) + ","
                            + player.getXSubpixelRaw() + "," + player.getYSubpixelRaw() + ","
                            + player.getXSpeed() + "," + player.getYSpeed() + "," + player.getGSpeed() + ","
                            + player.getAir() + "," + player.getRolling() + "," + player.isHurt() + ","
                            + player.getDead() + "," + level.getLevelGamestate().getRings() + ","
                            + (tails.getCentreX() & 0xffff) + "," + (tails.getCentreY() & 0xffff) + ","
                            + fixture.camera().getX() + "," + fixture.camera().getY() + ","
                            + id + "," + level.getCurrentAct() + "," + level.getRequestedZone() + "\n");
                    if (player.getDead() || level.getCurrentAct() != act - 1
                            || level.getRequestedZone() == Sonic3kZoneIds.ZONE_SOZ) break;
                }
            }
        } finally {
            config.clearSessionOverrides();
            saved.forEach(config::setSessionOverride);
            config.resolveDisplayAspect();
            graphics.setViewport(x, y, w, h);
            GameServices.crossGameFeatures().resetState();
        }
    }

    private static int[] edited(int[] original, int begin, int end, String line) {
        if (line.equals("-")) return original;
        int[] copy = original.clone();
        for (String edit : line.split("\\s+")) {
            var parts = edit.split("=", 2);
            if (parts.length != 2) throw new IllegalArgumentException("Expected start=program in " + edit);
            int pos = Integer.parseInt(parts[0]);
            for (var run : InputProgram.parse(parts[1])) {
                int mask = run.mask();
                if (pos < begin || run.frames() < 1 || run.frames() > end - pos
                        || (mask & ~0x1f) != 0 || (mask & 3) == 3 || (mask & 12) == 12)
                    throw new IllegalArgumentException("Invalid pad or edit outside trial window in " + edit);
                Arrays.fill(copy, pos, pos + run.frames(), mask);
                pos += run.frames();
            }
        }
        return copy;
    }
}
