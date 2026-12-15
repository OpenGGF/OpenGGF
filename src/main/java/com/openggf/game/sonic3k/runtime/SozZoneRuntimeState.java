package com.openggf.game.sonic3k.runtime;

import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.Sonic3kLevelTriggerManager;
import java.nio.ByteBuffer;

/** Shared Sandopolis object, lighting and event state. */
public final class SozZoneRuntimeState implements S3kZoneRuntimeState {
    private final int actIndex;
    private final PlayerCharacter playerCharacter;
    // Native _unkF7C4 points to an SST slot, not a durable rock identity.
    private int pushableRockSlot = -1;
    private final SozEventState events = new SozEventState();
    private final SozLightingState lighting = new SozLightingState();
    private int sandCorkForegroundFlag;
    private int sandCorkBackgroundFlag;

    public SozZoneRuntimeState(int actIndex, PlayerCharacter playerCharacter) {
        this.actIndex = actIndex;
        this.playerCharacter = playerCharacter;
    }
    @Override public int zoneIndex() { return 8; }
    @Override public int actIndex() { return actIndex; }
    @Override public PlayerCharacter playerCharacter() { return playerCharacter; }
    @Override public int getDynamicResizeRoutine() { return 0; }
    @Override public boolean isActTransitionFlagActive() { return false; }
    @Override public com.openggf.physics.BackgroundPlaneCollisionProvider.State backgroundPlaneCollisionStateOrNull() {
        return events.backgroundCollision()
                ? new com.openggf.physics.BackgroundPlaneCollisionProvider.State(true, 0x1930,
                        (short) -(0x2E0 + events.sandHeight()))
                : com.openggf.physics.BackgroundPlaneCollisionProvider.State.INACTIVE;
    }
    /** The door behind the Golem belongs to the pyramid room. Its priority tiles
     * cover the runner once the foreground is replaced. Reuse sub_55D56's
     * repeating desert behind a departing strip without changing room state. */
    public boolean departingDesert() {
        return actIndex == 0 && com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(
                com.openggf.game.GameServices.levelOrNull());
    }

    /** DrawBGAsYouMove rooms and the post-boss fixed-$200 Draw_TileRow band. */
    public boolean backgroundPlaneWindowActive() {
        int routine = events.backgroundRoutine();
        return actIndex == 0 ? routine != 0 && !departingDesert()
                : routine == 0x14 || routine == 0x18 || routine == 0x1C || routine >= 0x24;
    }
    // SOZ2_ScreenInit/loc_561D8: Layout_row_index_mask=$3C selects 16 rows.
    @Override public int backgroundLayoutYMask() { return actIndex == 1 ? 0x7FF : 0xFFFF; }
    public SozEventState events() { return events; }
    /** Animate_Palette/loc_3BE2: SOZ event-owned negative Palette_fade_timer lifetime. */
    public boolean eventPaletteFadeHeld() {
        return actIndex == 0 ? events.backgroundRoutine() >= 0xC : events.seamlessEntry();
    }
    public void requestEndBossDefeat() { sandCorkBackgroundFlag = 0x55; }
    public void requestMinibossDoorClose() { events.doorSignal(-1); }
    public void requestMinibossShake(int duration) { events.screenShakeFlag(duration); }
    public void requestMinibossPostResultsAlignmentComplete() { sandCorkBackgroundFlag = 0x55; }
    public SozLightingState lighting() { return lighting; }
    public int pushableRockSlot() { return pushableRockSlot; }
    public void publishPushableRockSlot(int slot) { pushableRockSlot = slot; }
    /** Obj_SOZSandCork/sub_41D5C: high subtype bit chooses Events_fg_4, else fg_5. */
    public void requestSandCorkRelease(boolean alternate) {
        if (alternate) sandCorkForegroundFlag = 0xFFFF;
        else sandCorkBackgroundFlag = 0xFFFF;
    }
    public int sandCorkForegroundFlag() { return sandCorkForegroundFlag; }
    public int sandCorkBackgroundFlag() { return sandCorkBackgroundFlag; }
    public int consumeSandCorkForegroundFlag() {
        int result = sandCorkForegroundFlag;
        sandCorkForegroundFlag = 0;
        return result;
    }
    public int consumeSandCorkBackgroundFlag() {
        int result = sandCorkBackgroundFlag;
        sandCorkBackgroundFlag = 0;
        return result;
    }
    @Override public byte[] captureBytes() {
        var buffer = ByteBuffer.allocate(12 + SozLightingState.SNAPSHOT_BYTES + SozEventState.SNAPSHOT_BYTES);
        buffer.putInt(pushableRockSlot).putInt(sandCorkForegroundFlag).putInt(sandCorkBackgroundFlag);
        lighting.capture(buffer);
        events.capture(buffer);
        return buffer.array();
    }
    @Override public void restoreBytes(byte[] bytes) {
        var buffer = ByteBuffer.wrap(bytes);
        pushableRockSlot = buffer.getInt();
        sandCorkForegroundFlag = buffer.remaining() >= 4 ? buffer.getInt() : 0;
        sandCorkBackgroundFlag = buffer.remaining() >= 4 ? buffer.getInt() : 0;
        lighting.restore(buffer.remaining() >= SozLightingState.SNAPSHOT_BYTES ? buffer
                : ByteBuffer.allocate(SozLightingState.SNAPSHOT_BYTES));
        events.restore(buffer.remaining() >= SozEventState.SNAPSHOT_BYTES ? buffer
                : ByteBuffer.allocate(SozEventState.SNAPSHOT_BYTES));
    }

    /** Same Level_trigger_array bytes as ordinary buttons; no shadow signal store. */
    public static int trigger(int index) {
        int value = 0;
        for (int bit = 0; bit < 8; bit++) if (Sonic3kLevelTriggerManager.testBit(index, bit)) value |= 1 << bit;
        return value;
    }
    public static void writeTrigger(int index, int value) {
        // Object dispatch is sequential: the complete byte is visible to the next SST.
        for (int bit = 0; bit < 8; bit++) {
            if ((value & (1 << bit)) != 0) Sonic3kLevelTriggerManager.setBit(index, bit);
            else Sonic3kLevelTriggerManager.clearBit(index, bit);
        }
    }
}
