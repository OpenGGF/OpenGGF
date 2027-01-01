package com.openggf.camera;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.save.RuntimeSaveCapture;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SaveReason;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.level.LevelDisplayWidth;
import com.openggf.level.spawn.PlacementViewportWidth;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceCharacterState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestFillScreenReplay {
    @Test
    void refittingAfterRewindPreservesEmeraldHillPlayAndSave(@TempDir Path saves) throws Exception {
        var play = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var config = GameServices.configuration();
        var saved = new EnumMap<SonicConfiguration, Object>(SonicConfiguration.class);
        var keys = List.of(SonicConfiguration.DISPLAY_ASPECT, SonicConfiguration.WIDESCREEN_DRAW_MODE,
                SonicConfiguration.SCREEN_WIDTH_PIXELS);
        for (var key : keys) {
            if (config.hasSessionOverride(key)) saved.put(key, config.getConfigValue(key));
        }
        try {
            // EDGE is the saved default. Its fixed-preset behaviour must survive switching back.
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
            fit(play, 320);
            play.stepIdleFrames(12);
            var rewind = play.gameplayMode().getRewindRegistry();
            var start = rewind.capture();
            var expected = run(play);
            var originalSlot = save(play, saves.resolve("native"));
            assertTrue(expected.getLast().cameraX() > expected.getFirst().cameraX());
            assertTrue(expected.stream().anyMatch(frame -> frame.rings() > 0));

            rewind.restore(start);
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "FILL_SCREEN");
            fit(play, 496);
            var actual = run(play);
            for (int i = 0; i < expected.size(); i++) {
                assertEquals(expected.get(i), actual.get(i), "After input " + (i + 1));
            }
            assertArrayEquals(originalSlot, save(play, saves.resolve("fill")));
            config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 400);
            play.camera().refreshViewportDimensions(config);
            assertEquals(400, play.camera().getWidth());
        } finally {
            keys.forEach(config::clearSessionOverride);
            saved.forEach(config::setSessionOverride);
            play.camera().refreshViewportDimensions(config);
            LevelDisplayWidth.refresh(GameServices.level());
        }
    }

    private static byte[] save(HeadlessTestFixture play, Path root) throws IOException {
        var config = GameServices.configuration();
        var team = new SelectedTeam(ActiveGameplayTeamResolver.resolveMainCharacterCode(config),
                ActiveGameplayTeamResolver.resolveSidekicks(config));
        var slot = SaveSessionContext.forSlot("s2", 1, team, 0, 0);
        var saves = new SaveManager(root);
        slot.requestSave(SaveReason.PROGRESSION_SAVE, RuntimeSaveCapture.capture(play.gameplayMode(), slot),
                GameServices.module().getSaveSnapshotProvider(), saves);
        assertTrue(saves.readSlotSummary("s2", 1).isLoadable());
        return Files.readAllBytes(root.resolve("s2/slot1.json"));
    }

    private static void fit(HeadlessTestFixture play, int width) {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
        play.camera().refreshViewportDimensions(config);
        LevelDisplayWidth.refresh(GameServices.level());
        assertEquals(width, play.camera().getPresentationWidth());
        assertEquals(320, play.camera().getWidth());
        assertEquals(320, PlacementViewportWidth.simulation());
    }

    private static List<Frame> run(HeadlessTestFixture play) {
        var result = new ArrayList<Frame>();
        var objects = GameServices.level().getObjectManager();
        for (int frame = 0; frame < 240; frame++) {
            play.stepFrame(false, false, false, true, frame >= 90 && frame < 113);
            var admitted = objects.getActiveObjects().stream()
                    .map(o -> new Active(o.getClass(), o.getX(), o.getY())).toList();
            result.add(new Frame(TraceCharacterState.fromSprite(play.sprite()), play.sprite().getRingCount(),
                    play.camera().getX(), play.camera().getY(), admitted));
        }
        return result;
    }

    private record Active(Class<?> type, int x, int y) { }
    private record Frame(TraceCharacterState player, int rings, int cameraX, int cameraY, List<Active> objects) { }
}
