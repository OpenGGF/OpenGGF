package com.openggf.game.soniccd.objects.boss.mmz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.zones.mmz.MmzStageSignals;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The opening boss door draws block 0 into plane A over the arena (loc_20B7A0, objects/r8/boss_door.asm:79-90,
 * {@code PlaceBlock} r8/stage_draw_3c.asm:398-428), wiping the pipes behind the doors from the picture while the
 * layout and collision keep them.
 */
class TestMmzBossDoorPlane {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int DOOR_X = 0xF00;
    private static final int DOOR_Y = 0x180;

    @ParameterizedTest
    @EnumSource(value = CdStagePayload.class, names = {"R83C", "R83D"})
    void openingDoorClearsTheVisibleArenaFromPlaneAOnly(CdStagePayload payload) throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var levels = GameServices.level();
            var level = (CdLevel) levels.getCurrentLevel();
            var signals = MmzStageSignals.of(sonic.currentGameModule(), level);
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);

            sonic.setCentreX((short) DOOR_X);
            sonic.setCentreY((short) 0x1CC);
            camera.updatePosition(true);
            levels.getObjectManager().reset(camera.getX());
            runner.stepIdleFrames(2);
            assertEquals(2, doors(), "both door halves are out");

            int blank = level.getChunk(0).getPatternDesc(0, 0).get();
            List<int[]> pipes = new ArrayList<>();
            int[] window = drawnWindow();
            for (int x = 0xE00; x < 0x1010; x += 0x10) {
                for (int y = DOOR_Y - 0x60; y < DOOR_Y + 0x60; y += 0x10) {
                    if (x >= window[0] && x <= window[2] && y >= window[1] && y <= window[3] && levels.getForegroundTileDescriptorAtWorld(x, y) != blank) {
                        pipes.add(new int[] {x, y, levels.getForegroundTileDescriptorAtWorld(x, y)});
                    }
                }
            }
            assertFalse(pipes.isEmpty(), "the layout draws pipes over the arena before the door opens");
            for (int[] p : pipes) assertEquals(p[2], levels.getForegroundTileDescriptorFromTilemapAtWorld(p[0], p[1]));
            byte[] layout = layoutBytes(level);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var closed = rewind.capture();
            signals.setBossStarted(0x80);
            for (int i = 0; i < 0x90 && doors() > 0; i++) runner.stepIdleFrames(1);
            assertEquals(0, doors(), "both halves despawn after 17 columns");
            assertTrue(java.util.Arrays.equals(window, drawnWindow()), "the camera stays put");

            for (int[] p : pipes) {
                assertEquals(blank, levels.getForegroundTileDescriptorFromTilemapAtWorld(p[0], p[1]),
                        "plane A shows block 0 at " + Integer.toHexString(p[0]) + "," + Integer.toHexString(p[1]));
                assertEquals(p[2], levels.getForegroundTileDescriptorAtWorld(p[0], p[1]), "layout keeps its block");
            }
            assertTrue(java.util.Arrays.equals(layout, layoutBytes(level)), "layout and collision untouched");

            var open = rewind.capture();
            rewind.restore(closed);
            for (int[] p : pipes) assertEquals(p[2], levels.getForegroundTileDescriptorFromTilemapAtWorld(p[0], p[1]));
            rewind.restore(open);
            for (int[] p : pipes) assertEquals(blank, levels.getForegroundTileDescriptorFromTilemapAtWorld(p[0], p[1]));

            // The scroll redraws a block from the layout once it has left the drawn window.
            sonic.setCentreX((short) 0x600);
            camera.updatePosition(true);
            runner.stepIdleFrames(1);
            sonic.setCentreX((short) DOOR_X);
            sonic.setCentreY((short) 0x1CC);
            camera.updatePosition(true);
            runner.stepIdleFrames(1);
            for (int[] p : pipes) assertEquals(p[2], levels.getForegroundTileDescriptorFromTilemapAtWorld(p[0], p[1]));
        }
    }

    /** CheckBlockVisible (r8/stage_draw_3c.asm:432-457): one block beyond each edge of the 320x224 screen. */
    private static int[] drawnWindow() {
        var camera = GameServices.camera();
        int x = camera.getX() & 0xFFFF;
        int y = camera.getY() & 0xFFFF;
        return new int[] {(x & ~0xF) - 0x10, (y & ~0xF) - 0x10, (x + 0x150) & ~0xF, (y + 0xF0) & ~0xF};
    }

    private static long doors() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(MmzBossDoor.class::isInstance).count();
    }

    private static byte[] layoutBytes(CdLevel level) {
        var map = level.getMap();
        byte[] bytes = new byte[map.getWidth() * map.getHeight()];
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) bytes[y * map.getWidth() + x] = (byte) map.getValue(0, x, y);
        }
        return bytes;
    }
}
