package com.openggf.level.objects.creation;

import com.openggf.audio.GameMusic;
import com.openggf.level.objects.CreationProgress;
import com.openggf.level.objects.ObjectServices;

/**
 * The one owner of a custom boss fight's locked screen and music. The state lives in
 * {@link CreationProgress}, so rewind restores it with the bosses that hold it.
 */
public final class CreationArena {
    private CreationArena() { }

    /** The first boss locks the screen. One that joins later must not take the lock for the level's own limits. */
    static void enter(ObjectServices services) {
        var progress = CreationProgress.get(services.objectManager());
        if (progress.arena() != null) return;
        var camera = services.camera();
        progress.withArena(new CreationProgress.Arena(camera.getX(), camera.getMinX(), camera.getMaxX(),
                camera.getMinXTarget(), camera.getMaxXTarget())).install(services.objectManager());
        camera.setMinX(camera.getX());
        camera.setMaxX(camera.getX());
        services.playMusic(GameMusic.BOSS);
    }

    /** Opens the screen once no boss is left in the fight, however the last one went. */
    public static void release(ObjectServices services) {
        var manager = services.objectManager();
        var progress = CreationProgress.get(manager);
        var arena = progress.arena();
        if (arena == null || manager.activeObjectsOfType(CreationInstance.class).stream()
                .anyMatch(CreationInstance::holdsArena)) return;
        progress.withArena(null).install(manager);
        var camera = services.camera();
        camera.setMinXCurrent((short) arena.minX());
        camera.setMaxXCurrent((short) arena.maxX());
        camera.setMinXTarget((short) arena.minXTarget());
        camera.setMaxXTarget((short) arena.maxXTarget());
        services.levelManager().playCurrentLevelMusic();
    }
}
