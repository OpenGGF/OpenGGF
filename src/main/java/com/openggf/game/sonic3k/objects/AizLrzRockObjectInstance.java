package com.openggf.game.sonic3k.objects;

import com.openggf.game.CharacterKey;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ShieldType;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.Direction;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;
import java.util.logging.Logger;

/**
 * Object 0x05 - AIZ/LRZ/EMZ Rock (Sonic 3 & Knuckles).
 */
public class AizLrzRockObjectInstance extends AbstractObjectInstance
        implements SolidObjectProvider, RomObjectCodePointerProvider,
        SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional, com.openggf.level.objects.homing.HomingTargetSource {

    private static final Logger LOG = Logger.getLogger(AizLrzRockObjectInstance.class.getName());

    private static final int[][] SIZE_TABLE = {
            {24, 39},
            {24, 23},
            {24, 15},
            {14, 15},
            {16, 40},
            {40, 16},
            {40, 16},
            {16, 32},
    };

    private static final int PUSH_RATE_PERIOD = 0x10;
    private static final int PUSH_MAX_DISTANCE = 0x40;

    private static final int BIT_BREAK_TOP = 0x01;
    private static final int BIT_PUSHABLE = 0x02;
    private static final int BIT_BREAK_SIDE = 0x04;
    private static final int BIT_BREAK_BOTTOM = 0x08;
    private static final int KNUCKLES_ONLY_STANDING_NIBBLE = 0x0F;
    private static final int SIDE_BREAK_SPEED_THRESHOLD = 0x480;
    private static final int GLIDE_ACTIVE = 1;
    private static final int GLIDE_FALLING = 2;

    private static final int DEBRIS_GRAVITY = 0x18;
    private static final int AIZ_DEBRIS_FIRST_FRAME = 3;
    private static final int AIZ_DEBRIS_LAST_FRAME = 6;

    // AIZLRZEMZRock_DebrisOffsets0 through AIZLRZEMZRock_DebrisOffsets7
    // (sonic3k.asm:44697-44747). LRZ adds a mapping byte to its offset pairs.
    private static final int[][][] DEBRIS_POSITIONS = {
            {{-8, -0x18}, {0x0B, -0x1C}, {-4, -0x0C}, {0x0C, -4},
             {-0x0C, 4}, {4, 0x0C}, {-0x0C, 0x1C}, {0x0C, 0x1C}},
            {{-4, -0x0C}, {0x0B, -0x0C}, {-4, -4}, {-0x0C, 0x0C}, {0x0C, 0x0C}},
            {{-4, -4}, {0x0C, -4}, {-0x0C, 4}, {0x0C, 4}},
            {{-8, -8}, {8, -8}, {-8, 0}, {8, 0}, {-8, 8}, {8, 8}},
    };

    private static final int[][] LRZ_TALL_DEBRIS_POSITIONS = {
            {0, 0x10, 6}, {0, 0, 7}, {-8, -0x10, 1}, {8, 0x20, 0}, {0, -0x18, 6}, {0, 0x1B, 7},
    };
    private static final int[][] LRZ_WIDE_DEBRIS_POSITIONS = {
            {8, 3, 7}, {-8, -5, 1}, {-0x10, 8, 1}, {-0x18, 0, 7}, {0, 0, 6}, {0x18, 0, 6},
    };
    private static final int[][] LRZ_TWO_PIECE_DEBRIS_POSITIONS = {
            {0, 0x10, 1}, {0, -0x10, 0},
    };

    private static final int[][][] DEBRIS_VELOCITIES = {
            {{-0x300, -0x300}, {-0x2C0, -0x280}, {-0x2C0, -0x280}, {-0x280, -0x200},
             {-0x280, -0x180}, {-0x240, -0x180}, {-0x240, -0x100}, {-0x200, -0x100}},
            {{-0x200, -0x200}, {0x200, -0x200}, {-0x100, -0x1E0},
             {-0x1B0, -0x1C0}, {0x1C0, -0x1C0}},
            {{-0x100, -0x200}, {0x100, -0x1E0}, {-0x1B0, -0x1C0}, {0x1C0, -0x1C0}},
            {{-0xB0, -0x1E0}, {0xB0, -0x1D0}, {-0x80, -0x200},
             {0x80, -0x1E0}, {-0xD8, -0x1C0}, {0xE0, -0x1C0}},
    };

    // AIZLRZEMZRock_DebrisVelocitiesRight0 (sonic3k.asm:44766-44774).
    private static final int[][] RIGHTWARD_DEBRIS_VELOCITIES = {
            {0x2C0, -0x280}, {0x300, -0x300}, {0x280, -0x200}, {0x2C0, -0x280},
            {0x240, -0x180}, {0x280, -0x180}, {0x200, -0x100}, {0x240, -0x100},
    };
    // AIZLRZEMZRock_DebrisVelocities5 (sonic3k.asm:44816-44822).
    private static final int[][] LRZ_WIDE_DEBRIS_VELOCITIES = {
            {0xC0, -0x1E0}, {-0x80, -0x1A0}, {-0xA0, -0x160}, {-0x100, -0x1E0},
            {0x40, -0x1C0}, {0x100, -0x1E0},
    };

    private enum ZoneVariant {
        AIZ1(Sonic3kObjectArtKeys.AIZ1_ROCK, 0, 1, 3),
        AIZ2(Sonic3kObjectArtKeys.AIZ2_ROCK, 0, 2, 3),
        LRZ1(Sonic3kObjectArtKeys.LRZ1_ROCK, 4, 2, 0),
        LRZ2(Sonic3kObjectArtKeys.LRZ2_ROCK, 0, 3, 0),
        UNKNOWN(null, 0, 0, 0);

        final String artKey;
        final int frameOffset;
        final int sheetPalette;
        final int debrisBaseFrame;

        ZoneVariant(String artKey, int frameOffset, int sheetPalette, int debrisBaseFrame) {
            this.artKey = artKey;
            this.frameOffset = frameOffset;
            this.sheetPalette = sheetPalette;
            this.debrisBaseFrame = debrisBaseFrame;
        }
    }

    private int baseX;
    private int baseY;
    private int currentX;
    private int currentY;
    private ZoneVariant variant;
    private int sizeIndex;
    private int behaviorBits;
    private boolean knucklesOnly;
    private boolean knucklesOnlyStanding;
    private int displayFrame;

    private int pushRateTimer;
    private int pushDistanceRemaining = PUSH_MAX_DISTANCE;

    private boolean breaking;
    private final SubpixelMotion.State debrisMotion = new SubpixelMotion.State(0, 0, 0, 0, 0, 0);
    private int debrisAnimationTimer;

    public AizLrzRockObjectInstance(ObjectSpawn spawn) {
        super(spawn, "AIZLRZRock");
        this.baseX = spawn.x();
        this.baseY = spawn.y();
        this.currentX = baseX;
        this.currentY = baseY;

        this.sizeIndex = (spawn.subtype() >> 4) & 0x07;
        int lowerNibble = spawn.subtype() & 0x0F;
        this.knucklesOnlyStanding = (lowerNibble == KNUCKLES_ONLY_STANDING_NIBBLE);
        this.behaviorBits = knucklesOnlyStanding ? 0 : lowerNibble;
        this.knucklesOnly = (spawn.subtype() & 0x80) != 0;

        this.variant = resolveVariant();
        this.displayFrame = sizeIndex + variant.frameOffset;
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity leader) {
        if (breaking) {
            updateDebris(isWithinSolidContactBounds());
            return;
        }

        SolidCheckpointBatch batch = checkpointAll();
        for (var entry : batch.perPlayer().entrySet()) {
            if (!(entry.getKey() instanceof AbstractPlayableSprite player)) {
                continue;
            }
            PlayerSolidContactResult contact = entry.getValue();
            if ((behaviorBits & BIT_BREAK_BOTTOM) != 0 && contact.kind() == ContactKind.BOTTOM) {
                // AIZLRZEMZRock_CheckP2VerticalBreak (sonic3k.asm:44401-44406)
                // restores the striking player's own upward speed.
                player.setYSpeed(contact.preContact().ySpeed());
                breakRock(batch, defaultDebrisVelocities());
                return;
            }
            if ((behaviorBits & BIT_PUSHABLE) != 0) {
                handlePush(player, contact);
            }
            if ((behaviorBits & BIT_BREAK_SIDE) != 0
                    && (contact.kind() == ContactKind.SIDE || contact.pushingNow())
                    && canSideBreak(player, player == leader, contact)) {
                breakFromSide(player, contact.preContact(), batch);
                return;
            }
        }

        if (bounceStandingPlayers(leader, batch)) {
            breakRock(batch, defaultDebrisVelocities());
        } else {
            updateDynamicSpawn(currentX, currentY);
        }
    }

    private boolean bounceStandingPlayers(PlayableEntity leader, SolidCheckpointBatch batch) {
        if (!knucklesOnlyStanding && (behaviorBits & BIT_BREAK_TOP) == 0) {
            return false;
        }
        // AIZLRZEMZRock_MainSolid (sonic3k.asm:43961-43975) saves each animation
        // before landing can reset it. AIZLRZEMZRock_BreakFromStanding
        // (sonic3k.asm:44006-44013) tests both riders independently.
        boolean bounced = false;
        for (var entry : batch.perPlayer().entrySet()) {
            if (!(entry.getKey() instanceof AbstractPlayableSprite rider)) {
                continue;
            }
            // AIZLRZEMZRock_CheckKnucklesStanding (sonic3k.asm:44453-44461)
            // requires Player_1 himself to be standing on the rock.
            PlayerSolidContactResult contact = entry.getValue();
            boolean canBreak = knucklesOnlyStanding
                    ? rider == leader && S3kRuntimeStates.touchingKnuckles(services(), rider, true)
                    : contact.preContact().animationId() == Sonic3kAnimationIds.ROLL.id();
            if (!canBreak || !isStandingOnRock(rider, contact)) {
                continue;
            }

            // AIZLRZEMZRock_SetRollBounce (sonic3k.asm:44038-44049) writes the
            // rolling radii directly, keeping the rider's centre fixed.
            rider.setRollingFlagPreserveRadii(true);
            rider.applyCustomRadii(7, 14);
            rider.setAnimationId(Sonic3kAnimationIds.ROLL);
            rider.setYSpeed((short) -0x300);
            bounced = true;
        }
        return bounced;
    }

    private boolean canSideBreak(AbstractPlayableSprite player, boolean primary, PlayerSolidContactResult contact) {
        // AIZLRZEMZRock_CheckP1PushBreak (sonic3k.asm:44194-44205) and
        // AIZLRZEMZRock_CheckP2PushBreak (sonic3k.asm:44247-44257) both test character_id.
        boolean knuckles = S3kRuntimeStates.touchingKnuckles(services(), player, false);
        if (knucklesOnly) {
            return knuckles;
        }
        if (knuckles) {
            return true;
        }
        // AIZLRZEMZRock_CheckP1PushConditions (sonic3k.asm:44207-44215)
        // reads Super_Sonic_Knux_flag. Knuckles already qualifies above, and
        // Tails_Transform (sonic3k.asm:28712-28722) sets the separate Super_Tails_flag.
        if (primary && CharacterKey.SONIC.equals(player.characterKey()) && player.isSuperSonic()) {
            return true;
        }
        // AIZLRZEMZRock_CheckP1RollSpeed (sonic3k.asm:44217-44226) tests
        // the animation and saved velocity, independently of the rolling bit.
        if (contact.preContact().animationId() != Sonic3kAnimationIds.ROLL.id()
                || Math.abs(contact.preContact().xSpeed()) < SIDE_BREAK_SPEED_THRESHOLD) {
            return false;
        }
        if (player.getShieldType() == ShieldType.FIRE) {
            return true;
        }
        // Homing-attack mutator: the strike arrives as if spindashed in, so it is a ground push.
        return contact.pushingNow()
                || com.openggf.game.mutators.HomingAttackRuntime.striking(services().worldSession(), player);
    }

    private void breakFromSide(AbstractPlayableSprite player, PreContactState before, SolidCheckpointBatch batch) {
        if (before.rolling()) {
            enterRollingLaunch(player);
        }
        player.setXSpeed(before.xSpeed());
        int playerX = player.getCentreX();
        if (playerX < currentX) {
            player.setCentreXPreserveSubpixel((short) (playerX - 4));
        } else {
            player.setCentreXPreserveSubpixel((short) (playerX + 4));
        }
        player.setGSpeed(player.getXSpeed());
        player.setPushing(false);
        // AIZLRZEMZRock_SetPushDebrisDirection (sonic3k.asm:44291-44303)
        // ends an active glide after restoring X speed. The player's animation
        // has already run, so this dispatch leaves the glide's mapping intact.
        if (CharacterKey.KNUCKLES.equals(player.characterKey()) && player.getDoubleJumpFlag() == GLIDE_ACTIVE) {
            player.setDoubleJumpFlag(GLIDE_FALLING);
            player.setAnimationId(Sonic3kAnimationIds.GLIDE_DROP);
            player.setForcedAnimationId(Sonic3kAnimationIds.GLIDE_DROP);
            player.setAbilityMappingFrameControl(false);
            player.setDirection(player.getXSpeed() < 0 ? Direction.LEFT : Direction.RIGHT);
        }
        // AIZLRZEMZRock_BreakFromPush chooses its velocity bank after the
        // initial +4 to the player's centre, before the possible -8 correction.
        // (sonic3k.asm:44278-44289).
        breakRock(batch, playerX + 4 <= currentX ? RIGHTWARD_DEBRIS_VELOCITIES : DEBRIS_VELOCITIES[0]);
    }

    private void enterRollingLaunch(AbstractPlayableSprite player) {
        boolean wasRolling = player.getRolling();
        short centreY = player.getCentreY();
        player.setRolling(true);
        if (!wasRolling) {
            // ROM keeps y_pos fixed when the rock forces roll status and radii.
            // Preserve the current centre Y instead of using the normal
            // "feet planted" roll transition.
            player.setCentreYPreserveSubpixel(centreY);
        }
    }

    @Override
    public boolean isSolidFor(PlayableEntity player) {
        return !breaking;
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        // DebrisMain owns retirement via the previous draw sign. The ordinary
        // rock's placement range tail would clear the still-set respawn bit.
        return breaking;
    }

    @Override
    public SolidObjectParams getSolidParams() {
        int idx = Math.clamp(sizeIndex, 0, SIZE_TABLE.length - 1);
        int halfWidth = SIZE_TABLE[idx][0];
        int halfHeight = SIZE_TABLE[idx][1];
        return SolidObjectParams.of(halfWidth + 0x0B, halfHeight, halfHeight + 1);
    }

    @Override
    public int getOnScreenHalfWidth() {
        if (breaking) return isLavaReef() ? 0x20 : 0x18;
        // Render_Sprites builds the on-screen flag from the object's own
        // width_pixels/height_pixels bytes (sonic3k.asm:36387-36410), and
        // Obj_AIZLRZEMZRock (sonic3k.asm:43883-43894) takes both from
        // AIZLRZEMZRock_SizeData (sonic3k.asm:43872-43880) by size index. The
        // shared 16-px default is wrong for every rock size: it widens the
        // horizontal gate for the $18/$28-wide entries and, worse, keeps the
        // $F-tall entries "on screen" one frame past the ROM, because the
        // vertical test is y_pos >= camera_y - height_pixels. That extra frame
        // leaves the rock solid for one pass after the camera has scrolled off
        // its bottom edge, so SolidObject_cont still runs its side push
        // (sonic3k.asm:41436-41438 gates that path on render_flags bit 7).
        return SIZE_TABLE[Math.clamp(sizeIndex, 0, SIZE_TABLE.length - 1)][0];
    }

    @Override
    public int getOnScreenHalfHeight() {
        // height_pixels from the same AIZLRZEMZRock_SizeData entry
        // (sonic3k.asm:43892-43894); see getOnScreenHalfWidth.
        return SIZE_TABLE[Math.clamp(sizeIndex, 0, SIZE_TABLE.length - 1)][1];
    }

    @Override
    public int getBalanceWidthPixels() {
        // Obj_AIZLRZEMZRock (sonic3k.asm:43883-43894) stores the unpadded
        // width for Tails' balance window (sonic3k.asm:27860-27872).
        // AIZLRZEMZRock_MainSolid (sonic3k.asm:43961-43975) adds $B for collision.
        return SIZE_TABLE[Math.clamp(sizeIndex, 0, SIZE_TABLE.length - 1)][0];
    }

    @Override
    public boolean usesInstanceSolidStateLatchKey() {
        // The pushing bits live in this SST's status byte. SolidObjectFull sets
        // them at loc_1E06E (sonic3k.asm:41533-41545); AIZLRZEMZRock_UpdatePlayerPushOffset
        // then moves the rock one pixel in the same SST (44513-44539). The next
        // miss must still find the bit for loc_1E0A2 / sub_1E0C2 (41557-41577),
        // so the rebuilt display spawn must not orphan it.
        return true;
    }

    @Override
    public boolean preservesNativePushLatchAcrossSkippedSolidCheckpoints() {
        // SolidObjectFull skips offscreen Player_2 (sonic3k.asm:41045-41054).
        // Once P2 is visible, loc_1DF88 (sonic3k.asm:41435-41438) reaches the
        // miss tail even for an offscreen rock. loc_1E0A2 / sub_1E0C2
        // (sonic3k.asm:41557-41577) release the rock's latch and publish the
        // animation word even if the player already cleared Status_Push.
        return true;
    }

    @Override
    public boolean usesInclusiveRightEdge() {
        // For a new contact, SolidObjectFull_1P (sonic3k.asm:41061-41063)
        // reaches SolidObject_cont (sonic3k.asm:41439-41446). Its unsigned
        // "bhi" admits equality at the right edge, so loc_1E06E
        // (sonic3k.asm:41533-41545) can restore Status_Push at zero distance.
        return true;
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    @Override
    public int getPriorityBucket() {
        // AIZLRZEMZRock_InitDebrisPiece and InitLRZDebrisPiece set priority $80.
        return RenderPriority.fromS3kWord(breaking ? 0x80 : 0x200);
    }

    @Override
    public boolean isHighPriority() {
        return breaking;
    }

    @Override
    public int romObjectCodePointerHighWord() {
        // The intact AIZ/LRZ rock routines live in ROM bank $0001. S3K
        // sub_13EFC copies word 0 of the stood-on SST into Tails_CPU_interact.
        return 0x0001;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed() || variant.artKey == null) {
            return;
        }

        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }

        boolean hFlip = (spawn.renderFlags() & 0x1) != 0;
        boolean vFlip = (spawn.renderFlags() & 0x2) != 0;

        PatternSpriteRenderer renderer = renderManager.getRenderer(variant.artKey);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(displayFrame, currentX, currentY, hFlip, vFlip);
        }
    }

    private void breakRock(SolidCheckpointBatch batch, int[][] velocities) {
        boolean wasVisible = isWithinSolidContactBounds();
        breaking = true;
        releaseStandingParticipants(batch);

        if (wasVisible) {
            services().playSfx(Sonic3kSfx.COLLAPSE.id);
        }
        if (variant.artKey == null) {
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }

        boolean lavaReef = isLavaReef();
        int layout = debrisLayout();
        int[][] positions = switch (layout) {
            case 4 -> LRZ_TALL_DEBRIS_POSITIONS;
            case 5, 6 -> LRZ_WIDE_DEBRIS_POSITIONS;
            case 7 -> LRZ_TWO_PIECE_DEBRIS_POSITIONS;
            default -> DEBRIS_POSITIONS[layout];
        };
        if (services().objectManager() != null) {
            for (int index = 1; index < positions.length; index++) {
                int[] piece = positions[index];
                int[] velocity = velocities[index];
                int frame = debrisFrame(piece, index);
                ObjectSpawn childSpawn = new ObjectSpawn(currentX + piece[0], currentY + piece[1],
                        0, 0, spawn.renderFlags(), false, 0);
                var child = spawnChild(() ->
                        new RockDebrisChild(childSpawn, velocity[0], velocity[1], frame, variant.artKey));
                if (child.getSlotIndex() < 0) break;
            }
        }

        // The first fragment keeps a1=a0, including the placed SST's respawn_addr
        // (AIZLRZEMZRock_SpawnDebrisPieces, sonic3k.asm:44561-44611, and
        // AIZLRZEMZRock_SpawnLRZDebrisPieces, 44632-44680). A special-stage entry
        // can still clear that address's live bit through Clear_SpriteRingMem
        // (37988-38002) while this slot contains the fragment.
        int[] root = positions[0];
        debrisMotion.x = currentX + root[0];
        debrisMotion.y = currentY + root[1];
        debrisMotion.xVel = velocities[0][0];
        debrisMotion.yVel = velocities[0][1];
        displayFrame = debrisFrame(root, 0);
        debrisAnimationTimer = lavaReef ? 7 : 0;
        updateDebris(wasVisible);
    }

    private void updateDebris(boolean wasVisible) {
        if (--debrisAnimationTimer < 0) {
            if (isLavaReef()) {
                debrisAnimationTimer = 7;
                displayFrame = (displayFrame & ~3) | ((displayFrame + 1) & 3);
            } else {
                debrisAnimationTimer = 2;
                displayFrame = displayFrame == AIZ_DEBRIS_LAST_FRAME ? AIZ_DEBRIS_FIRST_FRAME : displayFrame + 1;
            }
        }
        SubpixelMotion.moveSprite(debrisMotion, DEBRIS_GRAVITY);
        currentX = debrisMotion.x;
        currentY = debrisMotion.y;
        if (!wasVisible) {
            // loc_1BA64 set bit 7 when the rock loaded (sonic3k.asm:37874-37887).
            // AIZLRZEMZRock_MoveDebris / MoveLRZDebris (44088-44118) jump to
            // Delete_Current_Sprite (36148-36164), which clears the SST only.
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    private boolean isLavaReef() {
        return variant == ZoneVariant.LRZ1 || variant == ZoneVariant.LRZ2;
    }

    private int debrisLayout() {
        return isLavaReef() ? sizeIndex : Math.min(sizeIndex, 3);
    }

    private int[][] defaultDebrisVelocities() {
        int layout = debrisLayout();
        if (layout < DEBRIS_VELOCITIES.length) return DEBRIS_VELOCITIES[layout];
        return layout == 5 || layout == 6 ? LRZ_WIDE_DEBRIS_VELOCITIES : DEBRIS_VELOCITIES[0];
    }

    private int debrisFrame(int[] piece, int index) {
        if (!isLavaReef()) return AIZ_DEBRIS_FIRST_FRAME + index % 4;
        return piece.length == 3 ? piece[2] : variant.debrisBaseFrame + index % 4;
    }

    private boolean isStandingOnRock(PlayableEntity player, PlayerSolidContactResult contact) {
        // SolidObjectFull (sonic3k.asm:41045-41054) skips offscreen Player_2.
        // AIZLRZEMZRock_CheckStandBreak (sonic3k.asm:43980-43985) still reads
        // this rock's standing bit, which can survive that skipped contact.
        if (contact.standingNow()) {
            return true;
        }
        var manager = services().objectManager();
        return manager != null && manager.hasObjectStandingBit(player, this);
    }

    private void releaseStandingParticipants(SolidCheckpointBatch batch) {
        var manager = services().objectManager();
        for (var entry : batch.perPlayer().entrySet()) {
            PlayableEntity rider = entry.getKey();
            if (!isStandingOnRock(rider, entry.getValue())) {
                continue;
            }
            rider.setAir(true);
            rider.setOnObject(false);
            if (manager != null) {
                manager.releaseRidingObject(rider, this);
            }
        }
    }

    private void handlePush(AbstractPlayableSprite player, PlayerSolidContactResult result) {
        // AIZLRZEMZRock_UpdatePlayerPushOffset (sonic3k.asm:44513-44519)
        // requires both the rock's pushing bit and the same player's saved
        // Status_Push. A first push by P2 cannot advance P1's push.
        if (!result.pushingNow() || !result.pushingLastFrame()
                || !result.preContact().pushing()) {
            return;
        }

        int playerX = player.getCentreX();
        if (currentX >= playerX) {
            return;
        }

        pushRateTimer--;
        if (pushRateTimer >= 0) {
            return;
        }
        pushRateTimer = PUSH_RATE_PERIOD;

        if (pushDistanceRemaining <= 0) {
            return;
        }
        pushDistanceRemaining--;
        currentX--;
        // AIZLRZEMZRock_UpdatePlayerPushOffset (sonic3k.asm:44513-44529)
        // moves both integer positions, preserving each X fraction.
        NativePositionOps.addXPosPreserveSubpixel(player, -1);
        int halfHeight = SIZE_TABLE[Math.clamp(sizeIndex, 0, SIZE_TABLE.length - 1)][1];
        TerrainCheckResult floor = ObjectTerrainUtils.checkFloorDist(currentX, currentY, halfHeight);
        if (floor.foundSurface()) {
            // Add the floor distance even when the adjacent floor is lower.
            currentY += floor.distance();
        }
    }

    private ZoneVariant resolveVariant() {
        try {
            int zone = services().romZoneId();
            int act = services().currentAct();
            if (zone == Sonic3kZoneIds.ZONE_AIZ) {
                return act == 0 ? ZoneVariant.AIZ1 : ZoneVariant.AIZ2;
            }
            if (zone == Sonic3kZoneIds.ZONE_LRZ) {
                return act == 0 ? ZoneVariant.LRZ1 : ZoneVariant.LRZ2;
            }
        } catch (Exception e) {
            LOG.fine("Could not resolve zone variant: " + e.getMessage());
        }
        return ZoneVariant.UNKNOWN;
    }

    /** Homing: a breakable rock; Knuckles-only rocks stay his. Native contact decides the break. */
    @Override public com.openggf.level.objects.homing.HomingTarget homingTarget(com.openggf.game.PlayableEntity player) {
        if (breaking || knucklesOnly && !com.openggf.level.objects.HomingTargets.knuckles(player)) return null;
        return com.openggf.level.objects.HomingTargets.at(this, com.openggf.level.objects.homing.HomingTargetKind.BREAKABLE);
    }
}
