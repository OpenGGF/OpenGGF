package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.bosses.IczEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossHitProxyChild;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossWeatherMachineChild;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.zone.ZoneRuntimeState;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.OwnedMocks;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** Real object walks with contacts submitted at exposed bodies. No shortcut to one hit. */
class TestBossRushHardS3kIceCapToMushroomHill {
    private final OwnedMocks mocks = new OwnedMocks();

    @AfterEach
    void release() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        mocks.close();
    }

    @ParameterizedTest
    @CsvSource({"sonic,0,false,6,80", "sonic,0,true,8,88", "tails,0,true,8,88",
            "knuckles,1,false,6,80", "knuckles,1,true,7,84"})
    void iceCapKeepsTheEightOrbReleaseGateAndLiftsTheLastOrbit(
            String runner, int route, boolean hard, int hits, int travel) {
        int y = route == 0 ? 0x2B8 : 0x8C8;
        var room = new Room(runner, hard, 0x6F0, y);
        var boss = new IczMinibossInstance(new ObjectSpawn(
                0x790, y - 0x38, Sonic3kObjectIds.ICZ_MINIBOSS, route, 0, false, 0));
        room.add(boss);
        room.until(() -> boss.getCollisionFlags() != 0, 180);
        assertEquals(hits, boss.getState().hitCount);
        assertEquals(6, boss.getShardCountForTesting());
        assertEquals(8, boss.getOrbCountForTesting());
        for (int i = hits; i > 2; i--) {
            boss.onPlayerAttack(null, null);
            assertEquals(0, boss.getCollisionFlags());
            room.until(() -> boss.getCollisionFlags() != 0, 32);
        }
        room.until(() -> boss.getOrbRoutineForTesting(0) == 8, 450);
        int angle = boss.getOrbAngleCForTesting(0);
        room.step(20);
        assertEquals(travel, (boss.getOrbAngleCForTesting(0) - angle) & 255);
        boss.onPlayerAttack(null, null);
        assertEquals(1, boss.getState().hitCount);
        room.until(() -> boss.getCollisionFlags() != 0, 32);
        angle = boss.getOrbAngleCForTesting(0);
        room.step(20);
        assertEquals(hard ? -travel : travel, (byte) (boss.getOrbAngleCForTesting(0) - angle));
        var regions = boss.getMultiTouchRegions();
        assertEquals(9, regions.length);
        for (int i = 0; i < 8; i++) {
            assertEquals(boss.getOrbYForTesting(i), regions[i + 1].y());
            if (hard) assertTrue(regions[i + 1].y() <= boss.getY(), "free lower approach");
        }
        // Let the last opening go by. All eight must still reach their
        // exact throw angles and reform on the next pass.
        room.until(() -> boss.getOrbRoutineForTesting(0) == 0x10, 900);
        room.until(() -> boss.getOrbRoutineForTesting(0) == 8, 1200);
        assertEquals(9, boss.getMultiTouchRegions().length);
    }

    @ParameterizedTest
    @CsvSource({"false,8,-128,65,65", "true,10,-140,53,59"})
    void frostBurstsKeepThePlatformUntilTwoHitsAndTheLastJetLeavesOneSideFree(
            boolean hard, int hits, int speed, int first, int second) {
        var room = new Room("sonic", hard, 0x4390, 0x5F8);
        var boss = new IczEndBossInstance(new ObjectSpawn(
                0x4490, 0x5E0, Sonic3kObjectIds.ICZ_END_BOSS, 0, 0, false, 0));
        room.add(boss);
        room.until(() -> boss.getState().xVel < 0, 600);
        assertEquals(hits, boss.getState().hitCount);
        assertEquals(speed, boss.getState().xVel);
        int start = room.nextCue(Sonic3kSfx.FROST_PUFF, 70);
        int next = room.nextCue(Sonic3kSfx.FROST_PUFF, 70);
        assertEquals(first, next - start);
        assertEquals(second, room.nextCue(Sonic3kSfx.FROST_PUFF, 70) - next);
        for (int left = hits - 1; left >= 1; left--) {
            boss.onPlayerAttack(null, null);
            boss.onPlayerAttack(null, null);
            assertEquals(left, boss.getState().hitCount, "flash suppresses duplicate contact");
            room.until(() -> boss.getCollisionFlags() != 0, 40);
            assertEquals(left > 2 ? 2 : 1, boss.getMultiTouchRegions().length);
        }
        room.until(() -> boss.getState().routine == 4, 150);
        if (hard) {
            room.until(() -> boss.getRoutineTimerForTesting() == 23
                    && room.cues.contains(Sonic3kSfx.FROST_PUFF.id), 200);
            int x = boss.getX();
            room.step(24);
            assertEquals(x, boss.getX());
            assertTrue(room.cues.contains(Sonic3kSfx.FROST_PUFF.id));
            int side = (boss.getState().renderFlags & 1) == 0 ? 1 : -1;
            int farthest = 0;
            for (int puffX : room.observeFrostBurst(boss, 40)) {
                int dx = (puffX - x) * side;
                assertTrue(dx > 0, "the opposite edge is clear");
                farthest = Math.max(farthest, dx);
            }
            assertEquals(80, farthest);
            assertEquals(x, boss.getX());
            room.until(() -> boss.getX() != x, 16);
        }
        boss.onPlayerAttack(null, null);
        room.step(1);
        assertTrue(boss.getState().defeated);
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void launchBaseDropsOneRingAtThreeAndHoldsTheRemainingArcOnlyOnHard(boolean hard) {
        var room = new Room("sonic", hard, 0x3E40, 0x100);
        var boss = new LbzMinibossInstance(new ObjectSpawn(
                0x3EC0, 0x160, Sonic3kObjectIds.LBZ_MINIBOSS, 0, 0, false, 0));
        room.add(boss);
        room.until(() -> boss.getCollisionFlags() != 0, 350);
        assertEquals(hard ? 8 : 6, boss.getCollisionProperty());
        assertEquals(13, boss.getMultiTouchRegions().length);
        hitMachineUntil(room, boss, 1);
        if (hard) {
            checkFinalArc(room, boss);
        } else {
            for (int i = 0; i < 420; i++) {
                room.step(1);
                assertFalse(room.cues.contains(Sonic3kSfx.BOSS_ROTATE.id));
            }
        }
        boss.onPlayerAttack(room.player, null);
        assertTrue(room.game.isBossDefeatConfirmedThisStep());
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void bothKnucklesMachinesHaveToFallInEitherOrder(int first) {
        var room = new Room("knuckles", true, 0x3BC0, 0x932);
        room.add(new LbzMinibossBoxKnuxInstance(new ObjectSpawn(
                0x3CC0, 0x990, Sonic3kObjectIds.LBZ_MINIBOSS_BOX_KNUX, 0, 0, false, 0)));
        room.until(() -> room.objects.activeObjectsOfType(LbzMinibossInstance.class).size() == 2, 140);
        var pair = room.objects.activeObjectsOfType(LbzMinibossInstance.class).stream()
                .sorted(Comparator.comparingInt(LbzMinibossInstance::getX)).toList();
        room.until(() -> pair.stream().allMatch(b -> b.getCollisionFlags() != 0), 240);
        var left = pair.getFirst();
        var right = pair.getLast();
        assertEquals(7, left.getCollisionProperty());
        assertEquals(7, right.getCollisionProperty());
        boolean staggered = false;
        for (int i = 0; i < 180; i++) {
            room.player.setCentreX((short) (room.camera.getX() + (i < 90 ? 64 : 256)));
            room.step(1);
            assertTrue(right.getX() - left.getX() >= 176, "leave space beyond both 56px arms");
            if (left.getPanelRoutineForTest(5, false) != right.getPanelRoutineForTest(5, false)) {
                staggered = true;
            }
        }
        assertTrue(staggered);
        hitMachineUntil(room, pair.get(first), 1);
        hitMachineUntil(room, pair.get(1 - first), 1);
        assertEquals(0, room.arcCues, "two separate vulnerable centres remain");
        pair.get(first).onPlayerAttack(room.player, null);
        assertFalse(room.game.isBossDefeatConfirmedThisStep());
        var survivor = pair.get(1 - first);
        checkFinalArc(room, survivor);
        survivor.onPlayerAttack(room.player, null);
        assertTrue(room.game.isBossDefeatConfirmedThisStep());
    }

    private void hitMachineUntil(Room room, LbzMinibossInstance boss, int goal) {
        for (int left = boss.getCollisionProperty() - 1; left >= goal; left--) {
            boss.onPlayerAttack(room.player, null);
            boss.onPlayerAttack(room.player, null);
            assertEquals(left, boss.getCollisionProperty());
            room.step(32);
            assertNotEquals(0, boss.getCollisionFlags());
            assertEquals(left <= 3 ? 7 : 13, boss.getMultiTouchRegions().length);
            if (left > goal) room.step(68); // let the rising body come back
        }
    }

    private void checkFinalArc(Room room, LbzMinibossInstance boss) {
        room.until(() -> room.arcCues == 1, 420);
        int dx = boss.getPanelXForTest(5, false) - boss.getX();
        int dy = boss.getPanelYForTest(5, false) - boss.getY();
        assertTrue(boss.getPanelYForTest(0, false) < boss.getY());
        room.step(16);
        assertEquals(dx, boss.getPanelXForTest(5, false) - boss.getX());
        // Half-pixel tracking can round a stationary link by one pixel.
        assertEquals(dy, boss.getPanelYForTest(5, false) - boss.getY(), 1);
        room.until(() -> boss.getPanelYForTest(5, false) - boss.getY() != dy, 120);
        room.step(320);
        assertEquals(1, room.arcCues);
        assertNotEquals(0, boss.getCollisionFlags());
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @CsvSource({"sonic,false,6,50", "sonic,true,8,73", "knuckles,true,8,73"})
    void finalChopStillSpendsExactlyOneSectionOfTheRealTree(
            String runner, boolean hard, int hits, int cutTick) {
        var room = new Room(runner, hard, 0x4298, 0x710);
        room.zone = new MhzZoneRuntimeState(0, runner.equals("knuckles")
                ? PlayerCharacter.KNUCKLES : PlayerCharacter.SONIC_ALONE);
        var boss = new MhzMinibossInstance(new ObjectSpawn(
                0, 0, Sonic3kObjectIds.MHZ_MINIBOSS, 0, 0, false, 0));
        room.add(boss);
        room.step(1);
        assertEquals(hits, boss.getState().hitCount);
        for (int i = hits; i > 1; i--) {
            boss.onPlayerAttack(room.player, null);
            room.until(() -> boss.getCollisionFlags() != 0, 40);
        }
        // Track the dash through the native post-camera visibility check.
        for (int i = 0; i < 500 && boss.getState().routine != 0x0E; i++) {
            room.camera.setX((short) (boss.getX() - 200));
            room.step(1);
        }
        assertEquals(0x0E, boss.getState().routine);
        var tree = new MhzMinibossTreeInstance(new ObjectSpawn(
                boss.getX() - 32, 0x790, Sonic3kObjectIds.MHZ_MINIBOSS_TREE, 0, 0, false, 0));
        room.objects.addDynamicObjectAtSlot(tree, 24);
        room.step(41);
        assertEquals(hard, room.cues.contains(Sonic3kSfx.CHOP_STUCK.id));
        room.step(cutTick - 42);
        assertEquals(5, boss.getCustomFlag(0x42));
        int y = boss.getY();
        room.step(1);
        assertTrue(room.cues.contains(Sonic3kSfx.CHOP_TREE.id));
        assertEquals(4, boss.getCustomFlag(0x42));
        assertEquals(1, room.objects.getActiveObjects().stream()
                .filter(o -> o != tree && o.getSpawn().objectId() == Sonic3kObjectIds.MHZ_MINIBOSS_TREE
                        && o.getSpawn().subtype() == 4).count(), "only one falling log");
        room.step(16);
        if (hard) assertTrue(boss.getY() >= y + 8, "follow through into a lower opening");
        room.step(36);
        assertEquals(4, boss.getCustomFlag(0x42));
        boss.onPlayerAttack(room.player, null);
        assertTrue(boss.getState().defeated);
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @CsvSource({"sonic,false,9,1024", "sonic,true,11,1024", "knuckles,true,11,1280"})
    void weatherGateAndChaseKeepTheirOwnDamageAndScrollClocks(
            String runner, boolean hard, int initial, int speed) {
        var room = new Room(runner, hard, 0x3C00, 0x260);
        room.zone = new MhzZoneRuntimeState(1, runner.equals("knuckles")
                ? PlayerCharacter.KNUCKLES : PlayerCharacter.SONIC_ALONE);
        var boss = new MhzEndBossInstance(new ObjectSpawn(
                0x3C80, 0x328, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0));
        room.add(boss);
        room.step(1);
        var machine = room.objects.activeObjectsOfType(MhzEndBossWeatherMachineChild.class).getFirst();
        var proxy = room.objects.activeObjectsOfType(MhzEndBossHitProxyChild.class).getFirst();
        boss.onPlayerAttack(null, null);
        if (hard) proxy.onPlayerAttack(null, null);
        room.step(2);
        assertEquals(initial, boss.getState().hitCount);
        assertEquals(0, boss.getState().routine);
        assertNotEquals(0, proxy.getCollisionFlags());
        machine.onPlayerAttack(room.player, null);
        room.until(() -> boss.getState().routine == 4, 4);
        room.step(32);
        assertEquals(initial, boss.getState().hitCount);
        for (int i = initial; i > 2; i--) {
            proxy.onPlayerAttack(null, null);
            room.step(1);
            assertEquals(0, proxy.getCollisionFlags());
            boss.onPlayerAttack(null, null);
            assertEquals(i - 1, boss.getState().hitCount);
            room.until(() -> proxy.getCollisionFlags() != 0, 32);
        }
        room.until(() -> boss.getState().routine == 0x0C, 250);
        room.camera.setX((short) 0x40A0);
        room.step(1);
        assertEquals(0x0E, boss.getState().routine);
        if (hard) {
            room.step(3);
            assertEquals(speed - 0x10D, boss.getState().xVel);
            int start = boss.getState().xFixed;
            room.step(91);
            assertTrue(room.cues.contains(Sonic3kSfx.DASH.id));
            room.step(8);
            assertEquals(speed + 0x180, boss.getState().xVel);
            room.step(8);
            assertEquals(speed - 0x180, boss.getState().xVel);
            assertEquals(0, boss.getCustomFlag(0x38) & 0x40, "no spikes on the false start");
            room.step(7);
            assertEquals(speed + 0x10D, boss.getState().xVel);
            assertEquals(0x40, boss.getCustomFlag(0x38) & 0x40);
            room.step(91);
            assertEquals(start + (205 * speed << 8), boss.getState().xFixed,
                    "two turns return to the same lane relative to the native scroll");
            room.step(47);
            assertEquals(speed, boss.getState().xVel);
            assertEquals(0, boss.getCustomFlag(0x38) & 0x40);
            room.step(1);
            assertEquals(speed - 0x10D, boss.getState().xVel);
        } else {
            assertEquals(speed - 0x100, boss.getState().xVel);
        }
        proxy.onPlayerAttack(null, null);
        room.step(31);
        assertFalse(boss.getState().defeated);
        room.step(1);
        assertEquals(1, boss.getState().hitCount);
        assertTrue(boss.getState().defeated);
        assertEquals(speed, boss.getState().xVel);
    }

    private final class Room {
        final GameStateManager game = new GameStateManager();
        final Camera camera;
        final ObjectManager objects;
        final TestablePlayableSprite player;
        ObjectRenderManager renderManager;
        final List<Integer> cues = new ArrayList<>();
        ZoneRuntimeState zone;
        int arcCues;
        int frame;

        Room(String runner, boolean hard, int x, int y) {
            var config = SonicConfigurationService.createStandalone();
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, runner);
            camera = new Camera(config);
            player = new TestablePlayableSprite(runner, (short) (x + 160), (short) (y + 160));
            // Focusing copies the sprite position into both camera words.
            // Install the arena origin afterwards, including the tree's Y gate.
            camera.setFocusedSprite(player);
            camera.setX((short) x);
            camera.setY((short) y);
            var services = new TestObjectServices() {
                private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> player, List::of);
                private final S3kRuntimeArtCoordinator art = new S3kRuntimeArtCoordinator(hardwareTiming());

                @Override public ObjectPlayerQuery playerQuery() { return players; }
                @Override public ObjectRenderManager renderManager() { return renderManager; }
                @Override public S3kRuntimeArtCoordinator runtimeArtCoordinator() { return art; }
                @Override public ZoneRuntimeState zoneRuntimeState() {
                    return zone != null ? zone : super.zoneRuntimeState();
                }
                @Override public void playSfx(int soundId) {
                    cues.add(soundId);
                    if (soundId == Sonic3kSfx.BOSS_ROTATE.id) arcCues++;
                }
            };
            var policy = GameplayRunPolicy.isolatedAct();
            services.withRunPolicy(hard ? policy.withHardBosses() : policy)
                    .withCamera(camera).withConfiguration(config).withGameState(game)
                    .withGameModule(new Sonic3kGameModule()).withAudioManager(mocks.mock(AudioManager.class));
            BossExplosionAnimationRom.supplyIfMissing(services);
            objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
            services.withDirectObjectManager(objects);
            objects.enableExecThenLoadPlacement();
            objects.enforceSlotLimit();
            objects.reset(x);
        }

        void add(AbstractObjectInstance boss) {
            objects.addDynamicObjectAtSlot(boss, 10);
        }

        List<Integer> observeFrostBurst(IczEndBossInstance boss, int ticks) {
            var origins = new ArrayList<Integer>();
            var renderer = mocks.mock(PatternSpriteRenderer.class);
            renderManager = mocks.mock(ObjectRenderManager.class);
            when(renderManager.getRenderer(Sonic3kObjectArtKeys.ICZ_END_BOSS)).thenReturn(renderer);
            when(renderer.isReady()).thenReturn(true);
            doAnswer(call -> {
                origins.add(call.getArgument(1, Integer.class));
                return null;
            })
                    .when(renderer).drawFrameIndexWithPaletteBase(anyInt(), anyInt(), anyInt(),
                            anyBoolean(), anyBoolean(), anyInt());
            // Outer puffs draw later. Check the exposed side over the entire jet.
            var commands = new ArrayList<com.openggf.graphics.GLCommand>();
            for (int i = 0; i < ticks; i++) {
                boss.appendRenderCommands(commands, RenderPriority.fromS3kWord(0x80));
                step(1);
            }
            return origins;
        }

        void step(int count) {
            for (int i = 0; i < count; i++) {
                cues.clear();
                objects.update(camera.getX(), player, List.of(), ++frame, false);
                objects.refreshPostCameraRenderState();
            }
        }

        void until(BooleanSupplier condition, int budget) {
            while (!condition.getAsBoolean() && budget-- > 0) step(1);
            assertTrue(condition.getAsBoolean(), () -> "encounter stalled at tick %d, camera %04x/%04x"
                    .formatted(frame, camera.getX(), camera.getY()));
        }

        int nextCue(Sonic3kSfx cue, int budget) {
            step(1);
            until(() -> cues.contains(cue.id), budget);
            return frame;
        }
    }
}
