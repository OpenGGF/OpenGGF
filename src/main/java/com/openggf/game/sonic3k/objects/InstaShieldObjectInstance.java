package com.openggf.game.sonic3k.objects;

import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.InstaShieldHandle;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ShieldType;
import com.openggf.game.GameModule;
import com.openggf.game.ObjectArtProvider;
import com.openggf.level.objects.ShieldObjectInstance;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.SolidWireCommands;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.util.List;

/**
 * Insta-Shield visual object for S3K.
 * Uses DPLC-driven ROM art with animation scripts from Ani_InstaShield.
 * Idles on animation 0 (invisible) and plays the attack animation (1) on ability use.
 * Transitions doubleJumpFlag from 1 to 2 at mapping frame 7 (end of attack animation).
 */
public class InstaShieldObjectInstance extends ShieldObjectInstance implements InstaShieldHandle {

    private static final int IDLE_ANIM = 0;
    private static final int ATTACK_ANIM = 1;
    private static final int FINAL_FRAME = 7;

    private final ShieldAnimationArtLifecycle animationLifecycle =
            new ShieldAnimationArtLifecycle(IDLE_ANIM);

    // This persistent attack can coexist with a collected shield, even while idle.
    @Override
    public boolean matchesShieldType(ShieldType type) {
        return false;
    }

    public InstaShieldObjectInstance(AbstractPlayableSprite player) {
        super(player);
        animationLifecycle.ensureArtLoaded(this::loadShieldArt);
    }

    @Override
    public com.openggf.level.objects.AbstractObjectInstance recreateForRewind(
            com.openggf.level.objects.RewindRecreateContext context) {
        if (context.dynamicEntry() != null && getPlayer() instanceof AbstractPlayableSprite player
                && (player.hasShield() || (context.dynamicEntry().rewindableAuxiliary()
                    && player.getPowerUpSpawner() instanceof com.openggf.sprites.render.PlayerAttachedEffectArt supplied
                    && supplied.instaShieldArt() != null))) {
            // Monitor_Give_LightningShield (sonic3k.asm:40904-40921) replaces the
            // per-player Shield SST. The engine retains a dormant insta-shield
            // alias; restore its captured identity/order without asking the live
            // registration path to reclaim the elemental shield's fixed slot.
            // The manager hydrates the captured state and keeps the last alias
            // as the executing occupant. This also restores directed overlays.
            var restored = com.openggf.level.objects.ObjectConstructionContext.construct(context.objectServices(),
                    () -> new InstaShieldObjectInstance(player));
            player.setInstaShieldObject(restored);
            return restored;
        }
        // Unshielded native owners keep the deferred restore path. Their cold
        // handle may predate art availability; replacing it here would bind an
        // animation set that was absent in the captured world and start idle
        // playback during forward replay. Player refresh hydrates that handle
        // without constructing a newly art-bound one.
        return super.recreateForRewind(context);
    }

    /**
     * Acquires DPLC renderer and animation set from the art provider.
     * Called at construction and lazily on first triggerAttack() if art wasn't
     * available at construction time (sprite created before level load).
     */
    private ShieldAnimationArtLifecycle.Art loadShieldArt() {
        if (getPlayer() instanceof AbstractPlayableSprite player
                && player.getPowerUpSpawner() instanceof com.openggf.sprites.render.PlayerAttachedEffectArt supplied
                && supplied.instaShieldArt() != null) {
            return new ShieldAnimationArtLifecycle.Art(supplied.instaShieldRenderer(), supplied.instaShieldArt().animationSet());
        }
        StreamedArtOverride override = StreamedArtOverride.find(services(), Sonic3kObjectArtKeys.INSTA_SHIELD);
        if (override != null) return new ShieldAnimationArtLifecycle.Art(override);
        Sonic3kObjectArtProvider artProvider = getS3kArtProvider();
        if (artProvider != null) {
            PlayerSpriteRenderer renderer = artProvider.getShieldDplcRenderer(Sonic3kObjectArtKeys.INSTA_SHIELD,
                        (AbstractPlayableSprite) getPlayer());
            if (renderer != null) {
                SpriteArtSet artSet = artProvider.getShieldArtSet(Sonic3kObjectArtKeys.INSTA_SHIELD);
                return new ShieldAnimationArtLifecycle.Art(
                        renderer, artSet != null ? artSet.animationSet() : null);
            }
        }
        // Cross-game donation is exposed through ObjectServices directly, not the host module's
        // gameService() registry. S2/S1 modules won't return CrossGameFeatureProvider here.
        CrossGameFeatureProvider donor = CrossGameFeatureInternalAccess.instaShieldSource(services().crossGameFeatures());
        if (donor != null) {
            PlayerSpriteRenderer renderer = com.openggf.game.CrossGameShieldArt.renderer(donor, (AbstractPlayableSprite) getPlayer());
            SpriteArtSet artSet = donor.getInstaShieldArtSet();
            return new ShieldAnimationArtLifecycle.Art(
                    renderer, artSet != null ? artSet.animationSet() : null);
        }
        return null;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        // Obj_InstaShield_Main (sonic3k.asm:34626-34651) reads parent(a0) into a2,
        // then writes that parent's completion flag, including for additional players.
        AbstractPlayableSprite player = (AbstractPlayableSprite) getPlayer();
        if (isShieldDestroyed()) return;
        animationLifecycle.stepAnimation();
        if (animationLifecycle.mappingFrame() == FINAL_FRAME && player.getDoubleJumpFlag() == 1) {
            player.setDoubleJumpFlag(2);
        }
    }

    /** Invalidates the DPLC tile cache, forcing re-upload on the next draw.
     *  Must be called after seamless level transitions that reload the pattern buffer. */
    public void invalidateDplcCache() {
        animationLifecycle.invalidateDplcCache();
    }

    /** Triggers the insta-shield attack animation. */
    public void triggerAttack() {
        // Lazy init: art may not have been loaded at construction time
        // (sprite created before level load). Acquire it now if needed.
        animationLifecycle.ensureArtLoaded(this::loadShieldArt);
        animationLifecycle.restartAnimation(ATTACK_ANIM);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        com.openggf.sprites.playable.PlayableMutatorPresentation.drawCommands(getPlayer(),
                com.openggf.graphics.SpritePresentation.Part.ATTACHED_EFFECT, commands, this::appendNativeRenderCommands);
    }

    private void appendNativeRenderCommands(List<GLCommand> commands) {
        if (isShieldDestroyed() || !isShieldVisible()) {
            return;
        }
        AbstractPlayableSprite player = ((AbstractPlayableSprite) getPlayer());
        if (player == null) return;
        if (player.getInvincibleFrames() > 0) {
            return;
        }
        if (player.getShieldType() != null) {
            return;
        }
        if (animationLifecycle.animationId() == IDLE_ANIM) {
            return;
        }
        animationLifecycle.ensureArtLoaded(this::loadShieldArt);
        if (animationLifecycle.hasArt()) {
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
        int cx = player.getCentreX();
        int cy = player.getCentreY();
        SolidWireCommands.diamond(commands, cx, cy, 18, 1.0f, 1.0f, 1.0f);
    }

    private Sonic3kObjectArtProvider getS3kArtProvider() {
        GameModule module = services().gameModule();
        if (module == null) return null;
        ObjectArtProvider provider = module.getObjectArtProvider();
        return (Sonic3kObjectArtProvider.of(provider) instanceof Sonic3kObjectArtProvider s3k) ? s3k : null;
    }

    /**
     * ROM: {@code Obj_InstaShield_Main} sonic3k.asm:34630-34637 sets the shield's Y-flip bit from
     * {@code Reverse_gravity_flag} after masking the inherited status down to the
     * orientation bit. See {@link ShieldAnimationArtLifecycle#reverseGravityMirror}.
     */
    boolean shieldRenderVFlip() {
        return ShieldAnimationArtLifecycle.reverseGravityMirror(services());
    }
}
