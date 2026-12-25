package com.openggf.game.sonic3k.objects;

import com.openggf.debug.DebugColor;
import com.openggf.debug.DebugRenderContext;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindStateful;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.DormantObjectPresentationAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SpawnTrailingZeroIntsRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Object 0x36 - HCZ Breakable Bar (Hydrocity Zone).
 * <p>
 * A horizontal or vertical bar the player grabs onto and can slide along.
 * The player is held in a hanging animation and can move along the bar axis
 * using the D-pad. Pressing A/B/C releases the player and may trigger bar
 * destruction (unless subtype bit 6 is set for non-destructive release).
 * <p>
 * The bar also has an optional countdown timer (subtype bits 0-3) that triggers
 * destruction when it reaches zero while a player is captured.
 * <p>
 * Subtype encoding:
 * <ul>
 *   <li>Bit 7: Orientation. 0 = vertical, 1 = horizontal.</li>
 *   <li>Bit 6: Non-destructive release. If set, ABC releases player without breaking bar.</li>
 *   <li>Bits 4-5: Size index (0, 1, 2) into the size configuration table.</li>
 *   <li>Bits 0-3: Timer multiplier. value * 60 = break countdown frames. 0 = no timer.</li>
 * </ul>
 * <p>
 * ROM references: Obj_HCZBreakableBar (sonic3k.asm:42771), loc_1ED8E (vertical init),
 * loc_1EDB0 (vertical update), loc_1EF64 (horizontal update), sub_1EDEC (vertical capture),
 * sub_1EFA0 (horizontal capture), loc_1EEEC (vertical break), loc_1F09A (horizontal break).
 */
public class HCZBreakableBarObjectInstance extends AbstractObjectInstance implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {

    // ===== Art constants =====
    // ROM: make_art_tile(ArtTile_HCZMisc, 2, 0)
    private static final String ART_KEY = Sonic3kObjectArtKeys.HCZ_BREAKABLE_BAR;

    // ROM: move.w #$200,priority(a0) => bucket 4
    private static final int PRIORITY = 4;

    // ===== Size configuration table (byte_1ED1A, 3 entries of 4 bytes) =====
    // {halfExtent, totalExtent, widthOrHeight, mappingFrame}
    private static final int[][] SIZE_TABLE = {
            {0x14, 0x28, 0x20, 0},  // Size 0: 20px extent, 40px total, frame 0/4
            {0x24, 0x48, 0x30, 1},  // Size 1: 36px extent, 72px total, frame 1/5
            {0x34, 0x68, 0x40, 2},  // Size 2: 52px extent, 104px total, frame 2/6
    };

    // ROM: Hanging animation IDs
    // Vertical: move.b #$11,anim(a1) (sonic3k.asm)
    private static final int HANG_ANIM_VERTICAL = 0x11;
    // Horizontal: move.b #$14,anim(a1) (sonic3k.asm)
    private static final int HANG_ANIM_HORIZONTAL = 0x14;

    // ROM: Release cooldown = $3C frames (60 frames)
    private static final int RELEASE_COOLDOWN = 0x3C;

    // ROM: Capture proximity for cross-axis: player within $14-$24 offset
    private static final int CAPTURE_CROSS_MIN = 0x14;
    private static final int CAPTURE_CROSS_MAX = 0x24;
    private static final int HORIZONTAL_CAPTURE_Y_MIN_OFFSET = -0x14;
    private static final int HORIZONTAL_CAPTURE_Y_MAX_OFFSET = -0x04;

    // ROM: addi.w #$14,d0 / move.w d0,x_pos(a1) — player offset from bar center
    // Vertical bar: player hangs 0x14 (20px) to the right of the bar
    // Horizontal bar: player hangs 0x14 (20px) above the bar
    private static final int PLAYER_HANG_OFFSET = 0x14;

    // Debris gravity: addi.w #8,y_vel(a1) per frame (ROM: sub_1F188 children)
    private static final int DEBRIS_GRAVITY = 8;

    // Vertical break velocity: x_vel=$400, y_vel=0
    private static final int VERTICAL_BREAK_X_VEL = 0x400;
    private static final int VERTICAL_BREAK_Y_VEL = 0;

    // Horizontal break velocity: x_vel=0, y_vel=-$400
    private static final int HORIZONTAL_BREAK_X_VEL = 0;
    private static final int HORIZONTAL_BREAK_Y_VEL = -0x400;

    // Mapping frame offsets: horizontal frames start at 4
    private static final int HORIZONTAL_FRAME_OFFSET = 4;
    // Debris frame: 3 for vertical, 7 for horizontal
    private static final int VERTICAL_DEBRIS_FRAME = 3;
    private static final int HORIZONTAL_DEBRIS_FRAME = 7;

    // The cartridge divides the half-extent by four. Adjacent pieces are eight pixels apart.
    private static final int PIECE_HALF_SIZE = 4;

    // ===== Instance state =====

    private int x;
    private int y;
    private int subtype;
    private boolean isHorizontal;
    private boolean nonDestructiveRelease;
    private int sizeIndex;

    // From size table
    private int halfExtent;
    private int totalExtent;
    private int widthOrHeight;
    private int mappingFrame;

    // Effective collision dimensions
    private int widthPixels;
    private int heightPixels;

    // Timer: counts down per frame while any player is captured
    private int breakTimer;
    private boolean hasTimer;

    // Per-player capture state — ROM: $32/$33 (captured flag), $34/$35 (cooldown)
    private final CaptureState[] nativeStates = {new CaptureState(), new CaptureState()};
    private final Map<AbstractPlayableSprite, CaptureState> extensionStates = new IdentityHashMap<>();
    private AbstractPlayableSprite p1Owner;
    private AbstractPlayableSprite p2Owner;

    // Destruction state — ROM: $3A(a0)
    private boolean triggerBreak;
    private boolean broken;
    private int debrisDelay;
    private final SubpixelMotion.State debrisMotion = new SubpixelMotion.State(0, 0, 0, 0, 0, 0);

    public HCZBreakableBarObjectInstance(ObjectSpawn spawn) {
        super(spawn, "HCZBreakableBar");
        this.x = spawn.x();
        this.y = spawn.y();
        this.subtype = spawn.subtype() & 0xFF;

        // ROM: Bit 7 = orientation
        this.isHorizontal = (subtype & 0x80) != 0;

        // ROM: Bit 6 = non-destructive release
        this.nonDestructiveRelease = (subtype & 0x40) != 0;

        // ROM: Bits 4-5 = size index (clamped to 0-2)
        this.sizeIndex = Math.min((subtype >> 4) & 0x03, 2);

        // ROM: Bits 0-3 = timer multiplier
        int timerMultiplier = subtype & 0x0F;
        this.hasTimer = timerMultiplier > 0;
        this.breakTimer = timerMultiplier * 60;

        // Resolve size configuration
        int[] sizeConfig = SIZE_TABLE[sizeIndex];
        this.halfExtent = sizeConfig[0];
        this.totalExtent = sizeConfig[1];
        this.widthOrHeight = sizeConfig[2];

        if (isHorizontal) {
            // ROM: horizontal - width = size table byte 2, height = 4
            this.widthPixels = widthOrHeight;
            this.heightPixels = 4;
            // Frame offset: horizontal frames start at 4
            this.mappingFrame = sizeConfig[3] + HORIZONTAL_FRAME_OFFSET;
        } else {
            // ROM: vertical - width = 4, height = size table byte 2
            this.widthPixels = 4;
            this.heightPixels = widthOrHeight;
            this.mappingFrame = sizeConfig[3];
        }
    }

    // ===== Update =====

    @Override
    public void releasePlayersForVisualDirection() {
        onUnload();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (broken) {
            stepFirstPiece();
            if (!isWithinSolidContactBounds()) {
                // loc_1EBAA (sonic3k.asm:42686-42693) clears the placement's
                // saved bit when the original piece finally leaves the screen.
                ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            }
            return;
        }

        AbstractPlayableSprite updatePlayer =
                playerEntity instanceof AbstractPlayableSprite sprite ? sprite : null;
        NativePlayerSlots players = nativePlayerSlots(updatePlayer);
        if (players.p1() == null && players.p2() == null) return;
        bindNativeState(nativeStates[0], p1Owner, players.p1());
        p1Owner = players.p1();
        bindNativeState(nativeStates[1], p2Owner, players.p2());
        p2Owner = players.p2();

        // ROM: loc_1EDB0 / loc_1EF64 — timer countdown while ANY player is captured.
        // tst.w (a2) tests the word at $32, which is nonzero if $32 or $33 is set.
        boolean anyCaptured = nativeStates[0].captured || nativeStates[1].captured
                || extensionStates.values().stream().anyMatch(state -> state.captured);
        if (hasTimer && anyCaptured) {
            breakTimer--;
            if (breakTimer <= 0) {
                performBreak(players);
                return;
            }
        }

        // ROM: calls sub_1EDEC/sub_1EFA0 for Player 1 (d2=0), then Player 2 (d2=1)
        if (players.p1() != null) {
            processPlayerCapture(players.p1(), nativeStates[0], 0);
        }

        // Process sidekick (Player 2)
        if (players.p2() != null) {
            processPlayerCapture(players.p2(), nativeStates[1], 1);
        }
        List<PlayableEntity> participants = services().playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED);
        for (PlayableEntity candidate : participants) {
            if (candidate instanceof AbstractPlayableSprite extension
                    && extension != players.p1() && extension != players.p2()) {
                processPlayerCapture(extension, extensionStates.computeIfAbsent(
                        extension, ignored -> new CaptureState()), -1);
            }
        }
        releaseMissingExtensions(participants);

        // ROM: tst.b $3A(a0) / bne loc_1EEEC — break flag from ABC release
        if (triggerBreak) {
            performBreak(players);
            return;
        }
    }

    private NativePlayerSlots nativePlayerSlots(AbstractPlayableSprite updatePlayer) {
        ObjectPlayerQuery query = services().playerQuery();
        PlayableEntity main = query.mainPlayerOrNull();
        if (!(main instanceof AbstractPlayableSprite) && updatePlayer != null) {
            main = updatePlayer;
        }

        AbstractPlayableSprite p1 = (main instanceof AbstractPlayableSprite sprite) ? sprite : null;
        AbstractPlayableSprite p2 = null;
        for (PlayableEntity candidate : query.playersFor(ObjectPlayerParticipationPolicy.NATIVE_P1_P2)) {
            if (candidate == main || !(candidate instanceof AbstractPlayableSprite sprite)) {
                continue;
            }
            p2 = sprite;
            break;
        }
        if (p2 == p1) {
            p2 = null;
        }
        return new NativePlayerSlots(p1, p2);
    }

    private record NativePlayerSlots(AbstractPlayableSprite p1, AbstractPlayableSprite p2) {
    }

    @Override
    public void onUnload() {
        releaseOwnedPlayer(p1Owner, nativeStates[0], 0);
        releaseOwnedPlayer(p2Owner, nativeStates[1], 1);
        for (Map.Entry<AbstractPlayableSprite, CaptureState> entry : extensionStates.entrySet()) {
            releaseOwnedPlayer(entry.getKey(), entry.getValue(), -1);
        }
        extensionStates.clear();
    }

    private void bindNativeState(CaptureState nativeState,
            AbstractPlayableSprite previousOwner, AbstractPlayableSprite currentOwner) {
        if (previousOwner == currentOwner) return;
        if (previousOwner != null && nativeState.isLive()) {
            extensionStates.computeIfAbsent(previousOwner, ignored -> new CaptureState()).copyFrom(nativeState);
        }
        nativeState.clear();
        if (currentOwner != null) {
            CaptureState restored = extensionStates.remove(currentOwner);
            if (restored != null) nativeState.copyFrom(restored);
        }
    }

    private void releaseMissingExtensions(List<PlayableEntity> participants) {
        for (Map.Entry<AbstractPlayableSprite, CaptureState> entry
                : new ArrayList<>(extensionStates.entrySet())) {
            if (containsIdentity(participants, entry.getKey())) continue;
            releaseOwnedPlayer(entry.getKey(), entry.getValue(), -1);
            extensionStates.remove(entry.getKey());
        }
    }

    private void releaseOwnedPlayer(AbstractPlayableSprite player, CaptureState state, int nativeIndex) {
        if (player != null && state.captured) releasePlayer(player, state, nativeIndex);
        state.clear();
    }

    private static boolean containsIdentity(List<PlayableEntity> participants, PlayableEntity target) {
        for (PlayableEntity participant : participants) if (participant == target) return true;
        return false;
    }

    private static final class CaptureState implements RewindStateful<CaptureState.Snapshot> {
        private boolean captured;
        private int releaseCooldown;
        private boolean isLive() { return captured || releaseCooldown != 0; }
        private void clear() { captured = false; releaseCooldown = 0; }
        private void copyFrom(CaptureState other) {
            captured = other.captured; releaseCooldown = other.releaseCooldown;
        }
        @Override public Snapshot captureRewindStateValue() {
            return new Snapshot(captured, releaseCooldown);
        }
        @Override public void restoreRewindStateValue(Snapshot state) {
            captured = state.captured(); releaseCooldown = state.releaseCooldown();
        }
        private record Snapshot(boolean captured, int releaseCooldown) { }
    }

    /**
     * Processes capture/movement/release for a single player.
     * ROM: sub_1EDEC (vertical) or sub_1EFA0 (horizontal).
     *
     * @param player the player sprite to process
     * @param playerIndex 0 for P1, 1 for P2 (maps to $32/$33 and _unkF7C7 bit)
     */
    private void processPlayerCapture(AbstractPlayableSprite player, CaptureState state, int playerIndex) {
        if (playerIndex < 0 && state.captured && player.getDead()) {
            releasePlayer(player, state, playerIndex);
            return;
        }
        // Tick cooldown for this player
        if (state.releaseCooldown > 0) {
            // HCZBreakableBar_VerticalTryGrab and its horizontal counterpart
            // (sonic3k.asm:42874-42878,43038-43042) return even on the last tick.
            state.releaseCooldown--;
            return;
        }

        if (isHorizontal) {
            updateHorizontalCaptureForPlayer(player, state, playerIndex);
        } else {
            updateVerticalCaptureForPlayer(player, state, playerIndex);
        }
    }

    // ===== Vertical capture logic (loc_1EDB0 / sub_1EDEC) =====

    private void updateVerticalCaptureForPlayer(AbstractPlayableSprite player, CaptureState state, int pi) {
        if (!state.captured) {
            // ROM: tst.b 2(a2) / subq.b #1,2(a2) — cooldown active, skip
            int playerX = player.getCentreX();
            int playerY = player.getCentreY();

            // ROM: player_y must be in [bar_y-height_pixels, bar_y+height_pixels).
            int top = y - heightPixels;
            int bottom = y + heightPixels;
            if (playerY < top || playerY >= bottom) return;

            int dx = playerX - x;
            // ROM uses `cmp.w x_pos(a1),d0` / `bhs` at bar_x+$14, so the
            // lower capture edge is strict: player_x must be greater than
            // bar_x+$14, not equal to it.
            if (dx <= CAPTURE_CROSS_MIN || dx > CAPTURE_CROSS_MAX) return;

            // ROM: cmpi.b #4,routine(a1) / bhs locret
            if (player.getDead() || player.isHurt()) return;
            // ROM: tst.b object_control(a1) / bne locret
            if (player.isObjectControlled()) return;

            // Capture — ROM: clamp Y, set x = x_pos + $14, anim $11, object_control = 1
            capturePlayer(player, state, pi, HANG_ANIM_VERTICAL);
            clampPlayerVertical(player);
            NativePositionOps.writeXPosPreserveSubpixel(player, x + PLAYER_HANG_OFFSET);
            // ROM: bclr #Status_Facing,status(a1) — face right
            player.setDirection(Direction.RIGHT);
        } else {
            // Player captured — ROM: allow up/down movement, clamp to extent
            int hangX = x + PLAYER_HANG_OFFSET;
            if (isRawDirectionHeld(player, AbstractPlayableSprite.INPUT_UP)) {
                NativePositionOps.addYPosPreserveSubpixel(player, -1);
            }
            if (isRawDirectionHeld(player, AbstractPlayableSprite.INPUT_DOWN)) {
                NativePositionOps.addYPosPreserveSubpixel(player, 1);
            }
            NativePositionOps.writeXPosPreserveSubpixel(player, hangX);
            clampPlayerVertical(player);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);

            // ROM: andi.w #button_A|B|C,d1 / beq locret — ABC to release
            // ROM masks the LOW byte of (Ctrl_1).w, which is the *pressed* byte
            // (the high byte is held, as the btst #button_up+8 tests above show).
            // Release is therefore edge-triggered on a fresh A/B/C press; a jump
            // button still held from before the grab must not release the player.
            if (player.isRawControllerJumpJustPressed()) {
                releasePlayer(player, state, pi);
                // ROM: btst #6,subtype / bne locret — if non-destructive, don't break
                if (!nonDestructiveRelease) {
                    triggerBreak = true;
                }
            }
        }
    }

    // ===== Horizontal capture logic (loc_1EF64 / sub_1EFA0) =====

    private void updateHorizontalCaptureForPlayer(AbstractPlayableSprite player, CaptureState state, int pi) {
        if (!state.captured) {
            int playerX = player.getCentreX();
            int playerY = player.getCentreY();

            // ROM: player_x must be in [bar_x-width_pixels, bar_x+width_pixels).
            int left = x - widthPixels;
            int right = x + widthPixels;
            if (playerX < left || playerX >= right) return;

            int dy = playerY - y;
            // ROM: lower edge is strict (player_y > bar_y-$14), upper edge is inclusive.
            if (dy <= HORIZONTAL_CAPTURE_Y_MIN_OFFSET || dy > HORIZONTAL_CAPTURE_Y_MAX_OFFSET) return;

            if (player.getDead() || player.isHurt()) return;
            if (player.isObjectControlled()) return;

            // Capture — ROM: clamp X, set y = y_pos - $14, anim $14, object_control = 1
            capturePlayer(player, state, pi, HANG_ANIM_HORIZONTAL);
            clampPlayerHorizontal(player);
            NativePositionOps.writeYPosPreserveSubpixel(player, y - PLAYER_HANG_OFFSET);
        } else {
            int hangY = y - PLAYER_HANG_OFFSET;
            if (isRawDirectionHeld(player, AbstractPlayableSprite.INPUT_LEFT)) {
                NativePositionOps.addXPosPreserveSubpixel(player, -1);
            }
            if (isRawDirectionHeld(player, AbstractPlayableSprite.INPUT_RIGHT)) {
                NativePositionOps.addXPosPreserveSubpixel(player, 1);
            }
            NativePositionOps.writeYPosPreserveSubpixel(player, hangY);
            clampPlayerHorizontal(player);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);

            // ROM masks the LOW byte of (Ctrl_1).w, which is the *pressed* byte
            // (the high byte is held, as the btst #button_up+8 tests above show).
            // Release is therefore edge-triggered on a fresh A/B/C press; a jump
            // button still held from before the grab must not release the player.
            if (player.isRawControllerJumpJustPressed()) {
                releasePlayer(player, state, pi);
                if (!nonDestructiveRelease) {
                    triggerBreak = true;
                }
            }
        }
    }

    /**
     * Both native bar loops pass the raw Ctrl_1/Ctrl_2 word to the grab routine
     * (sonic3k.asm:42823/42788 and 42947/42952). Direction tests read its held
     * high byte, not the CPU-written Ctrl_2_logical or the pressed low byte.
     */
    private static boolean isRawDirectionHeld(AbstractPlayableSprite player, int direction) {
        if (player.isCpuControlled() && player.getCpuController() != null) {
            return player.getCpuController().isRawController2InputHeld(direction);
        }
        return switch (direction) {
            case AbstractPlayableSprite.INPUT_UP -> player.isUpPressed();
            case AbstractPlayableSprite.INPUT_DOWN -> player.isDownPressed();
            case AbstractPlayableSprite.INPUT_LEFT -> player.isLeftPressed();
            case AbstractPlayableSprite.INPUT_RIGHT -> player.isRightPressed();
            default -> throw new IllegalArgumentException("not a held direction: " + direction);
        };
    }

    // ===== Capture / Release helpers =====

    /**
     * Captures a player onto the bar.
     * ROM: sets (a2)=1, object_control=1, anim, bset d2,(_unkF7C7).
     *
     * @param player the sprite to capture
     * @param pi     player index (0=P1, 1=P2) — selects the native capture byte at $32/$33
     * @param hangAnim animation ID ($11 vertical, $14 horizontal)
     */
    private void capturePlayer(AbstractPlayableSprite player, CaptureState state, int pi, int hangAnim) {
        state.captured = true;
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        // ROM: move.b #1,object_control(a1)
        ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(player);
        // ROM: move.b #$11,anim(a1) (or #$14 for horizontal)
        player.setAnimationId(hangAnim);
        player.setForcedAnimationId(hangAnim);
        // The range check reuses the bit index for the incoming coordinate.
        // HCZBreakableBar_VerticalCheckPlayerRange (sonic3k.asm:42881-42925)
        // saves Y, HCZBreakableBar_HorizontalCheckPlayerRange
        // (sonic3k.asm:43045-43088) saves X. The byte write takes its low
        // three bits before clamping. Release still uses the player index.
        if (pi >= 0) {
            int incoming = isHorizontal ? player.getCentreX() : player.getCentreY();
            HCZWaterRushObjectInstance.HCZBreakableBarState.setBit(incoming & 7);
        }
    }

    /**
     * Releases a player from the bar.
     * ROM: clr.b (a2), sets cooldown at 2(a2)=$3C, bclr d2,(_unkF7C7).
     *
     * @param player the sprite to release
     * @param pi     player index (0=P1, 1=P2)
     */
    private void releasePlayer(AbstractPlayableSprite player, CaptureState state, int pi) {
        state.captured = false;
        state.releaseCooldown = RELEASE_COOLDOWN;
        // ROM: andi.b #$FE,object_control(a1)
        ObjectControlState.none().applyTo(player);
        player.setForcedAnimationId(-1);
        // ROM: bclr d2,(_unkF7C7).w — re-enables water tunnel capture
        if (pi >= 0) HCZWaterRushObjectInstance.HCZBreakableBarState.clearBit(pi);
    }

    private void clampPlayerVertical(AbstractPlayableSprite player) {
        int playerCY = player.getCentreY();
        int minY = y - halfExtent;
        int maxY = y + halfExtent;
        if (playerCY < minY) {
            NativePositionOps.writeYPosPreserveSubpixel(player, minY);
        } else if (playerCY > maxY) {
            NativePositionOps.writeYPosPreserveSubpixel(player, maxY);
        }
    }

    private void clampPlayerHorizontal(AbstractPlayableSprite player) {
        int playerCX = player.getCentreX();
        int minX = x - halfExtent;
        int maxX = x + halfExtent;
        if (playerCX < minX) {
            NativePositionOps.writeXPosPreserveSubpixel(player, minX);
        } else if (playerCX > maxX) {
            NativePositionOps.writeXPosPreserveSubpixel(player, maxX);
        }
    }

    // ===== Break / Destruction logic =====

    private void performBreak(NativePlayerSlots players) {
        if (broken) return;
        broken = true;
        // HCZBreakableBar_SpawnDebris (sonic3k.asm:43165-43170) turns
        // this slot into the first piece. It later unloads by distance.
        DormantObjectPresentationAccess.recordBreakup(services().objectManager(), this);

        // ROM: loc_1EEEC / loc_1F09A — release both players if captured
        if (nativeStates[0].captured && players.p1() != null) {
            ObjectControlState.none().applyTo(players.p1());
            players.p1().setForcedAnimationId(-1);
        }
        // Release P2 (sidekick)
        if (nativeStates[1].captured && players.p2() != null) {
            ObjectControlState.none().applyTo(players.p2());
            players.p2().setForcedAnimationId(-1);
        }
        nativeStates[0].captured = false;
        nativeStates[1].captured = false;
        for (Map.Entry<AbstractPlayableSprite, CaptureState> entry : extensionStates.entrySet()) {
            if (entry.getValue().captured) {
                ObjectControlState.none().applyTo(entry.getKey());
                entry.getKey().setForcedAnimationId(-1);
                entry.getValue().captured = false;
            }
        }

        // ROM: clr.b (_unkF7C7).w — clear all water tunnel blocks on bar break
        HCZWaterRushObjectInstance.HCZBreakableBarState.setState(0);

        // Play collapse SFX (ROM: sfx_Collapse = $59)
        if (isOnScreen()) {
            try {
                services().playSfx(Sonic3kSfx.COLLAPSE.id);
            } catch (Exception e) {
                // Prevent audio failure from breaking game logic
            }
        }

        spawnDebris();
    }

    // ROM: word_1F108 — vertical bar debris offsets (X, Y) relative to bar center.
    // 16 entries (supports up to size 2 = 0x40/4 = 16 pieces).
    private static final int[][] VERT_DEBRIS_OFFSETS = {
            {0, -0x1C}, {0, -0x14}, {0, -0x0C}, {0, -0x04},
            {0,  0x04}, {0,  0x0C}, {0,  0x14}, {0,  0x1C},
            {0,  0x24}, {0, -0x24}, {0,  0x2C}, {0, -0x2C},
            {0,  0x34}, {0, -0x34}, {0,  0x3C}, {0, -0x3C},
    };

    // ROM: word_1F148 — horizontal bar debris offsets (X, Y) relative to bar center.
    private static final int[][] HORZ_DEBRIS_OFFSETS = {
            {-0x1C, 0}, {-0x14, 0}, {-0x0C, 0}, {-0x04, 0},
            { 0x04, 0}, { 0x0C, 0}, { 0x14, 0}, { 0x1C, 0},
            { 0x24, 0}, {-0x24, 0}, { 0x2C, 0}, {-0x2C, 0},
            { 0x34, 0}, {-0x34, 0}, { 0x3C, 0}, {-0x3C, 0},
    };

    // ROM: byte_1F0F0 — stagger delay per debris piece.
    // sub_1F188 reads one byte per piece via (a2)+,$3F(a1).
    private static final int[] DEBRIS_DELAYS = {
            7, 5, 2, 0, 1, 3, 4, 6, 7, 5, 2, 0, 1, 3, 4, 6, 8, 9, 10, 11,
            12, 13, 14, 15,
    };

    private void spawnDebris() {
        // HCZBreakableBar_SpawnDebris (sonic3k.asm:43165-43197) reuses the
        // bar first. Only later pieces need a free slot after this one.
        mappingFrame = isHorizontal ? HORIZONTAL_DEBRIS_FRAME : VERTICAL_DEBRIS_FRAME;
        int xVel = isHorizontal ? HORIZONTAL_BREAK_X_VEL : VERTICAL_BREAK_X_VEL;
        int yVel = isHorizontal ? HORIZONTAL_BREAK_Y_VEL : VERTICAL_BREAK_Y_VEL;
        int[][] offsets = isHorizontal ? HORZ_DEBRIS_OFFSETS : VERT_DEBRIS_OFFSETS;
        widthPixels = heightPixels = 4;
        debrisMotion.x = x + offsets[0][0];
        debrisMotion.y = y + offsets[0][1];
        debrisMotion.xVel = xVel;
        debrisMotion.yVel = yVel;
        debrisDelay = DEBRIS_DELAYS[0];
        for (int i = 1; i < widthOrHeight / PIECE_HALF_SIZE; i++) {
            int childX = x + offsets[i][0];
            int childY = y + offsets[i][1];
            int delay = DEBRIS_DELAYS[i];
            var piece = spawnAfterCurrentSibling(() ->
                    new BreakableBarDebris(childX, childY, mappingFrame, xVel, yVel, delay));
            if (piece.isDestroyed()) break;
        }
        // Both break routines run the first delay tick immediately with
        // render_flags = $84 (sonic3k.asm:42944-42963,43110-43121,43181).
        stepFirstPiece();
    }

    private void stepFirstPiece() {
        debrisDelay = advancePiece(debrisMotion, debrisDelay);
        x = debrisMotion.x;
        y = debrisMotion.y;
    }

    // HCZBreakableBar_Debris (sonic3k.asm:42959-42973) checks the last
    // completed draw on delayed and moving turns alike.
    private static int advancePiece(SubpixelMotion.State motion, int delay) {
        if (delay > 0) return delay - 1;
        SubpixelMotion.moveSprite2(motion);
        motion.yVel = (short) (motion.yVel + DEBRIS_GRAVITY);
        return 0;
    }

    @Override public boolean usesCustomOutOfRangeCheck() { return broken; }
    @Override public int getOnScreenHalfWidth() { return widthPixels; }
    @Override public int getOnScreenHalfHeight() { return heightPixels; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(ART_KEY);
        if (renderer != null) {
            renderer.drawFrameIndex(mappingFrame, x, y, false, false);
        }
    }

    @Override
    public void appendDebugRenderCommands(DebugRenderContext ctx) {
        if (broken) return;

        // Draw bar extents
        boolean anyCaptured = nativeStates[0].captured || nativeStates[1].captured
                || extensionStates.values().stream().anyMatch(state -> state.captured);
        float r = anyCaptured ? 0.0f : 0.3f;
        float g = anyCaptured ? 1.0f : 0.8f;
        float b = anyCaptured ? 0.0f : 1.0f;

        if (isHorizontal) {
            int left = x - halfExtent;
            int right = x + halfExtent;
            ctx.drawLine(left, y - 2, right, y - 2, r, g, b);
            ctx.drawLine(left, y + 2, right, y + 2, r, g, b);
            ctx.drawLine(left, y - 2, left, y + 2, r, g, b);
            ctx.drawLine(right, y - 2, right, y + 2, r, g, b);
        } else {
            int top = y - halfExtent;
            int bottom = y + halfExtent;
            ctx.drawLine(x - 2, top, x - 2, bottom, r, g, b);
            ctx.drawLine(x + 2, top, x + 2, bottom, r, g, b);
            ctx.drawLine(x - 2, top, x + 2, top, r, g, b);
            ctx.drawLine(x - 2, bottom, x + 2, bottom, r, g, b);
        }

        // Draw center cross
        ctx.drawCross(x, y, 4, 0.5f, 0.5f, 0.5f);

        // Subtype label
        StringBuilder sb = ctx.getLabelBuilder();
        sb.append("Bar ");
        sb.append(isHorizontal ? 'H' : 'V');
        sb.append(" s").append(sizeIndex);
        if (hasTimer) {
            sb.append(" t").append(breakTimer);
        }
        if (anyCaptured) {
            sb.append(" [CAP]");
        }
        ctx.drawWorldLabel(x, y - 12, 0, sb.toString(), DebugColor.CYAN);
    }

    @Override
    public int getX() { return x; }

    @Override
    public int getY() { return y; }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(PRIORITY);
    }

    // ===================================================================
    // Debris inner class
    // ===================================================================

    /** An independent later piece of the bar, with the bar's original priority. */
    public static class BreakableBarDebris extends AbstractObjectInstance
            implements SpawnTrailingZeroIntsRewindRecreatable {
        private final SubpixelMotion.State motionState;
        private int frameDelay;
        private boolean firstTurn = true;

        public BreakableBarDebris(int spawnX, int spawnY, int debrisFrame,
                                  int xVel, int yVel, int frameDelay) {
            this(new ObjectSpawn(spawnX, spawnY, Sonic3kObjectIds.HCZ_BREAKABLE_BAR,
                    debrisFrame, 0, false, 0), 0);
            this.frameDelay = frameDelay;
            motionState.xVel = xVel;
            motionState.yVel = yVel;
        }

        private BreakableBarDebris(ObjectSpawn spawn, int ignored) {
            super(spawn, "BreakableBarDebris");
            motionState = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, 0, 0);
        }

        @Override public int getX() { return motionState.x; }
        @Override public int getY() { return motionState.y; }
        @Override public int getOnScreenHalfWidth() { return 4; }
        @Override public int getOnScreenHalfHeight() { return 4; }
        @Override public boolean usesCustomOutOfRangeCheck() { return true; }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            frameDelay = advancePiece(motionState, frameDelay);
            // The initial $84 supplies the first visible bit even at an edge.
            if (!firstTurn && !isWithinSolidContactBounds()) {
                ObjectLifetimeOps.expireDynamic(this);
            }
            firstTurn = false;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(ART_KEY);
            if (renderer != null) {
                renderer.drawFrameIndex(spawn.subtype() & 0xFF, getX(), getY(), false, false);
            }
        }

        @Override public int getPriorityBucket() { return RenderPriority.clamp(PRIORITY); }
        @Override public boolean isPersistent() { return !isDestroyed(); }
    }
}