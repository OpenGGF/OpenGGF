package com.openggf.game.workshop;

import com.openggf.game.LookArt;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.render.PlayerHeadProfile;

import java.util.ArrayList;
import java.util.List;

import com.openggf.game.workshop.CharacterRecipe.Slot;

/** A detached, indexed picture for one reviewed sheet. Never changes the source bank or mapping. */
public final class WorkshopParts {
    public static final int LIMIT = 64;
    private final SpriteArtSet sheet;
    private final CharacterRecipe recipe;
    private final PlayerHeadProfile profile;

    public record Picture(LookArt.Source original, LookArt.Source dressed) {}

    public static WorkshopParts fit(SpriteArtSet sheet, CharacterRecipe recipe) {
        if (recipe.parts().keySet().stream().noneMatch(slot -> recipe.equipped(slot) != null)) return null;
        var profile = PlayerHeadProfile.resolve(sheet);
        if (!WorkshopSheets.accepts(sheet, profile, recipe.moves())) return null;
        return new WorkshopParts(sheet, recipe, profile);
    }

    private WorkshopParts(SpriteArtSet sheet, CharacterRecipe recipe, PlayerHeadProfile profile) {
        this.sheet = sheet;
        this.recipe = recipe;
        this.profile = profile;
    }

    public Picture picture(int frame) {
        if (frame < 0 || frame >= sheet.mappingFrames().size() || frame >= sheet.dplcFrames().size()) return null;
        var head = profile == null ? null : profile.frame(frame);
        // The fox's tumble exposes the face in one of the frames classified as a ball
        // by the scale effect. Other rolled, detached tail and blank mappings stay native.
        var fit = WorkshopSheets.fit(profile, recipe.moves(), frame);
        boolean third = profile != null && profile.id().startsWith("s3k");
        if (fit == null) return null;
        var source = LookArt.source(sheet, frame);
        var raster = source.raster();
        int[] pixels = raster.argb().clone();
        boolean changed = false;
        boolean shoes = recipe.equipped(Slot.SHOES) != null;
        for (int i = 0; i < pixels.length; i++) {
            int x = i % raster.width() - raster.originX();
            int y = i / raster.width() - raster.originY();
            int nativeInk = pixels[i] & 15;
            int ink = third ? THIRD_TO_SAVED[nativeInk] : nativeInk;
            int paint = ink;
            if (shoes && (ink == 12 || ink == 13) && !onHead(head, x, y)) {
                paint = comet(raster, x, y, ink, third ? 6 : 12);
            }
            paint = WorkshopGear.pixel(recipe, fit, x, y, paint);
            if (third) {
                // Three fur shades and a separate green shoe trim. The helmet's
                // fourth highlight shares the brightest fur colour.
                if (paint == 5 && nativeInk != 5) paint = 4;
                paint = WorkshopLaunch.ink(com.openggf.game.GameId.S3K, paint);
            }
            pixels[i] = paint;
            changed |= paint != nativeInk;
        }
        if (!changed) return null;
        // Keep every piece's original size, position, priority and flips. A shared tile can be
        // drawn twice with different decoration, so pack one private copy per occurrence.
        var pieces = new ArrayList<SpriteMappingPiece>();
        var tiles = new ArrayList<Pattern>();
        for (var piece : source.mapping().pieces()) {
            int w = piece.widthTiles(), h = piece.heightTiles();
            if (tiles.size() + w * h > LIMIT) return null;
            pieces.add(new SpriteMappingPiece(piece.xOffset(), piece.yOffset(), w, h, tiles.size(),
                    piece.hFlip(), piece.vFlip(), piece.paletteIndex(), piece.priority()));
            for (int col = 0; col < w; col++) for (int row = 0; row < h; row++) {
                var original = source.tiles()[piece.tileIndex() + col * h + row];
                if (original == null) return null;
                var tile = new Pattern();
                tile.copyFrom(original);
                for (int py = 0; py < 8; py++) for (int px = 0; px < 8; px++) {
                    int dx = col * 8 + px, dy = row * 8 + py;
                    int x = piece.xOffset() + raster.originX() + (piece.hFlip() ? w * 8 - 1 - dx : dx);
                    int y = piece.yOffset() + raster.originY() + (piece.vFlip() ? h * 8 - 1 - dy : dy);
                    int i = y * raster.width() + x;
                    if (pixels[i] == (raster.argb()[i] & 15)) continue;
                    // The first visible piece owns the edit. Erasing also clears any hidden layer.
                    if (original.getPixel(px, py) == 0 && raster.argb()[i] != 0) continue;
                    tile.setPixel(px, py, (byte) pixels[i]);
                    pixels[i] = 0;
                }
                tiles.add(tile);
            }
        }
        return new Picture(source, new LookArt.Source(new SpriteMappingFrame(List.copyOf(pieces)),
                tiles.toArray(Pattern[]::new), source.line()));
    }

    private static final int[] THIRD_TO_SAVED = {0,6,4,3,2,5,12,13,14,15,10,11,7,8,9,1};

    private static boolean onHead(PlayerHeadProfile.FrameHead head, int x, int y) {
        if (head == null) return false;
        for (int piece : head.pieces()) if (head.contains(piece, x, y)) return true;
        return false;
    }

    /** A bright piped upper and graphite sole. Stay inside the moving shoe, including speed arcs.
     * Ink 13 also shades skin and fur. Only use it where it meets the red shoe upper. */
    private static int comet(com.openggf.level.render.SpriteMappingRasterizer.RasterizedFrame raster,
                             int x, int y, int ink, int red) {
        int col = x + raster.originX(), row = y + raster.originY();
        int width = raster.width(), i = row * width + col;
        int[] p = raster.argb();
        boolean above = row > 0 && p[i - width] == red;
        boolean below = row + 1 < raster.height() && p[i + width] == red;
        boolean left = col > 0 && p[i - 1] == red;
        boolean right = col + 1 < width && p[i + 1] == red;
        if (ink == 13) return above || below || left || right ? 9 : ink;
        if (!above && below && (left || right)) return 6;
        if (!below) return 15;
        return left && right ? 14 : 15;
    }
}
