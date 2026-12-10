package com.openggf.tests;

import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.session.LevelEntryProvenance;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.DestroyedEggPrisonObjectInstance;
import com.openggf.game.sonic2.objects.PointsObjectInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CPZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.level.Level;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.level.objects.AbstractPointsObjectInstance;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.boss.BossChildComponent;
import com.openggf.level.objects.boss.BossExplosionObjectInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.logging.Logger;

import static com.openggf.level.SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestS2BossRushSeamlessSpike {
    private static final int EHZ = 0;
    private static final int CPZ = 1;
    private static final int ACT_2 = 1;
    // Flat ground on the far side of the last gap, 24px before the lock with a 320px camera.
    private static final int CPZ_ENTRY_X = 0x2AA8;
    private static final int CPZ_ENTRY_Y = 0x04EC;
    private static final int CPZ_APPROACH_CAMERA_X = 0x2680;
    private static final int CPZ_LOCK_CAMERA_X = 0x2A20;
    // LevEvents_CPZ2_Routine2 writes 1 to Current_Boss_ID. Obj5D is the separate object ID.
    private static final int CPZ_CURRENT_BOSS_ID = 1;
    private static final int CPZ_BOSS_SPAWN_DELAY = 0x5A;

    @Test
    void keepsGroundAndHorizontalSpeedOnTheInstallFrame() {
        var cutover = enterCpz();
        var player = cutover.fixture().sprite();
        assertEquals(cutover.groundSpeed(), player.getGSpeed(), "ground speed on install frame");
        assertEquals(cutover.xSpeed(), player.getXSpeed(), "X velocity on install frame");
    }

    @Test
    void keepsRingsAndTheLiveShieldOnTheInstallFrame() {
        var cutover = enterCpz();
        var player = cutover.fixture().sprite();
        assertEquals(17, player.getRingCount(), "rings on install frame");
        assertTrue(player.hasShield(), "shield flag on install frame");
        assertEquals(ShieldType.BASIC, player.getShieldType(), "shield type on install frame");
        assertNotNull(player.getShieldObject(), "shield has an object owner");
        assertTrue(activeObjects().contains(player.getShieldObject()), "shield is registered in CPZ");
    }

    @Test
    void cameraReanchorsInsideCpzAndFollowsThePlayer() {
        var fixture = enterCpz().fixture();
        var camera = fixture.camera();
        Level level = GameServices.level().getCurrentLevel();
        assertSame(fixture.sprite(), camera.getFocusedSprite());
        assertTrue(camera.getX() >= level.getMinX() && camera.getX() <= level.getMaxX(),
                "camera X in CPZ bounds");
        assertTrue(camera.getY() >= level.getMinY() && camera.getY() <= level.getMaxY(),
                "camera Y in CPZ bounds");
        short arrivalX = camera.getX();
        assertTrue(arrivalX < CPZ_LOCK_CAMERA_X, "camera arrives before the CPZ lock gate");
        for (int i = 0; i < 3; i++) {
            runRight(fixture);
        }
        assertTrue(camera.getX() > arrivalX, "camera scrolls with the running player");
    }

    @Test
    void cpzRoutinesWaitForBothCameraGatesThenLockAndSpawnTheBoss() {
        var fixture = enterCpz().fixture();
        var events = levelEvents().getCpzEventsForTest();
        assertEquals(0, events.getEventRoutine(), "CPZ begins in its initial routine");
        assertFalse(events.isCpzWaterTriggered(), "CPZ water event begins untriggered");
        assertFalse(GameServices.gameState().isBossDefeatedFlag(), "EHZ defeat flag was cleared");
        runToCpzLock(fixture);

        assertEquals(CPZ_LOCK_CAMERA_X, fixture.camera().getMinX(), "arena minimum X");
        assertEquals(CPZ_LOCK_CAMERA_X, fixture.camera().getMaxX(), "arena maximum X");
        assertEquals(CPZ_CURRENT_BOSS_ID, GameServices.gameState().getCurrentBossId(), "CPZ arena boss ID");
        // The event writes bounds after scrolling. The next camera update clamps X to them.
        fixture.stepIdleFrames(1);
        assertEquals(CPZ_LOCK_CAMERA_X, fixture.camera().getX(), "first scroll after the lock clamps camera X");
        fixture.stepIdleFrames(CPZ_BOSS_SPAWN_DELAY - 2);
        assertEquals(4, events.getEventRoutine(), "routine waits the full spawn delay");
        assertFalse(hasObject(Sonic2CPZBossInstance.class), "no CPZ boss before the delay expires");
        fixture.stepIdleFrames(1);
        assertEquals(6, events.getEventRoutine(), "CPZ enters the active boss routine");
        assertTrue(hasObject(Sonic2CPZBossInstance.class), "native CPZ boss spawned");
        assertEquals(CPZ_LOCK_CAMERA_X, fixture.camera().getX(), "camera stays locked");
    }

    @Test
    @Disabled("S2 Boss Rush seamless spike report: persistent EHZ boss body survives the cross-zone reload")
    void leavesNoEhzBossBodyInCpz() {
        var cutover = enterCpz();
        assertFalse(activeObjects().contains(cutover.boss()), "EHZ boss body carried into CPZ");
    }

    @Test
    void leavesNoEhzBossChildrenOrTransientObjectsInCpz() {
        var departure = prepareEhz();
        var objects = GameServices.level().getObjectManager();
        var player = departure.fixture().sprite();
        var pointsSpawn = new ObjectSpawn(player.getCentreX(), player.getCentreY(),
                Sonic2ObjectIds.POINTS, 0, 0, false, 0);
        var points = objects.createDynamicObjectWithReservedSlot(
                () -> new PointsObjectInstance(pointsSpawn, objects.getObjectServices(), 100));
        assertTrue(activeObjects().contains(points), "EHZ score popup live before switch");
        assertTrue(hasObject(BossExplosionObjectInstance.class), "EHZ boss explosion live before switch");

        installCpz(departure);
        var remaining = activeObjects();
        assertAll(
                () -> assertTrue(departure.children().stream().noneMatch(remaining::contains),
                        "EHZ boss children carried into CPZ"),
                () -> assertFalse(hasObject(BossExplosionObjectInstance.class), "EHZ boss explosion carried into CPZ"),
                () -> assertFalse(hasObject(ExplosionObjectInstance.class), "EHZ explosion carried into CPZ"),
                () -> assertFalse(hasObject(AbstractPointsObjectInstance.class), "EHZ score object carried into CPZ"));
    }

    @Test
    @Disabled("S2 Boss Rush seamless spike report: persistent EHZ egg prison end checker survives the reload")
    void leavesNoEhzPrisonOrPrisonComponentsInCpz() {
        var departure = prepareEhz();
        // The placed capsule initializes its component slots even before the escape reveals it.
        runRight(departure.fixture());
        var prisonGraph = activeObjects().stream()
                .filter(object -> object.getSpawn() != null && object.getSpawn().objectId() == Sonic2ObjectIds.EGG_PRISON)
                .toList();
        assertEquals(4, prisonGraph.size(), "EHZ capsule body, button, lock and end checker before switch");

        installCpz(departure);
        var survivors = prisonGraph.stream().filter(activeObjects()::contains)
                .map(object -> object.getClass().getSimpleName()).toList();
        assertTrue(survivors.isEmpty(), "EHZ egg prison components carried into CPZ: " + survivors);
        assertFalse(hasObject(DestroyedEggPrisonObjectInstance.class), "destroyed EHZ prison carried into CPZ");
    }

    @Test
    void publishesTheCpzPalette() {
        boot(CPZ, CPZ_ENTRY_X, CPZ_ENTRY_Y);
        int[] expected = zonePalette(GameServices.level().getCurrentLevel());
        var cutover = enterCpz();
        assertFalse(Arrays.equals(expected, cutover.sourcePalette()), "cold CPZ palette differs from EHZ");
        assertArrayEquals(expected, zonePalette(GameServices.level().getCurrentLevel()),
                "live CPZ palette matches a cold CPZ load");
    }

    @Test
    @Disabled("S2 Boss Rush seamless spike report: reload retains EHZ boss art and omits CPZ Grabber art")
    void replacesEhzArtWithCpzArt() {
        boot(CPZ, CPZ_ENTRY_X, CPZ_ENTRY_Y);
        assertNotNull(GameServices.level().getObjectRenderManager().getRenderer(Sonic2ObjectArtKeys.GRABBER),
                "cold CPZ has Grabber art");
        enterCpz();
        var renderers = GameServices.level().getObjectRenderManager();
        assertAll(
                () -> assertNull(renderers.getRenderer(Sonic2ObjectArtKeys.EHZ_BOSS), "EHZ boss art survived"),
                () -> assertNotNull(renderers.getRenderer(Sonic2ObjectArtKeys.GRABBER), "CPZ Grabber art is missing"));
    }

    @Test
    void playsCpzMusicThenFadesAtLockAndStartsBossMusicAtSpawn() {
        var fixture = enterCpz().fixture();
        assertMusic(Sonic2Music.CHEMICAL_PLANT);
        long fadesBeforeLock = GameServices.audio().musicFadeOutCount();

        runToCpzLock(fixture);
        assertEquals(fadesBeforeLock + 1, GameServices.audio().musicFadeOutCount(), "music fade at arena lock");
        fixture.stepIdleFrames(CPZ_BOSS_SPAWN_DELAY - 1);
        assertFalse(hasObject(Sonic2CPZBossInstance.class), "boss music waits for the spawn");
        var music = GameServices.audio().captureLogicalSnapshot().presentation().activeMusic();
        assertTrue(music == null || music.musicId() != Sonic2Music.BOSS.id, "boss music before CPZ boss spawn");
        fixture.stepIdleFrames(1);
        assertMusic(Sonic2Music.BOSS);
    }

    @Test
    void switchesOnTheNextFrameWithoutScreenFadeOrErrors() {
        var cutover = enterCpz();
        assertEquals(0, cutover.errors(), "error-level logs during the seamless switch");
        assertFalse(cutover.fixture().runtime().getFadeManager().isActive(), "no screen fade on install");
    }

    @Test
    void reportsSynchronousInstallFrameTime() {
        for (int i = 0; i < 3; i++) {
            enterCpz();
        }
        long[] samples = new long[7];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = enterCpz().installNanos();
        }
        Arrays.sort(samples);
        System.out.printf("S2 EHZ2 to CPZ2 install frame (%d samples, 3 warm-ups): median %.3f ms, max %.3f ms%n",
                samples.length, samples[samples.length / 2] / 1_000_000.0, samples[samples.length - 1] / 1_000_000.0);
    }

    private static Cutover enterCpz() {
        return installCpz(prepareEhz());
    }

    private static Departure prepareEhz() {
        var fixture = boot(EHZ, 0x29B0, 0x0430);
        var player = fixture.sprite();
        player.setInvulnerableFrames(600);
        // Let the native EHZ camera event spawn the fight. Use the production final-hit
        // shortcut and attack callback, then let the real defeat routine spawn an explosion.
        Sonic2EHZBossInstance boss = null;
        for (int i = 0; i < 540; i++) {
            fixture.stepIdleFrames(1);
            boss = activeObjects().stream().filter(Sonic2EHZBossInstance.class::isInstance)
                    .map(Sonic2EHZBossInstance.class::cast).findFirst().orElse(null);
            if (boss != null && boss.getCollisionFlags() != 0) {
                break;
            }
        }
        assertNotNull(boss, "native EHZ event spawned the boss at camera X=%04X (routine %d)"
                .formatted((int) fixture.camera().getX(), levelEvents().getEhzEventsForTest().getEventRoutine()));
        assertNotEquals(0, boss.getCollisionFlags(), "EHZ boss is open to the final hit");
        boss.collapseToFinalHit();
        boss.onPlayerAttack(player, null);
        for (int i = 0; i < 30 && !hasObject(BossExplosionObjectInstance.class); i++) {
            fixture.stepIdleFrames(1);
        }
        assertTrue(boss.defeated(), "EHZ native final-hit callback defeated the boss");
        assertTrue(hasObject(BossExplosionObjectInstance.class), "EHZ has a real defeat explosion");
        List<BossChildComponent> children = List.copyOf(boss.getChildComponents());
        assertTrue(children.stream().anyMatch(activeObjects()::contains), "EHZ still has live boss parts");
        assertNotNull(GameServices.level().getObjectRenderManager().getRenderer(Sonic2ObjectArtKeys.EHZ_BOSS),
                "EHZ boss art is present before the switch");

        player.setInvulnerableFrames(0);
        player.setRingCount(17);
        player.giveShield();
        player.setGSpeed((short) 0x0580);
        player.setXSpeed((short) 0x0580);
        runRight(fixture);
        assertFalse(player.getAir(), "EHZ departure is on the ground");
        assertEquals(0, player.getAngle(), "EHZ departure ground is flat");
        assertTrue(player.getGSpeed() > 0 && player.getXSpeed() > 0, "EHZ departure is at running speed");
        assertEquals(17, player.getRingCount(), "EHZ departure rings");
        assertTrue(player.hasShield(), "EHZ departure shield");
        assertFalse(fixture.runtime().getFadeManager().isActive(), "no screen fade before request");
        assertMusic(Sonic2Music.BOSS);
        return new Departure(fixture, boss, children);
    }

    private static Cutover installCpz(Departure departure) {
        var fixture = departure.fixture();
        var player = fixture.sprite();
        int[] sourcePalette = zonePalette(GameServices.level().getCurrentLevel());
        short groundSpeed = player.getGSpeed();
        short xSpeed = player.getXSpeed();
        int offsetX = CPZ_ENTRY_X - player.getCentreX();
        int offsetY = CPZ_ENTRY_Y - player.getCentreY();
        var request = SeamlessLevelTransitionRequest.builder(RELOAD_TARGET_LEVEL)
                .targetZoneAct(CPZ, ACT_2)
                .playerOffset(offsetX, offsetY)
                .cameraOffset(offsetX, offsetY)
                .preserveLevelGamestate(true)
                .showInLevelTitleCard(false)
                .musicOverrideId(Sonic2Music.CHEMICAL_PLANT.id)
                .build();

        var logger = Logger.getLogger("");
        var logs = new LogCaptureHandler();
        logger.addHandler(logs);
        long elapsed;
        try {
            GameServices.level().requestSeamlessTransition(request);
            long start = System.nanoTime();
            runRight(fixture);
            elapsed = System.nanoTime() - start;
        } finally {
            logger.removeHandler(logs);
        }
        assertEquals(CPZ, GameServices.level().getCurrentZone(), "the next frame installs CPZ");
        assertEquals(ACT_2, GameServices.level().getCurrentAct(), "the next frame installs act 2");
        assertEquals(CPZ_ENTRY_X, player.getCentreX(), "CPZ entry X");
        assertEquals(CPZ_ENTRY_Y, player.getCentreY(), "CPZ entry Y");
        return new Cutover(fixture, departure.boss(), sourcePalette, groundSpeed, xSpeed, elapsed,
                logs.countAtOrAbove(java.util.logging.Level.SEVERE));
    }

    private static void runToCpzLock(HeadlessTestFixture fixture) {
        var events = levelEvents().getCpzEventsForTest();
        var camera = fixture.camera();
        for (int i = 0; i < 30; i++) {
            assertEquals(0, GameServices.gameState().getCurrentBossId(), "no boss ID before the lock");
            assertFalse(hasObject(Sonic2CPZBossInstance.class), "no boss object before the lock");
            runRight(fixture);
            if (camera.getX() >= CPZ_LOCK_CAMERA_X) {
                assertEquals(4, events.getEventRoutine(), "lock gate advances to the spawn delay");
                return;
            }
            assertEquals(camera.getX() < CPZ_APPROACH_CAMERA_X ? 0 : 2, events.getEventRoutine(),
                    "approach routine follows the $2680 camera gate, arena stays unlocked before $2A20");
            assertNotEquals(camera.getMinX(), camera.getMaxX(), "camera is free before the lock gate");
        }
        fail("CPZ camera never reached the lock gate: camera X=%04X, player X/Y=%04X/%04X"
                .formatted((int) camera.getX(), (int) fixture.sprite().getCentreX(), (int) fixture.sprite().getCentreY()));
    }

    private static HeadlessTestFixture boot(int zone, int x, int y) {
        return HeadlessTestFixture.builder()
                .withZoneAndAct(zone, ACT_2)
                .withEntryProvenance(LevelEntryProvenance.POSITIONED_ENTRY)
                .startPosition((short) x, (short) y)
                .startPositionIsCentre()
                .build();
    }

    private static void runRight(HeadlessTestFixture fixture) {
        fixture.stepFrame(false, false, false, true, false);
    }

    private static Sonic2LevelEventManager levelEvents() {
        return (Sonic2LevelEventManager) GameServices.module().getLevelEventProvider();
    }

    private static Collection<ObjectInstance> activeObjects() {
        return GameServices.level().getObjectManager().getActiveObjects();
    }

    private static boolean hasObject(Class<?> type) {
        return activeObjects().stream().anyMatch(type::isInstance);
    }

    private static void assertMusic(Sonic2Music expected) {
        var music = GameServices.audio().captureLogicalSnapshot().presentation().activeMusic();
        assertNotNull(music, "active music for " + expected);
        assertEquals(expected.id, music.musicId(), "active music ID for " + expected);
    }

    private static int[] zonePalette(Level level) {
        int[] words = new int[48];
        for (int line = 1; line <= 3; line++) {
            for (int color = 0; color < 16; color++) {
                words[(line - 1) * 16 + color] =
                        PaletteWriteSupport.segaWordFromColor(level.getPalette(line).getColor(color));
            }
        }
        return words;
    }

    private record Departure(HeadlessTestFixture fixture, Sonic2EHZBossInstance boss,
                             List<BossChildComponent> children) {}

    private record Cutover(HeadlessTestFixture fixture, Sonic2EHZBossInstance boss, int[] sourcePalette,
                           short groundSpeed, short xSpeed, long installNanos, long errors) {}
}
