package infinite;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.*;
import com.openggf.level.objects.mod.*;
import java.util.List;

/**
 * Shield or Super Ring monitor (the spawn subtype, a {@link MonitorPlan} kind)
 * drawn with the ROM monitor art. Unlike the solid stock box (Obj26), any touch breaks it, so
 * running into one never stalls Sonic against the scrolling edge.
 */
public final class CourseMonitor extends AbstractObjectInstance
        implements ModRewindRecreatable, TouchResponseProvider, ModTouchPolicy {
    // Map_Monitor frame 11 is the broken shell; Ani_Monitor .shield: speed 1, frames 0,6,6,1,6,6,2,6,6
    // (.rings shows icon 8 the same way).
    private static final int BROKEN_FRAME = 0x0b;
    private static final int ICON_SHIELD = 6;
    private static final int ICON_RINGS = 8;
    // S1 sfx_BreakItem ($C1) and sfx_Shield ($AF).
    private static final int SFX_BREAK = 0xc1;
    private static final int SFX_SHIELD = 0xaf;
    // Pow_ChkRings: v_rings += 10.
    private static final int RING_REWARD = 10;
    private int x;
    private int y;
    private int kind;
    private int ticks;
    private boolean broken;

    public CourseMonitor(ObjectSpawn spawn) {
        super(spawn, "Course shield monitor");
        x = spawn.x();
        y = spawn.y();
        kind = spawn.subtype();
    }
    @Override public int getX() { return x; }
    @Override public int getY() { return y; }
    public boolean isBroken() { return broken; }
    public int kind() { return kind; }
    @Override public boolean isPersistent() { return !isDestroyed(); }
    @Override public boolean participatesInLevelRepeatOffset() { return true; }
    @Override public void applyLevelRepeatOffset(int dx, int dy) {
        x += dx;
        y += dy;
        updateDynamicSpawn(x, y);
    }
    @Override public AbstractObjectInstance recreateForRewind(ObjectReconstructionContext context) {
        return new CourseMonitor(context.spawn());
    }
    @Override public void update(int vIntRunCount, PlayableEntity player) {
        ticks++;
        var camera = services().camera();
        if (x < camera.getX() - 256 || x > camera.getX() + camera.getWidth() + 384) setDestroyed(true);
    }
    @Override public int getCollisionFlags() {
        // Mon_Main: col_32x32 | col_item = $46.
        return broken || isDestroyed() ? 0 : 0x46;
    }
    @Override public int getCollisionProperty() { return 0; }
    @Override public TouchResolution resolve(TouchContact contact) {
        var player = contact.player();
        if (broken || isDestroyed() || !player.specialPickupEligible() || player.cpu()) {
            return TouchResolution.nativeDispatch();
        }
        // Pow_ChkRings: ten rings; Pow_ChkShield: grant standard shield only when unshielded.
        PickupReward reward = kind() == MonitorPlan.RINGS
                ? PickupReward.rings(RING_REWARD)
                : (player.shield() ? new PickupReward(0, ShieldChange.KEEP) : PickupReward.standardShield());
        return TouchResolution.pickup(reward, false);
    }

    @Override public void resolved(TouchOutcome outcome) {
        if (outcome.effect() != TouchEffect.PICKUP) return;
        broken = true;
        spawnFreeChild(() -> new CourseBurst(CourseBurst.spawnAt(x, y)));
        services().playSfx(SFX_BREAK);
        if (kind() == MonitorPlan.RINGS) {
            services().playSfx(com.openggf.audio.GameSound.RING);
        } else {
            services().playSfx(SFX_SHIELD);
        }
    }
    @Override public int getPriorityBucket() {
        return RenderPriority.bucket(3); // Mon_Main obPriority 3.
    }
    @Override public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) return;
        var renderer = getRenderer(ObjectArtKeys.MONITOR);
        if (renderer == null) return;
        // Speed 1: each animation frame shows for two ticks.
        // Every third step shows a static frame (0, 1, 2); the other two show the icon.
        int step = (ticks / 2) % 9;
        int icon = kind() == MonitorPlan.RINGS ? ICON_RINGS : ICON_SHIELD;
        int frame = broken ? BROKEN_FRAME : step % 3 == 0 ? step / 3 : icon;
        renderer.drawFrameIndex(frame, x, y, false, false);
    }
}
