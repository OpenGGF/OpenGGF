package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.camera.Camera;
import com.openggf.game.AbstractLevelEventManager;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameModule;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.events.S3kMgzEventWriteSupport;
import com.openggf.game.sonic3k.resources.S3kKosModuleQueue;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.SwingMotion;
import com.openggf.physics.TerrainCheckResult;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * S3K MGZ Act 2 "Drilling Robotnik" mini-event instance.
 *
 * <h3>ROM reference (sonic3k.asm:142449-142501)</h3>
 * {@code Obj_MGZ2DrillingRobotnik}: first-frame init changes main to
 * {@code Obj_Wait} (120 frames), queues {@code ArtKosM_MGZEndBoss} +
 * {@code ArtKosM_MGZEndBossDebris}, loads PLC #$6D (Robotnik ship/explosion/egg
 * capsule art), loads {@code Pal_MGZEndBoss} to palette line 1, and fades music.
 * Then {@code Obj_MGZ2DrillingRobotnikGo} plays {@code mus_EndBoss} and
 * {@code Obj_MGZ2DrillingRobotnikStart} dispatches routine 0 →
 * {@code loc_6BFCA}:
 * <ul>
 *   <li>SetUp_ObjAttributes(ObjDat_MGZDrillBoss) → mapping_frame = 0, collision = $F.</li>
 *   <li>{@code CreateChild1_Normal(Child1_MakeRoboShip3)} → spawn {@code Obj_RobotnikShip3}
 *       with subtype 9 (pilot-pod mapping frame). That child then spawns
 *       {@code Child1_MakeRoboHead} (Robotnik's animated face).</li>
 *   <li>{@code CreateChild1_Normal(ChildObjDat_6D7C0)} → 4 drill-piece children.</li>
 * </ul>
 * {@code MGZ2_SpecialCheckHit} (sonic3k.asm:144439): mini-event instances
 * refresh {@code collision_property} to 1 on every fatal hit (the event flag
 * at $46 is set), so the player is never credited with a kill. The event
 * instance still runs its scripted drill-drop → swing → ceiling-escape flow.
 *
 * <h3>Composite rendering (inlined)</h3>
 * The ROM spawns each sub-sprite as a separate child object; we draw them all
 * inline from the parent's {@link #appendRenderCommands} so the whole
 * silhouette shares a single render pass and z-order is deterministic. The
 * parts are:
 * <ol>
 *   <li>4 × drill-piece children (ROM: {@code ChildObjDat_6D7C0}) — mapping
 *       frames 1, 2, 6, 6 of {@code Map_MGZEndBoss} at the child-data offsets
 *       (-$14,+$0F), (-$1C,+$10), (+$08,+$18), (-$0C,+$18).</li>
 *   <li>Drill body — {@code Map_MGZEndBoss} frame 0 at the anchor.</li>
 *   <li>Pilot pod — {@code Map_RobotnikShip} frame 9 at offset (-6, +4).</li>
 *   <li>Robotnik head — {@code Map_RobotnikShip} frames 0/1 (blinking) /
 *       2 (hurt face) / 3 (defeated), at offset (0, -$1C) from the pod.</li>
 * </ol>
 */
public class MgzDrillingRobotnikInstance extends AbstractBossInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // enterAirApproach sets flipX with negative xVel; ground/end-boss variants share this direction owner.
        return flipX ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private static final AtomicInteger NEXT_ZOOM_ATLAS_SLOT = new AtomicInteger();
    private static final int ZOOM_ATLAS_BASE = PatternAtlasRange.MGZ_ZOOM_CUES.base();
    private static final int ZOOM_ATLAS_SLOT_PATTERNS = 0x80;
    private static final int ZOOM_ATLAS_SLOT_COUNT = PatternAtlasRange.MGZ_ZOOM_CUES.size()
            / ZOOM_ATLAS_SLOT_PATTERNS;
    private static final Logger LOG = Logger.getLogger(MgzDrillingRobotnikInstance.class.getName());

    /** ROM: Obj_MGZ2DrillingRobotnik $2E(a0) = 2*60 — initial wait frames. */
    private static final int INIT_WAIT_FRAMES = 2 * 60;

    private static final int ROUTINE_INIT = 0;
    /** Java-only phase for the ROM's separate Obj_MGZ2DrillingRobotnikGo entry. */
    private static final int ROUTINE_MINI_SETUP = 0x4A;
    private static final int ROUTINE_START_DROP = 2;
    private static final int ROUTINE_DRILL_DROP = 4;
    private static final int ROUTINE_HANG = 6;
    private static final int ROUTINE_CEILING_ESCAPE = 0x16;
    private static final int ROUTINE_ESCAPE_WAIT = 0x18;

    /*
     * End-boss routine mapping:
     * ROUTINE_INIT hidden/setup path Java 0x00 => ROM 0x00/0x02 (loc_6C354, then loc_6C3E6 wait)
     * ROUTINE_END_DESCEND 0x30 => ROM 0x04 loc_6C416
     * ROUTINE_END_SWING 0x32 => ROM 0x06 loc_6C43A
     * ROUTINE_END_ANGLE_SETTLE 0x33 => ROM 0x08 loc_6C45A
     * ROUTINE_END_PRE_FLOOR_DROP 0x35 => ROM 0x0A loc_6C3E6
     * ROUTINE_END_FLOOR_DROP 0x34 => ROM 0x0C loc_6C4B2
     * ROUTINE_END_IMPACT_WAIT 0x37 => ROM 0x0E loc_6C4F2
     * ROUTINE_END_RECOVER 0x36 => ROM 0x10 loc_6C514
     * ROUTINE_END_POST_RECOVER_WAIT 0x3C => ROM 0x12 loc_6C3E6
     * ROUTINE_END_POST_RECOVER_SETTLE 0x3E => ROM 0x14 loc_6C546
     * ROUTINE_END_AIR_WAIT 0x40 => ROM 0x16 loc_6C3E6
     * ROUTINE_END_AIR_RISE 0x42 => ROM 0x18 loc_6C514
     * ROUTINE_END_AIR_APPROACH 0x44 => ROM 0x1A loc_6C5C4
     * ROUTINE_END_AIR_SWEEP 0x46 => ROM 0x1C loc_6C5FE
     * ROUTINE_END_ATTACK_WAIT 0x48 => ROM 0x1E loc_6C4F2
     * ROUTINE_END_ATTACK_MOVE 0x20 => ROM 0x20 loc_6C514
     * ROUTINE_END_DEFEATED 0x3A => Java defeat handoff for kill branch at MGZ2_SpecialCheckHit / loc_6D60A
     * ROUTINE_END_ACTIVE 0x38 => Java-only/test helper; no production assignment found
     */
    private static final int ROUTINE_END_DESCEND = 0x30;
    private static final int ROUTINE_END_SWING = 0x32;
    private static final int ROUTINE_END_ANGLE_SETTLE = 0x33;
    private static final int ROUTINE_END_PRE_FLOOR_DROP = 0x35;
    private static final int ROUTINE_END_FLOOR_DROP = 0x34;
    private static final int ROUTINE_END_IMPACT_WAIT = 0x37;
    private static final int ROUTINE_END_RECOVER = 0x36;
    private static final int ROUTINE_END_ACTIVE = 0x38;
    private static final int ROUTINE_END_POST_RECOVER_WAIT = 0x3C;
    private static final int ROUTINE_END_POST_RECOVER_SETTLE = 0x3E;
    private static final int ROUTINE_END_AIR_WAIT = 0x40;
    private static final int ROUTINE_END_AIR_RISE = 0x42;
    private static final int ROUTINE_END_AIR_APPROACH = 0x44;
    private static final int ROUTINE_END_AIR_SWEEP = 0x46;
    private static final int ROUTINE_END_ATTACK_WAIT = 0x48;
    private static final int ROUTINE_END_ATTACK_MOVE = 0x20;
    private static final int ROUTINE_END_DEFEATED = 0x3A;
    private static final int END_DEFEAT_WAIT_FADE_TO_LEVEL_MUSIC = 0;
    private static final int END_DEFEAT_WAIT_CAPSULE_CALLBACK = 1;
    private static final int END_DEFEAT_WAIT_RESULTS_FLAG = 2;
    /** ROM BossDefeated_StopTimer falls through to BossDefeated, which writes $2E=$3F. */
    private static final int END_DEFEAT_FADE_WAIT_FRAMES = 0x3F;

    /** ROM: move.w #-$800,y_vel — initial upward velocity into ceiling. */
    private static final int INITIAL_Y_VEL = -0x800;
    /** ROM: addi.w #$40,d0 — per-frame gravity applied during DROP. */
    private static final int GRAVITY_PER_FRAME = 0x40;
    /** ROM: cmpi.w #$C0,d0 / bge — DROP ends when y_vel reaches this terminal. */
    private static final int DROP_TERMINAL_Y_VEL = 0xC0;
    /** ROM: move.w #-$400,y_vel before flee (loc_6C1B2). */
    private static final int FLEE_Y_VEL = -0x400;

    /** ROM: move.b #5,$39(a0) / Swing_UpAndDown_Count. */
    private static final int SWING_HALF_CYCLES = 5;
    /** ROM: Swing_Setup1 sets max speed to $C0 and accel to $10. */
    private static final int SWING_MAX_SPEED = 0xC0;
    private static final int SWING_ACCEL = 0x10;
    /** ROM: move.w #$7F,$2E(a0) during the upward escape. */
    private static final int ESCAPE_TIMER = 0x7F;

    /** ObjDat_MGZDrillBoss collision_flags byte = $F (ENEMY category, size $F). */
    private static final int BODY_COLLISION_FLAGS = 0x0F;
    private static final int COLLISION_SIZE = 0x0F;
    // ROM loc_6BFCA later writes x_radius=$30/y_radius=$24 for object range and
    // floor logic, but Draw_And_Touch_Sprite still tests the parent through
    // Touch_Sizes[$0F] at x_pos/y_pos.
    /** ROM: collision_property = -1 (loc_6BFCA:142441). Nonzero HP → bounce path. */
    private static final int ROM_COLLISION_PROPERTY = 0xFF;
    /** I-frames after a hit (matches AbstractBossInstance default). */
    private static final int INVULNERABILITY_TIME = 0x20;
    /** ROM: ObjDat_MGZDrillBoss priority word = $300 → render bucket 6. */
    private static final int PRIORITY_BUCKET = 6;
    /** ROM: loc_6C2BE changes the defeated body to priority $200. */
    private static final int DEFEATED_PRIORITY_BUCKET = 4;
    private static final int OBJECT_PATTERN_BASE = PatternAtlasRange.OBJECTS.base();
    private static final int MGZ_BOSS_PALETTE_LINE = 1;
    private static final int ROBOTNIK_SHIP_PALETTE_LINE = 0;

    /** Drilling-pose mapping frame (ObjDat_MGZDrillBoss initial mapping_frame). */
    private static final int FRAME_DRILL_POSE = 0;

    private static final int Y_RADIUS_OFFSCREEN = 0x24;
    /** ROM: loc_6C354 sets y_radius(a0) = $1C for ObjHitFloor_DoRoutine. */
    private static final int END_BOSS_Y_RADIUS = 0x1C;
    private static final int FLEE_ABOVE_CAMERA_MARGIN = 0x60;

    /** ROM: Child1_MakeRoboShip3 pod-child offset (-6, +4). */
    private static final int POD_OFFSET_X = -6;
    private static final int POD_OFFSET_Y = 4;
    /** Subtype 9 → pilot pod frame (Map_RobotnikShip frame 9). */
    private static final int POD_FRAME = 9;
    /** Obj_RobotnikShipWait → Obj_RobotnikShipReady switches to frame $A. */
    private static final int POD_ESCAPE_FRAME = 10;
    /** Obj_RobotnikHeadMain switches to frame 3 when parent status bit 7 is set. */
    private static final int HEAD_FRAME_DEFEATED = 3;
    /** Child1_MakeRoboShipFlame uses Map_RobotnikShip frame 6 at (+$1E, 0). */
    private static final int SHIP_FLAME_FRAME = 6;
    /** Map_RobotnikShip frame 6 inherits the ship's palette line 0. */
    private static final int SHIP_FLAME_PALETTE_LINE = ROBOTNIK_SHIP_PALETTE_LINE;
    static final int SHIP_FLAME_OFFSET_X = 0x1E;
    private static final int SHIP_FLAME_OFFSET_Y = 0;
    /** ROM: Child1_MakeRoboHead offset (0, -$1C) from the pod. */
    private static final int HEAD_OFFSET_X = 0;
    private static final int HEAD_OFFSET_Y = -0x1C;
    /** ROM: AniRaw_RobotnikHead frame delay (first byte = 5). */
    private static final int HEAD_ANIM_DELAY = 5;
    /** ROM: Obj_RobotnikHeadMain — status bit 6 set → mapping_frame = 2 (hurt face). */
    private static final int HEAD_FRAME_HURT = 2;
    /** ROM: Obj_RobotnikShipReady waits until y_pos <= Camera_Y+$40. */
    static final int END_BOSS_MINI_CRAFT_RISE_TARGET_CAMERA_OFFSET_Y = 0x40;
    /** ROM: loc_67F1E sets x_vel=$300 and $2E=$100 for Obj_RobotnikShipEscape. */
    static final int END_BOSS_MINI_CRAFT_ESCAPE_X_VEL = 0x300;
    static final int END_BOSS_MINI_CRAFT_ESCAPE_TIMER = 0x100;

    /**
     * ROM: {@code ChildObjDat_6D7C0} (sonic3k.asm:144649). Four children
     * spawned from loc_6BFCA at these offsets, using the listed mapping frames
     * of {@code Map_MGZEndBoss}. Format: {mappingFrame, offX, offY}.
     */
    private static final int[] STATIC_DRILL_PIECE = {1, -0x14, 0x0F};
    /** ROM: byte_6D24A / byte_6D284, indexed by angle(a0) / 2. */
    private static final int[][] ANGLED_DRILL_PIECE_POSES = {
            {2, -0x1C, 0x10},
            {3, -0x0A, 0x18},
            {0x1E, 0x0C, 0x1C},
            {0x1F, 0x18, 0x14},
            {5, 0x2C, 0x08},
            {3, 0x20, -0x0C},
            {4, 0x14, -0x14},
            {2, -0x1C, 0x10},
    };
    /** ROM: byte_6D25A / byte_6D294, drill-tip child of loc_6C948. */
    private static final int[][] DRILL_HEAD_POSES = {
            {9, -0x17, 0},
            {0x0C, -0x11, 0x16},
            {0x20, 0, 0x20},
            {0x14, 0x10, 0x0F},
            {0x13, 0x11, 0},
            {0x12, 0x10, -0x10},
            {0x0F, 0, -0x20},
            {9, -0x17, 0},
    };
    /** ROM: byte_6D2D2, indexed by the parent's $3A child-pose byte. */
    private static final int[][] LOWER_DRILL_PIECE_POSES = {
            {0x06, 0x08, 0x18},
            {0x07, -0x08, 0x14},
            {0x08, 0x18, 0x14},
            {0x18, 0x18, 0x08},
            {0x23, 0x18, -0x04},
    };
    /** ROM: byte_6D2E6, flame/hurt child of each lower drill piece. */
    private static final int[][] THRUSTER_FLAME_POSES = {
            {0x19, 0, 0x10},
            {0x1A, -0x08, 0x08},
            {0x24, 0x08, 0x08},
            {0x1B, 0x10, 0},
            {0x25, 0x09, -0x07},
    };
    /** ROM: byte_6D708, stored through sub_6D6CC for loc_6D710. */
    private static final int[] AIR_ATTACK_PATTERN_SEQUENCE = {0, 8, 4, 0, 0, 4, 0, 8};
    /** ROM: word_6D744, word_6D754, word_6D764, byte_6D76C. */
    private static final int[][] AIR_ATTACK_PATTERNS = {
            {-0x40, 0x70, 0x200, 0, 0, 6},
            {0xA0, 0x120, 0x80, -0x200, 0x0C, 4},
            {0xA0, -0x50, 0x80, 0x200, 4, 8},
            {-0x40, 0x70, 0x200, 0, 0, 6},
    };
    /** ROM: word_6D6F8, indexed by the same byte_6D708 offset as the attack pattern. */
    private static final int[][] AIR_ZOOM_CUE_Y_MOTION = {
            {-0x200, 0x08},
            {-0x600, 0x40},
            { 0x600, -0x40},
            {-0x200, 0x08},
    };
    /** ROM: loc_6CFF4 initializes the zoom child at Camera_X+$140, Camera_Y+$50. */
    private static final int AIR_ZOOM_CUE_CAMERA_OFFSET_Y = 0x50;
    private static final int AIR_ZOOM_CUE_INITIAL_X_VEL = -0x400;
    private static final int AIR_ZOOM_CUE_MIN_X_VEL = -0x100;
    private static final int AIR_ZOOM_CUE_INITIAL_SCALE_STEP = 4;
    private static final int AIR_ZOOM_CUE_SCALE_DELTA = 1;
    private static final int AIR_ZOOM_CUE_SCALE_FRAME_MASK = 3;
    private static final int AIR_ZOOM_CUE_MAX_ABS_Y_VEL = 0x400;
    private static final int AIR_ZOOM_CUE_MAX_MAPPING_FRAME = 0x1C;
    /** word_6D788 collision_flags = $8B (HURT category, size $0B). */
    private static final int DRILL_HEAD_COLLISION_FLAGS = 0x8B;
    /** loc_6CF20 uses word_6D7A0: make_art_tile(ArtTile_MGZEndBoss,0,0). */
    private static final int THRUSTER_FLAME_PALETTE_LINE = 0;
    /** word_6D7A0 collision_flags = $9A (HURT category, size $1A). */
    private static final int THRUSTER_FLAME_COLLISION_FLAGS = 0x9A;
    /** loc_6CF20: bset #4,shield_reaction(a0). */
    private static final int THRUSTER_FLAME_SHIELD_REACTION = 0x10;

    private static final int[] FLASH_COLOR_INDICES = {11, 13, 14};
    private static final int[] FLASH_COLORS_NORMAL = {0x0020, 0x0866, 0x0644};
    private static final int[] FLASH_COLORS_BRIGHT = {0x0EEE, 0x0888, 0x0AAA};

    /**
     * ROM: {@code ChildObjDat_6D7EA} / {@code _6D7F2} (sonic3k.asm:144667) spawn
     * 10 debris chunks from {@code loc_6C024} during the drill drop once the
     * drill is no higher than {@code Camera_Y+$120}. Spawn offset is (+$18, -$40)
     * (flipped to (-$18, -$40) for events 2 & 3). Each chunk gets a different
     * mapping frame + indexed velocity from {@code RawAni_6D3FC} / {@code word_6D406}
     * (loc_6D3E2).
     */
    private static final int DEBRIS_SPAWN_OFFSET_X = 0x18;
    private static final int DEBRIS_SPAWN_OFFSET_Y = -0x40;
    /** ROM: RawAni_6D3FC — mapping_frame per debris index (10 entries). */
    private static final int[] FALLING_DEBRIS_FRAMES = {
            0, 1, 2, 0, 0, 1, 0, 2, 0, 1,
    };
    /** ROM: word_6D406 — (x_vel, y_vel) pairs indexed by debris slot. */
    private static final int[][] FALLING_DEBRIS_VELOCITIES = {
            {-0x400, -0x400}, { 0x400, -0x400},
            { -0x80, -0x400}, {  0x80, -0x400},
            {-0x300, -0x200}, { 0x300, -0x200},
            {-0x200, -0x300}, { 0x200, -0x300},
            { -0x80, -0x200}, {  0x80, -0x200},
    };

    private int yVel;
    private int xVel;
    private int xSubpixel;
    private int ySubpixel;
    private int waitTimer;
    /** The admitted instance still owes its native setup dispatch before Obj_Wait. */
    private boolean initialExecutionPending;
    private boolean flipX;
    private boolean artQueued;
    @RewindTransient(reason = "queue facade is rebound from the captured MGZ KosM ordinals")
    private S3kKosModuleQueue bossArtQueue;
    @RewindTransient(reason = "hardware handle is rebound from the captured MGZ KosM ordinal")
    private HardwareWorkHandle bossArtHandle;
    @RewindTransient(reason = "hardware handle is rebound from the captured MGZ KosM ordinal")
    private HardwareWorkHandle bossDebrisArtHandle;
    private long bossArtOrdinal;
    private long bossDebrisArtOrdinal;
    private boolean bossArtLoaded;
    /** True after loc_6C200 publishes the four post-flee KosM parents. */
    private boolean postFleeLevelArtQueued;
    private boolean palettesLoaded;
    private boolean bossMusicPlayed;
    private boolean hit;
    private boolean endBossMode;
    private boolean floorImpactTriggered;
    /** Admitted boss-update counter for the existing head blink / i-frame presentation. */
    private int renderTick;
    private int swingHalfCyclesRemaining;
    private boolean swingDirectionDown;
    private int endBossAngle;
    /** Mirrors the ROM's $3A child-pose byte used by loc_6CEB0/loc_6CF20. */
    private int drillChildPose;
    private int escapeTimer;
    /** Hit reported by touch processing, published after the current ROM routine. */
    private boolean pendingMiniHit;
    private boolean pendingEndBossDefeat;
    private int airAttackPhase;
    private int airAttackPatternCounter;
    private int airAttackPatternOffset;
    private boolean airZoomCueActive;
    private int airZoomCueX;
    private int airZoomCueY;
    private int airZoomCueXSubpixel;
    private int airZoomCueYSubpixel;
    private int airZoomCueXVel;
    private int airZoomCueYVel;
    private int airZoomCueYAccel;
    private int airZoomCueScaleStep;
    private int airZoomCueFrameCounter;
    private int airZoomCueGeneratedFrame;
    private byte[] airZoomCueSourceRaster;
    private Pattern[] airZoomCuePatterns;
    private PatternSpriteRenderer airZoomCueRenderer;
    private boolean endBossDefeatHandoffComplete;
    private int endBossDefeatPhase;
    private boolean endBossBodyHiddenAfterFadeHandoff;
    private boolean endBossAngledDetached;
    private boolean endBossShipEscapeFinished;
    private boolean endBossMiniCraftActive;
    private boolean endBossMiniCraftFlyingRight;
    private boolean endBossMiniCraftFlipX;
    private int endBossMiniCraftX;
    private int endBossMiniCraftY;
    /** True once the 10 falling-debris chunks have been initialised (ROM: bset #7,$38). */
    private boolean fallingDebrisSpawned;
    private boolean compositeRenderChildrenSpawned;
    public MgzDrillingRobotnikInstance(ObjectSpawn spawn) {
        this(spawn, false);
    }

    protected boolean counterCadence;
    boolean hardEndBoss;
    private boolean airFeintUsed;

    public MgzDrillingRobotnikInstance(ObjectSpawn spawn, boolean flipX) {
        this(spawn, flipX, false);
    }

    /** Internal native boss preset; drilling cutscenes never opt in. */
    protected MgzDrillingRobotnikInstance(ObjectSpawn spawn, boolean flipX, boolean counterCadence) {
        super(spawn, "MGZ2DrillingRobotnik");
        this.flipX = flipX;
        this.counterCadence = counterCadence;
    }

    @Override
    protected void initializeBossState() {
        // NOTE: AbstractBossInstance calls this from its constructor before our
        // subclass field initializers run, so the fallingDebris* arrays are
        // still null at this point. We rely on Java's array default (all zeros /
        // all false) once their initializers do fire. Do NOT index the arrays
        // here — that would NPE. Primitive field resets are safe because JVM
        // already zero-initialised them.
        endBossMode = spawn.objectId() == Sonic3kObjectIds.MGZ_END_BOSS
                || spawn.objectId() == Sonic3kObjectIds.MGZ_END_BOSS_KNUX;
        state.x = spawn.x();
        state.y = spawn.y();
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.routine = ROUTINE_INIT;
        state.hitCount = getInitialHitCount();
        yVel = INITIAL_Y_VEL;
        xVel = 0;
        xSubpixel = 0;
        ySubpixel = 0;
        waitTimer = INIT_WAIT_FRAMES;
        initialExecutionPending = true;
        artQueued = false;
        bossArtQueue = null;
        bossArtHandle = null;
        bossDebrisArtHandle = null;
        bossArtOrdinal = -1;
        bossDebrisArtOrdinal = -1;
        bossArtLoaded = false;
        postFleeLevelArtQueued = false;
        palettesLoaded = false;
        bossMusicPlayed = false;
        hit = false;
        pendingMiniHit = false;
        pendingEndBossDefeat = false;
        floorImpactTriggered = false;
        renderTick = 0;
        swingHalfCyclesRemaining = SWING_HALF_CYCLES;
        swingDirectionDown = false;
        endBossAngle = 0x0C;
        drillChildPose = 0;
        escapeTimer = ESCAPE_TIMER;
        airAttackPhase = 0;
        airAttackPatternCounter = 0;
        airAttackPatternOffset = 0;
        airZoomCueActive = false;
        airZoomCueX = 0;
        airZoomCueY = 0;
        airZoomCueXSubpixel = 0;
        airZoomCueYSubpixel = 0;
        airZoomCueXVel = 0;
        airZoomCueYVel = 0;
        airZoomCueYAccel = 0;
        airZoomCueScaleStep = AIR_ZOOM_CUE_INITIAL_SCALE_STEP;
        airZoomCueFrameCounter = 0;
        airZoomCueGeneratedFrame = -1;
        airZoomCueSourceRaster = null;
        airZoomCuePatterns = null;
        airZoomCueRenderer = null;
        endBossDefeatHandoffComplete = false;
        endBossDefeatPhase = END_DEFEAT_WAIT_FADE_TO_LEVEL_MUSIC;
        endBossBodyHiddenAfterFadeHandoff = false;
        endBossAngledDetached = false;
        endBossShipEscapeFinished = false;
        endBossMiniCraftActive = false;
        endBossMiniCraftFlyingRight = false;
        endBossMiniCraftFlipX = false;
        endBossMiniCraftX = 0;
        endBossMiniCraftY = 0;
        fallingDebrisSpawned = false;
        compositeRenderChildrenSpawned = false;
    }

    private void spawnCompositeRenderChildren() {
        // loc_6BFCA (sonic3k.asm:142517-142524), loc_6C354 (sonic3k.asm:142836-142843)
        // and loc_6C72A (sonic3k.asm:143122-143129) allocate Child1_MakeRoboShip3
        // (sonic3k.asm:136761-136764) before ChildObjDat_6D7C0 (sonic3k.asm:144649-144658).
        // All five direct parts take slots before any runs its own child table.
        for (int role : DIRECT_PARTS) {
            var part = spawnChild(() -> new MgzEndBossRenderChild(this, role));
            if (part.isDestroyed()) break;
            childComponents.add(part);
        }
        // The parent dispatches its components in order. Anchor each further
        // AllocateObjectAfterCurrent at the part that owns it. The free slot
        // search stops at the end of the list (sonic3k.asm:177015-177024).
        for (var child : List.copyOf(childComponents)) {
            if (child instanceof MgzEndBossRenderChild part) createAttachment(part);
        }
    }

    private static final int[] DIRECT_PARTS = {
            MgzEndBossRenderChild.ROLE_POD, MgzEndBossRenderChild.ROLE_STATIC_BACK,
            MgzEndBossRenderChild.ROLE_ANGLED, MgzEndBossRenderChild.ROLE_LOWER_FRONT,
            MgzEndBossRenderChild.ROLE_LOWER_BACK
    };

    private void createAttachment(MgzEndBossRenderChild part) {
        // Obj_RobotnikShipInit (sonic3k.asm:136475-136481) adds the head via Child1_MakeRoboHead (sonic3k.asm:136733-136736).
        // loc_6C962 (sonic3k.asm:143288-143298) adds the tip via ChildObjDat_6D7DA (sonic3k.asm:144659-144662).
        // Each loc_6CEB0 (sonic3k.asm:143745-143761) adds a flame via ChildObjDat_6D7E2 (sonic3k.asm:144663-144666).
        int role = part.role();
        if (role == MgzEndBossRenderChild.ROLE_ANGLED && this instanceof MgzEndBossKnuxInstance knuckles) {
            spawnChildAfterSlot(part.getSlotIndex(), () -> new MgzEndBossKnuxDrillChild(knuckles));
            return;
        }
        int attachment = switch (role) {
            case MgzEndBossRenderChild.ROLE_POD -> MgzEndBossRenderChild.ROLE_PILOT;
            case MgzEndBossRenderChild.ROLE_ANGLED -> MgzEndBossRenderChild.ROLE_DRILL_HEAD;
            case MgzEndBossRenderChild.ROLE_LOWER_FRONT -> MgzEndBossRenderChild.ROLE_FLAME_FRONT;
            case MgzEndBossRenderChild.ROLE_LOWER_BACK -> MgzEndBossRenderChild.ROLE_FLAME_BACK;
            default -> -1;
        };
        if (attachment >= 0) {
            attachRenderChild(spawnChildAfterSlot(part.getSlotIndex(),
                    () -> new MgzEndBossRenderChild(this, attachment)));
        }
    }

    void attachRenderChild(MgzEndBossRenderChild child) {
        if (!child.isDestroyed() && child.tracksViaChildComponents() && !childComponents.contains(child)) {
            childComponents.add(child);
        }
    }

    void detachRenderChild(MgzEndBossRenderChild child) {
        childComponents.remove(child);
    }

    boolean usesEndBossPartDefeatLifecycle() {
        return spawn.objectId() == Sonic3kObjectIds.MGZ_END_BOSS
                || spawn.objectId() == Sonic3kObjectIds.MGZ_END_BOSS_KNUX;
    }

    boolean isEndBossDefeated() {
        return state.defeated;
    }

    boolean isEndBossDefeatFadeStarted() {
        return endBossBodyHiddenAfterFadeHandoff;
    }

    boolean isBossFlippedX() {
        return flipX;
    }

    boolean isAngledPartDetached() {
        return endBossAngledDetached;
    }

    void markAngledPartDetached() {
        endBossAngledDetached = true;
    }

    boolean isShipEscapeFinished() {
        return endBossShipEscapeFinished;
    }

    void markShipEscapeFinished() {
        endBossShipEscapeFinished = true;
        endBossMiniCraftActive = false;
        endBossMiniCraftFlyingRight = false;
    }

    int podInitialWorldX() {
        return state.x + renderOffsetX(POD_OFFSET_X);
    }

    int podInitialWorldY() {
        return state.y + POD_OFFSET_Y;
    }

    int podCurrentWorldX() {
        return endBossMiniCraftActive ? endBossMiniCraftX : podInitialWorldX();
    }

    int podCurrentWorldY() {
        return endBossMiniCraftActive ? endBossMiniCraftY : podInitialWorldY();
    }

    boolean podCurrentFlipX() {
        return endBossMiniCraftActive ? endBossMiniCraftFlipX : flipX;
    }

    boolean isShipEscapeFlyingRight() {
        return endBossMiniCraftFlyingRight;
    }

    void syncShipEscapeState(boolean active, boolean flyingRight, boolean craftFlipX, int x, int y) {
        endBossMiniCraftActive = active;
        endBossMiniCraftFlyingRight = flyingRight;
        endBossMiniCraftFlipX = craftFlipX;
        endBossMiniCraftX = x;
        endBossMiniCraftY = y;
    }

    int[] captureDetachedPartPose(int role) {
        DrillPart part = switch (role) {
            case MgzEndBossRenderChild.ROLE_ANGLED -> angledDrillPiece();
            case MgzEndBossRenderChild.ROLE_DRILL_HEAD -> drillHeadPart();
            case MgzEndBossRenderChild.ROLE_LOWER_FRONT -> lowerDrillPart(0);
            case MgzEndBossRenderChild.ROLE_LOWER_BACK -> lowerDrillPart(1);
            default -> throw new IllegalArgumentException("Unexpected detached MGZ boss role: " + role);
        };
        return new int[] {part.frame(), state.x + renderOffsetX(part.offX()), state.y + part.offY()};
    }

    void drawDetachedDrillPart(int frame, int x, int y, boolean partFlipX) {
        PatternSpriteRenderer drillRenderer = getRenderer(Sonic3kObjectArtKeys.MGZ_ENDBOSS);
        if (drillRenderer != null) {
            drillRenderer.drawFrameIndex(frame, x, y, partFlipX, false);
        }
    }

    void drawShipEscapeFlame(int x, int y, boolean flameFlipX) {
        PatternSpriteRenderer shipRenderer = getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (shipRenderer != null) {
            shipRenderer.drawFrameIndex(SHIP_FLAME_FRAME, x, y, flameFlipX, false, SHIP_FLAME_PALETTE_LINE);
        }
    }

    boolean shouldDrawShipFlameForVInt(int vIntRunCount) {
        return vIntRunCount >= 0 && (resolveVIntRunCount(vIntRunCount) & 1) == 0;
    }

    void spawnShipExplosionController(int podSlot) {
        // Obj_RobotnikShipMain -> loc_67EC8 (sonic3k.asm:136492-136500):
        // CreateChild1_Normal(Child6_CreateBossExplosion) with subtype 4.
        spawnChildAfterSlot(podSlot, () -> new MgzEndBossRenderChild(
                this, MgzEndBossRenderChild.ROLE_SHIP_EXPLOSION_CONTROLLER));
    }

    void spawnShipFlameChild(int podSlot) {
        // Obj_RobotnikShipReady -> loc_67F1E (sonic3k.asm:136528-136535):
        // CreateChild1_Normal(Child1_MakeRoboShipFlame).
        spawnChildAfterSlot(podSlot, () -> new MgzEndBossRenderChild(
                this, MgzEndBossRenderChild.ROLE_SHIP_FLAME));
    }

    @Override
    protected int getInitialHitCount() {
        if (endBossMode) {
            return 8;
        }
        // ROM: collision_property = -1; mini-event HP is refreshed on every fatal
        // hit, so Robotnik can be hit many times but never "defeated" by the player.
        return 0xFF;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        try {
            super.update(vIntRunCount, playerEntity);
        } finally {
            // Both the base and Knuckles variants share this admitted update clock.
            if (!isHidden()) renderTick++;
        }
    }

    // The drilling cutscenes share this vehicle. Only the two full fights
    // admit a challenge and only after the manager has bound this owner.
    final void admitEndBossDifficulty() {
        hardEndBoss = hardBosses(services());
        if (hardEndBoss && state.hitCount == 8) state.hitCount = 9;
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity playerEntity) {
        if (initialExecutionPending && endBossMode) admitEndBossDifficulty();
        prepareSharedBossPresentation();

        if (initialExecutionPending) {
            initialExecutionPending = false;
            // Both native setup entries install their wait without spending it:
            // Obj_MGZ2DrillingRobotnik (sonic3k.asm:142454-142471) and
            // loc_6C354 (sonic3k.asm:142813-142845). A restored/later routine
            // already passed that entry and must dispatch normally.
            if (state.routine == ROUTINE_INIT) {
                updateCustomFlash();
                return;
            }
        }

        // ROM: Obj_MGZ2DrillingRobotnik init queues art + PLC #$6D + palette and
        // sits in Obj_Wait for 120 frames before becoming DrillingRobotnikStart.
        if (state.routine == ROUTINE_INIT) {
            if (!endBossMode) {
                // Obj_Wait invokes its callback only after the signed word
                // underflows: values $77 through $0000 all return normally.
                waitTimer--;
                if (waitTimer < 0) {
                    playBossMusicOnce();
                    state.routine = ROUTINE_MINI_SETUP;
                }
                updateCustomFlash();
                return;
            }
            // Obj_Wait (sonic3k.asm:178040-178049) calls loc_6C3EC
            // only on signed underflow, retaining the zero-valued dispatch.
            // The callback (sonic3k.asm:142850-142859) installs descent; it
            // does not execute MoveSprite2 on this same dispatch.
            if (--waitTimer < 0) {
                playBossMusicOnce();
                state.routine = ROUTINE_END_DESCEND;
                yVel = 0x80;
                waitTimer = 0xBF;
            }
            updateCustomFlash();
            return;
        }

        if (!endBossMode && state.routine == ROUTINE_MINI_SETUP) {
            // The underflow callback (Obj_MGZ2DrillingRobotnikGo) only installs
            // Obj_MGZ2DrillingRobotnikStart. Its loc_6BFCA setup runs in the
            // following ExecuteObjects pass and leaves routine 2 for the next.
            ensureCompositeRenderChildren();
            initializePilotArt();
            state.routine = ROUTINE_START_DROP;
            updateCustomFlash();
            return;
        }

        if (endBossMode) {
            updateEndBossRoutine(playerEntity);
            // Obj_MGZEndBoss dispatches the active routine before
            // MGZ2_SpecialCheckHit installs the defeat wait
            // (sonic3k.asm:142785-142791,144439-144447,144476-144479).
            if (pendingEndBossDefeat) {
                pendingEndBossDefeat = false;
                startEndBossDefeat();
            }
        } else {
            switch (state.routine) {
                case ROUTINE_START_DROP -> updateStartDrop();
                case ROUTINE_DRILL_DROP -> updateDrillDrop();
                case ROUTINE_HANG -> updateHang();
                case ROUTINE_CEILING_ESCAPE -> updateCeilingEscape();
                case ROUTINE_ESCAPE_WAIT -> updateEscapeWait();
                default -> {
                }
            }
        }

        publishPendingMiniHit();
        updateCustomFlash();

        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
    }

    /** Shared art/palette and child-SST setup used by both native MGZ end-boss variants. */
    protected final void prepareSharedBossPresentation() {
        // The surprise drill waits in Obj_Wait before loc_6BFCA creates
        // its parts. The full encounters enter with their child tables.
        if (endBossMode) ensureCompositeRenderChildren();
        queueInitialAssetsIfNeeded(true);
    }

    protected final void initializePilotArt() {
        // loc_6BFCA and loc_6C72A create Child1_MakeRoboShip3 here,
        // after the wait (sonic3k.asm:142508-142524,143112-143128).
        // Only an admitted head can submit the art. Obj_RobotnikHeadInit
        // selects sub_67B14 by character_id (sonic3k.asm:136112-136132).
        var players = services().playerQuery();
        if (players == null || !(players.mainPlayerOrNull() instanceof AbstractPlayableSprite main)
                || !CharacterKey.KNUCKLES.equals(main.characterKey())
                || childComponents.stream().noneMatch(child -> child instanceof MgzEndBossRenderChild part
                        && part.role() == MgzEndBossRenderChild.ROLE_PILOT && !part.isDestroyed())) return;
        try {
            if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                    Sonic3kConstants.ART_KOSM_EGG_ROBO_HEAD_ADDR, Sonic3kConstants.ART_TILE_ROBOTNIK_SHIP * 32)) {
                throw new IllegalStateException("MGZ EggRobo head module FIFO is full");
            }
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException("Unable to submit MGZ EggRobo head art", failure);
        }
    }

    /** Obj_MGZEndBossKnux queues art after sub_85D6A, before any fight children. */
    protected final void prepareSharedBossAssetsAfterNativeFade() {
        queueInitialAssetsIfNeeded(false);
    }

    private void ensureCompositeRenderChildren() {
        if (compositeRenderChildrenSpawned) return;
        compositeRenderChildrenSpawned = true;
        spawnCompositeRenderChildren();
    }

    @Override
    protected void recreateConstructionChildrenForRewind() {
        // End-boss composite parts are created by the first update, not the
        // constructor. Rebuild those candidates while ObjectManager's rewind
        // reconstruction pool is active so each captured child adopts its exact
        // identity before the parent's compact childComponents list resolves.
        if (endBossMode) {
            ensureCompositeRenderChildren();
        }
    }

    private void updateEndBossRoutine(PlayableEntity playerEntity) {
        switch (state.routine) {
            case ROUTINE_END_DESCEND -> {
                applyYVelocity();
                if (--waitTimer < 0) {
                    setupSwing();
                    waitTimer = 0x3F;
                    state.routine = ROUTINE_END_SWING;
                }
            }
            case ROUTINE_END_SWING -> {
                SwingMotion.Result swing = SwingMotion.update(SWING_ACCEL, yVel, SWING_MAX_SPEED, swingDirectionDown);
                yVel = swing.velocity();
                swingDirectionDown = swing.directionDown();
                applyYVelocity();
                if (--waitTimer < 0) {
                    waitTimer = 3;
                    state.routine = ROUTINE_END_ANGLE_SETTLE;
                }
            }
            case ROUTINE_END_ANGLE_SETTLE -> {
                SwingMotion.Result swing = SwingMotion.update(SWING_ACCEL, yVel, SWING_MAX_SPEED, swingDirectionDown);
                yVel = swing.velocity();
                swingDirectionDown = swing.directionDown();
                applyYVelocity();
                if (--waitTimer >= 0) {
                    return;
                }
                waitTimer = 3;
                endBossAngle -= 2;
                if (endBossAngle <= 4) {
                    waitTimer = 0x5F;
                    state.routine = ROUTINE_END_PRE_FLOOR_DROP;
                }
            }
            case ROUTINE_END_PRE_FLOOR_DROP -> {
                if (--waitTimer < 0) {
                    yVel = 0x400;
                    state.routine = ROUTINE_END_FLOOR_DROP;
                }
            }
            case ROUTINE_END_FLOOR_DROP -> {
                applyYVelocity();
                TerrainCheckResult floor = ObjectTerrainUtils.checkFloorDist(state.x, state.y, END_BOSS_Y_RADIUS);
                if (floor.hasCollision()) {
                    state.y += floor.distance();
                    ySubpixel = 0;
                    triggerFloorImpact();
                    waitTimer = 0x3F;
                    state.routine = ROUTINE_END_IMPACT_WAIT;
                }
            }
            case ROUTINE_END_IMPACT_WAIT -> {
                if (--waitTimer < 0) {
                    yVel = -0x400;
                    waitTimer = 0x17;
                    state.routine = ROUTINE_END_RECOVER;
                }
            }
            case ROUTINE_END_RECOVER -> {
                applyYVelocity();
                if (--waitTimer < 0) {
                    setupSwing();
                    waitTimer = 0x7F;
                    state.routine = ROUTINE_END_POST_RECOVER_WAIT;
                }
            }
            case ROUTINE_END_ACTIVE -> {
                SwingMotion.Result swing = SwingMotion.update(SWING_ACCEL, yVel, SWING_MAX_SPEED, swingDirectionDown);
                yVel = swing.velocity();
                swingDirectionDown = swing.directionDown();
                applyYVelocity();
            }
            case ROUTINE_END_POST_RECOVER_WAIT -> {
                if (--waitTimer < 0) {
                    waitTimer = 3;
                    state.routine = ROUTINE_END_POST_RECOVER_SETTLE;
                }
            }
            case ROUTINE_END_POST_RECOVER_SETTLE -> {
                SwingMotion.Result swing = SwingMotion.update(SWING_ACCEL, yVel, SWING_MAX_SPEED, swingDirectionDown);
                yVel = swing.velocity();
                swingDirectionDown = swing.directionDown();
                applyYVelocity();
                if (--waitTimer >= 0) {
                    return;
                }
                waitTimer = 3;
                endBossAngle -= 2;
                if (endBossAngle <= 0) {
                    waitTimer = 0x3F;
                    state.routine = ROUTINE_END_AIR_WAIT;
                }
            }
            case ROUTINE_END_AIR_WAIT -> {
                if (--waitTimer < 0) {
                    yVel = -0x400;
                    // loc_6C57C (sonic3k.asm:142985-142990) installs $1F
                    // in this parent. Child-slot order cannot extend its wait.
                    waitTimer = 0x1F;
                    state.routine = ROUTINE_END_AIR_RISE;
                }
            }
            case ROUTINE_END_AIR_RISE -> {
                applyYVelocity();
                if (--waitTimer < 0) {
                    enterAirApproach();
                }
            }
            case ROUTINE_END_AIR_APPROACH -> {
                // loc_6C5C4 opens with a full MoveSprite2: x_vel and y_vel
                // (sonic3k.asm:143005, 36093-36102). While the player is
                // still left of the ship it swings and calls MoveSprite2 again,
                // so the swing velocity reaches y_pos twice per pass.
                applyXVelocity();
                applyYVelocity();
                // ROM loc_6C5C4 checks status bit 6 (hit flash) before the player-X gate.
                if (state.invulnerable
                        || (playerEntity != null && (playerEntity.getCentreX() & 0xFFFF) >= state.x)) {
                    xVel = hardEndBoss ? 0x21A : 0x200;
                    state.routine = ROUTINE_END_AIR_SWEEP;
                } else {
                    SwingMotion.Result swing = SwingMotion.update(SWING_ACCEL, yVel, SWING_MAX_SPEED, swingDirectionDown);
                    yVel = swing.velocity();
                    swingDirectionDown = swing.directionDown();
                    applyYVelocity();
                    applyXVelocity();
                }
            }
            case ROUTINE_END_AIR_SWEEP -> {
                SwingMotion.Result swing = SwingMotion.update(SWING_ACCEL, yVel, SWING_MAX_SPEED, swingDirectionDown);
                yVel = swing.velocity();
                swingDirectionDown = swing.directionDown();
                applyYVelocity();
                applyXVelocity();
                if (state.x >= 0x3E00) {
                    enterAirAttackWait();
                }
            }
            case ROUTINE_END_ATTACK_WAIT -> {
                updateAirZoomCue();
                if (--waitTimer < 0) {
                    advanceAirAttackWait();
                }
            }
            case ROUTINE_END_ATTACK_MOVE -> {
                applyYVelocity();
                applyXVelocity();
                if (--waitTimer < 0) {
                    enterAirAttackWait();
                }
            }
            case ROUTINE_END_DEFEATED -> {
                updateEndBossDefeated();
            }
            default -> {
            }
        }
    }

    /**
     * ROM: final MGZ2 hit switches through Wait_FadeToLevelMusic, then
     * loc_6C2BE waits before loc_694AA creates the floating Egg Capsule. The
     * boss stays alive at loc_6C2EE until the capsule/results flag allows
     * loc_6D104's MGZ-to-CNZ palette fade.
     */
    private void updateEndBossDefeated() {
        switch (endBossDefeatPhase) {
            case END_DEFEAT_WAIT_FADE_TO_LEVEL_MUSIC -> updateWaitFadeToLevelMusic();
            case END_DEFEAT_WAIT_CAPSULE_CALLBACK -> updateWaitForCapsuleCallback();
            case END_DEFEAT_WAIT_RESULTS_FLAG -> updateWaitForResultsFlag();
            default -> {
            }
        }
    }

    private void updateWaitFadeToLevelMusic() {
        if (waitTimer > 0) {
            waitTimer--;
            return;
        }

        if (endBossDefeatHandoffComplete) {
            return;
        }

        // ROM Wait_FadeToLevelMusic (sonic3k.asm:179747-179750): allocate
        // Obj_Song_Fade_ToLevelMusic, set $2E to 2*60-1, clear render_flags bit 7,
        // then jump through $34 to loc_6C2BE (sonic3k.asm:142753-142759), which
        // sets $38 bit 4 so attached parts detach/retire and spawns ChildObjDat_6D822.
        endBossDefeatHandoffComplete = true;
        endBossBodyHiddenAfterFadeHandoff = true;
        spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(resolveLevelMusicId()));
        waitTimer = (2 * 60) - 1;
        spawnEndBossDefeatDebris();
        endBossDefeatPhase = END_DEFEAT_WAIT_CAPSULE_CALLBACK;
    }

    private void updateWaitForCapsuleCallback() {
        if (waitTimer > 0) {
            waitTimer--;
            return;
        }

        clearEndBossRuntimeState();
        // ROM loc_694AA arms a new _unkFAA8 capsule/results window before
        // the capsule is published.  End_of_level_flag is the completion
        // signal for that window; clear a flag retained from the preceding
        // act before the boss waiter starts polling it.
        services().gameState().setEndOfLevelFlag(false);
        // loc_6C2E2 -> Boss_LoadEggCapsuleAndAnimals (sonic3k.asm:138317-138325)
        // allocates ChildObjDat_BossEggCapsule via CreateChild6_Simple (after current slot).
        spawnChild(() -> Mgz2EndEggCapsuleInstance.createForCamera(
                NativeViewportFraming.nativeX(services().camera()), services().camera().getY()));
        endBossDefeatPhase = END_DEFEAT_WAIT_RESULTS_FLAG;
    }

    private void updateWaitForResultsFlag() {
        // ROM loc_6C8F4 pins Camera_min_X_pos to Camera_X_pos on every retained
        // boss-waiter pass while _unkFAA8 says the capsule/results flow is still
        // active (sonic3k.asm:143251-143255). This write is independent of the
        // older quake-event gradual-boundary child and must therefore be
        // republished after that child runs rather than left solely to the
        // fixed-slot boss-transition event.
        Camera camera = services().camera();
        camera.setMinX(NativeViewportFraming.ratchetX(camera));
        if (services().gameState() == null || !services().gameState().isEndOfLevelFlag()) {
            return;
        }

        restoreLevelMusicForCapsule();
        spawnFreeChild(Mgz2PostBossPaletteFadeController::new);
        setDestroyed(true);
    }

    // Both arenas use ChildObjDat_6D822 (sonic3k.asm:144695-144702).
    // CreateChild1_Normal (sonic3k.asm:177015-177040) stops at the first full slot search.
    final void spawnEndBossDefeatDebris() {
        for (int i = 0; i < 3; i++) {
            int index = i;
            var debris = spawnChild(() -> new MgzEndBossDefeatDebrisChild(state.x, state.y, index, flipX));
            if (debris.getSlotIndex() < 0) return;
        }
    }

    private void clearEndBossRuntimeState() {
        services().gameState().setCurrentBossId(0);
        setGenericBossFlag(false);
    }

    private void restoreLevelMusicForCapsule() {
        try {
            int levelMusic = resolveLevelMusicId();
            if (levelMusic > 0) {
                services().playMusic(com.openggf.game.sonic3k.audio.S3kLevelMusicRestore.resolve(services(), levelMusic));
            }
        } catch (Exception e) {
            LOG.fine(
                    () ->
                            "MgzDrillingRobotnikInstance.restoreLevelMusicForCapsule: "
                                    + e.getMessage());
        }
    }

    private int resolveLevelMusicId() {
        try {
            int levelMusic = services().getCurrentLevelMusicId();
            return levelMusic > 0 ? levelMusic : Sonic3kMusic.MGZ2.id;
        } catch (Exception e) {
            return Sonic3kMusic.MGZ2.id;
        }
    }

    private void enterAirAttackWait() {
        services().playSfx(Sonic3kSfx.BOSS_ZOOM.id);
        // loc_6CFF4 retains the visible zoom cue. Tighten only alternating
        // damaged approaches; leave the native attackable movement untouched.
        waitTimer = hardEndBoss ? 0x8F
                : counterCadence && state.hitCount <= 4 && (airAttackPatternCounter & 1) == 0 ? 0x5F : 0x9F;
        airAttackPhase = 0;
        airAttackPatternOffset = AIR_ATTACK_PATTERN_SEQUENCE[airAttackPatternCounter];
        if (hardEndBoss && state.hitCount == 1 && !airFeintUsed) {
            // Use the existing scaled approach to feint upward. The second
            // zoom commits to the downward pass, with all 32 setup ticks.
            airFeintUsed = true;
            airAttackPhase = 2;
            airAttackPatternOffset = 4;
            waitTimer = 55;
        }
        airAttackPatternCounter = (airAttackPatternCounter + 1) & 7;
        startAirZoomCue(airAttackPatternOffset);
        state.routine = ROUTINE_END_ATTACK_WAIT;
    }

    private void advanceAirAttackWait() {
        if (airAttackPhase == 2) {
            airAttackPhase = 0;
            airAttackPatternOffset = 8;
            waitTimer = 0x8F;
            services().playSfx(Sonic3kSfx.BOSS_ZOOM.id);
            startAirZoomCue(airAttackPatternOffset);
            return;
        }
        if (airAttackPhase == 0) {
            // loc_6C646 (sonic3k.asm:143040-143043) installs a literal $1F wait;
            // Obj_Wait calls back on the 32nd pass (sonic3k.asm:178040-178046).
            waitTimer = 0x1F;
            airAttackPhase = 1;
            configureAirAttackFromCamera();
            return;
        }

        // Keep the fly-by distance close to the native 256 * 2 pixels.
        waitTimer = hardEndBoss ? 243 : 0xFF;
        airAttackPhase = 0;
        airZoomCueActive = false;
        state.routine = ROUTINE_END_ATTACK_MOVE;
    }

    /** ROM: loc_6CFF4 / ChildObjDat_6D836 — scaled drill/zoom telegraph before each sweep. */
    private void startAirZoomCue(int patternOffset) {
        Camera camera = services().camera();
        int cameraX = camera != null ? camera.getX() & 0xFFFF : 0;
        int cameraY = camera != null ? camera.getY() & 0xFFFF : 0;
        int[] yMotion = airZoomCueYMotion(patternOffset);
        airZoomCueActive = true;
        airZoomCueX = (cameraX + airZoomCueCameraOffsetForTesting(viewportWidth())) & 0xFFFF;
        airZoomCueY = (cameraY + AIR_ZOOM_CUE_CAMERA_OFFSET_Y) & 0xFFFF;
        airZoomCueXSubpixel = 0;
        airZoomCueYSubpixel = 0;
        airZoomCueXVel = AIR_ZOOM_CUE_INITIAL_X_VEL;
        airZoomCueYVel = yMotion[0];
        airZoomCueYAccel = yMotion[1];
        airZoomCueScaleStep = AIR_ZOOM_CUE_INITIAL_SCALE_STEP;
        airZoomCueFrameCounter = 0;
        airZoomCueGeneratedFrame = -1;
    }

    public static int airZoomCueCameraOffsetForTesting(int viewportWidth) {
        return Math.max(0x140, viewportWidth);
    }

    private int[] airZoomCueYMotion(int patternOffset) {
        int index = Math.min((patternOffset & 0x0C) / 4, AIR_ZOOM_CUE_Y_MOTION.length - 1);
        return AIR_ZOOM_CUE_Y_MOTION[index];
    }

    private void updateAirZoomCue() {
        if (!airZoomCueActive) {
            return;
        }
        int nextXVel = airZoomCueXVel + airZoomCueXAccel();
        if (nextXVel <= AIR_ZOOM_CUE_MIN_X_VEL) {
            airZoomCueXVel = nextXVel;
        }
        int nextYVel = airZoomCueYVel + airZoomCueYAccel;
        if (airZoomCueYAccel >= 0) {
            airZoomCueYVel = Math.min(nextYVel, AIR_ZOOM_CUE_MAX_ABS_Y_VEL);
        } else {
            airZoomCueYVel = Math.max(nextYVel, -AIR_ZOOM_CUE_MAX_ABS_Y_VEL);
        }

        int fixedX = (airZoomCueX << 8) | (airZoomCueXSubpixel & 0xFF);
        fixedX += airZoomCueXVel;
        airZoomCueX = fixedX >> 8;
        airZoomCueXSubpixel = fixedX & 0xFF;

        int fixedY = (airZoomCueY << 8) | (airZoomCueYSubpixel & 0xFF);
        fixedY += airZoomCueYVel;
        airZoomCueY = fixedY >> 8;
        airZoomCueYSubpixel = fixedY & 0xFF;

        airZoomCueFrameCounter++;
        if ((airZoomCueFrameCounter & AIR_ZOOM_CUE_SCALE_FRAME_MASK) == 0) {
            airZoomCueScaleStep = (airZoomCueScaleStep + AIR_ZOOM_CUE_SCALE_DELTA) & 0x7F;
            if (airZoomCueScaleStep < AIR_ZOOM_CUE_INITIAL_SCALE_STEP) {
                airZoomCueScaleStep = AIR_ZOOM_CUE_INITIAL_SCALE_STEP;
            }
            airZoomCueGeneratedFrame = -1;
        }
    }

    private int airZoomCueXAccel() {
        return airAttackPatternOffset == 0 ? 6 : 0x10;
    }

    private void configureAirAttackFromCamera() {
        Camera camera = services().camera();
        int cameraX = camera != null ? NativeViewportFraming.nativeX(camera) & 0xFFFF : 0;
        int cameraY = camera != null ? camera.getY() & 0xFFFF : 0;
        int[] pattern = airAttackPattern();
        state.x = (cameraX + pattern[0]) & 0xFFFF;
        state.y = (cameraY + pattern[1]) & 0xFFFF;
        // loc_6D710 (sonic3k.asm:144581-144592) adds the attack offsets
        // to the native camera and writes the x_pos/y_pos words only. Their fractional words
        // retain the approach/sweep phase and therefore affect the first
        // collision-list position published by the configured attack.
        xVel = hardEndBoss ? pattern[2] + pattern[2] / 20 : pattern[2];
        yVel = hardEndBoss ? pattern[3] + pattern[3] / 20 : pattern[3];
        endBossAngle = pattern[4];
        drillChildPose = pattern[5];
    }

    private void enterAirApproach() {
        // ROM loc_6C598 writes only x_pos/y_pos. The fractional words survive
        // the preceding rise and affect the first two MoveSprite2 publications.
        state.x = 0x3E80;
        state.y = 0x0700;
        xVel = -0x80;
        flipX = true;
        state.routine = ROUTINE_END_AIR_APPROACH;
        drillChildPose = 6;
        setupSwing();
    }

    private void triggerFloorImpact() {
        if (floorImpactTriggered) {
            return;
        }
        floorImpactTriggered = true;
        services().playSfx(Sonic3kSfx.BOSS_HIT_FLOOR.id);
        S3kMgzEventWriteSupport.triggerBossCollapseHandoff(services());
    }

    /**
     * Whether the next native object pass will execute {@code loc_6C4BE} and
     * publish {@code Disable_death_plane}. S3K executes the player slot before
     * this later boss slot, so the level-boundary path must be able to observe
     * the ROM write that is already determined by the boss's retained routine
     * and next {@code ObjHitFloor_DoRoutine} probe.
     */
    public boolean willPublishDeathPlaneDisableThisObjectPass() {
        if (!endBossMode || floorImpactTriggered || state.routine != ROUTINE_END_FLOOR_DROP) {
            return false;
        }
        int nextY = (((state.y << 8) | (ySubpixel & 0xFF)) + yVel) >> 8;
        return ObjectTerrainUtils.checkFloorDist(state.x, nextY, END_BOSS_Y_RADIUS).hasCollision();
    }

    /** ROM: loc_6C014 — play collapse SFX, then enter the drill drop. */
    private void updateStartDrop() {
        state.routine = ROUTINE_DRILL_DROP;
        services().playSfx(Sonic3kSfx.COLLAPSE.id);
    }

    /** ROM: loc_6C024 — gravity accumulation until terminal velocity. */
    private void updateDrillDrop() {
        yVel += GRAVITY_PER_FRAME;
        if (yVel >= DROP_TERMINAL_Y_VEL) {
            setupSwing();
            state.routine = ROUTINE_HANG;
            return;
        }
        // ROM: spawn the arrival debris while the drill is at or below Camera_Y+$120.
        if (!fallingDebrisSpawned) {
            int cameraY = services().camera().getY() & 0xFFFF;
            if (state.y <= cameraY + 0x120) {
                spawnFallingDebris();
            }
        }
        applyYVelocity();
    }

    private void setupSwing() {
        yVel = SWING_MAX_SPEED;
        swingDirectionDown = false;
        swingHalfCyclesRemaining = SWING_HALF_CYCLES;
    }

    /**
     * ROM: {@code CreateChild3_NormalRepeated(ChildObjDat_6D7EA)} — spawns 10
     * debris chunks at offset (+$18, -$40) from the drill. Each gets a distinct
     * mapping frame (from RawAni_6D3FC) and velocity (from word_6D406), then
     * falls under light gravity.
     */
    private void spawnFallingDebris() {
        int spawnOffX = flipX ? -DEBRIS_SPAWN_OFFSET_X : DEBRIS_SPAWN_OFFSET_X;
        int spawnX = state.x + spawnOffX;
        int spawnY = state.y + DEBRIS_SPAWN_OFFSET_Y;
        fallingDebrisSpawned = true;
        for (int i = 0; i < 10; i++) {
            int index = i;
            spawnChild(() -> new MgzEndBossFallingDebrisChild(new ObjectSpawn(
                    spawnX, spawnY, 0, index, flipX ? 1 : 0, false, 0)));
        }
    }

    /** ROM: loc_6C07E / loc_6C0B2 — hang in place for a scripted duration. */
    private void updateHang() {
        SwingMotion.Result swing = SwingMotion.update(SWING_ACCEL, yVel, SWING_MAX_SPEED, swingDirectionDown);
        yVel = swing.velocity();
        swingDirectionDown = swing.directionDown();
        if (swing.directionChanged()) {
            swingHalfCyclesRemaining--;
        }
        if (state.invulnerable || swingHalfCyclesRemaining < 0) {
            enterCeilingEscape();
        }
        applyYVelocity();
    }

    /** ROM: loc_6C092 / loc_6C1B2 — switch into the upward ceiling-escape path. */
    private void enterCeilingEscape() {
        yVel = FLEE_Y_VEL;
        state.routine = ROUTINE_CEILING_ESCAPE;
        escapeTimer = ESCAPE_TIMER;
    }

    /** ROM: loc_6C1D4 — move upward, check the ceiling, then wait for cleanup. */
    private void updateCeilingEscape() {
        var ceiling = ObjectTerrainUtils.checkCeilingDist(state.x, state.y, Y_RADIUS_OFFSCREEN);
        if (ceiling.distance() < 0) {
            spawnFallingDebris();
            state.routine = ROUTINE_ESCAPE_WAIT;
            return;
        }
        applyYVelocity();
        advanceEscapeTimer();
    }

    /** ROM: loc_6C2B2 — keep moving while Obj_Wait counts down to loc_6C200. */
    private void updateEscapeWait() {
        applyYVelocity();
        advanceEscapeTimer();
    }

    private void advanceEscapeTimer() {
        escapeTimer--;
        if (escapeTimer >= 0) {
            return;
        }
        if (!endBossMode && !queuePostFleeLevelArtIfNeeded()) {
            return;
        }
        restoreMgzPalette();
        S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.MGZ2.id);
        // loc_6C200 (sonic3k.asm:142702-142731) restores the top edge
        // before the horizontal unlock. Knuckles can climb to it immediately.
        services().camera().setMinY((short) 0x01DF);
        // ROM loc_6C200 allocates the gradual boundary worker from the start
        // of SST. A later free slot executes in this same object pass before
        // DeformLayers scrolls the camera. Appearances 2/3 face left and use
        // Obj_DecLevStartXGradual; appearance 1 uses Obj_IncLevEndXGradual.
        // AllocateObject searches from the start of SST. The first appearance
        // finds a lower slot and waits for the next pass; the third finds a
        // later slot and executes immediately. That slot-relative distinction
        // is observable in the camera frontier.
        spawnFreeChild(() -> new MgzDrillingRobotnikCameraUnlockController(flipX));
        S3kMgzEventWriteSupport.completeDrillingRobotnikFlee(services());
        setDestroyed(true);
        LOG.fine(() -> "MGZ2 Drilling Robotnik cleanup completed at y=" + state.y);
    }

    /**
     * Mirrors {@code loc_6C200}: the fleeing drilling Robotnik publishes the
     * Act 2 primary/secondary terrain modules followed by the Spiker and
     * Mantis modules. The object is deleted immediately after these calls, so
     * the coordinator owns the ready-and-claim handoff for the four parents.
     */
    private boolean queuePostFleeLevelArtIfNeeded() {
        if (postFleeLevelArtQueued) {
            return true;
        }
        try {
            S3kKosModuleQueue queue =
                    S3kRuntimeArtCoordinator.from(services()).moduleQueue();
            if (!queue.hasCapacityFor(4)) {
                return false;
            }
            List<HardwareWorkHandle> handles = List.of(
                    queue.queue(
                            services().rom(),
                            Sonic3kConstants.ART_KOSM_MGZ_PRIMARY_ADDR,
                            0x000),
                    queue.queue(
                            services().rom(),
                            Sonic3kConstants.KOSM_MGZ2_SECONDARY_ART_ADDR,
                            0x252),
                    queue.queue(
                            services().rom(),
                            Sonic3kConstants.ART_KOSM_MGZ_SPIKER_ADDR,
                            Sonic3kConstants.ARTTILE_MGZ_SPIKER),
                    queue.queue(
                            services().rom(),
                            Sonic3kConstants.ART_KOSM_MGZ_MANTIS_ADDR,
                            Sonic3kConstants.ARTTILE_MGZ_MANTIS));
            for (HardwareWorkHandle handle : handles) {
                queue.claimAfterFreshLevelHandoff(handle);
            }
            // loc_6C200 (sonic3k.asm:142702-142728) also queues PLC_14_15
            // and PLC_MonitorsSpikesSprings. The engine uses separate object
            // sheets, but MGZ2_QuakeEvent waits on the shared Nemesis FIFO.
            var plc = services().gameService(Sonic3kLevelTitlePlcService.class);
            if (plc != null) {
                plc.appendEventReadiness(0x14);
                plc.appendRaw(0x083D3A, Sonic3kLevelTitlePlcService.RecipePurpose.EVENT_READINESS);
            }
            postFleeLevelArtQueued = true;
            return true;
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Unable to queue MGZ post-flee level art", exception);
        }
    }

    private void applyYVelocity() {
        int fixedY = (state.y << 8) | (ySubpixel & 0xFF);
        fixedY += yVel;
        state.y = fixedY >> 8;
        ySubpixel = fixedY & 0xFF;
    }

    private void applyXVelocity() {
        int fixedX = (state.x << 8) | (xSubpixel & 0xFF);
        fixedX += xVel;
        state.x = fixedX >> 8;
        xSubpixel = fixedX & 0xFF;
    }

    /**
     * ROM init-time side effects (sonic3k.asm:142449-142466):
     * queue MGZ end-boss art, load PLC #$6D (shared Robotnik ship art), and
     * load Pal_MGZEndBoss into palette line 1.
     */
    private void queueInitialAssetsIfNeeded(boolean fadeMusic) {
        serviceBossArtQueue();
        if (artQueued) {
            return;
        }
        if (fadeMusic) services().fadeOutMusic();
        ensureArtLoaded();
        loadBossPalette();
        artQueued = true;
    }

    /**
     * ROM {@code Obj_MGZ2DrillingRobotnik} queues the drill and debris KosM
     * archives before loading PLC {@code $6D} (sonic3k.asm:142512-142519).
     * The sheets are registered separately for rendering, but the global
     * module FIFO still owns this hardware-visible work.
     */
    private void serviceBossArtQueue() {
        try {
            if (bossArtLoaded) {
                return;
            }
            if (bossArtQueue == null && bossArtOrdinal >= 0) {
                bossArtQueue = S3kRuntimeArtCoordinator.from(services()).moduleQueue();
                bossArtHandle = services().hardwareTiming().pendingHandle(
                                HardwareWorkKind.KOS_MODULE_QUEUE, bossArtOrdinal)
                        .orElseThrow(() -> new IllegalStateException(
                                "restored MGZ end-boss owner cannot find KosM ordinal "
                                        + bossArtOrdinal));
                bossDebrisArtHandle = services().hardwareTiming().pendingHandle(
                                HardwareWorkKind.KOS_MODULE_QUEUE, bossDebrisArtOrdinal)
                        .orElseThrow(() -> new IllegalStateException(
                                "restored MGZ end-boss owner cannot find debris KosM ordinal "
                                        + bossDebrisArtOrdinal));
            }
            if (bossArtQueue == null && bossArtOrdinal < 0) {
                bossArtQueue = S3kRuntimeArtCoordinator.from(services()).moduleQueue();
                bossArtHandle = bossArtQueue.queue(
                        services().rom(),
                        Sonic3kConstants.ART_KOSM_MGZ_ENDBOSS_ADDR,
                        Sonic3kConstants.ART_TILE_MGZ_END_BOSS);
                bossArtOrdinal = bossArtHandle.ordinal();
                bossDebrisArtHandle = bossArtQueue.queue(
                        services().rom(),
                        Sonic3kConstants.ART_KOSM_MGZ_ENDBOSS_DEBRIS_ADDR,
                        Sonic3kConstants.ART_TILE_MGZ_END_BOSS_DEBRIS);
                bossDebrisArtOrdinal = bossDebrisArtHandle.ordinal();
                return;
            }
            if (bossArtHandle != null && bossArtQueue.isReady(bossArtHandle)) {
                bossArtQueue.claim(bossArtHandle);
                bossArtHandle = null;
                bossArtOrdinal = -1;
            }
            if (bossDebrisArtHandle != null && bossArtQueue.isReady(bossDebrisArtHandle)) {
                bossArtQueue.claim(bossDebrisArtHandle);
                bossDebrisArtHandle = null;
                bossDebrisArtOrdinal = -1;
            }
            if (bossArtHandle == null && bossDebrisArtHandle == null) {
                bossArtQueue = null;
                bossArtLoaded = true;
            }
        } catch (Exception unavailable) {
            if (bossArtOrdinal >= 0 || bossDebrisArtOrdinal >= 0) {
                throw new IllegalStateException(
                        "MGZ end-boss KosM owner lost its submitted job", unavailable);
            }
            // Lightweight object tests can exercise the native wait without a
            // session timing/ROM service. Production has already submitted both
            // ordinals before this fallback could be taken.
            bossArtQueue = null;
            bossArtHandle = null;
            bossDebrisArtHandle = null;
        }
    }

    /** ROM: Obj_MGZ2DrillingRobotnikGo (sonic3k.asm:142474) — Play_Music(mus_EndBoss). */
    private void playBossMusicOnce() {
        if (bossMusicPlayed) {
            return;
        }
        S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.BOSS.id);
        bossMusicPlayed = true;
    }

    private void ensureArtLoaded() {
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }
        if (Sonic3kObjectArtProvider.of(renderManager.getArtProvider()) instanceof Sonic3kObjectArtProvider s3kProvider) {
            s3kProvider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.MGZ_ENDBOSS);
            s3kProvider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.MGZ_ENDBOSS_SCALED);
            s3kProvider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
            s3kProvider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.MGZ_ENDBOSS_DEBRIS);
            s3kProvider.ensureBossExplosionArtLoaded();
        }
        if (services().graphicsManager() != null) {
            renderManager.ensurePatternsCached(services().graphicsManager(), OBJECT_PATTERN_BASE);
        }
    }

    /**
     * ROM: {@code lea Pal_MGZEndBoss(pc),a1 / jmp PalLoad_Line1} at the end of
     * Obj_MGZ2DrillingRobotnik (sonic3k.asm:142454-142471). S&K-side ROM offset 0x06D97C.
     */
    private void loadBossPalette() {
        if (palettesLoaded) {
            return;
        }
        try {
            byte[] line = services().rom().readBytes(Sonic3kConstants.PAL_MGZ_ENDBOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    S3kPaletteOwners.MGZ_END_BOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    MGZ_BOSS_PALETTE_LINE,
                    line);
            palettesLoaded = true;
        } catch (Exception e) {
            LOG.fine(() -> "MgzDrillingRobotnikInstance.loadBossPalette: " + e.getMessage());
        }
    }

    private void setGenericBossFlag(boolean active) {
        try {
            GameModule module = services().gameModule();
            if (module != null && module.getLevelEventProvider() instanceof AbstractLevelEventManager manager) {
                manager.setBossActive(active);
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "MgzDrillingRobotnikInstance.setGenericBossFlag failed", e);
        }
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        // No-op: the mini-event never advances on HP change.
    }

    /**
     * ROM: {@code MGZ2_SpecialCheckHit} plays sfx_BossHit, sets status bit 6
     * (hurt → head shows mapping_frame 2), and lets the scripted hang routine
     * detect the hurt state before switching to the ceiling-escape path.
     */
    @Override
    public void onPlayerAttack(PlayableEntity playerEntity, TouchResponseResult result) {
        if (state.invulnerable || pendingMiniHit || pendingEndBossDefeat
                || state.defeated || isInitialHiddenWait()) {
            return;
        }
        if (endBossMode) {
            state.hitCount = endBossCanBeKilled()
                    ? Math.max(0, state.hitCount - 1)
                    : Math.max(1, state.hitCount - 1);
            if (state.hitCount == 0) {
                pendingEndBossDefeat = true;
                return;
            }
            // Touch_Enemy only clears collision_flags and spends
            // collision_property here. Status bit 6 is set by
            // MGZ2_SpecialCheckHit (loc_6D5D6, sonic3k.asm:144456-144457),
            // which Obj_MGZEndBoss calls after the routine dispatch
            // (sonic3k.asm:142785-142791). loc_6C5C4's btst #6 therefore
            // sees the hit one pass later (sonic3k.asm:143004-143007).
            pendingMiniHit = true;
            return;
        }
        pendingMiniHit = true;
    }

    /**
     * ROM {@code Obj_MGZ2DrillingRobotnik} dispatches its movement routine
     * before {@code MGZ2_SpecialCheckHit}. Touch processing may report the
     * overlap before this Java object's update, so retain the hit until the
     * routine has completed instead of exposing it to {@link #updateHang()}.
     */
    private void publishPendingMiniHit() {
        if (!pendingMiniHit) {
            return;
        }
        pendingMiniHit = false;
        hit = true;
        state.invulnerable = true;
        state.invulnerabilityTimer = INVULNERABILITY_TIME;
        services().playSfx(Sonic3kSfx.BOSS_HIT.id);
    }

    private void startEndBossDefeat() {
        if (hardEndBoss) airZoomCueActive = false;
        state.defeated = true;
        state.routine = ROUTINE_END_DEFEATED;
        xVel = 0;
        yVel = 0;
        state.invulnerable = false;
        state.invulnerabilityTimer = 0;
        endBossDefeatHandoffComplete = false;
        endBossDefeatPhase = END_DEFEAT_WAIT_FADE_TO_LEVEL_MUSIC;
        // ROM loc_6D60A (sonic3k.asm:144476-144479) jumps to BossDefeated_StopTimer,
        // which falls through to BossDefeated (sonic3k.asm:180905-180918) and seeds
        // Wait_FadeToLevelMusic's $2E=$3F. Defeat explosions are owned by
        // Obj_RobotnikShip3 -> loc_67EC8 (ROLE_POD), not by the boss parent.
        waitTimer = END_DEFEAT_FADE_WAIT_FRAMES;
        endBossBodyHiddenAfterFadeHandoff = false;
        if (services().gameState() != null) {
            // loc_6D60A (sonic3k.asm:144476-144479) confirms the defeat before the music wait.
            services().gameState().setBossDefeatConfirmedThisStep(true);
            services().gameState().addScore(1000);
        }
        // BossDefeated_StopTimer (sonic3k.asm:180905-180907) stops the level clock.
        stopLevelTimerOnBossDefeat();
    }

    /**
     * ROM: Obj_MGZEndBoss keeps $46 set during the terrain-destruction phase.
     * MGZ2_SpecialCheckHit resets collision_property to 1 instead of killing
     * until loc_6C598 clears $46 for the post-collapse air fight.
     */
    private boolean endBossCanBeKilled() {
        return switch (state.routine) {
            case ROUTINE_END_ACTIVE,
                 ROUTINE_END_AIR_APPROACH,
                 ROUTINE_END_AIR_SWEEP,
                 ROUTINE_END_ATTACK_WAIT,
                 ROUTINE_END_ATTACK_MOVE -> true;
            default -> false;
        };
    }

    @Override
    protected boolean usesBaseHitHandler() {
        return false;
    }

    @Override
    protected boolean usesDefeatSequencer() {
        return false;
    }

    @Override
    protected int getInvulnerabilityDuration() {
        return INVULNERABILITY_TIME;
    }

    @Override
    protected int getCollisionSizeIndex() {
        return COLLISION_SIZE;
    }

    @Override
    public int getCollisionFlags() {
        // Routines $16/$18 (loc_6C1D4, loc_6C2B2) still return through
        // MGZ2_SpecialCheckHit and Draw_And_Touch_Sprite
        // (sonic3k.asm:142484-142490), and the flash restores $25 once
        // $20 expires because the mini-event body keeps mapping_frame 0
        // (sonic3k.asm:144465-144470), so the escaping ship stays hittable.
        if (isInitialHiddenWait()
                || pendingMiniHit
                || pendingEndBossDefeat
                || state.defeated
                || state.invulnerable) {
            // Touch_Enemy clears the hitbox (sonic3k.asm:20945-20958).
            // MGZ2_SpecialCheckHit consumes that clear in the boss's
            // dispatch (sonic3k.asm:144439-144447).
            return 0;
        }
        return BODY_COLLISION_FLAGS;
    }

    @Override
    public TouchResponseProvider.TouchRegion[] getMultiTouchRegions() {
        if (isHidden()
                || state.defeated
                || isDestroyed()) {
            return null;
        }

        DrillPart drillHead = drillHeadPart();
        DrillPart firstFlame = thrusterFlamePart(0);
        DrillPart secondFlame = thrusterFlamePart(1);
        // Collision_response_list holds SST addresses; Touch_Loop reads each
        // listed object's live x_pos/y_pos (sonic3k.asm:20696-20731). Players
        // run before Obj_MGZEndBoss and its drill children, whose
        // Refresh_ChildPositionAdjusted follows the parent's MoveSprite2, so
        // every region sits at the boss's previous-pass position.
        int childAnchorX = state.x;
        int childAnchorY = state.y;
        int flameFlags = shouldDrawThrusterFlames() ? THRUSTER_FLAME_COLLISION_FLAGS : 0;
        return new TouchResponseProvider.TouchRegion[] {
                new TouchResponseProvider.TouchRegion(
                        state.x, state.y, getCollisionFlags()),
                new TouchResponseProvider.TouchRegion(
                        childAnchorX + renderOffsetX(drillHead.offX()),
                        childAnchorY + drillHead.offY(),
                        DRILL_HEAD_COLLISION_FLAGS),
                new TouchResponseProvider.TouchRegion(
                        childAnchorX + renderOffsetX(firstFlame.offX()),
                        childAnchorY + firstFlame.offY(),
                        flameFlags,
                        THRUSTER_FLAME_SHIELD_REACTION),
                new TouchResponseProvider.TouchRegion(
                        childAnchorX + renderOffsetX(secondFlame.offX()),
                        childAnchorY + secondFlame.offY(),
                        flameFlags,
                        THRUSTER_FLAME_SHIELD_REACTION),
        };
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TouchResponseProfile.fromProvider(this, multiRegionSource);
    }

    @Override
    public int getCollisionProperty() {
        if (endBossMode) {
            return state.hitCount;
        }
        return ROM_COLLISION_PROPERTY;
    }

    /** True while Obj_Wait holds Robotnik invisible before the drill drop. */
    public boolean isHidden() {
        return isInitialHiddenWait();
    }

    private boolean isInitialHiddenWait() {
        // Obj_MGZEndBoss (sonic3k.asm:142785-142792) draws/touches after
        // every routine, including setup and Obj_Wait. The mini-event and
        // Knuckles boss use different native setup/continuation entries.
        return spawn.objectId() != Sonic3kObjectIds.MGZ_END_BOSS
                && state.routine == ROUTINE_INIT && waitTimer > 0;
    }

    @Override
    public int getX() {
        return state.x;
    }

    @Override
    public int getY() {
        return state.y;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isHidden()) {
            return;
        }

        PatternSpriteRenderer drillRenderer = getRenderer(Sonic3kObjectArtKeys.MGZ_ENDBOSS);
        if (endBossBodyHiddenAfterFadeHandoff) {
            return;
        }

        // The parent owns only the $300 body. ROM child SSTs are real engine
        // objects (MgzEndBossRenderChild), allowing their $280-$380 priorities
        // to interleave correctly with players, terrain, and other objects.
        if (drillRenderer != null) {
            drillRenderer.drawFrameIndex(currentDrillBodyFrame(), state.x, state.y, flipX, false);
        }
        drawAirZoomCue();
    }

    void appendCompositeChild(int role) {
        PatternSpriteRenderer drillRenderer = getRenderer(Sonic3kObjectArtKeys.MGZ_ENDBOSS);
        PatternSpriteRenderer shipRenderer = getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (isEndBossDefeatFadeStarted()) {
            if (role == MgzEndBossRenderChild.ROLE_POD || role == MgzEndBossRenderChild.ROLE_PILOT) {
                drawEndBossMiniCraft(shipRenderer, role);
            }
            return;
        }
        switch (role) {
            case MgzEndBossRenderChild.ROLE_STATIC_BACK -> {
                if (drillRenderer != null) {
                    drawDrillPart(drillRenderer, STATIC_DRILL_PIECE[0], STATIC_DRILL_PIECE[1], STATIC_DRILL_PIECE[2]);
                }
            }
            case MgzEndBossRenderChild.ROLE_ANGLED -> {
                if (drillRenderer != null) {
                    drawDrillPart(drillRenderer, angledDrillPiece());
                }
            }
            case MgzEndBossRenderChild.ROLE_POD, MgzEndBossRenderChild.ROLE_PILOT -> drawShipPart(shipRenderer, role);
            case MgzEndBossRenderChild.ROLE_DRILL_HEAD -> drawPartIfReady(drillRenderer, drillHeadPart());
            case MgzEndBossRenderChild.ROLE_LOWER_FRONT -> drawPartIfReady(drillRenderer, lowerDrillPart(0));
            case MgzEndBossRenderChild.ROLE_LOWER_BACK -> drawPartIfReady(drillRenderer, lowerDrillPart(1));
            case MgzEndBossRenderChild.ROLE_FLAME_FRONT -> { if (drillRenderer != null && shouldDrawThrusterFlames()) drawThrusterFlame(drillRenderer, 0); }
            case MgzEndBossRenderChild.ROLE_FLAME_BACK -> { if (drillRenderer != null && shouldDrawThrusterFlames()) drawThrusterFlame(drillRenderer, 1); }
            default -> { }
        }
    }

    private void drawPartIfReady(PatternSpriteRenderer renderer, DrillPart part) {
        if (renderer != null) drawDrillPart(renderer, part);
    }

    int compositePriority(int role) {
        return switch (role) {
            case MgzEndBossRenderChild.ROLE_STATIC_BACK -> 7; // word_6D77C
            case MgzEndBossRenderChild.ROLE_ANGLED -> 6; // word_6D782; sub_6D228's active table resolves to $300
            case MgzEndBossRenderChild.ROLE_POD, MgzEndBossRenderChild.ROLE_PILOT,
                 MgzEndBossRenderChild.ROLE_SHIP_FLAME -> 5;
            case MgzEndBossRenderChild.ROLE_DRILL_HEAD -> {
                // sub_6D228 + byte_6D25A: angles 6/8/A publish $300;
                // the remaining native angles retain $280.
                int angleIndex = endBossAngleIndex();
                yield angleIndex >= 3 && angleIndex <= 5 ? 6 : 5;
            }
            case MgzEndBossRenderChild.ROLE_LOWER_FRONT, MgzEndBossRenderChild.ROLE_FLAME_FRONT -> 3;
            case MgzEndBossRenderChild.ROLE_LOWER_BACK -> 7; // loc_6CEB0 subtype-adjusted child
            case MgzEndBossRenderChild.ROLE_FLAME_BACK -> 6; // loc_6CF20 subtype != 0
            default -> 6;
        };
    }

    private void drawShipPart(PatternSpriteRenderer shipRenderer, int role) {
        if (shipRenderer == null) return;
        int podX = state.x + renderOffsetX(POD_OFFSET_X);
        int podY = state.y + POD_OFFSET_Y;
        // ObjDat_RobotnikHead and ObjDat_RobotnikShip both use $280.
        // The earlier ship slot draws over its pilot (sonic3k.asm:136710-136724).
        if (role == MgzEndBossRenderChild.ROLE_POD) {
            shipRenderer.drawFrameIndex(currentPodFrame(), podX, podY, flipX, false);
            return;
        }
        if (isEscapePodActive()) {
            shipRenderer.drawFrameIndex(SHIP_FLAME_FRAME, podX + renderOffsetX(SHIP_FLAME_OFFSET_X),
                    podY + SHIP_FLAME_OFFSET_Y, flipX, false, SHIP_FLAME_PALETTE_LINE);
        }
        shipRenderer.drawFrameIndex(computeHeadFrame(), podX + renderOffsetX(HEAD_OFFSET_X),
                podY + HEAD_OFFSET_Y, flipX, false);
    }

    /**
     * ROM: {@code Obj_RobotnikHeadMain} (sonic3k.asm:136137). Blink between
     * mapping_frame 0 and 1 at the AniRaw_RobotnikHead delay of 5 frames.
     * If the parent's status bit 6 (hurt) is set, use mapping_frame 2.
     */
    private int computeHeadFrame() {
        if (state.defeated) {
            return HEAD_FRAME_DEFEATED;
        }
        if (state.invulnerable) {
            return HEAD_FRAME_HURT;
        }
        return ((renderTick / HEAD_ANIM_DELAY) & 1);
    }

    private void drawEndBossMiniCraft(PatternSpriteRenderer shipRenderer, int role) {
        if (!endBossMiniCraftActive || shipRenderer == null) {
            return;
        }
        boolean craftFlipX = endBossMiniCraftFlipX;
        if (role == MgzEndBossRenderChild.ROLE_POD) {
            shipRenderer.drawFrameIndex(POD_ESCAPE_FRAME, endBossMiniCraftX, endBossMiniCraftY, craftFlipX, false);
            return;
        }
        shipRenderer.drawFrameIndex(HEAD_FRAME_DEFEATED,
                endBossMiniCraftX + (craftFlipX ? -HEAD_OFFSET_X : HEAD_OFFSET_X),
                endBossMiniCraftY + HEAD_OFFSET_Y,
                craftFlipX,
                false);
    }

    private int currentPodFrame() {
        return isEscapePodActive() ? POD_ESCAPE_FRAME : POD_FRAME;
    }

    private int currentDrillBodyFrame() {
        // ROM loc_6C598 writes #6 to $3A(a0), the SST child-sprite count
        // (mainspr_childsprites), not the parent's mapping_frame. The end-boss
        // parent keeps Map_MGZEndBoss frame 0 while the extra air-phase pieces
        // are rendered as child sprites.
        return FRAME_DRILL_POSE;
    }

    private void drawDrillPart(PatternSpriteRenderer drillRenderer, DrillPart part) {
        drawDrillPart(drillRenderer, part.frame(), part.offX(), part.offY());
    }

    private void drawDrillPart(PatternSpriteRenderer drillRenderer, int frame, int offX, int offY) {
        drillRenderer.drawFrameIndex(frame, state.x + renderOffsetX(offX), state.y + offY, flipX, false);
    }

    private void drawThrusterFlame(PatternSpriteRenderer drillRenderer, int lowerIndex) {
        DrillPart flame = thrusterFlamePart(lowerIndex);
        drillRenderer.drawFrameIndex(
                flame.frame(),
                state.x + renderOffsetX(flame.offX()),
                state.y + flame.offY(),
                flipX,
                false,
                THRUSTER_FLAME_PALETTE_LINE);
    }

    private void drawAirZoomCue() {
        if (!airZoomCueActive) {
            return;
        }
        PatternSpriteRenderer scaledRenderer = instanceAirZoomRenderer();
        if (scaledRenderer == null || !scaledRenderer.isReady()) {
            return;
        }
        int frame = currentAirZoomCueMappingFrame();
        generateAirZoomCueArtIfNeeded(frame, scaledRenderer);
        scaledRenderer.drawFrameIndex(frame, airZoomCueRenderX(), airZoomCueRenderY(), false, false,
                MGZ_BOSS_PALETTE_LINE);
    }

    private PatternSpriteRenderer instanceAirZoomRenderer() {
        if (airZoomCueRenderer != null) return airZoomCueRenderer;
        ObjectSpriteSheet shared = services().renderManager().getSheet(Sonic3kObjectArtKeys.MGZ_ENDBOSS_SCALED);
        if (shared == null) return null;
        airZoomCuePatterns = new Pattern[shared.getPatterns().length];
        Arrays.setAll(airZoomCuePatterns, ignored -> new Pattern());
        List<SpriteMappingFrame> frames = new java.util.ArrayList<>(shared.getFrameCount());
        for (int i = 0; i < shared.getFrameCount(); i++) frames.add(shared.getFrame(i));
        airZoomCueRenderer = new PatternSpriteRenderer(new ObjectSpriteSheet(
                airZoomCuePatterns, frames, shared.getPaletteIndex(), shared.getFrameDelay()),
                services().graphicsManager());
        int slot = NEXT_ZOOM_ATLAS_SLOT.getAndIncrement();
        if (slot >= ZOOM_ATLAS_SLOT_COUNT) {
            throw new IllegalStateException("MGZ zoom-cue atlas instance capacity exhausted");
        }
        airZoomCueRenderer.ensurePatternsCached(services().graphicsManager(),
                ZOOM_ATLAS_BASE + slot * ZOOM_ATLAS_SLOT_PATTERNS);
        return airZoomCueRenderer;
    }

    private int currentAirZoomCueMappingFrame() {
        return Math.min(airZoomCueScaleStep & 0x7F, AIR_ZOOM_CUE_MAX_MAPPING_FRAME);
    }

    private int airZoomCueRenderX() {
        // loc_6D0A2: d4 = $100 / ($40+4), then subtract d4 from both the
        // retained 16:8 position words before drawing Map_ScaledArt.
        return airZoomCueX - airZoomCueNativeAnchorOffset();
    }

    private int airZoomCueRenderY() {
        return airZoomCueY - airZoomCueNativeAnchorOffset();
    }

    private int airZoomCueNativeAnchorOffset() {
        return 0x100 / ((airZoomCueScaleStep & 0x7F) + 4);
    }

    private void generateAirZoomCueArtIfNeeded(int frame, PatternSpriteRenderer scaledRenderer) {
        // The object-art sheet is shared. Regenerate immediately before every
        // draw so another live boss/rewound instance can never leave this
        // instance displaying its scale frame.
        ObjectSpriteSheet sheet = services().renderManager().getSheet(Sonic3kObjectArtKeys.MGZ_ENDBOSS_SCALED);
        if (sheet == null || frame < 0 || frame >= sheet.getFrameCount()) {
            return;
        }
        byte[] source = loadAirZoomCueSourceRaster();
        Pattern[] generated = airZoomCuePatterns;
        if (source == null || generated == null || generated.length == 0) {
            return;
        }

        SpriteMappingFrame mapping = sheet.getFrame(frame);
        S3kPackedArtScaler.scale(source, airZoomCueScaleStep, mapping, generated);
        scaledRenderer.updatePatternRange(services().graphicsManager(), 0, generated.length);
        airZoomCueGeneratedFrame = frame;
    }

    private byte[] loadAirZoomCueSourceRaster() {
        if (airZoomCueSourceRaster != null) {
            return airZoomCueSourceRaster;
        }
        try {
            airZoomCueSourceRaster = services().rom().readBytes(
                    Sonic3kConstants.ART_UNC_MGZ_ENDBOSS_SCALED_ADDR,
                    Sonic3kConstants.ART_UNC_MGZ_ENDBOSS_SCALED_SIZE);
        } catch (Exception e) {
            LOG.fine(
                    () ->
                            "MgzDrillingRobotnikInstance.loadAirZoomCueSourceRaster: "
                                    + e.getMessage());
            airZoomCueSourceRaster = new byte[0];
        }
        return airZoomCueSourceRaster;
    }

    private int renderOffsetX(int offX) {
        return flipX ? -offX : offX;
    }

    protected final void setDrillPose(int angle, boolean mirrored) {
        endBossAngle = angle;
        flipX = mirrored;
    }

    protected final void setDrillPose(int angle, boolean mirrored, int lowerPose) {
        endBossAngle = angle;
        flipX = mirrored;
        drillChildPose = lowerPose;
    }

    protected final int angledDrillY() {
        return state.y + angledDrillPiece().offY();
    }

    private DrillPart angledDrillPiece() {
        return partFromTable(ANGLED_DRILL_PIECE_POSES, endBossAngleIndex());
    }

    private DrillPart drillHeadPart() {
        DrillPart base = angledDrillPiece();
        DrillPart head = partFromTable(DRILL_HEAD_POSES, endBossAngleIndex());
        return new DrillPart(head.frame(), base.offX() + head.offX(), base.offY() + head.offY());
    }

    private DrillPart lowerDrillPart(int index) {
        DrillPart pose = partFromTable(LOWER_DRILL_PIECE_POSES, drillChildPoseIndex());
        int offX = pose.offX();
        if (index == 1) {
            offX -= 0x14;
        }
        return new DrillPart(pose.frame(), offX, pose.offY());
    }

    private DrillPart thrusterFlamePart(int lowerIndex) {
        DrillPart lower = lowerDrillPart(lowerIndex);
        DrillPart flame = partFromTable(THRUSTER_FLAME_POSES, drillChildPoseIndex());
        return new DrillPart(flame.frame(), lower.offX() + flame.offX(), lower.offY() + flame.offY());
    }

    private int endBossAngleIndex() {
        return tableIndex(endBossAngle, ANGLED_DRILL_PIECE_POSES.length);
    }

    private int drillChildPoseIndex() {
        return tableIndex(drillChildPose, LOWER_DRILL_PIECE_POSES.length);
    }

    private int[] airAttackPattern() {
        int index = Math.min((airAttackPatternOffset & 0x0C) / 4, AIR_ATTACK_PATTERNS.length - 1);
        return AIR_ATTACK_PATTERNS[index];
    }

    private static int tableIndex(int value, int length) {
        int index = (value & 0xFE) / 2;
        if (index < 0) {
            return 0;
        }
        return Math.min(index, length - 1);
    }

    private static DrillPart partFromTable(int[][] table, int index) {
        int[] row = table[index];
        return new DrillPart(row[0], row[1], row[2]);
    }

    private record DrillPart(int frame, int offX, int offY) {
    }

    private boolean isEscapePodActive() {
        return state.routine == ROUTINE_CEILING_ESCAPE || state.routine == ROUTINE_ESCAPE_WAIT;
    }

    private void updateCustomFlash() {
        if (!state.invulnerable) {
            if (hit) {
                hit = false;
                restoreNormalFlashPalette();
            }
            return;
        }
        applyFlashPalette((state.invulnerabilityTimer & 1) == 0 ? FLASH_COLORS_BRIGHT : FLASH_COLORS_NORMAL);
        state.invulnerabilityTimer--;
        if (state.invulnerabilityTimer > 0) {
            return;
        }
        state.invulnerable = false;
        hit = false;
        restoreNormalFlashPalette();
    }

    private void restoreNormalFlashPalette() {
        applyFlashPalette(FLASH_COLORS_NORMAL);
    }

    /**
     * ROM: loc_6CF62 skips Draw_And_Touch_Sprite when V_int_run_count bit 0 is
     * set, so the lower thruster flames blink every other frame.
     */
    private boolean shouldDrawThrusterFlames() {
        // AbstractBossInstance stores the object-visible V-int run count here.
        return shouldDrawThrusterFlamesForFrame(state.lastUpdatedVIntRunCount);
    }

    private boolean shouldDrawThrusterFlamesForFrame(int vIntRunCount) {
        return vIntRunCount >= 0 && (resolveVIntRunCount(vIntRunCount) & 1) == 0;
    }

    private int resolveVIntRunCount(int vIntRunCount) {
        return services().resolveVIntRunCount(vIntRunCount);
    }

    /**
     * ROM: {@code loc_6C200} reloads {@code Pal_MGZ} to palette line 1 with
     * {@code PalLoad_Line1} when the drill encounter finishes.
     */
    private void restoreMgzPalette() {
        try {
            byte[] line = services().rom().readBytes(Sonic3kConstants.PAL_MGZ_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    S3kPaletteOwners.MGZ_END_BOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    MGZ_BOSS_PALETTE_LINE,
                    line);
            S3kPaletteWriteSupport.resolvePendingWritesNow(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager());
        } catch (Exception e) {
            LOG.fine(() -> "MgzDrillingRobotnikInstance.restoreMgzPalette: " + e.getMessage());
        }
    }

    private void applyFlashPalette(int[] colors) {
        if (services().currentLevel() == null) {
            return;
        }
        var registry = services().paletteOwnershipRegistryOrNull();
        S3kPaletteWriteSupport.applyColors(
                registry,
                services().currentLevel(),
                services().graphicsManager(),
                S3kPaletteOwners.MGZ_END_BOSS,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                MGZ_BOSS_PALETTE_LINE,
                FLASH_COLOR_INDICES,
                colors);
        S3kPaletteWriteSupport.resolvePendingWritesNow(
                registry,
                services().currentLevel(),
                services().graphicsManager());
    }

    @Override
    public boolean isHighPriority() {
        // loc_6C354 explicitly sets art_tile bit 7 after loading ObjDat. The
        // defeated body later clears its render flag in Wait_FadeToLevelMusic.
        return endBossMode && !endBossBodyHiddenAfterFadeHandoff;
    }

    @Override
    public int getPriorityBucket() {
        // Wait_FadeToLevelMusic's callback enters loc_6C2BE, which writes $200.
        return endBossDefeatPhase >= END_DEFEAT_WAIT_CAPSULE_CALLBACK
                ? DEFEATED_PRIORITY_BUCKET
                : PRIORITY_BUCKET;
    }

    @Override
    protected int getBossHitSfxId() {
        return Sonic3kSfx.BOSS_HIT.id;
    }

    @Override
    protected int getBossExplosionSfxId() {
        return Sonic3kSfx.EXPLODE.id;
    }

    @Override
    public boolean playingDefeat() {
        return state.defeated && endBossDefeatPhase < END_DEFEAT_WAIT_RESULTS_FLAG;
    }
}
