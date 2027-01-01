package com.openggf.game.workshop;

import com.openggf.graphics.MenuGlyphs;
import com.openggf.level.Pattern;
import com.openggf.level.objects.HudStaticArt;

import java.util.Locale;

/** Only the four upper name tiles are private. Keep the lower cross, digits and native face. */
public final class WorkshopLife {
    private WorkshopLife() {}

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
