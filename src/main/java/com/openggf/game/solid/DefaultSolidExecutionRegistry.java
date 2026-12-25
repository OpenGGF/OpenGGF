package com.openggf.game.solid;

import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.snapshot.SolidExecutionSnapshot;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.identity.PlayerRefId;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

public final class DefaultSolidExecutionRegistry
        implements SolidExecutionRegistry, RewindSnapshottable<SolidExecutionSnapshot> {
    private IdentityHashMap<ObjectInstance, SolidCheckpointBatch> current = new IdentityHashMap<>();
    private IdentityHashMap<ObjectInstance, SolidCheckpointBatch> previousBatches = new IdentityHashMap<>();

    // Rewind snapshots carry standing flags and stable identities only.
    // These entries supply the history until the next completed frame.
    private final IdentityHashMap<ObjectInstance, IdentityHashMap<PlayableEntity, PlayerStandingState>>
            restoredPrevious = new IdentityHashMap<>();

    private ObjectSolidExecutionContext currentContext = ObjectSolidExecutionContext.inert();

    private Object frameIdentity = new Object();

    Object frameIdentity() { return frameIdentity; }

    @Override
    public void beginFrame(int frameCounter, List<? extends PlayableEntity> players) {
        frameIdentity = new Object();
        current.clear();
        currentContext = ObjectSolidExecutionContext.inert();
    }

    @Override
    public void beginObject(ObjectInstance object, ObjectSolidExecutionContext.Resolver resolver) {
        currentContext = new ObjectSolidExecutionContext(this, object, resolver);
    }

    @Override
    public ObjectSolidExecutionContext currentObject() {
        return currentContext;
    }

    @Override
    public PlayerStandingState previousStanding(ObjectInstance object, PlayableEntity player) {
        if (!restoredPrevious.isEmpty()) {
            var restored = restoredPrevious.get(object);
            return restored == null ? PlayerStandingState.NONE
                    : restored.getOrDefault(player, PlayerStandingState.NONE);
        }
        var batch = previousBatches.get(object);
        if (batch == null || batch.perPlayer().isEmpty()) {
            return PlayerStandingState.NONE;
        }
        var result = batch.perPlayer().get(player);
        return result == null ? PlayerStandingState.NONE
                : PlayerStandingStates.intern(result.kind(), result.standingNow(), result.pushingNow());
    }

    @Override
    public void publishCheckpoint(SolidCheckpointBatch batch) {
        ObjectInstance executingObject = currentContext.object();
        if (executingObject != null && (batch == null || batch.object() != executingObject)) {
            throw new IllegalStateException(
                    "Published checkpoint batch must match the currently executing object.");
        }
        current.put(batch.object(), batch);
    }

    void publishNativeReceiver(SolidCheckpointBatch batch) {
        current.put(batch.object(), batch);
    }

    @Override
    public void endObject(ObjectInstance object) {
        currentContext = ObjectSolidExecutionContext.inert();
    }

    @Override
    public void finishFrame() {
        var recycled = previousBatches;
        previousBatches = current;
        current = recycled;
        current.clear();
        restoredPrevious.clear();
    }

    @Override
    public void clearTransientState() {
        frameIdentity = new Object();
        current.clear();
        currentContext = ObjectSolidExecutionContext.inert();
    }

    @Override
    public String key() {
        return "solid-execution";
    }

    @Override
    public SolidExecutionSnapshot capture() {
        LevelManager levelManager = GameServices.levelOrNull();
        ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
        if (objectManager == null) {
            return new SolidExecutionSnapshot(List.of());
        }
        var identities = objectManager.captureIdentityContext().requireIdentityTable();
        List<SolidExecutionSnapshot.PreviousStandingEntry> entries = new ArrayList<>();
        boolean restored = !restoredPrevious.isEmpty();
        var previousObjects = restored ? restoredPrevious.keySet() : previousBatches.keySet();
        for (ObjectInstance object : previousObjects) {
            ObjectRefId objectId = identities.encodeObject(object);
            if (objectId == null) {
                continue;
            }
            var players = restored ? restoredPrevious.get(object).keySet()
                    : previousBatches.get(object).perPlayer().keySet();
            for (PlayableEntity player : players) {
                PlayerRefId playerId = identities.encodePlayer(player);
                if (playerId == null) {
                    continue;
                }
                PlayerStandingState state = previousStanding(object, player);
                entries.add(new SolidExecutionSnapshot.PreviousStandingEntry(
                        objectId,
                        playerId,
                        state.kind(),
                        state.standing(),
                        state.pushing()));
            }
        }
        entries.sort(java.util.Comparator
                .comparing((SolidExecutionSnapshot.PreviousStandingEntry e) -> e.objectId().kind())
                .thenComparingInt(e -> e.objectId().spawnId())
                .thenComparingInt(e -> e.objectId().dynamicId())
                .thenComparingInt(e -> e.objectId().slotIndex())
                .thenComparingInt(e -> e.objectId().generation())
                .thenComparingInt(e -> e.playerId().encoded()));
        return new SolidExecutionSnapshot(entries);
    }

    @Override
    public void restore(SolidExecutionSnapshot s) {
        frameIdentity = new Object();
        previousBatches.clear();
        restoredPrevious.clear();
        current.clear();
        currentContext = ObjectSolidExecutionContext.inert();
        LevelManager levelManager = GameServices.levelOrNull();
        ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
        if (objectManager == null) {
            return;
        }
        var identities = objectManager.captureIdentityContext().requireIdentityTable();
        for (SolidExecutionSnapshot.PreviousStandingEntry entry : s.previousStanding()) {
            ObjectInstance object = identities.resolveObject(entry.objectId(), true);
            PlayableEntity player = identities.resolvePlayer(entry.playerId(), true);
            restoredPrevious.computeIfAbsent(object, ignored -> new IdentityHashMap<>(4))
                    .put(player, PlayerStandingStates.intern(entry.kind(), entry.standing(), entry.pushing()));
        }
    }
}
