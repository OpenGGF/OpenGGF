package starpost.ruins;

import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.HashMap;
import java.util.Map;

/**
 * A sprite set as the VDP shows it below Labyrinth's water line: each pixel keeps its palette
 * index and takes the underwater palette's colour there. {@code dry} and {@code wet} are the
 * same palette cells above and below the line, so a colour the set draws with maps to the wet
 * colour of the first cell that holds it.
 */
public final class WetSprites implements SceneSpriteSet {
    private final SceneSpriteSet dry;
    private final Map<Integer, Integer> colours = new HashMap<>();
    private final Map<Integer, SceneSprite> frames = new HashMap<>();

    public WetSprites(SceneSpriteSet dry, int[] dryCells, int[] wetCells) {
        this.dry = dry;
        for (int i = 0; i < Math.min(dryCells.length, wetCells.length); i++)
            colours.putIfAbsent(dryCells[i] & 0xFFFFFF, wetCells[i] & 0xFFFFFF);
    }

    @Override public int frameCount() { return dry.frameCount(); }
    @Override public int[] animationFrames(int animationId) { return dry.animationFrames(animationId); }
    @Override public int animationDelay(int animationId) { return dry.animationDelay(animationId); }

    @Override
    public SceneSprite frame(int index) {
        return frames.computeIfAbsent(index, i -> {
            SceneSprite sprite = dry.frame(i);
            SceneImage image = sprite.image();
            int[] px = image.pixels();
            for (int p = 0; p < px.length; p++) {
                if (px[p] >>> 24 == 0) continue;
                Integer to = colours.get(px[p] & 0xFFFFFF);
                if (to != null) px[p] = px[p] & 0xFF000000 | to;
            }
            return new SceneSprite(new SceneImage(image.width(), image.height(), px), sprite.originX(), sprite.originY());
        });
    }
}
