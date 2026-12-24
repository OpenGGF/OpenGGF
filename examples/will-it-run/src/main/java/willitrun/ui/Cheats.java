// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import willitrun.Doom;
import willitrun.api.Event;
import willitrun.info.Music;
import willitrun.world.Defs;
import willitrun.world.Player;

/** m_cheat.c and ST_Responder: words typed during a level. */
final class Cheats {
    /** One word being typed, with the digits that follow it. */
    static final class Word {
        private final String word;
        final char[] digits;
        private int read, digitsRead;

        Word(String word, int digits) {
            this.word = word;
            this.digits = new char[digits];
        }

        /** cht_CheckCheat: true on the character that completes it. */
        boolean typed(char c) {
            if (read < word.length()) {
                read = c == word.charAt(read) ? read + 1 : 0;
                digitsRead = 0;
            } else if (digitsRead < digits.length) {
                digits[digitsRead++] = c;
            }
            if (read < word.length() || digitsRead < digits.length) return false;
            read = digitsRead = 0;
            return true;
        }

        /** The two digits as a number, or -1. */
        int number() {
            for (char c : digits) if (c < '0' || c > '9') return -1;
            return (digits[0] - '0') * 10 + digits[1] - '0';
        }
    }

    private final Doom doom;
    private final Strings strings;
    private final Word god = new Word("iddqd", 0), ammo = new Word("idfa", 0), keys = new Word("idkfa", 0),
            music = new Word("idmus", 2), noclip = new Word("idspispopd", 0), noclip2 = new Word("idclip", 0),
            behold = new Word("idbehold", 0), choppers = new Word("idchoppers", 0), level = new Word("idclev", 2),
            position = new Word("idmypos", 0);
    /** In the order of the powers. */
    private final Word[] powers = {new Word("idbeholdv", 0), new Word("idbeholds", 0), new Word("idbeholdi", 0),
            new Word("idbeholdr", 0), new Word("idbeholda", 0), new Word("idbeholdl", 0)};

    Cheats(Doom doom, Strings strings) {
        this.doom = doom;
        this.strings = strings;
    }

    static char letter(Event event) { return Character.toLowerCase((char) event.character()); }

    void type(Event event) {
        char c = letter(event);
        Player p = doom.game.console();
        if (doom.game.netgame) return;
        if (doom.game.skill != 4) typePlayer(p, c);
        if (level.typed(c)) changeLevel(p, level.number());
    }

    private void typePlayer(Player p, char c) {
        if (god.typed(c)) {
            p.cheats ^= Defs.CF_GODMODE;
            boolean on = (p.cheats & Defs.CF_GODMODE) != 0;
            if (on) {
                if (p.mo != null) p.mo.health = 100;
                p.health = 100;
            }
            say(p, on ? "STSTR_DQDON" : "STSTR_DQDOFF");
        } else if (ammo.typed(c)) {
            arm(p);
            say(p, "STSTR_FAADDED");
        } else if (keys.typed(c)) {
            arm(p);
            java.util.Arrays.fill(p.cards, true);
            say(p, "STSTR_KFAADDED");
        } else if (music.typed(c)) {
            int song = song(music.number());
            say(p, song > 0 ? "STSTR_MUS" : "STSTR_NOMUS");
            if (song > 0) doom.sound.music(song, true);
        } else if (noclip.typed(c) | noclip2.typed(c)) {
            // Each word belongs to one game; both work in all of them, so nobody has to know which.
            p.cheats ^= Defs.CF_NOCLIP;
            say(p, (p.cheats & Defs.CF_NOCLIP) != 0 ? "STSTR_NCON" : "STSTR_NCOFF");
        }
        for (int i = 0; i < powers.length; i++) {
            if (!powers[i].typed(c)) continue;
            if (p.powers[i] == 0) givePower(p, i);
            else p.powers[i] = i == Defs.PW_STRENGTH ? 0 : 1;
            say(p, "STSTR_BEHOLDX");
        }
        if (behold.typed(c)) {
            say(p, "STSTR_BEHOLD");
        } else if (choppers.typed(c)) {
            p.weaponowned[Defs.WP_CHAINSAW] = true;
            p.powers[Defs.PW_INVULNERABILITY] = 1;
            say(p, "STSTR_CHOPPERS");
        } else if (position.typed(c)) {
            p.message = "ang=0x%x;x,y=(0x%x,0x%x)".formatted(p.mo.angle, p.mo.x, p.mo.y);
        }
    }

    private void say(Player p, String name) { p.message = strings.get(name); }

    private void arm(Player p) {
        p.armorpoints = 200;
        p.armortype = 2;
        java.util.Arrays.fill(p.weaponowned, true);
        System.arraycopy(p.maxammo, 0, p.ammo, 0, p.ammo.length);
    }

    /** P_GivePower for a power the player does not have. */
    private void givePower(Player p, int power) {
        p.powers[power] = switch (power) {
            case Defs.PW_INVULNERABILITY -> Defs.INVULNTICS;
            case Defs.PW_INVISIBILITY -> Defs.INVISTICS;
            case Defs.PW_IRONFEET -> Defs.IRONTICS;
            case Defs.PW_INFRARED -> Defs.INFRATICS;
            default -> 1;
        };
        if (power == Defs.PW_INVISIBILITY) p.mo.flags |= Defs.MF_SHADOW;
        if (power == Defs.PW_STRENGTH && p.health < 100) p.health = p.mo.health = 100;
    }

    /**
     * The song for "idmus" and two digits: a map number in Doom II, else episode and map. Version 1.9 always looked
     * for Doom II's songs and stopped the game when the WAD had none; this follows the fixed Ultimate Doom.
     */
    private int song(int number) {
        int song;
        if (doom.game.mode == Defs.COMMERCIAL) song = number < 1 || number > 35 ? 0 : Music.mus_runnin + number - 1;
        else song = number < 11 || number / 10 > 4 || number % 10 == 0 ? 0
                : Music.mus_e1m1 + (number / 10 - 1) * 9 + number % 10 - 1;
        if (song <= 0 || song >= Music.NUMMUSIC) return 0;
        return doom.wad.check("D_" + doom.info.music[song]) >= 0 ? song : 0;
    }

    /** "idclev": ignored for a map the WAD does not have, where the original stopped with an error. */
    private void changeLevel(Player p, int number) {
        boolean commercial = doom.game.mode == Defs.COMMERCIAL;
        int episode = commercial ? 1 : number / 10, map = commercial ? number : number % 10;
        if (number < 0 || doom.wad.check(commercial ? "MAP%02d".formatted(map) : "E" + episode + "M" + map) < 0) return;
        say(p, "STSTR_CLEV");
        doom.control.newGame(doom.game.skill, episode, map);
    }
}
