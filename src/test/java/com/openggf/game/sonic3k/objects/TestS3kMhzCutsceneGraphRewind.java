package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rules.GameRules;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.badniks.CluckoidBadnikInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TestS3kMhzCutsceneGraphRewind {
    private static final int LEFT = 0x3D0;
    private static final int TOP = 0x748;
    private static final int X = LEFT + 0xA0;
    private static final int Y = TOP + 0x70;
    private final SonicConfigurationService config = SonicConfigurationService.createStandalone();
    private final Camera camera = new Camera(config);
    private final TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
    private final GameRng rng = new GameRng(GameRng.Flavour.S3K, 1);
    private final RewindRegistry rewind = new RewindRegistry();
    private final MhzZoneRuntimeState zone = new MhzZoneRuntimeState(1, PlayerCharacter.SONIC_ALONE);
    private final KosinskiModuleQueue modules = new KosinskiModuleQueue();
    private ObjectManager objects;

    @BeforeEach
    void setUp() {
        camera.setFocusedSprite(sonic);
        sonic.setGameRulesForTest(GameRules.SONIC_3K);
        sonic.setCentreX((short) (X - 40));
        sonic.setCentreY((short) Y);
        sonic.setAir(false);
        setCamera(LEFT, TOP);
        var services = new TestObjectServices() {
            @Override public MhzZoneRuntimeState zoneRuntimeState() { return zone; }
            @Override public ObjectPlayerQuery playerQuery() { return new ObjectPlayerQuery(() -> sonic, List::of); }
        };
        services.withCamera(camera).withConfiguration(config).withRng(rng).withAudioManager(mock(AudioManager.class))
                .withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects).withKosinskiModuleQueue(modules);
        objects.reset(LEFT);
        rewind.register(objects.rewindSnapshottable());
        rewind.register(rng);
    }

    @Test
    void reloadedSplinterFollowsItsOwnShardThroughTheNextInterrupt() throws Exception {
        var boss = objects.createDynamicObject(() -> new MhzMinibossInstance(
                new ObjectSpawn(X, Y, Sonic3kObjectIds.MHZ_MINIBOSS, 0, 0, false, 0)));
        var shard = objects.createDynamicObject(() -> new MhzMinibossEscapeShardInstance(X, Y, boss));
        // Enter the one-shot spawn transition without needing the two terrain bounces.
        var release = MhzMinibossEscapeShardInstance.class.getDeclaredMethod("startUpwardWaitAndSpawnSplinter");
        release.setAccessible(true);
        shard.update(1, sonic);
        release.invoke(shard);
        var splinter = objects.getActiveObjects().stream()
                .filter(MhzMinibossEscapeShardSplinterInstance.class::isInstance)
                .map(MhzMinibossEscapeShardSplinterInstance.class::cast).findFirst().orElseThrow();
        int slot = splinter.getSlotIndex();
        splinter.update(2, sonic);
        // The other shard is closer to the child's captured spawn.
        objects.createDynamicObject(() -> new MhzMinibossEscapeShardInstance(X + 1, Y + 16, boss));
        var capture = rewind.capture();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(capture);
        var restored = assertInstanceOf(MhzMinibossEscapeShardSplinterInstance.class, at(slot));
        assertNotSame(splinter, restored);
        var parent = assertInstanceOf(MhzMinibossEscapeShardInstance.class, at(shard.getSlotIndex()));
        parent.update(3, sonic);
        restored.update(3, sonic);
        assertFalse(restored.publishesTouchResponseListEntryThisFrame());
        restored.update(4, sonic);
        assertTrue(restored.publishesTouchResponseListEntryThisFrame());
        assertEquals(parent.getX() + 1, restored.getX());
        assertEquals(parent.getY() + 0x13, restored.getY());
    }

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K) // The switch submits its compressed art before the first leaf.
    void leafInAnEarlierSlotReadsTheCameraAndRandomWordOnItsTurnEvenAfterRestore() {
        pressAt(20);
        for (int pass = 0; pass < 180 && at(5) == null; pass++) step();
        var leaf = at(5);
        assertNotNull(leaf);
        assertEquals(0, leaf.getX(), "sub_65EB4 installs a callback in the free slot");
        assertEquals(1, rng.getSeed());
        var pending = rewind.capture();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        // An unrelated draw before the leaf's turn changes the selected column.
        GameRng expected = new GameRng(GameRng.Flavour.S3K, 1);
        expected.nextWord();
        int column = expected.nextWord() & 0x1FF;
        if (column >= 320) column = (column & 0x3F) << 2;
        for (int pass = 0; pass < 2; pass++) {
            if (pass > 0) {
                rewind.restore(pending);
                assertNotNull(at(5), "rewind recreates the queued leaf");
                assertNotSame(leaf, at(5));
                assertNotNull(at(20));
                assertEquals(1, rng.getSeed());
            }
            setCamera(LEFT + 3, TOP - 4);
            rng.nextWord();
            step();
            assertNotNull(at(5), "the leaf survives the first update");
            assertEquals(expected.getSeed(), rng.getSeed(), "leaf turn " + pass + " X=" + at(5).getX());
            assertEquals(LEFT + 3 + column, at(5).getX());
            assertEquals(TOP - 4 + 0xE8 - 4, at(5).getY());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K) // The switch submits its compressed art before the first leaf.
    void pressUsesHeightFromTheLastSpritePassAndWithdrawsBeforeAllocatingAnotherLeaf() {
        var parent = pressAt(4);
        for (int pass = 0; pass < 450 && parent.getRoutineForTest() != 8; pass++) step();
        assertEquals(8, parent.getRoutineForTest());
        setCamera(LEFT, Y - (224 + 24));
        objects.refreshPostCameraRenderState();
        setCamera(LEFT, TOP);
        long before = rng.getSeed();
        step();
        assertSame(parent, at(4));
        assertEquals(before, rng.getSeed());
        step();
        assertNull(at(4));
    }

    @Test
    void cluckoidAndArrowHoldTheirSlotsThroughTheFirstOutOfRangeTurn() {
        var parent = blowerAt(20);
        for (int i = 0; i < 4; i++) step();
        assertNotNull(at(21));
        assertNotEquals(0, parent.getCollisionFlags());
        setCamera((X & 0xFF80) + 0x100, TOP);
        step();
        assertSame(parent, at(20));
        assertEquals(0, parent.getCollisionFlags());
        assertNotNull(at(21));
        step();
        assertNull(at(20));
        assertNull(at(21));
    }

    @Test
    void firstBreathDrawsBeforeMotionAndAnEarlyExitDoesNotReleasePollen() {
        blowerAt(12);
        for (int pass = 0; pass < 200 && at(14) == null; pass++) step();
        var debris = at(14);
        assertNotNull(debris);
        // With seed 1 the first raw word is $29. It selects the third offset.
        assertEquals(0x30, Math.abs(debris.getX() - X));
        assertEquals(Y + 0x28, debris.getY());
        setCamera(LEFT, debris.getY() + 9);
        objects.refreshPostCameraRenderState();
        setCamera(LEFT, TOP);
        step();
        assertNull(at(14));
        assertEquals(0, zone.pollenParticleCount());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void dashReleasesSeparateArtAndCameraWorkersAndOnlyTheFormerWaitsForTheThreshold() {
        setCamera(0x400F, 0x260);
        var boss = objects.createDynamicObjectAtSlot(() -> new MhzEndBossInstance(
                new ObjectSpawn(0x3D00, 0x2E0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0)), 20);
        boss.setCustomFlag(0x100, 1); // initial attack children already dispatched
        boss.getState().routine = 0x0A;
        boss.setCustomFlag(0x2E, 0);
        boss.update(1, sonic);
        assertInstanceOf(S3kIncLevelEndXGradualInstance.class, at(21));
        var request = at(4);
        assertNotNull(request, "the art request takes the first free slot before the boss");
        request.update(2, sonic);
        assertFalse(request.isDestroyed());
        assertEquals(0, modules.queuedArchiveCount());
        var waiting = rewind.capture();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(waiting);
        var restored = at(4);
        assertNotNull(restored);
        assertNotSame(request, restored);
        setCamera(0x4010, 0x260);
        restored.update(3, sonic);
        assertTrue(restored.isDestroyed());
        assertEquals(1, modules.queuedArchiveCount());
        var job = modules.queuedArchives().getFirst();
        assertEquals(Sonic3kConstants.ART_KOSM_MHZ_END_BOSS_SPIKES_ADDR, job.archiveAddress());
        assertEquals(Sonic3kConstants.ART_TILE_MHZ_END_BOSS_SPIKES * 32, job.destinationVramBytes());
        assertFalse(at(21).isDestroyed());
    }

    private MhzMushroomParachuteObjectInstance catchParachute() {
        sonic.setCentreX((short) X);
        sonic.setCentreY((short) (Y + 0x25));
        sonic.setAir(true);
        sonic.setYSpeed((short) 0x100);
        var cap = objects.createDynamicObjectAtSlot(() -> new MhzMushroomParachuteObjectInstance(
                new ObjectSpawn(X, Y, Sonic3kObjectIds.MHZ_MUSHROOM_PARACHUTE, 0, 0, false, Y)), 20);
        step();
        assertTrue(sonic.isObjectControlled());
        assertEquals(20, sonic.getInteractSlotIndex());
        return cap;
    }

    @Test
    void jumpingOffTheCapClearsItsContactAndKeepsTheJumpSpeed() {
        var cap = catchParachute();
        sonic.setJumpInputPressed(true, true);
        cap.update(2, sonic);
        assertEquals(-0x380, sonic.getYSpeed());
        assertTrue(sonic.getRolling());
        assertFalse(sonic.isObjectControlled());
        assertEquals(0, sonic.getInteractSlotIndex());
        assertNull(sonic.getLatchedSolidObjectInstance());
    }

    @Test
    void damageDuringACarryKeepsTheKnockbackVelocity() {
        var cap = catchParachute();
        sonic.setRenderFlagOnScreen(true);
        sonic.setHurt(true);
        sonic.setYSpeed((short) -0x400);
        cap.update(2, sonic);
        assertEquals(-0x400, sonic.getYSpeed());
        assertFalse(sonic.isObjectControlled());
        assertEquals(0, sonic.getInteractSlotIndex());
    }

    @Test
    void capLeavingThePreviousSpritePassClearsItsOwnContact() {
        var cap = catchParachute();
        setCamera(cap.getX() + 33, TOP);
        objects.refreshPostCameraRenderState();
        sonic.setRenderFlagOnScreen(true);
        cap.update(2, sonic);
        assertEquals(0x7F00, cap.getX());
        assertFalse(sonic.isObjectControlled());
        assertEquals(0, sonic.getInteractSlotIndex());
    }

    @Test
    void landingDuringTheCarryClearsInteractOnTheNextParachuteTurn() {
        var cap = catchParachute();
        // MHZ2 Knuckles, rows 7184–7186. The landing replaces interact before
        // the parachute sees that the player's velocity no longer matches.
        var platform = objects.createDynamicObjectAtSlot(() -> new MhzMushroomPlatformObjectInstance(
                new ObjectSpawn(X, Y + 0x60, Sonic3kObjectIds.MHZ_MUSHROOM_PLATFORM, 0, 0, false, Y)), 21);
        sonic.setLatchedSolidObject(Sonic3kObjectIds.MHZ_MUSHROOM_PLATFORM, platform);
        sonic.setOnObject(true);
        sonic.setXSpeed((short) 0xC2);
        sonic.setYSpeed((short) 0);
        assertEquals(21, sonic.getInteractSlotIndex());

        cap.update(2, sonic);
        assertFalse(sonic.isObjectControlled());
        assertEquals(-0x100, sonic.getYSpeed());
        assertEquals(0, sonic.getInteractSlotIndex());
        assertNull(sonic.getLatchedSolidObjectInstance());
        assertTrue(sonic.isOnObject(), "the platform owns the standing bit");
    }

    @Test
    void releasedParachuteWaitsForTheWholeCapToLeaveThePreviousSpritePass() {
        var cap = catchParachute();
        cap.releasePlayersForVisualDirection();
        assertFalse(sonic.isObjectControlled());
        step();
        // Its centre has left, but one pixel of the cap still overlaps the viewport.
        setCamera(cap.getX() + 31, TOP);
        objects.refreshPostCameraRenderState();
        cap.update(3, sonic);
        assertNotEquals(0x7F00, cap.getX());
        setCamera(cap.getX() + 33, TOP);
        objects.refreshPostCameraRenderState();
        setCamera(LEFT, TOP);
        cap.update(4, sonic);
        assertEquals(0x7F00, cap.getX(), "a new camera position cannot undo the last draw result");
    }

    private CutsceneKnucklesMhz2Instance pressAt(int slot) {
        return objects.createDynamicObjectAtSlot(() -> new CutsceneKnucklesMhz2Instance(
                new ObjectSpawn(X, Y, 0x82, 0x20, 0, false, Y)), slot);
    }

    private CluckoidBadnikInstance blowerAt(int slot) {
        return objects.createDynamicObjectAtSlot(() -> new CluckoidBadnikInstance(
                new ObjectSpawn(X, Y, 0x90, 0, 0, false, Y)), slot);
    }

    private AbstractObjectInstance at(int slot) {
        return NativeSstSlotAccess.currentOwner(objects, slot);
    }

    private void setCamera(int x, int y) {
        camera.setX((short) x);
        camera.setY((short) y);
        camera.setXCopy((short) x);
        camera.setYCopy((short) y);
    }

    private void step() {
        objects.update(camera.getX(), sonic, List.of(), 0, false);
        objects.refreshPostCameraRenderState();
    }
}
