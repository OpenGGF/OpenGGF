package com.openggf.game;

import com.openggf.game.session.WorldSession;
import java.util.Objects;

/** Engine-only state for an actual load attempt, outside the Mod API surface. */
public final class LevelLoadRuntimeAccess {
    private LevelLoadRuntimeAccess() { }

    public static void initialObjectsDispatched(LevelLoadContext context) {
        context.resetInitialProcessSpritesRequestForLoadAttempt();
        context.initialObjectPassConsumed = true;
    }

    public static boolean initialObjectsConsumed(LevelLoadContext context) {
        return context.initialObjectPassConsumed;
    }

    public static void setSceneSpawnYOverride(LevelLoadContext context, boolean overridden) {
        context.sceneSpawnYOverride = overridden;
    }

    public static boolean hasSceneSpawnYOverride(LevelLoadContext context) {
        return context.sceneSpawnYOverride;
    }

    public static void bindWorld(LevelLoadContext context, WorldSession world) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(world, "world");
        if (context.runtimeWorld != null && context.runtimeWorld != world)
            throw new IllegalArgumentException("Load context belongs to another world");
        context.runtimeWorld = world;
    }

    /** Actual attempt participants are optional for decode/preview, required by assembled player init. */
    public static void bindParticipants(LevelLoadContext context, WorldSession world,
                                        com.openggf.sprites.managers.SpriteManager sprites) {
        bindWorld(context, world);
        if (context.runtimeSprites != null && context.runtimeSprites != sprites)
            throw new IllegalArgumentException("Load context belongs to another sprite manager");
        context.runtimeSprites = sprites;
    }

    public static com.openggf.sprites.managers.SpriteManager requireSprites(LevelLoadContext context) {
        return Objects.requireNonNull(context.runtimeSprites, "Participant assembly requires an explicit sprite manager");
    }

    public static WorldSession requireWorld(LevelLoadContext context) {
        return Objects.requireNonNull(context.runtimeWorld, "Load attempt requires an explicit world");
    }

    /** The player's two native Y publications within one fresh load. */
    public record PlayerAssemblyY(short startPosition, short assembledPosition) {}

    public static void recordPrimaryPlayerAssemblyY(LevelLoadContext context, short startPosition,
                                                     short assembledPosition) {
        context.primaryPlayerAssemblyY = new PlayerAssemblyY(startPosition, assembledPosition);
    }

    public static PlayerAssemblyY primaryPlayerAssemblyY(LevelLoadContext context) {
        return context.primaryPlayerAssemblyY;
    }

    public static void snapshotAuthoredCheckpoint(LevelLoadContext context, int x, int y, int post) {
        context.snapshotAuthoredCheckpoint(x, y, post);
    }
}
