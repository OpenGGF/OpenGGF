package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.physics.TrigLookupTable;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidObjectListener;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.List;

/**
 * AIZ draw bridge used by the AIZ2 boss-end cutscene.
 *
 * <p>Obj_AIZDrawBridge owns support and movement while its two display
 * groups retain their own slots and reuse those slots on collapse.
 */
public class AizDrawBridgeObjectInstance extends AbstractObjectInstance
        implements SolidObjectProvider, SolidObjectListener, SpawnRewindRecreatable, RomObjectCodePointerProvider, ObjectVisualFacing.NonDirectional {

    /**
     * Word 0 of this object's S3K SST holds its live ROM code pointer.
     * ROM {@code Obj_AIZDrawBridge} is installed from the S3K object pointer table at
     * {@code $0002B12A} (table read from the user-supplied ROM; the
     * label is defined at docs/skdisasm/sonic3k.asm:59535).
     * Its whole code block lies in one bank, so the HIGH word that
     * {@code sub_13EFC} latches into {@code Tails_CPU_interact} and compares
     * on the next off-screen on-object frame is {@code $0002}
     * (docs/skdisasm/sonic3k.asm:26856-26883).
     */
    @Override
    public int romObjectCodePointerHighWord() {
        return 0x0002;
    }


    private static final int PRIORITY = 5;
    // AIZDrawBridge_InitUpperSegments / InitLowerSegments create 8 + 4
    // children; Map_AIZDrawBridge_Frame0 (the parent) is empty.
    private static final int SEGMENT_COUNT = 12;
    private static final int UPPER_SEGMENT_COUNT = 8;
    private static final int SEGMENT_SPACING = 16;
    private static final int HALF_WIDTH = 0x6B;
    private static final int HEIGHT = 8;
    private static final int DROP_DISTANCE = 0x68;
    private static final int COLLAPSE_DELAY = 0x0E;
    private static final int[] FALL_DELAYS = {8, 0x10, 0x0C, 0x0E, 6, 0x0A, 4, 2, 8, 0x10, 0x0C, 0x0E};

    private int pivotX;
    private int pivotY;
    private boolean xFlip;
    private boolean reverseVertical;
    private int settledAngle;
    private boolean cutsceneOverride;

    private int currentX;
    private int currentY;
    private int angle;
    private int angleStep;
    private boolean dropStarted;
    private boolean settled;
    private boolean settledAngleReached;
    private boolean collapseStarted;
    private int collapseTimer;
    private int displayParentSlot = -1;
    private int upperDisplaySlot = -1;
    private int lowerDisplaySlot = -1;

    private final List<PlayableEntity> standingPlayers = new ArrayList<>(2);
    private final int[] pieceX = new int[SEGMENT_COUNT];
    private final int[] pieceY = new int[SEGMENT_COUNT];

    public AizDrawBridgeObjectInstance(ObjectSpawn spawn) {
        this(spawn, false);
    }

    private AizDrawBridgeObjectInstance(ObjectSpawn spawn, boolean cutsceneOverride) {
        super(spawn, "AIZDrawBridge");
        this.pivotX = spawn.x();
        this.pivotY = spawn.y();
        this.xFlip = (spawn.renderFlags() & 0x01) != 0;
        this.reverseVertical = (spawn.renderFlags() & 0x02) != 0;
        this.cutsceneOverride = cutsceneOverride;
        this.angle = reverseVertical ? 0x40 : -0x40;
        // $38 starts at +/-$40 and $34 advances toward either $00 or $80.
        // Which endpoint is reached depends on both status direction bits.
        this.settledAngle = reverseVertical ^ xFlip ? 0x80 : 0;
        this.angleStep = xFlip ? -2 : 2;
        this.currentX = pivotX;
        this.currentY = pivotY + (reverseVertical ? DROP_DISTANCE : -DROP_DISTANCE);
        updateBridgePieces();
    }

    public static AizDrawBridgeObjectInstance createCutsceneOverride() {
        AizDrawBridgeObjectInstance bridge = new AizDrawBridgeObjectInstance(
                new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 1, false, 0), true);
        // This replacement stands in for the layout object that has already
        // consumed _unkFAA3 and completed its rotation before loc_694AA creates
        // the capsule. Preserve that live ROM routine state instead of replaying
        // the drop from object init.
        bridge.dropStarted = true;
        bridge.settled = true;
        bridge.settledAngleReached = true;
        bridge.angle = bridge.settledAngle;
        bridge.currentX = bridge.pivotX - DROP_DISTANCE;
        bridge.currentY = bridge.pivotY;
        bridge.updateBridgePieces();
        return bridge;
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    @Override
    public boolean isPersistent() {
        // Normal/wait routines reach AIZDrawBridge_Solid's range tail, but
        // loc_2B452 only counts down then deletes (sonic3k.asm:59809-59831).
        // The cutscene replacement represents a layout owner that was already
        // live and settled when folded out of the native SST graph. Keep it
        // alive until the button starts loc_2B452; otherwise the dynamic object
        // cannot respawn after the ordinary range tail removes it.
        return (cutsceneOverride || collapseStarted) && !isDestroyed();
    }

    @Override
    public boolean checksOutOfRangeAfterRoutine() {
        // AIZDrawBridge_WaitCollapseTrigger consumes _unkFAA9 before the
        // normal Solid/range tail. If collapse begins this dispatch, the new
        // loc_2B452 operation must already suppress that tail.
        return true;
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        // $30(a0) keeps the pivot x_pos while the displayed bridge moves.
        // The ROM compares it with Camera_X_pos_coarse_back at fixed $280.
        int coarseBack = (cameraX - 0x80) & 0xFF80;
        int distance = ((pivotX & 0xFF80) - coarseBack) & 0xFFFF;
        return distance > 0x280;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(PRIORITY);
    }

    @Override
    public boolean isHighPriority() {
        // This engine flag means "above every terrain pixel". Keep the bridge
        // tile-occluded so priority terrain masks it, with the palette mask
        // below preserving its position in front of the waterfall.
        return false;
    }

    @Override
    public int getTileOcclusionPaletteMask() {
        // The ROM arena's palette-3 high-priority pixels are the waterfall;
        // palette 0-2 high-priority pixels are foreground terrain.
        return 0b0111;
    }

    @Override
    public SolidObjectParams getSolidParams() {
        // AIZDrawBridge_Solid (sonic3k.asm:59670-59687) uses the tall
        // box only at the two upright angles, even while the bridge turns.
        return (angle & 0x7F) == 0x40 ? SolidObjectParams.of(0x13, 0x60, 0x61)
                : SolidObjectParams.of(HALF_WIDTH, HEIGHT, HEIGHT);
    }

    @Override
    public boolean isTopSolidOnly() {
        // Obj_AIZDrawBridge calls SolidObjectFull2, not SolidObjectTop
        // (sonic3k.asm:59665-59683). New top landings therefore narrow
        // d1=$6B back to width_pixels=$60 before RideObject_SetRide.
        return false;
    }

    @Override
    public boolean bypassesOffscreenSolidGate() {
        // SolidObjectFull2_1P falls through to SolidObject_cont without the
        // SolidObject_OnScreenTest used by SolidObjectFull_1P.
        return true;
    }

    @Override
    public boolean suppressesObjectEdgeBalance() {
        // Obj_AIZDrawBridge keeps status bit 7 set (ori.b #$80,status).
        // Sonic_Move tests that bit before reading width_pixels and skips the
        // object-edge balance/facing branch while the player rides it.
        return true;
    }

    @Override
    public boolean allowsObjectControlledSolidContacts() {
        return cutsceneOverride;
    }

    @Override
    public boolean rejectsBit7ObjectControlNewSolidContact(PlayableEntity player) {
        // Set_PlayerEndingPose runs after the bridge's ROM solid pass and does
        // not clear the standing bits it just observed.
        return !cutsceneOverride;
    }

    @Override
    public boolean preservesObjectManagedRideWhileNotSolidFor(PlayableEntity player) {
        // SolidObjectFull2_1P consumes an existing standing bit before the
        // signed-control check in MvSonicOnPtfm. That check skips repositioning,
        // without clearing the grounded rider or its standing owner
        // (sonic3k.asm:41110-41136,41712-41726). New contacts still take the
        // separate SolidObject_cont signed-control rejection above.
        return !cutsceneOverride && isSolidFor(player) && player.isOnObject()
                && player instanceof AbstractPlayableSprite sprite
                && sprite.isObjectControlled() && !sprite.isObjectControlAllowsCpu();
    }

    @Override
    public boolean isSolidFor(PlayableEntity player) {
        // Keep the existing support owner until loc_2B45E ejects it. The
        // manual dispatch below stops calling SolidObjectFull2 during collapse.
        return !isDestroyed();
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public boolean defersAirborneRiderUnseatThisFrame(PlayableEntity player) {
        // loc_2B452 only decrements $34 and returns. Its parent standing bits
        // survive player jumps until loc_2B45E/loc_2B478 consume them.
        return collapseStarted && !isDestroyed();
    }

    @Override
    public void onSolidContact(PlayableEntity player, SolidContact contact, int frameCounter) {
        if (contact.standing() && !standingPlayers.contains(player)) {
            standingPlayers.add(player);
        }
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (!cutsceneOverride && Aiz2BossEndSequenceState.isCutsceneOverrideObjectsActive()) {
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }

        if (displayParentSlot < 0 && getSlotIndex() >= 0 && services().objectManager() != null) {
            allocateDisplayGroups();
        }

        if (!dropStarted && Aiz2BossEndSequenceState.isBridgeDropTriggered()) {
            dropStarted = true;
            currentX = pivotX + (xFlip ? -DROP_DISTANCE : DROP_DISTANCE);
            currentY = pivotY;
            services().playSfx(Sonic3kSfx.FLIP_BRIDGE.id);
        }

        if (dropStarted && !settled) {
            if (settledAngleReached) {
                // AIZDrawBridge_Update (sonic3k.asm:59636-59658) tests
                // the angle byte before the add, so the sound follows one tick later.
                settled = true;
                services().playSfx(Sonic3kSfx.FLIP_BRIDGE.id);
            } else {
                angle = (angle + angleStep) & 0xFF;
                settledAngleReached = angle == settledAngle;
                updateBridgePieces();
            }
        }

        if (settled && !collapseStarted && Aiz2BossEndSequenceState.isButtonPressed()) {
            collapseStarted = true;
            collapseTimer = COLLAPSE_DELAY;
            spawnFallingSegments();
            services().playSfx(Sonic3kSfx.BRIDGE_COLLAPSE.id);
            // loc_2B2E8 initializes $34, creates the falling pieces through
            // loc_2B498, and returns. loc_2B452 first decrements on the next
            // object entry (sonic3k.asm:59654-59663,59804-59831).
            return;
        }

        if (collapseStarted) {
            if (collapseTimer > 0) {
                collapseTimer--;
            } else {
                ejectStandingPlayers();
                ObjectLifetimeOps.deleteNoRespawn(this);
            }
            return;
        }
        // AIZDrawBridge_Solid owns the contact pass in the normal routines;
        // the collapse trigger and countdown return without reaching it.
        var checkpoint = services().solidExecution().resolveSolidNowAll();
        // Manual checkpoints return contacts without compatibility listener
        // callbacks. Mirror this SST's standing bits from the normal solid
        // pass, then leave them untouched during the countdown-only routine.
        checkpoint.perPlayer().forEach((player, contact) -> {
            if (contact.standingNow()) {
                if (!standingPlayers.contains(player)) {
                    standingPlayers.add(player);
                }
            } else {
                standingPlayers.remove(player);
            }
        });
    }

    private void updateBridgePieces() {
        // AIZDrawBridge_UpdateSegments (sonic3k.asm:59725-59757) accumulates
        // fixed-point steps and takes the signed integer part for each log.
        int stepX = TrigLookupTable.cosHex(angle) * SEGMENT_SPACING;
        int stepY = TrigLookupTable.sinHex(angle) * SEGMENT_SPACING;
        for (int i = 0; i < SEGMENT_COUNT; i++) {
            pieceX[i] = pivotX + ((stepX * (i + 1)) >> 8);
            pieceY[i] = pivotY + ((stepY * (i + 1)) >> 8);
        }
    }

    private void allocateDisplayGroups() {
        // AIZDrawBridge_CreateSegments (sonic3k.asm:59560-59611) allocates
        // the 8-log group first, then the 4-log group, both after the parent.
        displayParentSlot = getSlotIndex();
        upperDisplaySlot = spawnChild(() -> new DisplayGroup(this, 0)).getSlotIndex();
        if (upperDisplaySlot >= 0) {
            lowerDisplaySlot = spawnChild(() -> new DisplayGroup(this, UPPER_SEGMENT_COUNT)).getSlotIndex();
        }
    }

    private DisplayGroup liveDisplayGroup(int slot) {
        var manager = services().objectManager();
        if (manager != null && slot >= 0
                && NativeSstSlotAccess.currentOwner(manager, slot) instanceof DisplayGroup group
                && group.parentSlot == displayParentSlot) {
            return group;
        }
        return null;
    }

    @Override
    public void onUnload() {
        // AIZDrawBridge_DeleteOffscreen (sonic3k.asm:59697-59716) clears
        // the two referenced display SSTs at the parent's range tail.
        var upper = liveDisplayGroup(upperDisplaySlot);
        if (upper != null) services().objectManager().removeDynamicObject(upper);
        var lower = liveDisplayGroup(lowerDisplaySlot);
        if (lower != null) services().objectManager().removeDynamicObject(lower);
    }

    private void spawnFallingSegments() {
        if (displayParentSlot < 0) {
            return;
        }
        spawnFallingGroup(liveDisplayGroup(upperDisplaySlot), 0, UPPER_SEGMENT_COUNT);
        spawnFallingGroup(liveDisplayGroup(lowerDisplaySlot), UPPER_SEGMENT_COUNT, SEGMENT_COUNT);
    }

    private void spawnFallingGroup(DisplayGroup group, int start, int end) {
        if (group == null) {
            return;
        }
        // AIZDrawBridge_SpawnPieceGroup (sonic3k.asm:59850-59891) writes
        // the first falling piece into the display SST, then allocates more.
        var manager = services().objectManager();
        for (int i = start; i < end; i++) {
            int x = pieceX[i];
            int y = pieceY[i];
            int delay = FALL_DELAYS[i];
            if (i == start) {
                int slot = ObjectLifetimeOps.detachSlotForTransfer(group);
                ObjectLifetimeOps.expireDynamic(group);
                ObjectLifetimeOps.addReplacementAtTransferredSlot(
                        manager, new FallingBridgeSegment(x, y, delay), slot);
            } else if (spawnChild(() -> new FallingBridgeSegment(x, y, delay)).getSlotIndex() < 0) {
                return;
            }
            if (spawnChild(() -> new BridgeExplosion(x, y, delay)).getSlotIndex() < 0) {
                return;
            }
        }
    }

    private void ejectStandingPlayers() {
        for (PlayableEntity player : List.copyOf(standingPlayers)) {
            player.setOnObject(false);
            player.setPushing(false);
            player.setAir(true);
            ObjectManager objectManager = services().objectManager();
            if (objectManager != null) {
                objectManager.clearRidingObject(player);
            }
            if (player instanceof AbstractPlayableSprite sprite) {
                // loc_2B45E/loc_2B478 run after both player animation slots and
                // write anim=$1B immediately while retaining the displayed
                // mapping selected earlier in the frame.
                sprite.setAnimationId(Sonic3kAnimationIds.HURT_FALL);
                // Use forcedAnimationId so the normal animation system doesn't
                // overwrite HURT_FALL on the next frame based on movement state.
                sprite.setForcedAnimationId(Sonic3kAnimationIds.HURT_FALL);
            }
        }
        standingPlayers.clear();
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (displayParentSlot < 0 && !collapseStarted) {
            drawSegments(0, SEGMENT_COUNT);
        }
    }

    private void drawSegments(int start, int end) {
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.AIZ_DRAW_BRIDGE);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        for (int i = start; i < end; i++) {
            renderer.drawFrameIndex(1, pieceX[i], pieceY[i], false, false);
        }
    }

    private static final class DisplayGroup extends AbstractObjectInstance
            implements SpawnRewindRecreatable, RomObjectCodePointerProvider, ObjectVisualFacing.NonDirectional {
        private int parentSlot = -1;
        private int firstSegment;
        private int originSegment;
        private int x;
        private int y;

        private DisplayGroup(AizDrawBridgeObjectInstance parent, int firstSegment) {
            // InitUpperSegments copies the fifth coordinates from $30/$32;
            // InitLowerSegments uses its first (sonic3k.asm:59577-59610).
            this(parent, firstSegment, firstSegment == 0 ? 4 : firstSegment);
        }

        private DisplayGroup(AizDrawBridgeObjectInstance parent, int firstSegment, int originSegment) {
            this(new ObjectSpawn(parent.pieceX[originSegment], parent.pieceY[originSegment], 0, 0, 0, false, 0));
            this.parentSlot = parent.getSlotIndex();
            this.firstSegment = firstSegment;
            this.originSegment = originSegment;
        }

        private DisplayGroup(ObjectSpawn spawn) {
            super(spawn, "AIZDrawBridgeDisplayGroup");
            x = spawn.x();
            y = spawn.y();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            var parent = liveParent();
            if (parent != null) {
                x = parent.pieceX[originSegment];
                y = parent.pieceY[originSegment];
            }
        }

        private AizDrawBridgeObjectInstance liveParent() {
            var manager = services().objectManager();
            if (manager != null && parentSlot >= 0
                    && NativeSstSlotAccess.currentOwner(manager, parentSlot) instanceof AizDrawBridgeObjectInstance parent
                    && !parent.isDestroyed()) {
                return parent;
            }
            return null;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            var parent = liveParent();
            if (parent != null) {
                int end = firstSegment == 0 ? UPPER_SEGMENT_COUNT : SEGMENT_COUNT;
                parent.drawSegments(firstSegment, end);
            }
        }

        @Override public int getX() { return x; }
        @Override public int getY() { return y; }
        @Override public int getOnScreenHalfWidth() { return 0x40; }
        @Override public int getOnScreenHalfHeight() { return 0x40; }
        @Override public int getTileOcclusionPaletteMask() { return 0b0111; }
        @Override public int getPriorityBucket() { return PRIORITY; }
        @Override public boolean isPersistent() { return true; }
        @Override public int romObjectCodePointerHighWord() { return 0x0002; }
    }

    /** Delayed, silent Map_Explosion puff: loc_1E6EC -> loc_1E71E -> loc_1E732. */
    static final class BridgeExplosion extends AbstractObjectInstance
            implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {
        private int delay;
        private boolean active;
        private int mappingFrame;
        private int frameTimer;

        BridgeExplosion(int x, int y, int delay) {
            this(new ObjectSpawn(x, y, 0, 0, 0, false, delay));
        }

        private BridgeExplosion(ObjectSpawn spawn) {
            super(spawn, "AIZDrawBridgeExplosion");
            delay = spawn.rawYWord();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (!active) {
                // loc_1E71E predecrements the byte and returns until signed underflow.
                delay = (byte) (delay - 1);
                if (delay >= 0) {
                    return;
                }
                active = true;
                frameTimer = 3;
            }
            // loc_1E726 falls straight into loc_1E732 on the reveal entry.
            if (--frameTimer < 0) {
                frameTimer = 7;
                if (++mappingFrame == 5) {
                    ObjectLifetimeOps.expireDynamic(this);
                }
            }
        }

        @Override
        public int getPriorityBucket() {
            // loc_1E6EC: move.w #$100,priority(a0).
            return RenderPriority.fromS3kWord(0x100);
        }

        @Override
        public boolean isHighPriority() {
            // loc_1E6EC: make_art_tile(ArtTile_Explosion,0,1).
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (!active || isDestroyed() || services().renderManager() == null) {
                return;
            }
            PatternSpriteRenderer renderer = services().renderManager().getExplosionRenderer();
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(mappingFrame, getX(), getY(), false, false);
            }
        }
    }

    private static final class FallingBridgeSegment extends AbstractObjectInstance implements SpawnRewindRecreatable {
        private int x;
        private int y;
        private int delay;
        private final SubpixelMotion.State motion;

        private FallingBridgeSegment(int x, int y, int delay) {
            super(new ObjectSpawn(x, y, 0x32, 0, 0, false, delay), "AIZDrawBridgeSegment");
            this.x = x;
            this.y = y;
            this.delay = delay;
            this.motion = new SubpixelMotion.State(x, y, 0, 0, 0, 0);
        }

        private FallingBridgeSegment(ObjectSpawn spawn) {
            super(spawn, "AIZDrawBridgeSegment");
            this.x = spawn.x();
            this.y = spawn.y();
            this.delay = spawn.rawYWord();
            this.motion = new SubpixelMotion.State(x, y, 0, 0, 0, 0);
        }

        @Override
        public int getX() {
            return x;
        }

        @Override
        public int getY() {
            return y;
        }

        @Override
        public boolean isPersistent() {
            return !isDestroyed();
        }

        @Override
        public int getPriorityBucket() {
            return RenderPriority.clamp(PRIORITY);
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public int getTileOcclusionPaletteMask() {
            return 0b0111;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            if (delay > 0) {
                delay--;
                return;
            }
            SubpixelMotion.objectFall(motion, 0x38);
            x = motion.x;
            y = motion.y;
            if (!isOnScreen(128)) {
                ObjectLifetimeOps.expireDynamic(this);
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.AIZ_DRAW_BRIDGE);
            if (renderer == null || !renderer.isReady()) {
                return;
            }
            renderer.drawFrameIndex(1, x, y, false, false);
        }
    }
}
