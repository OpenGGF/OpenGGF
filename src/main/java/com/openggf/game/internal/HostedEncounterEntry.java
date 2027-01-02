package com.openggf.game.internal;

/**
 * Optional zone event capability for a hosted encounter which starts partway
 * through an act. Restore the results of earlier terrain and boundary events
 * before the first draw. The normal player and camera gates still start combat.
 * A prepared entry runs on the loader thread with the destination world bound.
 */
public interface HostedEncounterEntry {
    void prepareEncounterEntry(int apparentAct, int centreX, int centreY);

    /** Ground below the entrance whose only way back up lies outside it. */
    default boolean belowEncounterEntrance(int centreX, int centreY) { return false; }

    /** Restore scenery resources displaced by arena objects when the
     * departure resumes an earlier view of the same level. */
    default void restoreRunwayArt() { }

    /** A moving platform can travel past the finite layout. Its solid
     * lives on an object, its art on the indicated repeating plane. */
    default java.util.OptionalInt scrollingPlatformLayer() {
        return java.util.OptionalInt.empty();
    }

    /** Present when the departing background moves with the ground and its priority tiles are a wall
     * in front of it. */
    default Wall backgroundOverRunway() { return null; }

    /** The layout column that each of the plane's columns shows, and where they start to repeat. */
    record Wall(java.util.function.IntUnaryOperator columns, int repeatsFrom) { }

    /** The game's own terrain on both sides of an exit that runs on past the right edge of the loaded map. */
    default Onward terrainPastMap() { return null; }

    /** The column at {@code repeatsFrom} carries the runner to the next fight. */
    record Onward(int repeatsFrom, Terrain terrain) {
        public interface Terrain { com.openggf.level.Block at(int x, int y); }
    }

    /** Everything left of this has already fallen from under that platform. */
    default int fallenPlatformRight() { return 0; }

    /**
     * The native defeat can outlive the hit which decided the fight, or pass
     * to another object before it finishes. Only the current presentation
     * owners hold the exit, never the presence of a capsule or a boss ID.
     */
    interface DefeatPresentation {
        boolean playingDefeat();
    }

    /**
     * An act's goal capsule. A positioned encounter runs on into another
     * arena, so it admits no capsule, whether the layout places it or the
     * defeated boss creates it.
     */
    interface GoalCapsule { }

    /** Platform floors stay resident when the arena's other objects retire. */
    interface Support {
        boolean supportsRunway();

        /** Follow a room which the repeating ground moves back. */
        default void rebaseWorldX(int delta) { }
    }

    /** A powered form's sparkles, or the waves on a level's water. They belong to
     * the character or the whole level, so they stay when the arena retires. */
    interface CarriedEffect {
        /** Follow the runner when the repeating ground moves them back. */
        void rebaseWorldX(int delta);
    }

    /** An explosion already under way. It owns its whole animation, so it
     * burns out where it is instead of freezing with the rest of the room. */
    interface Burst extends CarriedEffect {
        /** False until its first pass, which plays the sound. */
        boolean burning();
    }

    /** A scripted walk or launch takes control on the first live pass. Its
     * support is an object, so there is no terrain column to duplicate. */
    default java.util.OptionalInt scriptedApproachFloor() {
        return java.util.OptionalInt.empty();
    }
}
