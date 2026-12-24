package com.openggf.level.objects.creation;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ObjectVisualGraphicsAccess;
import com.openggf.graphics.ScopedPaletteGraphicsAccess;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** One shared atlas per level. Neither the tile cache nor private palette leases are simulation state. */
public final class CreationArt {
    private final HashMap<String, Integer> starts = new HashMap<>();
    private final ObjectSpriteSheet sheet;
    private final Palette[][] rows = new Palette[2][4];
    private final ScopedPaletteGraphicsAccess.Bank[] banks = new ScopedPaletteGraphicsAccess.Bank[2];
    private ObjectVisualGraphicsAccess.ArtBank art;
    private PatternSpriteRenderer renderer;
    private final int bankCount;
    private final int symbols;
    private final int[] bases = new int[2];

    public CreationArt(CreationLibrary library) {
        bankCount = (library.palettes().size() + 3) / 4;
        var tiles = new HashMap<CreationDefinition.Frame, Integer>();
        var patterns = new ArrayList<Pattern>();
        var mappings = new ArrayList<SpriteMappingFrame>();
        for (var sprite : library.creations()) {
            starts.put(sprite.id(), mappings.size());
            for (var frame : sprite.frames()) {
                var pieces = new ArrayList<SpriteMappingPiece>();
                for (int y = 0; y < sprite.height(); y += 8) for (int x = 0; x < sprite.width(); x += 8) {
                    var pixels = new byte[64];
                    for (int i = 0; i < 64; i++)
                        pixels[i] = (byte) frame.pixel((y + i / 8) * sprite.width() + x + i % 8);
                    int index = tiles.computeIfAbsent(new CreationDefinition.Frame(pixels), tile -> {
                        var pattern = new Pattern();
                        for (int i = 0; i < 64; i++) pattern.setPixel(i % 8, i / 8, pixels[i]);
                        patterns.add(pattern);
                        return patterns.size() - 1;
                    });
                    pieces.add(new SpriteMappingPiece(x - sprite.width()/2, y - sprite.height()/2, 1, 1,
                            index, false, false, sprite.palette() & 3));
                    // Bound each renderer call independently of picture size.
                    if (pieces.size() == 64) {
                        mappings.add(new SpriteMappingFrame(List.copyOf(pieces)));
                        pieces.clear();
                    }
                }
                if (!pieces.isEmpty()) mappings.add(new SpriteMappingFrame(List.copyOf(pieces)));
            }
        }
        symbols = mappings.size();
        for (long mask : new long[]{0x003c7e7e7e7e3c00L,0x181818ffff181818L,0x8142241818244281L,
                0x183c66c3c3663c18L,0xff818181818181ffL}) {
            var tile = new Pattern();
            for (int i=0;i<64;i++) if ((mask & (1L<<i))!=0) tile.setPixel(i%8,i/8,(byte)(i<24 ? 1 : 3));
            patterns.add(tile);
            for (int line=0;line<4;line++) mappings.add(new SpriteMappingFrame(List.of(
                    new SpriteMappingPiece(-4,-4,1,1,patterns.size()-1,false,false,line))));
        }
        sheet = new ObjectSpriteSheet(patterns.toArray(Pattern[]::new), mappings, 0, 0);
        for (int i = 0; i < 8; i++) {
            var row = new Palette();
            if (i < library.palettes().size()) for (int j = 0; j < 16; j++)
                row.getColor(j).fromSegaFormat(library.palettes().get(i).color(j));
            rows[i/4][i%4] = row;
        }
    }

    public void prepare(GraphicsManager graphics) {
        if (!ObjectVisualGraphicsAccess.validArt(art, graphics, this)) {
            release();
            art = ObjectVisualGraphicsAccess.acquireArt(graphics, this, sheet.getPatterns().length);
            renderer = new PatternSpriteRenderer(sheet, graphics);
        }
        renderer.ensurePatternsCached(graphics, ObjectVisualGraphicsAccess.artBase(art, graphics, this));
        for (int i = 0; i < bankCount; i++) {
            if (!ScopedPaletteGraphicsAccess.valid(banks[i], graphics, rows[i])) {
                banks[i] = ScopedPaletteGraphicsAccess.acquire(graphics, rows[i], rows[i]);
                bases[i] = ScopedPaletteGraphicsAccess.base(banks[i], graphics, rows[i]);
            }
        }
    }

    void draw(GraphicsManager graphics, CreationDefinition sprite, int frame, int x, int y, boolean h, boolean v) {
        if (!ObjectVisualGraphicsAccess.validArt(art, graphics, this)) prepare(graphics);
        int bank = (sprite.palette() - 4) / 4;
        int base = sprite.usesCustomPalette() ? bases[bank] : 0;
        int batches = (sprite.width() * sprite.height() + 4095) / 4096;
        int first = starts.get(sprite.id()) + frame * batches;
        for (int i = 0; i < batches; i++) renderer.drawFrameIndexWithPaletteBase(first + i, x, y, h, v, base);
    }

    void symbol(GraphicsManager graphics, CreationDefinition sprite, int symbol, int x, int y) {
        if (!ObjectVisualGraphicsAccess.validArt(art,graphics,this)) prepare(graphics);
        int base = sprite.usesCustomPalette() ? bases[(sprite.palette()-4)/4] : 0;
        renderer.drawFrameIndexWithPaletteBase(symbols+4*symbol+(sprite.palette()&3),x,y,false,false,base);
    }

    public void release() {
        ObjectVisualGraphicsAccess.releaseArt(art, this);
        for (int i = 0; i < banks.length; i++) ScopedPaletteGraphicsAccess.release(banks[i], rows[i]);
    }
}
