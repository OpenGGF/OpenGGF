package com.openggf.game.sonic3k.events;

import com.openggf.game.GameServices;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.Sonic3kLevelTriggerManager;
import com.openggf.game.sonic3k.Sonic3kWaterDataProvider;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.objects.CutsceneKnucklesCnz2BInstance;
import com.openggf.game.sonic3k.objects.MGZTriggerPlatformObjectInstance;
import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.*;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kEventLimits {
    @Test
    void cameraRectangleOnlyGatesEntryToTheSecondKnucklesScene() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_CNZ, 1).build();
        fixture.stepIdleFrames(2);
        var camera = GameServices.camera();
        var player = camera.getFocusedSprite();
        camera.setFrozen(true);
        camera.setY((short) 0x990);
        camera.setX((short) 0x46E1);
        player.setCentreX((short) 0x4760);
        player.setCentreY((short) 0xA00);
        fixture.stepIdleFrames(3);
        var scenes = GameServices.level().getObjectManager().activeObjectsOfType(CutsceneKnucklesCnz2BInstance.class);
        assertEquals(1, scenes.size());
        var knuckles = scenes.getFirst();
        try {
            knuckles.update(1, player);
            assertEquals(0, knuckles.getRoutine());
            assertFalse(knuckles.isDestroyed());

            camera.setX((short) 0x46E0);
            knuckles.update(2, player);
            assertTrue(player.isControlLocked());
            assertEquals(2, knuckles.getRoutine());

            // One pixel past the entry rectangle, still looking at the same encounter.
            camera.setX((short) 0x46E1);
            player.setCentreX((short) 0x4728);
            player.setAir(true);
            knuckles.update(3, player);
            knuckles.update(4, player);
            assertEquals(AbstractPlayableSprite.INPUT_RIGHT, player.getForcedInputMask());
            player.setCentreX((short) 0x4760);
            knuckles.update(5, player);
            assertEquals(0, player.getForcedInputMask());
            assertEquals(6, knuckles.getRoutine());
            for (int tick = 6; tick < 512 && !knuckles.isDestroyed(); tick++) {
                if (knuckles.getRoutine() == 0xE) camera.setY((short) (knuckles.getY() - 0x161));
                knuckles.snapshotPreUpdatePosition();
                knuckles.update(tick, player);
            }
            assertTrue(knuckles.isDestroyed(), "running scene releases the shaft walk");
            assertFalse(player.isControlLocked());
            assertEquals(0, player.getForcedInputMask());
        } finally {
            knuckles.releasePlayersForVisualDirection();
            CutsceneKnucklesCnz2BInstance.clearActiveInstanceForTests();
        }
    }

    @Test
    void returningToTheWaterGateAfterRestoreRearmsTheShake() {
        var events = load(ZONE_AIZ, 1).getAizEvents();
        var water = events.waterSystem();
        var triggers = Sonic3kLevelTriggerManager.snapshot();
        try {
            Sonic3kLevelTriggerManager.clearAll(0);
            water.setWaterLevelTarget(ZONE_AIZ, 1, 0x528);
            var before = water.capture();
            for (int pass = 0; pass < 2; pass++) {
                water.restore(before);
                Sonic3kLevelTriggerManager.clearAll(0);
                water.updateDynamic(ZONE_AIZ, 1, 0x284F, 0x500);
                assertEquals(0, water.getShakeTimer(ZONE_AIZ, 1));
                water.updateDynamic(ZONE_AIZ, 1, 0x2850, 0x500);
                // WaterSystem ticks the new 180-frame timer in this same pass.
                assertEquals(179, water.getShakeTimer(ZONE_AIZ, 1));
                assertEquals(0x618, water.getWaterLevelTarget(ZONE_AIZ, 1));
            }
        } finally {
            Sonic3kLevelTriggerManager.restore(triggers);
        }
    }

    @Test
    void seamlessKnucklesWaterBypassesBothCameraGates() throws Exception {
        var events = load(ZONE_AIZ, 1).getAizEvents();
        var water = events.waterSystem();
        var provider = new Sonic3kWaterDataProvider();
        var triggers = Sonic3kLevelTriggerManager.snapshot();
        try {
            assertFalse(provider.hasWater(ZONE_AIZ, 1, PlayerCharacter.KNUCKLES, false));
            water.loadForLevelFromProvider(provider, events.rom(), ZONE_AIZ, 1, PlayerCharacter.KNUCKLES, true);
            assertTrue(water.hasWater(ZONE_AIZ, 1));
            events.setAiz2ResizeRoutine(0x14);
            events.camera().setX((short) 0x1040);
            events.update(1, 1);
            assertEquals(0xF80, water.getWaterLevelTarget(ZONE_AIZ, 1));
            events.camera().setX((short) 0x11A0);
            events.update(1, 2);
            assertEquals(0x820, events.camera().getMaxYTarget());
            Sonic3kLevelTriggerManager.clearAll(0);
            for (int x = 0x284F; x <= 0x2851; x++) {
                water.updateDynamic(ZONE_AIZ, 1, x, 0x500);
                assertEquals(0xF80, water.getWaterLevelTarget(ZONE_AIZ, 1));
                assertFalse(Sonic3kLevelTriggerManager.testAny(0));
                assertEquals(0, water.getShakeTimer(ZONE_AIZ, 1));
            }

            events.camera().setMaxYTarget((short) 0x5DA);
            water.updateDynamic(ZONE_AIZ, 1, 0x3B60, 0x500);
            assertFalse(Sonic3kLevelTriggerManager.testAny(0));
            water.updateDynamic(ZONE_AIZ, 1, 0x3B5F, 0x500);
            assertTrue(Sonic3kLevelTriggerManager.testAny(0));
            assertEquals(0x618, water.getWaterLevelTarget(ZONE_AIZ, 1));
        } finally {
            Sonic3kLevelTriggerManager.restore(triggers);
        }
    }

    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    private Sonic3kLevelEventManager load(int zone, int act) {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(zone, act).build();
        fixture.stepIdleFrames(2);
        return (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
    }

    @Test
    void deathStopsBattleshipFallbackButKeepsOrdinaryScroll() {
        var events = load(ZONE_AIZ, 1).getAizEvents();
        var camera = events.camera();
        events.setAiz2ResizeRoutine(0x10);
        events.setBattleshipAutoScrollActiveRaw(true);
        events.setBattleshipSpawned(true);
        events.setBattleshipWrapX(0x4600);
        camera.setX((short) 0x41A0);
        events.update(1, 1);
        assertEquals(0x41A4, camera.getX());
        events.spriteManager().getMainPlayable().setDead(true);
        events.update(1, 2);
        assertEquals(0x41A4, camera.getX());
        assertEquals(4, events.getBattleshipSmoothScrollX());
    }

    @Test
    void deathBlocksOnlyTheInitialFireApproach() {
        var events = load(ZONE_AIZ, 0).getAizEvents();
        events.setFireSequencePhaseOrdinal(1);
        events.setFireBgCopyFixed(0);
        events.setFireRiseSpeed(0);
        events.spriteManager().getMainPlayable().setDead(true);
        int wave = events.getFireWavePhase();
        events.update(0, 1);
        assertEquals(0, events.getFireBgCopyFixed());
        assertNotEquals(wave, events.getFireWavePhase());
        events.setFireRiseSpeed(1);
        events.update(0, 2);
        assertTrue(events.getFireRiseSpeed() > 1);
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 0x18})
    void resizeWaitsForPriorArtBeforeQueueingTheBattleship(int routine) throws Exception {
        var events = load(ZONE_AIZ, 1).getAizEvents();
        events.setAiz2ResizeRoutine(routine);
        events.camera().setX((short) (routine == 8 ? 0x3C00 : 0x3B80));
        events.moduleKosQueue().queue(events.rom(), Sonic3kConstants.ART_KOSM_AIZ2_BOMBERSHIP_ADDR,
                Sonic3kConstants.ART_TILE_AIZ2_BOMBERSHIP);
        assertTrue(events.moduleKosQueue().modulesLeft());
        events.update(1, 1);
        assertEquals(routine, events.getAiz2ResizeRoutine());
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 0x18})
    void bossPaletteChangesOnResizeBeforeTerrainIsReady(int routine) throws Exception {
        var events = load(ZONE_AIZ, 1).getAizEvents();
        var rom = events.rom();
        int pointer = Sonic3kConstants.PAL_POINTERS_ADDR + 0x30 * Sonic3kConstants.PAL_POINTER_ENTRY_SIZE;
        int line = (rom.read16BitAddr(pointer + 4) & 0xFF) / 32;
        var expected = new Palette();
        expected.fromSegaFormat(rom.readBytes(rom.read32BitAddr(pointer) & 0xFFFFFF, 32));
        var level = GameServices.level().getCurrentLevel();
        events.setAiz2ResizeRoutine(routine);
        int gate = routine == 8 ? 0x3C00 : 0x3B80;
        events.camera().setX((short) (gate - 1));
        events.update(1, 1);
        assertEquals(routine, events.getAiz2ResizeRoutine());
        assertFalse(level.getPalette(line).dataEquals(expected));
        events.camera().setX((short) gate);
        events.update(1, 2);
        assertEquals(routine + 2, events.getAiz2ResizeRoutine());
        assertTrue(events.moduleKosQueue().modulesLeft());
        assertTrue(level.getPalette(line).dataEquals(expected));
    }

    @Test
    void tunnelRefreshOnlyRaisesTheUpperLimitAndStopsAt380() {
        var events = load(ZONE_CNZ, 0).getCnzEvents();
        var camera = events.camera();
        events.forceBackgroundRoutine(Sonic3kCNZEvents.BG_FG_REFRESH_2);
        camera.setMinY((short) 0x1C0);
        for (int y : new int[] {0x280, 0x240, 0x400}) {
            camera.setY((short) y);
            events.update(0, 1);
            assertEquals(y == 0x400 ? 0x380 : 0x280, camera.getMinY());
        }
    }

    @Test
    void retreatReleasesTheCeilingAfterTheSecondQuakeLock() {
        var events = load(ZONE_MGZ, 1).getMgzEvents();
        var camera = events.camera();
        camera.setX((short) 0x3100);
        camera.setMinX((short) 0x3000);
        camera.setMinY((short) 0);
        camera.setMaxY((short) 0x1E0);
        camera.setY((short) 0x1E0);
        events.setQuakeEventRoutine(8);
        var player = camera.getFocusedSprite();
        player.setCentreX((short) 0x31FF);
        events.update(1, 1);
        assertEquals(0x1E0, camera.getMinY());
        player.setCentreX((short) 0x3200);
        events.update(1, 2);
        assertEquals(0x1DF, camera.getMinY());
        events.update(1, 3);
        assertEquals(0x1DD, camera.getMinY());
    }

    @Test
    void chunkCompletionReleasesOnlyTheRightWall() {
        var events = load(ZONE_MGZ, 1).getMgzEvents();
        var camera = events.camera();
        camera.setMinX((short) 0x3000);
        camera.setMinXTarget((short) 0x3000);
        camera.setMaxX((short) 0x3400);
        events.setChunkEventRoutine(8);
        events.setChunkReplaceIndex(0x5C);
        events.update(1, 1);
        events.update(1, 2);
        assertEquals(0x6000, camera.getMaxX());
        assertEquals(0x3000, camera.getMinX());
        assertEquals(0x3000, camera.getMinXTarget());
    }

    @ParameterizedTest
    @ValueSource(ints = {0x1D, 0x2F})
    void verticalPlatformReadsTheLiveLowBitWithoutADashSlot(int subtype) {
        load(ZONE_MGZ, 0);
        int index = subtype & 15;
        var triggers = Sonic3kLevelTriggerManager.snapshot();
        try {
            Sonic3kLevelTriggerManager.clearAll(index);
            var manager = GameServices.level().getObjectManager();
            var platform = manager.createDynamicObject(() -> new MGZTriggerPlatformObjectInstance(
                    new ObjectSpawn(128, 128, 0x57, subtype, 0, false, 128)));
            platform.update(1, null);
            assertEquals(128, platform.getY());
            Sonic3kLevelTriggerManager.setBit(index, 0);
            platform.update(2, null);
            assertEquals(128 + (subtype >> 4), platform.getY());
        } finally {
            Sonic3kLevelTriggerManager.restore(triggers);
        }
    }
}
