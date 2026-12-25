package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.runtime.S3kDezZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.Tails;

import java.io.IOException;
import java.io.UncheckedIOException;

import java.util.List;

/**
 * SKL {@code $5A}, {@code Obj_DEZGravityTube} (sonic3k.asm:95215-95447).
 *
 * <p>Twenty-four act 1 and seventeen act 2 placements, and the only remaining <em>reader</em>
 * of {@code Reverse_gravity_flag} in the Death Egg object set. It is also the neighbour of
 * every {@code $5B} gravity-swap trigger, which is why so much of the act's inverted-play
 * footage waits on it.
 *
 * <p>{@code subtype} bit 7 selects one of two entirely separate bodies, chosen once in the
 * init (:95216-95217):
 *
 * <ul>
 *   <li><b>Horizontal</b> ({@code loc_48EEC} / {@code sub_48F12}, bit 7 clear). The player
 *       runs <em>along</em> the tube while it lifts them on a cosine. {@code (subtype & $3F)
 *       << 3} is the X half-width and {@code $32(a0)} the Y half-height — {@code $20}, or
 *       {@code $60} when bit 6 is set, which also picks the wider sixteen-entry angle table
 *       and the larger {@code $5000} amplitude.</li>
 *   <li><b>Vertical</b> ({@code loc_4906A} / {@code sub_49090}, bit 7 set). A fixed
 *       {@code ±$20} X window and {@code (subtype & $3F) << 3} in Y; the player is turned on
 *       their side, given {@code object_control} bits 6 and 1, and swung around the tube's X
 *       axis by the same cosine.</li>
 * </ul>
 *
 * <p><b>Both direct reverse-gravity branches are in the horizontal body.</b> {@code loc_48FBA}
 * (:95319-95330) mirrors {@code flip_angle} about the horizontal on the way out —
 * {@code addi.b #$40 / neg.b / subi.b #$40}, which is a reflection, not a negation — and
 * XORs {@code render_flags} bit 1; {@code loc_4904A} (:95366-95369) XORs the same bit every
 * frame of the ride. The vertical body has no direct flag branch; an airborne rolling
 * mount still uses {@code Player_TouchFloor}'s gravity-signed radius adjustment.
 */
public final class S3kDezGravityTubeObjectInstance extends AbstractObjectInstance
        implements SpawnRewindRecreatable, RomObjectCodePointerProvider, ObjectVisualFacing.NonDirectional {

    // Native invisible field/path logic controls separately owned players; it has no facing body or visual children.

    /** ROM {@code andi.w #$3F,d0 / lsl.w #3,d0} (:95218-95219, :95226-95227). */
    private static final int SPAN_SHIFT = 3;
    private static final int SPAN_MASK = 0x3F;
    /** ROM {@code move.w #$20,d0} / {@code move.w #$60,d0} on {@code subtype} bit 6 (:95229-95234). */
    private static final int HORIZONTAL_HALF_HEIGHT = 0x20;
    private static final int HORIZONTAL_HALF_HEIGHT_WIDE = 0x60;
    /** ROM {@code addi.w #$20,d0 / cmpi.w #$40,d0} (:95401-95403), the vertical X window. */
    private static final int VERTICAL_HALF_WIDTH = 0x20;

    /** ROM {@code move.w #$1000,d0} / {@code move.w #$5000,d0} (:95347-95351). */
    private static final int LIFT_AMPLITUDE = 0x1000;
    private static final int LIFT_AMPLITUDE_WIDE = 0x5000;
    /** ROM {@code moveq #8,d3} / {@code moveq #4,d3} (:95346, :95352): the angle step. */
    private static final int ANGLE_STEP = 8;
    private static final int ANGLE_STEP_WIDE = 4;
    /** ROM {@code muls.w #$1000,d1} (:95489), the vertical body's fixed amplitude. */
    private static final int SWING_AMPLITUDE = 0x1000;
    /** ROM {@code addq.b #8,(a2)} (:95497). */
    private static final int SWING_ANGLE_STEP = 8;

    /** {@code byte_48F90} (:95304): the narrow mount angle table. */
    private static final int[] MOUNT_ANGLES = {0x80, 0x80, 0x80, 0x40, 0x40, 0, 0, 0};
    /** {@code byte_48F98} (:95306): the {@code subtype} bit 6 table. */
    private static final int[] MOUNT_ANGLES_WIDE = {
        0x80, 0x80, 0x70, 0x60, 0x50, 0x40, 0x40, 0x30, 0x20, 0x10, 0, 0
    };
    /** {@code RawAni_491DA} (:95515): the vertical body's twenty-six rider frames. */
    private static final int[] SWING_FRAMES = {
        0x6D, 0x6D, 0x6E, 0x6E, 0x6F, 0x6F, 0x70, 0x70, 0x71, 0x71, 0x72, 0x72, 0x73,
        0x73, 0x74, 0x74, 0x75, 0x75, 0x76, 0x76, 0x77, 0x77, 0x6C, 0x6C, 0x6D, 0x6D
    };
    /** ROM {@code divu.w #$B,d2} (:95498). */
    private static final int SWING_FRAME_DIVISOR = 0x0B;

    /** ROM {@code move.b #$80,flip_type(a1)} (:95292). */
    private static final int RIDE_FLIP_TYPE = 0x80;
    /** ROM {@code move.b #4,flip_speed(a1)} (:95323, :95475). */
    private static final int EXIT_FLIP_SPEED = 4;
    /** ROM {@code cmpi.b #6,routine(a1) / bhs} (:95276): dead or hurt players are ignored. */
    private static final int SFX_PERIOD_MASK = 0x0F;

    /** {@code moveq #p1_standing_bit,d6} (:95391) and the clean {@code p2_standing_bit}. */
    private static final int P1_STANDING_BIT = 3;
    private static final int P2_STANDING_BIT = 4;
    /** {@code tiles_to_bytes(ArtTile_Player_1)} / {@code (ArtTile_Player_2)}: $680/$6A0 tiles. */
    private static final int ART_TILE_PLAYER_1_BYTES = 0x680 << 5;
    private static final int ART_TILE_PLAYER_2_BYTES = 0x6A0 << 5;
    /** {@code cmpi.w #2*$DA,d0} (Sonic_Load_PLC2) and {@code cmpi.w #2*$D1,d0} (Tails_Load_PLC2). */
    private static final int SONIC_EXTRA_FIRST_FRAME = 0xDA;
    private static final int TAILS_EXTRA_FIRST_FRAME = 0xD1;
    /** {@code dbf d5} leaves the word at -1 whenever the DPLC loader reached its count. */
    private static final int SPENT_DBF_COUNTER = 0xFFFF;

    private final RiderState playerOneState = new RiderState();
    private final RiderState playerTwoState = new RiderState();

    public S3kDezGravityTubeObjectInstance(ObjectSpawn spawn) {
        super(spawn, "DEZGravityTube");
    }

    @Override
    public int romObjectCodePointerHighWord() {
        // Obj_DEZGravityTube installs loc_48EEC or loc_4906A
        // (sonic3k.asm:95215-95238). Both expose word $0004 to the existing
        // sub_13EFC live-slot compare/refresh (sonic3k.asm:26856-26883).
        return 0x0004;
    }

    /** {@code move.b subtype(a0),d0 / bpl.s loc_48EC8} (:95216-95217). */
    private boolean isVertical() {
        return (spawn.subtype() & 0x80) != 0;
    }

    /** {@code btst #6,subtype(a0)} (:95231, :95305, :95348). */
    private boolean isWide() {
        return (spawn.subtype() & 0x40) != 0;
    }

    /** {@code andi.w #$3F,d0 / lsl.w #3,d0} into {@code $30(a0)}: the half-span. */
    private int halfSpan() {
        return (spawn.subtype() & SPAN_MASK) << SPAN_SHIFT;
    }

    private int horizontalHalfHeight() {
        return isWide() ? HORIZONTAL_HALF_HEIGHT_WIDE : HORIZONTAL_HALF_HEIGHT;
    }

    @Override
    public void releasePlayersForVisualDirection() {
        var query = services().playerQuery();
        if (query.mainPlayerOrNull() instanceof AbstractPlayableSprite player) releaseControl(player, playerOneState);
        if (query.nativeP2OrNull() instanceof AbstractPlayableSprite player) releaseControl(player, playerTwoState);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        ObjectServices objectServices = tryServices();
        AbstractPlayableSprite playerOne = asSprite(objectServices == null
                ? playerEntity : objectServices.playerQuery().mainPlayerOrNull());
        if (playerOne == null) {
            playerOne = asSprite(playerEntity);
        }
        AbstractPlayableSprite playerTwo = objectServices == null ? null
                : asSprite(objectServices.playerQuery().nativeP2OrNull());
        if (playerTwo == playerOne) {
            playerTwo = null;
        }
        // loc_48EEC (:95239-95251) and loc_4906A (:95385-95404) run the same subroutine
        // over Player_1 with p1_standing_bit and Player_2 with p2_standing_bit.
        int halfSpan = halfSpan();
        Registers clean = new Registers(P1_STANDING_BIT, halfSpan, halfSpan * 2);
        Registers forPlayerTwo = clean.withStandingBit(P2_STANDING_BIT);
        if (playerOne != null) {
            if (isVertical()) {
                forPlayerTwo = runVertical(playerOne, playerOneState, vIntRunCount, clean,
                        playerOne);
            } else {
                runFor(playerOne, playerOneState, vIntRunCount, P1_STANDING_BIT);
            }
        }
        if (playerTwo != null) {
            if (isVertical()) {
                runVertical(playerTwo, playerTwoState, vIntRunCount, forPlayerTwo, null);
            } else {
                runFor(playerTwo, playerTwoState, vIntRunCount, P2_STANDING_BIT);
            }
        }
    }

    /**
     * {@code sub_49090} for one player. When {@code dplcOwner} is Player_1, returns the d4-d6
     * the second call inherits: shipped {@code FixBugs = 0} builds only {@code addq.b
     * #p2_standing_bit-p1_standing_bit,d6} (loc_4906A, :95395-95402), so a ride that ended in
     * {@code jmp Perform_Player_DPLC} (loc_491CE, :95505-95508) hands Player_2 the loader's
     * scratch words. FixBugs's {@code moveq #p2_standing_bit,d6} would reset only d6; d4 and
     * d5 stay dirty in either build.
     */
    private Registers runVertical(AbstractPlayableSprite player, RiderState state, int vIntRunCount,
                                  Registers regs, AbstractPlayableSprite dplcOwner) {
        dropStaleRide(player, state);
        int frameBefore = player.getMappingFrame();
        boolean rode = (state.standingBits & (1 << regs.standingBit())) != 0
                ? verticalRide(player, state, vIntRunCount, regs)
                : verticalMount(player, state, vIntRunCount, regs);
        Registers next = regs.withStandingBit(P2_STANDING_BIT);
        if (dplcOwner == null || !rode) {
            return next;
        }
        return dplcRegisters(dplcOwner, player.getMappingFrame(), frameBefore, next);
    }

    /**
     * The loaders behind {@code Perform_Player_DPLC}: Sonic_Load_PLC2
     * (sonic3k.asm:25255-25296), Tails_Load_PLC2 (:29675-29711) and Knuckles_Load_PLC2
     * (:33273-33300). Each returns at once
     * when the frame equals its {@code Player_prev_frame}; the mapping frame the rider
     * carried into the tube is the frame its own pass last loaded. Otherwise d5 becomes the
     * spent {@code dbf} counter, and a non-empty list leaves d6 = the ArtUnc base and d4 =
     * the VRAM base plus {@code 2*d3} per entry, where {@code d3} is the entry's byte size.
     */
    private Registers dplcRegisters(AbstractPlayableSprite owner, int frame, int frameBefore,
                                    Registers clean) {
        frame &= 0xFF;
        if (frame == (frameBefore & 0xFF)) {
            return clean;
        }
        boolean tails = owner instanceof Tails;
        boolean knuckles = owner instanceof Knuckles;
        int table = tails ? Sonic3kConstants.DPLC_TAILS_ADDR
                : knuckles ? Sonic3kConstants.DPLC_KNUCKLES_ADDR
                : owner.isSuperSonic() ? Sonic3kConstants.DPLC_SUPER_SONIC_ADDR
                : Sonic3kConstants.DPLC_SONIC_ADDR;
        int vramBase = tails ? ART_TILE_PLAYER_2_BYTES : ART_TILE_PLAYER_1_BYTES;
        RomByteReaderView rom = romView();
        int list = table + rom.u16(table + frame * 2);
        int count = rom.u16(list);
        // Knuckles_Load_PLC2 writes d4 before its count test; Sonic's and Tails's after it.
        int d4 = knuckles ? vramBase : clean.d4();
        if (count == 0) {
            return new Registers(clean.standingBit(), d4, SPENT_DBF_COUNTER);
        }
        int artBase = tails
                ? (frame < TAILS_EXTRA_FIRST_FRAME ? Sonic3kConstants.ART_UNC_TAILS_ADDR
                        : Sonic3kConstants.ART_UNC_TAILS_EXTRA_ADDR)
                : knuckles ? Sonic3kConstants.ART_UNC_KNUCKLES_ADDR
                : frame < SONIC_EXTRA_FIRST_FRAME ? Sonic3kConstants.ART_UNC_SONIC_ADDR
                : Sonic3kConstants.ART_UNC_SONIC_EXTRA_ADDR;
        d4 = vramBase;
        for (int entry = 0; entry < count; entry++) {
            int word = rom.u16(list + 2 + entry * 2);
            // lsr.w #8,d3 / andi.w #$F0,d3 / addi.w #$10,d3, then add.w d3,d4 twice.
            int bytes = ((word >> 8) & 0xF0) + 0x10;
            d4 = (d4 + bytes * 2) & 0xFFFF;
        }
        // addq.b #p2_standing_bit-p1_standing_bit,d6, and btst/bset Dn,<ea> use bits 0-2.
        int standingBit = ((artBase & 0xFF) + (P2_STANDING_BIT - P1_STANDING_BIT)) & 7;
        return new Registers(standingBit, d4, SPENT_DBF_COUNTER);
    }

    private RomByteReaderView romView() {
        try {
            var reader = services().romReader();
            return reader::readU16BE;
        } catch (IOException e) {
            throw new UncheckedIOException("Perform_Player_DPLC needs the player DPLC tables", e);
        }
    }

    @FunctionalInterface
    private interface RomByteReaderView {
        int u16(int address);
    }

    /**
     * {@code d4}/{@code d5} are {@code sub_49090}'s biased Y window and {@code d6} its
     * {@code status(a0)} standing bit.
     */
    private record Registers(int standingBit, int d4, int d5) {
        Registers withStandingBit(int bit) {
            return new Registers(bit, d4, d5);
        }
    }

    /**
     * RideObject_SetRide (sonic3k.asm:42065-42069) and sub_33C34 (:70207-70211) clear the
     * previous interact owner's standing bit before assigning the new one. When another
     * gravity tube took the rider, its catch already cleared exactly the bit its d6 named
     * ({@link #clearPreviousTubeBit}), so whatever bits remain here are still live in the ROM:
     * this tube keeps passing the rider through {@code loc_4917A} while {@code Status_OnObj}
     * is set. For any other new owner the live latch stays the engine's stand-in.
     */
    private void dropStaleRide(AbstractPlayableSprite player, RiderState state) {
        Object latched = player.getLatchedSolidObjectInstance();
        if (state.standingBits != 0 && latched != this
                && !(latched instanceof S3kDezGravityTubeObjectInstance)) {
            state.standingBits = 0;
        }
    }

    /**
     * The {@code bclr d6,status(a3)} that RideObject_SetRide (:42065-42069) and sub_33C34
     * (:70207-70211) apply to the rider's current interact when {@code Status_OnObj} is set.
     * Only the bit this catch's d6 names is cleared; a dirty Player_2 d6 can leave the old
     * tube's clean bit set.
     */
    private void clearPreviousTubeBit(AbstractPlayableSprite player, RiderState state,
                                      int standingBit) {
        if (player.isOnObject()
                && player.getLatchedSolidObjectInstance() instanceof S3kDezGravityTubeObjectInstance previous) {
            RiderState previousState = state == playerOneState
                    ? previous.playerOneState : previous.playerTwoState;
            previousState.standingBits &= ~(1 << standingBit);
        }
    }

    /** The rider's byte in {@code _unkF7B0}, shared by every gravity tube. */
    private int angle(RiderState state) {
        S3kDezZoneRuntimeState dez = dezState();
        return dez != null ? dez.gravityTubeAngle(playerIndex(state)) : state.angle;
    }

    private void setAngle(RiderState state, int angle) {
        S3kDezZoneRuntimeState dez = dezState();
        if (dez != null) {
            dez.setGravityTubeAngle(playerIndex(state), angle & 0xFF);
        } else {
            state.angle = angle & 0xFF;
        }
    }

    private int playerIndex(RiderState state) {
        return state == playerOneState ? 0 : 1;
    }

    /** Hosts without Death Egg runtime state (Stageplay, unit fixtures) keep a local byte. */
    private S3kDezZoneRuntimeState dezState() {
        ObjectServices objectServices = tryServices();
        if (objectServices == null || objectServices.zoneRuntimeRegistry() == null) {
            return null;
        }
        return S3kRuntimeStates.currentDez(objectServices.zoneRuntimeRegistry()).orElse(null);
    }

    private void runFor(AbstractPlayableSprite player, RiderState state, int vIntRunCount,
                        int standingBit) {
        dropStaleRide(player, state);
        if (state.standingBits != 0) {
            horizontalRide(player, state, vIntRunCount);
        } else {
            horizontalMount(player, state, standingBit);
        }
    }

    // ---- horizontal body: loc_48EEC / sub_48F12 ----

    /** {@code sub_48F12} :95262-95298. */
    private void horizontalMount(AbstractPlayableSprite player, RiderState state, int standingBit) {
        int halfSpan = halfSpan();
        int dx = (player.getCentreX() - getX() + halfSpan) & 0xFFFF;
        if (dx >= halfSpan * 2) {
            return;
        }
        int halfHeight = horizontalHalfHeight();
        int dyRaw = (short) (player.getCentreY() - getY());
        int dy = (dyRaw + halfHeight) & 0xFFFF;
        if (dy >= halfHeight * 2) {
            return;
        }
        if (isIgnorable(player)) {
            return;
        }
        clearPreviousTubeBit(player, state, standingBit);
        setRide(player);
        // lsr.w #3,d1 then, for the bit 6 tube, lsr.w #1 again (:95284-95289). d1 is the
        // biased dy that the band test just accepted, so the index is always in range.
        int index = dy >> 3;
        int[] table = MOUNT_ANGLES_WIDE;
        if (isWide()) {
            index >>= 1;
        } else {
            table = MOUNT_ANGLES;
        }
        setAngle(state, table[Math.min(index, table.length - 1)]);
        state.standingBits = 1 << standingBit;
        player.setFlipType(RIDE_FLIP_TYPE);
        publishTubeAnimationWord(player);
        if (player.getGSpeed() == 0) {
            player.setGSpeed((short) 1);
        }
    }

    /** {@code loc_48FA4} :95308-95376. */
    private void horizontalRide(AbstractPlayableSprite player, RiderState state,
                                int vIntRunCount) {
        if (player.getAir()) {
            // loc_48FF6 (:95338-95339): an airborne rider leaves with y_vel zeroed first.
            player.setYSpeed((short) 0);
            horizontalExit(player, state);
            return;
        }
        int halfSpan = halfSpan();
        int dx = (player.getCentreX() - getX() + halfSpan) & 0xFFFF;
        if (dx >= halfSpan * 2) {
            horizontalExit(player, state);
            return;
        }
        if (!player.isOnObject()) {
            return;
        }
        int amplitude = isWide() ? LIFT_AMPLITUDE_WIDE : LIFT_AMPLITUDE;
        int step = isWide() ? ANGLE_STEP_WIDE : ANGLE_STEP;
        // GetSineCosine returns the cosine in d1 (:3057); muls.w d0,d1 / swap d1 keeps the
        // high word, which is the 8.8 cosine scaled by the amplitude (:95353-95358).
        int angle = angle(state);
        int lift = (TrigLookupTable.cosHex(angle) * amplitude) >> 16;
        NativePositionOps.writeYPosPreserveSubpixel(player, (getY() + lift) & 0xFFFF);
        player.setFlipAngle(angle);
        setAngle(state, angle + step);
        if (player.getGSpeed() == 0) {
            player.setGSpeed((short) 1);
            publishTubeAnimationWord(player);
        }
        // loc_4904A (:95366-95369): eori.b #2,render_flags(a1) every frame the flag is set.
        // The engine composes the player's drawn Y flip from the flag at the draw already,
        // so the XOR's net effect is carried there; nothing is written here.
        playTunnelSfx(vIntRunCount);
    }

    /**
     * {@code loc_48FBA} :95318-95337. The reverse-gravity row is a <em>reflection</em> of
     * {@code flip_angle} about the horizontal, not a negation: {@code addi.b #$40,d0},
     * {@code neg.b d0}, {@code subi.b #$40,d0}.
     */
    private void horizontalExit(AbstractPlayableSprite player, RiderState state) {
        player.setOnObject(false);
        releaseRide(player);
        state.standingBits = 0;
        player.setFlipsRemaining(0);
        player.setFlipSpeed(EXIT_FLIP_SPEED);
        player.setAir(true);
        if (!reverseGravityActive()) {
            return;
        }
        int flipAngle = (player.getFlipAngle() + 0x40) & 0xFF;
        flipAngle = (-flipAngle) & 0xFF;
        player.setFlipAngle((flipAngle - 0x40) & 0xFF);
    }

    // ---- vertical body: loc_4906A / sub_49090 ----

    /** {@code sub_49090} :95409-95459. Returns whether the call reached loc_4917A's ride. */
    private boolean verticalMount(AbstractPlayableSprite player, RiderState state,
                                  int vIntRunCount, Registers regs) {
        int dx = (player.getCentreX() - getX() + VERTICAL_HALF_WIDTH) & 0xFFFF;
        if (dx >= VERTICAL_HALF_WIDTH * 2) {
            return false;
        }
        int dy = (player.getCentreY() - getY() + regs.d4()) & 0xFFFF;
        if (dy >= regs.d5()) {
            return false;
        }
        // tst.b object_control(a1) / bmi (:95426-95427) rejects only bit 7. A rider this tube
        // already holds keeps loc_49120's bits 6 and 1, so a pass whose d6 names a clear bit
        // catches it again and restarts the swing from (a2) = 0 or $80.
        if (isIgnorable(player)
                || (player.isObjectControlled() && !player.isObjectControlAllowsCpu())) {
            return false;
        }
        clearPreviousTubeBit(player, state, regs.standingBit());
        setRide(player);
        // sub_33C34's bset d6,status(a0) (:70226): the bit this call's d6 names.
        state.standingBits |= 1 << regs.standingBit();
        player.setAngle((byte) 0xC0);
        player.setDirection(com.openggf.physics.Direction.RIGHT);
        // move.b #0,(a2) then #$80 when the player is left of the tube (:95442-95446).
        setAngle(state, (short) (player.getCentreX() - getX()) < 0 ? 0x80 : 0);
        // move.w y_vel(a1),ground_vel(a1) / neg.w (:95448-95449).
        int groundVel = -player.getYSpeed();
        if ((short) (player.getCentreY() - getY()) < 0) {
            player.setAngle((byte) 0x40);
            groundVel = -groundVel;
        }
        player.setGSpeed((short) groundVel);
        // loc_49120 sets only object_control bits 6 and 1. Bit 0 remains clear,
        // so Sonic_Control (loc_10BFC) still integrates the rider along angle $40/$C0.
        // Suppressing the engine movement loop freezes Y forever inside the tube.
        ObjectControlState.nativeBits0To6CpuAllowedMovementActive().applyTo(player);
        // The $42 control byte also skips the ground wall probe while the
        // player integrates along the shaft (loc_14B7A, sonic3k.asm:27996-28015).
        player.setSuppressGroundWallCollision(true);
        player.setObjectMappingFrameControl(true);
        publishTubeAnimationWord(player);
        player.setFlipAngle(0);
        return verticalRide(player, state, vIntRunCount, regs);
    }

    /** {@code loc_49142} :95462-95508. Returns whether loc_4917A's ride body ran. */
    private boolean verticalRide(AbstractPlayableSprite player, RiderState state,
                                 int vIntRunCount, Registers regs) {
        int dy = (player.getCentreY() - getY() + regs.d4()) & 0xFFFF;
        if (dy >= regs.d5()) {
            // loc_49142's exit (:95468-95475). No reverse-gravity row here, and
            // bclr d6,status(a0) drops only the bit this call's d6 names.
            ObjectControlState.none().applyTo(player);
            player.setSuppressGroundWallCollision(false);
            player.setObjectMappingFrameControl(false);
            player.setOnObject(false);
            releaseRide(player);
            state.standingBits &= ~(1 << regs.standingBit());
            player.setFlipAngle(1);
            player.setFlipsRemaining(0);
            player.setFlipSpeed(EXIT_FLIP_SPEED);
            player.setAir(true);
            return false;
        }
        if (!player.isOnObject()) {
            return false;
        }
        int angle = angle(state);
        int swing = (TrigLookupTable.cosHex(angle) * SWING_AMPLITUDE) >> 16;
        NativePositionOps.writeXPosPreserveSubpixel(player, (getX() + swing) & 0xFFFF);
        int frameIndex = angle / SWING_FRAME_DIVISOR;
        player.setMappingFrame(SWING_FRAMES[Math.min(frameIndex, SWING_FRAMES.length - 1)]);
        setAngle(state, angle + SWING_ANGLE_STEP);
        playTunnelSfx(vIntRunCount);
        return true;
    }

    private void releaseControl(AbstractPlayableSprite player, RiderState state) {
        if (state.standingBits == 0) return;
        ObjectControlState.none().applyTo(player);
        if (isVertical()) player.setSuppressGroundWallCollision(false);
        player.setObjectMappingFrameControl(false);
        player.setOnObject(false);
        releaseRide(player);
        state.standingBits = 0;
    }

    // ---- shared ----

    /** {@code cmpi.b #6,routine(a1) / bhs} plus the debug-placement gate (:95276-95279). */
    private boolean isIgnorable(AbstractPlayableSprite player) {
        return player.getDead() || player.isHurt() || player.isDebugMode();
    }

    /**
     * The ROM clears {@code Status_OnObj} at both exits ({@code loc_48FBA} :95319 and
     * {@code loc_49142}'s :95466) and leaves {@code interact(a1)} pointing at the last
     * support, which the next {@code RideObject_SetRide} overwrites. The engine's latch is
     * read together with {@code Status_OnObj}, so it is dropped here rather than left stale.
     */
    private void releaseRide(AbstractPlayableSprite player) {
        if (player.getLatchedSolidObjectInstance() == this) {
            player.setLatchedSolidObject(0, null);
        }
    }

    /**
     * Horizontal {@code RideObject_SetRide} (sonic3k.asm:42067-42089), called by
     * {@code sub_48F12} (:95276), differs from vertical {@code sub_33C34} (:70207-70227),
     * called by {@code sub_49090} (:95429-95430).
     */
    private void setRide(AbstractPlayableSprite player) {
        // Both helpers first replace interact. The live non-solid latch also keeps
        // Player_AnglePos out of terrain walk-off while Status_OnObj is set.
        player.setLatchedSolidObject(spawn.objectId(), this);
        boolean airborne = player.getAir();
        if (!isVertical()) {
            // RideObject_SetRide writes these even for an already grounded rider, then
            // publishes OnObj and clears InAir before its conditional Player_TouchFloor.
            player.setAngle((byte) 0);
            player.setYSpeed((short) 0);
            player.setGSpeed(player.getXSpeed());
            player.setOnObject(true);
            player.setAir(false);
        }
        if (airborne) {
            if (isVertical()) {
                // sub_33C34 preserves y_vel for sub_49090's subsequent ground_vel=-y_vel.
                player.setXSpeed((short) 0);
            }
            if (player.getRolling()) {
                // Player_TouchFloor (sonic3k.asm:24381-24403) adds the signed radius
                // delta to the pre-resize native centre, with gravity/angle sign changes.
                // setRolling changes top-left-backed dimensions, so restore both native
                // centres explicitly rather than adding to the already resized centre.
                int centreX = player.getCentreX();
                int centreY = player.getCentreY();
                int radiusDelta = (byte) (player.getYRadius() - player.getStandYRadius());
                if (reverseGravityActive()) {
                    radiusDelta = -radiusDelta;
                }
                if (((player.getAngle() + 0x40) & 0x80) != 0) {
                    radiusDelta = -radiusDelta;
                }
                player.setRolling(false);
                NativePositionOps.writeXPosPreserveSubpixel(player, centreX);
                NativePositionOps.writeYPosPreserveSubpixel(player, centreY + radiusDelta);
            }
            player.setPushing(false);
            player.setJumping(false);
            // RideObject_SetRide (sonic3k.asm:42067-42088) and sub_33C34
            // (sonic3k.asm:70207-70227) call Player_TouchFloor on airborne catches.
            // loc_121D8 (sonic3k.asm:24405-24414) clears tumble before the tube
            // publishes its new flip type at loc_48F6E (sonic3k.asm:95289-95293).
            player.setFlipAngle(0);
            player.setFlipType(0);
            player.setFlipTurned(false);
            player.setFlipsRemaining(0);
        }
        player.setOnObject(true);
        player.setAir(false);
    }

    /** The tube writes a word across anim and prev_anim, not animation ID 1. */
    private static void publishTubeAnimationWord(AbstractPlayableSprite player) {
        // sub_48F12 / loc_49022 / loc_49120: move.w #1,anim(a1)
        // (sonic3k.asm:95292-95296,95359-95365,95448-95454).
        // The next Animate_Tails compares 0 against 1 and clears Status_Push;
        // writing only anim=1 loses that CPU/contact side effect.
        player.setAnimationId(0);
        player.getAnimationManager().publishPreviousAnimationId(1);
    }

    /**
     * {@code move.b (Level_frame_counter+1).w,d0 / andi.b #$F,d0 / bne} (:95370-95374,
     * :95500-95504): one {@code sfx_GravityTunnel} every sixteen frames, shared by both
     * bodies and keyed on the level clock rather than on the rider.
     */
    private void playTunnelSfx(int vIntRunCount) {
        if ((vIntRunCount & SFX_PERIOD_MASK) != 0) {
            return;
        }
        ObjectServices objectServices = tryServices();
        if (objectServices != null) {
            objectServices.playSfx(Sonic3kSfx.GRAVITY_TUNNEL.id);
        }
    }

    private boolean reverseGravityActive() {
        ObjectServices objectServices = tryServices();
        GameStateManager gameState =
                objectServices == null ? null : objectServices.gameState();
        return gameState != null && gameState.isReverseGravityActive();
    }

    private static AbstractPlayableSprite asSprite(PlayableEntity entity) {
        return entity instanceof AbstractPlayableSprite sprite ? sprite : null;
    }

    /** Test accessors. */
    public boolean isRidingForTest(boolean playerOne) {
        return (playerOne ? playerOneState : playerTwoState).standingBits != 0;
    }

    /** The {@code status(a0)} standing bits this player currently holds. */
    public int standingBitsForTest(boolean playerOne) {
        return (playerOne ? playerOneState : playerTwoState).standingBits;
    }

    public int angleForTest(boolean playerOne) {
        return angle(playerOne ? playerOneState : playerTwoState);
    }

    public boolean isVerticalForTest() {
        return isVertical();
    }

    public boolean isWideForTest() {
        return isWide();
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // dbglistobj Obj_DEZGravityTube carries no mappings; the visible tunnel is level art.
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        return super.captureRewindState(context)
                .withObjectSubclassExtra(new RewindExtra(
                        playerOneState.standingBits, playerOneState.angle,
                        playerTwoState.standingBits, playerTwoState.angle));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot,
                                   RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        if (snapshot.objectSubclassExtra() instanceof RewindExtra extra) {
            playerOneState.standingBits = extra.playerOneStandingBits();
            playerOneState.angle = extra.playerOneAngle();
            playerTwoState.standingBits = extra.playerTwoStandingBits();
            playerTwoState.angle = extra.playerTwoAngle();
        }
    }

    private record RewindExtra(int playerOneStandingBits, int playerOneAngle,
                               int playerTwoStandingBits, int playerTwoAngle)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra { }

    /**
     * The ROM keeps the standing bits in the object's own {@code status} and the angle byte
     * in the per-player global {@code _unkF7B0}. A dirty Player_2 d6 can leave two tubes
     * holding one rider, so the angle lives in {@link S3kDezZoneRuntimeState}; the local
     * {@link #angle} serves only hosts without that state.
     */
    private static final class RiderState {
        /**
         * The {@code status(a0)} bits this player set. Player_1 always uses bit 3. Player_2
         * uses bit 4 on a clean pass, or the {@code FixBugs = 0} bit its inherited d6 names
         * after Player_1's DPLC load (loc_4906A :95395-95402); the two are independent bits.
         */
        private int standingBits;
        private int angle;
    }
}
