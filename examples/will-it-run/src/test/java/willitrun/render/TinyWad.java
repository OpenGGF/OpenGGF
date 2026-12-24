// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import willitrun.Doom;

/** Builds a small WAD in memory, with made-up pictures, so tests need no game data. */
final class TinyWad {
    private final List<String> names = new ArrayList<>();
    private final List<byte[]> lumps = new ArrayList<>();
    private final List<String> patchNames = new ArrayList<>();
    private final List<byte[]> textures = new ArrayList<>();

    TinyWad() {
        byte[] playpal = new byte[14 * 768], colormap = new byte[34 * 256];
        for (int i = 0; i < playpal.length; i++) playpal[i] = (byte) (i / 3);
        // Each light level adds its number to the colour, which makes the level used easy to read back.
        for (int i = 0; i < colormap.length; i++) colormap[i] = (byte) (i + (i >> 8));
        lump("PLAYPAL", playpal).lump("COLORMAP", colormap);
    }

    TinyWad lump(String name, byte[] data) {
        names.add(name);
        lumps.add(data);
        return this;
    }

    /** A picture from rows of characters: a space is see-through, anything else is its own colour number. */
    static byte[] picture(int left, int top, String... rows) {
        int width = rows[0].length();
        ByteBuffer out = ByteBuffer.allocate(8 + width * (4 + rows.length * 5 + 1)).order(ByteOrder.LITTLE_ENDIAN);
        out.putShort((short) width).putShort((short) rows.length).putShort((short) left).putShort((short) top);
        out.position(8 + 4 * width);
        for (int x = 0; x < width; x++) {
            out.putInt(8 + 4 * x, out.position());
            for (int y = 0; y < rows.length; y++) {
                int end = y;
                while (end < rows.length && rows[end].charAt(x) != ' ') end++;
                if (end == y) continue;
                out.put((byte) y).put((byte) (end - y)).put((byte) 0);
                for (; y < end; y++) out.put((byte) rows[y].charAt(x));
                out.put((byte) 0);
            }
            out.put((byte) 255);
        }
        return java.util.Arrays.copyOf(out.array(), out.position());
    }

    /** A wall texture; {@code parts} holds patch name, x and y for each patch. */
    TinyWad texture(String name, int width, int height, Object... parts) {
        ByteBuffer out = ByteBuffer.allocate(22 + 10 * parts.length / 3).order(ByteOrder.LITTLE_ENDIAN);
        out.put(padded(name)).putInt(0).putShort((short) width).putShort((short) height).putInt(0);
        out.putShort((short) (parts.length / 3));
        for (int i = 0; i < parts.length; i += 3) {
            String patch = (String) parts[i];
            if (!patchNames.contains(patch)) patchNames.add(patch);
            out.putShort(((Integer) parts[i + 1]).shortValue()).putShort(((Integer) parts[i + 2]).shortValue());
            out.putShort((short) patchNames.indexOf(patch)).putInt(0);
        }
        textures.add(out.array());
        return this;
    }

    private static byte[] padded(String name) {
        return java.util.Arrays.copyOf(name.getBytes(StandardCharsets.US_ASCII), 8);
    }

    /** Finishes PNAMES and TEXTURE1 and starts a game with them. */
    Doom start() {
        ByteBuffer pnames = ByteBuffer.allocate(4 + 8 * patchNames.size()).order(ByteOrder.LITTLE_ENDIAN);
        pnames.putInt(patchNames.size());
        for (String name : patchNames) pnames.put(padded(name));
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        ByteBuffer directory = ByteBuffer.allocate(4 + 4 * textures.size()).order(ByteOrder.LITTLE_ENDIAN);
        directory.putInt(textures.size());
        for (byte[] texture : textures) {
            directory.putInt(directory.capacity() + list.size());
            list.writeBytes(texture);
        }
        ByteArrayOutputStream texture1 = new ByteArrayOutputStream();
        texture1.writeBytes(directory.array());
        texture1.writeBytes(list.toByteArray());
        lump("PNAMES", pnames.array()).lump("TEXTURE1", texture1.toByteArray());

        int size = 12;
        for (byte[] data : lumps) size += data.length + 16;
        ByteBuffer wad = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        wad.put("IWAD".getBytes(StandardCharsets.US_ASCII)).putInt(lumps.size()).putInt(size - 16 * lumps.size());
        for (byte[] data : lumps) wad.put(data);
        for (int i = 0, at = 12; i < lumps.size(); at += lumps.get(i++).length)
            wad.putInt(at).putInt(lumps.get(i).length).put(padded(names.get(i)));
        return doom(wad.array());
    }

    static Doom doom(byte[] wad) {
        Doom doom = new Doom(wad, resource("tables.bin"), resource("info.bin"), null);
        doom.materials = new Textures(doom);
        doom.video = new Pictures(doom);
        return doom;
    }

    static byte[] resource(String name) {
        try (InputStream in = TinyWad.class.getResourceAsStream("/willitrun/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
