// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;
import java.io.IOException;
import java.io.UncheckedIOException;

public final class WillItRunMod implements GgfMod {
    private static final int TABLE_LIMIT = 1 << 20;

    @Override public void register(ModContext context) {
        // The mod's own files can be read only now, not once the scene is open.
        byte[] tables = read(context, "willitrun/tables.bin"), info = read(context, "willitrun/info.bin");
        context.registerTitleEntry("Will It Run?", () -> new DoomScene(tables, info, WadFinder.onThisComputer()));
    }

    private static byte[] read(ModContext context, String name) {
        try {
            return context.modAssets().readBounded(name, TABLE_LIMIT);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
