package com.openggf.level.objects;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.game.internal.PowerUpDisplayOverride;
import com.openggf.physics.Direction;
import com.openggf.graphics.RenderPriority;

import com.openggf.graphics.GLCommand;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PowerUpObject;
import com.openggf.game.ShieldType;
import com.openggf.game.rewind.RewindTransient;

import java.util.List;

@com.openggf.game.ModApi
public class ShieldObjectInstance extends AbstractObjectInstance
        implements PowerUpObject, PlayerBoundShieldRewindRecreatable {
    @RewindTransient(reason = "player binding is structural and restored by the power-up spawner")
    private final PlayableEntity player;
    private final PatternSpriteRenderer renderer;

    // S2 animation from disassembly (Ani_obj38): 5, 0, 5, 1, 5, 2, 5, 3, 5, 4
    // Alternates between expanded frame (5) and smaller frames (0-4)
    private static final int[] S2_ANIMATION_SEQUENCE = { 5, 0, 5, 1, 5, 2, 5, 3, 5, 4 };

    @RewindTransient(reason = "animation sequence is constructor-selected immutable game/art configuration")
    private final int[] animationSequence;
    @RewindTransient(reason = "animation speed is constructor-selected immutable game/art configuration")
    private final int animationSpeed;
    private boolean initialized;
    private boolean hFlip;
    private boolean vFlip;
    private int sequenceIndex = 0;
    private int animationFrameTimer;
    private boolean destroyed = false;
    private boolean visible = true;

    public ShieldObjectInstance(PlayableEntity player) {
        super(null, "Shield");
        this.player = player;
        ObjectRenderManager renderManager = getRenderManager();
        this.renderer = renderManager != null ? renderManager.getShieldRenderer() : null;
        var loops = PowerUpSheet.find(renderManager, ObjectArtKeys.SHIELD);
        if (loops != null) {
            animationSequence = loops[0].frames();
            animationSpeed = loops[0].ticks();
        } else {
            // The ordinary six-frame shield and unconfigured renderers retain Ani_obj38.
            animationSequence = S2_ANIMATION_SEQUENCE;
            animationSpeed = 1;
        }
        this.animationFrameTimer = this.animationSpeed;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    @Override
    public boolean isShieldFor(PlayableEntity target, ShieldType type) {
        return player == target && matchesShieldType(type);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (destroyed) {
            return;
        }
        // Obj38_Shield (s2.asm:42403-42408): invincibility holds the shield without animating.
        Boolean raw = com.openggf.sprites.playable.PlayableSpriteInternalAccess.nativeSecondaryInvincibility(this.player);
        if (raw != null) {
            visible = false;
            if (raw) return;
            if (!this.player.hasShield()) { destroy(); return; }
            visible = true;
        }
        var display = displayOverride();
        if (!initialized) {
            initialized = true;
            if (display != null && display.shieldHasSetupTick()) return;
        }
        if (hidden(display)) return;
        // Anim_SetFrameAndFlipFlags (_incObj/sub AnimateSprite.asm:34-49), Anim_Next
        // (s2.asm:30442-30451), Animate_Sprite (sonic3k.asm:36197-36223) and AnimateObject
        // (Level/Object Animate.asm:14-46) copy status bits only when loading a picture.
        if (this.player != null && (animationFrameTimer == animationSpeed || animationFrameTimer == 0)) {
            hFlip = this.player.getDirection() == Direction.LEFT;
            vFlip = this.player.getAir();
        }
        // AnimateSprite uses this object's obTimeFrame countdown; it is not
        // synchronized to the global V-int counter. The script delay is one less
        // than the number of updates each mapping frame remains displayed.
        animationFrameTimer--;
        if (animationFrameTimer < 0) {
            animationFrameTimer = animationSpeed - 1;
            sequenceIndex = (sequenceIndex + 1) % animationSequence.length;
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        com.openggf.sprites.playable.PlayableMutatorPresentation.draw(player,
                com.openggf.graphics.SpritePresentation.Part.ATTACHED_EFFECT,
                () -> appendNativeRenderCommands(commands));
    }

    private PowerUpDisplayOverride displayOverride() {
        return matchesShieldType(ShieldType.BASIC) ? PowerUpDisplayOverride.find(tryServices()) : null;
    }

    private boolean hidden(PowerUpDisplayOverride display) {
        return display != null && (display.displacedByTimeTravel() || player.getInvincibleFrames() > 0);
    }

    private void appendNativeRenderCommands(List<GLCommand> commands) {
        ObjectRenderManager renderManager = tryServices() != null ? getRenderManager() : null;
        PatternSpriteRenderer activeRenderer = renderManager != null
                ? renderManager.getShieldRenderer() : renderer;
        var display = displayOverride();
        if (destroyed || !visible || activeRenderer == null || hidden(display)
                || (display != null && display.shieldHasSetupTick() && scriptTick() == 0)) {
            return;
        }

        int currentFrame = getCurrentFrame();
        activeRenderer.drawFrameIndex(currentFrame, player.getCentreX(), player.getCentreY(), hFlip, vFlip);
    }

    @Override
    public boolean isHighPriority() {
        var display = displayOverride();
        return display != null ? display.highPriority() : player != null && player.isHighPriority();
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(1);
    }

    public void destroy() {
        ObjectLifetimeOps.destroyLatched(this);
    }

    protected PlayableEntity getPlayer() {
        return player;
    }

    protected boolean hasRenderer() {
        return renderer != null;
    }

    protected boolean isShieldDestroyed() {
        return destroyed;
    }

    protected boolean isShieldVisible() {
        return visible;
    }

    protected int getSequenceIndex() {
        return sequenceIndex;
    }

    // Ani_obj38 (s2.asm:42682-42685) reuses frame 5 and Ani_Shield
    // (_anim/Shield and Invincibility.asm:5-13) reuses frame 0. Compare
    // the script position including the remaining hold, not the picture.
    final int scriptTick() {
        return (sequenceIndex + 1) * animationSpeed - animationFrameTimer;
    }

    // A moving runway can outlive the world that owns this shield. Copy the
    // script cursor and timer without retaining the player or the object.
    final java.util.function.IntUnaryOperator detachedSequence() {
        int[] frames = animationSequence;
        int cursor = sequenceIndex, timer = animationFrameTimer, duration = animationSpeed;
        return elapsed -> frames[(cursor + (elapsed > timer ? 1 + (elapsed - timer - 1) / duration : 0))
                % frames.length];
    }

    protected int getCurrentFrame() {
        return animationSequence[sequenceIndex];
    }

}
