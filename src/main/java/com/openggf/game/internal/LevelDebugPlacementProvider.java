package com.openggf.game.internal;

import com.openggf.camera.Camera;
import com.openggf.control.PlayerInputState;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.level.LevelManager;
import com.openggf.level.metadata.ObjectPreview;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/** Optional native level-placement rules supplied by the active module. */
public interface LevelDebugPlacementProvider {
    /** A zero hold delay gives continuous acceleration, including on the initial press. */
    record CursorMotion(int holdDelay, int entrySpeed, int idleSpeed,
                        int acceleration, int maxSpeed, int speedShift) { }

    record Entry(int objectId, int subtype, Preview preview) {
        public ObjectSpawn at(int x, int y, int flipFlags) {
            return new ObjectSpawn(x, y, objectId, subtype, flipFlags, false, y);
        }
    }

    @FunctionalInterface
    interface Preview {
        void draw(LevelManager level, int x, int y, boolean flipX, boolean flipY);
    }

    boolean canEnter(LevelManager level, AbstractPlayableSprite player,
                     PlayerInputState input, boolean cheatEnabled);

    List<Entry> entries(LevelManager level);

    CursorMotion cursorMotion();

    int cursorTop(Camera camera);

    int cursorBottom(Camera camera);

    default boolean clampsCursor() { return true; }

    default boolean restoresVerticalBounds() { return true; }

    /** Some controllers cycle backward with Start and process each button independently. */
    default boolean independentPlacementButtons() { return false; }

    default boolean place(LevelManager level, int index, Entry entry, AbstractPlayableSprite player) {
        int flips = (player.getRenderHFlip() ? 1 : 0) | (player.getRenderVFlip() ? 2 : 0);
        return ObjectManagerInternalAccess.placeDebugObject(level.getObjectManager(),
                entry.at(player.getCentreX(), player.getCentreY(), flips));
    }

    static Preview objectPreview(ObjectPreview pose) {
        return (level, x, y, flipX, flipY) -> {
            var art = level.getGameModule().getObjectArtProvider();
            if (art == null) return;
            for (var part : pose.parts()) {
                var renderer = art.getRenderer(part.artKey());
                if (renderer != null) {
                    renderer.drawFrameIndex(part.frame(),
                            x + (flipX ? -part.x() : part.x()),
                            y + (flipY ? -part.y() : part.y()),
                            flipX ^ part.hFlip(), flipY ^ part.vFlip(), part.paletteLine());
                }
            }
        };
    }

    /** Whether holding A into the next level can enable placement. */
    default boolean canArmWithA(LevelDebugPlacement placement) { return placement.isCheatUnlocked(); }

    default boolean allowsPlacement(LevelManager level) { return true; }

    default void onLevelLoad(LevelDebugPlacement placement, PlayerInputState input) { }

    /** Whether the armed cheat skips the level timer update. */
    default boolean freezesLevelTimer() { return false; }

    default boolean preventsTimeOver() { return false; }

    default void initializeCursor(LevelManager level, AbstractPlayableSprite player) { }

    default void resetPlayer(AbstractPlayableSprite player) { }
}
