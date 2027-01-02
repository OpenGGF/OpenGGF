package com.openggf.level.objects;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.objects.Sonic1SwingingPlatformObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1SwingingPlatformObjectInstance.SwingChainLinkChild;
import com.openggf.graphics.SpritePresentation.Tile;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestDormantSwing {
    private static final int PIVOT = 7360; // SBZ2, over the approach to the exit

    @Test
    void extraWidthMatchesEveryLiveTileAtTheSameSwingPhase() throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, 7520, 1420,
                null, false, false, null, null, false, 50, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 5, 1, settings);
            for (int i = 0; i < 150; i++) session.step(null);

            var level = GameServices.level();
            var objects = level.getObjectManager();
            var layer = objects.dormantLayer;
            var swing = layer.poses().stream().filter(p -> p.spawn().x() == PIVOT
                    && p.frames()[0].instance() instanceof Sonic1SwingingPlatformObjectInstance)
                    .findFirst().orElseThrow();
            int slot = DormantObjectLayer.SLOT_BASE + layer.poses().indexOf(swing);
            var right = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R");
            assertNotNull(objects.getActiveObjectForRewind(swing.spawn()));
            for (int i = 0; i < 180 && objects.getActiveObjectForRewind(swing.spawn()) != null; i++) {
                session.step(right);
            }

            int unload = level.getFrameCounter();
            var frames = new ArrayList<List<Tile>>();
            for (int i = 0; i < 12; i++) {
                assertFalse(objects.getActiveObjects().stream().anyMatch(TestDormantSwing::member));
                frames.add(dormant(layer, slot));
                session.step(right);
            }
            assertNotEquals(frames.getFirst(), frames.getLast(), "swing stopped outside the loading window");

            // Rewind past the approach and stay put. The real slots now survive
            // at exactly the same times as the stand-in pictures above.
            session.holdLiveRewind(true);
            for (int i = 0; i < 96 && level.getFrameCounter() > unload - 60; i++) session.step(null);
            session.holdLiveRewind(false);
            assertTrue(level.getFrameCounter() < unload);
            for (int i = 0; i < 96 && level.getFrameCounter() < unload; i++) session.step(null);
            assertEquals(unload, level.getFrameCounter());
            for (var expected : frames) {
                assertTrue(dormant(layer, slot).isEmpty(), "double draw");
                var members = objects.getActiveObjects().stream().filter(TestDormantSwing::member).toList();
                assertEquals(9, members.size()); // ball, seven links and anchor
                var live = SpritePresentationRenderer.prepare(GameServices.graphics(), 0, 0,
                        () -> members.forEach(o -> o.appendRenderCommands(List.of())));
                assertEquals(live.tiles(), expected);
                session.step(null);
            }
        }
    }

    private static boolean member(ObjectInstance object) {
        return (object instanceof Sonic1SwingingPlatformObjectInstance || object instanceof SwingChainLinkChild)
                && object.getOutOfRangeReferenceX() == PIVOT;
    }

    private static List<Tile> dormant(DormantObjectLayer layer, int slot) {
        var graphics = GameServices.graphics();
        var emissions = layer.withDormantEmissions(3, graphics, List.of());
        return SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            for (var e : emissions) if (e.slot() == slot) e.draw().run();
        }).tiles();
    }
}
