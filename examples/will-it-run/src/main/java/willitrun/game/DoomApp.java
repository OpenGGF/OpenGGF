// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import java.util.zip.CRC32;
import willitrun.Doom;
import willitrun.api.Event;
import willitrun.api.AudioOut;
import willitrun.api.SaveStore;
import willitrun.core.Fixed;
import willitrun.core.Screen;
import willitrun.core.Wad;
import willitrun.map.MapSpecials;
import willitrun.play.Play;
import willitrun.render.Pictures;
import willitrun.render.Textures;
import willitrun.render.View;
import willitrun.sound.DoomSound;
import willitrun.ui.Front;
import willitrun.world.Defs;

/** d_main.c: puts the parts together and runs them. Starts with the title loop. */
public final class DoomApp {
    private final Doom doom;
    private final Game game;

    /**
     * @param tables willitrun/tables.bin and
     * @param info willitrun/info.bin from the mod's resources
     * @throws IllegalArgumentException when {@code wad} is not a WAD with Doom maps
     */
    public DoomApp(byte[] wad, byte[] tables, byte[] info, SaveStore saves, AudioOut sound) {
        doom = new Doom(wad, tables, info, saves);
        doom.game.mode = mode(doom.wad);
        MapSpecials specials = new MapSpecials(doom);
        CRC32 id = new CRC32();
        id.update(wad);
        game = new Game(doom, specials, (int) id.getValue());
        doom.specials = specials;
        doom.control = game;
        doom.materials = new Textures(doom);
        doom.video = new Pictures(doom);
        doom.renderer = new View(doom);
        doom.actors = new Play(doom);
        doom.ui = new Front(doom);
        doom.sound = new DoomSound(doom, sound);
    }

    private static int mode(Wad wad) {
        if (wad.check("MAP01") >= 0) return Defs.COMMERCIAL;
        if (wad.check("E1M1") < 0) throw new IllegalArgumentException("This WAD has no Doom maps");
        return wad.check("E4M1") >= 0 ? Defs.RETAIL : wad.check("E3M1") >= 0 ? Defs.REGISTERED : Defs.SHAREWARE;
    }

    public Doom doom() { return doom; }
    Game game() { return game; }

    /**
     * A key: the menu, HUD, cheats and map see it first. Movement comes from {@code doom().pad} instead, and a key
     * used up here (true) must not move the player too.
     */
    public boolean event(Event event) {
        if (doom.ui.responder(event)) return true;
        if (event.type() != Event.KEY_DOWN) return false;
        // Any key opens the menu while nobody is playing.
        if (doom.game.demoPlayback || doom.game.state == Defs.GS_DEMOSCREEN) {
            if (!doom.game.menuActive) doom.ui.toggleMenu();
            return true;
        }
        if (event.key() != Event.PAUSE) return false;
        game.togglePause();
        return true;
    }

    /** One 35 Hz tic. The game waits while one screen melts into the next. */
    public void tic() {
        doom.ui.menuTicker();
        if (!doom.ui.wiping()) game.tic();
        doom.sound.update(doom.game.state == Defs.GS_LEVEL ? doom.game.console().mo : null);
    }

    /** The current picture. {@code frac} (0..FRACUNIT) is how far time has moved from the last tic to the next. */
    public void draw(Screen to, int frac) {
        doom.ui.draw(to, doom.options.smooth ? frac : Fixed.FRACUNIT);
    }
}
