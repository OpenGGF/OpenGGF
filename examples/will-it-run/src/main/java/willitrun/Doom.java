// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun;

import java.nio.charset.StandardCharsets;
import willitrun.api.Actors;
import willitrun.api.GameControl;
import willitrun.api.Materials;
import willitrun.api.Options;
import willitrun.api.Pad;
import willitrun.api.Renderer;
import willitrun.api.SaveStore;
import willitrun.api.Sound;
import willitrun.api.Specials;
import willitrun.api.Ui;
import willitrun.api.Video;
import willitrun.core.Rng;
import willitrun.core.Tables;
import willitrun.core.Wad;
import willitrun.info.Info;
import willitrun.world.GameState;

/**
 * One running game: the shared data and the part that implements each interface. Every part takes this in its
 * constructor and reads the other parts from it later, never during construction. {@code game.DoomApp} wires it.
 */
public final class Doom {
    public final Wad wad;
    public final Tables tables;
    public final Info info;
    public final Rng rng;
    public final GameState game = new GameState();
    public final Options options = new Options();
    public final Pad pad = new Pad();
    public final SaveStore saves;
    public Materials materials;
    public Video video;
    public Renderer renderer;
    public Actors actors;
    public Specials specials;
    public Sound sound;
    public Ui ui;
    public GameControl control;

    /** {@code tables} and {@code info} are the mod's willitrun/tables.bin and willitrun/info.bin. */
    public Doom(byte[] wad, byte[] tables, byte[] info, SaveStore saves) {
        this.wad = new Wad(wad);
        this.tables = new Tables(tables);
        this.info = new Info(info);
        if (this.wad.check("DEHACKED") >= 0)
            this.info.patchStates(new String(this.wad.lump("DEHACKED"), StandardCharsets.ISO_8859_1));
        this.rng = new Rng(this.tables);
        this.saves = saves;
    }
}
