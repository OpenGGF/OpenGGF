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
    private final List<RasterizedFrame> tails;

    public CoopPortrait(SpriteArtSet art, Palette palette, DonorCapabilities vocabulary) {
        this(art, palette, vocabulary, null);
    }

    public CoopPortrait(SpriteArtSet art, Palette palette, DonorCapabilities vocabulary, SpriteArtSet tail) {
        this.palette = palette;
        // The second sprite follows the same centre as the body. Some games share its art bank.
        tails = tail == null ? List.of() : java.util.stream.IntStream.range(0, 5)
                .mapToObj(i -> LookArt.source(tail.isEmpty() ? art : tail,
                        com.openggf.sprites.managers.TailsTailPose.frame(!tail.isEmpty(), false, i * 8)).raster())
                .toList();
        standing = poses(art, vocabulary.resolveNativeId(CanonicalAnimation.WAIT)).getFirst();
        running = poses(art, vocabulary.resolveNativeId(CanonicalAnimation.RUN));
    }

    private static List<RasterizedFrame> poses(SpriteArtSet art, int id) {
        return art.animationSet().getScript(id).frames().stream()
                .map(frame -> LookArt.source(art, frame).raster()).toList();
    }

    void draw(PixelFont font, int x, int y, boolean ready, int tick) {
        if (!ready && !tails.isEmpty()) paint(font, x, y, tails.get(tick / 8 % tails.size()));
        paint(font, x, y, ready ? running.get((tick / 5) % running.size()) : standing);
    }

    private void paint(PixelFont font, int x, int y, RasterizedFrame image) {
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
