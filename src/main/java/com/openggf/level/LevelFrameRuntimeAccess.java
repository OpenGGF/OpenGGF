package com.openggf.level;

import com.openggf.camera.Camera;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SimulationViewport;
import com.openggf.game.GameServices;
import com.openggf.game.LevelRingDisplay;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.function.Consumer;

/** Internal level-frame access, outside the creator-facing LevelManager surface. */
public final class LevelFrameRuntimeAccess {
    private LevelFrameRuntimeAccess() {
    }

    static void advanceLevelFrameCounter(LevelManager level) {
        level.frameCounter++;
        var updater = level.frameRuntimeUpdater;
        if (updater != null) updater.advanceWaterSurfaceClock();
    }

    static void resetLevelFrameCounter(LevelManager level, int frame) {
        level.frameCounter = frame;
        var updater = level.frameRuntimeUpdater;
        if (updater != null) updater.resetWaterSurfaceClock();
    }

    /** Only the manager that streamed before the players can skip placement in this pass. */
    public static void runAfterPlayerSlots(LevelManager level, Runnable afterExecBeforePlacement,
                                           ObjectManager placedBeforePlayers) {
        if (placedBeforePlayers == null) {
            level.updateObjectPositionsPostPhysicsWithoutTouches(afterExecBeforePlacement, false);
        } else {
            runPostPhysicsObjects(level, afterExecBeforePlacement, placedBeforePlayers);
        }
    }

    static void runPostPhysicsObjects(LevelManager level, Runnable afterExecBeforePlacement,
                                      ObjectManager placedBeforePlayers) {
        var objects = level.objectManager;
        if (objects == null) return;
        var sprites = level.spriteManager;
        var player = SpriteManagerInternalAccess.mainRoleSprite(sprites, level.resolveMainCharacterCode());
        var playable = player instanceof AbstractPlayableSprite main ? main : null;
        var sidekicks = sprites.getSidekicks();
        if (objects == placedBeforePlayers) {
            ObjectManagerInternalAccess.runAfterPlayerSlots(objects, level.camera.getX(), playable, sidekicks,
                    level.frameCounter, afterExecBeforePlacement);
        } else {
            objects.update(level.camera.getX(), playable, sidekicks, level.frameCounter,
                    false, true, true, afterExecBeforePlacement);
        }
    }

    public static void updateWithoutHudTimer(LevelManager level) {
        level.updateAfterObjects(false);
    }

    public static boolean waterSurfaceFrozen(LevelManager level) {
        return level != null && level.frameRuntimeUpdater.waterSurfaceFrozen;
    }

    public static int waterSurfaceAnimationFrame(LevelManager level, int frameCounter) {
        return level == null ? frameCounter : frameCounter - level.frameRuntimeUpdater.frozenWaterSurfaceFrames;
    }

    public static void registerWaterSurfaceRewind(LevelManager level, com.openggf.game.rewind.RewindRegistry registry) {
        registry.deregister("water-surface-pause-clock");
        var updater = level.frameRuntimeUpdater;
        if (updater == null) return;
        registry.register(new RewindSnapshottable<WaterSurfaceClock>() {
            @Override public String key() { return "water-surface-pause-clock"; }
            @Override public WaterSurfaceClock capture() {
                return new WaterSurfaceClock(updater.frozenWaterSurfaceFrames, updater.waterSurfaceFrozen);
            }
            @Override public void restore(WaterSurfaceClock snapshot) {
                updater.frozenWaterSurfaceFrames = snapshot.frozenFrames();
                updater.waterSurfaceFrozen = snapshot.frozen();
            }
            @Override public void resetForMissingSnapshot() { updater.resetWaterSurfaceClock(); }
        });
    }

    public static boolean onRunwayStrip(LevelManager level) {
        return level != null && level.runway != null && level.runway.onStrip();
    }

    /** True once the fought room has scrolled away too. Until then its planes, water and
     * overlays stay as they were, even though the strip already carries the runner. */
    public static boolean runwayOwnsPicture(LevelManager level) {
        return level != null && level.runway != null && level.runway.ownsPicture();
    }

    /** How far the wraps have carried the runner. Arena planes read the raw camera, which hops back. */
    public static int runwayTravel(LevelManager level) {
        return level == null || level.runway == null ? 0 : level.runway.distance();
    }

    /** Whether art a zone draws from its own list still belongs in the picture at level column {@code x}. */
    public static boolean showsLevelArt(LevelManager level, int x) {
        return level == null || level.runway == null || level.runway.showsLevelArt(x);
    }

    /** The camera column of the picture being drawn, which can be a step late. */
    public static int shownCameraX(LevelManager level) {
        return level.spritePresentationRenderer().presentationCameraX();
    }

    public static int shownCameraY(LevelManager level) {
        return level.spritePresentationRenderer().presentationCameraY();
    }

    /** How far the wraps had carried that picture's camera. */
    public static int shownTravel(LevelManager level) {
        return level.spritePresentationRenderer().shownRunwayTravel();
    }

    /** Whether that picture draws the foreground behind the background, as a cloud room does. */
    public static boolean planesExchangedShown(LevelManager level) {
        return level.spritePresentationRenderer().drawsExchangedPlanes();
    }

    /** True from the first picture that has the repeating floor, which can be a step after it starts. */
    public static boolean runwayFloorShown(LevelManager level) {
        return level != null && level.spritePresentationRenderer().showsRunwayFloor();
    }

    /** Draw a level's waves, which a hosted exit leaves behind with the fought room. */
    public static void drawWaterSurface(LevelManager level, com.openggf.graphics.GraphicsManager graphics, Runnable draw) {
        drawInRoom(level, graphics, () -> com.openggf.graphics.GraphicsSceneInternalAccess.drawWaterSurface(graphics, draw));
    }

    /** Draw something laid over the foreground, up to where a hosted exit's fought room ends. */
    public static void drawInRoom(LevelManager level, com.openggf.graphics.GraphicsManager graphics, Runnable draw) {
        if (level == null) draw.run();
        else level.spritePresentationRenderer().drawInRoom(graphics, draw);
    }

    /** The same for an overlay that ends inside the fought room, at level column {@code endX}. */
    public static void drawInRoom(LevelManager level, com.openggf.graphics.GraphicsManager graphics, int endX,
                                  Runnable draw) {
        level.spritePresentationRenderer().drawInRoom(graphics, endX, draw);
    }

    /** Draw the view behind a hosted exit's strip, beyond a fought room that has another. */
    public static void drawPastRoom(LevelManager level, com.openggf.graphics.GraphicsManager graphics, Runnable draw) {
        level.spritePresentationRenderer().drawPastRoom(graphics, draw);
    }

    /** How far the wraps have moved the fought room while it is still in the picture. */
    public static int runwayRoomShift(LevelManager level) {
        return level == null || level.runway == null ? 0 : level.runway.roomShift();
    }

    /** Height changes follow the original 320px window. Only EDGE shifts the
     * simulation camera left. A wall clamping the visible edge still uses getX(). */
    public static short levelLimitX(Camera camera) {
        if (camera.getWidth() <= SimulationViewport.NATIVE_WIDTH || GameplayRunRouting.usesLegacyLevelLimits()) {
            return camera.getX();
        }
        return (short) NativeViewportFraming.nativeLeft(camera.getX(), camera.getWidth());
    }

    /** Published attempts and movies keep the event and placement checks they ran with.
     * A fight the host starts beside the boss uses the original window, except on its
     * strip, which owns the full picture. */
    public static boolean usesWideEventWindow(Camera camera) {
        if (camera == null || camera.getWidth() <= SimulationViewport.NATIVE_WIDTH) return false;
        LevelManager level = GameServices.levelOrNull();
        return !GameplayRunRouting.usesPublishedEventGates(enteringEncounter(level) && !onRunwayStrip(level));
    }

    /** Whether a picture wider than the original screen slides when a room locks. Attempts and movies keep theirs. */
    public static boolean easesPictureLimits(Camera camera) {
        if (camera == null || !com.openggf.camera.CameraPresentationAccess.hasMargin(camera)) return false;
        LevelManager level = GameServices.levelOrNull();
        return !GameplayRunRouting.usesPublishedEventGates(enteringEncounter(level) && !onRunwayStrip(level));
    }

    /** A scripted gate reads the original picture, including its travel inside a fitted room. */
    public static short eventTriggerX(Camera camera) {
        return usesWideEventWindow(camera) ? NativeViewportFraming.nativeX(camera) : camera.getX();
    }

    /** A running strip owns the full viewport. Ordinary approaches use the native centre window. */
    public static short bossTriggerX(LevelManager level) {
        return onRunwayStrip(level) ? level.camera.getX() : NativeViewportFraming.nativeX(level.camera);
    }

    /** A scroll change can precede the next terrain block. Check the trigger column
     * and that block's first column against the same strips as the floor sensors. */
    public static boolean runwayCoversBlockEdge(LevelManager level, int x) {
        if (level == null || level.runway == null || level.level == null) return false;
        int size = level.level.getBlockPixelSize();
        int edge = Math.ceilDiv(x, size) * size;
        return level.runway.replacesForeground(x) || level.runway.replacesForeground(edge);
    }

    /** Hold the outgoing underwater clock before any countdown, bubble,
     * sound or random draw. A death that has already begun still resolves. */
    public static boolean airClockPaused(AbstractPlayableSprite player) {
        return player.isInWater() && !player.isDrowningPreDeath()
                && onRunwayStrip(player.currentLevelManagerIfAvailable());
    }

    public static boolean runwayHoldsClock(LevelManager level) {
        return level != null && level.runway != null && level.runway.holdsClock();
    }

    public static void arenaTriggered(LevelManager level) {
        if (level != null && level.runway != null) level.runway.arenaTriggered();
    }

    public static void prepareRunway(LevelManager level) {
        if (level == null || level.getCurrentLevel() == null) return;
        level.spritePresentationRenderer().prepareRunway();
    }

    public static void startRunway(LevelManager level, int sourceX, int sourceWidth,
                                    int left, int right, int wrapCameraX) {
        startRunway(level, sourceX, sourceWidth, left, right, wrapCameraX, 0);
    }

    public static void startRunway(LevelManager level, int sourceX, int sourceWidth,
                                   int left, int right, int wrapCameraX, int floorY) {
        level.runway.start(new LevelRunway.Recipe(sourceX, sourceWidth, left, right, wrapCameraX, floorY));
    }

    public static void extendRunway(LevelManager level, int sourceX, int sourceWidth,
                                    int firstX, int right, int floorY) {
        level.runway.extend(new LevelRunway.Recipe(sourceX, sourceWidth, firstX, right, right, floorY));
    }

    public static void startLinkedApproach(LevelManager level) {
        level.runway.startLinkedApproach();
    }

    public static RunwayStop openRunwayStop(LevelManager level, int bankX, int bankRow) {
        return level.runway.openStop(bankX, bankRow);
    }

    public static RunwayStop runwayStop(LevelManager level) {
        return level == null || level.runway == null ? null : level.runway.stop;
    }

    public static void closeRunwayStop(LevelManager level) {
        if (level != null && level.runway != null) level.runway.closeStop();
    }

    public static boolean prepareEncounter(LevelManager level, int zone, int act) {
        return level.runway.prepare(zone, act);
    }

    public static boolean prepareEncounter(LevelManager level, int zone, int act,
                                           int centreX, int centreY, int musicId) {
        return level.runway.prepare(zone, act, new LevelRunway.Encounter(zone, act, centreX, centreY, musicId));
    }

    public static boolean prepareGame(LevelManager level, com.openggf.game.GameId game, String character,
                                      int zone, int act, int apparentAct, int centreX, int centreY, int musicId,
                                      int leadIn, Consumer<WorldSession> prepareInput) {
        return level.runway.prepareGame(game, new LevelRunway.Encounter(zone, act, centreX, centreY, musicId, leadIn),
                apparentAct, character, prepareInput);
    }

    public static boolean advanceGame(LevelManager level, com.openggf.game.GameId game,
                                      int zone, int act, int apparentAct, int centreX, int centreY, int musicId,
                                      int leadIn) {
        var change = level.runway.gameChange();
        return change != null && level.runway.encounterReady() && change.reserve(game,
                new LevelRunway.Encounter(zone, act, centreX, centreY, musicId, leadIn), apparentAct);
    }

    public static void sampleEncounterReadiness(LevelManager level, boolean allowed) {
        if (level != null && level.runway != null) level.runway.sampleReadiness(allowed);
    }

    public static boolean encounterReady(LevelManager level) {
        return level != null && level.runway != null && level.runway.encounterReady();
    }

    public static boolean advanceEncounter(LevelManager level, int zone, int act,
                                           int centreX, int centreY, int musicId) {
        return level.runway.advance(new LevelRunway.Encounter(zone, act, centreX, centreY, musicId));
    }

    public static boolean isEncounterAdvance(LevelManager level, SeamlessLevelTransitionRequest request) {
        return level != null && level.runway != null && level.runway.isAdvance(request);
    }

    /** Logical position in the last picture submitted by the terrain renderer. */
    public record RunwayJoin(int x, int floorY) { }

    public static RunwayJoin runwayJoin(LevelManager level) {
        return onRunwayApproach(level) ? level.runway.approach.drawnJoin() : null;
    }

    /** Simulation boundary for scripted entrances. The last drawn view can lag by a tick. */
    public static boolean beforeRunwayEntrance(LevelManager level, int centreX) {
        return onRunwayApproach(level) && level.runway.approach.extendsGround(centreX);
    }

    public static boolean onRunwayApproach(LevelManager level) {
        return level != null && level.runway != null && level.runway.approach != null;
    }

    public static boolean excludesRunwayPlacement(LevelManager level, int x) {
        return level != null && level.runway != null && level.runway.excludesPlacement(x);
    }

    public static void armEncounterEntry(LevelManager level) {
        if (level.runway != null) level.runway.positionedEntry = true;
    }

    /** A positioned fight has already passed the zone entrance, including its title loop. */
    public static boolean enteringEncounter(LevelManager level) {
        return level != null && level.runway != null && level.runway.enteringEncounter();
    }

    public static boolean releasesLaunchArea(LevelManager level) {
        return level != null && level.runway != null && level.runway.releasesLaunchArea();
    }

    /** The left end of the ground a moving arrival still crosses, until that ground has scrolled away. */
    public static java.util.OptionalInt approachLeft(LevelManager level) {
        return level.runway == null || level.runway.approach == null ? java.util.OptionalInt.empty()
                : java.util.OptionalInt.of(level.runway.approach.left);
    }

    /** Whether the runner has dropped below the entrance, where only the closed act leads back up. */
    public static boolean belowEntrance(LevelManager level, int centreX, int centreY) {
        var module = level.activeGameModule();
        return module != null && module.getLevelEventProvider()
                instanceof com.openggf.game.internal.HostedEncounterEntry owner
                && owner.belowEncounterEntrance(centreX, centreY);
    }

    /** Common entry point for a fresh fight, a prepared approach and a death retry. */
    public static void prepareEncounterEntry(LevelManager level, int apparentAct, int x, int y) {
        level.writeApparentAct(apparentAct);
        var module = level.activeGameModule();
        if (module != null && module.getLevelEventProvider()
                instanceof com.openggf.game.internal.HostedEncounterEntry entry) {
            entry.prepareEncounterEntry(apparentAct, x, y);
        }
    }

    public static void restoreEncounterRetryAct(LevelManager level) {
        if (level != null && level.runway != null) level.runway.restoreRetryAct();
    }

    public static void armEncounterRetrySpawn(LevelManager level) {
        if (level.runway != null) level.runway.armRetrySpawn();
    }

    public static void clearRunway(LevelManager level) {
        if (level != null && level.runway != null) {
            level.runway.closeStop();
            level.runway.resetForMissingSnapshot();
        }
    }

    public static void registerRunwayRewind(LevelManager level, RewindRegistry registry) {
        if (level.runway == null) return;
        registry.deregister(level.runway.key());
        registry.register(level.runway);
    }

    static void unregisterLevelRewind() {
        var mode = SessionManager.getCurrentGameplayMode();
        if (mode == null || mode.getRewindRegistry() == null) return;
        var registry = mode.getRewindRegistry();
        registry.deregister("level");
        LevelRingDisplay.unregister(registry);
        LevelLostRingSpawnRewindAccess.unregister(registry);
        registry.deregister("level-transition");
        registry.deregister(LevelRunway.REWIND_KEY);
        registry.deregister("object-manager");
        registry.deregister("level-event");
    }

    private record WaterSurfaceClock(int frozenFrames, boolean frozen) { }
}
