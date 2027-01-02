package com.openggf.game.workshop;

import com.openggf.graphics.MenuGlyphs;
import com.openggf.level.Pattern;
import com.openggf.level.objects.HudStaticArt;

import java.util.Locale;

/** Private helmet and short name, preserving native mappings, cross and digits. */
public final class WorkshopLife {
    private WorkshopLife() {}

    public static Pattern[] helmet(WorkshopLaunch launch) {
        if (launch == null) return null;
        var recipe = launch.looks().getFirst().orElse(null);
        if (recipe == null || recipe.equipped(CharacterRecipe.Slot.HEAD) == null) return null;
        Pattern[] tiles = {new Pattern(), new Pattern(), new Pattern(), new Pattern()};
        var fit = WorkshopFit.side(8, 8, 0);
        for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) {
            int ink = WorkshopGear.pixel(recipe, fit, x, y, 0);
            if (launch.game() == com.openggf.game.GameId.S3K && ink == 5) ink = 4;
            tiles[x / 8 * 2 + y / 8].setPixel(x % 8, y % 8, (byte) WorkshopLaunch.ink(launch.game(), ink));
        }
        return tiles;
    }

    public static HudStaticArt dress(HudStaticArt stock, WorkshopLaunch launch) {
        if (launch.looks().getFirst().isEmpty()) return stock;
        var art = named(stock, launch.looks().getFirst().orElseThrow().name());
        Pattern[] face = helmet(launch);
        if (face == null || art == null || art.livesFrame() == null || art.livesFrame().pieces().isEmpty()) return art;
        var icon = art.livesFrame().pieces().getFirst();
        var tiles = art.patterns().clone();
        if (icon.widthTiles() != 2 || icon.heightTiles() != 2 || icon.tileIndex() < 0
                || icon.tileIndex() + 4 > tiles.length) return art;
        System.arraycopy(face, 0, tiles, icon.tileIndex(), 4);
        return new HudStaticArt(tiles, art.scoreFrame(), art.debugScoreFrame(), art.timeFrame(),
                art.timeFlashFrame(), art.ringsFrame(), art.ringsFlashFrame(), art.livesFrame());
    }

    public static HudStaticArt named(HudStaticArt stock, String name) {
        if (stock == null || stock.livesFrame() == null || stock.livesFrame().pieces().size() != 2
                || !name.matches("[A-Za-z0-9]+")) return stock;
        var text = stock.livesFrame().pieces().get(1);
        if (text.widthTiles() != 4 || text.heightTiles() != 2) return stock;
        String title = name.toUpperCase(Locale.ROOT);
        var face = MenuGlyphs.Face.LIGHT;
        int width = title.chars().map(c -> MenuGlyphs.advance(face, c)).sum();
        if (width > 32) return stock;
        Pattern[] tiles = stock.patterns().clone();
        int base = text.tileIndex();
        if (base < 0 || base + 8 > tiles.length) return stock;
        for (int column = 0; column < 4; column++) tiles[base + column * 2] = new Pattern();
        int pen = 0;
        for (int i = 0; i < title.length(); i++) {
            int index = MenuGlyphs.index(title.charAt(i));
            byte[] rows = MenuGlyphs.rows(index);
            int left = MenuGlyphs.inkLeftIndex(face, index);
            for (int y = 0; y < 7; y++) {
                for (int col = left; col < left + MenuGlyphs.inkWidthIndex(face, index); col++) {
                    if ((rows[y] & (16 >> col)) == 0) continue;
                    // The S2 name row uses ink 12 above a one-pixel shadow in ink 1.
                    int x = pen + col - left;
                    tiles[base + (x + 1) / 8 * 2].setPixel((x + 1) % 8, y + 1, (byte) 1);
                    tiles[base + x / 8 * 2].setPixel(x % 8, y, (byte) 12);
                }
            }
            pen += MenuGlyphs.advanceIndex(face, index);
        }
        return new HudStaticArt(tiles, stock.scoreFrame(), stock.debugScoreFrame(), stock.timeFrame(),
                stock.timeFlashFrame(), stock.ringsFrame(), stock.ringsFlashFrame(), stock.livesFrame());
    }
}
