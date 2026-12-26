// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import java.util.Arrays;
import willitrun.core.Fixed;
import willitrun.world.Defs;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Node;
import willitrun.world.Sector;
import willitrun.world.Seg;
import willitrun.world.Side;
import willitrun.world.SubSector;

/**
 * r_bsp.c and r_segs.c: walks the map from near to far, draws the walls that nothing nearer hides, and notes which
 * parts of each column they leave to floors, ceilings, sprites and see-through walls.
 */
final class Walls {
    static final int SIL_BOTTOM = 1, SIL_TOP = 2;
    /** A clip list or column list that does not exist. */
    static final int NONE = Integer.MIN_VALUE;
    /** In {@link #clips}: a list whose every entry is -1, the row above the view. */
    static final int NO_ROOM = 0;
    private static final int ANG90 = Fixed.ANG90, ANG180 = Fixed.ANG180;

    /** drawseg_t: a stretch of wall already drawn, kept to clip the sprites behind it. */
    static final class DrawSeg {
        Seg seg;
        int x1, x2, scale1, scale2, scaleStep, silhouette;
        /** Sprites standing at or above {@code bottomHeight}, or topping out below {@code topHeight}, are not clipped. */
        int bottomHeight, topHeight;
        /** Add a column number for a position in {@link #clips}: rows to clip at, and see-through texture columns. */
        int topClip, bottomClip, masked;
    }

    private final View view;
    private final Textures textures;
    private final Planes planes;
    private final Sprites sprites;
    private final int[] cornerChoice = {
        3, 0, 2, 1, 3, 0, 2, 0, 3, 1, 2, 0, 0, 0, 0, 0, 2, 0, 2, 1, 0, 0, 0, 0,
        3, 1, 3, 0, 0, 0, 0, 0, 2, 0, 3, 1, 2, 1, 3, 1, 2, 1, 3, 0};

    DrawSeg[] drawn = new DrawSeg[256];
    int drawnCount;
    /** Column lists of drawn walls. The first four, one view width each, are constant or belong to {@link Sprites}. */
    int[] clips = {};
    private int clipsUsed;
    /** Rows still open in each column: everything from {@code ceilingClip + 1} to {@code floorClip - 1}. */
    private int[] ceilingClip = {}, floorClip = {};
    /** Column ranges that solid walls have filled, in order, with one endless range on each side. */
    private int[] solidFirst = {}, solidLast = {};
    private int solidCount;

    private Level level;
    private Sector front, back;
    private int frontFloor, frontCeiling, backFloor, backCeiling;
    private Planes.Plane floorPlane, ceilingPlane;
    private Seg seg;
    /** Angle to the seg's first corner. */
    private int cornerAngle;

    // The wall between two columns, set up by store() for drawColumns().
    private boolean textured, markFloor, markCeiling;
    private int middleTexture, topTexture, bottomTexture, maskedColumns;
    private int middleRow, topRow, bottomRow, centerAngle, textureOffset, wallDistance, normalAngle;
    private int scale, scaleStep, topFrac, topStep, bottomFrac, bottomStep, highFrac, highStep, lowFrac, lowStep;
    private int[] lights;

    Walls(View view, Textures textures, Planes planes, Sprites sprites) {
        this.view = view;
        this.textures = textures;
        this.planes = planes;
        this.sprites = sprites;
    }

    void resize() {
        int width = view.width;
        ceilingClip = new int[width];
        floorClip = new int[width];
        solidFirst = new int[width / 2 + 4];
        solidLast = new int[width / 2 + 4];
        clips = new int[width * 64];
        Arrays.fill(clips, NO_ROOM, width, -1);
        Arrays.fill(clips, width, 2 * width, view.height);
    }

    /** In {@link #clips}: a list whose every entry is the view's height. */
    int fullHeight() { return view.width; }

    /** R_ClearClipSegs, R_ClearDrawSegs and R_RenderBSPNode. */
    void draw(Level map) {
        level = map;
        drawnCount = 0;
        clipsUsed = 4 * view.width;
        Arrays.fill(floorClip, view.height);
        Arrays.fill(ceilingClip, -1);
        solidFirst[0] = -Integer.MAX_VALUE;
        solidLast[0] = -1;
        solidFirst[1] = view.width;
        solidLast[1] = Integer.MAX_VALUE;
        solidCount = 2;
        node(level.nodes.length == 0 ? Node.SUBSECTOR : level.nodes.length - 1);
    }

    private void node(int number) {
        while ((number & Node.SUBSECTOR) == 0) {
            Node node = level.nodes[number];
            int side = Level.pointOnSide(view.x, view.y, node);
            node(node.children[side]);
            if (!mayShow(node.bbox[side ^ 1])) return;
            number = node.children[side ^ 1];
        }
        room(level.subsectors[number & ~Node.SUBSECTOR]);
    }

    /** R_CheckBBox: false when the box is out of view or behind solid walls. */
    private boolean mayShow(int[] box) {
        int column = view.x <= box[Defs.BOXLEFT] ? 0 : view.x < box[Defs.BOXRIGHT] ? 1 : 2;
        int row = view.y >= box[Defs.BOXTOP] ? 0 : view.y > box[Defs.BOXBOTTOM] ? 1 : 2;
        if (row == 1 && column == 1) return true;
        int at = 4 * (4 * row + column);
        int angle1 = angleTo(box[cornerChoice[at]], box[cornerChoice[at + 1]]) - view.angle;
        int angle2 = angleTo(box[cornerChoice[at + 2]], box[cornerChoice[at + 3]]) - view.angle;
        int span = angle1 - angle2;
        if (Integer.compareUnsigned(span, ANG180) >= 0) return true;
        int clip = view.clipAngle;
        int over = angle1 + clip;
        if (Integer.compareUnsigned(over, 2 * clip) > 0) {
            if (Integer.compareUnsigned(over - 2 * clip, span) >= 0) return false;
            angle1 = clip;
        }
        over = clip - angle2;
        if (Integer.compareUnsigned(over, 2 * clip) > 0) {
            if (Integer.compareUnsigned(over - 2 * clip, span) >= 0) return false;
            angle2 = -clip;
        }
        int x1 = view.angleToX[angle1 + ANG90 >>> 19], x2 = view.angleToX[angle2 + ANG90 >>> 19];
        if (x1 == x2) return false;
        x2--;
        int i = 0;
        while (solidLast[i] < x2) i++;
        return x1 < solidFirst[i] || x2 > solidLast[i];
    }

    private int angleTo(int x, int y) { return view.tables.pointToAngle(view.x, view.y, x, y); }

    /** R_Subsector. */
    private void room(SubSector room) {
        front = room.sector;
        frontFloor = view.floors[front.index];
        frontCeiling = view.ceilings[front.index];
        floorPlane = frontFloor < view.z ? planes.find(frontFloor, front.floorpic, front.lightlevel) : null;
        ceilingPlane = frontCeiling > view.z || front.ceilingpic == view.skyFlat
                ? planes.find(frontCeiling, front.ceilingpic, front.lightlevel) : null;
        sprites.gather(front);
        for (int i = 0; i < room.numlines; i++) line(level.segs[room.firstline + i]);
    }

    /** R_AddLine. */
    private void line(Seg line) {
        seg = line;
        int angle1 = angleTo(line.v1.x, line.v1.y), angle2 = angleTo(line.v2.x, line.v2.y);
        int span = angle1 - angle2;
        if (Integer.compareUnsigned(span, ANG180) >= 0) return; // seen from behind
        cornerAngle = angle1;
        angle1 -= view.angle;
        angle2 -= view.angle;
        int clip = view.clipAngle;
        int over = angle1 + clip;
        if (Integer.compareUnsigned(over, 2 * clip) > 0) {
            if (Integer.compareUnsigned(over - 2 * clip, span) >= 0) return;
            angle1 = clip;
        }
        over = clip - angle2;
        if (Integer.compareUnsigned(over, 2 * clip) > 0) {
            if (Integer.compareUnsigned(over - 2 * clip, span) >= 0) return;
            angle2 = -clip;
        }
        int x1 = view.angleToX[angle1 + ANG90 >>> 19], x2 = view.angleToX[angle2 + ANG90 >>> 19];
        if (x1 == x2) return;
        back = line.backsector;
        if (back != null) {
            backFloor = view.floors[back.index];
            backCeiling = view.ceilings[back.index];
        }
        if (back == null || backCeiling <= frontFloor || backFloor >= frontCeiling) {
            solidRange(x1, x2 - 1);
        } else if (backCeiling != frontCeiling || backFloor != frontFloor || back.ceilingpic != front.ceilingpic
                || back.floorpic != front.floorpic || back.lightlevel != front.lightlevel
                || line.sidedef.midtexture != 0) {
            openRange(x1, x2 - 1);
        }
    }

    /** R_ClipSolidWallSegment: draws what no solid wall covers yet and adds the range to the solid ones. */
    private void solidRange(int first, int last) {
        int start = 0;
        while (solidLast[start] < first - 1) start++;
        if (first < solidFirst[start]) {
            if (last < solidFirst[start] - 1) {
                store(first, last);
                System.arraycopy(solidFirst, start, solidFirst, start + 1, solidCount - start);
                System.arraycopy(solidLast, start, solidLast, start + 1, solidCount - start);
                solidCount++;
                solidFirst[start] = first;
                solidLast[start] = last;
                return;
            }
            store(first, solidFirst[start] - 1);
            solidFirst[start] = first;
        }
        if (last <= solidLast[start]) return;
        int next = start;
        boolean inside = false;
        while (!inside && last >= solidFirst[next + 1] - 1) {
            store(solidLast[next] + 1, solidFirst[next + 1] - 1);
            next++;
            inside = last <= solidLast[next];
        }
        if (!inside) store(solidLast[next] + 1, last);
        solidLast[start] = inside ? solidLast[next] : last;
        // The ranges up to next are now part of start.
        if (next == start) return;
        System.arraycopy(solidFirst, next + 1, solidFirst, start + 1, solidCount - next - 1);
        System.arraycopy(solidLast, next + 1, solidLast, start + 1, solidCount - next - 1);
        solidCount -= next - start;
    }

    /** R_ClipPassWallSegment: the same for a wall with an opening, which hides nothing by itself. */
    private void openRange(int first, int last) {
        int start = 0;
        while (solidLast[start] < first - 1) start++;
        if (first < solidFirst[start]) {
            if (last < solidFirst[start] - 1) {
                store(first, last);
                return;
            }
            store(first, solidFirst[start] - 1);
        }
        if (last <= solidLast[start]) return;
        while (last >= solidFirst[start + 1] - 1) {
            store(solidLast[start] + 1, solidFirst[start + 1] - 1);
            start++;
            if (last <= solidLast[start]) return;
        }
        store(solidLast[start] + 1, last);
    }

    /** R_StoreWallRange: draws the current seg between two columns (inclusive) and records it. */
    private void store(int start, int stop) {
        Side side = seg.sidedef;
        Line line = seg.linedef;
        if ((line.flags & Defs.ML_MAPPED) == 0) line.flags |= Defs.ML_MAPPED; // for the automap
        int columns = stop - start + 1;
        reserve(3 * columns);
        DrawSeg d = nextDrawSeg();

        normalAngle = seg.angle + ANG90;
        int offsetAngle = Math.abs(normalAngle - cornerAngle);
        if (Integer.compareUnsigned(offsetAngle, ANG90) > 0) offsetAngle = ANG90;
        int cornerDistance = view.distanceTo(seg.v1.x, seg.v1.y);
        wallDistance = Fixed.mul(cornerDistance, view.tables.sin(ANG90 - offsetAngle));

        d.seg = seg;
        d.x1 = start;
        d.x2 = stop;
        d.scale1 = d.scale2 = scale = scaleAt(view.angle + view.xToAngle[start]);
        scaleStep = 0;
        if (stop > start) {
            d.scale2 = scaleAt(view.angle + view.xToAngle[stop]);
            scaleStep = (d.scale2 - scale) / (stop - start);
        }
        d.scaleStep = scaleStep;

        int worldTop = frontCeiling - view.z, worldBottom = frontFloor - view.z;
        int worldHigh = 0, worldLow = 0;
        boolean pegBottom = (line.flags & Defs.ML_DONTPEGBOTTOM) != 0;
        int[] translation = textures.textureTranslation();
        boolean masked = false;
        middleTexture = topTexture = bottomTexture = 0;
        d.masked = NONE;
        d.bottomHeight = Integer.MAX_VALUE;
        d.topHeight = Integer.MIN_VALUE;
        if (back == null) {
            middleTexture = translation[side.midtexture];
            markFloor = markCeiling = true;
            middleRow = (pegBottom ? worldBottom + textures.textureHeight(side.midtexture) : worldTop) + side.rowoffset;
            d.silhouette = SIL_BOTTOM | SIL_TOP;
            d.topClip = fullHeight();
            d.bottomClip = NO_ROOM;
        } else {
            boolean closedBelow = backCeiling <= frontFloor, closedAbove = backFloor >= frontCeiling;
            d.topClip = d.bottomClip = NONE;
            d.silhouette = 0;
            if (frontFloor > backFloor) {
                d.silhouette = SIL_BOTTOM;
                d.bottomHeight = frontFloor;
            } else if (backFloor > view.z) {
                d.silhouette = SIL_BOTTOM;
            }
            if (frontCeiling < backCeiling) {
                d.silhouette |= SIL_TOP;
                d.topHeight = frontCeiling;
            } else if (backCeiling < view.z) {
                d.silhouette |= SIL_TOP;
            }
            if (closedBelow) {
                d.bottomClip = NO_ROOM;
                d.bottomHeight = Integer.MAX_VALUE;
                d.silhouette |= SIL_BOTTOM;
            }
            if (closedAbove) {
                d.topClip = fullHeight();
                d.topHeight = Integer.MIN_VALUE;
                d.silhouette |= SIL_TOP;
            }

            worldHigh = backCeiling - view.z;
            worldLow = backFloor - view.z;
            // Outdoor areas may change height without a wall in the sky.
            if (front.ceilingpic == view.skyFlat && back.ceilingpic == view.skyFlat) worldTop = worldHigh;
            boolean closed = closedBelow || closedAbove, dimmer = back.lightlevel != front.lightlevel;
            markFloor = closed || dimmer || worldLow != worldBottom || back.floorpic != front.floorpic;
            markCeiling = closed || dimmer || worldHigh != worldTop || back.ceilingpic != front.ceilingpic;

            if (worldHigh < worldTop) {
                topTexture = translation[side.toptexture];
                topRow = side.rowoffset + ((line.flags & Defs.ML_DONTPEGTOP) != 0 ? worldTop
                        : worldHigh + textures.textureHeight(side.toptexture));
            }
            if (worldLow > worldBottom) {
                bottomTexture = translation[side.bottomtexture];
                bottomRow = side.rowoffset + (pegBottom ? worldTop : worldLow);
            }
            if (side.midtexture != 0) {
                masked = true;
                d.masked = maskedColumns = clipsUsed - start;
                clipsUsed += columns;
            }
        }

        textured = masked || (middleTexture | topTexture | bottomTexture) != 0;
        if (textured) {
            offsetAngle = normalAngle - cornerAngle;
            boolean before = Integer.compareUnsigned(offsetAngle, ANG180) < 0;
            if (Integer.compareUnsigned(offsetAngle, ANG180) > 0) offsetAngle = -offsetAngle;
            if (Integer.compareUnsigned(offsetAngle, ANG90) > 0) offsetAngle = ANG90;
            int along = Fixed.mul(cornerDistance, view.tables.sin(offsetAngle));
            textureOffset = (before ? -along : along) + side.textureoffset + seg.offset;
            centerAngle = ANG90 + view.angle - normalAngle;
            lights = view.fixedLight >= 0 ? view.fixedLights : wallLights(seg, front);
        }

        // A floor above the eye or a ceiling below it cannot be seen.
        if (frontFloor >= view.z) markFloor = false;
        if (frontCeiling <= view.z && front.ceilingpic != view.skyFlat) markCeiling = false;

        // Edges step along in 20.12 fixed point.
        int middle = view.centerY << 16 >> 4;
        worldTop >>= 4;
        worldBottom >>= 4;
        topStep = -Fixed.mul(scaleStep, worldTop);
        topFrac = middle - Fixed.mul(worldTop, scale);
        bottomStep = -Fixed.mul(scaleStep, worldBottom);
        bottomFrac = middle - Fixed.mul(worldBottom, scale);
        if (back != null) {
            worldHigh >>= 4;
            worldLow >>= 4;
            if (worldHigh < worldTop) {
                highFrac = middle - Fixed.mul(worldHigh, scale);
                highStep = -Fixed.mul(scaleStep, worldHigh);
            }
            if (worldLow > worldBottom) {
                lowFrac = middle - Fixed.mul(worldLow, scale);
                lowStep = -Fixed.mul(scaleStep, worldLow);
            }
        }

        if (markCeiling) ceilingPlane = planes.extend(ceilingPlane, start, stop);
        if (markFloor) floorPlane = planes.extend(floorPlane, start, stop);
        drawColumns(start, stop, masked);

        if (((d.silhouette & SIL_TOP) != 0 || masked) && d.topClip == NONE) d.topClip = keep(ceilingClip, start, columns);
        if (((d.silhouette & SIL_BOTTOM) != 0 || masked) && d.bottomClip == NONE)
            d.bottomClip = keep(floorClip, start, columns);
        if (masked && (d.silhouette & SIL_TOP) == 0) {
            d.silhouette |= SIL_TOP;
            d.topHeight = Integer.MIN_VALUE;
        }
        if (masked && (d.silhouette & SIL_BOTTOM) == 0) {
            d.silhouette |= SIL_BOTTOM;
            d.bottomHeight = Integer.MAX_VALUE;
        }
    }

    private DrawSeg nextDrawSeg() {
        if (drawnCount == drawn.length) drawn = Arrays.copyOf(drawn, 2 * drawnCount);
        DrawSeg d = drawn[drawnCount];
        if (d == null) d = drawn[drawnCount] = new DrawSeg();
        drawnCount++;
        return d;
    }

    private void reserve(int entries) {
        if (clipsUsed + entries > clips.length) clips = Arrays.copyOf(clips, 2 * clips.length + entries);
    }

    private int keep(int[] rows, int start, int columns) {
        System.arraycopy(rows, start, clips, clipsUsed, columns);
        clipsUsed += columns;
        return clipsUsed - columns - start;
    }

    /** Walls along one map axis are a little darker and along the other a little lighter, so corners stand out. */
    private int[] wallLights(Seg wall, Sector room) {
        int level = (room.lightlevel >> 4) + view.extraLight;
        if (wall.v1.y == wall.v2.y) level--;
        else if (wall.v1.x == wall.v2.x) level++;
        return view.scaleLight[Math.max(0, Math.min(level, View.LIGHTS - 1))];
    }

    /** R_ScaleFromGlobalAngle: pixels per map unit where the current wall crosses a direction. */
    private int scaleAt(int angle) {
        int num = Fixed.mul(view.focal << 16, view.tables.sin(ANG90 + angle - normalAngle));
        int den = Fixed.mul(wallDistance, view.tables.sin(ANG90 + angle - view.angle));
        if (den <= num >> 16) return 64 << 16;
        return Math.max(256, Math.min(Fixed.div(num, den), 64 << 16));
    }

    /** R_RenderSegLoop: the wall column by column, narrowing the open rows as it goes. */
    private void drawColumns(int start, int stop, boolean masked) {
        int[] ceilingClip = this.ceilingClip, floorClip = this.floorClip;
        Canvas canvas = view.canvas;
        byte[] middlePixels = middleTexture != 0 ? textures.walls(middleTexture) : null;
        byte[] topPixels = topTexture != 0 ? textures.walls(topTexture) : null;
        byte[] bottomPixels = bottomTexture != 0 ? textures.walls(bottomTexture) : null;
        int middleMask = textures.widthMask(middleTexture), topMask = textures.widthMask(topTexture);
        int bottomMask = textures.widthMask(bottomTexture);
        for (int x = start; x <= stop; x++) {
            int open = ceilingClip[x] + 1, end = floorClip[x];
            int top = Math.max(topFrac + 4095 >> 12, open);
            if (markCeiling) {
                int last = Math.min(top, end) - 1;
                if (open <= last) ceilingPlane.mark(x, open, last);
            }
            int bottom = Math.min(bottomFrac >> 12, end - 1);
            if (markFloor) {
                int first = Math.max(bottom + 1, open);
                if (first < end) floorPlane.mark(x, first, end - 1);
            }

            int column = 0, light = 0, step = 0;
            if (textured) {
                // The original read past the table when rounding took the angle over half a turn.
                int angle = centerAngle + view.xToAngle[x] >>> 19 & Fixed.FINEMASK >> 1;
                column = textureOffset - Fixed.mul(view.tables.finetangent[angle], wallDistance) >> 16;
                light = lights[Math.min(scale >>> 12, View.SCALE_LIGHTS - 1)];
                step = Integer.divideUnsigned(-1, scale);
            }
            if (middlePixels != null) {
                canvas.column(x, top, bottom, middlePixels, (column & middleMask) << Textures.COLUMN_SHIFT, middleRow, step, light);
                ceilingClip[x] = view.height;
                floorClip[x] = -1;
            } else {
                if (topPixels != null) {
                    int last = Math.min(highFrac >> 12, end - 1);
                    highFrac += highStep;
                    if (last >= top) {
                        canvas.column(x, top, last, topPixels, (column & topMask) << Textures.COLUMN_SHIFT, topRow, step, light);
                        ceilingClip[x] = last;
                    } else {
                        ceilingClip[x] = top - 1;
                    }
                } else if (markCeiling) {
                    ceilingClip[x] = top - 1;
                }
                if (bottomPixels != null) {
                    int first = Math.max(lowFrac + 4095 >> 12, ceilingClip[x] + 1);
                    lowFrac += lowStep;
                    if (first <= bottom) {
                        canvas.column(x, first, bottom, bottomPixels, (column & bottomMask) << Textures.COLUMN_SHIFT, bottomRow,
                                step, light);
                        floorClip[x] = first;
                    } else {
                        floorClip[x] = bottom + 1;
                    }
                } else if (markFloor) {
                    floorClip[x] = bottom + 1;
                }
                if (masked) clips[maskedColumns + x] = (short) column;
            }
            scale += scaleStep;
            topFrac += topStep;
            bottomFrac += bottomStep;
        }
    }

    /** R_RenderMaskedSegRange: a see-through wall texture, drawn with the sprites. Each column is drawn once. */
    void drawMasked(DrawSeg d, int x1, int x2) {
        Seg wall = d.seg;
        Sector near = wall.frontsector, far = wall.backsector;
        int texture = textures.textureTranslation()[wall.sidedef.midtexture];
        int mask = textures.widthMask(texture);
        int[] lights = view.fixedLight >= 0 ? view.fixedLights : wallLights(wall, near);
        int row = (wall.linedef.flags & Defs.ML_DONTPEGBOTTOM) != 0
                ? Math.max(view.floors[near.index], view.floors[far.index]) + textures.textureHeight(texture)
                : Math.min(view.ceilings[near.index], view.ceilings[far.index]);
        row += wall.sidedef.rowoffset - view.z;
        int scale = d.scale1 + (x1 - d.x1) * d.scaleStep;
        for (int x = x1; x <= x2; x++, scale += d.scaleStep) {
            int column = clips[d.masked + x];
            if (column == Short.MAX_VALUE) continue;
            clips[d.masked + x] = Short.MAX_VALUE;
            int light = lights[Math.min(scale >>> 12, View.SCALE_LIGHTS - 1)];
            int screenTop = (view.centerY << 16) - Fixed.mul(row, scale);
            column &= mask;
            sprites.posts(x, textures.posts(texture, column), textures.postsAt(texture, column), row,
                    Integer.divideUnsigned(-1, scale), scale, screenTop, light, d.topClip, d.bottomClip, 0);
        }
    }

    /** R_PointOnSegSide: true when the point is behind the wall. */
    static boolean behind(int x, int y, Seg wall) {
        int lineX = wall.v1.x, lineY = wall.v1.y;
        int lineDx = wall.v2.x - lineX, lineDy = wall.v2.y - lineY;
        if (lineDx == 0) return x <= lineX ? lineDy > 0 : lineDy < 0;
        if (lineDy == 0) return y <= lineY ? lineDx < 0 : lineDx > 0;
        int dx = x - lineX, dy = y - lineY;
        if ((lineDy ^ lineDx ^ dx ^ dy) < 0) return (lineDy ^ dx) < 0;
        return Fixed.mul(dy, lineDx >> 16) >= Fixed.mul(lineDy >> 16, dx);
    }
}
