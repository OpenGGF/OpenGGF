package com.openggf.game.sonic2.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.HtzGroundFireObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.SingletonResetExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockStatic;

/** Runs the live boss families in slot order. The test supplies attack contacts and terrain. */
@ExtendWith(SingletonResetExtension.class)
class TestBossRushHardS2EarlyFights {
    private final List<Integer> sounds = new ArrayList<>();
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final TestObjectServices services = new TestObjectServices() {
        @Override public void playSfx(int soundId) { sounds.add(soundId); }
    };
    private AbstractPlayableSprite player;
    private ObjectManager objects;
    private int frame;

    private void enter(boolean hard, boolean tails, int cameraX, int cameraY, int x, int y) {
        player = tails ? new Tails("tails", (short) 0, (short) 0) : new Sonic("sonic", (short) 0, (short) 0);
        NativePositionOps.writeXPosResetSubpixel(player, x);
        NativePositionOps.writeYPosResetSubpixel(player, y);
        camera.setFocusedSprite(player);
        camera.setX((short) cameraX);
        camera.setY((short) cameraY);
        camera.setMinX((short) cameraX);
        camera.setMaxX((short) cameraX);
        var policy = GameplayRunPolicy.isolatedAct();
        services.withRunPolicy(hard ? policy.withHardBosses() : policy)
                .withCamera(camera).withGameState(new GameStateManager())
                .withRng(new GameRng(GameRng.Flavour.S1_S2)).withIsolatedObjectManager();
        objects = services.objectManager();
        objects.reset(cameraX);
    }

    private ObjectSpawn spawn(int x, int y, int id) {
        services.gameState().setCurrentBossId(id);
        return new ObjectSpawn(x, y, id, 0, 0, false, 0);
    }

    private static MockedStatic<ObjectTerrainUtils> floor(IntUnaryOperator height) {
        var terrain = mockStatic(ObjectTerrainUtils.class);
        terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
            int x = call.getArgument(0);
            int y = call.getArgument(1);
            int radius = call.getArgument(2);
            return new TerrainCheckResult(height.applyAsInt(x) - (y + radius), (byte) 0, 0);
        });
        return terrain;
    }

    private void tick() {
        objects.update(camera.getX(), player, List.of(), ++frame, false);
    }

    private void advance(int count) {
        for (int i = 0; i < count; i++) tick();
    }

    private int until(int limit, BooleanSupplier done) {
        int start = frame;
        while (!done.getAsBoolean() && frame - start < limit) tick();
        assertTrue(done.getAsBoolean(), () -> "No transition by update " + frame);
        return frame - start;
    }

    private void hit(AbstractBossInstance boss) {
        assertTrue(boss.acceptsPlayerAttack());
        int before = boss.hitsRemaining();
        boss.onPlayerAttack(player, null);
        boss.setServices(services);
        boss.onPlayerAttack(player, null);
        assertEquals(before - 1, boss.hitsRemaining(), "rebind and same-pass contact must preserve recovery");
        assertFalse(boss.acceptsPlayerAttack());
    }

    private void finish(AbstractBossInstance boss) {
        assertEquals(1, boss.hitsRemaining());
        hit(boss);
        tick();
        assertTrue(boss.defeated());
        assertEquals(0, boss.hitsRemaining());
        assertEquals(1000, services.gameState().getScore());
        assertFalse(boss.acceptsPlayerAttack());
    }

    private long cues(Sonic2Sfx sound) {
        return sounds.stream().filter(id -> id == sound.id).count();
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void emeraldHillKeepsWheelsAndDrillWithTheCarThroughTheLastBrake(boolean hard, boolean tails) {
        enter(hard, tails, 0x28F0, 0x380, 0x29D0, 0x430);
        camera.setMaxX((short) 0x2940);
        try (var terrain = floor(x -> 0x442)) {
            var boss = objects.createDynamicObjectWithReservedSlot(() ->
                    new Sonic2EHZBossInstance(spawn(0x2AF0, 0x2F8, Sonic2ObjectIds.EHZ_BOSS)));
            assertFalse(boss.acceptsPlayerAttack());
            until(420, boss::acceptsPlayerAttack);
            var spike = objects.activeObjectsOfType(EHZBossSpike.class).getFirst();
            var wheels = objects.activeObjectsOfType(EHZBossWheel.class);
            assertEquals(3, wheels.size());
            assertEquals(hard ? 10 : 8, boss.hitsRemaining());
            for (int pass = 0; boss.hitsRemaining() > 1; pass++) {
                boolean left = (pass & 1) == 0;
                assertEquals(0x29D0, boss.getX());
                hit(boss);
                int start = frame;
                tick();
                assertEquals(0x29D0 + (left ? -1 : 1) * (hard ? 3 : 2), boss.getX());
                if (hard && boss.hitsRemaining() == 1) {
                    until(200, () -> cues(Sonic2Sfx.SPINDASH_CHARGE) != 0);
                    int stopped = boss.getX();
                    assertEquals(0x294C, stopped);
                    int restingY = boss.getY();
                    boolean rocked = false;
                    for (int i = 1; i < 24; i++) {
                        tick();
                        rocked |= boss.getY() == restingY - 2;
                        assertEquals(stopped, boss.getX());
                        assertEquals(stopped + 0x36, spike.getX());
                        assertNotEquals(0, spike.getCollisionFlags());
                        for (var wheel : wheels) assertTrue(Math.abs(wheel.getX() - stopped) <= 0x2C);
                    }
                    assertTrue(rocked, "the suspension rocks during the warning");
                }
                until(320, () -> boss.getX() == 0x29D0);
                int expected = hard ? (left ? 212 : 224) : (left ? 304 : 312);
                assertEquals(expected + (hard && pass == 8 ? 24 : 0), frame - start);
            }
            assertEquals(hard ? 1 : 0, cues(Sonic2Sfx.SPINDASH_CHARGE));
            finish(boss);
            assertEquals(0, spike.getCollisionFlags());
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void chemicalPlantFillsTheBucketThenCommitsToOneSolidLanding(boolean hard, boolean tails) {
        int target = tails ? 0x2AA0 : 0x2AE0;
        int other = tails ? 0x2AE0 : 0x2AA0;
        enter(hard, tails, 0x2A20, 0x480, target, 0x51C);
        var boss = objects.createDynamicObject(() ->
                new Sonic2CPZBossInstance(spawn(0x2B80, 0x4B0, Sonic2ObjectIds.CPZ_BOSS)));
        assertEquals(hard ? 10 : 8, boss.hitsRemaining());
        until(50, boss::isPipeActive);
        var bucket = objects.activeObjectsOfType(CPZBossContainer.class).getFirst();
        until(30, () -> !objects.activeObjectsOfType(CPZBossDripper.class).isEmpty());
        int start = frame;
        for (int i = 0; i < 7; i++) {
            if (i != 0) assertEquals(32, until(33, boss::acceptsPlayerAttack));
            hit(boss);
        }
        until(40, () -> !boss.isPipeActive());
        assertTrue(Math.abs(frame - start - (hard ? 204 : 228)) <= 1);
        assertTrue(objects.activeObjectsOfType(CPZBossPipePump.class).isEmpty());
        if (!hard) return;
        until(32, boss::acceptsPlayerAttack);
        hit(boss);
        assertEquals(32, until(32, boss::acceptsPlayerAttack));
        hit(boss);
        until(200, () -> cues(Sonic2Sfx.GLOOP) == 1);
        assertEquals(other, bucket.getContainerX());
        assertFalse(boss.isContainerDumping());
        NativePositionOps.writeXPosResetSubpixel(player, other);
        until(90, boss::isContainerDumping);
        assertEquals(target, bucket.getContainerX());
        advance(17);
        assertTrue(objects.activeObjectsOfType(CPZBossGunk.class).isEmpty());
        tick();
        var gunk = objects.activeObjectsOfType(CPZBossGunk.class).getFirst();
        assertEquals(target, gunk.getX());
        assertNotEquals(0, gunk.getCollisionFlags());
        try (var terrain = floor(x -> 0x530)) {
            finish(boss);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false, false", "true, false, false", "true, true, false", "true, false, true"})
    void aquaticRuinSticksTwoRungsThenOffersALowPass(boolean hard, boolean tails, boolean killAtSwing) {
        enter(hard, tails, 0x2A40, 0x410, 0x2AE0, 0x4DC);
        var boss = objects.createDynamicObject(() ->
                new Sonic2ARZBossInstance(spawn(0x2AE0, 0x388, Sonic2ObjectIds.ARZ_BOSS)));
        var state = boss.getState();
        until(175, () -> state.routine == 2);
        assertEquals(2, objects.activeObjectsOfType(ARZBossPillar.class).size());
        assertEquals(hard ? 10 : 8, boss.hitsRemaining());
        hit(boss);
        assertEquals(hard ? 55 : 61, until(65, () -> state.routine == 4));
        until(10, boss::acceptsPlayerAttack);
        assertEquals(169 + 64, frame, "both modes retain the full 64-update recovery");
        if (!hard) return;
        for (int i = 1; i < 9; i++) {
            until(64, boss::acceptsPlayerAttack);
            hit(boss);
        }
        sounds.clear();
        until(250, () -> cues(Sonic2Sfx.HAMMER) == 1);
        int firstStrike = frame;
        var oldArrows = objects.activeObjectsOfType(ARZBossArrow.class);
        advance(11);
        var upper = objects.activeObjectsOfType(ARZBossArrow.class).stream()
                .filter(a -> !oldArrows.contains(a)).findFirst().orElseThrow();
        int launch = upper.getX();
        tick();
        assertEquals(3, Math.abs(upper.getX() - launch));
        assertEquals(0x481, upper.getY());
        assertNotEquals(0, upper.getCollisionFlags());
        advance(firstStrike + 86 - frame);
        if (killAtSwing) {
            finish(boss);
            assertEquals(1, cues(Sonic2Sfx.HAMMER), "a killing hit supersedes the second swing");
            assertTrue(boss.isInDefeatSequence());
            return;
        }
        tick();
        assertEquals(2, cues(Sonic2Sfx.HAMMER));
        advance(11);
        assertEquals(0, upper.getCollisionFlags(), "the first arrow is already a safe platform");
        var lower = objects.activeObjectsOfType(ARZBossArrow.class).stream()
                .filter(a -> a != upper && !oldArrows.contains(a)).findFirst().orElseThrow();
        assertEquals(launch, lower.getX());
        assertEquals(0x4A1, lower.getY());
        advance(20 + 48);
        int middle = boss.getX();
        assertTrue(Math.abs(middle - 0x2AE0) < 10);
        for (int i = 0; i < 64; i++) {
            tick();
            assertEquals(middle, boss.getX());
            assertTrue(Math.abs(boss.getY() - 0x460) <= 4);
            assertTrue(boss.acceptsPlayerAttack());
        }
        assertEquals(0, lower.getCollisionFlags());
        finish(boss);
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void casinoNightReleasesTheChargedBallBeforeCrossingWithoutAField(boolean hard, boolean tails) {
        int lane = tails ? 0x2988 : 0x28F8;
        int opposite = tails ? 0x28F8 : 0x2988;
        enter(hard, tails, 0x28A0, 0x620, lane, 0x6BC);
        try (var terrain = floor(x -> 0x6F0)) {
            var boss = objects.createDynamicObject(() ->
                    new Sonic2CNZBossInstance(spawn(0x2A46, 0x654, Sonic2ObjectIds.CNZ_BOSS)));
            assertEquals(hard ? 10 : 8, boss.hitsRemaining());
            int initialX = boss.getState().xFixed;
            tick();
            assertEquals((hard ? 0x1A6 : 0x180) << 8, initialX - boss.getState().xFixed);
            until(230, () -> !objects.activeObjectsOfType(CNZBossElectricBall.class).isEmpty());
            hit(boss);
            NativePositionOps.writeYPosResetSubpixel(player, 0x650);
            assertEquals(128, until(128, boss::acceptsPlayerAttack));
            if (!hard) return;
            for (int i = 1; i < 9; i++) {
                if (i != 1) assertEquals(48, until(48, boss::acceptsPlayerAttack));
                hit(boss);
            }
            assertTrue(objects.activeObjectsOfType(CNZBossElectricBall.class).isEmpty());
            until(180, () -> !objects.activeObjectsOfType(CNZBossElectricBall.class).isEmpty());
            var ball = objects.activeObjectsOfType(CNZBossElectricBall.class).getFirst();
            assertEquals(lane, boss.getX());
            assertEquals(lane, ball.getX());
            NativePositionOps.writeXPosResetSubpixel(player, opposite);
            sounds.clear();
            advance(79);
            assertEquals(lane, boss.getX());
            assertEquals(boss.getY() + 0x2E, ball.getY());
            assertEquals(0, cues(Sonic2Sfx.CNZ_BOSS_ZAP));
            tick();
            assertEquals(1, cues(Sonic2Sfx.CNZ_BOSS_ZAP));
            int releaseY = ball.getY();
            advance(20);
            assertTrue(ball.getY() > releaseY);
            assertEquals(lane, boss.getX());
            for (int i = 0; i < 90 && boss.getX() != opposite; i++) {
                tick();
                assertNull(boss.getMultiTouchRegions(), "the electric field stays off through the crossing");
                assertTrue(boss.acceptsPlayerAttack());
            }
            assertEquals(opposite, boss.getX());
            finish(boss);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void hillTopStaggersFireAndRestartsTheFullBurstAfterTheFeint(boolean hard, boolean tails) {
        enter(hard, tails, 0x2F20, 0x490, 0x2FC0, 0x51C);
        try (var terrain = floor(x -> Math.abs(x - 0x2FC0) <= 64 ? 0x530 : 0x700)) {
            var boss = objects.createDynamicObject(() ->
                    new Sonic2HTZBossInstance(spawn(0x3040, 0x580, Sonic2ObjectIds.HTZ_BOSS)));
            var state = boss.getState();
            BooleanSupplier surfaced = () -> state.routineSecondary == 2;
            assertEquals(hard ? 138 : 151, until(160, surfaced));
            assertEquals(hard ? 10 : 8, boss.hitsRemaining());
            hit(boss);
            assertEquals(84, until(84, () -> state.routineSecondary == 4));
            assertEquals(1, objects.activeObjectsOfType(HTZBossFlamethrower.class).size());
            until(140, () -> cues(Sonic2Sfx.ARROW_FIRING) == 1);
            var first = objects.activeObjectsOfType(HTZBossLavaBall.class);
            assertEquals(hard ? 1 : 2, first.size());
            if (!hard) return;
            assertTrue(first.getFirst().getX() > 0x3040);
            assertEquals(24, until(24, () -> cues(Sonic2Sfx.ARROW_FIRING) == 2));
            assertEquals(2, objects.activeObjectsOfType(HTZBossLavaBall.class).size());
            advance(70);
            var fires = objects.activeObjectsOfType(HtzGroundFireObjectInstance.class);
            assertFalse(fires.isEmpty());
            assertTrue(fires.stream().allMatch(f -> Math.abs(f.getX() - 0x2FC0) >= 32));
            for (int pass = 0; pass < 3; pass++) {
                until(460, surfaced);
                assertEquals(pass == 1 ? 0x3040 : 0x2F40, boss.getX());
                for (int i = 0; i < (pass == 2 ? 1 : 3); i++) {
                    until(32, boss::acceptsPlayerAttack);
                    hit(boss);
                }
                until(85, () -> state.routineSecondary == 4);
            }
            until(460, surfaced);
            hit(boss);
            sounds.clear();
            assertEquals(61, until(61, () -> cues(Sonic2Sfx.FLAMETHROWER) == 1));
            assertEquals(26, until(26, () -> cues(Sonic2Sfx.FLAMETHROWER) == 2));
            advance(22);
            assertTrue(objects.activeObjectsOfType(HTZBossFlamethrower.class).isEmpty());
            tick();
            assertEquals(1, objects.activeObjectsOfType(HTZBossFlamethrower.class).size());
            advance(46);
            assertEquals(4, state.routineSecondary, "the post-burst opening is still available");
            finish(boss);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void mysticCaveMarksTheSpikeGapAndCommitsBeforeTheFalseRattle(boolean hard, boolean tails) {
        int dive = tails ? 0x2120 : 0x2200;
        int bait = tails ? 0x2200 : 0x2120;
        enter(hard, tails, 0x20F0, 0x5C8, bait, 0x66C);
        var boss = objects.createDynamicObject(() ->
                new Sonic2MCZBossInstance(spawn(0x21A0, 0x560, Sonic2ObjectIds.MCZ_BOSS)));
        var state = boss.getState();
        assertFalse(boss.acceptsPlayerAttack());
        assertEquals(hard ? 10 : 8, boss.hitsRemaining());
        until(35, () -> spikeCount() == 1);
        assertEquals(hard ? 24 : 32, until(35, () -> spikeCount() == 2));
        if (hard) {
            var debris = objects.activeObjectsOfType(MCZFallingDebrisInstance.class);
            assertMarkedStripClear();
            assertTrue(debris.stream().anyMatch(d -> d.getCollisionFlags() == 0 && d.getX() == 0x2140));
            assertTrue(debris.stream().anyMatch(d -> d.getCollisionFlags() == 0 && d.getX() == 0x2180));
        }
        until(320, () -> state.routineSecondary == 6);
        assertEquals(hard ? 312 : 343, frame);
        if (hard) assertMarkedStripClear();
        else assertEquals(1, spikeCount(), "the last stock spike is still falling as rotation starts");
        assertSideDrillStartsAfterSpikes(boss);
        if (!hard) return;
        for (int i = 0; i < 9; i++) {
            until(850, () -> state.routineSecondary == 6 && boss.acceptsPlayerAttack());
            hit(boss);
        }
        until(700, () -> cues(Sonic2Sfx.RUMBLING) == 1);
        assertTrue(boss.isScreenShaking());
        assertEquals(dive, boss.getX());
        int ceiling = boss.getY();
        NativePositionOps.writeXPosResetSubpixel(player, dive);
        advance(16);
        assertFalse(boss.isScreenShaking());
        advance(16);
        assertEquals(1, cues(Sonic2Sfx.SLOW_SMASH));
        assertEquals(ceiling, boss.getY());
        assertTrue(boss.isScreenShaking());
        until(235, () -> state.routineSecondary == 6);
        assertEquals(dive, boss.getX(), "the marked side cannot change after the cue");
        assertFalse(boss.isScreenShaking());
        assertMarkedStripClear();
        assertSideDrillStartsAfterSpikes(boss);
        finish(boss);
    }

    private void assertMarkedStripClear() {
        assertTrue(objects.activeObjectsOfType(MCZFallingDebrisInstance.class).stream()
                .allMatch(d -> d.getCollisionFlags() == 0 || Math.abs(d.getX() - 0x2160) >= 48));
    }

    private void assertSideDrillStartsAfterSpikes(Sonic2MCZBossInstance boss) {
        // Obj57_Main_Sub4 (s2.asm:66089-66103) starts rotation at $64.
        // Obj57_Main_Sub6 (s2.asm:66136-66142) enables side contact at $28.
        assertEquals(0x84, boss.getMultiTouchRegions()[0].collisionFlags());
        advance(59);
        assertEquals(0x84, boss.getMultiTouchRegions()[0].collisionFlags());
        tick();
        assertEquals(0x80, boss.getMultiTouchRegions()[0].collisionFlags());
        assertEquals(0, spikeCount(), "the horizontal drill must never share an opening with a spike");
    }

    private long spikeCount() {
        return objects.activeObjectsOfType(MCZFallingDebrisInstance.class).stream()
                .filter(d -> d.getCollisionFlags() != 0).count();
    }
}
