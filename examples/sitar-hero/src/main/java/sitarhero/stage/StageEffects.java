package sitarhero.stage;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;

/**
 * The running game's own effect sprites for performance feedback, decoded from the ROM: a
 * collected ring's sparkle where a note is struck, and the invincibility stars circling the
 * performer while Star Power runs. Only Sonic 2 is mapped so far; {@link #load} returns null
 * for other games and the highway keeps its drawn rings.
 */
public final class StageEffects {
    /** A collected ring's sparkle: frames 4-7, six frames each (Ani_Ring, s2.asm:25430-25432). */
    private static final int SPARKLE_FIRST = 4, SPARKLE_FRAMES = 4, SPARKLE_STEP = 6;
    private final SceneSpriteSet ring, stars;

    private StageEffects(SceneSpriteSet ring, SceneSpriteSet stars) { this.ring = ring; this.stars = stars; }

    /** Sonic 2's ring sparkle and invincibility stars, or null for a game without them mapped. */
    public static StageEffects load(SceneRomArt rom) {
        if (rom == null || !rom.gameId().equals("s2")) return null;
        // Rings draw in palette line 1 (Obj25 art_tile $26BC); Emerald Hill's line 1 holds their gold.
        var kit = rom.levelKit(0, 0);
        int[] sonic = rom.characterPalette("sonic");
        if (kit == null || sonic == null) return null;
        int[] levelPalette = kit.palette();
        int[] starPalette = new int[64];
        System.arraycopy(sonic, 0, starPalette, 0, Math.min(16, sonic.length));
        // ArtNem_Ring (s2.asm:90534) with Obj25_MapUnc_12382 (s2.asm:25437).
        SceneSpriteSet ring = rom.sprites(RomSpriteRequest.of(0x7945C, RomSpriteRequest.Compression.NEMESIS, 0x12382, 1),
                levelPalette);
        // ArtNem_Invincible_stars (s2.asm:90483) with Obj35_MapUnc_1DCBC (s2.asm:42694), Sonic's line 0.
        SceneSpriteSet stars = rom.sprites(RomSpriteRequest.of(0x71F14, RomSpriteRequest.Compression.NEMESIS, 0x1DCBC, 0),
                starPalette);
        return new StageEffects(ring, stars);
    }

    /** Ticks a sparkle lasts. */
    public static int sparkleTicks() { return SPARKLE_FRAMES * SPARKLE_STEP; }

    /** A ring sparkle {@code age} ticks old, centred on ({@code x}, {@code y}). */
    public void sparkle(SceneCanvas c, int x, int y, long age) {
        if (age < 0 || age >= sparkleTicks()) return;
        SceneSprite frame = ring.frame(Math.min(ring.frameCount() - 1, SPARKLE_FIRST + (int) (age / SPARKLE_STEP)));
        if (frame != null) c.draw(frame, x, y, SceneDraw.plain());
    }

    /**
     * Invincibility stars circling ({@code x}, {@code y}): four stars a quarter turn apart,
     * each cycling through the star frames, as Obj35's children orbit the player.
     */
    public void stars(SceneCanvas c, int x, int y, long ticks) {
        int count = stars.frameCount();
        if (count == 0) return;
        for (int i = 0; i < 4; i++) {
            double angle = (ticks * 6 + i * 90) * Math.PI / 180;
            int sx = x + (int) Math.round(Math.cos(angle) * 18), sy = y + (int) Math.round(Math.sin(angle) * 18);
            SceneSprite frame = stars.frame((int) ((ticks / 2 + i) % count));
            if (frame != null) c.draw(frame, sx, sy, SceneDraw.plain());
        }
    }
}
