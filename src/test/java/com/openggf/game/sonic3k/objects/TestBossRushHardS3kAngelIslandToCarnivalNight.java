package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelGamestate;
import com.openggf.game.LevelState;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBladeSplash;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossTurbine;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossWaterColumn;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Local attack boundaries in real object slots. These are not input-driven clears. */
class TestBossRushHardS3kAngelIslandToCarnivalNight {
    private static final class Arena extends TestObjectServices {
        final ObjectManager objects;
        final Camera camera;
        final List<Integer> cues = new ArrayList<>();
        final ObjectPlayerQuery players = new ObjectPlayerQuery(() -> null, List::of);
        final LevelState timer = new LevelGamestate();
        ObjectRenderManager art;
        AbstractPlayableSprite lead;
        int tick;

        Arena(String character, boolean hard, int x, int y) {
            var config = SonicConfigurationService.createStandalone();
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 320);
            config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 224);
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            camera = new Camera(config);
            camera.setX((short) x);
            camera.setY((short) y);
            var policy = GameplayRunPolicy.isolatedAct();
            withRunPolicy(hard ? policy.withHardBosses() : policy);
            withConfiguration(config).withGameModule(new Sonic3kGameModule())
                    .withCamera(camera).withWaterSystem(new WaterSystem())
                    .withGameState(new GameStateManager()).withAudioManager(AudioManager.createSilent());
            objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, this);
            withDirectObjectManager(objects);
            objects.enableExecThenLoadPlacement();
            objects.enforceSlotLimit();
            objects.reset(x);
        }

        void admitArt(String key) {
            art = mock(ObjectRenderManager.class);
            var renderer = mock(PatternSpriteRenderer.class);
            when(renderer.isReady()).thenReturn(true);
            when(art.getRenderer(key)).thenReturn(renderer);
        }

        @Override public LevelState levelGamestate() { return timer; }
        @Override public ObjectPlayerQuery playerQuery() { return players; }
        @Override public ObjectRenderManager renderManager() { return art; }
        @Override public void playSfx(int id) { cues.add(id); }

        void advance(AbstractObjectInstance owner, int count) {
            for (int i = 0; i < count; i++) owner.update(++tick, lead);
        }

        void sweepUntil(int limit, BooleanSupplier condition) {
            for (int i = 0; i < limit && !condition.getAsBoolean(); i++) {
                objects.update(camera.getX(), lead, List.of(), ++tick, false);
            }
            assertTrue(condition.getAsBoolean(), () -> "object sweep stopped at " + tick);
        }

        void until(AbstractObjectInstance owner, int limit, BooleanSupplier condition) {
            for (int i = 0; i < limit && !condition.getAsBoolean(); i++) advance(owner, 1);
            assertTrue(condition.getAsBoolean(), () -> owner.getClass().getSimpleName()
                    + " did not reach attack boundary after tick " + tick + " at " + owner.getX() + "," + owner.getY());
        }
    }

    @AfterEach
    void clearBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private static ObjectSpawn spawn(int x, int y, int id) {
        return new ObjectSpawn(x, y, id, 0, 0, false, y);
    }

    private static void penultimateHit(AbstractBossInstance boss) {
        assertTrue(boss.acceptsPlayerAttack());
        boss.getState().hitCount = 2;
        boss.onPlayerAttack(null, null);
        boss.onPlayerAttack(null, null);
        assertEquals(1, boss.getState().hitCount);
        assertFalse(boss.acceptsPlayerAttack(), "the second touch must not bypass hit recovery");
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,6,256", "sonic,true,8,282", "tails,true,8,282", "knuckles,true,8,269"})
    void fireBreathTurnsOverTheNativeArenaAndCanDieDuringTheFeint(
            String character, boolean hard, int hits, int speed) {
        boolean knuckles = character.equals("knuckles");
        int left = knuckles ? 0x10C0 : 0x10E0;
        var arena = new Arena(character, hard, left, knuckles ? 0x440 : 0x290);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new AizMinibossInstance(
                spawn(left + 272, knuckles ? 0x420 : 0x289, Sonic3kObjectIds.AIZ_MINIBOSS)), 4);
        arena.until(boss, 800, () -> boss.getState().routine == 14);
        assertEquals(hits, boss.getState().hitCount);
        assertEquals(-speed, boss.getState().xVel);
        penultimateHit(boss);
        arena.until(boss, 130, () -> (boss.getState().renderFlags & 1) != 0);
        int pivot = boss.getX();
        arena.advance(boss, 12);
        assertEquals(hard, arena.cues.contains(Sonic3kSfx.ALARM.id));
        if (hard) {
            assertEquals(pivot, boss.getX());
            assertEquals(0, boss.getState().renderFlags & 1);
        } else {
            assertEquals(pivot - 12, boss.getX());
        }
        assertTrue(boss.acceptsPlayerAttack());
        boss.onPlayerAttack(null, null);
        arena.advance(boss, 1);
        assertTrue(boss.isDefeated());
        assertEquals(0, boss.getCollisionFlags());
    }

    @Test
    void fireBreathWarnsForFortyTwoUpdatesThenBurnsOnlyTheMarkedStrip() {
        var arena = new Arena("sonic", true, 0x10E0, 0x290);
        arena.admitArt(Sonic3kObjectArtKeys.AIZ_MINIBOSS_FLAME);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new AizMinibossInstance(
                spawn(0x11F0, 0x289, Sonic3kObjectIds.AIZ_MINIBOSS)), 4);
        var flame = arena.objects.createDynamicObjectAtSlot(
                () -> AizMinibossFlameChild.floorWarning(boss, 0x1180, 0x360), 5);
        for (int i = 0; i < 42; i++) {
            arena.advance(flame, 1);
            assertEquals(0, flame.getCollisionFlags());
        }
        boss.getState().renderFlags ^= 1;
        for (int i = 0; i < 18; i++) {
            arena.advance(flame, 1);
            assertEquals(0x1180, flame.getX());
            assertEquals(0x350, flame.getY());
            assertNotEquals(0, flame.getCollisionFlags());
        }
        arena.advance(flame, 1);
        assertEquals(0, flame.getCollisionFlags());
        assertTrue(flame.isDestroyed());
        var canceled = arena.objects.createDynamicObjectAtSlot(
                () -> AizMinibossFlameChild.floorWarning(boss, 0x1180, 0x360), 6);
        arena.advance(canceled, 43);
        assertNotEquals(0, canceled.getCollisionFlags());
        arena.art = null;
        assertEquals(0, canceled.getCollisionFlags(), "art loss must close the live hazard immediately");
        arena.advance(canceled, 1);
        assertTrue(canceled.isDestroyed());
        assertEquals(0, canceled.getCollisionFlags());
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,8", "sonic,true,10", "tails,true,10", "knuckles,true,9"})
    void waterfallKeepsTheFirstScrollAndSignalsTheLowFinalOpening(
            String character, boolean hard, int hits) {
        boolean knuckles = character.equals("knuckles");
        int left = knuckles ? 0x4100 : 0x4880;
        int base = knuckles ? 0x5DA : 0x15A;
        var arena = new Arena(character, hard, left, base);
        arena.admitArt(Sonic3kObjectArtKeys.AIZ_END_BOSS);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new AizEndBossInstance(
                spawn(left + 160, base + 0x46, Sonic3kObjectIds.AIZ_END_BOSS)), 4);
        arena.until(boss, 180, boss::acceptsPlayerAttack);
        assertEquals(hits, boss.getState().hitCount);
        penultimateHit(boss);
        arena.until(boss, 380, () -> boss.getState().routine == 12);
        int splashes = arena.objects.activeObjectsOfType(AizEndBossWaterfallChild.class).size();
        arena.advance(boss, 127);
        assertEquals(splashes + (hard ? 1 : 0),
                arena.objects.activeObjectsOfType(AizEndBossWaterfallChild.class).size());
        assertFalse(boss.acceptsPlayerAttack());
        if (hard) {
            int marked = left + 0x60 + (knuckles ? 0x58 : 0xA0);
            assertTrue(arena.objects.activeObjectsOfType(AizEndBossWaterfallChild.class).stream()
                    .anyMatch(cue -> cue.getX() == marked));
        }
        arena.advance(boss, 1);
        assertEquals(left + 0x60, arena.camera.getMinX());
        assertEquals(left + 0x100, arena.camera.getMaxX());
        assertEquals(2, boss.getState().routine);
        arena.until(boss, 15, boss::acceptsPlayerAttack);
        if (hard) assertTrue(Math.abs(base + 0x76 - boss.getY()) <= 1);
        arena.until(boss, 72, boss::isPropellerFireRequested);
        assertEquals(hard, boss.usesAlternatingArmPattern());
        boss.onPlayerAttack(null, null);
        arena.advance(boss, 1);
        assertTrue(boss.isDefeatSignal());
        assertFalse(boss.difficultyAttackIsLive());
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,128,128", "sonic,true,116,116", "knuckles,true,122,128"})
    void independentWaterfallTripsCanShortenOnlyAfterTheFullScroll(
            String character, boolean hard, int second, int third) {
        boolean knuckles = character.equals("knuckles");
        int left = knuckles ? 0x4100 : 0x4880;
        int base = knuckles ? 0x5DA : 0x15A;
        var arena = new Arena(character, hard, left, base);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new AizEndBossInstance(
                spawn(left + 160, base + 0x46, Sonic3kObjectIds.AIZ_END_BOSS)), 4);
        arena.until(boss, 580, () -> boss.getState().routine == 12);
        arena.advance(boss, 128);
        assertEquals(2, boss.getState().routine);
        for (int steps : new int[]{second, third}) {
            arena.until(boss, 520, () -> boss.getState().routine == 14);
            arena.advance(boss, steps - 1);
            assertEquals(14, boss.getState().routine);
            assertFalse(boss.acceptsPlayerAttack());
            arena.advance(boss, 1);
            assertEquals(2, boss.getState().routine);
            assertEquals(left + 0x100, arena.camera.getMaxX());
        }
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,6", "sonic,true,8", "tails,true,8", "knuckles,true,8"})
    void hydrocityMirrorsOneDiveAndCallsInAllFourRockets(String character, boolean hard, int hits) {
        var arena = new Arena(character, hard, 0x3680, 0x390);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new HczMinibossInstance(
                spawn(0x3720, 0x580, Sonic3kObjectIds.HCZ_MINIBOSS)), 4);
        boss.onPlayerAttack(null, null);
        assertEquals(0, boss.getCollisionFlags());
        arena.advance(boss, 1);
        arena.camera.setY((short) 0x638);
        arena.until(boss, 140, boss::acceptsPlayerAttack);
        assertEquals(hits, boss.getState().hitCount);
        assertEquals(4, arena.objects.activeObjectsOfType(HczMinibossInstance.RocketChild.class).size());
        penultimateHit(boss);
        arena.until(boss, 420, () -> boss.getState().routine == 12);
        assertEquals(hard ? 0x3780 : 0x36C0, boss.getX());
        assertEquals(hard ? 0x466 : 0x400, boss.getState().yVel);
        int rockets = boss.getCustomFlag(0x38)
                & HczMinibossInstance.FLAG38_ROCKETS_ACTIVE;
        assertEquals(hard, rockets == 0);
        if (hard) {
            arena.until(boss, 60, () -> arena.cues.contains(Sonic3kSfx.ALARM.id));
            int markedY = boss.getY();
            arena.advance(boss, 27);
            assertEquals(markedY, boss.getY());
            assertEquals(0, boss.getState().yVel);
            arena.advance(boss, 1);
            assertEquals(0x466, boss.getState().yVel);
        }
        boss.onPlayerAttack(null, null);
        assertTrue(boss.isDefeated());
        assertEquals(0, boss.getCollisionFlags());
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,8,256,960", "sonic,true,10,282,870", "tails,true,10,282,870",
            "knuckles,true,9,269,900"})
    void hydrocityKeepsTheFullLiftAndReturnsToCentreAfterAMissedColumn(
            String character, boolean hard, int hits, int speed, int patrolTicks) {
        boolean knuckles = character.equals("knuckles");
        int left = knuckles ? 0x4540 : 0x4000;
        int top = knuckles ? 0x2B8 : 0x738;
        int origin = left + 200;
        var arena = new Arena(character, hard, left, top);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new HczEndBossInstance(
                spawn(origin, top - 80, Sonic3kObjectIds.HCZ_END_BOSS)), 4);
        arena.until(boss, 380, () -> boss.getState().routine == 4);
        assertEquals(hits, boss.getState().hitCount);
        var turbine = arena.objects.activeObjectsOfType(HczEndBossTurbine.class).getFirst();
        arena.advance(turbine, 1);
        penultimateHit(boss);
        if (hard) {
            arena.until(boss, 64, () -> arena.cues.contains(Sonic3kSfx.SPLASH.id));
            assertFalse(boss.isPropellerActive());
            assertEquals(1, arena.objects.activeObjectsOfType(HczEndBossBladeSplash.class).size());
            assertTrue(arena.objects.activeObjectsOfType(HczEndBossWaterColumn.class).isEmpty());
            arena.advance(boss, 23);
            assertFalse(boss.isPropellerActive());
        }
        arena.until(boss, 64, boss::isPropellerActive);
        assertEquals(origin + (knuckles && hard ? 24 : 0), boss.getX());
        arena.advance(turbine, 1);
        for (int i = 0; i < 165; i++) {
            arena.advance(boss, 1);
            assertTrue(boss.isPropellerActive());
            turbine.update(arena.tick, null);
        }
        assertEquals(1, arena.objects.activeObjectsOfType(HczEndBossWaterColumn.class).size());
        arena.until(boss, 385, () -> boss.getState().routine == 12);
        assertEquals(origin, boss.getX());
        assertEquals(-speed, boss.getState().xVel);
        int launches = 0;
        for (int i = 0; i < patrolTicks; i++) {
            arena.advance(boss, 1);
            if (boss.isBladeFireSignal()) {
                launches++;
                boss.clearBladeFireSignal();
            }
            assertTrue(Math.abs(boss.getX() - origin) <= 160);
        }
        assertEquals(8, launches);
        assertEquals(origin, boss.getX());
        assertTrue(boss.isPropellerActive());
        assertEquals(hard ? 1 : 0, arena.objects.activeObjectsOfType(HczEndBossBladeSplash.class).size());
        boss.onPlayerAttack(null, null);
        arena.advance(boss, 1);
        assertTrue(boss.isDefeatSignal());
        assertEquals(0, boss.getCollisionFlags());
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,6", "sonic,true,8", "tails,true,8", "knuckles,true,8"})
    void tunnelbotMarksTwoSectionsAndKeepsTheNativeReturn(String character, boolean hard, int hits) {
        var arena = new Arena(character, hard, 0x2E00, 0xE10);
        boolean knuckles = character.equals("knuckles");
        if (knuckles) {
            arena.lead = mock(AbstractPlayableSprite.class);
            when(arena.lead.characterKey()).thenReturn(CharacterKey.KNUCKLES);
        }
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new MgzMinibossInstance(
                spawn(0x2EA0, 0xE70, Sonic3kObjectIds.MGZ_MINIBOSS)), 4);
        arena.advance(boss, 1);
        assertEquals(hits, boss.getState().hitCount);
        // Local end-of-tunnel setup. The owner chooses both sections and
        // runs its complete rumble, fall and character-dependent return.
        boss.getState().routine = 10;
        penultimateHit(boss);
        arena.advance(boss, 1);
        if (hard) {
            assertEquals(10, boss.getState().routine);
            assertEquals(1, arena.cues.stream().filter(id -> id == Sonic3kSfx.BIG_RUMBLE.id).count());
            arena.advance(boss, 32);
            assertEquals(2, arena.cues.stream().filter(id -> id == Sonic3kSfx.BIG_RUMBLE.id).count());
            assertTrue(Math.abs(boss.getX() - 0x2EA0) >= 64, "allow for the inner drill arm");
            int opposite = 2 * 0x2EA0 - boss.getX();
            assertTrue(arena.objects.getActiveObjects().stream().anyMatch(o ->
                    o.getX() == opposite && o.getY() == 0xE10 && !(o instanceof TouchResponseProvider)));
        }
        assertEquals(12, boss.getState().routine);
        arena.advance(boss, 127);
        assertEquals(12, boss.getState().routine);
        arena.advance(boss, 1);
        assertEquals(14, boss.getState().routine);
        if (hard) {
            for (var child : arena.objects.getActiveObjects()) {
                if (child instanceof TouchResponseProvider touch && touch.getCollisionFlags() == 0x84) {
                    assertTrue(Math.abs(child.getX() - 0x2EA0) >= 48);
                }
            }
        }
        arena.advance(boss, knuckles ? 24 : 112);
        assertEquals(18, boss.getState().routine);
        boss.onPlayerAttack(null, null);
        assertTrue(boss.isDefeated());
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,8", "sonic,true,9", "tails,true,9"})
    void marbleGardenRequiresTheAirFightAndFollowsTheFeintWithADescendingPass(
            String character, boolean hard, int hits) {
        var arena = new Arena(character, hard, 0x3C80, 0x660);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new MgzEndBossInstance(
                spawn(0x3D20, 0x668, Sonic3kObjectIds.MGZ_END_BOSS)), 4);
        arena.until(boss, 130, () -> boss.getState().routine == 0x30);
        assertEquals(hits, boss.getCollisionProperty());
        penultimateHit(boss);
        arena.advance(boss, 32);
        boss.onPlayerAttack(null, null);
        arena.advance(boss, 32);
        assertFalse(boss.isDefeated(), "the pre-collapse vehicle is still required");
        assertEquals(1, boss.getCollisionProperty());

        // Start at the last movement of the air sweep, before selecting an attack.
        boss.getState().x = 0x3E00;
        boss.getState().routine = 0x46;
        arena.advance(boss, 1);
        arena.until(boss, 240, () -> boss.getState().routine == 0x20);
        assertEquals(hard ? 2 : 1, arena.cues.stream().filter(id -> id == Sonic3kSfx.BOSS_ZOOM.id).count());
        int initialY = boss.getY();
        arena.advance(boss, 96);
        if (hard) {
            assertTrue(boss.getY() - initialY > 192);
            assertTrue(Math.abs(boss.getY() - arena.camera.getY() - 120) <= 2);
        } else {
            assertEquals(initialY, boss.getY());
        }
        assertTrue(boss.acceptsPlayerAttack());
        boss.onPlayerAttack(null, null);
        arena.advance(boss, 1);
        assertTrue(boss.isDefeated());
    }

    @ParameterizedTest
    @CsvSource({"false,8,512", "true,9,563"})
    void knucklesDrillSignalsItsLowStopThroughTheLiveTrail(boolean hard, int hits, int speed) {
        var arena = new Arena("knuckles", hard, 0x3D78, 0x28);
        var boss = arena.objects.createDynamicObjectAtSlot(() -> new MgzEndBossKnuxInstance(
                spawn(0x3E18, 0x28, Sonic3kObjectIds.MGZ_END_BOSS_KNUX)), 4);
        arena.sweepUntil(140, () -> boss.getState().routine == 2);
        assertEquals(hits, boss.getCollisionProperty());
        penultimateHit(boss);
        arena.sweepUntil(510, () -> boss.getState().routine == 12);
        assertFalse(arena.objects.activeObjectsOfType(MgzEndBossKnuxDrillTrail.class).isEmpty());
        assertEquals(-speed, boss.getState().yVel);
        assertEquals(hard, arena.cues.contains(Sonic3kSfx.ALARM.id));
        if (hard) {
            assertEquals(0, boss.getState().xVel);
            arena.sweepUntil(52, () -> boss.getY() <= 0xB8);
            int y = boss.getY();
            arena.advance(boss, 36);
            assertEquals(y, boss.getY());
            arena.advance(boss, 1);
            assertTrue(boss.getY() < y, "missing the opening must release the drill");
        }
        boss.onPlayerAttack(null, null);
        arena.advance(boss, 1);
        assertTrue(boss.isDefeated());
    }

    @ParameterizedTest
    @CsvSource({"sonic,false,512", "sonic,true,538", "tails,true,538", "knuckles,true,538"})
    void topProtectsTheLowerFloorAndStillNeedsFourOpenCoilImpacts(
            String character, boolean hard, int speed) {
        var arena = new Arena(character, hard, 0x3220, 0x240);
        var spawn = spawn(0x32C0, 0x290, Sonic3kObjectIds.CNZ_MINIBOSS);
        var top = arena.objects.createDynamicObjectAtSlot(() -> new CnzMinibossTopInstance(spawn), 6);
        arena.advance(top, 1);
        top.forceArenaCollisionForTest(0x32D0, 0x350);
        arena.advance(top, 1);
        assertEquals(hard ? 0 : 1, arena.objects.activeObjectsOfType(
                CnzMinibossBlockExplosionControllerChild.class).size());
        top.forceArenaCollisionForTest(0x32D0, 0x310);
        arena.advance(top, 1);
        assertEquals(hard ? 1 : 2, arena.objects.activeObjectsOfType(
                CnzMinibossBlockExplosionControllerChild.class).size());
        arena.until(top, 150, () -> top.getCurrentRoutineForTest() == 6);
        assertEquals(speed, top.getCurrentXVelForTest());
        assertEquals(speed, top.getCurrentYVelForTest());

        var boss = arena.objects.createDynamicObjectAtSlot(() -> new CnzMinibossInstance(spawn), 4);
        top.attachBossForTest(boss);
        for (int i = 0; i < 4; i++) {
            boss.forceOpenForTest();
            boss.onPlayerAttack(null, null);
            assertEquals(4 - i, boss.getRemainingHits(), "body touch cannot spend a top strike");
            int x = boss.getCentreX();
            int y = boss.getCentreY();
            if (i == 3) {
                top.forceTopMainForTest(x - 80, y, -speed, 0);
                arena.advance(top, 12);
                assertEquals(hard, arena.cues.contains(Sonic3kSfx.ALARM.id));
                if (hard) {
                    assertEquals(0, top.getCollisionFlags());
                    assertEquals(x - 80, top.getX());
                }
                arena.advance(top, 12);
                assertEquals(hard ? speed : -speed, top.getCurrentXVelForTest());
            }
            top.forceTopMainForTest(x - 36, y, speed, 0);
            arena.advance(top, 1);
            assertEquals(4 - i, boss.getRemainingHits());
            arena.advance(boss, i == 3 ? 1 : 32);
            assertEquals(3 - i, boss.getRemainingHits());
        }
        arena.advance(top, 2);
        assertTrue(top.isDestroyed(), "the fourth genuine impact retires the top");
    }
}
