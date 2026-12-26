// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.core.Fixed.div;
import static willitrun.core.Fixed.mul;
import static willitrun.info.Things.*;
import static willitrun.play.BlockMap.ADD_LINES;
import static willitrun.play.BlockMap.ADD_THINGS;
import static willitrun.world.Defs.*;

import willitrun.Doom;
import willitrun.core.Tables;
import willitrun.info.Sfx;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;

/** The attacking half of p_map.c: aiming, bullets and fists, the use key and explosions. */
final class Gunfire {
    static final int MELEERANGE = 64 * FRACUNIT, MISSILERANGE = 32 * 64 * FRACUNIT;
    private static final int USERANGE = 64, AIMRANGE = 16 * 64 * FRACUNIT;

    /** Who the last {@link #aim} found, or null. */
    Mobj lineTarget;
    /** Reach of the last attack. */
    int attackRange;
    /** Where {@link #autoAim} found its target. */
    int autoAngle;

    private final Play play;
    private final Doom doom;
    private final BlockMap blocks;

    private Mobj shooter, user, bomb, bomber;
    private int shootZ, shotDamage, slope, topSlope, bottomSlope, bombDamage;

    private final BlockMap.TraceVisitor aimAt = this::aimAt;
    private final BlockMap.TraceVisitor shootAt = this::shootAt;
    private final BlockMap.TraceVisitor useAt = this::useAt;
    private final BlockMap.ThingVisitor blast = this::blastThing;

    Gunfire(Play play) {
        this.play = play;
        doom = play.doom;
        blocks = play.blocks;
    }

    /** P_AimLineAttack: finds {@link #lineTarget} and returns the slope to hit it with, or 0. */
    int aim(Mobj from, int angle, int distance) {
        from = play.orNobody(from);
        shooter = from;
        shootZ = from.z + (from.height >> 1) + 8 * FRACUNIT;
        topSlope = 100 * FRACUNIT / 160; // no further up or down than the view shows
        bottomSlope = -100 * FRACUNIT / 160;
        attackRange = distance;
        lineTarget = null;
        trace(from, angle, distance, aimAt);
        return lineTarget != null ? slope : 0;
    }

    /** P_BulletSlope: aims straight ahead, then a little to the left and to the right. */
    int autoAim(Mobj from) {
        autoAngle = from.angle;
        int found = aim(from, autoAngle, AIMRANGE);
        if (lineTarget == null) found = aim(from, autoAngle += 1 << 26, AIMRANGE);
        if (lineTarget == null) found = aim(from, autoAngle -= 2 << 26, AIMRANGE);
        return found;
    }

    /** P_LineAttack. */
    void shoot(Mobj from, int angle, int distance, int slope, int damage) {
        shooter = from;
        shotDamage = damage;
        shootZ = from.z + (from.height >> 1) + 8 * FRACUNIT;
        attackRange = distance;
        this.slope = slope;
        trace(from, angle, distance, shootAt);
    }

    private void trace(Mobj from, int angle, int distance, BlockMap.TraceVisitor visitor) {
        Tables tables = doom.tables;
        blocks.traverse(from.x, from.y, from.x + (distance >> 16) * tables.cos(angle),
                from.y + (distance >> 16) * tables.sin(angle), ADD_LINES | ADD_THINGS, visitor);
    }

    /** PTR_AimTraverse. */
    private boolean aimAt(BlockMap.Intercept hit) {
        int dist = mul(attackRange, hit.frac);
        Line line = hit.line;
        if (line != null) {
            if ((line.flags & ML_TWOSIDED) == 0) return false;
            blocks.lineOpening(line);
            if (blocks.openBottom >= blocks.openTop) return false;
            Sector front = line.frontsector, back = line.backsector;
            if (back == null || front.floorheight != back.floorheight)
                bottomSlope = Math.max(bottomSlope, div(blocks.openBottom - shootZ, dist));
            if (back == null || front.ceilingheight != back.ceilingheight)
                topSlope = Math.min(topSlope, div(blocks.openTop - shootZ, dist));
            return topSlope > bottomSlope;
        }
        Mobj thing = hit.thing;
        if (thing == shooter || (thing.flags & MF_SHOOTABLE) == 0) return true;
        int top = div(thing.z + thing.height - shootZ, dist);
        if (top < bottomSlope) return true;
        int bottom = div(thing.z - shootZ, dist);
        if (bottom > topSlope) return true;
        slope = (Math.min(top, topSlope) + Math.max(bottom, bottomSlope)) / 2;
        lineTarget = thing;
        return false;
    }

    /** PTR_ShootTraverse. */
    private boolean shootAt(BlockMap.Intercept hit) {
        Line line = hit.line;
        if (line != null) {
            if (line.special != 0) doom.specials.shoot(shooter, line);
            if (!stops(line, hit.frac)) return true;
            int frac = hit.frac - div(4 * FRACUNIT, attackRange); // a bit closer
            int z = heightAt(frac);
            int sky = doom.materials.skyFlat();
            if (line.frontsector.ceilingpic == sky && (z > line.frontsector.ceilingheight
                    || line.backsector != null && line.backsector.ceilingpic == sky)) return false; // into the sky
            play.mobjs.spawnPuff(traceX(frac), traceY(frac), z);
            return false;
        }
        Mobj thing = hit.thing;
        if (thing == shooter || (thing.flags & MF_SHOOTABLE) == 0) return true;
        int dist = mul(attackRange, hit.frac);
        if (div(thing.z + thing.height - shootZ, dist) < slope || div(thing.z - shootZ, dist) > slope) return true;
        int frac = hit.frac - div(10 * FRACUNIT, attackRange);
        if ((thing.flags & MF_NOBLOOD) != 0) play.mobjs.spawnPuff(traceX(frac), traceY(frac), heightAt(frac));
        else play.mobjs.spawnBlood(traceX(frac), traceY(frac), heightAt(frac), shotDamage);
        if (shotDamage != 0) play.harm.damage(thing, shooter, shooter, shotDamage);
        return false;
    }

    /** Whether the shot hits the wall above or below a line's opening. */
    private boolean stops(Line line, int frac) {
        if ((line.flags & ML_TWOSIDED) == 0) return true;
        blocks.lineOpening(line);
        int dist = mul(attackRange, frac);
        Sector front = line.frontsector, back = line.backsector;
        return (back == null || front.floorheight != back.floorheight) && div(blocks.openBottom - shootZ, dist) > slope
                || (back == null || front.ceilingheight != back.ceilingheight)
                && div(blocks.openTop - shootZ, dist) < slope;
    }

    private int traceX(int frac) { return blocks.trace.x + mul(blocks.trace.dx, frac); }
    private int traceY(int frac) { return blocks.trace.y + mul(blocks.trace.dy, frac); }
    private int heightAt(int frac) { return shootZ + mul(slope, mul(frac, attackRange)); }

    /** P_UseLines: works the first special line in front of the player. */
    void use(Player player) {
        user = player.mo;
        Tables tables = doom.tables;
        blocks.traverse(user.x, user.y, user.x + USERANGE * tables.cos(user.angle),
                user.y + USERANGE * tables.sin(user.angle), ADD_LINES, useAt);
    }

    /** PTR_UseTraverse. */
    private boolean useAt(BlockMap.Intercept hit) {
        Line line = hit.line;
        if (line.special == 0) {
            blocks.lineOpening(line);
            if (blocks.openRange > 0) return true;
            doom.sound.start(user, Sfx.sfx_noway);
            return false;
        }
        doom.specials.use(user, line, Divline.side(user.x, user.y, line));
        return false;
    }

    /** P_RadiusAttack. The original also meant to search MAXRADIUS further, but that term overflows to nothing. */
    void explode(Mobj spot, Mobj source, int damage) {
        int dist = damage << 16;
        int yl = blocks.blockY(spot.y - dist), yh = blocks.blockY(spot.y + dist);
        int xl = blocks.blockX(spot.x - dist), xh = blocks.blockX(spot.x + dist);
        bomb = spot;
        bomber = source;
        bombDamage = damage;
        for (int y = yl; y <= yh; y++)
            for (int x = xl; x <= xh; x++) blocks.things(x, y, blast);
    }

    /** PIT_RadiusAttack. */
    private boolean blastThing(Mobj thing) {
        if ((thing.flags & MF_SHOOTABLE) == 0 || thing.type == MT_CYBORG || thing.type == MT_SPIDER) return true;
        int dist = Math.max(Math.abs(thing.x - bomb.x), Math.abs(thing.y - bomb.y));
        dist = Math.max(0, (dist - thing.radius) >> 16);
        if (dist < bombDamage && play.sight.check(thing, bomb))
            play.harm.damage(thing, bomb, bomber, bombDamage - dist);
        return true;
    }
}
