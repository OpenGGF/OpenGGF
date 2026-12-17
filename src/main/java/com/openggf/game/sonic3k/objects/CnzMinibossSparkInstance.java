package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.render.PatternSpriteRenderer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * CNZ miniboss spark child. Open-coil sparks follow the open state.
 * Timed sparks have their own staggered activation and expiry
 * (sonic3k.asm:145363-145391,145747-145757).
 */
public final class CnzMinibossSparkInstance extends AbstractObjectInstance
        implements TouchResponseProvider, SpawnRewindRecreatable {
    private static final int COLLISION_FLAGS = 0x92;
    private static final int SHIELD_REACTION_LIGHTNING_IMMUNITY = 1 << 5;
    // AniRaw_CNZMinibossTimedSparkLeft/Right (sonic3k.asm:145783-145786).
    private static final int TIMED_SCRIPT_LEFT = 0x6E339;
    private static final int TIMED_SCRIPT_SIZE = 9;
    private static final int TIMED_ACTIVE_WAIT = 0x7F;
    private static final int[][] SPARK_FRAMES = {
            {0x0A, 0x11, 0x0B, 0x11},
            {0x11, 0x0F, 0x11, 0x10, 0x11},
            {0x0A, 0x11, 0x0B, 0x11}
    };
    private static final int[][] SPARK_DELAYS = {
            {0, 7, 0, 7},
            {0, 0, 7, 0, 0x09},
            {0, 7, 0, 0x0B}
    };
    private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = new TouchResponseProfile(
            TouchCategoryDecodeMode.NORMAL,
            false,
            false,
            false,
            TouchShieldDeflectCapability.NONE,
            SHIELD_REACTION_LIGHTNING_IMMUNITY,
            TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
            TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
            TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);

    private CnzMinibossInstance boss;
    private int parentOffsetX;
    private int parentOffsetY;
    private final int[] frames;
    private final int[] delays;
    private int mappingFrame;
    private int rawAnimPairIndex;
    private int rawAnimTimer;
    private boolean openCoilTouchPublished;

    private enum Phase { OPEN_COIL_SETUP, OPEN_COIL, TIMED_SETUP, TIMED_WAIT, TIMED_ACTIVE, TIMED_RETIRE, OPEN_COIL_RETIRE }

    private Phase phase;
    private int timedWait;
    private boolean timedTouchPublished;
    private final S3kRawAnimation.State timedAnimation = new S3kRawAnimation.State();
    private transient S3kRawAnimation timedAnimator;

    public CnzMinibossSparkInstance(ObjectSpawn spawn) {
        this(spawn, false);
    }

    CnzMinibossSparkInstance(ObjectSpawn spawn, boolean timed) {
        super(spawn, "CNZMinibossSpark");
        phase = timed ? Phase.TIMED_SETUP : Phase.OPEN_COIL_SETUP;
        int scriptIndex = Math.min((spawn.subtype() & 0xFF) >> 1, SPARK_FRAMES.length - 1);
        frames = SPARK_FRAMES[scriptIndex];
        delays = SPARK_DELAYS[scriptIndex];
        mappingFrame = frames[0];
        rawAnimTimer = delays[0];
    }

    public void attachBossForTest(CnzMinibossInstance boss) {
        this.boss = boss;
        if (boss != null) {
            parentOffsetX = getX() - boss.getCentreX();
            parentOffsetY = getY() - boss.getCentreY();
        }
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        switch (phase) {
            // Obj_CNZMinibossSparks (sonic3k.asm:145393-145403) installs
            // its routine and animation, then returns without DrawTouch.
            case OPEN_COIL_SETUP -> phase = Phase.OPEN_COIL;
            case OPEN_COIL -> updateOpenCoil();
            case TIMED_SETUP -> {
                timedWait = getSpawn().subtype() == 0 ? 0 : 2;
                S3kRawAnimation.set(timedAnimation,
                        TIMED_SCRIPT_LEFT + (timedWait == 0 ? 0 : TIMED_SCRIPT_SIZE));
                timedAnimation.mappingFrame = 0x0A;
                phase = Phase.TIMED_WAIT;
            }
            case TIMED_WAIT -> {
                if (--timedWait < 0) {
                    timedWait = TIMED_ACTIVE_WAIT;
                    phase = Phase.TIMED_ACTIVE;
                }
            }
            case TIMED_ACTIVE -> {
                refreshChildPosition();
                animateTimedSpark();
                // Go_Delete_Sprite only replaces the next routine. Child_DrawTouch
                // still runs this pass unless the parent is defeated.
                timedTouchPublished = boss != null && !boss.isDefeatedForChild();
                if (--timedWait < 0 || !timedTouchPublished) {
                    phase = Phase.TIMED_RETIRE;
                }
            }
            case TIMED_RETIRE, OPEN_COIL_RETIRE -> {
                timedTouchPublished = false;
                ObjectLifetimeOps.deleteNoRespawn(this);
            }
        }
    }

    private void updateOpenCoil() {
        // Obj_CNZMinibossSparksMain (sonic3k.asm:145410-145416) deletes
        // immediately when the coil closes. A defeated, still-open base
        // reaches Child_DrawTouch_Sprite (sonic3k.asm:178144-178149).
        if (boss != null && !boss.isOpenForTopHit()) {
            openCoilTouchPublished = false;
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }
        if (boss != null && boss.isDefeatedForChild()) {
            openCoilTouchPublished = false;
            phase = Phase.OPEN_COIL_RETIRE;
            return;
        }
        refreshChildPosition();
        animateRawMultiDelay();
        openCoilTouchPublished = true;
    }

    private void animateTimedSpark() {
        if (timedAnimator == null) {
            try {
                timedAnimator = S3kRawAnimation.load(services().romReader(), TIMED_SCRIPT_LEFT, 2 * TIMED_SCRIPT_SIZE);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot load CNZ timed spark animations", e);
            }
        }
        timedAnimator.animateMultiDelay(timedAnimation, () -> { });
    }

    private void refreshChildPosition() {
        if (boss == null) {
            return;
        }
        // ROM Obj_CNZMinibossSparksMain refreshes parent-relative position
        // before Animate_RawMultiDelay and Child_DrawTouch_Sprite.
        updateDynamicSpawn(boss.getCentreX() + parentOffsetX, boss.getCentreY() + parentOffsetY);
    }

    @Override
    public int getCollisionFlags() {
        // ObjDat3_CNZMinibossSpark collision byte is $92 (sonic3k.asm:145730-145733).
        return isDestroyed() || phase == Phase.OPEN_COIL_RETIRE
                || phase == Phase.TIMED_SETUP || phase == Phase.OPEN_COIL_SETUP ? 0 : COLLISION_FLAGS;
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return openCoilTouchPublished || timedTouchPublished;
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!publishesTouchResponseListEntryThisFrame()) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.CNZ_MINIBOSS);
        if (renderer == null) {
            return;
        }
        int frame = phase == Phase.OPEN_COIL ? mappingFrame : timedAnimation.mappingFrame;
        renderer.drawFrameIndex(frame, getX(), getY(), false, false);
    }

    @Override
    public boolean isHighPriority() {
        return true;
    }

    @Override
    public int getPriorityBucket() {
        // ObjDat3_CNZMinibossSpark priority word $0200.
        return 4;
    }

    private void animateRawMultiDelay() {
        rawAnimTimer--;
        if (rawAnimTimer >= 0) {
            return;
        }

        rawAnimPairIndex++;
        if (rawAnimPairIndex >= frames.length) {
            rawAnimPairIndex = 0;
        }
        mappingFrame = frames[rawAnimPairIndex];
        rawAnimTimer = delays[rawAnimPairIndex];
    }

    @Override
    public String traceDebugDetails() {
        return String.format("sub=%02X off=%04X,%04X col=%02X",
                getSpawn().subtype(), parentOffsetX & 0xFFFF, parentOffsetY & 0xFFFF,
                getCollisionFlags());
    }
}
