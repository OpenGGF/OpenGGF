// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.core;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import willitrun.api.Skin;

/** An IWAD the player supplied, read whole. Lump numbers are directory positions; a later duplicate name wins. */
public final class Wad {
    private final byte[] data;
    private final String[] names;
    private final int[] offsets;
    private final int[] sizes;
    private final byte[][] cache;
    private final Map<String, Integer> last = new HashMap<>();
    private Skin skin;

    /** @throws IllegalArgumentException when the bytes are not a complete WAD */
    public Wad(byte[] data) {
        this.data = data;
        if (data.length < 12 || data[1] != 'W' || data[2] != 'A' || data[3] != 'D' || (data[0] != 'I' && data[0] != 'P'))
            throw new IllegalArgumentException("Not a WAD file");
        int count = i32(data, 4), directory = i32(data, 8);
        if (count < 0 || directory < 0 || (long) directory + 16L * count > data.length)
            throw new IllegalArgumentException("Truncated WAD file");
        names = new String[count];
        offsets = new int[count];
        sizes = new int[count];
        cache = new byte[count][];
        for (int i = 0; i < count; i++) {
            int at = directory + 16 * i;
            offsets[i] = i32(data, at);
            sizes[i] = i32(data, at + 4);
            names[i] = name(data, at + 8);
            if (sizes[i] < 0 || sizes[i] > 0 && (offsets[i] < 0 || (long) offsets[i] + sizes[i] > data.length))
                throw new IllegalArgumentException("Lump outside the WAD file: " + names[i]);
            last.put(names[i], i);
        }
    }

    public int count() { return names.length; }
    public String name(int lump) { return names[lump]; }
    public int size(int lump) { return skin == null ? sizes[lump] : lump(lump).length; }

    /** W_CheckNumForName: -1 when absent. Case is ignored. */
    public int check(String name) { return last.getOrDefault(name.toUpperCase(Locale.ROOT), -1); }

    /** W_GetNumForName. */
    public int num(String name) {
        int lump = check(name);
        if (lump < 0) throw new IllegalArgumentException("The WAD has no lump " + name);
        return lump;
    }

    /** The pictures in force, or null for the WAD's own. */
    public Skin skin() { return skin; }

    /** Changes the pictures. Call {@code reload} on the materials and video afterwards: they cache what they read. */
    public void skin(Skin skin) { this.skin = skin; }

    /** The lump's bytes, replaced by the skin where it has its own. Shared: never write to them. */
    public byte[] lump(int lump) {
        byte[] replaced = skin == null ? null : skin.lump(lump);
        return replaced != null ? replaced : original(lump);
    }

    /** The lump's bytes as the WAD has them. Shared: never write to them. */
    public byte[] original(int lump) {
        if (cache[lump] == null) cache[lump] = java.util.Arrays.copyOfRange(data, offsets[lump], offsets[lump] + sizes[lump]);
        return cache[lump];
    }

    public byte[] lump(String name) { return lump(num(name)); }

    public static int u8(byte[] b, int at) { return b[at] & 255; }
    public static int i16(byte[] b, int at) { return (short) ((b[at] & 255) | b[at + 1] << 8); }
    public static int u16(byte[] b, int at) { return (b[at] & 255) | (b[at + 1] & 255) << 8; }
    public static int i32(byte[] b, int at) { return u16(b, at) | u16(b, at + 2) << 16; }

    /** An 8-byte, NUL-padded name, upper-cased. */
    public static String name(byte[] b, int at) {
        int n = 0;
        while (n < 8 && b[at + n] != 0) n++;
        return new String(b, at, n, StandardCharsets.ISO_8859_1).toUpperCase(Locale.ROOT);
    }
}
