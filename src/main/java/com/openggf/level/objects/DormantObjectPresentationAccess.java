package com.openggf.level.objects;

/** Engine access to NATIVE widescreen object presentation, outside the ObjectManager mod API. */
public final class DormantObjectPresentationAccess {
    private DormantObjectPresentationAccess() { }

    /**
     * A placed object has broken into fragments that still use its slot.
     * Only a live parent owns a placement. Detached pose copies and
     * independently slotted fragments must never hide the original.
     */
    public static void recordBreakup(ObjectManager objects, ObjectInstance parent) {
        if (objects == null) return;
        ObjectSpawn spawn = objects.population().spawnByInstance.get(parent);
        if (spawn != null) objects.placement.recordDestruction(spawn);
    }

    /** Bakes the next slice of dormant poses for the current layout; no-op without a presentation margin. */
    public static void prepare(ObjectManager objects, com.openggf.game.rewind.RewindRegistry registry) {
        objects.prepareDormantPresentation(registry);
    }

    /**
     * A locked title-card iteration's boundary, before its load scan and title work. The physics
     * branch runs {@code LevelFrameStep.execute}, which bakes at its own boundary instead.
     */
    public static void prepareDuringTitleCard(com.openggf.level.LevelManager level,
                                              com.openggf.game.TitleCardProvider titleCard,
                                              com.openggf.game.rewind.RewindRegistry registry) {
        ObjectManager objects = level == null ? null : level.getObjectManager();
        if (objects == null || titleCard == null || titleCard.shouldRunPlayerPhysics()) return;
        objects.prepareDormantPresentation(registry);
    }
}
