package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestAizLrzRockPlayerParticipation {

    @Test
    void balanceWidthUsesNativeUnpaddedRockWidth() {
        int[] expectedWidths = {0x18, 0x18, 0x18, 0x0E, 0x10, 0x28, 0x28, 0x10};
        for (int size = 0; size < expectedWidths.length; size++) {
            AizLrzRockObjectInstance rock = new AizLrzRockObjectInstance(
                    new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK,
                            size << 4, 0, false, 0));

            assertEquals(expectedWidths[size], rock.getBalanceWidthPixels(),
                    "balance must read byte_1F9D0 width_pixels without SolidObjectFull's +$B padding");
        }
    }

    @Test
    void sideBreakUsesRollAnimationSnapshotNotRollingFlag() {
        TestablePlayableSprite sonic = player("sonic", 0x0F00, 0x1000);
        sonic.setXSpeed((short) 0);
        TestableAizLrzRockObjectInstance rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x04, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                sonic, sideContact(0x0480, false, 2)
        )));
        rock.setServices(queryOnlyServices(sonic, List.of()));

        rock.update(1, sonic);

        assertTrue(rock.isDestroyed(),
                "Obj_AIZLRZEMZRock checks anim(a1)==2 for push breaks, not the rolling status bit");
        assertEquals(0x0480, sonic.getXSpeed() & 0xFFFF,
                "Player_1 should receive the ROM-saved x_vel from $30(a0)");
    }

    @Test
    void superTailsStillHasToMeetTheRockBreakSpeed() {
        var tails = new Tails("tails", (short) 0, (short) 0);
        tails.setSuperSonic(true);
        tails.setCentreX((short) 0x0FE5);
        var rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x44, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                tails, sideContact(0x039C, true, Sonic3kAnimationIds.ROLL.id())
        )));
        rock.setServices(queryOnlyServices(tails, List.of()));

        rock.update(1, tails);

        assertFalse(rock.isDestroyed(), "Super_Tails_flag does not bypass the rock's $0480 test");
        assertEquals(0x0FE5, tails.getCentreX());
        assertEquals(0, tails.getXSpeed());
        assertEquals(0, tails.getGSpeed());

        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                tails, sideContact(0x0480, true, Sonic3kAnimationIds.ROLL.id())
        )));
        rock.update(2, tails);

        assertTrue(rock.isDestroyed(), "Super Tails still breaks through on a fast rolling push");
        assertEquals(0x0480, tails.getXSpeed());
    }

    @Test
    void superSonicCanBreakTheRockBelowTheNormalSpeed() {
        var sonic = new Sonic("sonic", (short) 0, (short) 0);
        sonic.setSuperSonic(true);
        sonic.setCentreX((short) 0x0FE5);
        var rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x44, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                sonic, sideContact(0x039C, true, Sonic3kAnimationIds.ROLL.id())
        )));
        rock.setServices(queryOnlyServices(sonic, List.of()));

        rock.update(1, sonic);

        assertTrue(rock.isDestroyed(), "Super_Sonic_Knux_flag bypasses the normal P1 test");
        assertEquals(0x039C, sonic.getXSpeed());
    }

    @Test
    void sideBreakEndsKnucklesGlideInTheRockDispatch() {
        var knuckles = new Knuckles("knuckles", (short) 0x1100, (short) 0x1000);
        knuckles.setAir(true);
        knuckles.applyCustomRadii(10, 10);
        knuckles.setDoubleJumpFlag(1);
        knuckles.setAnimationId(0x20);
        knuckles.setForcedAnimationId(0x20);
        knuckles.setMappingFrame(0xC0);
        knuckles.setAbilityMappingFrameControl(true);

        var rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0xF4, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                knuckles, sideContact(-0x044C, false, 0x20)
        )));
        var services = new QueryOnlyPlayerServices(knuckles, List.of());
        services.configuration().setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        rock.setServices(services.withIsolatedObjectManager());

        rock.update(1, knuckles);

        assertTrue(rock.isDestroyed());
        assertEquals(2, knuckles.getDoubleJumpFlag());
        assertEquals(Sonic3kAnimationIds.GLIDE_DROP.id(), knuckles.getAnimationId());
        assertEquals(Sonic3kAnimationIds.GLIDE_DROP.id(), knuckles.getForcedAnimationId());
        assertEquals(0xC0, knuckles.getMappingFrame());
        assertFalse(knuckles.isObjectMappingFrameControl());
        assertEquals(Direction.LEFT, knuckles.getDirection());
        assertEquals(-0x044C, knuckles.getXSpeed());
        assertEquals(-0x044C, knuckles.getGSpeed());
        assertEquals(10, knuckles.getYRadius());
    }

    @Test
    void sideBreakUsesPlayerOneSnapshotBeforeSidekickContact() {
        TestablePlayableSprite sonic = player("sonic", 0x0F00, 0x1000);
        sonic.setXSpeed((short) 0);
        TestablePlayableSprite tails = rollingPlayer("tails", 0x0F00, 0x1000);
        tails.setXSpeed((short) 0);
        TestableAizLrzRockObjectInstance rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x04, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                sonic, sideContact(0x0480, false, 2),
                tails, sideContact(0x0600, true, 2)
        )));
        rock.setServices(queryOnlyServices(sonic, List.of(tails)));

        rock.update(1, sonic);

        assertTrue(rock.isDestroyed(),
                "Obj_AIZLRZEMZRock checks Player_1 before falling through to Player_2");
        assertEquals(0x0480, sonic.getXSpeed() & 0xFFFF,
                "Player_1 should receive the ROM-saved x_vel from $30(a0)");
        assertEquals(0, tails.getXSpeed(),
                "Player_2 must not consume or overwrite Player_1's push-break snapshot");
    }

    @Test
    void firstSidekickPushContactDoesNotMoveMainPlayer() {
        TestablePlayableSprite sonic = player("sonic", 0x1100, 0x1000);
        TestablePlayableSprite tails = player("tails", 0x1100, 0x1000);
        TestableAizLrzRockObjectInstance rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x02, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                sonic, noContact(false),
                tails, pushContact(true, false, false, Sonic3kAnimationIds.PUSH.id())
        )));
        rock.setServices(queryOnlyServices(sonic, List.of(tails)));

        rock.update(1, sonic);

        assertEquals(0x1000, rock.getX(),
                "P2's first Status_Push contact must not move the rock through P1's slot");
        assertEquals(0x1100, sonic.getCentreX() & 0xFFFF);
        assertEquals(0x1100, tails.getCentreX() & 0xFFFF);
    }

    @Test
    void sustainedSidekickPushMovesThatPlayerAndPreservesSubpixel() {
        TestablePlayableSprite sonic = player("sonic", 0x0F00, 0x1000);
        TestablePlayableSprite tails = player("tails", 0x1100, 0x1000);
        tails.setAnimationId(Sonic3kAnimationIds.PUSH.id());
        tails.setSubpixelRaw(0x5A00, 0);
        TestableAizLrzRockObjectInstance rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x02, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                sonic, noContact(false),
                tails, pushContact(true, true, true, Sonic3kAnimationIds.PUSH.id())
        )));
        rock.setServices(queryOnlyServices(sonic, List.of(tails)));

        rock.update(1, sonic);

        assertEquals(0x0FFF, rock.getX());
        assertEquals(0x10FF, tails.getCentreX() & 0xFFFF,
                "sub_200CC decrements the concrete pushing player's x_pos word");
        assertEquals(0x5A00, tails.getXSubpixelRaw(),
                "subq.w #1,x_pos must not clear the adjacent x_sub word");
        assertEquals(0x0F00, sonic.getCentreX() & 0xFFFF);
    }

    @Test
    void previousRockContactWithoutSavedStatusPushDoesNotMoveRock() {
        TestablePlayableSprite sonic = player("sonic", 0x0F00, 0x1000);
        TestablePlayableSprite tails = player("tails", 0x1100, 0x1000);
        TestableAizLrzRockObjectInstance rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x02, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                sonic, noContact(false),
                tails, pushContact(true, true, false, Sonic3kAnimationIds.PUSH.id())
        )));
        rock.setServices(queryOnlyServices(sonic, List.of(tails)));

        rock.update(1, sonic);

        assertEquals(0x1000, rock.getX(),
                "sub_200A2 must stop when the concrete player's saved pre-helper Status_Push is clear");
        assertEquals(0x1100, tails.getCentreX() & 0xFFFF);
    }

    @Test
    void releasedRockPushClearsPlayerStatusPush() {
        TestablePlayableSprite sonic = player("sonic", 0x1100, 0x1000);
        sonic.setPushing(true);
        TestableAizLrzRockObjectInstance rock = new TestableAizLrzRockObjectInstance(
                new ObjectSpawn(0x1000, 0x1000, Sonic3kObjectIds.AIZLRZ_ROCK, 0x02, 0, false, 0));
        rock.setCheckpointBatch(new SolidCheckpointBatch(rock, Map.of(
                sonic, noContact(true)
        )));
        rock.setServices(queryOnlyServices(sonic, List.of()));

        rock.update(1, sonic);

        assertFalse(sonic.getPushing(),
                "SolidObject_TestClearPush clears a saved pushing bit when the current contact is gone");
    }

    @Test
    void placedRockKeepsItsDebrisSlotUntilRetirementAndReplaysThatEdgeAfterRewind() {
        var player = player("sonic", 0x00E0, 0x0080);
        var spawn = new ObjectSpawn(0x0100, 0x0080, Sonic3kObjectIds.AIZLRZ_ROCK, 0x04, 0, false, 1);
        var earlier = new ObjectSpawn(0x0080, 0x0080, 0x01, 0, 0, false, 0);
        var services = new QueryOnlyPlayerServices(player, List.of());
        var camera = new Camera(services.configuration());
        services.withCamera(camera);
        ObjectRegistry registry = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn entry) {
                return entry.equals(spawn)
                        ? new TestableAizLrzRockObjectInstance(entry) : new StillSpriteInstance(entry);
            }
            @Override public void reportCoverage(List<ObjectSpawn> entries) { }
            @Override public String getPrimaryName(int id) { return "rock"; }
            @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_3K; }
        };
        var manager = new ObjectManager(List.of(earlier, spawn), registry, -1, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.enableExecThenLoadPlacement();
        manager.enablePermanentDestroyLatch();
        manager.reset(0);
        var root = assertInstanceOf(TestableAizLrzRockObjectInstance.class, manager.getActiveObjectForRewind(spawn));
        manager.refreshPostCameraRenderState();
        int slot = root.getSlotIndex();
        int respawn = root.getRespawnStateIndex();
        assertTrue(slot > ObjectSlotLayout.SONIC_3K.firstDynamicSlot(),
                "Clear_SpriteRingMem visits the rock slot");

        root.setCheckpointBatch(new SolidCheckpointBatch(root, Map.of(player, sideContact(0x0480, true, 2))));
        manager.update(0, player, List.of(), 1, false);

        assertSame(root, manager.getActiveObjectForRewind(spawn));
        assertEquals(slot, root.getSlotIndex());
        assertEquals(respawn, root.getRespawnStateIndex());
        assertFalse(root.isSolidFor(player));
        assertEquals(0x00FA, root.getX(), "the first rightward fragment moves in the break dispatch");
        assertEquals(0x0065, root.getY());
        var live = manager.capturePersistentRespawn();
        assertFalse(BitSet.valueOf(live.destroyedInWindowBits()).get(1));
        var rewind = manager.rewindSnapshottable();
        var breaking = rewind.capture();

        camera.setX((short) 0x0400);
        camera.setXCopy((short) 0x0400);
        manager.refreshPostCameraRenderState();
        manager.update(0x0400, player, List.of(), 2, false);
        assertNull(manager.getActiveObjectForRewind(spawn));
        var retired = manager.capturePersistentRespawn();
        assertTrue(BitSet.valueOf(retired.destroyedInWindowBits()).get(1));

        rewind.restore(breaking);
        var restored = assertInstanceOf(AizLrzRockObjectInstance.class, manager.getActiveObjectForRewind(spawn));
        assertFalse(restored.isSolidFor(player));
        assertEquals(slot, restored.getSlotIndex());
        assertEquals(0x00FA, restored.getX());
        assertFalse(BitSet.valueOf(manager.capturePersistentRespawn().destroyedInWindowBits()).get(1));

        camera.setX((short) 0);
        camera.setXCopy((short) 0);
        manager.update(0, player, List.of(), 2, false);
        assertEquals(0x00FD, restored.getX());
        assertEquals(0x0063, restored.getY());
        manager.reset(0, live);
        assertTrue(assertInstanceOf(AizLrzRockObjectInstance.class,
                manager.getActiveObjectForRewind(spawn)).isSolidFor(player));
        manager.reset(0, retired);
        assertNull(manager.getActiveObjectForRewind(spawn));
    }

    private static TestablePlayableSprite player(String code, int x, int y) {
        TestablePlayableSprite player = new TestablePlayableSprite(code, (short) x, (short) y);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        return player;
    }

    private static TestablePlayableSprite rollingPlayer(String code, int x, int y) {
        TestablePlayableSprite player = player(code, x, y);
        player.setAir(false);
        player.setRolling(true);
        player.setXSpeed((short) 0x0480);
        player.setCpuControlled(true);
        return player;
    }

    private static PlayerSolidContactResult sideContact(int xSpeed, boolean rolling, int animationId) {
        return new PlayerSolidContactResult(ContactKind.SIDE, false, false, true, false,
                new PreContactState((short) xSpeed, (short) 0, rolling, animationId), null, 0);
    }

    private static PlayerSolidContactResult pushContact(
            boolean pushingNow, boolean pushingLastFrame, boolean preContactPushing, int animationId) {
        return new PlayerSolidContactResult(ContactKind.SIDE, false, false,
                pushingNow, pushingLastFrame,
                new PreContactState((short) 0, (short) 0, false, false,
                        animationId, preContactPushing), null, 0);
    }

    private static PlayerSolidContactResult noContact(boolean pushingLastFrame) {
        return new PlayerSolidContactResult(ContactKind.NONE, false, false,
                false, pushingLastFrame, PreContactState.ZERO, null, 0);
    }

    private static TestObjectServices queryOnlyServices(
            PlayableEntity main,
            List<? extends PlayableEntity> sidekicks) {
        return new QueryOnlyPlayerServices(main, sidekicks)
                .withIsolatedObjectManager();
    }

    private static final class QueryOnlyPlayerServices extends TestObjectServices {
        private final PlayableEntity main;
        private final List<? extends PlayableEntity> queriedSidekicks;
        private final SonicConfigurationService configuration = SonicConfigurationService.createStandalone();

        private QueryOnlyPlayerServices(PlayableEntity main, List<? extends PlayableEntity> queriedSidekicks) {
            this.main = main;
            this.queriedSidekicks = List.copyOf(queriedSidekicks);
            this.configuration.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
            this.configuration.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        }

        @Override
        public ObjectPlayerQuery playerQuery() {
            return new ObjectPlayerQuery(() -> main, () -> queriedSidekicks);
        }

        @Override
        public List<PlayableEntity> sidekicks() {
            return List.of();
        }

        @Override
        public SonicConfigurationService configuration() {
            return configuration;
        }
    }

    private static final class TestableAizLrzRockObjectInstance extends AizLrzRockObjectInstance {
        private SolidCheckpointBatch checkpointBatch;

        private TestableAizLrzRockObjectInstance(ObjectSpawn spawn) {
            super(spawn);
        }

        private void setCheckpointBatch(SolidCheckpointBatch checkpointBatch) {
            this.checkpointBatch = checkpointBatch;
        }

        @Override
        protected SolidCheckpointBatch checkpointAll() {
            return checkpointBatch;
        }
    }
}
