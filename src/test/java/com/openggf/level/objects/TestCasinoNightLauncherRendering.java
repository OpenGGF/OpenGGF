package com.openggf.level.objects;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.game.sonic2.objects.LauncherSpringObjectInstance;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.level.render.ObjectSpriteCapture;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestCasinoNightLauncherRendering {
    private static final int X = 0x1A30, Y = 0x428;

    @Test
    void actTwoLauncherHeadStaysInFrontOfItsCoilUnderLoadAndOnRelease() throws Exception {
        var actual = capture(true, true);
        var empty = capture(false, false);
        var head = capture(true, false);
        var coil = capture(false, true);
        int loaded = 0, returning = 0;
        for (var entry : actual.entrySet()) {
            int step = entry.getKey();
            int count = overlap(entry.getValue(), empty.get(step), head.get(step), coil.get(step), step);
            if (step < 192) loaded += count;
            else returning += count;
        }
        assertTrue(loaded > 0, "Need distinct overlapping head and coil colours during compression");
        assertTrue(returning > 0, "Need a visible overlap during release");
    }

    // Each service collects one immutable picture. Run the same inputs for each
    // isolation pass so the observer can suppress pieces at collection time.
    private static Map<Integer, int[]> capture(boolean head, boolean coil) throws Exception {
        var frames = new LinkedHashMap<Integer, int[]>();
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, X, 0x3D0);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_CNZ, 1, settings);
            var art = GameServices.level().getObjectRenderManager();
            var vert = art.getSheet(Sonic2ObjectArtKeys.LAUNCHER_SPRING_VERT);
            var diag = art.getSheet(Sonic2ObjectArtKeys.LAUNCHER_SPRING_DIAG);
            assertNotEquals(vert.getFrame(2).pieces(), vert.getFrame(3).pieces());
            // REV01 obj85_b.asm points both diagonal coil frames to Map_obj85_b_0028.
            assertEquals(diag.getFrame(2).pieces(), diag.getFrame(3).pieces());
            var sampled = new HashSet<Integer>();
            int sample = -1, compression = 0;
            try (var grabber = new GlReadPixelsGrabber(320, 224)) {
                for (int i = 0; i < 206; i++) {
                    boolean jump = i >= 38 && i < 192;
                    var input = new Bk2FrameInput(i, jump ? AbstractPlayableSprite.INPUT_JUMP : 0,
                            jump ? InputActionMasks.ACTION_A : 0, false, "");
                    if (sample < 0) {
                        session.step(input);
                    } else {
                        // The preceding RunObjects pass reaches the screen at this wait.
                        if (head && coil) session.step(input);
                        else selectPieces(compression, head, coil, () -> session.step(input));
                        session.renderFrame();
                        frames.put(sample, pixels(grabber));
                        session.renderFrame();
                        assertArrayEquals(frames.get(sample), pixels(grabber), "Drawing must not advance the spring");
                        sample = -1;
                    }
                    if (i == 191) assertEquals(0x41A, session.player().getCentreY());
                    if (i == 193) assertEquals(-0x1800, session.player().getYSpeed());
                    if (i < 38) continue;
                    var slot = GameServices.level().getObjectManager()
                            .activeObjectsOfType(LauncherSpringObjectInstance.class).stream()
                            .map(LauncherSpringObjectInstance::nativeDisplaySlot)
                            .filter(s -> s.x() == X && s.multiSprite().children().getFirst().y() == Y + 32)
                            .findFirst().orElseThrow();
                    int depression = slot.y() - Y;
                    if ((jump && (depression == 15 || depression == 16 || depression == 24 || depression == 32)
                            && sampled.add(depression)) || (i >= 192 && i <= 196)) {
                        sample = i;
                        compression = depression;
                    }
                }
            }
            assertEquals(Set.of(15, 16, 24, 32), sampled);
            assertEquals(9, frames.size());
            return frames;
        }
    }

    private static int overlap(int[] actual, int[] empty, int[] head, int[] coil, int step) {
        int count = 0;
        for (int i = 0; i < actual.length; i++) {
            if (head[i] != empty[i] && coil[i] != empty[i] && coil[i] != head[i]) {
                assertEquals(head[i], actual[i], "Head behind coil at step " + step + ", pixel " + i);
                count++;
            }
        }
        return count;
    }

    // Suppress just this spring's selected mapping in otherwise identical native draws.
    private static void selectPieces(int depression, boolean head, boolean coil, Runnable step) {
        var renderer = GameServices.level().getObjectRenderManager()
                .getRenderer(Sonic2ObjectArtKeys.LAUNCHER_SPRING_VERT);
        ObjectSpriteCapture.observe(draw -> {
            if (draw.renderer() == renderer && draw.x() == X) {
                int pose = draw.defaultPose();
                if (pose == 2 || pose == 3) {
                    assertEquals(Y + 32, draw.y());
                    assertEquals(depression >= 16 ? 3 : 2, pose);
                    if (!coil) return;
                } else {
                    assertEquals(Y + depression, draw.y());
                    if (!head) return;
                }
            }
            draw.nativeDraw().run();
        }, ignored -> {}, step);
    }

    private static int[] pixels(GlReadPixelsGrabber grabber) {
        var rgba = new int[320 * 224];
        ByteBuffer.wrap(grabber.grab()).asIntBuffer().get(rgba);
        return rgba;
    }
}
