package com.openggf.level.objects.creation;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ObjectVisualGraphicsAccess;
import com.openggf.graphics.ScopedPaletteGraphicsAccess;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.PatternSpriteRendererInternalAccess;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** One shared atlas per level. Neither the tile cache nor private palette leases are simulation state. */
public final class CreationArt {
    private final HashMap<String, Integer> starts = new HashMap<>();
    private final ObjectSpriteSheet sheet;
    /** The switch marks in the colours they are named after, whatever the colours of the level and the sprite. */
    private static final int MARKS = 2;
    private static final int[] MARK_COLORS = {0, 0x422, 0x44e, 0xea4, 0x4e4, 0x4ce};
    /** A plus, a cross, a diamond and a square, so that the switches are told apart by shape as well. */
    private static final int[][] MARK_SHAPES = {{0x1c, 0x1c, 0x7f, 0x7f, 0x7f, 0x1c, 0x1c}, {0x63, 0x77, 0x3e, 0x1c, 0x3e, 0x77, 0x63},
            {0x08, 0x1c, 0x3e, 0x7f, 0x3e, 0x1c, 0x08}, {0x7f, 0x7f, 0x63, 0x63, 0x63, 0x7f, 0x7f}};
    static final int MARK_SIZE = 11;
    private final Palette[][] rows = new Palette[3][4];
    private final ScopedPaletteGraphicsAccess.Bank[] banks = new ScopedPaletteGraphicsAccess.Bank[3];
    private ObjectVisualGraphicsAccess.ArtBank art;
    private PatternSpriteRenderer renderer;
    private final int bankCount;
    private final boolean usesEffects;
    private final int balls, marks;
    private final int[] bases = new int[3];

    public CreationArt(CreationLibrary library) {
        bankCount = (library.palettes().size() + 3) / 4;
        usesEffects = library.creations().stream().map(sprite -> sprite.behaviour().actions())
                .anyMatch(actions -> actions.get(CreationBehaviour.Option.DEVICE) == 1 || actions.has(CreationBehaviour.Option.GATE)
                        || actions.has(CreationBehaviour.Option.BOSS));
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
        balls = mappings.size();
        var ball = new Pattern();
        for (int i=0;i<64;i++) if ((0x003c7e7e7e7e3c00L & (1L<<i))!=0) ball.setPixel(i%8,i/8,(byte)(i<24 ? 1 : 3));
        patterns.add(ball);
        for (int line=0;line<4;line++) mappings.add(new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(-4,-4,1,1,patterns.size()-1,false,false,line))));
        marks = mappings.size();
        for (int mark = 0; mark < 2 * MARK_SHAPES.length; mark++) {
            // A light mark on a dark badge; the other way round while its switch is on.
            int color = 2 + mark / 2, badge = mark % 2 == 0 ? 1 : color, ink = mark % 2 == 0 ? color : 1;
            var tiles2x2 = new Pattern[] {new Pattern(), new Pattern(), new Pattern(), new Pattern()};
            for (int y = 0; y < MARK_SIZE; y++) for (int x = 0; x < MARK_SIZE; x++) {
                if ((x == 0 || x == MARK_SIZE - 1) && (y == 0 || y == MARK_SIZE - 1)) continue;
                boolean inked = x >= 2 && x < 9 && y >= 2 && y < 9 && (MARK_SHAPES[mark / 2][y - 2] >> 8 - x & 1) != 0;
                tiles2x2[x / 8 * 2 + y / 8].setPixel(x % 8, y % 8, (byte) (inked ? ink : badge));
            }
            mappings.add(new SpriteMappingFrame(List.of(new SpriteMappingPiece(-MARK_SIZE / 2, -MARK_SIZE / 2, 2, 2,
                    patterns.size(), false, false, 0))));
            patterns.addAll(List.of(tiles2x2));
        }
        sheet = new ObjectSpriteSheet(patterns.toArray(Pattern[]::new), mappings, 0, 0);
        for (int i = 0; i < 8; i++) {
            var row = new Palette();
            if (i < library.palettes().size()) for (int j = 0; j < 16; j++)
                row.getColor(j).fromSegaFormat(library.palettes().get(i).color(j));
            rows[i/4][i%4] = row;
        }
        for (int i = 0; i < 4; i++) {
            rows[MARKS][i] = new Palette();
            if (i == 0) {
                for (int j = 0; j < MARK_COLORS.length; j++) rows[MARKS][i].getColor(j).fromSegaFormat(MARK_COLORS[j]);
            } else if (i == 1) {
                // Private ink keeps a hit from flashing the level or a sprite that shares its colours.
                for (int j = 1; j < 16; j++) rows[MARKS][i].getColor(j).fromSegaFormat(0xeee);
            }
        }
    }

    public void prepare(GraphicsManager graphics) {
        if (!ObjectVisualGraphicsAccess.validArt(art, graphics, this)) {
            release();
            art = ObjectVisualGraphicsAccess.acquireArt(graphics, this, sheet.getPatterns().length);
            renderer = new PatternSpriteRenderer(sheet, graphics);
        }
        renderer.ensurePatternsCached(graphics, ObjectVisualGraphicsAccess.artBase(art, graphics, this));
        for (int i = 0; i < bankCount; i++) acquire(graphics, i);
        if (usesEffects) acquire(graphics, MARKS);
    }

    private void acquire(GraphicsManager graphics, int bank) {
        if (ScopedPaletteGraphicsAccess.valid(banks[bank], graphics, rows[bank])) return;
        banks[bank] = ScopedPaletteGraphicsAccess.acquire(graphics, rows[bank], rows[bank]);
        bases[bank] = ScopedPaletteGraphicsAccess.base(banks[bank], graphics, rows[bank]);
    }

    void draw(GraphicsManager graphics, CreationDefinition sprite, int frame, int x, int y, boolean h, boolean v, boolean white, boolean miniature) {
        if (!ObjectVisualGraphicsAccess.validArt(art, graphics, this)) prepare(graphics);
        int bank = (sprite.palette() - 4) / 4;
        int base = sprite.usesCustomPalette() ? bases[bank] : 0;
        if (white) base = bases[MARKS] + ((1 - sprite.palette()) & 3);
        int batches = (sprite.width() * sprite.height() + 4095) / 4096;
        int first = starts.get(sprite.id()) + frame * batches;
        for (int i = 0; i < batches; i++) {
            if (miniature) PatternSpriteRendererInternalAccess.drawScaledFrame(
                    renderer, first + i, x, y, h, v, SwoopVolley.scale(sprite), base);
            else renderer.drawFrameIndexWithPaletteBase(first + i, x, y, h, v, base);
        }
    }

    /** The built-in ball an enemy throws, in the enemy's own colours. */
    void ball(GraphicsManager graphics, CreationDefinition sprite, int x, int y) {
        if (!ObjectVisualGraphicsAccess.validArt(art,graphics,this)) prepare(graphics);
        int base = sprite.usesCustomPalette() ? bases[(sprite.palette()-4)/4] : 0;
        renderer.drawFrameIndexWithPaletteBase(balls+(sprite.palette()&3),x,y,false,false,base);
    }

    /** The mark of a switch, over the switch and all that it works. */
    void mark(GraphicsManager graphics, int color, boolean on, int x, int y) {
        if (!ObjectVisualGraphicsAccess.validArt(art, graphics, this)) prepare(graphics);
        renderer.drawFrameIndexWithPaletteBase(marks + 2 * color + (on ? 1 : 0), x, y, false, false, bases[MARKS]);
    }

    public void release() {
        ObjectVisualGraphicsAccess.releaseArt(art, this);
        for (int i = 0; i < banks.length; i++) ScopedPaletteGraphicsAccess.release(banks[i], rows[i]);
    }
}
