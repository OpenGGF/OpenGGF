package com.openggf.sprites.managers;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.game.EngineOnly;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.launch.DonationPlan.SpecialMove;
import com.openggf.sprites.playable.HomingAttack;
import com.openggf.sprites.playable.PlayableArchetype;

import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.game.mutators.PlayerFluidContextAccess;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameModule;
import com.openggf.game.internal.PlayerStageRoutines;
import com.openggf.game.internal.PoweredSpindashReleaseProfile;
import com.openggf.game.GameOverFlowProvider;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelState;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.rules.CollisionRules;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.PlayerAnimationRules;
import com.openggf.game.rules.PlayerCapabilityRules;
import com.openggf.game.rules.PlayerMovementRules;
import com.openggf.game.rules.PlayerLevelBoundaryRules;
import com.openggf.game.rules.PowerUpRules;

import com.openggf.camera.Camera;
import com.openggf.level.LevelManager;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.MultiPieceSolidProvider;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.CollisionSystemInternalAccess;
import com.openggf.physics.Direction;
import com.openggf.physics.FrameCollisionPlan;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.ReverseGravity;
import com.openggf.physics.Sensor;
import com.openggf.physics.SensorResult;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.physics.TrigLookupTable;
import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.audio.NativeAudioEffectCues;
import com.openggf.level.objects.SkidDustObjectInstance;
import com.openggf.game.internal.GlideLandingDustPolicy;
import com.openggf.game.internal.WallGrabSuppression;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.HostedPlayerBoost;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.game.PhysicsProfile;
import com.openggf.game.ShieldType;
import com.openggf.sprites.playable.SecondaryAbility;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationProfile;
import com.openggf.game.GroundMode;

import java.util.function.Consumer;

/**
 * ROM-accurate movement handler for playable sprites.
 * Implements exact order of operations from Sonic 2 ROM disassembly (s2.asm:36145-37700).
 *
 * Movement modes based on air/rolling status:
 * - Obj01_MdNormal: ground walking (air=false, rolling=false)
 * - Obj01_MdRoll: ground rolling (air=false, rolling=true)
 * - Obj01_MdAir/MdJump: airborne (air=true)
 */
public class PlayableSpriteMovement extends AbstractSpriteMovementManager<AbstractPlayableSprite> {
	com.openggf.game.mutators.MotionMutatorRuntime motionMutators;

	// ROM spindash speed table (s2.asm:37294) - indexed by spindash_counter >> 8
	private static final short[] SPINDASH_SPEEDS = {
		0x0800, 0x0880, 0x0900, 0x0980, 0x0A00, 0x0A80, 0x0B00, 0x0B80, 0x0C00
	};

	// Angle classification thresholds
	private static final int ANGLE_STEEP_OFFSET = 0x20;
	private static final int ANGLE_STEEP_MASK = 0x40;
	private static final int ANGLE_FLAT_OFFSET = 0x10;
	private static final int ANGLE_FLAT_MASK = 0x20;
	private static final int ANGLE_SLOPE_OFFSET = 0x20;
	private static final int ANGLE_SLOPE_MASK = 0xC0;
	private static final int ANGLE_WALL_OFFSET = 0x40;
	private static final int ANGLE_WALL_MASK = 0x80;

	// Speed thresholds
	private static final int SLOPE_REPEL_MIN_SPEED = 0x280;
	private static final int SKID_SPEED_THRESHOLD = 0x400;
	private static final short YSPEED_LANDING_CAP = (short) 0xFC0;
	private static final int UPWARD_VELOCITY_CAP = -0xFC0;
	private static final int DEATH_RESTART_DELAY_FRAMES = 60;
	private static final short HYPER_DASH_SPEED = (short) 0x800;
	/** ROM {@code Sonic_HyperDash_Velocities}, indexed by raw D-pad mask minus one. */
	private static final short[] HYPER_DASH_VELOCITIES = {
			0, -0x800,
			0, 0x800,
			0, 0,
			-0x800, 0,
			-0x800, -0x800,
			-0x800, 0x800,
			0, 0,
			0x800, 0,
			0x800, -0x800,
			0x800, 0x800
	};

	// Movement constants
	private static final int MOVE_LOCK_FRAMES = 0x1E;
	private static final int DEBUG_MOVE_SPEED = 3;
	// Controlled roll deceleration: derived per-frame from sprite.getRunDecel() >> 2
	// (s1:01 Sonic.asm:595-601 — rollDecel = decel/4 = $80/4 = $20)

	private final CollisionSystem bootstrapCollisionSystem;
	private final AudioManager audioManager;
	private final GameStateManager bootstrapGameState;

	// Cached speed constants (don't change with speed shoes)
	private final short slopeRunning;
	private final short minStartRollSpeed;
	private final short minRollSpeed;
	private final short maxRoll;
	private final short slopeRollingUp;
	private final short slopeRollingDown;
	private final short rollDecel;

	// Input tracking
	final DropDash dropDash = new DropDash();
	private boolean jumpPressed;
	/**
	 * Executed movement updates this player has spent dead (one per executed level step); a fast
	 * death restart admits its jump skip from this count. Engine bookkeeping with no ROM
	 * counterpart: it changes nothing under the stock policy.
	 */
	private int deathElapsedFrames;
	private boolean jumpPrevious;
	private boolean jumpReleasedSinceJump;
	private boolean testKeyPressed;

	// Sonic CD timed charge model (PlayerCapabilityRules.timedChargeMoves): the
	// oPlayerCharge byte and the lookMode byte (scddisasm src/Level/_Objects/Sonic/
	// Main.asm:69-86, 946-1121) and the Up/Down press edges its double tap reads.
	// Both bytes stay zero in every game without the rule.
	private int chargeTimer;
	boolean releasedTimedDash;
	private int lookMode;
	private boolean upPrevious, downPrevious;
	private boolean inputUpPress, inputDownPress;
	// This frame's standing tail only: whether it wrote the duck animation (.CheckSpindash
	// and .Duck, Main.asm:1085, 1113), and whether .BalanceGround's ObjGetFloorDist left
	// d5 = $D for .Settle (Main.asm:903-904, 1140-1163; Collision Check.asm:157-169).
	// Cleared at each frame's entry, never carried across frames.
	private boolean timedChargeDuckWritten;
	private boolean timedChargeSettleUsesFloorProbeD5;
	private static final short TIMED_CHARGE_FLOOR_PROBE_D5 = 0x0D;
	private static final int TIMED_SPINDASH_FULL = 45;
	private static final int TIMED_PEELOUT_FULL = 30;
	private static final int TIMED_SPINDASH_STEP = 75;
	private static final int TIMED_PEELOUT_STEP = 100;
	private static final short TIMED_SPINDASH_START_SPEED = 0x16;
	private static final int LOOK_TIMER_MASK = 0x0F;
	private static final int LOOK_UP_SHIFT_FLAG = 0x80;
	private static final int LOOK_DOWN_SHIFT_FLAG = 0x40;

	// Pseudo-3D ramp state from the game's PlayerStageRoutines: Sonic CD's
	// oPlayerCtrl bit 1, set and cleared by ObjSonic_Handle3DRamp at the start of
	// every movement mode (scddisasm src/Level/_Objects/Sonic/Main.asm:782-827).
	// It stays false in every game whose provider has no stage routines.
	private boolean pseudo3dRamp;

	// Stage-owned player control state from the game's PlayerStageRoutines (for Sonic
	// CD, Wacky Workbench's pole and hanging-bar bits, rotation angle and hang timer).
	// The routines own its encoding; it is zero in every game without them.
	private int stageControlState;

	// Current frame input state
	private boolean inputUp, inputDown, inputLeft, inputRight;
	private boolean inputJump, inputJumpPress;
	private boolean inputRawLeft, inputRawRight;
	private boolean tailsFlightVerticalUpdatedThisFrame;
	// Tails_JumpHeight sets double_jump_flag mid-Tails_Stand_Freespace; the rest of
	// that frame still runs the normal airborne path (sonic3k.asm:27593-27604).
	private boolean tailsFlightActivatedThisFrame;
	private boolean slopeResistAppliedThisFrame;
	private boolean directionalBrakeReachedZero;
	private boolean facingFlipForcesPushClearAfterGroundWall;
	private boolean deferredSpindashAnimationPushClear;
	private boolean wasCrouching;
	// ROM Sonic_Move/Tails_Move decide the standing-still duck/look-up/balance
	// animation from inertia BEFORE ground friction runs: the `tst.w inertia`
	// gate (S1 _incObj/01 Sonic.asm:373, S2 s2.asm:36568 Sonic / 39689 Tails,
	// S3K shares the convention) sits ahead of Obj01_UpdateSpeedOnGround's
	// friction (s2.asm:36768-36786). The engine applies friction inside
	// doGroundMove and then runs updateCrouchState, so the crouch decision must
	// observe this pre-friction inertia snapshot rather than the post-friction
	// g_speed. NO_PRE_FRICTION_SNAPSHOT marks "doGroundMove did not run this
	// frame" so updateCrouchState falls back to the live g_speed.
	private static final int NO_PRE_FRICTION_SNAPSHOT = Integer.MIN_VALUE;
	private int preFrictionGroundSpeed = NO_PRE_FRICTION_SNAPSHOT;
	// SonicKnux_Roll/Tails_Roll test inertia before the later SlopeRepel pass.
	// Preserve that exact value for the low-speed moving Duck write evaluated
	// after the engine's combined movement/collision pipeline has completed.
	private int preRollGroundSpeed = NO_PRE_FRICTION_SNAPSHOT;
	private boolean fixedSkidDustTickPending;
	private boolean processingFixedSkidDustTick;
	private boolean skidAnimationRefreshedThisFrame;
	private int lastFixedSkidDustTickFrame = Integer.MIN_VALUE;
	private boolean preMoveBalanceEvaluated;
	private int preMoveBalanceState;
	private Direction preMoveBalanceDirection;
	/** ROM next_tilt/tilt bytes copied from Primary/Secondary_Angle after player dispatch. */
	private int latchedNextTilt;
	private int latchedTilt;
	/** This frame's dispatch entered the hurt routine, which has no next_tilt/tilt copy. */
	private boolean hurtRoutineDispatch;

	@EngineOnly
	public PlayableSpriteMovement(AbstractPlayableSprite sprite,
			CollisionSystem collisionSystem,
			GameStateManager gameState) {
		super(sprite);
		this.bootstrapCollisionSystem = collisionSystem;
		this.audioManager = sprite.currentAudioManager();
		this.bootstrapGameState = gameState;
		slopeRunning = sprite.getSlopeRunning();
		minStartRollSpeed = sprite.getMinStartRollSpeed();
		minRollSpeed = sprite.getMinRollSpeed();
		maxRoll = sprite.getMaxRoll();
		slopeRollingUp = sprite.getSlopeRollingUp();
		slopeRollingDown = sprite.getSlopeRollingDown();
		rollDecel = sprite.getRollDecel();
	}

	@EngineOnly
	public PlayableSpriteMovement(AbstractPlayableSprite sprite) {
		this(sprite, sprite.currentCollisionSystemOrNull(), sprite.currentGameStateOrNull());
	}

	private PlayerMovementRules playerMovementRulesOrNull() {
		GameRules rules = sprite.getGameRules();
		if (rules != null && rules.playerMovement() != null) {
			return rules.playerMovement();
		}
		return null;
	}

	private PlayerAnimationRules playerAnimationRulesOrNull() {
		GameRules rules = sprite.getGameRules();
		if (rules != null && rules.playerAnimation() != null) {
			return rules.playerAnimation();
		}
		return null;
	}

	private PlayerCapabilityRules playerCapabilityRulesOrNull() {
		GameRules rules = sprite.getGameRules();
		if (rules != null && rules.playerCapability() != null) {
			return rules.playerCapability();
		}
		return null;
	}

	private CollisionRules collisionRulesOrNull() {
		GameRules rules = sprite.getGameRules();
		if (rules != null && rules.collision() != null) {
			return rules.collision();
		}
		return null;
	}

	private PowerUpRules powerUpRulesOrNull() {
		GameRules rules = sprite.getGameRules();
		if (rules != null && rules.powerUp() != null) {
			return rules.powerUp();
		}
		return null;
	}

	@EngineOnly
	@Override
	public void resetGroundAngleLatches() {
		latchedNextTilt = 0;
		latchedTilt = 0;
	}

	@EngineOnly
	@Override
	public void resetTransientState() {
		dropDash.cancel();
		jumpPressed = false;
		jumpPrevious = false;
		jumpReleasedSinceJump = false;
		testKeyPressed = false;
		inputUp = false;
		inputDown = false;
		inputLeft = false;
		inputRight = false;
		inputJump = false;
		inputJumpPress = false;
		inputRawLeft = false;
		inputRawRight = false;
		slopeResistAppliedThisFrame = false;
		facingFlipForcesPushClearAfterGroundWall = false;
		wasCrouching = false;
		preMoveBalanceEvaluated = false;
		preMoveBalanceState = 0;
		preMoveBalanceDirection = null;
		latchedNextTilt = 0;
		latchedTilt = 0;
		deathElapsedFrames = 0;
		chargeTimer = 0;
		releasedTimedDash = false;
		lookMode = 0;
		upPrevious = false;
		downPrevious = false;
		inputUpPress = false;
		inputDownPress = false;
		pseudo3dRamp = false;
		stageControlState = 0;
	}

	/** Executed movement updates the player has spent dead in the current death. */
	@EngineOnly
	public int deathElapsedFrames() {
		return deathElapsedFrames;
	}

	@EngineOnly
	public RewindState captureRewindState() {
		return new RewindState(
				jumpPressed,
				jumpPrevious,
				jumpReleasedSinceJump,
				testKeyPressed,
				inputUp,
				inputDown,
				inputLeft,
				inputRight,
				inputJump,
				inputJumpPress,
				inputRawLeft,
				inputRawRight,
				facingFlipForcesPushClearAfterGroundWall,
				wasCrouching,
				preMoveBalanceEvaluated,
				preMoveBalanceState,
				preMoveBalanceDirection,
				latchedNextTilt,
				latchedTilt,
				deathElapsedFrames,
				chargeTimer,
				lookMode,
				upPrevious,
				downPrevious,
				pseudo3dRamp,
				stageControlState);
	}

	@EngineOnly
	public void restoreRewindState(RewindState state) {
		if (state == null) {
			resetTransientState();
			return;
		}
		jumpPressed = state.jumpPressed();
		jumpPrevious = state.jumpPrevious();
		jumpReleasedSinceJump = state.jumpReleasedSinceJump();
		testKeyPressed = state.testKeyPressed();
		inputUp = state.inputUp();
		inputDown = state.inputDown();
		inputLeft = state.inputLeft();
		inputRight = state.inputRight();
		inputJump = state.inputJump();
		inputJumpPress = state.inputJumpPress();
		inputRawLeft = state.inputRawLeft();
		inputRawRight = state.inputRawRight();
		facingFlipForcesPushClearAfterGroundWall = state.facingFlipForcesPushClearAfterGroundWall();
		wasCrouching = state.wasCrouching();
		preMoveBalanceEvaluated = state.preMoveBalanceEvaluated();
		preMoveBalanceState = state.preMoveBalanceState();
		preMoveBalanceDirection = state.preMoveBalanceDirection();
		latchedNextTilt = state.latchedNextTilt();
		latchedTilt = state.latchedTilt();
		deathElapsedFrames = state.deathElapsedFrames();
		chargeTimer = state.chargeTimer();
		lookMode = state.lookMode();
		upPrevious = state.upPrevious();
		downPrevious = state.downPrevious();
		pseudo3dRamp = state.pseudo3dRamp();
		stageControlState = state.stageControlState();
	}

	@com.openggf.game.ModApi
	public record RewindState(
			boolean jumpPressed,
			boolean jumpPrevious,
			boolean jumpReleasedSinceJump,
			boolean testKeyPressed,
			boolean inputUp,
			boolean inputDown,
			boolean inputLeft,
			boolean inputRight,
			boolean inputJump,
			boolean inputJumpPress,
			boolean inputRawLeft,
			boolean inputRawRight,
			boolean facingFlipForcesPushClearAfterGroundWall,
			boolean wasCrouching,
			boolean preMoveBalanceEvaluated,
			int preMoveBalanceState,
			Direction preMoveBalanceDirection,
			int latchedNextTilt,
			int latchedTilt,
			int deathElapsedFrames,
			int chargeTimer,
			int lookMode,
			boolean upPrevious,
			boolean downPrevious,
			boolean pseudo3dRamp,
			int stageControlState
	) {}

	/**
	 * Whether the player is on a pseudo-3D ramp: Sonic CD's {@code oPlayerCtrl} bit 1
	 * (scddisasm src/Level/_Objects/Sonic/Main.asm:804-808), which the Palmtree Panic
	 * scroll routine and ObjSonic_Animate read. Always false without stage routines.
	 */
	@EngineOnly
	public boolean isOnPseudo3dRamp() {
		return pseudo3dRamp;
	}

	/**
	 * The stage routines' own per-player control state, captured for rewind and cleared
	 * with the transient state; its encoding belongs to the game's
	 * {@link PlayerStageRoutines}. Zero in every game without them.
	 */
	@EngineOnly
	public int stageControlState() {
		return stageControlState;
	}

	@EngineOnly
	public void setStageControlState(int state) {
		stageControlState = state;
	}

	/** Sonic CD oPlayerCharge; zero unless the timed charge model is armed. */
	@EngineOnly
	public int timedChargeTimer() {
		return chargeTimer;
	}

	/** {@code clr.b oPlayerCharge}, for stage routines that stop a charge outside the movement modes. */
	@EngineOnly
	public void cancelTimedCharge() {
		com.openggf.sprites.playable.PlayerAbilityAudio.stopCharge(sprite);
		chargeTimer = 0;
	}

	@EngineOnly
	public void clearJumpHeightLatch() {
		jumpPressed = false;
		jumpReleasedSinceJump = false;
	}

	@EngineOnly
	public void setJumpHeightLatch() {
		jumpPressed = true;
		jumpReleasedSinceJump = false;
	}

	private Camera camera() {
		try {
			return sprite.currentCamera();
		} catch (IllegalStateException e) {
			return null;
		}
	}

	private Camera playerCameraBiasController() {
		Camera camera = camera();
		// CPU sidekicks must not mutate the global vertical look bias. S3K
		// Sonic's Obj01_LookUpDown mutates (a5), the camera Y bias
		// (docs/skdisasm/sonic3k.asm:22650-22708), while CPU Tails'
		// ground/air routines do not run that reset/pan path
		// (docs/skdisasm/sonic3k.asm:25781-25786,25937-25977).
		return camera != null && !sprite.isCpuControlled()
                && com.openggf.camera.CameraMotionInternalAccess.controlsLook(camera, sprite) ? camera : null;
	}

	/**
	 * Knuckles_Move_Glide camera tail: unsigned WORD compare and two-unit step,
	 * including overshoot across $60. Keep the established non-CPU actor owner.
	 * S3K 8b2cf3c sonic3k.asm:31747-31757; KiS2 c336fede s2.asm:39005-39014.
	 */
	private void easeNativeKnucklesGlideCameraBias() {
		Camera camera = playerCameraBiasController();
		if (camera == null) return;
		int bias = camera.getYPosBias() & 0xFFFF;
		if (bias != 0x60) {
			camera.setYPosBias((short) (bias < 0x60 ? bias + 2 : bias - 2));
		}
	}

	private LevelManager levelManager() {
		return sprite.currentLevelManager();
	}

	/** The game's stage routines, supplied by its physics provider; null for most games. */
	private PlayerStageRoutines stageRoutinesOrNull() {
		GameModule module = sprite.currentGameModule();
		com.openggf.game.PhysicsProvider provider = module != null ? module.getPhysicsProvider() : null;
		return provider instanceof PlayerStageRoutines routines ? routines : null;
	}

	private boolean allowsGlideMovement() {
		PlayerStageRoutines routines = stageRoutinesOrNull();
		return routines == null || routines.allowsGlideMovement(sprite);
	}

	/**
	 * The stage routines every normal movement mode opens with: Sonic CD's
	 * ObjSonic_Handle3DRamp, then the ObjSonic_TimeWarp slot (Main.asm:694-695,
	 * 722-724, 743-744, 763-764). Without routines the ramp bit stays clear.
	 */
	private void openStageMovementMode() {
		PlayerStageRoutines routines = stageRoutinesOrNull();
		if (routines == null) {
			pseudo3dRamp = false;
			return;
		}
		pseudo3dRamp = routines.updatePseudo3dRamp(sprite, pseudo3dRamp);
		routines.afterPseudo3dRampCheck(sprite);
	}

	private com.openggf.game.mutators.HomingAttackRuntime homingAttack() {
		return com.openggf.sprites.playable.PlayableSpriteInternalAccess.homingAttack(sprite);
	}

	/** True while this sprite's non-zero double_jump_flag belongs to the beta-flight mutator. */
	private boolean betaFlightOwns() {
		var betaFlight = com.openggf.sprites.playable.PlayableSpriteInternalAccess.betaFlight(sprite);
		return betaFlight != null && betaFlight.owns(sprite);
	}

	private CollisionSystem collisionSystem() {
		CollisionSystem current = sprite.currentCollisionSystemOrNull();
		return current != null ? current : bootstrapCollisionSystem;
	}

	private GameStateManager gameState() {
		GameStateManager current = sprite.currentGameStateOrNull();
		return current != null ? current : bootstrapGameState;
	}

	/**
	 * Returns the spindash speed table from typed player capability rules,
	 * falling back to the static SPINDASH_SPEEDS constant.
	 * S3K Super/Hyper forms use a higher speed table (sonic3k.asm:23783 word_11D04).
	 * S2 Super Sonic uses SpindashSpeedsSuper (s2.asm:37654).
	 */
	private short[] getSpindashSpeedTable() {
		PlayerCapabilityRules rules = playerCapabilityRulesOrNull();
		if (sprite.isSuperSonic()) {
			var powered = sprite.getSuperStateController();
			if (powered instanceof PoweredSpindashReleaseProfile releaseProfile) {
				short[] nativeSpeeds = releaseProfile.poweredSpindashReleaseSpeeds();
				if (nativeSpeeds != null) {
					return nativeSpeeds;
				}
			}
			short[] hostSpeeds = rules == null ? null : rules.superSpindashSpeedTable();
			if (hostSpeeds != null) {
				return hostSpeeds;
			}
		}
		if (rules != null && rules.spindashSpeedTable() != null) {
			return rules.spindashSpeedTable();
		}
		return SPINDASH_SPEEDS;
	}

	@EngineOnly
	@Override
	public void handleMovement(boolean up, boolean down, boolean left, boolean right, boolean jump, boolean testKey,
			boolean speedUp, boolean slowDown) {
		releasedTimedDash = false;
		PlayerStageRoutines startRoutines = stageRoutinesOrNull();
		if (startRoutines != null) startRoutines.beforePlayerRoutine(sprite);
        // S3K loc_125C6 / loc_15828 dispatch before all normal-control work.
        // Extra engine roster members without a native fixed slot retain a
        // fallback lifetime owner; native slots are timed only by their sidecar.
        if (sprite.isDrowningPreDeath() && !sprite.getDead() && !sprite.isDebugMode()
                && (com.openggf.sprites.playable.PlayableSpriteInternalAccess.hasPrimaryDrowningRoutine(sprite)
                    || !com.openggf.sprites.playable.PlayableSpriteInternalAccess.fixedCountdownOwnsDrowning(sprite))) {
            short oldX = sprite.getX(), oldY = sprite.getY();
            moveSpriteTestGravity(sprite.getXSpeed(), sprite.getYSpeed());
            sprite.setYSpeed((short) (sprite.getYSpeed() + 0x10));
            if (!com.openggf.sprites.playable.PlayableSpriteInternalAccess.fixedCountdownOwnsDrowning(sprite)
                    && sprite.tickDrownPreDeath()) sprite.setDead(true);
            sprite.updateSensors(oldX, oldY);
            return;
        }
		if (motionMutators != null) motionMutators.beginFluidMovement(sprite);
		boolean outerHurtRoutineDispatch = hurtRoutineDispatch;
		hurtRoutineDispatch = sprite.isHurt();
		try {
			handleMovementDispatch(up, down, left, right, jump, testKey, speedUp, slowDown);
		} finally {
			if (motionMutators != null) motionMutators.endFluidMovement(sprite);
			// Sonic/Tails main always copy the shared Primary_Angle and
			// Secondary_Angle bytes at the player-routine tail, including object
			// control and other branches that skipped movement/collision entirely.
			CollisionSystem collisionSystem = collisionSystem();
			if (collisionSystem != null) {
				captureTiltAnglesFromCollisionSystem(collisionSystem);
			}
			hurtRoutineDispatch = outerHurtRoutineDispatch;
		}
	}

	private void handleMovementDispatch(boolean up, boolean down, boolean left, boolean right,
			boolean jump, boolean testKey, boolean speedUp, boolean slowDown) {
		if (!sprite.getDead()) {
			deathElapsedFrames = 0;
		}
		// Note: Raw input state for objects is now stored in SpriteManager BEFORE filtering,
		// so objects can query button state even when control is locked (ROM: obj_control).
		// The parameters here are already filtered by control lock state.

		// Reset per-tick slope-repel slip flag at the very start. Set by
		// doSlopeRepel when it slips the player into air this frame; consumed
		// by per-object hooks (e.g. CnzWireCageObjectInstance) that need to
		// distinguish "fresh slip honour the air state" from "stale move_lock
		// from an earlier slip".
		sprite.setSlopeRepelJustSlipped(false);
		tailsFlightVerticalUpdatedThisFrame = false;
		tailsFlightActivatedThisFrame = false;

		// Invalidate the pre-friction inertia snapshot at frame start; doGroundMove
		// repopulates it before updateCrouchState consumes it (see field comment).
		preFrictionGroundSpeed = NO_PRE_FRICTION_SNAPSHOT;
		slopeResistAppliedThisFrame = false;
		directionalBrakeReachedZero = false;
		skidAnimationRefreshedThisFrame = false;
		preRollGroundSpeed = NO_PRE_FRICTION_SNAPSHOT;
		sprite.getAnimationManager().clearGroundMovementAnimSpeed();
		sprite.clearDeferredGroundWallVelocityResponse();
		preMoveBalanceEvaluated = false;

		// Snapshot pre-physics state for per-object hooks running AFTER
		// physics in the engine's frame order. ROM order runs cage/object
		// updates AFTER player physics in slot order, but the cage's
		// capture decision (sonic3k.asm:69945-69961 loc_33922 → loc_3394C)
		// is based on the air/angle state ROM saw at the start of that
		// frame. Engine cage code reads these snapshots to mirror ROM's
		// branch selection.
		sprite.capturePrePhysicsSnapshot();

		// Sonic CD ObjSonic_Main opens with bsr.s ObjSonic_ExtCamera, ahead of the
		// debug, control-lock and object-control tests (scddisasm
		// src/Level/_Objects/Sonic/Main.asm:285-286); the hurt and death routines
		// never reach it. No-op unless CameraRules.playerSpeedPansHorizontalFocus.
		Camera focusCamera = camera();
		if (focusCamera != null && focusCamera.getFocusedSprite() == sprite
				&& !sprite.isDebugMode() && !sprite.isHurt() && !sprite.getDead()) {
			// ObjSonic_ExtCamera's first branch returns the pan to the centre while the
			// previous frame's 3D-ramp bit is set and the stage routines say this ramp
			// recentres it (Main.asm:239-244).
			PlayerStageRoutines routines = stageRoutinesOrNull();
			// A stage whose copy of the routine is a bare rts leaves the focus where it is.
			if (routines == null || routines.runsSpeedPannedFocus(sprite)) {
				focusCamera.updateHorizontalFocusPan(sprite,
						pseudo3dRamp && routines != null && routines.pseudo3dRampCentresFocus(sprite));
			}
		}

		if (sprite.isDebugMode()) {
			handleDebugMovement(up, down, left, right, speedUp, slowDown);
			applyScreenYWrapValueAfterControl();
			return;
		}
		timedChargeDuckWritten = false;
		timedChargeSettleUsesFloorProbeD5 = false;
		advanceTimedCharge();

		// A drowned player keeps moving under object_control: S3K's routine $C
		// dispatch and S1/S2's countdown object move it regardless of the lock.
		if (sprite.isObjectControlSuppressesMovement()
				&& !sprite.isHurt()
				&& !sprite.getDead()) {
			// Tails_Control loc_1384A (sonic3k.asm:26250-26254) runs after
			// CPU control for both native player slots and clears only the flight
			// dispatch byte under object_control bit 0. Fuel, radii and the
			// CPU/object animation owner survive. Use the same ability owner as
			// flight gravity, including donated flight and synthetic CPU recovery;
			// manual-flight availability does not own this normal-control tail.
			if (sprite.getSecondaryAbility() == SecondaryAbility.FLY) {
				sprite.setDoubleJumpFlag(0);
			}
			// S3K Knuckles_Control loc_165AE clears double_jump_flag when
			// object_control bit 0 skips movement. Previously we only returned,
			// leaving glide physics active after a grabbing object's release.
			// Keep double_jump_property and radii: this ROM branch does not write them.
			if (sprite.getSecondaryAbility() == SecondaryAbility.GLIDE
					&& sprite.getDoubleJumpFlag() != 0) {
				sprite.setDoubleJumpFlag(0);
				// loc_16614 still honours object_control bit 1. Release only the
				// old ability's raw frames; a pole/cage may now own the mapping.
				sprite.setAbilityMappingFrameControl(false);
				int forced = sprite.getForcedAnimationId();
				int glideId = resolveGlideAnimation(CanonicalAnimation.GLIDE, 0x20);
				int dropId = resolveGlideAnimation(CanonicalAnimation.GLIDE_DROP, 0x21);
				if (forced == glideId || forced == dropId) {
					sprite.setForcedAnimationId(-1);
				}
			}
			// Ctrl_1_Press is generated from the controller's global held-state
			// transition even while object_control bit 0 skips Sonic_Control. Keep
			// the local edge detector synchronized so a press consumed by the
			// controlling object is not manufactured again when normal movement
			// resumes with the button still held (FBZ Obj72 sub_3AA7E).
			jumpPrevious = sprite.isJumpPressed();
			// CPU Ctrl_2_logical press is already published separately on the
			// playable for later-slot object routines. forcedJumpPress is only the
			// one-shot bridge into this movement manager; leaving it set here would
			// replay the same press after the controlling object releases the CPU.
			if (sprite.isCpuControlled()) {
				sprite.setForcedJumpPress(false);
			}
			// Sonic CD ObjSonic_Main's controlled branch still runs the time warp, or in
			// Metallic Madness clears it (scddisasm src/Level/_Objects/Sonic/Main.asm:300-309).
			PlayerStageRoutines controlRoutines = stageRoutinesOrNull();
			if (controlRoutines != null) controlRoutines.whileObjectControlled(sprite);
			applyScreenYWrapValueAfterControl();
			return;
		}

		handleTestKey(testKey);

		// Native move_lock gates grounded direction changes. The separate
		// object_control bit 0 already suppressed the ordinary movement dispatch above.
		boolean moveLocked = sprite.getMoveLockTimer() > 0;

		// Clear stale forced animation when move lock expires (e.g., glide landing crouch)
		if (!moveLocked && sprite.getForcedAnimationId() >= 0
				&& sprite.getDoubleJumpFlag() == 0 && !sprite.getAir()) {
			sprite.setForcedAnimationId(-1);
		}

		// Sonic_Control loc_10BF0 (sonic3k.asm:22003-22021) still dispatches normal
		// movement when Ctrl_1_locked skips the hardware-to-logical copy. A native
		// copy-only lock uses that retained word until the script publishes a mask.
		// CPU-authored and explicit scripted words already arrive through the caller.
		boolean controlLocked = controlLockBlocksScriptedMovement(sprite);
		boolean retainedLogicalInput = controlLocked
				&& PlayableSpriteInternalAccess.retainsLockedControllerInput(sprite);
		if (retainedLogicalInput) {
			int held = sprite.getLogicalInputState();
			up = (held & AbstractPlayableSprite.INPUT_UP) != 0;
			down = (held & AbstractPlayableSprite.INPUT_DOWN) != 0;
			left = (held & AbstractPlayableSprite.INPUT_LEFT) != 0;
			right = (held & AbstractPlayableSprite.INPUT_RIGHT) != 0;
			jump = (held & AbstractPlayableSprite.INPUT_JUMP) != 0;
		}
		boolean suppressLockedInput = controlLocked && !retainedLogicalInput;

		inputRawLeft = left;
		inputRawRight = right;

		// ROM-accurate control lock behavior:
		// - move_lock only blocks input when GROUNDED (checked in Sonic_Move, not Sonic_ChgJumpDir)
		// - obj_control and hurt block input in ALL states
		//
		// move_lock is the ROM's ONLY grounded-input lock, and among the spring
		// family only the HORIZONTAL spring writes it: S2 loc_18B1C
		// `move.w #$F,move_lock(a1)` (docs/s2disasm/s2.asm:34031), S1
		// `move.w #15,locktime(a1)` (docs/s1disasm/_incObj/41 Springs.asm:144),
		// S3K loc_231BE `move.w #$F,$32(a1)` (docs/skdisasm/sonic3k.asm:47947).
		// The up, down and diagonal launches (S2 loc_189CA :33964-34006,
		// loc_18CC6 :34217-34236; S1 Spring_Up .bounceUp :88-101,
		// Spring_Down .bounceDown :193-200; S3K sub_22F98 :47740-47812) write no
		// lock of any kind, and neither do the S2 springboard Obj40 (:52302) or
		// the CPZ pipe-exit spring Obj7B (:56381). The engine's `springing`
		// timer is a marker those objects set for their own re-contact and carry
		// tests; making it also gate horizontal input invented a 15-frame
		// grounded control lock the ROM has nowhere. Each engine spring that
		// models a real move_lock already calls setMoveLockTimer alongside it,
		// so the horizontal case is unaffected.
		boolean groundedControlLock = !sprite.getAir() && moveLocked;
		if (groundedControlLock || suppressLockedInput || sprite.isHurt()) {
			if (!sprite.isForcedInputActive(AbstractPlayableSprite.INPUT_LEFT)) {
				left = false;
			}
			if (!sprite.isForceInputRight()) {
				right = false;
			}
		}
		// The pad's own Up/Down, for the press edges: the joypad read computes them every
		// frame, whatever the player routine (see storeInputState).
		boolean padUp = up;
		boolean padDown = down;
		// Block up/down when hurt
		if (sprite.isHurt()) {
			up = down = false;
		}
		// Legacy neutral control locks also gate the caller's jump input.
		if (suppressLockedInput && !sprite.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP)) {
			jump = false;
		}

		facingFlipForcesPushClearAfterGroundWall = false;
		deferredSpindashAnimationPushClear = false;

		short originalX = sprite.getX();
		short originalY = sprite.getY();


		var nativeDeath = com.openggf.game.competition.NativePlayerDeathPass.from(sprite);
		if (nativeDeath != null && nativeDeath.runDeathPass(sprite)) {
			sprite.updateSensors(originalX, originalY);
			return;
		}

		if (sprite.getDead()) {
			SidekickCpuController cpu = sprite.getCpuController();
			if (cpu != null && cpu.applyDeferredGenericDeadDespawnIfCrossed()) {
				sprite.updateSensors(originalX, originalY);
				applyScreenYWrapValueAfterControl();
				return;
			}
			boolean restartAtEntry = sprite.isInDeathRestartRoutine();
			if (restartAtEntry) {
				// The restart routine only counts down: no animation (S1 Sonic_ResetLevel, S2 Obj01_Gone,
				// Sonic CD ObjSonic_Restart, routine 8, scddisasm src/Level/_Objects/Sonic/Main.asm:101-106, 2453-2458). The
				// death routine's frame that enters it still animates.
				sprite.getAnimationManager().suppressNextUpdate();
			}
			short oldYSpeed = applyDeathMovement();
			// A death that kept its X speed moves by it until the restart routine, which does not move.
			moveSpriteTestGravity(restartAtEntry && deathKeepsXSpeed() ? 0 : sprite.getXSpeed(), oldYSpeed);
			sprite.updateSensors(originalX, originalY);
			applyScreenYWrapValueAfterControl();
			return;
		}

		wasCrouching = sprite.getCrouching();
		sprite.setCrouching(false);
		sprite.setLookingUp(false);

		if (motionMutators != null) {
			motionMutators.beforeMovement(sprite);
		}
		com.openggf.sprites.playable.PlayableSpriteInternalAccess.movementTick(sprite);
		var homingAttack = homingAttack();
		if (homingAttack != null) {
			homingAttack.beforeMovement(sprite);
		}
		storeInputState(up, down, left, right, jump, padUp, padDown, retainedLogicalInput);

		// ROM-accurate: Track whether effective movement input is active for animation.
		// This is the input state AFTER control lock/move lock filtering, used to determine
		// walk vs idle animation (ROM: Sonic_MoveLeft/MoveRight set walk anim when called).
		sprite.setMovementInputActive(inputLeft || inputRight);

		if (sprite.getSpringing()) {
			jumpPressed = false;
		}
		if (!sprite.getAir() && !inputJump) {
			jumpPressed = false;
		}

		// The control routine dispatches on the status bits the previous frame's
		// objects left (S3K Tails_Control, docs/skdisasm/sonic3k.asm:26210-26229);
		// player code never derives Status_OnObj / Status_InAir from object support.

		// ROM: Knuckles_Glide dispatch — intercepts normal mode when in glide states
		int glideState = sprite.getDoubleJumpFlag();
		if (glideState >= 3 && glideState <= 5
				&& sprite.getSecondaryAbility() == SecondaryAbility.GLIDE && !betaFlightOwns()
				&& allowsGlideMovement()) {
			// Knux_Glide_Freespace / KiS2 GlideControl run the common prelude
			// before sliding, climbing and ledge-handler early returns. Flags !=1
			// take only Move_Glide's camera tail, not its active speed controls.
			// sonic3k.asm:30715-30737; KiS2 s2.asm:38147-38170.
			easeNativeKnucklesGlideCameraBias();
			doLevelBoundary();
			if (isCpuLevelBoundaryKillActive()) return;
			moveSpriteTestGravity(sprite.getXSpeed(), sprite.getYSpeed());
			updateKnucklesGlide();
			// Direction is managed by glide code, not updateFacingDirection
			sprite.updateSensors(originalX, originalY);
			applyScreenYWrapValueAfterControl();
			return;
		}

		// Mode dispatch (ROM: Obj01_MdNormal_Checks)
		boolean hurtAtDispatch = sprite.isHurt();
		if (sprite.isHurt() && !sprite.getAir()) {
			// Obj01_Hurt_Normal performs ObjectMove before Sonic_HurtStop
			// clears routine 4 and zeroes velocities, even when an object
			// solid cleared Status_InAir on the prior frame (S2: s2.asm:
			// 37820-37834, 37848-37861). Do that final recoil move here,
			// then complete the hurt-stop recovery without entering normal
			// ground control this frame.
			doObjectMoveAndFall();
			if (PlayerFluidContextAccess.movementUnderwater(sprite)) {
				var modifiers = sprite.getPhysicsModifiers();
				short reduction = modifiers != null
						? modifiers.waterHurtGravityReduction()
						: 0x20;
				sprite.setYSpeed((short) (sprite.getYSpeed() - reduction));
			}
			com.openggf.sprites.playable.PlayableHurtRecovery.completeGroundedLanding(sprite);
			// Tails loc_15700 (sonic3k.asm:29247-29251) still checks the
			// bounds after sub_15716 clears the hurt routine and recoil.
			doLevelBoundary(hurtAtDispatch);
		} else if (sprite.getAir()) {
			modeAirborne();
		} else if (sprite.getRolling()) {
			modeRoll();
		} else {
			modeNormal();
		}
		// Sonic CD ObjSonic_Main: jsr ObjSonic_SpecialCol straight after the mode
		// routine, only on the normal-control path (Main.asm:319-324); the hurt
		// routine never reaches it, also on the frame its landing returns to routine 2
		// (PlayerHurt, src/objects/player.asm:2206-2238, calls PlayerCheckBlock once).
		if (!hurtAtDispatch && !sprite.isHurt()) {
			PlayerStageRoutines routines = stageRoutinesOrNull();
			if (routines != null) routines.afterMovementMode(sprite);
		}

		// ROM facing changes happen inside the movement branches themselves:
		// doChgJumpDir() for air, Sonic_Move/Tails_Move for normal ground,
		// and Sonic_RollLeft/Right for rolling. A generic post-pass flips
		// low-speed turn states too early and breaks Tails follow parity.
		applyScreenYWrapValueAfterControl();
		sprite.updateSensors(originalX, originalY);
	}

	private void applyScreenYWrapValueAfterControl() {
		if (sprite.getDead() && !sprite.isCpuControlled()) {
			// Main death dispatch uses raw ObjectFall (S1), ObjectMoveAndFall
			// (S2) or MoveSprite_TestGravity (S3K loc_123AA), not the normal
			// control mask. Wrapping a corpse below Camera_Y+$100 can prevent
			// its native restart-row crossing forever. CPU dead dispatch retains
			// its separately owned policy below. These are shipped FixBugs=0 paths.
			return;
		}
		SidekickCpuController cpu = sprite.getCpuController();
		if (sprite.isCpuControlled() && cpu != null && cpu.deadFallBypassesScreenYWrapValue()) {
			// S2 Obj02_Dead and the S3K Tails dead path run dead-fall movement directly,
			// without the normal Screen_Y_wrap_value mask used by control/hurt paths.
			return;
		}
		Camera camera = camera();
		if (camera != null) {
			camera.applyScreenYWrapValue(sprite);
		}
	}

	// ========================================
	// MODE METHODS
	// ========================================

	/**
	 * ROM S2 Obj01_MdNormal_Checks (s2.asm:36444-36468). Once the standing WAIT
	 * animation reaches the impatient foot-tap stage (anim_frame >= $1E), the
	 * entire grounded update (spindash/jump/move/roll/level bound/ObjectMove/
	 * AnglePos) is skipped every frame. A held direction or jump button first
	 * switches the animation to Blink -- or GetUp past the lying-down stage
	 * (anim_frame >= $AC) -- and control only resumes after that animation's
	 * $FD command switches back to walk. A fresh A/B/C press bypasses the whole
	 * check, so jumping out of deep wait responds instantly. Status_OnObj does
	 * not bypass these checks in the ROM; ordinary ridden solids therefore do
	 * not own or suppress the player's deep-wait transition. The gate is
	 * data-driven: only profiles that define a blink anim (S2 Sonic) engage it;
	 * S1 and S3K have no equivalent in their disassemblies.
	 */
	private boolean doWaitBlinkInterruptCheck() {
		if (!(sprite.getAnimationProfile()
				instanceof com.openggf.sprites.animation.ScriptedVelocityAnimationProfile velocityProfile)) {
			return false;
		}
		int blinkId = velocityProfile.getBlinkAnimId();
		if (blinkId < 0) {
			return false;
		}
		// ROM: move.b (Ctrl_1_Press_Logical).w,d0 / andi #ABC / bne Obj01_MdNormal
		if (inputJumpPress) {
			return false;
		}
		int anim = sprite.getAnimationId();
		int getUpId = velocityProfile.getGetUpAnimId();
		if (anim == blinkId || (getUpId >= 0 && anim == getUpId)) {
			return true; // cmpi Blink/GetUp -> Obj01_MdNormal_Skip
		}
		if (anim != velocityProfile.getIdleAnimId()) {
			return false;
		}
		if (sprite.getAnimationFrameIndex() < 0x1E) {
			return false; // cmpi.b #$1E,anim_frame / blo Obj01_MdNormal
		}
		// ROM: move.b (Ctrl_1_Held_Logical).w,d0 / andi #UDLR|ABC / beq Skip.
		// The riding-object stale-horizontal shim only delays Sonic_Move's
		// consumption of a fresh direction edge; it does not mutate the logical
		// control word already read here by Obj01_MdNormal_Checks. Use the
		// pre-shim horizontal sample so an ObjD5 rider can enter Blink immediately
		// while acceleration remains delayed until the object-order phase catches
		// up (S2 CNZ2: Blink at f6801, inertia begins at f6804).
		if (!(inputUp || inputDown || inputRawLeft || inputRawRight || inputJump)) {
			return true; // deep wait with nothing held still skips the frame
		}
		int next = (getUpId >= 0 && sprite.getAnimationFrameIndex() >= 0xAC) ? getUpId : blinkId;
		sprite.setAnimationId(next);
		return true;
	}


	/** Obj01_MdNormal: Ground walking state */
	private void modeNormal() {
		if (doWaitBlinkInterruptCheck()) return;
		// Sonic CD ObjSonic_MdGround opens with ObjSonic_ChkBoredom and the give-up test
		// (Main.asm:675-692): a giving-up player stands, then only bounds and falls.
		PlayerStageRoutines groundRoutines = stageRoutinesOrNull();
		PlayerStageRoutines.GroundMode groundMode = groundRoutines == null
				? PlayerStageRoutines.GroundMode.NORMAL : groundRoutines.stageGroundMode(sprite);
		if (groundMode != PlayerStageRoutines.GroundMode.NORMAL) {
			// No ground move runs, so nothing rewrites the animation byte the stage routine set.
			sprite.getAnimationManager().suppressGroundMovementAnimationForFrame();
			if (groundMode == PlayerStageRoutines.GroundMode.FALLING) {
				doLevelBoundary();      // ObjSonic_LevelBound
				doObjectMoveAndFall();  // ObjMoveGrv
			}
			return;
		}
		openStageMovementMode(); // ObjSonic_MdGround .NotGivingUp (Main.asm:694-695)
		short originalX = sprite.getX();
		short originalY = sprite.getY();
		// Sonic_Move/Tails_Move test move_lock before the ground-input and
		// balance/lookup tail. SlopeRepel decrements the live timer later in
		// this dispatch, so retain the entry decision for updateCrouchState.
		boolean moveLockActiveAtDispatch = sprite.getMoveLockTimer() > 0;

		if (doCheckSpindash()) {
			// SonicKnux_Spindash loc_11C24 / loc_11D6C and Tails_Spindash
			// keep the background floor/wall tail on start, charge and release,
			// even though they pop the ordinary movement return address.
			if (applyFatalBackgroundFloorOverlap()) return;
			collisionSystem().resolvePostMovementBackgroundWallClamp(
					FrameCollisionPlan.terrainOnly(), sprite);
			return;
		}
		if (inputJumpPress && doJump()) {
			// ROM: Sonic_Jump uses addq.l #4,sp to pop the return address,
			// skipping the rest of Obj01_MdNormal (SlopeResist, Move,
			// SpeedToPos, AnglePos, SlopeRepel). Air physics and position
			// update begin on the next frame when modeAirborne() runs.
			return;
		}

		doSlopeResist();
		// ROM MoveLeft/MoveRight observes inertia after Sonic_SlopeResist. A
		// slope can therefore carry inertia across zero on the same frame that
		// input flips Status_Facing and writes prev_anim=Run (S1
		// _incObj/01 Sonic.asm:283-291,634-659,704-723). Keep the restart test
		// at that same state boundary; checking before slope resistance misses
		// the facing flip even though doGroundMove subsequently applies it.
		updatePushingOnDirectionChange(inputLeft, inputRight);
		boolean directionalPoseAdmitted = doGroundMove();
		preRollGroundSpeed = sprite.getGSpeed();
		doCheckStartRoll();
		// Move and the later Roll check own anim before SpeedToPos/AnglePos.
		// Finish their pose decision against the ground dispatch's angle/support,
		// then publish the native byte into the existing player rewind owner.
		// Tails_Stand_Path (sonic3k.asm:27558-27567) has this same ordering.
		updateCrouchState(moveLockActiveAtDispatch);
		// The standing Move tail writes Wait/Balance/Look/Duck only after its
		// flat-angle and zero-inertia gates. Tails at rest on a steep wall
		// reaches ResetScr without writing anim, then SlopeRepel can detach it
		// and arm move_lock (Obj02_NotRight s2.asm:39685-39694;
		// Tails_SlopeRepel s2.asm:40683-40706). Do not synthesize Wait there.
		// A later low-speed Roll Duck write is independent of that angle gate.
		boolean standingPoseWrite = preFrictionGroundSpeed == 0 && isOnFlatGround();
		boolean publishGroundPose = standingPoseWrite || sprite.getLookingUp() || sprite.getCrouching();
		if (publishGroundPose) {
			sprite.getAnimationManager().publishGroundPoseAnimation(romVisibleLevelFrameCounter());
		}
		doLevelBoundary();
		moveSpriteTestGravity(standingObjectMoveXSpeed(), sprite.getYSpeed());
		collisionSystem().applyDeferredGroundWallVelocityResponse(sprite);
		doAnglePosWithSensorUpdate(originalX, originalY);
		applyMissedDetachSlopeResist();
		doSlopeRepel(directionalPoseAdmitted && !publishGroundPose);
		if (applyFatalBackgroundFloorOverlap()) return;
		collisionSystem().resolvePostMovementBackgroundWallClamp(
				FrameCollisionPlan.terrainOnly(), sprite);
	}

	static boolean controlLockBlocksScriptedMovement(AbstractPlayableSprite sprite) {
		return sprite.isControlLocked()
				&& !sprite.isCpuControlled()
				&& sprite.getForcedInputMask() == 0;
	}

	/** Obj01_MdRoll: Rolling on ground state */
	private void modeRoll() {
		openStageMovementMode(); // ObjSonic_MdRoll (Main.asm:742-744)
		short originalX = sprite.getX();
		short originalY = sprite.getY();

		if (inputJumpPress && !sprite.getPinballMode() && doJump()) {
			// ROM: Sonic_Jump uses addq.l #4,sp to pop the return address,
			// skipping the rest of Obj01_MdRoll (RollRepel, RollSpeed,
			// SpeedToPos, AnglePos, SlopeRepel). Air physics and position
			// update begin on the next frame when modeAirborne() runs.
			return;
		}

		doRollRepel();
		doRollSpeed();
		doLevelBoundary();
		// ObjSonic_MdRoll: tst.b oPlayerCharge / bne .IsCharging skips ObjMove
		// (Main.asm:749-751).
		if (chargeTimer == 0) {
			moveSpriteTestGravity(standingObjectMoveXSpeed(), sprite.getYSpeed());
		}
		collisionSystem().applyDeferredGroundWallVelocityResponse(sprite);
		doAnglePosWithSensorUpdate(originalX, originalY);
		doSlopeRepel();
		if (applyFatalBackgroundFloorOverlap()) return;
		collisionSystem().resolvePostMovementBackgroundWallClamp(
				FrameCollisionPlan.terrainOnly(), sprite);
	}

	private boolean applyFatalBackgroundFloorOverlap() {
		if (!collisionSystem().hasFatalPostMovementBackgroundFloorOverlap(
				FrameCollisionPlan.terrainOnly(), sprite)) {
			return false;
		}
		SidekickCpuController cpuController = sprite.getCpuController();
		if (sprite.isCpuControlled() && cpuController != null) {
			cpuController.despawn(SidekickCpuController.DespawnCause.LEVEL_BOUNDARY);
		} else {
			sprite.applyCrushDeath();
		}
		return true;
	}

	/** Obj01_MdAir/MdJump: Airborne state */
	private void modeAirborne() {


		short originalX = sprite.getX();
		short originalY = sprite.getY();

		SidekickCpuController sidekickCpu = sprite.getCpuController();
		if (sidekickCpu != null && sidekickCpu.isDeferredDespawnDeadFallContinuingThisFrame()) {
			// S2 Obj02_Dead (s2.asm:41131-41137) does not call Tails_LevelBound;
			// it only runs ObjectMoveAndFall before recording/displaying Tails.
			// Running the live airborne boundary path here clamps x_pos to
			// Tails_Min_X_pos+$10 when the falling corpse re-enters from the left.
			doObjectMoveAndFall();
			return;
		}
		applyFallingAirWalkReset();
		// ObjSonic_MdAir/MdJump (Main.asm:722-724, 762-764). Hurt is its own routine.
		if (!sprite.isHurt()) {
			// A stage's own air state (Wacky Workbench's pole and hanging bar, Level/Wacky
			// Workbench/Objects/Sonic/Main.asm:995-999, 1045-1056) replaces the mode's
			// movement; only Player_LevelColInAir follows (Main.asm:1016-1017, 1072-1073).
			PlayerStageRoutines routines = stageRoutinesOrNull();
			if (routines != null && routines.runsStageAirState(sprite)) {
				sprite.updateSensors(originalX, originalY);
				if (!sprite.isObjectControlSuppressesMovement() && !sprite.isSuppressAirCollision()) {
					doLevelCollision(sprite.isForceFloorCheck());
				}
				return;
			}
			openStageMovementMode();
		}

		// Beta-flight mutator: its flag values are not glide states. The hurt routine
		// keeps the ordinary shared path below, as the CES object's separate routine does.
		boolean betaFlight = betaFlightOwns();
		if (betaFlight && !sprite.isHurt()) {
			modeBetaFlight(originalX, originalY);
			return;
		}

		// Knuckles glide states 1-2 use custom physics
		int glideState = sprite.getDoubleJumpFlag();
		boolean inGlide = (glideState == 1 || glideState == 2)
				&& sprite.getSecondaryAbility() == SecondaryAbility.GLIDE && !betaFlight
				&& allowsGlideMovement();

		if (inGlide && glideState == 1) {
			// Active glide — custom physics replace normal airborne.
			// ROM Knux_Glide_Freespace (sonic3k.asm:30715-30719): Move_Glide
			// (velocity), Player_LevelBound, MoveSprite2, then Knuckles_Glide
			// (collision + jump-release check).
			updateKnucklesGlide();  // Knuckles_Move_Glide (velocity only, flag stays 1)
			easeNativeKnucklesGlideCameraBias();
			doLevelBoundary();
			if (isCpuLevelBoundaryKillActive()) {
				return;
			}
			moveSpriteTestGravity(sprite.getXSpeed(), sprite.getYSpeed());  // MoveSprite2
			// ROM: Knux_DoLevelCollision_CheckRet — custom collision for glide.
			// May transition to sliding (flag 3) / wall-climb (flag 4).
			doGlideCollision();
			// ROM Knuckles_Glide (sonic3k.asm:30748-30769): only if the collision
			// did NOT transition out of active glide, a released jump button
			// enters fall-from-glide. HitFloor/HitWall take precedence and branch
			// away before this button check.
			if (sprite.getDoubleJumpFlag() == 1 && !inputJump) {
				enterFallFromGlide();
			}
			return;
		}

		// Knuckles_Fall_From_Glide (double_jump_flag == 2). ROM dispatches this
		// via Knux_Glide_Freespace (sonic3k.asm:30715-30722): Knuckles_Move_Glide
		// skips speed control for flag != 1 but keeps its camera tail; then
		// MoveSprite_TestGravity2 moves the CURRENT velocity without gravity
		// BEFORE Knuckles_Fall_From_Glide. Knuckles_Fall_From_Glide
		// (sonic3k.asm:30935-30983) then runs Knux_ChgJumpDir (air control),
		// applies +$38 gravity, and lands via collision. This move-then-control
		// ordering differs from Obj01_MdAir (which runs ChgJumpDir BEFORE the
		// move): using the post-ChgJumpDir velocity for the move biased the fall
		// by one +0x30 air-accel step per frame (~2.5px by the landing on the AIZ
		// giant-ride-vine approach). The hurt variant keeps the shared airborne
		// path below (its own recoil ordering).
		if (inGlide && glideState == 2 && !sprite.isHurt()) {
			easeNativeKnucklesGlideCameraBias();
			doLevelBoundary();                    // Player_LevelBound
			if (isCpuLevelBoundaryKillActive()) {
				return;
			}
			// MoveSprite2 (no gravity): move by the pre-control velocity first.
			moveSpriteTestGravity(sprite.getXSpeed(), sprite.getYSpeed());
			doChgJumpDir(true);                   // Knux_ChgJumpDir owns a second camera tail
			applyGravity();                       // addi.w #$38,y_vel(a0)
			applyUnderwaterAirGravityReduction(); // btst Status_Underwater; subi #$28
			sprite.updateSensors(originalX, originalY);
			boolean wasAirBeforeFallCollision = sprite.getAir();
			// Knuckles_Fall_From_Glide adds current_y_radius-default_y_radius
			// before Knux_TouchFloor restores the radii. Our collision callback
			// performs that restoration, so retain the pre-collision word here.
			int fallRadiusDelta = sprite.getYRadius() - sprite.getStandYRadius();
			PlayerStageRoutines routines = stageRoutinesOrNull();
			boolean usesGlideProbes = routines != null && routines.fallFromGlideUsesGlideProbes();
			boolean landed;
			if (usesGlideProbes) {
				// The glide probes return temporary contact flags and leave
				// inertia intact on wall contact. React only to their floor flag.
				landed = (collectGlideCollision() & GLIDE_COLLISION_LAND) != 0;
			} else {
				doLevelCollision(sprite.isForceFloorCheck());
				landed = wasAirBeforeFallCollision && !sprite.getAir();
			}
			if (landed) {
				NativePositionOps.addYPosPreserveSubpixel(sprite,
						ReverseGravity.mirrorYDelta(isReverseGravityActive(), fallRadiusDelta));
				// Knuckles_Fall_From_Glide landing (sonic3k.asm:30953-30980):
				// zero ground_vel/x_vel/y_vel, play GlideLand, and on a flat
				// surface apply the 15-frame move_lock + crouch pose.
				sprite.setGSpeed((short) 0);
				sprite.setXSpeed((short) 0);
				sprite.setYSpeed((short) 0);
				// Knuckles_Fall_From_Glide plays GlideLand before Knux_TouchFloor
				// (sonic3k.asm:30960-30979). KiS2 shares the probes and omits the sound.
				if (routines == null || routines.playsGlideFallLandingSound()) {
					com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.GLIDE_LAND, audioManager);
				}
				if (usesGlideProbes) resetFallingGlideFloorState();
				int hexAngle = sprite.getAngle() & 0xFF;
				int adjusted = (hexAngle + 0x20) & 0xC0;
				if (adjusted == 0) {
					sprite.setMoveLockTimer(0x0F);   // ROM: move.w #$F,move_lock(a0)
					sprite.setForcedAnimationId(-1);
					sprite.setAnimationId(resolveGlideAnimation(CanonicalAnimation.GLIDE_SLIDE, 0x23)); // ROM: one-shot move.b #$23,anim(a0)
				}
			}
			return;
		}

		// ROM hurt routine (routine 4) has a DIFFERENT call order than
		// the normal airborne (Obj01_MdAir / Tails_Stand_Freespace) path:
		//   - Normal airborne: BOUNDARY check → MoveSprite → DoLevelCollision.
		//   - Hurt airborne:   MoveSprite → DoLevelCollision (HurtStop) → BOUNDARY.
		//
		// ROM cites:
		//   S3K Sonic loc_122D8 hurt routine (sonic3k.asm:24489-24507):
		//     jsr (MoveSprite_TestGravity2).l → addi.w #$30,y_vel → underwater
		//     subi.w #$20,y_vel → sub_12318 (HurtStop) → Player_LevelBound.
		//   S3K Tails loc_156D6 hurt routine (sonic3k.asm:29234-29249):
		//     jsr (MoveSprite_TestGravity2).l → addi.w #$30,y_vel → underwater
		//     subi.w #$20,y_vel → sub_15716 → Tails_Check_Screen_Boundaries.
		//   S2 Obj01_Hurt_Normal (s2.asm:38167-38181): jsr (ObjectMove).l →
		//     addi.w #$30,y_vel → underwater subi.w #$20,y_vel →
		//     Sonic_HurtStop → Sonic_LevelBound.
		//   S1 Sonic_Hurt (s1disasm/_incObj/01 Sonic.asm:1791-1804): jsr
		//     (SpeedToPos).l → addi.w #$30,obVelY → underwater subi.w #$20 →
		//     Sonic_HurtStop → Sonic_LevelBound.
		//
		// All three games agree on MOVE-then-BOUNDARY for hurt; the engine's
		// pre-existing BOUNDARY-then-MOVE order matched the normal airborne
		// path but produced an off-by-one frame on the right-edge clamp when
		// hurt knockback drives the sidekick into Camera_max_X_pos+$128
		// (AIZ Mini-boss F7552: ROM x=0x1208 vs engine x=0x1207).
		boolean hurt = sprite.isHurt();
		if (!hurt) {
			// Tails_Stand_Freespace (sonic3k.asm:27593-27595) tests double_jump_flag
			// first and branches to Tails_FlyingSwimming, which never calls
			// Tails_JumpHeight, so established flight keeps its upward impulse.
			if (!isTailsFlightActive()) {
				doJumpHeight();
			}
			updateTailsFlight();
			if (!tailsFlightVerticalUpdatedThisFrame
					&& sidekickCpu != null
					&& sidekickCpu.usesFlyingCarryMovement()) {
				// Tails_FlyingSwimming calls Tails_Move_FlySwim before
				// Tails_InputAcceleration_Freespace. An apex step from
				// y_vel=-$08 to zero must precede its negative-y drag test.
				sidekickCpu.applyFlyingCarryVerticalVelocity();
				tailsFlightVerticalUpdatedThisFrame = true;
			}
			var homingAttack = homingAttack();
			if (homingAttack == null || !homingAttack.steer(sprite)) {
				doChgJumpDir();
			}
			doLevelBoundary();
		}
		if (!hurt && isCpuLevelBoundaryKillActive()) {
			// ROM Tails_Check_Screen_Boundaries reaches Kill_Character via
			// `jmp` (sonic3k.asm:28482-28483 loc_14F56). Kill_Character ends
			// with `rts` (sonic3k.asm:21194-21195), which unwinds to the
			// caller of Tails_Check_Screen_Boundaries — for the airborne
			// path that's `Tails_Stand_Freespace` (sonic3k.asm:27593), where
			// control resumes at `jsr (MoveSprite_TestGravity).l`
			// (sonic3k.asm:27599). MoveSprite_TestGravity falls through to
			// MoveSprite (sonic3k.asm:36072-36082) which applies gravity and
			// shifts y_pos by the freshly-written Kill_Character `y_vel = -$700`
			// (sonic3k.asm:21185). Tails_DoLevelCollision (sonic3k.asm:28911)
			// then runs and is the post-kill landing pass that produces the
			// trace's end-of-frame `(y, vels=0)` sample.
			//
			// AIZ F4679 (cp aiz1_intro_refresh_begin) trace: pre-kill
			// `(0x2D40, 0x0402, vels=(0x00F7, 0x0198))`, post-kill ROM
			// `(0x2D95, 0x040F, vels=0)`. Skipping doObjectMoveAndFall() and
			// going straight to collision left Tails 32 px below ROM because
			// the missing MoveSprite step prevents the y_vel=-$700 from
			// shifting Tails up before the collision sensors snap him to
			// ground.
			//
			// S2 deferred-despawn divergence: ROM Obj02_Dead
			// (s2.asm:40736-40742) runs ObjectMoveAndFall but NOT
			// Tails_DoLevelCollision on deferred-fall continuation frames
			// (kill frame N+1..N+threshold). The kill FRAME itself runs
			// through ROM Obj02_MdAir (s2.asm:39606-39621) which DOES end
			// in Tails_DoLevelCollision, so the collision pass remains
			// active there. SidekickCpuController flags continuation frames
			// via isDeferredDespawnDeadFallContinuingThisFrame(): when set,
			// the engine mirrors ROM by running only ObjectMoveAndFall.
			// MCZ trace F443 confirms: without this gate, the engine landed
			// dead Tails on the CollapsingPlatform below (y_speed snapped to
			// 0, position frozen), but ROM kept Tails falling through it.
			doObjectMoveAndFall();
			SidekickCpuController kc = sidekickCpu;
			boolean deferredContinuation =
					kc != null && kc.isDeferredDespawnDeadFallContinuingThisFrame();
			if (!deferredContinuation) {
				// Boundary-kill frame N still resumes inside Obj02_MdAir after
				// KillCharacter; S2 then applies the normal underwater gravity
				// reduction before Tails_DoLevelCollision (s2.asm:39616-39627).
				// Frame N+1 and later run Obj02_Dead, which only calls
				// ObjectMoveAndFall (s2.asm:41131-41137).
				applyUnderwaterAirGravityReduction();
				sprite.updateSensors(originalX, originalY);
				doLevelCollision(sprite.isForceFloorCheck());
			}
			return;
		}

		doObjectMoveAndFall();

		applyUnderwaterAirGravityReduction();

		// Sonic CD ObjSonic_Hurt (scddisasm src/Level/_Objects/Sonic/Main.asm:2351-2361) calls
		// the zone's special collision after the gravity, before its landing check.
		if (sprite.isHurt()) {
			PlayerStageRoutines hurtRoutines = stageRoutinesOrNull();
			if (hurtRoutines != null) hurtRoutines.afterHurtGravity(sprite);
		}

		// ROM: Sonic_JumpAngle runs in Obj01_MdAir / MdJump but NOT in
		// Obj01_Hurt (S1: 01 Sonic.asm:1410, S2: s2.asm:38164).
		// The hurt routine uses a separate code path that skips angle
		// return-to-zero, so the ground angle is preserved through recoil.
		if (!sprite.isHurt()) {
			// Sonic CD ObjSonic_JumpAngle returns at once on a 3D ramp (Main.asm:2013-2015).
			if (!pseudo3dRamp) sprite.returnAngleToZero();
			advanceAirborneFlipAngle();
		}
		sprite.updateSensors(originalX, originalY);
		boolean wasAirBeforeCollision = sprite.getAir();
		// Hurt routine 4 owns its terrain pass even if a positive object_control
		// bit remains set until a later object slot releases it. The normal
		// control routine alone is suppressed by that byte.
		// ROM Sonic_HurtStop runs its OWN bottom-boundary kill test before it
		// hands off to Sonic_Floor/DoLevelCollision, and returns without any
		// terrain pass when it fires (S1 01 Sonic.asm:1930-1941; S2
		// s2.asm:38200-38215; S3K sub_12318 sonic3k.asm:24517-24531). This is a
		// separate row from Sonic_LevelBound's kill plane below, which the hurt
		// routine reaches afterwards.
		if (hurt && applyHurtStopBottomKill()) {
			return;
		}
		if ((!sprite.isObjectControlSuppressesMovement() || hurt)
				&& !sprite.isSuppressAirCollision()) {
			doLevelCollision(sprite.isForceFloorCheck());
		}

		// Hurt airborne path runs the boundary check AFTER MoveSprite +
		// HurtStop (DoLevelCollision) — see ROM cites at the top of this
		// branch (Obj01_Hurt / loc_122D8 / loc_156D6 / Sonic_Hurt).
		// Predicted-x for the boundary clamp must include the post-move
		// position; doing the clamp pre-move loses one frame of lateral
		// motion against Camera_max_X_pos+$128, which manifested as a
		// 1-pixel right-edge gap during AIZ Mini-boss hurt knockback
		// (F7552: ROM x=0x1208 vs engine x=0x1207).
		if (hurt) {
			doLevelBoundary();
			if (isCpuLevelBoundaryKillActive()) {
				return;
			}
		}

		// ROM: Knuckles_Fall_From_Glide landing (sonic3k.asm:30953-30980).
		// When landing from fall-from-glide state (2), zero velocities,
		// play landing SFX, set move_lock, and show crouching pose.
		if (inGlide && glideState == 2 && wasAirBeforeCollision && !sprite.getAir()) {
			sprite.setGSpeed((short) 0);
			sprite.setXSpeed((short) 0);
			sprite.setYSpeed((short) 0);
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.GLIDE_LAND, audioManager);
			int hexAngle = sprite.getAngle() & 0xFF;
			int adjusted = (hexAngle + 0x20) & 0xC0;
			if (adjusted == 0) {
				// Flat surface: crouch with move_lock
				sprite.setMoveLockTimer(0x0F);
				sprite.setForcedAnimationId(-1);
				sprite.setAnimationId(resolveGlideAnimation(CanonicalAnimation.GLIDE_SLIDE, 0x23)); // one-shot fall-from-glide landing pose
			}
		}
	}

	/**
	 * Beta-flight mutator frame: the Sonic 3 CES 12/22/93 Knuckles object's flight branch of its
	 * airborne mode (cartridge $17044-$1705E): flight vertical ($17060), ground_vel steering
	 * ($170D8) with the camera-bias tail, Player_LevelBound, MoveSprite2 (no gravity),
	 * Player_JumpAngle, then Sonic's air level collision. The underwater -$28 step of the ordinary
	 * air path is not on this branch. Landing clears double_jump_flag through the shared touch-floor
	 * owner, which ends the flight.
	 */
	private void modeBetaFlight(short originalX, short originalY) {
		var betaFlight = com.openggf.sprites.playable.PlayableSpriteInternalAccess.betaFlight(sprite);
		betaFlight.stepVertical(sprite, inputJumpPress, PlayerFluidContextAccess.movementUnderwater(sprite),
				betaFlight.carryFlagSet(), camera());
		betaFlight.steer(sprite, inputLeft, inputRight);
		easeNativeKnucklesGlideCameraBias();     // $17124-$1712E, Sonic_Jump_ResetScr's literal tail
		doLevelBoundary();
		if (isCpuLevelBoundaryKillActive()) {
			return;
		}
		moveSpriteTestGravity(sprite.getXSpeed(), sprite.getYSpeed());
		if (!pseudo3dRamp) sprite.returnAngleToZero();
		advanceAirborneFlipAngle();
		sprite.updateSensors(originalX, originalY);
		if (!sprite.isObjectControlSuppressesMovement() && !sprite.isSuppressAirCollision()) {
			doLevelCollision(sprite.isForceFloorCheck());
		}
	}

	/**
	 * ROM Player_JumpFlip: advances the object-published flip angle only in the
	 * normal airborne player routine, after JumpAngle and before level collision.
	 * Grounded spiral objects write the angle after the player's slot and must not
	 * have it advanced by the later animation pass.
	 */
	private void advanceAirborneFlipAngle() {
		// Player_JumpLeftFlip (sonic3k.asm:24049-24058) advances the angle
		// for negative flip_type, even when inertia is leftward.
		boolean forward = sprite.isFlipTurned() || (sprite.getFlipType() & 0x80) != 0;
		advanceAirborneFlipAngle(sprite, forward);
	}

	static void advanceAirborneFlipAngle(AbstractPlayableSprite sprite, boolean forwardWhileMovingLeft) {
		int flipAngle = sprite.getFlipAngle();
		int flipSpeed = sprite.getFlipSpeed();
		if (flipAngle == 0 || flipSpeed == 0) {
			return;
		}

		// Native JumpFlip tests inertia (ground_vel) directly. x_vel is not a
		// fallback when inertia is zero.
		boolean movingLeft = sprite.getGSpeed() < 0;
		int flipsRemaining = sprite.getFlipsRemaining();
		if (!movingLeft || forwardWhileMovingLeft) {
			int newAngle = flipAngle + flipSpeed;
			if (newAngle > 0xFF) {
				flipsRemaining--;
				if (flipsRemaining < 0) {
					flipsRemaining = 0;
					newAngle = 0;
				} else {
					newAngle &= 0xFF;
				}
			}
			sprite.setFlipAngle(newAngle);
			sprite.setFlipsRemaining(flipsRemaining);
			return;
		}

		int newAngle = flipAngle - flipSpeed;
		if (newAngle < 0) {
			flipsRemaining--;
			if (flipsRemaining < 0) {
				flipsRemaining = 0;
				newAngle = 0;
			} else {
				newAngle = (newAngle + 0x100) & 0xFF;
			}
		}
		sprite.setFlipAngle(newAngle);
		sprite.setFlipsRemaining(flipsRemaining);
	}

	// ========================================
	// SPINDASH
	// ========================================

	/** Sonic_CheckSpindash: Check for spindash initiation (s2.asm:37555) */
	private boolean doCheckSpindash() {
		if (com.openggf.level.AuthoredRules.disabled(sprite,com.openggf.game.modzone.ModLevelSettings.Rule.SPIN_DASH)) return false;
		// Feature gate: skip entirely if spindash is disabled (e.g., Sonic 1)
		PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull();
		if (capabilityRules != null && !capabilityRules.spindashEnabled()) {
			return false;
		}

		if (sprite.getSpindash()) {
			if (CutsceneControl.active(sprite)) {
				// The leader was captured first. Finish the follower's existing
				// pose without allowing another rev or a launch.
				SpinDashState.cancelCharge(sprite);
				sprite.getAnimationManager().suppressGroundMovementAnimationForFrame();
				doLevelBoundaryAndAnglePos();
				return true;
			}
			return doUpdateSpindash();
		}
		if (inputJumpPress && CutsceneControl.active(sprite)) return false;

		int duckAnimId = getDuckAnimId();
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		// S3K SonicKnux_Roll/Tails_Roll writes Duck after the move_lock-gated
		// Move routine, so the following frame's CheckSpindash sees Duck before
		// Sonic_Jump (sonic3k.asm:22469,23309-23326). The engine deliberately
		// preserves the visible animation byte during move_lock, but its prior-frame
		// crouch state records that ROM-owned write and is the native gate here.
		boolean nativeMovingCrouch = movementRules != null
				&& movementRules.groundPose().movingCrouchThreshold() > 0
				&& wasCrouching
				&& inputDown;
		if (duckAnimId < 0
				|| (sprite.getAnimationId() != duckAnimId && !nativeMovingCrouch)) {
			return false;
		}
		if (!inputJumpPress) {
			return false;
		}

		setSpindashAnimation();
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_CHARGE, audioManager);
		sprite.setSpindash(true);
		// Native fixed-Dust mode writer; ordinary worlds have no capability receiver.
		NativeDustDisplayInternalAccess.chargeStarted(sprite);
		sprite.setSpindashCounter((short) 0);
		doLevelBoundaryAndAnglePos();
		return true;
	}

	/** Sonic_UpdateSpindash: Handle spindash charging/release (s2.asm:37588) */
	private boolean doUpdateSpindash() {
		if (!inputDown) {
			doReleaseSpindash();
			// ROM Obj01_Spindash_ResetScr exits Obj01_MdNormal after LevelBound +
			// AnglePos only. The actual rolling move starts next frame in Obj01_MdRoll.
			return true;
		}

		// Decay counter every frame
		short counter = sprite.getSpindashCounter();
		if (counter != 0) {
			counter = (short) Math.max(0, counter - (counter >> 5));
			sprite.setSpindashCounter(counter);
		}

		// Add charge on jump press
		if (inputJumpPress) {
			setSpindashAnimation();
			// The rising rev pitch belongs to the sound driver, not here, and
			// both drivers already own it. S2 keeps zSpindashExtraFrequencyIndex
			// beside a 3Ch-frame zSpindashPlayingCounter, bumping the index on
			// each request while the previous one is still sounding, capping it
			// at 0Ch, and adding it to the track as a key offset
			// (docs/s2disasm/s2.sounddriver.asm:2152-2175, :2297-2304). S3K
			// carries the same ladder in the effect's own script through
			// smpsSpindashRev/cfSpindashRev, which transposes the track and
			// resets on smpsResetSpindashRev
			// (docs/skdisasm/Sound/SFX/AB - Spin Dash.asm:11-24).
			//
			// The engine additionally scaled playback rate by the player's
			// spindash charge counter, which is a physics value the drivers
			// never see, applied as a rate multiplier rather than a key offset.
			// That was a fabricated quantity stacked on top of a correct ROM
			// ladder, so the request goes out plain.
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_CHARGE, audioManager);
			counter = (short) Math.min(sprite.getSpindashCounter() + 0x200, 0x800);
			sprite.setSpindashCounter(counter);
		}

		easeSpindashCameraBias();
		doLevelBoundaryAndAnglePos();
		return true;
	}

	/**
	 * Every charge frame and the release frame (bra.s loc_11D5E) step Distance_from_top
	 * toward $60 before Player_LevelBound: loc_11D5E (sonic3k.asm:23856-23863), Tails
	 * loc_1537A (:28910-28918), S2 Obj01_Spindash_ResetScr (s2.asm:37687-37695). The start
	 * frame returns through addq.l #4,sp before reaching it, so it keeps the bias.
	 */
	private void easeSpindashCameraBias() {
		Camera camera = playerCameraBiasController();
		if (camera != null) {
			camera.easeYBiasToDefault();
		}
	}

	/** Release charged spindash (s2.asm:37244) */
	private void doReleaseSpindash() {
		releaseIntoRoll((sprite.getSpindashCounter() >> 8) & 0xFF);
		// loc_11D6C (sonic3k.asm:23826-23829) and Obj01_Spindash_ResetScr
		// (s2.asm:37687-37699) probe the floor with the live velocity words.
		// The first grounded roll computes velocity from the newly stored inertia.
		doLevelBoundaryAndAnglePos();
	}

	private void releaseIntoRoll(int revs) {
		short preReleaseCentreY = sprite.getCentreY();
		sprite.applyRollingRadii(false);
		setRollAnimation();
		// loc_11C5E: addq.w #5,y_pos, and subi.w #5*2 under Reverse_gravity_flag
		// (sonic3k.asm:23732-23737; Tails loc_1527C :28788).
		applyRollRadiusShift(preReleaseCentreY, true);
		com.openggf.sprites.playable.PlayerAbilityAudio.forgetCharge(sprite);
		sprite.setSpindash(false);
		// The explicit release write is distinct from a transferred spindash flag.
		NativeDustDisplayInternalAccess.chargeReleased(sprite);

		short[] table = getSpindashSpeedTable();
		int speedIndex = Math.min(revs, table.length - 1);
		short spindashGSpeed = table[speedIndex];

		Camera camera = camera();
		if (camera != null && camera.getFocusedSprite() == sprite) {
			// ROM spindash release writes H_scroll_frame_offset only; it does
			// not call Reset_Player_Position_Array. S2's own ScrollHoriz
			// comments describe the resulting old-position camera jerk
			// (docs/s2disasm/s2.asm:18044-18052), and S3K mirrors the same
			// release path (docs/skdisasm/sonic3k.asm:23755-23770).
			camera.setHorizScrollDelay(32 - ((spindashGSpeed - 0x800) >> 7));
		}

		if (Direction.LEFT.equals(sprite.getDirection())) {
			spindashGSpeed = (short) -spindashGSpeed;
		}
		sprite.setGSpeed(spindashGSpeed);

		short centreX = sprite.getCentreX();
		sprite.setRolling(true);
		// Preserve the centre when the wall-oriented rolling box changes width.
		sprite.setCentreXPreserveSubpixel(centreX);
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_RELEASE, audioManager);
		com.openggf.game.mutators.PlayableAudioEvents.spindashReleased(sprite);
		easeSpindashCameraBias();
	}

	private void releaseDropDash(int previousAbility) {
		if (!dropDash.consumeLanding(sprite, previousAbility)) return;
		// Contact has already resolved the floor. Use a fresh spin dash's speed,
		// pose, camera and sound without another ground probe or movement step.
		releaseIntoRoll(0);
		projectRollVelocity(sprite.getGSpeed());
	}

	// ========================================
	// JUMP
	// ========================================

	/** Sonic_Jump: Handle jump initiation (s2.asm:36996) */
	private boolean doJump() {
		if (motionMutators != null && motionMutators.blocksFreshJump(sprite)) return false;
		if (timedChargeBlocksJump()) return false;
		int hexAngle = sprite.getAngle() & 0xFF;
		// A stage object that launches the jump itself (Sonic CD's PlayerCheckFlipper,
		// scddisasm src/objects/player.asm:1715-1718) replaces the headroom test and the
		// standard velocity below; the rest of the jump is unchanged.
		PlayerStageRoutines launchRoutines = stageRoutinesOrNull();
		boolean objectLaunch = launchRoutines != null && launchRoutines.jumpLaunchedByStandingObject(sprite);

		// Sonic_Jump mirrors the angle it hands to CalcRoomOverHead when
		// Reverse_gravity_flag is set (sonic3k.asm:23325-23335; Tails_Jump :28564-28574,
		// Knux_Jump :32478-32488), so an inverted player's headroom is measured toward the
		// floor it is about to jump at rather than into the ceiling it stands on. Only the
		// headroom angle is mirrored: the launch vector at loc_1182E (:23378-23380) re-reads
		// angle(a0) raw with no flag test.
		GameStateManager jumpState = gameState();
		boolean invertedJump = jumpState != null && jumpState.isReverseGravityActive();
		int headroomAngle = invertedJump ? ReverseGravity.mirrorAngle(hexAngle) : hexAngle;

		if (!objectLaunch && !collisionSystem().hasEnoughHeadroom(sprite, headroomAngle)) {
			return false;
		}

		// ROM jump routines set Status_InAir and clear Status_Push, but leave
		// Status_OnObj and the object's standing bit for the next SolidObject pass
		// to resolve (S1 _incObj/01 Sonic.asm:1148-1150; S2 s2.asm:37056-37058,
		// 40031-40033; S3K sonic3k.asm:23363-23365, 28594-28596). Keeping the
		// riding record here lets S3K SolidObjectFull's offscreen Player_2 gate run
		// before the airborne riding unseat branch (sonic3k.asm:41046-41050).
		boolean wasRolling = sprite.getRolling();

		// Apply jump velocity based on terrain angle.
		// ROM: subi.b #$40,d0 / CalcSine / muls cos*jump>>8 add X / muls sin*jump>>8 add Y
		// Using (angle-0x40) with CalcSine matches the ROM's arithmetic shift rounding
		// for negative products. The previous approach of -cosHex(angle)*jump>>8 rounds
		// differently: -(x>>8) != (-x)>>8 when x%256 != 0 (68000 ASR rounds toward -∞).
		int adjustedAngle = (hexAngle - 0x40) & 0xFF;
		int nativeJump = launchRoutines == null ? sprite.getJump()
				: launchRoutines.jumpImpulse(sprite, sprite.getJump());
		var betaFlight = com.openggf.sprites.playable.PlayableSpriteInternalAccess.betaFlight(sprite);
		if (betaFlight != null) {
			nativeJump = betaFlight.jumpImpulse(sprite, nativeJump, PlayerFluidContextAccess.movementUnderwater(sprite));
		}
		int jumpImpulse = motionMutators == null ? nativeJump : motionMutators.jumpImpulse(sprite, nativeJump);
		int xJumpChange = (TrigLookupTable.cosHex(adjustedAngle) * jumpImpulse) >> 8;
		int yJumpChange = (TrigLookupTable.sinHex(adjustedAngle) * jumpImpulse) >> 8;
		if (!objectLaunch) {
			sprite.setXSpeed((short) (sprite.getXSpeed() + xJumpChange));
			sprite.setYSpeed((short) (sprite.getYSpeed() + yJumpChange));
		}

		sprite.setAir(true);
		sprite.setPushing(false);
		sprite.setJumping(true);
		dropDash.jumped(sprite);
		jumpPressed = true;
		jumpReleasedSinceJump = false;
		sprite.setStickToConvex(false);
		// Sonic CD ObjSonic_CheckJump resets the look double-tap timer and flags on every
		// jump (clr.b lookMode.w, scddisasm src/Level/_Objects/Sonic/Main.asm:1833); a timer
		// armed before the jump must not turn the next Down press into a look-down.
		lookMode = 0;
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.JUMP, audioManager);

		if (!wasRolling) {
			int preRollCentreY = sprite.getCentreY();
			sprite.applyRollingRadii(true);
			sprite.setRolling(true);
			// ROM Sonic_Jump/Tails_Jump adjusts centre y_pos by
			// default_y_radius - roll_y_radius (sonic3k.asm:28601-28617).
			// Use centre coordinates directly so preserved roll-sized dimensions
			// from marker/despawn paths do not double-count the height change.
			// loc_1182E (sonic3k.asm:23378-23386) negates that delta under the flag;
			// Tails loc_1504C (:28608-28616) and Knux loc_1775C (:32525-32533) match.
			int jumpRadiusDelta = sprite.getStandYRadius() - sprite.getRollYRadius();
			sprite.setCentreYPreserveSubpixel((short) (preRollCentreY
					+ ReverseGravity.mirrorYDelta(invertedJump, jumpRadiusDelta)));
		} else {
			short keptXRadius = sprite.getXRadius();
			short keptYRadius = sprite.getYRadius();
			sprite.setRollingJump(true);
			PlayerMovementRules jumpRules = playerMovementRulesOrNull();
			if (jumpRules != null && jumpRules.air().rollJumpKeepsRollRadii()) {
				// Sonic CD ObjSonic_CheckJump branches to .RollJump before the radius writes
				// (scddisasm src/Level/_Objects/Sonic/Main.asm:1837-1838, 1847-1849, 1858-1860).
				sprite.applyCustomRadii(keptXRadius, keptYRadius);
			}
		}

		return true;
	}

	/** Sonic_JumpHeight: Jump release velocity cap (s2.asm:37076) */
	private void doJumpHeight() {
		// ROM gates the variable jump-height cap on the sprite's actual
		// jumping(a0) status byte, NOT on the held jump button:
		//   tst.b jumping(a0) / beq Sonic_UpVelCap
		// (docs/s2disasm/s2.asm:37411-37412 Sonic_JumpHeight;
		//  docs/s2disasm/s2.asm:40428-40429 Tails_JumpHeight;
		//  docs/s1disasm/_incObj/01 Sonic.asm:1197-1198;
		//  docs/skdisasm/sonic3k.asm:23401-23402 -- identical gate in all
		//  three games, so this is a universal correction, no per-game rule).
		// Previously this branched on the `jumpPressed` controller-loop latch.
		// That latch is set whenever a jump button is held (including the
		// A/B/C bits TailsCPU_Normal_FilterAction synthesizes into Ctrl_2
		// every ~64 frames, docs/s2disasm/s2.asm:39342-39370). A sidekick
		// launched upward by a CNZ flipper (Obj86 loc_2B290 sets in_air,
		// clears on_object, routine=2, obj_control=0, but never sets
		// jumping, docs/s2disasm/s2.asm:58366-58407) was therefore wrongly
		// receiving the -0x400 variable-height cap. ROM with jumping==0
		// takes Sonic_UpVelCap/Tails_UpVelCap instead (pinball bypass +
		// -0xFC0 cap, docs/s2disasm/s2.asm:37431-37436 / 40446-40451), so a
		// slower-than-0xFC0 flipper launch only receives gravity.
		if (sprite.isJumping()) {
			short ySpeedCap = PlayerFluidContextAccess.movementUnderwater(sprite) ? (short) 0x200 : (short) 0x400;
			if (sprite.getYSpeed() < -ySpeedCap && !inputJump) {
				// ObjSonic_JumpHeight also clears oPlayerCharge here (Main.asm:1887).
				cancelTimedCharge();
				sprite.setYSpeed((short) -ySpeedCap);
			}
			// Track jump release for shield ability detection
			if (!inputJump) {
				jumpReleasedSinceJump = true;
			}
			// Shield ability: re-press jump after release while airborne (docs/skdisasm/sonic3k.asm:23432).
			PlayerMovementRules movementRules = playerMovementRulesOrNull();
			PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull();
			// Tails_Test_For_Flight (sonic3k.asm:28663-28679) tests each newly
			// pressed ABC bit even when another action button is already held.
			boolean nativeTailsFlight = capabilityRules != null && capabilityRules.tailsFlightEnabled()
					&& sprite.getSecondaryAbility() == SecondaryAbility.FLY;
			// KiS2 Sonic_CheckGoSuper also admits overlapping action presses.
			boolean acceptsOverlappingPress = nativeTailsFlight || (movementRules != null
					&& movementRules.air().airAbilityAcceptsOverlappingJumpPress());
			if ((jumpReleasedSinceJump || acceptsOverlappingPress)
					&& inputJumpPress && isAirAbilityWindowOpen()) {
				// Consume only the selected action. An A hold must not spend a shield or
				// a transformation as well. Other jump buttons keep their native dispatch.
				if (dropDash.holding() || (CrossGameFeatureInternalAccess.specialMoveFor(sprite) == SpecialMove.HOMING_ATTACK
						&& HomingAttack.start(sprite, HomingAttack.Mode.HOMING))) {
					jumpReleasedSinceJump = false;
					inputJumpPress = false;
					return;
				}
				if (com.openggf.sprites.playable.CharacterRuntimeHooks.activateAbility(
						sprite, inputUp, inputDown, inputLeft, inputRight)) {
					jumpReleasedSinceJump = false;
					inputJumpPress = false;
					return;
				}
				// Homing-attack mutator: a live target outranks the native double-jump move;
				// without one the native move runs and the forward air dash is the fallback.
				var homingAttack = homingAttack();
				if (homingAttack != null && homingAttack.tryLaunch(sprite)) {
					jumpReleasedSinceJump = false;
					inputJumpPress = false;
					return;
				}
				if (sprite.getSecondaryAbility() == SecondaryAbility.FLY
						&& tryActivateSuperFromAirAbility()) {
					jumpReleasedSinceJump = false;
					inputJumpPress = false;
					return;
				}
				if (tryActivateTailsFlight()) {
					jumpReleasedSinceJump = false;
					inputJumpPress = false;
					return;
				}
				if (capabilityRules != null && capabilityRules.jumpRepressClearsRollJumpBeforeAbility()
						&& sprite.getSecondaryAbility() == SecondaryAbility.INSTA_SHIELD) {
					// ROM: S3K Sonic_ShieldMoves clears Status_RollJump before
					// testing Super, invincibility, elemental shields, or insta-shield
					// (docs/skdisasm/sonic3k.asm:23436-23448). S1/S2 Sonic_JumpHeight
					// has no equivalent branch (docs/s1disasm/_incObj/01 Sonic.asm:
					// 999-1025; docs/s2disasm/s2.asm:37067-37097).
					sprite.setRollingJump(false);
				}
				if (sprite.getSecondaryAbility() != SecondaryAbility.FLY
						&& tryActivateSuperFromAirAbility()) {
					jumpReleasedSinceJump = false;
					return;
				}
				if (tryShieldAbility()) {
					jumpReleasedSinceJump = false;
					return;
				}
				if (homingAttack != null && homingAttack.tryAirDash(sprite)) {
					jumpReleasedSinceJump = false;
					inputJumpPress = false;
					return;
				}
			}
			if (!sprite.getAir() && !inputJump) {
				jumpPressed = false;
				jumpReleasedSinceJump = false;
			}
		} else {
			applyUpwardVelocityCap();
		}
	}

	// Internal read-only seam for native input planners; the gameplay gate remains the owner.
	boolean isAirAbilityWindowOpen() {
		int threshold = PlayerFluidContextAccess.movementUnderwater(sprite) ? -0x200 : -0x400;
		PlayerStageRoutines routines = stageRoutinesOrNull();
		return sprite.getDoubleJumpFlag() == 0 && sprite.getYSpeed() >= threshold
				&& !CutsceneControl.active(sprite)
				&& (routines == null || routines.allowsMidairAbility(sprite));
	}

	private boolean tryActivateSuperFromAirAbility() {
		return sprite.getSuperStateController() != null
				&& sprite.getSuperStateController().activateFromAirAbility();
	}

	private boolean tryActivateTailsFlight() {
		if (com.openggf.level.AuthoredRules.disabled(sprite,com.openggf.game.modzone.ModLevelSettings.Rule.FLIGHT)) return false;
		PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull();
		if (capabilityRules == null
				|| !(capabilityRules.tailsFlightEnabled()
					|| PlayableArchetype.declares(sprite,
						com.openggf.game.CharacterDefinition.MovementAbility.CROSS_GAME_FLIGHT))
				|| sprite.getSecondaryAbility() != SecondaryAbility.FLY
				|| sprite.getTailsFlightController() == null
				|| sprite.getTailsFlightController().isActive()) {
			return false;
		}
		SidekickCpuController cpu = sprite.getCpuController();
		if (sprite.isCpuControlled() && (cpu == null || !cpu.isUnderManualControl())
				&& !hasScriptedNativeInput()) {
			return false;
		}
		sprite.getTailsFlightController().activate();
		tailsFlightActivatedThisFrame = true;
		return true;
	}

	private void updateTailsFlight() {
		// Tails_Stand_Freespace only branches to Tails_FlyingSwimming on entry, so
		// Tails_Move_FlySwim first runs on the frame after activation.
		if (tailsFlightActivatedThisFrame || !isTailsFlightActive()) {
			return;
		}
		// Native flight consumes flap edges outside JumpHeight's double-jump gate.
		// Offer mod characters that edge first; native Tails' default hook declines it.
		if (inputJumpPress && com.openggf.sprites.playable.CharacterRuntimeHooks.activateAbility(
				sprite, inputUp, inputDown, inputLeft, inputRight)) {
			inputJumpPress = false;
			return;
		}
		boolean carryingMainCharacter = sprite.getTailsCarryController() != null
				&& sprite.getTailsCarryController().isCarryingMainCharacter();
		sprite.getTailsFlightController().updateVertical(
				inputJumpPress, carryingMainCharacter, romVisibleLevelFrameCounter());
		tailsFlightVerticalUpdatedThisFrame = true;
	}

	private boolean isTailsFlightActive() {
		PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull();
		if (capabilityRules == null
				|| !(capabilityRules.tailsFlightEnabled()
					|| PlayableArchetype.declares(sprite,
						com.openggf.game.CharacterDefinition.MovementAbility.CROSS_GAME_FLIGHT))
				|| sprite.getSecondaryAbility() != SecondaryAbility.FLY
				|| sprite.getTailsFlightController() == null
				|| !sprite.getTailsFlightController().isActive()) {
			return false;
		}
		// Tails_Stand_Freespace (sonic3k.asm:27593-27595) dispatches established
		// flight on double_jump_flag alone. The normal CPU supplies its delayed
		// press through loc_13EB8 (sonic3k.asm:26824-26826), which arms ascent
		// in loc_14860 (sonic3k.asm:27657-27674) just like a manual press.
		if (capabilityRules.tailsFlightEnabled()) {
			return true;
		}
		SidekickCpuController cpu = sprite.getCpuController();
		return !sprite.isCpuControlled()
				|| (cpu != null && (cpu.isUnderManualControl()
						|| (cpu.getState() == SidekickCpuController.State.NORMAL
						&& PlayableSpriteInternalAccess.isFlyingAfterIntroRelease(sprite))))
				|| hasScriptedNativeInput();
	}

	private boolean hasScriptedNativeInput() {
		// Native shared-world actors may have follower roster roles without AI.
		// Admission belongs to the exact body in the active frame-scoped input map;
		// ordinary and legacy playables retain their existing controller gates.
		var sprites = sprite.currentSpriteManagerOrNull();
		return com.openggf.sprites.playable.PlayableRuntimeContext.isSharedWorldBound(sprite)
				&& sprites != null && sprites.ownsScriptedInput(sprite);
	}

	private int romVisibleLevelFrameCounter() {
		if (sprite.currentSpriteManagerOrNull() != null) {
			return sprite.currentGameplayFrameCounter();
		}
		LevelManager level = levelManager();
		return level != null ? level.getFrameCounter() : 0;
	}

	/**
	 * Sonic_ShieldMoves: Try to activate the player's shield ability (sonic3k.asm:23432-23514).
	 * @return true if an ability was activated (or suppressed by Super)
	 */
	private boolean tryShieldAbility() {
		PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull();
		if (capabilityRules == null) {
			return false;
		}
		// Tails_JumpHeight never enters Sonic_ShieldMoves. In particular it
		// must not clear Status_RollJump on a CPU-generated A/B/C re-press;
		// doing so exposes Sonic_ChgJumpDir air steering for a frame that the
		// ROM keeps roll-locked (sonic3k.asm:28633-28661 vs 23401-23413).
		if (sprite.getSecondaryAbility() == SecondaryAbility.FLY) {
			return false;
		}

		// ROM: Knuckles glide (Knux_Test_For_Glide, sonic3k.asm:32579-32626) is a
		// SEPARATE routine from Sonic_ShieldMoves. Unlike Sonic_FireShield it has
		// NO invincibility/shield suppression -- sonic3k.asm:23447-23448 (the
		// btst Status_Invincible gate) lives inside the Sonic-only path, so glide
		// activates on any qualifying jump re-press even while Knuckles is
		// star-invincible. Handle it before the Sonic shield/super/invincibility
		// gates below; the Super/emerald transform is handled upstream in
		// tryActivateSuperFromAirAbility (ROM Knux_Test_For_Glide loc_1785E).
		if (sprite.getSecondaryAbility() == SecondaryAbility.GLIDE) {
			if (com.openggf.level.AuthoredRules.disabled(sprite,com.openggf.game.modzone.ModLevelSettings.Rule.GLIDE)) return false;
			var betaFlight = com.openggf.sprites.playable.PlayableSpriteInternalAccess.betaFlight(sprite);
			if (betaFlight != null && betaFlight.enabledFor(sprite)) {
				// Beta-flight mutator replaces the glide entry (CES $1794C-$179D4).
				betaFlight.enter(sprite);
			} else {
				activateGlide();
			}
			return true;
		}
		boolean hasElemental = capabilityRules.elementalShieldsEnabled();
		boolean hasInsta = capabilityRules.instaShieldEnabled();
		if (!hasElemental && !hasInsta) {
			return false;
		}

		// ROM Sonic_ShieldMoves clears Status_RollJump before the shield,
		// super, and invincibility branches (sonic3k.asm:23437). That lets
		// the following Sonic_ChgJumpDir call apply same-frame air steering
		// after Bubble Shield sets x_vel to zero (AIZ trace F9661).
		sprite.setRollingJump(false);

		ShieldType shield = com.openggf.sprites.playable.CrossingMoves.shieldMove(sprite);
		// ROM (sonic3k.asm:23439-23443): Super Sonic suppresses all abilities.
		// With all Super Emeralds this path becomes Sonic_HyperDash instead.
		if (sprite.isSuperSonic()) {
			if (isHyperSonic()) {
				hyperDash();
			}
			sprite.setDoubleJumpFlag(1);
			return true;
		}

		// ROM (sonic3k.asm:23447-23448): Invincibility suppresses all abilities
		if (sprite.getInvincibleFrames() > 0) {
			return false;
		}

		// ROM: Sonic_ShieldMoves is only reached by Sonic (character_id == 0).
		// Tails uses Tails_JumpHeight → flight. Knuckles uses Knux_JumpHeight → glide.
		// Neither Tails nor Knuckles ever reaches the shield ability code.
		if (sprite.getSecondaryAbility() == SecondaryAbility.INSTA_SHIELD) {
			// Sonic: elemental shield abilities OR insta-shield
			if (hasElemental && shield != null) {
			if (com.openggf.level.AuthoredRules.disabled(sprite,com.openggf.game.modzone.ModLevelSettings.Rule.SHIELD_MOVES)) return false;
				switch (shield) {
					case FIRE -> fireShieldDash();
					case LIGHTNING -> lightningShieldJump();
					case BUBBLE -> bubbleShieldBounce();
					default -> { return false; } // BASIC shield: no ability
				}
				sprite.setDoubleJumpFlag(1);
				return true;
			}
			if (hasInsta && shield == null) {
				activateInstaShield();
				return true;
			}
		}

		return false;
	}

	/** ROM: Sonic_InstaShield (sonic3k.asm:23508-23514) */
	private void activateInstaShield() {
		sprite.setDoubleJumpFlag(1);
		var instaShield = sprite.getInstaShieldObject();
		if (instaShield != null) {
			instaShield.triggerAttack();
		}
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.INSTA_SHIELD, audioManager);
	}

	private boolean isHyperSonic() {
		SuperStateController controller = sprite.getSuperStateController();
		return controller != null && controller.isHyperFormActive();
	}

	/** ROM: Sonic_HyperDash (sonic3k.asm:23517-23558) */
	private void hyperDash() {
		int dpad = (inputUp ? 1 : 0)
				| (inputDown ? 2 : 0)
				| (inputLeft ? 4 : 0)
				| (inputRight ? 8 : 0);
		short xVel;
		short yVel;
		if (dpad == 0 || dpad >= 0xB) {
			xVel = sprite.getDirection() == Direction.RIGHT
					? HYPER_DASH_SPEED : (short) -HYPER_DASH_SPEED;
			yVel = 0;
		} else {
			xVel = HYPER_DASH_VELOCITIES[(dpad - 1) * 2];
			yVel = HYPER_DASH_VELOCITIES[(dpad - 1) * 2 + 1];
		}
		sprite.setXSpeed(xVel);
		sprite.setYSpeed(yVel);
		sprite.setGSpeed(xVel);
		sprite.resetPositionAndStatTableHistory();
		Camera camera = camera();
		if (camera != null && camera.getFocusedSprite() == sprite) {
			camera.setHorizScrollDelay(32);
		}
		SuperStateController controller = sprite.getSuperStateController();
		if (controller != null) {
			var levelManager = sprite.currentLevelManagerIfAvailable();
			controller.triggerPoweredAirDashEffects(
					levelManager != null ? levelManager.getObjectManager() : null);
		}
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_RELEASE, audioManager);
	}

	/** Fire dash: horizontal burst in facing direction (sonic3k.asm:23446-23465) */
	private void fireShieldDash() {
		int dir = sprite.getDirection() == Direction.RIGHT ? 1 : -1;
		short dashSpeed = (short) (0x800 * dir);
		sprite.setXSpeed(dashSpeed);
		// ROM (sonic3k.asm:23459-23461): the dash sets ground_vel alongside
		// x_vel so that ground_vel survives the next landing's `ground_vel =
		// x_vel` reseed and matches ROM diagnostics during the airborne dash
		// frame. Omitting this leaves the previous frame's ground_vel intact
		// (e.g. AIZ trace F7235 expected 0x0800, observed stale 0x0768).
		sprite.setGSpeed(dashSpeed);
		sprite.setYSpeed((short) 0);
		// ROM: Reset_Player_Position_Array (sonic3k.asm:23463) clears Pos_table
		// AND Stat_table - required for Tails_CPU_Control's delayed Stat_table
		// read at sonic3k.asm:26738-26740, then set H_scroll_frame_offset = $2000.
		sprite.resetPositionAndStatTableHistory();
		Camera camera = camera();
		if (camera != null && camera.getFocusedSprite() == sprite) {
			camera.setHorizScrollDelay(32);
		}
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.FIRE_ATTACK, audioManager);
		var shield = sprite.getShieldObject();
		if (shield != null) shield.onAbilityActivated(1);
	}

	/** Lightning double jump: upward velocity boost (s3.asm:21144-21152) */
	private void lightningShieldJump() {
		sprite.setYSpeed((short) -0x580);
		// ROM Sonic_LightningShield clears jumping(a0) after writing y_vel
		// (docs/skdisasm/sonic3k.asm:23468-23475).  Without clearing the
		// engine latch, the next jump-button release re-applies the normal
		// jump-height cap and overwrites the double-jump velocity.
		sprite.setJumping(false);
		jumpPressed = false;
		jumpReleasedSinceJump = false;
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.LIGHTNING_ATTACK, audioManager);
		var shield = sprite.getShieldObject();
		if (shield != null) shield.onAbilityActivated(1);
	}

	/** Bubble bounce: slam downward (s3.asm:21155-21164) */
	private void bubbleShieldBounce() {
		sprite.setXSpeed((short) 0);
		sprite.setGSpeed((short) 0);
		sprite.setYSpeed((short) 0x800);
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.BUBBLE_ATTACK, audioManager);
		var shield = sprite.getShieldObject();
		if (shield != null) shield.onAbilityActivated(1);
	}

	// ========================================
	// KNUCKLES GLIDE / WALL CLIMB
	// ========================================

	/**
	 * ROM: Knux_Test_For_Glide (sonic3k.asm:32600-32626).
	 * Initiates glide from airborne state.
	 */
	private void activateGlide() {
		// ROM: Knux_Test_For_Glide (sonic3k.asm:32600-32606) writes y_radius/
		// x_radius directly and never touches y_pos -- y_pos is ROM's centre
		// coordinate and is unaffected by a radius change. This engine instead
		// derives centreY from a top-left yPixel plus a separate `height` field
		// (see AbstractSprite#getCentreY), and setRolling(false) below has the
		// side effect of resetting `height` to the STANDING value (runHeight)
		// when Knuckles was mid-roll-jump (the common case entering glide from
		// a jump). applyCustomRadii(10, 10) then overwrites the radii to the
		// glide dimensions but leaves that stale standing `height` in place, so
		// getCentreY() silently jumps by (runHeight - the prior roll height) / 2
		// before any velocity-driven movement even happens -- an engine-internal
		// bookkeeping artifact ROM has no equivalent of. Capture centreY here and
		// restore it (subpixel-preserving, matching a ROM move.w) after the
		// radius/height bookkeeping below so entering glide is a pure radius
		// change, matching ROM. Reproduced via a standalone replay of
		// traces/s3k/runs/s3-knux-multibonus-ss/aiz/: at trace frame 1562 this
		// stale-height jump alone accounted for +5px of centreY, compounding
		// with the correct +5px velocity-driven move into a +10px error that
		// desynced Knuckles' subsequent wall-glide-grab timing for the rest of
		// the segment.
		short preActivationCentreY = sprite.getCentreY();

		// Clear rolling state and set glide radii (0x0A x 0x0A)
		sprite.setRolling(false);
		sprite.setRollingJump(false);
		sprite.applyCustomRadii(10, 10);
		sprite.setCentreYPreserveSubpixel(preActivationCentreY);

		// Add 0x200 to y_vel, cap at 0 if negative result
		int newYVel = sprite.getYSpeed() + 0x200;
		if (newYVel < 0) {
			newYVel = 0;
		}
		sprite.setYSpeed((short) newYVel);

		// Set horizontal velocity: 0x400 in facing direction
		int xDir = (sprite.getDirection() == Direction.RIGHT) ? 1 : -1;
		sprite.setXSpeed((short) (0x400 * xDir));
		sprite.setGSpeed((short) 0x400);

		// Store initial direction in doubleJumpProperty
		// 0x00 = facing right, 0x80 (-128) = facing left
		byte dirProp = (sprite.getDirection() == Direction.RIGHT) ? (byte) 0 : (byte) -128;
		sprite.setDoubleJumpProperty(dirProp);

		sprite.setDoubleJumpFlag(1);
		// Knux_Test_For_Glide (sonic3k.asm:32614-32624) and KiS2
		// Knuckles_BeginGlide clear the angle and flip_angle word together.
		sprite.setAngle((byte) 0);
		sprite.setFlipAngle(0);

		// Set glide animation — uses the standard walk anim slot
		// which Knuckles' animation table maps to glide frames
		setGlideAnimation();
	}

	/**
	 * ROM: Knuckles_Glide (sonic3k.asm:30727-30773).
	 * Called each frame while doubleJumpFlag >= 1 and in air.
	 * Handles the glide state machine dispatch.
	 */
	private void updateKnucklesGlide() {
		int state = sprite.getDoubleJumpFlag();
		switch (state) {
			case 1 -> updateGliding();
			case 2 -> {} // Falling from glide — normal airborne physics apply
			case 3 -> updateSliding();
			case 4 -> updateWallClimb();
			case 5 -> updateLedgeClimb();
		}
	}

	/**
	 * ROM: Knuckles_Move_Glide (sonic3k.asm:31638-31757).
	 * Active glide physics — acceleration, turning, gravity balance.
	 */
	private void updateGliding() {
		// ROM Knuckles_Move_Glide (sonic3k.asm:31638-31757) runs unconditionally
		// while gliding -- it does NOT test the jump button. The jump-release
		// check lives later, in Knuckles_Glide (sonic3k.asm:30748-30769), AFTER
		// MoveSprite2 and Knux_DoLevelCollision_CheckRet have already run. The
		// caller (modeAirborne) performs that post-move release check so the
		// release-frame move uses the full glide velocity (ROM), not the
		// prematurely /4'd fall velocity.

		// Accelerate glide speed
		int gSpeed = sprite.getGSpeed() & 0xFFFF;
		if (gSpeed < 0x400) {
			// Low speed: accelerate by 8
			gSpeed += 8;
		} else if (gSpeed < 0x1800) {
			// Medium speed: accelerate by 4 (only if not turning)
			byte prop = sprite.getDoubleJumpProperty();
			if ((prop & 0x7F) == 0) {
				// KiS2 Knuckles_GlideSpeedControl (docs/kis2disasm/s2.asm:38912-38931)
				// and S3K Knuckles_Move_Glide (sonic3k.asm:31652-31671) add
				// another $8 on this branch while Super or Hyper.
				gSpeed += sprite.isSuperSonic() ? 12 : 4;
			}
		}
		sprite.setGSpeed((short) gSpeed);

		// Handle turning based on left/right input
		byte prop = sprite.getDoubleJumpProperty();
		if (inputLeft) {
			if (prop != (byte) 0x80) {
				prop = (byte) (prop < 0 ? -prop : prop);  // make positive if negative
				prop = (byte) (prop + 2);
			}
		} else if (inputRight) {
			if (prop != 0) {
				prop = (byte) (prop > 0 ? -prop : prop);  // make negative if positive
				prop = (byte) (prop + 2);
			}
		} else {
			// No input: decay turn toward center
			int absProp = prop & 0x7F;
			if (absProp != 0) {
				prop = (byte) (prop + 2);
			}
		}
		sprite.setDoubleJumpProperty(prop);

		// Calculate x velocity from angle and ground speed
		// ROM: GetSineCosine then muls.w ground_vel, asr.l #8
		int angle = prop & 0xFF;
		int cosVal = TrigLookupTable.cosHex(angle);
		int xVel = (cosVal * gSpeed) >> 8;
		sprite.setXSpeed((short) xVel);

		// Gravity balance: converge y_vel toward ~0x80
		int yVel = sprite.getYSpeed();
		if (yVel >= 0x80) {
			// Falling fast: reduce by 0x20 (parachute effect)
			sprite.setYSpeed((short) (yVel - 0x20));
		} else {
			// Falling slow or rising: add gravity 0x20
			sprite.setYSpeed((short) (yVel + 0x20));
		}

		// Knuckles_Move_Glide .fallingFast (sonic3k.asm:31733-31746),
		// also KiS2 Knuckles_GlideSpeedControl: signed word boundary compare,
		// then ASR.W on both velocities. The -$100 minimum enables Y wrapping.
		short minimumY = (short) camera().getMinY();
		if (minimumY != (short) -0x100
				&& sprite.getCentreY() < (short) (minimumY + 0x10)) {
			sprite.setXSpeed((short) (sprite.getXSpeed() >> 1));
			sprite.setGSpeed((short) (sprite.getGSpeed() >> 1));
		}

		// Collision is checked after doLevelCollision() in modeAirborne
		setGlideAnimation();
	}

	/**
	 * ROM: sonic3k.asm:30752-30769. Player released jump button during glide.
	 * Transitions to fall state (doubleJumpFlag = 2).
	 */
	private void enterFallFromGlide() {
		sprite.setDoubleJumpFlag(2);

		// Face the direction of movement
		if (sprite.getXSpeed() >= 0) {
			sprite.setDirection(Direction.RIGHT);
		} else {
			sprite.setDirection(Direction.LEFT);
		}

		// Divide X velocity by 4
		sprite.setXSpeed((short) (sprite.getXSpeed() >> 2));

		// Restore default radii and release direct frame control
		sprite.restoreDefaultRadii();
		sprite.setAbilityMappingFrameControl(false);

		// Set fall-from-glide animation (GLIDE_DROP = 0x21)
		sprite.setForcedAnimationId(resolveGlideAnimation(CanonicalAnimation.GLIDE_DROP, 0x21));
	}

	/**
	 * ROM: Knux_Gliding_HitFloor (sonic3k.asm:30776-30809).
	 * Called when ground sensors detect floor contact during glide.
	 */
	private void glideHitFloor() {
		// Face the direction of movement
		if (sprite.getXSpeed() >= 0) {
			sprite.setDirection(Direction.RIGHT);
		} else {
			sprite.setDirection(Direction.LEFT);
		}

		int hexAngle = sprite.getAngle() & 0xFF;
		int adjustedAngle = (hexAngle + 0x20) & 0xC0;

		if (adjustedAngle != 0) {
			// Knuckles_BeginSlide (docs/kis2disasm/s2.asm:38217-38231) branches
			// to Sonic_ResetOnFloor_Part2 only on this non-flat arrival.
			com.openggf.sprites.playable.PlayableNativeFloorReset.resetChain(sprite);
			// Non-flat surface: land normally
			sprite.setXSpeed((short) sprite.getGSpeed());
			sprite.setYSpeed((short) 0);
			sprite.restoreDefaultRadii();
			sprite.setAbilityMappingFrameControl(false);
			sprite.setDoubleJumpFlag(0);
			sprite.setDoubleJumpProperty((byte) 0);
			sprite.setForcedAnimationId(-1);
			sprite.setAir(false);
			sprite.setJumping(false);
			// Knux_TouchFloor / KiS2 Sonic_ResetOnFloor_Part3: the unsigned
			// anim >= $20 tail writes Walk; lower animations remain unchanged.
			if ((sprite.getAnimationId() & 0xFF) >= 0x20) {
				sprite.setAnimationId(0);
			}
			return;
		}

		// Flat surface: ROM Knux_Gliding_HitFloor loc_1693E
		// (sonic3k.asm:30794-30809) sets double_jump_flag=3 and the sliding
		// mapping frame but NEVER clears Status_InAir -- Knux_TouchFloor is only
		// reached on the non-flat branch (sonic3k.asm:30791), so the slide runs
		// airborne-flagged and only lands via Knuckles_Sliding .getUp or
		// Knuckles_Fall_From_Glide. loc_1693E also plays no SFX here (it only
		// spawns dust clouds) and leaves x_vel/ground_vel and the 0x0A glide
		// radii untouched. Keeping Status_InAir set is required for the slide
		// then fall-from-glide velocity path to match the ROM.
		sprite.setDoubleJumpFlag(3);
		sprite.applyCustomRadii(10, 10);  // no-op: already the 0x0A glide radii
		sprite.setAbilityMappingFrameControl(true);
		sprite.setMappingFrame(0xCC);  // ROM: move.b #$CC,mapping_frame(a0)
		// Knuckles_BeginSlide changes mapping_frame, not anim: retain glide ID.
		if (glideLandingDustPolicy() != null && GlideLandingDustPolicy.hasAirForDust(sprite)) {
			sprite.setFixedSkidDustActive(true);
		}
	}

	/**
	 * ROM: Knuckles_Sliding (sonic3k.asm:30986-31054).
	 * Ground slide after glide — continues while jump button is held,
	 * decelerating x_vel by 0x20 per frame. Stops immediately when
	 * button released or velocity crosses zero.
	 */
	private void updateSliding() {
		if (!inputJump) {
			slideGetUp();
			return;
		}

		// Knuckles_Sliding uses BMI on the negative branch and BPL on the
		// nonnegative branch: +$20 -> 0 continues; -$20 -> 0 gets up.
		int xVel = sprite.getXSpeed();
		if (xVel < 0) {
			xVel += 0x20;
			if (xVel >= 0) {
				slideGetUp();
				return;
			}
		} else {
			xVel -= 0x20;
			if (xVel < 0) {
				slideGetUp();
				return;
			}
		}
		sprite.setXSpeed((short) xVel);

		// .continueSliding calls collision-only CheckRet/DoLevelCollision2,
		// THEN a separate floor scan at the corrected coordinates. Its contact
		// flags do not dispatch active-glide landing or wall-grab responses.
		// KiS2 retains temporary 10/10 through BOTH calls and the Y/angle writes
		// (s2.asm:38449-38469); S3K keeps its existing radii (31032-31049).
		boolean restoreTemporaryRadii = glideUsesTemporaryCollisionRadii();
		if (restoreTemporaryRadii) sprite.applyCustomRadii(10, 10);
		try {
			int collision = collectGlideCollision();
			boolean reversed = isReverseGravityActive();
			int solidityBit = (collision >>> 8) & 0xFF;
			boolean secondary = (collision & GLIDE_COLLISION_SECONDARY) != 0;
			// Normal Sonic_CheckFloor reloads TOP/path; reverse CheckCeiling
			// inherits the scanner context left by the collision-only pass.
			if (!reversed) {
				solidityBit = sprite.getTopSolidBit() & 0xFF;
				secondary = solidityBit != 0x0C;
			}
			var floorResult = checkGlideFloorDist(sprite.getCentreX(), sprite.getCentreY(),
					sprite.getXRadius(), sprite.getYRadius(), solidityBit, secondary, reversed);
			if (floorResult != null) {
				if (floorResult.distance() >= 14) {
					sprite.setDoubleJumpFlag(2);
					restoreTemporaryRadii = false;
					sprite.restoreDefaultRadii();
					sprite.setAbilityMappingFrameControl(false);
					sprite.setForcedAnimationId(resolveGlideAnimation(CanonicalAnimation.GLIDE_DROP, 0x21));  // GLIDE_DROP
					sprite.setAir(true);
					return;
				}
				NativePositionOps.addYPosPreserveSubpixel(sprite,
						ReverseGravity.mirrorYDelta(reversed, floorResult.distance()));
				sprite.setAngle(floorResult.angle());
				// S3K Knuckles_Sliding.continueSliding (31050-31058) queues
				// GroundSlide AFTER the successful second-floor Y/angle writes.
				// KiS2 removes this block; the installed profile defaults absent.
				if (audioManager.getAudioProfile() instanceof NativeAudioEffectCues cues) {
					int cue = cues.groundSlideSfxId();
					if (cue >= 0) {
						LevelManager level = levelManager();
						if (level != null && (level.getFrameCounter() & 7) == 0) {
							audioManager.playSfx(cue);
						}
					}
				}
			}
		} finally {
			if (restoreTemporaryRadii) sprite.restoreDefaultRadii();
		}
	}

	/**
	 * ROM: Knuckles_Sliding .getUp (sonic3k.asm:31009-31029).
	 * Exits sliding state — zeroes velocity, restores default radii,
	 * sets GLIDE_LAND animation, applies move_lock.
	 */
	private void slideGetUp() {
		sprite.setGSpeed((short) 0);
		sprite.setXSpeed((short) 0);
		sprite.setYSpeed((short) 0);

		// Adjust Y position for radii change (current→default)
		int radiusDiff = (byte) (sprite.getYRadius() - sprite.getStandYRadius());
		// Knuckles_Sliding .getUp (loc_16B2A) negates this word under
		// Reverse_gravity_flag before Knux_TouchFloor restores standing radii.
		// Use a native centre-word addition so the stored fraction survives.
		NativePositionOps.addYPosPreserveSubpixel(sprite,
				ReverseGravity.mirrorYDelta(isReverseGravityActive(), radiusDiff));

		sprite.restoreDefaultRadii();
		sprite.setAbilityMappingFrameControl(false);
		sprite.setDoubleJumpFlag(0);

		// ROM: bsr.w Knux_TouchFloor (sonic3k.asm:31024). The slide itself runs
		// with Status_InAir still set -- loc_1693E deliberately leaves it set when
		// the glide first touches ground -- so .getUp is where Knuckles actually
		// becomes grounded. Knux_TouchFloor's loc_17B6A tail
		// (sonic3k.asm:32894-32904) clears Status_InAir, Status_Push and
		// Status_RollJump, and zeroes jumping, Chain_bonus_counter, flip_angle,
		// flip_type, flips_remaining, scroll_delay_counter and double_jump_flag.
		// Without the InAir clear the get-up frame stays airborne and the
		// following frames run the airborne control path, which move_lock does
		// not gate: a held direction then accelerates x_vel away from the ROM's
		// zero.
		// (This build is FixBugs = 0; the site carries no bug-fix conditional.)
		// double_jump_flag is cleared; native keeps double_jump_property.
		// Status_RollJump and scroll_delay_counter have no modelled engine state
		// here. The floor-reset funnel delegates chain state to the host.
		com.openggf.sprites.playable.PlayableSpriteInternalAccess.landForNativeFloorReset(sprite);
		sprite.setPushing(false);
		sprite.setJumping(false);
		sprite.setFlipAngle(0);
		sprite.setFlipType(0);
		sprite.setFlipsRemaining(0);

		// ROM: move.w #$F,move_lock — 15-frame input lock
		sprite.setMoveLockTimer(0x0F);
		// Knuckles_Sliding .getUp writes anim=$22 once, not for the duration
		// of move_lock. Move preserves it while locked, but SonicKnux_Roll,
		// SonicKnux_Spindash and Sonic_Jump can replace it. A forced pose hid
		// those writes from loc_8FE50, preventing Toxomister spindash escape.
		// Release the preceding glide override and publish the native byte.
		sprite.setForcedAnimationId(-1);
		sprite.setAnimationId(resolveGlideAnimation(CanonicalAnimation.GLIDE_LAND, 0x22));
	}

	/**
	 * Clears any lingering glide animation state.
	 * Called when transitioning out of all glide states to normal gameplay.
	 */
	private void clearGlideAnimationState() {
		sprite.setAbilityMappingFrameControl(false);
		sprite.setForcedAnimationId(-1);
		sprite.setDoubleJumpFlag(0);
		sprite.setDoubleJumpProperty((byte) 0);
	}

	/**
	 * ROM: Knuckles_Wall_Climb (sonic3k.asm:31114-31474).
	 * Wall climbing state after grabbing a wall during glide.
	 * Knuckles moves up/down on the wall with input, or jumps away.
	 * Animation cycles through frames 0xB7-0xBC every 4 frames of movement.
	 */
	private void updateWallClimb() {
		// Knuckles_Climbing_Wall / Knuckles_Wall_Climb reuse x_sub as
		// the grab's native X word. A displaced or carried player detaches;
		// the ROM never snaps him back to the old wall position.
		if (wallGrabSuppressed() || (sprite.getCentreX() & 0xFFFF) != sprite.getXSubpixelRaw()
				|| sprite.isOnObject()) {
			letGoOfWall();
			return;
		}
		sprite.setGSpeed((short) 0);
		sprite.setXSpeed((short) 0);
		sprite.setYSpeed((short) 0);
		// KiS2 Knuckles_Climbing_Wall temporarily uses 10/10 for terrain,
		// then publishes 19/9 for object/ring touch checks after movement.
		if (glideUsesTemporaryCollisionRadii()) sprite.applyCustomRadii(10, 10);
		try {
			updateWallClimbWithCollisionRadii();
		} finally {
			if (glideUsesTemporaryCollisionRadii() && sprite.getDoubleJumpFlag() == 4) {
				sprite.restoreDefaultRadii();
			}
		}
	}

	private void updateWallClimbWithCollisionRadii() {
		int climbAnimDelta = 0;  // +1 = forward (climbing up), -1 = backward (climbing down)
		SuperStateController powered = sprite.getSuperStateController();
		int climbSpeed = powered != null && powered.isSuper() ? 2 : 1;

		if (isReverseGravityActive() && (inputUp || inputDown)) {
			climbAnimDelta = updateReversedWallClimb(inputUp);
			if (sprite.getDoubleJumpFlag() != 4) return;
		} else if (inputUp) {
			// Climbing up: check wall distance at the top to detect ledge
			boolean facingRight = sprite.getDirection() == Direction.RIGHT;
			int probeY = sprite.getCentreY() - 11;
			var wallResult = getWallDistance(probeY, facingRight);

			if (wallResult != null && wallResult.distance() >= 4) {
				// Wall gone above — climb up over ledge
				enterLedgeClimb();
				return;
			}

			if (wallResult != null && wallResult.distance() != 0) {
				// Small dip in wall — don't move
			} else {
				// Knuckles_Wall_Climb: CY-8, then WithRadius subtracts signed XR;
				// the native player height scan owns LRB solidity and collision path.
				var ceilResult = com.openggf.physics.GlideWallGrabTerrain
						.climbVerticalDistance(sprite, true, false);
				if (ceilResult != null && ceilResult.distance() < 0) {
					// Bumping ceiling — push out
					NativePositionOps.addYPosPreserveSubpixel(sprite, -ceilResult.distance());
				} else {
					NativePositionOps.addYPosPreserveSubpixel(sprite, -climbSpeed);
					// .moveUp clamps only this clear branch, using signed WORDs.
					if (camera().getMinY() != (short) -0x100) {
						int limit = (short) (camera().getMinY() + 16);
						if (sprite.getCentreY() < limit) NativePositionOps.writeYPosPreserveSubpixel(sprite, limit);
					}
				}
				climbAnimDelta = 1;
			}
		} else if (inputDown) {
			boolean facingRight = sprite.getDirection() == Direction.RIGHT;
			if (sprite.getMappingFrame() == 0xBD) {
				// .skip4 undoes the first ledge pose before either terrain probe.
				// These WORD writes leave the original wall anchor in x_sub.
				sprite.setMappingFrame(0xB7);
				NativePositionOps.addYPosPreserveSubpixel(sprite, 3);
				NativePositionOps.addXPosPreserveSubpixel(sprite, facingRight ? -3 : 3);
			}
			int probeY = sprite.getCentreY() + 11;
			var wallResult = getWallDistance(probeY, facingRight);

			if (wallResult != null && wallResult.distance() != 0) {
				// Climbed off bottom of wall — let go
				letGoOfWall();
				return;
			}

			// .skip4: CY+9, then sub_F828 adds signed XR with TOP solidity.
			var floorResult = com.openggf.physics.GlideWallGrabTerrain
					.climbVerticalDistance(sprite, false, false);
			if (floorResult != null && floorResult.distance() < 0) {
				// BPL includes zero: only penetration takes .reachedFloor.
				NativePositionOps.addYPosPreserveSubpixel(sprite, floorResult.distance());
				landFromWallClimb(floorResult.angle());
				return;
			}
			NativePositionOps.addYPosPreserveSubpixel(sprite, climbSpeed);
			climbAnimDelta = -1;
		}

		// ROM: Knuckles_Wall_Climb .finishMoving (sonic3k.asm:31370-31417).
		//
		// FixBugs conditional (docs/skdisasm/sonic3k.asm:38 -- the shipped ROM
		// assembles with FixBugs = 0, so THIS is the branch the engine implements).
		//
		//   Shipped (FixBugs = 0), implemented here: when neither up nor down is
		//   held, a floor probe runs through sub_F828 and its return value lands
		//   in d1 -- the same register that carries the climbing animation delta.
		//   The delta is destroyed, and the cycling code below adds the FLOOR
		//   DISTANCE to mapping_frame instead of +/-1. The distance is normally far
		//   larger than the $B7..$BC climb loop, so the `bls #$BC -> $B7` clamp
		//   fires and Knuckles snaps back to his first climbing frame every 4
		//   frames. The disassembly names that exact symptom at
		//   sonic3k.asm:31409-31413.
		//
		//   Fixed (FixBugs = 1), NOT implemented: `move.w d1,-(sp)` before the
		//   `bsr.w sub_F828` and `move.w d1,d0 / move.w (sp)+,d1` after it, so the
		//   floor distance is tested in d0 while d1 keeps its delta (0 in the
		//   no-input case). Knuckles would simply hold his current climbing frame.
		//
		// Both branches share the rest of the block: the probe is skipped entirely
		// while up or down is held (sonic3k.asm:31383-31386 -- similar code already
		// ran in those branches), and a negative probe result means Knuckles has
		// reached the floor and detaches (.reachedFloor).
		if (!inputUp && !inputDown && (playerMovementRulesOrNull() == null
				|| playerMovementRulesOrNull().air().idleWallClimbChecksFloor())) {
			// .finishMoving always probes the normal-world floor, even reversed:
			// CY+9+signed XR, TOP solidity. KiS2 omits this entire idle block.
			int probeY = (short) (sprite.getCentreY() + 9 + (byte) sprite.getXRadius());
			var floorResult = com.openggf.physics.GlideWallGrabTerrain
					.climbVerticalDistance(sprite, false, false);
			int floorDistance = romFloorProbeDistance(floorResult, probeY);
			if (floorDistance < 0) {
				NativePositionOps.addYPosPreserveSubpixel(sprite, floorDistance);
				landFromWallClimb(floorResult.angle());
				return;
			}
			// The FixBugs = 0 clobber: d1 now holds the floor distance, not the delta.
			climbAnimDelta = floorDistance;
		}

		// ROM: Animation frame cycling (sonic3k.asm:31418-31443)
		// Animate every 4 frames when moving, using double_jump_property as timer
		if (climbAnimDelta != 0) {
			byte timer = (byte) (sprite.getDoubleJumpProperty() - 1);
			if (timer < 0) {
				timer = 3;
				// ROM: add.b mapping_frame(a0),d1 -- a BYTE add, so the sum wraps
				// mod 256 before the two unsigned loop compares (sonic3k.asm:31431-31441).
				int frame = (sprite.getMappingFrame() + climbAnimDelta) & 0xFF;
				// Wrap within range 0xB7-0xBC (cmpi.b/bhs then cmpi.b/bls)
				if (frame < 0xB7) frame = 0xBC;
				if (frame > 0xBC) frame = 0xB7;
				sprite.setMappingFrame(frame);
			}
			sprite.setDoubleJumpProperty(timer);
		}

		// ROM: Check for jump button to jump away (sonic3k.asm:31450-31474)
		if (inputJumpPress) {
			sprite.restoreDefaultRadii();
			sprite.setAbilityMappingFrameControl(false);
			sprite.setDoubleJumpFlag(0);
			sprite.setDoubleJumpProperty((byte) 0);
			sprite.setForcedAnimationId(-1);

			// ROM: bchg #Status_Facing — flip direction (jump AWAY from wall)
			boolean wasFacingRight = sprite.getDirection() == Direction.RIGHT;
			sprite.setDirection(wasFacingRight ? Direction.LEFT : Direction.RIGHT);

			// ROM: y_vel = -$380, x_vel = $400 (toward new facing direction)
			int dir = wasFacingRight ? -1 : 1;
			sprite.setXSpeed((short) (0x400 * dir));
			sprite.setYSpeed((short) -0x380);
			sprite.setAir(true);
			sprite.setJumping(true);
			// KiS2/S3K .notMoving writes only rolling radii/status, not x_pos/y_pos.
			// Keep native centers when the engine's visual box shrinks into a ball.
			int jumpX = sprite.getCentreX();
			int jumpY = sprite.getCentreY();
			sprite.setRolling(true);
			sprite.applyRollingRadii(false);
			NativePositionOps.writeXPosPreserveSubpixel(sprite, jumpX);
			NativePositionOps.writeYPosPreserveSubpixel(sprite, jumpY);
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.JUMP, audioManager);
			return;
		}
	}

	/**
	 * Native .climbingUp_ReverseGravity / .climbingDown_ReverseGravity
	 * (loc_16DA8 / loc_16C7C). Keep these distinct from the upright path:
	 * their probe side, exact offsets, solidity and boundary owner differ.
	 * The idle FixBugs=0 floor probe remains the unmirrored retail code below.
	 */
	private int updateReversedWallClimb(boolean towardsLedge) {
		boolean facingRight = sprite.getDirection() == Direction.RIGHT;
		if (!towardsLedge && sprite.getMappingFrame() == 0xBD) {
			// Undo the first ledge-table pose before returning to the wall.
			sprite.setMappingFrame(0xB7);
			NativePositionOps.addYPosPreserveSubpixel(sprite, -3);
			NativePositionOps.addXPosPreserveSubpixel(sprite, facingRight ? -3 : 3);
		}
		var wall = getWallDistance(sprite.getCentreY() + (towardsLedge ? 11 : -11), facingRight);
		if (wall != null && wall.distance() != 0) {
			if (!towardsLedge) letGoOfWall();
			else if (wall.distance() >= 4) enterLedgeClimb();
			return 0;
		}
		var vertical = com.openggf.physics.GlideWallGrabTerrain
				.climbVerticalDistance(sprite, towardsLedge, true);
		if (vertical != null && vertical.distance() < 0) {
			NativePositionOps.addYPosPreserveSubpixel(sprite,
					towardsLedge ? vertical.distance() : -vertical.distance());
			if (!towardsLedge) {
				landFromWallClimb((byte) ReverseGravity.mirrorAngle(vertical.angle()));
				return 0;
			}
			return 1;
		}
		SuperStateController powered = sprite.getSuperStateController();
		int speed = powered != null && powered.isSuper() ? 2 : 1;
		NativePositionOps.addYPosPreserveSubpixel(sprite, towardsLedge ? speed : -speed);
		if (towardsLedge && camera().getMinY() != (short) -0x100) {
			// loc_16DE2 uses maxY+$D0; a wrapping minY=-$100 bypasses the clamp.
			int limit = (short) (camera().getMaxY() + 0xD0);
			if (sprite.getCentreY() > limit) {
				NativePositionOps.writeYPosPreserveSubpixel(sprite, limit);
			}
		}
		return towardsLedge ? 1 : -1;
	}

	/**
	 * Maps an absent floor probe onto the word the ROM's
	 * {@code FindFloor} chain actually returns in {@code d1}.
	 *
	 * <p>The engine reports "nothing solid in either probed tile" with the
	 * sentinel {@link TerrainCheckResult#NO_COLLISION}; the ROM has no such
	 * sentinel. Its empty-tile path is {@code loc_F274}
	 * ({@code add.w a3,d2 / bsr sub_F30C / addi.w #$10,d1}, sonic3k.asm:19309-19314)
	 * into {@code loc_F31C} ({@code move.w #$F,d1 / move.w d2,d0 / andi.w #$F,d0 /
	 * sub.w d0,d1}, sonic3k.asm:19342-19346), i.e. {@code $1F - (probeY & $F)} --
	 * a positive distance in $10..$1F. The exact value matters here because the
	 * FixBugs = 0 clobber feeds it straight into {@code add.b mapping_frame,d1}.
	 */
	private static int romFloorProbeDistance(TerrainCheckResult result, int probeY) {
		if (result == null || !result.foundSurface()) {
			return 0x1F - (probeY & 0x0F);
		}
		return result.distance();
	}

	/** Probes wall distance at a given Y position in the facing direction. */
	private com.openggf.physics.TerrainCheckResult getWallDistance(int probeY, boolean facingRight) {
		// KiS2/S3K GetDistanceFromWall uses the player FindWall path, including
		// signed-width extension/regression and the live lrb_solid_bit.
		return com.openggf.physics.GlideWallGrabTerrain.distanceFromWall(sprite, probeY, facingRight);
	}

	/** ROM: Knuckles_LetGoOfWall (sonic3k.asm:31489-31501) — drop off bottom of wall. */
	private void letGoOfWall() {
		sprite.setDoubleJumpFlag(2);
		sprite.restoreDefaultRadii();
		sprite.setAbilityMappingFrameControl(false);
		int dropAnim = resolveGlideAnimation(CanonicalAnimation.GLIDE_DROP, 0x21);
		sprite.setForcedAnimationId(dropAnim);  // GLIDE_DROP
		// KiS2/S3K Knuckles_LetGoOfWall writes anim and prev_anim together,
		// then resumes at the second falling frame instead of restarting at CA.
		sprite.setAnimationId(dropAnim);
		sprite.getAnimationManager().publishPreviousAnimationId(dropAnim);
		sprite.setMappingFrame(0xCB);
		sprite.setAnimationTick(7);
		sprite.setAnimationFrameIndex(1);
	}

	/** Native .reachedFloor / Knux_TouchFloor tail, distinct from ledge completion. */
	private void landFromWallClimb(byte angle) {
		sprite.setAngle(angle); // raw Primary_Angle, not the helper's filtered d3
		// Knux_TouchFloor / KiS2 ResetOnFloor retain the turn byte even while
		// synchronous landing callbacks run; do not repair it after publication.
		exitWallClimbToGround(true);
		sprite.setPushing(false);
		sprite.setRollingJump(false);
		sprite.setFlipAngle(0);
		sprite.setFlipType(0);
		sprite.setFlipsRemaining(0);
		sprite.setAnimationId(5); // move.b #5,anim; prev_anim remains untouched
	}

	/** Common ground exit, also used by ledge completion. */
	private void exitWallClimbToGround() {
		exitWallClimbToGround(false);
	}

	private void exitWallClimbToGround(boolean nativeTouchFloor) {
		sprite.setGSpeed((short) 0);
		sprite.setXSpeed((short) 0);
		sprite.setYSpeed((short) 0);
		sprite.restoreDefaultRadii();
		sprite.setAbilityMappingFrameControl(false);
		sprite.setDoubleJumpFlag(0);
		if (!nativeTouchFloor) {
			sprite.setDoubleJumpProperty((byte) 0);
		}
		sprite.setForcedAnimationId(-1);
		if (nativeTouchFloor) {
			com.openggf.sprites.playable.PlayableSpriteInternalAccess.landForNativeFloorReset(sprite);
		} else {
			sprite.setAir(false);
		}
		sprite.setJumping(false);
	}

	/** ROM: Knuckles_ClimbUp (sonic3k.asm:31477-31486) — initiate ledge climb. */
	private void enterLedgeClimb() {
		sprite.setDoubleJumpFlag(5);
		if (sprite.getMappingFrame() != 0xBD) {
			sprite.setDoubleJumpProperty((byte) 0);
			doLedgeClimbAnimation();
		}
	}

	/** ROM: Knuckles_ClimbLedge_Frames (sonic3k.asm:31543-31549) */
	private static final int[][] LEDGE_CLIMB_FRAMES = {
		// { mapping_frame, x_delta, y_delta, timer }
		{ 0xBD,  3,  -3, 6 },
		{ 0xBE,  8, -10, 6 },
		{ 0xBF, -8, -12, 6 },
		{ 0xD2,  8,  -5, 6 },
	};

	/**
	 * ROM: Knuckles_DoLedgeClimbingAnimation (sonic3k.asm:31507-31536).
	 * Advances through the ledge climb frame table one entry at a time.
	 */
	private void doLedgeClimbAnimation() {
		int index = (sprite.getDoubleJumpProperty() & 0xFF) / 4;
		if (index >= LEDGE_CLIMB_FRAMES.length) {
			// Animation complete — exit to standing
			exitWallClimbToGround();
			return;
		}

		int[] entry = LEDGE_CLIMB_FRAMES[index];
		sprite.setMappingFrame(entry[0]);

		// X delta is negated when facing left
		int xDelta = entry[1];
		if (sprite.getDirection() == Direction.LEFT) {
			xDelta = -xDelta;
		}
		// The table applies word additions, preserving both low words (including
		// the wall anchor still occupying x_sub). S3K reverses the Y delta in
		// reverse gravity; KiS2 never enables that global mode.
		NativePositionOps.addXPosPreserveSubpixel(sprite, xDelta);
		int yDelta = sprite.currentGameState().isReverseGravityActive() ? -entry[2] : entry[2];
		NativePositionOps.addYPosPreserveSubpixel(sprite, yDelta);
		sprite.setAnimationTick(entry[3]);
		sprite.setAnimationFrameIndex(0);
		sprite.setDoubleJumpProperty((byte) (sprite.getDoubleJumpProperty() + 4));
	}

	/**
	 * ROM: Knuckles_Climb_Ledge (sonic3k.asm:31477).
	 * Called each frame while in state 5 — advances the ledge climb animation.
	 */
	private void updateLedgeClimb() {
		// Knuckles_Climbing_Onto_Ledge / Knuckles_Climb_Ledge test the
		// animation timer before moving. Animate decrements it later in the slot.
		if (sprite.getAnimationTick() != 0) return;
		doLedgeClimbAnimation();
		if ((sprite.getDoubleJumpProperty() & 0xFF) == LEDGE_CLIMB_FRAMES.length * 4) {
			// The final table entry grounds in the same pass. The native left-facing
			// finish subtracts one pixel before Knux_TouchFloor and anim=Wait.
			if (sprite.getDirection() == Direction.LEFT) {
				NativePositionOps.addXPosPreserveSubpixel(sprite, -1);
			}
			// Knuckles_Climbing_Onto_Ledge (docs/kis2disasm/s2.asm:38848-38864)
			// calls Sonic_ResetOnFloor_Part2 on the final frame.
			com.openggf.sprites.playable.PlayableNativeFloorReset.resetChain(sprite);
			exitWallClimbToGround();
			sprite.setPushing(false);
			sprite.setRollingJump(false);
			sprite.setFlipAngle(0);
			sprite.setFlipType(0);
			sprite.setFlipsRemaining(0);
			sprite.setAnimationId(5);
		}
	}

	/**
	 * ROM: Knux_DoLevelCollision_CheckRet (sonic3k.asm:32665-32724).
	 * Custom collision for glide state — probes walls and floor directly
	 * using ObjectTerrainUtils rather than the generic airborne collision.
	 */
	private boolean glideUsesTemporaryCollisionRadii() {
		PlayerMovementRules rules = playerMovementRulesOrNull();
		return rules != null && rules.air().glideRestoresStandingRadiiAfterCollision();
	}

	private void doGlideCollision() {
		// Knuckles_GlideControl in KiS2 restores standing radii after the
		// collision pass; S3K retains 10/10 through the later touch pass.
		if (glideUsesTemporaryCollisionRadii()) sprite.applyCustomRadii(10, 10);
		try {
			doGlideCollisionWithRadii();
		} finally {
			if (glideUsesTemporaryCollisionRadii()) sprite.restoreDefaultRadii();
		}
	}

	private static final int GLIDE_COLLISION_PUSH = 1;
	private static final int GLIDE_COLLISION_LAND = 2;
	private static final int GLIDE_COLLISION_SECONDARY = 4;

	private void doGlideCollisionWithRadii() {
		int collision = collectGlideCollision();
		boolean pushed = (collision & GLIDE_COLLISION_PUSH) != 0;
		boolean landed = (collision & GLIDE_COLLISION_LAND) != 0;

		// The temporary native flags are local outcomes, not status(a0). KiS2
		// GlideControl checks Push before restoring standing radii/InAir
		// (s2.asm:38177-38188); S3K checks InAir before Push (30739-30746).
		PlayerMovementRules rules = playerMovementRulesOrNull();
		boolean floorFirst = rules == null || rules.air().glideFloorContactPrecedesWallGrab();
		if (landed && (floorFirst || !pushed)) {
			if (glideUsesTemporaryCollisionRadii()) sprite.restoreDefaultRadii();
			glideHitFloor();
		} else if (pushed) {
			// HitWall chooses facing from the signed BYTE property+$40, even
			// at zero velocity or a turn boundary (skdisasm044:30816-30819).
			glideHitWall((byte) (sprite.getDoubleJumpProperty() + 0x40) >= 0);
		}
	}


	private void resetFallingGlideFloorState() {
		// Knux_TouchFloor (sonic3k.asm:32869-32910) and KiS2
		// Sonic_ResetOnFloor_Part2/Part3 (docs/kis2disasm/s2.asm:40963-41023).
		com.openggf.sprites.playable.PlayableSpriteInternalAccess.landForNativeFloorReset(sprite);
		sprite.setPushing(false);
		sprite.setFlipAngle(0);
		sprite.setFlipType(0);
		sprite.setFlipTurned(false);
		sprite.setFlipsRemaining(0);
		sprite.setLookDelayCounter((short) 0);
		if ((sprite.getAnimationId() & 0xFF) >= 0x20) {
			sprite.setAnimationId(0);
		}
	}

	/** Collision corrections only; packed flags plus the native d5/path continuation. */
	private int collectGlideCollision() {
		// Knux_DoLevelCollision_CheckRet (skdisasm044:32665-32854) and KiS2
		// Knuckles_DoLevelCollision2 (c336fede s2.asm:40587-40744). Dispatch once
		// from the ORIGINAL velocities; earlier wall corrections can zero X.
		int quadrant = TrigLookupTable.calcMovementQuadrant(sprite.getXSpeed(), sprite.getYSpeed());
		boolean reversed = isReverseGravityActive();
		boolean secondary = (sprite.getTopSolidBit() & 0xFF) != 0x0C;
		int solidityBit = sprite.getLrbSolidBit() & 0xFF; // native d5
		boolean pushed = false;
		boolean landed = false;
		switch (quadrant) {
			case 0x00 -> {
				pushed = correctGlideWall(false, solidityBit, secondary);
				pushed |= correctGlideWall(true, solidityBit, secondary);
				if (!reversed) {
					solidityBit = sprite.getTopSolidBit() & 0xFF;
					secondary = solidityBit != 0x0C;
				}
				landed = correctGlideFloor(solidityBit, secondary, reversed);
			}
			case 0x80 -> {
				pushed = correctGlideWall(false, solidityBit, secondary);
				pushed |= correctGlideWall(true, solidityBit, secondary);
				if (reversed) {
					solidityBit = sprite.getTopSolidBit() & 0xFF;
					secondary = solidityBit != 0x0C;
				}
				var ceiling = checkGlideCeilingDist(solidityBit, secondary, reversed);
				if (ceiling != null && ceiling.distance() < 0) {
					NativePositionOps.addYPosPreserveSubpixel(sprite,
							ReverseGravity.mirrorYDelta(reversed, -ceiling.distance()));
					sprite.setYSpeed((short) 0); // upward quadrant stops Y unconditionally
				}
			}
			case 0x40, 0xC0 -> {
				boolean right = quadrant == 0xC0;
				pushed = correctGlideWall(right, solidityBit, secondary);
				// Reverse sub_11FEE calls Sonic_CheckFloor: it replaces BOTH d5
				// and Collision_addr. A following reverse floor (ceiling) or the
				// left deep-ceiling opposite-wall fallback inherits those values.
				if (reversed) {
					solidityBit = sprite.getTopSolidBit() & 0xFF;
					secondary = solidityBit != 0x0C;
				}
				var ceiling = checkGlideCeilingDist(solidityBit, secondary, reversed);
				if (ceiling != null && ceiling.distance() < 0) {
					int penetration = (short) -ceiling.distance(); // NEG.W, then BHS
					if (!right && (penetration & 0xFFFF) >= 0x14) {
						pushed |= correctGlideWall(true, solidityBit, secondary);
					} else {
						NativePositionOps.addYPosPreserveSubpixel(sprite,
								ReverseGravity.mirrorYDelta(reversed, penetration));
						if (sprite.getYSpeed() < 0) sprite.setYSpeed((short) 0);
					}
				} else if (sprite.getYSpeed() >= 0) {
					if (!reversed) {
						solidityBit = sprite.getTopSolidBit() & 0xFF;
						secondary = solidityBit != 0x0C;
					}
					landed = correctGlideFloor(solidityBit, secondary, reversed);
				}
			}
			default -> throw new IllegalStateException("Invalid native movement quadrant " + quadrant);
		}

		return (solidityBit << 8) | (secondary ? GLIDE_COLLISION_SECONDARY : 0)
				| (pushed ? GLIDE_COLLISION_PUSH : 0) | (landed ? GLIDE_COLLISION_LAND : 0);
	}

	private boolean correctGlideWall(boolean right, int solidityBit, boolean secondary) {
		var result = com.openggf.physics.GlideWallGrabTerrain
				.glideWallDistance(sprite, right, solidityBit, secondary);
		if (result == null || result.distance() >= 0) return false;
		NativePositionOps.addXPosPreserveSubpixel(sprite, right ? result.distance() : -result.distance());
		sprite.setXSpeed((short) 0);
		return true;
	}

	private boolean correctGlideFloor(int solidityBit, boolean secondary, boolean reversed) {
		var floor = checkGlideFloorDist(sprite.getCentreX(), sprite.getCentreY(),
				sprite.getXRadius(), sprite.getYRadius(), solidityBit, secondary, reversed);
		if (floor == null || floor.distance() >= 0) return false;
		NativePositionOps.addYPosPreserveSubpixel(sprite,
				ReverseGravity.mirrorYDelta(reversed, floor.distance()));
		sprite.setAngle(floor.angle());
		sprite.setYSpeed((short) 0);
		return true;
	}

	private TerrainCheckResult checkGlideCeilingDist(int solidityBit, boolean secondary, boolean reversed) {
		int cx = sprite.getCentreX(), cy = sprite.getCentreY();
		int xr = sprite.getXRadius(), yr = sprite.getYRadius();
		var right = reversed
				? ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(cx + xr, cy + yr, solidityBit, secondary)
				: ObjectTerrainUtils.checkPlayerCeilingDistWithFlipAwareAngle(cx + xr, cy, yr, solidityBit, secondary);
		var left = reversed
				? ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(cx - xr, cy + yr, solidityBit, secondary)
				: ObjectTerrainUtils.checkPlayerCeilingDistWithFlipAwareAngle(cx - xr, cy, yr, solidityBit, secondary);
		if (left == null) return right;
		if (right == null) return left;
		return left.distance() <= right.distance() ? left : right;
	}

	/**
	 * ROM: Sonic_CheckFloor / {@code sub_11FD6} (sonic3k.asm:19875-19927,
	 * 24127-24135). Unlike {@link ObjectTerrainUtils}' single center-point
	 * object probes, the PLAYER floor check probes BOTH foot sensors --
	 * {@code x_pos + x_radius} ("Primary") and {@code x_pos - x_radius}
	 * ("Secondary") -- and keeps whichever found the closer floor (the
	 * smaller/more-negative distance): {@code cmp.w d0,d1; ble.s ...} picks
	 * the secondary (left) sensor's result unless the primary (right) sensor
	 * is strictly closer, in which case it swaps to that one. A center-only
	 * probe is blind to a floor edge under one foot but not the other (e.g. a
	 * staircase lip) and lands several frames late -- reproduced via a
	 * standalone replay of traces/s3k/runs/s3-knux-multibonus-ss/aiz/: at
	 * trace frame 1570 the right-foot sensor already reports floor contact
	 * (distance -4) while the center probe still reports clear air (distance
	 * +22), so {@link #doGlideCollision()}'s prior center-only check missed
	 * the landing for 6 more frames and the resulting position drift
	 * cascaded into a ~1800px trajectory divergence by the end of the
	 * segment.
	 */
	private TerrainCheckResult checkGlideFloorDist(int cx, int cy, int xRad, int yRad) {
		boolean reversed = isReverseGravityActive();
		int topBit = sprite.getTopSolidBit() & 0xFF;
		return checkGlideFloorDist(cx, cy, xRad, yRad,
				reversed ? sprite.getLrbSolidBit() & 0xFF : topBit, topBit != 0x0C, reversed);
	}

	private TerrainCheckResult checkGlideFloorDist(int cx, int cy, int xRad, int yRad,
			int solidityBit, boolean secondaryCollisionPath, boolean reversed) {
		// sub_11FD6 selects Sonic_CheckCeiling under Reverse_gravity_flag.
		// Both feet still compete by signed distance; only the world-facing
		// probe and the final angle change, not the returned distance's sign.
		// Sonic_CheckFloor selects Collision_addr from this player's top bit.
		// Reverse sub_11FD6 keeps its caller's current bit, including inherited TOP.
		var right = reversed
				? ObjectTerrainUtils.checkPlayerCeilingDistWithFlipAwareAngle(
						cx + xRad, cy, yRad, solidityBit, secondaryCollisionPath)
				: ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(
						cx + xRad, cy + yRad, solidityBit, secondaryCollisionPath);
		var left = reversed
				? ObjectTerrainUtils.checkPlayerCeilingDistWithFlipAwareAngle(
						cx - xRad, cy, yRad, solidityBit, secondaryCollisionPath)
				: ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(
						cx - xRad, cy + yRad, solidityBit, secondaryCollisionPath);
		TerrainCheckResult chosen;
		if (left == null) {
			chosen = right;
		} else if (right == null) {
			chosen = left;
		} else {
			chosen = left.distance() <= right.distance() ? left : right;
		}
		if (chosen == null) {
			return null;
		}
		// ROM Sonic_CheckFloor loc_F7F0 (sonic3k.asm:19920-19924): after picking
		// the winning foot sensor, {@code btst #0,d3; beq locret; move.b d2,d3}
		// forces the returned angle to 0 whenever the tile's stored angle byte is
		// odd (bit 0 set). AIZ's flagged/curved landing tile stores angle 0xFF
		// (odd), so the ROM reads floor angle 0x00 there; without this rule the
		// glide land wrote angle 0xFF and the compared field diverged.
		if ((chosen.angle() & 1) != 0) {
			chosen = new TerrainCheckResult(chosen.distance(), (byte) (reversed ? 0x80 : 0), chosen.tileIndex());
		}
		if (reversed) {
			// Sonic_CheckCeiling's odd-angle fallback is $80 before the
			// add.b $40 / neg.b / sub.b $40 wrapper maps it to floor angle 0.
			chosen = new TerrainCheckResult(chosen.distance(),
					(byte) ReverseGravity.mirrorAngle(chosen.angle()), chosen.tileIndex());
		}
		return chosen;
	}

	/**
	 * ROM: Knuckles_Gliding_HitWall (sonic3k.asm:30812-30867).
	 * Transitions to wall climb state when hitting a wall during glide.
	 * @param wasMovingRight the movement direction at the time of wall contact
	 *                       (before x velocity was zeroed by collision)
	 */
	private void glideHitWall(boolean wasMovingRight) {
		boolean suppressed = wallGrabSuppressed();
		if (!suppressed) {
			// Use the saved direction because collision already zeroed xSpeed.
			sprite.setDirection(wasMovingRight ? Direction.RIGHT : Direction.LEFT);
		}

		// Knuckles_BeginClimb / Knuckles_Gliding_HitWall require either two
		// zero wall distances or a ledge within [0, 12). A side collision alone
		// is insufficient: the failure branch keeps inertia/Y speed and falls.
		if (suppressed || !com.openggf.physics.GlideWallGrabTerrain.align(sprite, wasMovingRight,
				sprite.currentGameState().isReverseGravityActive())) {
			// Knuckles_BeginClimb.fail only selects the falling animation;
			// it does not execute Knuckles_LetGoOfWall's explicit cursor writes.
			sprite.setDoubleJumpFlag(2);
			sprite.restoreDefaultRadii();
			sprite.setAbilityMappingFrameControl(false);
			sprite.setForcedAnimationId(resolveGlideAnimation(CanonicalAnimation.GLIDE_DROP, 0x21));
			sprite.setAir(true);
			return;
		}

		int preZeroGroundSpeed = sprite.getGSpeed();
		SuperStateController superState = sprite.getSuperStateController();
		boolean hyperWallImpact = superState != null
				&& superState.triggerPoweredWallImpact(preZeroGroundSpeed);
		if (hyperWallImpact) {
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.THUMP, audioManager);
		} else {
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.GRAB, audioManager);
		}

		// Zero all velocities
		sprite.setGSpeed((short) 0);
		sprite.setXSpeed((short) 0);
		sprite.setYSpeed((short) 0);

		// Enter wall climb state
		sprite.setDoubleJumpFlag(4);
		sprite.setDoubleJumpProperty((byte) 3);  // ROM: double_jump_property = 3

		// Record wall X position
		sprite.setWallClimbX(sprite.getX());
		// Knuckles_BeginClimb stores x_pos into x_sub (s2.asm:38314);
		// S3K Knuckles_Gliding_HitWall uses the same x_pos+2 alias.
		sprite.setSubpixelRaw(sprite.getCentreX() & 0xFFFF, sprite.getYSubpixelRaw());

		// KiS2 Knuckles_BeginClimb.success (lines 38307-38311 of s2.asm at c336fede)
		// and S3K Knuckles_Gliding_HitWall.success (sonic3k.asm:30859-30863)
		// publish direct mapping and script state without changing anim(a0).
		sprite.setAbilityMappingFrameControl(true);
		sprite.setMappingFrame(0xB7);
		sprite.setAnimationTick(0x7F);
		sprite.setAnimationFrameIndex(0);
	}

	// Wall climb boundary checking is now integrated into updateWallClimb()
	// using ObjectTerrainUtils for wall/floor/ceiling probing.

	private void setGlideAnimation() {
		sprite.setPushing(false);
		publishKnucklesGlidePose(sprite, sprite.getDoubleJumpProperty());
	}

	/** ROM: RawAni_Knuckles_GlideTurn (sonic3k.asm:31624-31633) */
	private static final int[] GLIDE_TURN_FRAMES = {
		0xC0, 0xC1, 0xC2, 0xC3, 0xC4, 0xC3, 0xC2, 0xC1
	};

	/**
	 * ROM: Knuckles_Set_Gliding_Animation (sonic3k.asm:31600-31621).
	 * Sets {@code anim(a0)} to $20 (sonic3k.asm:31603: {@code move.w
	 * #($20<<8)|$20,anim(a0) ; and prev_anim}) THEN sets mapping_frame directly
	 * from a lookup table based on glide turn angle -- the mapping_frame write
	 * bypasses the scripted animation system, but the {@code anim} byte itself
	 * is still written and is what a trace's {@code player_animation_id} field
	 * observes.
	 */
	static void publishKnucklesGlidePose(AbstractPlayableSprite sprite, int turnAngle) {
		// Knuckles_DoGlidingAnimation / S3K's equivalent writes anim and prev_anim
		// together, plus the script cursor, before publishing its direct mapping.
		// Retain the forced ID so the velocity resolver preserves that native write.
		int glideAnim = resolveGlideAnimation(sprite, CanonicalAnimation.GLIDE, 0x20);
		sprite.setForcedAnimationId(glideAnim);
		sprite.setAnimationId(glideAnim);
		sprite.getAnimationManager().publishPreviousAnimationId(glideAnim);
		sprite.setAnimationTick(0x20);
		sprite.setAnimationFrameIndex(0);
		// Enable direct mapping frame control (bypasses animation manager)
		sprite.setAbilityMappingFrameControl(true);

		// ROM: bclr #Status_Facing — start facing right
		sprite.setDirection(Direction.RIGHT);

		// Calculate frame index from double_jump_property:
		// ROM: moveq #0,d0; move.b double_jump_property,d0; addi.b #$10,d0; lsr.w #5,d0
		int index = ((turnAngle + 0x10) & 0xFF) >> 5;

		int frame = GLIDE_TURN_FRAMES[index];

		// ROM: If frame == $C4, set facing LEFT and use $C0 with h-flip instead
		if (frame == 0xC4) {
			sprite.setDirection(Direction.LEFT);
			frame = 0xC0;
		}

		sprite.setMappingFrame(frame);
	}

	private int resolveGlideAnimation(CanonicalAnimation canonical, int fallbackId) {
		return resolveGlideAnimation(sprite, canonical, fallbackId);
	}

	private static int resolveGlideAnimation(AbstractPlayableSprite target,
											 CanonicalAnimation canonical, int fallbackId) {
		int resolved = target.resolveAnimationId(canonical);
		return resolved >= 0 ? resolved : fallbackId;
	}

	// ========================================
	// GROUND MOVEMENT
	// ========================================

	/** Sonic_SlopeResist: Apply slope factor when walking (s2.asm:37709) */
	private void doSlopeResist() {
		// ObjSonic_SlopeResist: tst.b oPlayerCharge / bne (Main.asm:1902-1903).
		if (chargeTimer != 0) return;
		applySlopeResistForAngle(sprite.getAngle() & 0xFF, false);
	}

	private boolean applySlopeResistForAngle(int hexAngle, boolean moveByVelocityDelta) {
		short gSpeed = sprite.getGSpeed();

		if (isOnSteepSurface(hexAngle)) {
			return false;
		}

		int slopeEffect = (slopeRunning * TrigLookupTable.sinHex(hexAngle)) >> 8;
		if (gSpeed == 0) {
			// S1/S2 ROM Sonic_SlopeResist (s1disasm/_incObj/01 Sonic.asm:1243-1244,
			// s2.asm:37394-37395) returns unconditionally on
			// `tst.w inertia(a0) / beq.s return_1ADCA` when stationary.
			// S3K Player_SlopeResist (sonic3k.asm:23870-23896) instead branches
			// to loc_11DDC on inertia=0 and applies the force when |force| >= $D,
			// kicking the stationary player into motion on a steep enough slope.
			PlayerMovementRules movementRules = playerMovementRulesOrNull();
			boolean s3kKickAtRest = movementRules != null && movementRules.slopeResistAppliesAtZeroInertia();
			if (!s3kKickAtRest || Math.abs(slopeEffect) < 0x0D) {
				return false;
			}
		}
		short adjustedGSpeed = (short) (gSpeed + slopeEffect);
		if (moveByVelocityDelta) {
			short oldXSpeed = (short) ((gSpeed * TrigLookupTable.cosHex(hexAngle)) >> 8);
			short oldYSpeed = (short) ((gSpeed * TrigLookupTable.sinHex(hexAngle)) >> 8);
			short newXSpeed = (short) ((adjustedGSpeed * TrigLookupTable.cosHex(hexAngle)) >> 8);
			short newYSpeed = (short) ((adjustedGSpeed * TrigLookupTable.sinHex(hexAngle)) >> 8);
			sprite.move((short) (newXSpeed - oldXSpeed), (short) (newYSpeed - oldYSpeed));
			sprite.setXSpeed(newXSpeed);
			sprite.setYSpeed(newYSpeed);
		}
		sprite.setGSpeed(adjustedGSpeed);
		slopeResistAppliedThisFrame = true;
		return true;
	}

	private void applyMissedDetachSlopeResist() {
		if (!sprite.getAir()
				|| slopeResistAppliedThisFrame
				|| sprite.wasPrePhysicsAir()) {
			return;
		}
		int prePhysicsAngle = sprite.getPrePhysicsAngle() & 0xFF;
		if (prePhysicsAngle == (sprite.getAngle() & 0xFF)) {
			return;
		}
		// ROM's walking slope-resist routine runs BEFORE Sonic_Move with the
		// FRAME-START inertia, and `tst.w inertia / beq return` skips the
		// resist entirely when the player was stationary at frame start
		// (S1 Sonic_SlopeResistWalk 01 Sonic.asm:1308-1309; S2 Sonic_SlopeResist
		// s2.asm:37718-37719 / Tails_SlopeResist s2.asm:40620-40621; S3K
		// Player_SlopeResist sonic3k.asm:23870-23871). This replay must observe
		// that same frame-start inertia — using the post-Move inertia here would
		// inject a slope resist ROM never applied (SYZ1 f4431: ROM lands with
		// inertia 0, holds Right, Sonic_Move sets inertia +$C and AngleSpeed
		// yields y_vel=-$A; SlopeRepel then detaches without touching velocity,
		// so the ROM-recorded y_vel stays -$A). The S3K at-rest slope kick
		// (|force| >= $D at inertia 0, sonic3k.asm:23847-23856) is owned by
		// doSlopeResist, which sets slopeResistAppliedThisFrame and short-circuits
		// this path, so the zero-inertia skip below is safe for all three games.
		if (sprite.getPrePhysicsGSpeed() == 0) {
			return;
		}
		// S1/S2/S3K run walking slope resist before SpeedToPos/MoveSprite2 and
		// before AnglePos can detach the player (S1 01 Sonic.asm:283-291,
		// 1246-1263; S2 s2.asm:36464-36477,37703-37723; S3K
		// sonic3k.asm:21656-21666,23861-23896). If engine ground attachment
		// has already switched to air on this final grounded frame, replay the
		// missing pre-move slope step using the frame-start angle and add only
		// the velocity delta that ROM would have moved with this frame.
		applySlopeResistForAngle(prePhysicsAngle, true);
	}

	/** Sonic_Move: Ground input handling, accel/decel, wall collision (s2.asm:36551) */
	private boolean doGroundMove() {
		short gSpeed = sprite.getGSpeed();

		// ROM: _btst #status_secondary.sliding,status_secondary(a0) / _bne.w Obj01_Traction
		// (s2.asm:36224-36225, s1.asm:309-310)
		// When sliding (water slides, wind tunnels), skip ALL input processing and
		// friction — go straight to velocity conversion and wall collision.
		if (sprite.isSliding()) {
			sprite.setGSpeed(gSpeed);
			calculateXYFromGSpeed();
			collisionSystem().resolveGroundWallCollision(FrameCollisionPlan.terrainOnly(), sprite);
			return false;
		}

		short runAccel = sprite.getRunAccel();
		short runDecel = motionMutators == null ? sprite.getRunDecel() : motionMutators.traction(sprite, sprite.getRunDecel());
		short frictionBase = PlayableSpriteInternalAccess.neutralGroundFrictionBase(sprite);
		short friction = motionMutators == null ? frictionBase : motionMutators.traction(sprite, frictionBase);
		short max = sprite.getMax();
		Camera camera = playerCameraBiasController();

		// Move lock - skip input processing but still apply friction
		// ROM: When move_lock is active, branches to Obj01_ResetScr which continues
		// to friction check. It does NOT return early and skip friction.
		boolean moveLockActive = sprite.getMoveLockTimer() > 0;
		boolean directionalPoseAdmitted = false;

		if (moveLockActive) {
			// Sonic_Move tests locktime before any direction or animation write,
			// then Sonic_SlopeRepel decrements it later in the grounded routine.
			// Retain that dispatch decision when the final tick reaches zero so
			// the later animation pass cannot synthesize a state the ROM skipped.
			sprite.getAnimationManager().suppressGroundMovementAnimationForFrame();
			// Camera easing during move lock
			if (timedChargeMovesEnabled()) {
				timedChargeResetScreen(camera);
			} else if (camera != null) {
				camera.easeYBiasToDefault();
			}
		} else {
			// Left input (only when move_lock is not active). Under the timed charge
			// model ObjSonic_MoveGndLeft/Right return at once while oPlayerCharge is
			// armed (Main.asm:1236-1237, 1292-1293).
			if (inputLeft && chargeTimer == 0) {
				if (gSpeed > 0) {
					gSpeed -= runDecel;
					if (gSpeed < 0) gSpeed = (short) -128;
					directionalBrakeReachedZero = gSpeed == 0;
					if (directionalBrakeReachedZero) {
						// MoveLeft has returned to the enclosing standing tail,
						// which writes Wait/Balance after the Stop threshold test.
						// The engine's skid flag represents that threshold branch,
						// so it must not outlive an exact-zero deceleration.
						sprite.setSkidding(false);
					}
					if (shouldTriggerGroundSkid(gSpeed, false)) {
						sprite.setDirection(Direction.RIGHT);
						handleSkid();
						directionalPoseAdmitted = true;
					} else if (sprite.getSkidding()) {
						advanceSkidDustTimer();
					}
				} else {
					sprite.setSkidding(false);
					if (inputRight && sprite.getDirection() != Direction.LEFT) bothHeldFacingFlip();
					sprite.setDirection(Direction.LEFT);
					gSpeed = accelerateLeft(gSpeed, runAccel, max);
					directionalPoseAdmitted = true;
				}
			}

			// Right input (only when move_lock is not active)
			if (inputRight && chargeTimer == 0) {
				if (gSpeed < 0) {
					gSpeed += runDecel;
					// ROM: add.w d4,d0 / bcc.s ... / move.w #$80,d0
					// 68000 carry flag is SET when the unsigned add overflows (e.g.
					// 0xFF80+0x80=0x10000), which happens when the result is zero
					// or positive. BCC (branch if carry clear) is NOT taken, so
					// the reset to 0x80 executes for both gSpeed==0 and gSpeed>0.
					if (gSpeed >= 0) gSpeed = (short) 128;
					if (shouldTriggerGroundSkid(gSpeed, true)) {
						sprite.setDirection(Direction.LEFT);
						handleSkid();
						directionalPoseAdmitted = true;
					} else if (sprite.getSkidding()) {
						advanceSkidDustTimer();
					}
				} else {
					sprite.setSkidding(false);
					if (inputLeft && sprite.getDirection() != Direction.RIGHT) bothHeldFacingFlip();
					sprite.setDirection(Direction.RIGHT);
					gSpeed = accelerateRight(gSpeed, runAccel, max);
					directionalPoseAdmitted = true;
				}
			}

			if (!inputLeft && !inputRight) {
				sprite.setSkidding(false);
			}
			if ((inputLeft || inputRight) && !directionalPoseAdmitted
					&& gSpeed != 0 && chargeTimer == 0) {
				// The opposite-direction deceleration tail returns without writing
				// anim, including the frame it carries inertia across zero.
				sprite.getAnimationManager().suppressGroundMovementAnimationForFrame();
			}

			// Standing still handling (ROM: Sonic_Lookup, Sonic_Duck, Obj01_ResetScr)
			// S1: no delay - camera pans immediately (s1.asm: Sonic_LookUp/Sonic_Duck)
			// S2/S3K: 120-frame (2 second) delay before panning (s2.asm:36402-36405)
			//
			// Edge-balancing suppresses looking up/down. ROM Sonic_Move runs
			// Sonic_Balance BEFORE Sonic_LookUp/Sonic_Duck, and when the player is
			// balancing on a floor or object edge it branches to Sonic_ResetScr
			// ("prevent looking up/down", docs/s1disasm/_incObj/01 Sonic.asm:435-460;
			// the standing-on-object path lines 409-431 reaches .balance -> ResetScr),
			// easing v_lookshift back to $60 instead of running Look/Duck. The engine
			// computes the balance state in updateCrouchState(), which runs AFTER this
			// doGroundMove() look code, so on the FIRST balancing frame (e.g. the frame
			// a hurt-knockback recovery lands the player edge-balancing) the look code
			// read a stale not-balancing state and ducked once (SLZ3 f1167). Compute
			// the current-frame balance predicate HERE, with no lasting side effects:
			// the actual balance state + facing are restored and recomputed at their
			// normal time by updateCrouchState(), so other traces are unaffected.
			if (timedChargeMovesEnabled()) {
				sprite.setGSpeed(gSpeed);
				boolean peelOutReturned = doTimedChargeStandingTail(camera);
				gSpeed = sprite.getGSpeed();
				if (peelOutReturned) {
					// .Peelout ends in rts: no Settle, CalcXYVels or CheckWallCol
					// (Main.asm:1013), so x/y velocity keeps its previous value.
					preFrictionGroundSpeed = gSpeed;
					sprite.getAnimationManager().captureGroundMovementAnimSpeed(gSpeed);
					return false; // .Peelout already writes its own pose.
				}
			} else {
			boolean lookGateActive = isOnFlatGround() && gSpeed == 0;
			boolean balancingNow = lookGateActive && computeCurrentFrameBalancing();
			if (lookGateActive
					&& ((!inputLeft && !inputRight) || directionalBrakeReachedZero)) {
				// ROM clears Status_Push before choosing Wait/Balance/Look/Duck,
				// so a released direction exits the push display even when the
				// standing-on-object balance branch diverts to ResetScr
				// (S1 01 Sonic.asm:327-351; S2 s2.asm:36242-36271;
				// S3K sonic3k.asm:22485-22508).
				sprite.setPushing(false);
			}
			if (lookGateActive && !balancingNow) {
				short lookDelay = sprite.getLookDelayCounter();
				GameRules rules = sprite.getGameRules();
				short lookScrollDelay = rules != null && rules.camera() != null
						? rules.camera().lookScrollDelay()
						: GameRules.SONIC_2.camera().lookScrollDelay();
				// Sonic_Lookup (s2.asm:36729-36756) is Up-first; loc_11276
				// (sonic3k.asm:22650-22677) is Down-first. This belongs to
				// the host's standing Move tail, not donated character abilities.
				boolean downFirst = com.openggf.game.internal.StandingInputPolicy.forHost(
						sprite.currentGameModule()) == com.openggf.game.internal.StandingInputPolicy.DOWN_FIRST;
				if (inputUp && !(inputDown && downFirst)) {
					// ROM: Sonic_Lookup (s2.asm:36398-36409, s1.asm: Sonic_LookUp)
					// Animation is set immediately, camera pan may have delay
					sprite.setLookingUp(true);
					lookDelay++;
					if (camera != null) {
						if (lookDelay >= lookScrollDelay) {
							lookDelay = lookScrollDelay;
							camera.incrementLookUpBias();
						} else {
							// During delay, bias still eases toward default
							camera.easeYBiasToDefault();
						}
					}
				} else if (inputDown) {
					// ROM: Sonic_Duck (s2.asm:36412-36423, s1.asm: Sonic_Duck)
					// Animation (crouching) is handled by updateCrouchState()
					sprite.setLookingUp(false);
					lookDelay++;
					if (camera != null) {
						if (lookDelay >= lookScrollDelay) {
							lookDelay = lookScrollDelay;
							camera.decrementLookDownBias();
						} else {
							// During delay, bias still eases toward default
							camera.easeYBiasToDefault();
						}
					}
				} else {
					// ROM: Obj01_ResetScr (s2.asm:36759-36760)
					sprite.setLookingUp(false);
					lookDelay = 0;
					if (camera != null) {
						camera.easeYBiasToDefault();
					}
				}
				sprite.setLookDelayCounter(lookDelay);
			} else {
				// Not standing still - reset state and ease bias to default
				sprite.setLookingUp(false);
				sprite.setLookDelayCounter((short) 0);
				if (camera != null) {
					camera.easeYBiasToDefault();
				}
			}
			}
		}

		// Snapshot inertia at the ROM `tst.w inertia` point — i.e. before the
		// ground friction below. ROM Sonic_Move/Tails_Move pick the standing-still
		// duck/look-up animation from this pre-friction inertia (S1 _incObj/01
		// Sonic.asm:373, S2 s2.asm:36568/39689) and only afterwards run
		// Obj01_UpdateSpeedOnGround friction (s2.asm:36768-36786). updateCrouchState
		// consumes this so a sidekick whose inertia decays to 0 this frame does not
		// duck a frame early (S2 MCZ1 Tails spindash/jump divergence at f2362).
		preFrictionGroundSpeed = gSpeed;
		sprite.getAnimationManager().captureGroundMovementAnimSpeed((short) gSpeed);

		// Friction
		// Obj01_UpdateSpeedOnGround (s2.asm:36772-36776): the literal Super override was selected before traction.
		if (!inputRawLeft && !inputRawRight) {
			gSpeed = applyFriction(gSpeed, timedChargeSettleUsesFloorProbeD5 ? TIMED_CHARGE_FLOOR_PROBE_D5 : friction);
		}

		if (motionMutators != null) {
			int cruise = motionMutators.cruiseDirection(sprite);
			if (cruise != 0) gSpeed = (short) (cruise > 0 ? Math.min(cruise, gSpeed) : Math.max(cruise, gSpeed));
		}
		sprite.setGSpeed(gSpeed);
		calculateXYFromGSpeed();
		collisionSystem().resolveGroundWallCollision(FrameCollisionPlan.terrainOnly(), sprite);
		clearFacingFlipPushAfterGroundWallCollision();
		return directionalPoseAdmitted;
	}

	/** Sonic_Roll / SonicKnux_Roll: Check if should start rolling.
	 *  S2: s2.asm:36954 (threshold 0x80). S3K: sonic3k.asm:23258 (threshold 0x100). */
	private void doCheckStartRoll() {
		short gSpeed = sprite.getGSpeed();

		// ROM S3K: sub_108E6 returns immediately when status_secondary bit 7
		// is set, so slide terrain cannot enter the manual down-roll path.
		if (sprite.isSliding()) return;

		// S3K uses movingCrouchThreshold ($100) as the roll speed threshold;
		// below that speed, down enters crouch (handled in updateCrouchState).
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		int movingCrouchThreshold = movementRules == null ? 0 : movementRules.groundPose().movingCrouchThreshold();
		// Player_ChkWalk (sonic3k.asm:23281-23285) and Tails' loc_14FAA
		// (sonic3k.asm:28521-28525) clear Duck when Down and both horizontal
		// buttons are clear. Roll owns this write even on a slope or during move_lock.
		if (movingCrouchThreshold > 0 && !inputDown && !inputRawLeft && !inputRawRight
				&& sprite.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile
				&& profile.getDuckAnimId() >= 0 && sprite.getAnimationId() == profile.getDuckAnimId()
				&& profile.getWalkAnimId() >= 0) {
			sprite.setAnimationId(profile.getWalkAnimId());
		}
		int rollThreshold = movingCrouchThreshold > 0 ? movingCrouchThreshold : minStartRollSpeed;
		if (Math.abs(gSpeed) < rollThreshold) return;
		// ROM roll-entry tests the held controller bits directly, not the
		// move_lock-filtered left/right movement inputs. In S3K, move_lock only
		// gates Tails_InputAcceleration_Path (sonic3k.asm:27836-27837);
		// Tails_Roll still runs afterward and tests Ctrl_2_held_logical directly
		// for left/right/down (sonic3k.asm:27563-27564,28501-28512). S1/S2 use the same
		// held-left/right roll gate (docs/s1disasm/_incObj/01 Sonic.asm:
		// 899-902; docs/s2disasm/s2.asm:36960-36963,39939-39942).
		boolean requestedRoll = motionMutators != null && motionMutators.requestsRoll(sprite);
		if (!requestedRoll && (inputLeft || inputRight || inputRawLeft || inputRawRight)) return;
		if (!requestedRoll && !inputDown) return;
		if (sprite.getAir()) return;
		if (sprite.getRolling()) {
			// ObjSonic_StartRoll's already-rolling branch still runs .SetRollAnim's
			// speed floor (Main.asm:1745-1747, 1765-1774).
			if (rollEntryRaisesForwardSpeed()) applyRollEntrySpeedFloor();
			return;
		}
		enterRoll();
	}

	/**
	 * Sonic CD's {@code ObjSonic_StartRoll} as the stage routines reach it from a roll
	 * tunnel chunk ({@code jmp ObjSonic_StartRoll}, scddisasm src/Level/_Objects/Sonic/
	 * Main.asm:2594-2603). Already rolling, only {@code .SetRollAnim}'s Roll write and
	 * speed floor run; otherwise the full roll entry (Main.asm:1744-1777). The ROM
	 * calls it without an air test, so neither does this.
	 */
	@EngineOnly
	public void startRollFromStageChunk() {
		if (!sprite.getRolling()) {
			enterRoll(false); // The stage routine owns any tunnel sound before this jump.
			return;
		}
		int roll = sprite.resolveAnimationId(CanonicalAnimation.ROLL);
		if (roll >= 0) sprite.setAnimationId(roll);
		if (rollEntryRaisesForwardSpeed()) applyRollEntrySpeedFloor();
	}

	/** The roll-entry body shared by the down-roll check and the timed spin dash start. */
	private void enterRoll() {
		enterRoll(true);
	}

	private void enterRoll(boolean playSound) {
		short preRollCentreX = sprite.getCentreX();
		short preRollCentreY = sprite.getCentreY();
		sprite.setRolling(true);
		PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
		if (animationRules != null && animationRules.animationChangeClearsPush()) {
			// Tails_Roll/SonicKnux_Roll write anim=#2 on roll entry
			// (sonic3k.asm:23294-23299,28534-28540). Animate_Tails/
			// Animate_Sonic later clears Status_Push when anim != prev_anim
			// (sonic3k.asm:29399-29404,29721-29726); the engine writes the
			// roll animation inside setRolling(), so clear the same status bit
			// at the movement transition.
			sprite.setPushing(false);
		}
		// ROM roll entry writes y_radius/x_radius and y_pos only; x_pos is not
		// modified in S1/S2/S3K (S1 01 Sonic.asm:1095-1099;
		// S2 s2.asm:37003-37008; S3K SonicKnux_Roll sonic3k.asm:23294-23299,
		// Tails_Roll sonic3k.asm:28534-28540). Preserve ROM centre X when the
		// engine's top-left sprite box changes width on wall modes.
		sprite.setCentreXPreserveSubpixel(preRollCentreX);
		// Player_DoRoll: addq.w #5,y_pos, and subi.w #2*5 under Reverse_gravity_flag
		// (sonic3k.asm:23298-23303; Tails loc_14FC4 :28540 with +1/-1).
		applyRollRadiusShift(preRollCentreY, true);
		if (playSound) {
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.ROLLING, audioManager);
		}

		if (rollEntryRaisesForwardSpeed()) {
			applyRollEntrySpeedFloor();
		} else if (sprite.getGSpeed() == 0) {
			sprite.setGSpeed((short) 0x200);
		}
	}

	private boolean rollEntryRaisesForwardSpeed() {
		PlayerCapabilityRules rules = playerCapabilityRulesOrNull();
		if (rules == null || !rules.rollEntryRaisesForwardSpeedToMinimum()) return false;
		PlayerStageRoutines routines = stageRoutinesOrNull();
		return routines == null || routines.rollEntrySpeedFloor(sprite);
	}

	/**
	 * ObjSonic_StartRoll .SetRollAnim: tst.w / bmi.s .End / cmpi.w #$200 / bcc.s .End /
	 * move.w #$200 (Main.asm:1767-1774). A leftward speed is left alone.
	 */
	private void applyRollEntrySpeedFloor() {
		short gSpeed = sprite.getGSpeed();
		if (gSpeed >= 0 && gSpeed < 0x200) {
			sprite.setGSpeed((short) 0x200);
		}
	}

	/**
	 * Sonic CD ObjSonic_MdAir (scddisasm src/Level/_Objects/Sonic/Main.asm:713-721):
	 * in the un-rolled air mode, a player that is not rising and not in the bubble
	 * animation returns to Walk. The ROM's wind-tunnel test has no engine owner yet;
	 * the wind tunnel object that sets windTunnelFlag must gate this when it lands.
	 */
	private void applyFallingAirWalkReset() {
		PlayerAnimationRules rules = playerAnimationRulesOrNull();
		if (rules == null || !rules.fallingAirStateRestoresWalk()
				|| sprite.getRolling() || sprite.isHurt() || sprite.getDead()
				|| sprite.getYSpeed() < 0) {
			return;
		}
		if (sprite.getAnimationId() == sprite.resolveAnimationId(CanonicalAnimation.GET_AIR)) {
			return;
		}
		PlayerStageRoutines routines = stageRoutinesOrNull();
		if (routines != null && routines.holdsFallingAirAnimation(sprite)) {
			return;
		}
		int walk = sprite.resolveAnimationId(CanonicalAnimation.WALK);
		if (walk >= 0) {
			sprite.setAnimationId(walk);
		}
	}

	// ========================================
	// TIMED CHARGE MODEL (Sonic CD)
	// ========================================

	// Called only for timed moves. A native host also issues the stop on every idle
	// frame. A borrowed stop would take a music channel even with no charge to end.
	private boolean borrowedTimedCharge() {
		GameModule host = sprite.currentGameModule();
		return host != null && !host.getPolicies().rules().playerCapability().timedChargeMoves();
	}

	private void stopStandingChargeSound() {
		if (!borrowedTimedCharge() && !com.openggf.game.CrossGameFeatureProvider.isActive()) {
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.CHARGE_STOP, audioManager);
		} else if (chargeTimer != 0) {
			com.openggf.sprites.playable.PlayerAbilityAudio.stopCharge(sprite);
		}
	}

	private boolean timedChargeMovesEnabled() {
		PlayerCapabilityRules rules = playerCapabilityRulesOrNull();
		return rules != null && rules.timedChargeMoves();
	}

	/**
	 * ObjSonic entry: once armed, oPlayerCharge advances every frame in every routine
	 * and caps at 45 while rolling (spin dash) or 30 otherwise (peel-out)
	 * (scddisasm src/Level/_Objects/Sonic/Main.asm:69-86).
	 */
	private void advanceTimedCharge() {
		if (chargeTimer == 0) return;
		int cap = sprite.getRolling() ? TIMED_SPINDASH_FULL : TIMED_PEELOUT_FULL;
		chargeTimer = Math.min(chargeTimer + 1, cap);
	}

	/**
	 * ObjSonic_CheckJump: no jump while charging, and none while Up or Down is held at
	 * rest, leaving that A/B/C press to the charge start (Main.asm:1779-1791).
	 */
	private boolean timedChargeBlocksJump() {
		if (chargeTimer != 0) return true;
		return timedChargeMovesEnabled() && (inputUp || inputDown) && sprite.getGSpeed() == 0;
	}

	/**
	 * Charge speed step shared by .Peelout and .Spindash: add {@code step} toward the
	 * facing and cap at twice top speed, or 1.5x with speed shoes (Main.asm:984-1014,
	 * 1366-1395). Byte/word arithmetic as assembled: asl.w doubles the word.
	 */
	private short timedChargeStep(short gSpeed, int step) {
		int top = sprite.getMax();
		short max = (short) (top << 1);
		if (sprite.hasSpeedShoes()) {
			max = (short) (max - (((short) top) >> 1));
		}
		boolean left = sprite.getDirection() == Direction.LEFT;
		short increment = (short) (left ? -step : step);
		if (left) max = (short) -max;
		short charged = (short) (gSpeed + increment);
		if (left ? charged < max : charged > max) {
			charged = max;
		}
		return charged;
	}

	/**
	 * ObjSonic_MoveGround's standing tail under the timed charge model, from the
	 * firm-ground test to .Settle (Main.asm:860-1120). Returns true only at .Peelout's
	 * rts, which skips Settle, CalcXYVels and CheckWallCol.
	 */
	private boolean doTimedChargeStandingTail(Camera camera) {
		short gSpeed = sprite.getGSpeed();
		if (!isOnFlatGround() || (gSpeed != 0 && chargeTimer == 0)) {
			sprite.setLookingUp(false);
			timedChargeResetScreen(camera);
			return false;
		}
		if (gSpeed == 0) {
			sprite.setPushing(false); // .Stand
		}
		// .CheckBalance off an object calls ObjGetFloorDist (.BalanceGround), whose
		// moveq #$D,d5 is still in d5 when this tail reaches .Settle.
		timedChargeSettleUsesFloorProbeD5 = !sprite.isOnObject();
		PlayerStageRoutines standing = sprite.isOnObject() ? stageRoutinesOrNull() : null;
		if (standing != null && standing.standingObjectHoldsWalk(sprite)) {
			// .CheckBalance: the object stood on writes Walk and branches to .ResetScreen,
			// past the balance and the look/charge checks (Main.asm:884-888).
			int walk = sprite.resolveAnimationId(CanonicalAnimation.WALK);
			if (walk >= 0) sprite.setAnimationId(walk);
			sprite.getAnimationManager().suppressGroundMovementAnimationForFrame();
			sprite.setLookingUp(false);
			timedChargeResetScreen(camera);
			return false;
		}
		// .BalanceGround: ObjGetFloorDist at the centre >= $C plays FM_CHARGESTOP and
		// clears the charge and the ground speed before the tilt bytes choose a pose; with
		// neither tilt byte 3 it goes on to .CheckCharge. The object-edge path does neither
		// (Main.asm:902-911, 913-923; src/objects/player.asm:855-863). WWZ's has neither.
		PlayerStageRoutines routines = stageRoutinesOrNull();
		if (!sprite.isOnObject() && (routines == null || routines.balanceCancelsTimedCharge(sprite))
				&& terrainCentreOverLedge()) {
			stopStandingChargeSound();
			chargeTimer = 0;
			sprite.setGSpeed((short) 0);
		}
		// This tail has already applied the native gate (no ground speed, or a charge held):
		// a held Left/Right reaches .CheckBalance here, unlike Sonic 1's Sonic_Move, where
		// MoveLeft/MoveRight leave inertia that skips it (Main.asm:860-866).
		if (computeCurrentFrameBalancing(false)) {
			sprite.setLookingUp(false);
			timedChargeResetScreen(camera);
			return false;
		}

		// .CheckCharge: advance the double-tap timer, which expires when the nibble
		// carries into bit 4 (andi.b #$CF).
		if ((lookMode & LOOK_TIMER_MASK) != 0) {
			lookMode = (lookMode + 1) & 0xCF;
		}
		if ((lookMode & LOOK_UP_SHIFT_FLAG) != 0) {
			// .LookUp
			if (inputUp) {
				sprite.setLookingUp(true);
				if (camera != null) camera.incrementLookUpBias();
				return false;
			}
			return timedChargeCheckForSpindash(camera);
		}
		if ((lookMode & LOOK_DOWN_SHIFT_FLAG) != 0 || inputDown) {
			return timedChargeCheckForSpindash(camera);
		}
		lookMode &= LOOK_TIMER_MASK;
		if (inputUpPress) {
			// A second Up press inside the window shifts the view; the first arms it.
			lookMode = lookMode != 0 ? lookMode | LOOK_UP_SHIFT_FLAG : 1;
			sprite.setLookingUp(false);
			return false;
		}
		// .CheckUpHeld
		if (inputUp) {
			sprite.setLookingUp(true);
			if (chargeTimer != 0) {
				// .Peelout: move.b #0,oAnim(a0) replaces the look-up write.
				sprite.setLookingUp(false);
				int walk = sprite.resolveAnimationId(CanonicalAnimation.WALK);
				if (walk >= 0) sprite.setAnimationId(walk);
				sprite.setGSpeed(timedChargeStep(sprite.getGSpeed(), TIMED_PEELOUT_STEP));
				return true;
			}
			if (inputJumpPress && !CutsceneControl.active(sprite)) {
				// .CheckStartCharge
				chargeTimer = 1;
				com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_CHARGE, audioManager);
			}
			return false;
		}
		sprite.setLookingUp(false);
		// .CheckUnleashPeelout
		if (chargeTimer == TIMED_PEELOUT_FULL) {
			chargeTimer = 0;
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_RELEASE, audioManager);
			timedChargeResetScreen(camera);
			return false;
		}
		stopStandingChargeSound(); // FM_CHARGESTOP (Main.asm:1033)
		chargeTimer = 0;
		sprite.setGSpeed((short) 0);
		return timedChargeCheckForSpindash(camera);
	}

	/** .CheckForSpindash / .CheckSpindash / .Duck (Main.asm:1066-1121). */
	private boolean timedChargeCheckForSpindash(Camera camera) {
		sprite.setLookingUp(false);
		if ((lookMode & LOOK_DOWN_SHIFT_FLAG) != 0) {
			// .Duck
			if (!inputDown) {
				timedChargeResetScreen(camera);
				return false;
			}
			timedChargeDuckWritten = true;
			if (camera != null) camera.decrementLookDownBias();
			return false;
		}
		lookMode &= LOOK_TIMER_MASK;
		if (inputDownPress) {
			lookMode = lookMode != 0 ? lookMode | LOOK_DOWN_SHIFT_FLAG : 1;
			return false;
		}
		if (!inputDown) {
			timedChargeResetScreen(camera);
			return false;
		}
		timedChargeDuckWritten = true;
		if (chargeTimer == 0 && inputJumpPress && !CutsceneControl.active(sprite)) {
			// Arm the spin dash: $16 toward the facing, then ObjSonic_StartRoll.
			chargeTimer = 1;
			sprite.setGSpeed(sprite.getDirection() == Direction.LEFT
					? (short) -TIMED_SPINDASH_START_SPEED : TIMED_SPINDASH_START_SPEED);
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_CHARGE, audioManager);
			enterRoll();
		}
		return false;
	}

	/**
	 * .ResetScreen: at the centred view an expired double-tap timer clears the look
	 * flags; otherwise the view eases back toward $60 (Main.asm:1122-1136).
	 */
	private void timedChargeResetScreen(Camera camera) {
		if (camera == null) return;
		if (camera.getYPosBias() == Camera.getDefaultYBias()) {
			if ((lookMode & LOOK_TIMER_MASK) == 0) lookMode = 0;
		} else {
			camera.easeYBiasToDefault();
		}
	}

	/** Sonic_RollRepel: Apply rolling slope factor 80/20 (s2.asm:37742) */
	private void doRollRepel() {
		// ObjSonic_SlopeResistRoll: tst.b oPlayerCharge / bne (Main.asm:1936-1937).
		if (chargeTimer != 0) return;
		int hexAngle = sprite.getAngle() & 0xFF;
		short gSpeed = sprite.getGSpeed();

		if (isOnSteepSurface(hexAngle)) return;

		// ROM uses $50 (80) base factor, reduced to $50 >> 2 (20) when going uphill
		boolean goingDownhill = (gSpeed >= 0) == (TrigLookupTable.sinHex(hexAngle) >= 0);
		int slopeFactor = goingDownhill ? slopeRollingDown : slopeRollingUp;
		int slopeEffect = (slopeFactor * TrigLookupTable.sinHex(hexAngle)) >> 8;

		sprite.setGSpeed((short) (gSpeed + slopeEffect));
	}


	/**
	 * The {@code y_pos} write that follows a roll or unroll radius change.
	 *
	 * <p>Upright the engine expresses the ROM's centre move as a top-left shift, because
	 * changing the rolling state also changes the sprite box height; {@code
	 * getRollHeightAdjustment()} returns the full height difference for exactly that reason.
	 * Under {@code Reverse_gravity_flag} the ROM negates the <em>centre</em> delta —
	 * {@code Player_DoRoll} {@code addq.w #5} then {@code subi.w #2*5} (sonic3k.asm:23298-23303),
	 * {@code loc_11578}'s {@code neg.w d0} (:23021-23026), {@code loc_11C5E} (:23732-23737),
	 * {@code loc_12246} (:24466) and the Tails and Knuckles twins — so negating the top-left
	 * helper would move the centre by twice the ROM's amount. Write the mirrored centre instead,
	 * which is the form {@code PlayableHurtRadiusTransition} already uses for
	 * {@code Player_TouchFloor}.
	 *
	 * @param centreYBefore the ROM {@code y_pos} before the radius change
	 * @param enteringRoll true at the sites that shrink the radius, false at those that restore it
	 */
	private void applyRollRadiusShift(int centreYBefore, boolean enteringRoll) {
		GameStateManager state = gameState();
		if (state != null && state.isReverseGravityActive()) {
			int radiusShift = sprite.getStandYRadius() - sprite.getRollYRadius();
			int uprightCentreDelta = enteringRoll ? radiusShift : -radiusShift;
			sprite.setCentreYPreserveSubpixel((short) (centreYBefore - uprightCentreDelta));
			return;
		}
		short shift = sprite.getRollHeightAdjustment();
		sprite.setY((short) (sprite.getY() + (enteringRoll ? shift : -shift)));
	}

	/** Sonic_RollSpeed: Roll deceleration and velocity conversion (s2.asm:37009) */
	private void doRollSpeed() {
		short gSpeed = sprite.getGSpeed();
		Camera camera = playerCameraBiasController();
		GameRules rules = sprite.getGameRules();
		// FixBugs=0: Sonic_AngledRollSpeed (_incObj/01 Sonic.asm:829-842) omits
		// recentering; the fixed branch adds the reset that S2/S3K always run.
		if (camera != null && (rules == null || rules.camera() == null
				|| rules.camera().groundedRollRecentersCameraBias())) {
			camera.easeYBiasToDefault();
		}

		// ROM: tst.b spin_dash_flag(a0) / bmi.w loc_115C6 (sonic3k.asm:23037-23038)
		// When pinballSpeedLock is set (spin_dash_flag bit 7 = 0x81), skip input,
		// friction, and deceleration — go straight to velocity conversion.
		// Speed is only modified by slope gravity (Player_RollRepel, called before this).
		if (sprite.getPinballSpeedLock()) {
			convertRollVelocity(gSpeed);
			return;
		}

		// ROM: tst.b (f_slidemode).w / bne.w loc_131CC (s1.asm:602-603)
		// When sliding, skip input and friction — go straight to velocity conversion.
		if (sprite.isSliding()) {
			convertRollVelocity(gSpeed);
			return;
		}

		boolean objectPreservedRollStop = sprite.shouldPreserveRollingOnNextRollStop();
		boolean skipControlledRollInput = sprite.consumeObjectPreservedRollBoostFollowup();
		boolean skipObjectPreservedRollInput = sprite.consumeObjectPreservedRollWallProbe();
		boolean objectPreservedVelocityCarry = sprite.shouldApplyObjectPreservedRollVelocityCarry();
		boolean inputAllowed = sprite.getMoveLockTimer() == 0
				&& !skipControlledRollInput
				&& !skipObjectPreservedRollInput;
		if (objectPreservedVelocityCarry
				&& objectPreservedRollStop
				&& sprite.getRolling()
				&& !sprite.getAir()
				&& gSpeed == 0
				&& sprite.getXSpeed() != 0) {
			int carriedXSpeed = Math.max(-0x1000, Math.min(0x1000, sprite.getXSpeed()));
			sprite.setXSpeed((short) carriedXSpeed);
			sprite.setYSpeed((short) 0);
			return;
		}
		if (objectPreservedVelocityCarry) {
			sprite.clearObjectPreservedRollVelocityCarry();
		}

		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		short rollDecel = (short) 0x20;
		// ASSEMBLY FLAG: fixBugs (docs/s2disasm/s2.asm:27), 0 in the shipped ROM.
		// THE ENGINE IMPLEMENTS THE SHIPPED (UN-FIXED) BRANCH for Tails_RollSpeed:
		// s2.asm:40037-40040 keeps the outdated Sonic-1 form
		//   move.w (Tails_deceleration).w,d4 / asr.w #2,d4
		// so Tails' controlled roll deceleration is decel>>2 -- $20 on land
		// ($80>>2) but only $10 underwater ($40>>2), which is why the disassembly
		// notes Tails is "much worse at this than Sonic when underwater". With
		// fixBugs = 1 the two lines become move.w #$20,d4, matching
		// Sonic_RollSpeed. Sonic 2's Sonic_RollSpeed and *both* S3K routines
		// (sonic3k.asm:22969, :28218) are unconditionally flat $20; S1's single
		// Sonic_RollSpeed uses the >>2 form for its only character.
		boolean tailsOutdatedControlledRollDecel = movementRules != null
				&& movementRules.tailsRollSpeedUsesEffectiveDecelQuarter()
				&& sprite.usesTailsRollSpeedRoutine();
		if (tailsOutdatedControlledRollDecel
				|| movementRules != null && movementRules.rollControlledDecelUsesEffectiveDecelQuarter()) {
			// S1 Sonic_RollSpeed derives d4 from v_sonspeeddec >> 2, so the
			// underwater value is $40 >> 2 = $10. S2 Sonic / S3K hardcode $20.
			rollDecel = (short) (sprite.getRunDecel() >> 2);
		}
		if (inputAllowed && inputLeft) {
			if (gSpeed > 0) {
				// ROM Sonic_RollLeft.changeddirection: sub.w d4,d0 / bcc / move.w #-$80.
				// The subtraction borrows (carry set) only when the result is strictly
				// negative, so a result of exactly 0 stays 0 (s1:01 Sonic.asm:871-878;
				// s2.asm:37119-37124; sonic3k.asm sub_11608 loc_1161E).
				gSpeed -= rollDecel;
				if (gSpeed < 0) gSpeed = (short) -128;
			} else {
				sprite.setDirection(Direction.LEFT);
				publishDirectionalRollAnimation();
			}
		}
		if (inputAllowed && inputRight) {
			if (gSpeed < 0) {
				// ROM Sonic_RollRight.changedirection: add.w d4,d0 / bcc / move.w #$80.
				// The addition carries (carry set) when the result is >= 0, so a result
				// of exactly 0 clamps to +$80 -- unlike the leftward sub-borrow case
				// above (s1:01 Sonic.asm:895-899; s2.asm:37141-37146;
				// sonic3k.asm sub_1162C loc_11640).
				gSpeed += rollDecel;
				if (gSpeed >= 0) gSpeed = (short) 128;
			} else {
				sprite.setDirection(Direction.RIGHT);
				publishDirectionalRollAnimation();
			}
		}

		if (chargeTimer != 0) {
			// ObjSonic_MoveRoll .Spindash (Main.asm:1366-1427).
			PlayerStageRoutines routines = stageRoutinesOrNull();
			gSpeed = timedChargeStep(gSpeed, routines == null ? TIMED_SPINDASH_STEP
					: routines.timedSpindashStep(sprite, TIMED_SPINDASH_STEP));
			if (inputDown) {
				// Still holding Down: rts before Settle, CalcXYVels and CheckWallCol.
				sprite.setGSpeed(gSpeed);
				return;
			}
			if (chargeTimer != TIMED_SPINDASH_FULL) {
				// .ChargeNotFull: stop charging, zero every velocity, .StopRolling.
				stopStandingChargeSound(); // FM_CHARGESTOP (Main.asm:1413)
				chargeTimer = 0;
				sprite.setGSpeed((short) 0);
				sprite.setXSpeed((short) 0);
				sprite.setYSpeed((short) 0);
				short stopCentreX = sprite.getCentreX();
				short stopCentreY = sprite.getCentreY();
				boolean rollRadiiApplied = sprite.getYRadius() != sprite.getStandYRadius();
				sprite.setRolling(false);
				sprite.setCentreXPreserveSubpixel(stopCentreX);
				if (rollRadiiApplied) {
					applyRollRadiusShift(stopCentreY, false);
				} else {
					sprite.setCentreYPreserveSubpixel(stopCentreY);
				}
				applyRollStopAnimationChange();
				convertRollVelocity((short) 0);
				return;
			}
			// Full charge: release toward the facing with MoveRollRight/Left, then Settle.
			chargeTimer = 0;
			releasedTimedDash = true;
			com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SPINDASH_RELEASE, audioManager);
			com.openggf.game.mutators.PlayableAudioEvents.spindashReleased(sprite);
			if (sprite.getDirection() == Direction.LEFT) {
				if (gSpeed > 0) {
					gSpeed -= rollDecel;
					if (gSpeed < 0) gSpeed = (short) -128;
				} else {
					publishDirectionalRollAnimation();
				}
			} else if (gSpeed < 0) {
				gSpeed += rollDecel;
				if (gSpeed >= 0) gSpeed = (short) 128;
			} else {
				publishDirectionalRollAnimation();
			}
		}

		// Natural deceleration
		if (gSpeed != 0) {
			// Sonic_RollSpeed (sonic3k.asm:22959-22966) and Tails_RollSpeed
			// replace acceleration/2 with $06 for powered forms, including Hyper.
			short naturalDecel = sprite.isSuperSonic() && movementRules != null
					&& movementRules.poweredRollFriction() != 0
					? movementRules.poweredRollFriction() : (short) (sprite.getRunAccel() / 2);
			gSpeed = applyFriction(gSpeed, naturalDecel);
		}

		// Stop rolling check. S1/S2 wait for inertia to reach zero; S3K compares
		// abs(ground_vel) against min_roll_speed ($80) and unrolls below it.
		// Refs: s1disasm/_incObj/01 Sonic.asm:760-768; s2.asm:37046-37055,
		// 40072-40081; sonic3k.asm:23006-23021,28256-28271.
		boolean stopRolling = movementRules != null && movementRules.rollStopsBelowMinimumSpeed()
				? Math.abs(gSpeed) < minRollSpeed
				: gSpeed == 0;
		if (stopRolling) {
			if (com.openggf.game.mode.ControlledFrameRuntime.retainRolling(sprite)) {
				// Controlled rolling retains zero inertia; native pinball keeps its ROM boost.
			} else if (sprite.getPinballMode()) {
				gSpeed = (short) (sprite.getDirection() == Direction.LEFT ? -0x400 : 0x400);
			} else if (objectPreservedRollStop) {
				// Object-scoped ROM handoff: S2 Obj85 leaves Tails curled in
				// the CNZ stopper chamber. The following zero-inertia roll-stop
				// decision must not apply the generic unroll/Y-radius change;
				// when the later positive handoff appears, the next frame's wall
				// probe can turn it into the chamber push (s2.asm:39716-39745,
				// 39481-39507).
				if (inputRight) {
					gSpeed = 0x400;
					sprite.markObjectPreservedRollBoostFollowup();
				}
			} else {
				// ObjSonic_MoveRoll .CheckStopRoll (Sonic/Main.asm:1463-1468).
				com.openggf.sprites.playable.PlayerAbilityAudio.nativeRollStop(sprite, audioManager);
				restoreStandingBoxAfterRoll();
				applyRollStopAnimationChange();
			}
		}

		sprite.setGSpeed(gSpeed);
		convertRollVelocity(gSpeed);
		if (skipControlledRollInput) {
			sprite.markObjectPreservedRollWallProbe();
		}
	}

	/** A paused solid cannot carry or release its rider. Stop without running Move or RollSpeed. */
	void standOnPausedSupport() {
		sprite.setGSpeed((short) 0);
		sprite.setXSpeed((short) 0);
		sprite.setYSpeed((short) 0);
		sprite.setMovementInputActive(false);
		sprite.setSkidding(false);
		sprite.setCrouching(false);
		sprite.setLookingUp(false);
		sprite.setPushing(false);
		sprite.setBalanceState(0);
		if (sprite.getRolling()) {
			restoreStandingBoxAfterRoll();
		}
		// Replace the last Move speed snapshot as well as the animation byte.
		applyRollStopAnimationChange();
	}

	private void restoreStandingBoxAfterRoll() {
		// ROM roll-stop writes y_radius/x_radius and y_pos only; x_pos is
		// unchanged (sonic3k.asm:23013-23021). On wall modes the engine
		// represents the radius change by widening the top-left sprite box,
		// so preserve the native centre X across that representation change.
		short preRollStopCentreX = sprite.getCentreX();
		short preRollStopCentreY = sprite.getCentreY();
		// The ROM adds y_radius - default_y_radius to y_pos (sonic3k.asm loc_11578).
		// A roll status set without the roll radii (e.g. the HPZ/SSZ teleporter's
		// bset #Status_Roll) therefore unrolls with no Y change.
		boolean rollRadiiApplied = sprite.getYRadius() != sprite.getStandYRadius();
		sprite.setRolling(false);
		sprite.setCentreXPreserveSubpixel(preRollStopCentreX);
		if (rollRadiiApplied) {
			// loc_11578 puts y_radius - default_y_radius in d0 and negates it
			// under Reverse_gravity_flag before add.w d0,y_pos.
			applyRollRadiusShift(preRollStopCentreY, false);
		} else {
			sprite.setCentreYPreserveSubpixel(preRollStopCentreY);
		}
	}

	private void applyRollStopAnimationChange() {
		SpriteAnimationProfile profile = sprite.getAnimationProfile();
		if (!(profile instanceof ScriptedVelocityAnimationProfile velocityProfile)) {
			return;
		}
		int idleAnimId = velocityProfile.getIdleAnimId();
		// A frame that began in rolling ground mode has no normal-ground Move
		// snapshot. Preserve RollSpeed's explicit Wait write so held input cannot
		// replace it. Do not apply this to an air-start frame that lands: the ROM
		// dispatches that through air mode and ResetOnFloor writes Walk instead.
		if (!sprite.wasPrePhysicsAir()) {
			sprite.getAnimationManager().captureGroundMovementAnimSpeed((short) 0);
		}
		if (sprite.getAnimationId() == idleAnimId) {
			return;
		}
		// No Status_Push write here. The ROM roll-stop block writes only the
		// rolling bit, the radii, anim and y_pos -- S3K Sonic_RollSpeed
		// (sonic3k.asm:23014-23025), Tails_RollSpeed (sonic3k.asm:28256-28271),
		// S2 Sonic_CheckRollStop (s2.asm:37051-37061). Status_Push is cleared by
		// Animate_Sonic/Animate_Tails on anim != prev_anim
		// (sonic3k.asm:29399-29404,29721-29726; s2.asm:38033-38038,40879-40884),
		// which run AFTER Sonic_RecordPos in Obj01_Control
		// (sonic3k.asm:22031-22058). Clearing here would put a push-free byte
		// into the follower history ring one routine early.
		sprite.setAnimationId(idleAnimId);
	}

	/**
	 * Converts ground_vel to x_vel/y_vel using angle, caps x_vel to ±0x1000,
	 * then resolves ground wall collision.
	 * ROM: loc_115C6 (sonic3k.asm lines 23048-23066).
	 */
	private void convertRollVelocity(short gSpeed) {
		projectRollVelocity(gSpeed);
		collisionSystem().resolveGroundWallCollision(FrameCollisionPlan.terrainOnly(), sprite);
	}

	private void projectRollVelocity(short gSpeed) {
		int hexAngle = sprite.getAngle() & 0xFF;
		short xVel = (short) ((gSpeed * TrigLookupTable.cosHex(hexAngle)) >> 8);
		short yVel = (short) ((gSpeed * TrigLookupTable.sinHex(hexAngle)) >> 8);
		xVel = (short) Math.max(-0x1000, Math.min(0x1000, xVel));
		sprite.setXSpeed(xVel);
		sprite.setYSpeed(yVel);
	}

	// ========================================
	// AIR MOVEMENT
	// ========================================

	/** Sonic_ChgJumpDir: Air control and drag (s2.asm:37158) */
	private void doChgJumpDir() {
		doChgJumpDir(false);
	}

	private void doChgJumpDir(boolean nativeGlideCameraBias) {
		// Sonic CD ObjSonic_MoveAir returns before steering, the camera reset and air
		// drag while the stage locks the first 3D-ramp launch (Main.asm:1566-1576).
		PlayerStageRoutines stageRoutines = stageRoutinesOrNull();
		if (!nativeGlideCameraBias && stageRoutines != null && stageRoutines.freezesAirMovement(sprite)) {
			return;
		}
		short xSpeed = sprite.getXSpeed();
		short ySpeed = sprite.getYSpeed();
		short runAccel = sprite.getRunAccel();
		short max = sprite.getMax();

		// Air control (skip if rolling jump)
		// S1/S2 (s1:01 Sonic.asm:736-750, s2.asm:36826-36840): unconditional cap at max.
		// S3K (sonic3k.asm:23123-23156): preserves speeds already above max (undo+check).
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		// Holding the same direction as a hosted boost must not undo its impulse.
		// Release the button and the native cap applies again on that very step.
		boolean preserveSuperspeed = (HostedPlayerBoost.attacking(sprite)
				|| movementRules != null && movementRules.air().airSuperspeedPreserved())
				&& (stageRoutines == null || !stageRoutines.alwaysCapsAirSpeed(sprite));
		// Sonic CD's ObjSonic_MoveAir has no roll-jump test (scddisasm
		// src/Level/_Objects/Sonic/Main.asm:1559-1603).
		boolean rollJumpKeepsAirControl = movementRules != null && movementRules.air().rollJumpKeepsAirControl();
		// On a 3D ramp .Check3DRamp skips straight to .SetXVel: no steering and no
		// facing write, but the camera reset and drag still run (Main.asm:1578-1580).
		if ((!sprite.getRollingJump() || rollJumpKeepsAirControl) && !pseudo3dRamp) {
			if (inputLeft) {
				sprite.setDirection(Direction.LEFT);
				short accel = (short) (2 * runAccel);
				short newSpeed = (short) (xSpeed - accel);
				short negMax = (short) -max;
				if (newSpeed > negMax) {
					xSpeed = newSpeed;
				} else if (preserveSuperspeed && xSpeed <= negMax) {
					// S3K: already past max — preserve original (don't cap)
				} else {
					xSpeed = negMax;
				}
			}
			if (inputRight) {
				sprite.setDirection(Direction.RIGHT);
				short accel = (short) (2 * runAccel);
				short newSpeed = (short) (xSpeed + accel);
				if (newSpeed < max) {
					xSpeed = newSpeed;
				} else if (preserveSuperspeed && xSpeed >= max) {
					// S3K: already past max — preserve original (don't cap)
				} else {
					xSpeed = max;
				}
			}
		}

		if (nativeGlideCameraBias) {
			// Knux_ChgJumpDir repeats the literal tail after the common prelude.
			// S3K sonic3k.asm:32455-32465; KiS2 s2.asm:39801-39806.
			easeNativeKnucklesGlideCameraBias();
		} else {
			Camera camera = playerCameraBiasController();
			if (camera != null) camera.easeYBiasToDefault();
		}

		// Air drag near apex (-1024 <= ySpeed < 0)
		// ROM: asr.w #5,d1 — arithmetic shift right rounds toward -∞.
		// Java /32 truncates toward zero, giving wrong drag for negative xSpeed.
		if (ySpeed < 0 && ySpeed >= -1024) {
			int drag = xSpeed >> 5;
			if (drag != 0) {
				int newXSpeed = xSpeed - drag;
				if ((xSpeed > 0 && newXSpeed < 0) || (xSpeed < 0 && newXSpeed > 0)) {
					newXSpeed = 0;
				}
				xSpeed = (short) newXSpeed;
			}
		}

		sprite.setXSpeed(xSpeed);
		sprite.setYSpeed(ySpeed);
	}

	/**
	 * {@code MoveSprite_TestGravity} / {@code MoveSprite_TestGravity2}
	 * (sonic3k.asm:36108-36141): the position integration every player movement
	 * routine reaches. With {@code Reverse_gravity_flag} ($FFFFF7C6) set the ROM
	 * loads {@code y_vel} into {@code d0} and runs {@code neg.w d0} before the
	 * 32-bit position add, so the stored velocity keeps its sign (positive is
	 * still "falling") while the arc is mirrored. The {@code addi.w #$38,y_vel}
	 * gravity step inside {@code MoveSprite_TestGravity} is <em>not</em> inverted
	 * and stays with {@link #applyGravity()}.
	 *
	 * <p>Only the routines that reach the {@code _TestGravity} wrappers use this.
	 * The nine {@code MoveSprite_TestGravity} and sixteen
	 * {@code MoveSprite_TestGravity2} call sites are the player normal/air/jump/
	 * roll/hurt/dead/drown-sink routines of all three characters, Knuckles' glide
	 * and slide, Tails' flight and the bouncing ring; plain {@code MoveSprite} /
	 * {@code MoveSprite2} callers (every other object) never invert.
	 */
	/** The ground and roll modes' X speed for their position update, with the standing object's bias. */
	private short standingObjectMoveXSpeed() {
		PlayerStageRoutines routines = sprite.isOnObject() ? stageRoutinesOrNull() : null;
		int bias = routines != null ? routines.standingObjectMoveXBias(sprite) : 0;
		return (short) (sprite.getXSpeed() + bias);
	}

	private void moveSpriteTestGravity(short xSpeed, short ySpeed) {
		sprite.move(xSpeed,
				ReverseGravity.integrationYSpeed(isReverseGravityActive(), ySpeed));
	}

	/** ROM: {@code tst.b (Reverse_gravity_flag).w} ($FFFFF7C6). */
	private boolean isReverseGravityActive() {
		GameStateManager gameState = sprite.currentGameStateOrNull();
		return gameState != null && gameState.isReverseGravityActive();
	}

	/**
	 * {@code PlayerAirMovementRules.fallSpeedCap}: Sonic CD's ObjMoveGrv writes a
	 * non-negative y speed of {@code $1000} or more back as {@code $1000} after the
	 * gravity step (scddisasm src/Level/Object Functions.asm:68-73). No other game caps.
	 */
	private void applyFallSpeedCap() {
		PlayerMovementRules rules = playerMovementRulesOrNull();
		int cap = rules != null && rules.air() != null ? rules.air().fallSpeedCap() : 0;
		if (cap > 0 && sprite.getYSpeed() >= cap) {
			sprite.setYSpeed((short) cap);
		}
	}

	/** ObjectMoveAndFall: Apply velocity and gravity (s2.asm:30167-30175)
	 * ROM applies gravity to y_vel BEFORE movement, but uses the OLD y_vel for position:
	 *   move.w  y_vel(a0),d0           ; Save old y_vel in d0
	 *   addi.w  #$38,y_vel(a0)         ; Add gravity to y_vel FIRST
	 *   ext.l   d0
	 *   asl.l   #8,d0
	 *   add.l   d0,d3                  ; Position uses OLD y_vel (d0, before gravity)
	 */
	private void doObjectMoveAndFall() {
		int suppressedAxes = sprite.consumeSuppressedObjectMoveAndFallAxes();
		if (suppressedAxes == 0x3) {
			return;
		}
		SidekickCpuController cpu = sprite.getCpuController();
		if (cpu != null && cpu.usesFlyingCarryMovement()) {
			// Tails_FlyingSwimming applies Tails_Move_FlySwim before
			// MoveSprite_TestGravity2, so the carry controller owns the
			// carrier's per-frame vertical flight velocity here.
			if (!tailsFlightVerticalUpdatedThisFrame) {
				cpu.applyFlyingCarryVerticalVelocity();
			}
			moveSpriteTestGravity(sprite.getXSpeed(), sprite.getYSpeed());
			return;
		}
		if (isTailsFlightPhysicsActive(sprite) && !tailsFlightActivatedThisFrame) {
			// Tails_FlyingSwimming (sonic3k.asm:27610) applies Tails_Move_FlySwim
			// before MoveSprite_TestGravity2. MoveSprite_TestGravity2 does not
			// apply +$38 air gravity (that's MoveSprite_TestGravity's job), and
			// since Tails_Move_FlySwim already advanced y_vel by +0x08, the
			// movement step uses the post-gravity y_vel.
			if (!tailsFlightVerticalUpdatedThisFrame) {
				applyGravity();
			}
			moveSpriteTestGravity(sprite.getXSpeed(), sprite.getYSpeed());
			return;
		}
		short oldYSpeed = sprite.getYSpeed();  // Save old y_vel before gravity
		// Sonic CD ObjMoveGrv: no gravity on a 3D ramp while rising faster than $800
		// (bcs on the unsigned compare, scddisasm src/Level/Object Functions.asm:56-61).
		if (!(pseudo3dRamp && oldYSpeed < -0x800)) {
			applyGravity();                     // Gated on isObjectControlled()
		}
		applyFallSpeedCap();
		short xMoveSpeed = (suppressedAxes & 0x1) != 0 ? 0 : sprite.getXSpeed();
		short yMoveSpeed = (suppressedAxes & 0x2) != 0 ? 0 : oldYSpeed;
		moveSpriteTestGravity(xMoveSpeed, yMoveSpeed);  // Move using OLD y_vel
	}

	/**
	 * Apply the sprite's per-frame gravity to y_vel.
	 *
	 * <p>Skipped when {@link AbstractPlayableSprite#isObjectControlSuppressesMovement()} is true
	 * (ROM: Obj01_Control skips movement routines entirely). This gate is what
	 * lets the S3K Tails-carry driver ({@code SidekickCpuController} CARRYING
	 * state) keep a stable velocity latch on the carried Sonic; without it,
	 * gravity accumulates between the driver's latch-update and latch-compare
	 * and spuriously triggers release path C (external-vel mismatch).
	 *
	 * <p>Mirrors the ROM behaviour where {@code object_control != 0} short-circuits
	 * the entire movement dispatch in {@code Obj01_Control}.
	 *
	 * <p>While a sidekick is carrying its leader in flight, the ROM applies
	 * Tails's flight gravity (+0x08/frame, Tails_Move_FlySwim loc_1488C at
	 * sonic3k.asm:27673) instead of the standard +0x38 air gravity. The
	 * carrier sprite is not {@code object_controlled} (that flag is on the
	 * carried leader), so the regular gate doesn't cover this case.
	 */
	private void applyGravity() {
		// Hurt dispatch bypasses Obj01_Control's obj_control gate: Obj01_Hurt_Normal
		// always adds $30 after ObjectMove (s2.asm:38173-38180), including inside Obj1E.
		if (sprite.isObjectControlSuppressesMovement() && !sprite.isHurt()) {
			return;
		}
		if (sprite.consumeSuppressNextGravityStep()) {
			return;
		}
		SidekickCpuController cpu = sprite.getCpuController();
		if (cpu != null && cpu.usesFlyingCarryMovement()) {
			cpu.applyFlyingCarryVerticalVelocity();
			return;
		}
		if (isTailsFlightPhysicsActive(sprite) && !tailsFlightActivatedThisFrame) {
			sprite.setYSpeed((short) (sprite.getYSpeed() + 0x08));
			return;
		}
		var policy = com.openggf.sprites.playable.PlayableSpriteInternalAccess.mutatorPolicy(sprite);
		if (policy.dryAirGravityPercent() != 100 && sprite.getAir() && !PlayerFluidContextAccess.movementUnderwater(sprite)
				&& !sprite.isHurt() && !sprite.getDead() && !sprite.isObjectControlled()) {
			// ObjectMoveAndFall (s2.asm:30167-30175) still integrates the OLD y_vel.
			// Scale only this owned acceleration, never jump/slope/death/scripted values.
			int acceleration = policy.scaleDryAirGravity((int) sprite.getGravity());
			sprite.setYSpeed((short) (sprite.getYSpeed() + acceleration));
		} else {
			// Keep the exact stock float-to-word expression on the identity path.
			sprite.setYSpeed((short) (sprite.getYSpeed() + sprite.getGravity()));
		}
	}

	/**
	 * ROM: Tails_Stand_Freespace (sonic3k.asm:27593-27595) branches to
	 * Tails_FlyingSwimming whenever {@code double_jump_flag(a0) != 0},
	 * which swaps +$38 air gravity for +$08 flight gravity (Tails_Move_FlySwim
	 * loc_1488C at sonic3k.asm:27673).
	 *
	 * <p>The flag is set by {@code loc_13FC2} when Tails picks up Sonic for the
	 * CNZ1 carry intro, and — crucially — {@code loc_14016}'s landing release
	 * does NOT clear it. Tails therefore continues flying on the frame that
	 * Sonic lands, producing the trace's observed {@code y_vel = 0x0008}
	 * (0 reset + +0x08 flight gravity) instead of {@code 0x0388}
	 * (0x0350 carry momentum + +0x38 normal gravity).
	 *
	 * <p>Gated on {@link SecondaryAbility#FLY} so Sonic's insta-shield and
	 * Knuckles's glide (which both also use {@code double_jump_flag}) keep
	 * their normal air gravity; only Tails's code path in the ROM has the
	 * Tails_Stand_Freespace -&gt; Tails_FlyingSwimming branch.
	 */
	private static boolean isTailsFlightPhysicsActive(AbstractPlayableSprite sprite) {
		return sprite.getSecondaryAbility() == SecondaryAbility.FLY
				&& sprite.getDoubleJumpFlag() != 0;
	}

	// ========================================
	// COLLISION
	// ========================================

	/** Sonic_LevelBound: Check level boundaries (s2.asm:37233) */
	private void doLevelBoundary() {
		doLevelBoundary(sprite.isHurt());
	}

	private void doLevelBoundary(boolean hurtRoutine) {
		// Obj01_Control skips movement routines when object_control is set.
		// Obj01_Hurt_Normal calls Sonic_LevelBound outside that normal-control gate.
		if (sprite.isObjectControlSuppressesMovement() && !hurtRoutine) {
			return;
		}
		Camera camera = camera();
		if (camera == null) return;

		// ROM uses center coordinates for x_pos, so boundary offsets are calibrated for center
		final int SONIC_WIDTH = 24, LEFT_OFFSET = 16, RIGHT_EXTRA = 64;
		// The right level boundary is the level's design edge — Camera_Max_X_pos +
		// the NATIVE screen width (320) — NOT the render viewport. camera.getMaxX()
		// is the native ROM scroll limit (level_edge - 320), so widening this by a
		// wider viewport would let the player walk past the level's right wall into
		// the void beyond a camera lock and fall to their death where no level
		// exists. Must stay native regardless of DISPLAY_ASPECT.
		final int LEVEL_DESIGN_WIDTH = 320;

		// ROM: move.l obX(a0),d1 / ext.l d0 / asl.l #8,d0 / add.l d0,d1 / swap d1
		// Uses 32-bit position (pixel:16 | subpixel:16) + velocity << 8.
		// CMP.W/BHI/BLS compare the resulting word unsigned. A negative prediction
		// wraps to the far-right word; positive overflow wraps back to the left.
		// Sonic_LevelBound (_incObj/01 Sonic.asm:1057-1079; s2.asm:37233-37251),
		// Player_LevelBound (sonic3k.asm:23207-23221).
		int xPosition = (sprite.getCentreX() << 16) | (sprite.getXSubpixelRaw() & 0xFFFF);
		int predictedPosition = xPosition + (sprite.getXSpeed() << 8);
        int predictedX = predictedPosition >>> 16;
        // Player_LevelBound (sonic3k.asm:23207-23213) passes the projected
        // fraction to later sine/cosine arithmetic through its word swap.
        var objects = levelManager() != null ? levelManager().getObjectManager() : null;
        if (objects != null) ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, sprite, predictedPosition);

		int minX = camera.getMinX();
		// Only the incoming runway can precede the map origin. Interpret
		// its projected position in the strip's signed world coordinates
		// until the runner clears the normal left wall.
		boolean onExtension = minX < 0 && com.openggf.level.LevelFrameRuntimeAccess.onRunwayApproach(levelManager());
		if (onExtension) {
			if (sprite.getCentreX() >= LEFT_OFFSET) minX = 0;
			else predictedX = (short) predictedX;
		}
		int maxX = camera.getMaxX();
		if (sprite.isCpuControlled() && sprite.getCpuController() != null) {
			minX = sprite.getCpuController().getMinXBound(minX);
			maxX = sprite.getCpuController().getMaxXBound(maxX);
		}

		int leftBoundary = onExtension ? minX + LEFT_OFFSET : (minX + LEFT_OFFSET) & 0xFFFF;
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		// S3K Player_Boundary_Sides/Tails_Check_Screen_Boundaries use
		// Camera_max_X_pos+$128 directly, with no normal-play +$40 extension
		// (sonic3k.asm:23218-23221, 28458-28461). This reproduces +$128 / +$128+$40
		// exactly: $128 = 320 - 24 = LEVEL_DESIGN_WIDTH - SONIC_WIDTH. The boundary
		// is viewport-independent — it tracks the level's right wall, not the screen.
		// The +64 right-boundary extension is removed during a boss/screen lock.
		// ROM gates that on different flags per game: S1 uses the persistent
		// f_lockscreen (set at boss spawn, cleared only by Egg Prison / LZ boss,
		// so it survives boss defeat in the Final Zone — s1disasm/_incObj/01
		// Sonic.asm:1047-1049); S2 uses Current_Boss_ID, i.e. boss-alive
		// (s2.asm:37247-37250). PlayerMovementRules.levelBoundaryLockUsesScreenLockFlag
		// selects which. S3K never adds the +64 (levelBoundaryRightStrict).
		boolean lockActive = (movementRules != null && movementRules.levelBoundaryLockUsesScreenLockFlag())
				? gameState().isScreenLocked()
				: gameState().isBossFightActive();
		boolean strict = (movementRules != null && movementRules.levelBoundaryRightStrict())
				|| lockActive || gameState().isEndOfLevelActive();
		if (lockActive && movementRules != null
				&& movementRules.levelBoundaryUsesPreEasedMaxXDuringBossLock()) {
			// S2 player slots run before later object/boundary-release writes reach Sonic_LevelBound.
			maxX = camera.getMaxXBeforeBoundaryEasing();
		}
		// PlayerLevelBoundaryRules.rightEdgeInset/Extension: S1-S3K +$128 (+$40),
		// Sonic CD +304 (+56) (scddisasm src/Level/_Objects/Sonic/Main.asm:1686-1690).
		var boundaryRules = movementRules != null ? movementRules.levelBoundary() : null;
		int rightInset = boundaryRules != null ? boundaryRules.rightEdgeInset() : SONIC_WIDTH;
		int rightExtension = boundaryRules != null ? boundaryRules.rightEdgeExtension() : RIGHT_EXTRA;
		// A repeated strip sets max X to the end of the bank minus the viewport.
		// A native wall there can stop a wide-screen runner before the camera wraps.
		int wallWidth = com.openggf.level.LevelFrameRuntimeAccess.usesRunwayMovementBounds(levelManager())
				? camera.getWidth() : LEVEL_DESIGN_WIDTH;
		int rightBoundary = RightBoundary.compute(maxX, wallWidth, rightInset, rightExtension, strict) & 0xFFFF;

		// ROM comparison: left is always bhi.s (<). S1/S2 right uses bls.s
		// (>=), while S3K uses blo.s (>), gated by PlayerMovementRules.
		if (predictedX < leftBoundary) {
			NativePositionOps.writeXPosResetSubpixel(sprite, leftBoundary);
			sprite.setXSpeed((short) 0);
			sprite.setGSpeed((short) 0);
		} else if (isPastRightLevelBoundary(predictedX, rightBoundary)) {
			NativePositionOps.writeXPosResetSubpixel(sprite, rightBoundary);
			sprite.setXSpeed((short) 0);
			sprite.setGSpeed((short) 0);
		}

		// ROM: When Level_started_flag is clear, boundary death is suppressed
		// (camera boundaries may not reflect actual level extents during intro).
		if (camera.isLevelStarted()) {
			// ROM compares the player's y_pos(a0) word, which is centre-Y, not top-left:
			//   S1 Sonic_LevelBound .bottom: cmp.w obY(a0),d0 / blt.s .bottom
			//     (s1disasm/_incObj/01 Sonic.asm:1082-1097).
			//   S2 Sonic_LevelBound Sonic_Boundary_CheckBottom: cmp.w y_pos(a0),d0
			//     / blt.s Sonic_Boundary_Bottom (s2.asm:37272).
			//   S2 Tails_LevelBound Tails_Boundary_CheckBottom: cmp.w y_pos(a0),d0
			//     / blt.s Tails_Boundary_Bottom (s2.asm:40298).
			//   S3K Player_LevelBound Player_Boundary_CheckBottom: cmp.w y_pos(a0),d0
			//     / blt.s Player_Boundary_Bottom (sonic3k.asm:23223-23243).
			//   S3K Tails_Check_Screen_Boundaries loc_14F30: cmp.w y_pos(a0),d0
			//     / blt.s loc_14F56 (sonic3k.asm:28463-28483).
			// PlayerMovementRules.levelBoundaryUsesCentreY gates centre-Y semantics
			// for each game. S1/S2/S3K all enable it because their ROM routines
			// compare y_pos(a0)/obY(a0), which maps to engine centre-Y.
			//
			// CPU sidekicks always use centre-Y to match ROM Tails_LevelBound
			// behavior regardless of game: MCZ1 F398 (S2 level-select trace) records
			// Tails crossing the kill plane at
			// centre-Y=0x0807 with maxY+screen_height=0x0800, triggering
			// JmpTo2_KillCharacter (s2.asm:39929-39939). Using top-left (Y=0x07F9) misses
			// the kill by 8 pixels and Tails keeps falling instead of dying.
			boolean useCentreY = (movementRules != null && movementRules.levelBoundaryUsesCentreY())
					|| (sprite.isCpuControlled() && sprite.getCpuController() != null);
			int playerY = useCentreY ? sprite.getCentreY() : sprite.getY();
			// Player_Boundary_CheckBottom (sonic3k.asm:23223-23241) tests
			// Reverse_gravity_flag right after Disable_death_plane and branches to
			// loc_11722, whose whole body is
			//   move.w (Camera_min_Y_pos).w,d0 / cmp.w y_pos(a0),d0 / blt.s <alive>
			// so the player lives while Camera_min_Y_pos < y_pos and dies at or above
			// it. The $E0 offset belongs to the upright branch alone and has no
			// counterpart here. Tails_Check_Screen_Boundaries loc_14F30/loc_14F4C
			// (:28463-28481) is the identical pair for the sidekick, which is why this
			// single owner covers both ROM rows.
			boolean pastKillPlane = isReverseGravityActive()
					? playerY <= topDeathBoundary(camera, boundaryRules)
					: playerY > (short) liveBottomBoundary(camera, boundaryRules) + 0xE0;
			if (pastKillPlane) {
				GameModule module = sprite.currentGameModule();
				LevelEventProvider levelEvents = module != null ? module.getLevelEventProvider() : null;
				SidekickCpuController cpuController = sprite.getCpuController();
				if (sprite.isCpuControlled() && cpuController != null) {
					// MGZ2 boss transition starts Tails's scripted carry below
					// the normal camera bottom. ROM runs Tails_Check_Screen_Boundaries
					// in that path without returning to the generic CPU respawn state.
					if (!cpuController.usesFlyingCarryMovement()
							&& (levelEvents == null || !levelEvents.interceptPitDeath(sprite))) {
						// ROM Player_LevelBound (sonic3k.asm:23207) jumps to
						// Kill_Character (sonic3k.asm:21172) for both player and
						// sidekick when the bottom kill plane is crossed. The
						// LEVEL_BOUNDARY cause selects the engine's
						// Kill_Character-equivalent path (zero velocities + one-
						// frame DEAD_FALLING state) so the trace's end-of-frame
						// (vels=0, routine=6) sample matches at AIZ F4679.
						cpuController.despawn(
							com.openggf.sprites.playable.SidekickCpuController.DespawnCause.LEVEL_BOUNDARY);
					}
				} else {
					// ROM: Sonic_LevelBound checks for zone-specific intercepts
					// (e.g. SBZ2 fall -> SBZ3 transition) before applying death.
					if (levelEvents == null || !levelEvents.interceptPitDeath(sprite)) {
						sprite.applyPitDeath();
					}
				}
			}
		}
	}

	/**
	 * {@code Sonic_HurtStop}'s own bottom-boundary kill test, run before the hurt
	 * routine hands off to {@code Sonic_Floor} / {@code DoLevelCollision}.
	 *
	 * <p>ROM: S1 {@code Sonic_HurtStop} (docs/s1disasm/_incObj/01 Sonic.asm:1930-1941),
	 * S2 {@code Sonic_HurtStop} (docs/s2disasm/s2.asm:38194-38215), S3K
	 * {@code sub_12318} (docs/skdisasm/sonic3k.asm:24511-24531).
	 *
	 * <p>S1 ships with FixBugs = 0 (sonic.asm:20). Sonic_HurtStop uses unsigned
	 * BLO, so a wrapped negative y_pos can also kill above the top of the level
	 * (Sonic_HurtStop (_incObj/01 Sonic.asm:1919-1941)). FixBugs = 1 uses signed
	 * BLT, which S2 and S3K already ship.
	 *
	 * @return true when the player was killed and the hurt routine must return
	 */
	private boolean applyHurtStopBottomKill() {
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		if (movementRules == null) {
			return false;
		}
		Camera camera = camera();
		if (camera == null || !camera.isLevelStarted()) {
			// Engine-side guard shared with doLevelBoundary: before Level_started_flag
			// is set the camera boundaries do not yet describe the level.
			return false;
		}
		// sub_12318 tests Reverse_gravity_flag immediately after Disable_death_plane
		// and branches to loc_12336 (sonic3k.asm:24517-24531), whose whole body is
		//   move.w (Camera_min_Y_pos).w,d0 / cmp.w y_pos(a0),d0 / blt.s <alive>
		// -- the top of the level, with no $E0 offset and no unsigned variant. Tails
		// sub_15716 (:29260) and Knuckles sub_17C10 (:32951) are the same code.
		if (isReverseGravityActive()) {
			return sprite.getCentreY() <= topDeathBoundary(camera, movementRules.levelBoundary())
					&& applyHurtStopKill();
		}
		int boundary = liveBottomBoundary(camera, movementRules.levelBoundary());
		// ROM: addi.w #224,d0 / cmp.w y_pos(a0),d0 -- a 16-bit word compare, so both
		// operands are masked to a word before the unsigned test.
		int killRow = (boundary + 224) & 0xFFFF;
		int playerY = sprite.getCentreY();
		boolean past = movementRules.hurtStopBottomKillUnsigned()
				? killRow < (playerY & 0xFFFF)
				: (short) killRow < (short) playerY;
		if (!past) {
			return false;
		}
		return applyHurtStopKill();
	}

	private int topDeathBoundary(Camera camera, PlayerLevelBoundaryRules rules) {
		if (rules != null && rules.sharedLiveDeathPlanes()) {
			return camera.getMinY();
		}
		int top = Math.min(camera.getMinY(), camera.getMinYTarget());
		if (sprite.isCpuControlled() && sprite.getCpuController() != null) {
			top = Math.min(top, sprite.getCpuController().getMinYBound(top));
		}
		return top;
	}

	private int liveBottomBoundary(Camera camera, PlayerLevelBoundaryRules rules) {
		// Match the shipped S1 FixBugs = 0 and S2 fixBugs = 0 branches:
		// Sonic_LevelBound (_incObj/01 Sonic.asm:1057-1097) and
		// Sonic_Boundary_CheckBottom (s2.asm:37254-37270) read the live word.
		// The optional fixed blocks take max(live, target), allowing a player to
		// descend ahead of a still-lowering boundary. S3K always reads the live
		// word in Player_Boundary_CheckBottom (sonic3k.asm:23223-23231).
		// S2 Tails_Boundary_CheckBottom (s2.asm:40280-40296) uses its own live word.
		int boundary = camera.getMaxY();
		if ((rules == null || !rules.sharedLiveDeathPlanes())
				&& sprite.isCpuControlled() && sprite.getCpuController() != null) {
			return sprite.getCpuController().getMaxYBound(boundary);
		}
		return boundary;
	}

	/** The kill half of {@code sub_12318}, shared by its upright and inverted tests. */
	private boolean applyHurtStopKill() {
		GameModule module = sprite.currentGameModule();
		LevelEventProvider levelEvents = module != null ? module.getLevelEventProvider() : null;
		SidekickCpuController cpuController = sprite.getCpuController();
		if (sprite.isCpuControlled() && cpuController != null) {
			if (cpuController.usesFlyingCarryMovement()
					|| (levelEvents != null && levelEvents.interceptPitDeath(sprite))) {
				return false;
			}
			cpuController.despawn(SidekickCpuController.DespawnCause.LEVEL_BOUNDARY);
			return true;
		}
		if (levelEvents != null && levelEvents.interceptPitDeath(sprite)) {
			return false;
		}
		sprite.applyPitDeath();
		return true;
	}

	private boolean isPastRightLevelBoundary(int predictedX, int rightBoundary) {
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		return movementRules != null && movementRules.levelBoundaryRightStrict()
				? predictedX > rightBoundary
				: predictedX >= rightBoundary;
	}

	private boolean isCpuLevelBoundaryKillActive() {
		SidekickCpuController controller = sprite.getCpuController();
		return sprite.isCpuControlled()
				&& controller != null
				&& controller.getState() == SidekickCpuController.State.DEAD_FALLING;
	}

	/** AnglePos: Ground terrain collision (s2.asm:43006) */
	private void doAnglePos() {
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		int positiveThreshold = (movementRules != null && movementRules.fixedAnglePosThreshold())
				? 14
				: Math.min(getSpeedForThreshold() + 4, 14);
		// resolveGroundAttachment handles the ROM Status_OnObj early return only
		// when a live object support path still owns the player. Stale latches must
		// fall through to terrain walk-off so the player cannot stand in mid-air.
		collisionSystem().resolveGroundAttachment(
				FrameCollisionPlan.terrainOnly(), sprite, positiveThreshold);
	}

	/** Sonic_SlopeRepel: Slip/fall check (s2.asm:37781) */
	private void doSlopeRepel() {
		doSlopeRepel(false);
	}

	private void doSlopeRepel(boolean pendingDirectionalPose) {
		if (sprite.isStickToConvex()) return;
		int activeMoveLock = sprite.getMoveLockTimer();
		if (activeMoveLock > 0) {
			// ROM checks/decrements move_lock before evaluating the angle slip
			// branch (S2 Sonic_SlopeRepel s2.asm:37458-37479; S2
			// Tails_SlopeRepel s2.asm:40313-40334; S3K Player_SlopeRepel
			// sonic3k.asm:23949-23988). AnglePos may have returned early
			// because Status_OnObj was set, but SlopeRepel is still called by
			// the ground/roll dispatcher, so a prior terrain-slip lock burns
			// down while the player rides an object.
			sprite.setMoveLockTimer(activeMoveLock - 1);
			return;
		}
		// A rider's slope slip is gated on Status_OnObj alone; the ROM move_lock
		// countdown has already run above.
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		boolean checksOnObject = (movementRules == null || movementRules.slopeRepelChecksOnObject());
		if (checksOnObject && sprite.isOnObject()) return;

		int angle = sprite.getAngle() & 0xFF;
		boolean s3kSlipKick = movementRules != null && movementRules.slopeRepelUsesS3kSlipKick();
		boolean angleAllowsSlip = s3kSlipKick ? ((angle + 0x18) & 0xFF) >= 0x30 : !isOnFlatGround();
		if (!angleAllowsSlip || Math.abs(sprite.getGSpeed()) >= SLOPE_REPEL_MIN_SPEED) return;

		// Tails_Stand_Path calls directional acceleration before Player_SlopeRepel
		// (sonic3k.asm:27558-27568). Preserve that pose when the later slip
		// arms a new lock or makes the player airborne.
		// ObjSonic_MdGround follows the same order (Level/_Objects/Sonic/Main.asm:694-704).
		if (pendingDirectionalPose) {
			sprite.getAnimationManager().publishGroundPoseAnimation(romVisibleLevelFrameCounter());
		}
		if (s3kSlipKick) {
			sprite.setMoveLockTimer(MOVE_LOCK_FRAMES);
			int slipAngle = (angle + 0x30) & 0xFF;
			if (slipAngle >= 0x60) {
				sprite.setAir(true);
				sprite.setSlopeRepelJustSlipped(true);
			} else if (slipAngle >= 0x30) {
				sprite.setGSpeed((short) (sprite.getGSpeed() + 0x80));
			} else {
				sprite.setGSpeed((short) (sprite.getGSpeed() - 0x80));
			}
			return;
		}

		sprite.setGSpeed((short) 0);
		sprite.setAir(true);
		sprite.setSlopeRepelJustSlipped(true);
		sprite.setMoveLockTimer(MOVE_LOCK_FRAMES);
	}

	/** Sonic_DoLevelCollision: Full airborne collision (s2.asm:37889) */
	private void doLevelCollision(boolean forceFloorCheck) {
		resolveObjectControlledLevelCollision(collisionSystem(), forceFloorCheck);
	}

	/** Shared native terrain dispatch for object-owned player movement. */
	void resolveObjectControlledLevelCollision(CollisionSystem collisionSystem, boolean forceFloorCheck) {
		int quadrant = TrigLookupTable.calcMovementQuadrant(sprite.getXSpeed(), sprite.getYSpeed());
		Consumer<AbstractPlayableSprite> landingHandler =
				usesDirectHitFloorLanding(quadrant) ? this::calculateDirectFloorLanding : this::calculateLanding;
		// Keep the established virtual overload as the collision seam. The shared
		// owner publishes wall/floor/ceiling writes during native execution; the
		// player tail copies the final global pair after the dispatch returns.
		collisionSystem.resolveAirCollision(FrameCollisionPlan.terrainOnly(), sprite,
				landingHandler, forceFloorCheck);
		captureTiltAnglesFromCollisionSystem(collisionSystem);
	}

	private Consumer<SensorResult[]> landingTiltPublisher() {
		PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
		// The next_tilt/tilt copy from Primary_Angle/Secondary_Angle sits in the
		// character control tail, and the sidekick's tail carries the identical
		// pair as the leader's: S3K Sonic_Control sonic3k.asm:25758-25759 and
		// Tails_Control sonic3k.asm:26283-26284; S2 Obj01 s2.asm:36253-36254 and
		// Obj02 s2.asm:38988-38989. Both run unconditionally every frame, so a
		// landing frame publishes the fresh floor angles for either character.
		// Restricting this to the leader left the sidekick consuming a stale
		// airborne tilt on its first grounded control frame, which deferred the
		// Tails_InputAcceleration_Path edge-balance branch (sonic3k.asm:27877-27889)
		// by one frame - Wait (anim 5) instead of Balance (anim 6).
		return animationRules != null && animationRules.airLandingPublishesTiltAngles()
				? this::captureTiltAnglesFromLandingProbes
				: null;
	}

	/**
	 * Copies the angle bytes that the native player tail reads from the shared
	 * Primary_Angle/Secondary_Angle registers. Tails_DoLevelCollision reaches
	 * Sonic_CheckFloor during a landing, so that landing's own pair is the
	 * shared-register value copied by Tails_Control (S3K sonic3k.asm:
	 * 26243-26244, 28901-29147). Unlike grounded Player_AnglePos, the airborne
	 * Sonic_CheckFloor path does not preload those registers with {@code 3}.
	 * A completely empty current/extension tile search therefore preserves the
	 * register's prior byte (FindFloor sub_F264/sub_F30C, sonic3k.asm:19249-19367).
	 * That prior value belongs to the shared collision registers, not to either
	 * player's private next_tilt/tilt cache.
	 */
	private void captureTiltAnglesFromLandingProbes(SensorResult[] groundResults) {
		SensorResult left = groundResults != null && groundResults.length > 0 ? groundResults[0] : null;
		SensorResult right = groundResults != null && groundResults.length > 1 ? groundResults[1] : null;
		latchedNextTilt = landingAngleRegisterValue(
				right, collisionSystem().getPrimaryAngleRegister());
		latchedTilt = landingAngleRegisterValue(
				left, collisionSystem().getSecondaryAngleRegister());
	}

	private static int landingAngleRegisterValue(SensorResult result, int sharedRegisterValue) {
		return result == null || result.tileId() == 0
				? sharedRegisterValue
				: result.angle() & 0xFF;
	}

	private static boolean usesDirectHitFloorLanding(int quadrant) {
		return quadrant == 0x40 || quadrant == 0xC0;
	}

	/** Obj01_CheckWallsOnGround: Ground wall collision (s2.asm:36817) */
	private void doWallCollisionGround() {
		if (collisionSystem() != null) {
			collisionSystem().resolveGroundWallCollision(FrameCollisionPlan.terrainOnly(), sprite);
			return;
		}
		// S1 roll tunnels: suppress push sensor wall check to prevent false
		// detections against the narrow tunnel walls. S1's ROM has no separate
		// ground wall check (01 Sonic.asm: Sonic_MdNormal has no CalcRoomInFront).
		if (sprite.isTunnelMode()) {
			return;
		}
		// stick_to_convex: Sonic is on a convex loop surface (e.g. Running Disc in SBZ).
		// S1's ROM has no CalcRoomInFront, so when stick_to_convex is active the wall
		// check must be suppressed to prevent push sensors from detecting the disc's
		// curved terrain as walls — which zeros gSpeed and disrupts traversal.
		// In S2/S3K, objects that set stick_to_convex also set tunnelMode (caught above).
		if (sprite.isStickToConvex() || sprite.isSuppressGroundWallCollision()) {
			return;
		}
		Sensor[] pushSensors = sprite.getPushSensors();
		if (pushSensors == null) return;

		int angle = sprite.getAngle() & 0xFF;
		short gSpeed = sprite.getGSpeed();

		// ROM s2.asm:36487-36492 - Skip if angle is steep or not moving
		// addi.b #$40,d0 / bmi.s return - skip if (angle + 0x40) as signed byte is negative
		// ROM uses BYTE arithmetic which wraps at 256, then checks N flag (bit 7 of BYTE result)
		// tst.w inertia(a0) / beq.s return - skip if gSpeed == 0
		int angleCheck = (angle + ANGLE_WALL_OFFSET) & 0xFF;  // Byte arithmetic with wrap
		if ((angleCheck & ANGLE_WALL_MASK) != 0 || gSpeed == 0) {
			return;
		}

		// ROM: bmi.s Obj01_CheckWallsOnGround_Left - select sensor based on gSpeed direction
		int sensorIndex = gSpeed >= 0 ? 1 : 0;
		Sensor sensor = pushSensors[sensorIndex];

		// ROM s2.asm:43480-43491 (CalcRoomInFront): Velocity prediction
		// The ROM scans at PREDICTED position (current + velocity), not current position.
		// This is critical for the velocity adjustment to work correctly:
		//   predicted_pos = current_pos + velocity
		//   distance = how far predicted_pos is inside wall
		//   adjusted_velocity = velocity + distance (cancels over-penetration)
		//   final_pos = current_pos + adjusted_velocity = exactly at wall
		//
		// ROM uses the FULL position (including subpixels) for prediction:
		//   d3 = x_pos (32-bit: pixel.subpixel)
		//   d1 = x_vel << 8 (shift velocity into position format)
		//   d3 += d1 (predicted full position)
		//   swap d3 (get predicted pixel)
		//
		// Our 8-bit subpixel equivalent: predicted_pixel_delta = (subpixel + velocity) >> 8
		// This accounts for accumulated subpixels that may cause a pixel boundary crossing.
		short predictedDx = (short) (((sprite.getXSubpixel() & 0xFF) + sprite.getXSpeed()) >> 8);
		short predictedDy = (short) (((sprite.getYSubpixel() & 0xFF) + sprite.getYSpeed()) >> 8);

		// ROM: CalcRoomInFront (s2.asm:43946-43948) adds +8 to Y only when (rotatedAngle & 0x38) == 0
		// The angle is ROTATED before this check: +0x40 when moving left, -0x40 (0xC0) when moving right.
		// This must be calculated FRESH each frame, not use the stale sensor offset.
		// The sensor stores a Y offset that only updates when setAir/setGroundMode is called,
		// which doesn't happen when the angle changes on curved terrain.
		int wallRotation = (gSpeed < 0) ? 0x40 : 0xC0;  // +0x40 for left, -0x40 (0xC0) for right
		int wallRotatedAngle = (angle + wallRotation) & 0xFF;
		// Calculate dynamic offset: +8 only when (rotatedAngle & 0x38) == 0
		short dynamicYOffset = (short) (((wallRotatedAngle & 0x38) == 0) ? 8 : 0);

		// ROM doesn't use sensor active state - it checks gSpeed != 0 directly (already done above).
		// Our sensor active state is updated at end of frame, so may be stale here on first frame
		// of movement from standstill. Temporarily enable sensor to match ROM behavior.
		boolean wasActive = sensor.isActive();
		sensor.setActive(true);
		byte savedSensorY = sensor.getY();
		sensor.setOffset(sensor.getX(), (byte) 0);
		SensorResult result = sensor.scan(predictedDx, (short)(predictedDy + dynamicYOffset));
		sensor.setOffset(sensor.getX(), savedSensorY);
		sensor.setActive(wasActive);

		if (result == null || result.distance() >= 0) {
			return;
		}

		// ROM s2.asm:36503-36527: Wall collision response
		// ROM dispatches based on mode from ROTATED angle to handle velocity adjustment.
		// The angle was rotated by +/-0x40 based on direction (lines 36490-36497):
		//   gSpeed < 0 (left):  rotatedAngle = angle + 0x40
		//   gSpeed > 0 (right): rotatedAngle = angle - 0x40 (= angle + 0xC0)
		// Then mode = (rotatedAngle + 0x20) & 0xC0 (lines 36504-36505)
		//
		// Mode dispatch:
		//   Mode 0x00 (floor):     add.w d1,y_vel    - adjust Y, NO pushing, NO inertia=0
		//   Mode 0x40 (left wall): sub.w d1,x_vel    - adjust X + pushing + inertia=0
		//   Mode 0x80 (ceiling):   sub.w d1,y_vel    - adjust Y, NO pushing, NO inertia=0
		//   Mode 0xC0 (right wall): add.w d1,x_vel   - adjust X + pushing + inertia=0
		// ROM: asl.w #8,d1 — Java's byte-to-int sign-extension matches ROM's 16-bit
		// word behavior: negative distances (penetration) correctly produce negative adjustments.
		// The subsequent cast to short at usage sites truncates back to 16-bit range.
		int velocityAdjustment = result.distance() << 8;

		// Calculate rotated angle based on gSpeed direction (ROM s2.asm:36490-36497)
		int rotation = (gSpeed < 0) ? 0x40 : 0xC0;  // +0x40 for left, -0x40 (0xC0) for right
		int rotatedAngle = (angle + rotation) & 0xFF;

		// Calculate mode from rotated angle (ROM s2.asm:36504-36505)
		int mode = (rotatedAngle + 0x20) & 0xC0;

		switch (mode) {
			case 0x00:  // Floor mode: adjust Y velocity only
				// ROM s2.asm:36527 (loc_1A6BA) - add.w d1,y_vel
				sprite.setYSpeed((short) (sprite.getYSpeed() + velocityAdjustment));
				// NO gSpeed=0, NO pushing for floor mode
				break;

			case 0x40:  // Left wall mode: adjust X velocity, zero gSpeed, set pushing
				// ROM s2.asm:36521 (loc_1A6A8) - sub.w d1,x_vel
				sprite.setXSpeed((short) (sprite.getXSpeed() - velocityAdjustment));
				// ROM s2.asm:36522-36524 - bset pushing / move.w #0,inertia
				sprite.setGSpeed((short) 0);
				if (shouldSetGroundWallPush(mode)) {
					sprite.setPushing(true);
				}
				break;

			case 0x80:  // Ceiling mode: adjust Y velocity only
				// ROM s2.asm:36517 (loc_1A6A2) - sub.w d1,y_vel
				sprite.setYSpeed((short) (sprite.getYSpeed() - velocityAdjustment));
				// NO gSpeed=0, NO pushing for ceiling mode
				break;

			case 0xC0:  // Right wall mode: adjust X velocity, zero gSpeed, set pushing
				// ROM s2.asm:36511 - add.w d1,x_vel
				sprite.setXSpeed((short) (sprite.getXSpeed() + velocityAdjustment));
				// ROM s2.asm:36512-36513 - bset pushing / move.w #0,inertia
				sprite.setGSpeed((short) 0);
				if (shouldSetGroundWallPush(mode)) {
					sprite.setPushing(true);
				}
				break;
		}
	}

	private boolean shouldSetGroundWallPush(int mode) {
		CollisionRules rules = collisionRulesOrNull();
		if (rules == null || !rules.groundWallPushRequiresFacingIntoWall()) {
			return true;
		}
		boolean facingLeft = sprite.getDirection() == Direction.LEFT;
		return mode == 0x40 ? facingLeft : !facingLeft;
	}

	// ========================================
	// LANDING
	// ========================================

	/**
	 * Sonic_ResetOnFloor: clear landing-related flags (s2.asm:38123).
	 *
	 * @return whether the rolling-clear branch owned the landing's Walk write
	 */
	private boolean resetOnFloor() {
		// Normal object control owns landing state, but HurtStop calls terrain
		// collision outside that gate. Player_TouchFloor/Knux_TouchFloor clear
		// InAir before HurtStop tests it and releases object_control
		// (sonic3k.asm:24405-24443,32934-32944,33007-33022).
		if (sprite.isObjectControlSuppressesMovement() && !sprite.isHurt()) {
			return false;
		}

		// Sonic_ResetOnFloor_Part3 (s2.asm:38142-38147), Tails_ResetOnFloor_Part3 (s2.asm:41033-41044).
		com.openggf.sprites.playable.PlayableNativeFloorReset.resetChain(sprite);
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		boolean preservePinballRoll = movementRules != null
				&& movementRules.landing().pinballLandingPreservesRoll();
		boolean preservePinballMode = movementRules != null
				&& movementRules.landing().pinballLandingPreservesPinballMode();
		boolean preserveObjectLandingRoll = sprite.consumePreserveRollingOnNextLanding();
		// Obj85's preserved roll-stop handoff covers only the curl it leaves
		// before the next landing. Tails_ResetOnFloor (s2.asm:41020-41033)
		// clears rolling on landing unless pinball_mode is set, and Obj85 never
		// writes pinball_mode, so no later roll stop belongs to the plunger.
		sprite.clearObjectPreservedRollingHandoff();
		boolean skipLandingRollClear = sprite.getRolling()
				&& (com.openggf.game.mode.ControlledFrameRuntime.retainRolling(sprite)
				|| (sprite.getPinballMode() && preservePinballRoll) || preserveObjectLandingRoll);
		boolean clearsRolling = sprite.getRolling() && !skipLandingRollClear;
		if (clearsRolling) {
			// Player_ResetOnFloor .LandSound (Sonic/Main.asm:2322-2325).
			com.openggf.sprites.playable.PlayerAbilityAudio.nativeRollStop(sprite, audioManager);
			PlayerStageRoutines routines = stageRoutinesOrNull();
			if (routines != null && routines.clearRollingOnTerrainLanding(sprite)) {
				// The stage routine restored standing radii and position.
			} else if (movementRules != null && movementRules.landing().landingRollClearUsesCurrentYRadiusDelta()) {
				int oldCentreY = sprite.getCentreY();
				int oldYRadius = sprite.getYRadius();
				sprite.setRolling(false);
				int radiusDelta = oldYRadius - sprite.getStandYRadius();
				// Player_TouchFloor (sonic3k.asm:24386-24394) negates the radius
				// adjustment under Reverse_gravity_flag, as PlayableHurtRadiusTransition
				// already does for the hurt path.
				GameStateManager landingState = gameState();
				if (landingState != null && landingState.isReverseGravityActive()) {
					radiusDelta = -radiusDelta;
				}
				if (((sprite.getAngle() + ANGLE_WALL_OFFSET) & ANGLE_WALL_MASK) != 0) {
					radiusDelta = -radiusDelta;
				}
				sprite.setCentreYPreserveSubpixel((short) (oldCentreY + radiusDelta));
			} else {
				sprite.setRolling(false);
				sprite.setY((short) (sprite.getY() - sprite.getRollHeightAdjustment()));
			}
			// Retail S1 writes id_Walk inside Sonic_ResetOnFloor's Status_Roll
			// branch before the word-only Y lift. Object/platform landings call
			// the same routine after Sonic_Animate, so the raw anim byte changes
			// immediately while the ball mapping remains for that frame
			// (01 Sonic.asm:1839-1864; SolidObject.asm:378-383).
			setWalkAnimationAfterRollingLanding(sprite);
		} else if (movementRules != null
				&& movementRules.landing().landingRollClearUsesCurrentYRadiusDelta()
				&& !skipLandingRollClear
				&& (sprite.getYRadius() != sprite.getStandYRadius()
				|| sprite.getXRadius() != sprite.getStandXRadius())) {
			// ROM Player_TouchFloor (sonic3k.asm:24381-24383 Sonic, 29134-29136 Tails)
			// unconditionally resets y_radius/x_radius to defaults on landing,
			// before the Status_Roll check. The roll branch only adjusts y_pos.
			// S3K Player_TouchFloor_Check_Spindash branches directly to loc_121D8
			// when spin_dash_flag is set (sonic3k.asm:24365-24367), skipping that
			// entire radius-reset body; preserve both rolling status and rolling radii.
			//
			// Engine's setRolling(false) above covers the rolling case via
			// applyStandingRadii. For non-rolling sprites whose radii were set
			// to non-default values by an object hook (e.g. CnzWireCage's
			// release path writes y_radius=$13/x_radius=9 unconditionally per
			// sonic3k.asm:70026-70027 / 70095-70096), engine landing must
			// likewise restore standing defaults so subsequent ground physics
			// uses Tails's own radii (CNZ1 trace post-F1815: ROM resets Tails
			// y_radius from $13 to $F at landing, leaving y_pos unchanged;
			// without this engine accumulates a 4-pixel y_pos drift).
			sprite.applyStandingRadii(false);
		}
		if (!(sprite.getRolling() && sprite.getPinballMode() && preservePinballMode)) {
			sprite.setPinballMode(false);
		}
		sprite.setAir(false);
		sprite.setPushing(false);
		sprite.setRollingJump(false);
		sprite.setJumping(false);
		// ROM: s2.asm:37769-37771 - reset flip/tumble state on landing
		sprite.setFlipAngle(0);
		sprite.setFlipType(0);
		sprite.setFlipTurned(false);
		sprite.setFlipsRemaining(0);
		// ROM: s2.asm:37772 - reset look delay counter on landing
		sprite.setLookDelayCounter((short) 0);
		return clearsRolling;
	}

	private void setWalkAnimationAfterRollingLanding(AbstractPlayableSprite sprite) {
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		if (movementRules != null
				&& movementRules.landing().landingWalkWriteSkippedWhileSpindashing()
				&& sprite.getSpindash()) {
			if (movementRules.rollingJumpPinballGateRequiresSpindashFlag()) {
				if (sprite.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile velocityProfile
						&& sprite.getAnimationId() == velocityProfile.getSpindashAnimId()) {
					// S2 aliases pinball_mode to spindash_flag. The engine keeps Obj84's
					// forced-roll guard separate, but an actively charging Spindash animation
					// still proves that the native byte is live, so ResetOnFloor skips Walk.
					return;
				}
			} else {
				// S3K keeps a dedicated spin_dash_flag with no pinball aliasing, so
				// Player_TouchFloor_Check_Spindash's `tst.b spin_dash_flag(a0)` is the
				// whole predicate (sonic3k.asm:24365-24369; Tails :29163-29167). No
				// animation condition: the ROM does not test anim here.
				return;
			}
		}
		int walkAnimationId = sprite.resolveAnimationId(CanonicalAnimation.WALK);
		if (walkAnimationId >= 0) {
			// Looking/crouching are engine-side projections of native anim writes,
			// not independent ROM status bits. Player_TouchFloor's explicit Walk
			// store replaces either projection on the landing frame; otherwise a
			// stale pre-air LookUp flag can mask the new byte (CNZ2 Tails f19845).
			sprite.setLookingUp(false);
			sprite.setCrouching(false);
			sprite.setAnimationId(walkAnimationId);
		}
	}

	/** Landing gSpeed calculation (s2.asm:37584) */
	private void calculateLanding(AbstractPlayableSprite sprite) {
		// ROM: Sonic_HurtStop — when landing from hurt state, zero all velocity.
		// Must check before resetOnFloor() which clears the hurt flag via setAir(false).
		boolean wasHurt = sprite.isHurt();
		int hurtFallAnimationId = sprite.resolveAnimationId(CanonicalAnimation.HURT_FALL);
		boolean forcedHurtFall = hurtFallAnimationId >= 0
				&& sprite.getForcedAnimationId() == hurtFallAnimationId;
		// Save doubleJumpFlag BEFORE resetOnFloor() clears it via setAir(false).
		// ROM (s3.asm:21904-21914) tests the flag before clearing.
		int savedDoubleJumpFlag = sprite.getDoubleJumpFlag();
		boolean resetOwnedWalkPublication = resetOnFloor();
		if (forcedHurtFall) {
			// Object/event owners use the engine forced slot to retain a native
			// HurtFall byte through the airborne player passes. Player_TouchFloor
			// now owns anim=Walk, so release only that semantic override before
			// this frame reaches Animate.
			sprite.setForcedAnimationId(-1);
		}
		// Sonic_Floor writes id_Walk immediately after ResetOnFloor on every
		// accepted floor landing, including a non-rolling fall that carried Wait
		// through the air. Object/platform landings do not pass through this
		// terrain owner and retain their separate post-animation timing (S1
		// 01 Sonic.asm:1527-1602).
		if (!resetOwnedWalkPublication && !sprite.getPinballMode()) {
			setWalkAnimationAfterRollingLanding(sprite);
		}
		if (wasHurt) {
			sprite.setGSpeed((short) 0);
			sprite.setXSpeed((short) 0);
			sprite.setYSpeed((short) 0);
			return;
		}

		short ySpeed = sprite.getYSpeed();
		short xSpeed = sprite.getXSpeed();
		int angle = sprite.getAngle() & 0xFF;

		// ROM processes all landings through angle classification, no early return for ySpeed <= 0
		boolean isSteep = isSteepAngle(angle);

		if (isSteep) {
			// Steep angles: gSpeed from signed Y velocity
			// ROM (s2.asm:37608-37612):
			//   move.w y_vel(a0),inertia(a0)  ; gSpeed = SIGNED y_vel
			//   tst.b  d3
			//   bpl.s  return_1AF8A
			//   neg.w  inertia(a0)            ; Negate if angle >= 0x80
			// Cap check uses signed comparison (ble = branch if less or equal, signed)
			sprite.setXSpeed((short) 0);
			short gSpeed = ySpeed;
			if (gSpeed > YSPEED_LANDING_CAP) {
				gSpeed = YSPEED_LANDING_CAP;
				// ROM (s2.asm:37605-37608) writes capped value back to y_vel:
				//   cmpi.w  #$FC0,y_vel(a0)
				//   ble.s   loc_1AF7C
				//   move.w  #$FC0,y_vel(a0)
				sprite.setYSpeed(gSpeed);
			}
			if ((angle & 0x80) != 0) gSpeed = (short) -gSpeed;
			// S3K's steep air-floor path calls Player_TouchFloor_Check_Spindash
			// before copying y_vel to ground_vel at loc_11FC2 (sonic3k.asm:
			// 24112-24117). BubbleShield_Bounce can rewrite y_vel there, so
			// inertia must observe the post-bounce velocity.
			applyPostLandingAbilities(sprite, savedDoubleJumpFlag);
			gSpeed = sprite.getYSpeed();
			if ((angle & 0x80) != 0) gSpeed = (short) -gSpeed;
			sprite.setGSpeed(gSpeed);
			// ROM does NOT zero y_vel for steep landings (s2.asm:37612-37615 just returns)
		} else {
			boolean isFlat = isFlatAngle(angle);
			if (isFlat) {
				// Flat angles: gSpeed from X velocity
				sprite.setGSpeed(xSpeed);
				sprite.setYSpeed((short) 0);
			} else {
				// Moderate angles: gSpeed from Y velocity / 2
				// ROM (s2.asm:37592): asr y_vel(a0) - arithmetic shift right preserves sign
				// Then (s2.asm:37609-37612): gSpeed = y_vel, negate if angle >= 0x80
				short halfYSpeed = (short) (ySpeed >> 1);
				sprite.setYSpeed(halfYSpeed);
				short gSpeed = halfYSpeed;
				if ((angle & 0x80) != 0) gSpeed = (short) -gSpeed;
				// S3K loc_11FC2 writes ground_vel after
				// Player_TouchFloor_Check_Spindash, so bubble bounce y_vel
				// changes feed inertia on moderate slopes too.
				applyPostLandingAbilities(sprite, savedDoubleJumpFlag);
				gSpeed = sprite.getYSpeed();
				if ((angle & 0x80) != 0) gSpeed = (short) -gSpeed;
				sprite.setGSpeed(gSpeed);
				// ROM does NOT zero y_vel for moderate angles - it leaves the halved value
			}
		}
		if (isFlatAngle(angle)) {
			applyPostLandingAbilities(sprite, savedDoubleJumpFlag);
		}
		releaseDropDash(savedDoubleJumpFlag);
	}

	/**
	 * ROM direct HitFloor landing for movement quadrants 0x40/0xC0.
	 * <p>
	 * S1/S2 write {@code y_vel = 0} and {@code inertia = x_vel} after ResetOnFloor;
	 * S3K's direct floor path does the same before falling through its TouchFloor tail.
	 */
    private void calculateDirectFloorLanding(AbstractPlayableSprite sprite) {
        boolean wasHurt = sprite.isHurt();
        int savedDoubleJumpFlag = sprite.getDoubleJumpFlag();
        boolean resetOwnedWalkPublication = resetOnFloor();
        if (!resetOwnedWalkPublication && !sprite.getPinballMode()) {
            setWalkAnimationAfterRollingLanding(sprite);
        }
        if (wasHurt) {
            // ROM Sonic_HurtStop / Tails hurt-stop zeroes all velocity when the
            // hurt routine touches floor before returning to normal control
            // (sonic3k.asm:24489-24507, 29234-29249). The direct floor path
            // must not rederive inertia from the hurt knockback x_vel.
            sprite.setGSpeed((short) 0);
            sprite.setXSpeed((short) 0);
            sprite.setYSpeed((short) 0);
            return;
        }
        sprite.setYSpeed((short) 0);
        sprite.setGSpeed(sprite.getXSpeed());
        applyPostLandingAbilities(sprite, savedDoubleJumpFlag);
        releaseDropDash(savedDoubleJumpFlag);
    }

	private void applyPostLandingAbilities(AbstractPlayableSprite sprite, int savedDoubleJumpFlag) {
		// Bubble shield bounce check (s3.asm:21904-21914 Player_TouchFloor tail)
		// ROM: Only Sonic (character_id 0) can trigger this — Knuckles/Tails have
		// separate jump code that never sets doubleJumpFlag via bubbleShieldBounce.
		PlayerCapabilityRules capabilityRules = playerCapabilityRulesOrNull();
		if (capabilityRules != null && capabilityRules.elementalShieldsEnabled() && savedDoubleJumpFlag != 0
				&& !CutsceneControl.active(sprite)
				&& sprite.getSecondaryAbility() == SecondaryAbility.INSTA_SHIELD) {
			if (sprite.hasShield()
					&& com.openggf.sprites.playable.CrossingMoves.shieldMove(sprite) == ShieldType.BUBBLE) {
				applyBubbleShieldBounce(sprite);
			}
			// Flag already cleared by resetOnFloor→setAir(false), no extra clear needed
		}
	}

	@EngineOnly
	public void applyPostObjectLandingAbilities(AbstractPlayableSprite sprite, int savedDoubleJumpFlag) {
		applyPostLandingAbilities(sprite, savedDoubleJumpFlag);
		releaseDropDash(savedDoubleJumpFlag);
	}

	/**
	 * BubbleShield_Bounce: Re-launch player perpendicular to surface (s3.asm:21921-21955).
	 * On flat ground (angle 0x00): bounces straight up at 0x780 velocity.
	 * On slopes: bounce direction follows surface normal.
	 * Underwater: reduced velocity (0x400).
	 */
	private void applyBubbleShieldBounce(AbstractPlayableSprite sprite) {
		int velocity = PlayerFluidContextAccess.movementUnderwater(sprite) ? 0x400 : 0x780;
		int angle = sprite.getAngle() & 0xFF;
		// Rotate 90° CCW to get surface normal direction (s3.asm:21928: subi.b #$40,d0)
		int rotated = (angle - 0x40) & 0xFF;
		int sin = TrigLookupTable.sinHex(rotated);
		int cos = TrigLookupTable.cosHex(rotated);
		sprite.setXSpeed((short) (sprite.getXSpeed() + ((cos * velocity) >> 8)));
		sprite.setYSpeed((short) (sprite.getYSpeed() + ((sin * velocity) >> 8)));
		// Re-launch into air (s3.asm:21940-21947)
		sprite.setAir(true);
		sprite.setJumping(true);
		sprite.setPushing(false);
		sprite.setAnimationId(2);
		if (!sprite.getRolling()) {
			// loc_12246 (sonic3k.asm:24462-24470) negates the same radius adjustment
			// under Reverse_gravity_flag.
			short preBounceCentreY = sprite.getCentreY();
			sprite.setRolling(true);
			applyRollRadiusShift(preBounceCentreY, true);
		}
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.BUBBLE_ATTACK, audioManager);
		var shield = sprite.getShieldObject();
		if (shield != null) shield.onAbilityActivated(2);
	}

	// ========================================
	// ANGLE CLASSIFICATION HELPERS
	// ========================================

	/** Steep: angles near walls (0x20-0x5F, 0xA0-0xDF) */
	private boolean isSteepAngle(int angle) {
		return ((angle + ANGLE_STEEP_OFFSET) & ANGLE_STEEP_MASK) != 0;
	}

	/** Flat: angles near horizontal (0x00-0x0F, 0xF0-0xFF) */
	private boolean isFlatAngle(int angle) {
		return ((angle + ANGLE_FLAT_OFFSET) & ANGLE_FLAT_MASK) == 0;
	}

	/** On steep surface: angles near vertical (skip slope physics) */
	private boolean isOnSteepSurface(int angle) {
		return ((angle + 0x60) & 0xFF) >= 0xC0;
	}

	/** On flat ground for crouch/skid checks */
	private boolean isOnFlatGround() {
		int angle = sprite.getAngle() & 0xFF;
		return ((angle + ANGLE_SLOPE_OFFSET) & ANGLE_SLOPE_MASK) == 0;
	}

	private boolean shouldTriggerGroundSkid(short adjustedGSpeed, boolean turningRight) {
		int angleCheck = ((sprite.getAngle() & 0xFF) + ANGLE_SLOPE_OFFSET) & ANGLE_SLOPE_MASK;
		if (angleCheck != 0) {
			return false;
		}
		// Both S3K braking directions test signed flip_type after the speed
		// threshold and return before writing Stop or changing facing when it is
		// negative (sonic3k.asm:22875-22910, 22941-22976). Rolling drums use
		// flip_type=$80 while the ordinary ground-movement slot still executes.
		if ((sprite.getFlipType() & 0x80) != 0) {
			return false;
		}

		// Retail S1/S2/S3K use the non-FixBugs path here: after storing the
		// adjusted ground speed, the angle test writes only d0's low byte before
		// the skid threshold cmp.w. Preserve that high-byte/zero-low-byte compare
		// so marginal counter-direction movement flips facing on the same frame
		// as the ROM.
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		// KiS2 Sonic_TurnLeft/Right use d1 for the angle probe even with
		// fixBugs=0 (gameRevision=3), preserving the low inertia byte in d0.
		short compareSpeed = movementRules != null && movementRules.groundPose().skidThresholdPreservesLowByte()
				? adjustedGSpeed : (short) (adjustedGSpeed & 0xFF00);
		boolean crossesSkidThreshold = turningRight
				? compareSpeed <= -SKID_SPEED_THRESHOLD
				: compareSpeed >= SKID_SPEED_THRESHOLD;
		if (!crossesSkidThreshold) {
			return false;
		}

		// S3K MoveLeft/MoveRight test flip_type with BMI after the retail
		// high-byte threshold comparison and before writing Stop animation,
		// facing, SFX, or dust (sonic3k.asm sub_14C20/sub_14CAC).  S1/S2 do
		// not publish this state; the engine's flip_type writers are S3K
		// object ports, so the native sign bit is the smallest accurate gate.
		return (sprite.getFlipType() & 0x80) == 0;
	}

	// ========================================
	// UTILITY HELPERS
	// ========================================

	/**
	 * Bootstrap-only seed for the jump-press edge tracker. Trace replay's
	 * title-card prelude does not invoke this manager (sidekick-only warmup),
	 * so {@code jumpPrevious} stays {@code false}. If the BK2 movie was
	 * already holding A/B/C across the title-card boundary, the first
	 * {@link #storeInputState} call on the first compared frame would
	 * compute {@code inputJumpPress = (jump && !false) = true} and fire
	 * {@code doJump} one frame before the ROM (s2.asm:36253-36260
	 * Obj01_Control reads {@code Ctrl_1_Press}; V-int's edge detector
	 * already cleared the bit because the button was held throughout
	 * title-card frames).
	 *
	 * <p>Call once during {@code TraceReplaySessionBootstrap.applyBootstrap}
	 * with the last title-card-frame BK2 jump state to mirror the ROM
	 * post-title-card edge state. Comparison-only — no trace data is read
	 * or written by this hook.
	 */
	@EngineOnly
	public void primeJumpPreviousForBootstrap(boolean jumpHeldAtPriorBk2Frame) {
		this.jumpPrevious = jumpHeldAtPriorBk2Frame;
	}

	private void storeInputState(boolean up, boolean down, boolean left, boolean right, boolean jump) {
		storeInputState(up, down, left, right, jump, up, down, false);
	}

	private void storeInputState(boolean up, boolean down, boolean left, boolean right, boolean jump,
			boolean padUp, boolean padDown, boolean retainedLogicalInput) {
		inputUp = up;
		inputDown = down;
		// playerCtrlTap Up/Down bits for the timed charge model's double tap. The tap is the
		// pad's edge (p1CtrlData, copied to playerCtrl by ObjSonic_Main, Main.asm:296-298), so it
		// follows the pad while the hurt routine runs instead: an Up held through a hurt bounce
		// is no fresh press on landing.
		inputUpPress = up && !upPrevious;
		inputDownPress = down && !downPrevious;
		upPrevious = padUp;
		downPrevious = padDown;
		inputLeft = left;
		inputRight = right;
		inputJump = sprite.isHurt() ? false : jump;
		boolean suppressJumpPress = sprite.consumeSuppressNextJumpPress();
		if (retainedLogicalInput) {
			inputJumpPress = sprite.isLogicalJumpPressActive() && !suppressJumpPress;
		} else if (sprite.isCpuControlled()) {
			// ROM Tails CPU writes the whole delayed Ctrl_1_Logical word into
			// Ctrl_2_Logical (s2.asm:38939-38946, 39025-39027), so the held bits
			// and the press low-byte both come from the leader's delayed sample.
			// In the engine, the press edge is conveyed via forcedJumpPress
			// (set by SpriteManager when SidekickCpuController.getInputJumpPress()
			// is true). Computing a fresh (jump && !jumpPrevious) edge against
			// Tails' own jumpPrevious would manufacture a spurious press whenever
			// the leader's delayed held bit transitions from clear to set without
			// a corresponding press edge — the bootstrap held-jump case is the
			// canonical example (CNZ2 trace frame 16: leader's BK2 prelude held
			// jump, Tails reads the held bit but recorded_press=false). The CPU
			// controller is the authoritative source for Tails' Ctrl_2_Press low
			// byte, so consume the forced press signal directly.
			inputJumpPress = sprite.isForcedJumpPress() && !suppressJumpPress;
		} else {
			// The ROM never derives the press bit from the logical held bit. The
			// pressed byte is produced once per frame by Poll_Controller, straight
			// from the hardware pad and independently of any control lock:
			//   move.b (a0),d1 / eor.b d0,d1 / move.b d0,(a0)+ / and.b d0,d1
			//   / move.b d1,(a0)+            (docs/skdisasm/sonic3k.asm:1310-1327,
			// mirrored by S1 ReadJoypads and S2 s2.asm ReadJoypads).
			// Sonic_Control then copies the WHOLE word -- held byte and already
			// computed pressed byte together -- into Ctrl_1_logical, and skips the
			// copy entirely while Ctrl_1_locked is set
			// (docs/skdisasm/sonic3k.asm:22004-22007 loc_10BF0, :21577-21581
			// loc_10760). So a button that was already held when the lock lifted
			// contributes NO press on the unlock frame: its edge was consumed by
			// Poll_Controller several frames earlier, while control was locked.
			inputJumpPress = ((jump && sprite.isJumpJustPressed()) && !suppressJumpPress)
					|| sprite.isForcedJumpPress();
		}
		sprite.setForcedJumpPress(false); // consume one-shot signal
		jumpPrevious = jump;
	}

	private void handleDebugMovement(boolean up, boolean down, boolean left, boolean right, boolean speedUp,
			boolean slowDown) {
		double multiplier = 1.0;
		if (speedUp) {
			multiplier *= 2.0;
		}
		if (slowDown) {
			multiplier *= 0.5;
		}
		int moveSpeed = (int) Math.max(1, Math.round(DEBUG_MOVE_SPEED * multiplier));

		if (left) sprite.setX((short) (sprite.getX() - moveSpeed));
		if (right) sprite.setX((short) (sprite.getX() + moveSpeed));
		if (up) sprite.setY((short) (sprite.getY() - moveSpeed));
		if (down) sprite.setY((short) (sprite.getY() + moveSpeed));
	}

	private void handleTestKey(boolean testKey) {
		if (testKey && !testKeyPressed) {
			testKeyPressed = true;
			sprite.setGroundMode(switch (sprite.getGroundMode()) {
				case GROUND -> GroundMode.RIGHTWALL;
				case RIGHTWALL -> GroundMode.CEILING;
				case CEILING -> GroundMode.LEFTWALL;
				case LEFTWALL -> GroundMode.GROUND;
			});
		}
		if (!testKey) testKeyPressed = false;
	}

	private void updatePushingOnDirectionChange(boolean left, boolean right) {
		// Sonic_Move and Tails_Move skip their direction writes while sliding
		// (s2.asm:36551-36565,39673-39685).
		if (sprite.isSliding()) {
			return;
		}
		short gSpeed = sprite.getGSpeed();
		// S2/S3K MoveLeft/MoveRight clear Status_Push only after the
		// opposite-direction deceleration path is skipped. With positive
		// ground_vel, MoveLeft decelerates and returns before bset Status_Facing /
		// bclr Status_Push; with negative ground_vel, MoveRight does the same.
		// See S3K Tails MoveLeft/MoveRight at sonic3k.asm:27837-27855 and
		// 28094-28109. Do not pre-clear push while the player is still braking
		// from the opposite direction.
		//
		// On the facing flip these routines also set prev_anim=Run/1
		// (docs/s1disasm/_incObj/01 Sonic.asm:641-645,707-710;
		// sonic3k.asm:28081 sub_14C20,
		// 28109 sub_14CAC; s2 equivalents), which
		// makes the SAME frame's Animate_Sonic/Animate_Tails clear Status_Push
		// when anim != prev_anim (sonic3k.asm:29399-29404,29721-29726). That
		// frame-end animation clear is independent of whether the character was
		// already pushing when the flip happened: it removes any Status_Push the
		// ground-wall collision sets later in the same frame. Arm the post-ground-
		// wall clear on any grounded, non-rolling facing flip, not only when push
		// was already set before the wall pass. (AIZ2 underwater CPU-Tails wall
		// bounce: the flip frame's wall hit re-sets push, but ROM's prev_anim
		// sentinel still clears it that frame, so push is gone entering the next
		// no-hit frame.)
		//
		// Airborne facing changes are handled by Sonic_ChgJumpDir /
		// Tails_ChgJumpDir and S3K *_InputAcceleration_Freespace; those routines
		// change Status_Facing without clearing Status_Push (s2.asm:40184-40211,
		// sonic3k.asm:28370-28403). HTZ2 f4526 depends on that stale push bit
		// surviving after Obj30 drops CPU Tails into the air.
		boolean groundedFacingFlip = !sprite.getAir() && !sprite.getRolling();
		if (left && !right && sprite.getDirection() == Direction.RIGHT && gSpeed <= 0 && !sprite.getRolling()) {
			if (groundedFacingFlip) {
				sprite.setPushing(false);
				forceGroundFacingFlipAnimationRestart();
				facingFlipForcesPushClearAfterGroundWall = true;
			}
		} else if (right && !left && sprite.getDirection() == Direction.LEFT && gSpeed >= 0 && !sprite.getRolling()) {
			if (groundedFacingFlip) {
				sprite.setPushing(false);
				forceGroundFacingFlipAnimationRestart();
				facingFlipForcesPushClearAfterGroundWall = true;
			}
		}
	}

	private void applyUnderwaterAirGravityReduction() {
		// Underwater gravity reduction
		// Normal airborne: net gravity = 0x38 - 0x28 = 0x10 (s2.asm:39620-39623)
		// Hurt airborne:   net gravity = 0x30 - 0x20 = 0x10 (s2.asm:41066-41069, s1:01 Sonic.asm:1410)
		// The ROM hurt routine (Obj01_Hurt) uses a separate code path with $20 reduction,
		// NOT the $28 used in Obj01_MdAir/MdJump. All three games (S1/S2/S3K) are identical.
		// S3K Tails_FlyingSwimming owns its +$08 flight/swim gravity and skips
		// this generic underwater subtraction (sonic3k.asm:27610, 27673).
		if (!PlayerFluidContextAccess.movementUnderwater(sprite) || isTailsFlightPhysicsActive(sprite) && !tailsFlightActivatedThisFrame) {
			return;
		}
		short reduction = 0x28;
		var modifiers = sprite.getPhysicsModifiers();
		if (modifiers != null) {
			reduction = sprite.isHurt()
					? modifiers.waterHurtGravityReduction()
					: modifiers.waterGravityReduction();
		} else if (sprite.isHurt()) {
			reduction = 0x20;
		}
		sprite.setYSpeed((short) (sprite.getYSpeed() - reduction));
	}

	/**
	 * With Left and Right both held the move runs MoveLeft, then MoveRight, each of which flips the facing on its
	 * own accelerate branch, clears push and writes prev_anim 1 (S1 Sonic_Move/Sonic_MoveLeft, _incObj/01 Sonic.asm:
	 * 634-659, 704-723; Sonic CD ObjSonic_MoveGround, scddisasm src/Level/_Objects/Sonic/Main.asm:847-855, 1243-1247).
	 * {@link #updatePushingOnDirectionChange} covers one held direction before the move; here each turn of the pair
	 * is taken where it happens. Sonic CD R83C-fight rows 3780 and 3783 restart the walk script so.
	 */
	private void bothHeldFacingFlip() {
		sprite.setPushing(false);
		forceGroundFacingFlipAnimationRestart();
		facingFlipForcesPushClearAfterGroundWall = true;
	}

	private void forceGroundFacingFlipAnimationRestart() {
		// The prev_anim=Run sentinel restarts the walk script in every retail
		// game. S1's FixBugs guard only omits Animate_Sonic's Status_Push clear;
		// it does not omit MoveLeft/MoveRight's prev_anim write or the subsequent
		// obAniFrame/obTimeFrame reset
		// (docs/s1disasm/_incObj/01 Sonic.asm:634-659,704-723,2174-2182).
		sprite.publishRunAsPreviousAnimation();
	}

	private void clearFacingFlipPushAfterGroundWallCollision() {
		if (!facingFlipForcesPushClearAfterGroundWall) {
			return;
		}
		PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
		if (animationRules == null || !animationRules.animationChangeClearsPush()) {
			return;
		}
		// S2/S3K MoveLeft/MoveRight clear pushing and force prev_anim=Run when
		// facing flips (s2.asm:36569-36570,36632-36633,39541-39542,39604-39605;
		// sonic3k.asm:27854-27855,28148-28149). Their animation routines then
		// clear pushing when anim differs from prev_anim (s2.asm:38033-38038,
		// 40879-40884; sonic3k.asm:29399-29404,29721-29726), after ground-wall
		// collision can set Status_Push. S1 leaves the animation clear behind a
		// FixBugs guard, so PlayerAnimationRules.animationChangeClearsPush() gates it.
		sprite.setPushing(false);
	}

	private void handleSkid() {
		skidAnimationRefreshedThisFrame = true;
		if (!sprite.getSkidding()) sprite.setSkidding(true);
		com.openggf.sprites.playable.PlayerAbilityAudio.play(sprite, GameSound.SKID, audioManager);
		advanceSkidDustTimer();
	}

	boolean isSkidAnimationRefreshedThisFrame() {
		return skidAnimationRefreshedThisFrame;
	}

	void advanceFixedSkidDustWhileStopAnimPersists() {
		advanceFixedSkidDustWhileStopAnimPersists(Integer.MIN_VALUE);
	}

	void advanceFixedSkidDustWhileStopAnimPersists(int frameCounter) {
		PowerUpRules rules = powerUpRulesOrNull();
		if (rules == null || !rules.fixedSkidDustAllocatesAfterDynamicObjectPass()) {
			return;
		}
		if (!(sprite.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile)) {
			return;
		}
		// loc_18CB6 (sonic3k.asm:34120-34133) and Obj08_CheckSkid
		// (docs/kis2disasm/s2.asm:45910-45927) read the slide byte even
		// in a non-control routine. The parent's own floor reset clears it.
		GlideLandingDustPolicy glideDust = null;
		if (sprite.getSecondaryAbility() == SecondaryAbility.GLIDE
				&& sprite.getDoubleJumpFlag() == 3 && sprite.isFixedSkidDustActive()) {
			glideDust = glideLandingDustPolicy();
		}
		if (glideDust == null && (sprite.isHurt() || sprite.getDead())) {
			sprite.setFixedSkidDustActive(false);
			return;
		}
		int skidAnimId = profile.getSkidAnimId();
		if (glideDust == null && (skidAnimId < 0 || sprite.getAnimationId() != skidAnimId)) {
			fixedSkidDustTickPending = false;
			sprite.setSkidDustTimer(0);
			sprite.setFixedSkidDustActive(false);
			return;
		}
		if (frameCounter != Integer.MIN_VALUE && lastFixedSkidDustTickFrame == frameCounter) {
			return;
		}
		lastFixedSkidDustTickFrame = frameCounter;
		fixedSkidDustTickPending = false;
		processingFixedSkidDustTick = true;
		try {
			advanceSkidDustTimer(glideDust);
		} finally {
			processingFixedSkidDustTick = false;
		}
	}

	private boolean wallGrabSuppressed() {
		var host = sprite.currentGameModule();
		var suppression = host == null ? null : host.getGameService(WallGrabSuppression.class);
		return suppression != null && suppression.isSuppressed();
	}

	private GlideLandingDustPolicy glideLandingDustPolicy() {
		var host = sprite.currentGameModule();
		return host == null ? null : host.getGameService(GlideLandingDustPolicy.class);
	}

	@EngineOnly
	public int captureLastFixedSkidDustTickFrame() {
		return lastFixedSkidDustTickFrame;
	}

	@EngineOnly
	public void restoreLastFixedSkidDustTickFrame(int frameCounter) {
		lastFixedSkidDustTickFrame = frameCounter;
	}

	private void advanceSkidDustTimer() {
		advanceSkidDustTimer(null);
	}

	private void advanceSkidDustTimer(GlideLandingDustPolicy glideDust) {
		// ROM Obj08_CheckSkid keeps ticking the fixed Sonic_Dust/Tails_Dust
		// object while the parent remains in the Stop animation; entering
		// Sonic_TurnLeft/Right only switches the dust object into that routine
		// and seeds mapping_frame=$15 (docs/s2disasm/s2.asm:36927-36929,
		// 36988-36990, 42759-42797).
		PowerUpRules rules = powerUpRulesOrNull();
		sprite.setFixedSkidDustActive(true);
		if (!processingFixedSkidDustTick
				&& rules != null
				&& rules.fixedSkidDustAllocatesAfterDynamicObjectPass()) {
			fixedSkidDustTickPending = true;
			return;
		}
		int dustTimer = sprite.getSkidDustTimer() - 1;
		if (dustTimer < 0) {
			dustTimer = 3;
			// loc_18CE4 reloads the timer before checking Status_Underwater
			// for both the stop and glide paths (sonic3k.asm:34120-34144).
			var policy = glideDust != null ? glideDust : glideLandingDustPolicy();
			if (policy == null || policy.canEmit(sprite)) {
				if (glideDust != null) {
					SkidDustObjectInstance.spawnFromGlideSlide(sprite);
				} else {
					SkidDustObjectInstance.spawn(sprite);
				}
			}
		}
		sprite.setSkidDustTimer(dustTimer);
	}

	private void updateCrouchState(boolean moveLockActiveAtDispatch) {
		// S3K: allow ducking while moving at speeds below the roll threshold.
		// ROM: sonic3k.asm:23258-23275 (SonicKnux_Roll) — down pressed + |gSpeed| < $100
		// + not left/right + not on object → enter duck animation.
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		short movingThreshold = (movementRules != null) ? movementRules.groundPose().movingCrouchThreshold() : 0;
		boolean publishLockedCpuRollAnimation = movingThreshold > 0 && moveLockActiveAtDispatch
				&& sprite.isCpuControlled() && !sprite.isSliding() && sprite.getForcedAnimationId() < 0;
		if (publishLockedCpuRollAnimation && !inputDown && !inputRawLeft && !inputRawRight
				&& sprite.getAnimationId() == getDuckAnimId()) {
			// loc_14FAA (sonic3k.asm:28521-28525) restores Walk when the held directions clear.
			int walk = sprite.resolveAnimationId(CanonicalAnimation.WALK);
			if (walk >= 0) sprite.setAnimationId(walk);
		}
		boolean nativePlayerSlotOnObject = sprite.isOnObject();
		int movingCrouchSpeed = preRollGroundSpeed != NO_PRE_FRICTION_SNAPSHOT
				? preRollGroundSpeed
				: sprite.getGSpeed();
		if (movingThreshold > 0 && inputDown && !inputRawLeft && !inputRawRight
				&& !sprite.getAir() && !sprite.getRolling() && !sprite.getSpindash()
				&& Math.abs(movingCrouchSpeed) < movingThreshold) {
			// Sonic_Move branches past every animation write while move_lock is
			// active. SonicKnux_Roll then tests the live Status_OnObj bit before
			// writing Duck (sonic3k.asm:22494,23298-23300); only object routines
			// write that bit, so it is still the value the player slot entered with.
			if (nativePlayerSlotOnObject
					&& sprite.getAnimationManager().isGroundMovementAnimationSuppressed()) {
				sprite.setCrouching(false);
				sprite.setBalanceState(0);
				return;
			}
			if (nativePlayerSlotOnObject) {
				// Without move_lock, Sonic_Move already owns the ordinary Duck
				// write even while the player stands on an object's interior.
				// Continue into the shared standing-still decision below.
			} else {
			// SonicKnux_Roll/Tails_Roll run after the ground-input routine and
			// unconditionally write Duck at low speed while Down is held. That
			// later write supersedes the Balance animation selected by
			// Sonic_Move/Tails_Move, but it does not undo that routine's facing
			// write (sonic3k.asm:23258-23275,28498-28523).
			if (preMoveBalanceEvaluated && preMoveBalanceState != 0) {
				sprite.setDirection(preMoveBalanceDirection);
			}
			sprite.setCrouching(true);
			sprite.setLookingUp(false); // the later Roll Duck write replaces Move's LookUp
			sprite.setBalanceState(0);
			if (publishLockedCpuRollAnimation) {
				// Tails_Roll consumes the resolved CPU input from this movement
				// dispatch after Tails_InputAcceleration_Path skips the Move pose.
				// Publish the raw Roll write here while the logical input is live.
				// Tails_Roll (sonic3k.asm:28498-28515).
				int duck = getDuckAnimId();
				if (duck >= 0) sprite.setAnimationId(duck);
			}
			return;
			}
		}

		// ROM s2.asm:36237-36245: Balance/crouch/lookup checks happen when standing still
		// on flat ground (angle + 0x20 & 0xC0 == 0) and not moving (inertia == 0).
		// ROM tests inertia BEFORE ground friction (S1 _incObj/01 Sonic.asm:373,
		// S2 s2.asm:36568 Sonic / 39689 Tails, friction at s2.asm:36768-36786), so use
		// the pre-friction snapshot captured in doGroundMove. Without it, a player
		// whose inertia decays to 0 this frame ducks one frame early; for S2 CPU Tails
		// that early duck flips Tails_CheckSpindash ahead of Tails_Jump (s2.asm:
		// 39594-39596) so Tails spindashes instead of jumping (MCZ1 f2362).
		short standingInertia = preFrictionGroundSpeed != NO_PRE_FRICTION_SNAPSHOT
				? (short) preFrictionGroundSpeed
				: sprite.getGSpeed();
		// Obj01_MdNormal runs Sonic_Move, whose inertia test selects the Wait or
		// Balance animation, before ObjectMove/AnglePos can set Status_InAir
		// (s2.asm:36470-36481,36573-36578), so a grounded dispatch owns the write
		// even when the same frame walks off the floor or an object.
		boolean groundedMoveDispatchRan = preFrictionGroundSpeed != NO_PRE_FRICTION_SNAPSHOT;
		boolean standingStill = standingInertia == 0 && isOnFlatGround()
				&& (groundedMoveDispatchRan || !sprite.getAir())
				&& !sprite.getRolling() && !sprite.getSpindash();

		// Update balance state (checks for ledge edges)
		// ROM: Balance check happens before crouch/lookup in Obj01_LookUpDown
		// The timed-charge tail decides on Sonic CD's own gate, also with a held direction
		// or a held charge (Main.asm:860-866); reuse that decision.
		boolean timedChargeBalanceDecided = timedChargeMovesEnabled() && preMoveBalanceEvaluated;
		if (!moveLockActiveAtDispatch && (timedChargeBalanceDecided || (standingStill
				&& ((!inputLeft && !inputRight) || directionalBrakeReachedZero)))) {
			if (preMoveBalanceEvaluated) {
				// doGroundMove evaluated the ROM balance branch before SpeedToPos
				// and AnglePos. Reuse that result even when it was "not balancing":
				// AnglePos has since refreshed Primary/Secondary_Angle for the
				// player-tail next_tilt/tilt copy, and recomputing here would expose
				// those new bytes one dispatch early (sonic3k.asm:27880-27889,
				// 26215-26244).
				sprite.setBalanceState(preMoveBalanceState);
				sprite.setDirection(preMoveBalanceDirection);
			} else {
				updateBalanceState();
			}
		} else {
			sprite.setBalanceState(0);
		}

		// Crouch check - only if not balancing
		// ROM: You can't crouch while balancing (balance animation takes priority)
		// The duck test follows MoveLeft/MoveRight in the same routine, so a held
		// direction whose brake reached ground_vel 0 still ducks, exactly like the
		// balance branch above (S3K Tails_InputAcceleration_Path
		// sonic3k.asm:27837-27890; Sonic_Move equivalent).
		boolean crouching = !moveLockActiveAtDispatch && inputDown && !sprite.getLookingUp()
				&& ((!inputLeft && !inputRight) || directionalBrakeReachedZero)
				&& standingStill && !sprite.isBalancing()
				// The timed charge tail writes the duck only on .CheckSpindash and .Duck; a
				// Down tap that arms or completes the double tap writes none (.CheckDownPress,
				// Main.asm:1066-1079).
				&& (!timedChargeMovesEnabled() || timedChargeDuckWritten);
		sprite.setCrouching(crouching);
	}

    private void applyUpwardVelocityCap() {
        PlayerStageRoutines routines = stageRoutinesOrNull();
        if (routines != null && !routines.capsUpwardVelocity(sprite)) {
            return;
        }
        if (sprite.getAir() && !jumpPressed && !sprite.getPinballMode()) {
            if (sprite.getYSpeed() < UPWARD_VELOCITY_CAP) {
                sprite.setYSpeed((short) UPWARD_VELOCITY_CAP);
            }
        }
    }

	private short applyDeathMovement() {
		if (skipFastRestartDeathAnimation()) {
			return 0;
		}
		if (sprite.isInDeathRestartRoutine()) {
			tickRestartCountdown();
			return 0;
		}

		PlayerStageRoutines routines = stageRoutinesOrNull();
		if (!sprite.isCpuControlled() && routines != null && routines.locksCameraOnDeadPlayerDispatch()) {
			camera().setScrollLocked(true);
		}

		if (hasFallenPastDeathRestartRow()) {
			PlayerMovementRules movementRules = playerMovementRulesOrNull();
			if (movementRules != null && movementRules.levelBoundary() != null
					&& movementRules.levelBoundary().deathFallRestartHandoffCancelsGravity()) {
				sprite.setYSpeed((short) -sprite.getGravity());
			}
			enterDeathRestartRoutine();
		}

		short oldYSpeed = sprite.getYSpeed();
		// S3K Sonic routine 6 (loc_12390, sonic3k.asm:24558-24573) calls MoveSprite_TestGravity without
		// reading object_control, and Kill_Character does not clear it: an object that kills a
		// controlled player (DDZ loc_8179E sets $81 before the fall) still sees the death arc.
		sprite.setYSpeed((short) (sprite.getYSpeed() + sprite.getGravity()));
		applyFallSpeedCap(); // Sonic CD ObjSonic_Dead moves through ObjMoveGrv (Main.asm:2397-2400)
		sprite.setGSpeed((short) 0);
		if (!deathKeepsXSpeed()) {
			sprite.setXSpeed((short) 0);
		}
		return oldYSpeed;
	}

	private boolean deathKeepsXSpeed() {
		PlayerStageRoutines routines = stageRoutinesOrNull();
		return routines != null && routines.deathKeepsXSpeed(sprite);
	}

	private boolean hasFallenPastDeathRestartRow() {
		Camera camera = camera();
		if (camera == null) {
			return false;
		}
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		PlayerLevelBoundaryRules boundaryRules =
				movementRules != null ? movementRules.levelBoundary() : null;
		int reference = boundaryRules != null
				&& boundaryRules.deathFallBottomReferenceIsCameraBottomBoundary()
				? camera.getMaxY()
				: camera.getY();
		if (isReverseGravityActive()) {
			// S3K loc_123DE (sonic3k.asm:24589-24596): the dead player's off-screen
			// test is rebuilt, not mirrored. The flag branch is
			//   subi.w #$10,d0 / cmp.w y_pos(a0),d0 / bge.w loc_12410
			// against the upright
			//   addi.w #$100,d0 / cmp.w y_pos(a0),d0 / bge.w locret
			// so the restart fires once the corpse has risen to Camera_Y_pos - $10,
			// off the top of the screen -- the only way out for a corpse whose growing
			// positive y_vel MoveSprite_TestGravity integrates upward. The two offsets
			// are $10 and $100, not mirrors of each other, and the reverse side carries
			// no competition-mode $70 adjustment (that subi.w sits on the upright path).
			return sprite.getCentreY() <= reference - 0x10;
		}
		return sprite.getCentreY() > reference + 0x100;
	}

	/**
	 * A run whose policy restarts fast lets the dead main player cut the death animation short:
	 * a jump press once it has spent {@link GameplayRunPolicy#FAST_RESTART_SKIP_FRAMES} executed
	 * movement updates dead requests the reload at once. The count is this player's own dead
	 * updates (one per executed level step, {@link #deathElapsedFrames}), not
	 * {@code V_int_run_count} or wall time, so a replay of the same inputs skips on the same
	 * step. Stock deaths never reach this branch.
	 *
	 * @return true when the reload was requested this update and the corpse stays put
	 */
	private boolean skipFastRestartDeathAnimation() {
		if (sprite.isCpuControlled() && sprite.getCpuController() != null) {
			return false;
		}
		LevelManager level = levelManager();
		if (level == null || !level.runPolicy().fastDeathRestart()) {
			return false;
		}
		boolean skip = deathElapsedFrames >= GameplayRunPolicy.FAST_RESTART_SKIP_FRAMES
				&& sprite.isJumpJustPressed()
				&& !(sprite.isInDeathRestartRoutine() && sprite.getDeathCountdown() == 0);
		if (deathElapsedFrames < Integer.MAX_VALUE) {
			deathElapsedFrames++;
		}
		if (!skip) {
			return false;
		}
		// Park the corpse in the restart routine with no countdown left, so it stays put and
		// the routine never requests a second reload.
		sprite.setDeathCountdown(0);
		sprite.enterDeathRestartRoutine(0);
		level.requestRespawn();
		return true;
	}

	private void enterDeathRestartRoutine() {
		if (sprite.isCpuControlled() && sprite.getCpuController() != null) {
			sprite.enterDeathRestartRoutine(DEATH_RESTART_DELAY_FRAMES);
			return;
		}
		LevelManager level = levelManager();
		if (level != null && level.runPolicy().fastDeathRestart()) {
			// GameplayRunPolicy.DeathRestart.FAST_FROM_START keeps the shipped restart delay
			// (move.w #60 into the restart countdown) and drops the rest of the branch: the
			// life decrement and the GAME OVER / TIME OVER objects of Sonic_HandleDeath
			// (S1 Sonic_HandleDeath, 01 Sonic.asm:2011-2054), CheckGameOver / Obj01_ResetLevel (S2
			// s2.asm:38274-38317) and loc_12432 / loc_12498 (S3K sonic3k.asm:24621-24659).
			// The countdown's expiry then requests the reload as Sonic_ResetLevel,
			// Obj01_Gone and loc_1257C do, which the run's fast restart owns.
			sprite.enterDeathRestartRoutine(DEATH_RESTART_DELAY_FRAMES);
			return;
		}
		GameStateManager gameState = gameState();
		if (gameState != null) {
			gameState.loseLife();
		}
		boolean gameOver = gameState != null && gameState.getLives() == 0;
		boolean timeOver = !gameOver && isTimeOverFlagged();
		sprite.enterDeathRestartRoutine(
				gameOver || timeOver ? 0 : DEATH_RESTART_DELAY_FRAMES);
		if (gameOver || timeOver) {
			// The same frame loads the GAME/OVER or TIME/OVER object pair, plays
			// the game over music and queues the card's art (S1 01
			// Sonic.asm:2019-2049, S2 s2.asm:38284-38316, S3K
			// sonic3k.asm:24628-24656); the pair then owns everything downstream.
			GameOverFlowProvider.begin(levelManager(), timeOver);
		}
	}

	private boolean isTimeOverFlagged() {
		LevelState levelState = sprite.currentLevelState();
		return levelState != null && levelState.isTimeOver();
	}

	private void tickRestartCountdown() {
		if (!sprite.tickDeathCountdown()) {
			return;
		}
		if (sprite.isCpuControlled() && sprite.getCpuController() != null) {
			sprite.getCpuController().despawn();
		} else {
			levelManager().requestRespawn();
		}
	}

	/**
	 * Accelerate left (negative direction) with per-game speed capping.
	 *
	 * S1 (inputAlwaysCapsGroundSpeed=true): Always clamps to -max, even if
	 * speed was already beyond max from slopes/springs.
	 * ROM: s1disasm/_incObj/01 Sonic.asm:507-512 — unconditional clamp.
	 *
	 * S2/S3K (inputAlwaysCapsGroundSpeed=false): Preserves speeds above max.
	 * ROM: s2.asm:36547-36556 — undo accel if was already >= max.
	 */
	private short accelerateLeft(short gSpeed, short runAccel, short max) {
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		boolean alwaysCap = movementRules != null && movementRules.inputAlwaysCapsGroundSpeed();

		if (alwaysCap) {
			// S1: sub, then unconditional clamp
			gSpeed -= runAccel;
			if (gSpeed < -max) gSpeed = (short) -max;
		} else {
			// S2/S3K: only accelerate if below max — preserve existing high speed
			if (gSpeed > -max) {
				gSpeed -= runAccel;
				if (gSpeed < -max) gSpeed = (short) -max;
			}
		}
		return gSpeed;
	}

	/**
	 * Accelerate right (positive direction) with per-game speed capping.
	 *
	 * S1 (inputAlwaysCapsGroundSpeed=true): Always clamps to max.
	 * ROM: s1disasm/_incObj/01 Sonic.asm:555-558 — unconditional clamp.
	 *
	 * S2/S3K (inputAlwaysCapsGroundSpeed=false): Preserves speeds above max.
	 * ROM: s2.asm:36610-36616 — undo accel if was already >= max.
	 */
	private short accelerateRight(short gSpeed, short runAccel, short max) {
		PlayerMovementRules movementRules = playerMovementRulesOrNull();
		boolean alwaysCap = movementRules != null && movementRules.inputAlwaysCapsGroundSpeed();

		if (alwaysCap) {
			// S1: add, then unconditional clamp
			gSpeed += runAccel;
			if (gSpeed > max) gSpeed = max;
		} else {
			// S2/S3K: only accelerate if below max — preserve existing high speed
			if (gSpeed < max) {
				gSpeed += runAccel;
				if (gSpeed > max) gSpeed = max;
			}
		}
		return gSpeed;
	}

	private short applyFriction(short speed, short friction) {
		if (speed > 0) {
			speed -= friction;
			if (speed < 0) speed = 0;
		} else if (speed < 0) {
			speed += friction;
			if (speed > 0) speed = 0;
		}
		return speed;
	}

	private void calculateXYFromGSpeed() {
		short gSpeed = sprite.getGSpeed();
		int hexAngle = sprite.getAngle() & 0xFF;
		sprite.setXSpeed((short) ((gSpeed * TrigLookupTable.cosHex(hexAngle)) >> 8));
		sprite.setYSpeed((short) ((gSpeed * TrigLookupTable.sinHex(hexAngle)) >> 8));
	}

	// Legacy test hooks now delegate to the authoritative CollisionSystem path.
	private void updateGroundMode() {
		int angle = sprite.getAngle() & 0xFF;
		boolean angleIsNegative = angle >= 0x80;
		int sumWith20 = (angle + 0x20) & 0xFF;
		boolean sumIsNegative = sumWith20 >= 0x80;
		int result = (angleIsNegative == sumIsNegative) ? (angle + 0x1F) & 0xFF : sumWith20;
		int modeBits = result & 0xC0;

		GroundMode newMode = switch (modeBits) {
			case 0x00 -> GroundMode.GROUND;
			case 0x40 -> GroundMode.LEFTWALL;
			case 0x80 -> GroundMode.CEILING;
			default -> GroundMode.RIGHTWALL;
		};

		if (newMode != sprite.getGroundMode()) {
			sprite.setGroundMode(newMode);
		}
	}

	private void doTerrainCollisionAir(SensorResult[] ignored) {
		SensorResult lowestResult = null;
		for (SensorResult result : ignored) {
			if (result != null && (lowestResult == null || result.distance() < lowestResult.distance())) {
				lowestResult = result;
			}
		}
		if (sprite.getYSpeed() < 0 || lowestResult == null || lowestResult.distance() >= 0) {
			return;
		}

		short ySpeedPixels = (short) (sprite.getYSpeed() >> 8);
		short threshold = (short) (-(ySpeedPixels + 8));
		boolean canLand = (ignored[0] != null && ignored[0].distance() >= threshold)
				|| (ignored[1] != null && ignored[1].distance() >= threshold);

		if (!canLand) {
			return;
		}

		// ROM-accurate: collision adjustment uses add.w/sub.w on pixel position,
		// preserving subpixel fraction. Using shiftX/shiftY instead of setX/setY.
		byte distance = lowestResult.distance();
		switch (lowestResult.direction()) {
			case UP -> sprite.shiftY(-distance);
			case DOWN -> sprite.shiftY(distance);
			case LEFT -> sprite.shiftX(-distance);
			case RIGHT -> sprite.shiftX(distance);
		}

		if ((lowestResult.angle() & 0x01) != 0) {
			sprite.setAngle((byte) 0x00);
		} else {
			sprite.setAngle(lowestResult.angle());
		}
		calculateLanding(sprite);
		updateGroundMode();
	}

	/**
	 * ROM-accurate speed threshold for ground attachment (s2.asm:42727, 42794, 42861).
	 * Uses X velocity for GROUND/CEILING modes, Y velocity for wall modes.
	 *
	 * ROM uses mvabs.b which takes the HIGH BYTE (integer pixels) of velocity:
	 *   mvabs.b  x_vel(a0),d0  ; for ceiling
	 *   mvabs.b  y_vel(a0),d0  ; for walls
	 *
	 * No fallback to gSpeed - ROM uses raw velocity bytes directly.
	 */
	private int getSpeedForThreshold() {
		// Player_WalkVertL (sonic3k.asm:19122-19140) uses the Y-speed byte
		// of the current AnglePos wall dispatch. An object can change angle
		// before AnglePos has updated the cached ground mode.
		return CollisionSystemInternalAccess.groundAttachmentUsesYSpeed(sprite)
				? Math.abs(sprite.getYSpeed() >> 8)
				: Math.abs(sprite.getXSpeed() >> 8);
	}

	private boolean hasEnoughHeadroom(int hexAngle) {
		return collisionSystem().hasEnoughHeadroom(sprite, hexAngle);
	}

	private void clearRidingObject() {
		collisionSystem().clearRidingObject(sprite);
	}

	private int getDuckAnimId() {
		SpriteAnimationProfile profile = sprite.getAnimationProfile();
		if (profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
			return velocityProfile.getDuckAnimId();
		}
		return -1;
	}

	private void setSpindashAnimation() {
		SpriteAnimationProfile profile = sprite.getAnimationProfile();
		if (profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
			int spindashAnimationId = velocityProfile.getSpindashAnimId();
			sprite.setAnimationId(spindashAnimationId);
			sprite.setAnimationFrameIndex(0);
			sprite.setAnimationTick(0);
			// Every charge writes anim/prev_anim as the word $0900. The ensuing
			// Animate_Tails/Animate_Sonic pass owns Status_Push clearing; do not
			// publish it here because Sonic_RecordPos runs between movement and
			// animation and must retain the pre-animation status byte
			// (sonic3k.asm:22042-22053,22155-22172,23682-23715,29399-29404).
			PlayerAnimationRules rules = playerAnimationRulesOrNull();
			deferredSpindashAnimationPushClear =
					rules != null && rules.animationChangeClearsPush();
			}
		}

	/**
	 * Applies Animate_Sonic/Animate_Tails' animation-change push clear after the
	 * follower status table has sampled the pre-animation byte.
	 */
	@EngineOnly
	public void applyDeferredSpindashAnimationPushClear() {
		if (!deferredSpindashAnimationPushClear) {
			return;
		}
		deferredSpindashAnimationPushClear = false;
		sprite.setPushing(false);
	}

	private void setRollAnimation() {
		SpriteAnimationProfile profile = sprite.getAnimationProfile();
		if (profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
			sprite.setAnimationId(velocityProfile.getRollAnimId());
			// Spindash release publishes Roll at loc_11C5E (sonic3k.asm:23728-23735).
			// loc_12612 (sonic3k.asm:24779-24788) owns any script restart.
		}
	}

	/** Common pattern: boundary check + sensor update + angle positioning */
	private void doLevelBoundaryAndAnglePos() {
		doLevelBoundary();
		short originalX = sprite.getX();
		short originalY = sprite.getY();
		sprite.updateSensors(originalX, originalY);
		doPublishedAnglePos();
	}

	/** Sensor update + angle positioning */
	private void doAnglePosWithSensorUpdate(short originalX, short originalY) {
		sprite.updateSensors(originalX, originalY);
		doPublishedAnglePos();
	}

	private void doPublishedAnglePos() {
		captureTiltAnglesForGroundDispatch();
		doAnglePos();
	}

	private void publishDirectionalRollAnimation() {
		SpriteAnimationProfile profile = sprite.getAnimationProfile();
		if (profile instanceof ScriptedVelocityAnimationProfile velocityProfile) {
			// RollLeft/RollRight write anim=Roll only when input points with the
			// current inertia (including zero). Opposite-direction deceleration
			// leaves a later object-owned anim byte untouched (S1 01 Sonic.asm:
			// 881-928; S2 s2.asm:37108-37150; S3K sonic3k.asm:23082-23117).
			sprite.setAnimationId(velocityProfile.getRollAnimId());
		}
	}

	private void captureTiltAnglesForGroundDispatch() {
		// Every native AnglePos variant clears both shared angle outputs and
		// returns while Status_OnObj is set (S1 `Sonic AnglePos.asm`:8-13;
		// S2 s2.asm:43013-43018; S3K sonic3k.asm:18772-18777). The player-tail
		// copy therefore publishes 0/0 for the following dispatch. Sampling the
		// terrain below a platform here leaks an empty-side sentinel (3) through
		// an airborne release and makes the first grounded balance pass flip
		// facing one frame before ROM.
		CollisionSystem collisionSystem = collisionSystem();
		if (sprite.isOnObject()) {
			collisionSystem.publishGroundAngleOutputs(true, null, null);
			captureTiltAnglesFromCollisionSystem(collisionSystem);
			return;
		}
		Sensor[] groundSensors = sprite.getGroundSensors();
		if (groundSensors == null || groundSensors.length < 2) {
			return;
		}
		// Player_AnglePos leaves the two FindFloor angle outputs in the global
		// Primary_Angle/Secondary_Angle bytes. The player tail copies them to
		// next_tilt/tilt only after the movement dispatch (S3K Tails:
		// sonic3k.asm:26255-26284). Grounded AnglePos publishes through this path;
		// airborne collision publishes directly through CollisionSystem. Sample before doAnglePos can
		// snap the player: the ROM globals retain the angles produced by that
		// routine's probes.
		// Floor and ceiling AnglePos probe x + x_radius into Primary_Angle; both wall
		// modes probe the upper edge, y - x_radius, into Primary_Angle and the lower
		// edge into Secondary_Angle: S3K Player_WalkVertR (sonic3k.asm:18920-18949) and
		// Player_WalkVertL (19079-19109); S2 Sonic_WalkVertR (s2.asm:43156-43182) and
		// Sonic_WalkVertL (43289-43315); S1 Sonic_WalkVertR (Sonic AnglePos.asm:215-242)
		// and Sonic_WalkVertL (360-388). The wall rotations place groundSensors[0] on
		// that upper edge, so it is the Primary probe there.
		com.openggf.game.GroundMode mode = sprite.getGroundMode();
		boolean wallMode = mode == com.openggf.game.GroundMode.RIGHTWALL
				|| mode == com.openggf.game.GroundMode.LEFTWALL;
		SensorResult primary = groundSensors[wallMode ? 0 : 1].scan();
		SensorResult secondary = groundSensors[wallMode ? 1 : 0].scan();
		collisionSystem.publishGroundAngleOutputs(false, secondary, primary);
		captureTiltAnglesFromCollisionSystem(collisionSystem);
	}

	private void captureTiltAnglesFromCollisionSystem(CollisionSystem collisionSystem) {
		if (hurtRoutineDispatch) {
			// The copy sits in the control routine only: S3K Tails_Control loc_138AA
			// (sonic3k.asm:26283-26284), Sonic_Control (25758-25759); S2 Obj01_Control
			// (s2.asm:36252-36253) and Obj02_Control (38988-38989); S1 Sonic_Control
			// (01 Sonic.asm:83-84); Sonic CD PlayerMain (src/objects/player.asm:318-319). The hurt routine,
			// S3K Tails loc_1569C (sonic3k.asm:29214-29226), lands through sub_15716 ->
			// Tails_DoLevelCollision and returns without it, so the first control frame
			// after a hurt landing balances on the pair from before the hit.
			return;
		}
		latchedNextTilt = collisionSystem.getPrimaryAngleOutput();
		latchedTilt = collisionSystem.getSecondaryAngleOutput();
	}

	// ========================================
	// BALANCE DETECTION (ROM s2.asm:36246-36373)
	// ========================================

	/**
	 * ROM-accurate balance detection for ledge edges.
	 * Sets sprite balance state (0 = not balancing, 1-4 = balance animation level).
	 *
	 * This implements Obj01_LookUpDown balance checks from s2.asm:36246-36373.
	 * Balance is checked when:
	 * - Sprite is standing still (gSpeed == 0)
	 * - Sprite is on flat ground (angle near 0)
	 * - Directional acceleration/braking has left inertia at zero
	 *
	 * Two types of edge detection:
	 * 1. Standing on object edge (status.player.on_object set)
	 * 2. Standing on terrain edge (ChkFloorEdge distance >= 12)
	 */
	/**
	 * Returns whether the player would be edge-balancing THIS frame, with no
	 * lasting side effects. ROM Sonic_Balance runs before Sonic_LookUp/Sonic_Duck
	 * and balancing diverts to Sonic_ResetScr (no look-up/down). The engine
	 * normally computes balance in updateCrouchState() AFTER the doGroundMove()
	 * look code, so the look code needs a current-frame read here. updateBalanceState()
	 * sets the balance level and (on an edge) the facing direction; we snapshot and
	 * restore both while retaining the decision for the later moving-crouch bridge.
	 * This preserves the ROM's pre-movement decision point without exposing the
	 * temporary state before updateCrouchState() applies it.
	 *
	 * <p>Callers gate on the standing-still-on-flat-ground precondition. Directional
	 * input suppresses the balance probe unless S1's asymmetric MoveLeft braking
	 * branch has reduced positive inertia to exactly zero. That helper returns
	 * without writing an animation, then the enclosing Move routine immediately
	 * continues through its zero-inertia Wait/Balance tail while Left remains held
	 * (_incObj/01 Sonic.asm:390-431, 634-697).
	 */
	private boolean computeCurrentFrameBalancing() {
		return computeCurrentFrameBalancing(true);
	}

	/**
	 * @param directionalInputSkips Sonic 1's gate: held Left/Right leaves inertia that skips
	 *        the test unless a brake reached zero. The timed-charge tail passes false: it has
	 *        applied Sonic CD's own gate, which a held charge also opens (Main.asm:860-866).
	 */
	private boolean computeCurrentFrameBalancing(boolean directionalInputSkips) {
		if (directionalInputSkips && (inputLeft || inputRight) && !directionalBrakeReachedZero) {
			return false;
		}
		Direction savedDirection = sprite.getDirection();
		int savedBalanceState = sprite.getBalanceState();
		// doGroundMove has only updated its local gSpeed at this point. The exact
		// MoveLeft deceleration-to-zero case must therefore bypass the stale live
		// sprite inertia gate while probing the enclosing Move routine's tail.
		updateBalanceState(true);
		boolean balancing = sprite.isBalancing();
		preMoveBalanceEvaluated = true;
		preMoveBalanceState = sprite.getBalanceState();
		preMoveBalanceDirection = sprite.getDirection();
		// Restore: the real balance state + facing are recomputed at their normal
		// time by updateCrouchState(); this call must leave no trace.
		sprite.setBalanceState(savedBalanceState);
		sprite.setDirection(savedDirection);
		return balancing;
	}

	private void updateBalanceState() {
		updateBalanceState(false);
	}

	private void updateBalanceState(boolean standingStillAtMovementDispatch) {
		// Reset balance state first
		sprite.setBalanceState(0);

		// Balance only applies when standing still on flat ground
		if ((!standingStillAtMovementDispatch && sprite.getGSpeed() != 0) || !isOnFlatGround()) {
			return;
		}

		// Check if standing on an object - check object edge first
		if (sprite.isOnObject()) {
			checkObjectEdgeBalance();
			return;
		}

		// Otherwise check terrain edge balance
		checkTerrainEdgeBalance();
	}

	/**
	 * Check balance when standing on an object (platform, monitor, etc.).
	 *
	 * S2/S3K (extendedEdgeBalance): ROM s2.asm:36246-36318
	 * - d2 = (width * 2) - 2, left threshold < 2, right threshold >= d2
	 * - 4 balance states with precarious/facing-away checks
	 *
	 * S1 (!extendedEdgeBalance): ROM s1disasm/_incObj/01 Sonic.asm:340-351
	 * - d2 = (width * 2) - 4, left threshold < 4, right threshold >= d2
	 * - Single balance state, always forces facing toward edge
	 */
	private void checkObjectEdgeBalance() {
		// Get the object the sprite is standing on
		var objectManager = levelManager().getObjectManager();
		if (objectManager == null) {
			return;
		}
		int interactSlot = sprite.getInteractSlotIndex();
		ObjectInstance latchedObject = sprite.getLatchedSolidObjectInstance();
		if (interactSlot >= 0
				&& objectManager.objectIdInSlot(interactSlot) < 0
				&& (latchedObject == null || latchedObject.isDestroyed())) {
			checkClearedInteractSlotEdgeBalance(objectManager);
			return;
		}

		var ridingObject = objectManager.getRidingObject(sprite);
		if (ridingObject == null) {
			return;
		}

		// Object must be a SolidObjectProvider to get width for balance calculation
		if (!(ridingObject instanceof SolidObjectProvider provider)) {
			return;
		}

		if (ridingObject instanceof com.openggf.level.objects.AbstractObjectInstance objectInstance
				&& objectInstance.suppressesObjectEdgeBalance()) {
			return;
		}

		// For multi-piece solid objects (e.g., CPZ Staircase), use the piece-specific
		// position and params rather than the overall object's base position.
		// In the ROM, each piece is effectively a separate SST with its own x_pos and
		// width_pixels, so the balance check naturally uses piece-local coordinates.
		int objectX;
		SolidObjectParams params;
		int ridingPieceIndex = objectManager.getRidingPieceIndex(sprite);
		boolean useMultiPieceWidth = false;
		if (ridingPieceIndex >= 0 && ridingObject instanceof MultiPieceSolidProvider multiPiece) {
			objectX = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, ridingObject, () -> multiPiece.getPieceX(ridingPieceIndex));
			params = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, ridingObject, () -> multiPiece.getPieceParams(ridingPieceIndex));
			useMultiPieceWidth = true;
		} else {
			objectX = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, ridingObject, ridingObject::getX);
			params = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, ridingObject, provider::getSolidParams);
		}
		if (params == null) {
			return;
		}

		PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
		boolean extended = animationRules != null && animationRules.extendedEdgeBalance();
		boolean singleFacingBalanceSet = usesSingleFacingBalance(animationRules);

		// ROM Sonic_Move (s2.asm:36285) / Tails_Move (s2.asm:39674) read
		// `width_pixels(a1)` from the object's SST for the balance computation,
		// NOT the SolidObject-extended X-check width (which may be
		// `width_pixels + N` for some objects, e.g. SmashableGround uses
		// `width_pixels=$10` for balance but `width_pixels+$B=$1B` for
		// SolidObject's d1 in s2.asm:48703-48705). The engine's
		// `SolidObjectParams.halfWidth()` bakes in any per-object collision
		// extension, so using it here makes Tails report d1 outside the
		// (4, 2*width-4) Balance window on objects like SmashableGround and
		// the Tails_Lookup branch falls through to Tails_Duck, which sets
		// anim=Duck and spuriously triggers Tails_CheckSpindash the next
		// frame when the delayed Ctrl_2 jump-press latches.
		// ROM Sonic_Move / Tails_Move balance reads `width_pixels(a1)` — the
		// object's own SST width byte (s2.asm:36586/39707, sonic3k.asm:22490) —
		// which is neither the rendered on-screen footprint nor the (possibly
		// extended) SolidObject X-check width. AbstractObjectInstance exposes it
		// via getBalanceWidthPixels(); it defaults to getOnScreenHalfWidth()
		// (16 px, correct for SmashableGround and most sprites) and is overridden
		// where the balance width_pixels differs (e.g. the CPZ/WFZ moving
		// platform Obj19, whose subtype width_pixels is $20/$18/$40). Using 16
		// for the platform shifted the d1 edge test by up to 8 px, making the
		// player balance/flip facing on the wrong (left) object edge — observed
		// as a sidekick (Tails CPU) facing latch in CPZ2.
		int objectWidth;
		if (useMultiPieceWidth) {
			MultiPieceSolidProvider multiPiece = (MultiPieceSolidProvider) ridingObject;
			objectWidth = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, ridingObject, () -> multiPiece.getPieceBalanceWidthPixels(ridingPieceIndex));
		} else if (ridingObject instanceof com.openggf.level.objects.AbstractObjectInstance objectInstance) {
			objectWidth = objectInstance.getBalanceWidthPixels();
		} else {
			objectWidth = params.halfWidth();
		}
		int playerX = sprite.getCentreX();

		// ROM formula: d1 = player_x + width - object_x
		// This gives player position relative to left edge of object
		int horizontalPositionWithinObject = playerX + objectWidth - objectX;

		// S1 (non-extended) hard-codes #4 (s1disasm/_incObj/01 Sonic.asm:392).
		// Extended (S2/S3K) reads a per-character shift from PhysicsProfile:
		// Sonic=2 (s2.asm:36287, sonic3k.asm:22500), Tails=4 (s2.asm:39361,
		// sonic3k.asm:27865), Knuckles=2 (sonic3k.asm:31850).
		int balanceShift;
		if (!extended) {
			balanceShift = 4;
		} else {
			PhysicsProfile profile = sprite.getPhysicsProfile();
			balanceShift = profile != null ? profile.onObjectBalanceShift() : 2;
		}
		int leftThreshold = balanceShift;
		int rightEdgeThreshold = (objectWidth * 2) - balanceShift;

		applyObjectEdgeBalance(
				horizontalPositionWithinObject,
				rightEdgeThreshold,
				leftThreshold,
				extended,
				singleFacingBalanceSet);
	}

	/**
	 * ROM object-edge balance dereferences {@code interact(a0)} whenever
	 * {@code Status_OnObj} remains set, even after DeleteObject has cleared that
	 * SST. The cleared slot contributes status/width/x words of zero; retaining
	 * this read matters for the one or more player passes before another routine
	 * clears the stale status bit.
	 */
	private void checkClearedInteractSlotEdgeBalance(ObjectManager objectManager) {
		int interactSlot = sprite.getInteractSlotIndex();
		if (interactSlot < 0 || objectManager.objectIdInSlot(interactSlot) >= 0) {
			return;
		}

		PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
		boolean extended = animationRules != null && animationRules.extendedEdgeBalance();
		boolean singleFacingBalanceSet = usesSingleFacingBalance(animationRules);
		int balanceShift;
		if (!extended) {
			balanceShift = 4;
		} else {
			PhysicsProfile profile = sprite.getPhysicsProfile();
			balanceShift = profile != null ? profile.onObjectBalanceShift() : 2;
		}

		// Cleared SST: width_pixels=0 and x_pos=0. Keep both calculations
		// word-sized so high level coordinates retain the 68000 signed branches.
		int horizontalPositionWithinObject = (short) sprite.getCentreX();
		int rightEdgeThreshold = (short) -balanceShift;
		applyObjectEdgeBalance(
				horizontalPositionWithinObject,
				rightEdgeThreshold,
				balanceShift,
				extended,
				singleFacingBalanceSet);
	}

	private void applyObjectEdgeBalance(
			int horizontalPositionWithinObject,
			int rightEdgeThreshold,
			int leftThreshold,
			boolean extended,
			boolean singleFacingBalanceSet) {
		boolean facingRight = sprite.getDirection() == Direction.RIGHT;

		if (horizontalPositionWithinObject < leftThreshold) {
			// On left edge of object
			if (extended) {
				// S2/S3K: 4-state balance with precarious check
				boolean precarious = horizontalPositionWithinObject < -4;
				boolean facingTowardEdge = !facingRight;
				int balanceState;
				if (singleFacingBalanceSet) {
					restartBalanceOnFacingFlip(facingTowardEdge);
					sprite.setDirection(Direction.LEFT);
					balanceState = singleFacingBalanceState(precarious);
				} else {
					balanceState = facingTowardEdge ? (precarious ? 2 : 1) : (precarious ? 4 : 3);
					if (balanceState == 4) {
						sprite.setDirection(Direction.LEFT);
					}
				}
				sprite.setBalanceState(balanceState);
			} else {
				// S1: single state, force facing toward edge (bset #0 → face left)
				// ROM s1.asm:370-371: bset #0,obStatus(a0)
				applySingleStateEdgeBalance(Direction.LEFT);
			}
		} else if (horizontalPositionWithinObject >= rightEdgeThreshold) {
			// On right edge of object
			if (extended) {
				// S2/S3K: 4-state balance with precarious check
				boolean precarious = horizontalPositionWithinObject >= rightEdgeThreshold + 6;
				boolean facingTowardEdge = facingRight;
				int balanceState;
				if (singleFacingBalanceSet) {
					restartBalanceOnFacingFlip(facingTowardEdge);
					sprite.setDirection(Direction.RIGHT);
					balanceState = singleFacingBalanceState(precarious);
				} else {
					balanceState = facingTowardEdge ? (precarious ? 2 : 1) : (precarious ? 4 : 3);
					if (balanceState == 4) {
						sprite.setDirection(Direction.RIGHT);
					}
				}
				sprite.setBalanceState(balanceState);
			} else {
				// S1: single state, force facing toward edge (bclr #0 → face right)
				// ROM s1.asm:361-362: bclr #0,obStatus(a0)
				applySingleStateEdgeBalance(Direction.RIGHT);
			}
		}
	}

	/**
	 * The single-state balance at an edge on {@code edgeSide}. Sonic 1 turns the player
	 * toward the edge. With {@code PlayerAnimationRules.balanceKeepsFacing} (Sonic CD
	 * .BalanceRight/.BalanceLeft, scddisasm src/Level/_Objects/Sonic/Main.asm:916-935)
	 * the facing is kept: facing the edge selects balance state 1 (anim 6), facing away
	 * state 3, which the CD profile maps to SonAni_Balance2 ($32).
	 */
	private void applySingleStateEdgeBalance(Direction edgeSide) {
		PlayerAnimationRules rules = playerAnimationRulesOrNull();
		if (rules != null && rules.balanceKeepsFacing()) {
			sprite.setBalanceState(sprite.getDirection() == edgeSide ? 1 : 3);
			return;
		}
		sprite.setBalanceState(1);
		sprite.setDirection(edgeSide);
	}

	private void restartBalanceOnFacingFlip(boolean facingTowardEdge) {
		PlayerMovementRules rules = playerMovementRulesOrNull();
		if (facingTowardEdge || rules == null || !rules.groundPose().balanceFacingFlipRestartsScript()
				|| sprite.getSecondaryAbility() != SecondaryAbility.GLIDE) return;
		// KiS2 Sonic_Balance[OnObj]Left/Right: anim=prev_anim=Balance,
		// anim_frame=4, anim_frame_duration=0 when turning toward the edge.
		int balance = sprite.resolveAnimationId(CanonicalAnimation.BALANCE);
		if (balance < 0) return;
		sprite.setAnimationId(balance);
		sprite.getAnimationManager().publishPreviousAnimationId(balance);
		sprite.setAnimationFrameIndex(4);
		sprite.setAnimationTick(0);
	}

	private boolean usesSingleFacingBalance(PlayerAnimationRules animationRules) {
		return (animationRules != null && animationRules.singleFacingBalanceAnimationSet())
				|| profileUsesSingleFacingBalance();
	}

	private boolean profileUsesSingleFacingBalance() {
		PhysicsProfile profile = sprite.getPhysicsProfile();
		return profile != null && profile.singleFacingBalance();
	}

	private int singleFacingBalanceState(boolean precarious) {
		return profileUsesSingleFacingBalance() ? 1 : (precarious ? 2 : 1);
	}

	/**
	 * Check balance when standing on terrain (level floor).
	 *
	 * S2/S3K (extendedEdgeBalance): ROM s2.asm:36322-36373 (Sonic_Balance)
	 * - ChkFloorEdge distance >= 12, next_tilt/tilt == 3
	 * - Secondary probe at ±6px for precarious check → 4 balance states
	 *
	 * S1 (!extendedEdgeBalance): ROM s1disasm/_incObj/01 Sonic.asm:354-375
	 * - ObjFloorDist distance >= 12, objoff_36/objoff_37 == 3
	 * - No precarious check, single balance state, always faces edge
	 */
	private void checkTerrainEdgeBalance() {
		// Use ground sensors to check for floor edge
		Sensor[] groundSensors = sprite.getGroundSensors();
		if (groundSensors == null || groundSensors.length < 2) {
			return;
		}

		// Sonic_Balance explicitly calls ChooseChkFloorEdge (S3K
		// sonic3k.asm:22566-22570; S1/S2 equivalents below). The ROM has
		// no sensor-enable cache: our flags belong to the separate collision
		// quadrant dispatch and can still describe an upward jump, including
		// one on the future side of a rewind. Balance must perform its own
		// floor probes, not mistake an inactive cached probe for empty terrain.
		boolean leftActive = groundSensors[0].isActive();
		boolean rightActive = groundSensors[1].isActive();
		groundSensors[0].setActive(true);
		groundSensors[1].setActive(true);
		try {
			checkTerrainEdgeBalance(groundSensors);
		} finally {
			groundSensors[0].setActive(leftActive);
			groundSensors[1].setActive(rightActive);
		}
	}

	private void checkTerrainEdgeBalance(Sensor[] groundSensors) {
		// Ground sensors are at center ± 9 pixels (for Sonic)
		// Left sensor (index 0) is at center - 9
		// Right sensor (index 1) is at center + 9
		SensorResult leftResult = groundSensors[0].scan();
		SensorResult rightResult = groundSensors[1].scan();

		int leftDist = (leftResult == null) ? 99 : leftResult.distance();
		int rightDist = (rightResult == null) ? 99 : rightResult.distance();

		// Edge threshold - ROM uses 12 ($C) for both S1 and S2
		final int EDGE_THRESHOLD = 12;

		boolean facingRight = sprite.getDirection() == Direction.RIGHT;

		PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
		boolean extended = animationRules != null && animationRules.extendedEdgeBalance();

		if (!extended) {
			// S1: ObjFloorDist probes at CENTER X, not at the ±9 side sensors.
			// ROM s1.asm:354-356: jsr (ObjFloorDist).l / cmpi.w #$C,d1
			// ObjFloorDist uses obX(a0) = sprite center X.
			// Derive the centre probe from the active collision radius instead of
			// assuming Sonic's nine-pixel standing radius. Tails can use a
			// seven-pixel radius after a native shape transition.
			short centerOffset = (short) -groundSensors[0].getX();
			SensorResult centerResult = groundSensors[0].scan(centerOffset, (short) 0);
			int centerDist = (centerResult == null) ? 99 : centerResult.distance();

			if (centerDist < EDGE_THRESHOLD) {
				return; // Center still has ground — not on edge yet
			}

			// Center is over the edge. Sonic_Move reads the angle bytes copied
			// from the preceding AnglePos dispatch, not fresh side distances from
			// this position. A fresh scan can already report an empty side while
			// the native angleright/angleleft bytes still describe the prior
			// supported position (S1 01 Sonic.asm:434-455).
			if (latchedNextTilt == 3) {
				// angleright == 3 → right edge → face right
				applySingleStateEdgeBalance(Direction.RIGHT);
			} else if (latchedTilt == 3) {
				// angleleft == 3 → left edge → face left
				applySingleStateEdgeBalance(Direction.LEFT);
			}
			// Neither latched angle is the empty-tile sentinel: retain Wait.
			return;
		}

		// S2/S3K: ROM Sonic_Balance (s2.asm:36657-36660, sonic3k.asm:22566-22570)
		// first probes ChkFloorEdge at the player's CENTER X (`x_pos(a0)`, a single
		// probe — ChkFloorEdge sets d3=x_pos at s2.asm:44146-44147) and requires the
		// center floor distance >= $C before any balance; otherwise it falls through
		// to Sonic_Lookup/Sonic_Duck (`cmpi.w #$C,d1; blt Sonic_Lookup`). Only once
		// the CENTER is over a >=12px gap does it choose the left/right edge branch.
		// Without this center gate the engine balanced whenever one ±9 side sensor
		// ran off a solid edge while the center still had ground — e.g. CNZ2 Sonic
		// standing on the left lip of a wide invisible solid block (Obj74). That
		// spurious balance suppressed the Duck crouch (updateCrouchState requires
		// !isBalancing), so a held Down+B fired a normal jump instead of charging a
		// spin-dash (s2.asm:37549-37571 Sonic_CheckSpindash requires anim==Duck).
		// The S1 (!extended) branch above already applies this center gate.
		short centerOffset = (short) -groundSensors[0].getX();
		SensorResult centerResult = groundSensors[0].scan(centerOffset, (short) 0);
		int centerDist = (centerResult == null) ? 99 : centerResult.distance();
		if (centerDist < EDGE_THRESHOLD) {
			return; // Center still has ground — ROM branches to Lookup/Duck, no balance.
		}
		// ROM chooses the edge from the prior player-tail copy of
		// Primary_Angle/Secondary_Angle, not from a fresh pair of side probes
		// inside Tails_InputAcceleration_Path (sonic3k.asm:27880-27889).
		if (latchedNextTilt == 3) {
			// S2/S3K: precarious check - scan at center - 6, derived from the
			// active left sensor rather than assuming a nine-pixel radius.
			short precariousOffset = (short) (-6 - groundSensors[0].getX());
			SensorResult precariousResult = groundSensors[0].scan(precariousOffset, (short) 0);
			int precariousDist = (precariousResult == null) ? 99 : precariousResult.distance();
			boolean precarious = precariousDist >= EDGE_THRESHOLD;
			setBalanceForEdge(false, facingRight, precarious ? 0 : 6);
			return;
		}

		if (latchedTilt == 3) {
			// S2/S3K: precarious check - scan at center + 6, derived from the
			// active right sensor rather than assuming a nine-pixel radius.
			short precariousOffset = (short) (6 - groundSensors[1].getX());
			SensorResult precariousResult = groundSensors[1].scan(precariousOffset, (short) 0);
			int precariousDist = (precariousResult == null) ? 99 : precariousResult.distance();
			boolean precarious = precariousDist >= EDGE_THRESHOLD;
			setBalanceForEdge(true, facingRight, precarious ? 0 : 6);
		}
	}

	/**
	 * {@code ObjGetFloorDist} / {@code CheckBlockDown} at the player's centre reports at
	 * least {@code $C} ({@code cmpi.w #$C,d1}, Main.asm:902-904; src/objects/player.asm:855-857):
	 * the floor below the centre ends. Probes the floor itself, as {@link #checkTerrainEdgeBalance()}.
	 */
	private boolean terrainCentreOverLedge() {
		Sensor[] groundSensors = sprite.getGroundSensors();
		if (groundSensors == null || groundSensors.length < 2) {
			return false;
		}
		boolean active = groundSensors[0].isActive();
		groundSensors[0].setActive(true);
		try {
			short centerOffset = (short) -groundSensors[0].getX();
			SensorResult centerResult = groundSensors[0].scan(centerOffset, (short) 0);
			return (centerResult == null ? 99 : centerResult.distance()) >= 12;
		} finally {
			groundSensors[0].setActive(active);
		}
	}

	/**
	 * Scan floor at player position with X offset.
	 * Returns distance to floor (positive = gap, negative = inside floor).
	 *
	 * ROM: ChkFloorEdge_Part2 (s2.asm:44149)
	 */
	private int scanFloorEdge(int xOffset) {
		Sensor[] groundSensors = sprite.getGroundSensors();
		if (groundSensors == null || groundSensors.length < 2) {
			return 0;
		}

		// Use GroundSensor if available, otherwise use basic sensor
		Sensor sensor = groundSensors[xOffset >= 0 ? 1 : 0]; // Right or left sensor

		// Temporarily offset the scan position
		boolean wasActive = sensor.isActive();
		sensor.setActive(true);

		// Scan at offset position
		SensorResult result = sensor.scan((short) xOffset, (short) 0);
		sensor.setActive(wasActive);

		if (result == null) {
			return 99; // No floor found = edge
		}

		return result.distance();
	}

	/**
	 * Set balance state based on edge position and facing direction.
	 *
	 * ROM balance animation selection (s2.asm:36284-36318):
	 * - Facing toward edge: Balance (0x06), or Balance2 (0x0C) if closer to edge
	 * - Facing away from edge: Balance3 (0x1D), or Balance4 (0x1E) if closer to edge
	 *
	 * ROM behavior for Balance4: sprite is FLIPPED to face the edge!
	 * - Right edge + facing left + precarious → bclr x_flip → face right (toward edge)
	 * - Left edge + facing right + precarious → bset x_flip → face left (toward edge)
	 *
	 * @param isLeftEdge True if standing on left edge (floor drops to the left)
	 * @param facingRight True if sprite is facing right
	 * @param distanceFromPrecarious Distance threshold for precarious balance (< 6 = precarious)
	 */
	private void setBalanceForEdge(boolean isLeftEdge, boolean facingRight, int distanceFromPrecarious) {
		// Determine if facing toward or away from the edge
		boolean facingTowardEdge = (isLeftEdge && !facingRight) || (!isLeftEdge && facingRight);

		// Determine if precarious (closer to falling)
		boolean precarious = distanceFromPrecarious < 6;

		PlayerAnimationRules animationRules = playerAnimationRulesOrNull();
		if (usesSingleFacingBalance(animationRules)) {
			restartBalanceOnFacingFlip(facingTowardEdge);
			sprite.setDirection(isLeftEdge ? Direction.LEFT : Direction.RIGHT);
			sprite.setBalanceState(singleFacingBalanceState(precarious));
			return;
		}

		int balanceState;
		if (facingTowardEdge) {
			// Facing toward edge: Balance or Balance2
			balanceState = precarious ? 2 : 1;
		} else {
			// Facing away from edge: Balance3 or Balance4
			balanceState = precarious ? 4 : 3;

			// ROM: Balance4 flips the sprite to face the edge
			// s2.asm:36299 (right edge): bclr #status.player.x_flip → face right
			// s2.asm:36317 (left edge): bset #status.player.x_flip → face left
			if (precarious) {
				// Flip sprite to face the edge
				if (isLeftEdge) {
					// Left edge → face left (toward edge)
					sprite.setDirection(Direction.LEFT);
				} else {
					// Right edge → face right (toward edge)
					sprite.setDirection(Direction.RIGHT);
				}
			}
		}

		sprite.setBalanceState(balanceState);
	}
}
