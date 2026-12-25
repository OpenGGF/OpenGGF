// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.ANG270;
import static willitrun.core.Fixed.ANG45;
import static willitrun.core.Fixed.ANG90;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.info.Things.*;
import static willitrun.play.Gunfire.MELEERANGE;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.core.Tables;
import willitrun.info.Sfx;
import willitrun.world.GameState;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;

/** The thinking half of p_enemy.c: hearing, seeing, choosing a direction and closing in. */
final class Monsters {
    // movedir runs anticlockwise from east in eighths of a turn.
    private static final int EAST = 0, NORTHEAST = 1, NORTH = 2, NORTHWEST = 3, WEST = 4, SOUTHWEST = 5, SOUTH = 6,
            SOUTHEAST = 7;
    static final int NODIR = 8;
    private static final int NIGHTMARE = 4, FLOATSPEED = 4 * FRACUNIT;

    private final Play play;
    private final Doom doom;
    private final GameState game;
    private final int[] stepX = {FRACUNIT, 47000, 0, -47000, -FRACUNIT, -47000, 0, 47000};
    private final int[] stepY = {0, 47000, FRACUNIT, 47000, 0, -47000, -FRACUNIT, -47000};
    private Mobj noiseMaker;

    Monsters(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    /** Where one step in the thing's direction leads. */
    int nextX(Mobj actor) { return actor.x + actor.info.speed * stepX[actor.movedir]; }
    int nextY(Mobj actor) { return actor.y + actor.info.speed * stepY[actor.movedir]; }

    /** P_NoiseAlert: every sector the sound reaches remembers who made it. */
    void noiseAlert(Mobj target, Mobj emitter) {
        noiseMaker = target;
        game.level.validcount++;
        flood(emitter.subsector.sector, 0);
    }

    /** P_RecursiveSound: stops at closed doors and at the second sound-blocking line. */
    private void flood(Sector sector, int soundBlocks) {
        int stamp = game.level.validcount;
        if (sector.validcount == stamp && sector.soundtraversed <= soundBlocks + 1) return;
        sector.validcount = stamp;
        sector.soundtraversed = soundBlocks + 1;
        sector.soundtarget = noiseMaker;
        for (Line line : sector.lines) {
            if ((line.flags & ML_TWOSIDED) == 0) continue;
            play.blocks.lineOpening(line);
            if (play.blocks.openRange <= 0) continue;
            Sector front = game.level.sides[line.sidenum[0]].sector;
            Sector other = front == sector ? game.level.sides[line.sidenum[1]].sector : front;
            if ((line.flags & ML_SOUNDBLOCK) == 0) flood(other, soundBlocks);
            else if (soundBlocks == 0) flood(other, 1);
        }
    }

    /** P_CheckMeleeRange. */
    boolean inMeleeRange(Mobj actor) {
        Mobj target = actor.target;
        return target != null && Tables.approxDistance(target.x - actor.x, target.y - actor.y)
                < MELEERANGE - 20 * FRACUNIT + target.info.radius && play.sight.check(actor, target);
    }

    /** P_CheckMissileRange: whether to shoot now. The closer, the likelier. */
    private boolean wantsToShoot(Mobj actor) {
        if (!play.sight.check(actor, actor.target)) return false;
        if ((actor.flags & MF_JUSTHIT) != 0) { // fight back at once
            actor.flags &= ~MF_JUSTHIT;
            return true;
        }
        if (actor.reactiontime != 0) return false;
        int dist = Tables.approxDistance(actor.x - actor.target.x, actor.y - actor.target.y) - 64 * FRACUNIT;
        if (actor.info.meleestate == 0) dist -= 128 * FRACUNIT; // no other attack
        dist >>= 16;
        switch (actor.type) {
            case MT_VILE -> { if (dist > 14 * 64) return false; }
            case MT_UNDEAD -> {
                if (dist < 196) return false; // close enough to punch
                dist >>= 1;
            }
            case MT_CYBORG, MT_SPIDER, MT_SKULL -> dist >>= 1;
            default -> { }
        }
        dist = Math.min(dist, actor.type == MT_CYBORG ? 160 : 200);
        return doom.rng.play() >= dist;
    }

    /** P_Move: one step in the current direction, opening a door that is in the way. */
    private boolean step(Mobj actor) {
        if (actor.movedir == NODIR) return false;
        Movement movement = play.movement;
        if (movement.tryMove(actor, nextX(actor), nextY(actor))) {
            actor.flags &= ~MF_INFLOAT;
            if ((actor.flags & MF_FLOAT) == 0) actor.z = actor.floorz;
            return true;
        }
        if ((actor.flags & MF_FLOAT) != 0 && movement.floatOk) {
            actor.z += actor.z < movement.floorZ ? FLOATSPEED : -FLOATSPEED;
            actor.flags |= MF_INFLOAT;
            return true;
        }
        if (movement.specialCount == 0) return false;
        actor.movedir = NODIR;
        boolean opened = false;
        while (movement.specialCount > 0)
            if (doom.specials.use(actor, movement.specials[--movement.specialCount], 0)) opened = true;
        return opened;
    }

    /** P_TryWalk. */
    private boolean tryWalk(Mobj actor, int direction) {
        actor.movedir = direction;
        if (!step(actor)) return false;
        actor.movecount = doom.rng.play() & 15;
        return true;
    }

    /** P_NewChaseDir: straight at the target if possible, then along one axis, then onwards, then anywhere. */
    private void newChaseDir(Mobj actor) {
        int old = actor.movedir;
        int back = old == NODIR ? NODIR : old ^ 4;
        int dx = actor.target.x - actor.x, dy = actor.target.y - actor.y;
        int first = dx > 10 * FRACUNIT ? EAST : dx < -10 * FRACUNIT ? WEST : NODIR;
        int second = dy < -10 * FRACUNIT ? SOUTH : dy > 10 * FRACUNIT ? NORTH : NODIR;

        if (first != NODIR && second != NODIR) {
            int diagonal = dy < 0 ? dx > 0 ? SOUTHEAST : SOUTHWEST : dx > 0 ? NORTHEAST : NORTHWEST;
            if (diagonal != back && tryWalk(actor, diagonal)) return;
        }
        if (doom.rng.play() > 200 || Math.abs(dy) > Math.abs(dx)) {
            int swap = first;
            first = second;
            second = swap;
        }
        if (first != back && first != NODIR && tryWalk(actor, first)) return;
        if (second != back && second != NODIR && tryWalk(actor, second)) return;
        if (old != NODIR && tryWalk(actor, old)) return;
        if ((doom.rng.play() & 1) != 0) {
            for (int d = EAST; d <= SOUTHEAST; d++) if (d != back && tryWalk(actor, d)) return;
        } else {
            for (int d = SOUTHEAST; d >= EAST; d--) if (d != back && tryWalk(actor, d)) return;
        }
        if (back != NODIR && tryWalk(actor, back)) return;
        actor.movedir = NODIR;
    }

    /** P_LookForPlayers: only ahead unless {@code allAround}, starting with a different player each time. */
    boolean lookForPlayers(Mobj actor, boolean allAround) {
        int stop = actor.lastlook - 1 & 3;
        for (int looked = 0; ; actor.lastlook = actor.lastlook + 1 & 3) {
            if (!game.playerInGame[actor.lastlook]) continue;
            if (looked++ == 2 || actor.lastlook == stop) return false;
            Player player = game.players[actor.lastlook];
            if (player.health <= 0 || !play.sight.check(actor, player.mo)) continue;
            if (!allAround) {
                int off = doom.tables.pointToAngle(actor.x, actor.y, player.mo.x, player.mo.y) - actor.angle;
                if (Integer.compareUnsigned(off, ANG90) > 0 && Integer.compareUnsigned(off, ANG270) < 0
                        && Tables.approxDistance(player.mo.x - actor.x, player.mo.y - actor.y) > MELEERANGE)
                    continue; // behind its back
            }
            actor.target = player.mo;
            return true;
        }
    }

    /** A_Look: waits for a noise or a player. */
    void look(Mobj actor) {
        actor.threshold = 0; // any shot will wake it
        Mobj heard = actor.subsector.sector.soundtarget;
        boolean awake = false;
        if (heard != null && (heard.flags & MF_SHOOTABLE) != 0) {
            actor.target = heard;
            awake = (actor.flags & MF_AMBUSH) == 0 || play.sight.check(actor, heard);
        }
        if (!awake && !lookForPlayers(actor, false)) return;
        int sound = actor.info.seesound;
        if (sound != 0) {
            sound = switch (sound) {
                case Sfx.sfx_posit1, Sfx.sfx_posit2, Sfx.sfx_posit3 -> Sfx.sfx_posit1 + doom.rng.play() % 3;
                case Sfx.sfx_bgsit1, Sfx.sfx_bgsit2 -> Sfx.sfx_bgsit1 + doom.rng.play() % 2;
                default -> sound;
            };
            bossSound(actor, sound);
        }
        play.mobjs.setState(actor, actor.info.seestate);
    }

    /** The two biggest are heard at full volume everywhere. */
    private void bossSound(Mobj actor, int sound) {
        doom.sound.start(actor.type == MT_SPIDER || actor.type == MT_CYBORG ? null : actor, sound);
    }

    /** A_Chase. */
    void chase(Mobj actor) {
        if (actor.reactiontime != 0) actor.reactiontime--;
        if (actor.threshold != 0) {
            if (actor.target == null || actor.target.health <= 0) actor.threshold = 0;
            else actor.threshold--;
        }
        if (actor.movedir < 8) { // turn an eighth at a time to face the way it walks
            actor.angle &= 7 << 29;
            int delta = actor.angle - (actor.movedir << 29);
            if (delta > 0) actor.angle -= ANG45;
            else if (delta < 0) actor.angle += ANG45;
        }
        if (actor.target == null || (actor.target.flags & MF_SHOOTABLE) == 0) {
            if (!lookForPlayers(actor, true)) play.mobjs.setState(actor, actor.info.spawnstate);
            return;
        }
        boolean fast = game.skill == NIGHTMARE || game.fastMonsters;
        if ((actor.flags & MF_JUSTATTACKED) != 0) { // never twice in a row
            actor.flags &= ~MF_JUSTATTACKED;
            if (!fast) newChaseDir(actor);
            return;
        }
        if (actor.info.meleestate != 0 && inMeleeRange(actor)) {
            if (actor.info.attacksound != 0) doom.sound.start(actor, actor.info.attacksound);
            play.mobjs.setState(actor, actor.info.meleestate);
            return;
        }
        if (actor.info.missilestate != 0 && (fast || actor.movecount == 0) && wantsToShoot(actor)) {
            play.mobjs.setState(actor, actor.info.missilestate);
            actor.flags |= MF_JUSTATTACKED;
            return;
        }
        if (game.netgame && actor.threshold == 0 && !play.sight.check(actor, actor.target)
                && lookForPlayers(actor, true)) return;
        if (--actor.movecount < 0 || !step(actor)) newChaseDir(actor);
        if (actor.info.activesound != 0 && doom.rng.play() < 3) doom.sound.start(actor, actor.info.activesound);
    }

    /** A_FaceTarget. */
    void faceTarget(Mobj actor) {
        if (actor.target == null) return;
        actor.flags &= ~MF_AMBUSH;
        actor.angle = doom.tables.pointToAngle(actor.x, actor.y, actor.target.x, actor.target.y);
        if ((actor.target.flags & MF_SHADOW) != 0) actor.angle += doom.rng.playSub() << 21;
    }

    /** A_Scream. */
    void scream(Mobj actor) {
        int sound = actor.info.deathsound;
        if (sound == 0) return;
        bossSound(actor, switch (sound) {
            case Sfx.sfx_podth1, Sfx.sfx_podth2, Sfx.sfx_podth3 -> Sfx.sfx_podth1 + doom.rng.play() % 3;
            case Sfx.sfx_bgdth1, Sfx.sfx_bgdth2 -> Sfx.sfx_bgdth1 + doom.rng.play() % 2;
            default -> sound;
        });
    }

    /** A_CPosRefire and A_SpidRefire: keeps firing until the target is gone, and sometimes past that. */
    void refire(Mobj actor, int carryOn) {
        faceTarget(actor);
        if (doom.rng.play() < carryOn) return;
        if (actor.target == null || actor.target.health <= 0 || !play.sight.check(actor, actor.target))
            play.mobjs.setState(actor, actor.info.seestate);
    }

    /** A_Fall: a body can be walked over. */
    void fall(Mobj actor) { actor.flags &= ~MF_SOLID; }

    /** A_VileChase: raises the dead on its way. */
    void vileChase(Mobj actor) {
        if (actor.movedir == NODIR || !play.attacks.raiseCorpse(actor)) chase(actor);
    }

    /** Whether another living thing of the same type is left in the level. */
    boolean anotherLives(Mobj but) {
        for (var t = game.level.thinkers.cap.next; t != game.level.thinkers.cap; t = t.next)
            if (t instanceof Mobj m && !m.removed && m != but && m.type == but.type && m.health > 0) return true;
        return false;
    }
}
