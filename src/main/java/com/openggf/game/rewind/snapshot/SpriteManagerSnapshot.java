package com.openggf.game.rewind.snapshot;

import com.openggf.level.objects.PerObjectRewindSnapshot;

import java.util.Map;

/**
 * Snapshot of {@link com.openggf.sprites.managers.SpriteManager}'s
 * gameplay-relevant runtime state — the per-sprite captures keyed by
 * sprite code and the manager's own per-frame counter.
 *
 * <p>SpriteManager.frameCounter is incremented every {@code stepFrame} and
 * passed into {@code SidekickCpuController.update(frameCount)} and the
 * per-sprite {@code AnimationManager.update(frameCount)}. Without
 * snapshotting it, the post-restore counter remains at the live (post-
 * forward-run) value, causing CPU-controller {@code frameCounter} fields
 * to read the wrong absolute frame on the very first replay step. Same
 * cumulative-counter pattern as {@code LevelManager.frameCounter}, which
 * is already snapshotted via {@link LevelSnapshot}.
 *
 * <p>{@code teamRoles} records the Heroes-mode team roles (which body leads, the follower
 * chain, which bodies carry a CPU controller and the buffered switch request). The restore
 * re-applies them before the per-sprite state so CPU state always lands on a live
 * controller. {@code null} means the snapshot predates role capture and restores nothing.
 */
@com.openggf.game.ModApi
public record SpriteManagerSnapshot(
        int frameCounter,
        SpriteEntry[] sprites,
        TeamRoles teamRoles) {

    public SpriteManagerSnapshot {
        sprites = sprites == null ? new SpriteEntry[0] : sprites.clone();
    }

    /** Compatibility construction without team roles. */
    public SpriteManagerSnapshot(int frameCounter, SpriteEntry[] sprites) {
        this(frameCounter, sprites, null);
    }

    public SpriteManagerSnapshot(int frameCounter, Map<String, PerObjectRewindSnapshot> sprites) {
        this(frameCounter, sprites.entrySet().stream()
                .map(entry -> new SpriteEntry(entry.getKey(), entry.getValue()))
                .toArray(SpriteEntry[]::new), null);
    }

    @com.openggf.game.ModApi
    public record SpriteEntry(String code, PerObjectRewindSnapshot state) {}

    /**
     * Heroes-mode team roles by sprite code.
     *
     * @param leaderCode       the switched controlled leader, or {@code null} while the built-in
     *                         main leads
     * @param followerCodes    follower chain order, first follower first
     * @param controllerCodes  bodies with an attached CPU controller
     * @param pendingDirection buffered switch request: -1 back, +1 forward, 0 none
     * @param pendingFrames    frames the buffered request may still wait
     */
    @com.openggf.game.ModApi
    public record TeamRoles(String leaderCode, String[] followerCodes, String[] controllerCodes,
                            int pendingDirection, int pendingFrames) {
        public TeamRoles {
            followerCodes = followerCodes == null ? new String[0] : followerCodes.clone();
            controllerCodes = controllerCodes == null ? new String[0] : controllerCodes.clone();
        }

        @Override
        public String[] followerCodes() {
            return followerCodes.clone();
        }

        @Override
        public String[] controllerCodes() {
            return controllerCodes.clone();
        }
    }
}
