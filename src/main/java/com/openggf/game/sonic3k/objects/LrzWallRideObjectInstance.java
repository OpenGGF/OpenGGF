package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.physics.Direction;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.NativePositionOps;

import java.util.List;

/**
 * ROM object {@code Obj_LRZWallRide} -- object id {@code $16} in the {@code SKL} pointer set
 * (sonic3k.asm:87739-87841, ROM {@code $4254A}). The {@code S3KL} set spends the same id on
 * {@code Obj_LBZFlameThrower}.
 *
 * <p>Like {@link LrzCorkscrewObjectInstance} it has no mappings and no {@code art_tile}: Init writes
 * only {@code width_pixels} and the routine pointer (:87740-87741), so the object is invisible and
 * the level art draws the wall the player is swept along.
 *
 * <p><b>Capture</b> ({@code sub_42574}, :87770-87792). Both axis tests are single unsigned range
 * checks -- {@code sub}, {@code addi.w #$10}, {@code cmpi.w #$20}, {@code bhs} -- unlike the
 * corkscrew, whose horizontal and vertical tests are deliberately different kinds. The rider must
 * have no {@code object_control}, be on the ground, and be moving the object's own way.
 * {@code status(a0)} bit 0, the placement's X-flip, selects which way: clear is the rightward ride
 * with the speed floor at {@code $400}, set is the leftward one with the floor at {@code -$400} and
 * a {@code neg.w ground_vel} that makes the ride parameter accumulate forwards either way
 * (:87812-87826). The act 1 placement ($1E90,$5E8) sends riders right.
 * The act 2 placement ($2280,$3D0) has the X flip ($23D0 in the layout).
 *
 * <p><b>Ride</b> ({@code loc_426F8}, :87883-87935). {@code $30(a0)}/{@code $34(a0)} accumulate
 * {@code ground_vel << 7} -- one bit less than the corkscrew's {@code << 8} -- and every
 * {@code (a2)} word read takes the long's HIGH word. The two exits are "the long went negative" and
 * "the high word reached {@code $100}". While riding, {@code ground_vel} climbs by {@code $10} a
 * frame to {@code $1000}.
 *
 * <p><b>A live {@code FixBugs = 0} defect in the X velocity.</b> {@code loc_42718} loads the
 * rider's previous {@code x_pos} into {@code d2} (:87898) and then overwrites {@code d2} with the
 * ride's amplitude, {@code $165} or {@code $142} (:87905, :87908), before {@code sub.w d2,d0}
 * computes the X velocity (:87914). So {@code x_vel} is {@code (newX - amplitude) << 8}, not the
 * frame's displacement; the Y path re-loads {@code y_pos(a1)} into {@code d2} <em>after</em> using
 * it as the amplitude (:87923) and does compute a real delta. Byte-verified in the user-supplied
 * ROM at {@code $42718} ({@code 34 29 00 10 ...}) and {@code $42748} ({@code 90 42 E1 40 ...}): the
 * dead load and the constant subtraction are both what shipped. {@code object_control = $43}
 * suppresses ordinary movement, so the value is state a trace compares rather than motion, and the
 * bug-fixed branch would subtract the saved previous X instead.
 *
 * <p>Init's tail is {@code Delete_Sprite_If_Not_In_Range} (:87744), so the shared camera unload
 * applies and no custom out-of-range check is declared.
 */
public final class LrzWallRideObjectInstance extends AbstractObjectInstance
        implements RewindRecreatable, RomObjectCodePointerProvider, ObjectVisualFacing.NonDirectional {

    // Native ride logic controls the separately owned player; this invisible path controller has no facing body.

    /** {@code move.b #$D0,width_pixels(a0)} (sonic3k.asm:87740). */
    private static final int WIDTH_PIXELS = 0xD0;
    /** {@code addi.w #$10} / {@code cmpi.w #$20} on both axes (:87776-87782). */
    private static final int CAPTURE_HALF_SPAN = 0x10;
    private static final int CAPTURE_SPAN = 0x20;
    /** {@code cmpi.w #$400,ground_vel(a1)} (:87797-87799) and its negative twin (:87817-87819). */
    private static final int MINIMUM_RIDE_SPEED = 0x400;
    /** {@code addi.w #$10,ground_vel(a1)} up to {@code cmpi.w #$1000} (:87894-87895). */
    private static final int RIDE_ACCELERATION = 0x10;
    private static final int MAXIMUM_RIDE_SPEED = 0x1000;
    /** {@code cmpi.w #$100,(a2)} (:87890): the high word ends the ride. */
    private static final int RIDE_END = 0x100;
    /** {@code lsl.l #7,d0} (:87886): the accumulator step, one bit less than the corkscrew's. */
    private static final int ACCUMULATOR_SHIFT = 7;
    /** {@code muls.w #$A00,d0} (:87902). */
    private static final int X_AMPLITUDE = 0x0A00;
    /** {@code move.w #$165,d2} / {@code move.w #$142,d2} (:87905, :87908). */
    private static final int RIDE_AMPLITUDE_RIGHT = 0x165;
    private static final int RIDE_AMPLITUDE_LEFT = 0x142;
    /** {@code divu.w #$16,d0} (:87933). */
    private static final int ANIMATION_DIVISOR = 0x16;

    /** {@code RawAni_42792} at ROM {@code $42792}, 12 bytes; byte-identical in the ROM image. */
    private static final int[] ANIM_42792 = {
        0xEF, 0xDF, 0xE0, 0xE1, 0xE2, 0xE3, 0xF5, 0xF4, 0xF3, 0xF2, 0xF1, 0xF0,
    };

    /** {@code btst #0,status(a0)} (:87786): the placement's X-flip picks the leftward ride. */
    private boolean leftward;
    /** ROM {@code $30(a0)} / {@code $34(a0)}: the per-player ride accumulator, a long. */
    private int p1Accumulator;
    private int p2Accumulator;
    /** Includes the alternate P2 ride bit used after a P1 art change. */
    private int standingBits;
    private int p1RideDplcFrame = -1;

    public LrzWallRideObjectInstance(ObjectSpawn spawn) {
        super(spawn, "LRZWallRide");
        this.leftward = (spawn.renderFlags() & 0x1) != 0;
    }

    @Override
    public void releasePlayersForVisualDirection() {
        var query = services().playerQuery();
        if (isRiding(true) && query.mainPlayerOrNull() instanceof AbstractPlayableSprite player)
            releaseControl(player, 3);
        if (isRiding(false) && query.nativeP2OrNull() instanceof AbstractPlayableSprite player) {
            releaseControl(player, 4);
            releaseControl(player, 1);
        }
    }

    /**
     * {@code Obj_LRZWallRide} is installed from the SKL object pointer table at ROM
     * {@code $0004254A} (sonic3k.lst); its whole code block lies in one bank, so the high word
     * {@code sub_13EFC} latches into {@code Tails_CPU_interact} is {@code $0004}.
     */

    @Override
    public int romObjectCodePointerHighWord() {
        return 0x0004;
    }

    @Override
    public LrzWallRideObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return ObjectConstructionContext.construct(ctx.objectServices(),
                () -> new LrzWallRideObjectInstance(ctx.spawn()));
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        // FixBugs = 0. As on the corkscrew, sub_4255E (sonic3k.asm:87749-87766)
        // increments the bit index left by the first rider. On a new mapping,
        // Perform_Player_DPLC reaches Sonic_Load_PLC2 (sonic3k.asm:25255-25305).
        // The aligned art source makes the second rider use bit 1 for this
        // pass. Unchanged mappings retain bit 4. The fixed branch always
        // selects bit 4, which advances the second rider through those holds.
        int previousFrame = p1RideDplcFrame;
        boolean riding = isRiding(true);
        stepPlayer(playerEntity, true, 3);
        boolean changedArt = riding && isRiding(true) && p1RideDplcFrame != previousFrame;
        stepPlayer(nativeP2OrNull(), false, changedArt ? 1 : 4);
    }

    private void stepPlayer(PlayableEntity entity, boolean isPlayerOne, int standingBit) {
        if (!(entity instanceof AbstractPlayableSprite player)) {
            return;
        }
        if ((standingBits & (1 << standingBit)) != 0) {
            advanceRide(player, isPlayerOne, standingBit);
        } else {
            tryCapture(player, isPlayerOne, standingBit);
        }
    }

    /** {@code sub_42574} head (sonic3k.asm:87774-87826). */
    private void tryCapture(AbstractPlayableSprite player, boolean isPlayerOne, int standingBit) {
        if (!withinCaptureBox(player)) {
            return;
        }
        if (player.isObjectControlled() || player.getAir()) {
            return;
        }
        int groundVelocity = player.getGSpeed();
        if (leftward) {
            // loc_425EA (:87812-87821): tst.w / bpl - only a rider already moving LEFT is caught.
            if (groundVelocity >= 0) {
                return;
            }
            if (groundVelocity > -MINIMUM_RIDE_SPEED) {
                player.setGSpeed((short) -MINIMUM_RIDE_SPEED);
            }
            captureCommon(player, isPlayerOne, standingBit);
            // neg.w ground_vel(a1) (:87825): the ride accumulates forwards either way.
            player.setGSpeed((short) -player.getGSpeed());
            player.setDirection(Direction.LEFT);
        } else {
            // tst.w ground_vel(a1) / bmi (:87795-87796): only a rider moving RIGHT is caught.
            if (groundVelocity < 0) {
                return;
            }
            if (groundVelocity < MINIMUM_RIDE_SPEED) {
                player.setGSpeed((short) MINIMUM_RIDE_SPEED);
            }
            captureCommon(player, isPlayerOne, standingBit);
            player.setDirection(Direction.RIGHT);
        }
        // $43 sets object_control bit 1 in loc_425CE / loc_42610 (sonic3k.asm:87796-87825).
        // loc_10C62 (sonic3k.asm:22043-22046) and loc_138C8 (sonic3k.asm:26291-26294)
        // skip ordinary pose updates while the object owns the frame.
        ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(player);
        player.setObjectMappingFrameControl(true);
    }

    /** Both axis tests: {@code sub}, {@code addi.w #$10}, {@code cmpi.w #$20}, unsigned {@code bhs}. */
    private boolean withinCaptureBox(AbstractPlayableSprite player) {
        int dx = ((player.getCentreX() - getCentreX()) + CAPTURE_HALF_SPAN) & 0xFFFF;
        if (dx >= CAPTURE_SPAN) {
            return false;
        }
        int dy = ((player.getCentreY() - getCentreY()) + CAPTURE_HALF_SPAN) & 0xFFFF;
        return dy < CAPTURE_SPAN;
    }

    /**
     * {@code sub_42636} (sonic3k.asm:87833-87858) restores the standing radii,
     * clears the approach state and marks the rider airborne on the object.
     */
    private void captureCommon(AbstractPlayableSprite player, boolean isPlayerOne, int standingBit) {
        standingBits |= 1 << standingBit;
        if (isPlayerOne) p1RideDplcFrame = -1;
        setAccumulator(isPlayerOne, 0);
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.applyStandingRadii(false);
        // loc_42646 masks status with $89 before setting OnObj and InAir (sonic3k.asm:87839-87848).
        player.clearRollingFlagPreserveRadii();
        player.setRollingJump(false);
        player.setPushing(false);
        player.clearUnderwaterStatusPreserveWaterPhysics();
        player.setOnObject(true);
        player.setAir(true);
        player.setJumping(false);
        player.resetBadnikChain();
        player.setAngle((byte) 0);
        player.setFlipAngle(0);
        player.setFlipType(0);
        player.setFlipsRemaining(0);
        player.setLookDelayCounter((short) 0);
        player.setDoubleJumpFlag(0);
        player.setAnimationId(Sonic3kAnimationIds.WALK.id());
        setInteractSlot(player);
    }

    /** {@code loc_426F8} (sonic3k.asm:87883-87935). */
    private void advanceRide(AbstractPlayableSprite player, boolean isPlayerOne, int standingBit) {
        int accumulator = accumulator(isPlayerOne);
        // move.w ground_vel(a1),d0 / ext.l d0 / lsl.l #7,d0 / add.l d0,(a2).
        accumulator += ((int) (short) player.getGSpeed()) << ACCUMULATOR_SHIFT;
        if (accumulator < 0) {
            // bmi.s loc_426B6 (:87887).
            setAccumulator(isPlayerOne, accumulator);
            release(player, standingBit);
            return;
        }
        int parameter = (accumulator >>> 16) & 0xFFFF;
        if (parameter >= RIDE_END) {
            // cmpi.w #$100,(a2) / bhs.s loc_426B6 (:87889-87890) reads the accumulator's HIGH word.
            setAccumulator(isPlayerOne, accumulator);
            release(player, standingBit);
            return;
        }
        setAccumulator(isPlayerOne, accumulator);

        int groundVelocity = player.getGSpeed();
        if (groundVelocity < MAXIMUM_RIDE_SPEED) {
            player.setGSpeed((short) (groundVelocity + RIDE_ACCELERATION));
        }

        applyRidePosition(player, parameter);
        if (isPlayerOne) p1RideDplcFrame = player.getMappingFrame();
    }

    /** {@code loc_42718} / {@code loc_42740} (sonic3k.asm:87897-87936). */
    private void applyRidePosition(AbstractPlayableSprite player, int parameter) {
        int angle = (parameter >>> 1) & 0xFF;
        int amplitude = leftward ? RIDE_AMPLITUDE_LEFT : RIDE_AMPLITUDE_RIGHT;

        int newX = (getCentreX() + rideXOffset(parameter, leftward)) & 0xFFFF;
        NativePositionOps.writeXPosPreserveSubpixel(player, newX);
        // sub.w d2,d0 / asl.w #8,d0 with d2 = the amplitude, not the saved previous X: the
        // FixBugs = 0 defect documented on the class.
        player.setXSpeed((short) (((newX - amplitude) & 0xFFFF) << 8));

        int previousY = player.getCentreY();
        int newY = (getCentreY() + rideYOffset(parameter, leftward)) & 0xFFFF;
        NativePositionOps.writeYPosPreserveSubpixel(player, newY);
        player.setYSpeed((short) (((newY - previousY) & 0xFFFF) << 8));

        // moveq #0,d0 / move.w (a2),d0 / lsr.w #1,d0 / andi.w #$FF,d0 / divu.w #$16,d0 gives a
        // quotient of 0-11, which indexes the twelve raw DPLC frames.
        player.setMappingFrame(ANIM_42792[(angle / ANIMATION_DIVISOR) % ANIM_42792.length]);
    }

    /** {@code loc_426B6} (sonic3k.asm:87866-87881). */
    private void release(AbstractPlayableSprite player, int standingBit) {
        // andi.b #$80,status(a1) then bset #Status_InAir: everything but bit 7 is cleared, so the
        // rider leaves unrolled, off the object, not pushing and facing right.
        player.setOnObject(false);
        player.setPushing(false);
        player.setRollingFlagPreserveRadii(false);
        player.setAir(true);
        player.setDirection(Direction.RIGHT);
        if (!leftward) {
            // btst #Status_Facing,status(a0) / beq (:87869-87874): the rightward ride puts the
            // rider back on the ground facing left, with its speed reversed; the leftward one
            // leaves it airborne with the speed it had.
            // bclr #Status_InAir,status(a1) is a direct bit clear, not Sonic_ResetOnFloor: the
            // ROM does not reset the item-bonus chain or claim a landing animation here.
            player.clearAirForNativeControlRestore();
            player.setDirection(Direction.LEFT);
            player.setGSpeed((short) -player.getGSpeed());
        }
        // move.w #1,anim(a1) is a WORD write, so anim becomes 0 and prev_anim 1.
        player.setAnimationId(Sonic3kAnimationIds.WALK.id());
        player.publishRunAsPreviousAnimation();
        releaseControl(player, standingBit);
        player.setXSpeed(player.getGSpeed());
        player.setYSpeed((short) 0);
    }

    private void releaseControl(AbstractPlayableSprite player, int standingBit) {
        standingBits &= ~(1 << standingBit);
        player.setOnObject(false);
        ObjectControlState.none().applyTo(player);
        player.setObjectMappingFrameControl(false);
    }

    private void setInteractSlot(AbstractPlayableSprite player) {
        try {
            player.setInteractSlotIndex(getSlotIndex());
        } catch (Exception ignored) {
            // A probe-constructed wall ride has no slot to point the rider at.
        }
    }

    private PlayableEntity nativeP2OrNull() {
        try {
            return services().playerQuery().nativeP2OrNull();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isRiding(boolean isPlayerOne) {
        return (standingBits & (isPlayerOne ? 0x08 : 0x12)) != 0;
    }

    private int accumulator(boolean isPlayerOne) {
        return isPlayerOne ? p1Accumulator : p2Accumulator;
    }

    private void setAccumulator(boolean isPlayerOne, int value) {
        if (isPlayerOne) {
            p1Accumulator = value;
        } else {
            p2Accumulator = value;
        }
    }

    // ----- test and rewind accessors -------------------------------------------------------------

    /** ROM {@code $30(a0)} / {@code $34(a0)} as the long the ROM accumulates into. */
    public int accumulatorFor(boolean playerOne) {
        return accumulator(playerOne);
    }

    /** The accumulator's high word: the ride parameter every {@code (a2)} word read uses. */
    public int rideParameter(boolean playerOne) {
        return (accumulator(playerOne) >>> 16) & 0xFFFF;
    }

    public boolean isRidingFor(boolean playerOne) {
        return isRiding(playerOne);
    }

    public boolean isLeftward() {
        return leftward;
    }

    /**
     * {@code muls.w #$A00,sin(param >> 1)}, {@code asl.l #4}, {@code swap}: the high word of the
     * product after the shift, negated for a leftward placement.
     */
    static int rideXOffset(int parameter, boolean leftward) {
        int product = TrigLookupTable.sinHex((parameter >>> 1) & 0xFF) * X_AMPLITUDE;
        int offset = (short) ((product << 4) >>> 16);
        return leftward ? (short) -offset : offset;
    }

    /**
     * {@code neg.w d1 / addi.w #$100,d1 / lsr.w #1,d1 / mulu.w d2,d1 / lsr.l #8,d1}: the cosine is
     * turned into an unsigned {@code 0..$100} rise, halved, scaled by the amplitude and shifted
     * back down. Every step is unsigned, so the offset is never negative.
     */
    static int rideYOffset(int parameter, boolean leftward) {
        int cosine = TrigLookupTable.cosHex((parameter >>> 1) & 0xFF);
        int rise = ((-cosine + 0x100) & 0xFFFF) >>> 1;
        int amplitude = leftward ? RIDE_AMPLITUDE_LEFT : RIDE_AMPLITUDE_RIGHT;
        return (int) (((long) rise * amplitude) >>> 8) & 0xFFFF;
    }

    /** {@code RawAni_42792} indexed by {@code ((param >> 1) & $FF) / $16}. */
    static int rideMappingFrame(int parameter) {
        return ANIM_42792[(((parameter >>> 1) & 0xFF) / ANIMATION_DIVISOR) % ANIM_42792.length];
    }

    public int getCentreX() {
        return getSpawn().x() & 0xFFFF;
    }

    public int getCentreY() {
        return getSpawn().y() & 0xFFFF;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return WIDTH_PIXELS;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return CAPTURE_SPAN;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Init writes no mappings and no art_tile (sonic3k.asm:87740-87741): the wall ride is
        // invisible and the level art draws the wall the player is driven along.
    }
}
