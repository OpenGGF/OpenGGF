package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.objects.bosses.SszGhzBossObjectInstance;
import com.openggf.game.sonic3k.objects.bosses.SszMtzBossLaserChild;
import com.openggf.game.sonic3k.objects.bosses.SszMtzBossObjectInstance;
import com.openggf.game.sonic3k.objects.bosses.SszMtzBossOrbChild;
import com.openggf.game.sonic3k.runtime.DdzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.DezFinalBossZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.DezFinalCamera;
import com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** Real slot graphs and damage callbacks, with no forced final hit. */
class TestBossRushHardS3kFinale {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final List<Integer> sounds = new ArrayList<>();
    private final TestObjectServices services = new TestObjectServices() {
        private final LevelState timer = new LevelGamestate();
        @Override public LevelState levelGamestate() { return timer; }
        @Override public void playSfx(int soundId) { sounds.add(soundId); }
    };
    private ObjectManager objects;
    private int clock;

    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private void setup(boolean hard, int x, int y) {
        camera.setX((short) x);
        camera.setY((short) y);
        var policy = GameplayRunPolicy.isolatedAct();
        services.withRunPolicy(hard ? policy.withHardBosses() : policy)
                .withGameModule(new Sonic3kGameModule()).withGameState(new GameStateManager())
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withSpriteManager(new SpriteManager(SonicConfigurationService.createStandalone()))
                .withCamera(camera).withKosinskiModuleQueue(null);
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        objects.reset(camera.getX());
    }

    private void step(int frames) {
        for (int i = 0; i < frames; i++) objects.update(camera.getX(), null, List.of(), ++clock, false);
    }

    private void until(BooleanSupplier condition, int limit, String message) {
        for (int i = 0; i < limit && !condition.getAsBoolean(); i++) step(1);
        assertTrue(condition.getAsBoolean(), message);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void greenHillReplicasBallCompletesTheShortSwingAndLongReturnBeforeAnotherHit(boolean hard) {
        services.zoneRuntimeRegistry().install(new SszZoneRuntimeState(0, PlayerCharacter.SONIC_ALONE));
        setup(hard, 0x160, 0x300);
        var boss = objects.createDynamicObjectAtSlot(() -> new SszGhzBossObjectInstance(
                new ObjectSpawn(0x270, 0x2C0, 0, 0, 0, false, 0)), 6);
        until(() -> boss.routineForTest() == 8, 512, "the ball releases the ship");
        assertEquals(hard ? 28 : 31, boss.waitTimerForTest());
        assertEquals(6, boss.chainForTest().size());
        assertEquals(0x8F, boss.chainForTest().getLast().getCollisionFlags());
        var link = boss.chainForTest().getFirst();
        int total = hard ? 10 : 8;
        for (int hits = total; hits > 1; hits--) {
            assertEquals(hits, boss.hitsRemainingForTest());
            boss.onPlayerAttack(null, null);
            step(31);
            boss.onPlayerAttack(null, null);
            assertEquals(hits - 1, boss.hitsRemainingForTest(), "no second contact during the flash");
            step(1);
        }
        var turns = new ArrayList<Integer>();
        for (int i = 0; i < 580 && turns.size() < 4; i++) {
            int direction = link.stepForTest();
            int angle = (byte) link.angleForTest();
            step(1);
            if (link.stepForTest() != direction) turns.add(Math.abs(angle));
        }
        assertEquals(4, turns.size(), "the chain must not stall on a shortened return");
        if (hard) {
            assertTrue(turns.contains(0x28), turns.toString());
            assertTrue(turns.contains(0x40) || turns.contains(0x41), turns.toString());
            assertEquals(1, Collections.frequency(sounds, Sonic3kSfx.BOSS_ROTATE.id));
        } else {
            assertTrue(turns.stream().allMatch(angle -> angle == 0x40 || angle == 0x41));
        }
        boss.onPlayerAttack(null, null);
        assertTrue(boss.isEscapingForTest());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void metropolisUsesAllSevenOrbsAndTheExtraHitCannotStrandTheLaserApproach(boolean hard) {
        services.zoneRuntimeRegistry().install(new SszZoneRuntimeState(0, PlayerCharacter.SONIC_ALONE));
        setup(hard, 0x1660, 0x380);
        var boss = objects.createDynamicObjectAtSlot(() -> new SszMtzBossObjectInstance(
                new ObjectSpawn(0x1700, 0x300, 0, 0, 0, false, 0)), 6);
        until(() -> boss.phaseForTest() == SszMtzBossObjectInstance.STATE_PATROL, 400, "initial descent");
        assertEquals(7, boss.orbsForTest().size());
        for (int remaining = 6; remaining >= 0; remaining--) {
            boss.onPlayerAttack(null, null);
            step(32);
            // A launched orb retains the orbit collision mask for 60 ticks.
            var orbs = boss.orbsForTest();
            assertEquals(remaining, orbs.stream().filter(orb ->
                    orb.routineForTest() == SszMtzBossOrbChild.ROUTINE_ORBITING).count());
            assertEquals(7 - remaining, orbs.stream().filter(orb ->
                    orb.routineForTest() == SszMtzBossOrbChild.ROUTINE_LAUNCHED
                            || orb.routineForTest() == SszMtzBossOrbChild.ROUTINE_BOUNCING).count());
        }
        assertEquals(hard ? 2 : 1, boss.hitsRemainingForTest());
        step(36);
        assertEquals(SszMtzBossObjectInstance.STATE_HIT_RISE, boss.phaseForTest());
        for (var orb : boss.orbsForTest()) {
            assertTrue(orb.getCollisionFlags() == SszMtzBossOrbChild.COLLISION_LAUNCHED
                    || orb.getCollisionFlags() == SszMtzBossOrbChild.COLLISION_BOUNCING);
            orb.orCollisionProperty(3);
        }
        until(() -> boss.phaseForTest() == SszMtzBossObjectInstance.STATE_LASER, 10, "orb clearance");
        assertTrue(boss.orbsForTest().isEmpty());
        assertTrue(objects.activeObjectsOfType(SszMtzBossOrbChild.class).isEmpty());
        if (hard) boss.onPlayerAttack(null, null);
        boolean facing = boss.isRenderFlippedForTest();
        until(() -> boss.isRenderFlippedForTest() != facing, 180, "the ship turns at the dive gate");
        step(hard ? 23 : 29);
        assertTrue(objects.activeObjectsOfType(SszMtzBossLaserChild.class).isEmpty());
        step(1);
        var firstPair = objects.activeObjectsOfType(SszMtzBossLaserChild.class);
        assertEquals(2, firstPair.size());
        step(SszMtzBossObjectInstance.LASER_RECOIL_FRAMES + (hard ? 23 : 29));
        assertTrue(firstPair.containsAll(objects.activeObjectsOfType(SszMtzBossLaserChild.class)));
        step(1);
        assertEquals(2, objects.activeObjectsOfType(SszMtzBossLaserChild.class).stream()
                .filter(laser -> !firstPair.contains(laser)).count(), "second pair after recoil");
        // The four-pixel hover is part of the drawn position. Count how long
        // the actual target stops moving at the foot of the dive.
        int low = SszMtzBossObjectInstance.DESCENT_FLOOR_Y - 4;
        until(() -> boss.getY() >= low, 150, "the first dive reaches the low opening");
        int still = 0, longest = 0;
        for (int i = 0; i < 50 && boss.getY() >= low; i++) {
            int previous = boss.getY();
            step(1);
            still = previous == boss.getY() ? still + 1 : 0;
            longest = Math.max(longest, still);
        }
        if (hard) {
            assertEquals(24, longest, "stationary ticks during the opening");
        } else {
            // On the immediate turn, the subpixel step and hover can round
            // to the same Y in two adjacent pictures.
            assertTrue(longest <= 1, "Normal turns without pausing at the bottom");
        }
        assertTrue(boss.getY() < low, "rise after the opening");
        assertFalse(boss.isDefeated());
        boss.onPlayerAttack(null, null);
        assertTrue(boss.isEscapingForTest());
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void eyeReleasesExactlyEightOrbitersThenSweepsAboveBothPlatforms(boolean hard) {
        services.zoneRuntimeRegistry().install(new S3kDezZoneRuntimeState(0, PlayerCharacter.SONIC_ALONE));
        setup(hard, 0x3680, 0x28C);
        var boss = objects.createDynamicObjectAtSlot(() -> new DezMinibossInstance(
                new ObjectSpawn(0x3740, 0x2E0, 0xA6, 0, 0, false, 0)), 6);
        step(2);
        var eye = objects.activeObjectsOfType(DezMinibossEye.class).getFirst();
        int hits = hard ? 9 : 8;
        assertEquals(hits * 2, boss.hitsRemaining());
        until(eye::publishesTouchResponseListEntryThisFrame, 180, "eye opens after the camera lock");
        for (int i = 1; i <= hits; i++) {
            assertEquals(0x17, eye.getCollisionFlags());
            eye.onPlayerAttack(null, null);
            eye.onPlayerAttack(null, null);
            step(32);
            assertEquals(hits * 2 - i, boss.hitsRemaining());
            assertEquals(Math.min(8, hits - i), objects.activeObjectsOfType(DezMinibossOrb.class).stream()
                    .filter(orb -> orb.parentForTest() == boss).count(), "one actual orb per release");
        }
        assertFalse(eye.publishesTouchResponseListEntryThisFrame());
        assertEquals(0, boss.control & 2, "no orphaned launch bit at the phase boundary");
        eye.onPlayerAttack(null, null);
        until(eye::publishesTouchResponseListEntryThisFrame, 320, "eye reopens above the arm pair");
        assertEquals(2, objects.activeObjectsOfType(DezMinibossArm.class).size());
        assertEquals(hits, boss.hitsRemaining());
        for (int i = hits - 1; i > 0; i--) {
            eye.onPlayerAttack(null, null);
            step(32);
            assertEquals(i, boss.hitsRemaining());
        }
        until(() -> boss.routineForTest() == 6 && boss.yVelocity == -0x200, 1_200, "cleared beam");
        assertEquals(hard ? 0x180 : 0, Math.abs(boss.xVelocity));
        until(() -> boss.routineForTest() == 10, 100, "arm pair releases the descent");
        assertEquals(0, boss.xVelocity);
        assertEquals(hard ? 0x11A : 0x100, boss.yVelocity);
        until(() -> boss.routineForTest() == 0, 100, "returns to the low lane");
        eye.onPlayerAttack(null, null);
        step(2);
        assertTrue(boss.playingDefeat());
        assertEquals(0, boss.hitsRemaining());
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyMatchingReturnedRobotsCountAndMissingTheEighthStillAllowsAnother(boolean hard) {
        services.zoneRuntimeRegistry().install(new S3kDezZoneRuntimeState(1, PlayerCharacter.TAILS_ALONE));
        setup(hard, 0x3400, 0x288);
        var boss = objects.createDynamicObjectAtSlot(() -> new DezEndBossInstance(
                new ObjectSpawn(0x3500, 0x200, 0, 0, 0, false, 0)), 6);
        assertFalse(TouchResponseAttackable.class.isInstance(boss));
        // Drive the return latch in the release owner's slot. Terrain and
        // gravity switches are outside this isolated patrol test.
        for (int i = 0; i < 400 && boss.routineForTest() != 4; i++) boss.update(++clock, null);
        assertEquals(hard ? 161 : 179, boss.timerForTest());
        for (int i = 0; i < 8; i++) {
            for (int n = 0; n < 400 && boss.enemyCountForTest() == 0; n++) boss.update(++clock, null);
            assertEquals(1, boss.enemyCountForTest());
            int x = boss.getX(), y = boss.getY();
            assertEquals(DezEndBossDamageState.Contact.NONE, boss.enemyContact(x + 0x29, y, false, -0x400));
            if (i == 7) {
                assertEquals(DezEndBossDamageState.Contact.CONSUME, boss.enemyContact(x, y, false, 0x400));
                boss.enemyRetired();
                for (int n = 0; n < 180 && boss.routineForTest() != 4; n++) boss.update(++clock, null);
                assertEquals(hard ? 95 : 179, boss.timerForTest());
                assertEquals(1, boss.healthForTest());
                for (int n = 0; n < 200 && boss.enemyCountForTest() == 0; n++) boss.update(++clock, null);
                assertEquals(1, boss.enemyCountForTest());
            }
            boolean flipped = (i & 1) != 0;
            assertEquals(DezEndBossDamageState.Contact.HIT, boss.enemyContact(
                    boss.getX(), boss.getY(), flipped, flipped ? 0x400 : -0x400));
            boss.enemyRetired();
            boss.update(++clock, null);
            assertEquals(7 - i, boss.healthForTest());
            assertEquals(DezEndBossDamageState.Contact.NONE,
                    boss.enemyContact(boss.getX(), boss.getY(), false, -0x400));
        }
        assertTrue(boss.playingDefeat());
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void giantKeepsSixThreeHitFingersThenFeintsOnceWithoutClosingTheJaw(boolean hard) {
        var zone = new DezFinalBossZoneRuntimeState(PlayerCharacter.SONIC_ALONE);
        services.zoneRuntimeRegistry().install(zone);
        setup(hard, 0x3C0, 0x20);
        // The controller stays stationary so the hand, button, mouth, beam
        // and core can run their own real slot order for several openings.
        var root = new DezFinalBossController();
        objects.createDynamicObjectAtSlot(() -> new DezFinalHand(root, 0), 6);
        objects.createDynamicObjectAtSlot(() -> new DezFinalHand(root, 2), 7);
        step(2);
        var fingers = objects.activeObjectsOfType(DezFinalHand.Finger.class);
        assertEquals(6, fingers.size());
        for (int remaining = 2; remaining >= 0; remaining--) {
            for (int i = 0; i < 200 && fingers.getFirst().getCollisionFlags() == 0; i++) {
                root.handControl(2);
                step(1);
            }
            for (var finger : fingers) {
                assertEquals(0x1A, finger.getCollisionFlags());
                finger.onPlayerAttack(null, null);
                finger.onPlayerAttack(null, null);
                assertEquals(remaining, finger.getCollisionProperty());
            }
            step(1);
        }
        step(40);
        assertTrue(objects.activeObjectsOfType(DezFinalHand.class).isEmpty());
        var core = objects.createDynamicObjectAtSlot(() -> new DezFinalCore(root), 6);
        var button = objects.createDynamicObjectAtSlot(() -> new DezFinalMouth.Button(root), 7);
        step(1);
        core.onPlayerAttack(null, null);
        assertEquals(hard ? 10 : 8, core.getCollisionProperty(), "closed jaw ignores attacks");
        int beams = 0;
        while (core.getCollisionProperty() > 1 && beams < 4) {
            until(() -> button.getCollisionFlags() != 0, 10, "button reset");
            button.onPlayerAttack(null, null);
            until(() -> core.getCollisionFlags() != 0, 24, "the mouth opens");
            for (int hit = 0; hit < 3 && core.getCollisionProperty() > 1; hit++) {
                int before = core.getCollisionProperty();
                core.onPlayerAttack(null, null);
                core.onPlayerAttack(null, null);
                step(32);
                assertEquals(before - 1, core.getCollisionProperty());
                assertNotEquals(0, core.getCollisionFlags());
            }
            until(() -> zone.mouthStatus() == 0, 650, "the real beam releases the jaw");
            beams++;
        }
        assertEquals(1, core.getCollisionProperty());
        assertEquals(beams, Collections.frequency(sounds, Sonic3kSfx.MISSILE_EXPLODE.id));
        assertEquals(beams + (hard ? 1 : 0), Collections.frequency(sounds, Sonic3kSfx.CHARGING.id));
        until(() -> button.getCollisionFlags() != 0, 10, "one more opening");
        button.onPlayerAttack(null, null);
        until(() -> core.getCollisionFlags() != 0, 24, "the core remains reachable after the feint");
        core.onPlayerAttack(null, null);
        step(1);
        assertEquals(0x80, root.status & 0x80);
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void chaseReturnsAfterEveryBoostAndLeavesAMissedLowPassRecoverable(boolean hard) {
        var zone = new DezFinalBossZoneRuntimeState(PlayerCharacter.TAILS_ALONE);
        services.zoneRuntimeRegistry().install(zone);
        setup(hard, 0, 0x20);
        var ship = objects.createDynamicObjectAtSlot(DezFinalEscapeShip::new, 6);
        for (int i = 0; i < 512 && (ship.control & 0x80) == 0; i++) ship.update(++clock, null);
        assertEquals(hard ? 0x540 : 0x500, ship.xVelocity);
        for (int hits = 7; hits > 0; hits--) {
            ship.onPlayerAttack(null, null);
            for (int i = 0; i < 32; i++) ship.update(++clock, null);
            assertEquals(hits, ship.getCollisionProperty());
            assertEquals(hard ? 0x866 : 0x800, ship.xVelocity);
            ship.update(++clock, null);
            assertTrue(ship.getX() > DezFinalCamera.nativeX(camera) + 0x100);
            for (int i = 0; i < 240 && ship.getX() > DezFinalCamera.nativeX(camera) + 0x100; i++) {
                ship.update(++clock, null);
            }
            assertTrue(ship.getX() <= DezFinalCamera.nativeX(camera) + 0x100);
            assertEquals(0x40000, zone.escapeCameraSpeed(), "the runway retains its native speed cap");
        }
        for (int i = 0; i < 120; i++) ship.update(++clock, null);
        assertEquals(hard ? 1 : 0, Collections.frequency(sounds, Sonic3kSfx.BOSS_ZOOM.id));
        assertTrue(ship.getY() < 0xD0);
        ship.onPlayerAttack(null, null);
        ship.update(++clock, null);
        assertTrue(ship.playingDefeat());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void doomsdayOnlyShortensTheRideOnTheLauncher(boolean hard) {
        services.zoneRuntimeRegistry().install(new DdzZoneRuntimeState(0, PlayerCharacter.SONIC_ALONE));
        setup(hard, 0x5100, 0);
        var boss = objects.createDynamicObjectAtSlot(() -> new DdzEndBossObjectInstance(
                new ObjectSpawn(0x5120, 0xA0, 0, 0, 0, false, 0)), 6);
        var launcher = objects.createDynamicObjectAtSlot(() -> new DdzEndBossLauncherObjectInstance(boss), 7);
        launcher.update(++clock, null);
        for (int i = 0; i < 3; i++) {
            int index = i;
            int x = launcher.launcherX();
            var missile = objects.createDynamicObject(() ->
                    new DdzMissileObjectInstance(x, launcher.launcherY(), index, launcher));
            missile.update(++clock, null);
            for (int t = 0; t <= i * (hard ? 14 : 16); t++) {
                missile.update(++clock, null);
                assertEquals(x, missile.getX());
            }
            missile.update(++clock, null);
            assertEquals(x + 2, missile.getX(), "same two-pixel drift on every release");
        }
    }
}
