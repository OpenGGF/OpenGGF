package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.game.ShieldType;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.tests.TestEnvironment;

import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code Obj_Iwamodoki} (sonic3k.asm:188133-188228, ROM {@code $8FAF0}) and its fragments.
 *
 * <p>Expectations are the routine's own tables and comparisons: the {@code $40}-pixel fuse range
 * from {@code cmpi.w #$40,d2}, the {@code byte_8FC30} script, and the {@code ChildObjDat_8FBD6}
 * offset and velocity pairs. Nothing here is taken from a trace.
 */
class TestIwamodokiBadnikInstance {

    private static final int OBJECT_ID = Sonic3kObjectIds.HCZ_END_BOSS;
    private static final int BASE_X = 0x1400;
    private static final int BASE_Y = 0x0800;

    @BeforeEach
    void initBounds() {
        TestEnvironment.resetAll();
        AbstractObjectInstance.updateCameraBounds(BASE_X - 160, BASE_Y - 112,
                BASE_X + 160, BASE_Y + 112, 0);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
    }

    /** {@code ObjDat_Iwamodoki}: {@code dc.b $C,$C,0,0} and {@code dc.w $280} (:188198-188199). */
    @Test
    void itIsASolidBlockWithNoTouchCollisionAtAll() {
        IwamodokiBadnikInstance bomb = bomb();
        assertEquals(0x0C, bomb.getOnScreenHalfWidth(), "width_pixels");
        assertEquals(0x0C, bomb.getOnScreenHalfHeight(), "height_pixels");
        assertEquals(0x17, bomb.getSolidParams().halfWidth(), "moveq #$17,d1");
        assertEquals(0x0C, bomb.getSolidParams().airHalfHeight(), "moveq #$C,d2");
        assertEquals(0x0B, bomb.getSolidParams().groundHalfHeight(),
                "moveq #$B,d3 -- one LESS than d2, not one more");
        assertFalse(bomb.isHighPriority(), "make_art_tile(ArtTile_Iwamodoki,0,0)");
    }

    /** {@code Obj_WaitOffscreen} (:180362-180393) gates the whole routine on having been drawn. */
    @Test
    void anOffscreenBombDoesNothingAtAll() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);  // the bomb is far outside
        IwamodokiBadnikInstance bomb = bomb();
        bomb.setServices(services());
        TestablePlayableSprite player = player(BASE_X);

        for (int frame = 1; frame <= 200; frame++) {
            bomb.update(frame, player);
            bomb.refreshPostCameraRenderState();
        }
        assertFalse(bomb.awake(), "render_flags bit 7 never set");
        assertEquals(0, bomb.routine(), "the routine is never even initialised");
        assertFalse(bomb.detonated());
    }

    @Test
    void theWiderPlaceholderReleasesTheRoutineBeforeItBecomesSolid() {
        AbstractObjectInstance.updateCameraBounds(BASE_X - 160, BASE_Y + 0x18,
                BASE_X + 160, BASE_Y + 0x18 + 224, 0);
        var bomb = bomb();
        bomb.setServices(services());
        var player = player(BASE_X);

        bomb.update(1, player);
        bomb.refreshPostCameraRenderState();
        bomb.update(2, player);
        assertFalse(bomb.isSolidFor(player), "loc_85B02 only restores the routine");
        bomb.update(3, player);
        assertEquals(2, bomb.routine());
        assertTrue(bomb.isSolidFor(player));
    }

    /** {@code cmpi.w #$40,d2 / bhs} (:188169): the range is exclusive at {@code $40}. */
    @Test
    void theFuseLightsOnlyInsideFortyHexPixelsHorizontally() {
        IwamodokiBadnikInstance far = bomb();
        far.setServices(services());
        dispatchUntilFuseCheck(far, player(BASE_X + 0x40));
        assertEquals(2, far.routine(), "$40 away is exactly outside");

        IwamodokiBadnikInstance near = bomb();
        near.setServices(services());
        dispatchUntilFuseCheck(near, player(BASE_X + 0x3F));
        assertEquals(4, near.routine(), "$3F away lights it");

        IwamodokiBadnikInstance left = bomb();
        left.setServices(services());
        dispatchUntilFuseCheck(left, player(BASE_X - 0x3F));
        assertEquals(4, left.routine(), "Find_SonicTails returns an ABSOLUTE distance");
    }

    /**
     * {@code Animate_RawMultiDelay} adds two to {@code anim_frame} BEFORE reading
     * (sonic3k.asm:177654-177657) and {@code anim_frame_timer} starts at zero, so the first step
     * lands on {@code byte_8FC30}'s SECOND pair: frame 1 for seven frames, not frame 0.
     */
    @Test
    void theFuseScriptSkipsItsFirstPairAndThenWalksTheRomTable() {
        IwamodokiBadnikInstance bomb = lit();

        bomb.update(10, null);
        assertEquals(1, bomb.mappingFrame(), "byte_8FC30 pair 1, not pair 0");
        assertEquals(7, bomb.animTimer());
        for (int frame = 0; frame < 7; frame++) {
            bomb.update(11 + frame, null);
            assertEquals(1, bomb.mappingFrame(), "held for its seven frames");
        }
        bomb.update(18, null);
        assertEquals(2, bomb.mappingFrame(), "pair 2");
        // Seven updates spend the delay and the eighth steps, exactly as for pair 1 above.
        for (int frame = 0; frame < 8; frame++) {
            bomb.update(19 + frame, null);
        }
        assertEquals(3, bomb.mappingFrame(), "pair 3");
        assertEquals(0x2F, bomb.animTimer(), "and its $2F hold");
    }

    @Test
    void detonationWaitsForEveryFuseScriptEntry() {
        IwamodokiBadnikInstance bomb = lit();

        // byte_8FC30 (sonic3k.asm:196727-196771) takes 164 dispatches
        // through the last mapping, then F4 takes one more dispatch.
        for (int dispatch = 1; dispatch <= 164; dispatch++) {
            bomb.update(dispatch + 2, null);
            assertFalse(bomb.detonated(), "Fuse dispatch " + dispatch);
        }
        assertEquals(5, bomb.mappingFrame());
        assertEquals(0, bomb.animTimer());

        bomb.update(167, null);
        assertTrue(bomb.detonated());
    }

    /**
     * {@code loc_8FB76} (:188179-188187). {@code FixBugs} is 0, so the ROM's own comment applies:
     * the 100 points is never awarded. Four fragments arrive at {@code ChildObjDat_8FBD6}'s
     * offsets and velocities and the bomb stops being solid.
     */
    @Test
    void detonationThrowsTheFourRomFragmentsAndEndsTheSolid() {
        TestObjectServices services = services();
        IwamodokiBadnikInstance bomb = lit(services);

        for (int frame = 10; frame < 400 && !bomb.detonated(); frame++) {
            bomb.update(frame, null);
        }
        assertTrue(bomb.detonated(), "the $F4 command called $34(a0)");
        assertTrue(bomb.isDestroyed(), "the slot became Obj_Explosion");

        List<IwamodokiShrapnelInstance> fragments = services.objectManager().getActiveObjects()
                .stream()
                .filter(o -> o instanceof IwamodokiShrapnelInstance)
                .map(IwamodokiShrapnelInstance.class::cast)
                .toList();
        assertEquals(4, fragments.size(), "CreateChild2_Complex makes four");

        int[][] expected = {
                {BASE_X - 4, BASE_Y + 4, -0x400, -0x200, 6},
                {BASE_X + 4, BASE_Y + 4, 0x400, -0x200, 6},
                {BASE_X - 8, BASE_Y - 8, -0x200, -0x400, 7},
                {BASE_X + 8, BASE_Y - 8, 0x200, -0x400, 7}};
        for (int i = 0; i < expected.length; i++) {
            IwamodokiShrapnelInstance fragment = fragments.get(i);
            assertEquals(expected[i][0], fragment.getCentreX(), "fragment " + i + " x");
            assertEquals(expected[i][1], fragment.getCentreY(), "fragment " + i + " y");
            assertEquals(expected[i][2], fragment.xVel(), "fragment " + i + " x_vel");
            assertEquals(expected[i][3], fragment.yVel(), "fragment " + i + " y_vel");
            assertEquals(expected[i][4], fragment.mappingFrame(),
                    "fragment " + i + " (subtype >> 2) + 6");
        }
    }

    @Test
    void detonationKeepsThePlacementSlotOccupiedByItsExplosion() {
        var renderer = mock(com.openggf.level.objects.ObjectRenderManager.class);
        var services = new TestObjectServices() {
            @Override public com.openggf.level.objects.ObjectRenderManager renderManager() {
                return renderer;
            }
        }.withIsolatedObjectManager();
        var bomb = lit(services);
        var manager = services.objectManager();
        manager.addDynamicObject(bomb);
        int initialSlot = bomb.getSlotIndex();

        for (int dispatch = 3; dispatch <= 167; dispatch++) {
            bomb.update(dispatch, null);
        }

        assertEquals(initialSlot, manager.getActiveObjects().stream()
                .filter(ExplosionObjectInstance.class::isInstance)
                .map(ExplosionObjectInstance.class::cast)
                .findFirst().orElseThrow().getSlotIndex(),
                "loc_8FB76 retypes the existing SST");
        assertEquals(4, manager.getActiveObjects().stream()
                .filter(IwamodokiShrapnelInstance.class::isInstance)
                .map(IwamodokiShrapnelInstance.class::cast)
                .filter(fragment -> fragment.getSlotIndex() > initialSlot).count(),
                "CreateChild2_Complex scans after the exploding placement");
        var explosion = manager.activeObjectsOfType(ExplosionObjectInstance.class).getFirst();
        explosion.update(168, null);
        var animal = manager.activeObjectsOfType(com.openggf.level.objects.AnimalObjectInstance.class)
                .getFirst();
        assertEquals(0, manager.activeObjectsOfType(
                com.openggf.game.sonic3k.objects.Sonic3kPointsObjectInstance.class).size(),
                "loc_1E5F6 allocates only the animal");
        animal.update(169, null);
        assertEquals(1, manager.activeObjectsOfType(
                com.openggf.game.sonic3k.objects.Sonic3kPointsObjectInstance.class).size(),
                "loc_2C940 allocates the display on the animal's pass");
    }

    @Test
    void selfDestructionReleasesShieldedRidersButLeavesOtherSupportsAlone() {
        for (var shield : ShieldType.values()) {
            var sonic = player(BASE_X);
            var tails = player(BASE_X);
            var other = player(BASE_X + 100);
            sonic.setGameRulesForTest(GameRules.SONIC_3K);
            tails.setGameRulesForTest(GameRules.SONIC_3K);
            sonic.setShieldStateForTest(true, shield);
            var query = new ObjectPlayerQuery(
                    () -> sonic, () -> List.of(tails, other));
            var services = new TestObjectServices() {
                @Override public ObjectPlayerQuery playerQuery() {
                    return query;
                }
            }.withIsolatedObjectManager();
            var bomb = lit(services);
            var support = new IwamodokiBadnikInstance(
                    new ObjectSpawn(BASE_X + 100, BASE_Y, OBJECT_ID, 0, 0, false, 0));
            var manager = services.objectManager();
            for (var rider : List.of(sonic, tails)) {
                rider.setCentreY((short) (BASE_Y - 0x0C - rider.getYRadius() + 1));
                rider.setYSpeed((short) 0x100);
                rider.setAir(true);
            }
            bomb.snapshotPreUpdatePosition();
            manager.processImmediateInlineSolidCheckpoint(bomb, sonic, List.of(tails));
            for (var rider : List.of(sonic, tails)) {
                assertTrue(manager.hasObjectStandingBit(rider, bomb), "landed: " + shield);
                assertTrue(rider.isOnObject());
            }
            manager.forceRidingObjectForBootstrap(other, support);
            other.setOnObject(true);
            other.setAir(false);

            for (int frame = 10; frame < 400 && !bomb.detonated(); frame++) {
                bomb.update(frame, sonic);
            }
            assertTrue(bomb.detonated());
            for (var rider : List.of(sonic, tails)) {
                assertFalse(manager.isRidingObject(rider, bomb), shield.toString());
                assertFalse(manager.hasObjectStandingBit(rider, bomb));
                assertFalse(rider.isOnObject());
                assertTrue(rider.getAir());
            }
            assertTrue(manager.isRidingObject(other, support));
            assertTrue(other.isOnObject());
            assertFalse(other.getAir());
        }
    }

    @Test
    void shieldsDeflectFragmentsAndClearTheirDamage() {
        // loc_8FB90 sets shield_reaction bit3; the native touch routine
        // launches away at $800 without altering position or fractional motion.
        for (int[] sample : new int[][] {{32, 0, -0x800, 0}, {-32, 0, 0x800, 0},
                {0, 32, 0, -0x800}, {0, -32, 0, 0x800}}) {
            var fragment = new IwamodokiShrapnelInstance(BASE_X, BASE_Y, 4, 0x200, -0x400);
            fragment.setServices(services());
            fragment.update(1, null);
            var player = new com.openggf.tests.TestablePlayableSprite("sonic", (short) 0, (short) 0);
            player.setCentreX((short) (BASE_X + sample[0]));
            player.setCentreY((short) (BASE_Y + sample[1]));
            assertEquals(8, fragment.getShieldReactionFlags());
            assertEquals(com.openggf.level.objects.TouchShieldDeflectCapability.SHIELD_DEFLECT,
                    fragment.getTouchResponseProfile().shieldDeflectCapability());
            assertTrue(fragment.onShieldDeflect(player));
            assertEquals(sample[2], fragment.xVel());
            assertEquals(sample[3], fragment.yVel());
            assertEquals(0, fragment.getCollisionFlags());
            assertEquals(BASE_X, fragment.getCentreX());
            assertEquals(BASE_Y, fragment.getCentreY());
        }
    }

    /** {@code loc_8FBB8} is {@code MoveSprite}, so the fragments fall under the {@code $38} gravity. */
    @Test
    void theFragmentsPublishCollisionBeforeTheirFirstMovement() {
        IwamodokiShrapnelInstance fragment =
                new IwamodokiShrapnelInstance(BASE_X, BASE_Y, 0, -0x400, -0x200);
        fragment.setServices(services());

        assertEquals(0, fragment.getCollisionFlags(), "the allocated child has yet to run loc_8FB90");
        fragment.update(1, null);
        assertEquals(BASE_X, fragment.getCentreX(), "loc_8FB90 initializes without moving");
        assertEquals(BASE_Y, fragment.getCentreY());
        assertEquals(-0x200, fragment.yVel(), "gravity starts with loc_8FBB8");
        assertEquals(0x98, fragment.getCollisionFlags(), "word_8FBD0's collision number");
        assertEquals(8, fragment.getOnScreenHalfWidth());
        assertEquals(4, fragment.getOnScreenHalfHeight());

        fragment.update(2, null);
        assertEquals(BASE_X - 4, fragment.getCentreX(), "-$400 >> 8 = -4 pixels");
        assertEquals(BASE_Y - 2, fragment.getCentreY(), "the OLD y_vel moves it: -$200 >> 8 = -2");
        assertEquals(-0x200 + 0x38, fragment.yVel(), "addi.w #$38,y_vel(a0)");
    }

    @Test
    void fragmentKeepsItsSlotUntilTheDeletionRoutineDispatches() {
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) (BASE_X - 160));
        when(camera.getY()).thenReturn((short) BASE_Y);
        var services = new TestObjectServices().withCamera(camera).withIsolatedObjectManager();
        var fragment = new IwamodokiShrapnelInstance(BASE_X, BASE_Y + 0x140, 0, 0, 0);
        services.objectManager().addDynamicObject(fragment);

        fragment.update(1, null);
        assertTrue(fragment.publishesTouchResponseListEntryThisFrame(),
                "Below the render window but inside Sprite_CheckDeleteTouchXY");

        when(camera.getY()).thenReturn((short) (BASE_Y - 0x50));
        fragment.update(2, null);
        assertFalse(fragment.publishesTouchResponseListEntryThisFrame());
        assertEquals(0x98, fragment.getCollisionFlags(), "Go_Delete_Sprite leaves the byte");
        assertFalse(fragment.isDestroyed(), "The slot is occupied for the rest of this pass");

        fragment.update(3, null);
        assertTrue(fragment.isDestroyed(), "Delete_Current_Sprite releases on its dispatch");
    }

    // ----- harness ------------------------------------------------------------------------------

    /** A bomb that has been on screen and whose fuse the player has already lit. */
    private static IwamodokiBadnikInstance lit() {
        return lit(services());
    }

    private static IwamodokiBadnikInstance lit(TestObjectServices services) {
        IwamodokiBadnikInstance bomb = bomb();
        bomb.setServices(services);
        TestablePlayableSprite player = player(BASE_X);
        dispatchUntilFuseCheck(bomb, player);
        assertEquals(4, bomb.routine(), "precondition: burning");
        return bomb;
    }

    private static void dispatchUntilFuseCheck(
            IwamodokiBadnikInstance bomb, TestablePlayableSprite player) {
        bomb.update(1, player);
        bomb.refreshPostCameraRenderState();
        bomb.update(2, player);
        bomb.update(3, player);
        bomb.update(4, player);
    }

    private static IwamodokiBadnikInstance bomb() {
        return new IwamodokiBadnikInstance(
                new ObjectSpawn(BASE_X, BASE_Y, OBJECT_ID, 0, 0, false, 0));
    }

    private static TestablePlayableSprite player(int x) {
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) x, (short) BASE_Y);
        player.setCentreX((short) x);
        player.setCentreY((short) BASE_Y);
        return player;
    }

    private static TestObjectServices services() {
        return new TestObjectServices().withIsolatedObjectManager();
    }
}
