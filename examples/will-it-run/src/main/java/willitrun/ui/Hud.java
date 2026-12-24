// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import willitrun.Doom;
import willitrun.api.Event;
import willitrun.api.Skin;
import willitrun.core.Screen;
import willitrun.world.Defs;
import willitrun.world.Player;

/** hu_stuff.c and hu_lib.c: the message line, and the level's name on the map. Chat is left out: there is no netgame. */
final class Hud {
    private static final int TIMEOUT = 4 * Defs.TICRATE, LINE = 80;
    private final Doom doom;
    private final Paint paint;
    private final Strings strings;
    private String message = "", title = "";
    private boolean on, force;
    private int counter;

    Hud(Doom doom, Paint paint, Strings strings) {
        this.doom = doom;
        this.paint = paint;
        this.strings = strings;
    }

    /** HU_Start. */
    void start() {
        on = force = false;
        message = "";
        title = strings.levelName(doom.game);
    }

    /** message_dontfuckwithme: the next message shows even with messages off. */
    void forceNext() { force = true; }

    /** HU_Ticker. */
    void ticker() {
        if (counter != 0 && --counter == 0) on = false;
        Player p = doom.game.console();
        if (p.message == null || !doom.options.messages && !force) return;
        Skin skin = doom.wad.skin();
        message = skin == null ? strings.translate(p.message) : skin.message(p.message);
        if (message.length() > LINE) message = message.substring(0, LINE);
        p.message = null;
        on = true;
        counter = TIMEOUT;
        force = false;
    }

    /** Enter shows the last message again. */
    boolean responder(Event event) {
        if (event.type() != Event.KEY_DOWN || event.key() != Event.ENTER) return false;
        on = true;
        counter = TIMEOUT;
        return true;
    }

    void draw(Screen to) {
        if (on) paint.text(to, 0, 0, message);
        if (doom.game.automapActive) paint.text(to, 0, to.height - StatusBar.HEIGHT - 1 - paint.fontHeight(), title);
    }
}
