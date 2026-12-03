package com.openggf.game.soniccd;

import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.DynamicObjectEntry;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.mmz.MmzHvPlatform;
import com.openggf.game.soniccd.objects.mmz.MmzBuzzsaw;
import com.openggf.game.soniccd.objects.mmz.MmzInvisibleBlock;
import com.openggf.game.soniccd.objects.mmz.MmzLaser;
import com.openggf.game.soniccd.objects.mmz.MmzSpikes;
import com.openggf.game.soniccd.objects.mmz.MmzTrapDoor;
import com.openggf.game.soniccd.objects.mmz.MmzMechaBu;
import com.openggf.game.soniccd.objects.mmz.MmzMoveSpring;
import com.openggf.game.soniccd.objects.mmz.MmzSpikeCrusher;
import com.openggf.game.soniccd.objects.mmz.MmzSpikeWall;
import com.openggf.game.soniccd.objects.mmz.MmzTwinWalker;
import com.openggf.game.soniccd.objects.mmz.MmzBigbom;
import com.openggf.game.soniccd.objects.mmz.MmzScarab;
import com.openggf.game.soniccd.objects.mmz.MmzScarabBody;
import com.openggf.game.soniccd.objects.mmz.MmzSpinDisc;
import com.openggf.game.soniccd.objects.mmz.MmzVanishPlatform;
import com.openggf.game.soniccd.zones.mmz.MmzStageSignals;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.sprites.NativePositionOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.GroundSensor;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Second-pass focused behaviour (Bigbom, Scarab, twin walker, spike crusher) on stages loaded from the disc; each case cites the routine whose
 * values it checks (scddisasm {@code src/objects/r8}). Expected values come from the routines, never from running the
 * implementation. Native comparisons: {@link TestMmzObjectsAppearances} and {@link TestSonicCdFixtureFrontier}.
 */
class TestMmzObjects2 {
    @TempDir
    Path tempDir;
    private EngineContext previous;
    private AbstractPlayableSprite sonic;
    private HeadlessTestRunner runner;
    private CdDiscDataSource disc;

    @BeforeEach
    void reset() {
        TestEnvironment.resetAll();
        previous = EngineServices.current();
    }

    @AfterEach
    void cleanup() throws Exception {
        GroundSensor.setLevelManager(null);
        SessionManager.clear();
        GameModuleRegistry.reset();
        if (previous != null) EngineServices.configure(previous);
        TestEnvironment.resetAll();
        if (disc != null) disc.close();
    }

    private void boot(CdStagePayload payload) throws Exception {
        disc = CdDiscDataSource.open(CdTestMedia.usaCue());
        sonic = CdFixtureReplay.boot(tempDir, disc, payload);
        runner = new HeadlessTestRunner(sonic);
    }

    private <T extends ObjectInstance> T add(T object) {
        GameServices.level().getObjectManager().addDynamicObject(object);
        return object;
    }

    private ObjectSpawn at(int dx, int dy, int id, int subtype) {
        return new ObjectSpawn(sonic.getCentreX() + dx, sonic.getCentreY() + dy, id, subtype, 0, false, 0);
    }

    private CdLevel level() {
        return (CdLevel) GameServices.level().getCurrentLevel();
    }

    private MmzStageSignals signals() {
        return MmzStageSignals.of(com.openggf.game.GameModuleRegistry.getCurrent(), level());
    }

    private List<ObjectInstance> live(int objectId) {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(o -> !o.isDestroyed() && o.getSpawn().objectId() == objectId).toList();
    }

    @Test
    void spikeCrusherBuildsItsThreePartsAndTwoTips() throws Exception {
        boot(CdStagePayload.R83C);
        ObjectSpawn spawn = at(0x20, -0x80, 0x33, 0);
        MmzSpikeCrusher centre = add(new MmzSpikeCrusher(spawn));
        runner.stepIdleFrames(1);
        // Routine0 (objects/r8/trap_3.asm:68-131): style byte_20DB02[0] = 0 picks row 0 of byte_20DB3A/46/52: the centre part is
        // frame 1 at X + $CC (-$34), the left extension frame 3 at X, the right frame 2 at X + $34.
        assertEquals(1, centre.mapFrame());
        assertEquals(spawn.x() - 0x34, centre.getX());
        List<MmzSpikeCrusher> parts = live(0x33).stream().filter(o -> o instanceof MmzSpikeCrusher)
                .map(o -> (MmzSpikeCrusher) o).toList();
        assertEquals(3, parts.size());
        assertTrue(parts.stream().anyMatch(p -> p.mapFrame() == 3 && p.getX() == spawn.x()), "left extension");
        assertTrue(parts.stream().anyMatch(p -> p.mapFrame() == 2 && p.getX() == spawn.x() + 0x34), "right extension");
        // loc_20DA8A (:115-126): every part whose frame is not 3 adds a hurting tip.
        long tips = live(0x33).stream().filter(o -> !(o instanceof MmzSpikeCrusher)).count();
        assertEquals(2, tips);
    }

    @Test
    void spikeCrusherSinksHalfAPixelPerFrameOnceThePlayerIsBelowIt() throws Exception {
        boot(CdStagePayload.R83C);
        MmzSpikeCrusher centre = add(new MmzSpikeCrusher(at(0, -0x30, 0x33, 0)));
        runner.stepIdleFrames(1);                       // Routine0
        int y = centre.getY();
        runner.stepIdleFrames(1);                       // Routine2: the player is $30 below, inside the +-$30 window (:234-250)
        assertEquals(4, centre.routine());
        assertEquals(0, centre.solidYVelocity(), "obj.y_speed is still clear before the first fall");
        runner.stepIdleFrames(1);                       // Routine4: addi.l #$8000,oY while the probe is above the floor (:287-310)
        // move.w #$80,obj.y_speed (trap_3.asm:308): SolidObject .MoveY carries a rider by it (Object Solid.asm:385-391).
        assertEquals(0x80, centre.solidYVelocity());
        runner.stepIdleFrames(19);
        assertEquals(y + 10, centre.getY(), "twenty calls of half a pixel");
    }

    @Test
    void twinWalkerMakesSevenLinksAndTheRightPlatformSixtyFourPixelsAway() throws Exception {
        boot(CdStagePayload.R82A);
        ObjectSpawn spawn = at(0x30, -0x80, 0x26, 0);
        MmzTwinWalker walker = add(new MmzTwinWalker(spawn));
        runner.stepIdleFrames(1);
        // Routine0 (objects/r8/twin_walker.asm:22-58): eight SpawnObject calls, each $8 further right; the eighth is the right platform.
        assertEquals(9, live(0x26).size());
        for (int i = 0; i < 7; i++) {
            assertEquals(spawn.x() + 8 * (i + 1), walker.link(i).getX(), "link " + i);
        }
        assertEquals(spawn.x() + 0x40, walker.rightPlatform().getX());
        assertEquals(2, walker.phase());
        assertEquals(0x0C, walker.steps());
        assertEquals(0x8000, walker.angle());
    }

    @Test
    void twinWalkerSwingsTheRopeAroundThePivotOnceAPlayerStandsOnAPlatform() throws Exception {
        boot(CdStagePayload.R82A);
        // The left platform's top ($29 above its centre) level with Sonic's feet ($13 below his centre).
        ObjectSpawn spawn = at(0, 0x13 + 0x29, 0x26, 0);
        MmzTwinWalker walker = add(new MmzTwinWalker(spawn));
        MmzTwinWalker right = null;
        for (int frame = 0; frame < 40 && (right == null || right.platformRoutine() != 4); frame++) {
            runner.stepIdleFrames(1);
            right = walker.rightPlatform();
        }
        assertNotNull(right);
        assertEquals(4, right.platformRoutine(), "TwinWalkerObject_1_Routine2 then Routine4 on the pivot (objects/r8/twin_walker.asm:146-190)");
        assertEquals(0x0B, walker.steps(), "TwinWalkerObject_2_Routine0 spent one step (:206-219)");
        // First swing call: angle $8000 + $200, so the byte is $82. SineCosine($82) = (-$C, -$FF): each link is
        // (-$FF << 16) >> 5 = -$7F800 further along X (just under 8 pixels left) and -$6000 along Y.
        assertEquals(0x8200, walker.angle());
        assertEquals(right.getX() - 8, walker.link(0).getX());
        assertEquals(right.getY(), walker.link(0).getY(), "-$6000 on top of the pivot's half-pixel Y");
        assertEquals(right.getX() - 0x40, walker.getX(), "eight links of the rope reach the swinging platform");
    }

    @Test
    void twinWalkerUsesTopSolidOnEachPlatformDuringTheControllerTurn() throws Exception {
        boot(CdStagePayload.R82A);
        var manager = GameServices.level().getObjectManager();
        var camera = GameServices.camera();
        int x = camera.getX() + 0x90;
        int y = camera.getY() + 0x50;
        var walker = add(new MmzTwinWalker(new ObjectSpawn(x, y, 0x26, 0, 0, false, 0)));
        runner.stepIdleFrames(2);

        // One pixel of side overlap on the left must pass through TopSolidObject (common/solid_object.asm:240-244).
        int edgeX = walker.getX() - 0x21;
        sonic.setCentreX((short) edgeX);
        sonic.setCentreY((short) (walker.getY() - 0x35));
        sonic.setAir(true);
        sonic.setXSpeed((short) 0x600);
        sonic.setYSpeed((short) 0x5B0);
        manager.update(camera.getX(), sonic, List.of(), 0, false, true, true);
        assertEquals(edgeX, sonic.getCentreX());
        assertEquals(0x600, sonic.getXSpeed());
        assertTrue(sonic.getAir());

        // The right pivot is a separate solid even though its own slot only tests the controller's lifetime.
        var right = walker.rightPlatform();
        sonic.setCentreX((short) right.getX());
        sonic.setCentreY((short) (right.getY() - 0x29 - sonic.getYRadius() + 1));
        manager.update(camera.getX(), sonic, List.of(), 0, false, true, true);
        assertTrue(manager.isRidingObject(sonic, right));
        assertFalse(manager.isRidingObject(sonic, walker));
    }

    @Test
    void bigbomBodyFallsThenPatrolsAndLightsItsFuseNearAPlayer() throws Exception {
        boot(CdStagePayload.R82A);
        sonic.setInvincibleFrames(4000);                 // loc_20696C: the hurt types skip an invincible player
        MmzBigbom controller = add(new MmzBigbom(at(0x08, -0x40, 0x23, 0)));
        runner.stepIdleFrames(1);
        // BigbomObject_1_Routine0 (objects/r8/bigbom.asm:48-65): the controller makes the body (subtype 2) and waits at Routine2.
        assertEquals(2, controller.routine());
        List<ObjectInstance> both = live(0x23);
        assertEquals(2, both.size());
        MmzBigbom body = (MmzBigbom) both.stream().filter(o -> o != controller).findFirst().orElseThrow();
        // Routine2 (:241-263): one pixel down per call until the floor, then (oSubtype2 0) Routine $C with collision $A6.
        // RoutineC (:338-344) starts the patrol and falls into RoutineE (:345-380): its first call finds oVar30 negative,
        // shows walk frame 0 and, with Sonic inside sub_20D8B8's window (dY in [-$A0, $50), dX in [-$60, $60)), lights the
        // fuse at once (loc_20D8DC falls into Routine10, :410-417): the body goes to Routine $12, the controller to Routine4.
        int frames = 0;
        while (body.routine() < 0x12 && frames++ < 400) runner.stepIdleFrames(1);
        assertEquals(0x12, body.routine());
        assertEquals(4, controller.routine());
        assertEquals(0xA6, body.getCollisionFlags(), "move.b #$A6,oColType (:255-259) with stage_layer 0");
        // Routine6 (:75-102): $1E calls later the body advances and the fuse exists (controller, body, fuse).
        runner.stepIdleFrames(0x1E);
        assertEquals(0x16, body.routine(), "Routine14 falls into Routine16 (:434-440)");
        assertEquals(3, live(0x23).size());

        // Advance into the fuse animation, then force cold reconstruction of all three actors.
        runner.stepIdleFrames(17);
        var manager = GameServices.level().getObjectManager();
        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var fuseSnapshot = registry.capture();
        var whileFuseBurns = bigbomEntries();
        runner.stepIdleFrames(154);
        var afterExplosion = bigbomEntries();
        assertTrue(afterExplosion.stream().anyMatch(entry -> entry.spawn().subtype() == 6), "explosion");
        assertTrue(afterExplosion.stream().anyMatch(entry -> entry.spawn().subtype() == 8), "debris");
        var explosionSnapshot = registry.capture();

        manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(fuseSnapshot);
        MmzBigbom restoredBody = (MmzBigbom) live(0x23).stream()
                .filter(o -> o.getSpawn().subtype() == 2).findFirst().orElseThrow();
        assertNotSame(body, restoredBody);
        assertBigbomEntries(whileFuseBurns);
        runner.stepIdleFrames(154);
        assertBigbomEntries(afterExplosion);

        // The controller and body retire before the last debris and explosion graphics.
        runner.stepIdleFrames(20);
        var detachedParts = bigbomEntries();
        assertTrue(detachedParts.stream().anyMatch(entry -> entry.spawn().subtype() == 6), "explosion still active");
        assertFalse(detachedParts.stream().anyMatch(entry -> entry.spawn().subtype() <= 2), "controller and body retired");
        var detachedSnapshot = registry.capture();
        registry.restore(explosionSnapshot);
        assertBigbomEntries(afterExplosion);
        registry.restore(detachedSnapshot);
        assertBigbomEntries(detachedParts);
    }

    @Test
    void bigbomRestoreRejectsSnapshotWithMissingBodyIdentity() throws Exception {
        boot(CdStagePayload.R82A);
        MmzBigbom controller = add(new MmzBigbom(at(0x08, -0x40, 0x23, 0)));
        runner.stepIdleFrames(1);
        var manager = GameServices.level().getObjectManager();
        var state = controller.captureRewindState(manager.captureIdentityContext());
        var bodyEntry = bigbomEntries().stream().filter(entry -> entry.spawn().subtype() == 2)
                .findFirst().orElseThrow();
        var absentBody = RewindCaptureContext.withIdentityTable(new RewindIdentityTable());
        var target = new MmzBigbom(controller.getSpawn());

        var failure = assertThrows(IllegalStateException.class, () -> target.restoreRewindState(state, absentBody));
        assertTrue(failure.getMessage().contains("Missing required object reference"), failure::getMessage);
        assertTrue(failure.getMessage().contains(bodyEntry.objectId().toString()), failure::getMessage);
    }

    @Test
    void movingSpringRebuildsItsRidingSpringOnRewindRestore() throws Exception {
        boot(CdStagePayload.R83D);
        var manager = GameServices.level().getObjectManager();
        var placement = manager.getAllSpawns().stream().filter(spawn -> spawn.objectId() == 0x0F)
                .findFirst().orElseThrow();
        NativePositionOps.writeXPosResetSubpixel(sonic, placement.x());
        NativePositionOps.writeYPosResetSubpixel(sonic, placement.y() - 0x60);
        GameServices.camera().updatePosition(true);
        int cameraX = GameServices.camera().getX();
        manager.reset(cameraX);
        ObjectManagerInternalAccess.runSpawnerBeforeObjectPass(manager, cameraX);
        MmzMoveSpring base = assertInstanceOf(MmzMoveSpring.class, manager.getActiveObjectForRewind(placement));
        runner.stepIdleFrames(2);                       // MoveSpringInit spawns the rider
        assertEquals(1, riders().size());
        var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var snapshot = registry.capture();
        runner.stepIdleFrames(8);

        // MoveSpringInit (objects/r8/move_spring.asm:31-43) makes the upward spring with SpawnObjectAfter and
        // points its oVar34 at the moving spring; SpringObject (objects/spring.asm:144-167) follows that parent
        // and deletes only on its own oVar36 range check. A rebuilt population keeps the rider.
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(snapshot);
        MmzMoveSpring restoredBase = assertInstanceOf(MmzMoveSpring.class, manager.getActiveObjectForRewind(placement));
        assertNotSame(base, restoredBase);
        runner.stepIdleFrames(1);
        List<ObjectInstance> riders = riders();
        assertEquals(1, riders.size(), "the riding spring survives the rebuilt population");
        ObjectInstance rider = riders.get(0);
        assertEquals(restoredBase.getX(), rider.getX(), "oVar34 copy of the parent's x");
        assertEquals(restoredBase.getY() - 0x10, rider.getY(), "oVar39 offset -$10 under the parent");
    }

    private List<ObjectInstance> riders() {
        return live(0x0A).stream().filter(o -> o.getClass().getSimpleName().equals("MmzAttachedSpring")).toList();
    }

    private List<DynamicObjectEntry> bigbomEntries() {
        return GameServices.level().getObjectManager().rewindSnapshottable().capture().dynamicObjects().stream()
                .filter(entry -> entry.spawn().objectId() == 0x23)
                .sorted(Comparator.comparingInt(DynamicObjectEntry::slotIndex)).toList();
    }

    private void assertBigbomEntries(List<DynamicObjectEntry> expected) {
        assertEquals(List.of(), RewindSnapshotDiff.diffKey("bigbom", expected, bigbomEntries()));
    }

    @Test
    void scarabSpawnerMakesTheBeetleItsShellAndTheMonitorOnItsBack() throws Exception {
        boot(CdStagePayload.R81B);
        ObjectSpawn spawn = at(0x50, 0, 0x2F, 0x80);
        MmzScarab spawner = add(new MmzScarab(spawn));
        runner.stepIdleFrames(2);
        // ScarabObject_6_Routine0/2 (objects/r8/scarab.asm:21-43): the player is within $140, so loc_20DD08 (:60-75) makes the beetle
        // (subtype 0), and loc_20DD3E (:76-97) the monitor (oSubtype2 0 is a kind 0-7) $18 left of it and 4 above; the
        // beetle's own Routine0 (:225-258) makes its shell.
        assertEquals(4, spawner.routine(), "loc_20DD08: addq.b #2,oRoutine");
        List<ObjectInstance> parts = live(0x2F);
        assertEquals(4, parts.size(), "spawner, beetle, shell and monitor");
        assertTrue(parts.stream().anyMatch(o -> o instanceof MmzScarabBody), "the beetle");
        assertTrue(parts.stream().anyMatch(o -> o.getX() == spawn.x() - 0x18), "the monitor at oX - $18");
    }

    @Test
    void scarabBeetleWalksSixtyOneCallsRestsAndWalksAgain() throws Exception {
        boot(CdStagePayload.R81B);
        MmzScarab spawner = add(new MmzScarab(at(0x50, 0, 0x2F, 0x80)));
        runner.stepIdleFrames(1);
        MmzScarabBody beetle = (MmzScarabBody) live(0x2F).stream().filter(o -> o instanceof MmzScarabBody)
                .findFirst().orElseThrow();
        // Routine0 (:225-271) sets oVar34 to $3C and falls into Routine2, whose first call walks and then counts it down
        // (ScarabObject_2_Routine0 -> loc_20E076, :356-392).
        assertEquals(0x3B, beetle.pauseTimer());
        runner.stepIdleFrames(60);
        assertEquals(-1, beetle.pauseTimer(), "the 61st call is the last that walks");
        runner.stepIdleFrames(29);
        assertEquals(60, beetle.pauseTimer(), "oVar34 reaches -30 on the 90th call and reloads 60 (:376-383)");
    }

    @Test
    void scarabEnemyTouchHurtsSonicAcrossLayers() throws Exception {
        boot(CdStagePayload.R81B);
        add(new MmzScarab(at(0x50, -0x20, 0x2F, 0x80)));
        runner.stepIdleFrames(2);
        MmzScarabBody beetle = live(0x2F).stream().filter(MmzScarabBody.class::isInstance)
                .map(MmzScarabBody.class::cast).findFirst().orElseThrow();

        // loc_206CD8 (r8/player_object_collide.asm:456-463): the right side of this $F0 beetle uses enemy touch.
        if (signals().stageLayer() == 0) signals().flipStageLayer();
        sonic.setRingCount(1);
        sonic.setCentreX((short) (beetle.getX() + 6));
        sonic.setCentreY((short) beetle.getY());
        GameServices.level().getObjectManager().runTouchResponsesForPlayer(sonic, 3);
        assertTrue(sonic.isHurt());
    }
}
