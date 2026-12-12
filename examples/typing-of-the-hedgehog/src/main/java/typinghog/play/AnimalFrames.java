package typinghog.play;

import com.openggf.level.objects.ObjectRenderManager;

/** Resolves the loaded zone pair, exactly as native S1 Anml_FromEnemy / S2 Obj28 / S3K Obj_Animal. */
final class AnimalFrames {
    private static final int FRAMES_PER_ANIMAL = 3;

    private AnimalFrames() { }

    /** Selects one of the zone's two ROM art banks; no duplicated zone/species tables. */
    static void select(ObjectRenderManager render, Stagehand.Visual visual, int variant) {
        visual.frame = render.getAnimalReleaseFrame(variant);
    }

    /** Keeps the species and art bank while changing its local pose (0/1 hopping, 2 released). */
    static void animate(Stagehand.Visual visual, int pose) {
        visual.frame = visual.frame / FRAMES_PER_ANIMAL * FRAMES_PER_ANIMAL + pose;
    }
}
