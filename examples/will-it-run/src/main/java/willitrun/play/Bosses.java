// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.info.Things.*;
import static willitrun.world.Defs.*;

import java.util.ArrayList;
import java.util.List;
import willitrun.Doom;
import willitrun.info.Sfx;
import willitrun.info.States;
import willitrun.world.GameState;
import willitrun.world.Mobj;
import willitrun.world.Thinker;

/** The boss parts of p_enemy.c: deaths that open the way out, and Doom II's last level. */
final class Bosses {
    private final Play play;
    private final Doom doom;
    private final GameState game;
    /** Where the boss brain sends its cubes. The original forgot them in a saved game and then crashed. */
    private final List<Mobj> brainTargets = new ArrayList<>();
    private int nextBrainTarget;
    private boolean easyTurn;

    Bosses(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    void levelStarting() {
        brainTargets.clear();
        nextBrainTarget = 0;
    }

    /** A_KeenDie: the last Commander Keen opens the door tagged 666. */
    void keenDie(Mobj mo) {
        play.monsters.fall(mo);
        if (!play.monsters.anotherLives(mo)) doom.specials.openDoor(666);
    }

    /** A_BossDeath: when the last of its kind dies on the right map, with a player left to see it. */
    void bossDeath(Mobj mo) {
        if (!endsLevel(mo.type)) return;
        boolean playerAlive = false;
        for (int i = 0; i < MAXPLAYERS; i++) playerAlive |= game.playerInGame[i] && game.players[i].health > 0;
        if (!playerAlive || play.monsters.anotherLives(mo)) return;
        if (game.mode == COMMERCIAL) {
            if (mo.type == MT_FATSO) doom.specials.lowerFloorToLowest(666);
            else doom.specials.raiseFloorToTexture(667);
        } else if (game.episode == 1 || game.episode == 4 && game.map == 8) {
            doom.specials.lowerFloorToLowest(666);
        } else if (game.episode == 4 && game.map == 6) {
            doom.specials.openBlazingDoor(666);
        } else {
            doom.control.exitLevel();
        }
    }

    /** CheckBossEnd. The Ultimate Doom ties each boss to its own episode; before it, almost any boss would do. */
    private boolean endsLevel(int type) {
        if (game.mode == COMMERCIAL) return game.map == 7 && (type == MT_FATSO || type == MT_BABY);
        if (game.mode != RETAIL) return game.map == 8 && (type != MT_BRUISER || game.episode == 1);
        return switch (game.episode) {
            case 1 -> game.map == 8 && type == MT_BRUISER;
            case 2 -> game.map == 8 && type == MT_CYBORG;
            case 3 -> game.map == 8 && type == MT_SPIDER;
            case 4 -> game.map == 6 && type == MT_CYBORG || game.map == 8 && type == MT_SPIDER;
            default -> game.map == 8;
        };
    }

    private void loud(int sound) { doom.sound.start((Mobj) null, sound); }

    /** A_BrainAwake. */
    void brainAwake() {
        findBrainTargets();
        loud(Sfx.sfx_bossit);
    }

    private void findBrainTargets() {
        levelStarting();
        Thinker cap = game.level.thinkers.cap;
        for (Thinker t = cap.next; t != cap; t = t.next)
            if (t instanceof Mobj m && !m.removed && m.type == MT_BOSSTARGET) brainTargets.add(m);
    }

    int saveState() { return nextBrainTarget << 1 | (easyTurn ? 1 : 0); }

    /** The targets are found again in the same order, because the things are back in theirs. */
    void restoreState(int state) {
        findBrainTargets();
        nextBrainTarget = state >> 1;
        easyTurn = (state & 1) != 0;
    }

    /** A_BrainPain. */
    void brainPain() { loud(Sfx.sfx_bospn); }

    /** A_BrainScream: a row of explosions. */
    void brainScream(Mobj mo) {
        for (int x = mo.x - 196 * FRACUNIT; x < mo.x + 320 * FRACUNIT; x += FRACUNIT * 8)
            brainBurst(x, mo.y - 320 * FRACUNIT);
        loud(Sfx.sfx_bosdth);
    }

    /** A_BrainExplode. */
    void brainExplode(Mobj mo) { brainBurst(mo.x + doom.rng.playSub() * 2048, mo.y); }

    private void brainBurst(int x, int y) {
        int z = 128 + doom.rng.play() * 2 * FRACUNIT;
        Mobj burst = play.mobjs.spawn(x, y, z, MT_ROCKET);
        burst.momz = doom.rng.play() * 512;
        play.mobjs.setState(burst, States.S_BRAINEXPLODE1);
        play.mobjs.shortenTics(burst, 7);
    }

    /** A_BrainDie. */
    void brainDie() { doom.control.exitLevel(); }

    /** A_BrainSpit: a cube to the next target, every second time on the easy skills. */
    void brainSpit(Mobj mo) {
        easyTurn = !easyTurn;
        if (game.skill <= 1 && !easyTurn) return;
        if (brainTargets.isEmpty()) findBrainTargets();
        if (brainTargets.isEmpty()) return;
        Mobj target = brainTargets.get(nextBrainTarget);
        nextBrainTarget = (nextBrainTarget + 1) % brainTargets.size();
        Mobj cube = play.mobjs.spawnMissile(mo, target, MT_SPAWNSHOT);
        cube.target = target;
        // A cube that would never arrive divided by zero in the original.
        cube.reactiontime = cube.momy == 0 ? 1 : (target.y - mo.y) / cube.momy / cube.state.tics;
        loud(Sfx.sfx_bospit);
    }

    /** A_SpawnSound. */
    void spawnSound(Mobj cube) {
        doom.sound.start(cube, Sfx.sfx_boscub);
        spawnFly(cube);
    }

    /** A_SpawnFly: when the cube arrives, a monster steps out. */
    void spawnFly(Mobj cube) {
        if (--cube.reactiontime != 0) return;
        Mobj spot = play.orNobody(cube.target);
        doom.sound.start(play.mobjs.spawn(spot.x, spot.y, spot.z, MT_SPAWNFIRE), Sfx.sfx_telept);
        int r = doom.rng.play();
        int type = r < 50 ? MT_TROOP : r < 90 ? MT_SERGEANT : r < 120 ? MT_SHADOWS : r < 130 ? MT_PAIN
                : r < 160 ? MT_HEAD : r < 162 ? MT_VILE : r < 172 ? MT_UNDEAD : r < 192 ? MT_BABY
                : r < 222 ? MT_FATSO : r < 246 ? MT_KNIGHT : MT_BRUISER;
        Mobj monster = play.mobjs.spawn(spot.x, spot.y, spot.z, type);
        if (play.monsters.lookForPlayers(monster, true)) play.mobjs.setState(monster, monster.info.seestate);
        play.movement.teleport(monster, monster.x, monster.y); // telefrags whoever stands there
        play.mobjs.remove(cube);
    }

    /** A_PlayerScream. */
    void playerScream(Mobj mo) {
        boolean hard = game.mode == COMMERCIAL && mo.health < -50; // died hard, but in one piece
        doom.sound.start(mo, hard ? Sfx.sfx_pdiehi : Sfx.sfx_pldeth);
    }
}
