package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class TestCdStageReload {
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
}
