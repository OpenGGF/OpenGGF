package com.openggf.game.soniccd.objects.boss.wwz;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageCatalogue;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.zones.wwz.WwzStageState;
import com.openggf.level.objects.ObjectManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioral rewind checks for Wacky Workbench act 3's boss stage RAM ({@link WwzBossRam}: {@code boss_flags},
 * {@code boss_started}, {@code boss_music}, {@code Level/_Definitions.inc:314-316}, {@code Main CPU Variables.inc:185}).
 *
 * <p>Verifies that restoring to a capture taken before {@code WwzBossRam} binds (or after boss objects spawn but before
 * any RAM write) clears the stage RAM so {@code ObjSonic_CheckBouncyFloor} still launches Sonic at {@code -$1600}, and
 * that restoring back into the boss fight restores the bound RAM and replays Eggman identically.
 */
class TestWwzBossRamRewind {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final int BLOCK_ID_MASK = 0x7FF;
    private static final int BOUNCE_BLOCK_ID = 0x21F;
    private static final int FLOOR_BOUNCE_Y_SPEED = -0x1600;
    private static final int LAYOUT_ROW_MASK = 0xF;
    private static final int LAYOUT_COLUMN_MASK = 0x7F;
    private static final int CHUNK_BYTES = 0x200;

    @Test
    void r63cRestoresBeforeBossRamBindingAndBackToFight() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R63C);
            var levels = GameServices.level();
            var level = (CdLevel) levels.getCurrentLevel();
            var objects = levels.getObjectManager();
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var art = (CdObjectArtProvider) GameServices.module().getObjectArtProvider();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);

            int[] bounceSpot = findBouncyFloorPosition(level, art.image(), sonic);
            assertNotNull(bounceSpot, "R63C must contain a reachable bouncy floor block ($21F)");

            // Capture before any boss object spawns or binds WwzBossRam.
            assertNull(art.zoneArt(WwzBossRam.class), "WwzBossRam must not exist before boss objects bind it");
            assertEquals(0, WwzStageState.bossFlags(level), "boss_flags starts cleared");
            var snapBeforeBind = rewind.capture();

            // Enter the arena so WwzConductor and WwzBossEggman bind and mutate WwzBossRam.
            enterBossFight(runner, objects, camera, sonic);
            WwzBossRam ram = art.zoneArt(WwzBossRam.class);
            assertNotNull(ram, "boss encounter must create and bind WwzBossRam");
            int fightFlags = ram.flags();
            int fightStarted = ram.fight();
            assertEquals(6, fightFlags & 0x0F, "EggmanInitialize sets boss_flags low nibble to 6");
            assertNotEquals(0, fightFlags & 0x10, "EggmanInitialize sets boss_flags bit 4");
            assertEquals(fightFlags, WwzStageState.bossFlags(level), "stage signals must serve live boss_flags");
            assertEquals(6, fightStarted, "EggmanInitialize sets boss_started to 6");
            assertTrue(ram.music(), "EggmanEnterBattle sets boss_music");
            assertTrue(GameServices.gameState().isScreenLocked(), "boss_started locks right extension");

            var snapInFight = rewind.capture();
            List<FightSample> expectedFight = recordFight(runner, objects, level, ram, 30);

            // Stepping on a bouncy floor during the fight is suppressed by nonzero boss_flags.
            parkSonic(sonic, bounceSpot[0], bounceSpot[1]);
            runner.stepIdleFrames(1);
            assertNotEquals(FLOOR_BOUNCE_Y_SPEED, sonic.getYSpeed(),
                    "nonzero boss_flags suppresses ObjSonic_CheckBouncyFloor");

            // First restore: back to before WwzBossRam existed or bound.
            rewind.restore(snapBeforeBind);
            assertNull(findEggman(objects), "Eggman must not exist at the pre-binding capture");
            assertEquals(0, WwzStageState.bossFlags(level), "boss_flags must clear on restore before RAM binding");
            assertEquals(0, WwzStageState.bossFlagsAfterObjects(level));
            assertEquals(0, ram.flags(), "WwzBossRam.flags must clear on restore before RAM binding");
            assertEquals(0, ram.fight(), "WwzBossRam.fight must clear on restore before RAM binding");
            assertFalse(ram.music(), "WwzBossRam.music must clear on restore before RAM binding");
            assertFalse(ram.playerKilled(), "WwzBossRam.playerKilled must clear on restore before RAM binding");
            assertNull(ram.captureState(), "cleared WwzBossRam must capture canonically equal to unbound RAM");
            assertEquals(snapBeforeBind.get("soniccd.zonesignals"), rewind.capture().get("soniccd.zonesignals"),
                    "zone signals snapshot after restore before binding must equal the original capture");
            assertFalse(GameServices.gameState().isScreenLocked());

            // Bouncy floor must launch Sonic at -$1600 again (the failure mode in R63C-climb/death/defeat/hit).
            parkSonic(sonic, bounceSpot[0], bounceSpot[1]);
            runner.stepIdleFrames(1);
            assertEquals(FLOOR_BOUNCE_Y_SPEED, sonic.getYSpeed(),
                    "restored pre-boss R63C must launch Sonic from the bouncy floor");
            assertTrue(sonic.getAir(), "bouncy floor launch sets air flag");
            assertTrue(sonic.getRolling(), "bouncy floor launch sets rolling flag");
            assertEquals(0x710, camera.getMaxYTarget(), "LevEvents_WWZ uses $710 bottom target when bit 4 is clear");

            // Second restore: jump directly back into the boss fight snapshot.
            rewind.restore(snapInFight);
            assertEquals(fightFlags, ram.flags(), "restoring back to fight must restore boss_flags");
            assertEquals(fightFlags, WwzStageState.bossFlags(level),
                    "stage signals must stay bound to WwzBossRam when restoring back to fight");
            assertEquals(fightStarted, ram.fight(), "restoring back to fight must restore boss_started");
            assertTrue(ram.music(), "restoring back to fight must restore boss_music");
            assertTrue(GameServices.gameState().isScreenLocked());
            assertNotNull(findEggman(objects), "Eggman must be recreated on restore back to fight");
            assertTrue(objects.getActiveObjects().stream().anyMatch(o -> o instanceof WwzBossMachine && !o.isDestroyed()),
                    "boss machine must be recreated on restore back to fight");
            assertEquals(expectedFight, recordFight(runner, objects, level, ram, 30),
                    "boss fight must replay identically after restoring before binding and back to fight");
        }
    }

    @Test
    void r63dPreWriteConductorCaptureClearsMutatedBossRamOnRestore() throws Exception {
        var disc = DISC.borrow();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            var runner = bootStage(boot, disc, CdStagePayload.R63D);
            var levels = GameServices.level();
            var level = (CdLevel) levels.getCurrentLevel();
            var objects = levels.getObjectManager();
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var art = (CdObjectArtProvider) GameServices.module().getObjectArtProvider();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);

            int[] bounceSpot = findBouncyFloorPosition(level, art.image(), sonic);
            assertNotNull(bounceSpot, "R63D must contain a reachable bouncy floor block ($21F)");

            // Place Sonic left of ConductorTrackPlayer's $930 threshold so boss pieces spawn with cleared RAM.
            parkSonic(sonic, 0x900, 0x620);
            camera.updatePosition(true);
            objects.reset(camera.getX());
            runner.stepIdleFrames(2);
            assertTrue(objects.getActiveObjects().stream().anyMatch(o -> o instanceof WwzConductor && !o.isDestroyed()),
                    "approach conductor must be active before $930");
            assertEquals(0, WwzStageState.bossFlags(level), "boss_flags must stay 0 before X $930");

            var snapPreWrite = rewind.capture();

            enterBossFight(runner, objects, camera, sonic);
            WwzBossRam ram = art.zoneArt(WwzBossRam.class);
            assertNotNull(ram);
            assertNotEquals(0, ram.flags(), "boss encounter mutates boss_flags");
            assertEquals(6, ram.fight(), "boss encounter mutates boss_started");
            assertTrue(ram.music(), "boss encounter sets boss_music");

            rewind.restore(snapPreWrite);
            assertEquals(0, WwzStageState.bossFlags(level), "boss_flags must restore to 0");
            assertEquals(0, ram.flags());
            assertEquals(0, ram.fight());
            assertFalse(ram.music());
            assertFalse(ram.playerKilled());

            parkSonic(sonic, bounceSpot[0], bounceSpot[1]);
            runner.stepIdleFrames(1);
            assertEquals(FLOOR_BOUNCE_Y_SPEED, sonic.getYSpeed(),
                    "restored pre-write R63D must launch Sonic from the bouncy floor");
        }
    }

    private static void enterBossFight(HeadlessTestRunner runner, ObjectManager objects,
                                       com.openggf.camera.Camera camera, AbstractPlayableSprite sonic) {
        parkSonic(sonic, 0xAA0, 0x620);
        camera.updatePosition(true);
        objects.reset(camera.getX());
        // Trigger EggmanWaitForPlayer ($A80) and wait through EggmanWaitForFade ($78 frames) into EggmanEnterBattle.
        WwzBossEggman eggman = null;
        for (int i = 0; i < 160; i++) {
            parkSonic(sonic, 0xAA0, 0x620);
            runner.stepIdleFrames(1);
            eggman = findEggman(objects);
            if (eggman != null && eggman.routine() >= 4) break;
        }
        assertNotNull(eggman, "Eggman must be active in the arena");
        assertTrue(eggman.routine() >= 4, "Eggman must reach EggmanEnterBattle (routine 4+)");
    }

    private static List<FightSample> recordFight(HeadlessTestRunner runner, ObjectManager objects,
                                                 CdLevel level, WwzBossRam ram, int frames) {
        var samples = new ArrayList<FightSample>(frames);
        for (int i = 0; i < frames; i++) {
            runner.stepIdleFrames(1);
            WwzBossEggman eggman = findEggman(objects);
            assertNotNull(eggman, "Eggman must remain active on frame " + i);
            samples.add(new FightSample(
                    eggman.routine(), eggman.xWord(), eggman.yWord(), eggman.floor(),
                    ram.flags(), ram.fight(), ram.music(), WwzStageState.bossFlags(level),
                    GameServices.camera().getMaxYTarget()));
        }
        return samples;
    }

    private static WwzBossEggman findEggman(ObjectManager objects) {
        for (var obj : objects.getActiveObjects()) {
            if (obj instanceof WwzBossEggman boss && !boss.isDestroyed()) return boss;
        }
        return null;
    }

    private static HeadlessTestRunner bootStage(HeadlessGameBoot boot, CdDiscDataSource disc, CdStagePayload stage)
            throws Exception {
        boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(stage),
                SonicCdZoneRegistry.actIndex(stage));
        var level = (CdLevel) GameServices.level().getCurrentLevel();
        var runner = new HeadlessTestRunner(GameServices.camera().getFocusedSprite());
        for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) {
            runner.stepIdleFrames(1);
        }
        assertFalse(level.flags().ctrlLocked, stage + " control must unlock after title card");
        return runner;
    }

    private static int[] findBouncyFloorPosition(CdLevel level, CdStageImage image, AbstractPlayableSprite sonic) {
        int chunksOffset = image.offsetOf(image.u32(CdStageCatalogue.entry(level.payload()).levelDataIndex() + 8));
        int maxX = Math.min(level.getMap().getWidth() * 256, 0x900);
        int maxY = level.getMap().getHeight() * 256;
        int footOffset = sonic.getYRadius() + 2;
        for (int y = 0x80; y < maxY - 0x20; y += 16) {
            for (int x = 0x80; x < maxX - 0x20; x += 16) {
                int centreX = x + 8;
                int centreY = y - footOffset + 8;
                if (centreY < 0x60) continue;
                int left = blockAt(level, image, chunksOffset, centreX - sonic.getXRadius(), centreY + footOffset);
                int right = blockAt(level, image, chunksOffset, centreX + sonic.getXRadius(), centreY + footOffset);
                int above = blockAt(level, image, chunksOffset, centreX, centreY);
                if (left == BOUNCE_BLOCK_ID && right == BOUNCE_BLOCK_ID && above != BOUNCE_BLOCK_ID) {
                    return new int[] {centreX, centreY};
                }
            }
        }
        return null;
    }

    private static int blockAt(CdLevel level, CdStageImage image, int chunksOffset, int x, int y) {
        int row = ((y & 0xFFFF) >> 8) & LAYOUT_ROW_MASK;
        int column = ((x & 0xFFFF) >> 8) & LAYOUT_COLUMN_MASK;
        int chunk = 0;
        if (row < level.getMap().getHeight() && column < level.getMap().getWidth()) {
            chunk = level.getMap().getValue(0, column, row) & 0x7F;
        }
        if (chunk == 0) return image.u16(chunksOffset) & BLOCK_ID_MASK;
        int cell = (((y & 0xFFFF) >> 4) & 0xF) * 0x20 + (((x & 0xFFFF) >> 4) & 0xF) * 2;
        return image.u16(chunksOffset + (chunk - 1) * CHUNK_BYTES + cell) & BLOCK_ID_MASK;
    }

    private static void parkSonic(AbstractPlayableSprite sonic, int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
        sonic.setXSpeed((short) 0);
        sonic.setYSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setAir(false);
        sonic.setRolling(false);
        sonic.setHurt(false);
        sonic.setDead(false);
    }

    private record FightSample(int routine, int eggmanX, int eggmanY, int floor,
                               int ramFlags, int ramFight, boolean ramMusic, int stageFlags, int maxYTarget) { }
}
