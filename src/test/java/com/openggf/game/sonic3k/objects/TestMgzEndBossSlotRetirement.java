package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Behavioral regression for MGZ Act 2 end-boss ({@code Obj_MGZEndBoss}) child part
 * retirement edges, same-pass ordering, capsule slot allocation, rewind round-trip,
 * and mini-event persistence isolation.
 */
class TestMgzEndBossSlotRetirement {
    private static final int BOSS_SLOT = 4;
    private static final int ROUTINE_END_ACTIVE = 0x38;

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        GraphicsManager.getInstance().resetState();
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void defeatRetiresAllBossPartsInNativeOrderAndPlacesCapsuleInSlotEightAcrossRewind() {
        // Mirrors s3k-sonic-tails-complete-emeralds/mgz & mgz_completerun:
        // pod starts well below Camera_Y+$40, so ROLE_STATIC_BACK frees slot 6
        // long before ROLE_POD finishes rising and spawns ROLE_SHIP_FLAME into slot 6.
        var arena = new Arena(0x3D60, 0x06E0, 0x3E20, 0x0760);
        arena.defeatAtActiveRoutine();

        // Killing-hit pass:
        // - Slots 5..13 hold the 9 initial render parts.
        // - ROLE_FLAME_FRONT/BACK (12, 13) mark pending delete (Go_Delete_Sprite_2).
        // - ROLE_POD (5) spawns ROLE_SHIP_EXPLOSION_CONTROLLER after slot 5 -> slot 14,
        //   which immediately allocates the first S3kBossExplosionChild into slot 15.
        assertEquals(BOSS_SLOT, arena.boss().getSlotIndex());
        Map<Integer, MgzEndBossRenderChild> byRole = arena.partsByRole();
        assertEquals(10, byRole.size(), "9 initial parts + ship explosion controller");
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_FLAME_FRONT).isPendingDeleteForTest());
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_FLAME_BACK).isPendingDeleteForTest());
        assertFalse(byRole.get(MgzEndBossRenderChild.ROLE_ANGLED).isPendingDeleteForTest());
        assertFalse(byRole.get(MgzEndBossRenderChild.ROLE_DRILL_HEAD).isPendingDeleteForTest());
        assertEquals(14, byRole.get(MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER).getSlotIndex());
        assertEquals(15, arena.manager.activeObjectsOfType(S3kBossExplosionChild.class).getFirst().getSlotIndex());

        // Next pass frees slots 12 and 13 (thruster flames).
        arena.tick(1);
        byRole = arena.partsByRole();
        assertFalse(byRole.containsKey(MgzEndBossRenderChild.ROLE_FLAME_FRONT));
        assertFalse(byRole.containsKey(MgzEndBossRenderChild.ROLE_FLAME_BACK));

        // Rewind round-trip mid-defeat (detached flicker parts + explosion controller live).
        var midDefeat = arena.capture();
        arena.restoreFresh(midDefeat);
        assertEquals(8, arena.partsByRole().size());
        assertEquals(14, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER).getSlotIndex());

        // Advance remaining 62 passes of Wait_FadeToLevelMusic ($3F = 63 ticks after defeat pass):
        // ROLE_ANGLED (slot 7) and ROLE_DRILL_HEAD (slot 11) fly offscreen and free slots 7 and 11.
        // Explosions allocate strictly after slot 14 and never steal slots 5..13.
        arena.tick(62);
        byRole = arena.partsByRole();
        assertFalse(byRole.containsKey(MgzEndBossRenderChild.ROLE_ANGLED), "angled part retired offscreen");
        assertFalse(byRole.containsKey(MgzEndBossRenderChild.ROLE_DRILL_HEAD), "drill head retired offscreen");
        assertTrue(arena.manager.activeObjectsOfType(S3kBossExplosionChild.class).stream()
                .allMatch(exp -> exp.getSlotIndex() > 14), "explosions never steal slots 5..14");

        // Pass +64 (loc_6C2BE): SongFadeTransitionInstance takes freed slot 7,
        // 3 defeat debris take slots 11..13, ROLE_STATIC_BACK (slot 6) marks pending delete.
        arena.tick(1);
        var fade = arena.manager.activeObjectsOfType(SongFadeTransitionInstance.class);
        assertEquals(1, fade.size());
        assertEquals(7, fade.getFirst().getSlotIndex());
        var debrisSlots = arena.manager.activeObjectsOfType(MgzEndBossDefeatDebrisChild.class).stream()
                .map(AbstractObjectInstance::getSlotIndex).sorted().toList();
        assertEquals(List.of(11, 12, 13), debrisSlots);
        assertTrue(arena.partsByRole().get(MgzEndBossRenderChild.ROLE_STATIC_BACK).isPendingDeleteForTest());

        // Pass +65: ROLE_STATIC_BACK frees slot 6; ROLE_POD is still rising toward Camera_Y+$40.
        arena.tick(1);
        assertFalse(arena.partsByRole().containsKey(MgzEndBossRenderChild.ROLE_STATIC_BACK));
        assertFalse(arena.partsByRole().containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME));

        // Advance until ROLE_POD reaches Camera_Y+$40 and spawns ROLE_SHIP_FLAME into freed slot 6.
        int ticksToFlame = 0;
        while (!arena.partsByRole().containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME) && ticksToFlame < 100) {
            arena.tick(1);
            ticksToFlame++;
        }
        assertTrue(ticksToFlame > 0 && ticksToFlame < 100, "pod finished rising and spawned ship flame");
        assertEquals(6, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_SHIP_FLAME).getSlotIndex());

        // Advance to capsule spawn (120 frames after loc_6C2BE):
        // SongFadeTransitionInstance still holds slot 7 while boss slot 4 runs,
        // so the floating capsule allocates into slot 8, then SongFade frees slot 7 later that pass.
        int remainingToCapsule = 120 - 1 - ticksToFlame;
        assertTrue(remainingToCapsule > 0);
        arena.tick(remainingToCapsule);
        var capsules = arena.manager.activeObjectsOfType(Mgz2EndEggCapsuleInstance.class);
        assertEquals(1, capsules.size());
        assertEquals(8, capsules.getFirst().getSlotIndex(), "capsule takes slot 8 behind slot 7 SongFade");
        assertTrue(arena.manager.activeObjectsOfType(SongFadeTransitionInstance.class).isEmpty(),
                "SongFade retired later in the same pass");

        // Rewind round-trip mid-escape (POD slot 5, FLAME slot 6, CAPSULE slot 8, PILOT slot 10, EXP_CTRL slot 14).
        var midEscape = arena.capture();
        arena.restoreFresh(midEscape);
        assertEquals(5, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_POD).getSlotIndex());
        assertEquals(6, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_SHIP_FLAME).getSlotIndex());
        assertEquals(10, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_PILOT).getSlotIndex());
        assertEquals(14, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER).getSlotIndex());
        assertEquals(8, arena.manager.activeObjectsOfType(Mgz2EndEggCapsuleInstance.class).getFirst().getSlotIndex());

        // Advance until Obj_RobotnikShipEscape's 257-pass timer expires:
        // On expiry pass: ROLE_SHIP_FLAME deletes IMMEDIATELY (Delete_Current_Sprite),
        // while ROLE_POD, ROLE_PILOT, and ROLE_SHIP_EXPLOSION_CONTROLLER mark pending delete.
        int ticksToExpiry = 0;
        while (arena.partsByRole().containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME) && ticksToExpiry < 300) {
            arena.tick(1);
            ticksToExpiry++;
        }
        assertTrue(ticksToExpiry > 0 && ticksToExpiry < 300, "ship escape finished");
        byRole = arena.partsByRole();
        assertFalse(byRole.containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME),
                "ship flame freed immediately on expiry pass");
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_POD).isPendingDeleteForTest());
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_PILOT).isPendingDeleteForTest());
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER).isPendingDeleteForTest());

        // One more pass retires POD, PILOT, and EXPLOSION_CONTROLLER.
        arena.tick(1);
        assertTrue(arena.partsByRole().isEmpty(), "zero MGZ end-boss render children remain");
        assertTrue(arena.manager.activeObjectsOfType(MgzEndBossDefeatDebrisChild.class).isEmpty());
        assertEquals(BOSS_SLOT, arena.boss().getSlotIndex());
        assertEquals(8, arena.manager.activeObjectsOfType(Mgz2EndEggCapsuleInstance.class).getFirst().getSlotIndex());
        var occupied = arena.manager.occupiedDynamicSlotIdsWithReservations();
        assertFalse(occupied.containsKey(5));
        assertFalse(occupied.containsKey(6));
        assertFalse(occupied.containsKey(7));

        // Rewind round-trip post-retirement: no retired boss render children are resurrected.
        var postRetirement = arena.capture();
        arena.restoreFresh(postRetirement);
        arena.tick(2);
        assertTrue(arena.partsByRole().isEmpty(), "rewind after retirement does not resurrect boss children");
        assertEquals(BOSS_SLOT, arena.boss().getSlotIndex());
        assertEquals(8, arena.manager.activeObjectsOfType(Mgz2EndEggCapsuleInstance.class).getFirst().getSlotIndex());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void alreadyHighPodSpawnsShipFlamePastPendingStaticBackSoCapsuleTakesSlotSix() {
        // Mirrors Tails mgz_3 (f21954->f21955->f22074): pod is already <= Camera_Y+$40
        // on the very pass after loc_6C2BE while ROLE_STATIC_BACK (slot 6) is still pending delete.
        // ROLE_POD (slot 5) runs before slot 6 releases, so ROLE_SHIP_FLAME skips slot 6;
        // slot 6 then frees and later receives Mgz2EndEggCapsuleInstance.
        var arena = new Arena(0x3D60, 0x06E0, 0x3E20, 0x0710);
        arena.defeatAtActiveRoutine();

        // Advance to loc_6C2BE (+64 frames after defeat pass).
        arena.tick(64);
        assertTrue(arena.partsByRole().get(MgzEndBossRenderChild.ROLE_STATIC_BACK).isPendingDeleteForTest());

        // Next pass (+65): ROLE_POD immediately enters escape while slot 6 still holds
        // pending-delete ROLE_STATIC_BACK -> flame skips slot 6, then slot 6 frees.
        arena.tick(1);
        Map<Integer, MgzEndBossRenderChild> byRole = arena.partsByRole();
        assertFalse(byRole.containsKey(MgzEndBossRenderChild.ROLE_STATIC_BACK));
        assertTrue(byRole.containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME));
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_SHIP_FLAME).getSlotIndex() > 6,
                "flame must skip pending-delete slot 6 in same-pass order");

        // Advance 119 more frames to capsule spawn: slot 6 is free while slot 7 holds SongFade.
        arena.tick(119);
        assertEquals(6, arena.manager.activeObjectsOfType(Mgz2EndEggCapsuleInstance.class).getFirst().getSlotIndex());

        // Advance past escape expiry: all boss parts retired, capsule stays in slot 6.
        arena.tick(260);
        assertTrue(arena.partsByRole().isEmpty());
        assertEquals(BOSS_SLOT, arena.boss().getSlotIndex());
        assertEquals(6, arena.manager.activeObjectsOfType(Mgz2EndEggCapsuleInstance.class).getFirst().getSlotIndex());
    }

    @Test
    void defeatDebrisFollowsInitPassFlickerMoveGravityAndDeferredDeleteAcrossRewind() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setX((short) 0x3D60);
        camera.setY((short) 0x06E0);
        var services = new TestObjectServices() {
            private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
            @Override public ObjectPlayerQuery playerQuery() { return players; }
        };
        services.withCamera(camera).withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(camera.getX());
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        rewind.register(camera);

        var debris = manager.createDynamicObjectAtSlot(
                () -> new MgzEndBossDefeatDebrisChild(0x3E20, 0x0760, 0, false), 11);
        int startX = debris.getX();
        int startY = debris.getY();
        assertEquals(6, debris.getPriorityBucket(), "index 0 keeps word_6D782 priority $300");

        // First pass (loc_6CFBE init): no movement yet.
        manager.update(camera.getX(), null, List.of(), 0, false);
        assertEquals(startX, debris.getX());
        assertEquals(startY, debris.getY());

        // Second pass (Obj_FlickerMove #1): moves by (+$300, -$300) before adding $38 gravity.
        manager.update(camera.getX(), null, List.of(), 0, false);
        assertEquals(startX + 3, debris.getX());
        assertEquals(startY - 3, debris.getY());

        // Rewind round-trip mid-flight and run until offscreen deferred retirement completes.
        var saved = rewind.capture();
        manager.resetForSynchronousActTransition(camera.getX());
        rewind.restore(saved);
        for (int i = 0; i < 120 && !manager.activeObjectsOfType(MgzEndBossDefeatDebrisChild.class).isEmpty(); i++) {
            manager.update(camera.getX(), null, List.of(), 0, false);
        }
        assertTrue(manager.activeObjectsOfType(MgzEndBossDefeatDebrisChild.class).isEmpty());
    }

    @Test
    void normalDrillMiniEventKeepsAttachedPartsAndPersistenceUnchanged() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setX((short) 0x1000);
        camera.setY((short) 0x0300);
        var services = new TestObjectServices() {
            private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
            @Override public ObjectPlayerQuery playerQuery() { return players; }
        };
        services.withCamera(camera).withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(camera.getX());

        // Mini-event spawn uses objectId != MGZ_END_BOSS (0).
        var mini = manager.createDynamicObjectAtSlot(
                () -> new MgzDrillingRobotnikInstance(new ObjectSpawn(0x10A0, 0x0380, 0, 0, 0, false, 0)), BOSS_SLOT);
        assertFalse(mini.usesEndBossPartDefeatLifecycle());
        for (int i = 0; i < 125; i++) {
            manager.update(camera.getX(), null, List.of(), 0, false);
        }
        var parts = manager.activeObjectsOfType(MgzEndBossRenderChild.class);
        assertEquals(9, parts.size(), "mini-event spawns and retains all 9 composite parts");
        assertTrue(parts.stream().noneMatch(AbstractObjectInstance::isPersistent),
                "mini-event parts inherit non-persistent parent lifecycle");
        assertTrue(parts.stream().noneMatch(MgzEndBossRenderChild::isPendingDeleteForTest));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void knucklesDefeatRetiresPartsDrivesTrailAndShipRngPlacesCapsuleInSlotSixAcrossRewind() {
        var arena = new KnuxArena(0x3D78, 0x0028, 0x3E18, 0x0028);

        // Advance through staging + opening wait + drill-child choreography until
        // the boss reaches ROUTINE_SECOND_DROP (0x0C) with stationary upward trails live.
        arena.advanceToSecondDropWithStationaryTrails();
        int trailsBeforeDefeat = arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillTrail.class).size();
        assertTrue(trailsBeforeDefeat > 0, "upward drill trails must be live before lethal hit");

        // Position boss at (0x3DE7, 0x00E4) with pod at y=0x00E6 (230) on lethal hit,
        // matching the native Obj_RobotnikShip3 rise distance to Camera_Y+$40 (0x0068).
        MgzEndBossKnuxInstance boss = arena.boss();
        boss.getState().x = 0x3DE7;
        boss.getState().y = 0x00E4;
        boss.getState().xFixed = boss.getState().x << 16;
        boss.getState().yFixed = boss.getState().y << 16;
        boss.getState().xVel = 0x200;
        boss.getState().yVel = -0x200;
        boss.setDrillPose(0x0A, false, 2);

        // Advance the active collapse emitter through its 9th and final particle emission
        // (emissionsRemaining == 0). Like native mgz_2 f29891, the emitter still occupies
        // slot 14 on the lethal hit—pushing ROLE_SHIP_EXPLOSION_CONTROLLER past slot 14
        // so slot 14 later frees for the 3rd loc_6CFBE defeat part—while drawing zero RNG
        // during its final deletion countdown so the RNG checks isolate explosions + trails.
        for (int i = 0; i < 60 && arena.manager.activeObjectsOfType(MgzEndBossKnuxCollapseEmitter.class).stream()
                .anyMatch(e -> e.emissionsRemainingForTesting() > 0); i++) {
            arena.tick(1);
            // Keep boss anchored near (0x3DE7, 0x00E4) until the lethal hit.
            boss.getState().x = 0x3DE7;
            boss.getState().y = 0x00E4;
            boss.getState().xFixed = boss.getState().x << 16;
            boss.getState().yFixed = boss.getState().y << 16;
        }
        var emittersAtKill = arena.manager.activeObjectsOfType(MgzEndBossKnuxCollapseEmitter.class);
        assertEquals(1, emittersAtKill.size(), "collapse emitter still occupies slot 14 on lethal hit");
        assertEquals(14, emittersAtKill.getFirst().getSlotIndex());
        assertEquals(0, emittersAtKill.getFirst().emissionsRemainingForTesting(),
                "emitter has no further RNG-consuming particle emissions before self-deletion");
        int liveTrailsAtKill = arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillTrail.class).size();
        assertTrue(liveTrailsAtKill > 0, "stationary trails must survive until lethal hit");

        // Pin RNG seed and execute lethal hit.
        long seedBeforeKill = 0xBEC08BFBL;
        arena.services.rng().setSeed(seedBeforeKill);
        boss.getState().hitCount = 1;
        boss.onPlayerAttack(null, null);
        arena.tick(1);

        // Killing-hit pass:
        // - 1 RNG draw from ROLE_SHIP_EXPLOSION_CONTROLLER + 1 RNG draw per detaching trail (loc_6D6BC).
        GameRng referenceRng = new GameRng(GameRng.Flavour.S3K, seedBeforeKill);
        for (int i = 0; i < 1 + liveTrailsAtKill; i++) {
            referenceRng.nextRaw();
        }
        assertEquals(referenceRng.getSeed(), arena.services.rng().getSeed(),
                "lethal hit must draw 1 ship explosion RNG word + 1 per detaching trail");

        Map<Integer, MgzEndBossRenderChild> byRole = arena.partsByRole();
        assertEquals(9, byRole.size(), "8 initial render parts + ship explosion controller");
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_FLAME_FRONT).isPendingDeleteForTest());
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_FLAME_BACK).isPendingDeleteForTest());
        assertFalse(byRole.get(MgzEndBossRenderChild.ROLE_ANGLED).isPendingDeleteForTest());
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER).getSlotIndex() > 14,
                "ship explosion controller allocates behind slot 14 collapse emitter");
        MgzEndBossKnuxDrillChild drillChild = arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillChild.class).getFirst();
        assertEquals(11, drillChild.getSlotIndex());
        assertTrue(drillChild.isDetached(), "slot 11 drill child enters Obj_FlickerMove on lethal pass");
        assertTrue(arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillTrail.class).stream()
                .allMatch(t -> t.isDetached() && t.getCollisionFlags() == 0),
                "all surviving trails detach into Obj_FlickerMove with collision cleared");

        // Rewind round-trip mid-defeat (detached drill child + detached trails + ship explosion controller).
        var midDefeat = arena.capture();
        arena.restoreFresh(midDefeat);
        assertEquals(11, arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillChild.class).getFirst().getSlotIndex());
        assertEquals(liveTrailsAtKill, arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillTrail.class).size());

        // Track ship explosion controller RNG draws from pass +1 through ship escape expiry.
        // Every 3rd pass produces 1 draw: lethal hit is draw #1; total must be 150 draws (149 more).
        int shipRngDraws = 1;
        long lastSeed = arena.services.rng().getSeed();

        // Passes +1..+63 decrement Wait_FadeToLevelMusic ($3F -> 0); pass +1 frees thruster flames.
        for (int i = 0; i < 63; i++) {
            arena.tick(1);
            long seed = arena.services.rng().getSeed();
            if (seed != lastSeed) {
                shipRngDraws++;
                lastSeed = seed;
            }
            if (i == 0) {
                Map<Integer, MgzEndBossRenderChild> passOneParts = arena.partsByRole();
                assertFalse(passOneParts.containsKey(MgzEndBossRenderChild.ROLE_FLAME_FRONT));
                assertFalse(passOneParts.containsKey(MgzEndBossRenderChild.ROLE_FLAME_BACK));
            }
        }
        assertFalse(arena.partsByRole().get(MgzEndBossRenderChild.ROLE_STATIC_BACK).isPendingDeleteForTest(),
                "loc_6C890 must not fire before the 64th pass after lethal hit");

        // Pass +64 (loc_6C890, matching native mgz_2 f29891 -> f29955): SongFade takes slot 7,
        // ROLE_STATIC_BACK marks pending delete, and 3 loc_6CFBE defeat parts take freed slots 12..14.
        arena.tick(1);
        long seedAtFade = arena.services.rng().getSeed();
        if (seedAtFade != lastSeed) {
            shipRngDraws++;
            lastSeed = seedAtFade;
        }
        assertTrue(arena.partsByRole().get(MgzEndBossRenderChild.ROLE_STATIC_BACK).isPendingDeleteForTest());
        assertEquals(7, arena.manager.activeObjectsOfType(SongFadeTransitionInstance.class).getFirst().getSlotIndex());
        var defeatPartSlots = arena.manager.activeObjectsOfType(MgzEndBossDefeatDebrisChild.class).stream()
                .map(AbstractObjectInstance::getSlotIndex).sorted().toList();
        assertEquals(List.of(12, 13, 14), defeatPartSlots,
                "3 loc_6CFBE defeat parts take slots 12..14 while detached drill child still occupies slot 11");
        var fragments = arena.manager.activeObjectsOfType(MgzEndBossDefeatDebrisChild.class).stream()
                .sorted(java.util.Comparator.comparingInt(AbstractObjectInstance::getSlotIndex)).toList();
        assertEquals(List.of(0, 2, 4), fragments.stream().map(part -> part.getSpawn().subtype()).toList());
        assertEquals(List.of(6, 4, 4), fragments.stream().map(part -> part.getPriorityBucket()).toList());

        // Advance 120 passes to loc_6C8B4 (capsule + IncLevX spawn).
        for (int i = 0; i < 120; i++) {
            arena.tick(1);
            long seed = arena.services.rng().getSeed();
            if (seed != lastSeed) {
                shipRngDraws++;
                lastSeed = seed;
            }
        }
        assertTrue(arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillChild.class).isEmpty(),
                "slot 11 drill child retired offscreen before capsule spawn");
        assertTrue(arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillTrail.class).isEmpty(),
                "detached drill trails retired offscreen");
        var capsules = arena.manager.activeObjectsOfType(MgzEndBossKnuxEggCapsuleInstance.class);
        assertEquals(1, capsules.size());
        assertEquals(6, capsules.getFirst().getSlotIndex(), "upright capsule takes freed slot 6");
        assertEquals(MgzEndBossKnuxInstance.getCapsuleX(), capsules.getFirst().getX());
        assertEquals(MgzEndBossKnuxInstance.getCapsuleY(), capsules.getFirst().getY());
        assertEquals(8, arena.manager.activeObjectsOfType(S3kIncLevelEndXGradualInstance.class).getFirst().getSlotIndex(),
                "Child6_IncLevX allocates into slot 8 behind slot 7 SongFade");
        assertTrue(arena.manager.activeObjectsOfType(SongFadeTransitionInstance.class).isEmpty(),
                "SongFade retired later in the same pass, freeing slot 7");

        // Advance until ROLE_POD finishes rising to Camera_Y+$40 (0x0068) and spawns ROLE_SHIP_FLAME.
        int ticksToFlame = 0;
        while (!arena.partsByRole().containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME) && ticksToFlame < 20) {
            arena.tick(1);
            ticksToFlame++;
            long seed = arena.services.rng().getSeed();
            if (seed != lastSeed) {
                shipRngDraws++;
                lastSeed = seed;
            }
        }
        assertEquals(7, ticksToFlame, "pod rises from 0xE6 to 0x68 in 126 passes (+7 after loc_6C8B4)");
        assertEquals(7, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_SHIP_FLAME).getSlotIndex(),
                "ship flame takes slot 7 freed by SongFade");

        // Rewind round-trip mid-escape (POD slot 5, capsule slot 6, ship flame slot 7, PILOT slot 10).
        var midEscape = arena.capture();
        arena.restoreFresh(midEscape);
        assertEquals(5, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_POD).getSlotIndex());
        assertEquals(7, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_SHIP_FLAME).getSlotIndex());
        assertEquals(10, arena.partsByRole().get(MgzEndBossRenderChild.ROLE_PILOT).getSlotIndex());
        assertEquals(6, arena.manager.activeObjectsOfType(MgzEndBossKnuxEggCapsuleInstance.class).getFirst().getSlotIndex());

        // Advance until Obj_RobotnikShipEscape's 257-pass timer expires.
        int ticksToExpiry = 0;
        while (arena.partsByRole().containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME) && ticksToExpiry < 300) {
            arena.tick(1);
            ticksToExpiry++;
            long seed = arena.services.rng().getSeed();
            if (seed != lastSeed) {
                shipRngDraws++;
                lastSeed = seed;
            }
        }
        assertEquals(257, ticksToExpiry, "Obj_RobotnikShipEscape expires on the 257th pass");
        assertEquals(150, shipRngDraws,
                "Obj_RobotnikShip3 explosion controller draws exactly 150 times (every 3rd update until $38 bit 5)");
        byRole = arena.partsByRole();
        assertFalse(byRole.containsKey(MgzEndBossRenderChild.ROLE_SHIP_FLAME),
                "ship flame deleted immediately on expiry pass");
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_POD).isPendingDeleteForTest());
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_PILOT).isPendingDeleteForTest());
        assertTrue(byRole.get(MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER).isPendingDeleteForTest());

        // One more pass retires POD, PILOT, and EXPLOSION_CONTROLLER with zero extra RNG draws.
        long seedAtExpiry = arena.services.rng().getSeed();
        arena.tick(1);
        assertEquals(seedAtExpiry, arena.services.rng().getSeed(), "no RNG draw after $38 bit 5");
        assertTrue(arena.partsByRole().isEmpty(), "zero MGZ render children remain");
        assertTrue(arena.manager.activeObjectsOfType(MgzEndBossDefeatDebrisChild.class).isEmpty());
        assertEquals(BOSS_SLOT, arena.boss().getSlotIndex());
        assertEquals(6, arena.manager.activeObjectsOfType(MgzEndBossKnuxEggCapsuleInstance.class).getFirst().getSlotIndex());

        // Destructive rewind round-trip post-retirement: nothing resurrects.
        var postRetirement = arena.capture();
        arena.restoreFresh(postRetirement);
        arena.tick(2);
        assertTrue(arena.partsByRole().isEmpty());
        assertTrue(arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillChild.class).isEmpty());
        assertTrue(arena.manager.activeObjectsOfType(MgzEndBossKnuxDrillTrail.class).isEmpty());
        assertEquals(BOSS_SLOT, arena.boss().getSlotIndex());
        assertEquals(6, arena.manager.activeObjectsOfType(MgzEndBossKnuxEggCapsuleInstance.class).getFirst().getSlotIndex());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void shipExplosionControllerSkipsRngDrawWhenCreateChildFails() {
        var arena = new KnuxArena(0x3D78, 0x0028, 0x3E18, 0x0028);
        arena.advanceToActive();

        // Fill every remaining dynamic slot after slot 14 so explosion allocation fails once
        // the explosion controller occupies the last free slot.
        List<AbstractObjectInstance> fillers = new ArrayList<>();
        while (true) {
            AbstractObjectInstance filler = arena.manager.createDynamicObject(
                    () -> new MgzEndBossDefeatDebrisChild(new ObjectSpawn(0x3E00, 0x0080, 0, 0, 0, false, 0)));
            if (filler == null || filler.isDestroyed() || filler.getSlotIndex() < 0) {
                break;
            }
            fillers.add(filler);
        }
        assertFalse(fillers.isEmpty(), "dynamic pool must accept fillers before saturation");
        // Free exactly ONE slot (the highest slot) so ROLE_SHIP_EXPLOSION_CONTROLLER can
        // allocate there, leaving zero slots after it for S3kBossExplosionChild.
        AbstractObjectInstance lastFiller = fillers.removeLast();
        com.openggf.level.objects.ObjectLifetimeOps.expireDynamic(lastFiller);
        arena.manager.update(arena.camera.getX(), null, List.of(), arena.frame++, false);

        long seedBefore = 0x12345678L;
        arena.services.rng().setSeed(seedBefore);
        MgzEndBossKnuxInstance boss = arena.boss();
        boss.getState().hitCount = 1;
        boss.onPlayerAttack(null, null);
        arena.tick(1);

        assertTrue(arena.partsByRole().containsKey(MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER),
                "controller allocates into the single freed slot");
        assertTrue(arena.manager.activeObjectsOfType(S3kBossExplosionChild.class).isEmpty(),
                "explosion child fails allocation when no slots remain after controller");
        assertEquals(seedBefore, arena.services.rng().getSeed(),
                "sub_83E84 must not call Random_Number when CreateChild6_Simple fails");
    }

    private static final class KnuxArena {
        final Camera camera = new Camera(SonicConfigurationService.createStandalone());
        final TestObjectServices services = new TestObjectServices() {
            private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
            @Override public ObjectPlayerQuery playerQuery() { return players; }
        };
        final ObjectManager manager;
        final RewindRegistry rewind = new RewindRegistry();
        int frame;

        KnuxArena(int cameraX, int cameraY, int bossX, int bossY) {
            camera.setX((short) cameraX);
            camera.setY((short) cameraY);
            camera.setMinX((short) 0);
            camera.setMaxX((short) 0x6000);
            camera.setMinY((short) 0);
            camera.setMaxY((short) 0x1000);
            services.withCamera(camera)
                    .withGameState(new GameStateManager())
                    .withGameModule(new Sonic3kGameModule())
                    .withAudioManager(mock(AudioManager.class));
            manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                    null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.reset(camera.getX());
            manager.setRewindInPlaceRestoreEnabledForTest(false);
            var spawn = new ObjectSpawn(bossX, bossY, Sonic3kObjectIds.MGZ_END_BOSS_KNUX, 0, 0, false, 0);
            manager.createDynamicObjectAtSlot(() -> new MgzEndBossKnuxInstance(spawn), BOSS_SLOT);
            rewind.register(manager.rewindSnapshottable());
            rewind.register(services.rng());
            rewind.register(services.gameState());
            rewind.register(camera);
        }

        MgzEndBossKnuxInstance boss() {
            return manager.activeObjectsOfType(MgzEndBossKnuxInstance.class).getFirst();
        }

        Map<Integer, MgzEndBossRenderChild> partsByRole() {
            return manager.activeObjectsOfType(MgzEndBossRenderChild.class).stream()
                    .sorted(Comparator.comparingInt(MgzEndBossRenderChild::getSlotIndex))
                    .collect(Collectors.toMap(MgzEndBossRenderChild::role, part -> part));
        }

        void advanceToActive() {
            for (int i = 0; i < 140 && partsByRole().size() < 8; i++) {
                tick(1);
            }
            assertEquals(8, partsByRole().size(), "Knuckles boss spawns 8 render parts + slot 11 drill child");
            assertFalse(partsByRole().get(MgzEndBossRenderChild.ROLE_POD).isHighPriority());
            assertFalse(partsByRole().get(MgzEndBossRenderChild.ROLE_PILOT).isHighPriority());
            assertEquals(11, manager.activeObjectsOfType(MgzEndBossKnuxDrillChild.class).getFirst().getSlotIndex());
        }

        void advanceToSecondDropWithStationaryTrails() {
            advanceToActive();
            for (int i = 0; i < 500 && boss().getNativeRoutineForTesting() != 0x0C; i++) {
                tick(1);
            }
            assertEquals(0x0C, boss().getNativeRoutineForTesting(), "boss reached ROUTINE_SECOND_DROP");
        }

        void tick(int count) {
            for (int i = 0; i < count; i++) {
                manager.update(camera.getX(), null, List.of(), frame++, false);
            }
        }

        CompositeSnapshot capture() {
            return rewind.capture();
        }

        void restoreFresh(CompositeSnapshot saved) {
            manager.resetForSynchronousActTransition(camera.getX());
            rewind.restore(saved);
            manager.validateRewindReferenceClosure();
        }
    }

    private static final class Arena {
        final Camera camera = new Camera(SonicConfigurationService.createStandalone());
        final TestObjectServices services = new TestObjectServices() {
            private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
            @Override public ObjectPlayerQuery playerQuery() { return players; }
        };
        final ObjectManager manager;
        final RewindRegistry rewind = new RewindRegistry();
        final int bossX;
        final int bossY;
        int frame;

        Arena(int cameraX, int cameraY, int bossX, int bossY) {
            this.bossX = bossX;
            this.bossY = bossY;
            camera.setX((short) cameraX);
            camera.setY((short) cameraY);
            services.withCamera(camera)
                    .withGameState(new GameStateManager())
                    .withGameModule(new Sonic3kGameModule())
                    .withAudioManager(mock(AudioManager.class));
            manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                    null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.reset(camera.getX());
            manager.setRewindInPlaceRestoreEnabledForTest(false);
            var spawn = new ObjectSpawn(bossX, bossY, Sonic3kObjectIds.MGZ_END_BOSS, 0, 0, false, 0);
            manager.createDynamicObjectAtSlot(() -> new MgzEndBossInstance(spawn), BOSS_SLOT);
            rewind.register(manager.rewindSnapshottable());
            rewind.register(services.rng());
            rewind.register(services.gameState());
            rewind.register(camera);
            // First update spawns the 9 initial MgzEndBossRenderChild objects in slots 5..13.
            tick(1);
            assertEquals(9, partsByRole().size());
        }

        MgzEndBossInstance boss() {
            return manager.activeObjectsOfType(MgzEndBossInstance.class).getFirst();
        }

        Map<Integer, MgzEndBossRenderChild> partsByRole() {
            return manager.activeObjectsOfType(MgzEndBossRenderChild.class).stream()
                    .sorted(Comparator.comparingInt(MgzEndBossRenderChild::getSlotIndex))
                    .collect(Collectors.toMap(MgzEndBossRenderChild::role, part -> part));
        }

        void defeatAtActiveRoutine() {
            MgzEndBossInstance boss = boss();
            boss.getState().routine = ROUTINE_END_ACTIVE;
            boss.getState().x = bossX;
            boss.getState().y = bossY;
            boss.getState().hitCount = 1;
            boss.onPlayerAttack(null, null);
            tick(1);
        }

        void tick(int count) {
            for (int i = 0; i < count; i++) {
                manager.update(camera.getX(), null, List.of(), frame++, false);
            }
        }

        CompositeSnapshot capture() {
            return rewind.capture();
        }

        void restoreFresh(CompositeSnapshot saved) {
            manager.resetForSynchronousActTransition(camera.getX());
            rewind.restore(saved);
            manager.validateRewindReferenceClosure();
        }
    }
}
