package com.openggf.mods.scene.host;

import com.openggf.data.RomByteReader;
import com.openggf.mods.scene.SceneContext;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;

/** Only the host's current, decoded logical cartridge windows. Never send a filename or a ROM handle. */
public final class SessionMedia {
    private SessionMedia() { }

    public static int write(SceneContext context, List<String> allowed, ByteBuffer out) throws IOException {
        SceneRomLibrary library = ModSceneHost.visitLibrary(context);
        for (String game : allowed) {
            var rom = library == null ? null : library.sourceRom(game);
            if (rom == null) {
                out.putInt(0);
                continue;
            }
            RomByteReader reader = RomByteReader.fromRom(rom);
            out.putInt(reader.size());
            for (int i = 0; i < reader.size(); i += 256 * 1024) {
                out.put(reader.slice(i, Math.min(256 * 1024, reader.size() - i)));
            }
        }
        return out.position();
    }

    public static SceneRomLibrary read(List<String> allowed, ByteBuffer in) throws IOException {
        var readers = new LinkedHashMap<String, RomByteReader>();
        for (String game : allowed) {
            int length = in.getInt();
            if (length < 0 || length > in.remaining()) throw new IOException("Invalid scene ROM size");
            if (length == 0) continue;
            byte[] bytes = new byte[length];
            in.get(bytes);
            readers.put(game, RomByteReader.fromBytes(bytes));
        }
        if (in.hasRemaining()) throw new IOException("Unexpected scene ROM data");
        return readers.isEmpty() ? null : SceneRomLibrary.openReaders(readers, allowed.get(0));
    }
}
