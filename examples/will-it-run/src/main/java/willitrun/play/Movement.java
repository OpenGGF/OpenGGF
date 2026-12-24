// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.play;

import static willitrun.core.Fixed.ANG180;
import static willitrun.core.Fixed.FRACUNIT;
import static willitrun.core.Fixed.mul;
import static willitrun.info.Things.*;
import static willitrun.play.BlockMap.ADD_LINES;
import static willitrun.play.BlockMap.BLOCK_SHIFT;
import static willitrun.play.BlockMap.MAXRADIUS;
import static willitrun.world.Defs.*;

import java.util.Arrays;
import willitrun.Doom;
import willitrun.core.Tables;
import willitrun.info.States;
import willitrun.world.GameState;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Sector;

/**
 * The movement half of p_map.c: may a thing stand here, moving, teleporting, sliding along walls, and floors that move
 * under things. The fields are the original's tm* globals. They stay shared on purpose: hitting a thing can wake a
 * monster that moves before the hit is finished, and the rest of the outer check then works on that monster's values.
 */
final class Movement {
    private static final int STEP = 24 * FRACUNIT;

    /** Set by {@link #tryMove}: only the height was wrong, so a flying thing may go up or down to fit. */
    boolean floatOk;
    int floorZ, ceilingZ;
    /** Special lines touched by the last check, crossed or used once the move is decided. */
    Line[] specials = new Line[8];
    int specialCount;

    private final Play play;
    private final Doom doom;
    private final GameState game;
    private final BlockMap blocks;

    private final int[] box = new int[4];
    private Mobj mover;
    private int moverFlags, moverX, moverY, dropoffZ;
    /** The line that lowered the ceiling, so missiles vanish into the sky instead of exploding on it. */
    private Line ceilingLine;

    private Mobj slider;
    private int slideFrac, slideX, slideY;
    private Line slideLine;

    private boolean crush, noFit;

    private final BlockMap.ThingVisitor stomp = this::stompThing;
    private final BlockMap.ThingVisitor checkThing = this::checkThing;
    private final BlockMap.LineVisitor checkLine = this::checkLine;
    private final BlockMap.TraceVisitor slideHit = this::slideHit;
    private final BlockMap.ThingVisitor fit = this::fitThing;

    Movement(Play play) {
        this.play = play;
        doom = play.doom;
        game = doom.game;
        blocks = play.blocks;
    }

    /** The last check was stopped by a wall whose far side is open sky. */
    boolean blockedBySky() {
        return ceilingLine != null && ceilingLine.backsector != null
                && ceilingLine.backsector.ceilingpic == doom.materials.skyFlat();
    }

    private void startCheck(Mobj thing, int x, int y) {
        mover = thing;
        moverFlags = thing.flags;
        moverX = x;
        moverY = y;
        box[BOXTOP] = y + thing.radius;
        box[BOXBOTTOM] = y - thing.radius;
        box[BOXRIGHT] = x + thing.radius;
        box[BOXLEFT] = x - thing.radius;
        Level level = game.level;
        Sector sector = level.subsectorAt(x, y).sector;
        ceilingLine = null;
        // Lines touched later bring these closer together.
        floorZ = dropoffZ = sector.floorheight;
        ceilingZ = sector.ceilingheight;
        level.validcount++;
        specialCount = 0;
    }

    /** Visits the things in the blocks around the box; they are filed by centre, so it reaches a radius further. */
    private boolean aroundBox(BlockMap.ThingVisitor visitor) {
        Level level = game.level;
        int xl = (box[BOXLEFT] - level.blockOriginX - MAXRADIUS) >> BLOCK_SHIFT;
        int xh = (box[BOXRIGHT] - level.blockOriginX + MAXRADIUS) >> BLOCK_SHIFT;
        int yl = (box[BOXBOTTOM] - level.blockOriginY - MAXRADIUS) >> BLOCK_SHIFT;
        int yh = (box[BOXTOP] - level.blockOriginY + MAXRADIUS) >> BLOCK_SHIFT;
        for (int x = xl; x <= xh; x++)
            for (int y = yl; y <= yh; y++)
                if (!blocks.things(x, y, visitor)) return false;
        return true;
    }

    /** P_TeleportMove: kills whatever stands there. */
    boolean teleport(Mobj thing, int x, int y) {
        startCheck(thing, x, y);
        if (!aroundBox(stomp)) return false;
        moveTo(thing, x, y);
        thing.prevX = x;
        thing.prevY = y;
        return true;
    }

    private void moveTo(Mobj thing, int x, int y) {
        blocks.unlink(thing);
        thing.floorz = floorZ;
        thing.ceilingz = ceilingZ;
        thing.x = x;
        thing.y = y;
        blocks.link(thing);
    }

    /** Whether the mover, at the place being checked, would overlap {@code thing}. */
    private boolean overlaps(Mobj thing) {
        int reach = thing.radius + mover.radius;
        return Math.abs(thing.x - moverX) < reach && Math.abs(thing.y - moverY) < reach && thing != mover;
    }

    /** PIT_StompThing. */
    private boolean stompThing(Mobj thing) {
        if ((thing.flags & MF_SHOOTABLE) == 0 || !overlaps(thing)) return true;
        if (mover.player == null && game.map != 30) return false; // monsters only stomp on the last level
        play.harm.damage(thing, mover, mover, 10000);
        return true;
    }

    /** PIT_CheckLine: narrows the gap the mover must fit, or stops it. */
    private boolean checkLine(Line line) {
        if (box[BOXRIGHT] <= line.bbox[BOXLEFT] || box[BOXLEFT] >= line.bbox[BOXRIGHT]
                || box[BOXTOP] <= line.bbox[BOXBOTTOM] || box[BOXBOTTOM] >= line.bbox[BOXTOP]
                || Divline.boxSide(box, line) != -1) return true;
        if (line.backsector == null) return false;
        if ((mover.flags & MF_MISSILE) == 0) {
            if ((line.flags & ML_BLOCKING) != 0) return false;
            if (mover.player == null && (line.flags & ML_BLOCKMONSTERS) != 0) return false;
        }
        blocks.lineOpening(line);
        if (blocks.openTop < ceilingZ) {
            ceilingZ = blocks.openTop;
            ceilingLine = line;
        }
        if (blocks.openBottom > floorZ) floorZ = blocks.openBottom;
        if (blocks.lowFloor < dropoffZ) dropoffZ = blocks.lowFloor;
        if (line.special != 0) {
            // The original overwrote other variables after eight lines. That is not emulated.
            if (specialCount == specials.length) specials = Arrays.copyOf(specials, specialCount * 2);
            specials[specialCount++] = line;
        }
        return true;
    }

    /** PIT_CheckThing: skulls and missiles hit, players pick up, solid things block. */
    private boolean checkThing(Mobj thing) {
        if ((thing.flags & (MF_SOLID | MF_SPECIAL | MF_SHOOTABLE)) == 0 || !overlaps(thing)) return true;

        if ((mover.flags & MF_SKULLFLY) != 0) {
            int damage = (doom.rng.play() % 8 + 1) * mover.info.damage;
            play.harm.damage(thing, mover, mover, damage);
            mover.flags &= ~MF_SKULLFLY;
            mover.momx = mover.momy = mover.momz = 0;
            play.mobjs.setState(mover, mover.info.spawnstate);
            return false;
        }

        if ((mover.flags & MF_MISSILE) != 0) {
            if (mover.z > thing.z + thing.height || mover.z + mover.height < thing.z) return true; // over or under
            Mobj shooter = mover.target;
            if (shooter != null && (shooter.type == thing.type
                    || shooter.type == MT_KNIGHT && thing.type == MT_BRUISER
                    || shooter.type == MT_BRUISER && thing.type == MT_KNIGHT)) {
                if (thing == shooter) return true;
                if (thing.type != MT_PLAYER) return false; // explodes, but does not hurt its own kind
            }
            if ((thing.flags & MF_SHOOTABLE) == 0) return (thing.flags & MF_SOLID) == 0;
            int damage = (doom.rng.play() % 8 + 1) * mover.info.damage;
            play.harm.damage(thing, mover, mover.target, damage);
            return false;
        }

        if ((thing.flags & MF_SPECIAL) != 0) {
            boolean solid = (thing.flags & MF_SOLID) != 0;
            if ((moverFlags & MF_PICKUP) != 0) play.items.touch(thing, mover);
            return !solid;
        }
        return (thing.flags & MF_SOLID) == 0;
    }

    /** P_CheckPosition: does not move the thing, but picks things up and lets missiles hit. */
    boolean checkPosition(Mobj thing, int x, int y) {
        startCheck(thing, x, y);
        if ((moverFlags & MF_NOCLIP) != 0) return true;
        if (!aroundBox(checkThing)) return false;
        Level level = game.level;
        int xl = (box[BOXLEFT] - level.blockOriginX) >> BLOCK_SHIFT;
        int xh = (box[BOXRIGHT] - level.blockOriginX) >> BLOCK_SHIFT;
        int yl = (box[BOXBOTTOM] - level.blockOriginY) >> BLOCK_SHIFT;
        int yh = (box[BOXTOP] - level.blockOriginY) >> BLOCK_SHIFT;
        for (int bx = xl; bx <= xh; bx++)
            for (int by = yl; by <= yh; by++)
                if (!blocks.lines(bx, by, checkLine)) return false;
        return true;
    }

    /** P_TryMove: moves if possible, crossing special lines on the way. */
    boolean tryMove(Mobj thing, int x, int y) {
        floatOk = false;
        if (!checkPosition(thing, x, y)) return false;
        if ((thing.flags & MF_NOCLIP) == 0) {
            if (ceilingZ - floorZ < thing.height) return false;
            floatOk = true;
            if ((thing.flags & MF_TELEPORT) == 0
                    && (ceilingZ - thing.z < thing.height || floorZ - thing.z > STEP)) return false;
            if ((thing.flags & (MF_DROPOFF | MF_FLOAT)) == 0 && floorZ - dropoffZ > STEP) return false;
        }
        int oldX = thing.x, oldY = thing.y;
        moveTo(thing, x, y);
        if ((thing.flags & (MF_TELEPORT | MF_NOCLIP)) == 0) {
            // Crossing a teleporter clears the list, so a second line in the same step is not crossed.
            while (specialCount > 0) {
                Line line = specials[--specialCount];
                int oldSide = Divline.side(oldX, oldY, line);
                if (Divline.side(thing.x, thing.y, line) != oldSide && line.special != 0)
                    doom.specials.cross(line, oldSide, thing);
            }
        }
        return true;
    }

    /** P_SlideMove: the way is blocked, so go up to the wall and then along it. */
    void slide(Mobj mo) {
        slider = mo;
        for (int tries = 1; tries < 3; tries++) {
            // Trace from the three corners that lead.
            int r = mo.radius;
            int leadX = mo.momx > 0 ? mo.x + r : mo.x - r, trailX = mo.momx > 0 ? mo.x - r : mo.x + r;
            int leadY = mo.momy > 0 ? mo.y + r : mo.y - r, trailY = mo.momy > 0 ? mo.y - r : mo.y + r;
            slideFrac = FRACUNIT + 1;
            traceSlide(mo, leadX, leadY);
            traceSlide(mo, trailX, leadY);
            traceSlide(mo, leadX, trailY);
            if (slideFrac == FRACUNIT + 1) break; // the middle hit something

            slideFrac -= 0x800; // stop just short of the wall
            if (slideFrac > 0 && !tryMove(mo, mo.x + mul(mo.momx, slideFrac), mo.y + mul(mo.momy, slideFrac))) break;

            slideFrac = Math.min(FRACUNIT, FRACUNIT - (slideFrac + 0x800));
            if (slideFrac <= 0) return;
            slideX = mul(mo.momx, slideFrac);
            slideY = mul(mo.momy, slideFrac);
            alongWall(slideLine);
            mo.momx = slideX;
            mo.momy = slideY;
            if (tryMove(mo, mo.x + slideX, mo.y + slideY)) return;
        }
        // "Stairstep": one axis at a time.
        if (!tryMove(mo, mo.x, mo.y + mo.momy)) tryMove(mo, mo.x + mo.momx, mo.y);
    }

    private void traceSlide(Mobj mo, int x, int y) {
        blocks.traverse(x, y, x + mo.momx, y + mo.momy, ADD_LINES, slideHit);
    }

    /** PTR_SlideTraverse. */
    private boolean slideHit(BlockMap.Intercept hit) {
        Line line = hit.line;
        if ((line.flags & ML_TWOSIDED) == 0) {
            if (Divline.side(slider.x, slider.y, line) != 0) return true; // the back does not count
        } else {
            blocks.lineOpening(line);
            if (blocks.openRange >= slider.height && blocks.openTop - slider.z >= slider.height
                    && blocks.openBottom - slider.z <= STEP) return true;
        }
        if (hit.frac < slideFrac) {
            slideFrac = hit.frac;
            slideLine = line;
        }
        return false;
    }

    /** P_HitSlideLine: turns the rest of the move along the wall. */
    private void alongWall(Line line) {
        if (line.slopetype == ST_HORIZONTAL) {
            slideY = 0;
            return;
        }
        if (line.slopetype == ST_VERTICAL) {
            slideX = 0;
            return;
        }
        Tables tables = doom.tables;
        int wall = tables.pointToAngle(0, 0, line.dx, line.dy);
        if (Divline.side(slider.x, slider.y, line) == 1) wall += ANG180;
        int off = tables.pointToAngle(0, 0, slideX, slideY) - wall;
        if (Integer.compareUnsigned(off, ANG180) > 0) off += ANG180;
        int length = mul(Tables.approxDistance(slideX, slideY), tables.cos(off));
        slideX = mul(length, tables.cos(wall));
        slideY = mul(length, tables.sin(wall));
    }

    /** P_ChangeSector: true when something no longer fits between the sector's floor and ceiling. */
    boolean changeSector(Sector sector, boolean crunch) {
        noFit = false;
        crush = crunch;
        for (int x = sector.blockbox[BOXLEFT]; x <= sector.blockbox[BOXRIGHT]; x++)
            for (int y = sector.blockbox[BOXBOTTOM]; y <= sector.blockbox[BOXTOP]; y++)
                blocks.things(x, y, fit);
        return noFit;
    }

    /** P_ThingHeightClip: takes the thing along with the floor. False when it does not fit. */
    private boolean clipHeight(Mobj thing) {
        boolean onFloor = thing.z == thing.floorz;
        checkPosition(thing, thing.x, thing.y);
        thing.floorz = floorZ;
        thing.ceilingz = ceilingZ;
        if (onFloor) thing.z = thing.floorz;
        else if (thing.z + thing.height > thing.ceilingz) thing.z = thing.ceilingz - thing.height;
        return thing.ceilingz - thing.floorz >= thing.height;
    }

    /** PIT_ChangeSector. */
    private boolean fitThing(Mobj thing) {
        if (clipHeight(thing)) return true;
        if (thing.health <= 0) { // crunch bodies to giblets
            play.mobjs.setState(thing, States.S_GIBS);
            thing.flags &= ~MF_SOLID;
            thing.height = 0;
            thing.radius = 0;
            return true;
        }
        if ((thing.flags & MF_DROPPED) != 0) {
            play.mobjs.remove(thing);
            return true;
        }
        if ((thing.flags & MF_SHOOTABLE) == 0) return true;
        noFit = true;
        if (crush && (game.leveltime & 3) == 0) {
            play.harm.damage(thing, null, null, 10);
            Mobj blood = play.mobjs.spawn(thing.x, thing.y, thing.z + thing.height / 2, MT_BLOOD);
            blood.momx = doom.rng.playSub() << 12;
            blood.momy = doom.rng.playSub() << 12;
        }
        return true;
    }
}
