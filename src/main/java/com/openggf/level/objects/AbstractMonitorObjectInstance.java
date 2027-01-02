package com.openggf.level.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;

import com.openggf.game.rewind.GenericFieldCapturer;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

import java.util.List;

/**
 * Shared base class for monitor (item box) objects across all games.
 * <p>
 * Encapsulates the monitor icon physics shared by S1, S2, and S3K.
 * Normally the icon rises with initial velocity {@code -0x300},
 * decelerates at {@code +0x18} per frame, waits {@code 0x1D} frames at
 * the apex (applying the power-up effect), then self-destructs.
 * <p>
 * Subclasses provide game-specific power-up logic via {@link #applyPowerup}.
 * <p>
 * ROM references: Pow_Move / Pow_ChkX; S3K loc_1D83C supplies the inverted branch.
 */
public abstract class AbstractMonitorObjectInstance extends AbstractObjectInstance {

    // From disassembly: Pow_Main sets obVelY = -$300
    protected static final int ICON_INITIAL_VELOCITY = -0x300;

    // From disassembly: Pow_Move adds $18 to obVelY per frame
    protected static final int ICON_RISE_ACCEL = 0x18;

    // From disassembly: Pow_Move sets timer to $1D (29 frames)
    protected static final int ICON_WAIT_FRAMES = 0x1D;

    // Icon rising state (PowerUp object in disassembly)
    protected boolean iconActive;
    protected int iconSubY;
    protected int iconVelY;
    protected int iconWaitFrames;
    protected boolean effectApplied;
    // Captured/restored explicitly via captureRewindState/restoreRewindState
    // overrides below using the player's stable sprite code, because
    // PlayableEntity is a live reference type that the generic field capturer
    // cannot serialize.
    protected PlayableEntity effectTarget;
    protected boolean iconPendingInit;

    protected AbstractMonitorObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
    }

    /** Draws the first piece of a monitor mapping; visibility remains the caller's decision. */
    protected final void drawMonitorIcon(int frameIndex, int x, int y) {
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }
        PatternSpriteRenderer renderer = renderManager.getMonitorRenderer();
        ObjectSpriteSheet sheet = renderManager.getMonitorSheet();
        if (renderer == null || !renderer.isReady() || sheet == null
                || frameIndex < 0 || frameIndex >= sheet.getFrameCount()) {
            return;
        }
        SpriteMappingFrame frame = sheet.getFrame(frameIndex);
        if (frame == null || frame.pieces().isEmpty()) {
            return;
        }
        renderer.drawPieces(List.of(frame.pieces().get(0)), x, y, false, false);
    }

    /**
     * Starts the icon-rise sequence. Call from {@code breakMonitor()} in subclasses
     * after setting the monitor to broken state.
     *
     * @param originY the Y position (pixels) from which the icon rises
     * @param player  the player who broke the monitor (receives the power-up, unless a Heroes
     *                mode switch hands the leader role on before the icon reaches its apex)
     */
    protected void startIconRise(int originY, PlayableEntity player) {
        iconActive = true;
        iconSubY = originY << 8;
        iconVelY = isIconRiseInverted() ? -ICON_INITIAL_VELOCITY : ICON_INITIAL_VELOCITY;
        iconWaitFrames = 0;
        effectApplied = false;
        effectTarget = player;
        // ROM Pow_Main / Obj2E_Init falls through to the rise routine on the
        // monitor-content object's first execution. Embedded monitor shells can
        // opt into skipping the parent shell's same-frame post-break update.
        iconPendingInit = delayFirstIconUpdateAfterBreak();
    }

    /** Whether the contents use the native upside-down rise routine. */
    protected boolean isIconRiseInverted() {
        return false;
    }

    protected boolean delayFirstIconUpdateAfterBreak() {
        return false;
    }

    /**
     * Update the rising icon and apply power-up effect when it reaches the apex.
     * <p>
     * State machine: rise (velocity &lt; 0) -> apply effect -> wait -> deactivate.
     * <p>
     * ROM: Pow_Move, Pow_ChkX; the inverted S3K branch retains its zero-speed tick.
     */
    protected void updateIcon() {
        if (!iconActive) {
            return;
        }
        if (iconPendingInit) {
            iconPendingInit = false;
            return;
        }
        boolean inverted = isIconRiseInverted();
        // S3K loc_1D83C branches on BMI, not BLE: the inverted path moves
        // once at zero velocity and awards its effect one tick later. After
        // the award, the native routine changes; do not re-enter motion at zero.
        if (!effectApplied && (inverted ? iconVelY >= 0 : iconVelY < 0)) {
            iconSubY += iconVelY;
            iconVelY += inverted ? -ICON_RISE_ACCEL : ICON_RISE_ACCEL;
            return;
        }
        if (!effectApplied && effectTarget != null) {
            // ROM tests y_vel before moving the monitor icon. When the
            // previous rise step adds $18 up to zero, the effect branch waits
            // until the next object update. See Obj2E_Raise (s2.asm:25785-25813),
            // Pow_Move (_incObj/26, 2E Monitors and Power-Ups.asm:248-259)
            // and loc_1D850 (sonic3k.asm:40777-40791).
            iconVelY = 0;
            iconWaitFrames = ICON_WAIT_FRAMES;
            // A held script supplies a private contact actor. Its inventory
            // and silent audio backend are never the recipient of the item.
            ObjectServices ctx = tryServices();
            PlayableEntity breaker = ctx instanceof PlatformServices room ? room.recipient : effectTarget;
            applyPowerup(ctx == null ? breaker
                    : SpriteManagerInternalAccess.itemRecipient(ctx.spriteManager(), breaker));
            effectApplied = true;
            effectTarget = null;
            return;
        }

        // Waiting phase: count down then deactivate icon
        if (iconWaitFrames > 0) {
            iconWaitFrames--;
            return;
        }
        iconActive = false;
        onIconDeactivated();
    }

    /** A stop is populated before it scrolls into the native spawn window. */
    @Override public boolean isPersistent() {
        return tryServices() instanceof PlatformServices || super.isPersistent();
    }

    /** Centre of the shell supported by a stationary or dipping supply platform. */
    protected final int mountedY(int otherwise) {
        return tryServices() instanceof PlatformServices room ? room.mount.applyAsInt(getX()) : otherwise;
    }

    protected final com.openggf.physics.TerrainCheckResult floorBelowMonitor(int y, int radius) {
        if (tryServices() instanceof PlatformServices room) {
            return new com.openggf.physics.TerrainCheckResult(room.mount.applyAsInt(getX()) - y, (byte) 0, -1);
        }
        return com.openggf.physics.ObjectTerrainUtils.checkFloorDist(getX(), y, radius);
    }

    /**
     * Apply the game-specific power-up effect to the player.
     * Called exactly once when the icon reaches its apex.
     *
     * @param player the recipient: the player who broke the monitor, or the current leader when
     *               Heroes mode has made that player a follower since
     */
    protected abstract void applyPowerup(PlayableEntity player);

    /**
     * Hook called when the icon finishes its wait timer and deactivates.
     * Subclasses can override to clear rendering references or child slots.
     * Default implementation does nothing.
     */
    protected void onIconDeactivated() {
        // Default no-op; subclasses may override.
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        PerObjectRewindSnapshot snapshot = super.captureRewindState(context);
        if (snapshot.genericState() == null && snapshot.compactGenericState() == null) {
            var genericState = GenericFieldCapturer.captureObjectSubclassScalars(this);
            if (!genericState.keys().isEmpty()) {
                snapshot = snapshot.withGenericState(genericState);
            }
        }
        String code = (effectTarget instanceof Sprite sprite) ? sprite.getCode() : null;
        return snapshot.withObjectSubclassExtra(
                new PerObjectRewindSnapshot.MonitorRewindExtra(code));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot, RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        // Default to null so a missing/unmatched extra leaves no stale recipient.
        effectTarget = null;
        if (snapshot.objectSubclassExtra()
                instanceof PerObjectRewindSnapshot.MonitorRewindExtra extra
                && extra.effectTargetSpriteCode() != null) {
            ObjectServices ctx = tryServices();
            SpriteManager spriteManager = ctx != null ? ctx.spriteManager() : null;
            if (spriteManager != null) {
                Sprite sprite = spriteManager.getSprite(extra.effectTargetSpriteCode());
                if (sprite instanceof PlayableEntity player) {
                    effectTarget = player;
                }
            }
        }
    }
}
