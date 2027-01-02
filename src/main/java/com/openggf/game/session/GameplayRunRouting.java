package com.openggf.game.session;

import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.level.objects.ObjectServices;

import java.util.function.Consumer;

/**
 * Transition decisions derived from the session's {@link GameplayRunPolicy}. Kept out of
 * {@code GameLoop} so the branching is unit-testable without booting the engine.
 */
public final class GameplayRunRouting {
    private GameplayRunRouting() {
    }

    /** The current gameplay session's run policy, or the stock policy outside a session. */
    public static GameplayRunPolicy currentPolicy() {
        GameplayModeContext session = SessionManager.getCurrentGameplayMode();
        return session != null ? session.getRunPolicy() : GameplayRunPolicy.stock();
    }

    /**
     * Keep the simulation published for racing build 0.8.20261225. The attempt verifier
     * restores either fast restart policy directly, without a scene. Boss Rush and
     * practice scenes can use those same policies without recording a race. The
     * challenge worker owns live input exclusively under a stock policy.
     */
    public static boolean usesPublishedRacingBehaviour(ObjectServices services) {
        var world = services.worldSession();
        if (world != null && world.exclusiveLiveInput) return true;
        return (world == null || !world.ordinarySceneRun)
                && services.runPolicy().deathRestart() != GameplayRunPolicy.DeathRestart.STOCK;
    }

    /**
     * Select the original simulation for the lifetime of this recording's world.
     * OpenGGF recordings also use BK2 input, so the replay launcher owns this
     * decision, independently of input format and hardware timing admission.
     */
    public static void beginOriginalRecordingReplay(WorldSession world) {
        world.originalRecordingReplay = true;
    }

    public static boolean usesOriginalCutsceneBehaviour(ObjectServices services) {
        var world = services.worldSession();
        return (world != null && world.originalRecordingReplay) || usesPublishedRacingBehaviour(services);
    }

    /** Keep both ends of a recorded run and published attempts on the same touch rules. */
    public static boolean usesLegacyPartnerTouches(ObjectServices services) {
        if (services == null) return false;
        var world = services.worldSession();
        return (world != null && (world.userRecording || world.originalRecordingReplay))
                || usesPublishedRacingBehaviour(services);
    }

    /** Both ends of an OpenGGF movie must use the level limits of existing recordings. */
    public static void beginUserRecording(WorldSession world) {
        world.userRecording = true;
    }

    /** Keep the published camera timing for hosted attempts (including Boss Rush
     * and ghosts), their verifier, the challenge worker and stored movies. */
    public static boolean usesLegacyLevelLimits() {
        return usesPublishedRunRules();
    }

    /** Hosted runs, their verifiers and movies must keep the simulation they were recorded with. */
    public static boolean usesPublishedRunRules() {
        return usesPublishedRunRules(true);
    }

    /**
     * Races and movies keep the event gates they ran with. A scene that places its
     * runner at a boss stores no inputs to replay, so its gates can follow the picture.
     */
    public static boolean usesPublishedEventGates(boolean positionedFight) {
        return positionedFight ? usesPublishedAttemptOrMovieRules() : usesPublishedRunRules();
    }

    /** Ordinary hosted fights can use current rules unless an input recording owns the run. */
    public static boolean usesPublishedAttemptOrMovieRules() {
        if (!usesPublishedRunRules()) return false;
        var world = SessionManager.getCurrentGameplayMode().getWorldSession();
        return !world.ordinarySceneRun || world.exclusiveLiveInput
                || world.userRecording || world.originalRecordingReplay;
    }

    /**
     * Original-game movies use the shipped wall check. OpenGGF capture and playback
     * both set userRecording and keep their published collision behaviour.
     */
    public static boolean usesLegacyGroundWallCheck() {
        return usesPublishedRunRules(false);
    }

    private static boolean usesPublishedRunRules(boolean includeOriginalMovies) {
        var mode = SessionManager.getCurrentGameplayMode();
        if (mode == null) return false;
        var world = mode.getWorldSession();
        return mode.getRunZone() >= 0 || mode.getRunPolicy().returnsToHostOnActCompletion()
                || world.exclusiveLiveInput || world.userRecording
                || (includeOriginalMovies && world.originalRecordingReplay);
    }

    /** Capture the host before a cartridge change. The worker must not read the live world. */
    public static Consumer<WorldSession> carrySceneRun(WorldSession source) {
        boolean ordinarySceneRun = source.ordinarySceneRun;
        return next -> next.ordinarySceneRun = ordinarySceneRun;
    }

    public static boolean endsRunOnSeamlessTransition(GameplayModeContext run,
                                                      SeamlessLevelTransitionRequest request) {
        return run != null
                && !com.openggf.level.LevelFrameRuntimeAccess.isEncounterAdvance(run.getLevelManager(), request)
                && endsRunOnSeamlessTransition(run.getRunPolicy(), run.getRunZone(), run.getRunAct(),
                        request.type(), request.targetZone(), request.targetAct());
    }

    /**
     * An S3K seamless request ends a host-returning run only when it is a cross-act advance:
     * a {@code RELOAD_TARGET_LEVEL} whose target differs from the act the run started in.
     * Mid-act sequences ({@code MUTATE_ONLY}, {@code RELOAD_SAME_LEVEL}, or a reload that
     * targets the run's own act) stay with the ordinary transition path.
     */
    public static boolean endsRunOnSeamlessTransition(GameplayRunPolicy policy, int runZone, int runAct,
                                                      SeamlessLevelTransitionRequest.TransitionType type,
                                                      int targetZone, int targetAct) {
        if (policy == null || !policy.returnsToHostOnActCompletion()
                || type != SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL
                || runZone < 0) {
            return false;
        }
        return targetZone != runZone || targetAct != runAct;
    }
}
