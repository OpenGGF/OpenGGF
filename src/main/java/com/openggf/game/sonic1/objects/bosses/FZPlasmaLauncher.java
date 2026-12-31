package com.openggf.game.sonic1.objects.bosses;

import com.openggf.game.sonic1.constants.Sonic1Constants;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.boss.AbstractBossChild;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;

import java.util.ArrayList;
import java.util.List;

/**
 * Object 0x86 — FZ Plasma Ball Launcher (generator portion).
 * ROM: _incObj/86 FZ Plasma Ball Launcher.asm (routines 0-6)
 *
 * Fixed position at boss_fz_x + $138, boss_fz_y + $2C.
 * State machine:
 *   Routine 2 (Generator): Wait for activation from boss, or become explosion if defeated
 *   Routine 4 (MakeBalls): Spawn 4 plasma balls with calculated positions
 *   Routine 6 (Wait): When all balls done (objoff_38 == 0), signal parent completion
 *
 * SolidObject params: d1=$13, d2=8, d3=$11
 */
public class FZPlasmaLauncher extends AbstractBossChild implements SolidObjectProvider, RewindRecreatable {

    private static final int LAUNCHER_X = Sonic1Constants.BOSS_FZ_X + 0x138;
    private static final int LAUNCHER_Y = Sonic1Constants.BOSS_FZ_Y + 0x2C;
    private static final int HARD_CHARGE = 162;
    private static final int OUTER_PAIR_DELAY = 24;

    // SolidObject params: d1=$13, d2=8, d3=$11
    private static final SolidObjectParams SOLID_PARAMS = new SolidObjectParams(0x13, 8, 0x11);

    // BossPlasma_Main writes obWidth, never obActWid, and nothing else does, so
    // the slot keeps the zero DeleteObject left in it. See getOnScreenHalfWidth().
    private static final int ACT_WIDTH = 0;


    // State: 0 = idle (Generator), 1 = spawning balls, 2 = waiting for balls
    private int launcherState;

    // Track active plasma balls
    private int activeBallCount; // objoff_38
    private boolean activated;   // objoff_29
    private boolean finalVolleySpent;
    private boolean splitVolley;
    private int lockedAimX;

    // Animation frame (0 = red, 1 = white, 2-3 = sparking)
    private int animFrame;
    private int animTimer;

    // Balls spawned tracking
    private final List<FZPlasmaBall> activeBalls = new ArrayList<>();
    private boolean explodedOnDefeat;
    private boolean initialized;
    private boolean renderedLastPass;
    private boolean displayThisPass;
    private int explosionFrame;
    private int explosionDuration = -1;

    public FZPlasmaLauncher(Sonic1FZBossInstance parent) {
        super(parent, "FZ Plasma Launcher", 3, Sonic1ObjectIds.BOSS_PLASMA);
        
        // BossFinal_Skip writes only ID and parent pointer. A FindFreeObj result
        // below the controller cannot initialize coordinates until its next pass.
        this.currentX = 0;
        this.currentY = 0;
        this.launcherState = 0;
        this.activated = false;
        this.activeBallCount = 0;
        this.animFrame = 0;
        this.animTimer = 0;
        this.explodedOnDefeat = false;
    }

    @Override
    protected boolean tracksViaChildComponents() { return false; }

    @Override
    protected boolean destroyWhenParentDestroyed() { return false; }

    @Override
    public boolean isPersistent() { return true; }

    @Override
    public ObjectSpawn getSpawn() {
        ObjectSpawn nativeSpawn = super.getSpawn();
        return explodedOnDefeat ? new ObjectSpawn(nativeSpawn.x(), nativeSpawn.y(), Sonic1ObjectIds.EXPLOSION,
                nativeSpawn.subtype(), nativeSpawn.renderFlags(), nativeSpawn.respawnTracked(), nativeSpawn.rawYWord())
                : nativeSpawn;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        Sonic1FZBossInstance boss = firstLiveFzBoss(ctx);
        if (boss == null) {
            return null;
        }
        // FZ has one boss group; preserve the deleted explicit restore path's first-live
        // matching while rebuilding the parent-side graph link locally.
        FZPlasmaLauncher restored = new FZPlasmaLauncher(boss);
        boss.adoptPlasmaLauncherForRewind(restored);
        return restored;
    }

    void adoptPlasmaBallForRewind(FZPlasmaBall ball) {
        if (ball == null) {
            return;
        }
        activeBalls.removeIf(FZPlasmaBall::isDestroyed);
        if (!activeBalls.contains(ball)) {
            activeBalls.add(ball);
        }
        activeBallCount = activeBalls.size();
    }

    private static Sonic1FZBossInstance firstLiveFzBoss(RewindRecreateContext ctx) {
        if (ctx == null || ctx.objectServices() == null
                || ctx.objectServices().objectManager() == null) {
            return null;
        }
        ObjectManager objectManager = ctx.objectServices().objectManager();
        for (ObjectInstance object : objectManager.getActiveObjects()) {
            if (object instanceof Sonic1FZBossInstance boss && !boss.isDestroyed()) {
                return boss;
            }
        }
        return null;
    }

    /**
     * Called by the boss to activate the plasma launcher for a round.
     * ROM: objoff_29 set to non-zero
     */
    public void activateForBoss() {
        activated = true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        if (!beginUpdate(vIntRunCount)) return;
        displayThisPass = true;
        if (explodedOnDefeat) {
            updateExplosion();
            return;
        }
        if (!initialized) {
            initialized = true;
            currentX = LAUNCHER_X;
            currentY = LAUNCHER_Y;
            renderedLastPass = true; // BossPlasma_Main seeds bit7 before Generator.
        }

        Sonic1FZBossInstance fzParent = (Sonic1FZBossInstance) parent;

        switch (launcherState) {
            case 0 -> updateGenerator(fzParent);
            case 1 -> updateMakeBalls(fzParent);
            case 2 -> updateWaitForBalls(fzParent);
        }
        if (explodedOnDefeat) return; // Native conversion skips SolidObject and animation this pass.

        if (player != null && (short) (player.getCentreX() - currentX) >= 320 && !renderedLastPass) {
            setDestroyed(true);
            return;
        }

        // Update animation
        updateAnimation();

        updateDynamicSpawn();
    }

    private void updateExplosion() {
        if (explosionDuration < 0) {
            explosionDuration = 7;
            displayThisPass = false; // Expl_Main jumps to QueueSound2, without DisplaySprite.
            services().playSfx(Sonic1Sfx.BOSS_EXPLOSION.id);
            return;
        }
        if (--explosionDuration < 0) {
            explosionDuration = 7;
            if (++explosionFrame == 5) setDestroyed(true);
        }
    }

    @Override
    public void refreshPostCameraRenderState() {
        if (!displayThisPass) return;
        var camera = services().camera();
        int width = getOnScreenHalfWidth();
        int sx = (short) (currentX - camera.getX());
        int sy = (short) (currentY - camera.getY());
        renderedLastPass = sx >= -width && sx < camera.getWidth() + width
                && sy >= -32 && sy < camera.getHeight() + 32;
    }

    /**
     * Routine 2 (BossPlasma_Generator): Wait for boss activation.
     * ROM: Check if boss is in defeat phase (objoff_34 == 6) -> become explosion.
     * Otherwise wait for objoff_29 activation.
     */
    private void updateGenerator(Sonic1FZBossInstance fzParent) {
        // ROM: cmpi.b #6,objoff_34(a1) — if boss defeated, become explosion
        if (fzParent.getState().routineSecondary == 6) {
            // BossPlasma_Generator changes ID to Obj3F in the SAME SST. The old
            // mappings survive this DisplaySprite; Expl_Main starts next pass.
            explodedOnDefeat = true;
            return;
        }

        animFrame = 0; // red (Ani_PLaunch anim 0)

        if (activated) {
            activated = false;
            launcherState = 1;
            animFrame = 0; // Will switch to sparking in MakeBalls
        }
    }

    /**
     * Routine 4 (BossPlasma_MakeBalls): Spawn 4 plasma balls.
     * ROM: Target X = boss_fz_x + $128 + (ballIndex * -$4F) + random($1F) - $10
     */
    private void updateMakeBalls(Sonic1FZBossInstance fzParent) {
        // At one hit left, drop the inner pair first. A miss earns another
        // ordinary Hard volley, never a second split or a shortened final hit.
        boolean hard = fzParent.usesHardMachinery();
        splitVolley = hard && !finalVolleySpent && fzParent.getState().hitCount == 1;
        if (splitVolley) {
            finalVolleySpent = true;
            lockedAimX = -1;
            services().playSfx(Sonic1Sfx.WARNING.id);
        }
        // Spawn 4 balls
        activeBalls.clear();
        activeBallCount = 4;
        var rng = services().rng();

        for (int i = 0; i < 4; i++) {
            // ROM: Target X calculation
            int random = rng.nextWord();
            int targetX = Sonic1Constants.BOSS_FZ_X + 0x128 + (i * -0x4F);
            int jitter = (random & 0x1F) - 0x10;
            boolean outer = i == 0 || i == 3;
            // Preserve the four draws and the shipped horizontal overshoot.
            // In Hard, push the inner pair apart and halve the scatter. They
            // start at least 108px apart and keep at least 52px between centres
            // through the 132-tick fall (12px ball + 8px player on each side).
            int spread = i == 1 ? 16 : i == 2 ? -16 : 0;
            int fTargetX = targetX + (hard ? spread + (jitter >> 1) : jitter);
            int charge = hard ? HARD_CHARGE : FZPlasmaBall.NORMAL_CHARGE;
            int delay = splitVolley && outer ? OUTER_PAIR_DELAY : 0;
            // ROM BossPlasma_Loop calls FindNextFreeObj, not FindFreeObj. Keeping
            // every ball after the launcher in SST order is observable when the
            // last ball deletes: the launcher has already run that frame and only
            // sees objoff_38 == 0 on the following ExecuteObjects pass.
            FZPlasmaBall ball = spawnChild(
                    () -> new FZPlasmaBall(this, LAUNCHER_X, LAUNCHER_Y, fTargetX, charge, delay));
            activeBalls.add(ball);
        }

        launcherState = 2; // Wait for balls to finish
        animFrame = 1; // ROM: move.b #1,obAnim — sparking animation
    }

    /** The delayed pair follows the first lock, so it cannot retarget into the escape gap. */
    int aimAt(int playerX) {
        if (!splitVolley) return playerX;
        if (lockedAimX < 0) lockedAimX = playerX;
        return lockedAimX;
    }

    /**
     * Routine 6 (loc_1A962): Wait for all balls to complete.
     * ROM: tst.w objoff_38 — when all done, signal parent.
     */
    private void updateWaitForBalls(Sonic1FZBossInstance fzParent) {
        // Check if all balls are done
        activeBalls.removeIf(FZPlasmaBall::isDestroyed);
        activeBallCount = activeBalls.size();

        if (activeBallCount == 0) {
            // ROM: Signal parent completion
            fzParent.onPlasmaComplete();
            launcherState = 0; // Back to generator state
        }

        // ROM: White sparking animation while waiting
        animFrame = 2; // Ani_PLaunch anim 2 (white sparking)
    }

    /**
     * Called by a plasma ball when it's destroyed.
     */
    public void onBallDestroyed() {
        activeBallCount--;
    }

    private void updateAnimation() {
        animTimer++;
        // Simple animation cycling based on state
        if (launcherState >= 1) {
            // Sparking animation — cycle frames
            if ((animTimer & 3) == 0) {
                animFrame = (animFrame == 2) ? 3 : 2;
            }
        }
    }

    @Override
    public SolidObjectParams getSolidParams() {
        return SOLID_PARAMS;
    }

    @Override
    public boolean isSolidFor(PlayableEntity player) {
        return initialized && !explodedOnDefeat;
    }

    /**
     * The launcher's ROM {@code obActWid}, which is zero.
     *
     * <p>Not an omission here — an omission in the ROM.
     * {@code BossPlasma_Main} sets the object up with
     * {@code move.b #16/2,obWidth(a0)} and {@code move.b #16/2,obHeight(a0)}
     * (docs/s1disasm/_incObj/85,84,86 Boss - FZ Main, Cylinders, and Plasma
     * Balls.asm:990-1001). That is {@code obWidth}, not {@code obActWid} — the
     * same fumble the listing flags for the cylinders at {@code :776-778}, except
     * that one was repaired in REV01 by the added {@code obActWid} write at
     * {@code :781} and this one was never repaired in either revision. No other
     * site writes the byte for this object.
     *
     * <p>The slot therefore holds zero for the object's whole life:
     * {@code BossFinal_Skip} hands it a slot from {@code FindFreeObj}
     * ({@code :108-115}), and {@code DeleteObject} zeroes all {@code $40} bytes
     * of a slot before it can be handed out again
     * (docs/s1disasm/_incObj/sub DeleteObject.asm:10-19).
     *
     * <p>Zero is not inert. {@code Sonic_Balance} forms
     * {@code d1 = obActWid + sonic_x - obj_x} and
     * {@code d2 = 2*obActWid - 4}, balancing when {@code d1 < 4} or
     * {@code d1 >= d2} (docs/s1disasm/_incObj/01 Sonic.asm:422-431). At
     * {@code obActWid = 0} that is {@code dx < 4} or {@code dx >= -4}, which
     * between them cover every position — so the ROM balances on the launcher
     * the entire time the player stands on it, left-facing inboard of
     * {@code dx = 4} and right-facing beyond it. The inherited 16 balanced only
     * outside {@code |dx| >= 12}. {@code BossPlasma_Collision}'s separately
     * authored {@code d1 = #16/2+sonic_solid_width} = {@code $13} with a
     * stood-on {@code d3 = #34/2} ({@code :1022-1027}) is what makes it a
     * standable surface, and is unchanged.
     */
    @Override
    public int getOnScreenHalfWidth() {
        return explodedOnDefeat && explosionDuration >= 0 ? 12 : ACT_WIDTH;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!displayThisPass || isDestroyed()) return;
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) return;

        if (explodedOnDefeat && explosionDuration >= 0) {
            var renderer = renderManager.getBossExplosionRenderer();
            if (renderer != null && renderer.isReady()) renderer.drawFrameIndex(explosionFrame, currentX, currentY, false, false);
            return;
        }

        PatternSpriteRenderer renderer = renderManager.getRenderer(ObjectArtKeys.FZ_PLASMA_LAUNCHER);
        if (renderer == null || !renderer.isReady()) return;

        int frame = Math.min(animFrame, 3);
        renderer.drawFrameIndex(frame, currentX, currentY, false, false);
    }

    @Override
    public int getPriorityBucket() {
        return explodedOnDefeat && explosionDuration >= 0 ? 1 : 3;
    }
}
