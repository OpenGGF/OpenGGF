package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.audio.GameSound;
import com.openggf.level.objects.ObjectAnimationState;
import com.openggf.level.objects.SpringHelper;
import com.openggf.level.objects.SpringBounceHelper;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SlopedSolidProvider;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectListener;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.SolidRoutineProfile;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.game.GroundMode;
import com.openggf.physics.Direction;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Object 0x07 - Spring (Sonic 3 &amp; Knuckles).
 * <p>
 * ROM reference: sonic3k.asm Obj_Spring (lines 47500-48400).
 * Nearly identical to S2 Obj41 with these S3K-specific differences:
 * <ul>
 *   <li>Down spring velocity cap: red down springs cap at $D00 (not $1000)</li>
 *   <li>Horizontal approach detection zone (±$28 x, ±$18 y)</li>
 *   <li>Reverse gravity support (DEZ gravity-flip)</li>
 *   <li>Art loaded from level patterns (ArtTile_SpikesSprings offsets)</li>
 * </ul>
 * <p>
 * Subtype encoding (identical to S2):
 * <ul>
 *   <li>Bits 4-6: Direction (shifted &gt;&gt;3 &amp; 0xE): 0=Up, 2=Horiz, 4=Down, 6=DiagUp, 8=DiagDown</li>
 *   <li>Bit 1: Strength (0=red/-$1000, 1=yellow/-$A00)</li>
 *   <li>Bits 2-3: Plane switch (00=none, 01=path A, 10=path B)</li>
 *   <li>Bit 0: Corkscrew flip flag</li>
 *   <li>Bit 7: Kill opposite velocity</li>
 * </ul>
 */
public class Sonic3kSpringObjectInstance extends AbstractObjectInstance
        implements SolidObjectProvider, SolidObjectListener, SlopedSolidProvider, SpawnRewindRecreatable,
        RomObjectCodePointerProvider, com.openggf.level.objects.RomWorldPositionedObject,
        ObjectVisualFacing.PlacementSource {

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        updateDynamicSpawn((getX() + offsetX) & 0xFFFF, (getY() + offsetY) & 0xFFFF);
    }

    @Override
    public ObjectVisualFacing.Basis nativeFacing() {
        // sub_23190/sub_2350A negate the negative spring power only for an
        // unmirrored horizontal/diagonal launch. Gravity swaps vertical variants,
        // not logical X direction; bounce poses remain relative to this owner.
        return switch (springType) {
            case TYPE_HORIZONTAL, TYPE_DIAGONAL_UP, TYPE_DIAGONAL_DOWN -> isFlippedHorizontal()
                    ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
            default -> ObjectVisualFacing.Basis.NON_DIRECTIONAL;
        };
    }

    @Override
    public int initialPlacementFlags(com.openggf.level.objects.ObjectVisualFacing.Basis facing, int sourceFlags) {
        if (nativeFacing() == ObjectVisualFacing.Basis.NON_DIRECTIONAL) return sourceFlags;
        return facing == com.openggf.level.objects.ObjectVisualFacing.Basis.LEFT ? sourceFlags | 1 : sourceFlags & ~1;
    }

    // Obj_Spring's routine pointer is $00023050 in the locked-on ROM. S3K's
    // sidekick off-screen watchdog compares word 0 of this pointer against its
    // prior stood-on-object latch (sub_13EFC, sonic3k.asm:26856-26873).
    private static final int ROM_CODE_POINTER_HIGH_WORD = 0x0002;

    // Subtype constants (shifted >> 3 & 0xE) - matches ROM Obj_Spring index
    private static final int TYPE_UP = 0;
    private static final int TYPE_HORIZONTAL = 2;
    private static final int TYPE_DOWN = 4;
    private static final int TYPE_DIAGONAL_UP = 6;
    private static final int TYPE_DIAGONAL_DOWN = 8;

    // Diagonal slope data (from sonic3k.asm Obj_Spring_DiagHeightMap)
    private static final byte[] SLOPE_DIAG_UP = {
            0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x10,
            0x10, 0x10, 0x10, 0x10, 0x0E, 0x0C, 0x0A, 0x08,
            0x06, 0x04, 0x02, 0x00, (byte) 0xFE, (byte) 0xFC, (byte) 0xFC, (byte) 0xFC,
            (byte) 0xFC, (byte) 0xFC, (byte) 0xFC, (byte) 0xFC
    };
    private static final byte[] SLOPE_DIAG_DOWN = {
            (byte) 0xF4, (byte) 0xF0, (byte) 0xF0, (byte) 0xF0,
            (byte) 0xF0, (byte) 0xF0, (byte) 0xF0, (byte) 0xF0,
            (byte) 0xF0, (byte) 0xF0, (byte) 0xF0, (byte) 0xF0,
            (byte) 0xF2, (byte) 0xF4, (byte) 0xF6, (byte) 0xF8,
            (byte) 0xFA, (byte) 0xFC, (byte) 0xFE, 0x00,
            0x02, 0x04, 0x04, 0x04,
            0x04, 0x04, 0x04, 0x04
    };

    // Per-variant animation IDs (0-based within each variant's 3-frame sheet)
    private static final int ANIM_IDLE = 0;
    private static final int ANIM_TRIGGERED = 1;

    // Horizontal approach detection zone (sonic3k.asm sub_2326C)
    private static final int HORIZ_DETECT_X = 0x28;
    private static final int HORIZ_DETECT_Y = 0x18;

    private int springType;
    private boolean redSpring;
    private final ObjectAnimationState animationState;
    private int mappingFrame;
    private boolean initialized;
    /** True only for the execution that ports {@code Obj_Spring} initialization. */
    private boolean nativeInitExecutionPending = true;
    /** Keeps the compatibility solid checkpoint inert during that init execution. */
    private boolean nativeInitExecutedThisFrame;
    private final Set<AbstractPlayableSprite> proactiveTriggeredThisUpdate =
            Collections.newSetFromMap(new IdentityHashMap<>());

    public Sonic3kSpringObjectInstance(ObjectSpawn spawn) {
        super(spawn, "Spring");
        this.redSpring = (spawn.subtype() & 0x02) == 0;

        // Base type from subtype bits (gravity swap deferred to ensureInitialized)
        this.springType = (spawn.subtype() >> 3) & 0xE;

        this.mappingFrame = 0;
        this.animationState = new ObjectAnimationState(buildAnimationSet(), ANIM_IDLE, 0);
    }

    @Override
    public int romObjectCodePointerHighWord() {
        // Obj_Spring installs variants in the $00022xxx-$00023xxx range, so
        // word 0 of its SST code pointer is $0002. S3K sub_13EFC compares this
        // word against Tails_CPU_interact when CPU Tails stands off-screen
        // (docs/skdisasm/sonic3k.asm:47540-47580,26856-26883).
        return ROM_CODE_POINTER_HIGH_WORD;
    }

    @Override
    public void onSolidContact(PlayableEntity playerEntity, SolidContact contact, int frameCounter) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        if (player == null) {
            return;
        }

        if (springType == TYPE_DIAGONAL_UP) {
            if (!contact.standing()) {
                return;
            }
            if (!isPlayerOnUpDiagonalSpringLaunchSide(player)) {
                return;
            }
            applyDiagonalSpring(player, true);
            return;
        }

        if (springType == TYPE_DIAGONAL_DOWN) {
            if (!contact.touchBottom()) {
                return;
            }
            applyDiagonalSpring(player, false);
            return;
        }

        if (springType == TYPE_HORIZONTAL) {
            if (!contact.touchSide() || !isPlayerOnHorizontalSpringActiveSide(player)) {
                return;
            }
            applyHorizontalSpring(player);
            return;
        }

        if (springType == TYPE_DOWN) {
            if (!contact.touchBottom()) {
                return;
            }
            applyDownSpring(player);
            return;
        }

        // Default: Up spring
        if (!contact.standing()) {
            return;
        }
        applyUpSpring(player);
    }

    /**
     * ROM: Obj_Spring_Up (sonic3k.asm)
     * - addq.w #8,y_pos(a1)
     * - move.w objoff_30(a0),y_vel(a1) [negative = up]
     * - bset #1,status(a1)             ; Status_InAir
     * - bclr #3,status(a1)             ; Status_OnObj (sonic3k.asm:47763-47764,
     *                                    s2.asm:33732-33733, s1disasm/_incObj/41 Springs.asm:88-89)
     */
    private void applyUpSpring(AbstractPlayableSprite player) {
        // ROM updates y_pos (centre coordinate) with a word-sized add, so preserve y_sub.
        // sub_22F98 follows it with subi.w #2*8 under Reverse_gravity_flag
        // (sonic3k.asm:47760-47766), a net -8.
        player.setCentreYPreserveSubpixel((short) (player.getCentreY()
                + com.openggf.physics.ReverseGravity.mirrorYDelta(isReverseGravityActive(player), 8)));
        player.setYSpeed((short) modifiedStrength(player, getStrength(), false));
        player.setAir(true);
        // ROM sub_22F98 clears jumping(a1) after the spring overwrites y_vel;
        // release input must not apply Sonic_JumpHeight's variable-height cap
        // to an object-owned launch (sonic3k.asm:47760-47766).
        player.setJumping(false);
        // sub_22F98 writes routine=2 unconditionally, returning even a hurt
        // player (routine=4) to the normal control path for the spring launch
        // (sonic3k.asm:47760-47769).
        player.setHurt(false);
        // ROM sub_22F98 (sonic3k.asm:47763-47764) bclr #Status_OnObj after
        // bset #Status_InAir. SolidObjectFull2_1P just landed the player on the
        // spring (set OnObj=1); sub_22F98 immediately clears it as the player
        // launches off. Without this clear, OnObj remains true into subsequent
        // frames where ROM has it cleared, biasing Tails CPU follow-steering at
        // loc_13DA6 (sonic3k.asm:26730) which reads the leader's Status_OnObj.
        player.setOnObject(false);
        // ROM sub_22F98 unconditionally writes routine(a1)=2 after launching
        // the player (sonic3k.asm:47767-47773). If routine was 4 (hurt), this
        // immediately restores normal control and air/water processing.
        player.setHurt(false);

        // ROM: sub_22F98 line 47729-47731 - if bit 7 set, clear x velocity
        if ((spawn.subtype() & 0x80) != 0) {
            player.setXSpeed((short) 0);
        }

        player.recordMgzTopPlatformSpringHandoff(player.getXSpeed(), player.getYSpeed());
        player.setSpringing(SpringBounceHelper.CONTROL_LOCK_FRAMES);
        // sub_22F98 replaces the falling anim with Spring or the subtype's
        // Walk/flip (sonic3k.asm:47759-47794) even while InAir remains set.
        if (player.getForcedAnimationId() == Sonic3kAnimationIds.HURT_FALL.id()) {
            player.setForcedAnimationId(-1);
        }
        trigger(player);
    }

    /**
     * ROM: Obj_Spring_Down
     * S3K-specific: red down springs cap at $D00 instead of $1000.
     */
    private void applyDownSpring(AbstractPlayableSprite player) {
        // ROM updates y_pos (centre coordinate) with a word-sized subtract, so preserve y_sub.
        // sub_233CA follows it with addi.w #2*8 under Reverse_gravity_flag
        // (sonic3k.asm:48133-48138), a net +8.
        player.setCentreYPreserveSubpixel((short) (player.getCentreY()
                + com.openggf.physics.ReverseGravity.mirrorYDelta(isReverseGravityActive(player), -8)));

        // ROM negates strength for down springs (positive = down)
        int yVel = -getStrength();
        // S3K-specific: red down spring velocity cap at $D00
        if (yVel == -SpringBounceHelper.STRENGTH_RED) {
            yVel = 0x0D00;
        }
        yVel = modifiedStrength(player, yVel, true);
        player.setYSpeed((short) yVel);

        player.setAir(true);
        // sub_233CA clears jumping for the same object-owned launch contract
        // as the up spring (sonic3k.asm:48179-48182).
        player.setJumping(false);
        // sub_233CA writes routine=2 after clearing the launch status bits
        // (sonic3k.asm:48179-48183).
        player.setHurt(false);
        // ROM sub_233CA (sonic3k.asm:48179-48180) bclr #Status_OnObj after
        // bset #Status_InAir; mirrors sub_22F98 for the down-spring trigger.
        player.setOnObject(false);
        // ROM sub_233CA writes routine(a1)=2 after its airborne state writes
        // (sonic3k.asm:48183-48188), ending an active hurt routine immediately.
        player.setHurt(false);

        // ROM: sub_233CA line 48103-48105 - if bit 7 set, clear x velocity
        if ((spawn.subtype() & 0x80) != 0) {
            player.setXSpeed((short) 0);
        }

        player.recordMgzTopPlatformSpringHandoff(player.getXSpeed(), player.getYSpeed());
        // sub_233CA's tail loc_2346C clears double_jump_flag (sonic3k.asm:48183-48188).
        // sub_22F98 (up) and the diagonal tails do not write it.
        player.setDoubleJumpFlag(0);
        player.setSpringing(SpringBounceHelper.CONTROL_LOCK_FRAMES);
        trigger(player);
    }

    /**
     * ROM: Obj_Spring_Horizontal (sonic3k.asm)
     * - move.w objoff_30(a0),x_vel(a1) [starts negative]
     * - addq.w #8,x_pos(a1) / subi.w #$10 if not flipped
     * - Sets gSpeed = x_vel, control lock 15 frames
     * - Does NOT set airborne
     */
    private void applyHorizontalSpring(AbstractPlayableSprite player) {
        boolean wasAirborne = player.getAir();
        int strength = modifiedStrength(player, getStrength(), false); // starts negative
        boolean flipped = isFlippedHorizontal();

        // ROM updates x_pos (centre coordinate) with word-sized add/sub, so preserve x_sub.
        int newX = player.getCentreX() + 8;
        Direction dir = Direction.RIGHT;

        if (!flipped) {
            newX -= 16;
            strength = -strength; // now positive (right)
        } else {
            dir = Direction.LEFT;
        }

        player.setCentreXPreserveSubpixel((short) newX);
        player.setXSpeed((short) strength);
        player.setDirection(dir);
        // ROM sub_23190 updates x_vel/ground_vel and lock state but never
        // clears Status_InAir (docs/skdisasm/sonic3k.asm:47811-47855,
        // 47829-47864). Keep airborne side contacts airborne; only the
        // grounded/proactive sub_2326C path is known to arrive with Status_InAir
        // already clear (sonic3k.asm:47997-48064).
        if (!wasAirborne) {
            player.setAir(false);
            player.setGroundMode(GroundMode.GROUND);
        }

        // ROM: Horizontal springs set gSpeed = x_vel, stay grounded
        player.setGSpeed((short) strength);

        // ROM: If bit 7 set, clear Y velocity
        if ((spawn.subtype() & 0x80) != 0) {
            player.setYSpeed((short) 0);
        }

        player.recordMgzTopPlatformSpringHandoff(player.getXSpeed(), player.getYSpeed());
        // ROM: move.w #$F,$32(a1) - lock player control while grounded.
        player.setMoveLockTimer(SpringBounceHelper.CONTROL_LOCK_FRAMES);
        // sub_23190's launch tail loc_2324C clears double_jump_flag
        // (sonic3k.asm:47989-47993), ending a Knuckles glide or glide fall and a
        // Tails flight on the launch frame.
        player.setDoubleJumpFlag(0);

        trigger(player);
    }

    /**
     * ROM: sub_2350A - Diagonal springs apply both X and Y velocity.
     * Also nudges player position by ±6px to separate from the spring surface.
     * ROM: addq.w #6,y_pos(a1) / addq.w #6,x_pos(a1) / [subi.w #12 if not flipped]
     */
    private void applyDiagonalSpring(AbstractPlayableSprite player, boolean up) {
        int strength = modifiedStrength(player, getStrength(), false); // negative base; both axes retain the diagonal cap
        boolean flipped = isFlippedHorizontal();

        int newY = player.getCentreY() + (up ? 6 : -6);
        int newX = player.getCentreX() + 6;
        if (!flipped) {
            newX -= 12;
        }
        player.setCentreXPreserveSubpixel((short) newX);
        player.setCentreYPreserveSubpixel((short) newY);

        int xStrength = flipped ? strength : -strength;
        int yStrength = up ? strength : -strength;

        player.setXSpeed((short) xStrength);
        player.setYSpeed((short) yStrength);
        player.setDirection(xStrength < 0 ? Direction.LEFT : Direction.RIGHT);
        player.setAir(true);
        // Both diagonal trigger tails clear jumping before returning to player
        // control (sonic3k.asm:48253-48257,48344-48348).
        player.setJumping(false);
        // Both diagonal launch tails write routine=2, matching the vertical
        // spring contract for a player that arrived in the hurt routine
        // (sonic3k.asm:48253-48257,48344-48348).
        player.setHurt(false);
        // ROM sub_234E6 (sonic3k.asm:48253-48254) bclr #Status_OnObj after
        // bset #Status_InAir for diagonal-up/down springs. It writes
        // x_vel/y_vel but leaves ground_vel untouched unless subtype bit 0
        // takes the flip path (sonic3k.asm:48240-48257, 48265-48281).
        player.setOnObject(false);
        // ROM's up- and down-diagonal tails both write routine(a1)=2 after
        // launching the player (sonic3k.asm:48258-48262, 48346-48350), so
        // diagonal springs also end hurt routine 4.
        player.setHurt(false);
        player.recordMgzTopPlatformSpringHandoff(player.getXSpeed(), player.getYSpeed());
        player.setSpringing(SpringBounceHelper.CONTROL_LOCK_FRAMES);

        trigger(player);
    }

    private void trigger(AbstractPlayableSprite player) {
        animationState.setAnimId(ANIM_TRIGGERED);
        // sub_23190 (sonic3k.asm:47935-47937) and loc_2350A
        // (sonic3k.asm:48244-48246) write both anim and prev_anim, restarting
        // even a retrigger before the idle script has dispatched.
        animationState.resetFrameIndex();

        int subtype = spawn.subtype();

        // ROM: Animation handling varies by spring type
        if (springType == TYPE_HORIZONTAL) {
            // ROM: Horizontal springs use Walk animation unless rolling
            if (!player.getRolling()) {
                player.setAnimationId(Sonic3kAnimationIds.WALK);
                // loc_231BE writes anim(a1)=0 (sonic3k.asm:47946-47951) over the
                // single anim byte. The engine holds Knuckles' glide and glide-drop
                // poses as a forced animation and raw frames, so release them here;
                // loc_2324C has already ended the glide state that owned them.
                releaseGlideAnimation(player);
            }
            // ROM sub_23190's launch tail clears BOTH p1_pushing_bit and
            // p2_pushing_bit on the spring, unconditionally, before clearing the
            // launched character's own Status_Push
            // (docs/skdisasm/sonic3k.asm:47990-47992).
            services().objectManager().solidContacts().releaseObjectPushLatchForAllPlayers(this);
            player.setPushing(false);
        } else if (springType == TYPE_UP || springType == TYPE_DIAGONAL_UP) {
            player.setAnimationId(Sonic3kAnimationIds.SPRING);
        }

        // ROM: If bit 0 set, override to Walk animation with flip/twirl effect
        if ((subtype & 0x01) != 0) {
            player.setAnimationId(Sonic3kAnimationIds.WALK);
            if (springType == TYPE_HORIZONTAL || springType == TYPE_DOWN) {
                // loc_231E4/loc_23404 write anim(a1)=0 after their tails' glide
                // clear (sonic3k.asm:47958-47963, 48152-48157).
                releaseGlideAnimation(player);
            }
            player.setFlipAngle(1);

            if (springType == TYPE_UP || springType == TYPE_DOWN) {
                player.setFlipSpeed(4);
                player.setFlipsRemaining((subtype & 0x02) != 0 ? 0 : 1);
            } else {
                player.setFlipSpeed(8);
                player.setFlipsRemaining((subtype & 0x02) != 0 ? 1 : 3);
            }

            short inertia = 1;
            if (player.getDirection() == Direction.LEFT) {
                player.setFlipAngle(-player.getFlipAngle());
                inertia = -1;
            }

            if (springType != TYPE_HORIZONTAL) {
                player.setGSpeed(inertia);
            }
        }

        // ROM: Set collision layer based on subtype bits 2-3
        SpringHelper.applyCollisionLayerBits(player, subtype);

        try {
            services().playSfx(GameSound.SPRING);
        } catch (Exception e) {
            // Prevent audio failure from breaking game logic
        }
    }

    private static void releaseGlideAnimation(AbstractPlayableSprite player) {
        int forced = player.getForcedAnimationId();
        if (forced < 0
                || player.getSecondaryAbility() != com.openggf.sprites.playable.SecondaryAbility.GLIDE) {
            return;
        }
        int glide = player.resolveAnimationId(com.openggf.game.CanonicalAnimation.GLIDE);
        int drop = player.resolveAnimationId(com.openggf.game.CanonicalAnimation.GLIDE_DROP);
        if (forced == (glide >= 0 ? glide : Sonic3kAnimationIds.GLIDE.id())
                || forced == (drop >= 0 ? drop : Sonic3kAnimationIds.GLIDE_DROP.id())) {
            player.setForcedAnimationId(-1);
            player.setAbilityMappingFrameControl(false);
        }
    }

    /** {@code tst.b (Reverse_gravity_flag).w} as the spring's launch sites read it. */
    private static boolean isReverseGravityActive(AbstractPlayableSprite player) {
        var gameState = player.currentGameStateOrNull();
        return gameState != null && gameState.isReverseGravityActive();
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        // ROM: Reverse_gravity_flag swaps UP<->DOWN during init (sonic3k.asm:47662-47667)
        // This cached native variant must not retain a temporary reversal after its expiry.
        if (services().gameState() != null && com.openggf.game.GameStateInternalAccess.nativeReverseGravity(services().gameState())) {
            if (springType == TYPE_UP) {
                springType = TYPE_DOWN;
            } else if (springType == TYPE_DOWN) {
                springType = TYPE_UP;
            }
        }
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        nativeInitExecutedThisFrame = false;
        ensureInitialized();
        if (nativeInitExecutionPending) {
            // Obj_Spring installs the variant code pointer and returns through
            // Spring_Common. Obj_Spring_Horizontal/Up/etc. do not execute until
            // the object's next SST pass (sonic3k.asm:47540-47692). In CNZ the
            // spring is loaded beside Tails on f1846; allowing the Java variant
            // routine to fall through here launches her one frame before ROM.
            nativeInitExecutionPending = false;
            nativeInitExecutedThisFrame = true;
            return;
        }
        proactiveTriggeredThisUpdate.clear();
        List<PlayableEntity> nativeParticipants = List.of();
        if (springType == TYPE_HORIZONTAL) {
            // Obj_Spring_Horizontal runs both SolidObjectFull2_1P passes before
            // falling through to sub_2326C (sonic3k.asm:47819-47854,
            // 47957-48024). Keep that checkpoint ahead of the proactive zone:
            // stacked FBZ springs rely on the later spring's side correction
            // cancelling its own sub_23190 position nudge (trace f12917).
            nativeParticipants = nativeSpringParticipants(playerEntity);
            for (PlayableEntity participant : nativeParticipants) {
                applyHorizontalCheckpointContact(participant, checkpointPlayer(participant));
            }
        }
        // ROM sub_2326C (sonic3k.asm:48002) — proactive horizontal-spring zone.
        // The whole routine is gated on `cmpi.b #3,anim(a0) / beq.w locret_23324`
        // (sonic3k.asm:47998-47999); within that gate, Player_1 (line 47973) and
        // Player_2 (line 47999) are checked independently. Engine equivalent:
        // query native Player_1 plus native Player_2 only. Native Player_2 is
        // the first sidekick; extra engine sidekicks are not promoted into the
        // ROM Player_2 block. Without this, a native sidekick can land
        // onto a horizontal spring while she is outside the side-push
        // collision box (CNZ trace F3649: spring at (0x1D37,0x08B0), Tails at
        // (0x1D21,0x08B0) — 3 px past the box's left edge) leaves the spring
        // unfired because the engine's per-player solid-contact path also has
        // no overlap to resolve.  The proactive zone (±$28 X, ±$18 Y) is the
        // ROM's safety net for exactly this geometry.
        List<PlayableEntity> extraParticipants = List.of();
        if (springType == TYPE_HORIZONTAL) {
            List<PlayableEntity> allPlayers = services().playerQuery().playersFor(
                    ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS);
            List<PlayableEntity> extras = new ArrayList<>(allPlayers.size());
            for (PlayableEntity candidate : allPlayers) {
                if (!containsIdentity(nativeParticipants, candidate)) {
                    extras.add(candidate);
                }
            }
            extraParticipants = List.copyOf(extras);
        }

        if (springType == TYPE_HORIZONTAL && animationState.getAnimId() == ANIM_IDLE) {
            // ROM sub_2326C falls through from the Player_1 block to the
            // Player_2 block (sonic3k.asm:48038→47999) regardless of whether
            // Player_1 fired the spring, so the second-player check must run
            // unconditionally inside the outer animation gate.
            for (PlayableEntity candidate : nativeParticipants) {
                if (candidate instanceof AbstractPlayableSprite player) {
                    checkHorizontalApproach(player);
                }
            }
            // Preserve the engine's multi-sidekick extension, but run it only
            // after both native P1/P2 checks so an extension-only actor cannot
            // suppress the ROM-ordered native proactive pass.
            for (PlayableEntity candidate : extraParticipants) {
                if (candidate instanceof AbstractPlayableSprite player) {
                    checkHorizontalApproach(player);
                }
            }
        }

        if (springType == TYPE_HORIZONTAL) {
            // Multi-sidekick extension: extra engine players still receive the
            // real solid-side spring reaction, but only after the native P1/P2
            // solid + proactive sequence. An extension-only actor must not set
            // anim=3 early and suppress ROM sub_2326C for P1 or native P2.
            for (PlayableEntity extra : extraParticipants) {
                applyHorizontalCheckpointContact(extra, checkpointPlayer(extra));
            }
        }

        if (springType != TYPE_HORIZONTAL) {
            // Obj_Spring_Up (sonic3k.asm:47700-47727) and loc_23362
            // (sonic3k.asm:48080-48098) run each reaction before animation. A launch
            // restarts the script on this pass, including its fractional-input
            // read; deferring the reaction shifts every later idle read by one.
            List<PlayableEntity> participants = new ArrayList<>(nativeSpringParticipants(playerEntity));
            for (PlayableEntity candidate : services().playerQuery().playersFor(
                    ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
                if (!containsIdentity(participants, candidate)) participants.add(candidate);
            }
            for (PlayableEntity candidate : participants) {
                var contact = checkpointPlayer(candidate);
                if (contact == null || contact.kind() == ContactKind.NONE) continue;
                onSolidContact(candidate, new SolidContact(contact.standingNow(),
                        contact.kind() == ContactKind.SIDE, contact.kind() == ContactKind.BOTTOM,
                        contact.kind() == ContactKind.TOP, contact.pushingNow()), vIntRunCount);
            }
        }

        animationState.updateNativeSprite(() -> {
            if (tryServices() != null && services().objectManager() != null)
                ObjectManagerInternalAccess.publishSineCosineInputFraction(services().objectManager(), 0);
        });
        mappingFrame = animationState.getMappingFrame();
    }

    private void applyHorizontalCheckpointContact(
            PlayableEntity entity, PlayerSolidContactResult contact) {
        if (!(entity instanceof AbstractPlayableSprite player)
                || contact == null
                || contact.kind() != ContactKind.SIDE
                || !isPlayerOnHorizontalSpringActiveSide(player)) {
            return;
        }
        applyHorizontalSpring(player);
    }

    protected PlayerSolidContactResult checkpointPlayer(PlayableEntity player) {
        return services().solidExecution().resolveSolidNowOnly(player);
    }

    private List<PlayableEntity> nativeSpringParticipants(PlayableEntity updatePlayer) {
        List<PlayableEntity> queried = services().playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.NATIVE_P1_P2);
        if (updatePlayer == null || containsIdentity(queried, updatePlayer)) {
            return queried;
        }
        ArrayList<PlayableEntity> withUpdatePlayer = new ArrayList<>(queried.size() + 1);
        withUpdatePlayer.add(updatePlayer);
        withUpdatePlayer.addAll(queried);
        return List.copyOf(withUpdatePlayer);
    }

    private static boolean containsIdentity(List<PlayableEntity> players, PlayableEntity candidate) {
        for (PlayableEntity player : players) {
            if (player == candidate) {
                return true;
            }
        }
        return false;
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        // Every native variant reacts before its animation pass.
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    /**
     * ROM: sub_2326C - Proactive horizontal spring trigger zone.
     * Checks if a grounded player is approaching from the spring's trigger side
     * within ±$28 X and ±$18 Y. This allows horizontal springs to trigger even
     * without solid push contact when the player runs toward them.
     */
    private void checkHorizontalApproach(AbstractPlayableSprite player) {
        boolean landingHandoff = isHorizontalSpringLandingHandoff(player);
        if (player.getAir() && !landingHandoff) {
            return;
        }

        boolean flipped = isFlippedHorizontal();
        int dx = player.getCentreX() - getX();
        int dy = player.getCentreY() - getY();

        // Check Y range: ±$18. The compatibility landing handoff retains its
        // existing endpoint behavior; the native upper-X edge below is what
        // governs ordinary grounded proactive launches.
        // loc_2328E: y_pos(a1) in [y-$18, y+$18) (blo/bhs).
        if (dy < -HORIZ_DETECT_Y || dy >= HORIZ_DETECT_Y) {
            return;
        }

        // Check X range: spring face side only
        if (flipped) {
            // Flipped spring faces left: x_pos(a1) in [x-$28, x).
            if (dx < -HORIZ_DETECT_X || dx >= 0) {
                return;
            }
            // neg.w d4 / bmi.s: a stationary player (ground_vel 0) still fires.
            if (horizontalApproachSpeed(player, landingHandoff) > 0) {
                return;
            }
        } else {
            // Unflipped spring faces right: x_pos(a1) in [x, x+$28).
            if (dx >= HORIZ_DETECT_X || dx < 0) {
                return;
            }
            // tst.w d4 / bmi.s: a stationary player (ground_vel 0) still fires.
            if (horizontalApproachSpeed(player, landingHandoff) < 0) {
                return;
            }
        }

        if (landingHandoff) {
            player.setAir(false);
            player.setYSpeed((short) 0);
            player.setAngle((byte) 0);
            player.setGroundMode(GroundMode.GROUND);
        }
        proactiveTriggeredThisUpdate.add(player);
        applyHorizontalSpring(player);
    }

    private boolean isHorizontalSpringLandingHandoff(AbstractPlayableSprite player) {
        if (!player.getAir()) {
            return false;
        }
        // ROM runs Player_2 before the spring object, so an air->ground landing
        // onto the spring line can reach sub_2326C with Status_InAir already
        // clear. Underwater falling keeps the ROM sidekick in airborne water
        // physics for the HCZ spring/waterline case, so do not synthesize this
        // grounded handoff while Status_Underwater is set.
        if (player.isInWater()) {
            return false;
        }
        if (player.getYSpeed() <= 0) {
            return false;
        }

        // Engine ordering can leave the sidekick airborne until the next tick.
        // Mirror the paired foot probes used by the native player landing path:
        // the handoff is valid only once either foot has actually reached the
        // terrain surface that will clear Status_InAir before sub_2326C runs.
        // Comparing y_pos to the spring's y_pos is too broad: a horizontal
        // spring can sit several pixels above nearby sloped terrain, so that
        // approximation launches a falling player before the ROM does.
        var level = services().levelManager();
        if (level == null) {
            return false;
        }
        var leftFloor = ObjectTerrainUtils.checkFloorDist(
                level, services().backgroundPlaneCollisionProvider(),
                services().useSecondaryTerrainCollisionPath(),
                player.getCentreX() - player.getXRadius(),
                player.getCentreY() + player.getYRadius());
        var rightFloor = ObjectTerrainUtils.checkFloorDist(
                level, services().backgroundPlaneCollisionProvider(),
                services().useSecondaryTerrainCollisionPath(),
                player.getCentreX() + player.getXRadius(),
                player.getCentreY() + player.getYRadius());
        // sub_2326C requires Status_InAir clear. Empty terrain cannot provide
        // that transition; zero distance likewise has not crossed the surface.
        return (leftFloor.foundSurface() && leftFloor.distance() < 0)
                || (rightFloor.foundSurface() && rightFloor.distance() < 0);
    }

    private int horizontalApproachSpeed(AbstractPlayableSprite player, boolean landingHandoff) {
        int gSpeed = player.getGSpeed();
        if (!landingHandoff || gSpeed != 0) {
            return gSpeed;
        }
        return player.getXSpeed();
    }

    /**
     * ROM: Obj_Spring_Strengths: dc.w -$1000, -$A00
     */
    private int getStrength() {
        return SpringBounceHelper.strength(redSpring);
    }

    private int modifiedStrength(AbstractPlayableSprite player, int nativeStrength, boolean downward) {
        var runtime = com.openggf.sprites.managers.SpriteManagerInternalAccess.motionMutators(player);
        if (runtime == null) return nativeStrength;
        var minima = com.openggf.game.session.WorldSessionPolicyAccess.getService(services().worldSession(),
                com.openggf.game.mutators.SpringRouteMinimumSource.class);
        int reviewedMinimum = minima == null ? -1 : minima.minimumLaunchMagnitude(spawn, downward);
        // Upward/sideways springs can be mandatory route launches. An unreviewed site
        // retains its native minimum. Downward launches have the native $D00 cap.
        boolean physicalDownward = downward && !isReverseGravityActive(player);
        int minimum = reviewedMinimum < 0 ? (physicalDownward ? 0 : Math.abs(nativeStrength)) : reviewedMinimum;
        int cap = downward ? 0x0D00 : 0x1000;
        return runtime.springResponse(player, nativeStrength, minimum, cap);
    }

    private boolean isFlippedHorizontal() {
        return (spawn.renderFlags() & 0x1) != 0;
    }

    private boolean isPlayerOnHorizontalSpringActiveSide(AbstractPlayableSprite player) {
        int objectX = getX() & 0xFFFF;
        int playerX = player.getCentreX() & 0xFFFF;
        boolean flipped = isFlippedHorizontal();
        return flipped ? objectX >= playerX : objectX < playerX;
    }

    private boolean isPlayerOnUpDiagonalSpringLaunchSide(AbstractPlayableSprite player) {
        int playerX = player.getCentreX() & 0xFFFF;
        boolean flipped = isFlippedHorizontal();
        if (flipped) {
            // ROM sub_234E6: trigger only when x_pos(a0)+4 >= x_pos(a1).
            int lipX = (getX() + 4) & 0xFFFF;
            return Integer.compareUnsigned(lipX, playerX) >= 0;
        }
        // ROM sub_234E6: trigger only when x_pos(a0)-4 < x_pos(a1).
        int lipX = (getX() - 4) & 0xFFFF;
        return Integer.compareUnsigned(lipX, playerX) < 0;
    }

    @Override
    public boolean isSolidFor(PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        if (nativeInitExecutedThisFrame) {
            return false;
        }
        if (springType == TYPE_HORIZONTAL && proactiveTriggeredThisUpdate.contains(player)) {
            // Obj_Spring_Horizontal calls sub_2326C after both SolidObjectFull2_1P
            // passes (docs/skdisasm/sonic3k.asm:47819-47854,47997-48064). A player
            // launched by that proactive path cannot be side-pushed by the same
            // spring until the next object execution.
            return false;
        }
        boolean skip = springType == TYPE_HORIZONTAL && shouldLetHorizontalProactiveTriggerOwnContact(player);
        if (skip) {
            return false;
        }
        return true;
    }

    private boolean shouldLetHorizontalProactiveTriggerOwnContact(AbstractPlayableSprite player) {
        // Obj_Spring_Horizontal runs SolidObjectFull2_1P first, then sub_2326C
        // (docs/skdisasm/sonic3k.asm:47819-47854). When Tails lands just outside
        // the side-push box but inside sub_2326C's +/-$28, +/-$18 proactive zone
        // (sonic3k.asm:47997-48064), ROM skips the side push and only applies
        // the horizontal spring nudge. Engine generic solid contact includes the
        // player radius in its X overlap and can otherwise pre-push the player
        // onto the spring edge before that proactive trigger runs.
        int dx = player.getCentreX() - getX();
        int dy = player.getCentreY() - getY();
        if (dy < -HORIZ_DETECT_Y || dy > HORIZ_DETECT_Y) {
            return false;
        }

        int solidHalfWidth = getSolidParams().halfWidth();
        if (isFlippedHorizontal()) {
            return dx >= -HORIZ_DETECT_X
                    && dx < -solidHalfWidth
                    && horizontalApproachSpeed(player, true) < 0;
        }
        return dx <= HORIZ_DETECT_X
                && dx > solidHalfWidth
                && horizontalApproachSpeed(player, true) > 0;
    }

    @Override
    public int getBalanceWidthPixels() {
        // Spring_Horizontal overwrites width_pixels with 8 (sonic3k.asm:47602-47607);
        // the other orientations keep Obj_Spring's $10. Player object-edge balance reads it.
        return springType == TYPE_HORIZONTAL ? 8 : super.getBalanceWidthPixels();
    }

    /**
     * ROM collision params:
     * Up/Down: D1=$1B (27), D2=8, D3=$10 (16)
     * Horizontal: D1=$13 (19), D2=$E (14), D3=$F (15)
     * Diagonal: D1=$1B (27), D2=$10 (16)
     */
    @Override
    public SolidObjectParams getSolidParams() {
        if (springType == TYPE_HORIZONTAL) {
            return SolidObjectParams.of(19, 14, 15);
        }
        if (springType == TYPE_DIAGONAL_UP || springType == TYPE_DIAGONAL_DOWN) {
            return SolidObjectParams.of(27, 16, 16);
        }
        if (springType == TYPE_DOWN) {
            return SolidObjectParams.of(27, 8, 9);
        }
        return SolidObjectParams.of(27, 8, 16);
    }

    @Override
    public boolean usesInclusiveRightEdge() {
        // ROM SolidObject_cont gates the horizontal overlap with
        // cmp.w d3,d0 / bhi.w loc_1E0A2 (sonic3k.asm:41434-41441), where
        // d0 = (x_pos(a1) - x_pos(a0)) + d1 and d3 = d1*2 (d1 = solid
        // half-width). bhi rejects only when d0 > d1*2, so the player's
        // centre sitting exactly on the right edge (d0 == d1*2) is still a
        // contact. Every Obj_Spring variant reaches SolidObject_cont via
        // SolidObjectFull2_1P (see the bypassesOffscreenSolidGate() note
        // below), so the inclusive right edge applies to all spring types,
        // not just horizontal. AIZ1 CPU-Tails f4234: Tails decelerates from
        // a leftward run, comes to rest with its centre exactly on the
        // vertical spring's right edge, then accelerates away; ROM keeps
        // SolidObject side-contact alive across those frames (loc_1E06E
        // bset #Status_Push, sonic3k.asm:41528-41535) because the right
        // edge is inclusive. With an exclusive edge the engine dropped the
        // contact and Status_Push the moment the centre reached the edge.
        return true;
    }

    @Override
    public boolean preservesEdgeSubpixelMotion() {
        // SolidObject_cont corrects horizontal contact with
        // `sub.w d0,x_pos(a1)` (sonic3k.asm:41528). That word write leaves
        // x_sub untouched even when d0 == 0. FBZ's stacked springs at
        // ($2000,$0890/$08B0) depend on retaining P1's $2D00 fraction through
        // both side passes before sub_23190 applies its word-only x_pos nudge.
        return true;
    }

    @Override
    public boolean zeroXSpeedStopsOnLeftSideContact() {
        // SolidObject_cont's left-side branch uses bmi after testing x_vel.
        // Zero therefore falls through loc_1E056 and clears ground_vel/x_vel;
        // only a negative velocity skips the stop (sonic3k.asm:41513-41526).
        return true;
    }

    /**
     * ROM divergence: every {@code Obj_Spring} variant routes through
     * {@code SolidObjectFull2_1P} (sonic3k.asm:47704/47673/47692/47701/
     * 47779/47798/47829/47848/48036/48045/48064/48074), and that helper's
     * non-standing branch falls through directly to {@code SolidObject_cont}
     * (sonic3k.asm:41107) without the {@code render_flags} bit-7 gate at
     * {@code loc_1DF88} (sonic3k.asm:41435-41437).  S2 mirrors this: every
     * spring variant uses {@code SolidObject_Always_SingleCharacter}
     * (s2.asm:33709/33718/33784/33802) which jumps straight to
     * {@code SolidObject_cont} without the {@code SolidObject_OnScreenTest}
     * gate at s2.asm:35140-35145.  Off-screen springs therefore still
     * resolve push and side contact in the ROM (AIZ trace replay F2919's
     * horizontal spring at (0x1F39, 0x04A0) sits ~0xAA px below the camera
     * viewport at the trigger frame).
     */
    @Override
    public boolean bypassesOffscreenSolidGate() {
        return true;
    }

    @Override
    public SolidRoutineProfile getSolidRoutineProfile() {
        return SolidRoutineProfile.fullSolid(
                usesStickyContactBuffer(),
                usesInclusiveRightEdge(),
                bypassesOffscreenSolidGate());
    }

    @Override
    public byte[] getSlopeData() {
        if (springType == TYPE_DIAGONAL_UP) {
            return SLOPE_DIAG_UP;
        }
        if (springType == TYPE_DIAGONAL_DOWN) {
            return SLOPE_DIAG_DOWN;
        }
        return null;
    }

    @Override
    public boolean isSlopeFlipped() {
        return isFlippedHorizontal();
    }

    @Override
    public boolean addsSlopeCatchRangeToVerticalOverlap() {
        // ROM: Obj_Spring_UpDiag/DownDiag pass d2=$10 into sub_1DD24
        // (sonic3k.asm:48190-48198, 48304-48310). Its new-contact path
        // loc_1DECE keeps that catch range in d2, adds y_radius, then adds
        // d2 into the vertical overlap before classification
        // (sonic3k.asm:41377-41383).
        return springType == TYPE_DIAGONAL_UP || springType == TYPE_DIAGONAL_DOWN;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(4);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }

        String artKey = resolveArtKey();
        PatternSpriteRenderer renderer = renderManager.getRenderer(artKey);
        if (renderer == null || !renderer.isReady()) {
            return;
        }

        boolean hFlip = isFlippedHorizontal();
        boolean vFlip = springType == TYPE_DOWN || springType == TYPE_DIAGONAL_DOWN
                || (spawn.renderFlags() & 0x2) != 0;
        renderer.drawFrameIndex(mappingFrame, getX(), getY(), hFlip, vFlip);
    }

    private String resolveArtKey() {
        boolean yellow = !redSpring;
        if (springType == TYPE_HORIZONTAL) {
            return yellow ? Sonic3kObjectArtKeys.SPRING_HORIZONTAL_YELLOW
                    : Sonic3kObjectArtKeys.SPRING_HORIZONTAL;
        }
        if (springType == TYPE_DIAGONAL_UP || springType == TYPE_DIAGONAL_DOWN) {
            return yellow ? Sonic3kObjectArtKeys.SPRING_DIAGONAL_YELLOW
                    : Sonic3kObjectArtKeys.SPRING_DIAGONAL;
        }
        return yellow ? Sonic3kObjectArtKeys.SPRING_VERTICAL_YELLOW
                : Sonic3kObjectArtKeys.SPRING_VERTICAL;
    }

    /**
     * Builds a standalone animation set for this spring variant.
     * Each variant has 2 animations (idle and triggered) with 0-based frame indices.
     * <p>
     * From Anim - Spring.asm:
     * Idle: {$F, 0, $FF} → delay=$F, frame 0, loop
     * Triggered: {0, 1, 0, 0, 2,2,2,2,2,2, $FD, 0} → delay=0, 10 frames, switch back to idle
     */
    private static SpriteAnimationSet buildAnimationSet() {
        SpriteAnimationSet set = new SpriteAnimationSet();
        // Anim 0 (idle): delay=$F, single frame 0, loop
        set.addScript(ANIM_IDLE, new SpriteAnimationScript(
                0x0F, List.of(0), SpriteAnimationEndAction.LOOP, 0));
        // Anim 1 (triggered): delay=0, frames {1, 0, 0, 2,2,2,2,2,2}, switch to anim 0
        set.addScript(ANIM_TRIGGERED, new SpriteAnimationScript(
                0, List.of(1, 0, 0, 2, 2, 2, 2, 2, 2), SpriteAnimationEndAction.SWITCH, ANIM_IDLE));
        return set;
    }
}
