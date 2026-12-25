package com.openggf.game.sonic2.kis2;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.Sonic2ZoneFeatureProvider;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.slotmachine.CNZSlotMachineRenderer;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestKis2SlotArt {
    @Test void moduleReadsTheFallbackReelByteFromTheNativeLockOnTable(@TempDir Path temporary)
            throws IOException {
        var dump = Kis2TestRoms.lockOnDumpOrNull();
        assumeTrue(dump != null, "KiS2 lock-on dump required");
        // SlotMachine_Routine3 loads SlotSequence1 before reading the unmasked index.
        assertArrayEquals(new byte[]{0x43, (byte) 0xF9, 0, 0x32, 0x5A, (byte) 0xC1},
                dump.slice(0x3256E6, 6));
        var context = new PatchContext(id -> switch (id) {
            case KIS2 -> dump;
            case SK -> dump.window(0, Kis2Constants.SK_WINDOW_END);
            case S2 -> dump.window(Kis2Constants.S2_WINDOW_START,
                    Kis2Constants.S2_WINDOW_END - Kis2Constants.S2_WINDOW_START);
            default -> throw new IOException("This test supplies the three lock-on windows");
        }, SonicConfigurationService.createStandalone(temporary));
        var module = new Kis2GameModule(new Sonic2GameModule(), context);
        TestEnvironment.configureGameModuleFixture(module);
        try (Rom cart = Rom.fromReader(dump.window(0x200000, 0x100000), "S2 test")) {
            GameServices.graphics().setHeadlessMode(true);
            var provider = (Sonic2ZoneFeatureProvider) module.getZoneFeatureProvider();
            provider.initZoneFeatures(cart, Sonic2ZoneConstants.ROM_ZONE_CNZ, 1, 0);
            var manager = provider.getSlotMachineManager();
            for (int vint = 0; vint < 4; vint++) manager.update(vint);
            assertTrue(manager.isAvailable());

            manager.activate();
            // The fallback subtracts into $1F, past the three in-bounds reels.
            manager.update(0x55);
            var state = manager.rewindAdapter().capture();
            assertEquals(0x32, state.target1());
            assertEquals(0x42, state.target23());
        } finally {
            TestEnvironment.resetAll();
        }
    }

    @Test void chipReplacesOnlySonicPictureAndKeepsRewardsAndOtherFaces() {
        var dump = Kis2TestRoms.lockOnDumpOrNull();
        assumeTrue(dump != null, "KiS2 lock-on dump required");
        // Verify the owning routine points at this asset, independently of the constant.
        assertArrayEquals(new byte[]{0x45, (byte)0xF9, 0, 0x33, (byte)0xB1, (byte)0xF0},
                dump.slice(0x32598C, 6));
        byte[] stock = dump.slice(0x24EEFE, 6 * 512);
        byte[] original = stock.clone();
        var presentation = new Kis2SlotArt(dump);
        byte[] patched = presentation.apply(stock);
        assertArrayEquals(original, stock);
        assertFalse(Arrays.equals(Arrays.copyOf(stock, 512), Arrays.copyOf(patched, 512)));
        assertArrayEquals(dump.slice(0x33B1F0, 512), Arrays.copyOf(patched, 512));
        assertArrayEquals(Arrays.copyOfRange(stock, 512, stock.length),
                Arrays.copyOfRange(patched, 512, patched.length));
        assertEquals("Knuckles", new CNZSlotMachineRenderer(presentation).getDebugFrameName(0));
        assertEquals("Sonic", new CNZSlotMachineRenderer().getDebugFrameName(0));
        assertEquals("30 rings", CNZSlotMachineRenderer.getFaceReward(0));
        assertThrows(IllegalArgumentException.class, () -> presentation.apply(new byte[512]));
    }
}
