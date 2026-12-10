package com.openggf.game.sonic3k.objects;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.game.rules.GameRules;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.objects.bosses.LbzEndBossInstance;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.data.Rom;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

class TestLbzEndBossInstance {
    private static final ObjectSpawn SPAWN = new ObjectSpawn(0x3B00, 0x05F8, 0xCB, 0, 0, false, 0x05F8);

    @Test
    void constructorSeedsRomHitboxPositionAndArtKey() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices());

        assertEquals(8, boss.getCollisionProperty(), "Obj_LBZEndBoss starts with collision_property=8");
        assertEquals(0, boss.getState().routine, "constructor should leave the ROM init/gate routine active");
        assertEquals(0x18, boss.getCollisionFlags(), "ObjDat_LBZEndBoss collision_flags byte is $18");
        assertEquals(0x3B00, boss.getX(), "ROM x_pos maps to centre X");
        assertEquals(0x05F8, boss.getY(), "ROM y_pos maps to centre Y");
        assertEquals(Sonic3kObjectArtKeys.LBZ_END_BOSS, boss.getArtKeyForTests());
        assertEquals(2, boss.getOwnedChildrenForTests().size(), "init spawns cockpit and tower children");
        LbzEndBossInstance.LbzEndBossTowerChild tower = boss.getOwnedChildrenForTests().stream()
                .filter(LbzEndBossInstance.LbzEndBossTowerChild.class::isInstance)
                .map(LbzEndBossInstance.LbzEndBossTowerChild.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(8, tower.getOnScreenHalfWidth(),
                "ObjDat3_74110 width_pixels keeps the tower's SolidObjectFull gate live");
        assertEquals(0x80, tower.getOnScreenHalfHeight(),
                "ObjDat3_74110 height_pixels covers the full launcher tower");
        assertTrue(tower.zeroXSpeedStopsOnLeftSideContact(),
                "SolidObject_cont routes zero x_vel through the left-side stop path");
        assertEquals(0x77, boss.getRequestedPlcIdForTests(), "routine 0 requests PLC $77");
        assertTrue(boss.isLbzEndBossArtQueuedForTests(), "routine 0 queues/uses LBZ end-boss art");
        assertTrue(boss.isLbzEndBossPaletteLine1RequestedForTests(), "routine 0 requests Pal_LBZEndBoss line 1");
        assertTrue(boss.isPaletteRuntimeIntegrationPendingForTests(),
                "no ROM/level in this isolated fixture means palette application is deferred to integration");
    }

    @Test
    void objectOnlyConstructionKeepsBossArtOrdinalAbsent() throws Exception {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices());
        var ordinal = LbzEndBossInstance.class.getDeclaredField("bossArtOrdinal");
        ordinal.setAccessible(true);

        assertEquals(-1L, ordinal.getLong(boss),
                "missing runtime-art services must not look like restored ordinal zero");
    }

    @Test
    void pendingPaletteLoadRetriesAfterServicesAttachForMovingPlatformBridge() throws Exception {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices());
        PaletteOwnershipRegistry registry = new PaletteOwnershipRegistry();
        Palette[] palettes = {new Palette(), new Palette(), new Palette(), new Palette()};
        Level level = mock(Level.class);
        when(level.getPaletteCount()).thenReturn(palettes.length);
        when(level.getPalette(anyInt())).thenAnswer(invocation -> palettes[invocation.getArgument(0)]);
        byte[] line = new byte[32];
        line[0x16] = 0x02;
        line[0x17] = 0x22;
        Rom rom = mock(Rom.class);
        when(rom.readBytes(Sonic3kConstants.PAL_LBZ_END_BOSS_ADDR, 32)).thenReturn(line);
        TestObjectServices readyServices = new TestObjectServices() {
            @Override
            public Level currentLevel() {
                return level;
            }
        };
        readyServices.withRom(rom).withPaletteOwnershipRegistry(registry);

        boss.setServices(readyServices);
        boss.update(0, null);
        registry.resolveInto(palettes, null, null, null);

        assertFalse(boss.isPaletteRuntimeIntegrationPendingForTests(),
                "Obj_LBZEndBoss should retry Pal_LBZEndBoss once services are attached");
        assertEquals("s3k.lbz.endBoss", registry.ownerAt(PaletteSurface.NORMAL, 1, 0x0B),
                "the bobbing platform/bridge uses the LBZ end-boss sheet on palette line 1");
    }

    @Test
    void initialDispatchKeepsTheLiveCameraBoundsUntilTheGateRuns() {
        Camera camera = cameraAt(0x3908, 0x05B0);
        camera.setMaxY((short) 0x0668);
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(camera));

        boss.update(0, null);

        assertEquals(0, camera.getMinX());
        assertEquals(0, camera.getMinY());
        assertEquals(0x0668, camera.getMaxYTarget());

        camera.setX((short) 0x3914);
        boss.update(1, null);

        assertEquals(0x3914, camera.getMinX());
        assertEquals(0x05A0, camera.getMinY());
        assertEquals(0x05A0, camera.getMaxYTarget());
        assertEquals(0x0668, camera.getMaxY(), "the camera's resize pass eases the live maximum");
    }

    @Test
    void cameraGateCompletionStartsIntroRunnerAndPlatforms() {
        Camera camera = cameraAt(0x3A20, 0x05A0);
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(camera));

        runFrames(boss, 121);
        assertFalse(boss.hasRunnerForTests(), "setup leaves the full gate countdown for later dispatches");
        boss.update(121, null);

        assertEquals(4, boss.getPlatformChildrenForTests().size(), "gate callback spawns four bobbing platforms");
        assertTrue(boss.getPlatformChildrenForTests().stream()
                        .allMatch(platform -> platform.getBalanceWidthPixels() == 8),
                "ObjDat3_74140 width_pixels drives edge balancing independently of the $12 collision span");
        assertTrue(boss.getPlatformChildrenForTests().stream()
                        .allMatch(LbzEndBossInstance.LbzEndBossPlatformChild::rejectsZeroDistanceTopSolidLanding),
                "sub_73FCE's SolidObjectTop call excludes the exact-zero vertical boundary");
        assertTrue(boss.hasRunnerForTests(), "gate callback spawns Robotnik runner");
        assertEquals(4, boss.getState().routine, "gate callback enters routine $04 intro wait");
        assertEquals(0x3A20, camera.getMinX() & 0xFFFF);
        assertEquals(0x3A20, camera.getMaxX() & 0xFFFF);
    }

    @Test
    void runnerCompletionSetsActivationFlagAndAdvancesToCameraPan() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));

        enterIntro(boss);
        runFrames(boss, 0x1F + 0x29 + 4);

        assertTrue(boss.isFlagSetForTests(7), "Robotnik runner sets parent flag bit 7 after the jump");
        assertEquals(6, boss.getState().routine, "routine $04 observes bit 7 and advances to routine $06");
        assertTrue(boss.isScrollLockActiveForTests(), "routine $04/$06 models Scroll_lock while panning camera left");
    }

    @Test
    void runnerInitializesOnAllocationPassAndMovesOnNextDispatch() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));

        for (int frame = 0; frame < 122 && !boss.hasRunnerForTests(); frame++) {
            boss.update(frame, null);
        }
        var runner = boss.getOwnedChildrenForTests().stream()
                .filter(child -> "LBZEndBossRunner".equals(child.getName()))
                .findFirst()
                .orElseThrow();

        assertEquals(0x3B70, runner.getX(), "allocation sweep runs setup without moving from boss X+$70");
        runner.update(0x7000, null);
        assertEquals(0x3B6E, runner.getX(), "loc_73DB6 begins movement on the following dispatch");
    }

    @Test
    void scrollLockClearsWhenBossStartsRising() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));

        enterFireCycle(boss);

        assertFalse(boss.isScrollLockActiveForTests(), "routine $08 clears Scroll_lock after camera pan completes");
    }

    @Test
    void cameraPanStartsRisingOnTheClampToTargetFrame() {
        Camera camera = cameraAt(0x3A20, 0x05A0);
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(camera));
        enterIntro(boss);
        runFrames(boss, 0x1F + 0x29 + 4);
        assertEquals(6, boss.getState().routine);

        camera.setX((short) 0x39F2);
        boss.update(0x7777, null);

        assertEquals(0x39F0, camera.getX() & 0xFFFF);
        assertEquals(8, boss.getState().routine,
                "loc_7399E subtracts two before comparing, then falls through to loc_739B2");
    }

    @Test
    void fireCycleGatesPlatformsAndLaunchesRomSubtypeSequence() {
        TestObjectServices services = new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0));
        List<Integer> submittedSubtypes = new ArrayList<>();
        ObjectManager manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                0, null, null, null, services.camera(), services) {
            @Override
            public void addDynamicObjectAfterCurrent(ObjectInstance object) {
                super.addDynamicObjectAfterCurrent(object);
                if (object instanceof LbzEndBossInstance.LbzEndBossSpikeBallChild ball
                        && !ball.isDestroyed() && ball.getSlotIndex() >= 0) {
                    submittedSubtypes.add(ball.getRomSubtypeForTests());
                }
            }
        };
        services.withDirectObjectManager(manager);
        LbzEndBossInstance boss = constructBoss(services);

        enterFireCycle(boss);
        for (int frame = 0; frame < 4000 && submittedSubtypes.size() < 8; frame++) {
            boss.update(frame, null);
        }

        assertEquals(List.of(0, 2, 1, 2, 0, 1, 2, 1), submittedSubtypes,
                "observe admitted projectiles at submission, independently of later retirement");
        assertTrue(boss.getPlatformChildrenForTests().stream().anyMatch(LbzEndBossInstance.LbzEndBossPlatformChild::hasRunBobGateForTests),
                "leader platform runs the parent bit1 bob gate before the next launch");
    }

    @Test
    void parentDrivenPlatformKeepsPreMoveXForSolidContact() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        enterFireCycle(boss);
        var follower = boss.getPlatformChildrenForTests().getLast();
        int previousX = follower.getX();
        int vIntRunCount = 0x1000;
        while (vIntRunCount < 0x1100 && follower.getX() == previousX) {
            boss.update(vIntRunCount++, null);
        }
        assertNotEquals(previousX, follower.getX(), "the boss dispatch moved the follower");

        follower.update(vIntRunCount - 1, null);

        assertEquals(previousX, follower.tailCallD4(follower.getX()),
                "the follower's solid call carries from the X saved before its move");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void defeatedPlatformCarriesTailsBeforeReleasingAndReplacingItsSlot() {
        int cameraX = 0x3A20;
        Camera camera = cameraAt(cameraX, 0x05A0);
        var sonic = new TestablePlayableSprite("sonic", (short) 0x3930, (short) 0x0580);
        var tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        sonic.setGameRulesForTest(GameRules.SONIC_3K);
        tails.setGameRulesForTest(GameRules.SONIC_3K);
        var services = new TestObjectServices().withCamera(camera).withSidekicks(List.of(tails))
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(cameraX);
        LbzEndBossInstance boss = constructBoss(services);
        manager.addDynamicObject(boss);
        enterFireCycle(boss);
        triggerDefeat(boss);

        var platform = boss.getPlatformChildrenForTests().get(1);
        int slot = platform.getSlotIndex();
        tails.setCentreX((short) platform.getX());
        tails.setCentreY((short) (platform.getY() - tails.getYRadius() - 7 + 2));
        tails.setSubpixelRaw(0, 0x4B00);
        manager.forceRidingObjectForBootstrap(tails, platform);
        tails.setRollingJump(true);
        assertTrue(manager.hasObjectStandingBit(tails, platform));

        manager.update(cameraX, sonic, List.of(tails), 1, false, true, false);

        assertEquals(platform.getY() - tails.getYRadius() - 7, tails.getCentreY());
        assertEquals(0x4B00, tails.getYSubpixelRaw() & 0xFFFF);
        assertTrue(tails.getAir());
        assertFalse(tails.isOnObject());
        assertFalse(tails.getRollingJump());
        assertFalse(manager.hasObjectStandingBit(tails, platform));
        assertEquals(slot, tails.getInteractSlotIndex());
        var debris = manager.getActiveObjects().stream()
                .filter(AbstractObjectInstance.class::isInstance)
                .map(AbstractObjectInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot)
                .findFirst().orElseThrow();
        assertEquals("LBZEndBossDebris", debris.getName());
        assertEquals(platform.getX(), debris.getX());
        assertEquals(platform.getY(), debris.getY());
        assertFalse(boss.getChildComponents().contains(platform));
        assertTrue(boss.getChildComponents().contains(debris));
    }

    @Test
    void hitReactionDisablesCollisionForTwentyHexFramesThenRestores() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices());

        boss.onPlayerAttack(null, null);

        assertEquals(7, boss.getCollisionProperty());
        assertEquals(0, boss.getCollisionFlags(), "hit reaction clears collision_flags immediately");
        assertTrue(boss.isHitFlashActiveForTests());
        assertEquals(0x20, boss.getState().invulnerabilityTimer);

        runFrames(boss, 0x20);

        assertEquals(0x18, boss.getCollisionFlags(), "ROM restores the ObjDat backup collision byte after flash");
        assertFalse(boss.isHitFlashActiveForTests());
    }

    @Test
    void postRiseHitRestoresObjDatBackupCollisionByte() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));

        enterFireCycle(boss);

        assertEquals(0x0F, boss.getCollisionFlags(), "routine $08 makes the raised launcher hittable with $0F");

        boss.onPlayerAttack(null, null);
        runFrames(boss, 0x20);

        assertEquals(0x0F, boss.getCollisionFlags(),
                "Touch_Enemy saves the live collision byte into $25 at hit time, so the "
                        + "post-rise flash restores $0F, not the ObjDat $18");
    }

    @Test
    void finalHitStartsDefeatAndSignalsChildrenWithoutCapsule() {
        GameStateManager gameState = new GameStateManager();
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withGameState(gameState));

        for (int i = 0; i < 8; i++) {
            boss.onPlayerAttack(null, null);
            runFrames(boss, 0x20);
        }

        assertTrue(boss.isDefeatActiveForTests());
        assertTrue(boss.isFlagSetForTests(4), "defeat sets parent flag bit 4 for child cleanup");
        assertEquals(0, boss.getCollisionFlags());
        assertEquals(0, boss.getCollisionProperty());
        assertFalse(boss.spawnsCapsuleForTests(), "LBZ spike-ball launcher defeat has no capsule");
        assertEquals(1000, gameState.getScore(),
                "loc_7403A moveq #100 + HUD_AddToScore (tens) awards 1000 displayed points");
    }

    @Test
    void defeatUsesGradualCameraMaxExtenderInsteadOfImmediateJump() {
        Camera camera = cameraAt(0x3A20, 0x05A0);
        camera.setMaxX((short) 0x39F0);
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(camera));

        triggerDefeat(boss);

        assertEquals(0x3AB8, boss.getDefeatStoredMaxXForTests());
        assertTrue(boss.usesLocalGradualMaxXExtenderForTests(),
                "owned local child models Child6_IncLevX when no shared object-scope helper is available");
        assertEquals(0x39F0, camera.getMaxX() & 0xFFFF, "defeat should not jump Camera_max_X_pos immediately");

        boss.update(0, null);

        assertEquals(0x39F0, camera.getMaxX() & 0xFFFF,
                "Obj_IncLevEndXGradual accumulates $4000/frame, so the first integer step lands on frame 4");

        boss.update(1, null);
        boss.update(2, null);
        boss.update(3, null);

        assertEquals(0x39F1, camera.getMaxX() & 0xFFFF,
                "frame 4 of the $4000 accumulator contributes the first +1 pixel");
    }

    @Test
    void defeatExplosionControllerEmitsSharedBossExplosionChildren() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices());

        triggerDefeat(boss);
        runFrames(boss, 4);

        assertTrue(boss.getSharedExplosionEmissionCountForTests() > 0,
                "defeat controller must drain S3kBossExplosionController pending emissions");
    }

    @Test
    void firstSpikeBallDispatchInitializesBeforeItsSixteenStepLaunch() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        LbzEndBossInstance.LbzEndBossSpikeBallChild ball = launchFirstSpikeBall(boss);
        int launchX = boss.getX() - 0x10;
        int launchY = boss.getY() + 0x60;

        assertEquals(launchX, ball.getX(), "loc_73ACC does not call MoveSprite2");
        assertEquals(launchY, ball.getY());
        for (int step = 1; step <= 16; step++) {
            ball.update(0x4E00 + step, null);
            assertEquals(launchX - 6 * step, ball.getX());
            assertEquals(launchY - 2 * step, ball.getY());
            assertEquals(-0x200, ball.getYVelForTests(), "launch velocity holds through the wait");
        }
        ball.update(0x4E11, null);
        assertEquals(-0x1E0, ball.getYVelForTests(), "gravity begins after the launch wait");
    }

    @Test
    void fallingSpikeBallUsesFloorProbeAndSnapsToTerrainBeforeRolling() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        LbzEndBossInstance.LbzEndBossSpikeBallChild ball = launchFirstSpikeBall(boss);

        // ObjHitFloor_DoRoutine only probes while y_vel >= 0: a rising ball must
        // not run the floor check at all.
        ball.forceFallingForTests(-0x60);
        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            ball.update(0x4F00, null);
            terrain.verify(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()), times(0));
        }

        ball.forceFallingForTests(0x1E0);
        int beforeY = ball.getY();

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-3, (byte) 0, 0));

            ball.update(0x5000, null);

            terrain.verify(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), eq(0x10)), times(1));
        }

        assertEquals(2, ball.getPhaseForTests(), "terrain contact, not a boss-relative Y threshold, starts rolling");
        assertEquals(beforeY + 2 - 3, ball.getY(),
                "gravity ($1E0+$20 = 2px) then snap by the -3 terrain distance, per loc_73B12");
        assertEquals(0, ball.getYVelForTests(), "terrain landing clears vertical speed");
    }

    @Test
    void rollingSpikeBallUsesRightWallAndLookAheadFloorProbes() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        LbzEndBossInstance.LbzEndBossSpikeBallChild ball = launchFirstSpikeBall(boss);
        ball.forceRollingForTests(-0x210);
        int beforeChildCount = boss.getOwnedChildrenForTests().size();

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(TerrainCheckResult.noCollision());
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-1, (byte) 0, 0));

            // Frame counter not divisible by 4: V_int_run_count & 3 gates smoke off.
            ball.update(0x6001, null);

            terrain.verify(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()), times(1));
            terrain.verify(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), eq(0x10)), times(1));
            terrain.verify(() -> ObjectTerrainUtils.checkLeftWallDist(anyInt(), anyInt()), times(0));
        }

        assertEquals(-0x200, ball.getXVelForTests(),
                "loc_73B3C always accelerates the roll by +$10 per frame (no cap)");
        assertEquals(beforeChildCount, boss.getOwnedChildrenForTests().size(),
                "no smoke on frames where V_int_run_count & 3 != 0");
    }

    @Test
    void rollingSpikeBallEmitsSmokeOnFourthFramesWhenFastInEitherDirection() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        LbzEndBossInstance.LbzEndBossSpikeBallChild ball = launchFirstSpikeBall(boss);
        ball.forceRollingForTests(-0x300);
        int beforeChildCount = boss.getOwnedChildrenForTests().size();

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(TerrainCheckResult.noCollision());
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0, 0));

            ball.update(0x6004, null);
        }

        assertEquals(beforeChildCount + 1, boss.getOwnedChildrenForTests().size(),
                "the smoke gate is the unsigned x_vel+$200 >= $400 compare, so fast leftward rolls smoke too");
    }

    @Test
    void rollingSpikeBallExplodesIntoSprayOnRightWallContact() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        LbzEndBossInstance.LbzEndBossSpikeBallChild ball = launchFirstSpikeBall(boss);
        ball.forceRollingForTests(0x200);
        int beforeChildCount = boss.getOwnedChildrenForTests().size();

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-2, (byte) 0, 0));

            ball.update(0x6010, null);
        }

        assertTrue(ball.isDestroyed(), "ObjHitWall_DoRoutine runs $34 = loc_73B82: the ball detonates, never bounces");
        assertEquals(beforeChildCount + 12, boss.getOwnedChildrenForTests().size(),
                "ChildObjDat_741A0 spray: 8 flicker debris + 4 delayed smoke puffs");
    }

    @Test
    void spikeBallDefeatSpraySpawnsEightDebrisAndFourSmokePuffs() {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        LbzEndBossInstance.LbzEndBossSpikeBallChild ball = launchFirstSpikeBall(boss);

        boss.getState().hitCount = 1;
        boss.onPlayerAttack(null, null);
        int beforeSprayChildCount = boss.getOwnedChildrenForTests().size();
        ball.update(0x7000, null);

        assertEquals(beforeSprayChildCount + 12, boss.getOwnedChildrenForTests().size(),
                "spike-ball defeat spray emits 8 debris children and 4 smoke puffs");
    }

    @Test
    void sprayedSmokePuffsPlayByte741F8OnceThenDeleteOnTheNextPass() throws Exception {
        LbzEndBossInstance boss = constructBoss(new TestObjectServices().withCamera(cameraAt(0x3A20, 0x05A0)));
        LbzEndBossInstance.LbzEndBossSpikeBallChild ball = launchFirstSpikeBall(boss);
        boss.getState().hitCount = 1;
        boss.onPlayerAttack(null, null);
        ball.update(0x7000, null);
        List<?> puffs = boss.getOwnedChildrenForTests().stream()
                .filter(child -> child.getClass().getSimpleName().equals("LbzEndBossSmokePuffChild"))
                .toList();
        assertEquals(4, puffs.size());

        // Subtypes $10,$12,$14,$16: $2E = 0,-4,-8,-12. loc_73BDC increments before
        // its bmi, so the first drawn pass is 0,3,7,11 (pass 0 is the allocation pass
        // where loc_73BA0 falls through). byte_741F8 then shows 7,8,9 for six passes
        // each; the $F4 pass still draws 9 and Go_Delete_Sprite frees the slot on the
        // following pass.
        int[] firstDrawn = {0, 3, 7, 11};
        for (int pass = 0; pass < 40; pass++) {
            for (int i = 0; i < puffs.size(); i++) {
                Object puff = puffs.get(i);
                com.openggf.level.objects.AbstractObjectInstance object =
                        (com.openggf.level.objects.AbstractObjectInstance) puff;
                if (object.isDestroyed()) {
                    assertTrue(pass > firstDrawn[i] + 19, "puff " + i + " deleted early at pass " + pass);
                    continue;
                }
                object.update(0x8000 + pass, null);
                int rel = pass - firstDrawn[i];
                boolean drawn = (boolean) invoke(puff, "isDrawnThisFrameForTests");
                if (rel < 0) {
                    assertFalse(drawn, "loc_73BDC bmi skips Draw_Sprite while $2E is negative");
                } else if (rel <= 18) {
                    assertTrue(drawn, "puff " + i + " draws on pass " + pass);
                    int expected = rel < 6 ? 7 : rel < 12 ? 8 : 9;
                    assertEquals(expected, (int) invoke(puff, "getFrameForTests"),
                            "puff " + i + " mapping frame at relative pass " + rel);
                    assertFalse(object.isDestroyed(), "Go_Delete_Sprite keeps the slot through the $F4 pass");
                } else {
                    assertTrue(object.isDestroyed(),
                            "Delete_Current_Sprite frees puff " + i + " on the pass after $F4");
                }
            }
        }
        for (Object puff : puffs) {
            assertTrue(((com.openggf.level.objects.AbstractObjectInstance) puff).isDestroyed(),
                    "AnimateRaw_CustomCode jumps straight to $34 = Go_Delete_Sprite; the puff never leaks");
        }
    }

    private static Object invoke(Object target, String method) throws Exception {
        java.lang.reflect.Method m = target.getClass().getDeclaredMethod(method);
        m.setAccessible(true);
        return m.invoke(target);
    }

    private static LbzEndBossInstance constructBoss(TestObjectServices services) {
        LbzEndBossInstance boss = ObjectConstructionContext.construct(
                services,
                () -> new LbzEndBossInstance(SPAWN));
        boss.setServices(services);
        return boss;
    }

    private static Camera cameraAt(int x, int y) {
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setX((short) x);
        camera.setY((short) y);
        camera.setMinX((short) 0);
        camera.setMaxX((short) 0x7FFF);
        camera.setMinY((short) 0);
        camera.setMaxY((short) 0x7FFF);
        return camera;
    }

    private static void enterIntro(LbzEndBossInstance boss) {
        runFrames(boss, 122);
    }

    private static void enterFireCycle(LbzEndBossInstance boss) {
        enterIntro(boss);
        runFrames(boss, 0x1F + 0x29 + 4);
        runFrames(boss, 0x30);
        runFrames(boss, 0xDF + 4);
    }

    private static LbzEndBossInstance.LbzEndBossSpikeBallChild launchFirstSpikeBall(LbzEndBossInstance boss) {
        enterFireCycle(boss);
        for (int frame = 0; frame < 512 && boss.getOwnedChildrenForTests().stream()
                .noneMatch(LbzEndBossInstance.LbzEndBossSpikeBallChild.class::isInstance); frame++) {
            boss.update(frame, null);
        }
        return boss.getOwnedChildrenForTests().stream()
                .filter(LbzEndBossInstance.LbzEndBossSpikeBallChild.class::isInstance)
                .map(LbzEndBossInstance.LbzEndBossSpikeBallChild.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static void triggerDefeat(LbzEndBossInstance boss) {
        for (int i = 0; i < 8; i++) {
            boss.onPlayerAttack(null, null);
            if (i < 7) {
                runFrames(boss, 0x20);
            }
        }
    }

    private static void runFrames(LbzEndBossInstance boss, int frames) {
        for (int i = 0; i < frames; i++) {
            boss.update(i, null);
        }
    }
}
