package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.mutation.LayoutMutationContext;
import com.openggf.game.mutation.LayoutMutationIntent;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Consumer;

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
    private boolean awaitingArena;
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
    @RewindTransient(reason = "Visible only while crossing a worker-prepared approach")
    RunwayApproach approach;
    @RewindTransient(reason = "The last displayed repeat belongs to the retained terrain")
    private int displayedTravel;
    @RewindTransient(reason = "Last grounded contact fixes the surface while crossing in mid-air")
    private int standingFloor;
    @RewindTransient(reason = "Detached repeating strip owned by the renderer")
    private com.openggf.level.render.PlaneRasterizer.ForegroundStrip groundImage;

    /** Include the rows below the viewport that the next camera may expose. */
    com.openggf.level.render.ZonePictureSource.Picture groundImage() {
        if (groundImage == null) {
            var recipe = state.strip().recipe();
            groundImage = new com.openggf.level.render.PlaneRasterizer.ForegroundStrip(
                    manager.level, recipe.left(), recipe.sourceWidth(), manager.cachedScreenHeight);
        }
        return groundImage.update(standingFloor, manager.camera.getYCopy(), manager.graphicsManager);
    }

    int sourcePhase() { return Math.floorMod(displayedTravel - state.strip().recipe().left(), sourcePeriod()); }

    private void rememberFloor() {
        var player = manager.camera.getFocusedSprite();
        if (player != null && !player.getAir()) standingFloor = player.getCentreY() + player.getYRadius() + 1;
    }

    int standingFloor() { return standingFloor; }

    void noteDisplayed(int cameraX) { displayedTravel = cameraX + distance(); }
    int sourcePeriod() { return state.strip().recipe().sourceWidth(); }
    @RewindTransient(reason = "Request identity is used only during the frame-boundary dispatch")
    private SeamlessLevelTransitionRequest dispatch;

    record Recipe(int sourceX, int sourceWidth, int left, int right, int wrapCameraX, int floorY) {
        Recipe(int sourceX, int sourceWidth, int left, int right, int wrapCameraX) {
            this(sourceX, sourceWidth, left, right, wrapCameraX, 0);
        }
    }

    record Encounter(int zone, int act, int centreX, int centreY, int musicId) { }

    record Strip(Recipe recipe, int period) implements java.util.function.IntPredicate {
        @Override public boolean test(int x) { return x >= recipe.left() && x < recipe.right(); }
    }

    private record Advance(Encounter arrival, LevelPreparedLoads.EncounterBuild reserved) { }

    record State(Strip strip, int distance, boolean retaining, int installedAt) {
        private static final State IDLE = new State(null, 0, false, -1);
    }

    record Arrival(int centreX, int centreY, int apparentAct) { }

    record Snapshot(State phase, Arrival retryTarget, int retryZone, int retryAct, boolean awaitingArena) {
        Snapshot(State phase, Arrival retryTarget, int retryZone, int retryAct) {
            this(phase, retryTarget, retryZone, retryAct, false);
        }
    }

    // The defeated boss can retain its ID for the whole escape. Only the
    // incoming arena may release the hold, after its actual trigger step.
    boolean onStrip() { return state.strip() != null; }
    boolean holdsClock() { return onStrip() || awaitingArena; }

    void startLinkedApproach() {
        if (onStrip() || pendingAdvance != null || awaitingArena) {
            throw new IllegalStateException("Another approach is already active");
        }
        awaitingArena = true;
    }

    void arenaTriggered() { awaitingArena = false; }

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
                || recipe.floorY() < 0 || recipe.floorY() >= map.getHeight() * blockWidth
                || recipe.floorY() % Chunk.CHUNK_WIDTH != 0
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
        groundImage = null;
        rememberFloor();
        state = new State(new Strip(recipe, period), 0, true, -1);
        releaseBounds();
        // The stitched floor now owns the whole viewport. Reprojecting the
        // departing arena's fading edge would cover the runner and the new
        // ground as the camera catches up. Sample the new bounds from scratch.
        manager.spritePresentationRenderer().boundsMask.reset();
        retireArenaObjects();
    }

    /** A byte layout has at most 256 distinct IDs. Build the whole plan
     * before publishing anything, since a short slice needs a spare block
     * for each distinct source block. Never overwrite the donor column. */
    private record StitchedGround(int left, int columns, int stride, int[] cells, int[][] blocks)
            implements LayoutMutationIntent {
        @Override public MutationEffects apply(LayoutMutationContext context) {
            var surface = context.surface();
            for (int id = 1; id < blocks.length; id++) {
                if (blocks[id] != null) surface.restoreBlockState(id, blocks[id]);
            }
            for (int row = 0; row < cells.length; row += stride) {
                for (int col = 0; col < columns; col++) {
                    surface.setBlockInMapWithoutRedraw(0, left + col, row / stride, cells[row + col % stride]);
                }
            }
            return MutationEffects.foregroundRedraw();
        }
    }

    private void stitch(Level level, Recipe recipe, int blockWidth) {
        Map map = level.getMap();
        int left = recipe.left() / blockWidth;
        int columns = recipe.right() / blockWidth - left;
        int source = recipe.sourceX() / blockWidth;
        int stride = Math.max(1, recipe.sourceWidth() / blockWidth);
        int[] cells = new int[map.getHeight() * stride];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = Byte.toUnsignedInt(map.getValue(0, source + i % stride, i / stride));
        }
        int[][] blocks = recipe.floorY() > 0 || recipe.sourceWidth() < blockWidth
                ? repeatSlice(level, recipe, blockWidth, cells) : new int[0][];
        GameServices.zoneLayoutMutationPipeline().queue(new StitchedGround(left, columns, stride, cells, blocks));
        manager.flushQueuedLayoutMutations();
    }

    private static int[][] repeatSlice(Level level, Recipe recipe, int blockWidth, int[] cells) {
        // Zero is free, -1 is in use, a positive ID is a previously prepared
        // replacement. Reuse that block wherever the original occurs.
        int[] layout = new int[1 << Byte.SIZE];
        for (byte id : level.getMap().getData()) layout[Byte.toUnsignedInt(id)] = -1;
        int[][] blocks = new int[Math.min(level.getBlockCount(), layout.length)][];
        int side = level.getChunksPerBlockSide();
        int start = recipe.sourceX() % blockWidth / Chunk.CHUNK_WIDTH;
        int width = Math.min(side, recipe.sourceWidth() / Chunk.CHUNK_WIDTH);
        int stride = Math.max(1, recipe.sourceWidth() / blockWidth);
        int free = 1;
        for (int i = 0; i < cells.length; i++) {
            int clearRows = Math.clamp(recipe.floorY() / Chunk.CHUNK_WIDTH - i / stride * side, 0, side);
            if (clearRows == side) {
                cells[i] = 0;
                continue;
            }
            if (clearRows == 0 && width == side) continue;
            int id = cells[i];
            // Only the block containing the top of the floor can have a cropped
            // variant. Never reuse that crop for a later uncut row with the same ID.
            if (clearRows != 0 || layout[id] < 0) {
                while (free < blocks.length && layout[free] != 0) free++;
                if (free == blocks.length) {
                    throw new IllegalArgumentException("Runway needs more unused layout blocks for its terrain slice");
                }
                var donor = level.getBlock(id);
                int[] block = new int[side * side];
                for (int row = clearRows; row < side; row++) {
                    for (int x = 0; x < side; x++) {
                        block[row * side + x] = donor.getChunkDesc(start + x % width, row).get();
                    }
                }
                blocks[free] = block;
                if (clearRows == 0) layout[id] = free;
                cells[i] = free++;
            } else {
                cells[i] = layout[id];
            }
        }
        return blocks;
    }

    void releaseBounds() {
        if (state.strip() == null) return;
        Recipe recipe = state.strip().recipe();
        manager.camera.setMinX((short) recipe.left());
        manager.camera.setMaxX((short) (recipe.right() - manager.camera.getWidth()));
    }

    void beforePlacement() {
        if (approach != null) approach.beforePlacement();
        // Draw-only passes can select a reference frame out of order. Only a
        // gameplay step can finish the dissolve and retire its source texture.
        if (state.installedAt() >= 0 && opacity() == 0) state = State.IDLE;
        Strip strip = state.strip();
        if (strip == null) return;
        rememberFloor();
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
        ObjectManagerInternalAccess.retireRunwayObjects(manager.objectManager, state.strip());
    }

    boolean excludesPlacement(int x) {
        return state.strip() != null && state.strip().test(x)
                || approach != null && approach.extendsGround(x);
    }
    boolean releasesLaunchArea() { return state.strip() != null || retryTarget != null; }

    void restoreRetryAct() {
        if (retryTarget != null) {
            manager.setApparentAct(retryTarget.apparentAct());
            awaitingArena = true;
        }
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

    boolean prepareGame(com.openggf.game.GameId game, Encounter arrival, int apparentAct, String character,
                        Consumer<WorldSession> prepareInput) {
        if (!LevelLoadPreparer.enabled() || state.strip() == null || pendingAdvance != null
                || HostedGameHandoff.pending(manager) != null) return false;
        retirePreparation();
        previewArrival = arrival;
        gameChange = new HostedGameHandoff(game, arrival, apparentAct, character, prepareInput);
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
        if (gameChange == null && previewArrival != null && built != null && background == null) {
            var prepared = built.runwayBackground();
            if (prepared != null) background = new RunwayBackground(manager, previewArrival, prepared);
        }
        // Observe the native running cycle even on a slow build. Acceptance
        // can be deferred by complete strides, never by part of a stride.
        boolean stride = gameChange == null || gameChange.departureStride(player);
        sampledAdvanceReady = built != null && stride && (background == null || background.complete());
        if (sampledAdvanceReady && gameChange != null) gameChange.resumeReservation();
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

    void finishTrack(int x, int y) {
        finishArrival(x, y);
        state = State.IDLE;
    }

    void finishArrival(int x, int y) {
        awaitingArena = true;
        retryTarget = new Arrival(x, y, manager.getApparentAct());
        LevelSceneActAccess.prepareSpawn(manager, OptionalInt.empty(), OptionalInt.empty());
        state = new State(null, 0, false, manager.frameCounter);
    }

    @Override public String key() { return REWIND_KEY; }
    @Override public Snapshot capture() {
        var mode = SessionManager.getCurrentGameplayMode();
        return mode != null && mode.getLevelManager() == manager
                ? new Snapshot(state, retryTarget, mode.getRunZone(), mode.getRunAct(), awaitingArena)
                : new Snapshot(state, retryTarget, -1, -1, awaitingArena);
    }

    @Override public void restore(Snapshot saved) {
        state = saved.phase();
        awaitingArena = saved.awaitingArena();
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
        awaitingArena = false;
        approach = null;
        standingFloor = 0;
        groundImage = null;
        state = State.IDLE;
        retirePreparation();
        pendingAdvance = null;
        dispatch = null;
    }

    private void retirePreparation() {
        if (preparation != null) manager.preparedLoads.retireHostedEncounter();
        preparation = null;
        if (gameChange != null) {
            gameChange.retire();
            manager.spritePresentationRenderer().releaseRunwayTerrain();
        }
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
