package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestCnzMinibossHitOrder {
    private static final int X = 160, Y = 112;
    private GameRng rng;
    private TestablePlayableSprite lead;
    private ObjectManager manager;

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        rng = new GameRng(GameRng.Flavour.S3K);
        lead = new TestablePlayableSprite("sonic", (short) 16, (short) 16);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(lead);
        var services = new TestObjectServices().withRng(rng).withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withGameState(GameServices.gameState()).withAudioManager(AudioManager.createSilent());
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void topFirstWritesTheOpenCoilThenTheBaseHandlesDamageAfterItsNextRoutine() {
        var boss = placeBoss(8);
        var top = new CnzMinibossTopInstance(boss.getSpawn());
        top.attachBossForTest(boss);
        manager.addDynamicObjectAtSlot(top, 10);
        top.forceTopMainForTest(X - 36, Y, 0x200, 0);

        // loc_6E270 (sonic3k.asm:145705-145713) writes $44 on the top's turn.
        step();
        assertEquals(4, boss.getRemainingHits());
        assertTrue(boss.isOpenForTopHit());
        assertEquals(X - 34, top.getX());
        var registry = rewind();
        var pending = registry.capture();
        checkFirstHit(boss);
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(pending);
        var restored = manager.activeObjectsOfType(CnzMinibossInstance.class).getFirst();
        assertNotSame(boss, restored);
        checkFirstHit(restored);
    }

    private void checkFirstHit(CnzMinibossInstance boss) {
        // Obj_CNZMinibossStart (sonic3k.asm:144933-144942) calls the hit check after WaitHit.
        step();
        assertEquals(3, boss.getRemainingHits());
        assertTrue(boss.isOpenForTopHit());
        step();
        assertFalse(boss.isOpenForTopHit());
        assertEquals(3, boss.getRemainingHits());
        // AniRaw_CNZMinibossClosing (sonic3k.asm:145777-145778) skips the
        // parked pair and runs six four-turn pairs before its callback.
        advance(24);
        assertEquals(0x0C, boss.getCurrentRoutine());
        step();
        assertEquals(0x06, boss.getCurrentRoutine());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void theLastHitInstallsTheFadeWaitAndDoesNotReleaseDebrisUntilItsCallback() {
        var boss = lastOpening();
        boss.onTopPieceHitBase();
        assertFalse(boss.isDefeatedForChild());
        int score = GameServices.gameState().getScore();
        long before = rng.getSeed();
        step();
        assertTrue(boss.isDefeatedForChild());
        assertEquals(score + 1000, GameServices.gameState().getScore());
        var draws = new GameRng(GameRng.Flavour.S3K, before);
        int offset = draws.nextRaw();
        assertEquals(draws.getSeed(), rng.getSeed());
        assertInstanceOf(CnzMinibossBlockExplosionControllerChild.class, NativeSstSlotAccess.currentOwner(manager, 9));
        var explosion = manager.activeObjectsOfType(S3kBossExplosionChild.class).getFirst();
        assertEquals(boss.getX() + (offset & 0x3F) - 0x20, explosion.getX());
        assertEquals(boss.getY() + ((offset >>> 16) & 0x3F) - 0x20, explosion.getY());

        var registry = rewind();
        var fading = registry.capture();
        long expected = throughDebrisRelease();
        for (int i = 1; i < 31; i++) draws.nextRaw();
        assertEquals(draws.getSeed(), expected);
        assertEquals(score + 1000, GameServices.gameState().getScore());
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        registry.restore(fading);
        assertEquals(expected, throughDebrisRelease());
    }

    private long throughDebrisRelease() {
        // BossDefeated (sonic3k.asm:180905-180918) and Wait_FadeToLevelMusic
        // (sonic3k.asm:179747-179762) leave $3F for the next dispatch.
        advance(63);
        assertTrue(manager.activeObjectsOfType(CnzMinibossDebrisChild.class).isEmpty());
        step();
        var parts = manager.activeObjectsOfType(CnzMinibossDebrisChild.class);
        assertEquals(9, parts.size());
        var first = parts.stream().filter(p -> p.getSpawn().subtype() == 0).findFirst().orElseThrow();
        var base = manager.activeObjectsOfType(CnzMinibossInstance.class).getFirst();
        assertEquals(base.getCentreX() - 0x10, first.getX(), "the first dispatch only sets up the debris");
        assertEquals(base.getCentreY(), first.getY());
        step();
        assertEquals(base.getCentreX() - 0x11, first.getX());
        assertEquals(base.getCentreY() - 1, first.getY());
        advance(29);
        assertTrue(manager.activeObjectsOfType(CnzMinibossBlockExplosionControllerChild.class).isEmpty());
        return rng.getSeed();
    }

    @Test
    void aControllerWithNoFreeSlotsConsumesItsAttemptWithoutTakingRandomness() {
        int last = manager.getLastDynamicSlotExclusive() - 1;
        var controller = new CnzMinibossBlockExplosionControllerChild(X, Y);
        manager.addDynamicObjectAtSlot(controller, last);
        long before = rng.getSeed();
        advance(10);
        assertEquals(before, rng.getSeed());
        assertTrue(manager.activeObjectsOfType(S3kBossExplosionChild.class).isEmpty());
        assertSame(controller, NativeSstSlotAccess.currentOwner(manager, last));
        step();
        assertNull(NativeSstSlotAccess.currentOwner(manager, last));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void theTopAndOpenSparksStopContactBeforeVacatingTheirSlots() {
        var boss = lastOpening();
        var top = new CnzMinibossTopInstance(boss.getSpawn());
        top.attachBossForTest(boss);
        manager.addDynamicObjectAtSlot(top, 9);
        top.forceTopMainForTest(X - 36, Y, 0x200, 0);
        var coil = new CnzMinibossCoilInstance(boss.getSpawn());
        coil.attachBossForTest(boss);
        manager.addDynamicObjectAtSlot(coil, 10);
        var spark = new CnzMinibossSparkInstance(boss.getSpawn());
        spark.attachBossForTest(boss);
        manager.addDynamicObjectAtSlot(spark, 11);
        step();
        assertTrue(top.isSolidFor(lead));
        var draws = new GameRng(GameRng.Flavour.S3K, rng.getSeed());
        step();
        assertTrue(boss.isDefeatedForChild());
        assertFalse(top.isSolidFor(lead));
        assertEquals(0, top.getCollisionFlags());
        assertFalse(spark.publishesTouchResponseListEntryThisFrame());
        assertSame(top, NativeSstSlotAccess.currentOwner(manager, 9));
        assertNull(NativeSstSlotAccess.currentOwner(manager, 10), "coil deletes on this turn");
        assertSame(spark, NativeSstSlotAccess.currentOwner(manager, 11));
        assertEquals(0, NativeSstSlotAccess.currentOwner(manager, 12).getSpawn().subtype());
        assertEquals(6, NativeSstSlotAccess.currentOwner(manager, 13).getSpawn().subtype());
        draws.nextRaw();
        draws.nextRaw();
        assertEquals(draws.getSeed(), rng.getSeed());
        step();
        assertNull(NativeSstSlotAccess.currentOwner(manager, 9));
        assertNull(NativeSstSlotAccess.currentOwner(manager, 11));
    }

    private CnzMinibossInstance lastOpening() {
        var boss = placeBoss(8);
        for (int hit = 1; hit <= 3; hit++) {
            boss.forceOpenForTest();
            boss.onTopPieceHitBase();
            advance(32);
            assertEquals(4 - hit, boss.getRemainingHits());
        }
        boss.forceOpenForTest();
        return boss;
    }

    private CnzMinibossInstance placeBoss(int slot) {
        var boss = new CnzMinibossInstance(new ObjectSpawn(X, Y, Sonic3kObjectIds.CNZ_MINIBOSS, 0, 0, false, 0));
        manager.addDynamicObjectAtSlot(boss, slot);
        boss.forceOpenForTest();
        return boss;
    }

    private RewindRegistry rewind() {
        var registry = new RewindRegistry();
        registry.register(manager.rewindSnapshottable());
        registry.register(rng);
        return registry;
    }

    private void advance(int frames) {
        for (int i = 0; i < frames; i++) step();
    }

    private void step() {
        manager.update(0, lead, List.of(), 0, false, true, true);
        manager.refreshPostCameraRenderState();
    }
}
