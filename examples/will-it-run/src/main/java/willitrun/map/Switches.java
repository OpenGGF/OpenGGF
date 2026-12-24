// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import willitrun.Doom;
import willitrun.api.Materials;
import willitrun.info.Sfx;
import willitrun.world.Defs;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Sector;
import willitrun.world.Side;

/** p_switch.c: wall switch pictures, and buttons that pop back out. */
final class Switches {
    static final int TOP = 0, MIDDLE = 1, BOTTOM = 2;
    private static final int POP_OUT_TICS = 35;
    /** Names after SW1 and SW2: shareware, then registered, then Doom II. */
    private static final String EPISODE_1 = "BRCOM BRN1 BRN2 BRNGN BROWN COMM COMP DIRT EXIT GRAY GRAY1 METAL PIPE SLAD "
            + "STARG STON1 STON2 STONE STRTN";
    private static final String EPISODES_2_3 = " BLUE CMT GARG GSTON HOT LION SATYR SKIN VINE WOOD";
    private static final String DOOM_2 = " PANEL ROCK MET2 WDMET BRIK MOD1 ZIM STON6 TEK MARB SKULL";

    /** button_t. */
    static final class Button {
        Line line;
        int where, texture, timer;
        /**
         * Where it clicks when it pops out. The original passes the wrong address, which reads as a thing at the map's
         * origin, so that click is only heard near there.
         */
        final Sector origin = new Sector();
    }

    private final Doom doom;
    /** Texture numbers in pairs; -1 when the WAD lacks the pair. */
    private final int[] pairs;
    final Button[] buttons = new Button[16];

    Switches(Doom doom) {
        this.doom = doom;
        int mode = doom.game.mode;
        String names = EPISODE_1 + (mode == Defs.SHAREWARE ? "" : EPISODES_2_3) + (mode == Defs.COMMERCIAL ? DOOM_2 : "");
        String[] list = names.split(" ");
        pairs = new int[list.length * 2];
        Materials materials = doom.materials;
        for (int i = 0; i < list.length; i++) {
            pairs[2 * i] = materials.checkTexture("SW1" + list[i]);
            pairs[2 * i + 1] = materials.checkTexture("SW2" + list[i]);
        }
        clear();
    }

    void clear() {
        for (int i = 0; i < buttons.length; i++) buttons[i] = new Button();
    }

    /** P_ChangeSwitchTexture. {@code again} makes it a button; otherwise the line's special is used up. */
    void flip(Line line, boolean again) {
        // An exit switch has its own sound, but the original clears the special before it looks for one.
        if (!again) line.special = 0;
        Side side = doom.game.level.sides[line.sidenum[0]];
        for (int i = 0; i < pairs.length; i++) {
            int old = pairs[i], other = pairs[i ^ 1];
            if (old < 0 || other < 0) continue;
            int where = old == side.toptexture ? TOP : old == side.midtexture ? MIDDLE
                    : old == side.bottomtexture ? BOTTOM : -1;
            if (where < 0) continue;
            // It clicks where the first pressed button is, or at full volume when there is none.
            Line first = buttons[0].line;
            if (first != null) doom.sound.start(first.frontsector, Sfx.sfx_swtchn);
            else doom.sound.start((Mobj) null, Sfx.sfx_swtchn);
            set(side, where, other);
            if (again) press(line, where, old);
            return;
        }
    }

    private static void set(Side side, int where, int texture) {
        if (where == TOP) side.toptexture = texture;
        else if (where == MIDDLE) side.midtexture = texture;
        else side.bottomtexture = texture;
    }

    /** P_StartButton. The original stops with an error when all sixteen are pressed; here the switch stays in. */
    private void press(Line line, int where, int texture) {
        for (Button b : buttons) if (b.timer != 0 && b.line == line) return;
        for (Button b : buttons) {
            if (b.timer != 0) continue;
            b.line = line;
            b.where = where;
            b.texture = texture;
            b.timer = POP_OUT_TICS;
            return;
        }
    }

    void update() {
        for (Button b : buttons) {
            if (b.timer == 0 || --b.timer != 0) continue;
            set(doom.game.level.sides[b.line.sidenum[0]], b.where, b.texture);
            doom.sound.start(b.origin, Sfx.sfx_swtchn);
            b.line = null;
        }
    }
}
