package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.objects.art.CdStageVram;
import com.openggf.tools.HeadlessGameBoot;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class TestCdStageImage {
    @Test
    void repeatedCuesOwnTheirBytesAndStayWithTheirFile() throws IOException {
        var first = new CdStageImage(HexFormat.of().parseHex("0001827100ff0000"));
        var other = new CdStageImage(HexFormat.of().parseHex("0001857100ff0000"));
        Arrays.fill(first.nemesis(0), (byte) 0);
        var reload = first.freshView();
        assertEquals(0x22, reload.nemesis(0)[0]);
        assertEquals(0x55, other.nemesis(0)[0]);
        reload.nemesis(0)[31] = 0;
        assertEquals(0x22, first.nemesis(0)[31]);
        assertThrows(IOException.class, () -> reload.nemesis(reload.size()));
    }

    @Test
    void deathRebuildsMutableArtAndStillRequiresTheOpenDisc() throws Exception {
        var stage = CdStagePayload.R31A;
        SonicCdGame game;
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var module = new SonicCdGameModule();
            boot.boot(disc, module, SonicCdZoneRegistry.zoneIndex(stage), SonicCdZoneRegistry.actIndex(stage));
            var levels = GameServices.level();
            game = assertInstanceOf(SonicCdGame.class, levels.getGame());
            var art = assertInstanceOf(CdObjectArtProvider.class, module.getObjectArtProvider());
            var old = game.currentLevel();
            var image = game.currentImage();
            var tile = art.vram().tile(3);
            byte colour = tile.getPixel(0, 0);
            tile.setPixel(0, 0, (byte) (colour ^ 15));

            levels.restartCurrentLevelAfterDeath();
            assertNotSame(old, game.currentLevel());
            assertNotSame(image, game.currentImage());
            assertSame(image.reader(), game.currentImage().reader());
            assertSame(game.currentImage(), art.image());
            assertEquals(colour, art.vram().tile(3).getPixel(0, 0));

            game.loadLevel(CdStagePayload.R11A.ordinal());
            assertNotSame(image.reader(), game.currentImage().reader());
        }
        assertThrows(IOException.class, () -> game.loadLevel(CdStagePayload.R11A.ordinal()));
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
