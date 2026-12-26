package com.openggf.level.objects;

import com.openggf.game.mutators.LevelMutatorPolicy;
import com.openggf.game.mutators.LevelMutatorPolicyAccess;
import java.util.Map;

/** Frozen load decisions retain the complete source placement list and its identities. */
final class ObjectPlacementAdmission {
    private final MutatorPlacementClassifier classifier;
    private final LevelMutatorPolicy policy;
    private final boolean ringsAllowed;
    private final ObjectServices services;
    ObjectPlacementAdmission(ObjectRegistry registry, ObjectServices services) {
        this.services = services;
        classifier = registry instanceof MutatorPlacementClassifier nativeClassifier ? nativeClassifier : null;
        policy = services == null ? LevelMutatorPolicy.STOCK : LevelMutatorPolicyAccess.policy(services.worldSession());
        ringsAllowed = LevelMutatorPolicyAccess.ringsAllowed(services);
    }
    boolean allowsNewSpawn(ObjectSpawn spawn, Map<ObjectSpawn, ObjectInstance> activeObjects,
                           ObjectPlacementController placement) {
        return spawn != null && allows(spawn) && !activeObjects.containsKey(spawn)
                && (!placement.isRemembered(spawn) || placement.isStayActive(spawn))
                && !placement.isDormant(spawn);
    }
    boolean allows(ObjectSpawn spawn) {
        if (spawn != null && (com.openggf.level.objects.authored.AuthoredGizmos.handlesKey(spawn.objectKey())
                || services != null && com.openggf.level.LevelFrameRuntimeAccess.excludesRunwayPlacement(
                        services.levelManager(), spawn.x()))) return false;
        if (classifier == null || spawn == null || spawn.ownerModId() != null) return true;
        // A positioned encounter keeps the native escape but runs into
        // another arena. Never materialise a goal across that same lane.
        if (classifier.isGoalCapsule(spawn) && positionedEncounter()) return false;
        var content = classifier.monitorContent(spawn);
        return (content == null || !policy.removedMonitorContents().contains(content))
                && (ringsAllowed || !classifier.isRingPlacement(spawn));
    }

    /** The Ice Cap, Mushroom Hill and Sandopolis end bosses create their
     * capsule while the escape still plays. Apply the same rule. */
    boolean allowsDynamic(ObjectInstance object) {
        return !(object instanceof com.openggf.game.internal.HostedEncounterEntry.GoalCapsule)
                || !positionedEncounter();
    }

    private boolean positionedEncounter() {
        return services != null
                && com.openggf.level.LevelFrameRuntimeAccess.enteringEncounter(services.levelManager());
    }
}
