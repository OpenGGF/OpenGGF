package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code Obj_LRZRockCrusher} (sonic3k.asm:197095-197507, ROM {@code $900E4}) and its timer child
 * {@code loc_90502} (:197429-197474).
 *
 * <p>Every number here is a ROM table entry or a ROM comparison: the two {@code Check_CameraInRange}
 * windows {@code word_901B8}/{@code word_901C4}, the new camera limits those tables' entries 4 and
 * 5 carry, the {@code (3*60)-1} countdown, the {@code word_902EC} drop targets, and the
 * {@code $27}-frame delay {@code loc_902BE} loads.
 */
class TestLrzRockCrusher {

    @Test
    void initializationAllocatesTheMaskAfterTheCrusher() {
        var harness = harness(0, 0xE40, 0x680);
        var objects = harness.services.objectManager();
        int crusherSlot = 43;
        objects.addDynamicObjectAtSlot(harness.crusher, crusherSlot);

        harness.crusher.update(1, null);

        var masks = objects.activeObjectsOfType(SozSpriteMaskObjectInstance.class);
        assertEquals(1, masks.size());
        assertEquals(crusherSlot + 1, masks.getFirst().getSlotIndex(),
                "CreateChild6_Simple starts after the crusher");
    }

    @Test
    void detachedPieceRecreatesWithoutItsRetiredParentAndKeepsCopiedPriority() {
        var h = harness(2, 0xE40, 0x680);
        var piece = new LrzRockCrusherPieceInstance(8, 0, 0);
        piece.setServices(h.services);
        piece.attachTo(h.crusher);
        piece.update(0, null);
        com.openggf.level.objects.ObjectLifetimeOps.expireDynamic(h.crusher);
        piece.update(1, null);
        var context = com.openggf.game.rewind.schema.RewindCaptureContext.none();
        var saved = piece.captureRewindState(context);
        for (int tick = 2; tick <= 8; tick++) piece.update(tick, null);
        var expected = piece.captureRewindState(context);
        var restored = piece.recreateForRewind(new com.openggf.level.objects.RewindRecreateContext(
                piece.getSpawn(), saved, h.services));
        restored.setServices(h.services); // ObjectManager binds services after recreation in production.
        restored.restoreRewindState(saved, context);
        assertTrue(restored.isHighPriority(), "copied art priority survives without the deleted parent");
        assertEquals(0, restored.getCollisionFlags());
        for (int tick = 2; tick <= 8; tick++) restored.update(tick, null);
        var differences = com.openggf.game.rewind.RewindSnapshotDiff.diffKey(
                "piece", expected, restored.captureRewindState(context));
        assertTrue(differences.isEmpty(), differences.toString());
    }

    @Test
    void piecesBecomeHarmlessFlickeringDebrisWhenTheirParentRetires() {
        // loc_903BA -> Child_DrawTouch_Sprite_FlickerMove -> loc_849D8.
        int[][] velocities = {{-0x100, -0x100}, {0x100, -0x100},
                {-0x200, -0x200}, {0x200, -0x200}, {-0x300, -0x200},
                {0x300, -0x200}, {-0x200, -0x200}, {0, -0x200}};
        for (int index = 0; index < velocities.length; index++) {
            var h = harness(0, 0xE40, 0x680);
            h.crusher.update(0, null);
            var piece = new LrzRockCrusherPieceInstance(index * 2, 0, 0);
            piece.setServices(h.services);
            piece.attachTo(h.crusher);
            piece.update(1, null);
            int x = piece.getCentreX(), y = piece.getCentreY();
            com.openggf.level.objects.ObjectLifetimeOps.expireDynamic(h.crusher);
            piece.update(2, null);
            assertEquals(0, piece.getCollisionFlags(), "loc_849D8 clears damage");
            assertEquals(x, piece.getCentreX(), "detach pass draws without moving");
            assertEquals(y, piece.getCentreY());
            piece.update(3, null);
            assertEquals(x + (velocities[index][0] >> 8), piece.getCentreX());
            assertEquals(y + (velocities[index][1] >> 8), piece.getCentreY());
            for (int tick = 4; tick < 200 && !piece.isDestroyed(); tick++) piece.update(tick, null);
            assertTrue(piece.isDestroyed(), "Obj_FlickerMove must retire the fragment below the camera");
        }
    }

    @Test
    void piecesBreakAwayOnTheFallingCrushersStatusBit7NotItsDeletion() {
        // loc_90338 sets status bit 7 when $2E reaches $40 (sonic3k.asm:197279-197283);
        // Child_DrawTouch_Sprite_FlickerMove reads it in the same object pass
        // (178227-178232), while the parent still has its $BF-frame wait to run.
        var h = harness(0, 0xE40, 0x680);
        toRumble(h);
        var piece = new LrzRockCrusherPieceInstance(8, 0, 0);
        piece.setServices(h.services);
        piece.attachTo(h.crusher);
        int tick = 3;
        while (!h.crusher.flickering() && tick < 600) {
            h.crusher.update(tick, null);
            piece.update(tick++, null);
            if (!h.crusher.flickering()) {
                assertEquals(0x12, piece.getCollisionFlags(), "attached before bit 7 at tick " + tick);
            }
        }
        assertTrue(h.crusher.flickering(), "reached loc_90338's $40 compare");
        assertEquals(8, h.crusher.routine());
        assertFalse(h.crusher.isDestroyed(), "the parent is not yet deleted");
        assertEquals(0, piece.getCollisionFlags(), "loc_849D8 clears damage in the same pass");
        int x = piece.getCentreX(), y = piece.getCentreY();
        h.crusher.update(tick, null);
        piece.update(tick, null);
        assertTrue(x != piece.getCentreX() || y != piece.getCentreY(), "Obj_FlickerMove moves next pass");
    }

    @Test
    void theBareObjWaitPassNeitherDrawsNorListsTheCrusher() {
        // loc_90352 (sonic3k.asm:197289-197293) writes Obj_Wait to the code pointer, so
        // later passes skip loc_901D0's Draw_And_Touch_Sprite (197153-197159): the SST leaves
        // the touch list and keeps the render bit of its last queued pass.
        var h = harness(0, 0xE40, 0x680);
        toRumble(h);
        int tick = 3;
        while (!(h.crusher.routine() == 8 && h.crusher.timer() == 0xBF) && tick < 1200) {
            h.crusher.update(tick++, null);
            assertTrue(h.crusher.publishesTouchResponseListEntryThisFrame(), "loc_901D0 at tick " + tick);
            assertTrue(h.crusher.submitsToSpritePass());
        }
        assertEquals(0xBF, h.crusher.timer(), "loc_90352 re-armed the wait");
        assertTrue(h.crusher.publishesTouchResponseListEntryThisFrame(),
                "the callback runs inside loc_901D0, which still draws and lists that pass");
        h.crusher.update(tick, null);
        assertFalse(h.crusher.publishesTouchResponseListEntryThisFrame(), "bare Obj_Wait");
        assertFalse(h.crusher.submitsToSpritePass(), "bare Obj_Wait queues no sprite");
        assertFalse(h.crusher.isDestroyed());
    }

    @Test
    void bodyAndUpperPiecesSuppressFurtherHitsForThirtyTwoObjectTicks() {
        var harness = harness(0, 0xE40, 0x680);
        harness.crusher.update(0, null);
        var piece = new LrzRockCrusherPieceInstance(8, 0, 0);
        piece.setServices(harness.services);
        piece.attachTo(harness.crusher);
        for (var object : java.util.List.of(harness.crusher, piece)) {
            var provider = (com.openggf.level.objects.TouchResponseProvider) object;
            int flags = provider.getCollisionFlags();
            var attack = org.junit.jupiter.api.Assertions.assertInstanceOf(
                    com.openggf.level.objects.TouchResponseAttackable.class, object);
            attack.onPlayerAttack(null, null);
            assertEquals(0, provider.getCollisionFlags(), "Touch_Enemy clears collision immediately");
            for (int tick = 1; tick <= 31; tick++) {
                object.update(tick, null);
                assertEquals(0, provider.getCollisionFlags(), "sub_905A8 lockout tick " + tick);
            }
            object.update(32, null);
            assertEquals(flags, provider.getCollisionFlags(), "restore saved collision at timer zero");
        }
    }

    @Test
    void fallingExplosionControllerRecreatesWithSharedRngAndItsRemainingTimer() {
        var h = harness(0, 0xE40, 0x680);
        var rng = new com.openggf.game.GameRng(com.openggf.game.GameRng.Flavour.S3K);
        h.services.withRng(rng);
        toRumble(h);
        int tick = 3;
        while (h.crusher.routine() != 8 && tick < 300) h.crusher.update(tick++, null);
        assertEquals(8, h.crusher.routine(), "entered falling explosions");
        for (int i = 0; i < 11; i++) h.crusher.update(tick++, null);
        var context = com.openggf.game.rewind.schema.RewindCaptureContext.none();
        var saved = h.crusher.captureRewindState(context);
        var savedRng = rng.capture();
        int start = tick;
        for (int i = 0; i < 30; i++) h.crusher.update(start + i, null);
        var expected = h.crusher.captureRewindState(context);
        var expectedRng = rng.capture();
        assertFalse(savedRng.equals(expectedRng), "explosions must consume RNG in the replay window");
        var restored = h.crusher.recreateForRewind(new com.openggf.level.objects.RewindRecreateContext(
                h.crusher.getSpawn(), saved, h.services));
        restored.setServices(h.services);
        restored.restoreRewindState(saved, context);
        rng.restore(savedRng);
        for (int i = 0; i < 30; i++) restored.update(start + i, null);
        assertEquals(expectedRng, rng.capture(), "helper must keep using the owner-restored RNG");
        var differences = com.openggf.game.rewind.RewindSnapshotDiff.diffKey(
                "crusher", expected, restored.captureRewindState(context));
        assertTrue(differences.isEmpty(), differences.toString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {320, 352, 400, 528, 800})
    void bothCrusherLocksUseTheNativeWindowWithinEachViewport(int width) {
        for (int subtype : new int[]{0, 2}) {
            int start = subtype == 0 ? 0xDC0 : 0x400;
            int end = subtype == 0 ? 0xEA0 : 0x4A0;
            int y = subtype == 0 ? 0x680 : 0x700;
            int inset = (width - 320) / 2;
            var h = harness(subtype, start - inset - 1, y, width);
            h.crusher.update(0, null);
            assertFalse(h.crusher.initialised(), "one native pixel before entry");
            h.camera.setX((short) (start - inset));
            h.crusher.update(1, null);
            assertTrue(h.crusher.initialised(), "native entry projected into width " + width);
            assertTrue(h.state.centerNativeArenaCamera(), "native bounds need viewport projection");
            assertEquals(end, h.camera.getMaxX(), "player boundaries stay in ROM coordinates");
            h.camera.setMaxY(h.camera.getMaxYTarget());
            h.camera.setX((short) (end - inset - 1));
            h.crusher.update(2, null);
            assertEquals(0, h.crusher.routine(), "do not release one pixel early");
            assertEquals(end - 1, h.camera.getMinX());
            h.camera.setX((short) (end - inset));
            h.crusher.update(3, null);
            assertEquals(2, h.crusher.routine(), "the reachable native lock starts the timer");
            assertEquals(end, h.camera.getMinX());
        }
    }

    /** The act 1 placement of subtype 0 is inside {@code word_901B8}'s window. */
    private static final int CRUSHER_X = 0x0E40;
    private static final int CRUSHER_Y = 0x0700;

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    /**
     * {@code Check_CameraInRange} (sonic3k.asm:180524-180537) with {@code word_901B8}:
     * {@code Camera_Y} in {@code [$5E0,$740]} and {@code Camera_X} in {@code [$DC0,$EC0]}, both
     * inclusive. Outside it the routine pops its return address and nothing in the init tail runs.
     */
    @Test
    void subtypeZeroInitialisesOnlyInsideItsCameraWindow() {
        int[][] outside = {{0xE00, 0x5DF}, {0xE00, 0x741}, {0xDBF, 0x600}, {0xEC1, 0x600}};
        for (int[] at : outside) {
            LrzRockCrusher harness = harness(0, at[0], at[1]);
            harness.crusher.update(1, null);
            assertFalse(harness.crusher.initialised(),
                    "camera (" + Integer.toHexString(at[0]) + "," + Integer.toHexString(at[1]) + ")");
        }
        int[][] inside = {{0xDC0, 0x5E0}, {0xEC0, 0x740}, {0xE40, 0x680}};
        for (int[] at : inside) {
            LrzRockCrusher harness = harness(0, at[0], at[1]);
            harness.crusher.update(1, null);
            assertTrue(harness.crusher.initialised(),
                    "camera (" + Integer.toHexString(at[0]) + "," + Integer.toHexString(at[1]) + ")");
        }
    }

    /**
     * The init tail (:197108-197116): the four live limits go to {@code Camera_stored_*}, entries
     * 4 and 5 of the chosen table become {@code Camera_max_X_pos} and
     * {@code Camera_target_max_Y_pos}, and entry 4 is also kept in {@code $1C(a0)}.
     */
    @Test
    void initStoresTheLiveBoundsAndAppliesTheTableLimits() {
        LrzRockCrusher harness = harness(0, 0xE40, 0x680);
        harness.camera.setMinX((short) 0x0100);
        harness.camera.setMaxX((short) 0x2000);
        harness.camera.setMinY((short) 0x0200);
        harness.camera.setMaxYTarget((short) 0x0900);

        harness.crusher.update(1, null);

        assertEquals(0x0100, harness.state.cameraStoredMinX());
        assertEquals(0x2000, harness.state.cameraStoredMaxX());
        assertEquals(0x0200, harness.state.cameraStoredMinY());
        assertEquals(0x0900, harness.state.cameraStoredMaxY());
        assertEquals(0x0EA0, harness.camera.getMaxX() & 0xFFFF, "word_901B8 entry 4");
        assertEquals(0x06A0, harness.camera.getMaxYTarget() & 0xFFFF, "word_901B8 entry 5");
        assertEquals(0x0EA0, harness.crusher.cameraTargetX(), "$1C(a0)");
        assertEquals(0x0100, harness.camera.getMinX() & 0xFFFF,
                "the entry dispatch ends with child creation, before loc_90210 writes min X");
        assertEquals(0x0200, harness.camera.getMinY() & 0xFFFF);

        harness.camera.setX((short) 0x0E44);
        harness.camera.setMaxY(harness.camera.getMaxYTarget());
        harness.crusher.update(2, null);
        assertEquals(0x0E44, harness.camera.getMinX() & 0xFFFF,
                "the first routine-zero dispatch uses the new camera position");
        assertEquals(0x06A0, harness.camera.getMinY() & 0xFFFF);
    }

    /** {@code word_901C4} (:197159) is the other subtype's window and its limits. */
    @Test
    void theOtherSubtypeUsesTheSecondTable() {
        LrzRockCrusher outside = harness(2, 0xE40, 0x680);
        outside.crusher.update(1, null);
        assertFalse(outside.crusher.initialised(), "$DC0-$EC0 is subtype 0's X window, not this one");

        LrzRockCrusher harness = harness(2, 0x500, 0x700);
        harness.crusher.update(1, null);
        assertTrue(harness.crusher.initialised());
        assertEquals(0x04A0, harness.camera.getMaxX() & 0xFFFF, "word_901C4 entry 4");
        assertEquals(0x0790, harness.camera.getMaxYTarget() & 0xFFFF, "word_901C4 entry 5");
    }

    /**
     * {@code loc_901F4} (:197170-197200): bit 0 latches only once
     * {@code Camera_target_max_Y_pos} equals {@code Camera_max_Y_pos}, bit 1 only once the camera
     * has reached {@code $1C(a0)}, and the crusher leaves routine 0 only with both.
     */
    @Test
    void routineZeroWaitsForBothCameraLatchesBeforeReleasingThePieces() {
        LrzRockCrusher harness = harness(0, 0xE40, 0x680);
        harness.crusher.update(1, null);
        assertEquals(0, harness.crusher.routine());

        // The camera has not finished easing down and has not reached $EA0.
        harness.camera.setMaxY((short) 0x0900);
        harness.crusher.update(2, null);
        assertEquals(0, harness.crusher.routine(), "neither latch");
        assertFalse(harness.crusher.piecesReleased());

        // Y done, X still short.
        harness.camera.setMaxY((short) 0x06A0);
        harness.crusher.update(3, null);
        assertEquals(0, harness.crusher.routine(), "only the Y latch");

        // X reaches the stored value.
        harness.camera.setX((short) 0x0EA0);
        harness.crusher.update(4, null);
        assertEquals(2, harness.crusher.routine(), "both latches -> loc_9026E");
        assertTrue(harness.crusher.piecesReleased(), "bset #2,$38(a0)");
    }

    /**
     * {@code loc_9026E} (:197204-197209): {@code bchg #0,$38(a0)} makes the step {@code +1} when
     * the bit was clear, so the first rumble frame moves the crusher one pixel DOWN before the
     * floor is consulted. (The bit alternates, so there is no net descent -- a class that read
     * this as a creep would drift a pixel a frame; the alternation itself needs terrain to
     * observe, because the floor check below ends the rumble as soon as nothing is underneath.)
     */
    @Test
    void theFirstRumbleFrameStepsOnePixelDownBeforeTheFloorCheck() {
        LrzRockCrusher harness = harness(0, 0xE40, 0x680);
        toRumble(harness);
        int start = harness.crusher.getCentreY();

        harness.crusher.update(10, null);
        assertEquals(start + 1, harness.crusher.getCentreY(), "add.w d0,y_pos(a0) with d0 = +1");
    }

    /**
     * {@code tst.w d1 / bpl.s loc_902BE} (:197209-197210) and {@code loc_902BE}
     * (:197234-197242). A NEGATIVE floor distance means the crusher is still buried and it keeps
     * rumbling; anything else -- which in the level only happens once the timer child has rewritten
     * the layout out from under it -- loads routine 4, the {@code $27}-frame delay and
     * {@code word_902EC}'s drop target, and hands {@code Camera_target_max_Y_pos} back.
     */
    @Test
    void theCrusherDropsOnlyOnceNothingIsUnderneathIt() {
        LrzRockCrusher harness = harness(0, 0xE40, 0x680);
        harness.camera.setMaxYTarget((short) 0x06A0);
        toRumble(harness);
        harness.state.storeCameraBounds(0x0100, 0x2000, 0x0200, 0x0900);

        // No level is loaded, so ObjCheckFloorDist reports nothing below -- the post-edit state.
        harness.crusher.update(10, null);

        assertEquals(4, harness.crusher.routine(), "loc_902BE");
        assertEquals(0x27, harness.crusher.timer(), "move.w #$27,$2E(a0)");
        assertEquals(0x850, harness.crusher.dropTargetY(), "word_902EC entry 0");
        assertTrue(harness.crusher.piecesFinished(), "ori.b #$28,$38(a0)");
        assertEquals(0x0900, harness.camera.getMaxYTarget() & 0xFFFF,
                "Camera_stored_max_Y_pos handed back");
    }

    /** {@code word_902EC} entry 1 is the other subtype's drop target (:197250). */
    @Test
    void theOtherSubtypeDropsToItsOwnTarget() {
        LrzRockCrusher harness = harness(2, 0x500, 0x700);
        toRumble(harness);
        harness.crusher.update(10, null);
        assertEquals(0x950, harness.crusher.dropTargetY(), "word_902EC entry 1");
    }

    /**
     * {@code loc_90502}/{@code loc_90512} (:197429-197459): {@code (3*60)-1} frames, then the
     * NEGATIVE request for subtype 0 -- {@code st (Events_bg+$0C)} writes its high byte -- and the
     * screen shake cleared.
     */
    @Test
    void theTimerChildRaisesTheShakeThenFiresTheNegativeRequestAfterThreeSeconds() {
        LrzRockCrusher harness = harness(0, 0xE40, 0x680);
        LrzRockCrusherTimerChildInstance timer =
                new LrzRockCrusherTimerChildInstance(0);
        timer.setServices(harness.services);

        timer.update(1, null);
        assertEquals(LrzRockCrusherTimerChildInstance.COUNTDOWN - 1, timer.countdown(),
                "loc_90502 falls through into loc_90512 on its first dispatch");
        assertEquals(-1, harness.state.screenShake().flag(), "st (Screen_shake_flag).w");
        assertEquals(0, harness.state.chunkEditRequest(), "nothing requested yet");

        for (int frame = 2; frame <= LrzRockCrusherTimerChildInstance.COUNTDOWN; frame++) {
            timer.update(frame, null);
            assertEquals(0, harness.state.chunkEditRequest(),
                    "still counting on frame " + frame);
        }
        timer.update(1 + LrzRockCrusherTimerChildInstance.COUNTDOWN, null);
        assertEquals(-1, (short) harness.state.chunkEditRequest(), "st (Events_bg+$0C).w");
        assertEquals(0, harness.state.screenShake().flag(), "clr.b (Screen_shake_flag).w");
        assertTrue(timer.isDestroyed(), "Delete_Current_Sprite");
    }

    /**
     * {@code loc_9056E} (:197469-197477): the other subtype writes the LOW byte only, so the same
     * word reads POSITIVE and {@code LRZ1_ScreenEvent} takes its other branch, and the shake is
     * left running.
     */
    @Test
    void theOtherSubtypeFiresThePositiveRequestAndLeavesTheShakeRunning() {
        LrzRockCrusher harness = harness(2, 0x500, 0x700);
        LrzRockCrusherTimerChildInstance timer = new LrzRockCrusherTimerChildInstance(2);
        timer.setServices(harness.services);

        for (int frame = 1; frame <= 1 + LrzRockCrusherTimerChildInstance.COUNTDOWN; frame++) {
            timer.update(frame, null);
        }
        assertEquals(0x00FF, harness.state.chunkEditRequest() & 0xFFFF, "st (Events_bg+$0D).w");
        assertTrue(harness.state.chunkEditRequest() > 0, "the word must read POSITIVE");
        assertEquals(-1, harness.state.screenShake().flag(), "this branch does not clear the shake");
    }

    /**
     * The pieces' shake, {@code loc_90436} (sonic3k.asm:197593-197615). {@code d3} is
     * {@code (subtype & 8) >> 1} and {@code d1} is {@code 0} or {@code 2}; the sum indexes
     * {@code byte_904AC} as a BYTE offset into four {@code (frames, delta)} PAIRS, so the pair
     * index is that sum halved and the upper row reads the table's second half. Reading the sum
     * as a pair index instead walks off the end -- which is what a real act-1 load did before this
     * test existed, with an {@code Index 4 out of bounds for length 4} inside the capture.
     */
    @Test
    void everyPieceWalksByteAdjustedShakePairsAndNeverLeavesTheTable() {
        int[][] table = {{1, 8}, {3, -4}, {3, -4}, {7, 2}};
        for (int index = 0; index < 8; index++) {
            int subtype = index * 2;
            LrzRockCrusherPieceInstance piece =
                    new LrzRockCrusherPieceInstance(subtype, 0, 0);
            LrzRockCrusher harness = harness(0, 0xE40, 0x680);
            piece.setServices(harness.services);
            piece.attachTo(harness.crusher);
            harness.crusher.update(1, null);
            harness.camera.setMaxY(harness.camera.getMaxYTarget());
            harness.camera.setX((short) harness.crusher.cameraTargetX());
            harness.crusher.update(2, null);

            // loc_903F4 falls into loc_90408 on the release pass itself.
            // A zero delay reaches loc_90436 immediately; four starts at three.
            piece.update(3, null);
            int wait = subtype & 4;
            assertEquals(wait == 0 ? 6 : 4, piece.routine(), "piece " + index + " release pass");
            if (wait != 0) assertEquals(3, piece.timer(), "release already consumed one tick");
            for (int frame = 0; frame < wait; frame++) {
                piece.update(4 + frame, null);
            }
            assertEquals(6, piece.routine(), "piece " + index + " shaking");

            // The first pair is d1 = 0, so the row's FIRST entry: pairs 0 and 2.
            int[] first = table[((subtype & 8) >> 1) / 2];
            assertEquals(first[1], piece.delta(), "piece " + index + " first delta");
            // $39(a0) allows two more pair picks and loc_90490 then returns the piece to
            // routine 4 with $2E = ((subtype & 8) >> 1) + 4 (:197616-197622), after which
            // routine 4 starts the next burst -- so the piece cycles 6 -> 4 -> 6 forever.
            boolean returnedToWait = false;
            for (int frame = 0; frame < 60 && !returnedToWait; frame++) {
                piece.update(100 + frame, null);
                if (piece.routine() == 4) {
                    returnedToWait = true;
                    assertEquals(((subtype & 8) >> 1) + 4, piece.timer(),
                            "piece " + index + " reload from loc_90490");
                }
            }
            assertTrue(returnedToWait, "piece " + index + " reaches loc_90490");
            // Sixty more frames of the 6 -> 4 -> 6 cycle must stay inside byte_904AC.
            for (int frame = 0; frame < 60; frame++) {
                piece.update(200 + frame, null);
            }
            assertTrue(piece.routine() == 4 || piece.routine() == 6,
                    "piece " + index + " stays in the shake cycle");
        }
    }

    /** {@code move.b #$40,y_radius(a0)}, {@code collision_property -1}, {@code ObjDat} (:197120-197123). */
    @Test
    void renderAndCollisionStateAreTheInitWrites() {
        LrzRockCrusher zero = harness(0, 0xE40, 0x680);
        assertEquals(0x80, zero.crusher.getOnScreenHalfWidth(), "width_pixels");
        assertEquals(0x40, zero.crusher.getOnScreenHalfHeight(), "height_pixels");
        assertEquals(0x10, zero.crusher.getCollisionFlags(), "ObjDat collision number");
        assertEquals(-1, zero.crusher.getCollisionProperty());
        assertFalse(zero.crusher.isHighPriority(), "subtype 0 leaves art_tile bit 15 clear");
        assertTrue(harness(2, 0x500, 0x700).crusher.isHighPriority(), "bset #7,art_tile");
    }

    // ----- harness ------------------------------------------------------------------------------

    private static void toRumble(LrzRockCrusher harness) {
        harness.crusher.update(1, null);
        harness.camera.setMaxY(harness.camera.getMaxYTarget());
        harness.camera.setX((short) harness.crusher.cameraTargetX());
        harness.crusher.update(2, null);
        assertEquals(2, harness.crusher.routine(), "precondition: rumbling");
    }

    private static LrzRockCrusher harness(int subtype, int cameraX, int cameraY) {
        return harness(subtype, cameraX, cameraY, 320);
    }

    private static LrzRockCrusher harness(int subtype, int cameraX, int cameraY, int width) {
        Camera camera = org.mockito.Mockito.spy(new Camera());
        org.mockito.Mockito.doReturn((short) width).when(camera).getWidth();
        camera.setX((short) cameraX);
        camera.setY((short) cameraY);
        LrzZoneRuntimeState state =
                new LrzZoneRuntimeState(Sonic3kZoneIds.ZONE_LRZ, 0, PlayerCharacter.SONIC_ALONE);
        ZoneRuntimeRegistry registry = new ZoneRuntimeRegistry();
        registry.install(state);
        TestObjectServices services = new TestObjectServices()
                .withIsolatedObjectManager()
                .withCamera(camera)
                .withZoneRuntimeRegistry(registry);
        LrzRockCrusherObjectInstance crusher = new LrzRockCrusherObjectInstance(
                new ObjectSpawn(CRUSHER_X, CRUSHER_Y, Sonic3kObjectIds.SPIKER, subtype, 0, false, 0));
        crusher.setServices(services);
        return new LrzRockCrusher(crusher, camera, state, services);
    }

    private record LrzRockCrusher(LrzRockCrusherObjectInstance crusher, Camera camera,
                                  LrzZoneRuntimeState state, TestObjectServices services) {
    }
}
