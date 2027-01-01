package com.openggf.game.coop;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.LookArt;
import com.openggf.game.MenuStyle;
import com.openggf.graphics.PixelFont;
import com.openggf.level.Palette;
import com.openggf.level.render.SpriteMappingRasterizer.RasterizedFrame;
import com.openggf.sprites.art.SpriteArtSet;

import java.util.List;

/** Detached, one-to-one menu poses. The native mapping and load cues supply both pictures. */
public final class CoopPortrait {
    private final RasterizedFrame standing;
    private final List<RasterizedFrame> running;
    private final Palette palette;

    public CoopPortrait(SpriteArtSet art, Palette palette, DonorCapabilities vocabulary) {
        this.palette = palette;
        standing = poses(art, vocabulary.resolveNativeId(CanonicalAnimation.WAIT)).getFirst();
        running = poses(art, vocabulary.resolveNativeId(CanonicalAnimation.RUN));
    }

    private static List<RasterizedFrame> poses(SpriteArtSet art, int id) {
        return art.animationSet().getScript(id).frames().stream()
                .map(frame -> LookArt.source(art, frame).raster()).toList();
    }

    void draw(PixelFont font, int x, int y, boolean ready, int tick) {
        var image = ready ? running.get((tick / 5) % running.size()) : standing;
        for (int row = 0; row < image.height(); row++) {
            for (int col = 0; col < image.width();) {
                int index = row * image.width() + col;
                int pixel = image.argb()[index] & 15;
                int start = col++;
                if (pixel == 0) continue;
                while (col < image.width() && (image.argb()[row * image.width() + col] & 15) == pixel) col++;
                var colour = palette.getColor(pixel);
                MenuStyle.fill(font, x + start - image.originX(), y + row - image.originY(), col - start, 1,
                        (colour.r & 255) / 255f, (colour.g & 255) / 255f, (colour.b & 255) / 255f, 1f);
            }
        }
    }
}
