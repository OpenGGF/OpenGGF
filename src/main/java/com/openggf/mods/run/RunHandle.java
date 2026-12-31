package com.openggf.mods.run;

import com.openggf.audio.GameSound;
import com.openggf.game.ModApi;
import com.openggf.game.ShieldType;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.game.arena.RaceEvent;
import com.openggf.net.identity.PlayerAppearance;

/** Commands and queries for a hosted run. Transition commands take effect at the next safe boundary. */
@ModApi
public interface RunHandle {
    /**
     * True while a native explosion, recovery or escape still owns the
     * scene. Sample after {@link RunStep#bossDefeated()} to keep the act
     * running without adding presentation time to the split.
     */
    default boolean bossDefeatPlaying() { return false; }

    /** Reloads the current encounter from its entry position, clearing star-post progress. */
    void retry();

    /**
     * A foreground strip in level pixels. Source X and width select native tile columns.
     * Left and right bound the repeated terrain. At wrapCameraX the engine wraps back
     * by one whole repeat, keeping the team and the camera together.
     * An optional floorY selects the aligned row containing the running
     * surface. Attached ground cover remains up to a gap or solid storey.
     * Zero keeps the whole native column.
     */
    @ModApi
    record Runway(int sourceX, int sourceWidth, int left, int right, int wrapCameraX, int floorY) {
        public Runway(int sourceX, int sourceWidth, int left, int right, int wrapCameraX) {
            this(sourceX, sourceWidth, left, right, wrapCameraX, 0);
        }

        public Runway {
            if (sourceX < 0 || sourceWidth <= 0 || sourceWidth % 16 != 0
                    || left < 0 || right <= left || right > Short.MAX_VALUE
                    || floorY < 0 || floorY % 16 != 0
                    || wrapCameraX < left || wrapCameraX >= right) {
                throw new IllegalArgumentException("Invalid runway geometry");
            }
        }
    }

    /** Destination act, player centre in world pixels, and native music ID (-1 keeps the music). */
    @ModApi
    record Encounter(int zone, int act, int centreX, int centreY, int musicId) {
        public Encounter {
            if (zone < 0 || act < 0 || centreX < 0 || centreX > Short.MAX_VALUE
                    || centreY < Short.MIN_VALUE || centreY > Short.MAX_VALUE || musicId < -1) {
                throw new IllegalArgumentException("Invalid encounter destination");
            }
        }
    }

    /**
     * A stock cartridge destination. The apparent act can differ from the
     * loaded one when an act changes its data before the results tally.
     * A positive leadIn extends the native entrance bank for that many
     * pixels before the marker. If a custom room has only a single flat
     * landing, that cell repeats. Use a multiple of 16.
     * A fresh cartridge needs a native music ID and a run with no live rewind
     * or zone intros. Keeping the current music applies only within one world.
     */
    @ModApi
    record Destination(String gameId, Encounter encounter, int apparentAct, int leadIn) {
        public Destination(String gameId, Encounter encounter, int apparentAct) {
            this(gameId, encounter, apparentAct, 0);
        }

        public Destination(String gameId, Encounter encounter) {
            this(gameId, encounter, encounter.act());
        }

        public Destination {
            java.util.Objects.requireNonNull(encounter);
            if (gameId == null || gameId.isBlank() || apparentAct < 0 || apparentAct > encounter.act()
                    || leadIn < 0 || leadIn % 16 != 0 || leadIn > encounter.centreX()) {
                throw new IllegalArgumentException("Invalid encounter destination");
            }
        }
    }

    /** Position of the terrain join on the drawn picture in logical pixels. */
    @ModApi
    record RunwayJoin(int x, int floorY) { }

    /** The last presented join, or null outside an approach. For drawOverlay only. */
    default RunwayJoin runwayJoin() { return null; }

    /** Prepare the destination cartridge, sound and terrain for the current stock character. */
    default boolean prepareEncounter(Destination destination) { return false; }

    /** Reserve the exact prepared destination for publication on the next frame. */
    default boolean advanceEncounter(Destination destination) { return false; }

    /**
     * Continue a native exit bank through the right side of the act while
     * the boss still owns the camera. The aligned first column and those
     * after it use this runway for both drawing and collision. No wrap or
     * object retirement begins until {@link #startRunway(Runway)}.
     */
    default void extendRunway(Runway runway, int firstColumnX) {
        throw new UnsupportedOperationException("This run does not support runway extensions");
    }

    /**
     * Starts the runway in a loaded act. Call on the engine thread between steps.
     * The race clock is suspended from here through the next native arena trigger.
     * Gameplay and rest-stop controls keep receiving steps.
     */
    default void startRunway(Runway runway) {
        throw new UnsupportedOperationException("This run does not support a runway");
    }

    /**
     * Keeps the current act, event state and retry point for a linked fight.
     * Suspends timing through the next arena trigger, as on a prepared runway.
     */
    default void startLinkedApproach() {
        throw new UnsupportedOperationException("This run does not support linked fights");
    }

    /**
     * Presented origin of a 320-pixel stop and its floor, and the runner's X
     * relative to the room's left edge. A hit lasts one hosted input step.
     * The host owns stock and exit. The native icon grants the item at its apex.
     */
    @ModApi
    record StopView(int left, int floorY, int runnerX, boolean grounded, MonitorContent hit) {
        public static final int LEFT_PLATFORM = 80;
        public static final int RIGHT_PLATFORM = 208;
    }

    /** Place a walkable stop ahead of the player on an active runway. */
    default void openRunwayStop() {
        throw new UnsupportedOperationException("This run does not support runway stops");
    }

    /**
     * Open a stop on a complete native bank of the current act, identified
     * by its left X and aligned floor row. During a linked approach, hold
     * the live world in admitStep until the local runner leaves the stop.
     */
    default void openLinkedStop(int bankX, int bankRow) {
        throw new UnsupportedOperationException("This run does not support linked stops");
    }

    /** Keys are X positions in the 320-pixel stop. Centre one box on a
     * platform or put a pair 16 pixels either side of its centre. */
    default void setRunwayMonitors(java.util.Map<Integer, MonitorContent> monitors) {
        throw new UnsupportedOperationException("This run does not support runway stops");
    }

    /** Null outside an active stop. Read once per admitStep to handle a hit. */
    default StopView runwayStop() { return null; }

    /** True from a break until the last rising icon applies its reward. */
    default boolean runwayRewardPending() { return false; }

    /** Release stop bounds and any private runner before continuing the approach. */
    default void closeRunwayStop() { }

    /** Submits a destination build on a ready-only loader and clears the previous readiness sample. */
    default boolean prepareEncounter(int zone, int act) { return false; }

    /**
     * Prepares the destination with its arrival position for a runway background crossfade.
     * Start a runway before preparing. The readiness sample includes crossfade completion
     * for destinations with a preview.
     */
    default boolean prepareEncounter(Encounter encounter) {
        return prepareEncounter(encounter.zone(), encounter.act());
    }

    /**
     * Whether the prepared destination was ready at the start of this hosted step.
     * Worker completion cannot change the result between the host's admission and
     * after-step callbacks. A new preparation clears it until the next sample.
     * An open stop suppresses admission until the first sample after it closes.
     * A cartridge change prefers a steady running stride but can carry live
     * forward motion when the stride fails to repeat. The number of
     * runway steps depends on the worker. Keep these steps outside the attempt
     * and use this sample only in hosted orchestration, never in native gameplay.
     */
    default boolean encounterReady() { return false; }

    /**
     * Reserves the completed build and queues its reload at the next level boundary.
     * Returns false without changing the level if the matching destination has no
     * ready sample or an advance is already queued. This command never waits on a
     * worker or decodes a fallback. The player keeps their screen position and
     * supplies, and retries load the destination at the arrival.
     */
    default boolean advanceEncounter(Encounter encounter) { return false; }

    /** Opt in at level ready to movement audio for a hosted act without live rewind. */
    default void enableGhostMovementAudio() { }

    /** The main player's movement cue this step, or null. Read from afterStep. */
    default GameSound localMovementSound() { return null; }

    /** Play a movement cue for a stable remote player identity on the separate lobby mix. */
    default void playGhostMovementSound(String player, GameSound sound) { }

    /** Ends the run and returns to the host. */
    void leave();

    /**
     * Spectator camera after the act is complete: while {@code active}, the camera stops following
     * the player and pans by {@code dx}/{@code dy} pixels within the level bounds; clearing it
     * restores normal following. Ignored until the act's completion signal has been raised, so it
     * can never move the camera during play.
     */
    void spectate(boolean active, int dx, int dy);

    /**
     * Draws the run's own character in {@code appearance} from the next frame on: the
     * character's palette line with the look's entries applied (each only while the live colour
     * is still the stock one, so Super/Hyper cycles still show). Only that sprite changes; rings,
     * the HUD and objects keep their colours. {@link PlayerAppearance#STOCK} restores the stock
     * palette. Presentation only: the simulation is unchanged. The engine's handle implements
     * this; the default ignores the request.
     */
    default void setPlayerAppearance(PlayerAppearance appearance) { }

    /**
     * While {@code held}, the run's characters see a released controller (no buttons, no Start)
     * but the level keeps running, unlike holding steps in {@link RunHost#admitStep}: a menu
     * drawn over the run owns the controller meanwhile. Releasing hands the controller back from
     * the next step. The engine's handle implements this; the default ignores the request.
     */
    default void holdControls(boolean held) { }

    /**
     * While {@code covered}, a menu your scene draws over the run ({@code SceneGameplay.launchBehind})
     * covers the level: the engine stops drawing the stock HUD and ghost nameplates, which would
     * otherwise read through a translucent menu. The level, its sprites and the ghosts keep
     * drawing. Presentation only. The engine's handle implements this; the default ignores it.
     */
    default void setLevelCovered(boolean covered) { }

    /**
     * Shows your run's own clock in the stock HUD's TIME, in frames (60 per second), instead of
     * the act's timer; a negative value shows the act's timer again. Set it after each step, for
     * example from {@code RunHost.afterStep}, and the HUD shows it that frame. Presentation only:
     * the act's timer, its time-over and its warning flash are unchanged. The engine's handle
     * implements this; the default ignores it.
     */
    default void setHudTime(int frames) { }

    /**
     * While {@code shown}, the stock HUD's TIME adds hundredths of a second (0:00.00), as Sonic
     * CD's does, in the game's own HUD digits. Players can also turn this on for every game in the
     * display settings. Presentation only. The engine's handle implements this; the default
     * ignores it.
     */
    default void setHudTimeHundredths(boolean shown) { }

    /**
     * Use the stock HUD and show this many attempts on the lives row even
     * when fast retries leave the act's own lives untouched. Supply -1 to
     * release the row. An explicit profile still controls its own rows.
     * The default ignores this request.
     */
    default void setHudLives(int lives) { }

    /**
     * Overrides the native HUD rows for this run, surviving retries and level reloads.
     * Null restores the current zone's profile; ending the run also restores it. The run's
     * lives policy still applies. Presentation only: counters and timer rules are unchanged.
     * Debug and bonus-stage HUDs retain their dedicated layouts. The default ignores it.
     */
    default void setHudProfile(com.openggf.level.objects.HudProfile profile) { }

    /**
     * Sets the main player's rings and shield immediately on the engine thread of a loaded act.
     * Apply entry supplies from {@link RunHost#onLevelReady(RunLevelStart)}. Pass {@code null}
     * for no shield. Elemental shields require support from the player's game or donor.
     * Setting rings uses the normal ring counter without awarding collection bonuses.
     *
     * @throws IllegalArgumentException if the shield is unsupported by the current player
     * @throws IllegalStateException if the handle has no loaded act
     */
    default void setPlayerLoadout(int rings, ShieldType shield) {
        throw new IllegalStateException("The run has no loaded act");
    }

    /** Returns the main player's current ring count. Requires a loaded act. */
    default int playerRings() {
        throw new IllegalStateException("The run has no loaded act");
    }

    /** Returns the main player's current shield, or {@code null}. Requires a loaded act. */
    default ShieldType playerShield() {
        throw new IllegalStateException("The run has no loaded act");
    }

    /**
     * Motion for drawing the act's main player. The surface angle is clockwise in 256ths of
     * a turn, before gravity inversion. Speeds are signed 8.8, the current radius is in pixels.
     * Facing is the player's direction, independent of mapping flips on a wall or ceiling.
     * An object can drive the player with terrain movement suppressed. In that case the
     * angle can describe a scripted spin even when the airborne flag is clear. Powered
     * includes Super and Hyper forms.
     */
    @ModApi
    record PlayerMotion(int angle, int groundSpeed, int xSpeed, int ySpeed, int yRadius,
                        boolean airborne, boolean facingLeft, boolean reverseGravity,
                        boolean rolling, boolean inWater, boolean objectDriven, boolean powered) { }

    /**
     * Ask for a rolling boost during {@link RunHost#admitStep}. The request applies only
     * to this step, if admitted with controls enabled. Repeat while the button is held.
     * The player rolls along the surface or carries a rolling jump horizontally. Stock
     * solid and attack rules still apply, except that contact can shatter spikes.
     * Returns false when the player cannot boost (e.g. hurt or under scripted control).
     * Requires a loaded act without live rewind.
     */
    default boolean boostPlayer() { return false; }

    /** Read the current motion at level ready or after a step. Requires a loaded act. */
    default PlayerMotion playerMotion() {
        throw new IllegalStateException("The run has no loaded act");
    }

    /**
     * Replace just the local player's body picture, already oriented, at the native render
     * centre. The player's sprite priority, visibility, physics and touch box still apply.
     * The engine snapshots at most 96 by 96 pixels with an origin inside the picture and
     * up to 15 opaque colours plus transparency. Null, reload and run end restore native art.
     * Submit from the level-ready or step callback of an act with live rewind disabled.
     * The scene owns these pictures outside the world's rewind history.
     */
    default void setPlayerSprite(com.openggf.mods.scene.SceneSprite sprite) {
        throw new UnsupportedOperationException("This run has no player sprite presentation");
    }

    /**
     * Replace the player-facing board on a native end sign. The sign keeps its other
     * poses, pole, position and spin timing. The indexed picture uses the character
     * palette and includes the rim. Submit in a loaded act with live rewind disabled.
     * Null, reload and run end restore the character's sign independently of the body.
     */
    default void setSignpostFace(com.openggf.game.CharacterPresentation.SignFrame face) {
        throw new UnsupportedOperationException("This run has no signpost presentation");
    }

    /** The current camera's drawn world rectangle in logical pixels. */
    @ModApi
    record Viewport(int left, int top, int width, int height) { }

    /** Returns the drawn rectangle when a level camera is available. */
    default Viewport viewport() { return null; }

    /** True until the run has ended. */
    boolean isActive();

    /** Queues an external event before the next executed step; engine support is opt-in. */
    default void queueRaceEvent(RaceEvent event) { }
}
