// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.api.GameControl;
import willitrun.map.LevelLoader;
import willitrun.map.MapSpecials;
import willitrun.world.Defs;
import willitrun.world.GameState;
import willitrun.world.Intermission;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;
import willitrun.world.Thinker;
import willitrun.world.TicCmd;

/** g_game.c and p_tick.c: decides what each tic does. Requests queue one action, done at the start of the next tic. */
public final class Game implements GameControl {
    /** gameaction_t. */
    private static final int NOTHING = 0, LOAD_LEVEL = 1, NEW_GAME = 2, LOAD_GAME = 3, SAVE_GAME = 4, PLAY_DEMO = 5,
            COMPLETED = 6, VICTORY = 7, WORLD_DONE = 8;
    private static final int NIGHTMARE = 4, SLOTS = 6, TURBO = 0x32;

    private final Doom doom;
    private final GameState g;
    private final MapSpecials specials;
    private final LevelLoader loader;
    private final AttractLoop attract;
    private final CommandBuilder commands;
    private final Respawner respawner;
    private final OptionsFile options;
    private final SaveGame saves;
    private final TicCmd local = new TicCmd();
    private final TicCmd still = new TicCmd();

    private int action;
    private int newSkill, newEpisode, newMap;
    private String demoName;
    private Demo demo;
    private boolean respawnMonsters;
    private boolean sendPause, sendSave;
    private int saveSlot, loadSlot;
    private String saveDescription;
    private boolean secretExit, quit;
    private final Intermission stats = new Intermission();
    private final boolean[] turbo = new boolean[Defs.MAXPLAYERS];

    Game(Doom doom, MapSpecials specials, int wadId) {
        this.doom = doom;
        this.specials = specials;
        g = doom.game;
        loader = new LevelLoader(doom);
        attract = new AttractLoop(doom);
        commands = new CommandBuilder(doom);
        respawner = new Respawner(doom);
        options = new OptionsFile(doom.saves, doom.options);
        saves = new SaveGame(doom, specials, wadId);
        g.playerInGame[0] = true;
        attract.restart();
    }

    // Requests

    @Override public void exitLevel() {
        secretExit = false;
        action = COMPLETED;
    }

    @Override public void secretExitLevel() {
        secretExit = g.mode != Defs.COMMERCIAL || doom.wad.check("MAP31") >= 0;
        action = COMPLETED;
    }

    @Override public void worldDone() {
        action = WORLD_DONE;
        if (g.state == Defs.GS_FINALE) return; // the text between two maps has been read
        if (secretExit) g.console().didsecret = true;
        boolean story = switch (g.map) {
            case 6, 11, 20, 30 -> true;
            case 15, 31 -> secretExit;
            default -> false;
        };
        if (story && g.mode == Defs.COMMERCIAL) startFinale();
    }

    private void startFinale() {
        action = NOTHING;
        g.state = Defs.GS_FINALE;
        doom.ui.startFinale();
    }

    /** Refused when the WAD has no such map. */
    @Override public void newGame(int skill, int episode, int map) {
        int e = episodeInWad(episode), m = mapInWad(map);
        if (!hasMap(e, m)) return;
        newSkill = Math.clamp(skill, 0, NIGHTMARE);
        newEpisode = e;
        newMap = m;
        attract.cancel();
        action = NEW_GAME;
    }

    private int episodeInWad(int episode) {
        if (g.mode == Defs.RETAIL) return episode == 0 ? 4 : episode;
        return g.mode == Defs.SHAREWARE ? 1 : Math.clamp(episode, 1, 3);
    }

    private int mapInWad(int map) { return g.mode == Defs.COMMERCIAL ? Math.max(map, 1) : Math.clamp(map, 1, 9); }

    private boolean hasMap(int episode, int map) {
        return doom.wad.check(LevelLoader.mapName(g.mode, episode, map)) >= 0;
    }

    @Override public void saveGame(int slot, String description) {
        if (slot < 0 || slot >= SLOTS) return;
        saveSlot = slot;
        saveDescription = description;
        sendSave = true;
    }

    @Override public void loadGame(int slot) {
        if (slot < 0 || slot >= SLOTS) return;
        loadSlot = slot;
        attract.cancel();
        action = LOAD_GAME;
    }

    @Override public String[] saveDescriptions() { return saves.descriptions(); }

    @Override public void endGame() {
        action = NOTHING;
        attract.restart();
    }

    @Override public void playDemo(String lump) {
        demoName = lump;
        attract.cancel();
        action = PLAY_DEMO;
    }

    @Override public void quit() {
        options.flush();
        quit = true;
    }

    @Override public boolean quitRequested() { return quit; }

    void togglePause() { sendPause = true; }

    // One tic

    /** The player's command, then D_DoAdvanceDemo and G_Ticker. */
    void tic() {
        options.tick();
        commands.build(local);
        // Special commands go through the player's command so that a recording would hold them.
        if (sendPause) local.buttons = Defs.BT_SPECIAL | Defs.BTS_PAUSE;
        if (sendSave) local.buttons = Defs.BT_SPECIAL | Defs.BTS_SAVEGAME | saveSlot << Defs.BTS_SAVESHIFT;
        sendPause = sendSave = false;
        if (attract.pending()) {
            action = NOTHING;
            attract.next();
        }
        ticker();
        g.gametic++;
    }

    private void ticker() {
        for (int i = 0; i < Defs.MAXPLAYERS; i++) {
            if (!g.playerInGame[i] || g.players[i].playerstate != Defs.PST_REBORN) continue;
            if (g.netgame) respawner.reborn(i);
            else action = LOAD_LEVEL;
        }
        while (action != NOTHING) act();
        readCommands();
        obeySpecialButtons();
        switch (g.state) {
            case Defs.GS_LEVEL -> {
                runLevel();
                doom.ui.levelTicker();
            }
            case Defs.GS_INTERMISSION -> doom.ui.intermissionTicker();
            case Defs.GS_FINALE -> doom.ui.finaleTicker();
            default -> attract.pageTicker();
        }
    }

    private void act() {
        int now = action;
        action = NOTHING;
        switch (now) {
            case LOAD_LEVEL -> loadLevel();
            case NEW_GAME -> {
                clearParameters();
                initNew(newSkill, newEpisode, newMap);
            }
            case LOAD_GAME -> loadNow(loadSlot);
            case SAVE_GAME -> {
                if (saveNow(saveSlot, saveDescription)) g.console().message = "game saved.";
            }
            case PLAY_DEMO -> startDemo();
            case COMPLETED -> completeLevel();
            case VICTORY -> startFinale();
            case WORLD_DONE -> {
                g.map = stats.next + 1;
                // The original stops with an error when the next map is missing.
                if (hasMap(g.episode, g.map)) loadLevel();
                else endGame();
            }
            default -> { }
        }
    }

    private void readCommands() {
        for (int i = 0; i < Defs.MAXPLAYERS; i++) {
            if (!g.playerInGame[i]) continue;
            TicCmd cmd = g.players[i].cmd;
            cmd.set(i == g.consolePlayer ? local : still);
            if (g.demoPlayback && !demo.read(cmd)) endDemo();
            if (cmd.forwardmove > TURBO) turbo[i] = true;
            if ((g.gametic & 31) == 0 && (g.gametic >> 5 & 3) == i && turbo[i]) {
                String name = switch (i) {
                    case 0 -> "Green: ";
                    case 1 -> "Indigo: ";
                    case 2 -> "Brown: ";
                    default -> "Red: ";
                };
                g.console().message = name + " is turbo!";
                turbo[i] = false;
            }
        }
    }

    private void obeySpecialButtons() {
        for (int i = 0; i < Defs.MAXPLAYERS; i++) {
            int buttons = g.players[i].cmd.buttons;
            if (!g.playerInGame[i] || (buttons & Defs.BT_SPECIAL) == 0) continue;
            switch (buttons & Defs.BT_SPECIALMASK) {
                case Defs.BTS_PAUSE -> {
                    g.paused = !g.paused;
                    if (g.paused) doom.sound.pause();
                    else doom.sound.resume();
                }
                case Defs.BTS_SAVEGAME -> {
                    if (g.demoPlayback || saveDescription == null) break; // recorded in a demo
                    saveSlot = (buttons & Defs.BTS_SAVEMASK) >> Defs.BTS_SAVESHIFT;
                    action = SAVE_GAME;
                }
                default -> { }
            }
        }
    }

    /** P_Ticker. */
    private void runLevel() {
        rememberPositions();
        if (g.paused) return;
        // The menu stops a game that nobody else is in, once its first tic has run.
        if (!g.netgame && g.menuActive && !g.demoPlayback && g.console().viewz != 1) return;
        for (int i = 0; i < Defs.MAXPLAYERS; i++) if (g.playerInGame[i]) doom.actors.playerThink(g.players[i]);
        g.level.thinkers.run();
        specials.update();
        doom.actors.respawnSpecials();
        g.leveltime++;
    }

    /** For drawing between tics. */
    private void rememberPositions() {
        for (Thinker t = g.level.thinkers.cap.next; t != g.level.thinkers.cap; t = t.next) {
            if (!(t instanceof Mobj m)) continue;
            m.prevX = m.x;
            m.prevY = m.y;
            m.prevZ = m.z;
            m.prevAngle = m.angle;
        }
        for (Sector s : g.level.sectors) {
            s.prevFloor = s.floorheight;
            s.prevCeiling = s.ceilingheight;
        }
        for (Player p : g.players) p.prevViewz = p.viewz;
    }

    // Starting a level

    /** G_DoNewGame's reset to one player without special rules; also after a demo. */
    private void clearParameters() {
        g.demoPlayback = false;
        demo = null;
        g.netgame = false;
        g.deathmatch = 0;
        for (int i = 1; i < Defs.MAXPLAYERS; i++) g.playerInGame[i] = false;
        respawnMonsters = g.fastMonsters = g.noMonsters = false;
        g.consolePlayer = 0;
    }

    /** G_InitNew. */
    private void initNew(int skill, int episode, int map) {
        if (g.paused) {
            g.paused = false;
            doom.sound.resume();
        }
        doom.rng.clear();
        g.respawnMonsters = skill == NIGHTMARE || respawnMonsters;
        for (Player p : g.players) p.playerstate = Defs.PST_REBORN;
        g.userGame = true;
        g.demoPlayback = false;
        g.episode = episode;
        g.map = map;
        g.skill = skill;
        loadLevel();
    }

    /** G_DoLoadLevel and P_SetupLevel. */
    private void loadLevel() {
        g.levelstarttic = g.gametic;
        g.state = Defs.GS_LEVEL;
        Arrays.fill(turbo, false);
        for (int i = 0; i < Defs.MAXPLAYERS; i++) {
            Player p = g.players[i];
            if (g.playerInGame[i] && p.playerstate == Defs.PST_DEAD) p.playerstate = Defs.PST_REBORN;
            Arrays.fill(p.frags, 0);
            p.killcount = p.secretcount = p.itemcount = 0;
        }
        g.totalKills = g.totalItems = g.totalSecret = 0;
        g.console().viewz = 1; // until the player's first tic
        g.leveltime = 0;
        doom.sound.levelStarted();
        respawner.levelLoading();
        loader.load(LevelLoader.mapName(g.mode, g.episode, g.map));
        respawner.levelLoaded();
        specials.levelLoaded();
        rememberPositions();
        g.displayPlayer = g.consolePlayer;
        g.paused = false;
        sendPause = sendSave = false;
        commands.clear();
        doom.renderer.levelLoaded();
        doom.ui.levelStarted();
    }

    // Finishing one

    /** G_DoCompleted. */
    private void completeLevel() {
        for (int i = 0; i < Defs.MAXPLAYERS; i++) if (g.playerInGame[i]) finishLevel(g.players[i]);
        boolean doom2 = g.mode == Defs.COMMERCIAL;
        if (!doom2 && g.map == 8) {
            action = VICTORY;
            return;
        }
        if (!doom2 && g.map == 9) for (Player p : g.players) p.didsecret = true;
        stats.didsecret = g.console().didsecret;
        stats.epsd = g.episode - 1;
        stats.last = g.map - 1;
        stats.next = nextMap();
        stats.maxkills = g.totalKills;
        stats.maxitems = g.totalItems;
        stats.maxsecret = g.totalSecret;
        stats.maxfrags = 0;
        stats.partime = Defs.TICRATE * parSeconds();
        stats.pnum = g.consolePlayer;
        for (int i = 0; i < Defs.MAXPLAYERS; i++) {
            Player p = g.players[i];
            Intermission.PlayerStats s = stats.plyr[i];
            s.in = g.playerInGame[i];
            s.skills = p.killcount;
            s.sitems = p.itemcount;
            s.ssecret = p.secretcount;
            s.stime = g.leveltime;
            System.arraycopy(p.frags, 0, s.frags, 0, s.frags.length);
        }
        g.state = Defs.GS_INTERMISSION;
        doom.ui.startIntermission(stats);
    }

    /** G_PlayerFinishLevel: takes away cards, powers and picture tints. */
    private static void finishLevel(Player p) {
        Arrays.fill(p.powers, 0);
        Arrays.fill(p.cards, false);
        p.mo.flags &= ~Defs.MF_SHADOW;
        p.attacker = null; // The old map's attacker cannot belong to the next map's save.
        p.extralight = p.fixedcolormap = p.damagecount = p.bonuscount = 0;
    }

    /** Counted from zero. */
    private int nextMap() {
        if (g.mode == Defs.COMMERCIAL) {
            if (secretExit) return g.map == 15 ? 30 : g.map == 31 ? 31 : stats.next;
            return g.map == 31 || g.map == 32 ? 15 : g.map;
        }
        if (secretExit) return 8;
        if (g.map != 9) return g.map;
        return switch (g.episode) {
            case 1 -> 3;
            case 2 -> 5;
            case 3 -> 6;
            default -> 2;
        };
    }

    private int parSeconds() {
        int[] doom1 = {30, 75, 120, 90, 165, 180, 180, 30, 165, 90, 90, 90, 120, 90, 360, 240, 30, 170,
                90, 45, 90, 150, 90, 90, 165, 30, 135};
        int[] doom2 = {30, 90, 120, 120, 90, 150, 120, 120, 270, 90, 210, 150, 150, 150, 210, 150, 420, 150, 210, 150,
                240, 150, 180, 150, 150, 300, 330, 420, 300, 180, 120, 30};
        // The Ultimate Doom's fourth episode reads past its table into Doom II's.
        if (g.mode != Defs.COMMERCIAL) return g.episode < 4 ? doom1[(g.episode - 1) * 9 + g.map - 1] : doom2[g.map];
        return g.map <= doom2.length ? doom2[g.map - 1] : 0;
    }

    // Demos

    private void startDemo() {
        int lump = doom.wad.check(demoName);
        Demo next = lump < 0 ? null : Demo.open(doom.wad.lump(lump));
        if (next == null || !hasMap(next.episode, next.map)) {
            // The original stops with an error. The title loop goes on without it.
            attract.advance();
            return;
        }
        g.deathmatch = next.deathmatch;
        respawnMonsters = next.respawn;
        g.fastMonsters = next.fast;
        g.noMonsters = next.noMonsters;
        g.consolePlayer = next.consolePlayer;
        System.arraycopy(next.playerInGame, 0, g.playerInGame, 0, Defs.MAXPLAYERS);
        g.netgame = next.playerInGame[1];
        initNew(next.skill, next.episode, next.map);
        resumeDemo(next);
    }

    /** Feeds the players from a demo, from wherever it is. */
    void resumeDemo(Demo next) {
        demo = next;
        g.userGame = false;
        g.demoPlayback = true;
    }

    Demo demo() { return demo; }

    /** G_CheckDemoStatus. */
    private void endDemo() {
        clearParameters();
        attract.advance();
    }

    // Saved games

    byte[] saveFile() { return saves.file(""); }

    boolean saveNow(int slot, String description) {
        if (g.state != Defs.GS_LEVEL || g.netgame || g.console().mo == null) return false;
        return saves.write(slot, description);
    }

    /** False, with the running game untouched, when the slot holds nothing usable. */
    boolean loadNow(int slot) {
        SaveGame.Contents save = saves.read(slot);
        if (save == null || !hasMap(save.episode, save.map)) return false;
        attract.cancel();
        clearParameters();
        initNew(save.skill, save.episode, save.map);
        saves.restore(save);
        rememberPositions();
        return true;
    }
}
