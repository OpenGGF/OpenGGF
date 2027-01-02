package com.openggf.game.soniccd;

import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.objects.art.CdStageVram;
import com.openggf.level.Pattern;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class TestCdStageImage {
    @Test
    void snapshotsSeparateLiveTilesAcquiredBeforeAndAfterACopy() {
        var stage = new CdStageVram();
        var data = new byte[2 * Pattern.PATTERN_SIZE_IN_ROM];
        Arrays.fill(data, (byte) 0x23);
        stage.write(3, data);
        var live = stage.tile(3);
        live.setPixel(0, 0, (byte) 5);
        var section = stage.copy();

        // A retained reference stays live in its own image across a later write.
        live.setPixel(0, 0, (byte) 6);
        assertEquals(5, section.tile(3).getPixel(0, 0));
        Arrays.fill(data, (byte) 0x78);
        stage.write(3, data);
        assertSame(live, stage.tile(3 + CdStageVram.TILE_COUNT));
        assertEquals(7, live.getPixel(0, 0));
        assertEquals(5, section.tile(3).getPixel(0, 0));
        assertEquals(3, section.tile(4).getPixel(1, 0));

        // The first mutable access can come after several independent copies.
        var later = stage.copy();
        var boss = later.copy();
        later.tile(4).setPixel(1, 0, (byte) 9);
        assertEquals(8, stage.tile(4).getPixel(1, 0));
        assertEquals(8, boss.tile(4).getPixel(1, 0));
        assertEquals(9, later.tile(4).getPixel(1, 0));
    }

    @Test
    void sectionWritesStopAtTheLastSlotAndWrappedSheetsOwnTheirPatterns() {
        var stage = new CdStageVram();
        var last = CdStageVram.TILE_COUNT - 1;
        var data = new byte[2 * Pattern.PATTERN_SIZE_IN_ROM];
        Arrays.fill(data, (byte) 0x31);
        stage.write(last, data);
        var section = stage.copy();
        var sheet = section.window(last, 2);
        Arrays.fill(data, (byte) 0x62);
        section.write(last, data);
        assertEquals(3, sheet[0].getPixel(0, 0));
        assertEquals(0, sheet[1].getPixel(0, 0));
        sheet[0].clear();
        sheet[1].setPixel(0, 0, (byte) 7);
        assertEquals(6, section.tile(last).getPixel(0, 0));
        assertEquals(3, stage.tile(last).getPixel(0, 0));
        assertEquals(0, section.tile(0).getPixel(0, 0));
        assertEquals(0, stage.tile(0).getPixel(0, 0));
    }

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
