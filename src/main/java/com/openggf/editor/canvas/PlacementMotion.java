package com.openggf.editor.canvas;

import com.openggf.editor.LevelEditorController;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * What an edit looks like for its first moment: a placed thing settles with a small pop, a deleted one puffs away and
 * the rings of a line show up one after the other. Only the picture moves. The level has already changed, so nothing
 * waits for it, and everything is over within {@link #LONGEST_MS}. Undo and redo look the same as the edit they repeat.
 */
public final class PlacementMotion {
    /** Something the level no longer holds; exactly one of the two is set. */
    public record Gone(ObjectSpawn object, RingSpawn ring, long since) { }
    private record Arrival(boolean ring, int id, long start, boolean moved) { }

    public static final int LONGEST_MS = 190;
    private static final int POP_MS = 130, RING_POP_MS = 80, PUFF_MS = 170, BETWEEN_RINGS_MS = 14;
    /** A change this large is a stamp, a paste or an undo of one: moving everything at once would only flicker. */
    private static final int TOO_MANY = 130;

    private final LongSupplier milliseconds;
    private MutableLevel level;
    private int revision = -1;
    private long now;
    private List<ObjectSpawn> objects = List.of();
    private List<RingSpawn> rings = List.of();
    private final List<Arrival> arrivals = new ArrayList<>();
    private final List<Gone> gone = new ArrayList<>();

    public PlacementMotion() { this(() -> System.nanoTime() / 1_000_000); }
    public PlacementMotion(LongSupplier milliseconds) { this.milliseconds = milliseconds; }

    /** Once per drawn frame, before anything is asked. Compares the level only after an edit. */
    public void frame(LevelEditorController controller) {
        MutableLevel current = controller.currentLevel();
        int edits = controller.historyRevision();
        if (current == level && edits == revision && arrivals.isEmpty() && gone.isEmpty()) return;
        now = milliseconds.getAsLong();
        arrivals.removeIf(arrival -> now - arrival.start() >= (arrival.ring() ? RING_POP_MS : POP_MS));
        gone.removeIf(left -> now - left.since() >= PUFF_MS);
        if (current == level && edits == revision) return;
        boolean compare = current == level && current != null;
        var objectsBefore = objects;
        var ringsBefore = rings;
        level = current;
        revision = edits;
        // Rings some games keep as objects are shown as rings.
        objects = current == null ? List.of() : current.getObjects().stream()
                .filter(object -> !current.ringObjectPlacementMapping().containsKey(object)).toList();
        rings = current == null ? List.of() : List.copyOf(current.getRings());
        if (compare) compare(objectsBefore, ringsBefore);
        else { arrivals.clear(); gone.clear(); }
    }

    private void compare(List<ObjectSpawn> objectsBefore, List<RingSpawn> ringsBefore) {
        var arrived = new ArrayList<Arrival>();
        var departed = new ArrayList<Gone>();
        var knownObjects = new HashMap<Integer, ObjectSpawn>();
        for (var object : objectsBefore) knownObjects.put(object.layoutIndex(), object);
        for (var object : objects) {
            var before = knownObjects.remove(object.layoutIndex());
            if (before == null || before.x() != object.x() || before.y() != object.y())
                arrived.add(new Arrival(false, object.layoutIndex(), now, before != null));
        }
        for (var object : knownObjects.values()) departed.add(new Gone(object, null, now));
        var knownRings = new HashMap<Integer, RingSpawn>();
        for (var ring : ringsBefore) knownRings.put(ring.placementId(), ring);
        var newRings = new ArrayList<RingSpawn>();
        for (var ring : rings) {
            var before = knownRings.remove(ring.placementId());
            if (before == null) newRings.add(ring);
            else if (before.x() != ring.x() || before.y() != ring.y()) arrived.add(new Arrival(true, ring.placementId(), now, true));
        }
        for (var ring : knownRings.values()) departed.add(new Gone(null, ring, now));
        // In the order they were made, which is along the line.
        newRings.sort(Comparator.comparingInt(RingSpawn::placementId));
        double between = newRings.size() < 2 ? 0 : Math.min(BETWEEN_RINGS_MS, (LONGEST_MS - RING_POP_MS) / (double) (newRings.size() - 1));
        for (int i = 0; i < newRings.size(); i++) arrived.add(new Arrival(true, newRings.get(i).placementId(), now + (long) (between * i), false));
        if (arrived.size() + departed.size() > TOO_MANY) return;
        // A second edit takes over what it touches.
        arrivals.removeIf(old -> arrived.stream().anyMatch(fresh -> fresh.ring() == old.ring() && fresh.id() == old.id()));
        gone.removeIf(old -> arrived.stream().anyMatch(fresh -> fresh.ring() == (old.ring() != null)
                && fresh.id() == (old.ring() != null ? old.ring().placementId() : old.object().layoutIndex())));
        arrivals.addAll(arrived);
        gone.addAll(departed);
    }

    /** Size to draw a placement at: 1 when it is at rest, 0 while a ring waits for its turn. */
    public float scale(ObjectSpawn object) { return arrivals.isEmpty() ? 1 : scale(false, object.layoutIndex()); }
    public float scale(RingSpawn ring) { return arrivals.isEmpty() ? 1 : scale(true, ring.placementId()); }

    private float scale(boolean ring, int id) {
        for (int i = 0; i < arrivals.size(); i++) {
            var arrival = arrivals.get(i);
            if (arrival.ring() != ring || arrival.id() != id) continue;
            if (now < arrival.start()) return 0;
            float left = 1 - Math.min(1, (now - arrival.start()) / (float) (ring ? RING_POP_MS : POP_MS));
            // Set down: a touch large, then flat. New: grows past its size and comes back.
            return arrival.moved() ? 1 + .12f * left * left : 1 - .5f * (2.7f * left * left * left - 1.7f * left * left);
        }
        return 1;
    }

    public boolean idle() { return arrivals.isEmpty() && gone.isEmpty(); }
    public List<Gone> gone() { return gone; }
    /** How far a puff has got, from 0 to 1. */
    public float progress(Gone left) { return Math.clamp((now - left.since()) / (float) PUFF_MS, 0, 1); }
}
