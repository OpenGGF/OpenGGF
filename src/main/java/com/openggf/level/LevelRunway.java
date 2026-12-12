package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Objects;
import java.util.OptionalInt;

import static com.openggf.level.SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.CLEAN_ENTRY;
import static com.openggf.level.SeamlessLevelTransitionRequest.TransitionType.RELOAD_TARGET_LEVEL;

/** Level-owned runway geometry and frame-boundary command for a hosted act run. */
final class LevelRunway implements RewindSnapshottable<LevelRunway.Snapshot> {
    // Pal_FadeFromBlack (s2.asm:3275-3282) uses a $15 DBF count, for 22 steps.
    static final int DISSOLVE_FRAMES = 22;
    static final String REWIND_KEY = "hosted-runway";

    private final LevelManager manager;
    private State state = State.IDLE;
    private Arrival retryTarget;
    @RewindTransient(reason = "Host-only worker readiness is sampled again after rewind")
    private LevelPreparedLoads.EncounterTarget preparation;
    @RewindTransient(reason = "The host observes only this step's completed build")
    private LevelPreparedLoads.EncounterBuild sampledBuild;
    @RewindTransient(reason = "Availability is held through the hosted step")
    private boolean sampledAdvanceReady;
    @RewindTransient(reason = "Worker-dependent host commands cannot be replayed from a rewind snapshot")
    private Advance pendingAdvance;
    @RewindTransient(reason = "Arrival is supplied by a hosted worker-dependent command")
    private Encounter previewArrival;
    @RewindTransient(reason = "A prepared cartridge belongs to the outgoing hosted world only")
    private HostedGameHandoff gameChange;
    @RewindTransient(reason = "Draw-only resources and worker-dependent crossfade clock")
    private RunwayBackground background;
    @RewindTransient(reason = "Request identity is used only during the frame-boundary dispatch")
    private SeamlessLevelTransitionRequest dispatch;

    record Recipe(int sourceX, int sourceWidth, int left, int right, int wrapCameraX) { }

    record Encounter(int zone, int act, int centreX, int centreY, int musicId) { }

    record Strip(Recipe recipe, int period) {
        boolean contains(int x) { return x >= recipe.left() && x < recipe.right(); }
    }

    private record Advance(Encounter arrival, LevelPreparedLoads.EncounterBuild reserved) { }

    record State(Strip strip, int distance, boolean retaining, int installedAt) {
        private static final State IDLE = new State(null, 0, false, -1);
    }

    record Arrival(int centreX, int centreY, int apparentAct) { }

    record Snapshot(State phase, Arrival retryTarget, int retryZone, int retryAct) { }

    LevelRunway(LevelManager manager) { this.manager = manager; }

    void start(Recipe recipe) {
        Objects.requireNonNull(recipe, "runway");
        if (state.strip() != null || pendingAdvance != null) {
            throw new IllegalStateException("A runway or encounter advance is already active");
        }
        Level level = manager.level;
        Map map = level.getMap();
        int blockWidth = level.getChunksPerBlockSide() * Chunk.CHUNK_WIDTH;
        int period = Math.max(blockWidth, recipe.sourceWidth());
        var camera = manager.camera;
        if (recipe.left() % blockWidth != 0 || recipe.right() % blockWidth != 0
                || recipe.right() / blockWidth > map.getWidth()
                || recipe.sourceX() % Chunk.CHUNK_WIDTH != 0
                || (long) recipe.sourceX() + recipe.sourceWidth() > (long) map.getWidth() * blockWidth
                || (recipe.sourceWidth() < blockWidth
                        ? blockWidth % recipe.sourceWidth() != 0
                            || recipe.sourceX() % blockWidth + recipe.sourceWidth() > blockWidth
                        : recipe.sourceWidth() % blockWidth != 0 || recipe.sourceX() % blockWidth != 0)
                || recipe.wrapCameraX() - period < recipe.left()
                || recipe.wrapCameraX() > recipe.right() - camera.getWidth()
                || camera.getX() < recipe.left() || camera.getX() >= recipe.wrapCameraX()) {
            throw new IllegalArgumentException("Runway must enclose the live camera and a complete repeat of the source terrain");
        }
        stitch(level, recipe, blockWidth);
        state = new State(new Strip(recipe, period), 0, true, -1);
        releaseBounds();
        retireArenaObjects();
    }

    private void stitch(Level level, Recipe recipe, int blockWidth) {
        Map map = level.getMap();
        int left = recipe.left() / blockWidth;
        int columns = recipe.right() / blockWidth - left;
        int source = recipe.sourceX() / blockWidth;
        int sourceColumns = Math.max(1, recipe.sourceWidth() / blockWidth);
        int[][] cells = new int[map.getHeight()][sourceColumns];
        var replacements = new HashMap<Integer, int[]>();
        var stitchedIds = new HashMap<Integer, Integer>();
        boolean[] used = new boolean[256];
        for (byte value : map.getData()) used[Byte.toUnsignedInt(value)] = true;
        for (int y = 0; y < cells.length; y++) {
            for (int col = 0; col < sourceColumns; col++) {
                int id = Byte.toUnsignedInt(map.getValue(0, source + col, y));
                cells[y][col] = recipe.sourceWidth() == blockWidth || sourceColumns > 1 ? id
                        : stitchedIds.computeIfAbsent(id, original -> {
                            int[] block = level.getBlock(original).saveState();
                            int side = level.getChunksPerBlockSide();
                            int start = recipe.sourceX() % blockWidth / Chunk.CHUNK_WIDTH;
                            int width = recipe.sourceWidth() / Chunk.CHUNK_WIDTH;
                            for (int row = 0; row < side; row++) {
                                int offset = row * side;
                                int[] stripe = Arrays.copyOfRange(block, offset + start, offset + start + width);
                                for (int x = 0; x < side; x++) block[offset + x] = stripe[x % width];
                            }
                            for (int free = 1; free < Math.min(level.getBlockCount(), used.length); free++) {
                                if (used[free]) continue;
                                used[free] = true;
                                replacements.put(free, block);
                                return free;
                            }
                            throw new IllegalArgumentException("Runway needs more unused layout blocks for its terrain slice");
                        });
            }
        }
        GameServices.zoneLayoutMutationPipeline().queue(context -> {
            replacements.forEach(context.surface()::restoreBlockState);
            for (int y = 0; y < cells.length; y++) {
                for (int col = 0; col < columns; col++) {
                    context.surface().setBlockInMapWithoutRedraw(0, left + col, y, cells[y][col % sourceColumns]);
                }
            }
            return MutationEffects.foregroundRedraw();
        });
        manager.flushQueuedLayoutMutations();
    }

    void releaseBounds() {
        if (state.strip() == null) return;
        Recipe recipe = state.strip().recipe();
        manager.camera.setMinX((short) recipe.left());
        manager.camera.setMaxX((short) (recipe.right() - manager.camera.getWidth()));
    }

    void beforePlacement() {
        // Draw-only passes can select a reference frame out of order. Only a
        // gameplay step can finish the dissolve and retire its source texture.
        if (state.installedAt() >= 0 && opacity() == 0) state = State.IDLE;
        Strip strip = state.strip();
        if (strip == null) return;
        releaseBounds();
        retireArenaObjects();
        var camera = manager.camera;
        int beyond = camera.getX() - strip.recipe().wrapCameraX();
        if (beyond < 0) return;
        int delta = (beyond / strip.period() + 1) * strip.period();
        for (var sprite : manager.spriteManager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite player) {
                NativePositionOps.rebaseWorldX(player, -delta);
            }
        }
        camera.setXAfterRenderCopy((short) (camera.getX() - delta));
        camera.setXCopy((short) (camera.getXCopy() - delta));
        state = new State(strip, state.distance() + delta, state.retaining(), -1);
    }

    private void retireArenaObjects() {
        ObjectManagerInternalAccess.retireRunwayObjects(manager.objectManager, state.strip()::contains);
    }

    boolean excludesPlacement(int x) { return state.strip() != null && state.strip().contains(x); }
    boolean releasesLaunchArea() { return state.strip() != null || retryTarget != null; }

    void restoreRetryAct() {
        if (retryTarget != null) manager.setApparentAct(retryTarget.apparentAct());
    }

    void armRetrySpawn() {
        retirePreparation();
        if (retryTarget != null) {
            LevelSceneActAccess.prepareSpawn(manager,
                    OptionalInt.of(retryTarget.centreX()), OptionalInt.of(retryTarget.centreY()));
        }
    }

    int distance() { return state.distance(); }
    boolean retaining() { return state.retaining(); }
    boolean dissolved() { return state.installedAt() < 0 && !state.retaining(); }
    float opacity() {
        return state.installedAt() < 0 ? 0
                : Math.max(0, 1f - (manager.frameCounter - state.installedAt()) / (float) DISSOLVE_FRAMES);
    }

    boolean prepare(int zone, int act) {
        return prepare(zone, act, null);
    }

    boolean prepare(int zone, int act, Encounter arrival) {
        validateTarget(zone, act);
        if (arrival != null && state.strip() == null) return false;
        if (pendingAdvance != null || HostedGameHandoff.pending(manager) != null) return false;
        retirePreparation();
        preparation = manager.preparedLoads.prepareHostedEncounter(manager, zone, act, arrival != null);
        if (preparation == null) return false;
        previewArrival = arrival;
        state = new State(state.strip(), state.distance(), true, -1);
        return true;
    }

    boolean prepareGame(com.openggf.game.GameId game, Encounter arrival, int apparentAct, String character) {
        if (!LevelLoadPreparer.enabled() || state.strip() == null || pendingAdvance != null
                || HostedGameHandoff.pending(manager) != null) return false;
        retirePreparation();
        previewArrival = arrival;
        gameChange = new HostedGameHandoff(game, arrival, apparentAct, character);
        state = new State(state.strip(), state.distance(), true, -1);
        return true;
    }

    HostedGameHandoff gameChange() { return gameChange; }

    void sampleReadiness(boolean allowed) {
        if (preparation == null && gameChange == null) return;
        var player = manager.camera.getFocusedSprite();
        if (!allowed || player == null || player.getDead()) {
            retirePreparation();
            return;
        }
        sampledBuild = gameChange == null && pendingAdvance == null
                ? manager.preparedLoads.readyHostedEncounter(manager, preparation) : null;
        var built = gameChange != null ? gameChange.sample() : sampledBuild == null ? null : sampledBuild.build();
        if (previewArrival != null && built != null && background == null) {
            var prepared = built.runwayBackground();
            if (prepared != null) background = new RunwayBackground(manager, previewArrival, prepared);
        }
        sampledAdvanceReady = built != null && (background == null || background.complete());
    }

    boolean encounterReady() { return sampledAdvanceReady; }

    RunwayBackground background() { return background; }

    boolean advance(Encounter target) {
        Objects.requireNonNull(target, "target");
        if (gameChange != null || pendingAdvance != null || !encounterReady()
                || previewArrival != null && !previewArrival.equals(target)
                || sampledBuild.target().zone() != target.zone() || sampledBuild.target().act() != target.act()) {
            return false;
        }
        pendingAdvance = new Advance(target, sampledBuild);
        return true;
    }

    private void validateTarget(int zone, int act) {
        if (zone < 0 || zone >= manager.levels.size() || act < 0 || act >= manager.levels.get(zone).size()) {
            throw new IllegalArgumentException("Unknown encounter act");
        }
    }

    SeamlessLevelTransitionRequest takeAdvance() {
        if (pendingAdvance == null || dispatch != null) return null;
        Encounter target = pendingAdvance.arrival();
        var player = manager.camera.getFocusedSprite();
        int dx = target.centreX() - player.getCentreX();
        int dy = target.centreY() - player.getCentreY();
        dispatch = SeamlessLevelTransitionRequest.builder(RELOAD_TARGET_LEVEL)
                .targetZoneAct(target.zone(), target.act())
                .playerOffset(dx, dy).cameraOffset(dx, dy)
                .preserveOffsetCameraPosition(true).preserveLevelGamestate(true)
                .objectSurvivalPolicy(CLEAN_ENTRY).showInLevelTitleCard(false)
                .musicOverrideId(target.musicId()).build();
        return dispatch;
    }

    boolean isAdvance(SeamlessLevelTransitionRequest request) { return dispatch != null && dispatch == request; }

    LevelPreparedLoads.EncounterBuild reservedBuild(SeamlessLevelTransitionRequest request) {
        return isAdvance(request) ? pendingAdvance.reserved() : null;
    }

    void finishAdvance(SeamlessLevelTransitionRequest request) {
        var mode = SessionManager.getCurrentGameplayMode();
        mode.beginGameplayRun(mode.getRunPolicy(), request.targetZone(), request.targetAct());
        var player = manager.camera.getFocusedSprite();
        finishArrival(player.getCentreX(), player.getCentreY());
    }

    void finishArrival(int x, int y) {
        retryTarget = new Arrival(x, y, manager.getApparentAct());
        LevelSceneActAccess.prepareSpawn(manager, OptionalInt.empty(), OptionalInt.empty());
        state = new State(null, 0, false, manager.frameCounter);
    }

    @Override public String key() { return REWIND_KEY; }
    @Override public Snapshot capture() {
        var mode = SessionManager.getCurrentGameplayMode();
        return mode != null && mode.getLevelManager() == manager
                ? new Snapshot(state, retryTarget, mode.getRunZone(), mode.getRunAct())
                : new Snapshot(state, retryTarget, -1, -1);
    }

    @Override public void restore(Snapshot saved) {
        state = saved.phase();
        retryTarget = saved.retryTarget();
        retirePreparation();
        pendingAdvance = null;
        dispatch = null;
        var mode = SessionManager.getCurrentGameplayMode();
        if (saved.retryZone() >= 0 && mode != null && mode.getLevelManager() == manager && mode.getRunZone() >= 0) {
            mode.beginGameplayRun(mode.getRunPolicy(), saved.retryZone(), saved.retryAct());
        }
    }

    @Override public void resetForMissingSnapshot() {
        retryTarget = null;
        resetPhase();
        manager.spritePresentationRenderer().releaseRunwayTerrain();
    }

    void resetPhase() {
        state = State.IDLE;
        retirePreparation();
        pendingAdvance = null;
        dispatch = null;
    }

    private void retirePreparation() {
        if (preparation != null) manager.preparedLoads.retireHostedEncounter();
        preparation = null;
        if (gameChange != null) gameChange.retire();
        gameChange = null;
        sampledBuild = null;
        sampledAdvanceReady = false;
        previewArrival = null;
        if (background != null) {
            background.close();
            background = null;
        }
    }
}
