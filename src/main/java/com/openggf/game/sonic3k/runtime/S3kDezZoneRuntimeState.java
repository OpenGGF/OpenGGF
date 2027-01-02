package com.openggf.game.sonic3k.runtime;

import com.openggf.game.PlayerCharacter;

import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * Runtime-shared Sonic 3 &amp; Knuckles Death Egg ({@code $B00}, {@code $B01}) RAM: the event
 * words that {@code DEZ1_ScreenEvent}, {@code DEZ1_BackgroundEvent}, {@code DEZ2_ScreenEvent} and
 * {@code DEZ2_BackgroundEvent} read and write (sonic3k.asm:118669-118856), plus the stored camera
 * bounds the miniboss and end boss restore.
 *
 * <p>This is <b>not</b> Sonic 2's Death Egg.
 *
 * <ul>
 *   <li>{@code Events_fg_4} — raised by the act 1 miniboss at 8 hits ({@code loc_7EE42} installs
 *       {@code loc_7DFB8}), by the surviving miniboss chain after the act change
 *       ({@code loc_7E342}) and by the act 2 end boss. Each screen-event handler consumes it with
 *       {@code clr.w}.</li>
 *   <li>{@code Events_fg_5} — raised by {@code Obj_LevelResultsCreate} for every act 1 except AIZ
 *       and ICZ (:62655-62661) and consumed by {@code DEZ1_BackgroundEvent} routine 0, which
 *       queues the act 2 art and starts the seamless change.</li>
 *   <li>{@code Events_routine_fg} / {@code Events_routine_bg} — the screen and background stage
 *       indices, in the ROM's units of 4 because they index a table of {@code bra.w}. A direct
 *       {@code $B01} load starts them at 4 and 8 ({@code DEZ2_ScreenInit},
 *       {@code DEZ2_BackgroundInit}); the seamless change leaves them at 0, which is why
 *       {@code DEZ2_ScreenEvent} stage 0 is reachable only that way.</li>
 * </ul>
 *
 * <p>The reverse-gravity flag is deliberately <b>not</b> here: it is a global
 * ({@code Reverse_gravity_flag}, {@code $F7C6}) that survives the seamless act change, and it
 * stays in {@code GameStateManager} where rewind already captures it.
 */
public final class S3kDezZoneRuntimeState implements S3kZoneRuntimeState, S3kCameraStoredBounds {
    private static final int CAPTURE_BYTES = 12 * Short.BYTES + Integer.BYTES + 2 * Long.BYTES
            + DezTransitionPlaneState.SNAPSHOT_BYTES + 2;

    private final int actIndex;
    private final PlayerCharacter playerCharacter;
    /** Engine presentation state, not ROM RAM; survives rewind, resets on a fresh load. */
    private boolean centerNativeArenaCamera;
    private int widescreenHorizontalAnchor = -1;
    public java.util.OptionalInt lockedNativeHorizontalCamera() {
        return widescreenHorizontalAnchor < 0 ? java.util.OptionalInt.empty()
                : java.util.OptionalInt.of(widescreenHorizontalAnchor);
    }
    public void lockWidescreenHorizontalArena(int nativeMinX, int nativeMaxX) {
        widescreenHorizontalAnchor = com.openggf.camera.NativeViewportFraming.centeredNativeLeft(nativeMinX, nativeMaxX);
    }
    /** Obj_DEZEndBoss word_7F0C6 lets the original camera travel $3400-$34E0. */
    public int lockedNativeHorizontalReach() { return widescreenHorizontalAnchor < 0 ? 0 : 0x70; }
    public void clearWidescreenHorizontalArenaLock() { widescreenHorizontalAnchor = -1; }
    public boolean centerNativeArenaCamera() { return centerNativeArenaCamera; }
    public void setCenterNativeArenaCamera(boolean value) { centerNativeArenaCamera = value; }


    private short eventsFg4;
    private short eventsFg5;
    private short foregroundRoutine;
    private short backgroundRoutine;
    private short cameraStoredMinX;
    private short cameraStoredMaxX;
    private short cameraStoredMinY;
    private short cameraStoredMaxY;
    private short panelBits;
    private boolean bossFlag;
    /** _unkFAB8, shared by the Act 2 boss and its escape workers. */
    private short bossSignals;
    private long blockJobOrdinal = -1;
    private long artJobOrdinal = -1;
    private final DezTransitionPlaneState transitionPlane = new DezTransitionPlaneState();
    /** {@code _unkF7B0+0} / {@code _unkF7B0+1}: the gravity tubes' per-player angle bytes. */
    private final byte[] gravityTubeAngles = new byte[2];

    public S3kDezZoneRuntimeState(int actIndex, PlayerCharacter playerCharacter) {
        this.actIndex = actIndex;
        this.playerCharacter = Objects.requireNonNull(playerCharacter, "playerCharacter");
        if (actIndex == 1) {
            // DEZ2_ScreenInit: move.w #4,(Events_routine_fg).w
            // DEZ2_BackgroundInit: move.w #8,(Events_routine_bg).w
            // The seamless change overwrites both with 0 in loc_593EC.
            foregroundRoutine = 4;
            backgroundRoutine = 8;
        }
    }

    @Override public int zoneIndex() { return 0x0B; }
    @Override public int actIndex() { return actIndex; }
    @Override public PlayerCharacter playerCharacter() { return playerCharacter; }

    /** DEZ keeps {@code Dynamic_resize_routine} separate from the event routines; loc_593EC clears it. */
    @Override public int getDynamicResizeRoutine() { return 0; }

    @Override public boolean isActTransitionFlagActive() { return false; }

    public long blockJobOrdinal() { return blockJobOrdinal; }
    public void blockJobOrdinal(long value) { blockJobOrdinal = value; }
    public long artJobOrdinal() { return artJobOrdinal; }
    public void artJobOrdinal(long value) { artJobOrdinal = value; }
    public DezTransitionPlaneState transitionPlane() { return transitionPlane; }

    public int bossSignals() { return bossSignals & 0xFF; }
    public void setBossSignals(int value) { bossSignals=(short)(value&0xFF); }

    public boolean bossFlag() { return bossFlag; }
    public void setBossFlag(boolean value) { bossFlag=value; }

    /** {@code Events_fg_4}. */
    public int eventsFg4() { return eventsFg4 & 0xFFFF; }
    public void raiseEventsFg4() { eventsFg4 = 1; }
    public void setEventsFg4(int value) { eventsFg4 = (short) value; }

    /** {@code clr.w (Events_fg_4).w}: returns true when the handler had work to do. */
    public boolean consumeEventsFg4() {
        if (eventsFg4 == 0) {
            return false;
        }
        eventsFg4 = 0;
        return true;
    }

    /** {@code Events_fg_5}, raised by the act 1 results object. */
    public int eventsFg5() { return eventsFg5 & 0xFFFF; }
    public void raiseEventsFg5() { eventsFg5 = 1; }

    public boolean consumeEventsFg5() {
        if (eventsFg5 == 0) {
            return false;
        }
        eventsFg5 = 0;
        return true;
    }

    /** {@code Events_routine_fg}, in the ROM's stride of 4. */
    public int foregroundRoutine() { return foregroundRoutine & 0xFFFF; }
    public void setForegroundRoutine(int value) { foregroundRoutine = (short) value; }
    /** {@code addq.w #4,(Events_routine_fg).w}. */
    public void advanceForegroundRoutine() { foregroundRoutine += 4; }

    /** {@code Events_routine_bg}, in the ROM's stride of 4. */
    public int backgroundRoutine() { return backgroundRoutine & 0xFFFF; }
    public void setBackgroundRoutine(int value) { backgroundRoutine = (short) value; }
    public void advanceBackgroundRoutine() { backgroundRoutine += 4; }

    /**
     * {@code MHZ_pollen_counter}, the byte Mushroom Hill counts particles in and Death Egg
     * reuses as {@code Obj_DEZGravityPuzzle}'s six panel bits ({@code bset d0,
     * (MHZ_pollen_counter).w}, sonic3k.asm:96275). The two zones never share a level, so the
     * byte lives with whichever zone's runtime state is installed.
     */
    public int panelBits() { return panelBits & 0xFF; }
    public void setPanelBits(int value) { panelBits = (short) (value & 0xFF); }

    /**
     * {@code _unkF7B0+0} for Player_1 and {@code +1} for Player_2. Every
     * {@code Obj_DEZGravityTube} points a2 at these absolute bytes (loc_48EEC
     * sonic3k.asm:95239-95251, loc_4906A :95385-95404), so all tubes share one angle per
     * player, and two tubes that both pass a rider in one frame each advance it.
     */
    public int gravityTubeAngle(int nativePlayerIndex) {
        return gravityTubeAngles[nativePlayerIndex] & 0xFF;
    }

    public void setGravityTubeAngle(int nativePlayerIndex, int angle) {
        gravityTubeAngles[nativePlayerIndex] = (byte) angle;
    }

    @Override public int cameraStoredMinX() { return cameraStoredMinX & 0xFFFF; }
    @Override public int cameraStoredMaxX() { return cameraStoredMaxX & 0xFFFF; }
    @Override public int cameraStoredMinY() { return cameraStoredMinY; }
    @Override public int cameraStoredMaxY() { return cameraStoredMaxY; }
    public void setCameraStoredMinX(int value) { cameraStoredMinX = (short) value; }
    public void setCameraStoredMaxX(int value) { cameraStoredMaxX = (short) value; }
    public void setCameraStoredMinY(int value) { cameraStoredMinY = (short) value; }
    public void setCameraStoredMaxY(int value) { cameraStoredMaxY = (short) value; }

    @Override
    public byte[] captureBytes() {
        ByteBuffer buffer = ByteBuffer.allocate(CAPTURE_BYTES);
        buffer.putShort(eventsFg4);
        buffer.putShort(eventsFg5);
        buffer.putShort(foregroundRoutine);
        buffer.putShort(backgroundRoutine);
        buffer.putShort(cameraStoredMinX);
        buffer.putShort(cameraStoredMaxX);
        buffer.putShort(cameraStoredMinY);
        buffer.putShort(cameraStoredMaxY);
        buffer.putShort(panelBits);
        buffer.putShort((short)(bossFlag?1:0));
        buffer.putShort(bossSignals);
        buffer.putLong(blockJobOrdinal).putLong(artJobOrdinal);
        buffer.putShort((short) (centerNativeArenaCamera ? 1 : 0));
        buffer.putInt(widescreenHorizontalAnchor);
        transitionPlane.capture(buffer);
        buffer.put(gravityTubeAngles);
        return buffer.array();
    }

    @Override
    public void restoreBytes(byte[] bytes) {
        if (bytes == null || bytes.length < CAPTURE_BYTES) {
            return;
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        eventsFg4 = buffer.getShort();
        eventsFg5 = buffer.getShort();
        foregroundRoutine = buffer.getShort();
        backgroundRoutine = buffer.getShort();
        cameraStoredMinX = buffer.getShort();
        cameraStoredMaxX = buffer.getShort();
        cameraStoredMinY = buffer.getShort();
        cameraStoredMaxY = buffer.getShort();
        panelBits = buffer.getShort();
        bossFlag = buffer.getShort()!=0;
        bossSignals = buffer.getShort();
        blockJobOrdinal = buffer.getLong();
        artJobOrdinal = buffer.getLong();
        centerNativeArenaCamera = buffer.getShort() != 0;
        widescreenHorizontalAnchor = buffer.getInt();
        transitionPlane.restore(buffer);
        buffer.get(gravityTubeAngles);
    }
}
