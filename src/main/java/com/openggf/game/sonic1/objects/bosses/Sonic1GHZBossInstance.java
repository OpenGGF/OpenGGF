package com.openggf.game.sonic1.objects.bosses;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic1.audio.Sonic1Sfx;

import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * Object 0x3D — Green Hill Zone Boss (Eggman with swinging ball on chain).
 * ROM: _incObj/3D, 48 Boss - GHZ Main and Wrecking Ball.asm
 *
 * State machine (BGHZ_ShipIndex, routineSecondary):
 *   0: DESCENT      — Enter from top, oscillate Y via sine, stop at Y = boss_ghz_y + 0x38
 *   2: APPROACH     — Move left to boss_ghz_x + 0xA0, spawn ball, timer = 0x77
 *   4: HOLD         — BGHZ_ShipMove: stay put until the timer (0x77 first, then 0x3F)
 *                     expires, then pick the next sweep velocity and go to 6
 *   6: SWEEP        — BGHZ_ChgDir: BossMove for 0x3F frames (0x7F at slow speed from
 *                     the approach point), then flip facing, stop, back to 4
 *   8: DEFEAT_WAIT  — Timer 0xB3 countdown with explosions
 *  10: ASCENT       — Multi-stage upward movement, play zone music at timer = 0x30
 *  12: ESCAPE       — X vel 0x400, Y vel -0x40, extend camera right, delete when off-screen
 *
 * Face and flame are independently dispatched objects that copy the ship position.
 */
public class Sonic1GHZBossInstance extends AbstractS1EggmanBossInstance implements RewindRecreatable {

    // State machine constants (routineSecondary values, matching ROM's even-numbered index)
    private static final int STATE_DESCENT = 0;
    private static final int STATE_APPROACH = 2;
    private static final int STATE_HOLD = 4;
    private static final int STATE_SWEEP = 6;
    private static final int STATE_DEFEAT_WAIT = 8;
    private static final int STATE_ASCENT = 10;
    private static final int STATE_ESCAPE = 12;

    // Position constants from DynamicLevelEvents.asm
    private static final int BOSS_GHZ_X = 0x2960;
    private static final int BOSS_GHZ_Y = 0x300;
    private static final int BOSS_GHZ_END = BOSS_GHZ_X + 0x160; // $2AC0

    // Approach target: boss_ghz_x + $A0 = $2A00
    private static final int APPROACH_TARGET_X = BOSS_GHZ_X + 0xA0;

    // Y stop target for descent: boss_ghz_y + $38 = $338
    private static final int DESCENT_TARGET_Y = BOSS_GHZ_Y + 0x38;

    // Timers
    private static final int BALL_SPAWN_TIMER = 0x77;
    private static final int COMBAT_TIMER_NORMAL = 0x3F;
    private static final int COMBAT_TIMER_DOUBLE = 0x7F;
    private static final int DEFEAT_TIMER = 0xB3;

    // Sine oscillation
    private int sineAngle; // objoff_3F — sine counter for Y oscillation

    // Combat timer
    private int timer; // objoff_3C

    // Wrecking ball child
    private GHZBossWreckingBall wreckingBall;

    // Hard keeps the chain's extension, length and pendulum acceleration. The
    // quicker sweeps turn at the same ledges, independent of fractional speed.
    private static final int HARD_SWEEP_SPEED = 0x11A;
    private static final int HARD_TURN_WAIT = 48;
    private static final int APEX_PAUSE = 16;
    private static final int LOW_PASS_TIME = 60;
    private static final int LOW_PASS_DEPTH = 12;
    private boolean hard;
    private boolean reversalPending;
    private int finalPassTimer;

    public Sonic1GHZBossInstance(ObjectSpawn spawn) {
        super(spawn, "GHZ Boss");
    }

    @Override
    public void setServices(ObjectServices services) {
        super.setServices(services);
        // The zone event constructs the ship before admission. Rebinding a
        // damaged or restored ship must never replenish its hit counter.
        if (!hard && hardBosses(services) && state.hitCount == getInitialHitCount()) {
            hard = true;
            state.hitCount = 10;
        }
    }

    @Override
    public Sonic1GHZBossInstance recreateForRewind(RewindRecreateContext ctx) {
        return new Sonic1GHZBossInstance(ctx.spawn());
    }

    @Override
    protected void initializeBossState() {
        state.routineSecondary = STATE_DESCENT;
        state.xVel = 0;
        state.yVel = 0x100; // Move ship down initially

        // Store initial position in fixed-point (objoff_30/objoff_38)
        // These are the "base" positions that BossMove updates
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;

        sineAngle = 0;
        timer = 0;
        faceAnim = Sonic1BossAnimations.ANIM_FACE_NORMAL_1;
        flameAnim = Sonic1BossAnimations.ANIM_BLANK;
    }

    @Override
    protected int getNativeEscapeRoutine() {
        return STATE_ESCAPE;
    }

    @Override
    protected int getInitialHitCount() {
        return 8; // obColProp = 8
    }

    @Override
    protected int getCollisionSizeIndex() {
        // ROM: obColType = $F (category 0, size index 0x0F = 24x24)
        return 0x0F;
    }

    @Override
    protected boolean usesDefeatSequencer() {
        return false; // GHZ boss has custom defeat logic in states 8-12
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        // ROM: sfx_HitBoss is played by BossHitHandler
        // Face shows hit animation
        faceAnim = Sonic1BossAnimations.ANIM_FACE_HIT;
        if (hard && remainingHits == 1) reversalPending = true;
    }

    @Override
    protected void onDefeatStarted() {
        // ReactToItem marks the ship immediately. BGHZ_ShipUpdate (99-110)
        // reads that mark after the current combat routine has moved the ship.
        state.renderFlags |= 0x80;
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity playerEntity) {
        switch (state.routineSecondary) {
            case STATE_DESCENT -> updateDescent();
            case STATE_APPROACH -> updateApproach();
            case STATE_HOLD, STATE_SWEEP -> {
                if (hard) updateHardCombat();
                else if (state.routineSecondary == STATE_HOLD) updateHold();
                else updateSweep();
            }
            case STATE_DEFEAT_WAIT -> {
                // BGHZ_Explode (224-243) leaves obX, obY and the sine phase
                // untouched, including the pass that selects BGHZ_Recover.
                updateDefeatWait(vIntRunCount);
                return;
            }
            case STATE_ASCENT -> updateAscent();
            case STATE_ESCAPE -> updateEscape();
        }

        if (isDestroyed()) return;
        updateSineOscillation();
        if (state.routineSecondary < STATE_DEFEAT_WAIT && state.defeated) {
            // BGHZ_Defeated (140-145) selects the next dispatch and returns.
            state.routineSecondary = STATE_DEFEAT_WAIT;
            timer = DEFEAT_TIMER;
        }
    }

    // === State 0: DESCENT ===
    // ROM: BGHZ_ShipStart
    private void updateDescent() {
        state.yVel = 0x100;
        bossMove();

        if ((state.yFixed >> 16) >= DESCENT_TARGET_Y) {
            state.yFixed = DESCENT_TARGET_Y << 16;
            state.yVel = 0;
            state.routineSecondary = STATE_APPROACH;
        }
    }

    // === State 2: APPROACH ===
    // ROM: BGHZ_MakeBall
    private void updateApproach() {
        state.xVel = -0x100;
        state.yVel = -0x40;
        bossMove();

        if ((state.xFixed >> 16) <= APPROACH_TARGET_X) {
            state.xFixed = APPROACH_TARGET_X << 16;
            state.xVel = 0;
            state.yVel = 0;
            state.routineSecondary = STATE_HOLD;

            // Spawn wrecking ball
            spawnWreckingBall();

            timer = BALL_SPAWN_TIMER; // $77
        }
    }

    // === State 4: HOLD ===
    // ROM: BGHZ_ShipMove
    private void updateHold() {
        timer--;
        if (timer < 0) {
            // Timer expired — advance to the sweep state
            state.routineSecondary = STATE_SWEEP;
            timer = COMBAT_TIMER_NORMAL; // $3F

            // Set velocity for next movement direction
            state.xVel = 0x100;

            // Check if at approach target — if so, use double timer and slower speed
            if ((state.xFixed >> 16) == APPROACH_TARGET_X) {
                timer = COMBAT_TIMER_DOUBLE; // $7F
                state.xVel = 0x40;
            }

            // ROM: BGHZ_Reverse — if status bit 0 is NOT set, negate velocity
            if ((state.renderFlags & 1) == 0) {
                state.xVel = -state.xVel;
            }
        }
    }

    // === State 6: SWEEP ===
    // ROM: BGHZ_ChgDir (loc_17954)
    private void updateSweep() {
        timer--;
        if (timer < 0) {
            // Toggle direction
            state.renderFlags ^= 1; // bchg #0,obStatus
            timer = COMBAT_TIMER_NORMAL; // $3F
            state.routineSecondary = STATE_HOLD;
            state.xVel = 0;
        } else {
            bossMove();
        }
    }

    private void updateHardCombat() {
        // The anchor owns the arc. Hold it at zero angular velocity, then
        // reverse the moving ship (a stopped ship already faces back in).
        // If allocation failed, use the next stationary turn as the cue.
        if (reversalPending && !state.defeated && (wreckingBall == null
                ? state.routineSecondary == STATE_HOLD : wreckingBall.holdAtApex(APEX_PAUSE))) {
            reversalPending = false;
            if (state.routineSecondary == STATE_SWEEP) state.renderFlags ^= 1;
            state.routineSecondary = STATE_HOLD;
            state.xVel = 0;
            timer = APEX_PAUSE;
            finalPassTimer = APEX_PAUSE + LOW_PASS_TIME;
            services().playSfx(Sonic1Sfx.CHAIN_RISE.id);
        }
        if (finalPassTimer > 0) {
            if (finalPassTimer <= LOW_PASS_TIME) {
                if (finalPassTimer > LOW_PASS_TIME - LOW_PASS_DEPTH) state.yFixed += 1 << 16;
                else if (finalPassTimer <= LOW_PASS_DEPTH) state.yFixed -= 1 << 16;
            }
            finalPassTimer--;
        }
        if (state.routineSecondary == STATE_HOLD) {
            if (--timer < 0) {
                state.routineSecondary = STATE_SWEEP;
                int speed = state.xFixed == (APPROACH_TARGET_X << 16) && finalPassTimer == 0
                        ? HARD_SWEEP_SPEED / 4 : HARD_SWEEP_SPEED;
                state.xVel = (state.renderFlags & 1) == 0 ? -speed : speed;
            }
            return;
        }
        bossMove();
        int direction = Integer.signum(state.xVel);
        int edge = (APPROACH_TARGET_X + direction * 0x20) << 16;
        if (direction * (state.xFixed - edge) >= 0) {
            state.xFixed = edge;
            state.xVel = 0;
            state.renderFlags ^= 1;
            state.routineSecondary = STATE_HOLD;
            // An apex can arrive a pixel after a turn. Keep moving through
            // that nearby edge so the low pass cannot become a stationary dip.
            timer = finalPassTimer > 0 ? 0 : HARD_TURN_WAIT - 1;
        }
    }

    // === State 8: DEFEAT_WAIT ===
    // ROM: loc_1797A
    private void updateDefeatWait(int vIntRunCount) {
        timer--;
        if (timer < 0) {
            // Timer expired — start ascent
            state.renderFlags |= 1; // bset #0,obStatus — face right
            state.renderFlags &= ~0x80; // bclr #7,obStatus
            state.xVel = 0;
            state.routineSecondary = STATE_ASCENT;
            timer = -0x26; // Start ascent counter at -$26

            // ROM: v_bossstatus = 1 (boss defeated flag)
            services().gameState().setCurrentBossId(0);
        } else {
            // Spawn explosions every 8 frames (BossDefeated)
            if ((vIntRunCount & 7) == 0) {
                spawnDefeatExplosion();
            }
        }
    }

    // === State 10: ASCENT ===
    // ROM: loc_179AC — multi-stage upward movement
    private void updateAscent() {
        timer++;

        if (timer == 0) {
            // Timer just reached 0 — clear Y velocity
            state.yVel = 0;
        } else if (timer < 0) {
            // Timer negative — accelerate upward
            state.yVel += 0x18;
        } else if (timer < 0x30) {
            // Timer 1-$2F — decelerate
            state.yVel -= 8;
        } else if (timer == 0x30) {
            // Timer = $30 — stop and play zone music
            state.yVel = 0;
            services().playMusic(Sonic1Music.GHZ.id);
        } else if (timer >= 0x38) {
            // Timer >= $38 — advance to escape
            state.routineSecondary = STATE_ESCAPE;
        }

        bossMove();
    }

    // === State 12: ESCAPE ===
    // ROM: loc_179F6
    private void updateEscape() {
        state.xVel = 0x400;
        state.yVel = -0x40;

        if (runCameraExpandEscape(BOSS_GHZ_END)) {
            return; // Destroyed (off-screen)
        }

        bossMove();
    }

    /**
     * Apply sine oscillation to Y position and update display coordinates.
     * ROM: loc_177E6
     *   CalcSine(objoff_3F) >> 6 + objoff_38 -> obY
     *   objoff_30 -> obX
     *   objoff_3F += 2
     */
    private void updateSineOscillation() {
        int sinVal = TrigLookupTable.sinHex(sineAngle & 0xFF);
        int yOffset = sinVal >> 6;

        state.y = (state.yFixed >> 16) + yOffset;
        state.x = state.xFixed >> 16;

        sineAngle = (sineAngle + 2) & 0xFF;
    }

    /**
     * Update face animation based on boss state.
     * ROM: BGHZ_FaceMain (routine 4)
     */
    protected void updateFaceAnimation(AbstractPlayableSprite player) {
        if (state.routineSecondary >= STATE_ASCENT) {
            // BGHZ_FaceMain: defeat starts at phase $A, panic only at $C.
            if (state.routineSecondary == STATE_ESCAPE) {
                faceAnim = Sonic1BossAnimations.ANIM_FACE_PANIC;
            } else {
                faceAnim = Sonic1BossAnimations.ANIM_FACE_DEFEAT;
            }
            return;
        }

        // During combat: check if being hit (invulnerable = flash)
        if (state.invulnerable) {
            faceAnim = Sonic1BossAnimations.ANIM_FACE_HIT;
            return;
        }

        // ROM: Check if player is hurt (routine >= 4) — laugh
        if (player != null && player.isHurt()) {
            faceAnim = Sonic1BossAnimations.ANIM_FACE_LAUGH;
            return;
        }

        // Default: normal face (speed 1 during approach, varies)
        if (state.routineSecondary == STATE_HOLD &&
                (state.xFixed >> 16) == APPROACH_TARGET_X) {
            faceAnim = Sonic1BossAnimations.ANIM_FACE_LAUGH;
        } else {
            faceAnim = Sonic1BossAnimations.ANIM_FACE_NORMAL_1;
        }
    }

    /**
     * Update flame animation based on movement.
     * ROM: BGHZ_FlameMain (routine 6)
     */
    protected void updateFlameAnimation() {
        if (state.routineSecondary == STATE_ESCAPE) {
            flameAnim = Sonic1BossAnimations.ANIM_ESCAPE_FLAME;
        } else if (state.xVel != 0) {
            flameAnim = Sonic1BossAnimations.ANIM_FLAME_1;
        } else {
            flameAnim = Sonic1BossAnimations.ANIM_BLANK;
        }
    }

    private void spawnWreckingBall() {
        if (wreckingBall != null) {
            return; // Already spawned
        }
        if (services().objectManager() != null) {
            GHZBossWreckingBall allocated = spawnChild(() -> new GHZBossWreckingBall(this));
            if (!allocated.isDestroyed() && allocated.getSlotIndex() >= 0) {
                wreckingBall = allocated;
            }
        } else {
            wreckingBall = new GHZBossWreckingBall(this);
        }

    }

    void adoptWreckingBallForRewind(GHZBossWreckingBall ball) {
        wreckingBall = ball;
    }

    void forgetWreckingBall(GHZBossWreckingBall ball) {
        if (wreckingBall == ball) {
            wreckingBall = null;
        }
    }

    @Override
    public int getPriorityBucket() {
        return 3; // ROM: obPriority = 3
    }

    @Override
    public int getCollisionFlags() {
        // No collision during defeat states
        if (state.routineSecondary >= STATE_DEFEAT_WAIT) {
            return 0;
        }
        return super.getCollisionFlags();
    }
}
