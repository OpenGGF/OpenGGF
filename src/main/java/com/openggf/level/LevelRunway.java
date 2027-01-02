package com.openggf.level;

import com.openggf.camera.CameraBoundaryPresentation;
import com.openggf.camera.CameraPresentationAccess;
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
    /** Native columns still drawn between the two marks. An escape runs on them.
     * Once the floor repeats they are only a picture, and the floor carries the
     * runner through it. */
    private Exit extension;
    /** An exit joined ahead of the runner keeps its {@code solid} native slope until it has scrolled away. */
    record Exit(Strip terrain, int nativeStart, int nativeEnd, boolean solid) { }
    private Room room;

    /** The fought room's last sprites, {@code dx} from where they were captured,
     * and the column where everything it left in the picture ends. The picture
     * covered {@code seenLeft}..{@code seenRight} of the level at the win. */
    record Room(java.util.List<com.openggf.level.objects.RunwayRemnant> remnants, int right, int dx,
                int seenLeft, int seenRight) {
        Room moved(int by) { return new Room(remnants, right + by, dx + by, seenLeft, seenRight); }
        Room reaching(int x) { return new Room(remnants, Math.max(right, x), dx, seenLeft, seenRight); }
    }
    @RewindTransient(reason = "The hosted controller owns the choice window and its detached runner")
    RunwayStop stop;
    @RewindTransient(reason = "The last displayed repeat belongs to the retained terrain")
    private int displayedTravel;
    @RewindTransient(reason = "The last displayed floor belongs to the retained terrain")
    private int displayedFloor;
    private int standingFloor;
    /** Obj_IncLevEndXGradual (sonic3k.asm:178250-178267). Its Y twin gathers speed twice as fast. */
    private static final int LEVEL_END_ACCELERATION = 0x4000;
    private Opening opening;
    /** The platform (72), the monitor on it (32), and a runner standing beside that. */
    private static final int SUPPLY_HEADROOM = 72 + 40;
    /** Three chunks, which any passage leaves clear. What is solid below that is a bump in the floor itself. */
    private static final int RUNNER_HEADROOM = 48;
    /** The top, left, right and bottom solid bits of a 16-bit S3K or S2 chunk word. */
    private static final int SOLIDITY = 0xF000;

    /** The speed (16.16) at which the view opens onto ground past the map, and the scroll limit it then gets back. */
    record Opening(int speed, int scrollCap) { }
    @RewindTransient(reason = "The retained picture chooses its drawing origin again after restore")
    private int retainedRow;
    RunwayBank bank;
    @RewindTransient(reason = "Detached repeating strip owned by the renderer")
    private com.openggf.level.render.PlaneRasterizer.ForegroundStrip groundImage;

    /** Include the rows below the viewport that the next camera may expose. */
    com.openggf.level.render.ZonePictureSource.Picture retainGround(int cameraX, int cameraY, int[] horizontal) {
        return retainGround(cameraX, cameraY, horizontal, null);
    }

    /** Where a background plane that covers some of the ground, and moves with it, is scrolled to. */
    record Deck(int x, int y, java.util.function.IntUnaryOperator columns) { }

    /** Null unless an ordinary background does. */
    com.openggf.game.internal.HostedEncounterEntry.Wall backgroundOverGround() {
        var module = manager.activeGameModule();
        return module != null && module.getLevelEventProvider()
                instanceof com.openggf.game.internal.HostedEncounterEntry entry ? entry.backgroundOverRunway() : null;
    }

    com.openggf.level.render.ZonePictureSource.Picture retainGround(int cameraX, int cameraY, int[] horizontal,
                                                                    Deck front) {
        displayedTravel = cameraX + distance();
        if (groundImage == null) {
            var recipe = state.strip().recipe();
            // Legacy runways omit the row. Freeze their first contact too,
            // or the next incline can restart every partially seeded draw.
            retainedRow = groundRow();
            groundImage = new com.openggf.level.render.PlaneRasterizer.ForegroundStrip(
                    manager.level, recipe.left(), recipe.sourceWidth(), manager.cachedScreenHeight, state.strip()::blockAt);
        }
        if (front != null) {
            var recipe = state.strip().recipe();
            groundImage.setFront(new com.openggf.level.render.PlaneRasterizer.ForegroundStrip.Front(
                    Math.max(0, front.x() + Math.floorMod(recipe.left() - cameraX, recipe.sourceWidth())
                            + Pattern.PATTERN_WIDTH / 2) & -Pattern.PATTERN_WIDTH,
                    (front.y() - cameraY) & -Pattern.PATTERN_HEIGHT, front.columns()));
        }
        displayedFloor = groundRow() - cameraY;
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

    int displayedFloor() { return displayedFloor; }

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
        return stripAt(layer, x, extension != null && extension.solid() && x < extension.nativeEnd()
                ? extension.terrain() : ground());
    }

    /** What is drawn there. The retired room keeps its picture, never its walls. */
    Strip pictureStripAt(byte layer, int x) { return stripAt(layer, x, foregroundStrip()); }

    private Strip stripAt(byte layer, int x, Strip strip) {
        return layer == 0 && strip != null && strip.test(x)
                && (approach == null || x >= approach.joinX || showingLinkedStop()) ? strip : null;
    }

    private record Advance(Encounter arrival, LevelPreparedLoads.EncounterBuild reserved) { }

    record State(Strip strip, int distance, boolean retaining, int installedAt) {
        private static final State IDLE = new State(null, 0, false, -1);
    }

    record Arrival(int centreX, int centreY, int apparentAct) { }

    record Snapshot(State phase, Arrival retryTarget, int retryZone, int retryAct, boolean awaitingArena,
                    RunwayBank bank, int standingFloor, Exit extension, Room room, Opening opening) {
        Snapshot(State phase, Arrival retryTarget, int retryZone, int retryAct) {
            this(phase, retryTarget, retryZone, retryAct, false, null, 0, null, null, null);
        }
    }

    boolean showingLinkedStop() { return stop != null && stop.linked(); }

    Strip foregroundStrip() {
        if (showingLinkedStop()) return stop.terrain();
        if (extension != null) return extension.terrain();
        if (approach != null) return approach.arenaOwnsRoom() ? null : approach.leadIn;
        return state.strip();
    }

    /** The repeating floor itself, without the old room still drawn over its left end. */
    Strip ground() { return state.strip() == null ? foregroundStrip() : state.strip(); }

    RunwayStop openStop(int bankX, int bankRow) {
        if (stop != null || pendingAdvance != null || HostedGameHandoff.pending(manager) != null) {
            throw new IllegalStateException("Runway stop or advance already in progress");
        }
        if (onStrip() && bankX == -1 && bankRow == -1) {
            endOpening();
            openCeiling();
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

    /**
     * The supplies stand higher than some corridors. Their ceiling stays in the picture, but lets a runner
     * up in front of it from here on. Every other exit already has the room, and keeps its blocks as they are.
     */
    private void openCeiling() {
        var strip = state.strip();
        int floor = strip.recipe().floorY();
        boolean low = false;
        for (int y = floor - RUNNER_HEADROOM; floor != 0 && y >= 0 && y > floor - SUPPLY_HEADROOM; y -= Chunk.CHUNK_HEIGHT) {
            for (int x = 0; x < strip.period(); x += Chunk.CHUNK_WIDTH) {
                var chunk = strip.chunkAt(strip.recipe().left() + x, y);
                low |= chunk != null && (chunk.get() & SOLIDITY) != 0;
            }
        }
        if (!low) return;
        state = new State(withoutCeiling(strip), state.distance(), state.retaining(), state.installedAt());
        if (extension != null) {
            extension = new Exit(withoutCeiling(extension.terrain()), extension.nativeStart(), extension.nativeEnd(), extension.solid());
        }
    }

    private static Strip withoutCeiling(Strip strip) {
        int side = strip.side(), stride = strip.period() / (side * Chunk.CHUNK_WIDTH);
        int rows = (strip.recipe().floorY() - RUNNER_HEADROOM) / Chunk.CHUNK_HEIGHT + 1;
        var blocks = strip.blocks().clone();
        for (int i = 0; i < blocks.length; i++) {
            int above = Math.min(side, rows - i / stride * side);
            if (blocks[i] == null || above <= 0) continue;
            var opened = new Block(side);
            for (int y = 0; y < side; y++) {
                for (int x = 0; x < side; x++) {
                    var chunk = blocks[i].getChunkDesc(x, y);
                    boolean inTheWay = y < above && (chunk.get() & SOLIDITY) != 0;
                    opened.setChunkDesc(x, y, inTheWay ? new ChunkDesc(chunk.get() & ~SOLIDITY) : chunk);
                }
            }
            blocks[i] = opened;
        }
        return new Strip(strip.recipe(), strip.period(), blocks, side);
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
    /** The strip carries the runner, and nothing of the fought room is left to see. */
    boolean ownsPicture() { return onStrip() && room == null; }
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
            extension = new Exit(exit, 0, recipe.left(), true);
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
        var player = camera.getFocusedSprite();
        int topBit = player == null ? 0x0C : player.getTopSolidBit();
        var onward = encounter == null || recipe.floorY() != 0 ? null : encounter.terrainPastMap();
        var strip = withFloorRow(onward == null ? stitch(level, recipe, period, platform.orElse(0))
                : runOnto(onward, recipe, period), player, topBit);
        bank = platform.isPresent() ? null : RunwayBank.of(manager, strip, topBit);
        java.util.function.IntPredicate arena = platform.isPresent() ? x -> true : roomReach(strip);
        keepRoom(strip, platform.isPresent(), arena);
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
        if (platform.isPresent() && room != null) keepFallenPlatform(strip, encounter.fallenPlatformRight() - distance());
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
        opening = onward == null ? null : new Opening(0, camera.getFastScrollCap());
        if (opening != null) camera.setFastScrollCap(0);
        releaseBounds();
        // The stitched floor now owns the whole viewport. Reprojecting the
        // departing arena's fading edge would cover the runner and the new
        // ground as the camera catches up. Sample the new bounds from scratch.
        NativeViewportFraming.leaveArena(manager.camera);
        manager.spritePresentationRenderer().boundsMask.reset();
        // The moving room, including its children outside the finite map,
        // has retired. Only the platform and carried effects remain live.
        ObjectManagerInternalAccess.retireRunwayObjects(manager.objectManager, arena, room != null);
        if (encounter != null) encounter.restoreRunwayArt();
    }

    /** A whole native column names no row. Its running surface is the first unbroken one under the runner. */
    private Strip withFloorRow(Strip strip, AbstractPlayableSprite player, int topBit) {
        var whole = strip.recipe();
        if (whole.floorY() != 0 || player == null) return strip;
        int height = manager.level.getLayerHeightBlocks(0) * strip.side() * Chunk.CHUNK_HEIGHT;
        for (int y = Math.max(1, player.getCentreY() / Chunk.CHUNK_HEIGHT) * Chunk.CHUNK_HEIGHT; y < height; y += Chunk.CHUNK_HEIGHT) {
            var found = new Strip(new Recipe(whole.sourceX(), whole.sourceWidth(), whole.left(), whole.right(),
                    whole.wrapCameraX(), y), strip.period(), strip.blocks(), strip.side());
            if (RunwayBank.of(manager, found, topBit) != null) return found;
        }
        return strip;
    }

    /**
     * The floor repeats from this step on, but the room is still in the picture.
     * Keep drawing what it shows until all of it has scrolled away. The columns
     * past the right edge have not been seen, so the strip can have those at once.
     */
    private void keepRoom(Strip strip, boolean platform, java.util.function.IntPredicate arena) {
        var camera = manager.camera;
        int left = CameraPresentationAccess.leftWithShake(camera), top = camera.getYWithShake();
        int width = visibleWidth(CameraPresentationAccess.width(camera)), height = camera.getHeight();
        var remnants = ObjectManagerInternalAccess.captureRunwayRemnants(manager.objectManager, arena,
                new com.openggf.level.scroll.ScrollView(left, top, width, height));
        int end = Integer.MIN_VALUE;
        if (!platform) {
            for (int x = Math.floorDiv(left + width - 1, Chunk.CHUNK_WIDTH) * Chunk.CHUNK_WIDTH;
                 x > left - Chunk.CHUNK_WIDTH && end < left; x -= Chunk.CHUNK_WIDTH) {
                if (x >= strip.recipe().left() && !looksLike(strip, x, top, top + height)) end = x + Chunk.CHUNK_WIDTH;
            }
            int start = Math.floorDiv(left, Chunk.CHUNK_WIDTH) * Chunk.CHUNK_WIDTH;
            boolean joined = extension != null && extension.nativeEnd() > left;
            if (joined) {
                start = extension.nativeStart();
                end = Math.max(end, extension.nativeEnd());
            }
            extension = end > left ? new Exit(picture(strip, start, end, 0), start, end, joined) : null;
        }
        // Waves lie on the water of the whole level. The ones in view scroll away with the room.
        int waterline = waterline();
        int right = waterline >= top && waterline < top + height ? Math.max(end, left + width) : end;
        for (var remnant : remnants) right = Math.max(right, remnant.right());
        // So does the part of a wall behind it that doesn't repeat.
        var wall = backgroundOverGround();
        if (wall != null) {
            int scroll = manager.parallaxManager.getHScrollForShader()[0];
            right = Math.max(right, wall.repeatsFrom() + (short) scroll - (scroll >> 16));
        }
        if (right <= left) return;
        room = new Room(remnants, right, 0, left, left + width);
        com.openggf.level.rings.RingManagerInternalAccess.retireOutside(manager.ringManager, left - 8, left + width);
    }

    /** The deck behind the runner has dropped away. Its support carries the runner, so
     * only the picture needs the hole. */
    private void keepFallenPlatform(Strip strip, int end) {
        int left = Math.floorDiv(pictureLeft(), Chunk.CHUNK_WIDTH) * Chunk.CHUNK_WIDTH;
        if (end <= left) return;
        var blank = new Block(strip.side());
        extension = new Exit(picture(strip, left, end, (x, y) -> blank), left, end, false);
        room = room.reaching(end);
    }

    /** Columns behind a closed side bar have not been seen either. */
    private int visibleWidth(int width) {
        var bars = manager.spritePresentationRenderer().boundsMask.sample();
        int visible = width;
        while (bars != null && visible > 0 && bars.opacityAt(visible - 1) >= 1f) visible--;
        return visible;
    }

    /** Before the first wrap a wide picture can reach past the strip's last repeat. */
    private java.util.function.IntPredicate roomReach(Strip strip) {
        int seen = CameraPresentationAccess.leftWithShake(manager.camera) + CameraPresentationAccess.width(manager.camera);
        return x -> x >= strip.recipe().left() && x < Math.max(strip.recipe().right(), seen);
    }

    private boolean looksLike(Strip strip, int x, int top, int bottom) {
        int past = Math.max(0, x - strip.recipe().right() + Chunk.CHUNK_WIDTH);
        int repeat = x - Math.ceilDiv(past, strip.period()) * strip.period();
        int size = strip.side() * Chunk.CHUNK_WIDTH;
        for (int y = Math.floorDiv(top, Chunk.CHUNK_HEIGHT) * Chunk.CHUNK_HEIGHT; y < bottom; y += Chunk.CHUNK_HEIGHT) {
            Block block = manager.getBlockAtPosition((byte) 0, x, y);
            var native_ = block == null ? null : block.getChunkDesc(x % size / Chunk.CHUNK_WIDTH,
                    Math.floorMod(y, size) / Chunk.CHUNK_HEIGHT);
            if (picture(native_) != picture(strip.chunkAt(repeat, y))) return false;
        }
        return true;
    }

    /** A chunk word without its solidity. */
    private static int picture(ChunkDesc cell) {
        return cell == null || cell.getChunkIndex() == 0 ? 0 : cell.get() & 0xFFF;
    }

    /** A late picture pairs its own camera with the floor it was taken over, so a wrap can't split them. */
    Strip drawnStrip(LevelScrollPresentation shown) {
        return room == null || shown == null || shown.ground() == null || showingLinkedStop()
                ? foregroundStrip() : shown.ground().strip();
    }

    /** Whether level art drawn outside the map and the objects is still due at its own x. */
    boolean showsLevelArt(int x) {
        return !onStrip() || room != null && x >= room.seenLeft() && x < room.seenRight();
    }

    /** What a picture needs to place the floor and the room, which wraps move with the camera. */
    record Shown(Strip strip, int sceneryEnd, int roomEnd, int travel) { }

    Shown shown() {
        int roomEnd = !onStrip() ? Integer.MAX_VALUE : room == null ? Integer.MIN_VALUE : room.right();
        return new Shown(foregroundStrip(), sceneryEnd(), roomEnd, distance());
    }

    /**
     * The background's high-priority tiles cover sprites left of this. They still cover what was
     * left standing in the room, but not a runner who has passed it (e.g. a recessed door).
     */
    private int sceneryEnd() {
        if (!onStrip()) return Integer.MAX_VALUE;
        int end = Integer.MIN_VALUE;
        if (room != null) for (var remnant : room.remnants()) end = Math.max(end, remnant.right() + room.dx());
        return end;
    }

    Shown shown(LevelScrollPresentation drawn) {
        return onStrip() && drawn != null && drawn.ground() != null ? drawn.ground() : shown();
    }

    int roomShift() { return room == null ? 0 : room.dx(); }

    /** The old room's sprites belong to the object pass, behind everything that still runs. */
    java.util.List<com.openggf.level.render.SpriteSlotEmission> withRemnants(int bucket,
            com.openggf.graphics.SpriteSatInternalAccess.Engine table,
            java.util.List<com.openggf.level.render.SpriteSlotEmission> external) {
        if (room == null) return external;
        java.util.ArrayList<com.openggf.level.render.SpriteSlotEmission> merged = null;
        for (var remnant : room.remnants()) {
            if (remnant.bucket() != bucket) continue;
            if (merged == null) merged = new java.util.ArrayList<>(external);
            merged.add(remnant.emission(table, room.dx()));
        }
        return merged == null ? external : merged;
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
        openOnward();
        releaseBounds();
        leaveRoom();
        retireArenaObjects();
        wrapCameraAndPlayers(strip);
    }

    /**
     * Child1_Act2LevelSize (sonic3k.asm:180699-180706) opens the way right and lets the view settle on the
     * runner. Both limits gather speed, so the picture starts to move as gently as it does after the results.
     */
    private void openOnward() {
        if (opening == null) return;
        var camera = manager.camera;
        int speed = opening.speed() + LEVEL_END_ACCELERATION;
        opening = new Opening(speed, opening.scrollCap());
        camera.setFastScrollCap(Math.min(opening.scrollCap(), speed >> 16));
        camera.setMaxY((short) Math.max(camera.getMaxY(), Math.min(manager.level.getMaxY(), camera.getMaxY() + (2 * speed >> 16))));
        var player = camera.getFocusedSprite();
        if (player == null || player.getCentreX() - camera.getX() <= camera.getWidth() / 2
                || speed >> 16 >= opening.scrollCap()) endOpening();
    }

    private void endOpening() {
        if (opening == null) return;
        manager.camera.setFastScrollCap(opening.scrollCap());
        manager.camera.setMaxY((short) Math.max(manager.camera.getMaxY(), manager.level.getMaxY()));
        opening = null;
    }

    /** The strip that carries the runner on from there, joined ahead of the ground already in the picture. */
    private Strip runOnto(com.openggf.game.internal.HostedEncounterEntry.Onward onward, Recipe recipe, int period) {
        int side = manager.level.getChunksPerBlockSide(), size = side * Chunk.CHUNK_WIDTH, stride = period / size;
        var blocks = new Block[manager.level.getLayerHeightBlocks(0) * stride];
        for (int i = 0; i < blocks.length; i++) {
            blocks[i] = onward.terrain().at(onward.repeatsFrom() + i % stride * size, i / stride * size);
        }
        var strip = new Strip(recipe, period, blocks, side);
        int end = onward.repeatsFrom(), seen = end + CameraPresentationAccess.width(manager.camera);
        extension = new Exit(picture(strip, 0, end, Math.ceilDiv(seen, size) * size, onward.terrain()::at), 0, end, true);
        return strip;
    }

    private void leaveRoom() {
        // Some games show each picture a step late. The camera can't outrun this margin in one step.
        if (room == null || pictureLeft() < room.right() + Chunk.CHUNK_WIDTH) return;
        room = null;
        extension = null;
    }

    private int pictureLeft() {
        return Math.min(manager.camera.getX(), CameraPresentationAccess.leftWithShake(manager.camera));
    }

    private void wrapCameraAndPlayers(Strip strip) {
        var camera = manager.camera;
        int inset = CameraPresentationAccess.hasMargin(camera) ? CameraPresentationAccess.centredInset(camera) : 0;
        // A Native picture is wider than the camera's window, so it reaches both ends of the map first and
        // would stop there. Wrap a step before its right end, and far enough on to land clear of its left.
        int last = strip.recipe().right() - camera.getWidth() - (inset == 0 ? 0 : inset + camera.getFastScrollCap());
        int wrapX = Math.max(strip.recipe().wrapCameraX(), Math.min(strip.recipe().left() + strip.period() + inset, last));
        int beyond = camera.getX() - wrapX;
        if (beyond < 0) return;
        // Leave the runner on the joined slope itself for as long as the map allows.
        if (extension != null && extension.solid() && extension.terrain().recipe().right() <= strip.recipe().right()
                && camera.getX() < last) return;
        int delta = (beyond / strip.period() + 1) * strip.period();
        if (extension != null) {
            int start = extension.nativeStart() - delta, end = extension.nativeEnd() - delta;
            extension = new Exit(picture(strip, start, end, delta), start, end, extension.solid());
        }
        if (room != null) {
            room = room.moved(-delta);
            com.openggf.level.rings.RingManagerInternalAccess.rebaseAttracted(manager.ringManager, -delta);
        }
        for (var sprite : manager.spriteManager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite player) {
                NativePositionOps.rebaseWorldX(player, -delta);
            }
        }
        for (var object : manager.objectManager.getActiveObjects()) {
            if (object instanceof com.openggf.game.internal.HostedEncounterEntry.CarriedEffect effect) {
                effect.rebaseWorldX(-delta);
            } else if (object instanceof com.openggf.game.internal.HostedEncounterEntry.Support support) {
                support.rebaseWorldX(-delta);
            }
        }
        camera.setXAfterRenderCopy((short) (camera.getX() - delta));
        camera.setXCopy((short) (camera.getXCopy() - delta));
        CameraBoundaryPresentation.rebase(camera, -delta);
        state = new State(strip, state.distance() + delta, state.retaining(), -1);
        if (stop != null) {
            stop.shift(-delta);
            stop.applyBounds();
        }
    }

    // The columns on show from start to end, with the repeat on both sides. A
    // wrap moves them with the runner. Whole blocks are shared, not copied.
    private Strip picture(Strip strip, int start, int end, int delta) {
        return picture(strip, start, end, (x, y) -> manager.getBlockAtPosition((byte) 0, x + delta, y));
    }

    private interface Blocks { Block at(int x, int y); }

    private Strip picture(Strip strip, int start, int end, Blocks seen) {
        // Ground joined past the map's end stays whole until the first wrap has moved it back inside.
        int shown = extension == null ? 0 : extension.terrain().recipe().right();
        return picture(strip, start, end, end <= strip.recipe().right() ? strip.recipe().right() : shown, seen);
    }

    private Strip picture(Strip strip, int start, int end, int span, Blocks seen) {
        int size = strip.side() * Chunk.CHUNK_WIDTH;
        int stride = span / size;
        var blocks = new Block[manager.level.getLayerHeightBlocks(0) * stride];
        for (int i = 0; i < blocks.length; i++) {
            int x = i % stride * size;
            int y = i / stride * size;
            Block repeated = strip.blockAt(x, y);
            boolean kept = x < end && x + size > start;
            Block block = kept || repeated == null ? seen.at(x, y) : repeated;
            if (kept && end < x + size) block = join(block, repeated, (end - x) / Chunk.CHUNK_WIDTH, strip.side());
            if (kept && start > x && repeated != null) {
                block = join(repeated, block, (start - x) / Chunk.CHUNK_WIDTH, strip.side());
            }
            blocks[i] = block;
        }
        var recipe = strip.recipe();
        return new Strip(new Recipe(recipe.sourceX(), recipe.sourceWidth(), 0, span, recipe.wrapCameraX(), recipe.floorY()),
                span, blocks, strip.side());
    }

    private static Block join(Block left, Block right, int columns, int side) {
        var joined = new Block(side);
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                var from = x < columns ? left : right;
                if (from != null) joined.setChunkDesc(x, y, from.getChunkDesc(x, y));
            }
        }
        return joined;
    }

    private void retireArenaObjects() {
        ObjectManagerInternalAccess.retireRunwayObjects(manager.objectManager, state.strip(), room != null);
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
        if (gameChange == null && previewArrival != null && built != null && background == null && room == null) {
            var prepared = built.runwayBackground();
            if (prepared != null) background = new RunwayBackground(manager, previewArrival, prepared);
        }
        // Only a step that started outside the room may reserve a transfer.
        boolean ready = stop == null && extension == null && room == null && built != null
                && (background == null || background.complete());
        sampledAdvanceReady = gameChange == null ? ready : gameChange.canDepart(player, ready);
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
                ? new Snapshot(state, retryTarget, mode.getRunZone(), mode.getRunAct(), awaitingArena, bank, standingFloor,
                        extension, room, opening)
                : new Snapshot(state, retryTarget, -1, -1, awaitingArena, bank, standingFloor, extension, room, opening);
    }

    @Override public void restore(Snapshot saved) {
        disposeStop();
        state = saved.phase();
        // The immutable profile belongs to the opening path. A moving
        // platform has no tile profile, even if its picture has solid cells.
        bank = saved.bank();
        standingFloor = saved.standingFloor();
        extension = saved.extension();
        room = saved.room();
        opening = saved.opening();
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
        room = null;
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
