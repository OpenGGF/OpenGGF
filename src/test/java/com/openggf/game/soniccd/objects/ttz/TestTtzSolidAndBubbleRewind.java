package com.openggf.game.soniccd.objects.ttz;

import com.openggf.game.soniccd.objects.art.CdObjectTables;
import com.openggf.game.GameDataSource;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.FieldKey;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.schema.RewindSchemaRegistry;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.rewind.snapshot.SolidExecutionSnapshot;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.player.CdPlayerWater;
import com.openggf.game.soniccd.player.SonicCdPhysicsProvider;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.AbstractLevel;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.sprites.playable.Sonic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated
class TestTtzSolidAndBubbleRewind {

    @BeforeEach
    void setup() {
        SessionManager.clear();
        GraphicsManager.getInstance().initHeadless();
    }

    @AfterEach
    void cleanup() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void compactSchemaCapturesAllFourTtzTargets() {
        assertCompactCaptures(ObjCrushBlocks.class, "parts", "initialised", "originX", "frames", "speed", "cycle");
        assertCompactCaptures(ObjCrushBlocks.Part.class, "parentSlot", "frame", "xFixed", "xVel");
        assertCompactCaptures(ObjPrizeSwitch.class,
                "routine", "index", "originX", "homeY", "parentSlot", "chosenSlot", "outcome",
                "pressedBefore", "pressed", "armed", "arm", "counter38", "counter39", "mapFrame");
        assertCompactCaptures(ObjBubble.class,
                "forPlayer", "startAngle", "routine", "baseX", "angle", "yFixed", "yVel",
                "grown", "seenRender", "ranSincePass", "rewindAnimation", "mapFrame", "anim",
                "numberTimer", "screenX", "screenY");
        assertCompactCaptures(TtzCollapseFloor.class, "routine", "columns", "mapFrame", "timer", "shift", "stateCleared");
        assertCompactCaptures(TtzCollapseFloor.Piece.class, "routine", "timer", "speed", "yFixed");
    }

    @Test
    void crushBlocksRestoresSolidRecordsCollisionMovementOwnershipAndLifetimeAcrossRestores() throws Exception {
        ObjectSpawn crushSpawn = spawn(0x360, 0x180, 0x33, 1);
        Fixture f = openFixture(List.of(crushSpawn), s -> new ObjCrushBlocks(s), null);
        f.camera().setX((short) 0x2C0);
        f.camera().setY((short) 0x100);
        f.objects.reset(f.camera().getX());
        ObjStationarySpikeBall spacer = new ObjStationarySpikeBall(spawn(0x300, 0x180, 0x37, 0));
        f.objects.addDynamicObject(spacer); // takes slot 0
        f.step(1);                          // exec-then-load places ObjCrushBlocks into slot 1 without running it yet
        spacer.setDestroyed(true);
        f.objects.removeDynamicObject(spacer); // frees slot 0 before ObjCrushBlocks init on frame 2
        f.step(2);

        ObjCrushBlocks controller = activeSingle(f.objects, ObjCrushBlocks.class);
        List<ObjCrushBlocks.Part> parts = activeSorted(f.objects, ObjCrushBlocks.Part.class);
        assertEquals(8, parts.size());
        for (ObjCrushBlocks.Part part : parts) {
            assertTrue(part.getSlotIndex() > controller.getSlotIndex(),
                    "SpawnObjectAfter must place crush block parts after controller slot");
        }

        // Verify known construction family pointing to controller.
        ObjectManagerSnapshot omSnap = f.objects.rewindSnapshottable().capture();
        ObjectRefId controllerId = f.objects.captureIdentityContext().requireIdentityTable().encodeObject(controller);
        List<ObjectManagerSnapshot.DynamicObjectEntry> partEntries = omSnap.dynamicObjects().stream()
                .filter(e -> e.className().equals(ObjCrushBlocks.Part.class.getName()))
                .toList();
        assertEquals(8, partEntries.size());
        for (var entry : partEntries) {
            assertNotNull(entry.constructionFamily());
            assertTrue(entry.constructionFamily().known());
            assertEquals(controllerId, entry.constructionFamily().parentId());
        }

        // Place player standing on the top-row wide dynamic Part (width 64 -> frame 3, smallest Y so no row sits above)
        // so real SolidContacts + DefaultSolidExecutionRegistry record TOP standing against that dynamic Part.
        ObjCrushBlocks.Part ridden = parts.stream()
                .filter(p -> p.solidWidth() == 64)
                .min(Comparator.comparingInt(AbstractObjectInstance::getY))
                .orElseThrow();
        f.player.setCentreX((short) ridden.getX());
        f.player.setCentreY((short) (ridden.getY() - ridden.solidYRadius() - f.player.getYRadius()));
        f.player.setYSpeed((short) 0x100);
        f.player.setAir(true);
        f.step(3);
        f.step(4);

        assertTrue(f.solids.previousStanding(ridden, f.player).standing(),
                "player must stand on dynamic ObjCrushBlocks$Part with real solid record");
        assertTrue(f.objects.isRidingObject(f.player, ridden));

        var tableBefore = f.objects.captureIdentityContext().requireIdentityTable();
        ObjectRefId riddenId = tableBefore.encodeObject(ridden);
        Map<Integer, Integer> widthsBySlot = parts.stream()
                .collect(Collectors.toMap(AbstractObjectInstance::getSlotIndex, ObjCrushBlocks.Part::solidWidth));

        CompositeSnapshot snap1 = f.capture();
        SolidExecutionSnapshot solidSnap = assertInstanceOf(SolidExecutionSnapshot.class, snap1.get("solid-execution"));
        assertTrue(solidSnap.previousStanding().stream()
                        .anyMatch(e -> riddenId.equals(e.objectId()) && e.standing()),
                "solid-execution snapshot must reference dynamic ObjCrushBlocks$Part");

        // Advance forward to establish expected positions, velocities, and player carry.
        f.step(5);
        f.step(6);
        List<String> expected1 = describeCrushParts(f.objects);
        int expectedPlayerX1 = f.player.getCentreX();
        int expectedPlayerY1 = f.player.getCentreY();

        // First destructive restore: previously dropped all 8 Parts and crashed DefaultSolidExecutionRegistry.
        assertDoesNotThrow(() -> f.restore(snap1));
        ObjCrushBlocks restored1 = activeSingle(f.objects, ObjCrushBlocks.class);
        assertNotSame(controller, restored1);
        List<ObjCrushBlocks.Part> restoredParts1 = activeSorted(f.objects, ObjCrushBlocks.Part.class);
        assertEquals(8, restoredParts1.size());
        ObjCrushBlocks.Part restoredRidden1 = assertInstanceOf(ObjCrushBlocks.Part.class,
                f.objects.captureIdentityContext().requireIdentityTable().resolveObject(riddenId, true));
        assertNotSame(ridden, restoredRidden1);
        assertTrue(f.solids.previousStanding(restoredRidden1, f.player).standing());
        for (ObjCrushBlocks.Part p : restoredParts1) {
            assertEquals(widthsBySlot.get(p.getSlotIndex()), p.solidWidth(),
                    "restored Part must retain its width/frame");
        }

        f.step(5);
        f.step(6);
        assertEquals(expected1, describeCrushParts(f.objects));
        assertEquals(expectedPlayerX1, f.player.getCentreX());
        assertEquals(expectedPlayerY1, f.player.getCentreY());

        // Second destructive restore (recapture after stepping, advance, restore again).
        CompositeSnapshot snap2 = f.capture();
        f.step(7);
        f.step(8);
        List<String> expected2 = describeCrushParts(f.objects);
        int expectedPlayerX2 = f.player.getCentreX();

        assertDoesNotThrow(() -> f.restore(snap2));
        f.step(7);
        f.step(8);
        assertEquals(expected2, describeCrushParts(f.objects));
        assertEquals(expectedPlayerX2, f.player.getCentreX());

        // Lifetime: unloading one Part clears ObjCrushBlocks.parts so recapture stays valid and ticks don't NPE.
        ObjCrushBlocks.Part unloaded = activeSorted(f.objects, ObjCrushBlocks.Part.class).getFirst();
        unloaded.setDestroyed(true);
        f.objects.removeDynamicObject(unloaded);
        assertDoesNotThrow(f::capture);
        assertDoesNotThrow(() -> f.step(9));

        // Lifetime: destroying controller causes remaining Parts to retire on next tick;
        // an orphan Part restored from a snapshot with controller absent retires cleanly without NPE.
        activeSingle(f.objects, ObjCrushBlocks.class).setDestroyed(true);
        CompositeSnapshot orphanSnap = f.capture();
        assertDoesNotThrow(() -> f.restore(orphanSnap));
        f.step(10);
        assertTrue(activeSorted(f.objects, ObjCrushBlocks.Part.class).isEmpty(),
                "orphan ObjCrushBlocks$Part must delete itself when controller slot no longer holds $33");
    }

    @Test
    void prizeSwitchRestoresSolidRecordsBottomPressOwnershipAndOutcomesAcrossRestores() throws Exception {
        ObjectSpawn prizeSpawn = spawn(0x380, 0x1A0, 0x3F, 0);
        Fixture f2 = openFixture(List.of(prizeSpawn), s -> new ObjPrizeSwitch(s), null);
        f2.camera().setX((short) 0x2C0);
        f2.camera().setY((short) 0x100);
        f2.objects.reset(f2.camera().getX());
        // Occupy slot 0 with a dynamic spacer while frame 1 exec-then-load places ObjPrizeSwitch into slot 1,
        // then free slot 0 before frame 2 init so FindObjSlot puts a companion into slot 0 (below placed switch,
        // still at routine 0 on the spawn frame).
        ObjStationarySpikeBall spacer = new ObjStationarySpikeBall(spawn(0x300, 0x180, 0x37, 0));
        f2.objects.addDynamicObject(spacer);
        spacer.setDestroyed(true); // slot 0 stays reserved during SpawnerBeforeObjectPass (putting prizeSpawn in slot 1), then frees before slot 1 runs!
        f2.step(1);

        List<ObjPrizeSwitch> spawnFrameSwitches = activeSorted(f2.objects, ObjPrizeSwitch.class);
        assertEquals(6, spawnFrameSwitches.size());
        ObjPrizeSwitch placed = spawnFrameSwitches.stream()
                .filter(s -> s.getSpawn().equals(prizeSpawn))
                .findFirst().orElseThrow();
        assertTrue(spawnFrameSwitches.getFirst().getSlotIndex() < placed.getSlotIndex(),
                "FindObjSlot must place a companion below the placed switch slot");

        // Verify construction family for all 5 dynamic companion switches.
        ObjectManagerSnapshot spawnOm = f2.objects.rewindSnapshottable().capture();
        ObjectRefId placedId = f2.objects.captureIdentityContext().requireIdentityTable().encodeObject(placed);
        List<ObjectManagerSnapshot.DynamicObjectEntry> companionEntries = spawnOm.dynamicObjects().stream()
                .filter(e -> e.className().equals(ObjPrizeSwitch.class.getName()))
                .toList();
        assertEquals(5, companionEntries.size());
        for (var entry : companionEntries) {
            assertNotNull(entry.constructionFamily());
            assertTrue(entry.constructionFamily().known());
            assertEquals(placedId, entry.constructionFamily().parentId());
        }

        // Destructive restore on spawn frame (while lower-slot companion is still at routine 0):
        // companion must keep index != 0 and NOT re-spawn 5 duplicate switches.
        CompositeSnapshot spawnSnap = f2.capture();
        f2.step(4);
        f2.step(5);
        List<String> expectedAfterSpawn = describePositions(f2.objects, ObjPrizeSwitch.class);
        assertEquals(6, expectedAfterSpawn.size());

        assertDoesNotThrow(() -> f2.restore(spawnSnap));
        f2.step(4);
        f2.step(5);
        assertEquals(expectedAfterSpawn, describePositions(f2.objects, ObjPrizeSwitch.class));

        // Now hit a dynamic companion switch from below (BottomSolidObject) with real player collision.
        ObjPrizeSwitch companion = activeSorted(f2.objects, ObjPrizeSwitch.class).stream()
                .filter(s -> !s.getSpawn().equals(prizeSpawn))
                .findFirst().orElseThrow();
        int origY = companion.getY();
        f2.player.setCentreX((short) companion.getX());
        // Position player overlapping bottom of switch while moving upward so Entry.BOTTOM triggers,
        // then pushed down with ySpeed = 0 (>= 0) which arms the prize switch.
        f2.player.setCentreY((short) (origY + companion.solidYRadius() + f2.player.getYRadius() - 2));
        f2.player.setYSpeed((short) -0x200);
        f2.player.setAir(true);
        f2.step(6);

        assertEquals(origY + 4, companion.getY(), "bottom hit must press dynamic ObjPrizeSwitch down by 4px");
        assertEquals(4, companion.solidYRadius(), "pressed ObjPrizeSwitch must reduce yRadius to 4");
        ObjectRefId companionId = f2.objects.captureIdentityContext().requireIdentityTable().encodeObject(companion);

        CompositeSnapshot pressedSnap = f2.capture();
        SolidExecutionSnapshot solidSnap = assertInstanceOf(SolidExecutionSnapshot.class, pressedSnap.get("solid-execution"));
        assertTrue(solidSnap.previousStanding().stream()
                        .anyMatch(e -> companionId.equals(e.objectId()) && e.kind() == ContactKind.BOTTOM),
                "solid-execution snapshot must record BOTTOM contact on dynamic ObjPrizeSwitch");

        // Move player clear and advance through arm countdown (16 frames) into outcome routine 4.
        f2.player.setCentreY((short) (origY + 0x40));
        f2.player.setYSpeed((short) 0);
        for (int frame = 7; frame <= 26; frame++) f2.step(frame);
        List<String> expectedAfterOutcome = describeAllActive(f2.objects);
        assertTrue(f2.objects.getActiveObjects().stream().anyMatch(o -> !(o instanceof ObjPrizeSwitch) && !o.isDestroyed()),
                "prize switch outcome must spawn prize/hazard actors");

        // First destructive restore from pressed state: previously threw Missing required object reference.
        assertDoesNotThrow(() -> f2.restore(pressedSnap));
        ObjPrizeSwitch restoredCompanion = assertInstanceOf(ObjPrizeSwitch.class,
                f2.objects.captureIdentityContext().requireIdentityTable().resolveObject(companionId, true));
        assertNotSame(companion, restoredCompanion);
        assertEquals(origY + 4, restoredCompanion.getY());
        assertEquals(4, restoredCompanion.solidYRadius());
        assertEquals(ContactKind.BOTTOM, f2.solids.previousStanding(restoredCompanion, f2.player).kind());

        f2.player.setCentreY((short) (origY + 0x40));
        f2.player.setYSpeed((short) 0);
        for (int frame = 7; frame <= 20; frame++) f2.step(frame);

        // Second destructive restore mid-countdown/outcome.
        CompositeSnapshot midSnap = f2.capture();
        for (int frame = 21; frame <= 26; frame++) f2.step(frame);
        assertEquals(expectedAfterOutcome, describeAllActive(f2.objects));

        assertDoesNotThrow(() -> f2.restore(midSnap));
        for (int frame = 21; frame <= 26; frame++) f2.step(frame);
        assertEquals(expectedAfterOutcome, describeAllActive(f2.objects));
    }

    @Test
    void bubbleRestoresStageAnimatorGrowthPlayerBreathingAndCountdownAcrossRestores() throws Exception {
        CdObjectArtProvider art = createSyntheticBubbleArtProvider();
        Fixture f = openFixture(List.of(), s -> new ObjBubble(s, false, 0), art);
        f.camera().setX((short) 0x100);
        f.camera().setY((short) 0x100);
        f.objects.reset(f.camera().getX());

        CdPlayerWater water = ((SonicCdPhysicsProvider) f.module.getPhysicsProvider()).stage().water();

        // Spawn a big spawner bubble (id $20, subtype 2) underwater below waterY (0x100).
        ObjBubble bigBubble = new ObjBubble(new ObjectSpawn(0x180, 0x190, 0x20, 2, 0, false, 0), false, 0);
        f.objects.addDynamicObject(bigBubble);
        int bubbleSlot = bigBubble.getSlotIndex();
        assertTrue(bubbleSlot >= 0);

        // Put Sonic underwater with low air (drownTimer = 8) above the bubble's path.
        f.player.setInWater(true);
        f.player.setCentreX((short) 0x180);
        f.player.setCentreY((short) 0x194);
        water.restore(new CdPlayerWater.Snapshot(true, 8, 30, 0, 1, 0, 0, 0, 0, false));
        assertEquals(8, water.drownTimer());

        // Spawn-frame capture (routine 0, animator == null).
        CompositeSnapshot spawnSnap = f.capture();
        f.step(1); // init + animate (frame 0) + rise
        f.step(2); // animate (frame 1, not yet grown) + rise

        // Mid-growth capture: animator is mid-script (before mapFrame == 6), grown == false, drownTimer still 8.
        assertEquals(8, water.drownTimer(), "bubble should not be breathable before reaching mapFrame 6");
        CompositeSnapshot midGrowthSnap = f.capture();

        // Advance forward: bubble animates to mapFrame 6 -> grown = true -> player breathes -> drownTimer resets to 30,
        // bubble switches to pop animation (routine 6 -> 8) and retires.
        f.step(3); // reaches mapFrame 6 -> grown = true -> touches player -> breathes & pops!
        assertEquals(0x1E, water.drownTimer(), "player must breathe at grown bubble");
        int poppedFrame = 3;
        int frames = 0;
        while (!activeSorted(f.objects, ObjBubble.class).isEmpty() && frames < 20) {
            f.step(++poppedFrame);
            frames++;
        }
        assertTrue(activeSorted(f.objects, ObjBubble.class).isEmpty(), "breathed bubble must finish pop and retire");
        int expectedPopFrames = frames;

        // First destructive restore (mid-growth): previously dropped ObjBubble (and without StageRewind animator was null),
        // so player NEVER breathed.
        assertDoesNotThrow(() -> f.restore(midGrowthSnap));
        ObjBubble restoredMid = activeSingle(f.objects, ObjBubble.class);
        assertNotSame(bigBubble, restoredMid);
        assertEquals(bubbleSlot, restoredMid.getSlotIndex());
        assertEquals(8, water.drownTimer());

        f.step(3);
        assertEquals(0x1E, water.drownTimer(), "restored mid-growth bubble must grow and let player breathe on exact frame");
        int restoredPopFrames = 0;
        int tick = 3;
        while (!activeSorted(f.objects, ObjBubble.class).isEmpty() && restoredPopFrames < 20) {
            f.step(++tick);
            restoredPopFrames++;
        }
        assertTrue(activeSorted(f.objects, ObjBubble.class).isEmpty());
        assertEquals(expectedPopFrames, restoredPopFrames, "restored bubble pop lifetime must match forward play");

        // Second destructive restore from spawn frame (routine 0), then mid-pop restore.
        assertDoesNotThrow(() -> f.restore(spawnSnap));
        f.step(1);
        f.step(2);
        f.step(3);
        assertEquals(0x1E, water.drownTimer());
        CompositeSnapshot midPopSnap = f.capture();
        assertEquals(1, activeSorted(f.objects, ObjBubble.class).size());

        assertDoesNotThrow(() -> f.restore(midPopSnap));
        int afterPopFrames = 0;
        int tick2 = 3;
        while (!activeSorted(f.objects, ObjBubble.class).isEmpty() && afterPopFrames < 20) {
            f.step(++tick2);
            afterPopFrames++;
        }
        assertEquals(expectedPopFrames, afterPopFrames);

        // Player countdown bubble (id $21, forPlayer = true, startAngle = 0x35, numberTimer = 3):
        // verify spawn-frame restore preserves forPlayer/startAngle/numberTimer and pinned routine $C -> pop $E -> retire.
        water.restore(new CdPlayerWater.Snapshot(true, 10, 30, 0, 1, 0, 0, 0, 0, false));
        ObjBubble countdown = new ObjBubble(new ObjectSpawn(0x170, 0x180, 0x21, 0, 0, false, 0), true, 0x35, 3);
        f.objects.addDynamicObject(countdown);
        CompositeSnapshot countdownSpawnSnap = f.capture();
        f.step(30);
        f.step(31);
        f.step(32); // pins at routine 0xC (numberTimer becomes 0x0F)
        String expectedPinned = describePositions(f.objects, ObjBubble.class).getFirst();

        assertDoesNotThrow(() -> f.restore(countdownSpawnSnap));
        f.step(30);
        f.step(31);
        f.step(32);
        assertEquals(expectedPinned, describePositions(f.objects, ObjBubble.class).getFirst());

        // Restore while pinned (routine 0xC), then verify it retires cleanly when air is replenished.
        CompositeSnapshot pinnedSnap = f.capture();
        assertDoesNotThrow(() -> f.restore(pinnedSnap));
        f.step(33);
        assertEquals(1, activeSorted(f.objects, ObjBubble.class).size());
        water.restore(new CdPlayerWater.Snapshot(true, 0x1E, 30, 0, 1, 0, 0, 0, 0, false));
        f.step(34);
        assertTrue(activeSorted(f.objects, ObjBubble.class).isEmpty(),
                "restored pinned countdown bubble must retire once player has air (> $0C)");
    }

    @Test
    void collapseFloorRestoresSolidContactAndFallingPiecesBeforeAndAfterParentRetires() throws Exception {
        ObjectSpawn floorSpawn = spawn(0x340, 0x180, 0x39, 2);
        Fixture f = openFixture(List.of(floorSpawn), s -> new TtzCollapseFloor(s), null);
        f.camera().setX((short) 0x2C0);
        f.camera().setY((short) 0x100);
        f.objects.reset(f.camera().getX());
        f.step(1);

        TtzCollapseFloor floor = activeSingle(f.objects, TtzCollapseFloor.class);
        // Stand Sonic on top of collapse floor so TopSolidObject triggers collapse (routine 2 -> 4).
        f.player.setCentreX((short) floor.getX());
        f.player.setCentreY((short) (floor.getY() - floor.solidYRadius() - f.player.getYRadius()));
        f.player.setYSpeed((short) 0x100);
        f.player.setAir(true);
        f.step(2);
        assertEquals(4, floor.routine(), "standing on TtzCollapseFloor must trigger shake routine 4");

        // Advance through 8-frame shake until routine 6 drops the first column (spawning 2 dynamic Pieces).
        int frame = 2;
        while (activeSorted(f.objects, TtzCollapseFloor.Piece.class).isEmpty() && frame < 20) {
            f.step(++frame);
        }
        List<TtzCollapseFloor.Piece> pieces = activeSorted(f.objects, TtzCollapseFloor.Piece.class);
        assertEquals(2, pieces.size(), "first dropped column must spawn 2 falling Pieces");
        assertEquals(1, floor.columns());

        // Verify both dynamic Pieces carry real construction family pointing to TtzCollapseFloor.
        ObjectManagerSnapshot omSnap = f.objects.rewindSnapshottable().capture();
        ObjectRefId floorId = f.objects.captureIdentityContext().requireIdentityTable().encodeObject(floor);
        List<ObjectManagerSnapshot.DynamicObjectEntry> pieceEntries = omSnap.dynamicObjects().stream()
                .filter(e -> e.className().equals(TtzCollapseFloor.Piece.class.getName()))
                .toList();
        assertEquals(2, pieceEntries.size());
        for (var entry : pieceEntries) {
            assertNotNull(entry.constructionFamily());
            assertTrue(entry.constructionFamily().known());
            assertEquals(floorId, entry.constructionFamily().parentId());
        }

        // First destructive restore while floor is still alive and 2 Pieces are active (one with timer=4, one timer=0).
        CompositeSnapshot midCollapseSnap = f.capture();
        int fRef = frame;
        for (int i = 0; i < 6; i++) f.step(++fRef);
        List<String> expectedMidPieces = describePositions(f.objects, TtzCollapseFloor.Piece.class);
        assertEquals(2, expectedMidPieces.size());

        assertDoesNotThrow(() -> f.restore(midCollapseSnap));
        assertEquals(2, activeSorted(f.objects, TtzCollapseFloor.Piece.class).size(),
                "destructive restore must recreate TtzCollapseFloor$Piece actors");
        int fCheck = frame;
        for (int i = 0; i < 6; i++) f.step(++fCheck);
        assertEquals(expectedMidPieces, describePositions(f.objects, TtzCollapseFloor.Piece.class));

        // Continue until TtzCollapseFloor drops its last column and deletes itself while Pieces are still falling.
        while (!activeSorted(f.objects, TtzCollapseFloor.class).isEmpty() && fCheck < 40) {
            f.step(++fCheck);
        }
        assertTrue(activeSorted(f.objects, TtzCollapseFloor.class).isEmpty(), "floor should retire after last column");
        List<TtzCollapseFloor.Piece> orphanPieces = activeSorted(f.objects, TtzCollapseFloor.Piece.class);
        assertFalse(orphanPieces.isEmpty(), "falling pieces should outlive retired collapse floor");

        // Second destructive restore after parent TtzCollapseFloor is gone: pieces still recreate and fall off screen.
        CompositeSnapshot afterParentSnap = f.capture();
        int fOrphanRef = fCheck;
        for (int i = 0; i < 4; i++) f.step(++fOrphanRef);
        List<String> expectedOrphanPositions = describePositions(f.objects, TtzCollapseFloor.Piece.class);

        assertDoesNotThrow(() -> f.restore(afterParentSnap));
        assertEquals(orphanPieces.size(), activeSorted(f.objects, TtzCollapseFloor.Piece.class).size());
        int fOrphanCheck = fCheck;
        for (int i = 0; i < 4; i++) f.step(++fOrphanCheck);
        assertEquals(expectedOrphanPositions, describePositions(f.objects, TtzCollapseFloor.Piece.class));

        // Advance until all falling pieces fall off screen and destroy themselves.
        for (int i = 0; i < 120 && !activeSorted(f.objects, TtzCollapseFloor.Piece.class).isEmpty(); i++) {
            f.step(++fOrphanCheck);
        }
        assertTrue(activeSorted(f.objects, TtzCollapseFloor.Piece.class).isEmpty(),
                "restored pieces must retire once they fall off screen");
    }

    private static CdObjectArtProvider createSyntheticBubbleArtProvider() {
        byte[] image = new byte[0x40000];
        var tables = CdObjectTables.regional("ttz").forRelease(CdReleaseVariant.USA);
        // R41B bubbleAnimations table: anim 2 grows (0 -> 1 -> 6 -> $FF loop), anim 5 pops (7 -> $FC routine+2).
        int bubbleAnims = tables.offset(CdStagePayload.R41B, "bubbleAnimations");
        writeAnimTable(image, bubbleAnims, Map.of(
                2, new byte[]{0, 0, 1, 6, (byte) 0xFF},
                5, new byte[]{0, 7, 8, (byte) 0xFC}
        ));
        // R41B playerBubbleAnimations table: anim 0 shows digit (0 -> 1 -> $FF), anim 7 pops (2 -> $FC).
        int playerAnims = tables.offset(CdStagePayload.R41B, "playerBubbleAnimations");
        writeAnimTable(image, playerAnims, Map.of(
                0, new byte[]{0, 0, 1, (byte) 0xFF},
                7, new byte[]{0, 2, (byte) 0xFC}
        ));
        // Leave wobbleTable zeroed (valid signed bytes 0) so x stays deterministic over the player.
        CdObjectArtProvider art = mock(CdObjectArtProvider.class);
        when(art.payload()).thenReturn(CdStagePayload.R41B);
        when(art.image()).thenReturn(CdStageImage.forStage(image, CdStagePayload.R41B, CdReleaseVariant.USA));
        return art;
    }

    private static void writeAnimTable(byte[] buf, int tableOffset, Map<Integer, byte[]> scripts) {
        int cursor = tableOffset + 0x40;
        for (var entry : scripts.entrySet()) {
            int rel = cursor - tableOffset;
            int ptr = tableOffset + entry.getKey() * 2;
            buf[ptr] = (byte) ((rel >>> 8) & 0xFF);
            buf[ptr + 1] = (byte) (rel & 0xFF);
            byte[] script = entry.getValue();
            System.arraycopy(script, 0, buf, cursor, script.length);
            cursor += script.length;
        }
    }

    private static Fixture openFixture(
            List<ObjectSpawn> spawns,
            Function<ObjectSpawn, ObjectInstance> factory,
            CdObjectArtProvider art) throws Exception {
        SonicCdGameModule base = new SonicCdGameModule();
        ObjectRegistry registry = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn spawn) { return factory.apply(spawn); }
            @Override public void reportCoverage(List<ObjectSpawn> all) { }
            @Override public String getPrimaryName(int objectId) { return Integer.toHexString(objectId); }
        };
        var module = new DelegatingGameModule(base, "test:ttz-rewind") {
            @Override public TouchResponseTable createTouchResponseTable(GameDataSource source) { return null; }
            @Override public ObjectRegistry createObjectRegistry() { return registry; }
            @Override
            public <T> T getGameService(Class<T> type) {
                if (art != null && type == CdObjectArtProvider.class) return type.cast(art);
                return super.getGameService(type);
            }
        };
        SessionManager.clear();
        GameplayModeContext context = SessionManager.openGameplaySession(module);
        GameplaySessionFactory.attachManagers(context, EngineServices.current());
        Sonic player = new Sonic("sonic", (short) 0x200, (short) 0x180);
        context.getSpriteManager().addSprite(player);
        context.getCamera().setFocusedSprite(player);
        var level = context.getLevelManager();
        level.initializeCollisionOnly(new EmptyLevel(spawns), 0, 0);
        level.initObjectManager();
        ObjectManager objects = level.getObjectManager();
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        DefaultSolidExecutionRegistry solids = assertInstanceOf(
                DefaultSolidExecutionRegistry.class, context.getSolidExecutionRegistry());
        var rewind = context.getRewindRegistry();
        rewind.deregister("solid-execution");
        rewind.register(objects.rewindSnapshottable());
        rewind.register(solids);
        return new Fixture(base, context, objects, solids, player);
    }

    private record Fixture(
            SonicCdGameModule module,
            GameplayModeContext context,
            ObjectManager objects,
            DefaultSolidExecutionRegistry solids,
            Sonic player) {
        com.openggf.camera.Camera camera() { return context.getCamera(); }

        void step(int frameCounter) {
            objects.update(camera().getX(), player, List.of(), frameCounter, false);
            for (ObjectInstance obj : objects.getActiveObjects()) {
                if (obj instanceof AbstractObjectInstance live && !live.isDestroyed()) {
                    live.refreshPostCameraRenderState();
                }
            }
        }

        CompositeSnapshot capture() {
            return context.getRewindRegistry().capture();
        }

        void restore(CompositeSnapshot snapshot) {
            context.getRewindRegistry().restore(snapshot);
        }
    }

    private static final class EmptyLevel extends AbstractLevel {
        EmptyLevel(List<ObjectSpawn> spawns) {
            super(0);
            palettes = new com.openggf.level.Palette[PALETTE_COUNT];
            java.util.Arrays.setAll(palettes, ignored -> new com.openggf.level.Palette());
            patterns = new com.openggf.level.Pattern[]{new com.openggf.level.Pattern()};
            chunks = new com.openggf.level.Chunk[]{new com.openggf.level.Chunk()};
            blocks = new com.openggf.level.Block[]{new com.openggf.level.Block()};
            solidTiles = new com.openggf.level.SolidTile[]{
                    new com.openggf.level.SolidTile(0, new byte[16], new byte[16], (byte) 0)};
            patternCount = chunkCount = blockCount = solidTileCount = 1;
            map = new com.openggf.level.Map(2, 16, 16);
            maxX = maxY = 16 * getBlockPixelSize();
            objects = List.copyOf(spawns);
            rings = List.of();
        }
    }

    private static ObjectSpawn spawn(int x, int y, int objectId, int subtype) {
        return new ObjectSpawn(x, y, objectId, subtype, 0, false, y);
    }

    private static void assertCompactCaptures(Class<? extends AbstractObjectInstance> cls, String... fieldNames) {
        var selection = RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(cls).orElseThrow();
        assertTrue(selection.compact(), () -> cls.getSimpleName() + " must stay on the compact rewind schema");
        for (String name : fieldNames) {
            assertTrue(selection.capturedFields().contains(new FieldKey(cls.getName(), name)),
                    () -> cls.getSimpleName() + "#" + name + " must be captured");
        }
    }

    private static <T extends AbstractObjectInstance> T activeSingle(ObjectManager objects, Class<T> cls) {
        List<T> found = activeSorted(objects, cls);
        assertEquals(1, found.size(), () -> "expected 1 " + cls.getSimpleName() + ", got " + found.size());
        return found.getFirst();
    }

    private static <T extends AbstractObjectInstance> List<T> activeSorted(ObjectManager objects, Class<T> cls) {
        return objects.getActiveObjects().stream()
                .filter(cls::isInstance)
                .map(cls::cast)
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .toList();
    }

    private static List<String> describeCrushParts(ObjectManager objects) {
        return activeSorted(objects, ObjCrushBlocks.Part.class).stream()
                .map(p -> p.getSlotIndex() + ":" + p.getX() + "," + p.getY()
                        + ":w" + p.solidWidth() + ":vx" + p.solidXVelocity())
                .toList();
    }

    private static <T extends AbstractObjectInstance> List<String> describePositions(ObjectManager objects, Class<T> cls) {
        return activeSorted(objects, cls).stream()
                .map(o -> o.getSlotIndex() + ":" + o.getX() + "," + o.getY())
                .toList();
    }

    private static List<String> describeAllActive(ObjectManager objects) {
        return objects.getActiveObjects().stream()
                .filter(AbstractObjectInstance.class::isInstance)
                .map(AbstractObjectInstance.class::cast)
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .map(o -> o.getClass().getSimpleName() + "@" + o.getSlotIndex() + ":" + o.getX() + "," + o.getY())
                .toList();
    }
}
