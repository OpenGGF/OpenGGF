package com.openggf.level;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.GameServices;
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
    @RewindTransient(reason = "The hosted launcher arms a positioned start before loading the level")
    boolean positionedEntry;

    boolean enteringEncounter() {
        return positionedEntry || retryTarget != null || manager.preparedLoads.assemblingHostedEntry();
    }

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
    @RewindTransient(reason = "An exit extension belongs to an encounter without live rewind")
    private Exit extension;
    private record Exit(Strip terrain, int nativeEnd) { }
    @RewindTransient(reason = "The hosted controller owns the choice window and its detached runner")
    RunwayStop stop;
    @RewindTransient(reason = "The last displayed repeat belongs to the retained terrain")
    private int displayedTravel;
    private int standingFloor;
    @RewindTransient(reason = "The retained picture chooses its drawing origin again after restore")
    private int retainedRow;
    RunwayBank bank;
    @RewindTransient(reason = "Detached repeating strip owned by the renderer")
    private com.openggf.level.render.PlaneRasterizer.ForegroundStrip groundImage;

    /** Include the rows below the viewport that the next camera may expose. */
    com.openggf.level.render.ZonePictureSource.Picture retainGround(int cameraX, int cameraY, int[] horizontal) {
        displayedTravel = cameraX + distance();
        if (groundImage == null) {
            var recipe = state.strip().recipe();
            // Legacy runways omit the row. Freeze their first contact too,
            // or the next incline can restart every partially seeded draw.
            retainedRow = groundRow();
            groundImage = new com.openggf.level.render.PlaneRasterizer.ForegroundStrip(
                    manager.level, recipe.left(), recipe.sourceWidth(), manager.cachedScreenHeight, state.strip()::blockAt);
        }
        return groundImage.stage(groundRow(), cameraY, manager.graphicsManager,
                waterline(), cameraX, horizontal);
    }

    boolean canCaptureSky() {
        return groundImage != null && groundImage.rowsSeeded();
    }

    com.openggf.level.render.ZonePictureSource.Picture groundImage() {
        return groundImage.current();
    }

    int waterline() {
        int zone = manager.getFeatureZoneId(), act = manager.getFeatureActId();
        return manager.waterSystem.hasWater(zone, act) && !manager.shouldSuppressUnderwaterPalette(zone, act)
                && manager.graphicsManager.getUnderwaterPaletteTextureId() != null
                ? manager.waterSystem.getVisualWaterLevelY(zone, act) : Integer.MAX_VALUE;
    }

    // The retained pixels have a fixed origin. Only the actor follows
    // the two foot sensors through a dip in the same native block.
    int groundRow() {
        if (groundImage != null) return retainedRow;
        int row = state.strip().recipe().floorY();
        return row == 0 ? standingFloor : row;
    }

    int displayedFloor() { return groundImage.visibleFloor(); }

    int sourcePhase() { return Math.floorMod(displayedTravel - state.strip().recipe().left(), sourcePeriod()); }

    private void rememberFloor() {
        var player = manager.camera.getFocusedSprite();
        if (player != null && !player.getAir() && !player.isOnObject()) {
            standingFloor = player.getCentreY() + player.getYRadius() + 1;
        }
    }

    int standingFloor() { return standingFloor; }

    int sourcePeriod() { return state.strip().recipe().sourceWidth(); }
    @RewindTransient(reason = "Request identity is used only during the frame-boundary dispatch")
    private SeamlessLevelTransitionRequest dispatch;

    record Recipe(int sourceX, int sourceWidth, int left, int right, int wrapCameraX, int floorY) {
        Recipe(int sourceX, int sourceWidth, int left, int right, int wrapCameraX) {
            this(sourceX, sourceWidth, left, right, wrapCameraX, 0);
        }
    }

    record Encounter(int zone, int act, int centreX, int centreY, int musicId, int leadIn) {
        Encounter(int zone, int act, int centreX, int centreY, int musicId) {
            this(zone, act, centreX, centreY, musicId, 0);
        }

        int entranceX() { return Math.floorDiv(centreX, Chunk.CHUNK_WIDTH) * Chunk.CHUNK_WIDTH; }
        int joinX() { return entranceX() - leadIn; }
    }

    /**
     * A detached period is immutable once published. The map may have all 256
     * block numbers in use. A slice cannot borrow a number even temporarily
     * because a distant block may also be visible on the other plane.
     */
    record Strip(Recipe recipe, int period, Block[] blocks, int side) implements java.util.function.IntPredicate {
        @Override public boolean test(int x) { return x >= recipe.left() && x < recipe.right(); }

        Block blockAt(int x, int y) {
            if (!test(x) || y < 0) return null;
            int size = side * Chunk.CHUNK_WIDTH;
            int row = y / size;
            int stride = period / size;
            if (row >= blocks.length / stride) return null;
            return blocks[row * stride + (x - recipe.left()) / size % stride];
        }

        ChunkDesc chunkAt(int x, int y) {
            Block block = blockAt(x, y);
            return block == null ? null : block.getChunkDesc(x / Chunk.CHUNK_WIDTH % side,
                    y / Chunk.CHUNK_HEIGHT % side);
        }
    }

    boolean replacesForeground(int x) {
        return stripAt((byte) 0, x) != null || approach != null && approach.extendsGround(x);
    }

    Strip stripAt(byte layer, int x) {
        Strip strip = foregroundStrip();
        return layer == 0 && strip != null && strip.test(x)
                && (approach == null || x >= approach.joinX || showingLinkedStop()) ? strip : null;
    }

    private record Advance(Encounter arrival, LevelPreparedLoads.EncounterBuild reserved) { }

    record State(Strip strip, int distance, boolean retaining, int installedAt) {
        private static final State IDLE = new State(null, 0, false, -1);
    }

    record Arrival(int centreX, int centreY, int apparentAct) { }

    record Snapshot(State phase, Arrival retryTarget, int retryZone, int retryAct, boolean awaitingArena,
                    RunwayBank bank, int standingFloor) {
        Snapshot(State phase, Arrival retryTarget, int retryZone, int retryAct) {
            this(phase, retryTarget, retryZone, retryAct, false, null, 0);
        }
    }

    boolean showingLinkedStop() { return stop != null && stop.linked(); }

    Strip foregroundStrip() {
        if (showingLinkedStop()) return stop.terrain();
        if (extension != null) return extension.terrain();
        if (approach != null) return approach.arenaOwnsRoom() ? null : approach.leadIn;
        return state.strip();
    }

    RunwayStop openStop(int bankX, int bankRow) {
        if (stop != null || pendingAdvance != null || HostedGameHandoff.pending(manager) != null) {
            throw new IllegalStateException("Runway stop or advance already in progress");
        }
        if (onStrip() && bankX == -1 && bankRow == -1) {
            stop = new RunwayStop(manager, state.strip());
            // A fixed floor can retain Scroll_lock (loc_7F2DC (sonic3k.asm:169851-169857)).
            // Follow the runner through the stop and on to the next approach.
            manager.camera.setScrollLocked(false);
            releaseBounds();
        } else if (!onStrip() && awaitingArena && bankX >= 0 && bankRow >= 0) {
            stop = new RunwayStop(manager, bankX, bankRow);
        } else {
            throw new IllegalStateException("Stop requires a live runway or a held linked approach");
        }
        sampledAdvanceReady = false;
        return stop;
    }

    void closeStop() {
        if (stop == null) return;
        stop.restoreCameraBounds();
        disposeStop();
        releaseBounds();
    }

    // A load or rewind already owns the new camera boundaries.
    private void disposeStop() {
        var closing = stop;
        stop = null;
        if (closing != null) closing.dispose();
    }

    // The defeated boss can retain its ID for the whole escape. Only the
    // incoming arena may release the hold, after its actual trigger step.
    boolean onStrip() { return state.strip() != null; }
    boolean extendingExit() { return extension != null; }
    boolean holdsClock() { return onStrip() || awaitingArena; }

    void startLinkedApproach() {
        if (onStrip() || pendingAdvance != null || awaitingArena) {
            throw new IllegalStateException("Another approach is already active");
        }
        awaitingArena = true;
    }

    void arenaTriggered() {
        boolean returnsRoom = awaitingArena && approach != null;
        awaitingArena = false;
        if (returnsRoom && approach.arenaOwnsRoom()) {
            // The placement cursors have already passed the covered part of the
            // room. Revisit it once, keeping the live boss and its children.
            ObjectManagerInternalAccess.refreshPlacementAfterRelocation(manager.objectManager);
            GameServices.zoneLayoutMutationPipeline().queue(context -> MutationEffects.foregroundRedraw());
        }
    }
    /** The arrival has yet to run its destination's arena trigger. */
    boolean awaitingArena() { return awaitingArena; }

    LevelRunway(LevelManager manager) { this.manager = manager; }

    /** Join at a whole column so the approaching camera sees the same
     * ground the runner will stand on. The escape still updates every
     * object and widens the camera bounds on its ordinary schedule. */
    void extend(Recipe recipe) {
        if (state.strip() != null || stop != null || extension != null || pendingAdvance != null) {
            throw new IllegalStateException("Another runway is already active");
        }
        var level = manager.level;
        int size = level.getBlockPixelSize();
        if (recipe.sourceWidth() != size || recipe.sourceX() % size != 0
                || recipe.left() % size != 0 || recipe.right() % size != 0
                || recipe.left() < 0 || recipe.left() >= recipe.right()
                || recipe.right() / size > level.getMap().getWidth()
                || recipe.floorY() % Chunk.CHUNK_HEIGHT != 0
                || recipe.floorY() >= level.getMap().getHeight() * size
                || recipe.sourceX() / size >= level.getMap().getWidth()) {
            throw new IllegalArgumentException("Exit extension requires a whole native bank");
        }
        var exit = stitch(level, recipe, size);
        GameServices.zoneLayoutMutationPipeline().queue(context -> {
            extension = new Exit(exit, recipe.left());
            return MutationEffects.foregroundRedraw();
        });
        manager.flushQueuedLayoutMutations();
    }

    void start(Recipe recipe) {
        Objects.requireNonNull(recipe, "runway");
        if (state.strip() != null || pendingAdvance != null || stop != null) {
            throw new IllegalStateException("A runway or encounter advance is already active");
        }
        Level level = manager.level;
        Map map = level.getMap();
        int blockWidth = level.getChunksPerBlockSide() * Chunk.CHUNK_WIDTH;
        int period = Math.max(blockWidth, recipe.sourceWidth());
        var camera = manager.camera;
        var module = manager.activeGameModule();
        var encounter = module != null && module.getLevelEventProvider() instanceof
                com.openggf.game.internal.HostedEncounterEntry entry ? entry : null;
        var platform = encounter == null ? OptionalInt.empty() : encounter.scrollingPlatformLayer();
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
                || camera.getX() < recipe.left() || (platform.isEmpty() && camera.getX() >= recipe.right())) {
            throw new IllegalArgumentException("Runway must enclose the live camera and a complete repeat of the source terrain");
        }
        var strip = stitch(level, recipe, period, platform.orElse(0));
        var player = camera.getFocusedSprite();
        int topBit = player == null ? 0x0C : player.getTopSolidBit();
        bank = platform.isPresent() ? null : RunwayBank.of(manager, strip, topBit);
        GameServices.zoneLayoutMutationPipeline().queue(context -> {
            approach = null;
            state = new State(strip, 0, true, -1);
            return MutationEffects.foregroundRedraw();
        });
        manager.flushQueuedLayoutMutations();
        groundImage = null;
        // Airborne defeats can open the runway before the first foot contact.
        // Read the donor's actual top surface so the retained floor is valid
        // even while the player is still flying or falling toward that floor.
        standingFloor = platform.isPresent() ? recipe.floorY() : initialSurface(strip, topBit);
        if (platform.isPresent()) camera.setScrollLocked(false);
        // A moving arena can finish beyond the physical map. Rebase its
        // camera and riders before testing any position against the strip.
        wrapCameraAndPlayers(strip);
        if (player != null && strip.test(player.getCentreX()) && !player.getDead()) {
            if (bank != null) standingFloor = bank.surface(player.getCentreX() - recipe.left(), player.getXRadius());
            int centre = standingFloor - player.getYRadius() - 1;
            if (player.isOnObject()) {
                // A raised platform retires with the arena.
                manager.objectManager.clearRidingObject(player);
                player.setOnObject(false);
                player.setPushing(false);
                if (recipe.floorY() == 0 || player.getCentreY() < centre) player.setAir(true);
            }
            // The old ground can have broken away during the fight. Never
            // trap the player below the replacement's one-way surface.
            if (recipe.floorY() > 0 && player.getCentreY() > centre) {
                NativePositionOps.writeYPosResetSubpixel(player, centre);
                if (player.getYSpeed() > 0) player.setYSpeed((short) 0);
            }
        }
        rememberFloor();
        releaseBounds();
        // The stitched floor now owns the whole viewport. Reprojecting the
        // departing arena's fading edge would cover the runner and the new
        // ground as the camera catches up. Sample the new bounds from scratch.
        NativeViewportFraming.leaveArena(manager.camera);
        manager.spritePresentationRenderer().boundsMask.reset();
        // The moving room, including its children outside the finite map,
        // has retired. Only the platform and carried effects remain live.
        ObjectManagerInternalAccess.retireRunwayObjects(manager.objectManager, platform.isPresent() ? x -> true : strip);
        if (encounter != null) encounter.restoreRunwayArt();
    }

    private int initialSurface(Strip strip, int topBit) {
        int y = strip.recipe().floorY();
        var desc = strip.chunkAt(strip.recipe().left(), y);
        var solid = manager.getSolidTileForChunkDesc(desc, topBit);
        if (solid == null) return y;
        int height = solid.getHeightAt((byte) (desc.getHFlip() ? Chunk.CHUNK_WIDTH - 1 : 0));
        return height > 0 ? y + Chunk.CHUNK_HEIGHT - height : y;
    }

    /** Build a single shared period for level drawing, retained pixels and floor sensors. */
    static Strip stitch(Level level, Recipe recipe, int period) {
        return stitch(level, recipe, period, 0);
    }

    /** Keep the complete native bank, including the non-solid rows above
     * its surface (grass, flowers, railings and tree trunks). Stop at a
     * separate storey or ceiling. Never cut through the floor's art. */
    private static int clearance(Level level, Recipe recipe, int layer, int size) {
        // The scrolling platform shares its plane with the distant sky.
        // Only its deck moves with the runner.
        if (layer != 0) return recipe.floorY() / Chunk.CHUNK_HEIGHT;
        for (int y = recipe.floorY() - Chunk.CHUNK_HEIGHT; y >= 0; y -= Chunk.CHUNK_HEIGHT) {
            boolean connected = false;
            int row = y % size / Chunk.CHUNK_HEIGHT;
            for (int x = recipe.sourceX(); x < recipe.sourceX() + recipe.sourceWidth(); x += Chunk.CHUNK_WIDTH) {
                int id = level.getMap().getValue(layer, x / size, y / size) & 0xff;
                var cell = level.getBlock(id).getChunkDesc(x % size / Chunk.CHUNK_WIDTH, row);
                if (cell.getChunkIndex() == 0) continue;
                connected = true;
                // loc_1E7F0 (s2.asm:43431-43435) skips shape zero. Emerald
                // Hill sets solidity bits even on the palms above the capsule.
                var chunk = level.getChunk(cell.getChunkIndex());
                if (chunk == null) continue;
                if (cell.hasPrimarySolidity() && chunk.getSolidTileIndex() != 0
                        || cell.hasSecondarySolidity() && chunk.getSolidTileAltIndex() != 0) {
                    return y / Chunk.CHUNK_HEIGHT + 1;
                }
            }
            if (!connected) return y / Chunk.CHUNK_HEIGHT + 1;
        }
        return 0;
    }

    static Strip stitch(Level level, Recipe recipe, int period, int layer) {
        int side = level.getChunksPerBlockSide();
        int size = side * Chunk.CHUNK_WIDTH;
        int stride = period / size;
        int source = recipe.sourceX() / size;
        int start = recipe.sourceX() % size / Chunk.CHUNK_WIDTH;
        int width = Math.min(side, recipe.sourceWidth() / Chunk.CHUNK_WIDTH);
        Block[] blocks = new Block[level.getLayerHeightBlocks(0) * stride];
        int cutoff = clearance(level, recipe, layer, size);
        Block blank = null;
        for (int i = 0; i < blocks.length; i++) {
            int row = i / stride;
            int clear = Math.clamp(cutoff - row * side, 0, side);
            if (clear == side) {
                if (blank == null) blank = new Block(side);
                blocks[i] = blank;
                continue;
            }
            int id = Byte.toUnsignedInt(level.getMap().getValue(layer, source + i % stride, row));
            Block donor = level.getBlock(id);
            // Whole catalogue banks usually have empty space above
            // them. Keep their original block and both collision paths.
            if (width == side && emptyAbove(donor, side, clear)) {
                blocks[i] = donor;
                continue;
            }
            var repeated = new Block(side);
            for (int y = clear; y < side; y++) {
                for (int x = 0; x < side; x++) {
                    repeated.setChunkDesc(x, y, donor.getChunkDesc(start + x % width, y));
                }
            }
            blocks[i] = repeated;
        }
        return new Strip(recipe, period, blocks, side);
    }

    private static boolean emptyAbove(Block block, int side, int rows) {
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < side; x++) {
                if (block.getChunkDesc(x, y).get() != 0) return false;
            }
        }
        return true;
    }

    void releaseBounds() {
        if (state.strip() == null) return;
        Recipe recipe = state.strip().recipe();
        manager.camera.setMinX((short) recipe.left());
        // The movement wall is relative to the native window. At 32:9 the
        // runner would hit it before the camera could reach the first wrap.
        int width = manager.camera.getWidth();
        manager.camera.setMaxX((short) NativeViewportFraming.nativeLeft(recipe.right() - width, width));
        if (stop != null) stop.applyBounds();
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
        wrapCameraAndPlayers(strip);
    }

    private void wrapCameraAndPlayers(Strip strip) {
        var camera = manager.camera;
        // Keep the previously visible native columns until they have
        // scrolled off on the left, even if the regular wrap is earlier.
        if (extension != null) {
            if (camera.getX() >= extension.nativeEnd()) extension = null;
            else if (camera.getX() < strip.recipe().right() - camera.getWidth()) return;
        }
        int beyond = camera.getX() - strip.recipe().wrapCameraX();
        if (beyond < 0) return;
        int delta = (beyond / strip.period() + 1) * strip.period();
        if (extension != null) extension = shiftExit(strip, delta);
        for (var sprite : manager.spriteManager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite player) {
                NativePositionOps.rebaseWorldX(player, -delta);
            }
        }
        for (var object : manager.objectManager.getActiveObjects()) {
            if (object instanceof com.openggf.game.internal.HostedEncounterEntry.CarriedEffect effect) {
                effect.rebaseWorldX(-delta);
            }
        }
        camera.setXAfterRenderCopy((short) (camera.getX() - delta));
        camera.setXCopy((short) (camera.getXCopy() - delta));
        state = new State(strip, state.distance() + delta, state.retaining(), -1);
        if (stop != null) {
            stop.shift(-delta);
            stop.applyBounds();
        }
    }

    // When the map ends less than a screen past the join, rebase the
    // remaining native columns with the runner. Reuse the decoded blocks
    // and switch to the ordinary repeat once the join has scrolled away.
    private Exit shiftExit(Strip strip, int delta) {
        var recipe = strip.recipe();
        int size = strip.side() * Chunk.CHUNK_WIDTH;
        int span = recipe.right() - recipe.left();
        int stride = span / size;
        int end = extension.nativeEnd() - delta;
        var blocks = new Block[manager.level.getLayerHeightBlocks(0) * stride];
        for (int i = 0; i < blocks.length; i++) {
            int x = recipe.left() + i % stride * size;
            int y = i / stride * size;
            blocks[i] = x < end ? manager.getBlockAtPosition((byte) 0, x + delta, y) : strip.blockAt(x, y);
        }
        return new Exit(new Strip(recipe, span, blocks, strip.side()), end);
    }

    private void retireArenaObjects() {
        ObjectManagerInternalAccess.retireRunwayObjects(manager.objectManager, state.strip());
    }

    // Only defer placements. A live child can belong to the incoming
    // boss even while it overlaps the runway (Wing Fortress's laser wall).
    boolean excludesPlacement(int x) {
        return state.strip() != null && state.strip().test(x)
                || extension != null && extension.terrain().test(x)
                || manager.preparedLoads.defersApproachPlacement(x)
                || approach != null && approach.extendsGround(x);
    }
    boolean releasesLaunchArea() { return state.strip() != null || retryTarget != null; }

    void restoreRetryAct() {
        if (retryTarget != null) {
            LevelFrameRuntimeAccess.prepareEncounterEntry(manager, retryTarget.apparentAct(),
                    retryTarget.centreX(), retryTarget.centreY());
            awaitingArena = true;
        }
    }

    void armRetrySpawn() {
        closeStop();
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
        // Keep preparing and observing movement while the room is open.
        // Only a step that started outside the room may reserve a transfer.
        sampledAdvanceReady = stop == null && extension == null && built != null && stride
                && (background == null || background.complete());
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
        if (approach != null) approach.arrive();
        retryTarget = new Arrival(x, y, manager.getApparentAct());
        LevelSceneActAccess.prepareSpawn(manager, OptionalInt.empty(), OptionalInt.empty());
        state = new State(null, 0, false, manager.frameCounter);
    }

    @Override public String key() { return REWIND_KEY; }
    @Override public Snapshot capture() {
        var mode = SessionManager.getCurrentGameplayMode();
        return mode != null && mode.getLevelManager() == manager
                ? new Snapshot(state, retryTarget, mode.getRunZone(), mode.getRunAct(), awaitingArena, bank, standingFloor)
                : new Snapshot(state, retryTarget, -1, -1, awaitingArena, bank, standingFloor);
    }

    @Override public void restore(Snapshot saved) {
        disposeStop();
        state = saved.phase();
        // The immutable profile belongs to the opening path. A moving
        // platform has no tile profile, even if its picture has solid cells.
        bank = saved.bank();
        standingFloor = saved.standingFloor();
        groundImage = null;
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
        positionedEntry = false;
        resetPhase();
        manager.spritePresentationRenderer().releaseRunwayTerrain();
    }

    void resetPhase() {
        disposeStop();
        awaitingArena = false;
        approach = null;
        extension = null;
        standingFloor = 0;
        bank = null;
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
