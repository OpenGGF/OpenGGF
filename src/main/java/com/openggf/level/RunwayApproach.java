package com.openggf.level;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.GameServices;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.graphics.PreparedLevelGraphics;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.resources.DeferredLevelResourceManifest;
import com.openggf.physics.Direction;

/**
 * Carries the column window from a private build into the live scrolling level.
 * Like the IceCap handoff, the decoder owns the resources until the exact
 * target has initialised. There are no pending native archive claims here:
 * each cartridge has already decoded its own dictionaries on the worker.
 */
final class RunwayApproach implements SeamlessTransitionResourceHandoff {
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
    /** Each published column holds the native layout indices and live block
     * references (including both solidity paths). No cartridge IDs are remapped. */
    private record Column(int[] layout, Block[] blocks, ChunkDesc extension) { }
    private final Column[] columns;
    private int firstSlot;
    RunwayActor actor;
    final int joinX;
    final int floorY;
    final int left;
    private int next;
    private int cameraTop;
    private int raisedTo;
    private int sourceMotion;
    private int sourceTop;
    private int sourcePeriod;
    private int publicationLead;
    private int installedAt;
    private boolean published;

    RunwayApproach(LevelManager level, LevelRunway.Encounter entrance) {
        this.level = level;
        blockSize = level.level.getBlockPixelSize();
        joinX = Math.floorDiv(entrance.centreX(), CELL) * CELL;
        left = joinX - level.cachedScreenWidth - MARGIN;
        first = Math.floorDiv(left - CELL, blockSize);
        next = first;
        end = Math.min(level.level.getLayerWidthBlocks(0),
                Math.ceilDiv(joinX + level.cachedScreenWidth + LEAD, blockSize));
        columns = new Column[end - first];
        var flat = findFlatSurface(entrance.centreY() + level.camera.getFocusedSprite().getStandYRadius() + 1);
        landing = flat.desc();
        row = flat.row();
        floorY = flat.y();
        // The part of the authored approach covered by the apron is unreachable
        // in this encounter. Retire its rings before native slots are allocated.
        if (level.objectManager != null) {
            level.objectManager.resyncSpawnList(level.level.getObjects().stream()
                    .filter(spawn -> spawn.x() >= joinX).toList());
            ObjectManagerInternalAccess.configureStoredLayoutOrder(
                    level.objectManager, level.gameModule, level.level, entrance.zone());
            com.openggf.level.rings.RingDrawInternalAccess.bindNativeSlots(level.ringManager);
        }
        if (level.ringManager != null) {
            var spawns = level.level.getRings();
            var visible = spawns.stream().filter(ring -> ring.x() >= joinX).toList();
            if (spawns.size() != visible.size()) level.ringManager.resyncSpawnList(visible);
        }
    }

    private record Surface(int y, int row, ChunkDesc desc) { }

    /** A marker identifies a walkable bank. Only a decoded, flat floor may be extended. */
    private Surface findFlatSurface(int footY) {
        Surface nearest = null;
        for (int y = (footY & -CELL) - CELL; y <= footY + CELL; y += CELL) {
            var desc = level.getChunkDescAt((byte) 0, joinX, y);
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
        var ready = new Column(layout, blocks, column * blockSize < joinX ? landing : null);
        GameServices.zoneLayoutMutationPipeline().queue(context -> {
            columns[column - first] = ready;
            next++;
            return MutationEffects.NONE;
        });
        level.flushQueuedLayoutMutations();
    }

    boolean complete() { return next == end; }

    boolean extendsGround(int x) {
        return x < joinX && x >= first * blockSize;
    }

    ChunkDesc ground(int x, int y) {
        if ((y & -CELL) != row) return null;
        return columns[Math.floorDiv(x, blockSize) - first].extension();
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

    void start(int top, int sourceFloor, int motion, int nextStride, int period) {
        var camera = level.camera;
        sourceMotion = motion;
        sourceTop = sourceFloor;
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
        int bias = sourceFloor - camera.getFocusedSprite().getStandYRadius() - 1;
        camera.setYPosBias((short) Math.clamp(bias & ~1, Camera.getLookDownBias(), Camera.getLookUpBias()));
        camera.setXCopy(camera.getX());
        camera.setYCopy(camera.getY());
        retireBehind();
    }

    private int displayedLeft(int x) {
        return level.frameCounter == installedAt ? x - publicationLead : x;
    }

    boolean coversViewport(int x) {
        return joinX - displayedLeft(x) >= level.cachedScreenWidth;
    }

    private void retireBehind() {
        ObjectManagerInternalAccess.retireRunwayObjects(level.objectManager, this::extendsGround);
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
        if (CameraPresentationAccess.leftWithShake(camera) >= joinX + MARGIN + CELL) {
            // Only a fully departed strip can be retired. Reversing during the
            // crossing samples the same world-space join in both directions.
            if (camera.getMinX() < joinX) camera.setMinX((short) joinX);
            level.runway.approach = null;
        } else {
            retireBehind();
        }
    }

    record View(int edge, int dx, int dy, int floor, int period, int width, int height,
                RunwayActor.Pose actor, int playerX, int playerY) { }

    LevelFrameRuntimeAccess.RunwayJoin drawnJoin() { return drawnJoin; }

    View view(int x, int y) {
        x = displayedLeft(x);
        // The outgoing animation stays on the live gameplay clock until
        // the support hides it. Only the destination scenery uses its native
        // publication delay. Reusing the delayed actor would show the same
        // take-off twice on the first destination tick.
        var pose = actor == null ? null : actor.visible();
        // Clip at the same column as the plane. Dropping the old pose
        // when its centre crosses the edge cuts off the trailing foot.
        boolean show = pose != null && pose.x() - pose.pixels().width() / 2 < joinX;
        drawnJoin = new LevelFrameRuntimeAccess.RunwayJoin(joinX - x, floorY - y);
        return new View(joinX - x, sourceMotion + x - left, y - cameraTop, sourceTop, sourcePeriod,
                level.cachedScreenWidth, level.cachedScreenHeight, show ? pose : null,
                show ? pose.x() - CameraPresentationAccess.leftWithShake(level.camera) : 0,
                show ? pose.y() - y : 0);
    }
}
