package com.openggf.game.sonic3k.objects;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.game.rewind.RewindStateful;
import com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService;
import com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService.RecipePurpose;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * Shared state machine for the ten yellow miniboss-box pieces.
 *
 * <p>ROM: {@code ChildObjDat_8D25C} children running {@code loc_8CE34} with the
 * per-subtype setup table {@code loc_8D12C} ({@code byte_8D1D4} frames/offsets,
 * {@code word_8D170} release delays, {@code off_8D184} raw-animation scripts).
 * The same children are spawned by {@code Obj_LBZ1Robotnik}'s carried box child
 * ({@code loc_8CD5C}), the standalone {@code Obj_LBZMinibossBox}, and the
 * Knuckles {@code loc_8D046} boxes. In a level each piece executes in its own slot.
 * Detached rigs share the same animation and release logic.
 */
public final class LbzMinibossBoxRig implements RewindStateful<LbzMinibossBoxRig.Snapshot> {
    /** Permanent rewind owner for a rig created after its containing object. */
    static final class OptionalRig implements RewindStateful<Snapshot> {
        LbzMinibossBoxRig value;

        @Override
        public Snapshot captureRewindStateValue() {
            return value == null ? null : value.captureRewindStateValue();
        }

        @Override
        public void restoreRewindStateValue(Snapshot state) {
            if (state == null) {
                value = null;
            } else {
                value = new LbzMinibossBoxRig(0, 0);
                value.restoreRewindStateValue(state);
            }
        }
    }

    /** ROM byte_8D1D4: mapping frame, render-flag OR bits, child_dx, child_dy. */
    private static final int[][] PIECE_PARTS = {
            {6, 0, -0x10, 0},
            {6, 2, 0x10, 0},
            {9, 0, 0, 0x14},
            {9, 1, 0, 0x0C},
            {9, 0, 0, -0x0C},
            {9, 1, 0, -0x14},
            {0, 0, -0x0C, -0x10},
            {0, 3, 0x0C, 0x10},
            {3, 0, 0x14, -0x0C},
            {3, 3, -0x14, 0x0C}
    };
    /** ROM word_8D170: frames each piece waits after the parent sets $38 bit 3. */
    private static final int[] RELEASE_DELAYS = {0, 0, 0x10, 0x10, 0x10, 0x10, 0x40, 0x50, 0x70, 0x60};
    /** ROM off_8D184: byte_8D280 {0;6,7,8}, byte_8D285 {0;9,$A,$B}, byte_8D294 {0;0,0}, byte_8D298 {0;3,3}. */
    private static final int[][] PRIMARY_ANIM_FRAMES = {
            {7, 8}, {7, 8},
            {0x0A, 0x0B}, {0x0A, 0x0B}, {0x0A, 0x0B}, {0x0A, 0x0B},
            {0}, {0},
            {3}, {3}
    };
    /** ROM word_8CEEC: y velocities for the four drifting pieces. */
    private static final int[] DRIFT_Y_VELS = {-0x40, 0x40, -0x40, 0x40};
    /** ROM off_8CEDC: byte_8D28A {5;0,1,2}, byte_8D28F {5;3,4,5} — first advance shows index 1. */
    private static final int[][] LATE_ANIM_FRAMES = {{1, 2}, {1, 2}, {4, 5}, {4, 5}};
    private static final int LATE_ANIM_DELAY = 5;
    /** ROM loc_8CEAE: move.w #$5F,$2E(a0) drift duration before the late animation. */
    private static final int DRIFT_FRAMES = 0x5F;
    /** ROM loc_8CF1E: pieces persist until $280 past the coarse camera-back position. */
    private static final int OFFSCREEN_COARSE_RANGE = 0x280;
    private static final int DRIFTING_PIECE_BASE = 6;
    // CreateChild3_NormalRepeated assigns even subtypes (sonic3k.asm:177092-177118).
    private static final int RESTORE_PANEL_INDEX = 0xC / 2;
    private static final int PLC_MONITORS_SPIKES_SPRINGS = 0x083D3A;
    private static final int PLC_LBZ_ROBOTNIK_AFTER = 0x08CF62;
    /**
     * ROM loc_8CE64: every piece takes ObjDat3_8D23C priority $100 through SetUp_ObjAttributes
     * (sonic3k.asm:192526-192528, 192885-192888). The art word make_art_tile(ArtTile_LBZMinibossBox,2,0)
     * leaves bit 15 clear (sonic3k.asm:192887), so pieces never sit above high-priority tiles.
     */
    public static final int PIECE_PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x100);
    /**
     * The late animation callback loc_8CF10 (sonic3k.asm:192601-192604)
     * installs the lingering movement and writes priority $380. The first six
     * entries of off_8D1AC (sonic3k.asm:192832-192838) request deletion.
     */
    public static final int LINGER_PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x380);
    private static final int[] NO_EXTRA_BUCKETS = new int[0];

    private final Piece[] pieces = new Piece[PIECE_PARTS.length];
    private boolean released;

    public LbzMinibossBoxRig(int anchorX, int anchorY) {
        for (int i = 0; i < PIECE_PARTS.length; i++) {
            pieces[i] = new Piece(i, anchorX, anchorY);
        }
    }

    /** ROM Refresh_ChildPosition: while closed, the pieces track the box anchor. */
    public void follow(int anchorX, int anchorY) {
        if (released) {
            return;
        }
        for (Piece piece : pieces) {
            piece.follow(anchorX, anchorY);
        }
    }

    /**
     * ROM loc_8CE72/loc_8CE84: the pieces see the parent's $38 bit 3 on the
     * same frame it is set (children run after their parent), entering the
     * per-piece release-delay routine immediately.
     */
    public void release() {
        released = true;
        for (Piece piece : pieces) {
            piece.release();
        }
    }

    public boolean isReleased() {
        return released;
    }

    /** Camera-less tick for contexts without an active camera (headless tests). */
    public static final int NO_CAMERA = Integer.MIN_VALUE;

    void update(ObjectServices services) {
        var camera = services.camera();
        update(camera == null ? NO_CAMERA : NativeViewportFraming.nativeX(camera) & 0xFFFF, services);
    }

    /**
     * Ticks a detached rig without a world queue.
     *
     * @param cameraX current camera X for the ROM loc_8CF1E off-screen removal,
     *                or {@link #NO_CAMERA} to skip the off-screen cull
     */
    public void update(int cameraX) {
        update(cameraX, null);
    }

    private void update(int cameraX, ObjectServices services) {
        for (Piece piece : pieces) {
            piece.update(cameraX, services);
        }
    }

    private static void queueRestore(int index, ObjectServices services) {
        var plc = services == null ? null : services.gameService(Sonic3kLevelTitlePlcService.class);
        if (plc == null) {
            return; // Detached rigs have no world Nemesis queue.
        }
        boolean knuckles = S3kRuntimeStates.resolvePlayerCharacter(
                services.zoneRuntimeRegistry(), services.configuration()) == PlayerCharacter.KNUCKLES;
        if (!knuckles && index != RESTORE_PANEL_INDEX) {
            return;
        }
        // loc_8CF36 (sonic3k.asm:192616-192629) appends before deleting.
        // PLC_LBZRobotnikAfter ends after bubbles (sonic3k.asm:192631-192634).
        // Publishing those patterns into level storage would overwrite LBZ tube art
        // still used by the engine. The boss and box use dedicated sheets.
        try {
            if (!knuckles) {
                plc.appendRaw(PLC_MONITORS_SPIKES_SPRINGS, RecipePurpose.EVENT_READINESS);
            }
            plc.appendRaw(PLC_LBZ_ROBOTNIK_AFTER, RecipePurpose.EVENT_READINESS);
        } catch (IOException error) {
            throw new UncheckedIOException("Unable to queue LBZ miniboss-box art restore", error);
        }
    }

    public boolean hasVisiblePieces() {
        for (Piece piece : pieces) {
            if (!piece.deleted) {
                return true;
            }
        }
        return false;
    }

    /** Draws every live piece regardless of bucket (headless callers and tests). */
    public void draw(PatternSpriteRenderer renderer, int paletteLine) {
        draw(renderer, paletteLine, -1);
    }

    /**
     * Draws the live pieces whose ROM priority word currently maps to {@code bucket};
     * {@code -1} draws every live piece.
     */
    public void draw(PatternSpriteRenderer renderer, int paletteLine, int bucket) {
        for (Piece piece : pieces) {
            if (piece.deleted || (bucket >= 0 && piece.priorityBucket != bucket)) {
                continue;
            }
            piece.draw(renderer, paletteLine);
        }
    }

    /** Bit mask (bit = bucket index) of the buckets the live pieces currently occupy. */
    public int liveBucketMask() {
        int mask = 0;
        for (Piece piece : pieces) {
            if (!piece.deleted) {
                mask |= 1 << piece.priorityBucket;
            }
        }
        return mask;
    }

    /** Current bucket of piece {@code index} (test/diagnostic access). */
    public int pieceBucketForTest(int index) {
        return pieces[index].priorityBucket;
    }

    /**
     * Buckets other than {@code ownerBucket} that any live piece of {@code rigs} occupies, for
     * {@link com.openggf.level.objects.MultiBucketRenderable#extraRenderBuckets()}.
     */
    public static int[] extraRenderBuckets(int ownerBucket, LbzMinibossBoxRig... rigs) {
        int mask = 0;
        for (LbzMinibossBoxRig rig : rigs) {
            if (rig != null) {
                mask |= rig.liveBucketMask();
            }
        }
        mask &= ~(1 << ownerBucket);
        if (mask == 0) {
            return NO_EXTRA_BUCKETS;
        }
        int[] buckets = new int[Integer.bitCount(mask)];
        int n = 0;
        for (int bucket = RenderPriority.MIN; bucket <= RenderPriority.MAX; bucket++) {
            if ((mask & (1 << bucket)) != 0) {
                buckets[n++] = bucket;
            }
        }
        return buckets;
    }

    @Override
    public Snapshot captureRewindStateValue() {
        PieceSnapshot[] pieceStates = new PieceSnapshot[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            pieceStates[i] = pieces[i].captureRewindStateValue();
        }
        return new Snapshot(released, pieceStates);
    }

    @Override
    public void restoreRewindStateValue(Snapshot state) {
        released = state.released();
        PieceSnapshot[] snapshots = state.pieces();
        for (int i = 0; i < pieces.length && i < snapshots.length; i++) {
            pieces[i].restoreRewindStateValue(snapshots[i]);
        }
    }

    public record Snapshot(boolean released, PieceSnapshot[] pieces) {
        public Snapshot {
            pieces = pieces.clone();
        }

        @Override
        public PieceSnapshot[] pieces() {
            return pieces.clone();
        }
    }

    public record PieceSnapshot(int phase, int x, int y, int ySub, int yVel,
                                int frame, int timer, int animIndex, boolean deleted) {
    }

    /** One native child of a box. Its movement and PLC callback outlive the box itself. */
    static final class Panel extends AbstractObjectInstance
            implements SpawnRewindRecreatable, RomWorldPositionedObject, ObjectVisualFacing.PoseOwned {
        private final Piece piece;
        private int boxSlot;

        Panel(ObjectSpawn spawn) {
            super(spawn, "LBZBoxPanel");
            piece = new Piece(spawn.subtype() >>> 1, spawn.x(), spawn.y());
        }

        Panel(AbstractObjectInstance box, int index) {
            this(new ObjectSpawn(box.getX(), box.getY(), 0, index << 1, 0, false, 0));
            boxSlot = box.getSlotIndex();
        }

        // SetUp_ObjAttributes gives the panels the world bit. LBZ1BGE_DoTransition
        // rebases the lingering pieces, unlike the invisible box controllers
        // (sonic3k.asm:192526-192529,176992-177005,111303-111311).
        @Override
        public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
            piece.x = (piece.x + offsetX) & 0xFFFF;
            piece.y = (piece.y + offsetY) & 0xFFFF;
        }

        @Override public int getX() { return piece.x; }
        @Override public int getY() { return piece.y; }
        @Override public int getPriorityBucket() { return piece.priorityBucket; }
        @Override public boolean isHighPriority() { return false; }
        @Override public boolean isPersistent() { return true; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (piece.deleted) {
                // The burst animation installs Delete_Current_Sprite for the next pass.
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (piece.phase == Piece.Phase.FOLLOW) {
                var box = NativeSstSlotAccess.currentOwner(services().objectManager(), boxSlot);
                if (box instanceof LbzMinibossBoxChild carrier) {
                    if (carrier.opened()) piece.release();
                    else piece.follow(carrier.getX(), carrier.getY());
                } else if (box instanceof LbzMinibossBoxInstance standalone) {
                    if (standalone.opened()) piece.release();
                } else {
                    ObjectLifetimeOps.expireDynamic(this);
                }
                return;
            }
            var camera = services().camera();
            piece.update(camera == null ? NO_CAMERA : NativeViewportFraming.nativeX(camera), services());
            if (piece.deleted && piece.phase == Piece.Phase.LINGER) {
                // loc_8CF36 jumps straight to Delete_Current_Sprite after the restore.
                ObjectLifetimeOps.expireDynamic(this);
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (piece.deleted || isDestroyed()) return;
            var renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_MINIBOSS_BOX);
            if (renderer != null) piece.draw(renderer, 2);
        }
    }

    static final int PANEL_COUNT = PIECE_PARTS.length;

    private static final class Piece implements RewindStateful<PieceSnapshot> {
        private final int index;
        private int x;
        private int y;
        private int ySub;
        private int yVel;
        private int frame;
        private int timer;
        private int animIndex;
        private Phase phase = Phase.FOLLOW;
        private boolean deleted;
        /** Live ROM priority word as a bucket; $100 from loc_8CE64, $380 from loc_8CF10. */
        private int priorityBucket = PIECE_PRIORITY_BUCKET;

        private enum Phase {
            FOLLOW,
            WAIT_RELEASE,
            PRIMARY_ANIM,
            DRIFT,
            LATE_ANIM,
            LINGER
        }

        private Piece(int index, int anchorX, int anchorY) {
            this.index = index;
            this.frame = PIECE_PARTS[index][0];
            follow(anchorX, anchorY);
        }

        private void follow(int anchorX, int anchorY) {
            x = (anchorX + PIECE_PARTS[index][2]) & 0xFFFF;
            y = (anchorY + PIECE_PARTS[index][3]) & 0xFFFF;
        }

        private void release() {
            if (phase == Phase.FOLLOW) {
                phase = Phase.WAIT_RELEASE;
                timer = RELEASE_DELAYS[index];
            }
        }

        private void draw(PatternSpriteRenderer renderer, int paletteLine) {
            int flags = PIECE_PARTS[index][1];
            renderer.drawFrameIndex(frame, x, y, (flags & 1) != 0, (flags & 2) != 0, paletteLine);
        }

        @Override
        public PieceSnapshot captureRewindStateValue() {
            return new PieceSnapshot(phase.ordinal(), x, y, ySub, yVel, frame, timer, animIndex, deleted);
        }

        @Override
        public void restoreRewindStateValue(PieceSnapshot state) {
            phase = Phase.values()[state.phase()];
            x = state.x();
            y = state.y();
            ySub = state.ySub();
            yVel = state.yVel();
            frame = state.frame();
            timer = state.timer();
            animIndex = state.animIndex();
            deleted = state.deleted();
            priorityBucket = phase == Phase.LINGER ? LINGER_PRIORITY_BUCKET : PIECE_PRIORITY_BUCKET;
        }

        private void update(int cameraX, ObjectServices services) {
            if (deleted) {
                return;
            }
            switch (phase) {
                case FOLLOW -> { } // Driven by the live box's release bit.
                case WAIT_RELEASE -> {
                    timer--;
                    if (timer < 0) {
                        phase = Phase.PRIMARY_ANIM;
                        animIndex = 0;
                    }
                }
                case PRIMARY_ANIM -> {
                    // ROM Animate_Raw with delay 0: one script frame per update.
                    int[] frames = PRIMARY_ANIM_FRAMES[index];
                    if (animIndex < frames.length) {
                        frame = frames[animIndex++];
                        return;
                    }
                    if (index < DRIFTING_PIECE_BASE) {
                        // ROM off_8D1AC: the six burst panels Go_Delete_Sprite.
                        deleted = true;
                        return;
                    }
                    // ROM loc_8CEAE: the four large panels start drifting.
                    yVel = DRIFT_Y_VELS[index - DRIFTING_PIECE_BASE];
                    timer = DRIFT_FRAMES;
                    phase = Phase.DRIFT;
                }
                case DRIFT -> {
                    moveY();
                    timer--;
                    if (timer < 0) {
                        phase = Phase.LATE_ANIM;
                        animIndex = 0;
                        // AnimateRaw_CustomCode clears the frame timer. Animate_Raw
                        // loads the new delay only after the first advance
                        // (sonic3k.asm:177432-177443,177476-177479,192583-192604).
                        timer = 0;
                    }
                }
                case LATE_ANIM -> {
                    timer--;
                    if (timer >= 0) {
                        return;
                    }
                    int[] frames = LATE_ANIM_FRAMES[index - DRIFTING_PIECE_BASE];
                    if (animIndex < frames.length) {
                        frame = frames[animIndex++];
                        timer = LATE_ANIM_DELAY;
                        return;
                    }
                    // ROM loc_8CF10 -> loc_8CF1E: stay drawn until off-screen, now
                    // behind everything else (move.w #$380,priority(a0), sonic3k.asm:192603).
                    phase = Phase.LINGER;
                    priorityBucket = LINGER_PRIORITY_BUCKET;
                }
                case LINGER -> {
                    if (cameraX == NO_CAMERA) {
                        return;
                    }
                    int coarseDistance = ((x & 0xFF80) - ((cameraX - 0x80) & 0xFF80)) & 0xFFFF;
                    if (coarseDistance > OFFSCREEN_COARSE_RANGE) {
                        queueRestore(index, services);
                        deleted = true;
                    }
                }
            }
        }

        private void moveY() {
            int total = ((short) y << 8) + ySub + yVel;
            y = (total >> 8) & 0xFFFF;
            ySub = total & 0xFF;
        }
    }
}
