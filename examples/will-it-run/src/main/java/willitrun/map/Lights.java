// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import willitrun.Doom;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Sector;

/** p_lights.c. */
final class Lights {
    static final int FAST_DARK = 15, SLOW_DARK = 35;
    private static final int STROBE_BRIGHT = 5, GLOW_SPEED = 8;

    private final Doom doom;
    private final Planes planes;

    Lights(Doom doom, Planes planes) {
        this.doom = doom;
        this.planes = planes;
    }

    /** T_FireFlicker. */
    final class FireFlicker extends SectorThinker {
        int count, maxlight, minlight;

        FireFlicker(Sector sector) { super(sector); }

        @Override public int kind() { return FIRE_FLICKER; }
        @Override public int[] state() { return new int[] {count, maxlight, minlight}; }
        @Override public void restore(int[] s) { count = s[0]; maxlight = s[1]; minlight = s[2]; }

        @Override public void think() {
            if (--count != 0) return;
            int amount = (doom.rng.play() & 3) * 16;
            sector.lightlevel = sector.lightlevel - amount < minlight ? minlight : maxlight - amount;
            count = 4;
        }
    }

    /** T_LightFlash. */
    final class LightFlash extends SectorThinker {
        private static final int BRIGHT_MASK = 64, DARK_MASK = 7;
        int count, maxlight, minlight;

        LightFlash(Sector sector) { super(sector); }

        @Override public int kind() { return LIGHT_FLASH; }
        @Override public int[] state() { return new int[] {count, maxlight, minlight}; }
        @Override public void restore(int[] s) { count = s[0]; maxlight = s[1]; minlight = s[2]; }

        @Override public void think() {
            if (--count != 0) return;
            boolean bright = sector.lightlevel == maxlight;
            sector.lightlevel = bright ? minlight : maxlight;
            count = (doom.rng.play() & (bright ? DARK_MASK : BRIGHT_MASK)) + 1;
        }
    }

    /** T_StrobeFlash. */
    final class Strobe extends SectorThinker {
        int count, maxlight, minlight, darktime;

        Strobe(Sector sector) { super(sector); }

        @Override public int kind() { return STROBE; }
        @Override public int[] state() { return new int[] {count, maxlight, minlight, darktime}; }
        @Override public void restore(int[] s) { count = s[0]; maxlight = s[1]; minlight = s[2]; darktime = s[3]; }

        @Override public void think() {
            if (--count != 0) return;
            boolean dark = sector.lightlevel == minlight;
            sector.lightlevel = dark ? maxlight : minlight;
            count = dark ? STROBE_BRIGHT : darktime;
        }
    }

    /** T_Glow. */
    final class Glow extends SectorThinker {
        int maxlight, minlight, direction;

        Glow(Sector sector) { super(sector); }

        @Override public int kind() { return GLOW; }
        @Override public int[] state() { return new int[] {maxlight, minlight, direction}; }
        @Override public void restore(int[] s) { maxlight = s[0]; minlight = s[1]; direction = s[2]; }

        @Override public void think() {
            int next = sector.lightlevel + direction * GLOW_SPEED;
            // The step that would reach the limit is taken back, so the light stops short of it.
            if (direction < 0 ? next <= minlight : next >= maxlight) direction = -direction;
            else sector.lightlevel = next;
        }
    }

    void fireFlicker(Sector s) {
        FireFlicker f = new FireFlicker(s);
        doom.game.level.thinkers.add(f);
        s.special = 0;
        f.maxlight = s.lightlevel;
        f.minlight = Planes.darkestNeighbour(s) + 16;
        f.count = 4;
    }

    void lightFlash(Sector s) {
        LightFlash f = new LightFlash(s);
        doom.game.level.thinkers.add(f);
        s.special = 0;
        f.maxlight = s.lightlevel;
        f.minlight = Planes.darkestNeighbour(s);
        f.count = (doom.rng.play() & LightFlash.BRIGHT_MASK) + 1;
    }

    void strobe(Sector s, int darktime, boolean inSync) {
        Strobe f = new Strobe(s);
        doom.game.level.thinkers.add(f);
        f.darktime = darktime;
        f.maxlight = s.lightlevel;
        f.minlight = Planes.darkestNeighbour(s);
        if (f.minlight == f.maxlight) f.minlight = 0;
        s.special = 0;
        f.count = inSync ? 1 : (doom.rng.play() & 7) + 1;
    }

    void glow(Sector s) {
        Glow g = new Glow(s);
        doom.game.level.thinkers.add(g);
        g.minlight = Planes.darkestNeighbour(s);
        g.maxlight = s.lightlevel;
        g.direction = -1;
        s.special = 0;
    }

    /** EV_StartLightStrobing. */
    void startStrobes(int tag) {
        for (int i = -1; (i = planes.nextTagged(tag, i)) >= 0; ) {
            Sector s = doom.game.level.sectors[i];
            if (s.specialdata == null) strobe(s, SLOW_DARK, false);
        }
    }

    /** EV_TurnTagLightsOff. */
    void turnOff(int tag) {
        for (Sector s : doom.game.level.sectors) if (s.tag == tag) s.lightlevel = Planes.darkestNeighbour(s);
    }

    /** EV_LightTurnOn. 0 means the brightest neighbour; what the first sector finds is kept for the rest. */
    void turnOn(int tag, int light) {
        Level level = doom.game.level;
        for (Sector s : level.sectors) {
            if (s.tag != tag) continue;
            if (light == 0) {
                for (Line l : s.lines) {
                    Sector other = Planes.across(l, s);
                    if (other != null && other.lightlevel > light) light = other.lightlevel;
                }
            }
            s.lightlevel = light;
        }
    }
}
