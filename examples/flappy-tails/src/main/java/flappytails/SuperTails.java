package flappytails;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;

/**
 * Super Tails and his four Flickies in the ROM's own colours. The game changes three palette
 * entries for each, on its own clock ({@code SuperHyper_PalCycle_NormalTails}), and the sprites
 * that use them change with it:
 *
 * <ul>
 * <li>Tails: colours 8, 9 and 11 step through the six rows of {@code PalCycle_SuperTails}, one
 *     every 12 frames. The first row is his normal fur.</li>
 * <li>The Flickies ({@code Obj_SuperTailsBirds}): colours 2 to 4, Sonic's blues, step through
 *     {@code PalCycle_SuperSonic} every 7 frames. They fade blue to gold over the first six rows
 *     and then loop the next three. The table has a tenth row that the shipped game never
 *     reaches: the test for the end is one row early ({@code FixBugs = 0}; the fixed branch
 *     would loop four rows).</li>
 * </ul>
 *
 * <p>A scene sprite is already coloured, so each step is a copy of the frames with those
 * entries replaced. Copies are made when first drawn.
 */
final class SuperTails {
    private static final int TAILS_CYCLE = 0x003A8A;          // PalCycle_SuperTails
    private static final int TAILS_ROWS = 6;
    private static final int TAILS_FRAMES = 12;
    private static final int BIRD_CYCLE = 0x00398E;           // PalCycle_SuperSonic
    private static final int BIRD_ROWS = 9;
    private static final int BIRD_LOOP = 6;
    private static final int BIRD_FRAMES = 7;

    private final TailsArt[] tails;
    private final SceneSpriteSet[] birds;

    private SuperTails(TailsArt[] tails, SceneSpriteSet[] birds) {
        this.tails = tails;
        this.birds = birds;
    }

    /** The Super art from {@code rom}, or null when the ROM cannot supply Tails. */
    static SuperTails load(SceneRomArt rom) {
        if (rom == null) return null;
        SceneSpriteSet body = rom.character("tails");
        if (body == null || body.frameCount() == 0) return null;
        SceneSpriteSet accessory = rom.characterAccessory("tails");
        int[] line = rom.characterPalette("tails");
        int[] rows = rom.palette(TAILS_CYCLE, TAILS_ROWS * 3);
        int[] furEntries = {8, 9, 11};
        TailsArt[] tails = new TailsArt[TAILS_ROWS];
        for (int row = 0; row < TAILS_ROWS; row++) {
            tails[row] = new TailsArt(recolor(body, line, furEntries, rows, row),
                    accessory == null ? null : recolor(accessory, line, furEntries, rows, row));
        }
        // ArtKosM_SuperTailsBirds / Map_SuperTails_Birds, palette line 0.
        SceneSpriteSet bird = rom.sprites(RomSpriteRequest.of(0x14C7D4,
                RomSpriteRequest.Compression.KOSINSKI_MODULED, 0x01A464, 0).withMappingFrameCount(3),
                java.util.Arrays.copyOf(line, 64));
        int[] birdEntries = {2, 3, 4};
        int[] birdRows = rom.palette(BIRD_CYCLE, BIRD_ROWS * 3);
        SceneSpriteSet[] birds = new SceneSpriteSet[BIRD_ROWS];
        for (int row = 0; row < BIRD_ROWS; row++) {
            birds[row] = recolor(bird, line, birdEntries, birdRows, row);
        }
        return new SuperTails(tails, birds);
    }

    /** Tails' art {@code age} frames after he turned Super. */
    TailsArt tails(int age) {
        return tails[age / TAILS_FRAMES % TAILS_ROWS];
    }

    /** A Flicky {@code age} frames after Tails turned Super: two wing frames, two frames each. */
    SceneSprite bird(int age) {
        int step = age / BIRD_FRAMES;
        int row = step < BIRD_LOOP ? step : BIRD_LOOP + (step - BIRD_LOOP) % (BIRD_ROWS - BIRD_LOOP);
        return birds[row].frame(age / 2 % 2);
    }

    /** {@code set} with the palette entries {@code entries} of {@code line} replaced by row {@code row} of {@code rows}. */
    private static SceneSpriteSet recolor(SceneSpriteSet set, int[] line, int[] entries, int[] rows, int row) {
        SceneSprite[] made = new SceneSprite[set.frameCount()];
        return new SceneSpriteSet() {
            @Override public int frameCount() { return set.frameCount(); }
            @Override public int[] animationFrames(int animationId) { return set.animationFrames(animationId); }
            @Override public int animationDelay(int animationId) { return set.animationDelay(animationId); }

            @Override
            public SceneSprite frame(int index) {
                if (index < 0 || index >= made.length) return set.frame(index);
                if (made[index] == null) {
                    SceneSprite source = set.frame(index);
                    made[index] = new SceneSprite(recolor(source.image()), source.originX(), source.originY());
                }
                return made[index];
            }

            private SceneImage recolor(SceneImage image) {
                int[] out = new int[image.width() * image.height()];
                for (int y = 0; y < image.height(); y++) {
                    for (int x = 0; x < image.width(); x++) {
                        int argb = image.pixel(x, y);
                        for (int i = 0; i < entries.length; i++) {
                            if (argb == line[entries[i]]) {
                                argb = rows[row * 3 + i];
                                break;
                            }
                        }
                        out[y * image.width() + x] = argb;
                    }
                }
                return new SceneImage(image.width(), image.height(), out);
            }
        };
    }
}
