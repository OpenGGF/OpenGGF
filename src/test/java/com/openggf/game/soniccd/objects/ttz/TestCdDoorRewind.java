package com.openggf.game.soniccd.objects.ttz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.shared.ObjHDoor;
import com.openggf.game.soniccd.objects.shared.SharedObjectCatalogue;
import com.openggf.game.soniccd.objects.shared.SharedSwitchFlags;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCdDoorRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);

    @Test
    void bigDoorRebuildsAllThreeCopiesWithTheirOriginalMotionAndLifetime() throws Exception {
        var disc = DISC.borrow();
        try (var game = new GameplayCaptureSession(SETTINGS)) {
            boot(game, disc, CdStagePayload.R42A);
            var door = approach(game, 0x25);
            GameServices.module().getGameService(SharedSwitchFlags.class).set(door.subtype(), 0x40);
            for (int i = 0; i < 24; i++) game.step(null);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var saved = rewind.capture();
            var expected = followPanels(game);
            assertEquals(3, expected.getFirst().size());
            assertTrue(expected.getLast().isEmpty());
            rewind.restore(saved);
            var replay = followPanels(game);
            for (int i = 0; i < expected.size(); i++) {
                assertEquals(expected.get(i), replay.get(i), "panel motion at step " + i);
            }
        }
    }

    private record Panel(int slot, int x, int y) { }

    private static List<List<Panel>> followPanels(GameplayCaptureSession game) {
        List<List<Panel>> frames = new ArrayList<>();
        for (int i = 0; i < 112; i++) {
            frames.add(GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(ObjBigDoorPanel.class::isInstance).map(ObjBigDoorPanel.class::cast)
                    .map(p -> new Panel(p.getSlotIndex(), p.getX(), p.getY())).toList());
            game.step(null);
        }
        return frames;
    }

    @Test
    void horizontalDoorBecomesSolidAgainOnTheSameTurn() throws Exception {
        var disc = DISC.borrow();
        try (var game = new GameplayCaptureSession(SETTINGS)) {
            boot(game, disc, CdStagePayload.R12A);
            var door = approach(game, SharedObjectCatalogue.constant(CdStagePayload.R12A, "hDoorId"));
            var player = game.player();
            player.setCentreX((short) door.x());
            player.setCentreY((short) door.y());
            player.setAir(true);
            player.setYSpeed((short) -0x300);
            for (int i = 0; i < 4; i++) game.step(null);
            assertEquals(4, routine(door));
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var saved = rewind.capture();
            int remaining = untilClosed(game, door);
            rewind.restore(saved);
            assertEquals(remaining, untilClosed(game, door));
        }
    }

    private static int untilClosed(GameplayCaptureSession game, ObjectSpawn door) {
        for (int i = 0; i < 64; i++) {
            if (routine(door) == 2) return i;
            game.step(null);
        }
        throw new AssertionError("door remained open");
    }

    private static int routine(ObjectSpawn door) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(ObjHDoor.class::isInstance).map(ObjHDoor.class::cast)
                .filter(o -> o.getX() == door.x() && o.getY() == door.y()).findFirst().orElseThrow().routine();
    }

    private static ObjectSpawn approach(GameplayCaptureSession game, int id) {
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var door = level.getObjects().stream().filter(s -> s.objectId() == id).findFirst().orElseThrow();
        game.player().setCentreX((short) (door.x() - 96));
        game.player().setCentreY((short) door.y());
        GameServices.camera().updatePosition(true);
        GameServices.level().getObjectManager().reset(GameServices.camera().getX());
        for (int i = 0; i < 3; i++) game.step(null);
        return door;
    }

    private static void boot(GameplayCaptureSession game, CdDiscDataSource disc, CdStagePayload stage)
            throws Exception {
        game.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                SonicCdZoneRegistry.actIndex(stage), SETTINGS);
        for (int i = 0; i < 90; i++) game.step(null);
    }
}
