package com.openggf.game.sonic2.kis2;

import com.openggf.data.RetailRomRevision;
import com.openggf.data.Rom;
import com.openggf.game.internal.RingCollectionPolicy;
import com.openggf.game.internal.RetailScoreAdditionPolicy;
import com.openggf.game.internal.ScoreAdditionPolicy;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.Sonic2RevisionProfile;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.MonitorObjectInstance;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

@RequiresRom(SonicGame.SONIC_2)
class TestKis2RetailRevisionIsolation {
    @Test void attachedRev00DoesNotReplaceTheLockOnProgramsOwnBehavior() throws Exception {
        var baseline = com.openggf.tests.RomTestUtils.ensureSonic2RomAvailable().toPath().toAbsolutePath();
        String explicit = System.getProperty("sonic2.rev00.rom.path");
        var path = explicit == null ? baseline.resolveSibling("s2-r0.gen") : java.nio.file.Path.of(explicit);
        if (explicit == null) assumeTrue(java.nio.file.Files.isRegularFile(path), "Original REV00 image is optional");
        try (var rom = new Rom()) {
            assertTrue(rom.open(path.toString()));
            var stock = new Sonic2GameModule();
            stock.bindRetailRom(rom);
            assertEquals(RetailRomRevision.S2_REV00, stock.retailRevision());
            assertNotNull(stock.getGameService(RingCollectionPolicy.class));
            assertNotNull(stock.getGameService(ScoreAdditionPolicy.class));
            var lockOn = new Kis2GameModule(stock, mock(PatchContext.class));
            assertSame(Sonic2RevisionProfile.COMPATIBLE, lockOn.getGameService(Sonic2RevisionProfile.class));
            assertNull(lockOn.getGameService(RingCollectionPolicy.class));
            assertSame(RetailScoreAdditionPolicy.SCORE_LIVES, lockOn.getGameService(ScoreAdditionPolicy.class));
            assertEquals(RetailRomRevision.S2_REV00, lockOn.getGameService(RetailRomRevision.class));
            assertSame(Kis2Rules.RULES, lockOn.getPolicies().rules());
            assertTrue(stock.getGameService(Sonic2RevisionProfile.class).isRev00());
        }
    }

    @Test
    void lockOnMonitorAcceptsTheTwoNativeGlideAttackStates() {
        var stock = new Sonic2GameModule();
        var lockOn = new Kis2GameModule(stock, mock(PatchContext.class));
        assertEquals(-0x68, touchMonitor(lockOn.createObjectRegistry(), 1));
        assertEquals(-0x68, touchMonitor(lockOn.createObjectRegistry(), 3));
        assertEquals(0x68, touchMonitor(lockOn.createObjectRegistry(), 2));
        assertEquals(0x68, touchMonitor(stock.createObjectRegistry(), 1));
    }

    private static int touchMonitor(ObjectRegistry registry, int glideState) {
        var spawn = new ObjectSpawn(0x280, 0x380, Sonic2ObjectIds.MONITOR, 3, 0, false, 0);
        var monitor = (MonitorObjectInstance) registry.create(spawn);
        monitor.setServices(new StubObjectServices());
        var player = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        player.setAnimationId(Kis2Constants.ANIM_GLIDE);
        player.setDoubleJumpFlag(glideState);
        player.setYSpeed((short) 0x68);

        monitor.onTouchResponse(player, null, 1);
        return player.getYSpeed();
    }
}
