// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.mods.scene.SceneStorage;
import willitrun.api.SaveStore;

/** Saved games and doom.cfg in the folder OpenGGF keeps for the mod. */
record SaveFolder(SceneStorage storage) implements SaveStore {
    @Override public byte[] read(String name) { return storage.readBytes(name).orElse(null); }
    @Override public boolean write(String name, byte[] data) { return storage.writeBytes(name, data); }
}
