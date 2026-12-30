package com.openggf.tests.trace.s2;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic2.Sonic2SpecialStageProvider;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.trace.SpecialStageRunObjectsPassBinder;
import com.openggf.trace.SpecialStageTraceData;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.glClear;

/**
 * The half-pipe as drawn, against the retail ROM. The checksums are of BizHawk's own pictures for
 * these recorded passes ({@code tools/bizhawk/capture_native_references.py} with this recording's
 * movie), as 256x224 pixels of 0-14 color levels. The four greys that stars cycle through count as
 * one color, because that clock starts at power-on.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestS2SpecialStageNativePictures {
    private static final Map<Integer, String> CONSOLE = new TreeMap<>(Map.of(
            157, "3e98bea3",    // the first picture, once the fade from white is over
            520, "d24cd587",    // a straight: pattern 0 closes the studs
            617, "e066a4c3",    // into a turn, sky scrolling
            2246, "0fc15b69",   // a turn with rings
            2321, "9dd40271",   // over a rise, sky scrolling down
            2378, "78ad5d57",   // the top of the rise
            2961, "81b6f9fb",   // a mirrored drop
            3048, "48af7779")); // the last picture of two rings' sparkles

    @Test
    void picturesMatchTheConsole() throws Exception {
        Path directory = Path.of("src/test/resources/traces/s2/special_stage");
        SpecialStageTraceData trace = SpecialStageTraceData.load(directory);
        Map<Integer, String> drawn = new LinkedHashMap<>();
        try (HeadlessGameBoot boot = new HeadlessGameBoot(320, 224, 320, 224);
             GlReadPixelsGrabber grabber = new GlReadPixelsGrabber(320, 224)) {
            var config = GameServices.configuration();
            config.clearSessionOverrides();
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            boot.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0);
            var harness = new S2SpecialStageReplayHarness(directory.resolve(trace.metadata().sourceBk2()),
                    trace.metadata().bk2FrameOffset(), trace.metadata().specialStageIndex());
            int finish = trace.stageFinishedObservedFrame().orElseThrow();
            var passes = new SpecialStageRunObjectsPassBinder(trace.runObjectsEndSnapshots(), trace.frameCount(),
                    row -> !trace.getFrame(row).lag() || row == finish, trace.metadata().bk2FrameOffset(),
                    harness.movieFrames());
            int entry = AbstractS2SpecialStageTraceReplayTest.specialStageEntryFrame(trace);
            int paced = AbstractS2SpecialStageTraceReplayTest.passPacingStart(trace, Integer.MAX_VALUE);
            int terminal = AbstractS2SpecialStageTraceReplayTest.terminalPreStartPassSequence(trace);
            for (int row = 0; drawn.size() < CONSOLE.size(); row++) {
                boolean lag = trace.getFrame(row).lag();
                var completed = passes.passesForObservation(row);
                if (row >= paced) harness.stepPasses(completed, terminal, lag, row);
                else if (lag) harness.stepLagRow();
                else if (row >= entry) harness.stepFrame(row);
                else harness.stepIdleRow(false);
                // The game also draws behind the white screen, where the level's palette is still loaded.
                boolean behindWhite = row < 157 && !stage().isEntryFadeToWhiteActive();
                String picture = behindWhite || CONSOLE.containsKey(row) ? draw(grabber) : null;
                if (CONSOLE.containsKey(row)) drawn.put(row, picture);
            }
        }
        assertEquals(CONSOLE.toString(), drawn.toString());
    }

    private static Sonic2SpecialStageProvider stage() {
        return (Sonic2SpecialStageProvider) GameServices.module().getSpecialStageProvider();
    }

    private static String draw(GlReadPixelsGrabber grabber) throws Exception {
        var stage = stage();
        GameServices.graphics().setViewport(0, 0, 320, 224);
        stage.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        GameServices.camera().setX((short) 0);
        GameServices.camera().setY((short) 0);
        stage.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(320));
        stage.draw();
        GameServices.graphics().flush();
        byte[] picture = grabber.grab(); // RGBA, bottom line first
        CRC32 sum = new CRC32();
        for (int y = 0; y < 224; y++) {
            for (int x = 32; x < 288; x++) {
                int at = ((223 - y) * 320 + x) * 4;
                int r = level(picture[at]), g = level(picture[at + 1]), b = level(picture[at + 2]);
                boolean star = r == g && g == b && r >= 8;
                sum.update(star ? 15 : r);
                sum.update(star ? 15 : g);
                sum.update(star ? 15 : b);
            }
        }
        return String.format("%08x", sum.getValue());
    }

    private static int level(byte channel) {
        return Math.round((channel & 255) * 14 / 255f);
    }
}
