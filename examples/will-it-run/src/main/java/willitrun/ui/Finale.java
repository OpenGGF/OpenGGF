// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import static willitrun.info.Sfx.*;
import static willitrun.info.States.*;
import static willitrun.info.Things.*;

import willitrun.Doom;
import willitrun.api.Event;
import willitrun.core.Screen;
import willitrun.info.Info;
import willitrun.info.MobjInfo;
import willitrun.info.Music;
import willitrun.info.State;
import willitrun.world.Defs;
import willitrun.world.Mobj;

/** f_finale.c: the story texts, the closing pictures with the bunny, and Doom II's cast of monsters. */
final class Finale {
    private static final int TEXT = 0, PICTURE = 1, CAST = 2;
    private static final int TEXT_SPEED = 3, TEXT_WAIT = 250;

    private final Doom doom;
    private final Paint paint;
    private final Strings strings;
    /** Called when the next picture must melt in although the game state stays the same. */
    private final Runnable melt;
    private final String[] castNames = {"ZOMBIE", "SHOTGUN", "HEAVY", "IMP", "DEMON", "LOST", "CACO", "HELL", "BARON",
            "ARACH", "PAIN", "REVEN", "MANCU", "ARCH", "SPIDER", "CYBER", "HERO"};
    private final int[] castTypes = {MT_POSSESSED, MT_SHOTGUY, MT_CHAINGUY, MT_TROOP, MT_SERGEANT, MT_SKULL, MT_HEAD,
            MT_KNIGHT, MT_BRUISER, MT_BABY, MT_PAIN, MT_UNDEAD, MT_FATSO, MT_VILE, MT_SPIDER, MT_CYBORG, MT_PLAYER};

    private int stage, count, lastShot;
    private String text = "", flat = "";
    private int cast, castTics, castFrames;
    private State castState;
    private boolean dying, attacking, melee;

    Finale(Doom doom, Paint paint, Strings strings, Runnable melt) {
        this.doom = doom;
        this.paint = paint;
        this.strings = strings;
        this.melt = melt;
    }

    private boolean commercial() { return doom.game.mode == Defs.COMMERCIAL; }
    private void sound(int sfx) { if (sfx != 0) doom.sound.start((Mobj) null, sfx); }

    /** F_StartFinale. */
    void start() {
        doom.sound.music(commercial() ? Music.mus_read_m : Music.mus_victor, true);
        if (commercial()) {
            int number = switch (doom.game.map) {
                case 6 -> 1;
                case 11 -> 2;
                case 20 -> 3;
                case 15 -> 5;
                case 31 -> 6;
                default -> 4;
            };
            text = strings.finaleText(doom.game, number);
            flat = strings.get("BGFLAT" + switch (number) {
                case 1 -> "06";
                case 2 -> "11";
                case 3 -> "20";
                case 5 -> "15";
                case 6 -> "31";
                default -> "30";
            });
        } else {
            text = strings.finaleText(doom.game, doom.game.episode);
            flat = strings.get("BGFLATE" + doom.game.episode);
        }
        stage = TEXT;
        count = lastShot = 0;
    }

    /** F_Ticker. */
    void ticker() {
        if (commercial() && stage == TEXT && count > 50 && anyButton()) {
            if (doom.game.map == 30) startCast();
            else doom.control.worldDone();
        }
        count++;
        if (stage == CAST) {
            castTicker();
            return;
        }
        if (commercial()) return;
        if (stage == TEXT && count > text.length() * TEXT_SPEED + TEXT_WAIT) {
            count = 0;
            stage = PICTURE;
            melt.run();
            if (doom.game.episode == 3) doom.sound.music(Music.mus_bunny, false);
        } else if (stage == PICTURE && doom.game.episode == 3 && endFrame() > lastShot) {
            lastShot = endFrame();
            sound(sfx_pistol);
        }
    }

    private boolean anyButton() {
        for (int i = 0; i < Defs.MAXPLAYERS; i++) if (doom.game.players[i].cmd.buttons != 0) return true;
        return false;
    }

    /** F_CastResponder: any key kills the monster on show. */
    boolean responder(Event event) {
        if (stage != CAST || event.type() != Event.KEY_DOWN) return false;
        if (dying) return true;
        dying = true;
        attacking = false;
        castFrames = 0;
        castState = state(actor().deathstate);
        castTics = castState.tics;
        sound(actor().deathsound);
        return true;
    }

    void draw(Screen to) {
        switch (stage) {
            case TEXT -> {
                doom.video.tile(to, 0, 0, to.width, to.height, flat);
                int letters = Math.max(0, (count - 10) / TEXT_SPEED);
                paint.text(to, to.left() + 10, to.top() + 10, text, letters, 11, to.left() + 320);
            }
            case PICTURE -> {
                switch (doom.game.episode) {
                    case 1 -> paint.page(to, doom.game.mode == Defs.RETAIL ? "CREDIT" : "HELP2");
                    case 2 -> paint.page(to, "VICTORY2");
                    case 3 -> drawBunny(to);
                    default -> paint.page(to, "ENDPIC");
                }
            }
            default -> drawCast(to);
        }
    }

    /** F_BunnyScroll: from one picture to the other, right to left, then "THE END" shot to pieces. */
    private void drawBunny(Screen to) {
        paint.clear(to);
        int left = to.left(), scrolled = Math.clamp(320 - (count - 230) / 2, 0, 320);
        column(to, left - scrolled, "PFUB2");
        column(to, left + 320 - scrolled, "PFUB1");
        doom.video.fill(to, 0, 0, left, to.height, 0);
        doom.video.fill(to, left + 320, 0, to.width - left - 320, to.height, 0);
        if (count >= 1130) paint.picture(to, left + (320 - 13 * 8) / 2, to.top() + (200 - 8 * 8) / 2, "END" + endFrame());
    }

    private void column(Screen to, int x, String name) {
        int lump = doom.wad.num(name);
        // F_DrawPatchCol ignores the picture's own offsets.
        doom.video.patch(to, x + doom.video.patchLeft(lump), to.top() + doom.video.patchTop(lump), lump);
    }

    private int endFrame() { return Math.clamp((count - 1180) / 5, 0, 6); }

    private MobjInfo actor() { return doom.info.things[castTypes[cast]]; }
    private State state(int number) { return doom.info.states[number]; }

    /** F_StartCast. */
    private void startCast() {
        melt.run();
        stage = CAST;
        cast = 0;
        castState = state(actor().seestate);
        castTics = castState.tics;
        castFrames = 0;
        dying = attacking = melee = false;
        doom.sound.music(Music.mus_evil, true);
    }

    /** F_CastTicker. */
    private void castTicker() {
        if (--castTics > 0) return;
        boolean stop = false;
        if (castState.tics == -1 || castState.next == S_NULL) {
            cast = (cast + 1) % castTypes.length;
            dying = false;
            sound(actor().seesound);
            castState = state(actor().seestate);
            castFrames = 0;
        } else if (castState.index == S_PLAY_ATK1) {
            stop = true;
        } else {
            castState = state(castState.next);
            castFrames++;
            sound(castSound(castState.index));
        }
        if (!stop && castFrames == 12) {
            attacking = true;
            castState = state(melee ? actor().meleestate : actor().missilestate);
            melee = !melee;
            if (castState.index == S_NULL) castState = state(melee ? actor().meleestate : actor().missilestate);
        }
        if (stop || attacking && (castFrames == 24 || castState.index == actor().seestate)) {
            attacking = false;
            castFrames = 0;
            castState = state(actor().seestate);
        }
        castTics = castState.tics == -1 ? 15 : castState.tics;
    }

    private static int castSound(int state) {
        return switch (state) {
            case S_PLAY_ATK1 -> sfx_dshtgn;
            case S_POSS_ATK2 -> sfx_pistol;
            case S_SPOS_ATK2, S_CPOS_ATK2, S_CPOS_ATK3, S_CPOS_ATK4, S_SPID_ATK2, S_SPID_ATK3 -> sfx_shotgn;
            case S_VILE_ATK2 -> sfx_vilatk;
            case S_SKEL_FIST2 -> sfx_skeswg;
            case S_SKEL_FIST4 -> sfx_skepch;
            case S_SKEL_MISS2 -> sfx_skeatk;
            case S_FATT_ATK8, S_FATT_ATK5, S_FATT_ATK2, S_BOSS_ATK2, S_BOS2_ATK2, S_HEAD_ATK2 -> sfx_firsht;
            case S_TROO_ATK3 -> sfx_claw;
            case S_SARG_ATK2 -> sfx_sgtatk;
            case S_SKULL_ATK2, S_PAIN_ATK3 -> sfx_sklatk;
            case S_BSPI_ATK2 -> sfx_plasma;
            case S_CYBER_ATK2, S_CYBER_ATK4, S_CYBER_ATK6 -> sfx_rlaunc;
            default -> 0;
        };
    }

    /** F_CastDrawer. */
    private void drawCast(Screen to) {
        paint.page(to, strings.get("BGCASTCALL"));
        String name = strings.get("CC_" + castNames[cast]);
        int middle = to.left() + 160;
        paint.text(to, middle - paint.width(name) / 2, to.top() + 180, name);
        drawFrame(to, middle, to.top() + 170);
    }

    /** The actor's frame seen from the front: "TROOA1", or the second half of a mirrored "TROOA2A8". */
    private void drawFrame(Screen to, int x, int y) {
        String sprite = doom.info.sprites[castState.sprite];
        char frame = (char) ('A' + (castState.frame & Info.FF_FRAMEMASK));
        int start = doom.wad.check("S_START"), end = doom.wad.check("S_END");
        for (int lump = end - 1; lump > start; lump--) {
            String name = doom.wad.name(lump);
            if (name.length() < 6 || !name.startsWith(sprite)) continue;
            if (front(name, 4, frame)) {
                doom.video.patch(to, x, y, lump);
                return;
            }
            if (name.length() >= 8 && front(name, 6, frame)) {
                doom.video.patchFlipped(to, x, y, lump);
                return;
            }
        }
    }

    private static boolean front(String name, int at, char frame) {
        return name.charAt(at) == frame && (name.charAt(at + 1) == '0' || name.charAt(at + 1) == '1');
    }
}
