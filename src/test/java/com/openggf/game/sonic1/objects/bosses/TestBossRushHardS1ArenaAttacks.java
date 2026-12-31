package com.openggf.game.sonic1.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1LavaBallObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1SeesawObjectInstance;
import com.openggf.game.sonic1.objects.TestPlayableSprite;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockStatic;

/** ROM-free encounter tests. The ship and its children execute in real object slots. */
class TestBossRushHardS1ArenaAttacks {
    private static final GameplayRunPolicy NORMAL = GameplayRunPolicy.isolatedAct();
    private static final GameplayRunPolicy HARD = NORMAL.withHardBosses();

    private enum Fight {
        GHZ(0x2960, 0x300, 0x2AC0, 10),
        MZ(0x1800, 0x210, 0x1960, 10),
        SYZ(0x2C00, 0x4CC, 0x2D40, 9),
        SLZ(0x2000, 0x210, 0x2160, 10);

        final int x, y, end, hits;

        Fight(int x, int y, int end, int hits) {
            this.x = x;
            this.y = y;
            this.end = end;
            this.hits = hits;
        }

        AbstractS1EggmanBossInstance ship() {
            return switch (this) {
                case GHZ -> new Sonic1GHZBossInstance(spawn(0x2A60, 0x280, Sonic1ObjectIds.GHZ_BOSS));
                case MZ -> new Sonic1MZBossInstance(spawn(0x19F0, 0x22C, Sonic1ObjectIds.MZ_BOSS));
                case SYZ -> new Sonic1SYZBossInstance(spawn(0x2DB0, 0x4DA, Sonic1ObjectIds.SYZ_BOSS));
                case SLZ -> new Sonic1SLZBossInstance(spawn(0x2188, 0x228, Sonic1ObjectIds.SLZ_BOSS));
            };
        }
    }

    private static ObjectSpawn spawn(int x, int y, int id) {
        return new ObjectSpawn(x, y, id, 0, 0, false, 0);
    }

    private static final class Arena {
        final Camera camera = new Camera(SonicConfigurationService.createStandalone());
        final TestPlayableSprite sonic = new TestPlayableSprite();
        final List<Integer> sounds = new ArrayList<>();
        final AbstractS1EggmanBossInstance ship;
        final ObjectManager objects;
        final TestObjectServices services;
        int steps;

        Arena(Fight fight, GameplayRunPolicy policy) {
            // Focusing a runner also centres the camera on them. Set the arena bounds afterwards
            // so native culling sees the seesaws and falling projectiles in the locked room.
            camera.setFocusedSprite(sonic);
            camera.setX((short) fight.x);
            camera.setY((short) fight.y);
            camera.setMaxX((short) fight.x);
            camera.copyLivePositionToScreenEventWords();
            services = new TestObjectServices() {
                @Override public void playSfx(int id) { sounds.add(id); }
                @Override public RomByteReader romReader() { return null; }
            }.withCamera(camera).withRunPolicy(policy).withGameState(new GameStateManager())
                    .withRng(new GameRng(GameRng.Flavour.S1_S2)).withIsolatedObjectManager();
            objects = services.objectManager();
            objects.reset(fight.x);
            if (fight == Fight.SYZ) {
                for (int i = 0; i < 10; i++) objects.addDynamicObject(new Sonic1BossBlockInstance(i));
            } else if (fight == Fight.SLZ) {
                for (int x : new int[]{0x2038, 0x20A0, 0x2108}) {
                    objects.addDynamicObject(new Sonic1SeesawObjectInstance(
                            new ObjectSpawn(x, 0x2D8, Sonic1ObjectIds.SEESAW, 0xFF, 0, false, 0)));
                }
            }
            ship = fight.ship();
            objects.addDynamicObject(ship);
            services.gameState().setCurrentBossId(ship.getSpawn().objectId());
        }

        void tick() {
            objects.update(camera.getX(), sonic, List.of(), ++steps, false);
            objects.refreshPostCameraRenderState();
        }

        void advance(int count) {
            for (int i = 0; i < count; i++) tick();
        }

        void until(BooleanSupplier done, int limit) {
            for (int i = 0; i < limit && !done.getAsBoolean(); i++) tick();
            assertTrue(done.getAsBoolean(), () -> ship.getName() + " did not reach the expected state after "
                    + steps + " updates, routine " + ship.getState().routineSecondary);
        }

        void damageToOne() {
            int hits = ship.hitsRemaining();
            for (int i = 1; i < hits; i++) {
                until(ship::acceptsPlayerAttack, 40);
                ship.onPlayerAttack(sonic, null);
                assertEquals(hits - i, ship.hitsRemaining());
            }
        }

        int cues(Sonic1Sfx sound) {
            return Collections.frequency(sounds, sound.id);
        }

        List<Sonic1SLZBossSpikeball> bombs() {
            return objects.activeObjectsOfType(Sonic1SLZBossSpikeball.class).stream()
                    .filter(ball -> !ball.isDestroyed() && !ball.isFragment()).toList();
        }

        List<Sonic1BossFireInstance> fire() {
            return objects.activeObjectsOfType(Sonic1BossFireInstance.class).stream()
                    .filter(flame -> !flame.isDestroyed()).toList();
        }
    }

    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @ParameterizedTest
    @EnumSource(Fight.class)
    void extraHitsAreIsolatedAndPreserveRecoveryDefeatAndCameraRelease(Fight fight) {
        for (var policy : List.of(NORMAL, HARD)) {
            var arena = new Arena(fight, policy);
            arena.camera.setFrozen(true);
            var ship = arena.ship;
            int total = policy.hardBosses() ? fight.hits : 8;
            int recovery = fight == Fight.MZ ? 40 : 32;
            assertFalse(ship.acceptsPlayerAttack());
            arena.tick();
            assertEquals(total, ship.hitsRemaining());
            for (int left = total - 1; left >= 0; left--) {
                assertTrue(ship.acceptsPlayerAttack());
                ship.onPlayerAttack(arena.sonic, null);
                ship.setServices(arena.services);
                assertFalse(ship.acceptsPlayerAttack());
                if (ship instanceof Sonic1SLZBossInstance slz) slz.onSpikeballHit();
                else ship.onPlayerAttack(arena.sonic, null);
                assertEquals(left, ship.hitsRemaining(), "rebind or second contact changed HP");
                assertEquals(left == 0, arena.services.gameState().isBossDefeatConfirmedThisStep());
                if (left != 0) {
                    arena.advance(recovery - 1);
                    assertFalse(ship.acceptsPlayerAttack());
                    arena.tick();
                }
            }
            assertTrue(ship.isDefeated());
            assertEquals(fight.x, arena.camera.getMaxX());
            arena.until(ship::isDestroyed, 600);
            assertEquals(fight.end, arena.camera.getMaxX());
            assertFalse(arena.camera.getFrozen());
        }
    }

    @Test
    void greenHillReversesOnceAtTheExtendedChainsApexAndReturnsToHoverHeight() {
        var normal = new Arena(Fight.GHZ, NORMAL);
        normal.until(() -> normal.ship.getState().routineSecondary == 6, 450);
        assertEquals(-0x40, normal.ship.getState().xVel);
        var arena = new Arena(Fight.GHZ, HARD);
        var ship = arena.ship;
        arena.damageToOne();
        arena.until(() -> ship.getState().routineSecondary == 6, 180);
        assertEquals(normal.steps, arena.steps, "chain extension still has its full warning");
        assertEquals(-0x46, ship.getState().xVel);
        var ball = arena.objects.activeObjectsOfType(GHZBossWreckingBall.NativeComponent.class).stream()
                .filter(part -> part.getCollisionFlags() == 0x81).findFirst().orElseThrow();
        int height = ship.getState().yFixed;
        arena.until(() -> arena.cues(Sonic1Sfx.CHAIN_RISE) == 1, 80);
        int reach = ball.getX() - ship.getX();
        assertTrue(Math.abs(reach) >= 94);
        assertEquals(0, ship.getState().xVel);
        arena.advance(15);
        assertEquals(reach, ball.getX() - ship.getX());
        arena.advance(12);
        assertEquals(0x11A, ship.getState().xVel);
        assertEquals(height + (12 << 16), ship.getState().yFixed);
        assertTrue(ship.acceptsPlayerAttack());
        arena.advance(280);
        assertEquals(height, ship.getState().yFixed);
        assertEquals(1, arena.cues(Sonic1Sfx.CHAIN_RISE));
        ship.onPlayerAttack(arena.sonic, null);
        arena.tick();
        assertEquals(0, ball.getCollisionFlags());
    }

    @Test
    void marbleCrossesFasterButCoolsTheWholePreviousWaveBeforeTheLateDrop() {
        var normal = new Arena(Fight.MZ, NORMAL);
        normal.until(() -> normal.ship.getState().xVel < -0x100, 300);
        assertEquals(-0x200, normal.ship.getState().xVel);
        var arena = new Arena(Fight.MZ, HARD);
        var ship = arena.ship;
        // A continuous floor keeps both travelling fire and its trail alive
        // until the next crossing, even in the absence of ROM terrain.
        try (var floor = mockStatic(ObjectTerrainUtils.class)) {
            floor.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-1, (byte) 0, 0));
            arena.until(() -> ship.getState().xVel < -0x100, 300);
            assertEquals(-0x233, ship.getState().xVel);
            arena.advance(58);
            assertTrue(arena.objects.activeObjectsOfType(Sonic1LavaBallObjectInstance.class).isEmpty());
            arena.tick();
            assertEquals(1, arena.objects.activeObjectsOfType(Sonic1LavaBallObjectInstance.class).size());
            arena.until(() -> !arena.fire().isEmpty(), 80);
            assertEquals(0x1830, arena.fire().getFirst().getX());
            arena.until(() -> ship.getX() == 0x1910 && ship.getState().yVel < 0, 230);
            var previous = arena.fire();
            assertTrue(previous.stream().filter(fire -> fire.getCollisionFlags() != 0).count() > 1);
            arena.until(() -> ship.getState().yVel == 0, 24);
            assertTrue(previous.stream().allMatch(fire -> fire.getCollisionFlags() == 0));
            arena.advance(17);
            assertTrue(arena.fire().isEmpty());
            arena.tick();
            assertEquals(0x1910, arena.fire().getFirst().getX());
        }
    }

    @Test
    void marbleFeignsOnceWithoutDamageThenGivesTheRealDropItsFullWarning() {
        var arena = new Arena(Fight.MZ, HARD);
        arena.damageToOne();
        arena.until(() -> arena.cues(Sonic1Sfx.WARNING) == 1, 320);
        var decoy = arena.fire().getFirst();
        for (int i = 0; i < 31; i++) {
            assertEquals(0, decoy.getCollisionFlags());
            arena.tick();
        }
        assertTrue(decoy.isDestroyed());
        assertTrue(arena.fire().isEmpty());
        arena.tick();
        var real = arena.fire().getFirst();
        assertNotSame(decoy, real);
        assertEquals(decoy.getX(), real.getX());
        arena.advance(29);
        assertEquals(0, real.getCollisionFlags());
        arena.advance(2);
        assertEquals(0x8B, real.getCollisionFlags());
        arena.advance(240);
        assertEquals(1, arena.cues(Sonic1Sfx.WARNING));
    }

    @Test
    void springYardLocksEarlierButKeepsTheExitAndAlternatingFootholds() {
        var normal = new Arena(Fight.SYZ, NORMAL);
        var hard = new Arena(Fight.SYZ, HARD);
        for (var arena : List.of(normal, hard)) {
            arena.sonic.setCentreX((short) 0x2D28);
            arena.until(() -> arena.ship.getState().routineSecondary == 4, 160);
            assertEquals(0x2D30, arena.ship.getX());
        }
        assertTrue(hard.steps < normal.steps);
        var floor = hard.objects.activeObjectsOfType(Sonic1BossBlockInstance.class);
        var normalExit = normal.objects.activeObjectsOfType(Sonic1BossBlockInstance.class).get(9);
        normal.until(normalExit::isGrabbed, 120);
        hard.until(() -> hard.ship.getY() == 0x556 && hard.ship.getState().yVel == 0, 120);
        assertTrue(floor.get(9).isSolidFor(hard.sonic));
        hard.sonic.setCentreX((short) 0x2C90);
        hard.until(floor.get(4)::isGrabbed, 600);
        assertFalse(floor.get(4).isSolidFor(hard.sonic));
        hard.until(floor.get(4)::isDestroyed, 140);
        for (int i = 1; i < 10; i += 2) {
            assertFalse(floor.get(i).isDestroyed());
            assertTrue(floor.get(i).isSolidFor(hard.sonic));
        }
    }

    @Test
    void springYardExtendsAtTheDecoyThenCommitsToOneNeighbourDespiteALateDodge() {
        var arena = new Arena(Fight.SYZ, HARD);
        var ship = arena.ship;
        arena.damageToOne();
        arena.sonic.setCentreX((short) 0x2C50);
        arena.until(() -> arena.cues(Sonic1Sfx.WARNING) == 1, 250);
        var spike = arena.objects.activeObjectsOfType(SYZBossSpike.class).getFirst();
        var floor = arena.objects.activeObjectsOfType(Sonic1BossBlockInstance.class);
        assertEquals(0x2C70, ship.getX());
        int height = ship.getY();
        arena.sonic.setCentreX((short) 0x2D10);
        arena.advance(12);
        assertTrue(spike.getY() > height + 16);
        arena.until(() -> arena.cues(Sonic1Sfx.SPIKES_MOVE) == 1, 24);
        assertEquals(0x2C50, ship.getX());
        assertEquals(height, ship.getY());
        assertTrue(spike.getY() <= height + 4);
        arena.advance(16);
        assertEquals(height, ship.getY());
        assertTrue(spike.getY() > height + 24);
        arena.until(floor.get(2)::isGrabbed, 100);
        assertTrue(floor.get(3).isSolidFor(arena.sonic));
        assertTrue(floor.get(8).isSolidFor(arena.sonic));
        ship.onPlayerAttack(arena.sonic, null);
        arena.advance(3);
        assertTrue(ship.isDefeated());
        assertTrue(floor.get(2).isDestroyed());
        assertEquals(0, spike.getCollisionFlags());
    }

    @Test
    void starLightStillReturnsARealBombFromTheOppositeEndOfTheSeesaw() {
        var arena = new Arena(Fight.SLZ, HARD);
        var ship = arena.ship;
        arena.until(() -> ship.getState().xVel < -0x100, 150);
        assertEquals(-0x233, ship.getState().xVel);
        arena.until(() -> !arena.bombs().isEmpty(), 60);
        var ball = arena.bombs().getFirst();
        var seesaw = ball.getTargetSeesaw();
        assertEquals(seesaw.getX() - 40, ball.getX());
        arena.until(() -> seesaw.getTargetFrame() == 2, 45);
        standOn(arena, seesaw, seesaw.getX() + 40);
        arena.until(() -> ship.hitsRemaining() == 9, 32);
        assertEquals(0, ball.getCollisionFlags());
        ship.onPlayerAttack(arena.sonic, null);
        assertEquals(9, ship.hitsRemaining(), "a reflected hit and a jump share recovery");
    }

    @Test
    void starLightAlternatesPausesAndReservesAFreeSeesawEvenAcrossExplosions() {
        var normal = new Arena(Fight.SLZ, NORMAL);
        normal.until(() -> normal.ship.getState().routineSecondary == 4, 200);
        assertEquals(-0x200, normal.ship.getState().xVel);
        normal.advance(39);
        assertEquals(4, normal.ship.getState().routineSecondary);
        normal.tick();
        assertEquals(2, normal.ship.getState().routineSecondary);
        var arena = new Arena(Fight.SLZ, HARD);
        for (int duration : new int[]{40, 52}) {
            arena.until(() -> arena.ship.getState().routineSecondary == 4, 200);
            int x = arena.ship.getX();
            arena.advance(duration - 1);
            assertEquals(x, arena.ship.getX());
            arena.tick();
            assertNotEquals(x, arena.ship.getX());
        }
        assertEquals(2, arena.bombs().size());
        for (int i = 0; i < 750; i++) {
            arena.tick();
            var balls = arena.bombs();
            assertTrue(balls.size() <= 2);
            if (balls.size() == 2) assertNotSame(balls.getFirst().getTargetSeesaw(), balls.getLast().getTargetSeesaw());
        }
        assertTrue(arena.cues(Sonic1Sfx.BOSS_EXPLOSION) > 0);
    }

    @Test
    void starLightMarksTwoDifferentTargetsOnceAndAbortsIfThePlayerLandsDuringTheCue() {
        var arena = new Arena(Fight.SLZ, HARD);
        arena.damageToOne();
        arena.until(() -> arena.cues(Sonic1Sfx.WARNING) == 1, 650);
        int blockedX = arena.ship.getX();
        var occupied = arena.objects.activeObjectsOfType(Sonic1SeesawObjectInstance.class).stream()
                .filter(seesaw -> Math.abs(seesaw.getX() - blockedX) == 40).findFirst().orElseThrow();
        standOn(arena, occupied, blockedX);
        arena.advance(17);
        assertTrue(arena.bombs().stream().noneMatch(ball -> ball.getTargetSeesaw() == occupied));
        occupied.clearPlayerStanding();
        var first = markedBomb(arena, 2);
        var second = markedBomb(arena, 3);
        assertNotSame(first, second);
        arena.advance(750);
        assertEquals(3, arena.cues(Sonic1Sfx.WARNING), "the cancelled mark was retried, the pair was not");
        ((Sonic1SLZBossInstance) arena.ship).onSpikeballHit();
        assertTrue(arena.ship.isDefeated());
    }

    private static Sonic1SeesawObjectInstance markedBomb(Arena arena, int cue) {
        arena.until(() -> arena.cues(Sonic1Sfx.WARNING) == cue, 650);
        int x = arena.ship.getX();
        int y = arena.ship.getY();
        arena.advance(8);
        assertEquals(y + 8, arena.ship.getY());
        arena.advance(8);
        assertEquals(y, arena.ship.getY());
        assertTrue(arena.bombs().stream().noneMatch(ball -> ball.getX() == x));
        arena.tick();
        return arena.bombs().stream().filter(ball -> ball.getX() == x)
                .findFirst().orElseThrow().getTargetSeesaw();
    }

    private static void standOn(Arena arena, Sonic1SeesawObjectInstance seesaw, int x) {
        arena.sonic.setCentreX((short) x);
        arena.sonic.setAir(false);
        seesaw.onSolidContact(arena.sonic, new SolidContact(true, false, false, true, false), arena.steps);
        assertTrue(seesaw.isPlayerStanding());
    }
}
