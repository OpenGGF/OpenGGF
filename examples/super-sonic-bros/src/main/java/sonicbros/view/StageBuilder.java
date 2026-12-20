package sonicbros.view;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.ArrayList;
import java.util.List;
import sonicbros.content.StageLayouts;
import sonicbros.content.Stages;
import sonicbros.sim.Arena;

/**
 * Builds a playable stage from its {@link Stages.Stage} entry: carves the main island and the
 * platforms out of the act's level kit, loads the zone objects a layout uses from the ROM, and
 * derives the collision {@link Arena} from the same floor lines the pictures show.
 *
 * <p>Zone objects are drawn from their own art and mappings, coloured with the act's palette:
 * each zone's misc art is the Nemesis file its level PLC loads at {@code ArtTile_<zone>Misc}
 * (plreq lines in the PLC tables, sonic3k.asm), and an object whose {@code art_tile} sits past
 * that base takes the difference as a negative tile offset.
 */
public final class StageBuilder {
    /** How a zone object's picture changes. */
    public enum Anim {
        /** One frame. */
        STILL,
        /** Ani_MHZMushroomCap: squashed (frame 1) under a rider, then 3,0,3,0 ... 2,0 after the throw. */
        CAP,
        /** Ani_SSZBouncyCloud: frames 3-7 every 12 frames, frame 0 while pressed. */
        CLOUD,
        /** Obj_DEZFloatingPlatform flips its mapping frame between 0 and 1 every frame. */
        FLICKER
    }

    /**
     * A drawable platform: the picture, where its top-left sits relative to the platform's
     * left/top, and the act column its art was carved from. A zone object instead has its
     * {@code sprites}: the platform's centre is the object's x and its surface lies
     * {@code surface} pixels above the object's y.
     */
    public record PlatformArt(SceneImage image, double offsetX, double offsetY, int levelX, SceneSpriteSet sprites,
            int frame, double surface, Anim anim) {
        public PlatformArt(SceneImage image, double offsetX, double offsetY, int levelX) {
            this(image, offsetX, offsetY, levelX, null, 0, 0, Anim.STILL);
        }
    }

    /**
     * Marble Garden's chain: {@code sprites} frame 1 is the anchor at the pivot and frame 0 a link,
     * drawn every 16 pixels from the pivot toward the platform (Obj_MGZSwingingPlatform's four
     * child sprites, sub_34074).
     */
    public record Chain(SceneSpriteSet sprites, int platform) { }

    /**
     * The stage under water: the island, platform and backdrop pictures recoloured from the act's
     * palette to its water palette, drawn below the water line as the game's H-blank palette swap
     * does.
     */
    /**
     * Hydrocity's flooded pictures, the palette swap for anything else drawn below the line, and
     * Obj_HCZWaveSplash's water surface (sonic3k.asm:43206-43266).
     */
    public record Flood(SceneImage island, List<SceneImage> platforms, SceneBackdrop backdrop, Recolour recolour,
            SceneSpriteSet surface) { }

    /** Everything a match on this stage needs. */
    public record Built(Stages.Stage stage, Arena arena, SceneImage island, double islandX, double islandY,
            List<PlatformArt> platforms, SceneBackdrop backdrop, SceneSpriteSet bumpers, Chain chain, Flood flood) {
        public Built(Stages.Stage stage, Arena arena, SceneImage island, double islandX, double islandY,
                List<PlatformArt> platforms, SceneBackdrop backdrop) {
            this(stage, arena, island, islandX, islandY, platforms, backdrop, null, null, null);
        }
    }

    private StageBuilder() { }

    /** Builds the stage, or returns null when the ROM has no kit for it. */
    public static Built build(SceneRomArt rom, Stages.Stage s) {
        SceneLevelKit kit = rom.levelKit(s.zone(), s.act());
        if (kit == null) return null;
        StageCarver carver = new StageCarver(kit);
        StageCarver.Piece main = carver.carve(s.x(), s.floorY(), s.width(), 12, 78, 22, s.zone() * 31L + 7);
        int median = median(main.surface());
        double left = -s.width() / 2.0;
        double[] surface = new double[s.width()];
        double[] bottom = new double[s.width()];
        for (int i = 0; i < s.width(); i++) {
            surface[i] = main.surface()[i] - median;
            bottom[i] = main.bottom()[i] - median;
        }
        StageLayouts.Parts parts = StageLayouts.parts(s.layout());
        List<Arena.Platform> platforms = parts.platforms();
        // Zone objects for the platforms, by platform index (missing or null: carve it from the act).
        List<PlatformArt> objects = new ArrayList<>();
        SceneSpriteSet bumperArt = null;
        Chain chain = null;
        int[] pal = kit.palette();
        switch (s.layout()) {
            case FLOATING -> {
                // Obj_FloatingPlatform, Angel Island act 1: Map_AIZFloatingPlatform over ArtNem_AIZCorkFloor at
                // ArtTile_AIZFloatingPlatform, palette line 2.
                SceneSpriteSet aiz = rom.sprites(RomSpriteRequest.of(0x38D586, RomSpriteRequest.Compression.NEMESIS, 0x0256A2, 2), pal);
                double grass = surfaceRow(aiz.frame(0));
                for (int i = 0; i < 3; i++) objects.add(object(aiz, 0, 32, grass, Anim.STILL));
            }
            case WHEEL -> {
                // Obj_MGZSwingingPlatform: Map_MGZSwingingPlatform over ArtNem_MGZMisc1 at ArtTile_MGZMisc1
                // (line 2); frame 2 is the platform, 1 the anchor and 0 a chain link.
                SceneSpriteSet mgz = rom.sprites(RomSpriteRequest.of(0x39382E, RomSpriteRequest.Compression.NEMESIS, 0x233318, 2), pal);
                objects.add(null);
                objects.add(null);
                objects.add(object(mgz, 2, 24, 12, Anim.STILL));
                chain = new Chain(mgz, 2);
            }
            case BUMPERS ->
                // Obj_Bumper: Map_Bumper over ArtNem_CNZMisc, art_tile ArtTile_CNZMisc+$13 (line 2).
                bumperArt = rom.sprites(RomSpriteRequest.of(0x394AB6, RomSpriteRequest.Compression.NEMESIS, 0x2322CE, 2)
                        .withTileOffset(-0x13), pal);
            case SHUTTLE -> {
                // Obj_LBZMovingPlatform: Map_LBZMovingPlatform over ArtNem_LBZMisc at ArtTile_LBZMisc (line 2).
                SceneSpriteSet lbz = rom.sprites(RomSpriteRequest.of(0x3959DE, RomSpriteRequest.Compression.NEMESIS, 0x025338, 2), pal);
                objects.add(object(lbz, 0, 32, 8, Anim.STILL));
            }
            case CAPS -> {
                // Obj_MHZMushroomCap: Map_MHZMushroomCap over ArtNem_MHZMisc, the light-spotted cap's art_tile
                // ArtTile_MHZMisc+$52 (line 2); it stands $12 above the cap's origin.
                SceneSpriteSet mhz = rom.sprites(RomSpriteRequest.of(0x14E846, RomSpriteRequest.Compression.NEMESIS, 0x03E1FE, 2)
                        .withTileOffset(-0x52), pal);
                objects.add(object(mhz, 0, 24, 0x12, Anim.CAP));
                objects.add(object(mhz, 0, 24, 0x12, Anim.CAP));
            }
            case CLOUDS -> {
                // Obj_SSZBouncyCloud: Map_SSZBouncyCloud over ArtNem_SSZMisc, art_tile ArtTile_SSZMisc+$102 (line 3).
                SceneSpriteSet ssz = rom.sprites(RomSpriteRequest.of(0x152BB2, RomSpriteRequest.Compression.NEMESIS, 0x046A44, 3)
                        .withTileOffset(-0x102), pal);
                objects.add(object(ssz, 3, 32, 0x10, Anim.CLOUD));
                objects.add(object(ssz, 3, 32, 0x10, Anim.CLOUD));
            }
            case PODS -> {
                // Obj_DEZFloatingPlatform: Map_DEZFloatingPlatform over ArtNem_DEZ2Extra, art_tile
                // ArtTile_DEZ2Extra+8 (line 1).
                SceneSpriteSet dez = rom.sprites(RomSpriteRequest.of(0x155FDA, RomSpriteRequest.Compression.NEMESIS, 0x025ACA, 1)
                        .withTileOffset(-8), pal);
                objects.add(object(dez, 0, 32, 0x10, Anim.FLICKER));
                objects.add(object(dez, 0, 32, 0x10, Anim.FLICKER));
            }
            default -> { }
        }
        List<PlatformArt> arts = new ArrayList<>();
        for (int i = 0; i < platforms.size(); i++) {
            PlatformArt obj = i < objects.size() ? objects.get(i) : null;
            if (obj != null) {
                arts.add(obj);
                continue;
            }
            Arena.Platform p = platforms.get(i);
            int w = (int) Math.round(p.x1() - p.x0());
            int px = carver.cropStart(s.x() + 24 + (i * 97) % Math.max(1, s.width() - w - 48), s.floorY(), w, 12,
                    Math.max(24, s.width() - w));
            StageCarver.Piece piece = carver.carve(px, s.floorY(), w, 12, 20, 9, s.zone() * 57L + i);
            int pm = median(piece.surface());
            arts.add(new PlatformArt(piece.image(), 0, -pm, px));
        }
        Arena arena = new Arena(left, surface, bottom, platforms, parts.bumpers(), parts.water(), left - 190, -left + 190, -290, 210,
                new double[] {left * 0.62, -left * 0.62, left * 0.22, -left * 0.22});
        SceneBackdrop backdrop = crop(kit.backdrop(), s.bgCrop());
        Flood flood = parts.water() == null ? null : flood(rom, s, pal, main.image(), arts, backdrop);
        return new Built(s, arena, main.image(), left, -median, arts, backdrop, bumperArt, chain, flood);
    }

    /**
     * A zone object as a platform's picture: {@code frame} of {@code sprites}, the object's x at
     * the platform's centre ({@code half} pixels from either end) and its y {@code surface} pixels
     * below the standing line.
     */
    private static PlatformArt object(SceneSpriteSet sprites, int frame, double half, double surface, Anim anim) {
        SceneSprite f = sprites.frame(frame);
        return new PlatformArt(f.image(), half - f.originX(), surface - f.originY(), -1, sprites, frame, surface, anim);
    }

    /**
     * The standing line of a sprite, in pixels above its origin: the first row at least half
     * covered (Angel Island's grass tufts poke above it).
     */
    private static double surfaceRow(SceneSprite f) {
        for (int y = 0; y < f.height(); y++) {
            int n = 0;
            for (int x = 0; x < f.width(); x++) if ((f.image().pixel(x, y) >>> 24) != 0) n++;
            if (n * 2 >= f.width()) return f.originY() - y;
        }
        return f.originY();
    }

    /**
     * Hydrocity act 1's water palette, Pal_HCZ1_Water (LoadWaterPalette's palette $31 for zone and act
     * $100, sonic3k.asm), at ROM $A8E5C: four lines, recolouring the stage below the water line.
     */
    static final int PAL_HCZ1_WATER = 0xA8E5C;
    /** ArtNem_HCZWaveSplash (Nemesis, 16 tiles). */
    static final int ART_NEM_HCZ_WAVE_SPLASH = 0x38FBB4;
    /** Map_HCZWaveSplash (sonic3k.asm:43268). */
    static final int MAP_HCZ_WAVE_SPLASH = 0x01F2CE;

    private static Flood flood(SceneRomArt rom, Stages.Stage s, int[] pal, SceneImage island, List<PlatformArt> arts,
            SceneBackdrop backdrop) {
        int[] water = rom.palette(PAL_HCZ1_WATER, 64);
        Recolour map = new Recolour(pal, water);
        List<SceneImage> ps = new ArrayList<>();
        for (PlatformArt a : arts) ps.add(map.apply(a.image()));
        // Obj_HCZWaveSplash: Map_HCZWaveSplash over ArtNem_HCZWaveSplash at ArtTile_HCZWaveSplash,
        // palette line 0, drawn on Water_level (sonic3k.asm:43206-43266).
        SceneSpriteSet surface = rom.sprites(RomSpriteRequest.of(ART_NEM_HCZ_WAVE_SPLASH, RomSpriteRequest.Compression.NEMESIS,
                MAP_HCZ_WAVE_SPLASH, 0), pal);
        return new Flood(map.apply(island), ps, new SceneBackdrop(map.apply(backdrop.image()), backdrop.bands()), map, surface);
    }

    /**
     * Swaps one palette for another in finished pictures. The carved pictures' colours are not
     * always the palette's exact values (the underside is shaded), so each colour takes the
     * nearest entry of {@code from} and moves by that entry's change to {@code to}, keeping its shading.
     */
    public static final class Recolour {
        private final int[] from;
        private final int[] to;
        private final java.util.Map<Integer, Integer> cache = new java.util.HashMap<>();

        Recolour(int[] from, int[] to) {
            this.from = from;
            this.to = to;
        }

        int colour(int rgb) {
            Integer hit = cache.get(rgb);
            if (hit != null) return hit;
            int best = 0;
            long bestD = Long.MAX_VALUE;
            // From the last line down, so a colour several lines share takes the level lines' swap.
            for (int i = Math.min(from.length, to.length) - 1; i >= 0; i--) {
                if (i % 16 == 0) continue; // each line's first entry is transparent
                long d = dist(rgb, from[i]);
                if (d < bestD) { bestD = d; best = i; }
            }
            int out = 0;
            for (int sh = 0; sh <= 16; sh += 8) {
                int c = ((rgb >> sh) & 0xFF) + ((to[best] >> sh) & 0xFF) - ((from[best] >> sh) & 0xFF);
                out |= Math.max(0, Math.min(255, c)) << sh;
            }
            cache.put(rgb, out);
            return out;
        }

        private static long dist(int a, int b) {
            long d = 0;
            for (int sh = 0; sh <= 16; sh += 8) {
                long x = ((a >> sh) & 0xFF) - ((b >> sh) & 0xFF);
                d += x * x;
            }
            return d;
        }

        /** {@code image} with every opaque pixel recoloured, alpha kept. */
        SceneImage apply(SceneImage image) {
            int[] px = image.pixels().clone();
            for (int i = 0; i < px.length; i++) {
                int a = px[i] & 0xFF000000;
                if (a == 0) continue;
                px[i] = a | colour(px[i] & 0xFFFFFF);
            }
            return new SceneImage(image.width(), image.height(), px);
        }
    }

    /** Keeps the columns and row ranges {@code spec} names ({@code "x,width;top-bottom,..."}), as one slow band. */
    static SceneBackdrop crop(SceneBackdrop bd, String spec) {
        if (spec == null) return bd;
        String[] parts = spec.split(";");
        String[] cols = parts[0].split(",");
        int x0 = Integer.parseInt(cols[0]);
        int w = Math.min(Integer.parseInt(cols[1]), bd.image().width() - x0);
        java.util.List<int[]> rows = new java.util.ArrayList<>();
        int total = 0;
        for (String r : parts[1].split(",")) {
            String[] ab = r.split("-");
            int a = Integer.parseInt(ab[0]);
            int b = Math.min(Integer.parseInt(ab[1]), bd.image().height());
            rows.add(new int[] {a, b});
            total += b - a;
        }
        int[] px = new int[w * total];
        int y = 0;
        for (int[] r : rows) {
            for (int sy = r[0]; sy < r[1]; sy++, y++) {
                for (int x = 0; x < w; x++) px[y * w + x] = bd.image().pixel(x0 + x, sy) | 0xFF000000;
            }
        }
        return new SceneBackdrop(new SceneImage(w, total, px), java.util.List.of(new SceneBackdrop.Band(0, total, 0.25, 0)));
    }

    private static int median(int[] values) {
        int[] copy = values.clone();
        java.util.Arrays.sort(copy);
        return copy[copy.length / 2];
    }
}
