package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SpritePassSubmission;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.objects.SubpixelMotion;

import java.util.List;

/**
 * Rock chip sharing {@code loc_43A6C} (sonic3k.asm:89105-89116; {@code Map_LRZRockDebris} at
 * ROM {@code $43B12}), entered by two distinct initializers:
 *
 * <ul>
 *   <li>{@code sub_439EC} (sonic3k.asm:89070-89101) from a grinding {@code Obj_LRZSpikeBall}:
 *       writes {@code loc_43A6C}, {@code Map_LRZRockDebris}, {@code make_art_tile($0D3,2,1)},
 *       {@code ori.b #$84,render_flags}, {@code priority} zero, a {@code 4 x 4} box, and draws
 *       one {@code Random_Number} immediately at spawn ({@link #launch(int)}).</li>
 *   <li>{@code loc_904BA} (sonic3k.asm:197421-197443) from {@code ChildObjDat_90658} on a lower
 *       {@code Obj_LRZRockCrusher} piece: runs on the allocated child's own turn, installs
 *       {@code ObjDat3_9061A} (sonic3k.asm:197545-197549), switches to {@code loc_43A6C}, sets
 *       {@code render_flags} bit 7, and rolls signed velocities from one {@code Random_Number}
 *       draw without moving or calling {@code Draw_Sprite} on that turn.</li>
 * </ul>
 *
 * <p>{@code loc_43A6C} advances four mapping frames under {@code MoveSprite} ({@code $38} gravity)
 * and deletes itself the first frame {@code render_flags} bit 7 is clear -- "was drawn last
 * frame", the same reading {@link LrzFireballLauncherObjectInstance} records for {@code $1B}.
 */
public final class LrzRockDebrisInstance extends AbstractObjectInstance
        implements RewindRecreatable, SpritePassSubmission {

    /** {@code move.w #0,priority(a1)} (sonic3k.asm:89085) / {@code ObjDat3_9061A} (:197548). */
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x0000);
    /** {@code move.b #4,width_pixels(a1)} / {@code height_pixels(a1)} (:89086-89087, :197549). */
    private static final int HALF_SIZE = 4;

    private final SubpixelMotion.State motion;
    /** ROM {@code mapping_frame(a1)}. */
    private int mappingFrame;
    /** True while awaiting {@code loc_904BA} (sonic3k.asm:197421-197443) on this child's turn. */
    private boolean crusherInitPending;
    /**
     * False until the first {@code loc_43A6C} pass. Both {@code sub_439EC}'s
     * {@code ori.b #$84,render_flags(a1)} (sonic3k.asm:89084) and {@code loc_904BA}'s
     * {@code bset #7,render_flags(a0)} (sonic3k.asm:197425) set bit 7 for the first
     * {@code loc_43A6C} pass; afterwards only Render_Sprites writes it from the {@code 4 x 4}
     * box after {@code MoveSprite}.
     */
    private boolean initialised;

    public LrzRockDebrisInstance(int x, int y, int xVel, int yVel) {
        super(new ObjectSpawn(x & 0xFFFF, y & 0xFFFF, 0, 0, 0, false, 0), "LRZRockDebris");
        this.motion = new SubpixelMotion.State(x & 0xFFFF, y & 0xFFFF, 0, 0, xVel, yVel);
    }

    private LrzRockDebrisInstance(int x, int y, int subtype, boolean crusherInitPending) {
        super(new ObjectSpawn(x & 0xFFFF, y & 0xFFFF, 0, subtype & 0xFF, 0, false, 0), "LRZRockDebris");
        this.motion = new SubpixelMotion.State(x & 0xFFFF, y & 0xFFFF, 0, 0, 0, 0);
        this.crusherInitPending = crusherInitPending;
    }

    /**
     * Creates a rock-crusher chip queued to run {@code loc_904BA} (sonic3k.asm:197421-197443)
     * on its own slot turn. The paired chips use opposite horizontal directions.
     */
    static LrzRockDebrisInstance forCrusher(int x, int y, int subtype) {
        return new LrzRockDebrisInstance(x, y, subtype, true);
    }

    @Override
    public LrzRockDebrisInstance recreateForRewind(RewindRecreateContext ctx) {
        return ObjectConstructionContext.construct(ctx.objectServices(),
                () -> new LrzRockDebrisInstance(ctx.spawn().x(), ctx.spawn().y(), ctx.spawn().subtype(), false));
    }

    /**
     * The rest of {@code sub_439EC} after {@code AllocateObjectAfterCurrent} succeeded
     * (sonic3k.asm:89088-89098): one {@code Random_Number} draw. Its low word masked to
     * {@code $1FF} less {@code $100} is {@code x_vel}, and that value {@code asr.w #4} moves
     * {@code x_pos}; the swapped high word masked to {@code $1FF} plus {@code -$400} is
     * {@code y_vel}.
     */
    void launch(int random) {
        int xVel = (short) ((random & 0x1FF) - 0x100);
        motion.xVel = xVel;
        motion.x = (motion.x + (xVel >> 4)) & 0xFFFF;
        motion.yVel = (short) (((random >>> 16) & 0x1FF) - 0x400);
        updateDynamicSpawn(motion.x, motion.y);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (crusherInitPending) {
            initForCrusher();
            return;
        }
        // loc_43A6C (sonic3k.asm:89105-89115) skips the first visibility check via bit 7.
        boolean wasRendered = !initialised || isWithinSolidContactBounds();
        initialised = true;
        if (!wasRendered) {
            // loc_43A88 (sonic3k.asm:89114-89115) releases this dynamic slot.
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        // addq.b #1,mapping_frame(a0) / andi.b #3 (:89108-89109).
        mappingFrame = (mappingFrame + 1) & 3;
        // jsr (MoveSprite): gravity $38 (sonic3k.asm:36078).
        SubpixelMotion.moveSprite(motion, SubpixelMotion.S3K_GRAVITY);
        updateDynamicSpawn(motion.x, motion.y);
    }

    /**
     * {@code loc_904BA} (sonic3k.asm:197421-197443): installs {@code ObjDat3_9061A}, switches
     * to {@code loc_43A6C}, sets {@code render_flags} bit 7, and rolls signed velocities from
     * one {@code Random_Number} draw without moving or submitting a sprite on this turn.
     */
    private void initForCrusher() {
        crusherInitPending = false;
        int random = services().rng().nextRaw();
        int speed = 0x200 + (random & 0x1FF);
        motion.xVel = spawn.subtype() == 0 ? speed : -speed;
        motion.yVel = -(0x300 + ((random >>> 16) & 0x1FF));
    }

    @Override
    public boolean submitsToSpritePass() {
        // loc_904BA returns without Draw_Sprite; loc_43A6C queues a sprite on every live pass.
        return initialised && !isDestroyed();
    }

    /** ROM {@code mapping_frame(a1)}. */
    public int mappingFrame() {
        return mappingFrame;
    }

    /** ROM {@code x_vel(a1)}. */
    public int xVel() {
        return (short) motion.xVel;
    }

    /** ROM {@code y_vel(a1)}. */
    public int yVel() {
        return (short) motion.yVel;
    }

    public int getCentreX() {
        return motion.x & 0xFFFF;
    }

    public int getCentreY() {
        return motion.y & 0xFFFF;
    }

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public boolean isHighPriority() {
        // make_art_tile($0D3,2,1) (sonic3k.asm:89083,197547) sets the priority bit.
        return true;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return HALF_SIZE;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return HALF_SIZE;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!submitsToSpritePass()) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LRZ_ROCK_DEBRIS);
        if (renderer == null) {
            return;
        }
        renderer.drawFrameIndex(mappingFrame, getX(), getY(), false, false);
    }
}
