package com.openggf.game.sonic3k.objects;

import com.openggf.debug.DebugRenderContext;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.BreakableSpikes;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Object 0x3F - HCZ Conveyor Spike (Hydrocity Zone).
 *
 * <p>A spike-ball hazard attached to the path data owned by {@link HCZConveyorBeltObjectInstance}.
 * The subtype low nibble selects one of the shared HCZ conveyor bounds. The object rides the top
 * run, wraps around the right-hand pulley, traverses the bottom run, then wraps around the left
 * pulley back to the top. The ROM implements the curve sections with a packed signed-word table;
 * this class mirrors that table walk directly.</p>
 *
 * <p>ROM references: {@code Obj_HCZConveryorSpike} (sonic3k.asm:66671-66754),
 * {@code word_31124} shared conveyor bounds, {@code word_31664} curve table,
 * {@code Map_HCZConveyorSpike}, {@code ArtTile_HCZSpikeBall}.</p>
 */
public class HCZConveyorSpikeObjectInstance extends AbstractObjectInstance
        implements BreakableSpikes, RewindRecreatable, TouchResponseProvider, ObjectVisualFacing.NonDirectional {

    private static final String ART_KEY = Sonic3kObjectArtKeys.HCZ_CONVEYOR_SPIKE;

    private static final int PRIORITY = 5; // ROM: priority = $280
    private static final int WIDTH_PIXELS = 0x0C;
    private static final int HEIGHT_PIXELS = 0x0C;
    private static final int COLLISION_FLAGS = 0x8B;
    private static final int SPEED = 2;
    private static final int TRACK_Y_OFFSET = 0x18;
    private static final int RIGHT_ARC_START_ANGLE = 0x40;
    private static final int ARC_MASK = 0x7E;
    private static final int ARC_Y_TABLE_OFFSET = 0x20;

    // Curve table word_31664. The ROM indexes this with byte offsets (0,2,4...),
    // and reads Y from the same table at +$20 bytes.
    private static final int[] CURVE_TABLE = {
            0x00, 0x02, 0x04, 0x06, 0x09, 0x0B, 0x0D, 0x0F,
            0x10, 0x12, 0x13, 0x15, 0x16, 0x16, 0x17, 0x17,
            0x18, 0x17, 0x17, 0x16, 0x16, 0x15, 0x13, 0x12,
            0x10, 0x0F, 0x0D, 0x0B, 0x09, 0x06, 0x04, 0x02,
            0x00, -0x03, -0x05, -0x07, -0x0A, -0x0C, -0x0E, -0x10,
            -0x11, -0x13, -0x14, -0x16, -0x17, -0x17, -0x18, -0x18,
            -0x18, -0x18, -0x18, -0x17, -0x17, -0x16, -0x14, -0x13,
            -0x11, -0x10, -0x0E, -0x0C, -0x0A, -0x07, -0x05, -0x03,
            0x00, 0x02, 0x04, 0x06, 0x09, 0x0B, 0x0D, 0x0F,
            0x10, 0x12, 0x13, 0x15, 0x16, 0x16, 0x17, 0x17,
    };

    private enum State {
        MOVE_RIGHT,
        CURVE_RIGHT,
        MOVE_LEFT,
        CURVE_LEFT
    }

    private int centerY;
    private int leftBound;
    private int rightBound;

    private State state;
    private int angle;
    private int centerX;
    private int currentX;
    private int currentY;

    public HCZConveyorSpikeObjectInstance(ObjectSpawn spawn) {
        super(spawn, "HCZConveyorSpike");
        this.leftBound = HCZConveyorBeltObjectInstance.beltLeft(spawn.subtype());
        this.rightBound = HCZConveyorBeltObjectInstance.beltRight(spawn.subtype());
        this.centerX = spawn.x();
        this.centerY = spawn.y();
        this.currentX = spawn.x();

        boolean lowerTrack = (spawn.renderFlags() & 0x01) != 0;
        if (lowerTrack) {
            this.currentY = centerY + TRACK_Y_OFFSET;
            this.state = State.MOVE_LEFT;
            this.angle = 0;
        } else {
            this.currentY = centerY - TRACK_Y_OFFSET;
            this.state = State.MOVE_RIGHT;
            this.angle = RIGHT_ARC_START_ANGLE;
        }
    }

    @Override
    public HCZConveyorSpikeObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new HCZConveyorSpikeObjectInstance(ctx.spawn());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        switch (state) {
            case MOVE_RIGHT -> updateMoveRight();
            case CURVE_RIGHT -> updateCurveRight();
            case MOVE_LEFT -> updateMoveLeft();
            case CURVE_LEFT -> updateCurveLeft();
        }

        updateDynamicSpawn(currentX, currentY);

        // HCZConveyorSpike_DisplayOrDelete (sonic3k.asm:66760-66782)
        // tests the two ends of the belt, even if this spike is far behind.
        if (HCZConveyorBeltObjectInstance.outsideBeltRange(
                services().camera().getX(), viewportWidth(), leftBound, rightBound)) {
            ObjectLifetimeOps.destroyRespawnableOffscreen(this);
        }
    }

    @Override public boolean usesCustomOutOfRangeCheck() { return true; }
    @Override public int getOnScreenHalfWidth() { return WIDTH_PIXELS; }
    @Override public int getOnScreenHalfHeight() { return HEIGHT_PIXELS; }

    private void updateMoveRight() {
        currentX += SPEED;
        if (currentX == rightBound) {
            state = State.CURVE_RIGHT;
            centerX = currentX;
        }
    }

    private void updateCurveRight() {
        angle = (angle - 2) & ARC_MASK;
        if (angle == 0) {
            state = State.MOVE_LEFT;
        }
        currentX = centerX + curveWord(angle);
        currentY = centerY + curveWord(angle + ARC_Y_TABLE_OFFSET);
    }

    private void updateMoveLeft() {
        currentX -= SPEED;
        if (currentX == leftBound) {
            state = State.CURVE_LEFT;
            centerX = currentX;
        }
    }

    private void updateCurveLeft() {
        angle = (angle - 2) & ARC_MASK;
        if (angle == RIGHT_ARC_START_ANGLE) {
            state = State.MOVE_RIGHT;
        }
        currentX = centerX + curveWord(angle);
        currentY = centerY + curveWord(angle + ARC_Y_TABLE_OFFSET);
    }

    private static int curveWord(int byteOffset) {
        return CURVE_TABLE[(byteOffset & 0xFF) >> 1];
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(ART_KEY);
        if (renderer != null) {
            renderer.drawFrameIndex(0, currentX, currentY, false, false);
        }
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
    public int getCollisionFlags() {
        return isDestroyed() ? 0 : COLLISION_FLAGS;
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(PRIORITY);
    }

    @Override
    public void appendDebugRenderCommands(DebugRenderContext ctx) {
        if (ctx == null) return;
        ctx.drawRect(currentX, currentY, WIDTH_PIXELS, HEIGHT_PIXELS,
                0.8f, 0.8f, 0.2f);
    }
}
