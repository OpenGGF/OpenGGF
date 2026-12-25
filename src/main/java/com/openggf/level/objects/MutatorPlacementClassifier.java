package com.openggf.level.objects;

import com.openggf.game.mutators.MonitorContent;

/** Native registries translate numeric ROM identity into engine semantics. */
public interface MutatorPlacementClassifier {
    MonitorContent monitorContent(ObjectSpawn spawn);
    boolean isRingPlacement(ObjectSpawn spawn);

    /** A placed goal that ends the act and blocks the exit lane. */
    default boolean isGoalCapsule(ObjectSpawn spawn) { return false; }

    /** Stationary artwork only. The room never spawns a goal or runs its touch routine. */
    record SignPiece(String artKey, int frame, int aboveFloor) { }
    default java.util.List<SignPiece> supplySign() { return java.util.List.of(); }

    /**
     * A stationary native placement. Some objects have no stationary subtype.
     * Hold their intact state before the routine starts moving or breaking up,
     * while continuing to call the object's own solid helper.
     */
    record SupplyPlatform(int objectId, int subtype, int topOffset, boolean held, int rise) {
        public SupplyPlatform(int objectId, int subtype, int topOffset, boolean held) {
            this(objectId, subtype, topOffset, held, 72);
        }
        public ObjectSpawn at(int x, int top) {
            return new ObjectSpawn(x, top + topOffset, objectId, subtype, 0, false, 0);
        }
    }

    default SupplyPlatform supplyPlatform(int zone, int act) { return null; }

    /** Reverse the native placement table so a stop uses the same registered
     * subtype, contacts and contents routine as the act. */
    default ObjectSpawn supplyMonitor(int x, int y, MonitorContent content) { return null; }

    default ObjectSpawn findSupplyMonitor(int id, int x, int y, MonitorContent content) {
        for (int subtype = 0; subtype < 16; subtype++) {
            var spawn = new ObjectSpawn(x, y, id, subtype, 0, false, 0);
            if (monitorContent(spawn) == content) return spawn;
        }
        return null;
    }

    /** Identifies live native ring routines independently of overlapping numeric source IDs. */
    default boolean isRingInstance(ObjectInstance object) { return false; }
}
