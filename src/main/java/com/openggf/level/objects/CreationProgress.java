package com.openggf.level.objects;

import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;


/**
 * What custom sprites have changed in this level load, captured with the object manager for rewind.
 * Absolute object ticks let a timed switch expire even when its placement unloads.
 */
public record CreationProgress(Map<Integer,Integer> until, Set<ObjectSpawn> spent, int keys, int defeated, boolean finish, int warningUntil,
                               int families, Arena arena) {
    public static final CreationProgress EMPTY = new CreationProgress(Map.of(), Set.of(), 0, 0, false, 0, 0, null);

    /** A boss fight's screen, and the horizontal camera limits every boss in it gives back together. */
    public record Arena(int x, int minX, int maxX, int minXTarget, int maxXTarget) { }

    public static CreationProgress get(ObjectManager manager) { return manager.progress; }
    public void install(ObjectManager manager) { manager.progress = this; }

    public CreationProgress {
        until = Map.copyOf(until);
        spent = Set.copyOf(spent);
    }
    public CreationProgress warn(int now) {
        return new CreationProgress(until,spent,keys,defeated,finish,now+90,families,arena);
    }
    public CreationProgress requestFinish(boolean value) {
        return new CreationProgress(until,spent,keys,defeated,value,warningUntil,families,arena);
    }
    public CreationProgress withArena(Arena value) {
        return new CreationProgress(until,spent,keys,defeated,finish,warningUntil,families,value);
    }
    /** Numbers one more sprite that has no placement of its own to be known by. */
    public CreationProgress nextFamily() {
        return new CreationProgress(until,spent,keys,defeated,finish,warningUntil,families+1,arena);
    }
    public boolean on(int color, int now) { return until.getOrDefault(color, 0) > now; }
    public CreationProgress activate(int color, int now, int mode, int duration) {
        var next = new HashMap<>(until);
        if (mode == 0 && on(color, now)) next.remove(color);
        else next.put(color, mode == 2 ? now + duration : Integer.MAX_VALUE);
        return new CreationProgress(next, spent, keys, defeated, finish, warningUntil, families, arena);
    }
    public CreationProgress complete(ObjectSpawn spawn, boolean key, boolean enemy) {
        var next = new HashSet<>(spent);
        if (spawn.layoutIndex() >= 0) next.add(spawn);
        return new CreationProgress(until, next, keys + (key ? 1 : 0), defeated + (enemy ? 1 : 0), finish, warningUntil, families, arena);
    }
}
