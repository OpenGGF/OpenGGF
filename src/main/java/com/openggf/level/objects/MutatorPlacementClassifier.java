package com.openggf.level.objects;

import com.openggf.game.mutators.MonitorContent;

/** Native registries translate numeric ROM identity into engine semantics. */
public interface MutatorPlacementClassifier {
    MonitorContent monitorContent(ObjectSpawn spawn);
    boolean isRingPlacement(ObjectSpawn spawn);

    /** Stationary artwork only. The room never spawns a goal or runs its touch routine. */
    record SignPiece(String artKey, int frame, int aboveFloor) { }
    default java.util.List<SignPiece> supplySign() { return java.util.List.of(); }

    record MonitorBody(SolidObjectParams bounds, boolean monitorSides) { }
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

    default MonitorBody monitorBody() { throw new UnsupportedOperationException("No monitor contact profile"); }
    default SupplyPlatform supplyPlatform(int zone, int act) { return null; }

    /** Native monitor init uses the content subtype as its animation script.
     * Reverse the same four-bit placement table so artwork and grants agree. */
    default int monitorAnimation(MonitorContent content) { return -1; }

    /** React_Monitor (_incObj/Sonic ReactToItem.asm:211-241) with FixBugs=0
     * and Touch_Monitor (s2.asm:85439-85476) divert upward hits to the
     * knock-loose path. The fixed branch first checks the air bit. A break
     * needs the roll animation, even on the ground. */
    default boolean breaksUprightMonitor(com.openggf.sprites.playable.AbstractPlayableSprite player) {
        return player.getYSpeed() >= 0 && player.getAnimationId()
                == player.resolveAnimationId(com.openggf.game.CanonicalAnimation.ROLL);
    }

    default int findMonitorAnimation(int monitorId, MonitorContent content) {
        for (int subtype = 0; subtype < 16; subtype++) {
            if (monitorContent(new ObjectSpawn(0, 0, monitorId, subtype, 0, false, 0)) == content) {
                return subtype;
            }
        }
        return -1;
    }

    /** Identifies live native ring routines independently of overlapping numeric source IDs. */
    default boolean isRingInstance(ObjectInstance object) { return false; }
}
