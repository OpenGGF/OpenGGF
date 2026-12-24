// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.game;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import willitrun.Doom;
import willitrun.map.MapSpecials;
import willitrun.map.SectorThinker;
import willitrun.world.GameState;
import willitrun.world.Level;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.PspDef;
import willitrun.world.Sector;
import willitrun.world.Side;
import willitrun.world.SubSector;
import willitrun.world.Thinker;

/**
 * Saved games: everything the simulation reads, so that a loaded game goes on exactly as the saved one would have.
 * The original's format forgets who is chasing whom, the random number position, stopped fire lights and more. Each
 * WAD has its own six slots.
 */
final class SaveGame {
    private static final int MAGIC = 0x57495253, VERSION = 1, SLOTS = 6;
    /** Thinker kinds in the file: a thing, or a {@link SectorThinker} kind plus one. */
    private static final int THING = 0;

    /** A file that has been checked and is ready to restore. */
    static final class Contents {
        String description;
        int skill, episode, map;
        private DataInputStream in;
    }

    private final Doom doom;
    private final MapSpecials specials;
    private final int wadId;
    /** Slot names once they have been read; the menu asks for them every time it draws. */
    private String[] descriptions;

    SaveGame(Doom doom, MapSpecials specials, int wadId) {
        this.doom = doom;
        this.specials = specials;
        this.wadId = wadId;
    }

    private String name(int slot) { return "save-" + Integer.toHexString(wadId) + "-" + slot + ".dsg"; }

    String[] descriptions() {
        if (descriptions == null) {
            descriptions = new String[SLOTS];
            for (int i = 0; i < SLOTS; i++) {
                Contents save = read(i);
                if (save != null) descriptions[i] = save.description;
            }
        }
        return descriptions.clone();
    }

    /** Null when the slot is empty, damaged, or from another WAD or version. */
    Contents read(int slot) {
        byte[] file = doom.saves.read(name(slot));
        if (file == null || file.length < 8) return null;
        CRC32 sum = new CRC32();
        sum.update(file, 0, file.length - 4);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(file));
        try {
            int stored = new DataInputStream(new ByteArrayInputStream(file, file.length - 4, 4)).readInt();
            if (stored != (int) sum.getValue() || in.readInt() != MAGIC || in.readInt() != VERSION
                    || in.readInt() != wadId) return null;
            Contents save = new Contents();
            save.description = in.readUTF();
            save.skill = in.readInt();
            save.episode = in.readInt();
            save.map = in.readInt();
            save.in = in;
            return save;
        } catch (IOException e) {
            return null;
        }
    }

    boolean write(int slot, String description) {
        byte[] file = file(description);
        if (!doom.saves.write(name(slot), file)) return false;
        descriptions()[slot] = description;
        descriptions[slot] = description;
        return true;
    }

    /** The running level as a file. */
    byte[] file(String description) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1 << 16);
        DataOutputStream out = new DataOutputStream(bytes);
        try {
            ints(out, MAGIC, VERSION, wadId);
            out.writeUTF(description);
            GameState g = doom.game;
            ints(out, g.skill, g.episode, g.map);
            // The clock matters: smoke behind a revenant's missile follows gametic.
            ints(out, g.gametic, g.leveltime, g.gametic - g.levelstarttic, g.totalKills, g.totalItems, g.totalSecret,
                    doom.rng.playIndex, doom.actors.saveState());
            Map<Thinker, Integer> ids = new IdentityHashMap<>();
            writeThinkers(out, ids);
            writeWorld(out, ids);
            writePlayer(out, ids);
            specials.save(out, ids);
            CRC32 sum = new CRC32();
            sum.update(bytes.toByteArray());
            out.writeInt((int) sum.getValue());
        } catch (IOException e) {
            throw new UncheckedIOException(e); // memory does not fail
        }
        return bytes.toByteArray();
    }

    /** Into the level that was just loaded for {@code save}. */
    void restore(Contents save) {
        DataInputStream in = save.in;
        GameState g = doom.game;
        try {
            g.gametic = in.readInt();
            g.leveltime = in.readInt();
            g.levelstarttic = g.gametic - in.readInt();
            g.totalKills = in.readInt();
            g.totalItems = in.readInt();
            g.totalSecret = in.readInt();
            doom.rng.playIndex = in.readInt();
            int actors = in.readInt();
            Thinker[] all = readThinkers(in);
            readWorld(in, all);
            readPlayer(in, all);
            specials.load(in, all);
            doom.actors.restoreState(actors);
        } catch (IOException e) {
            throw new UncheckedIOException(e); // the checksum was right
        }
    }

    private static void ints(DataOutputStream out, int... values) throws IOException {
        for (int v : values) out.writeInt(v);
    }

    private static void fill(DataInputStream in, int[] values) throws IOException {
        for (int i = 0; i < values.length; i++) values[i] = in.readInt();
    }

    private static int id(Map<Thinker, Integer> ids, Thinker t) { return t == null ? -1 : ids.getOrDefault(t, -1); }
    private static Thinker thinker(Thinker[] all, int id) { return id < 0 ? null : all[id]; }
    private static Mobj thing(Thinker[] all, int id) { return (Mobj) thinker(all, id); }

    // Thinkers, in the order they run. Things that are gone but still somebody's target follow.

    private void writeThinkers(DataOutputStream out, Map<Thinker, Integer> ids) throws IOException {
        Level level = doom.game.level;
        List<Thinker> all = new ArrayList<>();
        for (Thinker t = level.thinkers.cap.next; t != level.thinkers.cap; t = t.next) if (!t.removed) add(all, ids, t);
        int running = all.size();
        for (Sector s : level.sectors) add(all, ids, s.soundtarget);
        add(all, ids, doom.game.console().mo);
        add(all, ids, doom.game.console().attacker);
        for (int i = 0; i < all.size(); i++) {
            if (!(all.get(i) instanceof Mobj m)) continue;
            add(all, ids, m.target);
            add(all, ids, m.tracer);
        }
        ints(out, all.size(), running);
        for (Thinker t : all) {
            if (t instanceof SectorThinker s) ints(out, s.kind() + 1, s.sector().index);
            else out.writeInt(THING);
        }
        Map<SubSector, Integer> subsectors = new IdentityHashMap<>();
        for (SubSector s : level.subsectors) subsectors.put(s, subsectors.size());
        for (Thinker t : all) {
            if (t instanceof Mobj m) writeThing(out, ids, m, subsectors.get(m.subsector));
            else ints(out, ((SectorThinker) t).state());
        }
    }

    private static void add(List<Thinker> all, Map<Thinker, Integer> ids, Thinker t) {
        if (t != null && ids.putIfAbsent(t, all.size()) == null) all.add(t);
    }

    private Thinker[] readThinkers(DataInputStream in) throws IOException {
        Level level = doom.game.level;
        Thinker[] all = new Thinker[in.readInt()];
        int running = in.readInt();
        level.thinkers.clear();
        for (int i = 0; i < all.length; i++) {
            int kind = in.readInt();
            all[i] = kind == THING ? new Mobj(doom.actors) : specials.create(kind - 1, level.sectors[in.readInt()]);
            if (i < running) level.thinkers.add(all[i]);
            else all[i].removed = true;
        }
        for (Thinker t : all) {
            if (t instanceof Mobj m) {
                readThing(in, all, m);
            } else {
                int[] state = ((SectorThinker) t).state();
                fill(in, state);
                ((SectorThinker) t).restore(state);
            }
        }
        return all;
    }

    private static void writeThing(DataOutputStream out, Map<Thinker, Integer> ids, Mobj m, int subsector)
            throws IOException {
        ints(out, m.type, m.x, m.y, m.z, m.angle, m.sprite, m.frame, subsector, m.floorz, m.ceilingz, m.radius, m.height,
                m.momx, m.momy, m.momz, m.tics, m.state == null ? -1 : m.state.index, m.flags, m.health, m.movedir,
                m.movecount, m.reactiontime, m.threshold, m.lastlook, m.player == null ? -1 : m.player.index,
                m.spawnpoint.x, m.spawnpoint.y, m.spawnpoint.angle, m.spawnpoint.type, m.spawnpoint.options,
                id(ids, m.target), id(ids, m.tracer));
        // Who comes first in a sector or a block decides who is hit first.
        if (!m.removed) ints(out, id(ids, m.snext), id(ids, m.sprev), id(ids, m.bnext), id(ids, m.bprev));
    }

    private void readThing(DataInputStream in, Thinker[] all, Mobj m) throws IOException {
        m.type = in.readInt();
        m.info = doom.info.things[m.type];
        m.x = in.readInt();
        m.y = in.readInt();
        m.z = in.readInt();
        m.angle = in.readInt();
        m.sprite = in.readInt();
        m.frame = in.readInt();
        m.subsector = doom.game.level.subsectors[in.readInt()];
        m.floorz = in.readInt();
        m.ceilingz = in.readInt();
        m.radius = in.readInt();
        m.height = in.readInt();
        m.momx = in.readInt();
        m.momy = in.readInt();
        m.momz = in.readInt();
        m.tics = in.readInt();
        int state = in.readInt();
        m.state = state < 0 ? null : doom.info.states[state];
        m.flags = in.readInt();
        m.health = in.readInt();
        m.movedir = in.readInt();
        m.movecount = in.readInt();
        m.reactiontime = in.readInt();
        m.threshold = in.readInt();
        m.lastlook = in.readInt();
        int player = in.readInt();
        m.player = player < 0 ? null : doom.game.players[player];
        m.spawnpoint.x = in.readInt();
        m.spawnpoint.y = in.readInt();
        m.spawnpoint.angle = in.readInt();
        m.spawnpoint.type = in.readInt();
        m.spawnpoint.options = in.readInt();
        m.target = thing(all, in.readInt());
        m.tracer = thing(all, in.readInt());
        if (m.removed) return;
        m.snext = thing(all, in.readInt());
        m.sprev = thing(all, in.readInt());
        m.bnext = thing(all, in.readInt());
        m.bprev = thing(all, in.readInt());
    }

    // Sectors, lines and walls

    private void writeWorld(DataOutputStream out, Map<Thinker, Integer> ids) throws IOException {
        Level level = doom.game.level;
        for (Sector s : level.sectors)
            ints(out, s.floorheight, s.ceilingheight, s.floorpic, s.ceilingpic, s.lightlevel, s.special, s.tag,
                    s.soundtraversed, id(ids, s.soundtarget), id(ids, s.thinglist), id(ids, s.specialdata));
        for (Line l : level.lines) ints(out, l.flags, l.special, l.tag);
        for (Side s : level.sides) ints(out, s.textureoffset, s.rowoffset, s.toptexture, s.bottomtexture, s.midtexture);
        for (Mobj first : level.blocklinks) out.writeInt(id(ids, first));
    }

    private void readWorld(DataInputStream in, Thinker[] all) throws IOException {
        Level level = doom.game.level;
        for (Sector s : level.sectors) {
            s.floorheight = in.readInt();
            s.ceilingheight = in.readInt();
            s.floorpic = in.readInt();
            s.ceilingpic = in.readInt();
            s.lightlevel = in.readInt();
            s.special = in.readInt();
            s.tag = in.readInt();
            s.soundtraversed = in.readInt();
            s.soundtarget = thing(all, in.readInt());
            s.thinglist = thing(all, in.readInt());
            s.specialdata = thinker(all, in.readInt());
        }
        for (Line l : level.lines) {
            l.flags = in.readInt();
            l.special = in.readInt();
            l.tag = in.readInt();
        }
        for (Side s : level.sides) {
            s.textureoffset = in.readInt();
            s.rowoffset = in.readInt();
            s.toptexture = in.readInt();
            s.bottomtexture = in.readInt();
            s.midtexture = in.readInt();
        }
        for (int i = 0; i < level.blocklinks.length; i++) level.blocklinks[i] = thing(all, in.readInt());
    }

    // The player

    private void writePlayer(DataOutputStream out, Map<Thinker, Integer> ids) throws IOException {
        Player p = doom.game.console();
        ints(out, id(ids, p.mo), id(ids, p.attacker), p.playerstate, p.viewz, p.viewheight, p.deltaviewheight, p.bob,
                p.health, p.armorpoints, p.armortype, p.readyweapon, p.pendingweapon, p.cheats, p.refire, p.killcount,
                p.itemcount, p.secretcount, p.damagecount, p.bonuscount, p.extralight, p.fixedcolormap, p.colormap);
        for (boolean b : new boolean[] {p.backpack, p.attackdown, p.usedown, p.didsecret}) out.writeBoolean(b);
        ints(out, p.powers);
        ints(out, p.ammo);
        ints(out, p.maxammo);
        for (boolean b : p.cards) out.writeBoolean(b);
        for (boolean b : p.weaponowned) out.writeBoolean(b);
        for (PspDef s : p.psprites) ints(out, s.state == null ? -1 : s.state.index, s.tics, s.sx, s.sy);
    }

    private void readPlayer(DataInputStream in, Thinker[] all) throws IOException {
        Player p = doom.game.console();
        p.mo = thing(all, in.readInt());
        p.attacker = thing(all, in.readInt());
        p.playerstate = in.readInt();
        p.viewz = in.readInt();
        p.viewheight = in.readInt();
        p.deltaviewheight = in.readInt();
        p.bob = in.readInt();
        p.health = in.readInt();
        p.armorpoints = in.readInt();
        p.armortype = in.readInt();
        p.readyweapon = in.readInt();
        p.pendingweapon = in.readInt();
        p.cheats = in.readInt();
        p.refire = in.readInt();
        p.killcount = in.readInt();
        p.itemcount = in.readInt();
        p.secretcount = in.readInt();
        p.damagecount = in.readInt();
        p.bonuscount = in.readInt();
        p.extralight = in.readInt();
        p.fixedcolormap = in.readInt();
        p.colormap = in.readInt();
        p.backpack = in.readBoolean();
        p.attackdown = in.readBoolean();
        p.usedown = in.readBoolean();
        p.didsecret = in.readBoolean();
        fill(in, p.powers);
        fill(in, p.ammo);
        fill(in, p.maxammo);
        for (int i = 0; i < p.cards.length; i++) p.cards[i] = in.readBoolean();
        for (int i = 0; i < p.weaponowned.length; i++) p.weaponowned[i] = in.readBoolean();
        for (PspDef s : p.psprites) {
            int state = in.readInt();
            s.state = state < 0 ? null : doom.info.states[state];
            s.tics = in.readInt();
            s.sx = in.readInt();
            s.sy = in.readInt();
        }
        p.message = null;
    }
}
