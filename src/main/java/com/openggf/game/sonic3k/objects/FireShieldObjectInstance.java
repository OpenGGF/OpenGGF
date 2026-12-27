package com.openggf.game.sonic3k.objects;

import com.openggf.game.internal.CarriedShieldAnimation;
import com.openggf.game.GameModule;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.ShieldType;
import com.openggf.level.objects.ShieldObjectInstance;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.SolidWireCommands;
import com.openggf.graphics.RenderPriority;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * Fire Shield visual object for S3K.
 * Uses DPLC-driven ROM art with animation scripts from Ani_FireShield.
 */
public class FireShieldObjectInstance extends ShieldObjectInstance implements CarriedShieldAnimation {
    private static final int REAR_FRAME_THRESHOLD = 0x0F;

    private final ShieldAnimationArtLifecycle animationLifecycle = new ShieldAnimationArtLifecycle(0);

    public FireShieldObjectInstance(AbstractPlayableSprite player) {
        super(player);
    }

    @Override
    public boolean matchesShieldType(ShieldType type) {
        return type == ShieldType.FIRE;
    }

    @Override
    public void refreshArtAfterRewindRestore() {
        animationLifecycle.refreshArtAfterRewindRestore();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) getPlayer();
        // Obj_FireShield_Main (sonic3k.asm:34690-34699) checks invincibility before water.
        if (ShieldAnimationArtLifecycle.elementalAnimationFrozen(player)) return;
        if (player.isInWater() && player.getShieldObject() == this) {
            player.removeShield();
            return;
        }
        super.update(vIntRunCount, player);
        if (isShieldDestroyed()) return;
        animationLifecycle.ensureArtLoaded(this::loadShieldArt);
        animationLifecycle.stepAnimation();
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        com.openggf.sprites.playable.PlayableMutatorPresentation.drawCommands(getPlayer(),
                com.openggf.graphics.SpritePresentation.Part.ATTACHED_EFFECT, commands, this::appendNativeRenderCommands);
    }

    private void appendNativeRenderCommands(List<GLCommand> commands) {
        if (isShieldDestroyed() || !isShieldVisible()
                || ShieldAnimationArtLifecycle.elementalAnimationFrozen((AbstractPlayableSprite) getPlayer())) {
            return;
        }
        animationLifecycle.ensureArtLoaded(this::loadShieldArt);
        if (animationLifecycle.hasArt()) {
            AbstractPlayableSprite player = ((AbstractPlayableSprite) getPlayer());
            if (player == null) return;
            int cx = player.getCentreX();
            int cy = player.getCentreY();
            boolean hFlip = player.getDirection() == Direction.LEFT;
            animationLifecycle.draw(cx, cy, hFlip, shieldRenderVFlip());
            return;
        }
        if (hasRenderer()) {
            super.appendRenderCommands(commands);
            return;
        }
        // Wireframe fallback
        AbstractPlayableSprite player = ((AbstractPlayableSprite) getPlayer());
        if (player == null) return;
        int cx = player.getCentreX();
        int cy = player.getCentreY();
        boolean expanded = (getSequenceIndex() % 2) == 0;
        int half = expanded ? 18 : 14;
        SolidWireCommands.diamond(commands, cx, cy, half, 1.0f, 0.5f, 0.0f);
    }

    /** Sets the current animation and resets playback state. */
    public void setAnimation(int animId) {
        if (animId != animationLifecycle.animationId()) {
            animationLifecycle.setAnimation(animId);
        }
    }

    @Override
    public void onAbilityActivated(int actionId) {
        setAnimation(1);
    }

    @Override
    public int getPriorityBucket() {
        // ROM Obj_FireShield_Main switches from priority $80 to $200 once the mapping
        // frame reaches $0F, putting the rear half of the dash animation behind Sonic.
        return RenderPriority.clamp(animationLifecycle.mappingFrame() >= REAR_FRAME_THRESHOLD ? 4 : 1);
    }

    @Override public Cursor shieldCursor() {
        return animationLifecycle.captureRewindStateValue();
    }

    @Override public void resumeShield(Cursor cursor) {
        animationLifecycle.restoreRewindStateValue((ShieldAnimationArtLifecycle.RewindState) cursor);
    }

    @Override public Playback detachedPlayback() {
        var override = StreamedArtOverride.find(services(), Sonic3kObjectArtKeys.FIRE_SHIELD);
        var art = override != null ? override.streamed()
                : getS3kArtProvider().getShieldArtSet(Sonic3kObjectArtKeys.FIRE_SHIELD);
        return animationLifecycle.detachedPlayback(art, REAR_FRAME_THRESHOLD, true);
    }

    @Override public Pose shieldPose() {
        var player = (AbstractPlayableSprite) getPlayer();
        if (!isShieldVisible() || ShieldAnimationArtLifecycle.elementalAnimationFrozen(player)) return null;
        animationLifecycle.ensureArtLoaded(this::loadShieldArt);
        return animationLifecycle.pose(animationLifecycle.mappingFrame() >= REAR_FRAME_THRESHOLD, player.getDirection() == Direction.LEFT, shieldRenderVFlip());
    }

    private ShieldAnimationArtLifecycle.Art loadShieldArt() {
        StreamedArtOverride override = StreamedArtOverride.find(services(), Sonic3kObjectArtKeys.FIRE_SHIELD);
        if (override != null) return new ShieldAnimationArtLifecycle.Art(override);
        Sonic3kObjectArtProvider artProvider = getS3kArtProvider();
        if (artProvider == null) {
            return null;
        }
        SpriteArtSet artSet = artProvider.getShieldArtSet(Sonic3kObjectArtKeys.FIRE_SHIELD);
        return new ShieldAnimationArtLifecycle.Art(
                artProvider.getShieldDplcRenderer(Sonic3kObjectArtKeys.FIRE_SHIELD,
                        (AbstractPlayableSprite) getPlayer()),
                artSet != null ? artSet.animationSet() : null);
    }

    private Sonic3kObjectArtProvider getS3kArtProvider() {
        GameModule module = services().gameModule();
        if (module == null) return null;
        ObjectArtProvider provider = module.getObjectArtProvider();
        return (Sonic3kObjectArtProvider.of(provider) instanceof Sonic3kObjectArtProvider s3k) ? s3k : null;
    }

    /**
     * ROM: {@code Obj_FireShield_Main} sonic3k.asm:34702-34709 sets the shield's Y-flip bit from
     * {@code Reverse_gravity_flag} after masking the inherited status down to the
     * orientation bit. See {@link ShieldAnimationArtLifecycle#reverseGravityMirror}.
     */
    boolean shieldRenderVFlip() {
        return ShieldAnimationArtLifecycle.reverseGravityMirror(services());
    }
}
