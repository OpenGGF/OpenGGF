package com.openggf.game.soniccd;

import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.objects.art.CdStageVram;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class TestCdStageImage {
    @Test
    void loadingOneTileDoesNotCopyTheRestOfTheStage() throws IOException {
        // PLC 0 points to one Nemesis tile (colour 2) at $20000A, destined for tile 3.
        byte[] bytes = Arrays.copyOf(HexFormat.of().parseHex("0002 0000 0020000A 0060 0001827100ff0000"
                .replace(" ", "")), 0x40000);
        var image = new CdStageImage(bytes);
        Arrays.fill(bytes, (byte) 0);
        var vram = new CdStageVram();
        vram.loadPlc(image, 0, 0);
        assertEquals(2, vram.tile(3).getPixel(7, 7));
        assertEquals(0, vram.tile(4).getPixel(0, 0));

        if (ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled()) {
            long before = bean.getCurrentThreadAllocatedBytes();
            vram.loadPlc(image, 0, 0);
            long allocated = bean.getCurrentThreadAllocatedBytes() - before;
            assertTrue(allocated < image.size() / 2, "One tile allocated " + allocated + " bytes");
        }
    }
}
