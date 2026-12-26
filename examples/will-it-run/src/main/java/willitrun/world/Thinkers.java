// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.world;

/** P_AddThinker, P_RemoveThinker and P_RunThinkers. Order is part of demo compatibility. */
public final class Thinkers {
    /** List head; iterate {@code for (t = cap.next; t != cap; t = t.next)}. */
    public final Thinker cap = new Thinker() { @Override public void think() { } };

    public Thinkers() { clear(); }

    public void clear() { cap.prev = cap.next = cap; }

    public void add(Thinker t) {
        cap.prev.next = t;
        t.next = cap;
        t.prev = cap.prev;
        cap.prev = t;
    }

    public void remove(Thinker t) { t.removed = true; }

    public void run() {
        Thinker t = cap.next;
        while (t != cap) {
            if (t.removed) {
                Thinker next = t.next;
                t.next.prev = t.prev;
                t.prev.next = t.next;
                t = next;
            } else {
                t.think();
                t = t.next;
            }
        }
    }
}
