package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameStateManager;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * SKL {@code $58}, {@code Obj_DEZGravitySwitch} (sonic3k.asm:94846-94956).
 *
 * <p>The five Death Egg act 2 pressure pads. Unlike {@code $5B}, which <em>writes</em>
 * {@code Reverse_gravity_flag} from a crossing direction, this one <strong>toggles</strong>
 * it — {@code eori.b #1,(Reverse_gravity_flag).w} at {@code loc_48B7E} (:94925) — so the
 * same pad turns gravity on and off on alternate presses and the level needs only one of
 * them per room.
 *
 * <p>Three routines, in ROM order:
 *
 * <ol>
 *   <li><b>Armed</b> ({@code loc_48AD6}, :94855-94884). {@code SolidObjectFull} with
 *       {@code d1 = $1B, d2 = 8, d3 = 9}. A press is {@code d6 & $14} — Player 1's top
 *       <em>and</em> bottom contact bits, which is why the pad works from either face and
 *       therefore under either gravity. Player 2's pair is {@code $28} and only ever
 *       reaches the rider release, never the toggle. On a press the pad sinks 8 px
 *       (negated by its own {@code render_flags} bit 1), plays {@code sfx_Transporter},
 *       releases both players through {@code sub_48B40}, and sets {@code $30 = 3}.</li>
 *   <li><b>Counting</b> ({@code loc_48B7E}, :94922-94929). {@code subq.w #1,$30} each
 *       frame; on the frame the counter goes negative — the <em>fourth</em> update after
 *       the press — it toggles the flag, sets {@code $30 = 19} and moves on.</li>
 *   <li><b>Rearming</b> ({@code loc_48B9C}, :94932-94956). Still solid. While anything is
 *       standing on it ({@code btst #Status_OnObj,status(a0)}) the counter is reset to 0
 *       every frame, so the pad cannot rearm underneath a player who never left. Once
 *       clear, twenty frames later it rises back by the same 8 px and re-arms.</li>
 * </ol>
 *
 * <p>{@code sub_48B40} (:94891-94920) is the rider release and it is deliberately
 * <em>asymmetric</em>: the whole velocity/state wipe (anim, flip_type, double_jump_flag,
 * jumping, spin_dash_flag, ground_vel, x_vel, y_vel, {@code Status_InAir} set,
 * {@code Status_OnObj} cleared) runs for a player unconditionally, and only the final
 * {@code add.w d0,y_pos(a1)} nudge is masked by that player's own contact bits. It returns
 * immediately when {@code object_control(a1)} is non-zero.
 */
public final class S3kDezGravitySwitchObjectInstance extends AbstractObjectInstance
        implements SolidObjectProvider, SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional,
        RomObjectCodePointerProvider {

    @Override
    public int romObjectCodePointerHighWord() {
        // Obj_DEZGravitySwitch (sonic3k.asm:94846) installs
        // loc_48AD6 (:94855), loc_48B7E (:94916) and loc_48B9C (:94927).
        // Every routine is $0004xxxx. Its SolidObjectFull rides publish Status_OnObj with this
        // interact, so sub_13EFC (sonic3k.asm:26856-26883) reads the word for the Tails CPU.
        return 0x0004;
    }


    // Native pressure-pad animation toggles gravity; the pad has no horizontal-facing body.

    /** ROM {@code SolidObjectFull} arguments at :94856-94859: {@code d1 = $1B, d2 = 8, d3 = 9}. */
    private static final SolidObjectParams SOLID_PARAMS = SolidObjectParams.of(0x1B, 8, 9);

    /** ROM {@code move.w #3,$30(a0)} (:94868): the toggle lands on the fourth update after it. */
    private static final int TOGGLE_DELAY = 3;

    /** ROM {@code move.w #20-1,$30(a0)} (:94926). */
    private static final int REARM_DELAY = 19;

    /** ROM {@code moveq #8,d0} (:94869, :94949), negated by {@code render_flags} bit 1. */
    private static final int SINK_PIXELS = 8;

    private enum Routine { ARMED, COUNTING, REARMING }

    private Routine routine = Routine.ARMED;
    private int timer;
    private int mappingFrame;
    private boolean sunk;

    /** {@code loc_48AD6}'s swapped {@code d6} masks for Player 1 / Player 2 (:94855-94863). */
    private static final int P1_TOP_BOTTOM = 0x14;
    private static final int P2_TOP_BOTTOM = 0x28;

    public S3kDezGravitySwitchObjectInstance(ObjectSpawn spawn) {
        super(spawn, "DEZGravitySwitch");
    }

    @Override
    public SolidObjectParams getSolidParams() {
        return SOLID_PARAMS;
    }

    /**
     * {@code loc_48AD6} and {@code loc_48B9C} call {@code SolidObjectFull} at the top of
     * the routine and branch on its result in the same frame; {@code loc_48B7E} makes no
     * solid call at all. The landing frame is therefore the press frame.
     */
    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        switch (routine) {
            case ARMED -> {
                // loc_48AD6 (:94855-94863): SolidObjectFull, swap d6, andi.w #$14,d0.
                int contactBits = contactBits(checkpointAll());
                if ((contactBits & P1_TOP_BOTTOM) != 0) {
                    press(contactBits);
                }
            }
            case COUNTING -> {
                // loc_48B7E (:94922-94929): subq.w #1,$30 / bpl.s loc_48B96.
                if (--timer < 0) {
                    timer = REARM_DELAY;
                    toggleFlag();
                    routine = Routine.REARMING;
                }
            }
            case REARMING -> {
                // loc_48B9C (:94927-94933): SolidObjectFull, then btst #Status_OnObj,status(a0).
                // Bit 3 is p1_standing_bit, so only Player 1 standing holds the pad down.
                SolidCheckpointBatch batch = checkpointAll();
                if (playerOneStanding(batch)) {
                    timer = 0;
                } else if (--timer < 0) {
                    mappingFrame = 0;
                    applySink(false);
                    routine = Routine.ARMED;
                }
            }
            default -> { }
        }
    }

    /**
     * The swapped {@code d6} of {@code SolidObjectFull}: bit 4/5 is a new landing
     * ({@code addi.b #$11,d4 / bset d4,d6} at loc_1E17E, sonic3k.asm:41674-41675) and
     * bit 2/3 a hit from below or a crush ({@code addi.b #$F,d4}, loc_1E11A, :41623-41625
     * and :41644-41646), for Player 1 / Player 2. A rider who was already standing takes
     * the {@code MvSonicOnPtfm} branch (loc_1DCAC, :41083-41085) and sets neither.
     */
    private int contactBits(SolidCheckpointBatch batch) {
        if (batch == null) {
            return 0;
        }
        return contactBits(contact(batch, services().playerQuery().mainPlayerOrNull()), 0x10, 0x04)
                | contactBits(contact(batch, nativePlayerTwo()), 0x20, 0x08);
    }

    private static PlayerSolidContactResult contact(SolidCheckpointBatch batch, PlayableEntity player) {
        // A detached margin preview has no riders. Its empty contact map rejects null keys.
        return player == null ? null : batch.perPlayer().get(player);
    }

    private static int contactBits(PlayerSolidContactResult result, int topBit, int bottomBit) {
        if (result == null) {
            return 0;
        }
        if (result.kind() == ContactKind.TOP && result.standingNow() && !result.standingLastFrame()) {
            return topBit;
        }
        if (result.kind() == ContactKind.BOTTOM || result.kind() == ContactKind.CRUSH) {
            return bottomBit;
        }
        return 0;
    }

    private boolean playerOneStanding(SolidCheckpointBatch batch) {
        if (batch == null) {
            return false;
        }
        PlayerSolidContactResult result = contact(batch, services().playerQuery().mainPlayerOrNull());
        return result != null && result.standingNow();
    }

    private PlayableEntity nativePlayerTwo() {
        var query = services().playerQuery();
        PlayableEntity two = query.nativeP2OrNull();
        return two == query.mainPlayerOrNull() ? null : two;
    }

    private void press(int contactBits) {
        mappingFrame = 1;
        timer = TOGGLE_DELAY;
        routine = Routine.COUNTING;
        applySink(true);
        // loc_48B16 (:94873-94882): the pad's own d0 (8, negated for a Y-flipped pad)
        // nudges each player whose contact bits are in its own mask.
        int nudge = (spawn.renderFlags() & 2) != 0 ? -SINK_PIXELS : SINK_PIXELS;
        var query = services().playerQuery();
        releaseRider(query.mainPlayerOrNull(), (contactBits & P1_TOP_BOTTOM) != 0, nudge);
        releaseRider(nativePlayerTwo(), (contactBits & P2_TOP_BOTTOM) != 0, nudge);
        // loc_48B16's moveq #signextendB(sfx_Transporter),d0 and sound call (:94873-94884), inside
        // the press branch: the toggle four updates later and the rearm are both silent.
        ObjectServices objectServices = tryServices();
        if (objectServices != null) {
            objectServices.playSfx(Sonic3kSfx.TRANSPORTER.id);
        }
    }

    /**
     * {@code sub_48B40} (:94892-94911), called for Player_1 and then Player_2 on every
     * press. The state wipe runs for any player whose {@code object_control} is clear,
     * wherever that player is; only {@code add.w d0,y_pos(a1)} is masked by the
     * player's own contact bits.
     */
    private void releaseRider(PlayableEntity entity, boolean touched, int nudge) {
        if (!(entity instanceof AbstractPlayableSprite player) || player.isObjectControlled()) {
            return;
        }
        player.setAnimationId(0);
        player.setFlipType(0);
        player.setDoubleJumpFlag(0);
        player.setJumping(false);
        player.setSpindash(false);
        player.setGSpeed((short) 0);
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setAir(true);
        player.setOnObject(false);
        if (touched) {
            NativePositionOps.addYPosPreserveSubpixel(player, nudge);
        }
    }

    /** {@code eori.b #1,(Reverse_gravity_flag).w} (:94925): a toggle, not a write. */
    private void toggleFlag() {
        ObjectServices objectServices = tryServices();
        GameStateManager gameState = objectServices == null ? null : objectServices.gameState();
        if (gameState == null) {
            return;
        }
        gameState.setReverseGravityActive(!com.openggf.game.GameStateInternalAccess.nativeReverseGravity(gameState));
    }

    /**
     * The pad's own 8 px travel. {@code btst #1,render_flags(a0)} (:94870, :94950) negates
     * it for a Y-flipped placement, so a pad mounted on a ceiling sinks upward.
     */
    private void applySink(boolean down) {
        if (sunk == down) {
            return;
        }
        int delta = (spawn.renderFlags() & 2) != 0 ? -SINK_PIXELS : SINK_PIXELS;
        updateDynamicSpawn(getX(), (getY() + (down ? delta : -delta)) & 0xFFFF);
        sunk = down;
    }

    /** Test/diagnostic accessors for the routine the pad is in. */
    public boolean isPressed() {
        return routine != Routine.ARMED;
    }

    public int mappingFrameForTest() {
        return mappingFrame;
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        return super.captureRewindState(context)
                .withObjectSubclassExtra(new RewindExtra(routine, timer, mappingFrame, sunk));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot,
                                   RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        if (snapshot.objectSubclassExtra() instanceof RewindExtra extra) {
            routine = extra.routine();
            timer = extra.timer();
            mappingFrame = extra.mappingFrame();
            sunk = extra.sunk();
        }
    }

    private record RewindExtra(Routine routine, int timer, int mappingFrame, boolean sunk)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra { }

    /**
     * {@code Map_DEZGravitySwitch} through {@code make_art_tile(ArtTile_DEZMisc+$143,1,0)}
     * (:94847-94848): two frames from the level's own {@code ArtTile_DEZMisc} block, frame 0
     * the armed 32x16 pad and frame 1 the two-piece pressed pose. The placement's own
     * {@code render_flags} flip bits are kept -- the header only ever ORs bit 2 (:94849) --
     * so a pad mounted on a ceiling draws upside down as well as sinking upward.
     */
    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        ObjectRenderManager renderManager = getRenderManager();
        if (renderManager == null) {
            return;
        }
        PatternSpriteRenderer renderer =
                renderManager.getRenderer(Sonic3kObjectArtKeys.DEZ_GRAVITY_SWITCH);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        renderer.drawFrameIndex(mappingFrame, getX(), getY(),
                (spawn.renderFlags() & 1) != 0, (spawn.renderFlags() & 2) != 0);
    }

    /** ROM {@code move.w #$280,priority(a0)} (:94851). */
    @Override
    public int getPriorityBucket() {
        return RenderPriority.fromS3kWord(0x280);
    }
}
