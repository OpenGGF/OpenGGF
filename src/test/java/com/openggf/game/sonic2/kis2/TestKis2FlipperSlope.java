package com.openggf.game.sonic2.kis2;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.FlipperObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestKis2FlipperSlope {
    @Test
    void mirroredRightEdgeReadsBeyondTheLockOnSlopeTable(@TempDir Path temporary) throws IOException {
        var dump = Kis2TestRoms.lockOnDumpOrNull();
        assumeTrue(dump != null, "KiS2 lock-on dump required");
        // Obj86_UpwardsType loads the first table from the chip window.
        assertArrayEquals(new byte[]{0x45, (byte) 0xF9, 0, 0x32, 0x4B, 0x5E},
                dump.slice(0x324926, 6));

        var cart = dump.window(Kis2Constants.S2_WINDOW_START,
                Kis2Constants.S2_WINDOW_END - Kis2Constants.S2_WINDOW_START);
        var config = SonicConfigurationService.createStandalone(temporary);
        var stock = new Sonic2GameModule();
        var lockOn = new Kis2GameModule(stock, new PatchContext(id -> switch (id) {
            case KIS2 -> dump;
            case SK -> dump.window(0, Kis2Constants.SK_WINDOW_END);
            case S2 -> cart;
            default -> throw new IOException("This test supplies the three lock-on windows");
        }, config));
        var spawn = new ObjectSpawn(0x0200, 0x0180, Sonic2ObjectIds.FLIPPER, 0, 1, false, 0);
        try (var rom = Rom.fromReader(cart, "Sonic 2 cartridge")) {
            var stockFlipper = (FlipperObjectInstance) stock.createObjectRegistry().create(spawn);
            stockFlipper.setServices(new TestObjectServices().withGameModule(stock).withRom(rom));
            var lockOnFlipper = (FlipperObjectInstance) lockOn.createObjectRegistry().create(spawn);
            lockOnFlipper.setServices(new TestObjectServices().withGameModule(lockOn).withRom(rom));

            // With d0 equal to the full width, NOT.W + ADD.W produces $FFFF.
            int mirroredRightEdgeIndex = 0xFFFF >>> 1;
            assertEquals((int) (byte) 0xD8, stockFlipper.sampleSlopeByte(mirroredRightEdgeIndex));
            assertEquals(8, lockOnFlipper.sampleSlopeByte(mirroredRightEdgeIndex));
            assertEquals(7, lockOnFlipper.sampleSlopeByte(0));
        }
    }
}
