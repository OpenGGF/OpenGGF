package com.openggf.level;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.TopSolidLandingWindowProvider;

import java.util.List;

/** A stationary solid, resolved by the ordinary object contact owner. The
 * room retains its identity across a scenery wrap and draws it separately. */
final class RunwaySupport implements ObjectInstance, SolidObjectProvider, TopSolidLandingWindowProvider {
    private final ObjectSpawn spawn;
    private final SolidObjectParams bounds;
    private int origin;

    static RunwaySupport platform(int left, int right, int top) {
        int half = (right - left) / 2;
        return new RunwaySupport(left + half, top + 8, SolidObjectParams.of(half, 8, 8));
    }

    private RunwaySupport(int x, int y, SolidObjectParams bounds) {
        spawn = new ObjectSpawn(x, y, 0, 0, 0, false, 0);
        this.bounds = bounds;
    }

    void place(int origin) { this.origin = origin; }
    @Override public ObjectSpawn getSpawn() { return spawn; }
    @Override public int getX() { return origin + spawn.x(); }
    @Override public SolidObjectParams getSolidParams() { return bounds; }
    @Override public boolean usesInstanceSolidStateLatchKey() { return true; }
    @Override public boolean usesStickyContactBuffer() { return false; }
    @Override public boolean bypassesOffscreenSolidGate() { return true; }
    @Override public boolean isTopSolidOnly() { return true; }
    @Override public boolean usesGroundHalfHeightForTopSolidContact() { return isTopSolidOnly(); }
    @Override public boolean usesCollisionHalfWidthForTopLanding() { return isTopSolidOnly(); }
    @Override public boolean rejectsZeroDistanceTopSolidLanding() { return isTopSolidOnly(); }

    // PlatformObject (_incObj/sub PlatformObject & SlopeObject.asm:21-51),
    // PlatformObject_ChkYRange (s2.asm:35968-35984) and loc_1E45A (sonic3k.asm:42044-42060).
    @Override public Integer getDirectTopLandingOverlapLimit() { return 0x11; }

    @Override public void update(int frame, PlayableEntity player) { }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }
    @Override public boolean isHighPriority() { return false; }
    @Override public boolean isDestroyed() { return false; }
}
