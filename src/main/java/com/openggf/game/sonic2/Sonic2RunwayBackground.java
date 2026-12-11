package com.openggf.game.sonic2;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic2.scroll.Sonic2ScrollHandlerProvider;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.level.Pattern;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.level.render.PreparedRunwayBackground;
import com.openggf.level.render.ZonePictureSource;

import java.io.IOException;

/** Prepares the initial Plane B picture without installing the level or starting its animation graph. */
final class Sonic2RunwayBackground {
    private Sonic2RunwayBackground() { }

    static PreparedRunwayBackground prepare(Rom rom, RomByteReader source, Sonic2Level level) throws IOException {
        int zone = level.getZoneIndex();
        var patterns = level.prepareRunwayPatterns(rom, Sonic2PatternAnimator.readScriptsForZone(source, zone));
        int size = level.getBlockPixelSize();
        // S2's stock background window is 64 cells wide. Tilemaps whose populated
        // rows fit the native 32-cell plane use that smaller vertical period.
        int width = 512;
        int blocks = level.getLayerHeightBlocks(PlaneRasterizer.BACKGROUND);
        int height = blocks * size;
        for (int y = 2; y < blocks; y++) {
            for (int x = 0; x < width / size; x++) {
                if (level.getMap().getValue(PlaneRasterizer.BACKGROUND, x, y) != 0) {
                    return build(rom, level, patterns, width, height);
                }
            }
        }
        return build(rom, level, patterns, width, 256);
    }

    private static PreparedRunwayBackground build(Rom rom, Sonic2Level level, Pattern[] patterns,
                                                  int width, int height) throws IOException {
        int backdrop = level.getZoneIndex() == Sonic2ZoneConstants.ROM_ZONE_MCZ
                ? 0xff000000 : PlaneRasterizer.argb(level.getBackdropColor());
        var tiles = PlaneRasterizer.TileSource.of(patterns);
        var plane = rasterize(level, tiles, width, height, backdrop);
        var scroll = Sonic2ScrollHandlerProvider.detached(rom);
        var stream = scroll.prepareDetachedDynamicArt(rom, level.getZoneIndex(), patterns);
        if (stream == null) return new PreparedRunwayBackground(plane, height, scroll, null);
        return new PreparedRunwayBackground(plane, height, scroll, cameraX -> {
            stream.accept(cameraX);
            return rasterize(level, tiles, width, height, backdrop);
        });
    }

    private static ZonePictureSource.Picture rasterize(Sonic2Level level, PlaneRasterizer.TileSource tiles,
                                                        int width, int height, int backdrop) {
        int[] pixels = PlaneRasterizer.rasterize(level, tiles,
                PlaneRasterizer.BACKGROUND, 0, 0, width, height, backdrop);
        return new ZonePictureSource.Picture(width, height, pixels);
    }
}
