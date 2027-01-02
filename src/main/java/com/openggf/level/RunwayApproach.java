package com.openggf.level;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.GameServices;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.graphics.PreparedLevelGraphics;
import com.openggf.level.resources.DeferredLevelResourceManifest;
import com.openggf.physics.Direction;

import java.util.logging.Logger;

/**
 * Carries the column window from a private build into the live scrolling level.
 * Like the IceCap handoff, the decoder owns the resources until the exact
 * target has initialised. There are no pending native archive claims here:
 * each cartridge has already decoded its own dictionaries on the worker.
 */
final class RunwayApproach implements SeamlessTransitionResourceHandoff {
    private static final Logger LOGGER = Logger.getLogger(RunwayApproach.class.getName());
    private static final int CELL = Chunk.CHUNK_WIDTH;
    private static final int LEAD = LevelTilemapManager.FOREGROUND_STREAM_MARGIN_PX;
    // Give a foreground decoration room to enter and leave at either edge.
    private static final int MARGIN = 32;
    private LevelFrameRuntimeAccess.RunwayJoin drawnJoin;
    private final LevelManager level;
    private final int blockSize;
    private final int first;
    private final int end;
    private final ChunkDesc landing;
    private final int row;
    /** The solid cells directly under the landing. A fast fall can step past the surface cell in one tick. */
    private final ChunkDesc[] footing;
    /** Each published column holds the native layout indices and live block
     * references (including both solidity paths). No cartridge IDs are remapped. */
    private record Column(int[] layout, Block[] blocks, ChunkDesc extension) { }
    private final Column[] columns;
    private int firstSlot;
    RunwayActor actor;
    final int joinX;
    private final int entranceX;
    private final int extensionEnd;
    final LevelRunway.Strip leadIn;
    final int floorY;
    final int left;
    private int next;
    private int cameraTop;
    private int raisedTo;
    private int sourceMotion;
    private int sourceTop;
    private int sourcePeriod;
    private RunwayBank bank;
    private int bankPhase, bankFloor, bankRow;
    private int publicationLead;
    private int installedAt;
    private boolean published;
    private boolean arrived;

    static int left(int joinX, int width) { return joinX - width - MARGIN; }

    RunwayApproach(LevelManager level, LevelRunway.Encounter entrance) {
        this.level = level;
        blockSize = level.level.getBlockPixelSize();
        joinX = entrance.joinX();
        entranceX = entrance.entranceX();
        left = left(joinX, level.cachedScreenWidth);
        first = Math.floorDiv(left - CELL, blockSize);
        next = first;
        var events = level.activeGameModule().getLevelEventProvider();
        var scripted = events instanceof com.openggf.game.internal.HostedEncounterEntry owner
                ? owner.scriptedApproachFloor() : java.util.OptionalInt.empty();
        // A scripted flight can travel beyond the physical layout. Stage
        // at most one copy of its repeating columns from the world origin.
        int width = level.level.getLayerWidthBlocks(0);
        end = Math.min(scripted.isPresent() ? first + width : width,
                Math.ceilDiv(joinX + level.cachedScreenWidth + LEAD, blockSize));
        columns = new Column[end - first];
        if (scripted.isPresent()) {
            if (joinX != entranceX) throw new IllegalArgumentException("A scripted entrance owns its whole approach");
            landing = null;
            row = -1;
            footing = new ChunkDesc[0];
            floorY = scripted.getAsInt();
            leadIn = null;
            extensionEnd = joinX;
            return;
        }
        var flat = findFlatSurface(entrance.centreY() + level.camera.getFocusedSprite().getStandYRadius() + 1);
        landing = flat.desc();
        row = flat.row();
        floorY = flat.y();
        footing = footing();
        // A short room can lock the camera before a join at its first
        // walkable cell has left the screen. Extend its native bank on
        // the destination side. Keep the room's triggers in place.
        if (joinX < entranceX) {
            leadIn = extendBank();
            if (leadIn != null) {
                level.tilemapManager.setForegroundStrip(leadIn);
            }
        } else {
            leadIn = null;
        }
        // Only extend synthetic ground past joinX when a stitched lead-in strip
        // actually replaces [joinX, entranceX); otherwise keep native terrain,
        // block IDs, and objects intact in [joinX, entranceX).
        extensionEnd = leadIn != null ? entranceX : joinX;
    }

    /**
     * Use the room's own bank. A narrow island can start part way into
     * the entrance block, with the complete span in the next column.
     * Keep its slopes between the two matching ends (e.g. the ice lip).
     * Check at most two blocks while the room is still private.
     */
    private LevelRunway.Strip extendBank() {
        int startX = Math.floorDiv(joinX, blockSize) * blockSize;
        int source = Math.floorDiv(entranceX, blockSize) * blockSize;
        int endX = level.level.getLayerWidthBlocks(0) * blockSize;
        for (int i = 0; i < 2 && source + blockSize <= endX; i++, source += blockSize) {
            if (meetsBank(source, startX)) {
                return LevelRunway.stitch(level.level, new LevelRunway.Recipe(
                        source, blockSize, startX, entranceX, entranceX, row), blockSize);
            }
        }
        // Never overwrite real visible floor art in the lead-in with an invisible
        // collision-only landing chunk when the native floor across [joinX, entranceX)
        // is itself continuous with floorY; leave the destination foreground intact.
        // If the native floor is discontinuous (a pit or wall), keep the single-chunk
        // landing fallback and log a warning rather than routing the runner into a pit.
        if (!hasVisiblePattern(landing) && replacesVisibleRange(startX)) {
            if (nativeFloorContinuous()) {
                return null;
            }
            LOGGER.warning(() -> ("Invisible landing chunk at %04x/%04x cannot skip lead-in "
                    + "[%04x, %04x): native floor is not continuous; keeping single-chunk fallback")
                    .formatted(entranceX, floorY, joinX, entranceX));
        }
        // Existing custom rooms can supply a single flat landing rather
        // than a whole bank. Keep their declared entry contract.
        return LevelRunway.stitch(level.level, new LevelRunway.Recipe(
                entranceX, CELL, startX, entranceX, entranceX, row), blockSize);
    }

    /**
     * Checks that the destination's own floor across {@code [joinX, entranceX)}
     * forms a continuous walkable surface meeting {@code floorY} at both ends
     * (the same continuity check {@link #meetsBank} applies to a stitched bank).
     */
    boolean nativeFloorContinuous() {
        int previous = floorY;
        for (int x = joinX; x < entranceX; x += CELL) {
            var desc = level.getChunkDescAt((byte) 0, x, row);
            var shape = level.getSolidTileForChunkDesc(desc, (byte) 0);
            if (shape == null || desc.getVFlip()) return false;
            for (int i = 0; i < CELL; i++) {
                int height = shape.getHeightAt((byte) (desc.getHFlip() ? CELL - 1 - i : i));
                int y = row + CELL - height;
                if (height <= 0 || Math.abs(y - previous) > 1 || x == joinX && i == 0 && y != floorY) return false;
                previous = y;
            }
        }
        return Math.abs(previous - floorY) <= 1;
    }

    private boolean meetsBank(int source, int startX) {
        int previous = floorY;
        // One full wrap and the remainder cover an arbitrarily long extension.
        int start = Math.max(joinX, entranceX - blockSize - (entranceX - joinX) % blockSize);
        for (int x = start; x < entranceX; x += CELL) {
            int sample = source + Math.floorMod(x, blockSize);
            var desc = level.getChunkDescAt((byte) 0, sample, row);
            var shape = level.getSolidTileForChunkDesc(desc, (byte) 0);
            if (shape == null || desc.getVFlip()
                    || (!hasVisiblePattern(desc) && replacesVisibleChunk(x, startX))) return false;
            for (int i = 0; i < CELL; i++) {
                int height = shape.getHeightAt((byte) (desc.getHFlip() ? CELL - 1 - i : i));
                int y = row + CELL - height;
                if (height <= 0 || Math.abs(y - previous) > 1 || x == start && i == 0 && y != floorY) return false;
                previous = y;
            }
        }
        return Math.abs(previous - floorY) <= 1;
    }

    private boolean replacesVisibleChunk(int x, int startX) {
        int levelHeight = level.level.getLayerHeightBlocks(0) * blockSize;
        for (int dest = startX + Math.floorMod(x - startX, blockSize); dest < entranceX; dest += blockSize) {
            for (int y = 0; y < levelHeight; y += CELL) {
                if (hasVisiblePattern(level.getChunkDescAt((byte) 0, dest, y))) return true;
            }
        }
        return false;
    }

    private boolean replacesVisibleRange(int startX) {
        int levelHeight = level.level.getLayerHeightBlocks(0) * blockSize;
        for (int x = startX; x < entranceX; x += CELL) {
            for (int y = 0; y < levelHeight; y += CELL) {
                if (hasVisiblePattern(level.getChunkDescAt((byte) 0, x, y))) return true;
            }
        }
        return false;
    }

    private boolean hasVisiblePattern(ChunkDesc desc) {
        return hasVisiblePattern(level.level, desc);
    }

    static boolean hasVisiblePattern(Level level, ChunkDesc desc) {
        if (level == null || desc == null) return false;
        int chunkIndex = desc.getChunkIndex();
        if (chunkIndex < 0 || chunkIndex >= level.getChunkCount()) return false;
        var chunk = level.getChunk(chunkIndex);
        if (chunk == null) return false;
        int patternLimit = Math.min(level.getPatternCount(), 0x800);
        for (int p = 0; p < Chunk.PATTERNS_PER_CHUNK; p++) {
            int index = chunk.getPatternDesc(p & 1, p >> 1).getPatternIndex();
            if (index <= 0 || index >= patternLimit) continue;
            var pattern = level.getPattern(index);
            if (pattern != null && hasOpaquePixel(pattern)) return true;
        }
        return false;
    }

    private static boolean hasOpaquePixel(Pattern pattern) {
        for (int py = 0; py < Pattern.PATTERN_HEIGHT; py++) {
            for (int px = 0; px < Pattern.PATTERN_WIDTH; px++) {
                if (pattern.getPixel(px, py) != 0) return true;
            }
        }
        return false;
    }

    /** The entrance's own ground, as deep as it stays solid before a gap, ceiling or separate storey. */
    private ChunkDesc[] footing() {
        var cells = new java.util.ArrayList<ChunkDesc>();
        int height = level.level.getLayerHeightBlocks(0) * blockSize;
        for (int y = row + CELL; y < height; y += CELL) {
            var desc = level.getChunkDescAt((byte) 0, entranceX, y);
            if (!filled(desc)) break;
            cells.add(desc);
        }
        return cells.toArray(ChunkDesc[]::new);
    }

    /** Solid from above across the whole cell, on each collision path the landing supports. */
    private boolean filled(ChunkDesc desc) {
        if (desc == null || desc.getVFlip()) return false;
        var chunk = level.level.getChunk(desc.getChunkIndex());
        return chunk != null
                && (!landing.getPrimaryCollisionMode().isSolid(Direction.DOWN)
                        || desc.getPrimaryCollisionMode().isSolid(Direction.DOWN) && full(chunk.getSolidTileIndex()))
                && (!landing.getSecondaryCollisionMode().isSolid(Direction.DOWN)
                        || desc.getSecondaryCollisionMode().isSolid(Direction.DOWN) && full(chunk.getSolidTileAltIndex()));
    }

    private boolean full(int shape) {
        if (shape <= 0) return false;
        var tile = level.level.getSolidTile(shape);
        for (int i = 0; i < CELL; i++) {
            if (tile.getHeightAt((byte) i) != CELL) return false;
        }
        return true;
    }

    private record Surface(int y, int row, ChunkDesc desc) { }

    /** A marker identifies a walkable bank. Only a decoded, flat floor may be extended. */
    private Surface findFlatSurface(int footY) {
        Surface nearest = null;
        for (int y = (footY & -CELL) - CELL; y <= footY + CELL; y += CELL) {
            var desc = level.getChunkDescAt((byte) 0, entranceX, y);
            if (desc == null || desc.getPrimaryCollisionMode() == null
                    || !desc.getPrimaryCollisionMode().isSolid(Direction.DOWN) || desc.getVFlip()) continue;
            var chunk = level.level.getChunk(desc.getChunkIndex());
            if (chunk == null || chunk.getSolidTileIndex() <= 0) continue;
            var shape = level.level.getSolidTile(chunk.getSolidTileIndex());
            // A flat silhouette can still specify a sloping angle. Only
            // accept a horizontal or cardinal-snapping floor.
            int angle = shape.getAngle(desc.getHFlip(), false);
            if (angle != 0 && (angle & 1) == 0) continue;
            int height = shape.getHeightAt((byte) 0);
            if (height <= 0) continue;
            boolean flat = true;
            for (int i = 1; i < CELL; i++) flat &= shape.getHeightAt((byte) i) == height;
            int surface = y + CELL - height;
            if (flat && Math.abs(surface - footY) < CELL
                    && (nearest == null || Math.abs(surface - footY) < Math.abs(nearest.y() - footY))) {
                nearest = new Surface(surface, y, desc);
            }
        }
        if (nearest == null) throw new IllegalArgumentException(
                "No flat entrance at %04x/%04x".formatted(joinX, footY));
        return nearest;
    }

    PreparedLevelGraphics.Transfer stageArt(PreparedLevelGraphics graphics) {
        int span = LevelTilemapManager.CHUNK_TILE_SPAN;
        return graphics.stage(blockSize / Pattern.PATTERN_WIDTH,
                LevelTilemapManager.FOREGROUND_STREAM_CHUNK_BUDGET * span * span);
    }

    /** Stage at most one layout column. An oversized column stays private
     * until every descriptor and the corresponding collision data is ready. */
    void stage(PreparedLevelGraphics graphics) {
        if (complete()) return;
        if (GameServices.level() != level) throw new IllegalStateException("Wrong preparation owner");
        int column = next;
        int physical = Math.floorMod(column, level.level.getLayerWidthBlocks(0));
        firstSlot = level.tilemapManager.stageForegroundColumn(physical, firstSlot, graphics);
        if (firstSlot != 0) return;
        int height = level.level.getLayerHeightBlocks(0);
        int[] layout = new int[height];
        Block[] blocks = new Block[height];
        for (int y = 0; y < height; y++) {
            int index = level.tilemapManager.stagedBlock(physical, y, level.level);
            layout[y] = index;
            if (index < level.level.getBlockCount()) blocks[y] = level.level.getBlock(index);
        }
        var ready = new Column(layout, blocks, column * blockSize < extensionEnd ? landing : null);
        GameServices.zoneLayoutMutationPipeline().queue(context -> {
            columns[column - first] = ready;
            next++;
            return MutationEffects.NONE;
        });
        level.flushQueuedLayoutMutations();
    }

    boolean complete() { return next == end; }

    /** Both sensors must stay on the verified flat extension, including
     * the optional one-stride lead of the first published sprite table. */
    boolean onFlatLanding(int screenX, int radius, int speed) {
        if (landing == null) return false;
        int x = left + CameraPresentationAccess.centredInset(level.camera) + screenX;
        int rear = x - radius;
        int front = x + radius + Math.ceilDiv(speed, 256);
        return extendsGround(rear) && front < joinX && ground(rear, row) == landing && ground(front, row) == landing;
    }

    boolean extendsGround(int x) {
        return !arenaOwnsRoom() && x < extensionEnd && x >= first * blockSize;
    }

    /** The destination accepted the runner. Its own arena trigger can now return the room. */
    void arrive() { arrived = true; }

    /**
     * An entrance can lie inside its own arena (Casino Night locks
     * $2860-$28E0 around $2918). Once the destination's trigger has run,
     * its native walls, floor and objects own that ground again, as on a
     * cold start. The runway snapshot carries the trigger, so a rewind to
     * before it restores the stitched ground.
     */
    boolean arenaOwnsRoom() { return arrived && !level.runway.awaitingArena(); }

    ChunkDesc ground(int x, int y) {
        if (!extendsGround(x)) return null;
        int depth = ((y & -CELL) - row) / CELL;
        if (y < row || depth > footing.length) return null;
        var surface = columns[Math.floorDiv(x, blockSize) - first].extension();
        return surface == null || depth == 0 ? surface : footing[depth - 1];
    }

    Block collisionBlock(int mapX, int mapY, int index) {
        // A loop plane can select another block. Live gameplay mutations can
        // change the layout too. In both cases use the ordinary dictionary.
        if (mapX >= first && mapX < end) {
            var column = columns[mapX - first];
            if (mapY < column.layout().length && column.layout()[mapY] == index) return column.blocks()[mapY];
        }
        return level.level.getBlock(index);
    }

    @Override public DeferredLevelResourceManifest deferredResources() {
        return DeferredLevelResourceManifest.EMPTY;
    }

    @Override public void transferAfterTargetInit() {
        if (published || next != end || level != GameServices.level()) {
            throw new IllegalStateException("Wrong or incomplete terrain window");
        }
        level.runway.approach = this;
        published = true;
    }

    void retainBank(LevelRunway source) {
        bank = source.bank;
        bankPhase = source.sourcePhase();
        bankFloor = source.standingFloor();
        bankRow = source.groundRow();
    }

    void start(int top, int sourceFloor, int motion, int nextStride, int period, int bias) {
        var camera = level.camera;
        sourceMotion = motion;
        sourceTop = sourceFloor + bankRow - bankFloor;
        sourcePeriod = period;
        cameraTop = top;
        camera.setMinX((short) left);
        raisedTo = Math.max(top, camera.getMinY());
        if (top < raisedTo) camera.setMinYCurrent((short) top);
        if (top > camera.getMaxY()) camera.setMaxYCurrent((short) top);
        // VInt publication presents the completed loop on the following tick.
        // Start that table one stride beyond the outgoing picture. Use the
        // carried velocity and fraction, since the last source step can be a
        // take-off with an impulse but no displacement. This only selects a
        // common origin on the flat extension, never advances simulation.
        installedAt = level.frameCounter;
        publicationLead = LevelSpritePresentation.enabled(level) ? Math.max(0, nextStride) : 0;
        camera.setX((short) (left + publicationLead + CameraPresentationAccess.centredInset(camera)));
        camera.setY((short) top);
        // Treat the outgoing framing as a held look. Let the destination
        // return to centre using its normal movement path. Starting centred
        // instead can move a whole fast-scroll step on a take-off.
        // Sonic_ResetScr (_incObj/01 Sonic.asm:487-495), Obj01_ResetScr_Part2
        // (s2.asm:36762-36767), Sonic_Jump_ResetScr (sonic3k.asm:23160-23167).
        camera.setYPosBias((short) Math.clamp(bias & ~1, Camera.getLookDownBias(), Camera.getLookUpBias()));
        camera.setXCopy(camera.getX());
        camera.setYCopy(camera.getY());
    }

    private int displayedLeft(int x) {
        return level.frameCounter == installedAt ? x - publicationLead : x;
    }

    // A centred lock can leave the previous cartridge visible in the extra
    // columns for the entire fight. Once both the runner and the middle of
    // the view have cleared the post, sweep those columns away behind them.
    // The edge is a function of the crossing, including on a reversal. The
    // two images keep their scroll phase and the landing stays in world space.
    private int visibleEdge(int left) {
        int width = level.cachedScreenWidth;
        int inset = NativeViewportFraming.inset(width);
        int edge = joinX - left;
        if (inset == 0) return edge;
        int rear = Math.min(level.camera.getFocusedSprite().getCentreX() - joinX, width / 2 - edge);
        return edge - Math.clamp(2 * (rear - 2 * MARGIN), 0, inset);
    }

    boolean coversViewport(int x) {
        return !arenaOwnsRoom() && visibleEdge(displayedLeft(x)) >= level.cachedScreenWidth;
    }

    void beforePlacement() {
        var camera = level.camera;
        // A tunnel can have a fixed top and bottom. Its top does not
        // enclose the open ground before the entrance. A full jump against
        // the wall must still have the headroom of that ground. Once inside,
        // follow the easing limit every tick so an upward scroll never has
        // to catch up the entire change in one picture.
        if (cameraTop < raisedTo && camera.getMinYTarget() == raisedTo) {
            if (camera.getFocusedSprite().getCentreX() < joinX) {
                camera.setMinYCurrent((short) cameraTop);
            } else if (camera.getY() < camera.getMinY()) {
                camera.setY(camera.getMinY());
            }
        }
        if (actor != null) actor.advance(camera.getFocusedSprite(), level.frameCounter);
        if (arenaOwnsRoom()) releaseMoves();
        int left = CameraPresentationAccess.leftWithShake(camera);
        int pastExtension = extensionEnd + MARGIN + CELL;
        // A centred lock can keep the last cell of overscan resident for
        // the entire fight. Once its player wall has passed the entrance,
        // retire the bank as soon as its complete decoration is offscreen.
        boolean lockedBeyondBank = camera.getWidth() > 320 && camera.getMinX() >= pastExtension;
        if (left >= pastExtension || (lockedBeyondBank && left >= extensionEnd + MARGIN)) {
            // Only a fully departed strip can be retired. Reversing during the
            // crossing samples the same world-space join in both directions.
            if (camera.getMinX() < extensionEnd) camera.setMinX((short) extensionEnd);
            level.runway.approach = null;
            releaseMoves();
        }
    }

    /** A later warp to the left of the bar's old position must not bring the last game back. */
    private void releaseMoves() {
        for (var sprite : level.spriteManager.getAllSprites()) {
            if (sprite instanceof com.openggf.sprites.playable.AbstractPlayableSprite player) {
                com.openggf.sprites.playable.CrossingMoves.release(player);
            }
        }
    }

    record View(int edge, int dx, int dy, int floor, int period, int width, int height,
                RunwayActor.Pose actor, int playerX, int playerY) { }

    LevelFrameRuntimeAccess.RunwayJoin drawnJoin() { return drawnJoin; }

    View view(int x, int y) {
        // A wide camera can hold the entrance in view for the entire fight.
        // Stop the wipe, support and HUD split when the arena takes its floor
        // back. Keep the approach itself for placement and rewind.
        if (arenaOwnsRoom()) {
            drawnJoin = null;
            return null;
        }
        x = displayedLeft(x);
        int edge = visibleEdge(x);
        // The outgoing animation stays on the live gameplay clock until
        // the support hides it. Only the destination scenery uses its native
        // publication delay. Reusing the delayed actor would show the same
        // take-off twice on the first destination tick.
        var pose = actor == null ? null : actor.visible();
        // Clip at the same column as the plane. Dropping the old pose
        // when its centre crosses the edge cuts off the trailing foot.
        boolean show = pose != null && pose.x() - pose.pixels().width() / 2 < x + edge;
        drawnJoin = new LevelFrameRuntimeAccess.RunwayJoin(edge, floorY - y);
        int dx = sourceMotion + x - left;
        int playerX = show ? pose.x() - CameraPresentationAccess.leftWithShake(level.camera) : 0;
        int playerY = show ? pose.y() - y : 0;
        // The new controller runs on the landing extension. Until the
        // seam covers the old pose, draw its feet on the old bank using
        // exactly the horizontal phase used to sample the retained pixels.
        var player = level.camera.getFocusedSprite();
        if (show && bank != null && !player.getAir() && !player.isOnObject() && pose.x() < joinX) {
            playerY += bank.surface(bankPhase + dx + playerX, player.getXRadius()) - bankFloor;
        }
        return new View(edge, dx, y - cameraTop, sourceTop, sourcePeriod,
                level.cachedScreenWidth, level.cachedScreenHeight, show ? pose : null, playerX, playerY);
    }
}
