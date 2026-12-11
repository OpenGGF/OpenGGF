package starpost.ruins;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.RomSpriteRequest.Compression;
import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSpriteSet;
import com.openggf.mods.scene.art.StockSceneArt;
import java.util.HashMap;
import java.util.Map;
import starpost.art.Art;
import starpost.art.AssetFailures;
import com.openggf.mods.scene.art.SceneArtCache;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * The Ruins' pictures, all from the player's ROMs: Sonic 1's Marble, Labyrinth and Scrap Brain
 * level kits (blocks, collision, backgrounds, palettes), Labyrinth's underwater palette, the
 * zones' badniks in their own palettes, spikes, air bubbles and the water surface (addresses
 * from s1disasm's sonic.lst); Sonic 3 &amp; Knuckles' explosion, rings, monitors, springs and Star
 * Post come from {@link Art}. Kits are built the first time a band is entered (up to a second
 * each), never in draw.
 */
public final class RuinsArt implements ChamberGen.Kits {
    /** Pal_LZWater: Labyrinth's four palette lines below the water line. */
    private static final int PAL_LZ_WATER = 0x2460;

    public final Art art;
    public final SceneRomArt s1;
    private final AssetFailures failures;
    private final SceneArtCache sprites;
    public List<AssetFailures.Failure> failures() { return failures.failures(); }
    private final Map<Integer, RomKit> kits = new HashMap<>();
    private final Map<Long, SceneImage> blocks = new HashMap<>();
    private final Map<Integer, Map<Integer, Integer>> waterMaps = new HashMap<>();
    private final Map<Integer, SceneSpriteSet> badniks = new HashMap<>();
    private final Map<Integer, SceneSpriteSet> missiles = new HashMap<>();
    private final Map<Integer, SceneSpriteSet> spikes = new HashMap<>();
    public final SceneSpriteSet explosion;
    private SceneSpriteSet bubbles;
    private final Map<Integer, SceneSpriteSet> surfaces = new HashMap<>();
    private SceneSpriteSet greenBlock;
    private final SceneImage[] lavaSurface = new SceneImage[3];
    private final int[][] magmaSource = new int[3][];
    private final Map<Integer, SceneImage> magma = new HashMap<>();
    /** v_oscillate+$A over its 360-frame period: oscillator 2 ({@code dc.w $80, 0}, speed 2, limit $20). */
    private final byte[] magmaOscillation = magmaOscillation();

    public RuinsArt(Art art) {
        this(art, art::ticks);
    }
    public RuinsArt(Art art, LongSupplier clock) {
        this.art = art;
        art.requireOpen();
        this.s1 = art.s1;
        this.failures = new AssetFailures(art.owner(), clock);
        this.sprites = new SceneArtCache(s1, 32);
        this.explosion = art.s3k.sprites(StockSceneArt.S3K_EXPLOSION.request(art.s3k), art.aizPalette);
    }

    @Override
    public Kit kit(int zone, int act) {
        return romKit(zone, act);
    }

    public RomKit romKit(int zone, int act) {
        art.requireOpen();
        int key = zone * 8 + act;
        RomKit kit = kits.get(key);
        if (kit == null) {
            kit = failures.load("ruins:kit:" + zone + ":" + act, () -> {
                SceneLevelKit stock = s1.levelKit(zone, act);
                return stock == null ? null : new RomKit(stock);
            });
            if (kit != null) kits.put(key, kit);
        }
        return kit;
    }

    /** A block's picture, recoloured with Labyrinth's underwater palette when {@code wet}. */
    public SceneImage block(int zone, int act, int id, boolean wet) {
        art.requireOpen();
        long key = ((long) zone * 8 + act) << 32 | (long) id << 1 | (wet ? 1 : 0);
        SceneImage image = blocks.get(key);
        if (image == null) {
            RomKit kit = romKit(zone, act);
            if (kit == null || id <= 0) {
                return null;
            }
            image = kit.kit.blockImage(id);
            if (wet) {
                image = recolour(image, waterMap(zone, act));
            }
            blocks.put(key, image);
        }
        return image;
    }

    /** The act's own palette mapped, entry by entry, to Pal_LZWater (how the ROM recolours below the line). */
    private Map<Integer, Integer> waterMap(int zone, int act) {
        int key = zone * 8 + act;
        Map<Integer, Integer> map = waterMaps.get(key);
        if (map == null) {
            map = new HashMap<>();
            int[] dry = romKit(zone, act).kit.palette();
            int[] wet = s1.palette(PAL_LZ_WATER, 64);
            for (int i = 0; i < Math.min(dry.length, wet.length); i++) {
                map.putIfAbsent(dry[i] & 0xFFFFFF, wet[i] & 0xFFFFFF);
            }
            waterMaps.put(key, map);
        }
        return map;
    }

    private static SceneImage recolour(SceneImage image, Map<Integer, Integer> map) {
        int[] px = image.pixels();
        for (int i = 0; i < px.length; i++) {
            if (px[i] >>> 24 != 0) {
                Integer to = map.get(px[i] & 0xFFFFFF);
                if (to != null) {
                    px[i] = (px[i] & 0xFF000000) | to;
                }
            }
        }
        return new SceneImage(image.width(), image.height(), px);
    }

    public SceneBackdrop backdrop(int zone, int act) {
        RomKit kit = romKit(zone, act);
        return kit == null ? null : kit.kit.backdrop();
    }

    /**
     * The band under Labyrinth's water: sprites loaded for it take Pal_LZWater, cell for cell, as
     * the VDP switches palettes at the water line. Pass it wherever a band picks a palette.
     */
    public static final int UNDERWATER = 3;

    /** A band's palette: its first act's four lines (badniks and hazards are coloured with it). */
    public int[] palette(int band) {
        if (band == UNDERWATER) return lzWater();
        RomKit kit = romKit(RuinsRules.zone(band), 0);
        return kit == null ? art.ghzPalette : kit.kit.palette();
    }

    /**
     * A badnik's frames in its band's palette, on the palette line its object uses (Tile_Pal2 is
     * line 1). Art and mappings from sonic.lst.
     */
    public SceneSpriteSet badnik(int kind, int band) {
        art.requireOpen();
        int key = kind * 4 + band;
        SceneSpriteSet set = badniks.get(key);
        if (set == null) {
            RomSpriteRequest request = switch (kind) {
                case Badnik.CATERKILLER -> RomSpriteRequest.of(0x39076, Compression.NEMESIS, 0x1751A, 1); // Nem_Cater, Map_Cat
                case Badnik.BATBRAIN -> RomSpriteRequest.of(0x386BC, Compression.NEMESIS, 0x108CA, 0);   // Nem_Basaran, Map_Bas
                case Badnik.BUZZ_BOMBER -> RomSpriteRequest.of(0x3639E, Compression.NEMESIS, 0xA0B4, 0);  // Nem_Buzz, Map_Buzz
                case Badnik.YADRIN -> RomSpriteRequest.of(0x382D4, Compression.NEMESIS, 0xFFBA, 1);      // Nem_Yadrin, Map_Yad
                case Badnik.JAWS -> RomSpriteRequest.of(0x3727E, Compression.NEMESIS, 0xB2FA, 1);        // Nem_Jaws, Map_Jaws
                case Badnik.BURROBOT -> RomSpriteRequest.of(0x3692C, Compression.NEMESIS, 0xB4E6, 0);    // Nem_Burrobot, Map_Burro
                case Badnik.ORBINAUT -> RomSpriteRequest.of(0x38E98, Compression.NEMESIS, 0x125B8, 0);   // Nem_Orbinaut, Map_Orb
                case Badnik.BOMB -> RomSpriteRequest.of(0x38C00, Compression.NEMESIS, 0x122FC, 0);       // Nem_Bomb, Map_Bomb
                default -> RomSpriteRequest.of(0x35AF0, Compression.NEMESIS, 0x94E0, 1);                 // Nem_BallHog, Map_Hog
            };
            set = load(request, palette(band));
            if (set != null) badniks.put(key, set);
        }
        return set;
    }

    /** Pal_LZWater's 64 colours, read once. */
    private int[] lzWater;
    private int[] lzWater() {
        if (lzWater == null) lzWater = s1.palette(PAL_LZ_WATER, 64);
        return lzWater;
    }
    private final Map<Object, SceneSpriteSet> wet = new HashMap<>();
    private final Map<Integer, SceneSpriteSet> rings = new HashMap<>();

    /** A Sonic 1 sprite on the player's line 0 (animals): Pal_Sonic's cells to Pal_LZWater's line 0. */
    public SceneSpriteSet wetPlayerLine(SceneSpriteSet dry) {
        if (dry == null) return null;
        return wet.computeIfAbsent(java.util.List.of(dry, "s1-line0"), k -> new WetSprites(dry,
                java.util.Arrays.copyOf(art.ghzPalette, 16), java.util.Arrays.copyOf(lzWater(), 16)));
    }

    /**
     * A Sonic 3 &amp; Knuckles sprite coloured with its player line (explosion, monitors) as it shows
     * below the line: that line's cells take the host's underwater player line {@code waterLine}.
     */
    public SceneSpriteSet wetS3k(SceneSpriteSet dry, int[] waterLine) {
        if (dry == null || waterLine == null) return dry;
        return wet.computeIfAbsent(java.util.List.of(dry, java.util.Arrays.hashCode(waterLine)), k -> new WetSprites(dry,
                java.util.Arrays.copyOf(art.aizPalette, 16), waterLine));
    }

    /** Sonic 1's ring (Nem_Ring, Map_Ring) on palette line 1 of the band's zone, as Obj25 draws it. */
    public SceneSpriteSet ring(int band) {
        art.requireOpen();
        return rings.computeIfAbsent(band, b -> load(RomSpriteRequest.of(0x39A0E, Compression.NEMESIS, 0xA610, 1), palette(b)));
    }

    /** The Buzz Bomber's missile (Map_Missile, palette line 1). */
    public SceneSpriteSet missile(int band) {
        art.requireOpen();
        return missiles.computeIfAbsent(band, b -> load(RomSpriteRequest.of(0x3639E, Compression.NEMESIS, 0xA184, 1),
                palette(b)));
    }

    /** Upright spikes (Nem_Spikes, Map_Spike). */
    public SceneSpriteSet spikes(int band) {
        art.requireOpen();
        return spikes.computeIfAbsent(band, b -> load(RomSpriteRequest.of(0x2FCFE, Compression.NEMESIS, 0xD676, 0),
                palette(b)));
    }

    /** Labyrinth's air bubbles and countdown numbers (Nem_Bubbles, Map_Bub). */
    public SceneSpriteSet bubbles() {
        art.requireOpen();
        if (bubbles == null) {
            bubbles = load(RomSpriteRequest.of(0x30EE8, Compression.NEMESIS, 0x130A0, 0), palette(RuinsRules.LABYRINTH));
        }
        return bubbles;
    }

    /**
     * Labyrinth's water surface (Nem_Water, Map_Surf, palette line 2: Obj1B's Tile_Pal3), dry or
     * {@link #UNDERWATER}.
     */
    public SceneSpriteSet surface(boolean underwater) {
        art.requireOpen();
        int band = underwater ? UNDERWATER : RuinsRules.LABYRINTH;
        return surfaces.computeIfAbsent(band, b -> load(RomSpriteRequest.of(0x302E6, Compression.NEMESIS, 0x11840, 2), palette(b)));
    }

    /** Marble Zone's smashable green block (Nem_MzBlock, Map_Smab, palette line 2). */
    public SceneSpriteSet greenBlock() {
        art.requireOpen();
        if (greenBlock == null) {
            greenBlock = load(RomSpriteRequest.of(0x33670, Compression.NEMESIS, 0x10460, 2), palette(RuinsRules.MARBLE));
        }
        return greenBlock;
    }

    /**
     * Marble Zone's lava surface (Art_MzLava1: three frames of 4x2 tiles, column by column, on
     * palette line 3), which AniArt_MZ swaps every 20 frames. The kit leaves these tiles blank.
     */
    public SceneImage lavaSurface(int frame) {
        art.requireOpen();
        if (lavaSurface[frame] == null) {
            lavaSurface[frame] = lavaTiles(0x67516, frame * 8, 4, 2, true);
        }
        return lavaSurface[frame];
    }

    /**
     * The magma under it at a level tick. Art_MzLava2 is not tiles: each of its three frames is a
     * 32x32 bitmap of 16-byte rows. AniArt_MZ_Magma (s1disasm _inc/AnimateLevelGfx.asm) rebuilds
     * 16 tiles every second frame as four 8-pixel columns, each taking every row's bytes from
     * {@code (v_oscillate+$A + 4 * column) & $F} onwards (wrapping in the row), with the source
     * frame following the lava surface's.
     */
    public SceneImage magma(int frame, long ticks) {
        art.requireOpen();
        int osc = magmaOscillation[(int) ((ticks & ~1L) % magmaOscillation.length)] & 0xFF;
        int key = frame * 16 + (osc & 0x0F);
        SceneImage image = magma.get(key);
        if (image != null) {
            return image;
        }
        if (magmaSource[frame] == null) {
            // The frame's 16 "tiles" in ROM order; tile k holds source rows 2k and 2k+1.
            SceneImage raw = lavaTiles(0x67816, frame * 16, 16, 1, false);
            if (raw == null) {
                return null;
            }
            int[] source = new int[32 * 32];
            for (int row = 0; row < 32; row++) {
                for (int x = 0; x < 32; x++) {
                    int b = row * 16 + x / 2;
                    int tile = b / 32, offset = b % 32;
                    source[row * 32 + x] = raw.pixel(tile * 8 + (offset % 4) * 2 + x % 2, offset / 4);
                }
            }
            magmaSource[frame] = source;
        }
        int[] source = magmaSource[frame], out = new int[32 * 32];
        for (int column = 0; column < 4; column++) {
            int shift = ((osc + 4 * column) & 0x0F) * 2;
            for (int row = 0; row < 32; row++) {
                for (int x = 0; x < 8; x++) {
                    out[row * 32 + column * 8 + x] = source[row * 32 + ((shift + x) & 31)];
                }
            }
        }
        image = new SceneImage(32, 32, out);
        magma.put(key, image);
        return image;
    }

    private static byte[] magmaOscillation() {
        byte[] table = new byte[360];
        int value = 0x80, delta = 0;
        boolean down = false;
        for (int i = 0; i < table.length; i++) {
            delta = (delta + (down ? -2 : 2)) & 0xFFFF;
            value = (value + delta) & 0xFFFF;
            int high = value >> 8;
            down = high >= 0x20; // OscillateNumDo flips at the limit both ways
            table[i] = (byte) high;
        }
        return table;
    }

    private SceneImage lavaTiles(int address, int first, int widthTiles, int heightTiles, boolean columnMajor) {
        int[] line = new int[16];
        System.arraycopy(palette(RuinsRules.MARBLE), 48, line, 0, 16);
        return failures.load("ruins:tiles:" + address + ":" + first,
                () -> s1.tiles(address, Compression.UNCOMPRESSED, first, widthTiles, heightTiles, columnMajor, line));
    }

    private SceneSpriteSet load(RomSpriteRequest request, int[] palette) {
        art.requireOpen();
        return failures.load("ruins:sprites:" + request + ":" + java.util.Arrays.hashCode(palette),
                () -> sprites.sprites(request, palette));
    }
}
