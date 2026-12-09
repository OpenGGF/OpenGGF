package com.openggf.game.sonic3k.objects;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.game.PlayerCharacter;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestFbzEndBossChildren {
    @Test
    void nestedTablesExpandToTheExactSteadyAndPeakGraph() {
        assertEquals(16, FbzEndBossInstance.nativeSteadyObjectCount());
        assertEquals(25, FbzEndBossInstance.nativePeakObjectCount());
        assertEquals(2, FbzEndBossArmChild.nativeCount());
        assertEquals(2, FbzEndBossJointChild.nativeCount());
        assertEquals(8, FbzEndBossChainLinkChild.nativeCount());
        assertEquals(1, FbzEndBossWeaponChild.nativeCount());
        assertEquals(-0x2C, FbzEndBossWeaponChild.NATIVE_ESCAPE_DY);
        assertEquals(9, FbzEndBossFlameChild.nativeVolleyCount());
        assertEquals(0x2FE4, FbzEndBossChainLinkChild.nativeRootTargetX(0x3000, 0));
        assertEquals(0x301C, FbzEndBossChainLinkChild.nativeRootTargetX(0x3000, 1));
        assertFalse(FbzEndBossChainLinkChild.nativeFlipX(0));
        assertTrue(FbzEndBossChainLinkChild.nativeFlipX(1));
    }

    @Test
    void armMotionAndDebrisTablesMatchChildObjDat70Ef4And70F24() {
        assertEquals(List.of(0x100, 0x100, -0x100, -0x100),
                FbzEndBossArmChild.nativeVelocities());
        assertEquals(List.of(7, 0, 0, 7), FbzEndBossArmChild.nativeWaits());
        assertEquals(List.of(
                new FbzEndBossDebrisChild.Spec(-8, -0x10, -0x200, -0x200, 0xC),
                new FbzEndBossDebrisChild.Spec(8, -0x10, 0x200, -0x200, 0xD),
                new FbzEndBossDebrisChild.Spec(-8, 0x10, -0x300, -0x200, 0xE),
                new FbzEndBossDebrisChild.Spec(8, 0x10, 0x300, -0x200, 0xF)),
                FbzEndBossDebrisChild.armDebrisTable());

        FbzEndBossDebrisChild fractional = new FbzEndBossDebrisChild(
                new ObjectSpawn(100, 100, FbzEndBossInstance.OBJECT_ID, 0xB, 0, false, 0));
        for (int frame = 0; frame < 4; frame++) fractional.update(frame, null);
        assertEquals(99, fractional.getX(), "-$40 must accumulate as -0.25 px/frame in native 8.8 velocity");
    }

    @Test
    void flameStackUsesExactOffsetsTimersAnimationsCollisionAndFireShieldReaction() {
        assertArrayEquals(new int[]{0x50,0x4D,0x4A,0x47,0x44,0x41,0x3E,0x3B,0},
                FbzEndBossFlameChild.nativeTimers());
        assertArrayEquals(new int[]{-0x68,-0x5C,-0x5C,-0x4C,-0x3C,-0x2C,-0x1C,-0x0C,-0x10},
                FbzEndBossFlameChild.nativeYOffsets());
        assertEquals(0x8B, FbzEndBossFlameChild.ACTIVE_COLLISION_FLAGS);
        assertEquals(0x10, FbzEndBossFlameChild.FIRE_SHIELD_REACTION);
    }

    @Test
    void flameRawMultiDelayScriptsActivateAndDeleteOnTheNativeFrames() {
        assertFlameTimeline(0, 108, expandedFrames(
                new int[]{0, 1, 2, 3, 4}, new int[]{2, 3, 4, 5, 6}));
        assertFlameTimeline(3, 102, expandedFrames(
                new int[]{0, 1, 2, 3, 4, 5}, new int[]{2, 2, 3, 4, 5, 6}));
        assertFlameTimeline(8, 67, expandedFrames(
                new int[]{4, 5, 6, 7, 4, 5, 6, 7, 4, 5, 6, 7, 4, 5, 6, 7},
                new int[]{3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3}));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sharedBossExplosionUsesNativeFrameDelayColumnOrder() {
        S3kBossExplosionChild explosion = new S3kBossExplosionChild(0x3000, 0x600);
        explosion.setServices(new TestObjectServices());
        List<Integer> frames = new ArrayList<>();
        int updates = 0;
        while (!explosion.isDestroyed() && updates < 100) {
            explosion.update(updates++, null);
            if (!explosion.isDestroyed()) frames.add(explosion.mappingFrameForTest());
        }
        assertEquals(23, updates,
                "terminal $F4 keeps the SST for one entry before Delete_Current_Sprite");
        List<Integer> expected = new ArrayList<>(
                expandedFrames(new int[]{0, 1, 2, 3, 4, 5}, new int[]{1, 1, 2, 3, 4, 4}));
        expected.add(5); // terminal $F4 still submits the previous mapping
        assertEquals(expected, frames);
    }

    @Test
    void shipAndHeadSelectRobotnikOrEggRoboOnlyFromNativeP1Character() {
        assertFalse(FbzRobotnikHeadChild.usesEggRobo(PlayerCharacter.SONIC_ALONE));
        assertFalse(FbzRobotnikHeadChild.usesEggRobo(PlayerCharacter.TAILS_ALONE));
        assertFalse(FbzRobotnikHeadChild.usesEggRobo(PlayerCharacter.SONIC_AND_TAILS));
        assertTrue(FbzRobotnikHeadChild.usesEggRobo(PlayerCharacter.KNUCKLES));
        assertEquals(0x0B, FbzEndBossShipChild.COMBAT_FRAME);
        assertEquals(5, FbzEndBossShipChild.ESCAPE_FRAME);
        assertEquals(4, FbzEndBossShipChild.NATIVE_CHILD_Y_OFFSET);
        assertEquals(-0x1C, FbzRobotnikHeadChild.NATIVE_Y_OFFSET);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void knucklesHeadInitQueuesTheEggRoboHeadOverTheShipTilesOnce() {
        // Obj_FBZRobotnikHeadInit (sonic3k.asm:136192-136201) -> sub_67B14
        // (136123-136132): Queue_Kos_Module(ArtKosM_EggRoboHead, ArtTile_RobotnikShip).
        for (PlayerCharacter character : List.of(PlayerCharacter.KNUCKLES, PlayerCharacter.SONIC_ALONE)) {
            var queue = org.mockito.Mockito.mock(com.openggf.level.resources.KosinskiModuleQueue.class);
            try {
                org.mockito.Mockito.when(queue.enqueue(org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt()))
                        .thenReturn(true);
            } catch (java.io.IOException impossible) {
                throw new AssertionError(impossible);
            }
            FbzEndBossInstance boss = new FbzEndBossInstance(
                    new ObjectSpawn(0x31C0, 0x690, FbzEndBossInstance.OBJECT_ID, 0, 0, false, 0));
            FbzEndBossShipChild ship = new FbzEndBossShipChild(boss);
            FbzRobotnikHeadChild head = new FbzRobotnikHeadChild(boss, ship, character);
            head.setServices(new TestObjectServices().withKosinskiModuleQueue(queue));
            head.update(0, null);
            head.update(1, null);
            try {
                org.mockito.Mockito.verify(queue, org.mockito.Mockito.times(
                        character == PlayerCharacter.KNUCKLES ? 1 : 0)).enqueue(
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.eq(
                                com.openggf.game.sonic3k.constants.Sonic3kConstants.ART_KOSM_EGG_ROBO_HEAD_ADDR),
                        org.mockito.ArgumentMatchers.eq(
                                com.openggf.game.sonic3k.constants.Sonic3kConstants.ART_TILE_ROBOTNIK_SHIP * 32));
            } catch (java.io.IOException impossible) {
                throw new AssertionError(impossible);
            }
        }
    }

    private static void assertFlameTimeline(int subtype, int expectedDeletionUpdate,
                                            List<Integer> expectedDrawnFrames) {
        FbzEndBossInstance boss = new FbzEndBossInstance(
                new ObjectSpawn(0x3000, 0x600, FbzEndBossInstance.OBJECT_ID, 0, 0, false, 0));
        FbzEndBossWeaponChild weapon = new FbzEndBossWeaponChild(boss, 0, -0x28);
        FbzEndBossFlameChild flame = new FbzEndBossFlameChild(boss, weapon, subtype);
        flame.setServices(new TestObjectServices());

        List<Integer> drawnFrames = new ArrayList<>();
        int update = 0;
        while (!flame.isDestroyed() && update < 200) {
            flame.update(update, null);
            update++;
            if (!flame.isDestroyed() && flame.getCollisionFlags() == FbzEndBossFlameChild.ACTIVE_COLLISION_FLAGS) {
                drawnFrames.add(flame.mappingFrameForTest());
            }
        }

        assertEquals(expectedDeletionUpdate, update);
        assertEquals(expectedDrawnFrames, drawnFrames);
    }

    private static List<Integer> expandedFrames(int[] frames, int[] rawDelays) {
        List<Integer> expanded = new ArrayList<>();
        for (int i = 0; i < frames.length; i++) {
            for (int frame = 0; frame <= rawDelays[i]; frame++) expanded.add(frames[i]);
        }
        return expanded;
    }
}
