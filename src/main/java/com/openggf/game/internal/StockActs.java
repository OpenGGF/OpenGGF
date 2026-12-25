package com.openggf.game.internal;

import com.openggf.data.Rom;
import com.openggf.level.Level;

import java.io.IOException;
import java.util.List;
import java.util.stream.IntStream;

/** The acts of a game by name, for the level editor to offer as the look of a new level or to copy. */
public interface StockActs {
    /**
     * An act by its name in the game.
     *
     * @param number the number of the act, or 0 when only one act has this name
     * @param moving whether it has a background that works without the act's events
     * @param own    whether it looks different from the acts of its zone before it
     */
    record Act(int zone, int act, String name, int number, boolean moving, boolean own) { }

    /** Every act, in the order of the game. */
    List<Act> all();

    /**
     * Reads an act from the ROM to look at while something else is open. Nothing that runs or is drawn
     * takes notice, so this may happen on any thread.
     */
    Level read(Rom rom, int zone, int act) throws IOException;

    /** An act with a name of its own. */
    static List<Act> one(int zone, int act, String name) { return List.of(new Act(zone, act, name, 0, true, true)); }

    /** An act whose background only its own events draw; a new level cannot have its look. */
    static List<Act> still(int zone, int act, String name, int number) { return List.of(new Act(zone, act, name, number, false, false)); }

    /** The acts of a zone that looks the same in all of them. */
    static List<Act> alike(int zone, String name, int acts) {
        return IntStream.range(0, acts).mapToObj(act -> new Act(zone, act, name, act + 1, true, act == 0)).toList();
    }

    /** The acts of a zone that looks different in each of them. */
    static List<Act> each(int zone, String name, int acts) {
        return IntStream.range(0, acts).mapToObj(act -> new Act(zone, act, name, act + 1, true, true)).toList();
    }
}
