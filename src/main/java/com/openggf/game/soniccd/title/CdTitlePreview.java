package com.openggf.game.soniccd.title;

import com.openggf.game.preview.GeneratedTitlePreviewSequence;
import com.openggf.game.preview.TitlePreviewProvider;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.program.CdProgramData;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Frame;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Sprite;

/** Detached disc title clip. Native program state stays private to this preview. */
public final class CdTitlePreview {
    private static final int CLIP_TICKS = 120;
    // (level * 255 + 3) / 7 for each three-bit channel, as in Palette.Color.fromSegaFormat.
    private static final int[] COLOUR_LEVELS = {0, 36, 73, 109, 146, 182, 219, 255};

    private CdTitlePreview() { }

    public static TitlePreviewProvider.Sequence load(CdDiscDataSource disc) {
        var assets = new CdTitleAssets(new CdProgramData(disc));
        return new GeneratedTitlePreviewSequence(256, 224, CLIP_TICKS - 1,
                tick -> tick % CLIP_TICKS, new Clip(assets)::image);
    }

    private static final class Clip {
        private final CdTitleAssets assets;
        private CdTitleProgram program;
        private int at = -1;
        private Clip(CdTitleAssets assets) { this.assets = assets; }
        private Image image(int tick) {
            if (program == null || tick < at) {
                program = new CdTitleProgram(assets, 0, true);
                // Start with the title palette in place and the arm wave still ahead.
                do {
                    program.frame(0, 0);
                } while (program.phase() != CdTitleProgram.Phase.MENU_A2);
                at = 0;
            }
            while (at < tick) { program.frame(0, 0); at++; }
            return raster(program.screen());
        }
    }

    // DrawTilemaps (scddisasm/src/Title Screen/Main.asm:1732-1757) puts the emblem on plane A
    // and the sea and mountains on plane B. DrawCloudsMap (scddisasm/src/Title Screen/Main.asm:646-659)
    // also uses plane B.
    static Image raster(Frame frame) {
        var image = new Image(frame.width(), 224, new byte[frame.width() * 224 * 4]);
        for (int high = 0; high < 2; high++) {
            drawEmblem(frame, image, high);
            // Paint back to front so the first opaque sprite wins at equal priority.
            for (int i = frame.sprites().size() - 1; i >= 0; i--) {
                Sprite sprite = frame.sprites().get(i);
                if ((sprite.tile() >>> 15) == high) drawSprite(frame, image, sprite);
            }
        }
        return image;
    }

    private static void drawEmblem(Frame frame, Image image, int high) {
        for (int y = 0; y < image.height(); y++) {
            int planeY = (y + frame.vscrollA()) & 255;
            int startX = -frame.scrollA().applyAsInt(y);
            // The first tile can start partway off the left edge of this scanline.
            for (int left = -(startX & 7); left < image.width(); left += 8) {
                int planeX = (startX + left) & 511;
                int word = frame.planeA()[(planeY / 8) * 64 + planeX / 8];
                int tile = word & 0x7ff;
                if (tile == 0 || (word >>> 15) != high) continue;
                int dy = planeY & 7;
                if ((word & 0x1000) != 0) dy = 7 - dy;
                int right = Math.min(image.width(), left + 8);
                for (int x = Math.max(0, left); x < right; x++) {
                    int dx = x - left;
                    if ((word & 0x800) != 0) dx = 7 - dx;
                    drawPixel(frame, image, x, y, word, pixel(frame, tile, dx, dy));
                }
            }
        }
    }

    private static void drawSprite(Frame frame, Image image, Sprite sprite) {
        int word = sprite.tile();
        int width = (((sprite.size() >> 2) & 3) + 1) * 8;
        int height = ((sprite.size() & 3) + 1) * 8;
        int left = Math.max(0, sprite.x());
        int right = Math.min(image.width(), sprite.x() + width);
        int bottom = Math.min(image.height(), sprite.y() + height);
        for (int y = Math.max(0, sprite.y()); y < bottom; y++) {
            int dy = y - sprite.y();
            if ((word & 0x1000) != 0) dy = height - 1 - dy;
            for (int x = left; x < right; x++) {
                int dx = x - sprite.x();
                if ((word & 0x800) != 0) dx = width - 1 - dx;
                int tile = ((word & 0x7ff) + (dx / 8) * (height / 8) + dy / 8) & 0x7ff;
                drawPixel(frame, image, x, y, word, pixel(frame, tile, dx & 7, dy & 7));
            }
        }
    }

    private static void drawPixel(Frame frame, Image image, int x, int y, int word, int pixel) {
        if (pixel == 0) return;
        int colour = frame.palette()[((word >> 9) & 0x30) + pixel];
        int p = (y * image.width() + x) * 4;
        image.rgba()[p] = (byte) COLOUR_LEVELS[(colour >> 1) & 7];
        image.rgba()[p + 1] = (byte) COLOUR_LEVELS[(colour >> 5) & 7];
        image.rgba()[p + 2] = (byte) COLOUR_LEVELS[(colour >> 9) & 7];
        image.rgba()[p + 3] = (byte) 255;
    }

    private static int pixel(Frame f, int tile, int x, int y) {
        int packed = f.tiles()[tile * 32 + y * 4 + x / 2] & 255;
        return (x & 1) == 0 ? packed >> 4 : packed & 15;
    }
}
