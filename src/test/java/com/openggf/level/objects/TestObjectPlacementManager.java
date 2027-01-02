package com.openggf.level.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.objects.S2ObjectWindowing;
import com.openggf.game.soniccd.objects.CdObjectWindowing;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyByte;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TestObjectPlacementManager {
    @Test
    void cdCounterCursorLoadsTheVisibleRightEdgeAndRetracesIt() {
        var rock = new ObjectSpawn(0xD60, 0x2EE, 0x1B, 0, 0, false, 0);
        var placement = new ObjectPlacementController(List.of(rock), () -> 800);
        placement.setWindowingStrategy(CdObjectWindowing.INSTANCE);
        placement.enableCounterBasedRespawn();
        placement.enableSpawnerBeforeObjectPass();
        placement.bindFrameStartSpawner((spawn, counter) -> true, () -> {});
        // The $A00 chunk reaches $DA0 in an 800px view, but only $C80 at native width.
        placement.reset(0xA00);
        for (int x : new int[]{0xA00, 0x980, 0xAA0}) {
            placement.runSpawnerBeforeObjectPass(x);
            assertEquals(x != 0x980, placement.isBetweenLoadCursors(rock));
        }
    }

    @Test
    void twoAxisWindowRetirementStopsFallbackPlaneSwitchesWithoutClearingRespawn() {
        for (int cameraX : new int[]{0x680, 0x200}) {
            var marker = new ObjectSpawn(0x500, 0x600, 2, 8, 0, false, 0x600, 0);
            var placement = new ObjectPlacementController(List.of(marker), () -> 320);
            placement.setTwoAxisCursorPlacement(true);
            placement.reset(0x400);
            placement.loadTwoAxisCursorPass((source, respawn) -> {
                placement.setTwoAxisRespawnLoaded(respawn);
                return true;
            }, () -> true);
            var switchers = new ObjectPlaneSwitcherController(placement, 2,
                    new PlaneSwitcherConfig((byte) 0xC, (byte) 0xD, (byte) 0xE, (byte) 0xF));
            var player = mock(PlayableEntity.class);
            when(player.getCentreX()).thenReturn((short) 0x4F0);
            when(player.getCentreY()).thenReturn((short) 0x600);
            switchers.update(player, source -> false);

            // Keep the participant behind the camera while either X edge retires
            // the marker. A placement-only consumer must not run it afterward.
            placement.update(cameraX);
            placement.loadTwoAxisCursorPass((source, respawn) -> false, () -> true);
            when(player.getCentreX()).thenReturn((short) 0x510);
            switchers.update(player, source -> false);
            verify(player, never())
                    .setTopSolidBit(anyByte());
            assertEquals(0x80, placement.captureRewindState(0, 0).objState()[0] & 0x80,
                    "window retirement must leave the live occurrence's ORT byte intact");
        }
    }

    @Test
    void twoAxisCursorsKeepActualAllocationRecoveryAcrossRestore() {
        List<ObjectSpawn> layout = List.of(
                new ObjectSpawn(0x100, 0x100, 1, 0, 0, false, 0x100, 0),
                new ObjectSpawn(0x310, 0x100, 2, 0, 0, false, 0x100, 1),
                new ObjectSpawn(0x320, 0x100, 3, 0, 0, false, 0x100, 2),
                new ObjectSpawn(0x1000, 0x100, 4, 0, 0, false, 0x100, 3));
        var manager = new ObjectPlacementController(layout, () -> 320);
        manager.setTwoAxisCursorPlacement(true);
        manager.reset(0x400);
        manager.loadTwoAxisCursorPass((source, respawn) -> true, () -> true);
        boolean[] free = {true};
        manager.update(0x380);
        manager.loadTwoAxisCursorPass((source, respawn) -> {
            assertEquals(layout.get(2), source);
            assertEquals(2, respawn);
            manager.setTwoAxisRespawnLoaded(respawn);
            free[0] = false;
            return true;
        }, () -> free[0]);
        assertEquals(4, manager.getLeftCursorIndex());
        assertEquals(3, manager.getBwdCounter());
        var snapshot = manager.captureRewindState(0, Integer.MIN_VALUE);
        var restored = new ObjectPlacementController(layout, () -> 320);
        restored.setTwoAxisCursorPlacement(true);
        restored.restoreRewindState(snapshot);
        List<ObjectSpawn> resumed = new ArrayList<>();
        List<Integer> bytes = new ArrayList<>();
        restored.update(0x300);
        restored.loadTwoAxisCursorPass((source, respawn) -> {
            resumed.add(source);
            bytes.add(respawn);
            restored.setTwoAxisRespawnLoaded(respawn);
            return true;
        }, () -> true);
        assertEquals(List.of(layout.get(2), layout.get(1)), resumed);
        assertEquals(List.of(1, 0), bytes);
    }

    @Test
    void returningFromNegativeVisibleCameraRebuildsOrderedCursorOwnership() {
        // The negative visible origin is represented as coarse $FF80. Recover
        // the current window in ROM order; do not confuse that wrap with the
        // native first-chunk backward borrow exercised independently below.
        List<ObjectSpawn> layout = List.of(
                new ObjectSpawn(0, 0x0100, 0x01, 0, 0, false, 0),
                new ObjectSpawn(0x0080, 0x0100, 0x02, 0, 0, false, 0),
                new ObjectSpawn(0x00A0, 0x0100, 0x03, 0, 0, false, 0),
                new ObjectSpawn(0x027F, 0x0100, 0x04, 0, 0, false, 0),
                new ObjectSpawn(0x0280, 0x0100, 0x05, 0, 0, false, 0),
                new ObjectSpawn(0x039F, 0x0100, 0x06, 0, 0, false, 0),
                new ObjectSpawn(0x03A0, 0x0100, 0x07, 0, 0, false, 0),
                new ObjectSpawn(0x4000, 0x0100, 0x08, 0, 0, false, 0));
        for (ObjectWindowingStrategy strategy : List.of(ObjectWindowingStrategy.LEGACY, S2ObjectWindowing.INSTANCE)) {
            for (int width : new int[] {320, 800}) {
                int end = width == 320 ? 4 : 6; // Strict native $280 / wide $3A0 right edge.
                List<ObjectSpawn> expected = layout.subList(0, end);
                for (int previous : new int[] {-3, -16}) {
                    for (int landing : new int[] {0, 8, 127}) {
                        ObjectPlacementController manager = new ObjectPlacementController(layout, () -> width);
                        manager.setWindowingStrategy(strategy);
                        manager.setTwoAxisCursorPlacement(true);
                        manager.reset(0);
                        manager.loadTwoAxisCursorPass((source, respawn) -> true, () -> true);
                        manager.update(previous);
                        manager.loadTwoAxisCursorPass((source, respawn) -> true, () -> true);
                        assertEquals(layout.size(), manager.getLeftCursorIndex());
                        assertEquals(layout.size(), manager.getCursorIndex());
                        assertTrue(manager.getActiveSpawns().isEmpty());
                        var before = manager.captureRewindState(0, Integer.MIN_VALUE);
                        for (int cycle = 0; cycle < 2; cycle++) {
                            manager.restoreRewindState(before);
                            manager.update(landing);
                            List<ObjectSpawn> loaded = new ArrayList<>();
                            manager.loadTwoAxisCursorPass((source, respawn) -> {
                                loaded.add(source);
                                return true;
                            }, () -> true);
                            String context = "width=" + width + " camera=" + previous + "->" + landing;
                            assertEquals(expected, List.copyOf(manager.getActiveSpawns()), context);
                            assertEquals(0, manager.getLeftCursorIndex(), context);
                            assertEquals(end, manager.getCursorIndex(), context);
                            assertEquals(0, manager.getLastCameraChunk(), context);
                            assertEquals(expected, loaded, context);
                            assertEquals(0, manager.getBwdCounter(), context);
                            assertEquals(end, manager.getFwdCounter(), context);
                        }
                    }
                }
            }
        }
    }

    @Test
    void backwardMoveToTheFirstChunkLoadsNothingBehindTheCursor() {
        // S3K loc_1B864 and S2 ObjectsManager_GoingBackward subtract $80 from the new coarse X
        // and branch on the borrow (sonic3k.asm:37644-37645, s2.asm:33051-33052), so a backward
        // pass that lands in the first chunk walks the back cursor for nothing. The SSZ2
        // Knuckles credits jump from $1CF to 0 therefore never reloads the HPZ teleporter pad
        // at X $A0 that Sprite_OnScreen_Test deleted while the camera stood at $240.
        ObjectSpawn pad = new ObjectSpawn(0x00A0, 0x04B0, 0x79, 0, 0, false, 0);
        ObjectSpawn later = new ObjectSpawn(0x0400, 0x0100, 0x01, 0, 0, false, 0);
        for (int landing : new int[] {0x0000, 0x007F, 0x0080}) {
            ObjectPlacementController manager = new ObjectPlacementController(List.of(pad, later), () -> 320);
            manager.reset(0x0100);
            assertTrue(manager.getActiveSpawns().contains(pad), "pad loads with the level");
            manager.update(0x0240);
            assertFalse(manager.getActiveSpawns().contains(pad), "the back cursor passes the pad at $240");
            manager.update(0x01CF);
            assertFalse(manager.getActiveSpawns().contains(pad), "coarse $180 - $80 = $100 is past the pad");
            manager.update(landing);
            boolean borrows = (landing & 0xFF80) - 0x80 < 0;
            assertEquals(!borrows, manager.getActiveSpawns().contains(pad),
                    "backward pass to $" + Integer.toHexString(landing) + (borrows ? " borrows" : " loads x > 0"));
        }
    }

    @Test
    public void testWindowingAndRememberedObjects() {
        ObjectSpawn spawnA = new ObjectSpawn(0, 0, 0x01, 0, 0, false, 0);
        // ROM parity: only respawn-tracked layout entries own a respawn-table
        // slot (obRespawnNo != 0) and can persist destruction. Use a
        // respawn-tracked spawn here (id-byte remember bit / yWord bit 15).
        ObjectSpawn spawnB = new ObjectSpawn(800, 0, 0x02, 0, 0, true, 0x8000);

        ObjectPlacementController manager = new ObjectPlacementController(List.of(spawnA, spawnB), () -> 320);
        manager.reset(0);

        assertTrue(manager.getActiveSpawns().contains(spawnA));
        assertFalse(manager.getActiveSpawns().contains(spawnB));

        manager.update(500);
        assertTrue(manager.getActiveSpawns().contains(spawnB));

        manager.markRemembered(spawnB);
        // Spawn stays in active window but is marked as remembered
        assertTrue(manager.getActiveSpawns().contains(spawnB));
        assertTrue(manager.isRemembered(spawnB));

        manager.update(2000);
        // Spawn scrolled out of window
        assertFalse(manager.getActiveSpawns().contains(spawnB));
        // But still remembered
        assertTrue(manager.isRemembered(spawnB));

        manager.update(0);
        // Spawn not in window at camera X=0
        assertFalse(manager.getActiveSpawns().contains(spawnB));
    }

    @Test
    public void testNonRespawnTrackedSpawnIsNotRemembered() {
        // ROM parity: a layout entry without the remember bit gets obRespawnNo == 0,
        // so RememberState simply DeleteObjects it without touching any respawn-table
        // bit (docs/s1disasm/_incObj/sub RememberState.asm:16-21). The next ObjPosLoad
        // cursor crossing re-creates a fresh copy, so markRemembered must be a no-op
        // for non-respawn-tracked spawns (e.g. MZ3's below-screen SmashBlock cluster).
        ObjectSpawn spawn = new ObjectSpawn(500, 0, 0x51, 0, 0, false, 0);
        ObjectPlacementController manager = new ObjectPlacementController(List.of(spawn), () -> 320);
        manager.reset(0);
        assertTrue(manager.getActiveSpawns().contains(spawn));

        manager.markRemembered(spawn);
        assertFalse(manager.isRemembered(spawn),
                "Non-respawn-tracked spawns cannot persist destruction (ROM obRespawnNo == 0)");

        // Scroll away and back: the spawn re-loads fresh because it was never remembered.
        manager.update(2000);
        assertFalse(manager.getActiveSpawns().contains(spawn));
        manager.update(0);
        assertTrue(manager.getActiveSpawns().contains(spawn),
                "Non-respawn-tracked spawn re-creates fresh on camera return");
    }

    @Test
    public void testS3kTwoAxisPlacementTracksEveryLayoutEntry() {
        ObjectSpawn monitor = new ObjectSpawn(0x2CE8, 0x0670, 0x01, 0x07, 0,
                false, 0x0670);
        ObjectPlacementController manager = new ObjectPlacementController(
                List.of(monitor), () -> 320);
        manager.setTwoAxisCursorPlacement(true);
        manager.reset(0x2C00);

        manager.markRemembered(monitor);

        assertTrue(manager.isRemembered(monitor),
                "S3K Load_Sprites assigns respawn_addr to every six-byte layout entry, "
                        + "independent of the Y word's high bit");
    }

    @Test
    public void testRememberedObjectDoesNotRespawnOnCameraReturn() {
        // Simulates: break a block, scroll away, scroll back - block should NOT reappear
        ObjectSpawn spawn = new ObjectSpawn(500, 0, 0x32, 0, 0, true, 0x8000);
        ObjectPlacementController manager = new ObjectPlacementController(List.of(spawn), () -> 320);

        // Camera starts at 0 - spawn at x=500 is within load-ahead range (0x280=640)
        manager.reset(0);
        assertTrue(manager.getActiveSpawns().contains(spawn), "Spawn should be in active window initially");

        // Break the block: mark as remembered (single-arg - used by Placement directly)
        manager.markRemembered(spawn);
        assertTrue(manager.getActiveSpawns().contains(spawn), "Spawn should still be in active (single-arg doesn't remove)");
        assertTrue(manager.isRemembered(spawn), "Spawn should be remembered");

        // Scroll far right - spawn goes out of window
        manager.update(2000);
        assertFalse(manager.getActiveSpawns().contains(spawn), "Spawn should have left the window");
        assertTrue(manager.isRemembered(spawn), "Spawn should still be remembered");

        // Scroll back to original position - spawn should NOT reappear
        manager.update(0);
        assertFalse(manager.getActiveSpawns().contains(spawn), "Remembered spawn should NOT reappear on camera return");
        assertTrue(manager.isRemembered(spawn), "Spawn should still be remembered after return");

        // Try again: scroll to have spawn in range
        manager.update(300);
        assertFalse(manager.getActiveSpawns().contains(spawn), "Remembered spawn should NOT reappear when scrolling into range");
    }

    @Test
    public void testRememberedObjectStaysInActiveWhenCameraDoesNotMove() {
        // BUG SCENARIO: break a block, camera stays at same X (player falls vertically)
        // The spawn stays in the active window the whole time. After the object is
        // destroyed, syncActiveSpawns will see the spawn still in activeSpawns,
        // the old instance gone from activeObjects, and will create a NEW instance.
        // This is the "broken blocks reappear" bug.
        ObjectSpawn spawn = new ObjectSpawn(500, 0, 0x32, 0, 0, true, 0x8000);
        ObjectPlacementController manager = new ObjectPlacementController(List.of(spawn), () -> 320);

        manager.reset(0);
        assertTrue(manager.getActiveSpawns().contains(spawn), "Spawn should be in active window");

        // Mark as remembered using single-arg (as if the object broke)
        // IMPORTANT: The single-arg version does NOT remove from active
        manager.markRemembered(spawn);
        assertTrue(manager.isRemembered(spawn), "Spawn is remembered");

        // Camera doesn't move (player falls vertically)
        manager.update(0);

        // The spawn is still in the active window AND remembered.
        // syncActiveSpawns should check isRemembered before creating a new instance.
        // But since the spawn is still in active, it will be iterated.
        assertTrue(manager.getActiveSpawns().contains(spawn), "Spawn is still in active (camera didn't move)");
        assertTrue(manager.isRemembered(spawn), "Spawn is still remembered");
    }

    @Test
    public void testMarkRememberedWithDifferentReferenceViaEqualsFallback() {
        // Tests the equals-based fallback in getSpawnIndex:
        // When markRemembered is called with a spawn reference that is structurally
        // equal but NOT identity-equal to the canonical reference in the spawns list,
        // the fallback should still find the correct index and set the remembered bit.
        ObjectSpawn canonical = new ObjectSpawn(500, 0, 0x32, 0, 0, true, 0x8000);
        ObjectPlacementController manager = new ObjectPlacementController(List.of(canonical), () -> 320);

        manager.reset(0);
        assertTrue(manager.getActiveSpawns().contains(canonical), "Spawn should be in active window");

        // Create a structurally equal but identity-different spawn
        ObjectSpawn differentRef = new ObjectSpawn(500, 0, 0x32, 0, 0, true, 0x8000);
        assertTrue(canonical.equals(differentRef), "Spawns should be equal by value");
        assertFalse(canonical == differentRef, "Spawns should NOT be identity-equal");

        // Mark remembered using the different reference - should work via fallback
        manager.markRemembered(differentRef);
        assertTrue(manager.isRemembered(canonical), "Spawn should be remembered even with different reference");
        assertTrue(manager.isRemembered(differentRef), "Spawn should also be remembered when queried with different ref");

        // Scroll away and back - spawn should NOT reappear
        manager.update(2000);
        assertFalse(manager.getActiveSpawns().contains(canonical), "Spawn should have left the window");

        manager.update(0);
        assertFalse(manager.getActiveSpawns().contains(canonical), "Remembered spawn should NOT reappear on camera return");
    }

    @Test
    public void testRemoveFromActiveLatchesPermanentlyUntilLevelReset() {
        // ROM parity: bit 7 of Object_respawn_table (sonic3k.asm Touch_EnemyNormal
        // line 20945; S2/S1 RememberState in sub RememberState.asm) is set on spawn
        // and cleared only when a still-alive object self-destructs via
        // Sprite_OnScreen_Test family (sonic3k.asm:37311-37428, bclr #7,(a2)).
        // After a player kill the badnik becomes Obj_Explosion and never walks
        // that path, so destroyedInWindow stays latched permanently for the rest
        // of the level (until level-init wipes the table at sonic3k.asm loc_1B784).
        // See AIZ trace F2202 fix.
        ObjectSpawn spawn = new ObjectSpawn(500, 0, 0x1A, 0, 0, false, 0);
        ObjectPlacementController manager = new ObjectPlacementController(List.of(spawn), () -> 320);
        manager.enablePermanentDestroyLatch();

        manager.reset(0);
        assertTrue(manager.getActiveSpawns().contains(spawn));

        // Object destroyed while still in window: should not respawn immediately.
        manager.removeFromActive(spawn);
        assertFalse(manager.getActiveSpawns().contains(spawn));
        manager.update(0);
        assertFalse(manager.getActiveSpawns().contains(spawn));

        // Move forward far enough that spawn leaves the active window.
        // ROM parity: cursor advancement past a destroyed badnik does NOT
        // clear bit 7 of Object_respawn_table.
        manager.update(1400);
        assertFalse(manager.getActiveSpawns().contains(spawn));

        // Returning camera into range must NOT respawn the destroyed badnik:
        // ROM keeps bit 7 of Object_respawn_table set permanently after a kill.
        manager.update(200);
        assertFalse(manager.getActiveSpawns().contains(spawn),
                "ROM keeps destroyed badniks permanently absent (Object_respawn_table bit 7 stays set)");

        // Wholesale reset (level reload) clears the latch.
        manager.reset(0);
        assertTrue(manager.getActiveSpawns().contains(spawn),
                "Level reset (sonic3k.asm loc_1B784 clr.l (a3)+) wipes the respawn table");
    }

    @Test
    public void testDormantNonCounterSpawnSurvivesSmallBackwardCameraMotion() {
        ObjectSpawn spawn = new ObjectSpawn(0x17C0, 0x0860, 0x41, 0, 0, false, 0x0860);
        ObjectPlacementController manager = new ObjectPlacementController(List.of(spawn), () -> 320);

        manager.reset(0x1736);
        assertTrue(manager.getActiveSpawns().contains(spawn));

        manager.markDormant(spawn);
        manager.update(0x16F0);

        assertTrue(manager.getActiveSpawns().contains(spawn),
                "Spawn remains inside the front/back cursor window");
        assertTrue(manager.isDormant(spawn),
                "Backward camera movement inside the same cursor window must not re-enable it");

        manager.update(0x1540);
        assertFalse(manager.getActiveSpawns().contains(spawn),
                "Retreating the front cursor past the spawn removes it from the active window");
        assertFalse(manager.isDormant(spawn),
                "Once the cursor has passed the entry, a later scan can load it again");
    }

    @Test
    void forwardSpawnerRetriesParkedEntryWithTheSameSavedFlagsId() {
        ObjectSpawn loaded = new ObjectSpawn(0x0280, 0x0100, 0x2D, 0, 0, true, 0x0100);
        ObjectSpawn parked = new ObjectSpawn(0x0290, 0x0100, 0x2E, 0, 0, true, 0x0100);
        var placement = new ObjectPlacementController(List.of(loaded, parked), () -> 320);
        placement.enableCounterBasedRespawn();
        placement.enableSpawnerBeforeObjectPass();
        placement.unmarkEntryOnFailedSpawn();
        placement.reset(0);

        List<Integer> attempts = new ArrayList<>();
        placement.updateAndLoad(0x0080, (spawn, savedFlagsId) -> {
            attempts.add(savedFlagsId);
            return spawn == loaded;
        });
        assertEquals(List.of(1, 2), attempts);

        List<ObjectSpawn> retried = new ArrayList<>();
        List<Integer> retryIds = new ArrayList<>();
        ObjectPlacementController.SpawnCallback freeSlot = (spawn, savedFlagsId) -> {
            retried.add(spawn);
            retryIds.add(savedFlagsId);
            return true;
        };
        placement.updateAndLoad(0x0081, freeSlot);
        assertTrue(retried.isEmpty(), "A free slot alone does not restart the forward scan");

        placement.updateAndLoad(0x0100, freeSlot);
        assertEquals(List.of(parked), retried);
        assertEquals(List.of(2), retryIds, "The parked object must reuse its saved-flags byte");
    }

    @Test
    public void testBackwardCounteredNonTrackedSpawnCreatesInlineDuringUpdateAndLoad() {
        ObjectSpawn spawn = new ObjectSpawn(0x0AD0, 0, 0x32, 0, 0, false, 0);
        ObjectPlacementController manager = new ObjectPlacementController(List.of(spawn), () -> 320);
        manager.enableCounterBasedRespawn();
        manager.reset(0x0B82);

        List<ObjectSpawn> created = new ArrayList<>();
        manager.updateAndLoad(0x0B7E, (newSpawn, counterValue) -> {
            created.add(newSpawn);
            return true;
        });

        assertTrue(manager.getActiveSpawns().contains(spawn),
                "Backward scan should add the non-tracked spawn to the active window");
        assertEquals(List.of(spawn), created,
                "Backward counter-based post-camera scan should inline-create non-tracked spawns");
    }

    @Test
    public void postCameraBackwardScanCreatesLeftGapSpawnsInRomOrder() {
        ObjectSpawn outside = new ObjectSpawn(0x04C0, 0, 0x06, 0, 0, false, 0);
        ObjectSpawn left = new ObjectSpawn(0x0520, 0, 0x65, 0, 0, false, 0);
        ObjectSpawn right = new ObjectSpawn(0x0568, 0, 0x9F, 0, 0, false, 0);
        ObjectSpawn inWindow = new ObjectSpawn(0x0600, 0, 0x47, 0, 0, false, 0);
        ObjectPlacementController manager =
                new ObjectPlacementController(List.of(outside, left, right, inWindow), () -> 320);
        manager.setWindowingStrategy(S2ObjectWindowing.INSTANCE);
        manager.reset(0x0600);

        List<ObjectSpawn> created = new ArrayList<>();
        manager.extendForPostCamera(0x05FF, (newSpawn, counterValue) -> {
            created.add(newSpawn);
            return true;
        });

        assertEquals(List.of(right, left), created,
                "S2 backward ObjPosLoad scans descending X across the newly exposed left gap");
        assertFalse(manager.getActiveSpawns().contains(outside),
                "Spawns at or left of the new left edge remain outside the load window");
        assertTrue(manager.getActiveSpawns().contains(left));
        assertTrue(manager.getActiveSpawns().contains(right));
        assertEquals(0x0600, manager.getLastCameraChunk(),
                "Post-camera gap creation must not advance the primary placement cursor");
    }

    @Test
    void storedForwardCursorWaitsForBlockerAndCreatesTheEntireBatchInOrder() {
        var blocker = new ObjectSpawn(0x0420, 0, 0x74, 0, 0, false, 0);
        var follower = new ObjectSpawn(0x0390, 0, 0x24, 0, 0, false, 0);
        var edge = new ObjectSpawn(0x0480, 0, 0x74, 0, 0, false, 0);
        var manager = new ObjectPlacementController(List.of(blocker, follower, edge), () -> 320);
        manager.setWindowingStrategy(S2ObjectWindowing.INSTANCE);
        manager.setStoredLayoutOrder(true);
        manager.reset(0x0180);

        assertTrue(manager.getActiveSpawns().isEmpty(),
                "initial seek must also stop at the first record beyond the right edge");
        var created = new ArrayList<ObjectSpawn>();
        manager.extendForPostCamera(0x0200, (spawn, counter) -> created.add(spawn));

        assertEquals(List.of(blocker, follower), created,
                "the first free slots go to the blocker then the earlier-X follower");
        assertFalse(manager.getActiveSpawns().contains(edge));
    }

    @Test
    void storedBackwardCursorAdmitsRecordsBeyondThePreviousEdgeInReverseOrder() {
        var follower = new ObjectSpawn(0x0480, 0, 0x24, 0, 0, false, 0);
        var blocker = new ObjectSpawn(0x0360, 0, 0x74, 0, 0, false, 0);
        var inside = new ObjectSpawn(0x0500, 0, 0x74, 0, 0, false, 0);
        var manager = new ObjectPlacementController(List.of(follower, blocker, inside), () -> 320);
        manager.setWindowingStrategy(S2ObjectWindowing.INSTANCE);
        manager.setStoredLayoutOrder(true);
        manager.reset(0x0580);

        var created = new ArrayList<ObjectSpawn>();
        manager.extendForPostCamera(0x0480, (spawn, counter) -> created.add(spawn));
        assertTrue(created.isEmpty());
        manager.update(0x0480);
        manager.extendForPostCamera(0x0380, (spawn, counter) -> created.add(spawn));

        assertEquals(List.of(blocker, follower), created);
    }

    @Test
    public void s2LoadWindowStrictExclusiveEdgeMatchesEveryExposedViewportWidth() {
        int cameraX = 0x1000;
        int[] widths = {320, 352, 400, 528, 800};

        for (int width : widths) {
            int edge = S2ObjectWindowing.forwardLoadEdge(cameraX, width);
            ObjectSpawn edgeMinusOne =
                    new ObjectSpawn(edge - 1, 0, 0x65, 0, 0, false, 0);
            ObjectSpawn exactlyAtEdge =
                    new ObjectSpawn(edge, 0, 0x66, 0, 0, false, 0);
            ObjectPlacementController manager =
                    new ObjectPlacementController(List.of(edgeMinusOne, exactlyAtEdge), () -> width);
            manager.setWindowingStrategy(S2ObjectWindowing.INSTANCE);

            manager.reset(cameraX);

            assertTrue(manager.getActiveSpawns().contains(edgeMinusOne),
                    "spawn at edge-1 must load for viewport width " + width);
            assertFalse(manager.getActiveSpawns().contains(exactlyAtEdge),
                    "spawn exactly at the exclusive edge must not load for viewport width " + width);
        }
    }
}
