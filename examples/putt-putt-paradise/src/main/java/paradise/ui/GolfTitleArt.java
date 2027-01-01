package paradise.ui;

import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.title.StockTitleArtwork;
import com.openggf.mods.ui.LevelOverlayCanvas;

/** Remixes the player's ROM title art in memory; no extracted artwork is shipped. */
public final class GolfTitleArt {
    private static final float HERO_SCALE = 0.5f;
    private static final int HERO_Y = 16;
    private final GraphicsManager fallbackGraphics;
    private final StockTitleArtwork artwork = StockTitleArtwork.sonic2();

    public GolfTitleArt() {
        this.fallbackGraphics = null;
    }

    public GolfTitleArt(GraphicsManager graphics) {
        this.fallbackGraphics = graphics;
    }

    public void initialize() {
        artwork.initialize();
    }

    public void draw(int width, long tick) {
        draw(fallbackGraphics, width, tick);
    }

    public void draw(GraphicsManager graphics, int width, long tick) {
        if (graphics == null) return;
        int skyRgb = artwork.prepareAndGetSkyRgb();
        new LevelOverlayCanvas(graphics, width, 224).fill(0, 0, width, 224, 0xFF000000 | skyRgb);
        artwork.drawScrollingBackground(graphics, width, tick);

        float left = (width - 320 * HERO_SCALE) / 2;
        artwork.drawEmblem(graphics, left, HERO_Y, 0, HERO_SCALE);
        // Obj0E final poses and hand positions, as used by TitleScreen_SetFinalState.
        artwork.drawSpriteFrame(graphics, 10, left, HERO_Y, 160, 104, HERO_SCALE, true);
        artwork.drawSpriteFrame(graphics, 4, left, HERO_Y, 72, 32, HERO_SCALE, false);
        artwork.drawSpriteFrame(graphics, 18, left, HERO_Y, 136, 24, HERO_SCALE, false);
        artwork.drawEmblem(graphics, left, HERO_Y, 14, HERO_SCALE); // Lower logo/ribbon sits in front of the character bodies.
        artwork.drawSpriteFrame(graphics, 19, left, HERO_Y, 141, 81, HERO_SCALE, false);
        artwork.drawSpriteFrame(graphics, 9, left, HERO_Y, 193, 65, HERO_SCALE, false);
        artwork.drawSpriteFrame(graphics, 12 + (int) (tick / 8 % 3), left, HERO_Y, 24, 80, HERO_SCALE, false);
        artwork.drawSpriteFrame(graphics, 12 + (int) ((tick / 8 + 1) % 3), left, HERO_Y, 296, 80, HERO_SCALE, false);
    }
}
