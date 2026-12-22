package com.openggf.stageplay.runtime;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.mods.scene.host.SceneSurface;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.openggf.stageplay.StageplayDocument.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A camera key is the top-left of the authored picture at any width. Terrain, a Live actor and
 * its dialogue pointer must agree with the simulation at 320 and at 400, even when the player
 * prefers the NATIVE widescreen draw mode (a 320-pixel simulation camera with presentation-only
 * wings). Under that preference sprites were inset 40 pixels while the directed terrain was not.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestStageplayWidescreenAlignmentRom {
    private static final int CAMERA_X = 400, CAMERA_Y = 528, SETTLED = 45, HEIGHT = 224;
    private static final int BORDER = 0xffc7cbd1;
    private static final DialogueCue CUE = new DialogueCue("line", 0, 120, "hero", "", "Hi.", "skin", "",
            12, 10, 296, 60, "", List.of());

    record Shot(int[] picture, StageplayTimeline.Frame frame, StageplayTimeline.CameraPose camera, int pointerX) { }

    @Test void terrainActorAndPointerShareThePictureOriginAtNativeAndWideWidths() throws Exception {
        var narrowSeen = shot(320, true);
        var narrowHidden = shot(320, false);
        var wideSeen = shot(400, true);
        var wideHidden = shot(400, false);

        assertEquals(CAMERA_X, wideSeen.camera().x(), "the authored camera is inside the act; nothing is bounded");
        assertEquals(narrowSeen.camera(), wideSeen.camera());
        // Terrain: the first 320 columns of the wide picture are the native picture.
        int same = 0;
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < 320; x++)
            if (narrowHidden.picture()[y * 320 + x] == wideHidden.picture()[y * 400 + x]) same++;
        assertTrue(same >= 320 * HEIGHT * 99 / 100,
                "wide terrain must start at the camera key like the native picture: " + same + " of " + 320 * HEIGHT);

        for (var pair : List.of(new Shot[]{narrowSeen, narrowHidden}, new Shot[]{wideSeen, wideHidden})) {
            var seen = pair[0]; int width = seen.picture().length / HEIGHT;
            var actor = seen.frame().actors().getFirst();
            assertTrue(actor.visible());
            assertEquals(actor.x(), pair[1].frame().actors().getFirst().x(), "hiding is presentation only");
            int expected = (int) Math.round(actor.x() - seen.camera().x());
            int left = width, right = -1;
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < width; x++)
                if (seen.picture()[y * width + x] != pair[1].picture()[y * width + x]) {
                    left = Math.min(left, x); right = Math.max(right, x);
                }
            assertTrue(right >= left, "the actor must be drawn at width " + width);
            int drawn = (left + right) / 2;
            assertTrue(Math.abs(drawn - expected) <= 6,
                    "actor drawn at " + drawn + ", simulation puts it at " + expected + " (width " + width + ")");
            assertEquals(expected, seen.pointerX(), "the pointer aims at the simulated speaker (width " + width + ")");
        }
    }

    private static StageplayDocument scene(int width, boolean visible) {
        var source = new SetSource("s2", 0, 0, "", "");
        var skin = new DialogueSkin("skin", 0xfffff0cf, 0xffffd36a, 0xff101522, BORDER, 6, "", 0, true);
        return StageplayDocument.empty("s2", 0, 0, CAMERA_X, CAMERA_Y, width, HEIGHT).withSet(source)
                .withDurationFrames(120)
                .withCamera(List.of(new CameraKey(0, CAMERA_X, CAMERA_Y, 1, Interpolation.HOLD)))
                .withWorldCommands(List.of(new WorldCommand("clear", 0, WorldCommandKind.CLEAR_OBJECTS, "", ObjectTarget.none())))
                .withActors(List.of(new Actor("hero", "Sonic", "s2", "sonic", List.of(
                        new ActorKey(0, 520, 600, 0, -1, Facing.RIGHT, visible, 1, Interpolation.HOLD)))))
                .withPuppets(List.of(new PuppetTrack("hero", true, 0, List.of())))
                .withDialogueSkins(List.of(skin))
                .withDialogue(List.of(CUE));
    }

    /** The production export path: a document-sized boot, an adopted world, then picture and overlay. */
    private static Shot shot(int width, boolean visible) throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable().toPath();
        var document = scene(width, visible);
        try (var library = SceneRomLibrary.open(Map.of("s2", rom));
             var boot = new HeadlessGameBoot(width, HEIGHT, width, HEIGHT, 320, 224)) {
            boot.setBootToTitle(true);
            boot.boot(RomByteReader.fromRom(library.source("s2").rom().orElseThrow()), "widescreen alignment", 0, 0);
            var config = GameServices.configuration();
            try (var resources = new StageplayResources(library, false);
                 var surface = new SceneSurface();
                 var grabber = new GlReadPixelsGrabber(width, HEIGHT)) {
                // The player's own preference; Stageplay pictures must not depend on it.
                config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
                resources.validate(document);
                resources.setLiveWorld(StageplayLiveWorld.adoptOffline(library, SessionManager.getCurrentGameplayMode()));
                StageplayTimeline.Frame frame = null;
                for (int at = 0; at <= SETTLED; at++)
                    frame = resources.resolveFrame(document, StageplayTimeline.sample(document, at));
                resources.drawLiveWorld(frame);
                int[] picture = argb(grabber.grab(), width);
                var resolved = frame;
                surface.record(width, HEIGHT, canvas -> StageplayDialogueRenderer.draw(document, resolved, canvas, resources));
                int tipY = CUE.y() + CUE.height() - 1 + 8;
                int pointerX = surface.recordedFrame().stream()
                        .filter(op -> op.image() == null && op.tint() == BORDER && op.y0() == tipY && op.x1() - op.x0() == 1)
                        .mapToInt(op -> (int) op.x0()).findFirst().orElse(Integer.MIN_VALUE);
                return new Shot(picture, frame, resources.pictureCamera(frame.camera()), pointerX);
            } finally {
                config.clearSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE);
            }
        }
    }

    private static int[] argb(byte[] rgba, int width) {
        int[] pixels = new int[width * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < width; x++) {
            int i = ((HEIGHT - 1 - y) * width + x) * 4;
            pixels[y * width + x] = 0xff000000 | (rgba[i] & 255) << 16 | (rgba[i + 1] & 255) << 8 | rgba[i + 2] & 255;
        }
        return pixels;
    }
}
