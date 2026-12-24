// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.api.Actors.ONCEILINGZ;
import static willitrun.api.Actors.ONFLOORZ;
import static willitrun.core.Fixed.ANG45;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.core.Fixed.mul;
import static willitrun.info.Things.*;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.core.Tables;
import willitrun.info.MobjInfo;
import willitrun.info.Sfx;
import willitrun.info.State;
import willitrun.info.States;
import willitrun.world.GameState;
import willitrun.world.MapThing;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;

/** p_mobj.c: spawning, removing, moving and animating things. */
final class Mobjs {
    private static final int GRAVITY = FRACUNIT, MAXMOVE = 30 * FRACUNIT, FLOATSPEED = 4 * FRACUNIT;
    private static final int STOPSPEED = 0x1000, FRICTION = 0xe800;
    private static final int NIGHTMARE = 4;
    private static final int QUEUE = 128;

    private final Play play;
    private final Doom doom;
    private final GameState game;
    /** Items taken in deathmatch, waiting to come back. */
    private final MapThing[] respawnThings = new MapThing[QUEUE];
    private final int[] respawnTimes = new int[QUEUE];
    private int respawnHead, respawnTail;

    Mobjs(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    void levelStarting() { respawnHead = respawnTail = 0; }

    /** P_SetMobjState: false when the state removed the thing. */
    boolean setState(Mobj mobj, int state) {
        int steps = 0;
        do {
            if (state == States.S_NULL) {
                mobj.state = null;
                remove(mobj);
                return false;
            }
            State st = doom.info.states[state];
            mobj.state = st;
            mobj.tics = st.tics;
            mobj.sprite = st.sprite;
            mobj.frame = st.frame;
            play.act(st.action, mobj); // may set another state itself, so tics is read again below
            state = st.next;
            if (steps++ > 1_000_000) throw new IllegalStateException("Endless state cycle at " + state);
        } while (mobj.tics == 0);
        return true;
    }

    /** P_SpawnMobj. */
    Mobj spawn(int x, int y, int z, int type) {
        MobjInfo info = doom.info.things[type];
        Mobj mobj = new Mobj(play);
        mobj.type = type;
        mobj.info = info;
        mobj.x = x;
        mobj.y = y;
        mobj.radius = info.radius;
        mobj.height = info.height;
        mobj.flags = info.flags;
        mobj.health = info.spawnhealth;
        if (game.skill != NIGHTMARE) mobj.reactiontime = info.reactiontime;
        mobj.lastlook = doom.rng.play() % MAXPLAYERS;
        // Not setState: a new thing's action routines must not run yet.
        State st = doom.info.states[info.spawnstate];
        mobj.state = st;
        mobj.tics = st.tics;
        mobj.sprite = st.sprite;
        mobj.frame = st.frame;
        play.blocks.link(mobj);
        mobj.floorz = mobj.subsector.sector.floorheight;
        mobj.ceilingz = mobj.subsector.sector.ceilingheight;
        mobj.z = z == ONFLOORZ ? mobj.floorz : z == ONCEILINGZ ? mobj.ceilingz - info.height : z;
        settle(mobj);
        game.level.thinkers.add(mobj);
        return mobj;
    }

    /** Draws the thing where it is now, not on its way from somewhere else. */
    static void settle(Mobj mobj) {
        mobj.prevX = mobj.x;
        mobj.prevY = mobj.y;
        mobj.prevZ = mobj.z;
        mobj.prevAngle = mobj.angle;
    }

    /** P_RemoveMobj. */
    void remove(Mobj mobj) {
        if ((mobj.flags & MF_SPECIAL) != 0 && (mobj.flags & MF_DROPPED) == 0 && mobj.type != MT_INV
                && mobj.type != MT_INS) {
            respawnThings[respawnHead] = mobj.spawnpoint;
            respawnTimes[respawnHead] = game.leveltime;
            respawnHead = respawnHead + 1 & QUEUE - 1;
            if (respawnHead == respawnTail) respawnTail = respawnTail + 1 & QUEUE - 1;
        }
        play.blocks.unlink(mobj);
        doom.sound.stop(mobj);
        game.level.thinkers.remove(mobj);
    }

    /** P_RespawnSpecials: items come back only in deathmatch 2, after 30 seconds. */
    void respawnSpecials() {
        if (game.deathmatch != 2 || respawnHead == respawnTail
                || game.leveltime - respawnTimes[respawnTail] < 30 * TICRATE) return;
        MapThing thing = respawnThings[respawnTail];
        int x = thing.x << 16, y = thing.y << 16;
        Mobj fog = spawn(x, y, game.level.subsectorAt(x, y).sector.floorheight, MT_IFOG);
        doom.sound.start(fog, Sfx.sfx_itmbk);
        place(thing, typeOf(thing.type));
        respawnTail = respawnTail + 1 & QUEUE - 1;
    }

    /** The thing type a map editor number stands for, or -1. */
    private int typeOf(int doomednum) {
        MobjInfo[] things = doom.info.things;
        for (int i = 0; i < things.length; i++) if (things[i].doomednum == doomednum) return i;
        return -1;
    }

    /** Spawns a type at its map spot, on the floor or hanging. */
    private Mobj place(MapThing thing, int type) {
        int z = (doom.info.things[type].flags & MF_SPAWNCEILING) != 0 ? ONCEILINGZ : ONFLOORZ;
        Mobj mobj = spawn(thing.x << 16, thing.y << 16, z, type);
        mobj.spawnpoint = thing;
        turn(mobj, thing.angle);
        return mobj;
    }

    private static void turn(Mobj mobj, int degrees) { mobj.angle = mobj.prevAngle = ANG45 * (degrees / 45); }

    /** P_SpawnPlayer. */
    void spawnPlayer(MapThing thing) {
        if (thing.type == 0 || !game.playerInGame[thing.type - 1]) return;
        Player player = game.players[thing.type - 1];
        if (player.playerstate == PST_REBORN) play.reborn(player);
        Mobj mobj = spawn(thing.x << 16, thing.y << 16, ONFLOORZ, MT_PLAYER);
        if (thing.type > 1) mobj.flags |= thing.type - 1 << MF_TRANSSHIFT;
        turn(mobj, thing.angle);
        mobj.player = player;
        mobj.health = player.health;

        player.mo = mobj;
        player.playerstate = PST_LIVE;
        player.refire = 0;
        player.message = null;
        player.damagecount = 0;
        player.bonuscount = 0;
        player.extralight = 0;
        player.fixedcolormap = 0;
        player.viewheight = VIEWHEIGHT;
        play.weapons.setup(player);
        if (game.deathmatch != 0) java.util.Arrays.fill(player.cards, true);
        if (thing.type - 1 == game.consolePlayer) doom.ui.levelStarted();
    }

    /**
     * P_SpawnMapThing. Player starts are not kept for respawning: a lone player's death reloads the map, and the mod
     * has no network game. A type this engine does not know is left out, where the original stopped with an error.
     */
    void spawnMapThing(MapThing thing) {
        if (thing.type == 11 || thing.type <= 0) return; // a deathmatch start, or nothing
        if (thing.type <= 4) {
            if (game.deathmatch == 0) spawnPlayer(thing);
            return;
        }
        if (!game.netgame && (thing.options & 16) != 0) return;
        int skillBit = game.skill == 0 ? 1 : game.skill == NIGHTMARE ? 4 : 1 << (game.skill - 1);
        if ((thing.options & skillBit) == 0) return;
        int type = typeOf(thing.type);
        if (type < 0) return;
        int flags = doom.info.things[type].flags;
        if (game.deathmatch != 0 && (flags & MF_NOTDMATCH) != 0) return;
        if (game.noMonsters && (type == MT_SKULL || (flags & MF_COUNTKILL) != 0)) return;

        Mobj mobj = place(thing, type);
        if (mobj.tics > 0) mobj.tics = 1 + doom.rng.play() % mobj.tics;
        if ((mobj.flags & MF_COUNTKILL) != 0) game.totalKills++;
        if ((mobj.flags & MF_COUNTITEM) != 0) game.totalItems++;
        if ((thing.options & MTF_AMBUSH) != 0) mobj.flags |= MF_AMBUSH;
    }

    /** P_MobjThinker. */
    void think(Mobj mobj) {
        if (mobj.momx != 0 || mobj.momy != 0 || (mobj.flags & MF_SKULLFLY) != 0) {
            moveAcross(mobj);
            if (mobj.removed) return;
        }
        if (mobj.z != mobj.floorz || mobj.momz != 0) {
            moveUpDown(mobj);
            if (mobj.removed) return;
        }
        if (mobj.tics != -1) {
            if (--mobj.tics == 0) setState(mobj, mobj.state.next);
            return;
        }
        // A corpse in a nightmare.
        if ((mobj.flags & MF_COUNTKILL) == 0 || !game.respawnMonsters) return;
        if (++mobj.movecount < 12 * TICRATE || (game.leveltime & 31) != 0 || doom.rng.play() > 4) return;
        nightmareRespawn(mobj);
    }

    /** P_XYMovement. */
    private void moveAcross(Mobj mo) {
        if (mo.momx == 0 && mo.momy == 0) {
            if ((mo.flags & MF_SKULLFLY) != 0) { // the skull slammed into something
                mo.flags &= ~MF_SKULLFLY;
                mo.momx = mo.momy = mo.momz = 0;
                setState(mo, mo.info.spawnstate);
            }
            return;
        }
        Player player = mo.player;
        mo.momx = Math.clamp(mo.momx, -MAXMOVE, MAXMOVE);
        mo.momy = Math.clamp(mo.momy, -MAXMOVE, MAXMOVE);
        int xmove = mo.momx, ymove = mo.momy;
        do {
            int tryX, tryY;
            // Only fast moves east and north are split in two; the original forgot the other signs.
            if (xmove > MAXMOVE / 2 || ymove > MAXMOVE / 2) {
                tryX = mo.x + xmove / 2;
                tryY = mo.y + ymove / 2;
                xmove >>= 1;
                ymove >>= 1;
            } else {
                tryX = mo.x + xmove;
                tryY = mo.y + ymove;
                xmove = ymove = 0;
            }
            if (play.movement.tryMove(mo, tryX, tryY)) continue;
            if (mo.player != null) {
                play.movement.slide(mo);
            } else if ((mo.flags & MF_MISSILE) != 0) {
                if (play.movement.blockedBySky()) {
                    remove(mo);
                    return;
                }
                explode(mo);
            } else {
                mo.momx = mo.momy = 0;
            }
        } while (xmove != 0 || ymove != 0);

        if (player != null && (player.cheats & CF_NOMOMENTUM) != 0) {
            mo.momx = mo.momy = 0;
            return;
        }
        if ((mo.flags & (MF_MISSILE | MF_SKULLFLY)) != 0 || mo.z > mo.floorz) return; // no friction
        // A corpse halfway off a step keeps sliding.
        if ((mo.flags & MF_CORPSE) != 0 && (mo.momx > FRACUNIT / 4 || mo.momx < -FRACUNIT / 4
                || mo.momy > FRACUNIT / 4 || mo.momy < -FRACUNIT / 4)
                && mo.floorz != mo.subsector.sector.floorheight) return;

        if (mo.momx > -STOPSPEED && mo.momx < STOPSPEED && mo.momy > -STOPSPEED && mo.momy < STOPSPEED
                && (player == null || player.cmd.forwardmove == 0 && player.cmd.sidemove == 0)) {
            if (player != null) {
                int frame = player.mo.state.index - States.S_PLAY_RUN1;
                if (frame >= 0 && frame < 4) setState(player.mo, States.S_PLAY);
            }
            mo.momx = mo.momy = 0;
        } else {
            mo.momx = mul(mo.momx, FRICTION);
            mo.momy = mul(mo.momy, FRICTION);
        }
    }

    /** P_ZMovement. */
    private void moveUpDown(Mobj mo) {
        if (mo.player != null && mo.z < mo.floorz) { // smooth step up
            mo.player.viewheight -= mo.floorz - mo.z;
            mo.player.deltaviewheight = (VIEWHEIGHT - mo.player.viewheight) >> 3;
        }
        mo.z += mo.momz;
        if ((mo.flags & MF_FLOAT) != 0 && mo.target != null && (mo.flags & (MF_SKULLFLY | MF_INFLOAT)) == 0) {
            int dist = Tables.approxDistance(mo.x - mo.target.x, mo.y - mo.target.y);
            int delta = mo.target.z + (mo.height >> 1) - mo.z;
            if (delta < 0 && dist < -(delta * 3)) mo.z -= FLOATSPEED;
            else if (delta > 0 && dist < delta * 3) mo.z += FLOATSPEED;
        }

        if (mo.z <= mo.floorz) {
            // The Ultimate Doom fixed how a charging lost soul bounces off the floor; 1.9 zeroes its fall first.
            boolean bounces = game.mode == RETAIL;
            if (bounces && (mo.flags & MF_SKULLFLY) != 0) mo.momz = -mo.momz;
            if (mo.momz < 0) {
                if (mo.player != null && mo.momz < -GRAVITY * 8) { // a hard landing
                    mo.player.deltaviewheight = mo.momz >> 3;
                    doom.sound.start(mo, Sfx.sfx_oof);
                }
                mo.momz = 0;
            }
            mo.z = mo.floorz;
            if (!bounces && (mo.flags & MF_SKULLFLY) != 0) mo.momz = -mo.momz;
            if ((mo.flags & (MF_MISSILE | MF_NOCLIP)) == MF_MISSILE) {
                explode(mo);
                return;
            }
        } else if ((mo.flags & MF_NOGRAVITY) == 0) {
            mo.momz = mo.momz == 0 ? -GRAVITY * 2 : mo.momz - GRAVITY;
        }

        if (mo.z + mo.height > mo.ceilingz) {
            if (mo.momz > 0) mo.momz = 0;
            mo.z = mo.ceilingz - mo.height;
            if ((mo.flags & MF_SKULLFLY) != 0) mo.momz = -mo.momz;
            if ((mo.flags & (MF_MISSILE | MF_NOCLIP)) == MF_MISSILE) explode(mo);
        }
    }

    /** P_NightmareRespawn. */
    private void nightmareRespawn(Mobj corpse) {
        MapThing start = corpse.spawnpoint;
        int x = start.x << 16, y = start.y << 16;
        if (!play.movement.checkPosition(corpse, x, y)) return; // something is in the way
        fog(corpse.x, corpse.y, corpse.subsector.sector);
        fog(x, y, game.level.subsectorAt(x, y).sector);
        Mobj mobj = place(start, corpse.type);
        if ((start.options & MTF_AMBUSH) != 0) mobj.flags |= MF_AMBUSH;
        mobj.reactiontime = 18;
        remove(corpse);
    }

    private void fog(int x, int y, Sector sector) {
        doom.sound.start(spawn(x, y, sector.floorheight, MT_TFOG), Sfx.sfx_telept);
    }

    /** P_ExplodeMissile. */
    void explode(Mobj mo) {
        mo.momx = mo.momy = mo.momz = 0;
        setState(mo, mo.info.deathstate);
        shortenTics(mo, 3);
        mo.flags &= ~MF_MISSILE;
        if (mo.info.deathsound != 0) doom.sound.start(mo, mo.info.deathsound);
    }

    /** Takes a random 0-3 (or 0-7) tics off a state, so a crowd does not animate in step. */
    void shortenTics(Mobj mo, int mask) { mo.tics = Math.max(1, mo.tics - (doom.rng.play() & mask)); }

    /** P_SpawnPuff. Punches leave no spark: that is judged by the last attack's reach, even for a rocket's smoke. */
    void spawnPuff(int x, int y, int z) {
        z += doom.rng.playSub() << 10;
        Mobj puff = spawn(x, y, z, MT_PUFF);
        puff.momz = FRACUNIT;
        shortenTics(puff, 3);
        if (play.gunfire.attackRange == Gunfire.MELEERANGE) setState(puff, States.S_PUFF3);
    }

    /** P_SpawnBlood: the harder the hit, the more there is. */
    void spawnBlood(int x, int y, int z, int damage) {
        z += doom.rng.playSub() << 10;
        Mobj blood = spawn(x, y, z, MT_BLOOD);
        blood.momz = FRACUNIT * 2;
        shortenTics(blood, 3);
        if (damage <= 12 && damage >= 9) setState(blood, States.S_BLOOD2);
        else if (damage < 9) setState(blood, States.S_BLOOD3);
    }

    /** P_CheckMissileSpawn: starts half a step out, so an instant hit still has an angle. */
    private void launch(Mobj missile) {
        shortenTics(missile, 3);
        missile.x += missile.momx >> 1;
        missile.y += missile.momy >> 1;
        missile.z += missile.momz >> 1;
        if (!play.movement.tryMove(missile, missile.x, missile.y)) explode(missile);
    }

    /** P_SpawnMissile: a monster's shot at {@code dest}. */
    Mobj spawnMissile(Mobj source, Mobj dest, int type) {
        Mobj missile = spawn(source.x, source.y, source.z + 32 * FRACUNIT, type);
        int speed = missile.info.speed;
        if (missile.info.seesound != 0) doom.sound.start(missile, missile.info.seesound);
        missile.target = source;
        int angle = doom.tables.pointToAngle(source.x, source.y, dest.x, dest.y);
        if ((dest.flags & MF_SHADOW) != 0) angle += doom.rng.playSub() << 20; // a blurred player is hard to aim at
        missile.angle = missile.prevAngle = angle;
        push(missile, speed, angle);
        int tics = Math.max(1, Tables.approxDistance(dest.x - source.x, dest.y - source.y) / speed);
        missile.momz = (dest.z - source.z) / tics;
        launch(missile);
        return missile;
    }

    /** P_SpawnPlayerMissile: helps the player aim up or down, and slightly to either side. */
    void spawnPlayerMissile(Mobj source, int type) {
        int slope = play.gunfire.autoAim(source);
        int angle = play.gunfire.lineTarget != null ? play.gunfire.autoAngle : source.angle;
        Mobj missile = spawn(source.x, source.y, source.z + 32 * FRACUNIT, type);
        if (missile.info.seesound != 0) doom.sound.start(missile, missile.info.seesound);
        missile.target = source;
        missile.angle = missile.prevAngle = angle;
        push(missile, missile.info.speed, angle);
        missile.momz = mul(missile.info.speed, slope);
        launch(missile);
    }

    /** Sets horizontal speed along an angle. */
    void push(Mobj mo, int speed, int angle) {
        mo.momx = mul(speed, doom.tables.cos(angle));
        mo.momy = mul(speed, doom.tables.sin(angle));
    }
}
