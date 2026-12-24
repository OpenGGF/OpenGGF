// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

import willitrun.api.Actors;
import willitrun.info.MobjInfo;
import willitrun.info.State;

/** mobj_t: everything that has a position. */
public final class Mobj extends Thinker {
    private final Actors actors;
    public int x, y, z, angle;
    /** Where it was a tic ago, for drawing between tics only. The simulation never reads these. */
    public int prevX, prevY, prevZ, prevAngle;
    public Mobj snext, sprev, bnext, bprev;
    /** {@link willitrun.info.Sprites} constant, and frame with {@link willitrun.info.Info#FF_FULLBRIGHT}. */
    public int sprite, frame;
    public SubSector subsector;
    public int floorz, ceilingz, radius, height, momx, momy, momz;
    public int validcount;
    /** {@link willitrun.info.Things} constant. */
    public int type;
    public MobjInfo info;
    public int tics;
    /** Null only for S_NULL. */
    public State state;
    public int flags, health, movedir, movecount;
    public Mobj target, tracer;
    public int reactiontime, threshold, lastlook;
    public Player player;
    public MapThing spawnpoint = new MapThing();

    public Mobj(Actors actors) { this.actors = actors; }

    @Override public void think() { actors.mobjThinker(this); }
}
