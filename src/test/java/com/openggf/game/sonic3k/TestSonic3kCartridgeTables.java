package com.openggf.game.sonic3k;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestSonic3kCartridgeTables {
    @Test
    void aRejectedTableScanLeavesBothWorkingCartridgesLoadable() throws Exception {
        try (var combined = new Rom()) {
            assertTrue(combined.open(RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath()));
            var image = RomByteReader.fromRom(combined);
            try (var sk = Rom.fromReader(image.window(0, 0x200000), "Sonic & Knuckles");
                 var s3 = Rom.fromReader(image.window(0x200000, 0x200000), "Sonic 3")) {
                new Sonic3k(sk);
                new Sonic3k(combined);
                // Sonic 3 shares enough signatures for a partial scan, but its level tables
                // do not satisfy the S&K loader. Neither working cartridge should inherit them.
                assertThrows(IOException.class, () -> new Sonic3k(s3));
                assertDoesNotThrow(() -> new Sonic3k(sk), "standalone Mushroom Hill");
                assertDoesNotThrow(() -> new Sonic3k(combined), "locked-on Angel Island");
            }
        }
    }
}
