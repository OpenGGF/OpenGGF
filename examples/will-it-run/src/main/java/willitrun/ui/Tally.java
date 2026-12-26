// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import willitrun.Doom;
import willitrun.core.Screen;
import willitrun.info.Music;
import willitrun.info.Sfx;
import willitrun.world.Defs;
import willitrun.world.Intermission;
import willitrun.world.Mobj;
import willitrun.world.Player;

/** wi_stuff.c: the score after a level and the way to the next one, for one player. */
final class Tally {
    private static final int COUNTING = 0, NEXT_LEVEL = 1, LEAVING = 2;
    /** {@link #step} counts pause, kills, pause, items, pause, secrets, pause, time, pause, done. */
    private static final int KILLS = 2, ITEMS = 4, SECRETS = 6, TIME = 8, DONE = 10;

    /** A moving part of an episode's map. */
    private static final class Animation {
        final int x, y, period, level;
        final int[] frames;
        int frame, next;

        Animation(int x, int y, int period, int level, int[] frames) {
            this.x = x;
            this.y = y;
            this.period = period;
            this.level = level;
            this.frames = frames;
        }
    }

    private final Doom doom;
    private final Paint paint;
    private final int[] digits = new int[10];
    /** x, y of each level on the three episode maps. */
    private final int[][] places = {
        {185, 164, 148, 143, 69, 122, 209, 102, 116, 89, 166, 55, 71, 56, 135, 29, 71, 24},
        {254, 25, 97, 50, 188, 64, 128, 78, 214, 92, 133, 130, 208, 136, 148, 140, 235, 158},
        {156, 168, 48, 154, 174, 95, 265, 75, 130, 48, 279, 23, 198, 48, 140, 25, 281, 136}};
    /** x, y of each animation on the first and third maps, which always move. */
    private final int[][] motion = {
        {224, 104, 184, 160, 112, 136, 72, 112, 88, 96, 64, 48, 192, 40, 136, 16, 80, 16, 64, 24}, {},
        {104, 168, 40, 136, 160, 96, 104, 80, 120, 32, 40, 0}};
    private Animation[] animations = {};
    private Intermission stats;
    private Intermission.PlayerStats player;
    private int stage, step, tics, wait, pause;
    private int kills, items, secrets, time, par;
    private boolean hurry, pointer;

    Tally(Doom doom, Paint paint) {
        this.doom = doom;
        this.paint = paint;
        for (int i = 0; i < 10; i++) digits[i] = doom.wad.num("WINUM" + i);
    }

    private boolean commercial() { return doom.game.mode == Defs.COMMERCIAL; }
    private void sound(int sfx) { doom.sound.start((Mobj) null, sfx); }

    /** WI_Start. */
    void start(Intermission stats) {
        this.stats = stats;
        player = stats.plyr[stats.pnum];
        stats.maxkills = Math.max(stats.maxkills, 1);
        stats.maxitems = Math.max(stats.maxitems, 1);
        stats.maxsecret = Math.max(stats.maxsecret, 1);
        hurry = pointer = false;
        tics = 0;
        stage = COUNTING;
        step = 1;
        kills = items = secrets = time = par = -1;
        pause = Defs.TICRATE;
        animations = commercial() || stats.epsd > 2 ? new Animation[0] : loadAnimations(stats.epsd);
        startAnimations();
    }

    private Animation[] loadAnimations(int episode) {
        if (episode == 1) {
            // The second map grows a tower as the player gets on; its last piece repeats an earlier picture.
            Animation[] all = new Animation[9];
            for (int i = 0; i < 9; i++)
                all[i] = i == 7 ? new Animation(192, 144, Defs.TICRATE / 3, 8, frames(1, 7, 3))
                        : new Animation(128, 136, Defs.TICRATE / 3, Math.min(i + 1, 8), frames(1, i == 8 ? 4 : i, 1));
            return all;
        }
        int[] at = motion[episode];
        Animation[] all = new Animation[at.length / 2];
        for (int i = 0; i < all.length; i++) {
            int period = Defs.TICRATE / (episode == 2 && i == 5 ? 4 : 3);
            all[i] = new Animation(at[2 * i], at[2 * i + 1], period, -1, frames(episode, i, 3));
        }
        return all;
    }

    private int[] frames(int episode, int animation, int count) {
        int[] lumps = new int[count];
        for (int i = 0; i < count; i++) lumps[i] = doom.wad.num("WIA%d%02d%02d".formatted(episode, animation, i));
        return lumps;
    }

    /** WI_initAnimatedBack. */
    private void startAnimations() {
        for (Animation a : animations) {
            a.frame = -1;
            a.next = tics + 1 + (a.level < 0 ? doom.rng.misc() % a.period : 0);
        }
    }

    /** WI_updateAnimatedBack. */
    private void moveAnimations() {
        for (int i = 0; i < animations.length; i++) {
            Animation a = animations[i];
            if (tics != a.next) continue;
            if (a.level < 0) {
                a.frame = (a.frame + 1) % a.frames.length;
                a.next = tics + a.period;
            } else if (!(stage == COUNTING && i == 7) && stats.next == a.level) {
                a.frame = Math.min(a.frame + 1, a.frames.length - 1);
                a.next = tics + a.period;
            }
        }
    }

    /** WI_Ticker. */
    void ticker() {
        if (++tics == 1) doom.sound.music(commercial() ? Music.mus_dm2int : Music.mus_inter, true);
        checkButtons();
        moveAnimations();
        switch (stage) {
            case COUNTING -> count();
            case NEXT_LEVEL -> {
                if (--wait == 0 || hurry) leave();
                else pointer = (wait & 31) < 20;
            }
            // It keeps drawing after this: the game leaves on its next tic.
            default -> { if (--wait == 0) doom.control.worldDone(); }
        }
    }

    /** WI_checkForAccelerate: fire or use, pressed anew, hurries things along. */
    private void checkButtons() {
        for (int i = 0; i < Defs.MAXPLAYERS; i++) {
            if (!doom.game.playerInGame[i]) continue;
            Player p = doom.game.players[i];
            boolean fire = (p.cmd.buttons & Defs.BT_ATTACK) != 0, use = (p.cmd.buttons & Defs.BT_USE) != 0;
            if (fire && !p.attackdown || use && !p.usedown) hurry = true;
            p.attackdown = fire;
            p.usedown = use;
        }
    }

    private void leave() {
        stage = LEAVING;
        hurry = false;
        wait = 10;
    }

    /** WI_updateStats. */
    private void count() {
        int allKills = player.skills * 100 / stats.maxkills, allItems = player.sitems * 100 / stats.maxitems,
                allSecrets = player.ssecret * 100 / stats.maxsecret;
        int allTime = player.stime / Defs.TICRATE, allPar = stats.partime / Defs.TICRATE;
        if (hurry && step != DONE) {
            hurry = false;
            kills = allKills;
            items = allItems;
            secrets = allSecrets;
            time = allTime;
            par = allPar;
            sound(Sfx.sfx_barexp);
            step = DONE;
        }
        if (step == DONE) {
            if (!hurry) return;
            sound(Sfx.sfx_sgcock);
            if (commercial()) {
                leave();
                return;
            }
            stage = NEXT_LEVEL;
            hurry = false;
            wait = 4 * Defs.TICRATE;
            startAnimations();
        } else if ((step & 1) != 0) {
            if (--pause != 0) return;
            step++;
            pause = Defs.TICRATE;
        } else {
            boolean finished;
            if ((tics & 3) == 0) sound(Sfx.sfx_pistol);
            switch (step) {
                case KILLS -> finished = (kills = Math.min(kills + 2, allKills)) == allKills;
                case ITEMS -> finished = (items = Math.min(items + 2, allItems)) == allItems;
                case SECRETS -> finished = (secrets = Math.min(secrets + 2, allSecrets)) == allSecrets;
                default -> {
                    time = Math.min(time + 3, allTime);
                    par = Math.min(par + 3, allPar);
                    finished = time == allTime && par == allPar;
                }
            }
            if (!finished) return;
            sound(Sfx.sfx_barexp);
            step++;
        }
    }

    /** WI_Drawer. */
    void draw(Screen to) {
        paint.page(to, commercial() || stats.epsd == 3 ? "INTERPIC" : "WIMAP" + stats.epsd);
        for (Animation a : animations)
            if (a.frame >= 0) doom.video.patch(to, to.left() + a.x, to.top() + a.y, a.frames[a.frame]);
        if (stage == COUNTING) drawStats(to);
        else drawNext(to);
    }

    private void drawStats(Screen to) {
        int left = to.left(), top = to.top(), right = left + 320;
        int y = top + 2;
        int name = levelPicture(stats.last);
        if (name >= 0) {
            centred(to, y, name);
            y += 5 * doom.video.patchHeight(name) / 4;
        }
        centred(to, y, doom.wad.num("WIF"));

        int line = 3 * doom.video.patchHeight(digits[0]) / 2;
        y = top + 50;
        paint.picture(to, left + 50, y, "WIOSTK");
        percent(to, right - 50, y, kills);
        paint.picture(to, left + 50, y + line, "WIOSTI");
        percent(to, right - 50, y + line, items);
        paint.picture(to, left + 50, y + 2 * line, "WISCRT2");
        percent(to, right - 50, y + 2 * line, secrets);
        y = top + 200 - 32;
        paint.picture(to, left + 16, y, "WITIME");
        time(to, left + 160 - 16, y, time);
        if (stats.epsd > 2) return;
        paint.picture(to, left + 160 + 16, y, "WIPAR");
        time(to, right - 16, y, par);
    }

    private void drawNext(Screen to) {
        if (!commercial() && stats.epsd <= 2) {
            int last = stats.last == 8 ? stats.next - 1 : stats.last;
            for (int i = 0; i <= last; i++) onLevel(to, i, "WISPLAT", null);
            if (stats.didsecret) onLevel(to, 8, "WISPLAT", null);
            if (pointer || stage == LEAVING) onLevel(to, stats.next, "WIURH0", "WIURH1");
        }
        int name = levelPicture(stats.next);
        if (name < 0 || commercial() && stats.next == 30) return;
        centred(to, to.top() + 2, doom.wad.num("WIENTER"));
        centred(to, to.top() + 2 + 5 * doom.video.patchHeight(name) / 4, name);
    }

    /** The level's name as a picture, or -1 past the last one that has any. */
    private int levelPicture(int level) {
        return doom.wad.check(commercial() ? "CWILV%02d".formatted(level) : "WILV" + stats.epsd + level);
    }

    private void centred(Screen to, int y, int lump) {
        doom.video.patch(to, to.left() + (320 - doom.video.patchWidth(lump)) / 2, y, lump);
    }

    /** WI_drawOnLnode: the first of the pictures that fits on the map there. */
    private void onLevel(Screen to, int level, String first, String second) {
        int x = places[stats.epsd][2 * level], y = places[stats.epsd][2 * level + 1];
        for (int i = 0; i < 2; i++) {
            String name = i == 0 ? first : second;
            if (name == null) return;
            int lump = doom.wad.num(name);
            int left = x - doom.video.patchLeft(lump), top = y - doom.video.patchTop(lump);
            if (left < 0 || top < 0 || left + doom.video.patchWidth(lump) >= 320
                    || top + doom.video.patchHeight(lump) >= 200) continue;
            doom.video.patch(to, to.left() + x, to.top() + y, lump);
            return;
        }
    }

    /** WI_drawNum with as many digits as {@code n} needs, at least {@code least}. Returns the new left edge. */
    private int number(Screen to, int x, int y, int n, int least) {
        int width = doom.video.patchWidth(digits[0]);
        for (int drawn = 0; drawn < least || n != 0; drawn++, n /= 10) {
            x -= width;
            doom.video.patch(to, x, y, digits[n % 10]);
        }
        return x;
    }

    private void percent(Screen to, int x, int y, int value) {
        if (value < 0) return;
        paint.picture(to, x, y, "WIPCNT");
        // 1994 means "nothing" to the original's number drawing.
        if (value != 1994) number(to, x, y, value, 1);
    }

    /** WI_drawTime: up to 59:59, then "sucks". */
    private void time(Screen to, int x, int y, int seconds) {
        if (seconds < 0) return;
        if (seconds > 61 * 59) {
            int sucks = doom.wad.num("WISUCKS");
            doom.video.patch(to, x - doom.video.patchWidth(sucks), y, sucks);
            return;
        }
        int colon = doom.wad.num("WICOLON");
        int unit = 1;
        do {
            x = number(to, x, y, seconds / unit % 60, 2) - doom.video.patchWidth(colon);
            unit *= 60;
            if (unit == 60 || seconds / unit != 0) doom.video.patch(to, x, y, colon);
        } while (seconds / unit != 0);
    }
}
