package com.openggf.game.soniccd.objects.shared;

import com.openggf.audio.GameSound;
import com.openggf.game.PlayableEntity;
import com.openggf.game.soniccd.player.CdSonicAnimation;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.game.soniccd.objects.common.CdObject;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.ReevaluatingSolidObject;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * The upward spring riding a moving spring ({@code ObjSpring} with a parent: {@code oVar34}, offset
 * {@code oVar38}/{@code oVar39}, objects/spring.asm:3-97's spawn at :52-61, and the spring's upward
 * routine and follow). This spring tests the player before it refreshes its position from the parent
 * and the offset. Despawn is the spring's own chunk check on its
 * initial X.
 *
 * <p>Its parents are the {@link Carrier}s: Collision Chaos' block, Palmtree Panic's platform, Quartz Quadrant's
 * platform and the moving spring. Each spawns it through an owned spawn helper, so a rewind capture records the
 * parent's identity as the spring's construction family and a destructive restore rebuilds it under that parent.
 */
public final class SharedAttachedSpring extends CdObject
        implements ReevaluatingSolidObject, ObjectVisualFacing.NonDirectional, RewindRecreatable {
    /**
     * A parent whose spawn routine attaches this spring ({@code oVar34}). Only a carrier can own a rebuilt spring.
     */
    public interface Carrier extends ObjectInstance { }

    /** ObjSpring_Speeds: $F000 red, $F600 yellow (Spring/Main.asm:243-244). */
    private static final int[] SPEEDS = {-0x1000, -0x0A00};

    private final ObjectInstance parent;
    /** {@code oVar38} / {@code oVar39}: the spring's own SST bytes, so a rewind restores them with its other fields. */
    private int offsetX;
    private int offsetY;
    private final int speed;
    private final int initialX;
    private boolean animating;
    private boolean resetPending;
    private transient CdAnimator animator;
    // The script's $FC command determines when this spring can launch again.
    private final CdAnimator.StageRewind rewindAnimation =
            new CdAnimator.StageRewind(() -> artProvider().image(), () -> animator, restored -> animator = restored);
    private int mapFrame;

    public SharedAttachedSpring(ObjectSpawn spawn, ObjectInstance parent, int offsetX, int offsetY) {
        super(spawn, "MoveSpringTop");
        this.parent = parent;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.initialX = spawn.x();
        this.priority = 4;
        this.width = 0x10;
        this.yRadius = 8;
        this.tileWord = CdObjectArtProvider.SPRING_TILE;
        if ((spawn.subtype() & 2) != 0) tileWord |= 0x2000;
        this.speed = SPEEDS[(spawn.subtype() >> 1) & 1];
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (renderFlagOnScreen()) {
            if (resetPending) {
                resetPending = false;
                animating = false;
                mapFrame = 0;
                if (animator != null) animator.restart();
            } else if (animating) {
                if (animator == null) animator = animator(e -> e.springAnimations(), 0);
                if (animator != null) {
                    if (animator.step() == 2) resetPending = true; else mapFrame = animator.mapFrame();
                }
            } else if (player instanceof AbstractPlayableSprite sprite && solidObject(Entry.SOLID)) {
                launch(sprite);
            }
        }
        x = (parent.getX() + offsetX) & 0xFFFF;
        y = (parent.getY() + offsetY) & 0xFFFF;
    }

    /** ObjSpring_Main_Up .Action (Spring/Main.asm:267-276). */
    private void launch(AbstractPlayableSprite player) {
        NativePositionOps.addYPosPreserveSubpixel(player, 8);
        player.setYSpeed((short) speed);
        player.setAir(true);
        player.setOnObject(false);
        player.setAnimationId(CdSonicAnimation.SPRING);
        clearStoodOn();
        animating = true;
        if (animator != null) animator.restart();
        services().playSfx(GameSound.SPRING);
    }

    /**
     * A destructive restore rebuilds the spring under its captured parent, the slot its {@code oVar34} names. Natively
     * the spring only follows that parent; with no captured carrier in the restored population it has nothing to
     * follow, so it is not rebuilt. The offsets are the spring's own {@code oVar38}/{@code oVar39} (a Quartz Quadrant
     * platform gives each of its springs a different X), restored from the capture with the rest of its fields.
     */
    @Override
    public SharedAttachedSpring recreateForRewind(RewindRecreateContext context) {
        Carrier carrier = context.capturedParent(Carrier.class);
        return carrier == null ? null : new SharedAttachedSpring(context.spawn(), carrier, 0, 0);
    }

    @Override public Role solidRole() { return Role.SPRING; }
    @Override public boolean solidSpringFacesUp() { return true; }

    @Override protected boolean despawnsByCheckObjDespawn() { return true; }
    @Override protected int despawnX() { return initialX; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        drawFrame(CdObjectArtProvider.SPRING_UP, mapFrame, false, false);
    }
}
