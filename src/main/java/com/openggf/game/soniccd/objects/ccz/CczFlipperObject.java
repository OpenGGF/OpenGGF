package com.openggf.game.soniccd.objects.ccz;

import com.openggf.game.PlayableEntity;
import com.openggf.game.soniccd.objects.common.CdSolidRules;
import com.openggf.game.soniccd.objects.common.CdStandOnObject;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.CameraRelativeDraw;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * Pinball flipper, object {@code $1E} ({@code FlipperObject}, objects/r3/bumper_flipper.asm:121-228). A $20 wide,
 * $10 high sloped platform (tile {@code $49D}, priority 1). While its animation is 0 it tests the player itself
 * ({@code FlipperCheckPlayer}, not SolidObject): within its width (unless the player is in the boredom animation
 * {@code $2B}) the surface is {@code oY} plus a byte of {@code FlipperTopSlope} (or {@code FlipperBottomSlope} when
 * the player moves up) at the player's column from the left edge ($40 minus it when flipped); when the player's feet
 * (head) are within 8 above to 8 below that surface he is placed on it and stands on the object ({@code StandOnObject},
 * common/solid_object.asm:50-138), or, moving up, loses his Y speed and takes his X speed as ground speed; otherwise
 * {@code GetOffObject} (common/solid_object.asm:3-46). The player's jump routine launches from it
 * ({@link CczFlipperLaunch}), which swings the flipper ({@link #flipperSwing}) and so stops its collision until the
 * animation returns to 0. The slope tables come from the stage file; the despawn is CheckObjDespawn.
 *
 * <p>StandOnObject's player-state writes go through the playable API ({@link CdStandOnObject}), and the standing
 * parent link ({@code obj.var_3d(a1)}) uses the player's rewind-captured latched solid contact so destructive rewind
 * relinks the recreated SST owner without a static table.
 */
@CameraRelativeDraw(CameraRelativeDraw.Use.CULL_ONLY)
public final class CczFlipperObject extends CczObject implements CczFlipper, ObjectVisualFacing.NonDirectional {
    private boolean holding;

    public CczFlipperObject(ObjectSpawn spawn) {
        super(spawn, "Flipper");
    }

    /**
     * The live flipper {@code player} stands on ({@code obj.var_3d(a0)} is a {@code $1E}), or {@code null}.
     *
     * <p>Reads the player's rewind-captured latched solid contact rather than a static map; any active non-flipper
     * {@code ObjectManager} solid ride supersedes the flipper immediately, matching {@code StandOnObjectSetParent}
     * (common/solid_object.asm:106-123).
     */
    public static CczFlipperObject standingOn(AbstractPlayableSprite player) {
        if (player == null || !player.isOnObject() || player.isLatchedSolidObjectReleased()) return null;
        if (!(player.getLatchedSolidObjectInstance() instanceof CczFlipperObject flipper)) return null;
        if (flipper.isDestroyed() || !flipper.holding) return null;
        var level = player.currentLevelManagerIfAvailable();
        var objects = level == null ? null : level.getObjectManager();
        if (objects != null) {
            if (!objects.getActiveObjects().contains(flipper)) return null;
            ObjectInstance riding = objects.getRidingObject(player);
            if (riding != null && riding != flipper) return null;
        }
        return flipper;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (routine == 0) {                                                // ObjFlipper_Init (:215-224), falls into Main
            routine = 2;
            tileWord = CczObjectArt.FLIPPER_TILE;
            spriteFlip = 0;
            priority = 1;
            width = 0x20;
            yRadius = 0x10;
        }
        if (animator == null) animator = CczObjectArt.animator(provider(), "flipperAnimations", 0);
        if ((animator == null || animator.anim == 0) && player instanceof AbstractPlayableSprite sprite) {
            checkPlayer(sprite);                                           // tst.b oAnim(a0); bne.s .Animate
        }
        animate();
    }

    /** ObjFlipper_CheckPlayer (:249-333). */
    private boolean checkPlayer(AbstractPlayableSprite p) {
        if (p.getAnimationId() == 0x2B) return noCollide(p);
        int d0 = (short) (p.getCentreX() - x + width);
        if (d0 < 0 || d0 >= 2 * width) return noCollide(p);
        int column = (p.getCentreX() - (x - width)) & 0xFFFF;
        if ((statusFlip & 1) != 0) column = (0x40 - column) & 0xFFFF;
        boolean movingUp = p.getYSpeed() < 0;
        var provider = provider();
        if (provider == null) return noCollide(p);
        int slope = CczObjectCatalogue.offset(provider.payload(), movingUp ? "flipperBottomSlope" : "flipperTopSlope");
        if (slope < 0) return noCollide(p);
        int surface = (provider.image().u8(slope + (column & 0x3F)) << 24 >> 24) + y;
        surface &= 0xFFFF;
        int radius = p.getYRadius();
        if (movingUp) radius = -radius;
        int feetY = (surface - radius) & 0xFFFF;                           // sub.w d3,d1
        int d3 = (short) (radius + p.getCentreY() - surface + 8);
        if (d3 < 0 || d3 >= 0x10) return noCollide(p);                     // bmi; cmpi.w #$10,d3; bcc
        NativePositionOps.writeYPosPreserveSubpixel(p, feetY);             // move.w d1,oY(a1)
        if (!movingUp) {
            standOn(p);
        } else {
            p.setYSpeed((short) 0);                                        // .HitBottom
            p.setGSpeed(p.getXSpeed());
        }
        return true;
    }

    /** StandOnObject through {@link CdStandOnObject}; the flipper's {@link #holding} is its "stood on" bit. */
    private void standOn(AbstractPlayableSprite p) {
        boolean wasOnObject = p.isOnObject();
        CczFlipperObject previousFlipper = standingOn(p);
        boolean alreadyOnThis = wasOnObject && previousFlipper == this;
        CdStandOnObject.apply(p, holding, alreadyOnThis);
        holding = true;
        if (!alreadyOnThis) {
            if (wasOnObject && previousFlipper != null) {
                previousFlipper.holding = false;                           // bclr #3,obj.flags(a2) (common/solid_object.asm:116)
            }
            var objects = services().objectManager();
            if (objects != null) {
                ObjectInstance previousRiding = objects.getRidingObject(p);
                if (previousRiding != null && previousRiding != this) {
                    if (wasOnObject) {
                        objects.releaseRidingObject(p, previousRiding);    // bclr #3,obj.flags(a2) + clear oPlayerStandObj
                    } else {
                        objects.clearRidingObject(p);
                    }
                }
            }
            p.setLatchedSolidObject(spawn.objectId(), this);               // StandOnObjectStoreParent (common/solid_object.asm:118-123)
        }
    }

    /** .NoCollide: GetOffObject (common/solid_object.asm:3-46) for a player this flipper holds (charge-stop SFX unmodelled). */
    private boolean noCollide(AbstractPlayableSprite p) {
        if (holding && p.isOnObject()) {
            var objects = services().objectManager();
            ObjectInstance riding = objects == null ? null : objects.getRidingObject(p);
            if (p.getLatchedSolidObjectInstance() == this) {
                if (riding != null && riding != this) {
                    // Another ReevaluatingSolidObject already took over obj.var_3d(a1) (StandOnObjectSetParent,
                    // common/solid_object.asm:106-123): clear this flipper's superseded bit and stale latch
                    // without disturbing the player's active ride.
                    holding = false;
                    p.setLatchedSolidObject(0, null);
                    p.setInteractSlotIndex(-1);
                    return false;
                }
                holding = false;
                p.setLatchedSolidObject(0, null);                          // clr.b obj.var_3d(a1) (common/solid_object.asm:40)
                p.setInteractSlotIndex(-1);
                // GetOffObject's player writes (common/solid_object.asm:28-44): no stick, in the air, off the object,
                // object control released unless hidden or drowning, and a boredom ($2B) player stays grounded.
                p.setStickToConvex(false);
                p.setAir(true);
                p.setOnObject(false);
                if (!p.isHidden() && p.getAnimationId() != CdSolidRules.INSTANCE.drowningAnimation() && p.isObjectControlled()) {
                    p.setObjectControlled(false);
                }
                if (p.getAnimationId() == CdSolidRules.INSTANCE.giveUpAnimation()) p.setAir(false);
            }
        } else if (!p.isOnObject() && p.getLatchedSolidObjectInstance() == this) {
            // Player already cleared obj.flags bit 3 elsewhere (e.g. spring/bumper): drop the stale latch/slot so a
            // later ReevaluatingSolidObject ride cannot see a cleared interact slot, while preserving this flipper's
            // stood-on bit as GetOffObject does when player bit 3 is clear (common/solid_object.asm:6-7).
            p.setLatchedSolidObject(0, null);
            p.setInteractSlotIndex(-1);
        }
        return false;
    }

    @Override public int flipperX() { return x; }
    @Override public int flipperY() { return y; }
    @Override public int flipperWidth() { return width; }
    @Override public boolean flipperFlippedHorizontally() { return (statusFlip & 1) != 0; }

    @Override
    public void flipperSwing() {
        if (animator == null) animator = CczObjectArt.animator(provider(), "flipperAnimations", 0);
        if (animator != null) animator.anim = 1;                           // move.b #1,oAnim(a1)
    }

    @Override protected boolean despawnsByCheckObjDespawn() { return true; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        drawSheet(CczObjectArt.FLIPPER, mapFrame);
    }

    public boolean holding() { return holding; }
}
