// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.ANG180;
import static willitrun.core.Fixed.ANG270;
import static willitrun.core.Fixed.ANG90;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.core.Fixed.mul;
import static willitrun.info.Things.*;
import static willitrun.play.BlockMap.MAXRADIUS;
import static willitrun.play.Gunfire.MISSILERANGE;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.core.Tables;
import willitrun.info.MobjInfo;
import willitrun.info.Sfx;
import willitrun.info.States;
import willitrun.world.GameState;
import willitrun.world.Mobj;
import willitrun.world.Thinker;

/** The attacking half of p_enemy.c, named after the original A_ functions. */
final class MonsterAttacks {
    private static final int FATSPREAD = ANG90 / 8, SKULLSPEED = 20 * FRACUNIT, TRACEANGLE = 0xc000000;

    private final Play play;
    private final Doom doom;
    private final GameState game;
    private final BlockMap.ThingVisitor vileCheck = this::vileCheck;
    private Mobj corpse;
    private int vileX, vileY;

    MonsterAttacks(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
    }

    /** One or more hitscan pellets, all at the slope of the first aim. */
    private void bullets(Mobj actor, int count) {
        int facing = actor.angle;
        int slope = play.gunfire.aim(actor, facing, MISSILERANGE);
        for (int i = 0; i < count; i++) {
            int angle = facing + (doom.rng.playSub() << 20);
            int damage = (doom.rng.play() % 5 + 1) * 3;
            play.gunfire.shoot(actor, angle, MISSILERANGE, slope, damage);
        }
    }

    /** A_PosAttack: the zombieman. */
    void pistol(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        doom.sound.start(actor, Sfx.sfx_pistol);
        bullets(actor, 1);
    }

    /** A_SPosAttack and A_CPosAttack: shotgun guy and spider mastermind, chaingunner. */
    void shotgun(Mobj actor, int pellets) {
        if (actor.target == null) return;
        doom.sound.start(actor, Sfx.sfx_shotgn);
        play.monsters.faceTarget(actor);
        bullets(actor, pellets);
    }

    /** Hits when close enough: {@code (1..sides) * times}. */
    private boolean claw(Mobj actor, int sound, int sides, int times) {
        if (!play.monsters.inMeleeRange(actor)) return false;
        if (sound != 0) doom.sound.start(actor, sound);
        int damage = (doom.rng.play() % sides + 1) * times;
        play.harm.damage(actor.target, actor, actor, damage);
        return true;
    }

    /** Turns and fires one missile: A_BspiAttack and A_CyberAttack. */
    void missile(Mobj actor, int type) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        play.mobjs.spawnMissile(actor, actor.target, type);
    }

    /** A_TroopAttack: the imp. */
    void troop(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        if (!claw(actor, Sfx.sfx_claw, 8, 3)) play.mobjs.spawnMissile(actor, actor.target, MT_TROOPSHOT);
    }

    /** A_SargAttack: the demon only bites. */
    void sarg(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        claw(actor, 0, 10, 4);
    }

    /** A_HeadAttack: the cacodemon. */
    void head(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        if (!claw(actor, 0, 6, 10)) play.mobjs.spawnMissile(actor, actor.target, MT_HEADSHOT);
    }

    /** A_BruisAttack: baron and hell knight. They do not turn first. */
    void bruiser(Mobj actor) {
        if (actor.target == null) return;
        if (!claw(actor, Sfx.sfx_claw, 8, 10)) play.mobjs.spawnMissile(actor, actor.target, MT_BRUISERSHOT);
    }

    /** A_SkelMissile: the revenant's shot follows its target. */
    void skelMissile(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        actor.z += 16 * FRACUNIT; // so it starts higher
        Mobj mo = play.mobjs.spawnMissile(actor, actor.target, MT_TRACER);
        actor.z -= 16 * FRACUNIT;
        mo.x += mo.momx;
        mo.y += mo.momy;
        mo.tracer = actor.target;
    }

    /** A_Tracer: every fourth tic of the whole session, puffs smoke and turns towards the target. */
    void tracer(Mobj actor) {
        if ((game.gametic & 3) != 0) return;
        play.mobjs.spawnPuff(actor.x, actor.y, actor.z);
        Mobj smoke = play.mobjs.spawn(actor.x - actor.momx, actor.y - actor.momy, actor.z, MT_SMOKE);
        smoke.momz = FRACUNIT;
        play.mobjs.shortenTics(smoke, 3);

        Mobj dest = actor.tracer;
        if (dest == null || dest.health <= 0) return;
        int exact = doom.tables.pointToAngle(actor.x, actor.y, dest.x, dest.y);
        if (exact != actor.angle) {
            if (Integer.compareUnsigned(exact - actor.angle, ANG180) > 0) {
                actor.angle -= TRACEANGLE;
                if (Integer.compareUnsigned(exact - actor.angle, ANG180) < 0) actor.angle = exact;
            } else {
                actor.angle += TRACEANGLE;
                if (Integer.compareUnsigned(exact - actor.angle, ANG180) > 0) actor.angle = exact;
            }
        }
        play.mobjs.push(actor, actor.info.speed, actor.angle);
        int tics = Math.max(1, Tables.approxDistance(dest.x - actor.x, dest.y - actor.y) / actor.info.speed);
        int slope = (dest.z + 40 * FRACUNIT - actor.z) / tics;
        actor.momz += slope < actor.momz ? -FRACUNIT / 8 : FRACUNIT / 8;
    }

    /** A_SkelWhoosh. */
    void skelWhoosh(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        doom.sound.start(actor, Sfx.sfx_skeswg);
    }

    /** A_SkelFist. */
    void skelFist(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        claw(actor, Sfx.sfx_skepch, 10, 6);
    }

    /** A_FatRaise. */
    void fatRaise(Mobj actor) {
        play.monsters.faceTarget(actor);
        doom.sound.start(actor, Sfx.sfx_manatk);
    }

    /** A_FatAttack1-3: the mancubus fires pairs of fireballs, swinging from one side to the other. */
    void fat1(Mobj actor) {
        play.monsters.faceTarget(actor);
        actor.angle += FATSPREAD;
        fatShot(actor, 0);
        fatShot(actor, FATSPREAD);
    }

    void fat2(Mobj actor) {
        play.monsters.faceTarget(actor);
        actor.angle -= FATSPREAD;
        fatShot(actor, 0);
        fatShot(actor, -FATSPREAD * 2);
    }

    void fat3(Mobj actor) {
        play.monsters.faceTarget(actor);
        fatShot(actor, -FATSPREAD / 2);
        fatShot(actor, FATSPREAD / 2);
    }

    private void fatShot(Mobj actor, int spread) {
        Mobj mo = play.mobjs.spawnMissile(actor, play.orNobody(actor.target), MT_FATSHOT);
        if (spread == 0) return;
        mo.angle += spread;
        play.mobjs.push(mo, mo.info.speed, mo.angle);
    }

    /** A_SkullAttack: the lost soul flies at its target. */
    void skull(Mobj actor) {
        Mobj dest = actor.target;
        if (dest == null) return;
        actor.flags |= MF_SKULLFLY;
        doom.sound.start(actor, actor.info.attacksound);
        play.monsters.faceTarget(actor);
        play.mobjs.push(actor, SKULLSPEED, actor.angle);
        int tics = Math.max(1, Tables.approxDistance(dest.x - actor.x, dest.y - actor.y) / SKULLSPEED);
        actor.momz = (dest.z + (dest.height >> 1) - actor.z) / tics;
    }

    /** A_PainAttack: the pain elemental spits a lost soul. */
    void pain(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        spitSkull(actor, actor.angle);
    }

    /** A_PainDie. */
    void painDie(Mobj actor) {
        play.monsters.fall(actor);
        spitSkull(actor, actor.angle + ANG90);
        spitSkull(actor, actor.angle + ANG180);
        spitSkull(actor, actor.angle + ANG270);
    }

    /** A_PainShootSkull. */
    private void spitSkull(Mobj actor, int angle) {
        int count = 0;
        Thinker cap = game.level.thinkers.cap;
        for (Thinker t = cap.next; t != cap; t = t.next)
            if (t instanceof Mobj m && !m.removed && m.type == MT_SKULL) count++;
        if (count > 20) return; // enough in one level
        int ahead = 4 * FRACUNIT + 3 * (actor.info.radius + doom.info.things[MT_SKULL].radius) / 2;
        Mobj soul = play.mobjs.spawn(actor.x + mul(ahead, doom.tables.cos(angle)),
                actor.y + mul(ahead, doom.tables.sin(angle)), actor.z + 8 * FRACUNIT, MT_SKULL);
        if (!play.movement.tryMove(soul, soul.x, soul.y)) { // no room
            play.harm.damage(soul, actor, actor, 10000);
            return;
        }
        soul.target = actor.target;
        skull(soul);
    }

    /** The arch-vile's part of A_VileChase: true when it found a corpse one step ahead and raised it. */
    boolean raiseCorpse(Mobj vile) {
        vileX = play.monsters.nextX(vile);
        vileY = play.monsters.nextY(vile);
        BlockMap blocks = play.blocks;
        int xl = blocks.blockX(vileX - MAXRADIUS * 2), xh = blocks.blockX(vileX + MAXRADIUS * 2);
        int yl = blocks.blockY(vileY - MAXRADIUS * 2), yh = blocks.blockY(vileY + MAXRADIUS * 2);
        for (int x = xl; x <= xh; x++) {
            for (int y = yl; y <= yh; y++) {
                if (blocks.things(x, y, vileCheck)) continue;
                Mobj target = vile.target;
                vile.target = corpse;
                play.monsters.faceTarget(vile);
                vile.target = target;
                play.mobjs.setState(vile, States.S_VILE_HEAL1);
                doom.sound.start(corpse, Sfx.sfx_slop);
                MobjInfo info = corpse.info;
                play.mobjs.setState(corpse, info.raisestate);
                corpse.height <<= 2; // a crushed body stays flat: the original's ghost monsters
                corpse.flags = info.flags;
                corpse.health = info.spawnhealth;
                corpse.target = null;
                return true;
            }
        }
        return false;
    }

    /** PIT_VileCheck: false at a corpse that has come to rest and has room to stand up. */
    private boolean vileCheck(Mobj thing) {
        if ((thing.flags & MF_CORPSE) == 0 || thing.tics != -1 || thing.info.raisestate == States.S_NULL) return true;
        int reach = thing.info.radius + doom.info.things[MT_VILE].radius;
        if (Math.abs(thing.x - vileX) > reach || Math.abs(thing.y - vileY) > reach) return true;
        corpse = thing;
        thing.momx = thing.momy = 0;
        thing.height <<= 2;
        boolean fits = play.movement.checkPosition(thing, thing.x, thing.y);
        thing.height >>= 2;
        return !fits;
    }

    /** A_VileTarget. The original passes x for y, but the flame moves to the right place at once. */
    void vileTarget(Mobj actor) {
        if (actor.target == null) return;
        play.monsters.faceTarget(actor);
        Mobj fire = play.mobjs.spawn(actor.target.x, actor.target.x, actor.target.z, MT_FIRE);
        actor.tracer = fire;
        fire.target = actor;
        fire.tracer = actor.target;
        fire(fire);
    }

    /** A_Fire: keeps the flame in front of the victim while the arch-vile sees it. */
    void fire(Mobj fire) {
        Mobj victim = fire.tracer;
        if (victim == null || fire.target == null || !play.sight.check(fire.target, victim)) return;
        play.blocks.unlink(fire);
        fire.x = victim.x + mul(24 * FRACUNIT, doom.tables.cos(victim.angle));
        fire.y = victim.y + mul(24 * FRACUNIT, doom.tables.sin(victim.angle));
        fire.z = victim.z;
        play.blocks.link(fire);
    }

    /** A_StartFire and A_FireCrackle. */
    void fire(Mobj fire, int sound) {
        doom.sound.start(fire, sound);
        fire(fire);
    }

    /** A_VileAttack. */
    void vileAttack(Mobj actor) {
        Mobj victim = actor.target;
        if (victim == null) return;
        play.monsters.faceTarget(actor);
        if (!play.sight.check(actor, victim)) return;
        doom.sound.start(actor, Sfx.sfx_barexp);
        play.harm.damage(victim, actor, actor, 20);
        victim.momz = 1000 * FRACUNIT / victim.info.mass;
        Mobj fire = actor.tracer;
        if (fire == null) return;
        // The blast comes from between the two.
        fire.x = victim.x - mul(24 * FRACUNIT, doom.tables.cos(actor.angle));
        fire.y = victim.y - mul(24 * FRACUNIT, doom.tables.sin(actor.angle));
        play.gunfire.explode(fire, actor, 70);
    }
}
