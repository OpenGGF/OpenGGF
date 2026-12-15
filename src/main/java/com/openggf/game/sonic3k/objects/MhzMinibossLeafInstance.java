package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;

import java.util.List;

/** Flame leaf released by loc_757D6 during the MHZ miniboss encounter. */
final class MhzMinibossLeafInstance extends AbstractObjectInstance
        implements SpawnRewindRecreatable, RomWorldPositionedObject, ObjectVisualFacing.NonDirectional {
    // Entries of word_75C4A reached by the even offset masked with $1E (sonic3k.asm:156595-156611).
    private static final int[] X_VELOCITY_BY_HEIGHT = {
            0x400, 0x400, 0x400, 0x400, 0x380, 0x300, 0x280, 0x200,
            0x180, 0x140, 0x100, 0x0C0, 0x080, 0x080, 0x080, 0x080
    };

    private final SubpixelMotion.State motion;
    private boolean initialized;
    private int xAcceleration;
    private int yAcceleration;
    private boolean coastingHorizontally;
    private boolean coastingVertically;

    MhzMinibossLeafInstance(ObjectSpawn spawn) {
        super(spawn, "MHZ Miniboss Leaf");
        motion = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, 0, 0);
    }

    @Override
    public int getX() {
        return motion.x;
    }

    @Override
    public int getY() {
        return motion.y;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!initialized) {
            initializeAtFirstDispatch();
            return;
        }

        // loc_75A24 branches around its X write for a result of +$100 or more.
        // A result strictly between -$100 and +$100 is written once, then the
        // leaf coasts horizontally and uses +1 for Y (sonic3k.asm:156387-156415).
        if (!coastingHorizontally) {
            int nextXVelocity = motion.xVel + xAcceleration;
            if (nextXVelocity < 0x100) {
                motion.xVel = nextXVelocity;
                coastingHorizontally = nextXVelocity > -0x100;
            }
        }
        if (!coastingVertically) {
            motion.yVel += coastingHorizontally ? 1 : yAcceleration;
            coastingVertically = motion.yVel >= 0x80;
        }
        SubpixelMotion.moveSprite2(motion);
        // loc_75A6C tests the bit left by the preceding Render_Sprites pass
        // after moving (sonic3k.asm:156416-156424).
        if (!isWithinSolidContactBounds()) {
            ObjectLifetimeOps.expireDynamic(this);
        }
    }

    private void initializeAtFirstDispatch() {
        // loc_759FC calls sub_75C06 before setting y_pos to Camera_Y_pos+$AC
        // (sonic3k.asm:156376-156384, 156568-156591).
        initialized = true;
        int cameraY = services().camera().getY() & 0xFFFF;
        int heightIndex = ((cameraY + 0xE0 - motion.y) >>> 4) & 0x0F;
        int random = services().rng().nextRaw();
        int direction = (random & 2) == 0 ? 1 : -1;
        motion.xVel = direction * (X_VELOCITY_BY_HEIGHT[heightIndex] + (random & 0x1FF));
        xAcceleration = -direction * 0x0C;
        yAcceleration = -(((random >>> 16) & 0x0F) + 8);
        motion.y = (cameraY + 0xAC) & 0xFFFF;
    }

    @Override
    public boolean participatesInRomWorldTransitionOffset() {
        return initialized;
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        motion.x = (motion.x + offsetX) & 0xffff;
        motion.y = (motion.y + offsetY) & 0xffff;
    }

    @Override public boolean isPersistent() { return true; }
    @Override public int getOnScreenHalfWidth() { return 4; }
    @Override public int getOnScreenHalfHeight() { return 4; }
    // ObjDat3_6646E sets priority word 0 and art bit 15 (sonic3k.asm:134925-134929).
    @Override public int getPriorityBucket() { return RenderPriority.bucket(0); }
    @Override public boolean isHighPriority() { return true; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!initialized) {
            return;
        }
        var renderer = getRenderer(Sonic3kObjectArtKeys.MHZ2_CUTSCENE_KNUCKLES_LEAVES);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(0, motion.x, motion.y, false, false);
        }
    }
}
