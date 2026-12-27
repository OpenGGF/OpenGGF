package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.PlayableEntity;
import com.openggf.game.mutators.PlayerFluidContextAccess;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.PlayableArchetype;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractBadnikInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.DestructionEffects;
import com.openggf.level.objects.DestructionEffects.DestructionConfig;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.PoweredScreenAttackable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * Shared S3K badnik behavior: touch response, defeat handling, dynamic
 * position/collision, and sprite rendering.
 */
abstract class AbstractS3kBadnikInstance extends AbstractBadnikInstance
        implements TouchResponseProvider, TouchResponseAttackable, PoweredScreenAttackable, com.openggf.game.mutators.NativeObjectFieldTarget {

    private final String rendererKey;
    private int collisionSizeIndex;
    private int priorityBucket;
    private boolean planePriority;

    protected int xSubpixel;
    protected int ySubpixel;
    protected int mappingFrame;

    protected AbstractS3kBadnikInstance(ObjectSpawn spawn, String name,
            String rendererKey, int collisionSizeIndex, int priorityBucket) {
        this(spawn, name, rendererKey, collisionSizeIndex, priorityBucket, false);
    }

    protected AbstractS3kBadnikInstance(ObjectSpawn spawn, String name,
            String rendererKey, int collisionSizeIndex, int priorityBucket,
            boolean planePriority) {
        super(spawn, name, S3K_DESTRUCTION_CONFIG);
        this.rendererKey = rendererKey;
        this.collisionSizeIndex = collisionSizeIndex;
        this.priorityBucket = priorityBucket;
        this.planePriority = planePriority;
        // S3K render_flags bit 0 mirrors horizontally. Clear = face left, set = face right.
        this.facingLeft = (spawn.renderFlags() & 0x01) == 0;
    }

    /** Check_PlayerAttack / Check_TailsAttack (sonic3k.asm:179917-179953). */
    final boolean checkPlayerAttack(AbstractPlayableSprite player) {
        int animation = player.getAnimationId();
        if (player.isSuperSonic() || player.getInvincibleFrames() > 0 || animation == 9 || animation == 2) {
            return true;
        }
        int ability = player.getDoubleJumpFlag();
        if (PlayableArchetype.isKnuckles(player)) {
            return ability == 1 || ability == 3;
        }
        if (!PlayableArchetype.isTails(player) || ability == 0 || PlayerFluidContextAccess.movementUnderwater(player)) {
            return false;
        }
        // GetArcTan_Zero returns $40 when the centres coincide.
        short dx = (short) (player.getCentreX() - currentX);
        short dy = (short) (player.getCentreY() - currentY);
        return ((TrigLookupTable.calcAngle(dx, dy) - 0x20) & 0xFF) < 0x40;
    }

    protected boolean independentPresentationBody() { return false; }
    @Override public com.openggf.level.objects.ObjectPresentationMetadata presentationMetadata() {
        if (!independentPresentationBody()) return com.openggf.level.objects.ObjectPresentationMetadata.NONE;
        return new com.openggf.level.objects.ObjectPresentationMetadata(
                com.openggf.level.objects.ObjectPresentationMetadata.Role.BADNIK, getBodyAnchorX(), getBodyAnchorY());
    }
    @Override public Kind fieldKind() { return Kind.BADNIK; }
    @Override public void displaceForField(int dx, int dy) {
        currentX = (currentX + dx) & 0xFFFF;
        currentY = (currentY + dy) & 0xFFFF;
        updateDynamicSpawn(resolveDynamicSpawnX(), resolveDynamicSpawnY());
    }

    @Override
    protected int getCollisionSizeIndex() {
        return collisionSizeIndex;
    }

    @Override
    public void onPlayerAttack(PlayableEntity playerEntity, TouchResponseResult result) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        defeat(player);
    }

    @Override
    public void onPoweredScreenAttack(PlayableEntity playerEntity) {
        destroyAsS3kBadnik(this, getBodyAnchorX(), getBodyAnchorY(), spawn, playerEntity,
                services(), true);
    }

    /**
     * The one place an S3K badnik's SST slot is rewritten to {@code Obj_Explosion}.
     *
     * <p>{@code Touch_EnemyNormal} (sonic3k.asm:20981-21026) sets {@code status} bit 7 and writes
     * {@code Obj_Explosion} over the badnik in place, so the explosion inherits the slot. Shared
     * with {@code Obj_Toxomister}'s body, which is a {@code Touch_Enemy}-type badnik that does not
     * extend this class: keeping one raw lifetime write for the whole family is also what the
     * object-lifecycle guard's budget counts.
     */
    static void destroyAsS3kBadnik(AbstractObjectInstance instance, int x, int y,
            ObjectSpawn spawn, PlayableEntity player, ObjectServices services, boolean powered) {
        destroyAsS3kBadnik(instance,x,y,spawn,player,services,powered,S3K_DESTRUCTION_CONFIG);
    }

    static void destroyAsS3kBadnik(AbstractObjectInstance instance,int x,int y,
            ObjectSpawn spawn,PlayableEntity player,ObjectServices services,boolean powered,
            DestructionConfig config) {
        if (instance.isDestroyed()) {
            return;
        }
        var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(services);
        if (policies != null) policies.badnikDefeated(instance, player);
        int mySlot = ObjectLifetimeOps.detachSlotForTransfer(instance);
        instance.setDestroyed(true);
        if (powered) {
            DestructionEffects.destroyBadnikPowered(x, y, spawn, mySlot, player, services,config);
        } else {
            DestructionEffects.destroyBadnik(x, y, spawn, mySlot, player, services,config);
        }
    }

    /**
     * S3K destruction config: spawn animal + points popup, no respawn tracking, S3K break SFX.
     *
     * <p>Package-visible because {@code Obj_Toxomister}'s body is an ordinary
     * {@code Touch_Enemy}-type badnik ({@code collision_flags $18}) that does not share this
     * class's shape, and {@code Touch_EnemyNormal} gives it the same destruction.
     */
    static final DestructionConfig S3K_DESTRUCTION_CONFIG = Sonic3kBadnikConfig.destruction();

    protected final void defeat(AbstractPlayableSprite player) {
        destroyBadnik(player);
    }

    @Override
    protected void destroyBadnik(PlayableEntity player) {
        destroyAsS3kBadnik(this, getBodyAnchorX(), getBodyAnchorY(), spawn, player, services(),
                false);
    }

    protected final void spawnProjectile(S3kBadnikProjectileInstance projectile) {
        if (tryServices() != null && services().objectManager() != null) {
            // CreateChild2_Complex uses AllocateObjectAfterCurrent, so a free
            // higher SST slot executes the projectile callback later in the
            // same object pass.
            spawnChild(() -> projectile);
        }
    }

    protected final PlayableEntity closestNativePlayerByHorizontalDistance(PlayableEntity updatePlayer) {
        PlayableEntity closest = updatePlayer;
        int closestDistance = updatePlayer == null
                ? Integer.MAX_VALUE
                : findSonicTailsHorizontalDistance(updatePlayer);
        ObjectServices svc = tryServices();
        PlayableEntity nativeP2 = svc == null ? null : svc.playerQuery().nativeP2OrNull();
        if (nativeP2 != null) {
            int sidekickDistance = findSonicTailsHorizontalDistance(nativeP2);
            if (sidekickDistance < closestDistance) {
                closest = nativeP2;
            }
        }
        return closest;
    }

    protected final int findSonicTailsHorizontalDistance(PlayableEntity target) {
        int delta = findSonicTailsHorizontalDelta(target);
        return delta < 0 ? -delta : delta;
    }

    protected final boolean findSonicTailsTargetIsRight(PlayableEntity target) {
        return findSonicTailsHorizontalDelta(target) < 0;
    }

    private int findSonicTailsHorizontalDelta(PlayableEntity target) {
        return (short) (getBodyAnchorX() - target.getCentreX());
    }

    protected final void moveWithVelocity() {
        int xPos24 = (currentX << 8) | (xSubpixel & 0xFF);
        int yPos24 = (currentY << 8) | (ySubpixel & 0xFF);
        xPos24 += xVelocity;
        yPos24 += yVelocity;
        currentX = xPos24 >> 8;
        currentY = yPos24 >> 8;
        xSubpixel = xPos24 & 0xFF;
        ySubpixel = yPos24 & 0xFF;
    }

    @Override
    public ObjectSpawn getSpawn() {
        int bodyX = getBodyAnchorX();
        int bodyY = getBodyAnchorY();
        return buildSpawnAt(bodyX, bodyY);
    }

    @Override
    public int getX() {
        return getBodyAnchorX();
    }

    @Override
    public int getY() {
        return getBodyAnchorY();
    }

    @Override
    protected int resolveDynamicSpawnX() {
        return getBodyAnchorX();
    }

    @Override
    protected int resolveDynamicSpawnY() {
        return getBodyAnchorY();
    }

    @Override
    public int getPriorityBucket() {
        return priorityBucket;
    }

    @Override
    public boolean isHighPriority() {
        return planePriority;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }
        PatternSpriteRenderer renderer = renderManager.getRenderer(rendererKey);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        if (planePriority) {
            renderer.drawFrameIndexForcedPriority(
                    mappingFrame, getRenderAnchorX(), getRenderAnchorY(), !facingLeft, renderFlippedY(), -1, true);
        } else {
            renderer.drawFrameIndex(mappingFrame, getRenderAnchorX(), getRenderAnchorY(), !facingLeft, renderFlippedY());
        }
    }

    protected boolean renderFlippedY() { return false; }

    /**
     * Body anchor used by touch collision and all gameplay interactions.
     * Subclasses can override when the logical center differs from raw {@code currentX/currentY}.
     */
    protected int getBodyAnchorX() {
        return currentX;
    }

    protected int getBodyAnchorY() {
        return currentY;
    }

    /**
     * Render anchor for sprite drawing. Defaults to body anchor.
     * Subclasses can override for visual-only offsets.
     */
    protected int getRenderAnchorX() {
        return getBodyAnchorX();
    }

    protected int getRenderAnchorY() {
        return getBodyAnchorY();
    }

    final boolean badnikFacingLeft() {
        return facingLeft;
    }
}
