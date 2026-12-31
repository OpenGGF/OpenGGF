package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * AIZ miniboss flame child.
 *
 * ROM: Obj_AIZMiniboss_Flame (sub_6890E / loc_68956 / loc_68962)
 * - collision_flags=$8B throughout Draw_And_Touch_Sprite, including the explosion
 * - shield_reaction bit 4
 * - wait delay based on subtype, then flame anim, then explosion anim
 */
public class AizMinibossFlameChild extends AbstractObjectInstance implements TouchResponseProvider, RewindRecreatable {
    private static final int COLLISION_FLAGS = 0x8B;
    private static final int SHIELD_REACTION = 1 << 4;
    private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = new TouchResponseProfile(
            TouchCategoryDecodeMode.NORMAL,
            false,
            true,
            false,
            TouchShieldDeflectCapability.NONE,
            SHIELD_REACTION,
            TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
            TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
            TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);

    // ROM byte_69164 (Animate_RawMultiDelay, first pair skipped on initial play):
    // Explosion sequence: frame, duration (ROM timer+1 = visible ticks)
    private static final int[] EXPLODE_FRAMES = {2, 3, 4, 5};
    private static final int[] EXPLODE_DURATIONS = {2, 3, 5, 2};
    // AniRaw_AIZMiniboss_ImpactFlame (sonic3k.asm:138048-138055).
    // Animate_RawMultiDelay skips the first pair and holds each timer through zero.
    private static final int[] IMPACT_DURATIONS = {2, 3, 3, 5, 5};
    private static final int[] IMPACT_STEPS = {0, 0, 0x10, 8, 8};

    private enum Phase {
        INIT,
        WAIT,
        START,
        FLAME,
        EXPLODE,
        IMPACT_INIT,
        IMPACT,
        DELETE,
        FLOOR_WARNING,
        FLOOR_BURST
    }
    private final AbstractBossInstance parent;
    // xOffset/yOffset/subtype are non-final so the rewind field capturer reapplies
    // them after the recreate hook rebuilds the flame with placeholders 0; parent is relinked.
    private int xOffset;
    private int yOffset;
    private int subtype;

    private Phase phase = Phase.INIT;
    private boolean impact;
    private boolean impactFlip;
    private int waitTimer;
    private int frame;
    private int animTimer;
    private int explodeIndex;

    private int worldX;
    private int worldY;
    private boolean difficultyAttack;

    public AizMinibossFlameChild(AbstractBossInstance parent, int xOffset, int yOffset, int subtype) {
        super(new ObjectSpawn(
                parent != null ? parent.getX() + xOffset : xOffset,
                parent != null ? parent.getY() + yOffset : yOffset,
                0x90,
                subtype,
                0,
                false,
                0), "AIZMinibossFlame");
        this.parent = parent;
        this.xOffset = xOffset;
        this.yOffset = yOffset;
        this.subtype = subtype & 0xFF;
        this.worldX = spawn.x();
        this.worldY = spawn.y();

        // ROM loc_68928: timer = (6 - subtype) * 2
        // CreateChild1_Normal gives subtypes 0, 2, 4, 6 → waits 12, 8, 4, 0
        int raw = (6 - this.subtype) * 2;
        this.waitTimer = Math.max(0, raw);
        this.frame = 0;
        this.animTimer = 0;
        this.explodeIndex = 0;
    }

    private AizMinibossFlameChild(
            ObjectSpawn spawn,
            AizMinibossInstance parent,
            int xOffset,
            int yOffset,
            int subtype) {
        this(parent, xOffset, yOffset, subtype);
    }

    AizMinibossFlameChild(AbstractBossInstance parent, int xOffset, int yOffset, int subtype,
                         boolean difficultyAttack) {
        this(parent, xOffset, yOffset, subtype);
        this.difficultyAttack = difficultyAttack;
    }

    /** Hard's stationary, harmless pilot flame rises into a short, jumpable burst. */
    static AizMinibossFlameChild floorWarning(AizMinibossInstance boss, int x, int floorY) {
        var flame = new AizMinibossFlameChild(boss, x - boss.getX(), floorY - 8 - boss.getY(), 0);
        flame.impact = true; // anchor in the room, independent of later turns
        flame.phase = Phase.FLOOR_WARNING;
        flame.waitTimer = 42;
        return flame;
    }

    private boolean difficultyAttackRetired() {
        return difficultyAttack && (!(parent instanceof AizMinibossInstance boss)
                || !boss.difficultyAttackIsLive());
    }

    @Override
    public AizMinibossFlameChild recreateForRewind(RewindRecreateContext ctx) {
        AizMinibossInstance boss = AizMinibossRewindLinks.nearestBoss(ctx);
        return boss == null ? null : new AizMinibossFlameChild(boss, 0, 0, 0);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if ((parent != null && parent.getState().defeated) || difficultyAttackRetired()) {
            setDestroyed(true);
            return;
        }
        if (!impact) syncWithParent();

        switch (phase) {
            // AIZMiniboss_Flame_Init and AIZMiniboss_Flame_Start both
            // return without touching. Obj_Wait branches on underflow
            // (sonic3k.asm:137174-137216,178040-178048).
            case INIT -> phase = Phase.WAIT;
            case WAIT -> {
                if (--waitTimer < 0) phase = Phase.START;
            }
            case START -> {
                phase = Phase.FLAME;
                frame = 0;
                animTimer = 2;
            }
            case FLAME -> {
                if (--animTimer == 0) {
                    // $F4 invokes the callback and clears the animation cursor.
                    // The next dispatch reads the explosion's first live pair
                    // (loc_84600, sonic3k.asm:177654-177682,177706-177711).
                    phase = Phase.EXPLODE;
                    explodeIndex = -1;
                    if (subtype == 6) spawnImpact();
                }
            }
            case EXPLODE -> {
                if (--animTimer > 0) return;
                if (++explodeIndex == EXPLODE_FRAMES.length) phase = Phase.DELETE;
                else {
                    frame = EXPLODE_FRAMES[explodeIndex];
                    animTimer = EXPLODE_DURATIONS[explodeIndex];
                }
            }
            case IMPACT_INIT -> {
                // AIZMiniboss_ImpactFlame_Init takes the boss's facing and
                // location once. Only animation changes move it thereafter
                // (sonic3k.asm:137245-137282).
                impactFlip = (parent.getState().renderFlags & 1) != 0;
                worldX = parent.getX() + (impactFlip ? 0x60 : -0x60);
                worldY = parent.getY();
                phase = Phase.IMPACT;
                frame = 0;
                explodeIndex = -1;
            }
            case IMPACT -> {
                if (--animTimer > 0) return;
                if (++explodeIndex == IMPACT_DURATIONS.length) phase = Phase.DELETE;
                else {
                    frame = explodeIndex;
                    animTimer = IMPACT_DURATIONS[frame];
                    worldX += impactFlip ? IMPACT_STEPS[frame] : -IMPACT_STEPS[frame];
                }
            }
            case FLOOR_WARNING, FLOOR_BURST -> updateFloorFlame();
            case DELETE -> setDestroyed(true);
        }
    }

    private boolean floorFlameIsLive() {
        return !parent.isDestroyed() && parent.getState().hitCount > 0
                && getRenderer(Sonic3kObjectArtKeys.AIZ_MINIBOSS_FLAME) != null;
    }

    private void updateFloorFlame() {
        // Never arm an unseen warning, even if its art disappears mid-count.
        if (!floorFlameIsLive()) {
            ObjectLifetimeOps.expireDynamic(this);
        } else if (phase == Phase.FLOOR_WARNING) {
            frame = (waitTimer / 5) & 1;
            if (--waitTimer < 0) {
                phase = Phase.FLOOR_BURST;
                frame = 2;
                worldY -= 8;
                animTimer = 18;
                services().playSfx(Sonic3kSfx.FLAMETHROWER_LOUD.id);
            }
        } else if (--animTimer == 0) {
            ObjectLifetimeOps.expireDynamic(this);
        } else {
            frame = 2 + (18 - animTimer) / 6;
        }
    }

    private void spawnImpact() {
        // Only the innermost flame creates this separate child. The falling
        // shot's BossExplosionHitbox has a different collision size and wait
        // (AIZMiniboss_Flame_Explode, sonic3k.asm:137219-137229,137961-137977).
        spawnChild(() -> {
            var child = new AizMinibossFlameChild(parent, 0, 0, 0, difficultyAttack);
            child.impact = true;
            child.phase = Phase.IMPACT_INIT;
            return child;
        });
    }

    private void syncWithParent() {
        if (parent == null || parent.isDestroyed()) {
            return;
        }

        int signedXOffset = xOffset;
        if ((parent.getState().renderFlags & 1) != 0) {
            signedXOffset = -signedXOffset;
        }
        worldX = parent.getX() + signedXOffset;
        worldY = parent.getY() + yOffset;
    }

    @Override
    public boolean isHighPriority() {
        // ROM: make_art_tile(ArtTile_AIZBossFire,0,1) — priority bit = 1
        return true;
    }

    // ObjDat_AIZMiniboss_Flame priority $100 (sonic3k.asm:137913); AIZMiniboss_ImpactFlame_Init
    // rewrites the same $100 for the subtype-6 impact flame (sonic3k.asm:137247).
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x100);

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!touchPublished() && phase != Phase.FLOOR_WARNING) {
            return;
        }
        ObjectRenderManager rm = services().renderManager();
        if (rm == null) {
            return;
        }
        PatternSpriteRenderer renderer = rm.getRenderer(phase == Phase.EXPLODE || (phase == Phase.DELETE && !impact)
                ? ObjectArtKeys.BOSS_EXPLOSION : Sonic3kObjectArtKeys.AIZ_MINIBOSS_FLAME);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        renderer.drawFrameIndex(frame, worldX, worldY, impactFlip, false);
    }

    @Override
    public int getX() {
        return worldX;
    }

    @Override
    public int getY() {
        return worldY;
    }

    @Override
    public int getCollisionFlags() {
        if (phase == Phase.FLOOR_BURST && !floorFlameIsLive()) return 0;
        return touchPublished() && !isDestroyed() && !difficultyAttackRetired() ? COLLISION_FLAGS : 0;
    }

    private boolean touchPublished() {
        // AIZMiniboss_Flame_Animate (sonic3k.asm:137215-137235) still
        // draws and publishes touch after the callback. Go_Delete_Sprite
        // (sonic3k.asm:179227-179230) changes the next routine only.
        return phase == Phase.FLAME || phase == Phase.EXPLODE || phase == Phase.IMPACT || phase == Phase.DELETE
                || phase == Phase.FLOOR_BURST;
    }

    @Override
    public boolean usesCurrentTouchResponseState() {
        // Obj_AIZMiniboss_Flame refreshes its position before appending to
        // the collision list (sonic3k.asm:137174-137182,178132-178134).
        return true;
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    @Override
    public int getShieldReactionFlags() {
        return SHIELD_REACTION;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TOUCH_RESPONSE_PROFILE;
    }

}
