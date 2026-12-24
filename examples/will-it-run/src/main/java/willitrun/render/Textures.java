// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import willitrun.Doom;
import willitrun.api.Materials;
import willitrun.api.Skin;
import willitrun.core.Wad;
import willitrun.world.Level;
import willitrun.world.Sector;
import willitrun.world.Side;

/**
 * r_data.c: wall textures, floor and ceiling flats, sprite pictures and light tables. A texture is a list of patches;
 * it is put together the first time something draws it. A {@link Skin} may replace any picture, so everything read from
 * one can be dropped with {@link #reload}; names, numbers and heights are the WAD's and never change.
 */
public final class Textures implements Materials {
    /** Bytes kept per wall column. The column drawer wraps at 128 rows whatever the texture's height. */
    static final int COLUMN_SHIFT = 7;
    static final int COLUMN = 1 << COLUMN_SHIFT;
    private static final int FLAT = 64 * 64;

    private final Wad wad;
    private final Texture[] textures;
    private final Map<String, Integer> numbers = new HashMap<>();
    private final int[] textureTranslation;
    private final int[] flatTranslation;
    private final int firstFlat;
    private final int skyFlat;
    private final byte[][] flats;
    /** Picture lumps by lump number, with room after the end for the column drawer to overshoot. */
    private final byte[][] patches;
    private byte[] colormaps;

    /** One TEXTURE1/TEXTURE2 entry and, once drawn, its columns. */
    private static final class Texture {
        String name;
        int width, height, widthMask;
        int[] originX, originY, patch;
        /** 128 bytes per column. */
        byte[] walls;
        /** Per column: the array and position of its posts, for walls you can see through. Null until composed. */
        byte[][] posts;
        int[] postsAt;
    }

    public Textures(Doom doom) {
        wad = doom.wad;
        patches = new byte[wad.count()][];
        colormaps = wad.lump("COLORMAP");

        byte[] names = wad.lump("PNAMES");
        int[] lumps = new int[Wad.i32(names, 0)];
        for (int i = 0; i < lumps.length; i++) lumps[i] = wad.check(Wad.name(names, 4 + 8 * i));
        byte[] first = wad.lump("TEXTURE1");
        byte[] second = wad.check("TEXTURE2") >= 0 ? wad.lump("TEXTURE2") : new byte[4];
        int count = Wad.i32(first, 0);
        textures = new Texture[count + Wad.i32(second, 0)];
        for (int i = 0; i < textures.length; i++) {
            textures[i] = i < count ? texture(first, i, lumps) : texture(second, i - count, lumps);
            numbers.putIfAbsent(textures[i].name, i);
        }
        textureTranslation = identity(textures.length);

        firstFlat = wad.num("F_START") + 1;
        flats = new byte[wad.num("F_END") - firstFlat][];
        flatTranslation = identity(flats.length);
        skyFlat = flat("F_SKY1");
    }

    /** The original has one spare entry too: an animation's last frame may write there. */
    private static int[] identity(int count) {
        int[] table = new int[count + 1];
        for (int i = 0; i < count; i++) table[i] = i;
        return table;
    }

    private static Texture texture(byte[] lump, int index, int[] lumps) {
        int at = Wad.i32(lump, 4 + 4 * index);
        Texture t = new Texture();
        t.name = Wad.name(lump, at);
        t.width = Wad.i16(lump, at + 12);
        t.height = Wad.i16(lump, at + 14);
        int count = Wad.i16(lump, at + 20);
        t.originX = new int[count];
        t.originY = new int[count];
        t.patch = new int[count];
        for (int i = 0, p = at + 22; i < count; i++, p += 10) {
            t.originX[i] = Wad.i16(lump, p);
            t.originY[i] = Wad.i16(lump, p + 2);
            t.patch[i] = lumps[Wad.i16(lump, p + 4)];
            if (t.patch[i] < 0) throw new IllegalArgumentException("Texture " + t.name + " needs a patch the WAD lacks");
        }
        return t;
    }

    @Override public int texture(String name) {
        int number = checkTexture(name);
        if (number < 0) throw new IllegalArgumentException("The WAD has no texture " + name);
        return number;
    }

    @Override public int checkTexture(String name) {
        if (name.startsWith("-")) return 0;
        return numbers.getOrDefault(name.toUpperCase(Locale.ROOT), -1);
    }

    @Override public int textureHeight(int texture) { return textures[texture].height << 16; }
    @Override public int textureCount() { return textures.length; }
    @Override public int flat(String name) { return wad.num(name) - firstFlat; }
    @Override public int flatCount() { return flats.length; }
    @Override public int[] textureTranslation() { return textureTranslation; }
    @Override public int[] flatTranslation() { return flatTranslation; }
    @Override public int skyFlat() { return skyFlat; }

    @Override public void reload() {
        for (Texture t : textures) {
            t.walls = null;
            t.posts = null;
        }
        Arrays.fill(flats, null);
        Arrays.fill(patches, null);
        colormaps = wad.lump("COLORMAP");
    }

    /** COLORMAP: 32 light levels, the invulnerability map and a black one, 256 bytes each. */
    byte[] colormaps() { return colormaps; }

    /** Column number bits that count; the original repeats a texture at the largest power of two that fits. */
    int widthMask(int texture) { return composed(texture).widthMask; }

    /** A flat's 64x64 pixels. */
    byte[] flatPixels(int flat) {
        byte[] pixels = flats[flat];
        if (pixels == null) {
            pixels = wad.lump(firstFlat + flat);
            if (pixels.length < FLAT) pixels = Arrays.copyOf(pixels, FLAT);
            flats[flat] = pixels;
        }
        return pixels;
    }

    /**
     * A picture lump. A scaled column can read up to 127 bytes past its last post, so there are zeros after the end
     * where the original read whatever memory followed.
     */
    byte[] patch(int lump) {
        byte[] data = patches[lump];
        if (data == null) {
            data = wad.lump(lump);
            data = patches[lump] = Arrays.copyOf(data, data.length + COLUMN + 4);
        }
        return data;
    }

    /** All columns of a wall texture, 128 bytes each. */
    byte[] walls(int texture) { return composed(texture).walls; }

    /** The array holding a see-through column's posts, which start at {@link #postsAt}. */
    byte[] posts(int texture, int column) { return composed(texture).posts[column]; }

    int postsAt(int texture, int column) { return composed(texture).postsAt[column]; }

    private Texture composed(int texture) {
        Texture t = textures[texture];
        if (t.walls != null) return t;
        Skin.Wall wall = wad.skin() == null ? null : wad.skin().wall(t.name, t.width, t.height);
        if (wall != null) replace(t, wall);
        else compose(t);
        return t;
    }

    /** A skin's columns, each also stored as one post from top to bottom. A sky may be wider than the WAD's. */
    private static void replace(Texture t, Skin.Wall wall) {
        t.widthMask = Integer.highestOneBit(wall.width()) - 1;
        t.posts = new byte[wall.width()][];
        t.postsAt = new int[wall.width()];
        boolean[] opaque = new boolean[COLUMN];
        Arrays.fill(opaque, true);
        byte[] column = new byte[COLUMN];
        for (int x = 0; x < wall.width(); x++) {
            System.arraycopy(wall.columns(), x << COLUMN_SHIFT, column, 0, COLUMN);
            t.posts[x] = blockPosts(column, opaque, 0, Math.min(t.height, COLUMN));
        }
        t.walls = wall.columns();
    }

    /**
     * R_GenerateLookup and R_GenerateComposite. A column that only one patch covers is read straight from that patch,
     * so a texture shorter than 128 rows shows the bytes that follow the column in the lump. A column with several
     * patches is drawn into a block, where the next such column follows.
     */
    private void compose(Texture t) {
        t.widthMask = Integer.highestOneBit(t.width) - 1;
        int[] covered = new int[t.width], lump = new int[t.width], at = new int[t.width];
        for (int p = 0; p < t.patch.length; p++) {
            byte[] data = patch(t.patch[p]);
            int left = t.originX[p], right = Math.min(left + Wad.i16(data, 0), t.width);
            for (int x = Math.max(left, 0); x < right; x++) {
                covered[x]++;
                lump[x] = t.patch[p];
                at[x] = Wad.i32(data, 8 + 4 * (x - left));
            }
        }
        int size = 0;
        for (int x = 0; x < t.width; x++) {
            if (covered[x] == 1) continue;
            at[x] = size;
            size += t.height;
        }
        byte[] block = new byte[size + COLUMN];
        boolean[] opaque = new boolean[size];
        for (int p = 0; p < t.patch.length; p++) {
            byte[] data = patch(t.patch[p]);
            int left = t.originX[p], right = Math.min(left + Wad.i16(data, 0), t.width);
            for (int x = Math.max(left, 0); x < right; x++)
                if (covered[x] > 1)
                    drawPosts(data, Wad.i32(data, 8 + 4 * (x - left)), block, opaque, at[x], t.originY[p], t.height);
        }
        byte[] walls = new byte[t.width << COLUMN_SHIFT];
        t.posts = new byte[t.width][];
        t.postsAt = new int[t.width];
        for (int x = 0; x < t.width; x++) {
            if (covered[x] == 1) {
                t.posts[x] = patch(lump[x]);
                t.postsAt[x] = at[x];
                System.arraycopy(t.posts[x], at[x] + 3, walls, x << COLUMN_SHIFT, COLUMN);
            } else {
                t.posts[x] = blockPosts(block, opaque, at[x], t.height);
                System.arraycopy(block, at[x], walls, x << COLUMN_SHIFT, COLUMN);
            }
        }
        t.walls = walls;
    }

    /** R_DrawColumnInCache, which skips rows above the texture without skipping their pixels. */
    private static void drawPosts(byte[] data, int post, byte[] block, boolean[] opaque, int column, int originY, int height) {
        for (; data[post] != -1; post += Wad.u8(data, post + 1) + 4) {
            int row = originY + Wad.u8(data, post), count = Wad.u8(data, post + 1);
            if (row < 0) {
                count += row;
                row = 0;
            }
            count = Math.min(count, height - row);
            if (count <= 0) continue;
            System.arraycopy(data, post + 3, block, column + row, count);
            Arrays.fill(opaque, column + row, column + row + count, true);
        }
    }

    /**
     * Posts for a see-through column made of several patches. The original read the raw block as if it were posts and
     * drew garbage (the "medusa effect"), which depended on memory contents; this draws the column as designed.
     */
    private static byte[] blockPosts(byte[] block, boolean[] opaque, int column, int height) {
        byte[] posts = new byte[3 * height + 1 + COLUMN + 4];
        int out = 0;
        for (int row = 0; row < Math.min(height, 254); ) {
            int start = row;
            while (row < Math.min(height, 254) && opaque[column + row] == opaque[column + start]) row++;
            if (!opaque[column + start]) continue;
            posts[out] = (byte) start;
            posts[out + 1] = (byte) (row - start);
            System.arraycopy(block, column + start, posts, out + 3, row - start);
            out += row - start + 4;
        }
        posts[out] = -1;
        return posts;
    }

    /** R_PrecacheLevel for walls and flats, so that a new room does not cost a slow frame. */
    void prepare(Level level, int skyTexture) {
        for (Sector s : level.sectors) {
            flatPixels(flatTranslation[s.floorpic]);
            flatPixels(flatTranslation[s.ceilingpic]);
        }
        for (Side s : level.sides) {
            walls(textureTranslation[s.toptexture]);
            walls(textureTranslation[s.midtexture]);
            walls(textureTranslation[s.bottomtexture]);
        }
        walls(skyTexture);
    }
}
