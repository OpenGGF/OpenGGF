package com.openggf.game.sonic1.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1GargoyleObjectInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise the encounter owners and their live children without a ROM or a rendered level. */
class TestBossRushHardS1ChaseAndFinalZone {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final GameStateManager game = new GameStateManager();
    private final TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
    private final TestObjectServices services = new TestObjectServices() {
        @Override public RomByteReader romReader() { return null; }
        @Override public void playSfx(int id) {
            if (id == Sonic1Sfx.WARNING.id) warnings++;
        }
    };
    private ObjectManager objects;
    private int warnings;
    private int tick;

    private void start(boolean hard, int bossId) {
        sonic.setGameRulesForTest(GameRules.SONIC_1);
        sonic.setWidth(20);
        sonic.setHeight(38);
        camera.setFocusedSprite(sonic);
        var policy = GameplayRunPolicy.isolatedAct();
        services.withRunPolicy(hard ? policy.withHardBosses() : policy)
                .withCamera(camera).withGameState(game).withRng(new GameRng(GameRng.Flavour.S1_S2))
                .withIsolatedObjectManager();
        objects = services.objectManager();
        objects.reset(camera.getX());
        game.setCurrentBossId(bossId);
    }

    @AfterEach
    void clearCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private void stand(int x, int y) {
        sonic.setCentreX((short) x);
        sonic.setCentreY((short) y);
    }

    private Sonic1LZBossInstance climb(boolean hard) {
        start(hard, Sonic1ObjectIds.LZ_BOSS);
        var ship = new Sonic1LZBossInstance(new ObjectSpawn(0x1E10, 0x5C0, Sonic1ObjectIds.LZ_BOSS, 0, 0, false, 0));
        objects.addDynamicObject(ship);
        stand(0x1DA0, 0x5EC);
        for (int i = 0; i < 100; i++) ship.update(++tick, sonic);
        assertEquals(hard ? 0x522 : 0x52A, ship.getY());
        return ship;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void earlyLabyrinthKillNeedsEveryHitAndPreservesFlash(boolean hard) {
        var ship = climb(hard);
        for (int hp = hard ? 9 : 8; hp > 0; hp--) {
            assertEquals(0xCF, ship.getCollisionFlags());
            assertFalse(game.isBossDefeatConfirmedThisStep());
            stand(ship.getX(), ship.getY());
            ship.onPlayerAttack(sonic, null);
            ship.setServices(services);
            ship.onPlayerAttack(sonic, null);
            assertEquals(hp - 1, ship.getState().hitCount);
            if (hp == 1) break;
            for (int i = 0; i < 32; i++) {
                assertEquals(0, ship.getCollisionFlags());
                ship.update(++tick, sonic);
            }
        }
        assertTrue(ship.isDefeated());
        assertTrue(game.isBossDefeatConfirmedThisStep());
        assertEquals(0, game.getCurrentBossId());
        assertEquals(1000, game.getScore());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void untouchedLabyrinthShipWaitsForBothSummitCoordinates(boolean hard) {
        var ship = climb(hard);
        game.setScreenLocked(true);
        camera.setMinX((short) 0x1DE0);
        camera.setMaxX((short) 0x1E00);
        stand(0x1EC7, 0xF0);
        for (int i = 0; i < 1600; i++) ship.update(++tick, sonic);
        assertEquals(10, ship.getState().routineSecondary);
        assertFalse(game.isBossDefeatConfirmedThisStep());
        stand(0x1EC8, 0xF1);
        ship.update(++tick, sonic);
        assertFalse(game.isBossDefeatConfirmedThisStep());
        assertTrue(game.isScreenLocked());
        stand(0x1EC8, 0xF0);
        ship.update(++tick, sonic);
        assertTrue(game.isBossDefeatConfirmedThisStep());
        assertFalse(ship.isDefeated());
        assertFalse(game.isScreenLocked());
        assertEquals(0, camera.getMinX());
        game.setBossDefeatConfirmedThisStep(false);
        for (int i = 0; i < 50; i++) ship.update(++tick, sonic);
        assertEquals(0x1E00, camera.getMaxX());
        ship.update(++tick, sonic);
        assertEquals(0x1E02, camera.getMaxX());
        assertFalse(game.isBossDefeatConfirmedThisStep());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void lastLedgeUsesOneWarnedDoubleShotEvenWithoutAttacking(boolean hard) {
        var ship = climb(hard);
        stand(0x1E70, 0x210);
        AbstractObjectInstance.updateCameraBounds(0x1E00, 0x190, 0x1F40, 0x270, 0);
        var head = new Sonic1GargoyleObjectInstance(
                new ObjectSpawn(0x1E30, 0x1D0, Sonic1ObjectIds.GARGOYLE, 3, 1, false, 0x41D0));
        objects.addDynamicObject(head);
        for (int i = 0; i < 160; i++) ship.update(++tick, sonic);
        assertEquals(hard ? 1 : 0, warnings);
        for (int i = 1; i <= 120; i++) {
            ship.update(++tick, sonic);
            head.update(tick, sonic);
            var shots = objects.activeObjectsOfType(Sonic1GargoyleObjectInstance.Fireball.class);
            assertEquals(hard ? i / 60 : i / 120, shots.size());
            for (var shot : shots) assertEquals(0x98, shot.getCollisionFlags());
        }
        assertEquals(hard ? 1 : 0, warnings);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void oneHitLeftMovesTheBurstForwardButTheKillingHitCancelsIt(boolean finish) {
        var ship = climb(true);
        for (int hit = 0; hit < 8; hit++) {
            stand(ship.getX(), ship.getY());
            ship.onPlayerAttack(sonic, null);
            for (int i = 0; i < 32; i++) ship.update(++tick, sonic);
        }
        assertEquals(1, ship.hitsRemaining());
        AbstractObjectInstance.updateCameraBounds(0x1E00, 0x290, 0x1F40, 0x370, 0);
        var head = new Sonic1GargoyleObjectInstance(
                new ObjectSpawn(0x1E50, 0x2D0, Sonic1ObjectIds.GARGOYLE, 3, 1, false, 0x42D0));
        objects.addDynamicObject(head);
        stand(0x1E90, 0x310);
        ship.update(++tick, sonic);
        assertEquals(1, warnings);
        // The first shot would spawn on top of the player. It must be suppressed.
        stand(0x1E50, 0x2D8);
        for (int i = 0; i < 60; i++) head.update(++tick, sonic);
        assertTrue(objects.activeObjectsOfType(Sonic1GargoyleObjectInstance.Fireball.class).isEmpty());
        if (finish) {
            stand(ship.getX(), ship.getY());
            ship.onPlayerAttack(sonic, null);
        }
        stand(0x1E90, 0x310);
        for (int i = 0; i < 60; i++) head.update(++tick, sonic);
        assertEquals(finish ? 0 : 1, objects.activeObjectsOfType(Sonic1GargoyleObjectInstance.Fireball.class).size());
        assertEquals(finish, game.isBossDefeatConfirmedThisStep());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void scrapBrainFeintCannotPressTheButtonOrRemoveTheFloor(boolean hard) {
        start(hard, Sonic1ObjectIds.SCRAP_EGGMAN);
        var eggman = objects.createDynamicObjectWithReservedSlot(() -> new Sonic1ScrapEggmanInstance(
                new ObjectSpawn(0x2160, 0x5A4, Sonic1ObjectIds.SCRAP_EGGMAN, 0, 0, false, 0)));
        var floor = new Sonic1FalseFloorInstance(
                new ObjectSpawn(0x2080, 0x5D0, Sonic1ObjectIds.FALSE_FLOOR, 0, 0, false, 0));
        objects.addDynamicObject(floor);
        stand(0x20E0, 0x5AC);
        for (int i = 0; i < 200; i++) {
            eggman.update(++tick, sonic);
            floor.update(tick, sonic);
        }
        assertEquals(0x5A4, eggman.getY());
        stand(0x20E1, 0x5AC);
        eggman.update(++tick, sonic);
        int leftmost = eggman.getX();
        for (int i = 0; i < (hard ? 120 : 180); i++) {
            assertEquals(0x5A4, eggman.getY());
            eggman.update(++tick, sonic);
            floor.update(tick, sonic);
            leftmost = Math.min(leftmost, eggman.getX());
            assertFalse(eggman.isSwitchPressed());
            assertFalse(game.isBossDefeatConfirmedThisStep());
            assertEquals(128, floor.getBalanceWidthPixels());
        }
        assertEquals(hard ? 0x2158 : 0x2160, leftmost);
        assertEquals(0x2160, eggman.getX());
        assertEquals(0x5A8, eggman.getY());
        for (int i = 0; i < 90 && !game.isBossDefeatConfirmedThisStep(); i++) {
            eggman.update(++tick, sonic);
            floor.update(tick, sonic);
            assertTrue(floor.isSolidFor(sonic));
            assertEquals(128, floor.getBalanceWidthPixels());
        }
        assertTrue(eggman.isSwitchPressed());
        assertTrue(game.isBossDefeatConfirmedThisStep());
        assertEquals(0x59B, eggman.getY());
        game.setBossDefeatConfirmedThisStep(false);
        floor.update(++tick, sonic);
        assertEquals(112, floor.getBalanceWidthPixels());
        for (int i = 0; i < 140 && floor.isSolidFor(sonic); i++) {
            eggman.update(++tick, sonic);
            floor.update(tick, sonic);
        }
        assertFalse(floor.isSolidFor(sonic));
        assertFalse(game.isBossDefeatConfirmedThisStep());
    }

    private static final int ROOM_X = 0x2450;
    private static final int CENTRE = ROOM_X + 160;
    private static final SolidContact SIDE = new SolidContact(false, true, false, false, false);
    private Sonic1FZBossInstance boss;
    private FZPlasmaLauncher launcher;
    private List<FZCylinder> cylinders;

    private List<FZPlasmaBall> balls() {
        return objects.activeObjectsOfType(FZPlasmaBall.class);
    }

    /** Dispatch only the machinery, in slot order. Contact is supplied separately. */
    private void machinery() {
        boss.update(++tick, sonic);
        launcher.update(tick, sonic);
        for (var cylinder : cylinders) cylinder.update(tick, sonic);
        for (var ball : balls()) {
            ball.update(tick, sonic);
            if (ball.isDestroyed()) objects.removeDynamicObject(ball);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void finalZoneNeedsRollingSideHitsAndWaitsForBothPlasmaPairs(boolean hard) {
        start(hard, Sonic1ObjectIds.FZ_BOSS);
        camera.setX((short) ROOM_X);
        camera.setMaxX((short) ROOM_X);
        camera.setY((short) 0x510);
        stand(CENTRE, 0x5AC);
        boss = new Sonic1FZBossInstance(new ObjectSpawn(0x100, 0x100, Sonic1ObjectIds.FZ_BOSS, 0, 0, false, 0));
        objects.addDynamicObject(boss);
        boss.update(++tick, sonic);
        launcher = objects.activeObjectsOfType(FZPlasmaLauncher.class).getFirst();
        cylinders = objects.activeObjectsOfType(FZCylinder.class);
        assertEquals(4, cylinders.size());
        for (int hp = hard ? 10 : 8; hp > 0; hp--) {
            assertEquals(hp, boss.getState().hitCount);
            extendPair(hard && hp > 1);
            stand(boss.getX() - 0x2B, boss.getY());
            sonic.setAnimationId(Sonic1AnimationIds.WALK.id());
            boss.onSolidContact(sonic, SIDE, tick);
            sonic.setAnimationId(Sonic1AnimationIds.ROLL.id());
            boss.onPlayerAttack(sonic, null);
            boss.onSolidContact(sonic, new SolidContact(true, false, false, true, false), tick);
            assertEquals(hp, boss.getState().hitCount);
            boss.onSolidContact(sonic, SIDE, tick);
            boss.setServices(services);
            boss.onSolidContact(sonic, SIDE, tick);
            assertEquals(hp - 1, boss.getState().hitCount);
            assertEquals(hp == 1, game.isBossDefeatConfirmedThisStep());
            assertFalse(boss.isDefeated(), "the final pair must retract first");
            stand(CENTRE, 0x5AC);
            waitForRetraction();
            if (hp == 1) break;
            volley(hard, hard && hp == 2);
            if (hp == 2) {
                // Miss the first final opening. The split is spent and the next opening stays full length.
                extendPair(false);
                waitForRetraction();
                volley(hard, false);
            }
        }
        assertTrue(boss.isDefeated());
        assertEquals(0, game.getCurrentBossId());
        assertEquals(1000, game.getScore());
        assertEquals(hard ? 1 : 0, warnings);
        machinery();
        assertTrue(balls().isEmpty());
        assertEquals(ROOM_X + 2, camera.getMaxX());
    }

    private void extendPair(boolean boosted) {
        assertEquals(2, boss.getState().routineSecondary);
        machinery();
        int restY = boss.getY();
        int duration = (restY == 0x616 ? 81 : 80) - (boosted ? 2 : 0);
        for (int i = 1; i <= duration; i++) {
            machinery();
            int travel = Math.abs(boss.getY() - restY);
            if (i == 32) assertEquals(16, travel, "unchanged half-pixel warning");
            assertEquals(i == duration, travel == 160, "full stroke on the expected tick");
        }
    }

    private void waitForRetraction() {
        for (int i = 0; i < 180 && boss.getState().routineSecondary == 2; i++) machinery();
        assertEquals(boss.getState().hitCount == 0 ? 6 : 4, boss.getState().routineSecondary);
    }

    private void volley(boolean hard, boolean split) {
        int hp = boss.getState().hitCount;
        stand(boss.getX() - 0x2B, boss.getY());
        boss.onSolidContact(sonic, SIDE, tick);
        assertEquals(hp, boss.getState().hitCount, "no solid damage during plasma");
        stand(CENTRE, 0x5AC);
        for (int i = 0; i < 4 && balls().isEmpty(); i++) machinery();
        assertEquals(4, balls().size());
        for (int i = 0; i < (hard ? 162 : 180); i++) {
            assertTrue(balls().stream().allMatch(ball -> ball.getCollisionFlags() == 0));
            if (i == 18) {
                assertEquals(split ? 2 : 0, balls().stream().filter(b -> b.getX() == launcher.getX()).count());
            }
            machinery();
        }
        var spread = balls().stream().sorted(Comparator.comparingInt(FZPlasmaBall::getX)).toList();
        assertEquals(split ? 2 : 4, spread.stream().filter(b -> b.getCollisionFlags() == 0x9A).count());
        if (hard) assertTrue(spread.get(2).getX() - spread.get(1).getX() >= 108);
        int outerX = spread.getFirst().getX();
        if (split) stand(ROOM_X, 0x5AC);
        for (int i = 1; i <= 132; i++) {
            machinery();
            assertEquals(4, boss.getState().routineSecondary);
            if (split && i <= 24) assertEquals(i == 24 ? 0x9A : 0, spread.getFirst().getCollisionFlags());
            if (hard) {
                for (var ball : balls()) assertTrue(Math.abs(ball.getX() - CENTRE) > 20, "keep the central gap");
            }
        }
        if (split) {
            assertTrue(spread.getFirst().getX() > outerX, "the delayed pair retained the first aim");
            assertEquals(2, balls().size());
            for (int i = 0; i < 24; i++) {
                assertEquals(4, boss.getState().routineSecondary);
                machinery();
            }
        }
        assertTrue(balls().isEmpty());
        stand(CENTRE, 0x5AC);
        machinery(); // launcher observes the last deletion
        machinery(); // boss observes the launcher
        assertEquals(2, boss.getState().routineSecondary);
    }
}
