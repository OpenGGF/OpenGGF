package com.openggf.level;

import com.openggf.TraceSessionLauncher;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.ArenaMaskState;
import com.openggf.graphics.SpriteMotionProjection.Offset;
import com.openggf.sprites.managers.RightBoundary;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.HashMap;
import java.util.Map;

/** Continue the picture of a departing team beyond the native player clamp.
 * The real slots, camera, collision sensors and results clock stay where they are. */
final class ActEndRunOff implements RewindSnapshottable<ActEndRunOff.State> {
    static final String KEY = "act-end-run-off";
    record Origin(int x, int y) { }
    record State(int frame, int speed, Map<String, Origin> origins) { }
    private static final State IDLE = new State(0, 0, Map.of());
    private State state = IDLE;

    void prepare(LevelManager level, SpriteManager sprites) {
        var game = level.boundaryGameState();
        if (CameraPresentationAccess.width(level.camera) <= ArenaMaskState.NATIVE_WIDTH
                || game == null || !(game.isActCompletionSignalActive() || game.isEndOfLevelActive())
                || sprites == null || level.gameModule == null || !campaign(level)) {
            reset();
            return;
        }

        var leader = sprites.getMainPlayable();
        // A scripted victory pose can still have Right in the controller history.
        if (leader == null || leader.getDead() || leader.isObjectControlled()) {
            reset();
            return;
        }
        var rules = level.gameModule.getPolicies().rules().playerMovement().levelBoundary();
        boolean locked = rules.lockUsesScreenLockFlag() ? game.isScreenLocked() : game.isBossFightActive();
        int wall = RightBoundary.compute(level.camera.getMaxX(), ArenaMaskState.NATIVE_WIDTH,
                rules.rightEdgeInset(), rules.rightEdgeExtension(), rules.rightStrict() || locked || game.isEndOfLevelActive());
        if (leader.getCentreX() != (short) wall) {
            reset();
            return;
        }
        if (state != IDLE || leader.getAir()
                || !(leader.isRightPressed() || leader.isForceInputRight())) return;

        // The clamp has already cleared both speed words. Draw at running speed,
        // keeping each runner's separation and height without sampling any more terrain.
        var origins = new HashMap<String, Origin>();
        remember(origins, leader);
        for (var partner : sprites.getSidekicks()) remember(origins, partner);
        state = new State(level.getFrameCounter(), Math.max(1, leader.getMax() >> 8), Map.copyOf(origins));
    }

    private static boolean campaign(LevelManager level) {
        var mode = SessionManager.getCurrentGameplayMode();
        return mode != null && mode.getLevelManager() == level && mode.getRunZone() < 0
                && !level.runPolicy().returnsToHostOnActCompletion()
                && TraceSessionLauncher.active() == null && mode.traceRunFrameDriver().isEmpty();
    }

    private static void remember(Map<String, Origin> origins, AbstractPlayableSprite player) {
        origins.put(player.getCode(), new Origin(player.getCentreX(), player.getCentreY()));
    }

    Offset offset(AbstractPlayableSprite player, int frame) {
        if (state == IDLE) return Offset.ZERO;
        var origin = state.origins().get(player.getCode());
        if (origin == null) return Offset.ZERO;
        int travel = (frame - state.frame()) * state.speed();
        return new Offset(origin.x() + travel - player.getCentreX(), origin.y() - player.getCentreY());
    }

    void reset() { state = IDLE; }
    @Override public String key() { return KEY; }
    @Override public State capture() { return state; }
    @Override public void restore(State snapshot) { state = snapshot; }
    @Override public void resetForMissingSnapshot() { reset(); }
}
