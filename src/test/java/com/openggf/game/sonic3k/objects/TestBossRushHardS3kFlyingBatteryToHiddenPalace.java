package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.bosses.LrzMinibossInstance;
import com.openggf.game.sonic3k.runtime.HpzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.LrzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.SozZoneRuntimeState;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockStatic;

/** Run the live slot graphs. Supply player positions and contacts at the owners' actual openings. */
class TestBossRushHardS3kFlyingBatteryToHiddenPalace {
    private final List<Integer> sounds = new ArrayList<>();
    private final TestObjectServices services = new TestObjectServices() {
        private final LevelState timer = new LevelGamestate();
        private final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> player, List::of);
        @Override public ObjectPlayerQuery playerQuery() { return players; }
        @Override public LevelState levelGamestate() { return timer; }
        @Override public void playSfx(int id) { sounds.add(id); }
    };
    private TestablePlayableSprite player;
    private ObjectManager objects;
    private int tick;
    private Runnable afterObjects = () -> {};

    private void setup(boolean hard, String character, int x, int y) {
        var config = SonicConfigurationService.createStandalone();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 320);
        config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 224);
        var camera = new Camera(config);
        player = new TestablePlayableSprite(character, (short) x, (short) y);
        position(x + 160, y + 160);
        camera.setFocusedSprite(player);
        // Focusing copies the sprite's top-left into the camera. Publish
        // the native arena coordinates after selecting the player.
        camera.setX((short) x);
        camera.setY((short) y);
        camera.setMaxY((short) y);
        var policy = GameplayRunPolicy.isolatedAct();
        services.withRunPolicy(hard ? policy.withHardBosses() : policy)
                .withConfiguration(config).withGameModule(new Sonic3kGameModule())
                .withGameState(new GameStateManager()).withCamera(camera).withKosinskiModuleQueue(null)
                .withAudioManager(AudioManager.createSilent());
        BossExplosionAnimationRom.supplyIfMissing(services);
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.enforceSlotLimit();
        objects.reset(x);
    }

    private void position(int x, int y) {
        player.setCentreX((short) x);
        player.setCentreY((short) y);
    }

    private void step(int frames) {
        for (int i = 0; i < frames; i++) {
            objects.update(services.camera().getX(), player, List.of(), ++tick, false);
            afterObjects.run();
        }
    }

    private int count(Sonic3kSfx sound) {
        return Collections.frequency(sounds, sound.id);
    }

    private void until(BooleanSupplier predicate, int budget, String event) {
        while (!predicate.getAsBoolean() && budget-- > 0) step(1);
        assertTrue(predicate.getAsBoolean(), () -> "Missing " + event + " by tick " + tick);
    }

    @AfterEach
    void resetCamera() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void plungerBaitsTheTerminalAndSteppingOffDuringTheFeintDoesNotRedirectIt(boolean hard) {
        setup(hard, "tails", 0x2E20, 0x540);
        var boss = objects.createDynamicObjectAtSlot(() -> new FbzMinibossInstance(
                new ObjectSpawn(0x2F00, 0x5E0, Sonic3kObjectIds.FBZ_MINIBOSS, 0, 0, false, 0)), 10);
        step(2);
        var plunger = objects.activeObjectsOfType(FbzMinibossPlungerChild.class).getFirst();
        int hits = hard ? 7 : 6;
        boss.onPlayerAttack(player);
        assertEquals(hits, boss.remainingHits());
        position(plunger.getX(), plunger.getY() - 24);
        plunger.onStandingContact(player, true);
        until(() -> "ACTIVE".equals(boss.phaseName()), 140, "plunger start");
        until(() -> boss.remainingHits() == 1, 4000, "terminal strikes");
        assertEquals(hits - 1, boss.scriptedImpactCount());
        assertFalse(boss.publishScriptedTerminalImpact(), "one impact per flash");
        if (hard) {
            until(() -> count(Sonic3kSfx.BOSS_ACTIVATE) > 0, 600, "false lock");
            plunger.onStandingContact(player, false);
            position(plunger.getX() - 64, player.getCentreY());
            step(41);
            assertEquals(0, count(Sonic3kSfx.MECHA_SPARK));
            assertEquals(1, boss.remainingHits());
            step(1);
            assertEquals(1, count(Sonic3kSfx.MECHA_SPARK));
        }
        until(boss::isDefeated, 600, "final plunger strike");
        assertEquals(hits, boss.scriptedImpactCount());
        assertEquals(hard ? 1 : 0, count(Sonic3kSfx.BOSS_ACTIVATE));
        step(64);
        assertTrue(boss.isPersistent(), "the end sign must stay for the results handoff");
        assertFalse(boss.isSolidFor(player), "the converted slot no longer carries the player");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void laserCountsSevenRealBeamsAndReleasesTheCorridorAfterBothEscapeWaits(boolean hard) {
        setup(hard, "knuckles", 0x2AA0, 0x5E0);
        var boss = objects.createDynamicObjectAtSlot(() -> new Fbz2SubbossInstance(
                new ObjectSpawn(0x2B40, 0x5F0, Sonic3kObjectIds.FBZ2_SUBBOSS, 0, 0, false, 0)), 10);
        until(() -> boss.phase() == Fbz2SubbossInstance.Phase.ACTIVE, 150, "first charge");
        int firstCharge = 0;
        for (int remaining = 7; remaining > 0; remaining--) {
            boss.onPlayerAttack(player);
            assertEquals(remaining, boss.cyclesRemaining(), "body contact cannot clear a cycle");
            int start = tick;
            if (hard && remaining == 1) {
                until(() -> count(Sonic3kSfx.MECHA_SPARK) == 1, 200, "last aim cue");
                int held = boss.getX();
                step(12);
                assertEquals(held, boss.getX());
                step(1);
                assertNotEquals(held, boss.getX());
            }
            until(() -> boss.controlBit(Fbz2SubbossInstance.CONTROL_LASER_READY), 240, "aim lock");
            if (remaining == 7) firstCharge = tick - start;
            else assertEquals(firstCharge - (hard ? 23 : 0), tick - start, "only recharge shortens");
            int lock = boss.getX();
            step(63);
            assertEquals(7 - remaining, count(Sonic3kSfx.BOSS_LASER));
            step(1);
            assertEquals(8 - remaining, count(Sonic3kSfx.BOSS_LASER));
            assertEquals(lock, boss.getX());
            int expected = remaining - 1;
            until(() -> boss.cyclesRemaining() == expected, 66, "beam completion");
        }
        assertTrue(boss.isDefeated());
        assertEquals(hard ? 1 : 0, count(Sonic3kSfx.MECHA_SPARK));
        step(191);
        assertFalse(boss.controlBit(Fbz2SubbossInstance.CONTROL_RELEASE_SOLIDS));
        step(1);
        assertTrue(boss.controlBit(Fbz2SubbossInstance.CONTROL_RELEASE_SOLIDS));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void hangMobileFiresFromTheApexThenStillRecentresOnDefeat(boolean hard) {
        exerciseHangMobile(hard, "sonic");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void automaticKnucklesBurstsLeaveTheFinalHangMobileSwingClear() {
        exerciseHangMobile(true, "knuckles");
    }

    private void exerciseHangMobile(boolean hard, String runner) {
        setup(hard, runner, 0x2BA0, 0x5E0);
        if (runner.equals("knuckles")) services.withKosinskiModuleQueue(new KosinskiModuleQueue());
        player.setAirForTest(true);
        var boss = objects.createDynamicObjectAtSlot(() -> new FbzEndBossInstance(
                new ObjectSpawn(0x2C40, 0x620, Sonic3kObjectIds.FBZ_END_BOSS, 0, 0, false, 0)), 10);
        until(() -> boss.getCollisionFlags() != 0, 150, "descent");
        int hits = hard ? 9 : 8;
        assertEquals(hits, boss.getState().hitCount);
        for (int left = hits - 1; left >= 1; left--) {
            boss.onPlayerAttack(player, null);
            boss.onPlayerAttack(player, null);
            assertEquals(left, boss.getState().hitCount);
            step(31);
            assertEquals(0, boss.getCollisionFlags());
            step(1);
            assertNotEquals(0, boss.getCollisionFlags());
        }
        if (hard) {
            until(() -> count(Sonic3kSfx.CHARGING) == 1, 300, "offset nozzle");
            assertEquals(0x80, boss.angle());
            assertEquals(16, Math.abs(boss.weapon().getX() - boss.getX()));
            int high = boss.getY();
            step(22);
            assertEquals(high, boss.getY());
            step(1);
            assertEquals(9, objects.activeObjectsOfType(FbzEndBossFlameChild.class).size());
            until(() -> boss.angle() == 0, 62, "low swing");
            assertTrue(boss.getY() > high);
            assertTrue(objects.activeObjectsOfType(FbzEndBossFlameChild.class).stream()
                    .anyMatch(flame -> flame.getCollisionFlags() != 0));
        }
        assertEquals(hard ? 1 : 0, count(Sonic3kSfx.CHARGING));
        boss.onPlayerAttack(player, null);
        until(() -> boss.phase() == FbzEndBossInstance.Phase.DEFEAT_EXPLOSIONS, 132, "recentering");
        assertTrue(boss.isDefeated());
        assertEquals(0, boss.angle());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_3K)
    void golemCanBeLuredIntoTheSandAndOnlyDepthEndsTheFight(boolean hard) {
        setup(hard, "sonic", 0x4280, 0x920);
        services.zoneRuntimeRegistry().install(new SozZoneRuntimeState(0, PlayerCharacter.SONIC_ALONE));
        var golem = objects.createDynamicObjectAtSlot(() -> new SozMinibossInstance(
                new ObjectSpawn(0x439D, 0x9F7, 0x97, 0, 0, false, 0)), 10);
        position(0x4360, 0x9EC);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            // Flat approach and a pit on the left. The golem still owns
            // its centre, radius changes, gravity and defeat-depth test.
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(invocation -> {
                        int x = invocation.getArgument(0);
                        int y = invocation.getArgument(1);
                        int radius = invocation.getArgument(2);
                        return x < 0x4200 ? TerrainCheckResult.noCollision()
                                : new TerrainCheckResult(0xA00 - y - radius, (byte) 0, 0);
                    });
            until(golem::vulnerable, 700, "golem wakeup");
            position(0x41D0, 0x9EC);
            until(() -> golem.routine() == 22, 100, "first leap");
            until(() -> golem.routine() == 12, 100, "takeoff");
            int from = golem.getX();
            step(16);
            assertEquals(hard ? 26 : 24, from - golem.getX(), 1);
            if (hard) {
                until(() -> count(Sonic3kSfx.BOSS_ACTIVATE) == 1, 2000, "lip feint");
                int x = golem.getX();
                int y = golem.getY();
                assertTrue(x >= 0x4200 && x < 0x4250);
                step(8);
                assertTrue(golem.getY() < y);
                step(9);
                assertEquals(x, golem.getX());
                assertEquals(y, golem.getY());
                assertEquals(22, golem.routine());
            }
            assertFalse(services.gameState().isBossDefeatConfirmedThisStep());
            until(golem::playingDefeat, 2200, "sand depth");
            assertTrue(golem.getX() < 0x4200 && golem.getY() >= 0xA10);
            assertTrue(services.gameState().isBossDefeatConfirmedThisStep());
            assertEquals(hard ? 1 : 0, count(Sonic3kSfx.BOSS_ACTIVATE));
        }
    }

    @ParameterizedTest
    @CsvSource({"false,sonic,-64", "true,sonic,-67", "true,knuckles,-134"})
    @RequiresRom(SonicGame.SONIC_3K)
    void walkingWallAllowsMissesAndFiresOnceAfterTheLastDoubleWarning(
            boolean hard, String runner, int velocity) {
        setup(hard, runner, 0x5100, 0x660);
        var zone = new SozZoneRuntimeState(1, runner.equals("knuckles")
                ? PlayerCharacter.KNUCKLES : PlayerCharacter.SONIC_ALONE);
        services.zoneRuntimeRegistry().install(zone);
        var boss = objects.createDynamicObjectAtSlot(() -> new SozEndBossInstance(
                new ObjectSpawn(0x5250, 0x6D8, 0x98, 0, 0, false, 0)), 10);
        // Drive the same wall owner and delay words as Sonic3kSOZEvents.
        int[] delays = new int[17];
        for (int i = 0; i < delays.length; i++) delays[i] = boss.word(0x56AD2 + i * 2) & 0xFFFF;
        var events = zone.events();
        afterObjects = () -> events.bossWall().tick(events, zone.sandCorkBackgroundFlag() != 0, delays);
        until(() -> boss.xVelocity() < 0, 80, "walking wall");
        assertEquals(velocity, boss.xVelocity());
        boss.onPlayerAttack(player, null);
        assertEquals(8, boss.getCollisionProperty(), "the closed pilot must reject hits");
        if (hard) {
            int left = boss.getX();
            for (int i = 0; i < 2400 && boss.xVelocity() < 0; i++) {
                step(1);
                left = Math.min(left, boss.getX());
                assertEquals(boss.getX(), zone.events().bossX());
            }
            assertEquals(0x50C0, left, "leave the approach open");
            assertTrue(boss.xVelocity() > 0);
            until(() -> boss.xVelocity() < 0, 360, "another approach after a miss");
        }
        until(() -> count(Sonic3kSfx.CHARGING) > 0, 300, "first charge");
        for (int left = 7; left > 0; left--) {
            position(boss.getX() - 40, boss.getY() - 20);
            boss.openShell(player);
            step(16);
            boss.onPlayerAttack(player, null);
            step(31);
            boss.onPlayerAttack(player, null);
            assertEquals(left, boss.getCollisionProperty(), "flash still protects the pilot");
            step(1);
            assertNotEquals(0, boss.getCollisionFlags());
            until(() -> !boss.shellOpen(), 512, "wall recovery");
            step(1);
            assertEquals(0, boss.getCollisionFlags());
        }
        if (hard) {
            sounds.clear();
            until(() -> count(Sonic3kSfx.CHARGING) == 1, 80, "first warning");
            until(() -> count(Sonic3kSfx.CHARGING) == 2, 24, "second warning");
            assertEquals(0, count(Sonic3kSfx.LASER));
            until(() -> count(Sonic3kSfx.LASER) == 1, 200, "real projectile");
            assertEquals(1, objects.activeObjectsOfType(SozEndBossChild.class).stream()
                    .filter(child -> child.getSpawn().subtype() == SozEndBossChild.PROJECTILE).count());
        }
        position(boss.getX() - 40, boss.getY() - 20);
        boss.openShell(player);
        if (hard) {
            // The event just closed the wall. The pilot's published touch
            // is still live until the next object pass.
            until(() -> !boss.shellOpen(), 512, "last recovery");
        } else {
            step(16);
        }
        assertNotEquals(0, boss.getCollisionFlags());
        boss.onPlayerAttack(player, null);
        step(1);
        assertTrue(boss.playingDefeat());
        assertTrue(services.gameState().isBossDefeatConfirmedThisStep());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void drillStillOpensAfterItsHarmfulDropAndCanBeFinishedOnTheLastSlam(boolean hard) {
        setup(hard, "knuckles", 0x2C00, 0x710);
        services.zoneRuntimeRegistry().install(new LrzZoneRuntimeState(
                Sonic3kZoneIds.ZONE_LRZ, 0, PlayerCharacter.KNUCKLES));
        var drill = objects.createDynamicObjectAtSlot(() -> new LrzMinibossInstance(
                new ObjectSpawn(0x2CA0, 0x880, 0x9D, 0, 0, false, 0)), 10);
        position(0x2C08, 0x7B4);
        until(() -> drill.getState().xVel < 0, 850, "tracking");
        assertEquals(hard ? -0x233 : -0x200, drill.getState().xVel);
        int hits = hard ? 8 : 6;
        assertEquals(hits, drill.getState().hitCount);
        for (int left = hits; left > 1; left--) {
            until(() -> drill.getCollisionFlags() == 0xB5, 1000, "hurt-only descent");
            if (hard) {
                assertTrue(drill.getX() >= 0x2C50 && drill.getX() <= 0x2CF0);
                drill.onPlayerAttack(player, null);
                assertEquals(left, drill.getState().hitCount);
            }
            until(() -> drill.isSolidFor(player), 8, "low drill");
            assertEquals(6, drill.getCollisionFlags());
            drill.onPlayerAttack(player, null);
            step(31);
            drill.onPlayerAttack(player, null);
            assertEquals(left - 1, drill.getState().hitCount);
            step(1);
            assertEquals(6, drill.getCollisionFlags());
            assertTrue(drill.isSolidFor(player));
        }
        if (hard) {
            until(() -> count(Sonic3kSfx.BOSS_ACTIVATE) == 1, 1000, "false stop");
            int stop = drill.getX();
            position(0x2D30, 0x7B4);
            step(15);
            assertEquals(stop, drill.getX());
            until(() -> count(Sonic3kSfx.MECHA_SPARK) == 1, 33, "final lock");
            assertTrue(drill.getX() > stop);
            int lock = drill.getX();
            position(0x2C08, 0x7B4);
            step(32);
            assertEquals(lock, drill.getX());
            assertEquals(0xB5, drill.getCollisionFlags());
        }
        until(() -> drill.getCollisionFlags() == 0xB5, 1000, "last drop");
        until(() -> drill.isSolidFor(player), 8, "last opening");
        assertEquals(hard ? 1 : 0, count(Sonic3kSfx.BOSS_ACTIVATE));
        drill.onPlayerAttack(player, null);
        step(1);
        assertTrue(drill.isDefeated());
        assertFalse(drill.isSolidFor(player));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_3K)
    void floatingMinesScoreAllFourteenContactsAcrossTheLivePlatformStream(boolean hard) {
        setup(hard, "sonic", 0xA00, 0x540);
        var zone = new LrzZoneRuntimeState(Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ, 0, PlayerCharacter.SONIC_ALONE);
        services.zoneRuntimeRegistry().install(zone);
        zone.setBackgroundRoutine(0x0C);
        objects.createDynamicObjectAtSlot(LrzBossLavaSurfaceObjectInstance::new, 8);
        var boss = objects.createDynamicObjectAtSlot(LrzEndBossObjectInstance::new, 10);
        var lava = zone.bossAct();
        lava.publishEntryPlatformReady();
        until(() -> boss.getCollisionFlags() == 0xB8, 130, "first rise");
        assertEquals(14, boss.hitsRemaining());
        int rise = tick;
        until(() -> (lava.streamDirection() & 255) != 0, 40, "first stream");
        assertEquals(hard ? 33 : 35, tick - rise);
        int launched = 0;
        int remaining = 14;
        List<Integer> launchOffsets = new ArrayList<>();
        for (int budget = 5000; !boss.defeated() && budget > 0; budget--) {
            step(1);
            objects.refreshPostCameraRenderState();
            if (count(Sonic3kSfx.BOSS_PROJECTILE) > launched) {
                launched++;
                launchOffsets.add(lava.driftClock());
            }
            if (boss.hitsRemaining() == remaining) continue;
            assertEquals(--remaining, boss.hitsRemaining());
            assertTrue(boss.hitPending());
            assertFalse(boss.publishMineHit(), "a second mine cannot stack damage during a flash");
            if (remaining == 1 || remaining == 0) {
                assertEquals(hard ? 1 : 0, count(Sonic3kSfx.CHARGING));
                assertTrue(objects.activeObjectsOfType(LrzBossPlatformObjectInstance.class).stream()
                        .anyMatch(platform -> platform.isSolidFor(player)
                                && platform.getX() >= 0xA00 && platform.getX() < 0xB40));
            }
        }
        assertEquals(0, remaining, "only drifting mines can debit the boss");
        assertTrue(boss.playingDefeat());
        assertTrue(lava.backgroundExitRequested());
        assertEquals(List.of(hard ? 112 : 128, hard ? 224 : 240, hard ? 352 : 336), launchOffsets.subList(0, 3));
        assertEquals(hard ? 288 : 240, launchOffsets.get(13).intValue());
        assertEquals(5, count(Sonic3kSfx.BOSS_MAGMA));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @RequiresRom(SonicGame.SONIC_3K)
    void duelOffersTheBackOfTheCommittedGlideAndKeepsTheSurrender(boolean hard) {
        setup(hard, "sonic", 0x10E0, 0x380);
        services.withKosinskiModuleQueue(new KosinskiModuleQueue());
        services.zoneRuntimeRegistry().install(new HpzZoneRuntimeState(
                Sonic3kZoneIds.ZONE_HPZ, 1, PlayerCharacter.SONIC_ALONE));
        var placement = objects.createDynamicObjectAtSlot(() -> new CutsceneKnucklesHpzInstance(
                new ObjectSpawn(0x11F0, 0x42C, Sonic3kObjectIds.CUTSCENE_KNUCKLES, 0x28, 0, false, 0)), 10);
        position(0x1120, 0x380);
        step(3);
        assertTrue(placement.isDestroyed());
        var duel = objects.activeObjectsOfType(CutsceneKnucklesHpzInstance.class).getFirst();
        int hits = hard ? 10 : 8;
        assertEquals(hits, duel.collisionPropertyForTest());
        until(() -> duel.routineForTest() == 0x14, 440, "first dash");
        int start = duel.getX();
        step(4);
        assertEquals(hard ? 35 : 32, start - duel.getX());
        until(() -> duel.routineForTest() == 0, 70, "dash reaches the left wall");

        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(invocation -> new TerrainCheckResult(
                            0x42C - invocation.<Integer>getArgument(1), (byte) 0, 0));
            // Attacks from above knock him back to the wall for another
            // jump. A rear hit instead knocks him into the dash lane.
            player.setAnimationId(2);
            position(duel.getX() + 8, duel.getY() - 18);
            step(2);
            assertEquals(hits - 1, duel.collisionPropertyForTest());
            for (int left = hits - 1; left > 0; left--) {
                position(0x11E0, 0x42C);
                if (hard && left == 1) {
                    until(() -> duel.routineForTest() == 0x12, 50, "final dash windup");
                    step(60);
                    assertEquals(2, duel.routineForTest(), "guard instead of releasing the dash");
                    assertTrue(duel.dustSuppressed());
                    position(0x10E0, 0x380);
                    step(32);
                    assertEquals(8, duel.routineForTest());
                }
                until(() -> duel.routineForTest() == 0x0C, 100, "glide");
                if (hard && left == 1) {
                    int takeoff = duel.getX();
                    step(15);
                    assertEquals(0x0C, duel.routineForTest(), "no turn after crossing the player");
                    assertEquals(takeoff + 60, duel.getX());
                }
                if (left == 1) position(duel.getX() - 8, duel.getY());
                else position(duel.getX() + 8, duel.getY() - 18);
                step(1);
                assertEquals(left - 1, duel.collisionPropertyForTest());
            }
            assertTrue(duel.playingDefeat());
            assertTrue(services.gameState().isBossDefeatConfirmedThisStep());
            until(() -> duel.routineForTest() == 0x1C, 160, "surrender and ceiling collapse");
            assertEquals(CutsceneKnucklesHpzInstance.SET_GRAB, duel.mappingSetForTest());
        }
    }
}
