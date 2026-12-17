package com.openggf.game.rewind;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.Sonic2ObjectRegistry;
import com.openggf.game.sonic2.objects.bosses.ARZBossArrow;
import com.openggf.game.sonic2.objects.bosses.ARZBossEyes;
import com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.DynamicObjectRecreateContext;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRewindDynamicCodecs;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.ZeroArgRewindRecreatable;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS2ArzArrowGraphRewind {

    private static final ObjectSpawn BOSS_SPAWN_A =
            new ObjectSpawn(0x2AE0, 0x388, Sonic2ObjectIds.ARZ_BOSS, 0, 0, false, 0x0110);
    private static final ObjectSpawn BOSS_SPAWN_B =
            new ObjectSpawn(0x2A6A, 0x458, Sonic2ObjectIds.ARZ_BOSS, 0, 0, false, 0x0220);
    private static final ObjectSpawn EYES_SPAWN_OWNER =
            new ObjectSpawn(0x2A6A, 0x4B8, Sonic2ObjectIds.ARZ_BOSS, 0x08, 0, false, 0x0310);
    private static final ObjectSpawn EYES_SPAWN_DISTRACTOR =
            new ObjectSpawn(0x2A6A, 0x458, Sonic2ObjectIds.ARZ_BOSS, 0x08, 0, false, 0x0320);
    private static final ObjectSpawn ARROW_SPAWN_NEAR_DISTRACTOR =
            new ObjectSpawn(0x2A6A, 0x45A, Sonic2ObjectIds.ARZ_BOSS, 0x06, 0, false, 0x0330);

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
        GraphicsManager.getInstance().initHeadless();
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        GraphicsManager.getInstance().resetState();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void restoreWithUnrelatedNullSpawnObjectRebuildsArrowMotionAndPlatformInteraction() throws Exception {
        Harness harness = Harness.create();
        ObjectManager om = harness.objectManager();
        TestablePlayableSprite sonic = harness.sonic();

        // Active unrelated object whose getSpawn() is null (like SuperSonicStars/Shield in seg13_arz2).
        NullSpawnDynamicObject nullSpawnObject = om.createDynamicObject(NullSpawnDynamicObject::new);
        assertNull(nullSpawnObject.getSpawn());

        Sonic2ARZBossInstance boss = om.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        boss.spawnArrowAndEyes(true);

        ARZBossEyes originalEyes = only(om, ARZBossEyes.class);
        ARZBossArrow originalArrow = only(om, ARZBossArrow.class);
        int expectedEyesX = originalEyes.getX();
        int expectedEyesY = originalEyes.getY();

        ObjectRefId bossId = idOf(om, boss);
        ObjectRefId eyesId = idOf(om, originalEyes);
        ObjectRefId arrowId = idOf(om, originalArrow);

        // Capture on the arrow's spawn frame (before initArrow runs).
        CompositeSnapshot snapshot = harness.rewind().capture();

        om.removeDynamicObject(originalArrow);
        om.removeDynamicObject(originalEyes);

        // Must restore cleanly without calling getX()/getY() on unrelated null-spawn objects.
        harness.rewind().restore(snapshot);

        Sonic2ARZBossInstance restoredBoss = only(om, Sonic2ARZBossInstance.class);
        ARZBossEyes restoredEyes = only(om, ARZBossEyes.class);
        ARZBossArrow restoredArrow = only(om, ARZBossArrow.class);
        assertNotSame(originalArrow, restoredArrow);
        assertEquals(bossId, idOf(om, restoredBoss));
        assertEquals(eyesId, idOf(om, restoredEyes));
        assertEquals(arrowId, idOf(om, restoredArrow));
        assertSame(restoredBoss, readObjectField(restoredArrow, "mainBoss"));
        assertSame(restoredEyes, readObjectField(restoredArrow, "eyes"));

        // Frame 1: initArrow aligns to restoredEyes (x, y + 9), clears eyes, sets hurt flags and +3 velocity.
        int frame = 1;
        om.update(0x2A40, sonic, null, frame++, false);
        assertEquals(expectedEyesX, restoredArrow.getX());
        assertEquals(expectedEyesY + 9, restoredArrow.getY());
        assertEquals(0xB0, restoredArrow.getCollisionFlags());
        assertNull(readObjectField(restoredArrow, "eyes"));

        // Step forward while flying right (+3 px/frame) until arrow sticks into right pillar at 0x2B49.
        int prevX = restoredArrow.getX();
        boolean stuck = false;
        for (int i = 0; i < 120; i++) {
            om.update(0x2A40, sonic, null, frame++, false);
            if (restoredArrow.getX() == 0x2B49) {
                stuck = true;
                break;
            }
            assertEquals(prevX + 3, restoredArrow.getX(), "restored arrow must advance +3 px/frame");
            prevX = restoredArrow.getX();
        }
        assertTrue(stuck, "restored arrow must reach right pillar stop X (0x2B49)");
        assertTrue(harness.playedSfx().contains(Sonic2Sfx.ARROW_STICK.id),
                "restored arrow must play ARROW_STICK SFX on sticking");

        // Next stuck frame clears hurt collision flags and exposes top-solid platform.
        om.update(0x2A40, sonic, null, frame++, false);
        assertEquals(0, restoredArrow.getCollisionFlags());

        // Place Sonic falling onto the stuck arrow top surface (y = arrow.y - 2 - halfHeight).
        int arrowY = restoredArrow.getY();
        sonic.setCentreX((short) restoredArrow.getX());
        sonic.setCentreY((short) (arrowY - sonic.getYRadius() - 2));
        sonic.setYSpeed((short) 0x0100);
        sonic.setAir(true);
        sonic.setOnObject(false);

        om.update(0x2A40, sonic, null, frame++, false);
        assertTrue(om.isRidingObject(sonic, restoredArrow), "player must land on recreated stuck arrow");
        assertTrue(sonic.isOnObject());
        assertFalse(sonic.getAir());

        // Countdown is 0x1F (31 frames), already decremented once on landing -> 30 more frames to enter FALLING.
        for (int i = 0; i < 30; i++) {
            assertEquals(arrowY, restoredArrow.getY(), "arrow must stay stuck during countdown frame " + i);
            om.update(0x2A40, sonic, null, frame++, false);
        }

        // Next frame runs updateArrowFalling: drops riding player and descends by yVel (+4).
        om.update(0x2A40, sonic, null, frame++, false);
        assertFalse(om.isRidingObject(sonic, restoredArrow), "falling arrow must release riding player");
        assertFalse(sonic.isOnObject());
        assertTrue(sonic.getAir());
        assertEquals(arrowY + 4, restoredArrow.getY());

        // Continue falling until destroyed past ARROW_FLOOR_Y (0x4F0).
        int safety = 0;
        while (!restoredArrow.isDestroyed() && safety++ < 60) {
            om.update(0x2A40, sonic, null, frame++, false);
        }
        assertTrue(restoredArrow.isDestroyed(), "falling arrow must destroy itself past floor Y");
    }

    @Test
    void multipleBossOwnersPreserveCapturedBossAndEyesIdentityOverCloserDistractors() throws Exception {
        Harness harness = Harness.create();
        ObjectManager om = harness.objectManager();
        om.createDynamicObject(NullSpawnDynamicObject::new);

        Sonic2ARZBossInstance ownerBoss = om.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        Sonic2ARZBossInstance distractorBoss = om.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_B));
        // Move ownerBoss far away and distractorBoss right onto the arrow's coordinates.
        setBossPosition(ownerBoss, 0x2D00, 0x388);
        setBossPosition(distractorBoss, 0x2A6A, 0x45A);

        // Spawn two separate owned arrows via spawnFreeChild (known construction owners).
        ownerBoss.spawnArrowAndEyes(true);
        distractorBoss.spawnArrowAndEyes(false);

        List<ARZBossArrow> arrows = allOfType(om, ARZBossArrow.class);
        assertEquals(2, arrows.size());
        ARZBossArrow ownerArrow = arrows.stream()
                .filter(a -> readObjectFieldUnchecked(a, "mainBoss") == ownerBoss)
                .findFirst().orElseThrow();
        ARZBossArrow distractorArrow = arrows.stream()
                .filter(a -> readObjectFieldUnchecked(a, "mainBoss") == distractorBoss)
                .findFirst().orElseThrow();
        ARZBossEyes ownerEyes = (ARZBossEyes) readObjectField(ownerArrow, "eyes");
        ARZBossEyes distractorEyes = (ARZBossEyes) readObjectField(distractorArrow, "eyes");

        // Place an extra closer distractor eyes right next to ownerArrow's spawn so a nearest-eyes search would pick it.
        ARZBossEyes closeDistractorEyes = om.createDynamicObject(() -> new ARZBossEyes(
                new ObjectSpawn(ownerArrow.getX(), ownerArrow.getY(), Sonic2ObjectIds.ARZ_BOSS, 0x08, 0, false, 0x0999)));
        // Shift ownerEyes coordinates by shifting ownerEyes's fields so initArrow() visibly proves which eyes it read.
        int distinctOwnerEyesY = 0x4B8;
        setIntField(ownerEyes, "y", distinctOwnerEyesY);
        setIntField(closeDistractorEyes, "y", 0x458);

        CompositeSnapshot snapshot = harness.rewind().capture();
        om.removeDynamicObject(ownerArrow);
        om.removeDynamicObject(distractorArrow);

        harness.rewind().restore(snapshot);

        List<Sonic2ARZBossInstance> restoredBosses = allOfType(om, Sonic2ARZBossInstance.class);
        Sonic2ARZBossInstance restoredOwnerBoss = restoredBosses.stream()
                .filter(b -> b.getSpawn().rawYWord() == BOSS_SPAWN_A.rawYWord()).findFirst().orElseThrow();
        Sonic2ARZBossInstance restoredDistractorBoss = restoredBosses.stream()
                .filter(b -> b.getSpawn().rawYWord() == BOSS_SPAWN_B.rawYWord()).findFirst().orElseThrow();

        List<ARZBossArrow> restoredArrows = allOfType(om, ARZBossArrow.class);
        assertEquals(2, restoredArrows.size());
        ARZBossArrow restoredOwnerArrow = restoredArrows.stream()
                .filter(a -> a.getSpawn().rawYWord() == BOSS_SPAWN_A.rawYWord()).findFirst().orElseThrow();
        ARZBossArrow restoredDistractorArrow = restoredArrows.stream()
                .filter(a -> a.getSpawn().rawYWord() == BOSS_SPAWN_B.rawYWord()).findFirst().orElseThrow();

        assertSame(restoredOwnerBoss, readObjectField(restoredOwnerArrow, "mainBoss"),
                "owned arrow must relink to its captured construction boss, not the closer distractor");
        assertSame(restoredDistractorBoss, readObjectField(restoredDistractorArrow, "mainBoss"));

        ARZBossEyes restoredOwnerEyes = (ARZBossEyes) readObjectField(restoredOwnerArrow, "eyes");
        assertEquals(distinctOwnerEyesY, restoredOwnerEyes.getY(),
                "pre-init arrow must restore its exact captured eyes identity, not a closer distractor eyes");

        // Behavioral check: defeat ONLY distractorBoss; ownerArrow must initialize from ownerEyes and fly right,
        // while distractorArrow enters FALLING immediately.
        restoredDistractorBoss.getState().routine = 0x08;
        restoredOwnerArrow.update(1, null);
        restoredDistractorArrow.update(1, null);

        assertEquals(distinctOwnerEyesY + 9, restoredOwnerArrow.getY(),
                "initArrow must align to captured ownerEyes, not closer distractorEyes");
        assertEquals(0xB0, restoredOwnerArrow.getCollisionFlags());
        int ownerXAfterInit = restoredOwnerArrow.getX();
        restoredOwnerArrow.update(2, null);
        assertEquals(ownerXAfterInit + 3, restoredOwnerArrow.getX(),
                "defeating distractorBoss must not force ownerArrow into falling");
        assertEquals(6, readIntField(restoredDistractorArrow, "routineState"),
                "distractorArrow must respond to its own defeated boss");

        // Now defeat ownerBoss; ownerArrow must immediately transition to FALLING and descend by +4.
        restoredOwnerBoss.getState().routine = 0x08;
        int ownerYBeforeDefeat = restoredOwnerArrow.getY();
        restoredOwnerArrow.update(3, null);
        assertEquals(6, readIntField(restoredOwnerArrow, "routineState"));
        assertEquals(ownerYBeforeDefeat + 4, restoredOwnerArrow.getY());
    }

    @Test
    void rightPillarArrowFliesLeftSticksAndRespectsEyesAllocationFailure() throws Exception {
        Harness harness = Harness.create();
        ObjectManager om = harness.objectManager();
        om.createDynamicObject(NullSpawnDynamicObject::new);

        Sonic2ARZBossInstance boss = om.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        boss.spawnArrowAndEyes(false);

        CompositeSnapshot snapshot = harness.rewind().capture();
        om.removeDynamicObject(only(om, ARZBossArrow.class));
        om.removeDynamicObject(only(om, ARZBossEyes.class));
        harness.rewind().restore(snapshot);

        ARZBossArrow arrow = only(om, ARZBossArrow.class);
        int frame = 1;
        om.update(0x2A40, harness.sonic(), null, frame++, false);
        assertEquals(0xB0, arrow.getCollisionFlags());
        int prevX = arrow.getX();
        boolean stuckLeft = false;
        for (int i = 0; i < 120; i++) {
            om.update(0x2A40, harness.sonic(), null, frame++, false);
            if (arrow.getX() == 0x2A77) {
                stuckLeft = true;
                break;
            }
            assertEquals(prevX - 3, arrow.getX(), "right-pillar restored arrow must advance -3 px/frame");
            prevX = arrow.getX();
        }
        assertTrue(stuckLeft, "right-pillar restored arrow must stick at left pillar X (0x2A77)");

        // Obj89_Pillar_Shoot draws the height between the two allocations (s2.asm:65547-65577).
        Harness fullSst = Harness.create();
        ObjectManager fullOm = fullSst.objectManager();
        fullOm.enforceSlotLimit();
        Sonic2ARZBossInstance fullBoss = fullOm.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        var filler = fullOm.createDynamicObject(NullSpawnDynamicObject::new);
        while (fullOm.createDynamicObject(NullSpawnDynamicObject::new) != null) {
            // Fill every remaining SST slot.
        }
        GameRng rng = fullOm.getObjectServices().rng();
        long seed = rng.getSeed();
        fullBoss.spawnArrowAndEyes(true);
        assertEquals(seed, rng.getSeed(), "no eyes slot means no height draw");
        assertTrue(allOfType(fullOm, ARZBossEyes.class).isEmpty());
        assertTrue(allOfType(fullOm, ARZBossArrow.class).isEmpty());
        fullSst.rewind().capture();

        fullOm.removeDynamicObject(filler);
        GameRng expected = new GameRng(GameRng.Flavour.S1_S2, seed);
        int height = 0x458 + (expected.nextRaw() & 3) * 0x20;
        fullBoss.spawnArrowAndEyes(true);
        assertEquals(expected.getSeed(), rng.getSeed(), "the last slot still gets one height draw");
        assertEquals(height, only(fullOm, ARZBossEyes.class).getY());
        assertTrue(allOfType(fullOm, ARZBossArrow.class).isEmpty());
        fullSst.rewind().capture();
    }

    @Test
    void knownConstructionFamilyNeverBorrowsDistractorBossWhenOwnerMissing() {
        Harness source = Harness.create();
        Sonic2ARZBossInstance ownerBoss = source.objectManager()
                .createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        ownerBoss.spawnArrowAndEyes(true);

        ObjectManagerSnapshot snapshot = (ObjectManagerSnapshot) source.objectManager()
                .rewindSnapshottable().capture();
        ObjectManagerSnapshot.DynamicObjectEntry arrowEntry = snapshot.dynamicObjects().stream()
                .filter(e -> ARZBossArrow.class.getName().equals(e.className()))
                .findFirst().orElseThrow();
        assertTrue(arrowEntry.constructionFamily() != null && arrowEntry.constructionFamily().known(),
                "spawnFreeChild arrow must record a known construction family");

        // Target manager has a null-spawn object and a distractor boss at distance 0, but NOT the captured owner.
        Harness target = Harness.create();
        target.objectManager().createDynamicObject(NullSpawnDynamicObject::new);
        Sonic2ARZBossInstance distractorBoss = target.objectManager()
                .createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_B));
        setBossPosition(distractorBoss, arrowEntry.spawn().x(), arrowEntry.spawn().y());

        ObjectInstance recreated = ObjectRewindDynamicCodecs.genericRecreate(
                arrowEntry, new DynamicObjectRecreateContext(target.objectManager()));
        assertNull(recreated, "known construction family must never borrow a nearby distractor boss");
    }

    @Test
    void postInitArrowKeepsNullEyesAcrossRewindWhileEyesLiveAndAfterEyesExpire() throws Exception {
        Harness harness = Harness.create();
        ObjectManager om = harness.objectManager();
        om.createDynamicObject(NullSpawnDynamicObject::new);

        Sonic2ARZBossInstance boss = om.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        boss.spawnArrowAndEyes(true);

        ARZBossEyes eyes = only(om, ARZBossEyes.class);
        ARZBossArrow arrow = only(om, ARZBossArrow.class);

        // Run initArrow (frame 1) and one flight step (frame 2); eyes still has ~38 frames left.
        om.update(0x2A40, harness.sonic(), null, 1, false);
        om.update(0x2A40, harness.sonic(), null, 2, false);
        assertFalse(eyes.isDestroyed());
        assertNull(readObjectField(arrow, "eyes"));
        int flyingX = arrow.getX();
        int flyingY = arrow.getY();

        CompositeSnapshot whileEyesAlive = harness.rewind().capture();

        // Advance until eyes naturally expires (40 frames) and is removed from ObjectManager.
        for (int f = 3; f <= 45; f++) {
            om.update(0x2A40, harness.sonic(), null, f, false);
        }
        assertTrue(allOfType(om, ARZBossEyes.class).isEmpty(), "eyes should have expired after 40 frames");
        int laterX = arrow.getX();

        CompositeSnapshot afterEyesExpired = harness.rewind().capture();

        // Restore while eyes is still alive: arrow.eyes must stay null (not spuriously re-linked).
        harness.rewind().restore(whileEyesAlive);
        ARZBossEyes restoredLiveEyes = only(om, ARZBossEyes.class);
        ARZBossArrow restoredFlyingArrow = only(om, ARZBossArrow.class);
        assertFalse(restoredLiveEyes.isDestroyed());
        assertNull(readObjectField(restoredFlyingArrow, "eyes"),
                "post-init arrow must keep eyes == null even when ARZBossEyes is still alive");
        assertEquals(flyingX, restoredFlyingArrow.getX());
        assertEquals(flyingY, restoredFlyingArrow.getY());
        restoredFlyingArrow.update(3, null);
        assertEquals(flyingX + 3, restoredFlyingArrow.getX());

        // Restore after eyes expired: arrow restores with boss only and eyes == null.
        harness.rewind().restore(afterEyesExpired);
        assertTrue(allOfType(om, ARZBossEyes.class).isEmpty());
        ARZBossArrow restoredPostExpiryArrow = only(om, ARZBossArrow.class);
        assertSame(only(om, Sonic2ARZBossInstance.class), readObjectField(restoredPostExpiryArrow, "mainBoss"));
        assertNull(readObjectField(restoredPostExpiryArrow, "eyes"));
        assertEquals(laterX, restoredPostExpiryArrow.getX());
    }

    @Test
    void defeatOrEyesRemovalBeforeInitDetachesEyesLinkSoCaptureNeverDangles() throws Exception {
        // Subcase A: boss enters defeat sequence before arrow runs initArrow().
        Harness harnessA = Harness.create();
        ObjectManager omA = harnessA.objectManager();
        Sonic2ARZBossInstance bossA = omA.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        bossA.spawnArrowAndEyes(true);
        ARZBossEyes eyesA = only(omA, ARZBossEyes.class);
        ARZBossArrow arrowA = only(omA, ARZBossArrow.class);

        bossA.getState().routine = 0x08;
        arrowA.update(1, null);
        assertNull(readObjectField(arrowA, "eyes"),
                "entering defeat before initArrow must clear eyes link");
        omA.removeDynamicObject(eyesA);
        CompositeSnapshot snapA = harnessA.rewind().capture();
        harnessA.rewind().restore(snapA);
        assertNull(readObjectField(only(omA, ARZBossArrow.class), "eyes"));

        // Subcase B: capture + restore in ARROW_SUB_INIT, then remove restoredEyes before restoredArrow updates.
        Harness harnessB = Harness.create();
        ObjectManager omB = harnessB.objectManager();
        Sonic2ARZBossInstance bossB = omB.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        bossB.spawnArrowAndEyes(true);

        CompositeSnapshot preInitSnap = harnessB.rewind().capture();
        harnessB.rewind().restore(preInitSnap);

        ARZBossEyes restoredEyesB = only(omB, ARZBossEyes.class);
        ARZBossArrow restoredArrowB = only(omB, ARZBossArrow.class);
        assertSame(restoredEyesB, readObjectField(restoredArrowB, "eyes"));

        // Removing restoredEyes must detach arrow.eyes via onRemovedFromObjectManager (re-wired on settle).
        omB.removeDynamicObject(restoredEyesB);
        assertNull(readObjectField(restoredArrowB, "eyes"),
                "removing restored eyes must detach pre-init arrow.eyes before next capture");
        CompositeSnapshot postDetachSnap = harnessB.rewind().capture();
        harnessB.rewind().restore(postDetachSnap);

        ARZBossArrow arrowAfterDetach = only(omB, ARZBossArrow.class);
        int spawnY = arrowAfterDetach.getY();
        arrowAfterDetach.update(1, null);
        assertEquals(spawnY + 9, arrowAfterDetach.getY(),
                "detached pre-init arrow must still initialize cleanly from its spawn coordinates");
    }

    @Test
    void legacyUnknownFamilyRecreateSkipsNullSpawnObjectsAndEnforcesManagedReferences() throws Exception {
        // Empty manager -> null.
        assertNull(legacyRecreateArrow(Harness.create().objectManager(), ARROW_SPAWN_NEAR_DISTRACTOR));

        // Null-spawn object + eyes only (no boss) -> null, no NPE.
        Harness eyesOnly = Harness.create();
        eyesOnly.objectManager().createDynamicObject(NullSpawnDynamicObject::new);
        eyesOnly.objectManager().createDynamicObject(() -> new ARZBossEyes(EYES_SPAWN_DISTRACTOR));
        assertNull(legacyRecreateArrow(eyesOnly.objectManager(), ARROW_SPAWN_NEAR_DISTRACTOR));

        // Null-spawn object + boss (no eyes) -> recreates without NPE.
        Harness bossOnly = Harness.create();
        bossOnly.objectManager().createDynamicObject(NullSpawnDynamicObject::new);
        bossOnly.objectManager().createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        assertInstanceOf(ARZBossArrow.class,
                legacyRecreateArrow(bossOnly.objectManager(), ARROW_SPAWN_NEAR_DISTRACTOR));

        // Full legacy unknown-family capture+restore with closer distractor boss & eyes + null-spawn object.
        Harness legacyGraph = Harness.create();
        ObjectManager om = legacyGraph.objectManager();
        om.createDynamicObject(NullSpawnDynamicObject::new);
        Sonic2ARZBossInstance capturedBoss = om.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        Sonic2ARZBossInstance distractorBoss = om.createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_B));
        setBossPosition(capturedBoss, 0x2D00, 0x388);
        setBossPosition(distractorBoss, 0x2A6A, 0x45A);
        ARZBossEyes capturedEyes = om.createDynamicObject(() -> new ARZBossEyes(EYES_SPAWN_OWNER));
        om.createDynamicObject(() -> new ARZBossEyes(EYES_SPAWN_DISTRACTOR));
        ARZBossArrow legacyArrow = om.createDynamicObject(
                () -> new ARZBossArrow(ARROW_SPAWN_NEAR_DISTRACTOR, capturedBoss, capturedEyes, false));

        CompositeSnapshot snap = legacyGraph.rewind().capture();
        om.removeDynamicObject(legacyArrow);
        legacyGraph.rewind().restore(snap);

        ARZBossArrow restored = only(om, ARZBossArrow.class);
        Sonic2ARZBossInstance restoredCapturedBoss = allOfType(om, Sonic2ARZBossInstance.class).stream()
                .filter(b -> b.getSpawn().rawYWord() == BOSS_SPAWN_A.rawYWord()).findFirst().orElseThrow();
        ARZBossEyes restoredCapturedEyes = allOfType(om, ARZBossEyes.class).stream()
                .filter(e -> e.getSpawn().rawYWord() == EYES_SPAWN_OWNER.rawYWord()).findFirst().orElseThrow();
        assertSame(restoredCapturedBoss, readObjectField(restored, "mainBoss"));
        assertSame(restoredCapturedEyes, readObjectField(restored, "eyes"));

        // Unmanaged boss reference must still fail capture strictly.
        Harness unmanagedBossHarness = Harness.create();
        unmanagedBossHarness.objectManager().createDynamicObject(() -> new ARZBossArrow(
                ARROW_SPAWN_NEAR_DISTRACTOR, new Sonic2ARZBossInstance(BOSS_SPAWN_A), null, false));
        IllegalStateException bossEx = assertThrows(IllegalStateException.class,
                () -> unmanagedBossHarness.rewind().capture());
        assertTrue(bossEx.getMessage().contains("no registered id for object reference"));

        // Unmanaged eyes reference must also fail capture strictly.
        Harness unmanagedEyesHarness = Harness.create();
        Sonic2ARZBossInstance managedBoss = unmanagedEyesHarness.objectManager()
                .createDynamicObject(() -> new Sonic2ARZBossInstance(BOSS_SPAWN_A));
        unmanagedEyesHarness.objectManager().createDynamicObject(() -> new ARZBossArrow(
                ARROW_SPAWN_NEAR_DISTRACTOR, managedBoss, new ARZBossEyes(EYES_SPAWN_OWNER), false));
        IllegalStateException eyesEx = assertThrows(IllegalStateException.class,
                () -> unmanagedEyesHarness.rewind().capture());
        assertTrue(eyesEx.getMessage().contains("no registered id for object reference"));
    }

    private static ObjectInstance legacyRecreateArrow(ObjectManager om, ObjectSpawn spawn) {
        ObjectManagerSnapshot.DynamicObjectEntry entry = new ObjectManagerSnapshot.DynamicObjectEntry(
                ARZBossArrow.class.getName(), spawn, -1, null);
        return ObjectRewindDynamicCodecs.genericRecreate(entry, new DynamicObjectRecreateContext(om));
    }

    private static ObjectRefId idOf(ObjectManager om, ObjectInstance inst) {
        return om.captureIdentityContext().requireIdentityTable().idFor(inst);
    }

    private static <T extends ObjectInstance> T only(ObjectManager om, Class<T> type) {
        List<T> matches = allOfType(om, type);
        assertEquals(1, matches.size(), "expected exactly one live " + type.getSimpleName());
        return matches.getFirst();
    }

    private static <T extends ObjectInstance> List<T> allOfType(ObjectManager om, Class<T> type) {
        return om.getActiveObjects().stream()
                .filter(o -> o.getClass() == type && !o.isDestroyed())
                .map(type::cast)
                .toList();
    }

    private static void setBossPosition(Sonic2ARZBossInstance boss, int x, int y) {
        boss.getState().x = x;
        boss.getState().y = y;
        boss.getState().xFixed = x << 16;
        boss.getState().yFixed = y << 16;
    }

    private static void setIntField(Object target, String name, int value) throws Exception {
        field(target, name).setInt(target, value);
    }

    private static int readIntField(Object target, String name) throws Exception {
        return field(target, name).getInt(target);
    }

    private static Object readObjectField(Object target, String name) throws Exception {
        return field(target, name).get(target);
    }

    private static Object readObjectFieldUnchecked(Object target, String name) {
        try {
            return readObjectField(target, name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Field field(Object target, String name) throws NoSuchFieldException {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field f = type.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    /** Minimal dynamic object with getSpawn() == null, matching SuperSonicStars/Shield in ARZ2. */
    public static final class NullSpawnDynamicObject extends AbstractObjectInstance
            implements ZeroArgRewindRecreatable {
        public NullSpawnDynamicObject() {
            super(null, "NullSpawnMarker");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private record Harness(
            ObjectManager objectManager,
            RewindRegistry rewind,
            TestablePlayableSprite sonic,
            List<Integer> playedSfx) {

        static Harness create() {
            TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0x2A80, (short) 0x480);
            sonic.setGameRulesForTest(GameRules.SONIC_2);
            sonic.setWidth(20);
            sonic.setHeight(38);

            Camera camera = new Camera(SonicConfigurationService.createStandalone());
            camera.setX((short) 0x2A40);
            camera.setY((short) 0x400);
            camera.setFocusedSprite(sonic);

            List<Integer> playedSfx = new ArrayList<>();
            GameRng rng = new GameRng(GameRng.Flavour.S1_S2);
            TestObjectServices services = new TestObjectServices() {
                @Override
                public void playSfx(int soundId) {
                    playedSfx.add(soundId);
                }

                @Override
                public GameRng rng() {
                    return rng;
                }
            };
            services.withCamera(camera)
                    .withGameModule(GameModuleRegistry.getCurrent())
                    .withGameState(new GameStateManager())
                    .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());

            ObjectManager om = new ObjectManager(
                    List.of(),
                    new Sonic2ObjectRegistry(),
                    0,
                    null,
                    null,
                    GraphicsManager.getInstance(),
                    camera,
                    services);
            services.withDirectObjectManager(om);
            om.reset(0x2A40);

            RewindRegistry rewind = new RewindRegistry();
            rewind.register(om.rewindSnapshottable());
            return new Harness(om, rewind, sonic, playedSfx);
        }
    }
}
